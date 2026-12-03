package main

import (
	"errors"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

// app is what the window talks to. Every exported-by-name method below is callable from ui/app.js (see
// apiMethods); long operations run in the background and report through events fetched with Poll.
type app struct {
	b     *bundle
	prefs *prefs
	host  windowHost

	mu     sync.Mutex
	busy   bool
	events []event

	// launcherWatch starts the background check of the Minecraft launcher process (tasklist is slow, so the window
	// never waits for it).
	launcherWatch sync.Once
	launcher      atomic.Value // string: image name of the running launcher, "" if none

	// updateWatch starts the check for a newer release once; its answer is shown by State.
	updateWatch sync.Once
	update      atomic.Pointer[updateState]
}

// bundleNow returns what gets installed: the embedded bundle, with the mod replaced once an update is downloaded.
func (a *app) bundleNow() *bundle {
	a.mu.Lock()
	defer a.mu.Unlock()
	return a.b
}

func (a *app) setBundle(b *bundle) {
	a.mu.Lock()
	a.b = b
	a.mu.Unlock()
}

// updateCached returns the state of the update check, starting it in the background on the first call.
func (a *app) updateCached() updateState {
	a.updateWatch.Do(func() {
		a.update.Store(&updateState{Status: "checking"})
		current := a.bundleNow().ModVersion
		go func() {
			state := checkForUpdate(current)
			a.update.Store(&state)
		}()
	})
	return *a.update.Load()
}

// runningLauncherCached returns the last known launcher state, refreshed every few seconds in the background.
func (a *app) runningLauncherCached() string {
	a.launcherWatch.Do(func() {
		a.launcher.Store(runningLauncher())
		go func() {
			for range time.Tick(3 * time.Second) {
				a.launcher.Store(runningLauncher())
			}
		}()
	})
	return a.launcher.Load().(string)
}

// windowHost is what the window itself provides (folder picker, opening links, window buttons).
type windowHost interface {
	pickFolder(title string) (string, error)
	openPath(path string) error
	minimize()
	toggleMaximize()
	close()
	startDrag()
}

type event struct {
	Type   string         `json:"type"` // step | log | progress | done
	Index  int            `json:"index,omitempty"`
	Total  int64          `json:"total,omitempty"`
	Done   int64          `json:"done,omitempty"`
	Text   string         `json:"text,omitempty"`
	Label  string         `json:"label,omitempty"`
	OK     bool           `json:"ok,omitempty"`
	Error  string         `json:"error,omitempty"`
	Result *installResult `json:"result,omitempty"`
	Op     string         `json:"op,omitempty"`
}

func (a *app) push(e event) {
	a.mu.Lock()
	a.events = append(a.events, e)
	a.mu.Unlock()
}

// appReporter turns installation reports into window events.
type appReporter struct{ a *app }

func (r appReporter) step(index, total int, text string) {
	r.a.push(event{Type: "step", Index: index, Total: int64(total), Text: text})
}
func (r appReporter) log(text string) { r.a.push(event{Type: "log", Text: text}) }
func (r appReporter) progress(label string, done, total int64) {
	r.a.push(event{Type: "progress", Label: label, Done: done, Total: total})
}

type targetDTO struct {
	Dir       string   `json:"dir"`
	Launchers []string `json:"launchers"`
	// Installed is "current", "older" or "" (not installed).
	Installed string `json:"installed"`
	// Version is the installed mod version ("" if not installed or too old to tell).
	Version string `json:"version"`
	// Fabric and FabricVersion: the same for the Fabric mod in the mods folder.
	Fabric        string `json:"fabric"`
	FabricVersion string `json:"fabricVersion"`
	// FabricLoader is the Fabric Loader profile for this Minecraft version in the folder, "" if none.
	FabricLoader string `json:"fabricLoader"`
	// Conflicts are other optimization mods in the folder's mods directory.
	Conflicts []string `json:"conflicts"`
	Custom    bool     `json:"custom"`
}

type stateDTO struct {
	Version         string       `json:"version"`
	ModVersion      string       `json:"modVersion"`
	Minecraft       string       `json:"minecraft"`
	ProfileName     string       `json:"profileName"`
	ProfileID       string       `json:"profileId"`
	FabricProfile   string       `json:"fabricProfile"`
	FabricName      string       `json:"fabricName"`
	Language        string       `json:"language"`
	LanguageSetting string       `json:"languageSetting"`
	Theme           string       `json:"theme"`
	Panorama        bool         `json:"panorama"`
	Offline         bool         `json:"offline"`
	Targets         []targetDTO  `json:"targets"`
	Notes           []string     `json:"notes"`
	LauncherRunning string       `json:"launcherRunning"`
	Busy            bool         `json:"busy"`
	Features        []modFeature `json:"features"`
	Presets         []string     `json:"presets"`
	LodDistances    []int        `json:"lodDistances"`
	Themes          []string     `json:"themes"`
	Update          updateState  `json:"update"`
}

// targets returns the detected game folders plus the ones the user added.
func (a *app) targets() ([]target, []string) {
	found, notes := findTargets()
	for _, dir := range a.prefs.CustomDirs {
		known := false
		for i := range found {
			if sameDir(found[i].Dir, dir) {
				known = true
				if !found[i].has(labelManual) {
					found[i].Launchers = append(found[i].Launchers, labelManual)
				}
			}
		}
		if !known {
			found = append(found, target{Dir: dir, Launchers: []string{labelManual}})
		}
	}
	return found, notes
}

// installedState tells whether a game folder has this version of the mod ("current"), another one ("older") or
// none (""), and which version is there. Versions are the folder names of the mod's library
// (libraries/<group>/<artifact>/<version>/); the earliest versions kept the mod in the mods folder instead.
func (a *app) installedState(b *bundle, dir string) (string, string) {
	library := filepath.Join(dir, "libraries", filepath.FromSlash(b.ModLibrary))
	if exists(library) {
		return "current", b.ModVersion
	}
	artifactDir := filepath.Dir(filepath.Dir(library))
	if entries, err := os.ReadDir(artifactDir); err == nil {
		for _, e := range entries {
			if e.IsDir() {
				return "older", e.Name()
			}
		}
	}
	if exists(filepath.Join(dir, "versions", b.ProfileID, b.ProfileID+".json")) || len(oldModJars(b, dir)) > 0 {
		return "older", ""
	}
	return "", ""
}

func (a *app) State() stateDTO {
	b := a.bundleNow()
	update := a.updateCached()
	targets, notes := a.targets()
	dtos := make([]targetDTO, 0, len(targets))
	for _, t := range targets {
		installed, installedVersion := a.installedState(b, t.Dir)
		fabric, fabricVersion := fabricState(b, t.Dir)
		conflicts := conflictingModsIn(t.Dir)
		if conflicts == nil {
			conflicts = []string{}
		}
		dtos = append(dtos, targetDTO{Dir: t.Dir, Launchers: t.Launchers, Installed: installed, Version: installedVersion,
			Fabric: fabric, FabricVersion: fabricVersion, FabricLoader: fabricLoaderProfile(b, t.Dir), Conflicts: conflicts,
			Custom: t.has(labelManual)})
	}
	a.mu.Lock()
	busy := a.busy
	a.mu.Unlock()
	notes = append(append([]string{}, startupNotes...), notes...)
	return stateDTO{
		Version: version, ModVersion: b.ModVersion, Minecraft: b.Vanilla.ID,
		ProfileName: b.ProfileName, ProfileID: b.ProfileID, FabricProfile: b.Fabric.ProfileID, FabricName: b.Fabric.ProfileName,
		Language: language(), LanguageSetting: a.prefs.Language, Theme: a.prefs.Theme,
		Panorama: a.prefs.Panorama, Offline: a.prefs.Offline,
		Targets: dtos, Notes: notes, LauncherRunning: a.runningLauncherCached(), Busy: busy,
		Features: modFeatures, Presets: presets, LodDistances: lodDistances, Themes: themes,
		Update: update,
	}
}

type prefsUpdate struct {
	Language *string `json:"language"`
	Theme    *string `json:"theme"`
	Panorama *bool   `json:"panorama"`
	Offline  *bool   `json:"offline"`
}

type prefsResult struct {
	Language        string `json:"language"`
	LanguageSetting string `json:"languageSetting"`
}

// SetPrefs changes the installer's own settings and answers at once with the resulting language (the window
// applies theme and language itself, without reloading the whole state).
func (a *app) SetPrefs(u prefsUpdate) (prefsResult, error) {
	if u.Language != nil && *u.Language != "auto" && normalizeLanguage(*u.Language) != *u.Language {
		return prefsResult{}, errors.New("unknown language " + *u.Language)
	}
	if u.Theme != nil && !validTheme(*u.Theme) {
		return prefsResult{}, errors.New("unknown theme " + *u.Theme)
	}
	p := a.prefs
	p.mu.Lock()
	if u.Language != nil {
		p.Language = *u.Language
	}
	if u.Theme != nil {
		p.Theme = *u.Theme
	}
	if u.Panorama != nil {
		p.Panorama = *u.Panorama
	}
	if u.Offline != nil {
		p.Offline = *u.Offline
	}
	p.mu.Unlock()
	if u.Language != nil {
		setLanguage(p.resolveLanguage())
	}
	if err := p.save(); err != nil {
		return prefsResult{}, err
	}
	return prefsResult{Language: language(), LanguageSetting: p.Language}, nil
}

// LoadConfig returns the mod settings of a game folder (defaults when it has none yet).
func (a *app) LoadConfig(dir string) (*modConfig, error) {
	b := a.bundleNow()
	return loadModConfig(configFiles(b, dir)[0])
}

// SaveConfig writes the mod settings into the given game folders.
func (a *app) SaveConfig(dirs []string, cfg modConfig) error {
	if len(dirs) == 0 {
		return Terr("err.noTargets")
	}
	if err := cfg.validate(); err != nil {
		return err
	}
	b := a.bundleNow()
	for _, dir := range dirs {
		for _, file := range configFiles(b, dir) {
			if err := cfg.save(file); err != nil {
				return err
			}
		}
	}
	return nil
}

type installRequest struct {
	Dirs []string `json:"dirs"`
	// Modes: "standalone" and/or "fabric".
	Modes  []string   `json:"modes"`
	Config *modConfig `json:"config"`
}

// selectTargets keeps the known targets whose folder was chosen in the window.
func (a *app) selectTargets(dirs []string) []target {
	all, _ := a.targets()
	var chosen []target
	for _, t := range all {
		for _, d := range dirs {
			if sameDir(t.Dir, d) {
				chosen = append(chosen, t)
				break
			}
		}
	}
	return chosen
}

// Install starts the installation in the background; progress arrives through Poll.
func (a *app) Install(req installRequest) error {
	targets := a.selectTargets(req.Dirs)
	if len(targets) == 0 {
		return Terr("err.noTargets")
	}
	if a.runningLauncherCached() != "" {
		return Terr("err.launcherOpen")
	}
	if req.Config != nil {
		if err := req.Config.validate(); err != nil {
			return err
		}
	}
	b := a.bundleNow()
	return a.background("install", func() (*installResult, error) {
		result, err := installAll(b, targets, hasMode(req.Modes, modeStandalone), hasMode(req.Modes, modeFabric), a.prefs.Offline, req.Config)
		if err == nil {
			result.Shortcut = installShortcuts()
		}
		return &result, err
	})
}

func hasMode(modes []string, mode string) bool {
	for _, m := range modes {
		if m == mode {
			return true
		}
	}
	return false
}

// Uninstall removes Forza Optimizer from the given folders in the background.
func (a *app) Uninstall(dirs []string) error {
	targets := a.selectTargets(dirs)
	if len(targets) == 0 {
		return Terr("err.noTargets")
	}
	if a.runningLauncherCached() != "" {
		return Terr("err.launcherOpen")
	}
	b := a.bundleNow()
	return a.background("uninstall", func() (*installResult, error) {
		return nil, uninstallAll(b, targets)
	})
}

// Update downloads the newer release found by the update check and installs it into every folder that has the mod,
// in the modes each folder uses. Folders without the mod get it with their next installation.
func (a *app) Update() error {
	state := a.updateCached()
	if state.Status != "available" {
		return Terr("err.noUpdate")
	}
	if a.runningLauncherCached() != "" {
		return Terr("err.launcherOpen")
	}
	b := a.bundleNow()
	all, _ := a.targets()
	return a.background("update", func() (*installResult, error) {
		out.step(1, 1, T("step.update", state.Latest))
		updated, err := downloadModUpdate(b, state.release)
		if err != nil {
			return nil, err
		}
		a.setBundle(updated)
		a.update.Store(&updateState{Status: "none", Latest: state.Latest, Page: state.Page})
		out.log(T("log.updateReady", state.Latest))
		result := installResult{Conflicts: []string{}, Updated: state.Latest}
		for _, t := range all {
			standalone, _ := a.installedState(b, t.Dir)
			fabric, _ := fabricState(b, t.Dir)
			if standalone == "" && fabric == "" {
				continue
			}
			r, err := installAll(updated, []target{t}, standalone != "", fabric != "", a.prefs.Offline, nil)
			if err != nil {
				return &result, err
			}
			result.UpdatedFolders++
			result.ProfileAdded = result.ProfileAdded || r.ProfileAdded
			result.FabricProfileAdded = result.FabricProfileAdded || r.FabricProfileAdded
			result.LegacyMissingJar = append(result.LegacyMissingJar, r.LegacyMissingJar...)
			for _, c := range r.Conflicts {
				result.Conflicts = appendUnique(result.Conflicts, c)
			}
		}
		return &result, nil
	})
}

func (a *app) background(op string, run func() (*installResult, error)) error {
	a.mu.Lock()
	if a.busy {
		a.mu.Unlock()
		return Terr("err.busy")
	}
	a.busy = true
	a.mu.Unlock()
	go func() {
		out = appReporter{a}
		result, err := run()
		out = consoleReporter{}
		e := event{Type: "done", Op: op, OK: err == nil, Result: result}
		if err != nil {
			e.Error = err.Error()
		}
		a.mu.Lock()
		a.busy = false
		a.events = append(a.events, e)
		a.mu.Unlock()
	}()
	return nil
}

// Poll returns the events since the last call.
func (a *app) Poll() []event {
	a.mu.Lock()
	defer a.mu.Unlock()
	events := a.events
	a.events = nil
	if events == nil {
		events = []event{}
	}
	return events
}

// AddFolder lets the user pick a game folder and remembers it.
func (a *app) AddFolder(title string) (stateDTO, error) {
	dir, err := a.host.pickFolder(title)
	if err != nil || dir == "" {
		return a.State(), err
	}
	dir = filepath.Clean(dir)
	for _, d := range a.prefs.CustomDirs {
		if sameDir(d, dir) {
			return a.State(), nil
		}
	}
	a.prefs.CustomDirs = append(a.prefs.CustomDirs, dir)
	sort.Strings(a.prefs.CustomDirs)
	if err := a.prefs.save(); err != nil {
		return stateDTO{}, err
	}
	return a.State(), nil
}

// RemoveFolder forgets a folder added by the user (nothing is deleted).
func (a *app) RemoveFolder(dir string) (stateDTO, error) {
	kept := a.prefs.CustomDirs[:0]
	for _, d := range a.prefs.CustomDirs {
		if !sameDir(d, dir) {
			kept = append(kept, d)
		}
	}
	a.prefs.CustomDirs = kept
	if err := a.prefs.save(); err != nil {
		return stateDTO{}, err
	}
	return a.State(), nil
}

// OpenFolder shows a game folder in the file manager; only known game folders can be opened.
func (a *app) OpenFolder(dir string) error {
	if len(a.selectTargets([]string{dir})) == 0 {
		return errors.New("not a game folder: " + dir)
	}
	return a.host.openPath(dir)
}

// OpenLink opens one of the installer's own links in the browser.
func (a *app) OpenLink(name string) error {
	links := map[string]string{
		"webview2": "https://go.microsoft.com/fwlink/p/?LinkId=2124703",
		"releases": releasePagePrefix + "latest",
	}
	if page := a.updateCached().Page; page != "" {
		links["release"] = page // checked by latestRelease to be a page of the project's releases
	}
	url, ok := links[name]
	if !ok {
		return errors.New("unknown link " + name)
	}
	return a.host.openPath(url)
}

func (a *app) Minimize()       { a.host.minimize() }
func (a *app) ToggleMaximize() { a.host.toggleMaximize() }
func (a *app) Close()          { a.host.close() }
func (a *app) StartDrag()      { a.host.startDrag() }

// apiMethods maps the names used by ui/app.js to the app's methods.
func (a *app) apiMethods() map[string]any {
	return map[string]any{
		"state":          a.State,
		"setPrefs":       a.SetPrefs,
		"loadConfig":     a.LoadConfig,
		"saveConfig":     a.SaveConfig,
		"install":        a.Install,
		"uninstall":      a.Uninstall,
		"update":         a.Update,
		"poll":           a.Poll,
		"addFolder":      a.AddFolder,
		"removeFolder":   a.RemoveFolder,
		"openFolder":     a.OpenFolder,
		"openLink":       a.OpenLink,
		"minimize":       a.Minimize,
		"toggleMaximize": a.ToggleMaximize,
		"close":          a.Close,
		"startDrag":      a.StartDrag,
	}
}

// assembledPage returns ui/index.html with the styles, scripts and images inlined, so the window needs no files
// and no local web server.
func assembledPage() (string, error) {
	page, err := uiFiles.ReadFile("ui/index.html")
	if err != nil {
		return "", err
	}
	html := string(page)
	for {
		start := strings.Index(html, "{{")
		if start < 0 {
			break
		}
		end := strings.Index(html[start:], "}}")
		if end < 0 {
			return "", errors.New("unterminated placeholder in index.html")
		}
		name := html[start+2 : start+end]
		value, err := inlineAsset(name)
		if err != nil {
			return "", err
		}
		html = html[:start] + value + html[start+end+2:]
	}
	return html, nil
}

func inlineAsset(name string) (string, error) {
	data, err := uiFiles.ReadFile("ui/" + name)
	if err != nil {
		return "", err
	}
	switch strings.ToLower(filepath.Ext(name)) {
	case ".css", ".js", ".svg":
		return string(data), nil
	case ".png":
		return dataURI("image/png", data), nil
	case ".jpg", ".jpeg":
		return dataURI("image/jpeg", data), nil
	case ".woff2":
		return dataURI("font/woff2", data), nil
	default:
		return "", errors.New("cannot inline " + name)
	}
}
