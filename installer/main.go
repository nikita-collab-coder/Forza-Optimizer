// Command installer installs Forza Optimizer (the Optimized loader profile and mod) into the official Minecraft
// launcher and Legacy Launcher. Without arguments it opens its window; the flags run it in a console.
package main

import (
	"bufio"
	"flag"
	"fmt"
	"os"
	"path/filepath"
	"strings"
)

// version is set at build time (-ldflags "-X main.version=...").
var version = "dev"

func main() {
	dirFlag := flag.String("dir", "", "Minecraft game folder (default: the folders of the detected launchers)")
	yes := flag.Bool("yes", false, "do not ask questions or wait for Enter at the end")
	remove := flag.Bool("uninstall", false, "remove Forza Optimizer")
	offline := flag.Bool("offline", false, "do not download Minecraft (the launcher will)")
	update := flag.Bool("update", false, "download the newest Forza Optimizer release from GitHub before installing")
	flag.Bool("console", false, "install in the console instead of the window")
	uiDev := flag.String("ui-dev", "", "serve the window to a browser on this address (development)")
	flag.Parse()

	p := loadPrefs()
	setLanguage(p.resolveLanguage())
	p.warmLanguageCache()

	b, err := loadBundle()
	if err != nil {
		attachConsole()
		os.Exit(fail(T("bundle.broken", err)))
	}
	if b, err = withDownloadedUpdate(b); err != nil {
		startupNotes = append(startupNotes, T("note.updateDropped", err))
	}

	if *uiDev != "" {
		if err := serveDev(&app{b: b, prefs: p, host: devHost{}}, *uiDev); err != nil {
			fmt.Println(err)
			os.Exit(1)
		}
		return
	}
	if flag.NFlag() == 0 && runWindow(b, p) {
		return
	}

	attachConsole()
	setupConsole()
	code := run(b, *dirFlag, *yes, *remove, *offline, *update)
	if !*yes {
		fmt.Print(T("cli.pressEnter"))
		bufio.NewReader(os.Stdin).ReadString('\n')
	}
	os.Exit(code)
}

// startupNotes are problems found before the window or the console run starts (shown with the folder notes).
var startupNotes []string

func run(b *bundle, dirFlag string, yes, remove, offline, update bool) int {
	for _, note := range startupNotes {
		fmt.Println(note)
	}
	if update && !remove {
		state := checkForUpdate(b.ModVersion)
		switch state.Status {
		case "error":
			return fail(state.Error)
		case "available":
			fmt.Println(T("cli.updateFound", state.Latest))
			updated, err := downloadModUpdate(b, state.release)
			if err != nil {
				return fail(err.Error())
			}
			b = updated
		default:
			fmt.Println(T("cli.upToDate", b.ModVersion))
		}
	}
	fmt.Println(T("cli.title", b.ModVersion, b.Vanilla.ID))
	fmt.Println(T("cli.supported"))
	fmt.Println()

	targets, code := chooseTargets(dirFlag, yes)
	if targets == nil {
		return code
	}
	fmt.Println(T("cli.targets"))
	for _, t := range targets {
		fmt.Printf("  • %s  (%s)\n", t.Dir, strings.Join(t.launcherNames(), ", "))
	}
	fmt.Println()

	if !waitForLauncherClosed(yes) {
		return fail(T("cli.launcherStillOpen"))
	}

	if remove {
		if err := uninstallAll(b, targets); err != nil {
			return fail(T("cli.removeFailed"))
		}
		fmt.Println("\n" + T("cli.removed"))
		return 0
	}

	result, err := installAll(b, targets, true, false, offline, nil)
	if err != nil {
		return fail(err.Error())
	}
	installShortcuts()
	fmt.Println()
	fmt.Println(T("cli.done"))
	if result.ProfileAdded {
		fmt.Println("  " + T("cli.official", b.ProfileName))
	}
	fmt.Println("  " + T("cli.legacy", b.ProfileID))
	if len(result.LegacyMissingJar) > 0 {
		fmt.Println("\n" + T("cli.legacyMissing", strings.Join(result.LegacyMissingJar, ", "), b.Vanilla.ID))
	}
	fmt.Println("\n" + T("cli.uninstallHint", quote(filepath.Base(os.Args[0]))))
	return 0
}

// chooseTargets decides where to install: the -dir folder, every folder used by a detected launcher, or a folder
// the user types in. Returns nil and an exit code when nothing can be used.
func chooseTargets(dirFlag string, yes bool) ([]target, int) {
	if dirFlag != "" {
		dir, err := filepath.Abs(cleanUserPath(dirFlag))
		if err != nil {
			return nil, fail(T("cli.badPath", dirFlag, err))
		}
		if err := os.MkdirAll(dir, 0o755); err != nil {
			return nil, fail(T("cli.mkdir", dir, err))
		}
		return []target{{Dir: dir, Launchers: []string{labelManual}}}, 0
	}
	targets, notes := findTargets()
	for _, note := range notes {
		fmt.Println(note)
	}
	if len(targets) > 0 {
		return targets, 0
	}
	if yes {
		return nil, fail(T("cli.notFoundYes", defaultMinecraftDir(), filepath.Base(os.Args[0])))
	}
	fmt.Println(T("cli.notFound", defaultMinecraftDir()))
	fmt.Println(T("cli.notFoundHint"))
	fmt.Print(T("cli.askPath"))
	line, _ := bufio.NewReader(os.Stdin).ReadString('\n')
	if strings.TrimSpace(line) == "" {
		return nil, fail(T("cli.cancelled"))
	}
	dir, err := filepath.Abs(cleanUserPath(line))
	if err != nil || !isDir(dir) {
		return nil, fail(T("cli.noFolder", strings.TrimSpace(line)))
	}
	return []target{{Dir: dir, Launchers: []string{labelManual}}}, 0
}

func waitForLauncherClosed(yes bool) bool {
	for attempt := 0; ; attempt++ {
		name := runningLauncher()
		if name == "" {
			return true
		}
		if yes || attempt >= 3 {
			return false
		}
		fmt.Println(T("cli.launcherOpen", name))
		fmt.Print(T("cli.closeLauncher"))
		line, _ := bufio.NewReader(os.Stdin).ReadString('\n')
		if strings.TrimSpace(strings.ToLower(line)) == "q" {
			return false
		}
	}
}

func fail(message string) int {
	fmt.Println("\n" + T("cli.error") + message)
	return 1
}
