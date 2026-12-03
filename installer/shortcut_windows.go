//go:build windows

package main

import (
	"fmt"
	"path/filepath"
	"runtime"
	"syscall"
	"unsafe"

	"golang.org/x/sys/windows"
)

var (
	procCoInitializeEx   = ole32.NewProc("CoInitializeEx")
	procCoUninitialize   = ole32.NewProc("CoUninitialize")
	procCoCreateInstance = ole32.NewProc("CoCreateInstance")

	clsidShellLink = windows.GUID{Data1: 0x00021401, Data4: [8]byte{0xC0, 0, 0, 0, 0, 0, 0, 0x46}}
	iidShellLinkW  = windows.GUID{Data1: 0x000214F9, Data4: [8]byte{0xC0, 0, 0, 0, 0, 0, 0, 0x46}}
	iidPersistFile = windows.GUID{Data1: 0x0000010B, Data4: [8]byte{0xC0, 0, 0, 0, 0, 0, 0, 0x46}}
)

const (
	clsctxInprocServer = 0x1
	sFalse             = 0x1
	rpcEChangedMode    = 0x80010106

	// vtable slots (IUnknown 0–2, then the interface's methods in declaration order)
	vtQueryInterface     = 0
	vtRelease            = 2
	vtLinkSetDescription = 7
	vtLinkSetWorkingDir  = 9
	vtLinkSetIcon        = 17
	vtLinkSetPath        = 20
	vtPersistFileSave    = 6
)

func findShortcutPlaces() (shortcutPlaces, error) {
	// %LOCALAPPDATA%\Programs is the per-user programs folder (FOLDERID_UserProgramFiles, which is not known everywhere)
	localAppData, err := windows.KnownFolderPath(windows.FOLDERID_LocalAppData, 0)
	if err != nil {
		return shortcutPlaces{}, err
	}
	desktop, err := windows.KnownFolderPath(windows.FOLDERID_Desktop, 0)
	if err != nil {
		return shortcutPlaces{}, err
	}
	startMenu, err := windows.KnownFolderPath(windows.FOLDERID_Programs, 0)
	if err != nil {
		startMenu = "" // the desktop shortcut is the one asked for; the Start menu entry is optional
	}
	return shortcutPlaces{programDir: filepath.Join(localAppData, "Programs", appName), desktop: desktop, startMenu: startMenu}, nil
}

// comObject is a COM interface pointer: its first word points to the method table.
type comObject struct {
	vtbl *[32]uintptr
}

func (o *comObject) call(slot int, args ...uintptr) uintptr {
	r, _, _ := syscall.SyscallN(o.vtbl[slot], append([]uintptr{uintptr(unsafe.Pointer(o))}, args...)...)
	return r
}

func hresultError(what string, hr uintptr) error {
	if int32(hr) >= 0 {
		return nil
	}
	return fmt.Errorf("%s: HRESULT 0x%08X", what, uint32(hr))
}

// createShortcut writes a .lnk file through the shell's own ShellLink object (IShellLinkW + IPersistFile).
func createShortcut(link, target, workDir, description string) error {
	runtime.LockOSThread() // COM initialization belongs to the thread
	defer runtime.UnlockOSThread()
	hr, _, _ := procCoInitializeEx.Call(0, windows.COINIT_APARTMENTTHREADED)
	switch uint32(hr) {
	case 0, sFalse:
		defer procCoUninitialize.Call()
	case rpcEChangedMode: // already initialized as multithreaded: usable as it is
	default:
		return hresultError("CoInitializeEx", hr)
	}

	var shellLink *comObject
	hr, _, _ = procCoCreateInstance.Call(uintptr(unsafe.Pointer(&clsidShellLink)), 0, clsctxInprocServer,
		uintptr(unsafe.Pointer(&iidShellLinkW)), uintptr(unsafe.Pointer(&shellLink)))
	if err := hresultError("CoCreateInstance(ShellLink)", hr); err != nil {
		return err
	}
	defer shellLink.call(vtRelease)

	targetW, err := windows.UTF16PtrFromString(target)
	if err != nil {
		return err
	}
	workDirW, err := windows.UTF16PtrFromString(workDir)
	if err != nil {
		return err
	}
	descriptionW, err := windows.UTF16PtrFromString(description)
	if err != nil {
		return err
	}
	linkW, err := windows.UTF16PtrFromString(link)
	if err != nil {
		return err
	}
	steps := []struct {
		what string
		slot int
		args []uintptr
	}{
		{"SetPath", vtLinkSetPath, []uintptr{uintptr(unsafe.Pointer(targetW))}},
		{"SetWorkingDirectory", vtLinkSetWorkingDir, []uintptr{uintptr(unsafe.Pointer(workDirW))}},
		{"SetDescription", vtLinkSetDescription, []uintptr{uintptr(unsafe.Pointer(descriptionW))}},
		{"SetIconLocation", vtLinkSetIcon, []uintptr{uintptr(unsafe.Pointer(targetW)), 0}},
	}
	for _, s := range steps {
		if err := hresultError(s.what, shellLink.call(s.slot, s.args...)); err != nil {
			return err
		}
	}
	var persistFile *comObject
	hr = shellLink.call(vtQueryInterface, uintptr(unsafe.Pointer(&iidPersistFile)), uintptr(unsafe.Pointer(&persistFile)))
	if err := hresultError("QueryInterface(IPersistFile)", hr); err != nil {
		return err
	}
	defer persistFile.call(vtRelease)
	err = hresultError("IPersistFile.Save", persistFile.call(vtPersistFileSave, uintptr(unsafe.Pointer(linkW)), 1))
	runtime.KeepAlive(targetW)
	runtime.KeepAlive(workDirW)
	runtime.KeepAlive(descriptionW)
	runtime.KeepAlive(linkW)
	return err
}
