package main

import (
	"crypto/sha1"
	"embed"
	"encoding/hex"
	"encoding/json"
	"io/fs"
)

// The launcher bundle produced by the Gradle task `launcherBundle` is copied next to the sources at build time.
//
//go:embed all:bundle
var bundleFS embed.FS

type bundleFile struct {
	Path string `json:"path"`
	SHA1 string `json:"sha1"`
	Size int64  `json:"size"`
	// data replaces the embedded file (a downloaded mod update and the version JSON naming it).
	data []byte
}

type bundle struct {
	BundleVersion string `json:"bundleVersion"`
	ProfileID     string `json:"profileId"`
	ProfileName   string `json:"profileName"`
	ModsDirectory string `json:"modsDirectory"`
	// Family is the Legacy Launcher "Subfolders" group: with that option the game runs in home/<family>.
	Family        string `json:"family"`
	LoaderLibrary string `json:"loaderLibrary"`
	ModLibrary    string `json:"modLibrary"`
	Vanilla       struct {
		ID   string `json:"id"`
		URL  string `json:"url"`
		SHA1 string `json:"sha1"`
	} `json:"vanilla"`
	Files  []bundleFile `json:"files"`
	Fabric fabricInfo   `json:"fabric"`
	// ModVersion is the version of the mod that gets installed: the embedded one or a downloaded update.
	ModVersion string `json:"-"`
}

// fabricInfo describes the "Fabric Mod" option: the Fabric Loader launcher profile shipped in the bundle (installed
// when the game folder has no Fabric Loader for this Minecraft version) and the mod jar's name in the mods folder.
type fabricInfo struct {
	LoaderVersion string `json:"loaderVersion"`
	ProfileID     string `json:"profileId"`
	ProfilePath   string `json:"profilePath"`
	ProfileSHA1   string `json:"profileSha1"`
	ProfileName   string `json:"profileName"`
	ModJarName    string `json:"modJarName"`
}

func loadBundle() (*bundle, error) {
	data, err := fs.ReadFile(bundleFS, "bundle/bundle.json")
	if err != nil {
		return nil, Terr("bundle.missing", err)
	}
	var b bundle
	if err := json.Unmarshal(data, &b); err != nil {
		return nil, Terr("bundle.corrupt", err)
	}
	if b.ProfileID == "" || b.Vanilla.ID == "" || b.LoaderLibrary == "" || b.ModLibrary == "" || len(b.Files) == 0 ||
		b.Fabric.ProfileID == "" || b.Fabric.ModJarName == "" {
		return nil, Terr("bundle.incomplete")
	}
	lib, err := parseLibraryPath(b.ModLibrary)
	if err != nil {
		return nil, err
	}
	b.ModVersion = lib.version
	return &b, nil
}

// readBundleFile returns an embedded file after checking it against the manifest.
func readBundleFile(f bundleFile) ([]byte, error) {
	data := f.data
	if data == nil {
		var err error
		if data, err = fs.ReadFile(bundleFS, "bundle/"+f.Path); err != nil {
			return nil, err
		}
	}
	if sum := sha1Hex(data); sum != f.SHA1 || int64(len(data)) != f.Size {
		return nil, Terr("bundle.fileCorrupt", f.Path, sum, f.SHA1)
	}
	return data, nil
}

// readBundlePath returns an embedded file listed in the manifest by its path.
func readBundlePath(b *bundle, path string) ([]byte, error) {
	for _, f := range b.Files {
		if f.Path == path {
			return readBundleFile(f)
		}
	}
	return nil, Terr("bundle.incomplete")
}

// readFabricProfile returns the bundled Fabric Loader profile after checking its SHA-1.
func readFabricProfile(b *bundle) ([]byte, error) {
	data, err := fs.ReadFile(bundleFS, "bundle/"+b.Fabric.ProfilePath)
	if err != nil {
		return nil, err
	}
	if sum := sha1Hex(data); sum != b.Fabric.ProfileSHA1 {
		return nil, Terr("bundle.fileCorrupt", b.Fabric.ProfilePath, sum, b.Fabric.ProfileSHA1)
	}
	return data, nil
}

func sha1Hex(data []byte) string {
	sum := sha1.Sum(data)
	return hex.EncodeToString(sum[:])
}
