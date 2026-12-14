#!/usr/bin/env python3
"""Prepares an Akso patch bank driven by MIDI Program Change.

    python3 -I tools/bank.py my_bank.axb patch1.axp patch2.axp ...
    python3 -I tools/bank.py my_bank.axb patch1.axp ... --add --channel 1 --bank cc0

- Writes my_bank.axb: one line per patch, paths relative to the .axb file.
  Program Change 0 = 1st patch, PC 1 = 2nd patch, etc. (with Bank Select: bank*128 + PC).
- Checks that every patch contains the REBORN/pgm patch object at the top level.
  Without it, once that patch is loaded, the board no longer obeys Program Changes.
- With --add: adds the object to the patches that lack it. The original file
  is first copied to <name>.axp.before-pgm.

Then, in Akso: File > Open... my_bank.axb, then "Upload Patch Bank"
(compiles each patch and sends it to the SD card, with /index.axb).
"""
import argparse
import os
import re
import shutil
import sys

CHANNELS = {str(i): str(i) for i in range(1, 17)}
CHANNELS.update({"patch": "patch channel", "omni": "omni"})
BANKS = {"none": "none", "cc0": "CC0 (MSB)", "cc32": "CC32 (LSB)"}


def has_object(text):
    return re.search(r'<obj type="(?:REBORN|aksofix)/pgm patch"', text) is not None


def add_object(path, channel, bank):
    text = open(path, encoding="utf-8").read()
    if not text.lstrip().startswith("<patch-1.0"):
        raise ValueError("not an Akso patch (<patch-1.0> expected)")
    ys = [int(y) for y in re.findall(r'<obj [^>]*\by="(-?\d+)"', text)] or [0]
    names = set(re.findall(r'<obj [^>]*\bname="([^"]*)"', text))
    name = "pgm_patch"
    k = 2
    while name in names:
        name = "pgm_patch_%d" % k
        k += 1
    obj = (
        '   <obj type="REBORN/pgm patch" name="%s" x="20" y="%d">\n'
        "      <params/>\n"
        "      <attribs>\n"
        '         <combo attributeName="channel" selection="%s"/>\n'
        '         <combo attributeName="bankselect" selection="%s"/>\n'
        "      </attribs>\n"
        "   </obj>\n" % (name, max(ys) + 120, channel, bank)
    )
    m = re.search(r"^\s*<nets>", text, re.M) or re.search(r"^\s*<settings>", text, re.M) \
        or re.search(r"^</patch-1.0>", text, re.M)
    if not m:
        raise ValueError("patch structure not recognised")
    shutil.copy2(path, path + ".before-pgm")
    text = text[: m.start()] + obj + text[m.start():]
    open(path, "w", encoding="utf-8").write(text)


def main():
    # Old French option names are still accepted.
    argv = [{"--ajouter": "--add", "--canal": "--channel"}.get(x, x) for x in sys.argv[1:]]
    argv = ["none" if x == "aucun" else x for x in argv]
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("bank_file", help=".axb file to write")
    p.add_argument("patches", nargs="+", help=".axp patches, in Program Change order")
    p.add_argument("--add", action="store_true", help="adds pgm patch to the patches that lack it")
    p.add_argument("--channel", default="patch", choices=sorted(CHANNELS), help="MIDI channel (default: patch channel)")
    p.add_argument("--bank", default="none", choices=sorted(BANKS), help="Bank Select (default: none)")
    a = p.parse_args(argv)

    if not a.bank_file.endswith(".axb"):
        sys.exit("the bank file must end in .axb")
    base = os.path.dirname(os.path.abspath(a.bank_file))
    lines, missing, sd_names = [], [], {}
    for f in a.patches:
        f = os.path.abspath(f)
        if not os.path.isfile(f) or not f.endswith(".axp"):
            sys.exit("patch not found or not a .axp: %s" % f)
        sd = os.path.basename(f)[:-4]
        if sd.lower() in sd_names:
            sys.exit("two patches have the same name \"%s\" (%s and %s): on the SD card they "
                     "would overwrite each other. Rename one of them." % (sd, sd_names[sd.lower()], f))
        sd_names[sd.lower()] = f
        if not sd.isascii():
            print("warning: \"%s\" contains non-ASCII characters, avoid them on the SD card" % sd)
        lines.append(os.path.relpath(f, base))
        if not has_object(open(f, encoding="utf-8").read()):
            missing.append(f)

    with open(a.bank_file, "w", encoding="utf-8") as out:
        out.write("\n".join(lines) + "\n")

    print("Bank written: %s" % a.bank_file)
    for i, l in enumerate(lines):
        print("  PC %3d -> %s" % (i, l))

    if missing and a.add:
        for f in missing:
            add_object(f, CHANNELS[a.channel], BANKS[a.bank])
            print("pgm patch added: %s (backup: .before-pgm)" % f)
    elif missing:
        print("\nThese patches lack the REBORN/pgm patch object. Once loaded, they "
              "will no longer obey Program Changes:")
        for f in missing:
            print("  " + f)
        print("Add it in Akso, or run again with --add.")


if __name__ == "__main__":
    main()
