package main

import "testing"

func TestParseProperties(t *testing.T) {
	text := "#Legacy Launcher settings\r\n" +
		"#Tue Dec 01 10:00:00 MSK 2026\r\n" +
		"minecraft.gamedir=C\\:\\\\Games\\\\Minecraft LL\r\n" +
		"minecraft.javadir=\r\n" +
		"! another comment\n" +
		"locale = ru_RU\n" +
		"path.unicode=C\\:\\\\\\u0418\\u0433\\u0440\\u044B\n" +
		"multi=first\\\n    second\n" +
		"colon:value\n" +
		"spaced key\\ part value here\n"
	got := parseProperties(text)
	want := map[string]string{
		"minecraft.gamedir": `C:\Games\Minecraft LL`,
		"minecraft.javadir": "",
		"locale":            "ru_RU",
		"path.unicode":      `C:\Игры`,
		"multi":             "firstsecond",
		"colon":             "value",
		// The first unescaped space separates key and value; "\ " in the value is an escaped space.
		"spaced": "key part value here",
	}
	for k, v := range want {
		if got[k] != v {
			t.Errorf("%s = %q, want %q", k, got[k], v)
		}
	}
	if _, ok := got["#Legacy Launcher settings"]; ok {
		t.Error("comment parsed as a key")
	}
}

func TestContinuationNeedsOddBackslashes(t *testing.T) {
	got := parseProperties("a=C\\:\\\\\nb=2\n")
	if got["a"] != `C:\` || got["b"] != "2" {
		t.Errorf("got %q", got)
	}
}
