"""Build batch patches containing every object variant, to scan compiler warnings.

usage: python3 -I gen_scan.py outdir batchsize
writes outdir/batch_NNN.axp and outdir/index.tsv (name, lib, type, uuid, file)
"""
import os, sys, glob
import xml.etree.ElementTree as ET
from xml.sax.saxutils import quoteattr

LIB = os.path.expanduser("~/Library/Akso")
out, bs = sys.argv[1], int(sys.argv[2])
os.makedirs(out, exist_ok=True)

items = []
for lib in ("akso-community", "akso-factory"):
    base = os.path.join(LIB, lib, "objects")
    for p in sorted(glob.glob(base + "/**/*.axo", recursive=True)):
        d = os.path.relpath(os.path.dirname(p), base)
        try:
            root = ET.parse(p).getroot()
        except ET.ParseError:
            continue
        for o in root:
            oid, uuid = o.get("id"), o.get("uuid")
            if not oid or not uuid:
                continue
            t = (d + "/" + oid) if d != "." else oid
            attrs = []
            a = o.find("attribs")
            for c in (a if a is not None else []):
                if c.tag == "objref":
                    attrs.append('<objref attributeName=%s obj="t"/>' % quoteattr(c.get("name")))
            items.append((lib, t, uuid, os.path.relpath(p, LIB), "".join(attrs)))

idx = open(os.path.join(out, "index.tsv"), "w")
TABLE = ('<obj type="table/alloc 32b sdram" name="t" x="0" y="0"><params/><attribs>'
         '<combo attributeName="size" selection="256"/><text attributeName="init"><sText><![CDATA[]]></sText></text>'
         '</attribs></obj>')
for b in range(0, len(items), bs):
    objs = [TABLE]
    for i, (lib, t, uuid, f, attrs) in enumerate(items[b:b + bs]):
        n = "o%05d" % (b + i)
        idx.write("%s\t%s\t%s\t%s\t%s\n" % (n, lib, t, uuid, f))
        objs.append('<obj type=%s uuid="%s" name="%s" x="%d" y="%d"><params/><attribs>%s</attribs></obj>'
                    % (quoteattr(t), uuid, n, 200 + (i % 10) * 200, 100 + (i // 10) * 200, attrs))
    xml = ('<patch-1.0 appVersion="3.0.1">\n' + "\n".join(objs) +
           '\n<nets/>\n<settings><subpatchmode>no</subpatchmode></settings>\n<notes><![CDATA[]]></notes>\n</patch-1.0>\n')
    open(os.path.join(out, "batch_%03d.axp" % (b // bs)), "w").write(xml)
print(len(items), "object variants,", (len(items) + bs - 1) // bs, "batches")
