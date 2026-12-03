package main

import (
	"fmt"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
)

const modConfigName = "optimized.properties"

// modConfig is the content of the mod's settings file (<game folder>/config/optimized.properties), the same file the
// in-game "Optimized" screen edits: a preset, per-feature overrides of it and the LOD distance.
type modConfig struct {
	Preset string `json:"preset"`
	// Features holds the state of every feature (not only the overrides).
	Features    map[string]bool `json:"features"`
	LodDistance int             `json:"lodDistance"`
	// extra keeps keys the installer does not manage (mixin.<name> debugging switches).
	extra map[string]string
}

func defaultModConfig() *modConfig {
	c := &modConfig{Preset: defaultPreset, LodDistance: defaultLodDistance, Features: map[string]bool{}}
	c.applyPreset()
	return c
}

func (c *modConfig) applyPreset() {
	for _, f := range modFeatures {
		c.Features[f.ID] = f.includedIn(c.Preset)
	}
}

// configFiles lists the settings files of a game folder: the folder's own and, when Legacy Launcher's
// "Subfolders" option is in use, the one in the profile's subfolder.
func configFiles(b *bundle, mcDir string) []string {
	files := []string{filepath.Join(mcDir, "config", modConfigName)}
	if b.Family != "" {
		if sub := filepath.Join(mcDir, "home", b.Family); isDir(sub) {
			files = append(files, filepath.Join(sub, "config", modConfigName))
		}
	}
	return files
}

// loadModConfig reads a settings file; a missing file gives the defaults. Values the mod would reject are
// reported as errors rather than silently replaced.
func loadModConfig(path string) (*modConfig, error) {
	c := defaultModConfig()
	data, err := os.ReadFile(path)
	if os.IsNotExist(err) {
		return c, nil
	}
	if err != nil {
		return nil, err
	}
	props := parseProperties(string(data))
	if p, ok := props["preset"]; ok {
		p = strings.ToLower(strings.TrimSpace(p))
		if presetRank(p) < 0 {
			return nil, fmt.Errorf("%s: unknown preset %q", path, p)
		}
		c.Preset = p
	}
	c.applyPreset()
	if v, ok := props["lod_distance"]; ok {
		n, err := strconv.Atoi(strings.TrimSpace(v))
		if err != nil || !validLodDistance(n) {
			return nil, fmt.Errorf("%s: invalid lod_distance %q", path, v)
		}
		c.LodDistance = n
	}
	c.extra = map[string]string{}
	for key, value := range props {
		switch {
		case strings.HasPrefix(key, "feature."):
			id := strings.TrimPrefix(key, "feature.")
			v := strings.TrimSpace(value)
			if v != "true" && v != "false" {
				return nil, fmt.Errorf("%s: %s must be true or false", path, key)
			}
			if _, known := c.Features[id]; known {
				c.Features[id] = v == "true"
			}
		case strings.HasPrefix(key, "mixin."):
			c.extra[key] = value
		}
	}
	return c, nil
}

func validLodDistance(n int) bool {
	for _, d := range lodDistances {
		if d == n {
			return true
		}
	}
	return false
}

// validate checks a configuration coming from the window.
func (c *modConfig) validate() error {
	if presetRank(c.Preset) < 0 {
		return fmt.Errorf("unknown preset %q", c.Preset)
	}
	if !validLodDistance(c.LodDistance) {
		return fmt.Errorf("invalid LOD distance %d", c.LodDistance)
	}
	return nil
}

// save writes the settings file in the format OptimizedConfig reads: only features that differ from the preset
// are written as overrides; debugging keys already in the file are kept.
func (c *modConfig) save(path string) error {
	if err := c.validate(); err != nil {
		return err
	}
	lines := []string{
		"# Optimized (Forza Optimizer): preset = off | safe | balanced | aggressive; feature.<id>=true|false; lod_distance = 32 | 64 | 128 | 256",
		"preset=" + c.Preset,
		"lod_distance=" + strconv.Itoa(c.LodDistance),
	}
	for _, f := range modFeatures {
		if enabled, ok := c.Features[f.ID]; ok && enabled != f.includedIn(c.Preset) {
			lines = append(lines, "feature."+f.ID+"="+strconv.FormatBool(enabled))
		}
	}
	existing, err := loadExtraKeys(path)
	if err != nil {
		return err
	}
	for k, v := range c.extra {
		existing[k] = v
	}
	keys := make([]string, 0, len(existing))
	for k := range existing {
		keys = append(keys, k)
	}
	sort.Strings(keys)
	for _, k := range keys {
		lines = append(lines, escapePropertyKey(k)+"="+escapePropertyValue(existing[k]))
	}
	return writeFileAtomic(path, []byte(strings.Join(lines, "\n")+"\n"))
}

// loadExtraKeys returns the mixin.* keys of an existing settings file.
func loadExtraKeys(path string) (map[string]string, error) {
	extra := map[string]string{}
	data, err := os.ReadFile(path)
	if os.IsNotExist(err) {
		return extra, nil
	}
	if err != nil {
		return nil, err
	}
	for k, v := range parseProperties(string(data)) {
		if strings.HasPrefix(k, "mixin.") {
			extra[k] = v
		}
	}
	return extra, nil
}
