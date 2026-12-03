//go:build windows

package main

import (
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"unsafe"
)

const createNoWindow = 0x08000000

// setupConsole switches the console to UTF-8 so that Russian text is shown correctly in cmd/PowerShell.
func setupConsole() {
	kernel32 := syscall.NewLazyDLL("kernel32.dll")
	kernel32.NewProc("SetConsoleOutputCP").Call(65001)
	kernel32.NewProc("SetConsoleCP").Call(65001)
}

func defaultMinecraftDir() string {
	if appData := os.Getenv("APPDATA"); appData != "" {
		return filepath.Join(appData, ".minecraft")
	}
	home, _ := os.UserHomeDir()
	return filepath.Join(home, "AppData", "Roaming", ".minecraft")
}

// legacyLauncherConfigs lists where Legacy Launcher keeps its settings (docs: ".tlauncher/legacy.properties" or
// "tl.properties" in ".tlauncher/legacy/Minecraft").
func legacyLauncherConfigs() []string {
	base := os.Getenv("APPDATA")
	if base == "" {
		home, _ := os.UserHomeDir()
		base = filepath.Join(home, "AppData", "Roaming")
	}
	return []string{
		filepath.Join(base, ".tlauncher", "legacy.properties"),
		filepath.Join(base, ".tlauncher", "legacy", "Minecraft", "tl.properties"),
	}
}

// runningLauncher returns the image name of a running Minecraft launcher, or "".
func runningLauncher() string {
	cmd := exec.Command("tasklist", "/FO", "CSV", "/NH")
	cmd.SysProcAttr = &syscall.SysProcAttr{CreationFlags: createNoWindow}
	out, err := cmd.Output()
	if err != nil {
		return ""
	}
	list := strings.ToLower(string(out))
	for _, name := range []string{"MinecraftLauncher.exe", "Minecraft.exe"} {
		if strings.Contains(list, "\""+strings.ToLower(name)+"\"") {
			return name
		}
	}
	return ""
}

// totalMemory returns the installed physical memory in bytes (GlobalMemoryStatusEx), or 0 if it cannot be read.
func totalMemory() uint64 {
	type memoryStatusEx struct {
		length               uint32
		memoryLoad           uint32
		totalPhys            uint64
		availPhys            uint64
		totalPageFile        uint64
		availPageFile        uint64
		totalVirtual         uint64
		availVirtual         uint64
		availExtendedVirtual uint64
	}
	status := memoryStatusEx{}
	status.length = uint32(unsafe.Sizeof(status))
	ok, _, _ := syscall.NewLazyDLL("kernel32.dll").NewProc("GlobalMemoryStatusEx").Call(uintptr(unsafe.Pointer(&status)))
	if ok == 0 {
		return 0
	}
	return status.totalPhys
}
