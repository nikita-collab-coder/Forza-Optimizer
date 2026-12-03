package main

import (
	"archive/zip"
	"encoding/json"
	"io"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"time"
)

// The "Fabric Mod" option: the same mod jar as a Fabric mod in <game folder>/mods, plus the Fabric Loader profile
// when the folder has none for this Minecraft version, plus an official launcher installation using it.

const (
	fabricModsDir     = "mods"
	fabricJarPrefix   = "forza-optimizer-"
	fabricProfileKey  = "forza-optimizer-fabric"
	fabricVersionGlob = "fabric-loader-*-"
)

// conflictingFabricMods are the Fabric mod ids the mod gives way to (dev.optimized.mod.compat.ModCompat; the test
// checks both lists match): with one of them installed, some features turn themselves off.
var conflictingFabricMods = []string{
	"sodium", "iris", "embeddium", "nvidium", "voxy", "distanthorizons", "entityculling", "moreculling",
	"enhancedblockentities", "immediatelyfast", "lithium", "alternate_current", "ferritecore", "modernfix", "dynamic_fps",
	"c2me", "moonrise",
}

// fabricState tells whether a folder has this version of the Fabric mod ("current"), another one ("older") or
// none, and which version.
func fabricState(b *bundle, dir string) (string, string) {
	if exists(filepath.Join(dir, fabricModsDir, b.Fabric.ModJarName)) {
		return "current", b.BundleVersion
	}
	for _, jar := range fabricModJars(dir) {
		name := strings.TrimSuffix(strings.TrimPrefix(filepath.Base(jar), fabricJarPrefix), ".jar")
		return "older", name
	}
	return "", ""
}

func fabricModJars(dir string) []string {
	jars, _ := filepath.Glob(filepath.Join(dir, fabricModsDir, fabricJarPrefix+"*.jar"))
	return jars
}

// fabricLoaderProfile returns the id of a Fabric Loader profile for this Minecraft version already in the folder
// (the bundled one if present), or "".
func fabricLoaderProfile(b *bundle, dir string) string {
	if exists(filepath.Join(dir, "versions", b.Fabric.ProfileID, b.Fabric.ProfileID+".json")) {
		return b.Fabric.ProfileID
	}
	found, _ := filepath.Glob(filepath.Join(dir, "versions", fabricVersionGlob+b.Vanilla.ID, "*.json"))
	sort.Strings(found)
	for _, f := range found {
		id := filepath.Base(filepath.Dir(f))
		if filepath.Base(f) == id+".json" {
			return id
		}
	}
	return ""
}

// installFabric installs the Fabric option into one folder. vanilla (may be nil) is the verified vanilla game, used
// to give the Fabric profile its own jar, which Legacy Launcher needs to list it. Returns the launcher profile id used.
func installFabric(b *bundle, dir string, vanilla *vanillaSource) (string, error) {
	loader := fabricLoaderProfile(b, dir)
	if loader == "" {
		data, err := readFabricProfile(b)
		if err != nil {
			return "", err
		}
		loader = b.Fabric.ProfileID
		target := filepath.Join(dir, "versions", loader, loader+".json")
		if err := writeFileAtomic(target, data); err != nil {
			return "", Terr("err.write", target, err)
		}
		out.log(T("log.fabricLoader", b.Fabric.LoaderVersion))
	} else {
		out.log(T("log.fabricLoaderPresent", loader))
	}
	if vanilla != nil {
		jar := filepath.Join(dir, "versions", loader, loader+".jar")
		if sum, err := fileSHA1(jar); err != nil {
			return "", err
		} else if sum != vanilla.jarSHA1 {
			if err := copyVerified(vanilla.jarPath, jar, vanilla.jarSHA1); err != nil {
				return "", err
			}
		}
	}

	for _, jar := range fabricModJars(dir) {
		if filepath.Base(jar) != b.Fabric.ModJarName {
			if err := os.Remove(jar); err != nil {
				return "", Terr("err.removeOld", jar, err)
			}
			out.log(T("log.oldMod", filepath.Base(jar)))
		}
	}
	data, err := readBundlePath(b, "libraries/"+b.ModLibrary)
	if err != nil {
		return "", err
	}
	modJar := filepath.Join(dir, fabricModsDir, b.Fabric.ModJarName)
	if err := writeFileAtomic(modJar, data); err != nil {
		return "", Terr("err.write", modJar, err)
	}
	out.log(T("log.fabricMod", filepath.Join(fabricModsDir, b.Fabric.ModJarName)))
	return loader, nil
}

// registerFabricProfile adds the "Forza Optimizer (Fabric)" installation to the official launcher's profile files.
func registerFabricProfile(b *bundle, dir, loader string) (int, error) {
	updated := 0
	for _, name := range profileFiles {
		file := filepath.Join(dir, name)
		if !exists(file) {
			continue
		}
		if err := editProfiles(file, func(profiles map[string]json.RawMessage) error {
			entry := map[string]any{}
			if raw, ok := profiles[fabricProfileKey]; ok {
				if err := decodeNumbers(raw, &entry); err != nil {
					return err
				}
			}
			now := time.Now().UTC().Format("2006-01-02T15:04:05.000Z")
			if _, ok := entry["created"]; !ok {
				entry["created"] = now
			}
			entry["name"] = b.Fabric.ProfileName
			entry["type"] = "custom"
			entry["lastVersionId"] = loader
			entry["icon"] = "Furnace"
			entry["lastUsed"] = now
			setDefaultJavaArgs(entry)
			raw, err := json.Marshal(entry)
			if err != nil {
				return err
			}
			profiles[fabricProfileKey] = raw
			return nil
		}); err != nil {
			return updated, err
		}
		updated++
	}
	return updated, nil
}

// uninstallFabric removes the mod jar and our launcher installation; Fabric Loader stays (other mods use it).
func uninstallFabric(dir string) error {
	for _, jar := range fabricModJars(dir) {
		if err := os.Remove(jar); err != nil {
			return err
		}
	}
	for _, name := range profileFiles {
		file := filepath.Join(dir, name)
		if !exists(file) {
			continue
		}
		if err := editProfiles(file, func(profiles map[string]json.RawMessage) error {
			delete(profiles, fabricProfileKey)
			return nil
		}); err != nil {
			return err
		}
	}
	return nil
}

// conflictingModsIn lists the names of installed Fabric mods in a folder's mods directory that the mod gives way to.
func conflictingModsIn(dir string) []string {
	jars, _ := filepath.Glob(filepath.Join(dir, fabricModsDir, "*.jar"))
	var names []string
	for _, jar := range jars {
		id, name := fabricModID(jar)
		for _, c := range conflictingFabricMods {
			if id == c {
				names = append(names, name)
			}
		}
	}
	sort.Strings(names)
	return names
}

// fabricModID reads id and name from a jar's fabric.mod.json ("" if it is not a Fabric mod).
func fabricModID(jar string) (string, string) {
	r, err := zip.OpenReader(jar)
	if err != nil {
		return "", ""
	}
	defer r.Close()
	f, err := r.Open("fabric.mod.json")
	if err != nil {
		return "", ""
	}
	defer f.Close()
	data, err := io.ReadAll(io.LimitReader(f, 1<<20))
	if err != nil {
		return "", ""
	}
	var meta struct {
		ID   string `json:"id"`
		Name string `json:"name"`
	}
	if json.Unmarshal(data, &meta) != nil {
		return "", ""
	}
	if meta.Name == "" {
		meta.Name = meta.ID
	}
	return meta.ID, meta.Name
}
