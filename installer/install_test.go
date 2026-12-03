package main

import "testing"

func TestJavaArgsFor(t *testing.T) {
	const gib = 1 << 30
	cases := map[uint64]string{
		0:            "-Xmx4G -XX:+UseZGC",
		4 * gib:      "-Xmx2G -XX:+UseZGC",
		8 * gib:      "-Xmx3G -XX:+UseZGC",
		16 * gib:     "-Xmx4G -XX:+UseZGC",
		15*gib + 900: "-Xmx4G -XX:+UseZGC",
		32 * gib:     "-Xmx6G -XX:+UseZGC",
	}
	for memory, want := range cases {
		if got := javaArgsFor(memory); got != want {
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
	if fresh["javaArgs"] != javaArgsFor(totalMemory()) {
		t.Fatalf("javaArgs not set: %v", fresh["javaArgs"])
	}
}
