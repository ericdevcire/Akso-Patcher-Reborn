# Akso: fixes and improvements

Fixes and additions for **Akso** by Zrna Research, a fork of Axoloti for an STM32H7 board. Zrna Research has published no software update since November 2020, and in our experience its forum no longer gets answers.

> **This project is vibe coded**: it was built with an AI coding assistant, not by a professional developer. Every fix was tested as described in this README, but there is probably a lot to optimise, and rough edges are to be expected. **Feel free to participate** to make it better or add new cool features: see [Contributing](#contributing).

## Contents

- [Credits and background](#credits-and-background)
- [Overview](#overview)
- [Mutable Instruments and Axoloti patches on Akso](#mutable-instruments-and-axoloti-patches-on-akso)
- [Quick install](#quick-install)
- [Repository layout](#repository-layout)
- [What's new](#whats-new)
  - [Standalone Live mode (without Akso Core)](#standalone-live-mode-without-akso-core)
  - [Redesigned UI and interactive micro-graphs](#redesigned-ui-and-interactive-micro-graphs)
  - [Parameter automation looper: `REBORN/ctrl/automation`](#parameter-automation-looper-rebornctrlautomation)
  - [New synthesis and effect objects (`REBORN`) & factory CV inlets](#new-synthesis-and-effect-objects-reborn--factory-cv-inlets)
  - [Whole-patch presets: Preset menu](#whole-patch-presets-preset-menu)
  - [Changing preset or patch by MIDI](#changing-preset-or-patch-by-midi)
  - [Neural Amp Modeler: `nam/amp` and `nam/cab`](#neural-amp-modeler-namamp-and-namcab)
- [Fixes](#fixes)
- [Tests](#tests)
- [Known limitations](#known-limitations)
- [Contributing](#contributing)
- [Licence](#licence)

## Credits and background

- **Axoloti** ([axoloti.com](http://www.axoloti.com)) was created by **Johannes Taelman**. It is an open-source environment for "sketching digital audio algorithms with the musical playability of standalone hardware". It has two parts:
  - the **Patcher**, a desktop program similar to Max/MSP or Pure Data, where objects are placed and wired on a canvas;
  - the **Axoloti Core**, a microcontroller board that runs the patch, live from the Patcher or on its own once the patch is stored on the board or on an SD card.

  The software, the object libraries and the board schematic are all open source. Its users shared many objects and patches, the origin of the community library. The Axoloti forum is now closed; a [read-only backup](https://sebiik.github.io/community.axoloti.com.backup) remains.
- **Akso** ([zrna.org/akso](https://zrna.org/akso)), by **Zrna Research**, builds on Axoloti's foundation. Its board is compatible with Axoloti Core, with about four times its processing power and memory, line-level and CV inputs and outputs configurable in software, and about 3,000 objects out of the box. Zrna Research dedicates the project to Johannes Taelman. The Akso Patcher, firmware and libraries are Zrna Research's work; this repository only fixes and extends them. Zrna Research has published no software update since November 2020 (last public change to the Akso source: 2 November 2020; libraries unchanged since September 2020), and in our experience its forum no longer gets answers. Board owners are largely on their own, hence this repository.
- **Ksoloti** ([ksoloti.github.io](https://ksoloti.github.io)) is the most active branch of the family today. After the Axoloti Core became unavailable, Ksoloti rebuilt the board from the open schematic: the Ksoloti Core aims for maximum compatibility with Axoloti, with a thinner layout, more pins on headers and DIY kits (Gills desktop box, Big Genes Eurorack module). It is the place for current news and an active community: [forum](https://ksoloti.discourse.group) and [Discord](https://discord.com/invite/629kNnhj5R).

These fixes are offered with gratitude to all of them. They are unofficial: neither Zrna Research nor the Ksoloti project is involved.

## Overview

- **Fixes**: objects that did not compile (tables used from a subpatch, includes in subpatches, objects written for the STM32F4…), objects that crashed the board (Mutable Instruments, Elements without an SD card), and editor problems (misaligned controls, knobs turning too fast, interface crash).
- **Mutable Instruments and Axoloti patches**: the Mutable Instruments algorithms and the factory and community patches of the original Axoloti are adapted to run on Akso (see the next section).
- **Standalone Live mode (without Akso Core)**: run patches live directly on your computer using host Audio (48 kHz stereo, 16-sample k-rate blocks) and host MIDI, with **unlocked live editing** (add, delete and rewire objects and cables on the fly via atomic graph hot-swap), device and buffer selection in *Preferences*, and automatic switch-over when an Akso Core is connected.
- **Redesigned UI & interactive micro-graphs**: *Atelier Light* and *Atelier Dark* themes, anti-aliased vector controls and patch cables, and collapsible host-side interactive micro-graphs (0 % Core DSP) — including a playable 2-octave MIDI keyboard inside `midi/in/keyb*` objects.
- **New `REBORN` objects & factory CV inlets**: host-side multi-target parameter automation looper (`REBORN/ctrl/automation`), morphing oscillator and LFO (`osc_morph`, `lfo_morph`), 4-character multimode VCF (`vcf_character`), stereo SDRAM granular processor (`granular`), plus CV modulation inlets (`*_cv`) added to ~60 factory objects.
- **Presets & MIDI**: whole-patch presets with a *Preset* menu (list, favourites, rename, duplicate, delete…), and MIDI objects to change preset or patch with Program Change or CC.
- **Neural Amp Modeler**: two objects with the options of the NAM plugin: `nam/amp`, a guitar amp that runs NAM A2-Lite models, and `nam/cab`, a cab IR loader.

> **macOS only, for now.** The install script, the fixed app, the tools (`tools/`) and the firmware build all target the macOS version of Akso. Windows and Linux are not supported yet: the library fixes and the `REBORN` objects should work there if copied by hand, but nothing was tested.

Tested on macOS 26 (Apple Silicon, Akso running under Rosetta) with an Akso board on firmware 3.0.1.0.

## Mutable Instruments and Axoloti patches on Akso

### Mutable Instruments algorithms

Akso ships ports of the open-source **Mutable Instruments** modules designed by **Émilie Gillet**, brought to Axoloti by **Johannes Taelman** and **Mark Harris**:

| Module | Akso objects | What it is |
|---|---|---|
| Braids | `osc/brds/*` (40 objects) | macro oscillator, one object per model |
| Clouds | `fx/clds/*` | granular texture processor, pitch shifter |
| Rings | `fx/rngs/*` | resonator, with chorus, reverb and ensemble |
| Elements | `fx/lmnts/*` | modal synthesis voice |
| Warps | `fx/wrps/*` | signal cross-modulator, vocoder |
| Streams | `fx/strms/*` | envelope follower, dynamics |
| Clouds/Rings effects | `sss/MI/FX/*` (community) | glitch, multi-effect, room delay |

As shipped, several of them did not compile together or crashed the board. This repository adapts them to Akso's compiler (GCC 8) and STM32H7 board:

- the Clouds and Rings headers, present in both libraries, share a common include guard, so that factory and community effects can be used in the same patch ([fix 2](#2-duplicate-mutable-instruments-headers--include-guard));
- functions without `return`, harmless with Axoloti's old compiler but fatal with GCC 8, are fixed in `sss/MI/FX` and across the libraries ([fix 3](#3-functions-without-return--board-crash));
- Elements runs without an SD card instead of reading address 0 ([fix 4](#4-elements-without-an-sd-card--board-crash));
- Braids now works inside subpatches, so it can be used in polyphonic voices ([fix 10](#10-includes-missing-in-subpatches--akso-fixjar)).

Every module was then checked on the board, with its DSP load measured: see the test patches `1_braids.axp`, `4_elements_alone.axp`, `5_clouds.axp`, `6_rings.axp`, `7_warps_streams.axp` and `8_sss_fx.axp` ([Test patches](#test-patches-patches)).

### Factory and community patches of the original Axoloti

Akso's two libraries come from Axoloti: `akso-factory` holds the original factory objects, help files and demos, and `akso-community` the objects and patches shared by Axoloti users over the years. Many of them were written for the original Axoloti software and its STM32F4 processor, and failed on Akso. This repository integrates them and adapts them to Akso:

- **Patcher and code generation**: tables and objects referenced from a subpatch ([fix 1](#1-tables-and-other-objects-referenced-from-a-subpatch--akso-fixjar)), missing or renamed objects ([fix 5](#5-missing-objects-zombies--akso-fixjar), [fix 8](#8-help-file-distinfaxh)), `parent` used in object code ([fix 6](#6-parent-not-reachable-from-object-code--akso-fixjar)), duplicate subpatch controls ([fix 9](#9-duplicate-subpatch-control--akso-fixjar)) and `#include`s missing in subpatches ([fix 10](#10-includes-missing-in-subpatches--akso-fixjar));
- **Object code**: `script` objects ([fix 7](#7-script-objects--static-thread-function)), missing `return`s in about 140 objects ([fix 3](#3-functions-without-return--board-crash)), and community objects written for the STM32F4 (SD card, OLED displays, granular objects: [fix 11](#11-community-objects-written-for-the-stm32f4)).

Result, compiling every help and demo patch:

| Library | Before | With all fixes |
|---|---|---|
| Factory (Axoloti factory help files and demos) | 171 of 182 (before fixes 5 to 9) | 179 of 182 |
| Community (patches shared by Axoloti users) | 920 of 1,389 (before fixes 10 and 11) | about 1,100 of 1,389 |

The remaining failures and their causes are listed in [Known limitations](#known-limitations).

## Quick install

macOS only (see [Overview](#overview)).

```bash
git clone https://github.com/ericdevcire/Akso-Patcher-Reborn.git && cd Akso-Patcher-Reborn
./install.sh
```

Quit Akso before running the script. It does four things:

1. If `/Applications/Akso.app` is missing, it downloads the original Akso 3.0.1 app from this project's [Release](#akso-app-and-source-kept-in-this-projects-release) (about 340 MB, checksum verified) and installs it.
2. It removes the quarantine attribute from `/Applications/Akso.app`. The app is not signed, and macOS refuses to open it otherwise.
3. It copies `akso-fix.jar` into the app and puts it first on the classpath in `Contents/Resources/config.json`. The original file is saved as `config.json.orig`. If ST's STM32CubeProgrammer is installed, it is linked into the app for DFU firmware upload.
4. It clones the `akso-factory` and `akso-community` libraries (branch `3.0.1`) into `~/Library/Akso` if they are not there, applies the library fixes and installs the new `REBORN` objects. If a library cannot be cloned (no network, or the upstream repository is gone), it is installed from its full copy in `libraries/`, which already contains the fixes.

| Option | Effect |
|---|---|
| `./install.sh --app` | Installs only the application fix (`akso-fix.jar`). |
| `./install.sh --libs` | Installs only the library fixes and the `REBORN` objects. |
| `./install.sh --jre` | Replaces the bundled Java 11 with Temurin 21 (see fix 12). |
| `./install.sh --jre-restore` | Puts the original Java 11 back. |
| `./install.sh --firmware` | Puts the firmware with the SD card fixes in the app (see fix 16); Akso then offers to flash it. Not part of the default install. |
| `./install.sh --firmware-restore` | Puts the original firmware back in the app; flash it again from Akso. |
| `./install.sh --uninstall` | Removes everything: restores `config.json` and the original Java, deletes the jar, reverts the library patches and removes the `REBORN` objects. |

The script can be run again safely: it detects fixes already applied. Default paths can be changed with the `AKSO_APP` and `AKSO_LIB` environment variables.

> **Warning:** if Akso syncs or updates its libraries (*Libraries* menu), the modified files may be overwritten. Run `./install.sh --libs` again afterwards.

## Akso app and source kept in this project's Release

Zrna Research has published no software update since November 2020. So that the board stays usable even if Zrna's downloads disappear, this project's GitHub Release **`akso-3.0.1`** keeps:

| File | Contents |
|---|---|
| `Akso-3.0.1-macOS.zip` (337 MB) | the original Akso 3.0.1 app for macOS, unmodified: Patcher, Java 11, ARM compiler (GCC 8.3), ChibiOS, firmware. Only ST's STM32CubeProgrammer is removed (see below). |
| `akso-source-2937859.tar.gz` (299 MB) | the complete Akso source (`zrna-research/akso`, commit `2937859`, 7 September 2020, the revision of this app), with the ARM toolchains for macOS, Windows and Linux. |
| `SHA256SUMS.txt` | checksums of both files. |

`install.sh` downloads the app from there when `/Applications/Akso.app` is missing. Akso is under GPL v3, so this redistribution is allowed, with its source.

Notes:

- **STM32CubeProgrammer** is ST's proprietary software and is not redistributed. It is only needed to flash the firmware over DFU (`platform_osx/upload_fw_dfu.sh`). Install it from [st.com](https://www.st.com/en/development-tools/stm32cubeprog.html), then run `./install.sh --app` again: it is linked into the app automatically.
- In the source archive, a few large files stored with Git LFS upstream are only LFS pointers: the Java 11 JDK archives (available from [Adoptium](https://adoptium.net)), `make-4.3-built-osx.tar.gz` and a ChibiOS FatFS documentation zip. The built macOS app contains what they provide.
- **Source of the other GPL components.** The app also contains three GPL programs built by others. Their corresponding source is available from their publishers:
  - GNU Arm Embedded Toolchain 8-2019-q3-update (`arm-none-eabi-gcc` 8.3.1), by Arm: [source archive](https://armkeil.blob.core.windows.net/developer/Files/downloads/gnu-rm/8-2019q3/RC1.1/gcc-arm-none-eabi-8-2019-q3-update-src.tar.bz2) (168 MB);
  - AdoptOpenJDK 11.0.8+10 (Java runtime), GPL v2 with Classpath exception: [source](https://github.com/AdoptOpenJDK/openjdk-jdk11u/releases/tag/jdk-11.0.8%2B10);
  - GNU make 4.3: [source](https://ftp.gnu.org/gnu/make/make-4.3.tar.gz).

  ChibiOS, the STM32 drivers, CMSIS and the Mutable Instruments code are included as source in the app itself.
- Only the macOS app is kept. Windows and Linux apps can be built from the source (`packr-*.json`), which was not tested.

## Repository layout

```
COPYING                    GNU GPL v3, full text
dist/                      Release files, not in git (see .gitignore)
LICENSE.md                 licence terms, by folder
install.sh                 install / uninstall
firmware-fix/
  src/                     modified firmware sources (SD card fixes, fix 16)
  firmware.patch           the same changes, as a diff against the app's firmware
  build.sh                 rebuilds the firmware with the app's sources and GCC 8
  build/axoloti.bin, .elf  the built firmware (installed by ./install.sh --firmware)
app-fix/
  src/axoloti/…            sources of the Java fix (73 classes: codegen, presets, UI themes & micro-graphs, host Live engine & DSP nodes)
  akso-fix.jar             compiled classes (Java 8, loaded before Axoloti.jar)
  build.sh                 rebuilds the jar against the app's Axoloti.jar
  test/PresetTest.java     automated test of the preset system
  test/HostLiveTest.java   automated test of the standalone Host Live engine
libraries/
  akso-factory.patch       library fixes, as git diffs
  akso-community.patch
  akso-community-AUTHORS.md  contributors of the community library, by folder
  akso-factory/…           the whole factory library (797 files), fixes and CV inlets included
  akso-community/…         the whole community library (4,044 files), fixes included
objects/REBORN/           MIDI objects (`pgm patch`, `pgm preset`, help patch)
objects/REBORN/ctrl/      host-side parameter automation looper (`automation.axo`)
objects/REBORN/env/       probabilistic looping envelope (`adsr_chance.axo`)
objects/REBORN/osc/       morphing, hybrid & resonator oscillators (`osc_morph.axo`, `osc_hybrid.axo`, `osc_reson.axo`)
objects/REBORN/lfo/       morphing & quad drift LFOs (`lfo_morph.axo`, `drift_quad.axo`)
objects/REBORN/filter/    4-character multimode VCF (`vcf_character.axo`)
objects/REBORN/fx/        stereo SDRAM FX (`granular.axo`, `tape_heads.axo`, `creative_looper.axo`)
objects/REBORN/nam/       NAM objects: amp (nam_amp.h, tone-3000 engine in t3k/), cab IR loader (nam_cab.h)
objects/nam/               example NAM model, converted (installed in ~/Library/Akso/nam)
patches/                   test patches (see Tests)
patches/bank_test/         SD bank and preset test patches
tools/                     test, analysis, MIDI and NAM conversion tools
```

**Both libraries are complete.** `libraries/akso-factory/` and `libraries/akso-community/` hold the whole libraries, at the revisions below with the fixes applied (checked: each copy is exactly the upstream revision plus its `.patch`). They keep the Axoloti and Akso heritage available even if Zrna Research's repositories disappear.

- `akso-factory`: the original Axoloti factory objects, help files and demos, under GPL v3.
- `akso-community`: the objects and patches shared by Axoloti users (the former *axoloti-contrib* library, 44 contributor folders, about 2,400 objects and 1,500 patches and help files). **Every file keeps its author**, in its `<author>` field and in its contributor folder. [`libraries/akso-community-AUTHORS.md`](libraries/akso-community-AUTHORS.md) lists the contributors by folder. These files are not covered by this project's licence (see [Licence](#licence)).

The library patches apply to these revisions of the `3.0.1` branch:

| Repository | Commit |
|---|---|
| [zrna-research/akso-factory](https://github.com/zrna-research/akso-factory) | `a967995852ca7cf9354b668a0b6e77cbfa959485` |
| [zrna-research/akso-community](https://github.com/zrna-research/akso-community) | `5a23d68e4bff2db5e80945adae517e4caf7596de` |

`akso-fix.jar` replaces or adds classes without modifying `Axoloti.jar`. Each replaced class is a copy of the Akso source with marked changes (`Akso fix` comments), checked with `javap` to keep the same public interface. To rebuild the jar: `app-fix/build.sh` (needs JDK 9 or later).

## What's new

Everything added to the Akso interface (menus, dialogs, log messages, `REBORN` objects) is in English, like the rest of Akso.

### Standalone Live mode (without Akso Core)

You can now run patches live directly on your computer, with **no Akso Core board connected**, using your computer's Audio and MIDI interfaces.

- **Automatic `Live (Host)` mode**: when no Akso Core is connected, the patch window's *Live* checkbox and *Patch > Live* menu item remain enabled and display **`Live (Host)`** (`HostLivePatchBinder`). Ticking it starts a real-time host session (`HostLiveSession`) instead of compiling for the STM32H7.
- **Host Audio & MIDI engine**:
  - **Audio** (`HostAudioIO`, `javax.sound.sampled`): runs at Akso's native **48 kHz stereo**, slicing host buffers into **16-sample k-rate blocks (3,000 Hz)**, with a NaN guard and soft limiter on the output and a real-time DSP load meter.
  - **MIDI** (`HostMidiIO`, `javax.sound.midi`): receives hardware/virtual MIDI inputs and on-screen keyboard events through a lock-free queue, and sends `midi/out/*` messages to the selected MIDI output.
- **Graph execution & unlocked live editing (hot-swap)**: `HostPatchGraph` compiles the patch into a topologically sorted node graph (handling feedback cycles with a 1-block delay, like Akso), with typed signal buses, embedded subpatches and `.axs` objects, polyphonic voice allocation, and shared named delay buffers and tables (`HostPatchContext`). Unlike hardware *Live* mode, the patch stays **unlocked** in `Live (Host)` mode: adding, deleting or rewiring objects and cables atomically hot-swaps the DSP graph on the fly while preserving the state of existing nodes.
- **Host DSP node library** (`HostNodeRegistry`, `axoloti.live.host.nodes.*`): covers the core factory library and `REBORN` objects across 7 modules:
  - **Audio & MIDI**: `audio/in*`, `audio/out*`, `midi/in/*` (`keyb`, `cc`, `bend`, `clock`, `pgm`…), `midi/out/*`;
  - **Oscillators**: `osc/*` (sine, saw, tri, square, phasor, pwm, supersaw, Braids, noise…) and `REBORN/osc/osc_morph`;
  - **Filters**: `filter/*`, `kfilter/*` and `REBORN/filter/vcf_character`;
  - **Envelopes & LFOs**: `env/*`, `pulse/*`, `lfo/*` and `REBORN/lfo/lfo_morph`;
  - **Mix, Dynamics & Distortion**: `mix/*`, `gain/*`, `dyn/*`, `dist/*`, `spat/*`;
  - **Effects**: `delay/*`, `reverb/*` (`fdn4`…), `fx/*` (chorus, flanger, Rings, Clouds, `REBORN/fx/granular`), `nam/*`;
  - **Utilities, Tables & Displays**: subpatch I/O, displays (VU, scope, bar, int, frac, bool), `ctrl/*`, `const/*`, `math/*`, `logic/*`, `conv/*`, `mux/*`, `demux/*`, `sel/*`, `rand/*`, `timer/*`, `table/*`, `wave/*` (local WAV playback from the patch folder), `string/*`, `util/*`.
  Unmapped community objects fall back cleanly to a non-crashing passthrough node (logged once).
- **Preferences**: *File > Preferences* includes a new **Host Audio & MIDI (Live without Core)** section (`PreferencesFrame`) to configure:
  - **Audio Output** (with a **Test Audio** button that plays a short 440 Hz tone);
  - **Audio Input** and **Buffer size** (`32`, `64`, `128`, `256`, `512` or `1024` frames);
  - **MIDI Input** (*All MIDI Inputs*, a specific port, or *None*) and **MIDI Output**;
  - **Refresh** to re-scan connected audio and MIDI devices.
  Saving Preferences reloads the audio/MIDI devices live without restarting Akso.
- **Seamless Core handoff**: when no Core is connected, `CConnection` routes *Live* stop, preset recall, and UI keyboard MIDI directly to `HostLiveSession`. As soon as a physical Akso Core connects, any running host session stops automatically and the checkbox returns to normal hardware **`Live`** mode.

**Checked**: automated headless test without a board (`app-fix/test/HostLiveTest.java`: Audio/MIDI device enumeration, Preferences persistence, full synth chain `MIDI → Saw → SVF → VCA/ADSR → FDN4 → AudioOut`, oscillator tuning at 440 Hz with DC offset and waveform checks, and live hot-swap adding/deleting nodes while running).

### Redesigned UI and interactive micro-graphs

- **Themes**: new **Atelier Light** (default) and **Atelier Dark** themes (`Theme.java`), keeping full XML and binary compatibility with upstream Akso themes.
- **Vector controls & cables**: redesigned anti-aliased knobs, sliders, radio buttons, checkboxes, number boxes, displays (VU, scopes, bars, LED strips), and smooth Bezier patch cables (`NetView`, `AxoObjectInstanceView`).
- **Interactive micro-graphs**: collapsible host-side visualizations embedded directly inside object boxes (`MicroGraphFactory`, `MicroGraphPanel`), running 100 % on the host JVM (**0 % Core DSP overhead**). Available across oscillators, LFOs, filters, envelopes, dynamics, distortion/NAM, delays, reverbs, mixers, granular processors, and loopers.
- **Embedded playable MIDI keyboard**: `midi/in/keyb*` objects include a retractable 2-octave playable piano keyboard (`KeyboardMicroGraph`) with click/drag glissando, vertical velocity response, and ◀ / ▶ octave shift. It sends MIDI live to the connected Akso Core or, when no Core is connected, to the standalone Host Live engine.
- **Live-synced *Open Recent* menu**: *File > Open Recent* (`RecentFileMenu`) now stays in sync with `Preferences` immediately without restarting Akso.

### Parameter automation looper: `REBORN/ctrl/automation`

A host-side multi-target parameter automation recorder and looper (**0 % STM32H7 Core DSP/RAM overhead**, `AutomationMicroGraph`):

- Drag the **`+ Target`** handle onto any knob in the patch to add an automation track row.
- Click the red dot on a row to **arm**; moving the target knob starts **recording** (up to ~30 s at 60 Hz); clicking the dot again stops recording and starts **looping**.
- A coloured ring around the target knob shows live state (red while armed/recording, green while playing).
- You keep live delta control on the target knob during playback (in Host Live mode, `AutomationModulator` feeds the modulated value lock-free to the DSP engine while keeping the UI knob stationary under user control), plus per-target **Amp** and **Offset** mini-knobs and global `run` (play/pause) and `speed` controls.
- **Saved with the patch**: recorded automation tracks are stored inside the `.axp` file via a hidden `data` attribute and restored when the patch is reopened.

### New synthesis and effect objects (`REBORN`) & factory CV inlets

Four new DSP objects in `objects/REBORN/` (installed by `./install.sh --libs`), each paired with an auto-expanded interactive micro-graph:

| Object | Description |
|---|---|
| `REBORN/osc/osc_morph` | PolyBLEP anti-aliased morphing oscillator (continuous Sine → Triangle → Saw → Square → Noise), with Thru-Zero PM / Exp FM, Ring / AM, and hard sync. |
| `REBORN/lfo/lfo_morph` | Morphing LFO (Sine → Triangle → Saw → Square → Random/Noise), with k-rate Phase / Rate FM, Ring / AM, reset trigger, and bipolar + unipolar outputs. |
| `REBORN/filter/vcf_character` | Multimode character VCF (LP / BP / HP / Notch) with 4 analog-modeled characters: Moog (24 dB Ladder), Korg MS-20 (12 dB Sallen-Key), Oberheim SEM (12 dB SVF), Acid 303 (18 dB Diode Ladder), plus 2× oversampling, input drive, keytrack, and bipolar modulation attenuverter. |
| `REBORN/fx/granular` | Stereo real-time granular processor with SDRAM buffer (1.36 s to 10.9 s), 8 overlapping Hann-windowed grains, ±24 st pitch shift, position spray, stereo spread, feedback cloud, freeze, and reverse. |

**Factory CV modulation inlets**: `*_cv` modulation inlets have also been added across ~60 factory objects (`env/*`, `pulse/*`, `filter/*`, `kfilter/*`, `mix/mix 1..8*`, `dyn/comp`, `spat/pan`, `reverb/fdn4`, and Mutable Instruments `fx/clds/pitchshifter`, `fx/rngs/*`, `fx/strms`, `fx/wrps`) so their parameters can be modulated directly by CV, LFOs, or envelopes.

### Whole-patch presets: Preset menu

The original preset system (*Recall / Edit* bar, controls included in a preset one by one) is replaced: **a preset stores and recalls the state of every control of the patch.**

**Toolbar of the patch window**

- a drop-down list of the presets: choosing one recalls it;
- ◀ ▶: previous / next preset (wraps around);
- ☆ / ★: add the current preset to the favourites, or remove it;
- **+**: new preset from the current state of all controls.

**Preset menu** (between *Board* and *Window*)

- **Favourites** at the top (★), for quick recall;
- **All presets**, numbered. This number is the one recalled by Program Change or CC with `REBORN/pgm preset`;
- *New Preset (Current State)…*, *Save Current State to “…”*, *Rename…*, *Duplicate*, *Delete…* (asks for confirmation), *Favourite*;
- *Move Up* / *Move Down*: changes the number of the preset, and so its Program Change.

The commands act on the current preset, the one ticked in the list. All of them can be undone with *Edit > Undo*. Without *Live*, recalling a preset only changes the editor; with *Live*, the values are also sent to the board. The list follows preset changes made by MIDI: it shows the preset whose values match the controls.

The right-click *Preset* submenu of each control and the small **P** to the right of the knobs, used by the old system to include a control in a preset, are removed.

**Storage.** The values stay where Axoloti keeps them, in the `<presets>` list of each control in the `.axp`, and are compiled into the patch: `pgm preset` recalls them without a computer, including for a patch stored in the board's flash. Names and favourites are in a new `<presetbank>` block of the `.axp`. The number of presets and entries (*Patch > Settings*) follows the list automatically.

A patch made with the old system opens with its presets named "Preset 1", "Preset 2"… On the first change, each of them is completed with the current value of the controls it did not contain, so that every preset sets the whole patch.

**Limitations**

- A preset added in *Live* beyond the size compiled into the running patch can only be recalled by MIDI after the patch is sent again (untick and tick *Live*). A log message says so.
- The fix also prevents the editor from sending the board a preset table larger than the running patch's: the firmware writes it without a size check.
- The inner controls of a subpatch are not in the presets; the ones it shows on its parent (*on parent*) are.
- A `.axp` containing `<presetbank>` no longer opens in an Akso without this fix.
- Every preset holds every control: the table takes *presets × controls × 8* bytes of memory. A warning is shown above 40 KB.

**Checked**: automated test without a board (24 checks: add, rename, favourite, duplicate, move, delete, recall, undo, save and reload, generated code), and on the board with `patches/bank_test/presets_test.axp` (recall from the menu and with ◀ ▶ in *Live*, Program Change, add in *Live*, undo, rename, favourite, duplicate, delete).

### Changing preset or patch by MIDI

Two new objects in the `REBORN` folder of `akso-factory` (Factory library) (installed by `./install.sh --libs`). The help patch `REBORN/pgm.axh` shows both. Put them at the top level of the patch.

#### Change preset: `REBORN/pgm preset`

Recalls a preset of the running patch by MIDI, instantly and without reloading the patch. It works without an SD card.

Source, to choose:

- **Program Change on a different channel from patch changes** (recommended). For example, PC on channel 1 to change patch and PC on channel 2 to change preset. Almost all pedalboards and keyboards can send PC on a chosen channel.
- **A CC** (number adjustable, 20 by default), whose value selects the preset. Handy if the channel already carries patch PCs, or with a controller that only sends CCs.

Settings and outputs:

- `channel`: the patch's channel (*Patch > Settings*), a fixed channel 1 to 16, or omni.
- `zero`: meaning of value 0. *0 = preset 1* (default), or *0 = init*, which restores all the patch's starting values.
- A value beyond the number of presets is ignored, and the `preset` output keeps the last preset actually applied.
- Outputs: `preset`, the last preset applied, and `trig`, a pulse on every change.

If `pgm patch` and `pgm preset` both listen to PCs on the same channel, one PC changes both patch and preset. Separate them by channel, or switch `pgm preset` to CC.

A preset changes the controls at once, which can click on a volume or a filter frequency; Akso's `math/smooth` object softens these jumps.

Checked on the board with `patches/11_pgm_presets.axp` (Program Change) and `patches/12_pgm_presets_cc.axp` (CC 20):

- PC 1 and PC 2 on channel 2 apply presets 2 and 3, and the editor follows;
- a PC on channel 3 is ignored, as is a PC in CC mode;
- CC 20 = 1 applies preset 2;
- a number beyond the number of presets is ignored.

#### Change patch: `REBORN/pgm patch`

A **Program Change** loads the patch with that number from the **patch bank on the SD card**. The Akso firmware can only load another patch from the SD card, so a micro-SD card is needed in the board.

> **Works with the firmware fix.** With the original firmware, the board crashes whenever it loads a patch from the SD card. Install [fix 16](#16-sd-card-reads-crash-the-board--firmware-optional-installsh---firmware) (`./install.sh --firmware`, then flash from Akso): Program Change then switches between the bank's patches, and the startup patch boots. See [SD card reading](#sd-card-reading) below.

- PC 0 loads the 1st patch of the bank, PC 1 the 2nd, and so on.
- With *Bank Select* (CC0 or CC32), the number becomes `bank × 128 + PC`.
- A PC naming the patch already running is ignored.
- A number outside the bank loads the SD card's startup patch (`start.bin`).
- Without a mounted SD card, the PC is ignored (with a log message) and the running patch carries on.
- Channel: the patch's channel, a fixed channel 1 to 16, or omni.
- Outputs: `index`, the number of the running patch in the bank (negative if it was not loaded from the bank), and `pgm`, the last PC received.

**Every patch of the bank must contain this object, at the top level.** The running patch is the one listening to Program Changes: a patch without it no longer reacts.

Preparing a bank with `tools/bank.py`:

```bash
python3 -I tools/bank.py my_bank.axb synth.axp bass.axp fx.axp             # checks
python3 -I tools/bank.py my_bank.axb synth.axp bass.axp fx.axp --add        # adds pgm patch where missing
```

The script writes the `.axb` index, lists "PC n -> file" and warns about patches without `pgm patch`. `--add` first saves each modified patch as `.axp.before-pgm`. `--channel 1..16|patch|omni` and `--bank none|cc0|cc32` set the added object (the older French options `--ajouter` and `--canal` still work). Patches must have different names: on the SD card only the name counts. Then, in Akso:

1. open `my_bank.axb` (*File > Open*), or build the bank by hand with *File > New patch bank*;
2. with the board connected and its SD card in, click **Upload Patch Bank**. Each patch is compiled and sent as `/<name>/patch.bin`, with the index `/index.axb`;
3. to start on the 1st patch, also send it as the startup patch (*Patch > Upload to SDCard as startup* in the patch window).

#### SD card reading

**Working with the firmware fix 16** ([SD card reads crash the board](#16-sd-card-reads-crash-the-board--firmware-optional-installsh---firmware)). Checked on the test board on 10 December 2026 (SDHC 32 GB, FAT32):

- the startup patch `/start.bin` boots, and Akso connects;
- Program Change with `pgm patch` loads the bank's patches from the card (`pcA` ⇄ `pcB`), with no error and no USB drop;
- *Board > File manager > Refresh* lists the whole card, including folders and long names copied from the Mac.

Files added from the Mac (folders, long names, macOS hidden files `._*`, `.Spotlight-V100`, `.Trashes`, `.fseventsd`) are harmless.

**With the original firmware**, writing to the card works, but loading a patch from it crashes the board: a Program Change drops the USB connection, and a card holding `start.bin` makes the board hang at boot (seen over USB, but it does not answer Akso). Delete or rename `start.bin`, or boot without the card. Listing a folder whose path is longer than about 64 characters also corrupts memory.

**After any firmware change, send the card's patches again** (*Upload to SD Card as startup*, *Upload Patch Bank*): a patch compiled for another firmware crashes the board, which restarts in a loop if that patch is `start.bin`. Test files are in `patches/bank_test/`.

#### Testing without a MIDI controller

`tools/midi_send.swift` sends MIDI from the Mac:

```bash
swift tools/midi_send.swift list             # list the Mac's MIDI outputs
swift tools/midi_send.swift pc 1 2           # Program Change 2 on channel 1
swift tools/midi_send.swift cc 2 20 1        # CC 20 = 1 on channel 2
```

The output used is the first whose name contains "akso". To target another one: `MIDI_OUTPUT="name"`.

### Neural Amp Modeler: `nam/amp` and `nam/cab`

[Neural Amp Modeler](https://www.neuralampmodeler.com) (NAM), by **Steven Atkinson**, captures guitar amps and pedals as neural networks. Two objects bring the NAM plugin (and plugins built on it, such as Gateway) to the Akso board, split so that each can be used alone:

- **`nam/amp`** runs NAM **A2** models, with the plugin's options except *Slim* and the IR;
- **`nam/cab`** is the cab IR loader. Place it after `nam/amp`, or after any other amp or distortion.

`nam/amp` controls:

| Control | Range | Default (as the plugin) |
|---|---|---|
| `input` | −20…20 dB | 0 |
| `gate`, `threshold` | on/off; knob 0…64 = −100…0 dB (display `thrdB`) | on, 12.8 = −80 dB |
| `tone`, `bass`, `middle`, `treble` | on/off; knobs 0…64 = 0…10 | on, 32 = 5 |
| `output` | −40…40 dB | 0 |
| `mode` | 0 normalized (−18 dB loudness), 1 raw, 2 calibrated | 0 |
| `calibrate`, `callevel` | match the input to the model's level; Akso input level at full scale, dBu | off, 12 |

Attribute: `model` (the converted model). Displays: model loaded, gate threshold in dB, and the object's own CPU load in permille.

`nam/cab`: control `bypass` (signal unchanged); attributes `ir` (the converted IR) and `taps` (maximum IR length: 256, 512, 1024 or 2048, default 1024; longer IRs are cut); displays: IR taps in use and the object's CPU load in permille.

**Signal chain.** `nam/amp`: input gain → noise gate (detection on the input) → model → gate gain → tone stack (low shelf 150 Hz, peak 425 Hz, high shelf 1.8 kHz) → 5 Hz DC blocker → output gain; then `nam/cab`. The plugin applies the IR before the DC blocker and the output gain; as all three are linear, the order gives the same sound.

**Models.** Only **A2-Lite** fits: the A2-Full model alone needs about five times the board's processing power. An A2 file usually holds both sizes (a *SlimmableContainer*); the converter keeps its Lite model. A1 models (WaveNet "standard", LSTM…) are not supported.

**Loading.** The model and the IR are **embedded in the patch when it is compiled**: no SD card is needed, and this works with the original firmware, whose SD reads crash the board (see [SD card reading](#sd-card-reading)). Convert them first:

```bash
python3 -I tools/nam2akso.py "My amp.nam" "My cab.wav"
```

The headers go to `~/Library/Akso/nam/` (`My_amp.h`, `My_cab.h`). Set the `model` attribute of `nam/amp` and the `ir` attribute of `nam/cab` to these file names, then compile the patch. `./install.sh --libs` also installs the example model `A2_example.h` (from NeuralAmpModelerCore). A WAV IR may be 16, 24 or 32-bit or float, mono or stereo (first channel used), at any sample rate: like the plugin, it is resampled to 48 kHz and gets −18 dB, folded into its coefficients.

**Engine.** The network runs on the **tone-3000/embedded** engine (`a2lite-b16`, hand-written Cortex-M7 assembly, MIT licence), unchanged. Measured on the board: **65,000 cycles per 16-sample block, 41 % of the CPU**. `nam/cab` should cost about 19 cycles per tap and block: about 12 % for 1,024 taps, 25 % for 2,048 (estimate, not yet measured). Memory: about 95 KB of the 116 KB of fast internal RAM for `nam/amp`, 9 or 17 KB for `nam/cab` (1,024 or 2,048 taps) (the network state must stay there: from SDRAM it is 8 times slower).

**Checked**:
- on the Mac, against NeuralAmpModelerCore: the engine within −133 dB (Akso's GCC 8.3, through tone-3000's Cortex-M7 emulator); against AudioDSPTools, the code of the plugin's DSP: gate within −142 dB, tone stack within −70 dB (single precision), IR within −123 dB;
- compilation with Akso: the help patches, `13_nam_amp.axp`, and `nam/amp` + `nam/cab` with a 1,024 and 2,048-tap IR;
- **not yet measured on the board** with the whole chain.

Credits: NAM, NeuralAmpModelerCore, NeuralAmpModelerPlugin and AudioDSPTools © Steven Atkinson; tone-3000/embedded © TONE3000. All MIT, see [LICENSE.md](LICENSE.md).

## Fixes

### 1. Tables (and other objects) referenced from a subpatch — `akso-fix.jar`

**Symptom.** A patch that uses a table of the parent patch from a subpatch does not compile, for example when the subpatch contains `table/read` with the reference `../mytable`. The error is:

```
error: 'class rootc::instance…' has no member named 'parent'
```

This affects, among others, the `table.axh` help file and the factory demo `granular_verb`.

**Cause.** The code generator (class `axoloti.codegen.patch.object.AxoObjectInstancePatcherCodegenView`, in `Axoloti.jar`) turns `../x` into `parent->parent->instancex_i`. But the C++ class generated for a subpatch has no `parent` member: it was commented out in Akso.

**Fix.** A fixed version of this class in `akso-fix.jar`:

- declares `parent` in the subpatch class and in its `voice` class (polyphonic subpatches);
- sets it in `Init()` and passes it on to the voices (`v->parent = this->parent`).

### 2. Duplicate Mutable Instruments headers — include guard

**Symptom.** A patch mixing the factory Clouds/Rings effects (`fx/clds`, `fx/rngs`) with the community `sss/MI/FX` effects does not compile, because of redefinitions of the `rings_fx::…` and `clouds_fx::…` classes.

**Cause.** `rings_fx.h` and `clouds_fx.h` exist in two places. `#pragma once` only works for the same file path, so the same class is included twice.

**Fix.** These 4 files now share a common guard (`#ifndef AKSO_RINGS_FX_H_` / `AKSO_CLOUDS_FX_H_`):

- `akso-factory/objects/fx/rngs/rings_fx.h`
- `akso-factory/objects/fx/clds/clouds_fx.h`
- `akso-community/objects/sss/MI/FX/rings_fx.h`
- `akso-community/objects/sss/MI/FX/clouds_fx.h`

### 3. Functions without `return` — board crash

**Symptom.** With the `sss/MI/FX` effects (glitch, multifx, roomdelay), the board crashes right after the patch loads. The log shows `Control transfer failed`, then the board disconnects and reconnects over USB.

**Cause.** Many objects written for Axoloti declare functions returning a value (`int32_t`, `msg_t`…) without any `return` statement. Axoloti's old compiler tolerated this in practice. With Akso's GCC 8 it is undefined behaviour: the compiler may assume the end of the function is never reached, and the generated code runs off into the weeds.

**Fix.**

- In `sss/MI/FX/glitch`, `multifx` and `roomdelay`, the 21 functions concerned became `void`, since their return value is never used.
- For the rest of the library, every object variant (3,208) was compiled to collect the `-Wreturn-type` warning. The 220 functions concerned, in about 140 objects, received a final `return {};`, marked `/* Akso fix: missing return */`.

The second point mostly covers thread functions (`ThreadX` / `ThreadX2`) of MIDI, GPIO, display and preset-manager objects, and the processing functions of many `sss/*` objects (osc, filter, fx, patt, lfo, edrum…). After the fix, no object triggers this warning any more.

### 4. Elements without an SD card — board crash

**Symptom.** `fx/lmnts` (Elements) crashes the board when no SD card holds `/shared/elements/smp_sample_data.raw` and `smp_noise_data.raw`.

**Cause.** When these files are missing, `loadElementsData()` does not set `elements::sample_table`. The exciter then reads address 0.

**Fix.** In `akso-factory/objects/fx/lmnts/lmnts.axo`, if loading fails, the allocated buffers are filled with silence and assigned to `sample_table`. The log then shows `Elements: no sample data on SD card, using silence`.

Elements thus works without an SD card, but the sample-based exciters stay silent. With an SD card, Akso copies the `.raw` files (object dependencies) and the sound is complete.

### 5. Missing objects ("zombies") — `akso-fix.jar`

**Symptom.** A patch containing a missing object does not compile, with unreadable gcc errors:

```
error: 'inlet_in' does not name a type
error: 'void rootc::Init()' conflicts with a previous declaration
```

The most common case is an object that was deleted, renamed or private to its author. An old comment that was not read properly gives the same error. The factory help files `patch/comment`, `patch/zombie`, `patch/zombie2` and `patch/annotations` all failed because of this.

**Cause.** Akso replaces the missing object with a "zombie" (the red box in the editor), but the code generator treats it as a normal object: it produces a nameless C++ class with untyped inlets and outlets.

**Fix.** `AxoObjectInstanceCodegenViewFactory` is replaced in `akso-fix.jar`:

- **Isolated zombie**, with no connection: it generates no code, like a comment, and the patch compiles.
- **Zombie connected to other objects**: compilation stops with a clear message, for example `Object not found: "hipass~" (instance "hipass_1"). Replace or delete it before compiling.` Compiling a patch with a missing link would be misleading.

### 6. `parent` not reachable from object code — `akso-fix.jar`

**Symptom.** An object that uses `parent` in its own functions does not compile: `'parent' was not declared in this scope`. This is the case of a script changing a patch parameter with `ParameterChange(&parent->PExch[...], ...)`, like the help file `script/param_automation.axh`.

**Cause.** In Akso, `parent` is only a parameter of `Init()` and `dsp()`, not a member of the object.

**Fix.** A new code generation view, `AxoObjectInstanceParentCodegenView`, adds a `parent` member to every object, set at the start of `Init()`, as fix 1 does for subpatches.

- In `Init()` and `dsp()`, the parameter of the same name hides this member and has the same value: existing code behaves as before.
- An object that already declares its own `parent` (`tiar/fx/nestVerb`) is left alone.
- It adds 4 bytes per object. Checked on the board with `2_tables.axp`.

### 7. `script` objects — static thread function

**Symptom.** The code of a `script/script` or `script/script2` object that reads its inlets or writes its outlets (`out1 = ...`) does not compile: `invalid use of member 'out1' in static member function`. This is the case of the factory demo `scripted_midi_drama`.

**Cause.** The user's script is placed in `static THD_FUNCTION(ThreadX2, arg)`. A static function cannot reach the object's variables, although the `ThreadX` wrapper already calls it as an instance method (`((attr_parent *)arg)->ThreadX2(arg)`).

**Fix.** `ThreadX2` becomes a member function in `script/script.axo`, `script/script2.axo` and `spectral/rfft 128.axo`, which used the same pattern.

### 8. Help file `dist/inf.axh`

This file used `hipass~`, the old Axoloti 1.0 name of `filter/hp1`; the object's `sha` fingerprint confirms the match. It is replaced with `filter/hp1`, with a cutoff of −64 (about 8 Hz, to remove the DC component).

The other old names (`dac~`, `osc~`, `rand~`, `square`…) are found automatically by Akso through their fingerprint and cause no problem.

### 9. Duplicate subpatch control — `akso-fix.jar`

**Symptom.** A subpatch no longer compiles: `redeclaration of 'const int rootc::PARAM_INDEX_…'`. In the editor, the same control appears twice on the subpatch object. Three conditions are needed:

- the subpatch contains a **polymorphic** object, i.e. a `.axo` file with several variants, such as `mix/mix 1 g`;
- a control of that object is shown on the parent (*on parent*);
- an inlet of that object is connected to another object.

This was the case of `midi/ctrl/mpe.axh`. A minimal case is provided: `patches/10_poly_param_minimal.axp`.

**Cause.** A polymorphic object changes variant depending on what is connected to its inlets. Akso then creates a new object and copies the old one's values into it. When copying the *on parent* option, the new object adds its control to the subpatch (`ParameterInstance.setOnParent`). The old object is deleted, but its control is never removed from the subpatch.

**Fix.**

- `axoloti.object.ObjectController` is replaced in `akso-fix.jar`. For a subpatch object, `addParameter()` first removes any control already present under the same name (the old variant's).
- As a safeguard, the subpatch code generation view also drops duplicate names.

Checked on the board with `patches/9_mpe_poly.axp`: a single `sub_osc_mix` knob, saved value kept, control sent live.

### 10. `#include`s missing in subpatches — `akso-fix.jar`

**Symptom.** An object that depends on a header file compiles on its own, but fails as soon as it is placed in a subpatch (`patch/patcher`). For example, with the factory Braids oscillators: `'braids_digital_deriv' does not name a type`.

**Cause.** `PatchModel.getIncludes()` only goes through the objects of the main patch. The `<include>`, `<depends>` and modules of objects placed in a subpatch are never written to `xpatch.cpp`.

**Fix.** `axoloti.patch.PatchModel` is replaced in `akso-fix.jar`. `getIncludes()`, `getDepends()` and `getModules()` now go down into subpatches and remove duplicates.

**Result.** 97 more community patches compile, about fifty of them using Braids. 25 subpatch patches that already compiled were rebuilt without regression.

### 11. Community objects written for the STM32F4

These objects target the original Axoloti's processor. They are adapted to Akso's STM32H7:

| Objects | Problem | Fix |
|---|---|---|
| 38 SD objects (`sss/table`, `rbrt/testing`, `jaffa/table`…) | `<include>chibios/ext/fatfs/src/ff.h</include>`, a path that no longer exists | `<include>ff.h</include>` (already in Akso's include path) |
| `tiar/HW/OLED*` (8 objects) | their `enum` reuses `LCDWIDTH`/`LCDHEIGHT`, macros of the Akso firmware; F4 I2C configuration (`OPMODE_I2C`) | `#undef` of both macros; I2C configuration of the factory object `gpio/i2c/config` (same pins PB8/PB9) |
| `jt/granular/grain*` (3 objects) | memory copy with the F4's DMA2D | copy by the CPU. On the H7, the DMA2D cannot read the DTCM and bypasses the data cache: it would give wrong results without any error |
| `rbrt/old/loop_multi_stereo` | missing brace, and an `else outlet_start = 0;` line lost compared with the mono version | aligned with `loop_multi` |

Result: 84 of the 90 patches using the OLED or `jt/granular` compile. **These objects are only checked at compile time**: the OLED needs an SSD1306 screen wired over I2C on PB8/PB9.

### 12. Interface crash — Java 21 (optional, `./install.sh --jre`)

**Symptom.** After a long session, the interface closes abruptly. The crash report shipped in the app (`Contents/Resources/hs_err_pid71548.log`) shows a SIGILL in `-[NSOpenGLContext setView:]` after 31 minutes of use.

**Cause.** The bundled JRE 11.0.8 draws the interface with OpenGL, the only Java renderer on macOS before Metal. OpenGL is deprecated on macOS.

**Fix.** `./install.sh --jre` replaces `Contents/Resources/jre` with **Temurin 21.0.13 JRE x86_64** from Adoptium, which draws with Metal:

- the archive URL and SHA-256 are fixed in the script;
- the old Java is kept in `jre-11-orig`, and `./install.sh --jre-restore` puts it back.

The JRE must stay x86_64, because `libusb4java` only exists as x86_64 on macOS.

Checks done on a copy of the app:

- Java 21 does pick `sun.java2d.metal.MTLGraphicsConfig`;
- the 9 test patches and the script/table demos compile, without reflective-access warnings;
- USB connection, *Live* with `8_sss_fx.axp` (DSP 76 %) and controls moved live, with no error in the log.

No long session was run: the disappearance of the 30-minute crash is not demonstrated yet.

### 13. Misaligned controls, knobs too fast — `akso-fix.jar`

- **Alignment.** In an object, controls and displays are stacked in a column that centred each row, so rows of different widths (`pitch` / `reso Q=0,9`, `vuLeft` / `vuRight`) looked shifted. They are now left-aligned, and within an object all names take the width of the longest one: knobs and displays form a straight column (new class `LabelColumn`).
- **Spacing.** A small margin separates the rows (2 points above and below) and each name from its control (4 points). Objects are therefore slightly taller; their position in the patch does not change.
- **Empty tooltip.** Hovering a knob sometimes showed a thin pale-yellow bar: an empty HTML tooltip. It is replaced by one line of text, or nothing when there is nothing to show.
- **Knobs turning too fast.** While a knob is turned, Akso moves the pointer back to where the drag started. On macOS this needs an accessibility permission. Without it, the pointer is not moved back: the distance from the click keeps growing and is added again on every movement, so the value races away. Controls now follow the movement since the previous event, and the pointer stays visible (vertical-drag cursor). A knob sweeps its whole range in 400 points of vertical movement; *Shift* or *Cmd* make it 10 times finer, both together 100 times. Arrow keys work as before. The pointer fix applies to every control; the 400-point range applies to knobs.

### 14. Old preset editing removed from controls — `akso-fix.jar`

With whole-patch presets (see [What's new](#whole-patch-presets-preset-menu)), the right-click *Preset* submenu of each control and the **P** indicator next to knobs no longer make sense: they are removed, in the normal patch view and in the alternative *Piccolo* view.

### 15. Library status flooding the log — `akso-fix.jar`

At startup Akso checks its libraries with git and wrote one log line per locally changed file (`modified: …`, `uncommited: …`). With the library fixes, that is several hundred lines in the main window. `axoloti.objectlibrary.AxoGitLibrary` is replaced: it now writes a single line per library, for example `community: 176 files changed locally (Akso fixes or your own edits)`. The per-file detail is still logged at `FINE` level.

### 16. SD card reads crash the board — firmware (optional, `./install.sh --firmware`)

**Symptom.** Loading a patch from the SD card crashes the board: a startup patch `/start.bin` makes it hang at boot (it is seen over USB but does not answer Akso), and a patch change by Program Change (`pgm patch`) drops the USB connection. Writing to the card works. See [SD card reading](#sd-card-reading).

**Cause.** The SD card controller of the STM32H7 (SDMMC1) copies data with its own DMA, directly to memory, behind the processor's data cache; ChibiOS's driver does no cache maintenance. The loader reads the patch into cached memory (0x24000000) that it has just filled with a test pattern through the cache, then writes the cache back: the stale cache lines overwrite the patch just read, and the board runs garbage. The same DMA cannot reach the DTCM, where patch objects keep their variables, so a patch object reading the card into its own buffer could not work either. The read timeout was set to infinite, which turned errors into hangs.

**Fix** (firmware, `firmware-fix/`):
- `fatfs_diskio_akso.c` replaces ChibiOS's `fatfs_diskio.c`: every read or write whose buffer is not in the non-cacheable SD memory (0x2407e000–0x24080000) goes through a 2 KB bounce buffer there, copied by the processor. This covers the patch loader, the patch bank index and patch objects that read or write the card;
- `sdcard.c`: the patch header read wrote 2,048 bytes into an 80-byte buffer; at most 3 segments are accepted (the size of that buffer); a read error returns an error instead of halting the board, and the `f_lseek` result is now checked;
- `pconnection.c` (file listing, *File manager > Refresh*): the folder path being listed had 64 bytes before the message to Akso in the same buffer, and a longer path overwrote memory; the message now starts at byte 1,024, paths are limited to 600 characters and folders to 4 levels, and the listing thread's stack goes from 1.5 to 3 KB;
- `cfg/mcuconf.h`: finite SD read and write timeouts.

**Install and flash.** Quit Akso, run `./install.sh --firmware`, open Akso and connect the board: Akso sees that the firmware differs and offers the update (*Board > Firmware > Flash* does the same). The original firmware is kept in the app (`firmware/akso-fix-orig/`); `./install.sh --firmware-restore` puts it back, then flash again. If flashing fails, the board can still be flashed over DFU (*Flash (Rescue)*, needs ST's STM32CubeProgrammer; hold switch 1 while powering on).

**Checked**: the original firmware rebuilds from the app's sources with the bundled GCC 8 (same size, one CMSIS math function scheduled differently); the fixed firmware builds without new warnings, and patches compile and link against it. On the board (10 December 2026): flashed from Akso (firmware ID `220F917B`); with the bank sent again, Program Change switches between `pcA` and `pcB` loaded from the card, with no error and no USB drop. With `pcA` sent again as startup patch, the board boots with the card and runs `/start.bin`, and Akso connects. *File manager > Refresh* lists the whole card, including folders and long file names copied from the Mac (macOS hidden files are left out, as before). The patch window open in the Patcher does not follow the change: Akso shows the patch now running in its main window (`running #1`, `/pcB/patch.bin`).

**Patches stored on the card must be sent again after a firmware change.** A compiled patch calls the firmware's functions at fixed addresses. With a firmware it was not compiled for, it crashes the board, which then restarts in a loop if the patch is `start.bin`. After `./install.sh --firmware` or `--firmware-restore`, send `start.bin` and the patch bank again from Akso (*Upload to SD Card as startup*, *Upload Patch Bank*). If the board is already restarting in a loop, take the card out and rename `start.bin` on the Mac.

## Tests

### Headless compilation

The application can compile a patch without opening a window:

```bash
cd /Applications/Akso.app/Contents/MacOS && ./Akso -runTest /path/to/patch.axp
```

Other modes: `-runAllTests`, `-runPatchTests`, `-runObjTests`. Do not run two Akso instances at the same time: they share the build folder `~/Library/Akso/build` and the USB connection.

`tools/runtest.sh log_dir files…` compiles a list of patches and prints OK/FAIL and the memory used.

### Preset test without a board

`app-fix/test/PresetTest.java` loads a patch, runs the Preset menu operations on a copy, then checks saving, reloading and the generated code:

```bash
R=/Applications/Akso.app/Contents/Resources; T=$(mktemp -d)
javac --release 8 -nowarn -cp $R/akso-fix.jar:$R/Axoloti.jar -d $T app-fix/test/PresetTest.java
cp patches/11_pgm_presets.axp $T/p.axp
(cd $R && jre/bin/java -cp akso-fix.jar:Axoloti.jar:$T PresetTest $T/p.axp $T/out.axp | grep -E '^(OK|FAIL|ALL)')
```

It prints `OK` or `FAIL` for each check, then `ALL OK` when everything passes.

### Host Live test without a board

`app-fix/test/HostLiveTest.java` tests Audio/MIDI device discovery, Preferences Audio/MIDI fields, topological graph execution, full synth DSP rendering, oscillator tuning, and live hot-swap:

```bash
R=/Applications/Akso.app/Contents/Resources; T=$(mktemp -d)
javac --release 8 -nowarn -cp $R/akso-fix.jar:$R/Axoloti.jar -d $T app-fix/test/HostLiveTest.java
(cd $R && jre/bin/java -cp akso-fix.jar:Axoloti.jar:$T HostLiveTest)
```

### Test patches (`patches/`)

DSP load measured on the board, with the fixes:

| Patch | Contents | DSP |
|---|---|---|
| `1_braids.axp` | the 41 Braids oscillator models | 51 % |
| `2_tables.axp` | 8, 16 and 32-bit tables (SRAM and SDRAM), write and read, `../table` subpatch | 6 % |
| `4_elements_alone.axp` | Elements alone | 88 % |
| `5_clouds.axp` | Clouds and pitch shifter | 66 % |
| `6_rings.axp` | Rings: resonator, chorus, reverb, ensemble | 32 % |
| `7_warps_streams.axp` | Warps, vocoder, Streams | 44 % |
| `8_sss_fx.axp` | community `sss/MI/FX` effects | 78 % |
| `9_mpe_poly.axp` | MPE synth (polyphonic subpatch, factory help `mpe.axh`) | 10 % |
| `10_poly_param_minimal.axp` | minimal case of fix 9 (compile only) | — |
| `11_pgm_presets.axp` | `pgm patch` + `pgm preset` (Program Change), 3 presets | — |
| `12_pgm_presets_cc.axp` | the same with `pgm preset` on CC 20 | — |
| `13_nam_amp.axp` | `nam/amp` with the example A2 model, then `nam/cab` (no IR: set its `ir` attribute) | to measure |
| `3_fx_without_elements.axp` | all MI effects except Elements | > 100 % |
| `akso_test_giant.axp` | everything at once | > 100 % |

The last two compile but **exceed the board's processing power**, and the board resets. They are only for testing compilation. To listen, use the per-family patches: the SLOT and BANK selectors switch between objects.

`patches/bank_test/` holds the SD bank test (`pcA.axp`, `pcB.axp`, `test_pc.axb`), the preset test patch `presets_test.axp` and `factory_min.axp`, a minimal patch without `REBORN` objects for SD startup tests.

`tools/gen_giant.py` regenerates the large patches:

```bash
python3 -I tools/gen_giant.py out.axp brds,fx,tab
```

Sections: `brds`, `fx`, `tab`. Filters: `nolmnts`, `lmntsonly`, `only:prefix+prefix`.

### Whole-library scan

```bash
python3 -I tools/gen_scan.py /tmp/scan 60           # batches of 60 objects per patch
python3 -I tools/scan_driver.py /tmp/scan            # compiles, sets aside broken includes
python3 -I tools/fix_noreturn.py /tmp/scan/results.tsv            # dry run
python3 -I tools/fix_noreturn.py /tmp/scan/results.tsv --apply    # apply
```

`results.tsv` lists objects with a missing `return` (`NORETURN`) and those with an include that cannot be found (`BADINCLUDE`). `tools/failing_objects.tsv` lists the 123 objects that still fail to compile, with their errors.

## Known limitations

With all fixes, the factory library compiles 179 of 182 files (`-runTest` on the whole folder; 171 before fixes 5 to 9). The files that still fail:

- **`23_stretcher`**, **`reverb/satrev.axh`** and **`reverb/schroeder_late_reverb.axh`** use samples stored in flash (`flashwaveplay~`), which do not exist in Akso. They now stop with the message "Object not found".

Other limitations:

- **macOS only for now**: Windows and Linux are not supported (install script, app, tools and firmware build are macOS only).
- **Loading patches from the SD card** crashes the board with the original firmware; it needs the firmware fix 16 (see [SD card reading](#sd-card-reading)).
- **Community patches**: about 1,100 of the 1,389 help and demo files compile (920 before fixes 10 and 11). Causes of the remaining failures:
  - about 230 patches use authors' private objects that were never published (`sebti`, `smoothgate8`, `dirac`, `yellow`, `mutelights`…);
  - 76 use Axoloti's old preset API (`ParameterExchange_t`, `KeyValuePair`, `NPEXCH`), absent from Akso;
  - a few use functions of a modified Axoloti firmware (`sdReadFilePingpong`, `MidiInMsgHandler`, `eeprom.h`) or STM32F4 registers (SPI, `RCC->APB1ENR`).
- **Interface crash under Java 11**: see fix 12 (optional).

## Contributing

This project is vibe coded, so there is probably a lot to optimise: cleaner code, faster tools, better tests. It is open to everyone: feel free to participate to make it better or add new cool features.

- **Report a problem**: open an issue with the patch (`.axp`), what you expected and the log of the Akso window.
- **Fix or add something**: fork the repository and open a pull request. Java changes go in `app-fix/src/` (rebuild with `app-fix/build.sh`), library fixes in `libraries/` (keep the `.patch` files in step), new objects in `objects/`.
- **Test on your board**: reports of what works or not on other boards and SD cards are very welcome, especially about [SD card reading](#sd-card-reading).
- **Ideas welcome**: Windows and Linux support (install script, app fix, firmware build), more test patches, translations of the help files…

Contributions are under GPL v3, like the rest of the project (see [Licence](#licence)).

## Licence

This project is under the **[GNU GPL v3](COPYING)**, like Axoloti and Akso: free to use, share and modify, for any purpose, provided that what you distribute stays under the GPL v3 with its source code. See [LICENSE.md](LICENSE.md).

- **Everything except the community library** is under GPL v3: the Java fix, the factory library, the `REBORN` objects, the test patches, the tools and the documentation.
- **`akso-community` library** (`libraries/akso-community/`, `akso-community.patch`). These objects and patches were shared by Axoloti users in the *axoloti-contrib* library, then taken over by Zrna Research as `akso-community`. The library has no licence file: **each object and patch belongs to its author**, named in its `<author>` field and its contributor folder, and listed in [`libraries/akso-community-AUTHORS.md`](libraries/akso-community-AUTHORS.md). They are redistributed here, non-commercially and with their authors' names intact, to keep this shared work available and usable on Akso; the only changes are the fixes described in this README. This project's licence does not apply to them, and no other licence is claimed. **If you are the author of an object or patch and want it credited differently or removed, please open an issue: it will be done.**

Axoloti, Akso and Ksoloti are the work and names of their respective authors (see [Credits and background](#credits-and-background)).
