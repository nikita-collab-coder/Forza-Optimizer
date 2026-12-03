#!/usr/bin/env python3
"""Top allocation call paths (several frames) per thread, or for samples whose stack contains a filter string."""
import json, subprocess, sys, collections
import os, shutil
JFR = os.environ.get("JFR", shutil.which("jfr") or "jfr")
path, thread, depth, top = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
kind = sys.argv[5] if len(sys.argv) > 5 else "alloc"
filt = sys.argv[6] if len(sys.argv) > 6 else None
name = "jdk.ObjectAllocationSample" if kind == "alloc" else "jdk.ExecutionSample"
ev = json.loads(subprocess.run([JFR, "print", "--json", "--stack-depth", "64", "--events", name, path], capture_output=True, text=True, check=True).stdout)["recording"]["events"]
c = collections.Counter(); total = 0
for e in ev:
    v = e["values"]; th = v.get("eventThread") or v.get("sampledThread")
    if not th or th["javaName"] != thread: continue
    frames = v["stackTrace"]["frames"] if v.get("stackTrace") else []
    w = v.get("weight", 1); total += w
    names = [f"{f['method']['type']['name'].split('/')[-1]}.{f['method']['name']}:{f['lineNumber']}" for f in frames]
    if filt and not any(filt in n for n in names): continue
    key = (f"[{v['objectClass']['name'].split('/')[-1]}] " if kind == "alloc" else "") + " <- ".join(names[:depth])
    c[key] += w
for k, w in c.most_common(top): print(f"{w/total*100:5.1f}%  {k}")
