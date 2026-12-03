//go:build windows

package main

import (
	"os"
	"path/filepath"
	"syscall"
	"unsafe"

	webview2 "github.com/jchv/go-webview2"
	"golang.org/x/sys/windows"
)

// Logical size of the window (pixels at 100% scaling); scaled by the system DPI.
const (
	windowWidth  = 1200
	windowHeight = 800
)

var (
	user32   = windows.NewLazySystemDLL("user32.dll")
	shell32  = windows.NewLazySystemDLL("shell32.dll")
	dwmapi   = windows.NewLazySystemDLL("dwmapi.dll")
	ole32    = windows.NewLazySystemDLL("ole32.dll")
	kernel32 = windows.NewLazySystemDLL("kernel32.dll")

	procGetDpiForSystem       = user32.NewProc("GetDpiForSystem")
	procGetSystemMetrics      = user32.NewProc("GetSystemMetrics")
	procSetWindowLongPtrW     = user32.NewProc("SetWindowLongPtrW")
	procCallWindowProcW       = user32.NewProc("CallWindowProcW")
	procSetWindowPos          = user32.NewProc("SetWindowPos")
	procShowWindow            = user32.NewProc("ShowWindow")
	procIsZoomed              = user32.NewProc("IsZoomed")
	procReleaseCapture        = user32.NewProc("ReleaseCapture")
	procSendMessageW          = user32.NewProc("SendMessageW")
	procPostMessageW          = user32.NewProc("PostMessageW")
	procMessageBoxW           = user32.NewProc("MessageBoxW")
	procSystemParametersInfoW = user32.NewProc("SystemParametersInfoW")
	procShellExecuteW         = shell32.NewProc("ShellExecuteW")
	procSHBrowseForFolderW    = shell32.NewProc("SHBrowseForFolderW")
	procSHGetPathFromIDListW  = shell32.NewProc("SHGetPathFromIDListW")
	procCoTaskMemFree         = ole32.NewProc("CoTaskMemFree")
	procDwmExtendFrame        = dwmapi.NewProc("DwmExtendFrameIntoClientArea")
	procGetUserDefaultLocale  = kernel32.NewProc("GetUserDefaultLocaleName")
	procAttachConsole         = kernel32.NewProc("AttachConsole")
	procAllocConsole          = kernel32.NewProc("AllocConsole")
)

const (
	gwlStyle          = -16
	gwlpWndProc       = -4
	wmNcCalcSize      = 0x0083
	wmNcLButtonDown   = 0x00A1
	wmClose           = 0x0010
	htCaption         = 2
	swMinimize        = 6
	swMaximize        = 3
	swRestore         = 9
	swShowNormal      = 1
	swpNoZOrder       = 0x0004
	swpFrameChanged   = 0x0020
	smCxSizeFrame     = 32
	smCySizeFrame     = 33
	smCxPaddedBorder  = 92
	spiGetWorkArea    = 0x0030
	mbYesNoCancel     = 0x00000003
	mbIconWarning     = 0x00000030
	idYes             = 6
	idNo              = 7
	bifReturnOnlyDirs = 0x0001
	bifNewDialogStyle = 0x0040
	// WS_OVERLAPPEDWINDOW without WS_THICKFRAME: a fixed-size window that keeps the system shadow, snapping and
	// minimize/maximize animations; the title bar is drawn by the page.
	windowStyle = 0x00C00000 | 0x00080000 | 0x00020000 | 0x00010000 | 0x02000000 // CAPTION|SYSMENU|MINIMIZEBOX|MAXIMIZEBOX|CLIPCHILDREN
)

type rect struct{ Left, Top, Right, Bottom int32 }

type winHost struct {
	hwnd uintptr
}

var originalWndProc uintptr

// wndProc removes the system title bar and borders: the whole window is client area (the page draws its own
// title bar). A maximized window would otherwise hang over the screen edges by the frame width, so it is inset.
func wndProc(hwnd, msg, wParam uintptr, lParam unsafe.Pointer) uintptr {
	if msg == wmNcCalcSize && wParam != 0 {
		if zoomed, _, _ := procIsZoomed.Call(hwnd); zoomed != 0 {
			r := (*rect)(lParam) // first rectangle of NCCALCSIZE_PARAMS
			fx := systemMetric(smCxSizeFrame) + systemMetric(smCxPaddedBorder)
			fy := systemMetric(smCySizeFrame) + systemMetric(smCxPaddedBorder)
			r.Left += fx
			r.Top += fy
			r.Right -= fx
			r.Bottom -= fy
		}
		return 0
	}
	result, _, _ := procCallWindowProcW.Call(originalWndProc, hwnd, msg, wParam, uintptr(lParam))
	return result
}

func systemMetric(index int) int32 {
	v, _, _ := procGetSystemMetrics.Call(uintptr(index))
	return int32(v)
}

func systemDPI() int32 {
	if procGetDpiForSystem.Find() != nil {
		return 96 // before Windows 10 1607
	}
	dpi, _, _ := procGetDpiForSystem.Call()
	if dpi == 0 {
		return 96
	}
	return int32(dpi)
}

// setupFrame switches the window to the custom frame, sizes it for the DPI and centres it in the work area.
func setupFrame(hwnd uintptr) {
	procSetWindowLongPtrW.Call(hwnd, uintptr(int32ToUintptr(gwlStyle)), windowStyle)
	originalWndProc, _, _ = procSetWindowLongPtrW.Call(hwnd, uintptr(int32ToUintptr(gwlpWndProc)), windows.NewCallback(wndProc))
	// a one-pixel frame margin keeps the system shadow of a window without a visible frame
	margins := [4]int32{0, 0, 0, 1}
	if procDwmExtendFrame.Find() == nil {
		procDwmExtendFrame.Call(hwnd, uintptr(unsafe.Pointer(&margins)))
	}
	dpi := systemDPI()
	width := windowWidth * dpi / 96
	height := windowHeight * dpi / 96
	var work rect
	procSystemParametersInfoW.Call(spiGetWorkArea, 0, uintptr(unsafe.Pointer(&work)), 0)
	if w := work.Right - work.Left; width > w {
		width = w
	}
	if h := work.Bottom - work.Top; height > h {
		height = h
	}
	x := work.Left + (work.Right-work.Left-width)/2
	y := work.Top + (work.Bottom-work.Top-height)/2
	procSetWindowPos.Call(hwnd, 0, uintptr(x), uintptr(y), uintptr(width), uintptr(height), swpNoZOrder|swpFrameChanged)
	procShowWindow.Call(hwnd, swShowNormal)
}

func int32ToUintptr(v int32) uintptr { return uintptr(int64(v)) }

func (h *winHost) minimize() { procShowWindow.Call(h.hwnd, swMinimize) }

func (h *winHost) toggleMaximize() {
	if zoomed, _, _ := procIsZoomed.Call(h.hwnd); zoomed != 0 {
		procShowWindow.Call(h.hwnd, swRestore)
	} else {
		procShowWindow.Call(h.hwnd, swMaximize)
	}
}

func (h *winHost) close() { procPostMessageW.Call(h.hwnd, wmClose, 0, 0) }

// startDrag hands the mouse to the system's window-move loop, as if the title bar had been pressed.
func (h *winHost) startDrag() {
	procReleaseCapture.Call()
	procSendMessageW.Call(h.hwnd, wmNcLButtonDown, htCaption, 0)
}

func (h *winHost) openPath(path string) error {
	verb, _ := syscall.UTF16PtrFromString("open")
	target, err := syscall.UTF16PtrFromString(path)
	if err != nil {
		return err
	}
	if r, _, _ := procShellExecuteW.Call(h.hwnd, uintptr(unsafe.Pointer(verb)), uintptr(unsafe.Pointer(target)), 0, 0, swShowNormal); r <= 32 {
		return syscall.Errno(r)
	}
	return nil
}

type browseInfo struct {
	Owner        uintptr
	Root         uintptr
	DisplayName  *uint16
	Title        *uint16
	Flags        uint32
	Callback     uintptr
	LParam       uintptr
	Image        int32
}

// pickFolder shows the system folder picker; "" when cancelled.
func (h *winHost) pickFolder(title string) (string, error) {
	display := make([]uint16, windows.MAX_PATH)
	titlePtr, err := syscall.UTF16PtrFromString(title)
	if err != nil {
		return "", err
	}
	info := browseInfo{Owner: h.hwnd, DisplayName: &display[0], Title: titlePtr, Flags: bifReturnOnlyDirs | bifNewDialogStyle}
	idList, _, _ := procSHBrowseForFolderW.Call(uintptr(unsafe.Pointer(&info)))
	if idList == 0 {
		return "", nil
	}
	defer procCoTaskMemFree.Call(idList)
	path := make([]uint16, windows.MAX_PATH)
	if ok, _, _ := procSHGetPathFromIDListW.Call(idList, uintptr(unsafe.Pointer(&path[0]))); ok == 0 {
		return "", nil // a virtual folder (e.g. "This PC") has no path
	}
	return windows.UTF16ToString(path), nil
}

// runWindow opens the installer window. It returns false when the window cannot be shown (no WebView2 runtime)
// and the user chose to continue in the console.
func runWindow(b *bundle, p *prefs) bool {
	page, err := assembledPage()
	if err != nil {
		messageBox("Forza Optimizer", T("bundle.broken", err), 0x10)
		return true
	}
	dataDir := filepath.Join(os.Getenv("LOCALAPPDATA"), "ForzaOptimizer", "WebView2")
	w := webview2.NewWithOptions(webview2.WebViewOptions{
		DataPath:      dataDir,
		AutoFocus:     true,
		WindowOptions: webview2.WindowOptions{Title: "Forza Optimizer", Width: windowWidth, Height: windowHeight, IconId: 1},
	})
	if w == nil {
		return !webView2Missing()
	}
	defer w.Destroy()
	host := &winHost{hwnd: uintptr(w.Window())}
	setupFrame(host.hwnd)
	a := &app{b: b, prefs: p, host: host}
	for name, f := range a.apiMethods() {
		if err := w.Bind("forza_"+name, f); err != nil {
			messageBox("Forza Optimizer", err.Error(), 0x10)
			return true
		}
	}
	w.SetHtml(page)
	w.Run()
	return true
}

// webView2Missing explains that the WebView2 runtime is needed for the window. Returns true if the installer
// should exit (the download page was opened or the user cancelled), false to continue in the console.
func webView2Missing() bool {
	switch messageBox("Forza Optimizer", T("gui.webview2"), mbYesNoCancel|mbIconWarning) {
	case idYes:
		(&winHost{}).openPath("https://go.microsoft.com/fwlink/p/?LinkId=2124703")
		return true
	case idNo:
		return false
	default:
		return true
	}
}

func messageBox(title, text string, flags uintptr) int {
	t, _ := syscall.UTF16PtrFromString(title)
	m, _ := syscall.UTF16PtrFromString(text)
	r, _, _ := procMessageBoxW.Call(0, uintptr(unsafe.Pointer(m)), uintptr(unsafe.Pointer(t)), flags)
	return int(r)
}

// attachConsole gives the console mode a console: the one the installer was started from, or a new one (the
// executable is a GUI program, so it has none by default).
func attachConsole() {
	const attachParentProcess = ^uintptr(0)
	if r, _, _ := procAttachConsole.Call(attachParentProcess); r == 0 {
		procAllocConsole.Call()
	}
	// Redirected handles (a pipe or file given by the caller) are kept; missing ones go to the console.
	if !validStdHandle(windows.STD_OUTPUT_HANDLE) {
		if f, err := os.OpenFile("CONOUT$", os.O_RDWR, 0); err == nil {
			os.Stdout = f
			os.Stderr = f
		}
	}
	if !validStdHandle(windows.STD_INPUT_HANDLE) {
		if f, err := os.OpenFile("CONIN$", os.O_RDWR, 0); err == nil {
			os.Stdin = f
		}
	}
}

func validStdHandle(which uint32) bool {
	h, err := windows.GetStdHandle(which)
	return err == nil && h != 0 && h != windows.InvalidHandle
}

func systemLocale() string {
	buf := make([]uint16, 85) // LOCALE_NAME_MAX_LENGTH
	if n, _, _ := procGetUserDefaultLocale.Call(uintptr(unsafe.Pointer(&buf[0])), uintptr(len(buf))); n == 0 {
		return ""
	}
	return windows.UTF16ToString(buf)
}
