//go:build !windows

package main

// findShortcutPlaces: shortcuts are made only by the Windows build (the installer's target system).
func findShortcutPlaces() (shortcutPlaces, error) { return shortcutPlaces{}, nil }

func createShortcut(link, target, workDir, description string) error { return nil }
