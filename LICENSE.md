# Licence

This repository contains two kinds of files.

## 1. Everything except the community library: GNU GPL v3

Licensed under the **GNU General Public License, version 3 or later**, the licence of Axoloti and Akso. The full text is in [`COPYING`](COPYING); see also https://www.gnu.org/licenses/gpl-3.0.html

Files covered: everything in this repository except `libraries/akso-community/` and `libraries/akso-community.patch`, that is:

- the Java fix (`app-fix/`), derived from the Akso Patcher;
- the firmware fix (`firmware-fix/`), derived from the Akso firmware (Axoloti © Johannes Taelman, Akso © Zrna Research); `fatfs_diskio_akso.c` is ChibiOS's FatFs disk I/O binding, based on the FatFs skeleton © ChaN (FatFs licence, GPL-compatible), with the Akso changes;
- the whole factory library (`libraries/akso-factory/`, `libraries/akso-factory.patch`), from the original Axoloti;
- the `aksofix` objects (`objects/`), the test patches (`patches/`), the tools (`tools/`), `install.sh`;
- the documentation (`README.md`, `LICENSE.md`, `libraries/akso-community-AUTHORS.md`; the names in that list belong to their owners).

In short, you may use, copy, modify and share these files for any purpose, including commercially, provided that what you distribute stays under the GPL v3, with its source code and these licence notices.

Copyright notices: Axoloti © Johannes Taelman; Akso © Zrna Research; the fixes and additions of this repository © their author. The Mutable Instruments code used by some objects is © Émilie Gillet, under the MIT licence.

**Neural Amp Modeler (MIT licence).** Some files of `objects/aksofix/nam/` and `objects/nam/` are under the MIT licence of their authors, which allows their use in this GPL project:

- `objects/aksofix/nam/t3k/nam_a2lite.c`, `nam_a2lite.h`: from [tone-3000/embedded](https://github.com/tone-3000/embedded) (v2.0.0, `engines/cortex-m7/a2lite-b16`), unchanged, © TONE3000; its licence is in `objects/aksofix/nam/t3k/LICENSE`;
- `objects/aksofix/nam/nam_amp.h`, `nam_cab.h`: ported from [NeuralAmpModelerPlugin](https://github.com/sdatkinson/NeuralAmpModelerPlugin) and [AudioDSPTools](https://github.com/sdatkinson/AudioDSPTools), © Steven Atkinson, MIT notice in the file;
- `objects/nam/A2_example.h`: the example model `A2.nam` of [NeuralAmpModelerCore](https://github.com/sdatkinson/NeuralAmpModelerCore), converted, © Steven Atkinson.

## 2. `akso-community` library: each author's own rights

Files covered: `libraries/akso-community/` (all files), `libraries/akso-community.patch`.

These objects and patches were shared by Axoloti users in the *axoloti-contrib* library, then taken over by Zrna Research as `akso-community`. The library has no licence file: **each object and patch belongs to its author**, named in its `<author>` field and its contributor folder. The contributors are listed in `libraries/akso-community-AUTHORS.md`.

They are redistributed here unchanged except for the fixes described in the README, non-commercially and with their authors' names intact. The GPL v3 of section 1 does not apply to them, and no other licence is claimed on them. Do not remove or change the author names.

If you are the author of an object or patch and want it credited differently or removed, please open an issue on this repository: it will be done.
