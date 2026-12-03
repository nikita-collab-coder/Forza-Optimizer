package main

import (
	"os"
	"path/filepath"
	"runtime"
	"strings"
)

const (
	labelOfficial = "official"
	labelLegacy   = "legacy"
	labelFolder   = "folder"
	labelManual   = "manual"
)

// target is a game directory to install into, with the launchers that use it.
type target struct {
	Dir       string
	Launchers []string
}

func (t *target) has(label string) bool {
	for _, l := range t.Launchers {
		if l == label {
			return true
		}
	}
	return false
}

// findTargets returns every game directory a supported launcher uses on this machine, plus notes about
// launchers whose configured directory does not exist.
func findTargets() ([]target, []string) {
	var targets []target
	var notes []string
	add := func(dir, label string) {
		dir = filepath.Clean(dir)
		for i := range targets {
			if sameDir(targets[i].Dir, dir) {
				if !targets[i].has(label) {
					targets[i].Launchers = append(targets[i].Launchers, label)
				}
				return
			}
		}
		targets = append(targets, target{Dir: dir, Launchers: []string{label}})
	}

	if official := defaultMinecraftDir(); isDir(official) {
		if hasLauncherProfiles(official) {
			add(official, labelOfficial)
		} else {
			add(official, labelFolder)
		}
	}
	for _, config := range legacyLauncherConfigs() {
		data, err := os.ReadFile(config)
		if err != nil {
			continue
		}
		dir := strings.TrimSpace(parseProperties(string(data))["minecraft.gamedir"])
		if dir == "" {
			dir = defaultMinecraftDir() // not set in the config: the launcher uses the standard folder
		}
		if isDir(dir) {
			add(dir, labelLegacy)
		} else {
			notes = append(notes, T("note.legacyMissing", dir))
		}
	}
	return targets, notes
}

func hasLauncherProfiles(dir string) bool {
	for _, name := range profileFiles {
		if exists(filepath.Join(dir, name)) {
			return true
		}
	}
	return false
}

func sameDir(a, b string) bool {
	a, b = filepath.Clean(a), filepath.Clean(b)
	if runtime.GOOS == "windows" {
		return strings.EqualFold(a, b)
	}
	return a == b
}

// cleanUserPath turns a path pasted by the user (possibly quoted, possibly with a trailing separator) into a path.
func cleanUserPath(input string) string {
	p := strings.TrimSpace(input)
	p = strings.Trim(p, "\"'")
	return filepath.Clean(p)
}

// launcherNames returns the launchers of a target in the current language.
func (t *target) launcherNames() []string {
	names := make([]string, len(t.Launchers))
	for i, l := range t.Launchers {
		names[i] = T("label." + l)
	}
	return names
}
