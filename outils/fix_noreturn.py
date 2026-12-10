"""Append `return {};` at the end of functions flagged by the -Wreturn-type scan.

usage: python3 -I fix_noreturn.py results.tsv [--apply]
"""
import os, re, sys
from collections import defaultdict

LIB = os.path.expanduser("~/Library/Akso")
apply = "--apply" in sys.argv
todo = defaultdict(set)  # file -> {(rettype, name)}
for line in open(sys.argv[1]):
    f = line.rstrip("\n").split("\t")
    if f[0] != "NORETURN":
        continue
    for sig in f[5].split(" | "):
        m = re.match(r"\s*(.+?)\s+rootc::instanceo\d{5}::(?:[\w:]+::)?(\w+)\(", sig)
        if not m:
            print("UNPARSED", f[4], sig)
            continue
        todo[f[4]].add((m.group(1), m.group(2)))


def match_brace(s, i):
    """s[i] == '{' ; return index of matching '}' (skips strings, chars, comments)."""
    depth, n = 0, len(s)
    while i < n:
        c = s[i]
        if s.startswith("//", i):
            i = s.find("\n", i)
            if i < 0:
                return -1
            continue
        if s.startswith("/*", i):
            i = s.find("*/", i) + 2
            continue
        if c in "\"'":
            j = i + 1
            while j < n and s[j] != c:
                j += 2 if s[j] == "\\" else 1
            i = j + 1
            continue
        if c == "{":
            depth += 1
        elif c == "}":
            depth -= 1
            if depth == 0:
                return i
        i += 1
    return -1


total = 0
for path, fns in sorted(todo.items()):
    full = os.path.join(LIB, path)
    s = open(full, errors="replace").read()
    edits = []
    for ret, name in sorted(fns):
        pat = re.compile(r"(?<![\w:])%s\s+(?:\w+::)*%s\s*\([^;{}]*?\)\s*(?:const\s*)?\{" % (re.escape(ret), re.escape(name)))
        found = 0
        for m in pat.finditer(s):
            end = match_brace(s, m.end() - 1)
            if end < 0:
                print("NOBRACE", path, name)
                continue
            body = s[m.end():end].rstrip()
            if re.search(r"return\s*\{\s*\}\s*;\s*$", body):
                continue  # already fixed
            edits.append(end)
            found += 1
        if not found:
            print("NOTFOUND", path, ret, name)
        total += found
    if edits and apply:
        for e in sorted(set(edits), reverse=True):
            s = s[:e] + "return {}; /* Akso fix: missing return */\n" + s[e:]
        open(full, "w").write(s)
    print("%-90s %d" % (path, len(set(edits))))
print("TOTAL definitions:", total, "files:", len(todo), "applied" if apply else "(dry run)")
