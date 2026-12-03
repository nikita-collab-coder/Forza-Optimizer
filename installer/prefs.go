package main

import (
	"encoding/json"
	"os"
	"path/filepath"
	"sync"
	"time"
)

// prefs are the installer's own settings (not the mod's): language, theme, extra game folders.
type prefs struct {
	mu sync.Mutex `json:"-"`

	// Language is "auto" (by IP country) or one of supportedLanguages.
	Language string `json:"language"`
	// Detected caches the language found for "auto", so the country is looked up at most once a month.
	Detected   string    `json:"detected,omitempty"`
	DetectedAt time.Time `json:"detectedAt,omitempty"`
	Theme      string    `json:"theme"`
	Panorama   bool      `json:"panorama"`
	Offline    bool      `json:"offline"`
	CustomDirs []string  `json:"customDirs,omitempty"`
}

var themes = []string{"mono", "purple", "green", "orange", "red"}

const languageCacheTTL = 30 * 24 * time.Hour

func prefsPath() string {
	dir, err := os.UserConfigDir()
	if err != nil {
		home, _ := os.UserHomeDir()
		dir = home
	}
	return filepath.Join(dir, "ForzaOptimizer", "settings.json")
}

func loadPrefs() *prefs {
	p := &prefs{Language: "auto", Theme: "mono", Panorama: true}
	data, err := os.ReadFile(prefsPath())
	if err != nil {
		return p // first start
	}
	if json.Unmarshal(data, p) != nil {
		return &prefs{Language: "auto", Theme: "mono", Panorama: true} // damaged: start over, it is only preferences
	}
	if p.Language != "auto" {
		p.Language = normalizeLanguage(p.Language)
	}
	if !validTheme(p.Theme) {
		p.Theme = "mono"
	}
	return p
}

func (p *prefs) save() error {
	p.mu.Lock()
	defer p.mu.Unlock()
	return p.saveLocked()
}

func (p *prefs) saveLocked() error {
	data, err := json.MarshalIndent(p, "", "  ")
	if err != nil {
		return err
	}
	return writeFileAtomic(prefsPath(), data)
}

func validTheme(t string) bool {
	for _, x := range themes {
		if x == t {
			return true
		}
	}
	return false
}

// warmLanguageCache looks the country up in the background when "auto" has no fresh cached result, so that
// choosing "Automatic" later answers at once.
func (p *prefs) warmLanguageCache() {
	if p.Language == "auto" || (p.Detected != "" && time.Since(p.DetectedAt) < languageCacheTTL) {
		return
	}
	language := p.Language
	go func() {
		detected := detectLanguage()
		p.mu.Lock()
		defer p.mu.Unlock()
		if p.Language == language { // not changed meanwhile
			p.Detected = detected
			p.DetectedAt = time.Now()
		}
	}()
}

// resolveLanguage returns the language to use: the chosen one, or for "auto" the cached or freshly detected one.
func (p *prefs) resolveLanguage() string {
	p.mu.Lock()
	defer p.mu.Unlock()
	if p.Language != "auto" {
		return p.Language
	}
	if p.Detected != "" && time.Since(p.DetectedAt) < languageCacheTTL {
		return normalizeLanguage(p.Detected)
	}
	p.Detected = detectLanguage()
	p.DetectedAt = time.Now()
	p.saveLocked() // best effort: without it the country is simply looked up again next time
	return p.Detected
}
