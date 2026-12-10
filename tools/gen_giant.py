"""Generate the Akso 'giant' test patch for tables + Mutable Instruments objects.

usage: python3 -I gen_giant.py out.axp [sections]
sections: comma list among brds,fx,tab (default all)
"""
import os, sys, glob
import xml.etree.ElementTree as ET
from xml.sax.saxutils import quoteattr

LIB = os.path.expanduser("~/Library/Akso")

# ---------- object index: type id -> list of variants (uuid, inlets, outlets)
INDEX = {}
for lib in ("akso-factory", "akso-community"):
    base = os.path.join(LIB, lib, "objects")
    for p in glob.glob(base + "/**/*.axo", recursive=True):
        d = os.path.relpath(os.path.dirname(p), base)
        try:
            root = ET.parse(p).getroot()
        except ET.ParseError:
            continue
        for o in root:
            oid = o.get("id")
            if not oid:
                continue
            t = (d + "/" + oid) if d != "." else oid
            ins = {c.get("name"): c.tag for c in (o.find("inlets") if o.find("inlets") is not None else [])}
            outs = {c.get("name"): c.tag for c in (o.find("outlets") if o.find("outlets") is not None else [])}
            INDEX.setdefault(t, []).append((o.get("uuid"), ins, outs))


def variant(t, audio=None):
    vs = INDEX[t]
    if audio is None or len(vs) == 1:
        return vs[0][0] if len(vs) > 1 else None
    want = "frac32buffer" if audio else "frac32"
    for u, ins, outs in vs:
        tags = list(outs.values()) or list(ins.values())
        if tags and tags[0] == want:
            return u
    raise SystemExit("no variant %s for %s" % (want, t))


objs, nets = [], {}
names = set()


def obj(name, t, x, y, audio=None, params="", attribs=""):
    assert t in INDEX, t
    assert name not in names, name
    names.add(name)
    u = variant(t, audio)
    ua = ' uuid="%s"' % u if u else ""
    objs.append('   <obj type=%s%s name=%s x="%d" y="%d">\n      <params>%s</params>\n      <attribs>%s</attribs>\n   </obj>'
                % (quoteattr(t), ua, quoteattr(name), x, y, params, attribs))
    return name


def check(name, t, port, kind):
    for u, ins, outs in INDEX[t]:
        if port in (ins if kind == "in" else outs):
            return
    raise SystemExit("%s (%s) has no %slet %r" % (name, t, kind, port))


TYPES = {}


def O(name, t, *a, **k):
    TYPES[name] = t
    return obj(name, t, *a, **k)


def net(src, outlet, dst, inlet):
    check(src, TYPES[src], outlet, "out")
    check(dst, TYPES[dst], inlet, "in")
    nets.setdefault((src, outlet), []).append((dst, inlet))


def combo(n, v):
    return '<combo attributeName="%s" selection="%s"/>' % (n, v)


def text(n, v=""):
    return '<text attributeName="%s"><sText><![CDATA[%s]]></sText></text>' % (n, v)


def objref(n, v):
    return '<objref attributeName="%s" obj="%s"/>' % (n, v)


def table_alloc(name, t, size, x, y):
    a = combo("size", size) + (text("init") if "load" not in t else "")
    return O(name, t, x, y, attribs=a)


sections = (sys.argv[2] if len(sys.argv) > 2 else "brds,fx,tab").split(",")

# ---------- controls
O("PITCH", "ctrl/dial b", 14, 14)
O("TIMBRE", "ctrl/dial p", 100, 14, params='<frac32.u.map name="value" value="32.0"/>')
O("COLOR", "ctrl/dial p", 186, 14, params='<frac32.u.map name="value" value="32.0"/>')
O("STRIKE", "lfo/square", 272, 14)
O("SLOT", "ctrl/i radio 8 h", 400, 14)
O("BANK", "ctrl/i radio 8 h", 400, 70)
O("SECTION", "ctrl/i radio 4 h", 400, 126)
O("SRC", "osc/saw", 14, 112, audio=True)
net("PITCH", "out", "SRC", "pitch")

section_outs = []

# ---------- Braids
BRDS = sorted(t for t in INDEX if t.startswith("osc/brds/")) + ["sss/MI/braidsA"]
if "brds" in sections:
    for b in range((len(BRDS) + 7) // 8):
        O("bmux%d" % b, "mux/mux 8", 1800, 300 + b * 260, audio=True)
        net("SLOT", "out", "bmux%d" % b, "s")
    O("brds_bank", "mux/mux 8", 2000, 300, audio=True)
    net("BANK", "out", "brds_bank", "s")
    for b in range((len(BRDS) + 7) // 8):
        net("bmux%d" % b, "o", "brds_bank", "i%d" % b)
    for i, t in enumerate(BRDS):
        n = "B%02d_%s" % (i, t.split("/")[-1].replace(" ", "_"))
        O(n, t, 14 + (i % 8) * 200, 300 + (i // 8) * 260)
        ins = INDEX[t][0][1]
        for port, src, so in (("pitch", "PITCH", "out"), ("timbre", "TIMBRE", "out"),
                              ("color", "COLOR", "out"), ("strike", "STRIKE", "wave"),
                              ("in", "SRC", "wave")):
            if port in ins:
                net(src, so, n, port)
        net(n, "wave", "bmux%d" % (i // 8), "i%d" % (i % 8))
    section_outs.append(("brds_bank", "o"))

# ---------- Mutable FX
if "fx" in sections:
    y0 = 2000
    FX = [  # name, type, inputs {inlet: (src, outlet)}, audio outlet
        ("clds", "fx/clds/clds", {"l": ("SRC", "wave"), "r": ("SRC", "wave")}, "l"),
        ("pshift", "fx/clds/pitchshifter", {"l": ("SRC", "wave"), "r": ("SRC", "wave")}, "l"),
        ("diffuser", "fx/lmnts/diffuser", {"in": ("SRC", "wave")}, "out"),
        ("lmnts", "fx/lmnts/lmnts", {"gate": ("STRIKE", "wave"), "pitch": ("PITCH", "out")}, "l"),
        ("lreverb", "fx/lmnts/reverb", {"l": ("SRC", "wave"), "r": ("SRC", "wave")}, "l"),
        ("lstring", "fx/lmnts/string", {"in": ("SRC", "wave"), "frequency": ("PITCH", "out")}, "l"),
        ("tube", "fx/lmnts/tube", {"in": ("SRC", "wave"), "frequency": ("PITCH", "out")}, "out"),
        ("rchorus", "fx/rngs/chorus", {"l": ("SRC", "wave"), "r": ("SRC", "wave")}, "l"),
        ("rensemble", "fx/rngs/ensemble", {"l": ("SRC", "wave"), "r": ("SRC", "wave")}, "l"),
        ("rreverb", "fx/rngs/reverb", {"l": ("SRC", "wave"), "r": ("SRC", "wave")}, "l"),
        ("wrps", "fx/wrps/wrps", {"i1": ("SRC", "wave"), "i2": ("FXMOD", "wave")}, "out"),
        ("vocoder", "fx/wrps/vocoder", {"carrier": ("SRC", "wave"), "modulator": ("FXMOD", "wave")}, "out"),
        ("glitch", "sss/MI/FX/glitch", {"l": ("SRC", "wave"), "r": ("SRC", "wave"), "gate": ("STRIKE", "wave")}, "l"),
        ("multifx", "sss/MI/FX/multifx", {"l": ("SRC", "wave"), "r": ("SRC", "wave")}, "l"),
        ("roomdelay", "sss/MI/FX/roomdelay", {"l": ("SRC", "wave"), "r": ("SRC", "wave")}, "l"),
    ]
    O("FXMOD", "osc/brds/vowel", 14, y0 - 100)
    net("PITCH", "out", "FXMOD", "pitch")
    O("fmux0", "mux/mux 8", 1800, y0, audio=True)
    O("fmux1", "mux/mux 8", 1800, y0 + 260, audio=True)
    O("fx_bank", "mux/mux 8", 2000, y0, audio=True)
    for m in ("fmux0", "fmux1"):
        net("SLOT", "out", m, "s")
    net("BANK", "out", "fx_bank", "s")
    net("fmux0", "o", "fx_bank", "i0")
    net("fmux1", "o", "fx_bank", "i1")
    if "nolmnts" in sections:
        FX = [f for f in FX if not f[1].startswith("fx/lmnts/")]
    only = [x[5:].split("+") for x in sections if x.startswith("only:")]
    if only:
        FX = [f for f in FX if any(f[1].startswith(pre) for pre in only[0])]
    if "lmntsonly" in sections:
        FX = [f for f in FX if f[1].startswith("fx/lmnts/")]
    for i, (n, t, ins, out) in enumerate(FX):
        O(n, t, 14 + (i % 8) * 220, y0 + (i // 8) * 260)
        for inlet, (s, so) in ins.items():
            net(s, so, n, inlet)
        net(n, out, "fmux%d" % (i // 8), "i%d" % (i % 8))
    # streams: envelope follower, k-rate outputs -> displays
    if (not only or any("fx/strms".startswith(pre) for pre in only[0])) \
            and "lmntsonly" not in sections:
        O("strms", "fx/strms/strms", 14, y0 + 560)
        net("SRC", "wave", "strms", "in")
        O("strms_gain", "disp/dial p", 220, y0 + 560)
        O("strms_freq", "disp/dial p", 320, y0 + 560)
        net("strms", "gain", "strms_gain", "in")
        net("strms", "freq", "strms_freq", "in")
    section_outs.append(("fx_bank", "o"))

# ---------- Tables
if "tab" in sections:
    y0 = 3000
    O("LFOSAW", "lfo/saw", 14, y0 - 100)
    O("LFOSINE", "lfo/sine", 120, y0 - 100)
    O("IDX", "ctrl/i", 240, y0 - 100)
    O("tmux", "mux/mux 8", 1800, y0, audio=True)
    net("SLOT", "out", "tmux", "s")
    # audio: record SRC (or the MI output) then play back
    rec = [
        ("t16", "table/alloc 16b", "16384", "table/play pitch loop", "SRC"),
        ("t16s", "table/alloc 16b sdram", "32768", "table/play pitch", "SRC"),
        ("t32s", "table/alloc 32b sdram", "16384", "table/play", "SRC"),
        ("t8s", "table/alloc 8b sdram", "8192", "table/play pitch loop", "SRC"),
    ]
    for i, (tn, at, size, pt, src) in enumerate(rec):
        x = 14 + i * 420
        table_alloc(tn, at, size, x, y0)
        O("rec_" + tn, "table/record", x, y0 + 80, attribs=objref("table", tn))
        net(src, "wave", "rec_" + tn, "wave")
        net("STRIKE", "wave", "rec_" + tn, "start")
        O("play_" + tn, pt, x + 200, y0 + 80, attribs=objref("table", tn))
        net("STRIKE", "wave", "play_" + tn, "start")
        if "pitch" in pt:
            net("PITCH", "out", "play_" + tn, "pitch")
        net("play_" + tn, "wave", "tmux", "i%d" % i)
    # k-rate: write / read / read interp on SRAM tables, shown on displays
    for i, (tn, at) in enumerate((("t8", "table/alloc 8b"), ("t32", "table/alloc 32b"))):
        x, y = 14 + i * 600, y0 + 300
        table_alloc(tn, at, "256", x, y)
        O("wr_" + tn, "table/write", x, y + 80, attribs=objref("table", tn))
        net("LFOSAW", "wave", "wr_" + tn, "a")
        net("LFOSINE", "wave", "wr_" + tn, "v")
        net("STRIKE", "wave", "wr_" + tn, "trig")
        O("ri_" + tn, "table/read interp", x + 200, y + 80, attribs=objref("table", tn))
        net("LFOSAW", "wave", "ri_" + tn, "a")
        O("rd_" + tn, "table/read", x + 200, y + 160, attribs=objref("table", tn))
        net("IDX", "out", "rd_" + tn, "a")
        O("dri_" + tn, "disp/dial b", x + 400, y + 80)
        O("drd_" + tn, "disp/dial b", x + 400, y + 160)
        net("ri_" + tn, "o", "dri_" + tn, "in")
        net("rd_" + tn, "o", "drd_" + tn, "in")
    O("sliders", "table/allocate 32b 16sliders", 1300, y0 + 300)
    O("rd_sl", "table/read", 1300, y0 + 500, attribs=objref("table", "sliders"))
    net("IDX", "out", "rd_sl", "a")
    O("drd_sl", "disp/dial b", 1500, y0 + 500)
    net("rd_sl", "o", "drd_sl", "in")
    section_outs.append(("tmux", "o"))

# ---------- output
O("OUT_SEL", "mux/mux 4", 2200, 300, audio=True)
net("SECTION", "out", "OUT_SEL", "s")
for i, (s, o) in enumerate(section_outs):
    net(s, o, "OUT_SEL", "i%d" % i)
O("VOLUME", "math/*c", 2400, 300, audio=True, params='<frac32.u.map name="amp" value="16.0"/>')
net("OUT_SEL", "o", "VOLUME", "in")
O("OUT", "audio/out stereo", 2600, 300)
O("SCOPE", "disp/scope 128 b", 2600, 400)
for d in ("OUT:left", "OUT:right", "SCOPE:in"):
    n, i = d.split(":")
    net("VOLUME", "out", n, i)

# ---------- subpatch writing to a parent table (tests the ../ objref fix)
sub = ""
if "tab" in sections:
    sub = '''   <patcher type="patch/patcher" name="SUB_parent_table" x="1300" y="%d">
      <params/>
      <attribs/>
      <subpatch appVersion="3.0.1">
         <obj type="lfo/saw" name="sub_saw" x="14" y="14"><params/><attribs/></obj>
         <obj type="lfo/sine" name="sub_sine" x="14" y="100"><params/><attribs/></obj>
         <obj type="lfo/square" name="sub_trig" x="14" y="200"><params/><attribs/></obj>
         <obj type="table/write" name="sub_write" x="200" y="14"><params/><attribs><objref attributeName="table" obj="../t8"/></attribs></obj>
         <nets>
            <net><source obj="sub_saw" outlet="wave"/><dest obj="sub_write" inlet="a"/></net>
            <net><source obj="sub_sine" outlet="wave"/><dest obj="sub_write" inlet="v"/></net>
            <net><source obj="sub_trig" outlet="wave"/><dest obj="sub_write" inlet="trig"/></net>
         </nets>
         <settings><subpatchmode>no</subpatchmode></settings>
         <notes><![CDATA[]]></notes>
      </subpatch>
   </patcher>
''' % (3000 + 700)

nx = []
for (s, o), ds in nets.items():
    nx.append("      <net>\n         <source obj=%s outlet=%s/>\n%s      </net>" % (
        quoteattr(s), quoteattr(o),
        "".join("         <dest obj=%s inlet=%s/>\n" % (quoteattr(d), quoteattr(i)) for d, i in ds)))

xml = ('<patch-1.0 appVersion="3.0.1">\n' + "\n".join(objs) + "\n" + sub +
       "   <nets>\n" + "\n".join(nx) + "\n   </nets>\n"
       "   <settings>\n      <subpatchmode>no</subpatchmode>\n   </settings>\n"
       "   <notes><![CDATA[Akso test patch: Braids / MI FX / tables.\n"
       "SECTION: 0=Braids 1=MI FX 2=tables (in generation order).\n"
       "BANK + SLOT select the source inside a section.]]></notes>\n</patch-1.0>\n")
open(sys.argv[1], "w").write(xml)
print("objects:", len(objs), "nets:", len(nets), "braids:", len(BRDS), "sections:", sections)
