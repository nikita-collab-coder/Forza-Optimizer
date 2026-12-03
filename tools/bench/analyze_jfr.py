#!/usr/bin/env python3
"""Summarise a benchmark JFR: FPS, server tick, allocation per thread, GC, top allocation sites/hot methods."""
import json, subprocess, sys, collections, statistics
import os, shutil
JFR = os.environ.get("JFR", shutil.which("jfr") or "jfr")

def events(path, names):
    out = subprocess.run([JFR, "print", "--json", "--events", ",".join(names), path],
                         capture_output=True, text=True, check=True).stdout
    return json.loads(out)["recording"]["events"]

def dur_ms(v):
    # JFR JSON durations look like "PT0.0123S"
    if isinstance(v, (int, float)): return v / 1e6
    s = v.replace("PT", "").replace("S", "")
    return float(s) * 1000 if s else 0.0

def main(path, top=15):
    ev = events(path, ["minecraft.ClientFps", "minecraft.ServerTickTime", "jdk.ThreadAllocationStatistics",
                       "jdk.GarbageCollection", "jdk.ObjectAllocationSample", "jdk.ExecutionSample"])
    by = collections.defaultdict(list)
    for e in ev: by[e["type"]].append(e["values"])
    fps = [v["fps"] for v in by["minecraft.ClientFps"]]
    tick = [dur_ms(v["averageTickDuration"]) for v in by["minecraft.ServerTickTime"]]
    print(f"FPS     mean {statistics.mean(fps):.2f}  min {min(fps)}  samples {len(fps)}" if fps else "FPS: none")
    print(f"MSPT    mean {statistics.mean(tick):.3f} ms  samples {len(tick)}" if tick else "MSPT: none")
    alloc = collections.defaultdict(list)
    for v in by["jdk.ThreadAllocationStatistics"]:
        t = v["thread"]["javaName"] if v.get("thread") else "?"
        alloc[t].append((v["startTime"], v["allocated"]))
    span = None
    for t in ("Render thread", "Server thread"):
        pts = sorted(alloc.get(t, []))
        if len(pts) >= 2:
            print(f"ALLOC   {t:14s} {(pts[-1][1]-pts[0][1])/1e6:9.1f} MB over recording")
    gcs = by["jdk.GarbageCollection"]
    print(f"GC      {len(gcs)} collections, total pause {sum(dur_ms(v['sumOfPauses']) for v in gcs):.1f} ms")
    # allocation sites weighted, per thread of interest
    for thread in ("Render thread", "Server thread"):
        sites = collections.Counter()
        for v in by["jdk.ObjectAllocationSample"]:
            if not v.get("eventThread") or v["eventThread"]["javaName"] != thread: continue
            frames = v["stackTrace"]["frames"] if v.get("stackTrace") else []
            f = next((fr for fr in frames if not fr["method"]["type"]["name"].startswith(("java.", "jdk.", "sun."))), frames[0] if frames else None)
            if f is None: continue
            key = f"{f['method']['type']['name']}.{f['method']['name']}:{f['lineNumber']} [{v['objectClass']['name']}]"
            sites[key] += v["weight"]
        total = sum(sites.values()) or 1
        print(f"\nTop allocation sites ({thread}):")
        for k, w in sites.most_common(top): print(f"  {w/total*100:5.1f}%  {w/1e6:8.1f} MB  {k}")
    for thread in ("Render thread", "Server thread"):
        meth = collections.Counter(); n = 0
        for v in by["jdk.ExecutionSample"]:
            if v["sampledThread"]["javaName"] != thread: continue
            frames = v["stackTrace"]["frames"]
            if not frames: continue
            n += 1
            f = frames[0]
            meth[f"{f['method']['type']['name']}.{f['method']['name']}"] += 1
        print(f"\nHot methods, self time ({thread}, {n} samples):")
        for k, c in meth.most_common(top): print(f"  {c/n*100:5.1f}%  {k}")

if __name__ == "__main__":
    main(sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 15)
