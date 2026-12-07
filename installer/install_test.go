package main

import "testing"

func TestJavaArgsFor(t *testing.T) {
	const gib = 1 << 30
	cases := map[uint64]string{
		0:            "-Xmx4G -XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication",
		4 * gib:      "-Xmx2G -XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication",
		8 * gib:      "-Xmx3G -XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication",
		16 * gib:     "-Xmx4G -XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication",
		15*gib + 900: "-Xmx4G -XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication",
		32 * gib:     "-Xmx6G -XX:+UseZGC -XX:+UseCompactObjectHeaders -XX:+UseStringDeduplication",
	}
	for memory, want := range cases {
		if got := javaArgsFor(memory, true); got != want {
			t.Errorf("javaArgsFor(%d) = %q, want %q", memory, got, want)
		}
	}
}

func TestSetDefaultJavaArgsKeepsPlayersChoice(t *testing.T) {
	entry := map[string]any{"javaArgs": "-Xmx8G"}
	setDefaultJavaArgs(entry)
	if entry["javaArgs"] != "-Xmx8G" {
		t.Fatalf("own javaArgs replaced: %v", entry["javaArgs"])
	}
	fresh := map[string]any{}
	setDefaultJavaArgs(fresh)
	if fresh["javaArgs"] != javaArgsFor(totalMemory(), true) {
		t.Fatalf("javaArgs not set: %v", fresh["javaArgs"])
	}
}

func TestJavaArgsWithoutCompactHeadersForOwnJava(t *testing.T) {
	entry := map[string]any{"javaDir": `C:\Java\jdk-21\bin\javaw.exe`}
	setDefaultJavaArgs(entry)
	if entry["javaArgs"] != javaArgsFor(totalMemory(), false) {
		t.Fatalf("own Java got options it may not know: %v", entry["javaArgs"])
	}
}
