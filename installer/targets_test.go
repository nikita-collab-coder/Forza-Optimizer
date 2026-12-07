package main

import (
	"os"
	"path/filepath"
	"runtime"
	"testing"
)

func TestFindTargetsOfficialAndLegacy(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("uses HOME-based paths")
	}
	home := t.TempDir()
	t.Setenv("HOME", home)
	official := filepath.Join(home, ".minecraft")
	legacy := filepath.Join(home, "Games", "LL Minecraft")
	for _, d := range []string{official, legacy, filepath.Join(home, ".tlauncher")} {
		if err := os.MkdirAll(d, 0o755); err != nil {
			t.Fatal(err)
		}
	}
	os.WriteFile(filepath.Join(official, "launcher_profiles.json"), []byte(`{"profiles":{}}`), 0o644)
	escaped := ""
	for _, r := range legacy {
		if r == ':' || r == '\\' || r == ' ' {
			escaped += "\\"
		}
		escaped += string(r)
	}
	os.WriteFile(filepath.Join(home, ".tlauncher", "legacy.properties"), []byte("minecraft.gamedir="+escaped+"\n"), 0o644)

	targets, notes := findTargets()
	if len(notes) != 0 || len(targets) != 2 {
		t.Fatalf("targets=%v notes=%v", targets, notes)
	}
	if targets[0].Dir != official || !targets[0].has(labelOfficial) {
		t.Errorf("official target wrong: %+v", targets[0])
	}
	if targets[1].Dir != legacy || !targets[1].has(labelLegacy) {
		t.Errorf("legacy target wrong: %+v", targets[1])
	}
}

func TestFindTargetsLegacyDefaultFolderMerges(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("uses HOME-based paths")
	}
	home := t.TempDir()
	t.Setenv("HOME", home)
	official := filepath.Join(home, ".minecraft")
	os.MkdirAll(official, 0o755)
	os.MkdirAll(filepath.Join(home, ".tlauncher", "legacy", "Minecraft"), 0o755)
	os.WriteFile(filepath.Join(home, ".tlauncher", "legacy", "Minecraft", "tl.properties"), []byte("locale=ru_RU\n"), 0o644)

	targets, _ := findTargets()
	if len(targets) != 1 || !targets[0].has(labelLegacy) || !targets[0].has(labelFolder) {
		t.Fatalf("expected one merged target, got %+v", targets)
	}
}

func TestCleanUserPath(t *testing.T) {
	if got := cleanUserPath(`  "/games/mc/"  `); got != "/games/mc" {
		t.Errorf("got %q", got)
	}
}
