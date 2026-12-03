package main

import (
	"archive/zip"
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"
)

// Updates of the mod come from the GitHub releases of the project: a release is tagged v<major>.<minor>.<patch>
// (v1.0.0, v1.0.1, ...) and carries the mod jar as an asset. A newer jar is downloaded into the installer's own
// folder, checked (size, SHA-256 from GitHub, the jar's own metadata) and then used instead of the embedded mod by
// every installation, in both modes. The loader and the rest of the bundle stay as embedded: a release that needs a
// new loader ships a new installer.

const updateRepo = "nikita-collab-coder/Forza-Optimizer"

// Where releases are looked up and downloaded from (variables only so that the tests can use a local server).
var (
	releasesAPI           = "https://api.github.com/repos/" + updateRepo + "/releases/latest"
	releasePagePrefix     = "https://github.com/" + updateRepo + "/releases/"
	releaseDownloadPrefix = "https://github.com/" + updateRepo + "/releases/download/"
)

const (
	updateJarLimit  = 64 << 20 // the mod is a few MB; anything far larger is not our jar
	modFabricID     = "forza_optimizer"
	modOwnLoaderID  = "optimized"
	updateCheckTime = 20 * time.Second
)

var updateHTTPClient = &http.Client{Timeout: updateCheckTime}

// release is the part of GitHub's release description the installer uses.
type release struct {
	Tag     string         `json:"tag_name"`
	Page    string         `json:"html_url"`
	Draft   bool           `json:"draft"`
	Pre     bool           `json:"prerelease"`
	Assets  []releaseAsset `json:"assets"`
	Version string         `json:"-"`
}

type releaseAsset struct {
	Name string `json:"name"`
	URL  string `json:"browser_download_url"`
	Size int64  `json:"size"`
	// Digest is "sha256:<hex>" (GitHub computes it for every asset uploaded since mid-2025).
	Digest string `json:"digest"`
}

// semver is major.minor.patch; tags may start with "v".
type semver [3]int

func parseVersion(s string) (semver, bool) {
	parts := strings.Split(strings.TrimPrefix(strings.TrimSpace(s), "v"), ".")
	if len(parts) != 3 {
		return semver{}, false
	}
	var v semver
	for i, p := range parts {
		n, err := strconv.Atoi(p)
		if err != nil || n < 0 || p == "" || (len(p) > 1 && p[0] == '0') {
			return semver{}, false
		}
		v[i] = n
	}
	return v, true
}

func (v semver) newerThan(o semver) bool {
	for i := range v {
		if v[i] != o[i] {
			return v[i] > o[i]
		}
	}
	return false
}

func (v semver) String() string { return fmt.Sprintf("%d.%d.%d", v[0], v[1], v[2]) }

// latestRelease asks GitHub for the newest published release. It returns nil (and no error) when the project has
// no release yet.
func latestRelease() (*release, error) {
	req, err := http.NewRequest(http.MethodGet, releasesAPI, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("Accept", "application/vnd.github+json")
	req.Header.Set("User-Agent", "ForzaOptimizer-Installer/"+version)
	resp, err := updateHTTPClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusNotFound {
		return nil, nil
	}
	if resp.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("GitHub: HTTP %d", resp.StatusCode)
	}
	var r release
	if err := json.NewDecoder(io.LimitReader(resp.Body, 4<<20)).Decode(&r); err != nil {
		return nil, Terr("err.releaseJson", err)
	}
	v, ok := parseVersion(r.Tag)
	if !ok || r.Draft || r.Pre {
		return nil, Terr("err.releaseTag", r.Tag)
	}
	r.Version = v.String()
	if !strings.HasPrefix(r.Page, releasePagePrefix) {
		r.Page = releasePagePrefix + "latest"
	}
	return &r, nil
}

// modAsset picks the mod jar of a release: forza-optimizer-<version>.jar, or the only jar if it is named otherwise.
func (r *release) modAsset() (*releaseAsset, error) {
	var jars []*releaseAsset
	for i := range r.Assets {
		a := &r.Assets[i]
		if a.Name == fabricJarPrefix+r.Version+".jar" {
			return a, nil
		}
		if strings.HasSuffix(strings.ToLower(a.Name), ".jar") {
			jars = append(jars, a)
		}
	}
	if len(jars) == 1 {
		return jars[0], nil
	}
	return nil, Terr("err.releaseNoJar", r.Tag)
}

// downloadModUpdate fetches and checks the release's mod jar, keeps it in the updates folder and returns the bundle
// that installs it.
func downloadModUpdate(b *bundle, r *release) (*bundle, error) {
	asset, err := r.modAsset()
	if err != nil {
		return nil, err
	}
	if !strings.HasPrefix(asset.URL, releaseDownloadPrefix) {
		return nil, Terr("err.releaseUrl", asset.URL)
	}
	if asset.Size <= 0 || asset.Size > updateJarLimit {
		return nil, Terr("err.releaseSize", asset.Name, asset.Size)
	}
	data, err := fetchAsset(asset)
	if err != nil {
		return nil, err
	}
	updated, err := withModUpdate(b, r.Version, data)
	if err != nil {
		return nil, err
	}
	path := filepath.Join(updatesDir(), fabricJarPrefix+r.Version+".jar")
	if err := writeFileAtomic(path, data); err != nil {
		return nil, Terr("err.write", path, err)
	}
	removeStaleUpdates(r.Version)
	return updated, nil
}

// fetchAsset downloads a release asset into memory, checking its size and (when GitHub gives it) SHA-256.
func fetchAsset(asset *releaseAsset) ([]byte, error) {
	req, err := http.NewRequest(http.MethodGet, asset.URL, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", "ForzaOptimizer-Installer/"+version)
	resp, err := httpClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	out.log(T("log.download", asset.Name))
	var buf bytes.Buffer
	progress := &progressWriter{label: asset.Name, total: asset.Size}
	if _, err := io.Copy(io.MultiWriter(&buf, progress), io.LimitReader(resp.Body, updateJarLimit+1)); err != nil {
		return nil, err
	}
	data := buf.Bytes()
	if int64(len(data)) != asset.Size {
		return nil, Terr("err.releaseSize", asset.Name, len(data))
	}
	if want, ok := strings.CutPrefix(asset.Digest, "sha256:"); ok {
		sum := sha256.Sum256(data)
		if got := hex.EncodeToString(sum[:]); !strings.EqualFold(got, want) {
			return nil, Terr("err.checksum", got, want)
		}
	}
	return data, nil
}

// modMetadata reads the id, version and required Minecraft version from one of the jar's mod descriptions.
func modMetadata(jar *zip.Reader, name string) (id, ver, minecraft string, err error) {
	f, err := jar.Open(name)
	if err != nil {
		return "", "", "", Terr("err.updateJar", name)
	}
	defer f.Close()
	data, err := io.ReadAll(io.LimitReader(f, 1<<20))
	if err != nil {
		return "", "", "", err
	}
	var meta struct {
		ID      string         `json:"id"`
		Version string         `json:"version"`
		Depends map[string]any `json:"depends"`
	}
	if err := json.Unmarshal(data, &meta); err != nil {
		return "", "", "", Terr("err.updateJar", name)
	}
	if mc, ok := meta.Depends["minecraft"].(string); ok {
		minecraft = mc
	}
	return meta.ID, meta.Version, minecraft, nil
}

// checkModJar makes sure data is the Forza Optimizer jar of the given version, for this installer's Minecraft.
func checkModJar(data []byte, ver, minecraft string) error {
	jar, err := zip.NewReader(bytes.NewReader(data), int64(len(data)))
	if err != nil {
		return Terr("err.updateJar", err)
	}
	for _, d := range []struct{ file, id string }{{"fabric.mod.json", modFabricID}, {"optimized.mod.json", modOwnLoaderID}} {
		id, v, mc, err := modMetadata(jar, d.file)
		if err != nil {
			return err
		}
		if id != d.id || v != ver {
			return Terr("err.updateMismatch", d.file, id, v, d.id, ver)
		}
		if mc != "" && mc != minecraft {
			return Terr("err.updateMinecraft", ver, mc, minecraft)
		}
	}
	return nil
}

// withModUpdate returns a copy of the bundle that installs the given mod jar instead of the embedded one: the mod
// library moves to the new version's Maven path, the profile's version JSON names it, and the Fabric option uses
// forza-optimizer-<version>.jar.
func withModUpdate(b *bundle, ver string, data []byte) (*bundle, error) {
	if err := checkModJar(data, ver, b.Vanilla.ID); err != nil {
		return nil, err
	}
	lib, err := parseLibraryPath(b.ModLibrary)
	if err != nil {
		return nil, err
	}
	newLib := lib.withVersion(ver)
	versionJSON := "versions/" + b.ProfileID + "/" + b.ProfileID + ".json"

	u := *b
	u.Files = make([]bundleFile, len(b.Files))
	copy(u.Files, b.Files)
	replaced := 0
	for i := range u.Files {
		f := &u.Files[i]
		switch f.Path {
		case "libraries/" + b.ModLibrary:
			*f = bundleFile{Path: "libraries/" + newLib.path(), SHA1: sha1Hex(data), Size: int64(len(data)), data: data}
			replaced++
		case versionJSON:
			original, err := readBundleFile(*f)
			if err != nil {
				return nil, err
			}
			rewritten, err := renameLibrary(original, lib.coordinate(), newLib.coordinate())
			if err != nil {
				return nil, err
			}
			*f = bundleFile{Path: f.Path, SHA1: sha1Hex(rewritten), Size: int64(len(rewritten)), data: rewritten}
			replaced++
		}
	}
	if replaced != 2 {
		return nil, Terr("bundle.incomplete")
	}
	u.ModLibrary = newLib.path()
	u.ModVersion = ver
	u.Fabric.ModJarName = fabricJarPrefix + ver + ".jar"
	return &u, nil
}

// mavenLibrary is a library path libraries/<group as folders>/<artifact>/<version>/<artifact>-<version>.jar.
type mavenLibrary struct {
	group    []string
	artifact string
	version  string
}

func parseLibraryPath(path string) (mavenLibrary, error) {
	parts := strings.Split(path, "/")
	n := len(parts)
	if n < 4 || parts[n-1] != parts[n-3]+"-"+parts[n-2]+".jar" {
		return mavenLibrary{}, Terr("bundle.incomplete")
	}
	return mavenLibrary{group: parts[:n-3], artifact: parts[n-3], version: parts[n-2]}, nil
}

func (l mavenLibrary) withVersion(v string) mavenLibrary {
	l.version = v
	return l
}

func (l mavenLibrary) path() string {
	return strings.Join(l.group, "/") + "/" + l.artifact + "/" + l.version + "/" + l.artifact + "-" + l.version + ".jar"
}

func (l mavenLibrary) coordinate() string {
	return strings.Join(l.group, ".") + ":" + l.artifact + ":" + l.version
}

// renameLibrary changes the name of one library entry in a version JSON (exactly one entry must have the old name).
func renameLibrary(versionJSON []byte, from, to string) ([]byte, error) {
	root := map[string]json.RawMessage{}
	if err := decodeNumbers(versionJSON, &root); err != nil {
		return nil, err
	}
	var libraries []map[string]json.RawMessage
	if err := decodeNumbers(root["libraries"], &libraries); err != nil {
		return nil, err
	}
	fromJSON, _ := json.Marshal(from)
	toJSON, _ := json.Marshal(to)
	found := 0
	for _, library := range libraries {
		if bytes.Equal(library["name"], fromJSON) {
			library["name"] = toJSON
			found++
		}
	}
	if found != 1 {
		return nil, Terr("bundle.incomplete")
	}
	raw, err := json.Marshal(libraries)
	if err != nil {
		return nil, err
	}
	root["libraries"] = raw
	return json.MarshalIndent(root, "", "  ")
}

// updatesDir is where downloaded mod jars are kept, next to the installer's settings.
func updatesDir() string {
	return filepath.Join(filepath.Dir(prefsPath()), "updates")
}

// withDownloadedUpdate returns the bundle with the newest downloaded mod jar that is newer than the embedded mod,
// or the bundle itself when there is none. Jars that are not newer (a newer installer embeds them) are removed.
func withDownloadedUpdate(b *bundle) (*bundle, error) {
	embedded, ok := parseVersion(b.ModVersion)
	if !ok {
		return b, nil
	}
	jars, _ := filepath.Glob(filepath.Join(updatesDir(), fabricJarPrefix+"*.jar"))
	var best semver
	bestPath := ""
	for _, jar := range jars {
		v, ok := parseVersion(strings.TrimSuffix(strings.TrimPrefix(filepath.Base(jar), fabricJarPrefix), ".jar"))
		if !ok || !v.newerThan(embedded) {
			if err := os.Remove(jar); err != nil {
				return b, err
			}
			continue
		}
		if bestPath == "" || v.newerThan(best) {
			best, bestPath = v, jar
		}
	}
	if bestPath == "" {
		return b, nil
	}
	data, err := os.ReadFile(bestPath)
	if err != nil {
		return b, err
	}
	updated, err := withModUpdate(b, best.String(), data)
	if err != nil {
		// a damaged or foreign file: forget it, the update can simply be downloaded again
		return b, errors.Join(err, os.Remove(bestPath))
	}
	return updated, nil
}

// removeStaleUpdates deletes downloaded jars other than the given version.
func removeStaleUpdates(keep string) {
	jars, _ := filepath.Glob(filepath.Join(updatesDir(), fabricJarPrefix+"*.jar"))
	for _, jar := range jars {
		if filepath.Base(jar) != fabricJarPrefix+keep+".jar" {
			if err := os.Remove(jar); err != nil {
				out.log(err.Error())
			}
		}
	}
}

// updateState is what the window shows about updates.
type updateState struct {
	// Status: "checking", "none" (up to date or no release), "available", "error".
	Status  string `json:"status"`
	Latest  string `json:"latest,omitempty"`
	Page    string `json:"page,omitempty"`
	Error   string `json:"error,omitempty"`
	release *release
}

// checkForUpdate compares the latest release with the mod the installer would install.
func checkForUpdate(current string) updateState {
	r, err := latestRelease()
	if err != nil {
		return updateState{Status: "error", Error: err.Error()}
	}
	if r == nil {
		return updateState{Status: "none"}
	}
	have, ok := parseVersion(current)
	latest, _ := parseVersion(r.Version)
	if ok && latest.newerThan(have) {
		return updateState{Status: "available", Latest: r.Version, Page: r.Page, release: r}
	}
	return updateState{Status: "none", Latest: r.Version, Page: r.Page}
}
