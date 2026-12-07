package main

import (
	"bytes"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"time"
)

var profileFiles = []string{"launcher_profiles.json", "launcher_profiles_microsoft_store.json"}

// installFiles copies the embedded bundle into the game directory (files already identical are skipped) and
// removes what older versions left behind: mod jars in the mods folder (the mod is now a profile library, a
// second copy would be rejected as a duplicate mod id) and other versions of the loader and mod libraries.
func installFiles(b *bundle, mcDir string) error {
	for _, jar := range oldModJars(b, mcDir) {
		{
			if err := os.Remove(jar); err != nil {
				return Terr("err.removeOld", jar, err)
			}
			out.log(T("log.oldMod", filepath.Base(jar)))
		}
	}
	for _, library := range []string{b.LoaderLibrary, b.ModLibrary} {
		if err := removeOtherLibraryVersions(mcDir, library); err != nil {
			return err
		}
	}

	written, skipped := 0, 0
	for _, f := range b.Files {
		data, err := readBundleFile(f)
		if err != nil {
			return err
		}
		target := filepath.Join(mcDir, filepath.FromSlash(f.Path))
		if sum, err := fileSHA1(target); err != nil {
			return err
		} else if sum == f.SHA1 {
			skipped++
			continue
		}
		if err := writeFileAtomic(target, data); err != nil {
			return Terr("err.write", target, err)
		}
		written++
	}
	out.log(T("log.files", written, skipped))
	return nil
}

// oldModJars lists mod jars left in mods folders by versions that installed the mod there instead of as a profile
// library: the game folder's own and those of Legacy Launcher's "Subfolders" (home/<name>/). The loader prefers the
// profile's copy, but an old jar would still be confusing, so they are always removed.
func oldModJars(b *bundle, mcDir string) []string {
	var jars []string
	for _, pattern := range []string{
		filepath.Join(mcDir, b.ModsDirectory, "optimized-*.jar"),
		filepath.Join(mcDir, "home", "*", b.ModsDirectory, "optimized-*.jar"),
	} {
		if found, err := filepath.Glob(pattern); err == nil {
			jars = append(jars, found...)
		}
	}
	return jars
}

// removeOtherLibraryVersions deletes sibling version folders of one of our own Maven artifacts
// (libraries/<group>/<artifact>/<version>/...), keeping the current one. Nothing else is touched.
func removeOtherLibraryVersions(mcDir, library string) error {
	versionDir := filepath.Dir(filepath.Join(mcDir, "libraries", filepath.FromSlash(library)))
	artifactDir := filepath.Dir(versionDir)
	entries, err := os.ReadDir(artifactDir)
	if err != nil {
		return nil // nothing installed yet
	}
	for _, e := range entries {
		dir := filepath.Join(artifactDir, e.Name())
		if e.IsDir() && !sameDir(dir, versionDir) {
			if err := os.RemoveAll(dir); err != nil {
				return Terr("err.removeLib", dir, err)
			}
		}
	}
	return nil
}

type versionDownloads struct {
	Downloads struct {
		Client struct {
			URL  string `json:"url"`
			SHA1 string `json:"sha1"`
		} `json:"client"`
	} `json:"downloads"`
}

// vanillaSource remembers verified vanilla files from an earlier game directory, so that installing into several
// directories downloads the game only once.
type vanillaSource struct {
	jsonPath, jarPath, jarSHA1 string
}

// ensureVanilla makes sure the vanilla version the profile inherits from is present (metadata and client jar) and
// returns where its verified files are. The launcher would fetch them too; doing it here means the first start
// does not wait, and Legacy Launcher needs the jar for the profile's own copy.
func ensureVanilla(b *bundle, mcDir string, known *vanillaSource) (*vanillaSource, error) {
	id := b.Vanilla.ID
	dir := filepath.Join(mcDir, "versions", id)
	jsonPath := filepath.Join(dir, id+".json")
	if sum, err := fileSHA1(jsonPath); err != nil {
		return nil, err
	} else if sum != b.Vanilla.SHA1 {
		if known != nil {
			if err := copyFile(known.jsonPath, jsonPath); err != nil {
				return nil, err
			}
		} else if err := download(b.Vanilla.URL, jsonPath, b.Vanilla.SHA1, id+".json"); err != nil {
			return nil, err
		}
	}
	data, err := os.ReadFile(jsonPath)
	if err != nil {
		return nil, err
	}
	var meta versionDownloads
	if err := json.Unmarshal(data, &meta); err != nil {
		return nil, Terr("err.versionJson", jsonPath, err)
	}
	client := meta.Downloads.Client
	if client.URL == "" || client.SHA1 == "" {
		return nil, Terr("err.noClientUrl", jsonPath)
	}
	jarPath := filepath.Join(dir, id+".jar")
	source := &vanillaSource{jsonPath: jsonPath, jarPath: jarPath, jarSHA1: client.SHA1}
	if sum, err := fileSHA1(jarPath); err != nil {
		return nil, err
	} else if sum == client.SHA1 {
		out.log(T("log.vanillaPresent", id))
		return source, nil
	}
	if known != nil && known.jarSHA1 == client.SHA1 {
		out.log(T("log.vanillaCopied", id, filepath.Dir(filepath.Dir(filepath.Dir(known.jarPath)))))
		return source, copyVerified(known.jarPath, jarPath, client.SHA1)
	}
	return source, download(client.URL, jarPath, client.SHA1, id+".jar")
}

// installVersionJar places the vanilla client jar as the profile's own jar (versions/<id>/<id>.jar). Legacy
// Launcher lists a version only when the jar exists, and launchers that put the version's own jar on the classpath
// get the real client either way.
func installVersionJar(b *bundle, mcDir string, vanilla *vanillaSource) error {
	target := filepath.Join(mcDir, "versions", b.ProfileID, b.ProfileID+".jar")
	if sum, err := fileSHA1(target); err != nil {
		return err
	} else if sum == vanilla.jarSHA1 {
		return nil
	}
	return copyVerified(vanilla.jarPath, target, vanilla.jarSHA1)
}

// copyVerified copies a file and checks the copy's SHA-1.
func copyVerified(from, to, wantSHA1 string) error {
	if err := copyFile(from, to); err != nil {
		return err
	}
	if sum, err := fileSHA1(to); err != nil {
		return err
	} else if sum != wantSHA1 {
		os.Remove(to)
		return Terr("err.copyCorrupt", to, sum, wantSHA1)
	}
	return nil
}

// registerProfiles adds (or refreshes) the installation entry in every launcher profile file that exists.
// Each file is backed up once before the first change; other profiles and settings are preserved byte-for-byte.
func registerProfiles(b *bundle, mcDir string) (int, error) {
	updated := 0
	for _, name := range profileFiles {
		file := filepath.Join(mcDir, name)
		if !exists(file) {
			continue
		}
		if err := editProfiles(file, func(profiles map[string]json.RawMessage) error {
			entry := map[string]any{}
			if raw, ok := profiles[b.ProfileID]; ok {
				if err := decodeNumbers(raw, &entry); err != nil {
					return err
				}
			}
			now := time.Now().UTC().Format("2006-01-02T15:04:05.000Z")
			if _, ok := entry["created"]; !ok {
				entry["created"] = now
			}
			entry["name"] = b.ProfileName
			entry["type"] = "custom"
			entry["lastVersionId"] = b.ProfileID
			entry["icon"] = "Furnace"
			entry["lastUsed"] = now
			setDefaultJavaArgs(entry)
			raw, err := json.Marshal(entry)
			if err != nil {
				return err
			}
			profiles[b.ProfileID] = raw
			return nil
		}); err != nil {
			return updated, fmt.Errorf("%s: %w", name, err)
		}
		updated++
	}
	return updated, nil
}

// setDefaultJavaArgs gives a profile the game's JVM options unless it already has its own (the player's choice is
// kept). Without them the official launcher starts the game with its defaults: 2 GB and G1 with pauses of up to 50 ms
// (measured: dozens of 10–47 ms pauses a minute while flying over new terrain — visible freezes). ZGC pauses for well
// under a millisecond; the heap is sized from the installed memory. Compact object headers (a product option of the
// Java 25 runtime the game ships with) shrink every object header from 12 to 8 bytes: measured live heap in a loaded
// world 576/610 → 532/530 MB. Both it and string deduplication are among the launcher's own defaults for 26.3
// ("default-user-jvm"), which a profile's javaArgs replace, so they are kept here.
func setDefaultJavaArgs(entry map[string]any) {
	if _, ok := entry["javaArgs"]; ok {
		return
	}
	_, ownJava := entry["javaDir"]
	entry["javaArgs"] = javaArgsFor(totalMemory(), !ownJava)
}

// javaArgsFor sizes the heap from the installed memory; compactHeaders is false when the profile runs a Java of the
// player's choice, which may be older than 25 and refuse the option.
func javaArgsFor(memory uint64, compactHeaders bool) string {
	const gib = 1 << 30
	heap := 4 // unknown memory: the usual recommendation
	switch {
	case memory == 0:
	case memory >= 24*gib:
		heap = 6
	case memory >= 12*gib:
		heap = 4
	case memory >= 7*gib:
		heap = 3
	default:
		heap = 2
	}
	args := fmt.Sprintf("-Xmx%dG -XX:+UseZGC", heap)
	if compactHeaders {
		args += " -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication"
	}
	return args
}

func unregisterProfiles(b *bundle, mcDir string) error {
	for _, name := range profileFiles {
		file := filepath.Join(mcDir, name)
		if !exists(file) {
			continue
		}
		if err := editProfiles(file, func(profiles map[string]json.RawMessage) error {
			delete(profiles, b.ProfileID)
			return nil
		}); err != nil {
			return fmt.Errorf("%s: %w", name, err)
		}
	}
	return nil
}

func editProfiles(file string, edit func(map[string]json.RawMessage) error) error {
	data, err := os.ReadFile(file)
	if err != nil {
		return err
	}
	root := map[string]json.RawMessage{}
	if err := json.Unmarshal(data, &root); err != nil {
		return Terr("err.profilesJson", err)
	}
	profiles := map[string]json.RawMessage{}
	if raw, ok := root["profiles"]; ok {
		if err := json.Unmarshal(raw, &profiles); err != nil {
			return Terr("err.profilesSection", err)
		}
	}
	if err := edit(profiles); err != nil {
		return err
	}
	rawProfiles, err := json.Marshal(profiles)
	if err != nil {
		return err
	}
	root["profiles"] = rawProfiles
	out, err := json.MarshalIndent(root, "", "  ")
	if err != nil {
		return err
	}
	backup := file + ".optimized-backup"
	if !exists(backup) {
		if err := copyFile(file, backup); err != nil {
			return Terr("err.backup", err)
		}
	}
	return writeFileAtomic(file, append(out, '\n'))
}

// decodeNumbers decodes JSON keeping numbers exact (json.Number) so unknown fields survive a round trip.
func decodeNumbers(raw json.RawMessage, v any) error {
	dec := json.NewDecoder(bytes.NewReader(raw))
	dec.UseNumber()
	return dec.Decode(v)
}

// uninstall removes everything the installer added except shared files (vanilla Minecraft, Maven libraries).
func uninstall(b *bundle, mcDir string) error {
	var errs []error
	if err := os.RemoveAll(filepath.Join(mcDir, "versions", b.ProfileID)); err != nil {
		errs = append(errs, err)
	}
	for _, jar := range oldModJars(b, mcDir) {
		if err := os.Remove(jar); err != nil {
			errs = append(errs, err)
		} else if entries, err := os.ReadDir(filepath.Dir(jar)); err == nil && len(entries) == 0 {
			os.Remove(filepath.Dir(jar)) // the mods folder is ours; remove it when nothing else is left in it
		}
	}
	libraries := filepath.Join(mcDir, "libraries")
	for _, library := range []string{b.LoaderLibrary, b.ModLibrary} {
		jar := filepath.Join(libraries, filepath.FromSlash(library))
		// Remove the artifact folder with all its versions, then empty parents (never anything outside libraries/).
		artifactDir := filepath.Dir(filepath.Dir(jar))
		if err := os.RemoveAll(artifactDir); err != nil {
			errs = append(errs, err)
		}
		for dir := filepath.Dir(artifactDir); dir != libraries && strings.HasPrefix(dir, libraries); dir = filepath.Dir(dir) {
			if os.Remove(dir) != nil {
				break // not empty (or not removable): stop climbing
			}
		}
	}
	if err := unregisterProfiles(b, mcDir); err != nil {
		errs = append(errs, err)
	}
	return errors.Join(errs...)
}

func quote(s string) string {
	if strings.ContainsAny(s, " \t") {
		return "\"" + s + "\""
	}
	return s
}
