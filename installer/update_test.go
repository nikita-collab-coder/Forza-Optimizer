package main

import (
	"archive/zip"
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestParseVersion(t *testing.T) {
	for _, tc := range []struct {
		in string
		ok bool
	}{{"v1.0.0", true}, {"1.2.30", true}, {"v1.0", false}, {"v1.0.0-beta", false}, {"v01.0.0", false}, {"dev", false}} {
		if _, ok := parseVersion(tc.in); ok != tc.ok {
			t.Errorf("parseVersion(%q) ok = %v", tc.in, ok)
		}
	}
	a, _ := parseVersion("v1.0.10")
	b, _ := parseVersion("v1.0.9")
	if !a.newerThan(b) || b.newerThan(a) || a.newerThan(a) {
		t.Error("version order is wrong")
	}
}

// testModJar builds a jar with both mod descriptions.
func testModJar(t *testing.T, ver, minecraft string) []byte {
	t.Helper()
	var buf bytes.Buffer
	w := zip.NewWriter(&buf)
	files := map[string]any{
		"fabric.mod.json":    map[string]any{"id": modFabricID, "version": ver, "depends": map[string]any{"minecraft": minecraft}},
		"optimized.mod.json": map[string]any{"id": modOwnLoaderID, "version": ver},
	}
	for name, content := range files {
		f, err := w.Create(name)
		if err != nil {
			t.Fatal(err)
		}
		if err := json.NewEncoder(f).Encode(content); err != nil {
			t.Fatal(err)
		}
	}
	if err := w.Close(); err != nil {
		t.Fatal(err)
	}
	return buf.Bytes()
}

// testRelease serves a GitHub-like latest release with the given jar and points the installer at it.
func testRelease(t *testing.T, tag string, jar []byte, digest string) {
	t.Helper()
	mux := http.NewServeMux()
	server := httptest.NewServer(mux)
	t.Cleanup(server.Close)
	ver := strings.TrimPrefix(tag, "v")
	mux.HandleFunc("/repos/latest", func(w http.ResponseWriter, r *http.Request) {
		if ua := r.Header.Get("User-Agent"); !strings.HasPrefix(ua, "ForzaOptimizer-Installer/") {
			t.Errorf("User-Agent %q", ua)
		}
		json.NewEncoder(w).Encode(map[string]any{
			"tag_name": tag, "html_url": server.URL + "/releases/tag/" + tag,
			"assets": []map[string]any{
				{"name": "notes.txt", "browser_download_url": server.URL + "/releases/download/notes.txt", "size": 1},
				{"name": fabricJarPrefix + ver + ".jar", "browser_download_url": server.URL + "/releases/download/" + tag + "/mod.jar",
					"size": len(jar), "digest": digest},
			},
		})
	})
	mux.HandleFunc("/releases/download/"+tag+"/mod.jar", func(w http.ResponseWriter, r *http.Request) { w.Write(jar) })
	setReleaseURLs(t, server.URL+"/repos/latest", server.URL+"/releases/", server.URL+"/releases/download/")
}

func setReleaseURLs(t *testing.T, api, page, download string) {
	oldAPI, oldPage, oldDownload := releasesAPI, releasePagePrefix, releaseDownloadPrefix
	releasesAPI, releasePagePrefix, releaseDownloadPrefix = api, page, download
	t.Cleanup(func() { releasesAPI, releasePagePrefix, releaseDownloadPrefix = oldAPI, oldPage, oldDownload })
}

func sha256Digest(data []byte) string {
	sum := sha256.Sum256(data)
	return "sha256:" + hex.EncodeToString(sum[:])
}

// nextVersion is one patch above the embedded mod, so the tests keep working when the project version moves.
func nextVersion(t *testing.T, b *bundle) string {
	v, ok := parseVersion(b.ModVersion)
	if !ok {
		t.Fatalf("embedded mod version %q", b.ModVersion)
	}
	v[2]++
	return v.String()
}

func isolateConfig(t *testing.T) {
	dir := t.TempDir()
	t.Setenv("XDG_CONFIG_HOME", dir)
	t.Setenv("HOME", dir)
}

func TestNoReleaseYet(t *testing.T) {
	server := httptest.NewServer(http.NotFoundHandler())
	defer server.Close()
	setReleaseURLs(t, server.URL, server.URL+"/", server.URL+"/")
	if state := checkForUpdate("1.0.0"); state.Status != "none" || state.Latest != "" {
		t.Fatalf("state %+v", state)
	}
}

func TestUpdateDownloadsAndInstallsBothModes(t *testing.T) {
	isolateConfig(t)
	b, err := loadBundle()
	if err != nil {
		t.Fatal(err)
	}
	ver := nextVersion(t, b)
	jar := testModJar(t, ver, b.Vanilla.ID)
	testRelease(t, "v"+ver, jar, sha256Digest(jar))

	state := checkForUpdate(b.ModVersion)
	if state.Status != "available" || state.Latest != ver {
		t.Fatalf("state %+v", state)
	}
	if state := checkForUpdate(ver); state.Status != "none" {
		t.Fatalf("same version offered as an update: %+v", state)
	}

	game := t.TempDir()
	if err := installFiles(b, game); err != nil { // the embedded version is installed first
		t.Fatal(err)
	}
	if _, err := installFabric(b, game, nil); err != nil {
		t.Fatal(err)
	}

	updated, err := downloadModUpdate(b, state.release)
	if err != nil {
		t.Fatal(err)
	}
	if updated.ModVersion != ver || b.ModVersion == ver {
		t.Fatalf("versions: updated %s, embedded %s", updated.ModVersion, b.ModVersion)
	}
	if err := installFiles(updated, game); err != nil {
		t.Fatal(err)
	}
	if _, err := installFabric(updated, game, nil); err != nil {
		t.Fatal(err)
	}

	library := filepath.Join(game, "libraries", "dev", "optimized", "optimized", ver, "optimized-"+ver+".jar")
	if data, err := os.ReadFile(library); err != nil || !bytes.Equal(data, jar) {
		t.Fatalf("library %s: %v", library, err)
	}
	if exists(filepath.Join(game, "libraries", filepath.FromSlash(b.ModLibrary))) {
		t.Error("the embedded mod library was not replaced")
	}
	versionJSON, err := os.ReadFile(filepath.Join(game, "versions", b.ProfileID, b.ProfileID+".json"))
	if err != nil {
		t.Fatal(err)
	}
	if !bytes.Contains(versionJSON, []byte(`"dev.optimized:optimized:`+ver+`"`)) ||
		bytes.Contains(versionJSON, []byte(`"dev.optimized:optimized:`+b.ModVersion+`"`)) {
		t.Errorf("version JSON does not name the update:\n%s", versionJSON)
	}
	if !bytes.Contains(versionJSON, []byte(`"dev.optimized:optimized-loader:`)) {
		t.Error("the loader library was lost")
	}
	jars := fabricModJars(game)
	if len(jars) != 1 || filepath.Base(jars[0]) != fabricJarPrefix+ver+".jar" {
		t.Errorf("Fabric mods: %v", jars)
	}

	// the next start of the installer picks the downloaded jar up again
	again, err := withDownloadedUpdate(b)
	if err != nil || again.ModVersion != ver {
		t.Fatalf("withDownloadedUpdate: %v, %v", again.ModVersion, err)
	}
}

func TestUpdateRejectsBadDownloads(t *testing.T) {
	isolateConfig(t)
	b, err := loadBundle()
	if err != nil {
		t.Fatal(err)
	}
	ver := nextVersion(t, b)
	good := testModJar(t, ver, b.Vanilla.ID)
	for name, tc := range map[string]struct {
		jar    []byte
		digest string
		want   string
	}{
		"digest":          {good, sha256Digest([]byte("other")), "checksum"},
		"wrong version":   {testModJar(t, "9.9.9", b.Vanilla.ID), "", "does not match"},
		"wrong minecraft": {testModJar(t, ver, "1.0"), "", "Minecraft 1.0"},
		"not a jar":       {[]byte("not a zip"), "", "not the Forza Optimizer mod"},
	} {
		t.Run(name, func(t *testing.T) {
			testRelease(t, "v"+ver, tc.jar, tc.digest)
			state := checkForUpdate(b.ModVersion)
			if state.Status != "available" {
				t.Fatalf("state %+v", state)
			}
			_, err := downloadModUpdate(b, state.release)
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("error %v, want %q", err, tc.want)
			}
			if jars, _ := filepath.Glob(filepath.Join(updatesDir(), "*.jar")); len(jars) != 0 {
				t.Errorf("a rejected download was kept: %v", jars)
			}
		})
	}
}

func TestDownloadedUpdatesAreCleanedUp(t *testing.T) {
	isolateConfig(t)
	b, err := loadBundle()
	if err != nil {
		t.Fatal(err)
	}
	ver := nextVersion(t, b)
	dir := updatesDir()
	for name, data := range map[string][]byte{
		fabricJarPrefix + b.ModVersion + ".jar": testModJar(t, b.ModVersion, b.Vanilla.ID), // not newer: removed
		fabricJarPrefix + ver + ".jar":          testModJar(t, ver, b.Vanilla.ID),
	} {
		if err := writeFileAtomic(filepath.Join(dir, name), data); err != nil {
			t.Fatal(err)
		}
	}
	updated, err := withDownloadedUpdate(b)
	if err != nil || updated.ModVersion != ver {
		t.Fatalf("withDownloadedUpdate: %v, %v", updated.ModVersion, err)
	}
	if exists(filepath.Join(dir, fabricJarPrefix+b.ModVersion+".jar")) {
		t.Error("an update that is not newer than the embedded mod was kept")
	}

	// a damaged file is dropped and the embedded mod is used
	if err := os.WriteFile(filepath.Join(dir, fabricJarPrefix+ver+".jar"), []byte("broken"), 0o644); err != nil {
		t.Fatal(err)
	}
	same, err := withDownloadedUpdate(b)
	if err == nil || same != b || exists(filepath.Join(dir, fabricJarPrefix+ver+".jar")) {
		t.Fatalf("damaged update: err %v, bundle kept %v", err, same == b)
	}
}
