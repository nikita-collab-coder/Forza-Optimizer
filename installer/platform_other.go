//go:build !windows

package main

import (
	"os"
	"path/filepath"
	"runtime"
)

func setupConsole() {}

func attachConsole() {}

// runWindow: the window needs WebView2 (Windows); elsewhere the installer runs in the terminal.
func runWindow(*bundle, *prefs) bool { return false }

func systemLocale() string {
	for _, v := range []string{"LC_ALL", "LC_MESSAGES", "LANG"} {
		if l := os.Getenv(v); l != "" {
			return l
		}
	}
	return ""
}

func defaultMinecraftDir() string {
	home, _ := os.UserHomeDir()
	if runtime.GOOS == "darwin" {
		return filepath.Join(home, "Library", "Application Support", "minecraft")
	}
	return filepath.Join(home, ".minecraft")
}

func legacyLauncherConfigs() []string {
	home, _ := os.UserHomeDir()
	return []string{
		filepath.Join(home, ".tlauncher", "legacy.properties"),
		filepath.Join(home, ".tlauncher", "legacy", "Minecraft", "tl.properties"),
	}
}

func runningLauncher() string { return "" }

// totalMemory: only the Windows build sizes the game's memory from the machine; elsewhere it is unknown.
func totalMemory() uint64 { return 0 }
