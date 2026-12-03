package main

import (
	"embed"
	"encoding/base64"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"reflect"
	"strings"
)

//go:embed ui
var uiFiles embed.FS

func dataURI(mime string, data []byte) string {
	return "data:" + mime + ";base64," + base64.StdEncoding.EncodeToString(data)
}

// callMethod calls one of the app's API functions with JSON-encoded arguments, the way the window binding does.
func callMethod(f any, params []json.RawMessage) (any, error) {
	v := reflect.ValueOf(f)
	t := v.Type()
	if len(params) != t.NumIn() {
		return nil, fmt.Errorf("expected %d arguments, got %d", t.NumIn(), len(params))
	}
	args := make([]reflect.Value, len(params))
	for i, raw := range params {
		arg := reflect.New(t.In(i))
		if err := json.Unmarshal(raw, arg.Interface()); err != nil {
			return nil, err
		}
		args[i] = arg.Elem()
	}
	errorType := reflect.TypeOf((*error)(nil)).Elem()
	var result any
	for _, r := range v.Call(args) {
		if r.Type().Implements(errorType) {
			if !r.IsNil() {
				return nil, r.Interface().(error)
			}
			continue
		}
		result = r.Interface()
	}
	return result, nil
}

// devHost stands in for the window when the interface is served to a browser (-ui-dev, used for screenshots of
// the window on machines without WebView2). The folder picker answers with $FORZA_DEV_PICK.
type devHost struct{}

func (devHost) pickFolder(string) (string, error) { return os.Getenv("FORZA_DEV_PICK"), nil }
func (devHost) openPath(string) error             { return nil }
func (devHost) minimize()                         {}
func (devHost) toggleMaximize()                   {}
func (devHost) close()                            {}
func (devHost) startDrag()                        {}

// serveDev serves the window's page and API over HTTP on addr (development and screenshot tests only).
func serveDev(a *app, addr string) error {
	methods := a.apiMethods()
	mux := http.NewServeMux()
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		page, err := assembledPage()
		if err != nil {
			http.Error(w, err.Error(), http.StatusInternalServerError)
			return
		}
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		io.WriteString(w, page)
	})
	mux.HandleFunc("/api/", func(w http.ResponseWriter, r *http.Request) {
		f, ok := methods[strings.TrimPrefix(r.URL.Path, "/api/")]
		if !ok || r.Method != http.MethodPost {
			http.NotFound(w, r)
			return
		}
		var params []json.RawMessage
		if err := json.NewDecoder(r.Body).Decode(&params); err != nil && !errors.Is(err, io.EOF) {
			http.Error(w, err.Error(), http.StatusBadRequest)
			return
		}
		result, err := callMethod(f, params)
		w.Header().Set("Content-Type", "application/json")
		if err != nil {
			json.NewEncoder(w).Encode(map[string]string{"error": err.Error()})
			return
		}
		json.NewEncoder(w).Encode(map[string]any{"result": result})
	})
	fmt.Println("serving the installer window on http://" + addr)
	return http.ListenAndServe(addr, mux)
}
