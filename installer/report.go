package main

import (
	"fmt"
	"strings"
)

// reporter receives what an installation is doing: the console prints it, the window shows it.
type reporter interface {
	// step starts step index (1-based) of total for the current folder.
	step(index, total int, text string)
	// log adds a detail line to the current step.
	log(text string)
	// progress reports a download: bytes done of total (total <= 0 when unknown).
	progress(label string, done, total int64)
}

// out is where installation code reports to; the window replaces it while it runs an operation.
var out reporter = consoleReporter{}

type consoleReporter struct{}

func (consoleReporter) step(index, total int, text string) {
	fmt.Printf("[%d/%d] %s…\n", index, total, text)
}

func (consoleReporter) log(text string) {
	fmt.Println("    " + strings.ReplaceAll(text, "\n", "\n    "))
}

func (consoleReporter) progress(label string, done, total int64) {
	if total <= 0 {
		return
	}
	fmt.Printf("\r    %s: %3d%% (%.1f / %.1f MB)", label, done*100/total, mb(done), mb(total))
	if done >= total {
		fmt.Println()
	}
}

func mb(n int64) float64 { return float64(n) / (1024 * 1024) }
