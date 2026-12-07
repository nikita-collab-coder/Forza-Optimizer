package main

import (
	"os"
	"path/filepath"
	"regexp"
	"strings"
	"testing"
)

func TestConfigRoundTripWritesOnlyOverrides(t *testing.T) {
	path := filepath.Join(t.TempDir(), "config", modConfigName)
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		t.Fatal(err)
	}
	os.WriteFile(path, []byte("preset=safe\nmixin.client.ParticleMixin=false\n"), 0o644)
	c, err := loadModConfig(path)
	if err != nil {
		t.Fatal(err)
	}
	if c.Preset != "safe" || c.Features["lod"] || !c.Features["redstone"] {
		t.Fatalf("loaded %+v", c)
	}
	c.Preset = "balanced"
	c.applyPreset()
	c.Features["lod"] = true
	c.Features["redstone"] = false
	c.LodDistance = 128
	if err := c.save(path); err != nil {
		t.Fatal(err)
	}
	data, _ := os.ReadFile(path)
	text := string(data)
	for _, want := range []string{"preset=balanced\n", "lod_distance=128\n", "feature.lod=true\n", "feature.redstone=false\n", "mixin.client.ParticleMixin=false\n"} {
		if !strings.Contains(text, want) {
			t.Errorf("missing %q in\n%s", want, text)
		}
	}
	if strings.Contains(text, "feature.memory") {
		t.Errorf("wrote a feature equal to the preset:\n%s", text)
	}
	again, err := loadModConfig(path)
	if err != nil {
		t.Fatal(err)
	}
	if again.Preset != "balanced" || !again.Features["lod"] || again.Features["redstone"] || again.LodDistance != 128 {
		t.Fatalf("reloaded %+v", again)
	}
}

func TestConfigRejectsInvalidValues(t *testing.T) {
	path := filepath.Join(t.TempDir(), modConfigName)
	os.WriteFile(path, []byte("lod_distance=100\n"), 0o644)
	if _, err := loadModConfig(path); err == nil {
		t.Fatal("expected an error for lod_distance=100")
	}
}

func TestEscapeProperty(t *testing.T) {
	if got := escapePropertyValue(" a\\b ё"); got != `\ a\\b \u0451` {
		t.Errorf("got %q", got)
	}
	if got := parseProperties("k=" + escapePropertyValue(" a\\b ё"))["k"]; got != " a\\b ё" {
		t.Errorf("round trip got %q", got)
	}
}

// TestFeaturesMatchMod keeps the installer's feature table in sync with the mod's Feature enum.
func TestFeaturesMatchMod(t *testing.T) {
	var source []byte
	var err error
	for _, path := range []string{"testdata/Feature.java", "../mod/src/main/java/dev/optimized/mod/config/Feature.java"} {
		if source, err = os.ReadFile(path); err == nil {
			break
		}
	}
	if err != nil {
		t.Fatalf("Feature.java not found: %v", err)
	}
	re := regexp.MustCompile(`(?m)^\s+[A-Z_]+\("([a-z_]+)", Preset\.([A-Z]+), (true|false), (true|false),(\s*(true|false),)?`)
	matches := re.FindAllStringSubmatch(string(source), -1)
	if len(matches) != len(modFeatures) {
		t.Fatalf("mod has %d features, installer %d", len(matches), len(modFeatures))
	}
	for i, m := range matches {
		f := modFeatures[i]
		minimum := strings.ToLower(m[2])
		if f.ID != m[1] || f.Minimum != minimum || f.Visual != (m[3] == "true") || f.Live != (m[4] == "true") || f.Experimental != (m[6] == "true") {
			t.Errorf("feature %d: installer %+v, mod %v", i, f, m[1:])
		}
	}
}
