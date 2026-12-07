package main

import (
	"archive/zip"
	"os"
	"path/filepath"
	"regexp"
	"testing"
)

// TestConflictListMatchesMod keeps the installer's list of conflicting Fabric mods in sync with ModCompat.java.
func TestConflictListMatchesMod(t *testing.T) {
	var source []byte
	var err error
	for _, path := range []string{"testdata/ModCompat.java", "../mod/src/main/java/dev/optimized/mod/compat/ModCompat.java"} {
		if source, err = os.ReadFile(path); err == nil {
			break
		}
	}
	if err != nil {
		t.Fatalf("ModCompat.java not found: %v", err)
	}
	var ids []string
	for _, m := range regexp.MustCompile(`CONFLICTS\.put\("([a-z0-9_]+)"`).FindAllStringSubmatch(string(source), -1) {
		ids = append(ids, m[1])
	}
	if len(ids) != len(conflictingFabricMods) {
		t.Fatalf("mod lists %v, installer %v", ids, conflictingFabricMods)
	}
	for i := range ids {
		if ids[i] != conflictingFabricMods[i] {
			t.Errorf("entry %d: mod %q, installer %q", i, ids[i], conflictingFabricMods[i])
		}
	}
}

func TestConflictingModsIn(t *testing.T) {
	dir := t.TempDir()
	mods := filepath.Join(dir, fabricModsDir)
	os.MkdirAll(mods, 0o755)
	writeJar := func(name, json string) {
		f, err := os.Create(filepath.Join(mods, name))
		if err != nil {
			t.Fatal(err)
		}
		w := zip.NewWriter(f)
		e, _ := w.Create("fabric.mod.json")
		e.Write([]byte(json))
		w.Close()
		f.Close()
	}
	writeJar("sodium.jar", `{"schemaVersion":1,"id":"sodium","name":"Sodium","version":"1"}`)
	writeJar("other.jar", `{"schemaVersion":1,"id":"appleskin","name":"AppleSkin","version":"1"}`)
	got := conflictingModsIn(dir)
	if len(got) != 1 || got[0] != "Sodium" {
		t.Fatalf("got %v", got)
	}
}
