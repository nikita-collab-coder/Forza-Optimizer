package main

import (
	"crypto/sha1"
	"encoding/hex"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"time"
)

var httpClient = &http.Client{Timeout: 10 * time.Minute}

// download fetches url into path, verifies SHA-1 and shows progress. Retries transient failures.
func download(url, path, wantSHA1, label string) error {
	var last error
	for attempt := 1; attempt <= 3; attempt++ {
		if last = downloadOnce(url, path, wantSHA1, label); last == nil {
			return nil
		}
		if attempt < 3 {
			out.log(T("log.retry", attempt, last))
			time.Sleep(time.Duration(attempt) * 2 * time.Second)
		}
	}
	return last
}

func downloadOnce(url, path, wantSHA1, label string) error {
	req, err := http.NewRequest(http.MethodGet, url, nil)
	if err != nil {
		return err
	}
	req.Header.Set("User-Agent", "ForzaOptimizer-Installer/"+version)
	resp, err := httpClient.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(filepath.Dir(path), filepath.Base(path)+".*.part")
	if err != nil {
		return err
	}
	tmpName := tmp.Name()
	defer os.Remove(tmpName) // no-op after a successful rename

	h := sha1.New()
	out.log(T("log.download", label))
	progress := &progressWriter{label: label, total: resp.ContentLength}
	_, copyErr := io.Copy(io.MultiWriter(tmp, h, progress), resp.Body)
	closeErr := tmp.Close()
	if err := errors.Join(copyErr, closeErr); err != nil {
		return err
	}
	if got := hex.EncodeToString(h.Sum(nil)); wantSHA1 != "" && got != wantSHA1 {
		return Terr("err.checksum", got, wantSHA1)
	}
	return os.Rename(tmpName, path)
}

type progressWriter struct {
	label   string
	total   int64
	written int64
	lastPct int64
}

func (p *progressWriter) Write(b []byte) (int, error) {
	p.written += int64(len(b))
	if p.total > 0 {
		if pct := p.written * 100 / p.total; pct != p.lastPct {
			p.lastPct = pct
			out.progress(p.label, p.written, p.total)
		}
	}
	return len(b), nil
}
