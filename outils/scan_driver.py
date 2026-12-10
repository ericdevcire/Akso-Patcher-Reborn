"""Compile scan batches, dropping objects whose includes are fatal, and collect
-Wreturn-type warnings per object.

usage: python3 -I scan_driver.py scandir
results: scandir/results.tsv  (status/name/lib/type/file/detail)
"""
import os, re, sys, subprocess, glob
import xml.etree.ElementTree as ET

scan = sys.argv[1]
AKSO = "/Applications/Akso.app/Contents/MacOS"
LIB = os.path.expanduser("~/Library/Akso")
index = {}
for line in open(os.path.join(scan, "index.tsv")):
    n, lib, t, uuid, f = line.rstrip("\n").split("\t")
    index[n] = (lib, t, uuid, f)

res = open(os.path.join(scan, "results.tsv"), "a")
done = set()
if os.path.exists(os.path.join(scan, "done.txt")):
    done = set(open(os.path.join(scan, "done.txt")).read().split())


def compile_patch(path):
    log = path + ".log"
    with open(log, "w") as fh:
        subprocess.run(["./Akso", "-runTest", path], cwd=AKSO, stdout=fh, stderr=subprocess.STDOUT)
    return open(log, errors="replace").read()


def drop(path, names):
    tree = ET.parse(path)
    root = tree.getroot()
    for o in list(root.findall("obj")):
        if o.get("name") in names:
            root.remove(o)
    tree.write(path)


for b in sorted(glob.glob(os.path.join(scan, "batch_*.axp"))):
    if os.path.basename(b) in done:
        continue
    for attempt in range(15):
        log = compile_patch(b)
        names = [o.get("name") for o in ET.parse(b).getroot().findall("obj") if o.get("name") != "t"]
        m = re.search(r"fatal error: ([^:\n]+): No such file", log)
        if m:
            inc = m.group(1).strip()
            bad = [n for n in names if inc in open(os.path.join(LIB, index[n][3]), errors="replace").read()]
            if not bad:
                base = os.path.basename(inc)
                src = re.search(r"\n(?:GRAVE: |INFOS: )?(/[^:\n]+):\d+:\d+: fatal error", log)
                srcdir = os.path.dirname(os.path.normpath(src.group(1))) if src else ""
                for n in names:
                    f = os.path.join(LIB, index[n][3])
                    txt = open(f, errors="replace").read()
                    if base in txt or (srcdir and not srcdir.endswith("/build")
                                       and srcdir.startswith(os.path.dirname(f))):
                        bad.append(n)
            if not bad:
                res.write("BATCHFATAL\t%s\t\t\t\t%s\n" % (os.path.basename(b), inc))
                break
            for n in bad:
                res.write("BADINCLUDE\t%s\t%s\t%s\t%s\t%s\n" % ((n,) + index[n][:2] + (index[n][3], inc)))
            drop(b, set(bad))
            continue
        m = re.search(r"fatal error: (.*)", log)
        if m:
            res.write("BATCHFATAL\t%s\t\t\t\t%s\n" % (os.path.basename(b), m.group(1)[:150]))
            break
        # collect return-type warnings: the warning line is preceded by "In member function '...instanceoNNNNN::f'"
        cur = None
        hits = {}
        for line in log.split("\n"):
            mm = re.search(r"In (?:static )?(?:member )?function '([^']*)'", line)
            if mm:
                cur = mm.group(1)
            if "Wreturn-type" in line and cur:
                on = re.search(r"instance(o\d{5})", cur)
                if on:
                    hits.setdefault(on.group(1), set()).add(cur)
        for n, fns in sorted(hits.items()):
            res.write("NORETURN\t%s\t%s\t%s\t%s\t%s\n" % ((n,) + index[n][:2] + (index[n][3], " | ".join(sorted(fns)))))
        ok = "Done compiling patch" in log
        res.write("BATCH\t%s\t\t\t\t%s %d objs\n" % (os.path.basename(b), "OK" if ok else "FAIL", len(names)))
        break
    res.flush()
    with open(os.path.join(scan, "done.txt"), "a") as fh:
        fh.write(os.path.basename(b) + "\n")
    print(os.path.basename(b), flush=True)
