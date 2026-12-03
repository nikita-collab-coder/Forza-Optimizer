package main

import (
	"os"
	"path/filepath"
)

const (
	appName    = "Forza Optimizer"
	appExeName = "ForzaOptimizer.exe"
)

// shortcutPlaces are the folders used for the program's copy and its shortcuts ("" where there is none).
type shortcutPlaces struct {
	programDir, desktop, startMenu string
}

// installShortcuts copies the running program into the user's programs folder and puts "Forza Optimizer" shortcuts
// to that copy on the desktop and in the Start menu, so the app (with its update check) stays at hand after the
// downloaded zip is deleted. It runs after a successful installation: a problem here is reported in the log and does
// not undo the installation. Returns true if the desktop shortcut exists.
func installShortcuts() bool {
	places, err := findShortcutPlaces()
	if err != nil {
		out.log(T("log.shortcutFailed", err))
		return false
	}
	if places.programDir == "" {
		return false // no shortcuts on this system
	}
	exe, err := installAppCopy(places.programDir)
	if err != nil {
		out.log(T("log.shortcutFailed", err))
		return false
	}
	desktop := false
	for _, dir := range []string{places.desktop, places.startMenu} {
		if dir == "" {
			continue
		}
		link := filepath.Join(dir, appName+".lnk")
		if err := createShortcut(link, exe, filepath.Dir(exe), appName); err != nil {
			out.log(T("log.shortcutFailed", err))
			continue
		}
		out.log(T("log.shortcut", link))
		desktop = desktop || dir == places.desktop
	}
	return desktop
}

// installAppCopy puts the running program at <dir>/ForzaOptimizer.exe (unless it is running from there or the copy
// is already identical) and returns that path.
func installAppCopy(dir string) (string, error) {
	exe, err := os.Executable()
	if err != nil {
		return "", err
	}
	if resolved, err := filepath.EvalSymlinks(exe); err == nil {
		exe = resolved
	}
	target := filepath.Join(dir, appExeName)
	if sameDir(exe, target) {
		return target, nil
	}
	want, err := fileSHA1(exe)
	if err != nil {
		return "", err
	}
	if have, err := fileSHA1(target); err != nil {
		return "", err
	} else if have == want {
		return target, nil
	}
	return target, copyVerified(exe, target, want)
}
