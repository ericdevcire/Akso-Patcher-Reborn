# Akso Patcher Reborn

Fixes, modern UI, standalone host Live engine, and new DSP objects for **Akso** by Zrna Research (STM32H7 fork of Axoloti, unmaintained since November 2020).

> **Vibe coded**: built with an AI coding assistant. Features and fixes are tested as documented below, though rough edges remain — PRs and bug reports are very welcome ([Contributing](#contributing)).
> **macOS only for now** (tested on macOS 26 Apple Silicon under Rosetta, Akso firmware 3.0.1.0). Library fixes and Reborn objects should work on Windows/Linux if copied manually, but are untested.

## Contents

- [Overview & Credits](#overview--credits)
- [Quick install](#quick-install)
- [What's new](#whats-new)
  - [Standalone Live mode (without Akso Core)](#standalone-live-mode-without-akso-core)
  - [AI Assistant & Local Patcher HTTP API](#ai-assistant--local-patcher-http-api)
  - [Redesigned UI & interactive micro-graphs](#redesigned-ui--interactive-micro-graphs)
  - [Reborn object suite & factory CV inlets](#reborn-object-suite--factory-cv-inlets)
  - [Whole-patch presets & MIDI switching](#whole-patch-presets--midi-switching)
  - [Neural Amp Modeler (`nam/amp` & `nam/cab`)](#neural-amp-modeler-namamp--namcab)
- [Fixes & Axoloti / Mutable Instruments compatibility](#fixes--axoloti--mutable-instruments-compatibility)
- [Repository layout](#repository-layout)
- [Tests & Known limitations](#tests--known-limitations)
- [Contributing & Licence](#contributing--licence)

## Overview & Credits

- **Standalone Live mode (no Core required)**: run patches live on your computer with 48 kHz stereo host Audio/MIDI (multi-channel pair selection, 32–1024 frame buffers), **unlocked live editing** (atomic hot-swap when adding/deleting objects or cables), and automatic switch-over when an Akso Core connects.
- **AI Assistant & Local Patcher HTTP API**: embedded **AI** menu (`Cmd/Ctrl+Shift+I`) with auto-detection for local CLIs, local LLM servers, and cloud APIs to build/edit patches or generate custom `.axo` objects, plus a local HTTP/JSON API (`127.0.0.1:8765`) for external agents/scripts.
- **Redesigned UI, object favourites & micro-graphs**: Light / Dark themes, vector controls, cables behind nodes with magnetic snap and port-preserving object replacement, clickable favourite stars + virtual **Favorites** and **Reborn** folders, persisted collapsible micro-graphs (0 % Core DSP), and a playable 2-octave MIDI keyboard inside `midi/in/keyb*`.
- **Reborn object suite & factory CV inlets**: 4-track creative looper, 4-head tape instrument, granular processor, hybrid & resonator oscs, morphing osc/LFO, quad drift LFO, probabilistic ADSR, 4-character VCF, host-side parameter automation looper, MIDI patch/preset switching, NAM A2-Lite amp & cab IR (installed directly into Factory), plus `*_cv` inlets added to ~60 factory objects.
- **Fixes & compatibility**: 16 app, library, and optional firmware fixes (SD card reads, Mutable Instruments, Axoloti factory & community patches, Java 21 Metal renderer, knob drag & alignment).

**Credits.** Built with gratitude on **Axoloti** by Johannes Taelman ([axoloti.com](http://www.axoloti.com), [forum archive](https://sebiik.github.io/community.axoloti.com.backup)) and **Akso** by Zrna Research ([zrna.org/akso](https://zrna.org/akso)). For active hardware and community news, see **Ksoloti** ([ksoloti.github.io](https://ksoloti.github.io), [forum](https://ksoloti.discourse.group), [Discord](https://discord.com/invite/629kNnhj5R)). Unofficial project: neither Zrna Research nor Ksoloti is involved.

## Quick install

Quit Akso first, then run (macOS):

```bash
git clone https://github.com/ericdevcire/Akso-Patcher-Reborn.git && cd Akso-Patcher-Reborn
./install.sh
```

`install.sh` is idempotent and respects `AKSO_APP` (default `/Applications/Akso.app`) and `AKSO_LIB` (default `~/Library/Akso`; also mirrors Reborn objects into `~/Music/Akso` if present). If `/Applications/Akso.app` is missing, it downloads the original Akso 3.0.1 app (~337 MB, SHA-256 verified) from this repo's **`akso-3.0.1`** GitHub Release, clears macOS quarantine, installs `akso-fix.jar`, links ST's STM32CubeProgrammer if present (only needed for DFU rescue flashing), and installs the fixed libraries + Reborn objects directly into `akso-factory/objects/` (offline fallback included in `libraries/`).

| Option | Effect |
|---|---|
| `./install.sh --app` | Application fix only (`akso-fix.jar`, quarantine). |
| `./install.sh --libs` | Library fixes + Reborn objects + example NAM model. Re-run if Akso syncs its libraries. |
| `./install.sh --jre` / `--jre-restore` | Swap bundled Java 11 (OpenGL) with Temurin 21 x86_64 (Metal) to prevent UI crashes ([fix 12](#fixes--axoloti--mutable-instruments-compatibility)). |
| `./install.sh --firmware` / `--firmware-restore` | Install SD-card-fixed firmware into the app (then flash from Akso on connect; [fix 16](#fixes--axoloti--mutable-instruments-compatibility)). |
| `./install.sh --uninstall` | Revert all app, JRE, and library changes. |

> **Archived upstream release (`akso-3.0.1`)**: preserves unmodified `Akso-3.0.1-macOS.zip` (minus proprietary STM32CubeProgrammer) and `akso-source-2937859.tar.gz` (GPL v3). Upstream GPL sources for bundled tools: [GNU Arm Toolchain 8.3.1](https://armkeil.blob.core.windows.net/developer/Files/downloads/gnu-rm/8-2019q3/RC1.1/gcc-arm-none-eabi-8-2019-q3-update-src.tar.bz2), [AdoptOpenJDK 11.0.8+10](https://github.com/AdoptOpenJDK/openjdk-jdk11u/releases/tag/jdk-11.0.8%2B10), [GNU Make 4.3](https://ftp.gnu.org/gnu/make/make-4.3.tar.gz).

## What's new

### Standalone Live mode (without Akso Core)

Run patches live directly on your computer with **no Akso Core connected**:

- **`Live (Host)` mode**: when no Core is connected, the *Live* checkbox and *Patch > Live* menu stay enabled as **`Live (Host)`** (`HostLivePatchBinder`). Connecting a physical Akso Core stops any host session automatically and restores hardware **`Live`**.
- **Audio & MIDI engine**: 48 kHz stereo via `javax.sound.sampled` (`HostAudioIO`, 16-sample k-rate blocks / 3,000 Hz, NaN guard, soft limiter, DSP load meter) and `javax.sound.midi` (`HostMidiIO`, lock-free queue for external/virtual MIDI and on-screen keyboards).
- **Unlocked live editing (hot-swap)**: patches stay **unlocked** in `Live (Host)` mode. Adding, deleting, or rewiring objects and cables atomically hot-swaps the topologically sorted graph (`HostPatchGraph`) while preserving existing node states, subpatches/polyphony, shared delays, and tables.
- **Host DSP node library** (`HostNodeRegistry`, 7 modules): covers Audio/MIDI (`audio/*`, `midi/in/*`, `midi/out/*`), Oscillators (`osc/*`, Braids, `osc_morph`, `osc_hybrid`, `osc_reson`, noise), Filters (`filter/*`, `kfilter/*`, `vcf_character`), Envelopes/LFOs (`env/*`, `pulse/*`, `lfo/*`, `lfo_morph`, `drift_quad`, `adsr_chance`), Mix/Dyn/Dist (`mix/*`, `gain/*`, `dyn/*`, `dist/*`, `spat/*`), Effects (`delay/*`, `reverb/*`, `fx/*`, `creative_looper`, `tape_heads`, `granular`, `nam/*`), and Utilities/Displays (subpatch I/O, VU/scope/bar displays, `ctrl/*`, `const/*`, `math/*`, `logic/*`, `conv/*`, `mux/demux/sel`, `rand/*`, `timer/*`, `table/*`, local `wave/*`). Unmapped community objects fall back to a non-crashing passthrough node.
- **Preferences**: *File > Preferences* adds a **Host Audio & MIDI (Live without Core)** panel for Audio Out & In with **channel pair selection** (multi-channel interfaces), a 440 Hz **Test Audio** button, Buffer size (`32`/`64`/`128`/`256`/`512`/`1024` frames), MIDI In (*All*, port, or *None*), MIDI Out, and **Refresh**. Saving reloads devices live.

### AI Assistant & Local Patcher HTTP API

Embedded **AI** menu (`Cmd/Ctrl+Shift+I` in patch and main windows, `axoloti.ai.*`) to generate or edit patches and custom `.axo` objects directly inside Akso:

- **Auto-detected providers** (`AiAgentDetector`): local CLIs (`claude`, `gemini`, `codex`, `opencode`, `aider`), local LLM HTTP servers (`Ollama`, `LM Studio`, `Jan`, `llama.cpp`), and Cloud APIs (Anthropic Claude, Google Gemini, OpenAI, Custom OpenAI-compatible). Configurable in *Preferences > AI Agent & Patcher API* (*Detect* / *Test* buttons, model, endpoint, API key).
- **Interactive Assistant** (`AiAssistantDialog`): *Current Patch*, *New Patch*, and *Custom Object (.axo)* modes, starter chips, *Inspect Patch*, and one-click JSON plan application.
- **Local Patcher HTTP API** (`PatcherHttpApiServer`, default `http://127.0.0.1:8765/api/status`, toggleable in Preferences): lets external AI agents, MCP bridges, or scripts inspect and edit patches live (`GET /api/status`, `/api/patches`, `/api/patch`, `/api/objects/search`, `/api/objects/info`; `POST /api/patch/new`, `/api/patch/apply`, `/api/patch/object`, `/api/patch/connect`, `/api/patch/param`, `/api/objects/create`, `/api/ai/prompt`; `DELETE /api/patch/object`).

### Redesigned UI & interactive micro-graphs

- **Themes & vector UI**: Light (default) and Dark themes (`Theme.java`, XML-compatible with upstream), anti-aliased controls/displays, live-synced *File > Open Recent* submenu (`RecentFileMenu`).
- **Improved cables & node replacement**: Bezier patch cables (`NetView`) render behind nodes by default, with widened hit zones, 20 px magnetic snap, live target highlighting, and ghost-cable prevention (`IoletInstanceView`). Replacing an object (`RebornPatchController`) preserves audio (`frac32buffer`) connections even across differing port names (e.g. `in`/`out` ↔ `inL`/`inR`/`outL`/`outR`, `wave` ↔ `out`, mono ↔ stereo).
- **Object selector: Favourites & virtual `Reborn` folder** (`ObjectSearchFrame`): click the star on the left of any object in the search list to favourite/unfavourite it (persisted in `Preferences`). Two virtual folders — **Favorites** and **Reborn** — sit at the top of the category tree for quick access, while Reborn objects also live in their native Factory categories.
- **Interactive micro-graphs**: collapsible host-side visualizations embedded inside objects (`MicroGraphFactory`, **0 % Core DSP**), covering oscillators, LFOs, filters, envelopes, dynamics, distortion/NAM, delays, reverbs, mixers, granular, and loopers. Per-node expanded/collapsed states are saved in the `.axp` (`GraphStates`).
- **Playable MIDI keyboard**: `midi/in/keyb*` nodes include a retractable 2-octave keyboard (`KeyboardMicroGraph`, glissando drag, vertical velocity, ◀/▶ octave shift) routing live to either the Akso Core or Host Live.

### Reborn object suite & factory CV inlets

Installed directly into their native categories in `akso-factory/objects/` and grouped in the virtual **Reborn** folder in the object selector (each DSP/control object includes an auto-expanded interactive micro-graph):

| Object | Description |
|---|---|
| `fx/creative_looper` | 4-track stereo performance looper (Core SDRAM & Host Live): per-track Sync/Free, Rec/Overdub/Play-Stop/Mute/Undo-Redo/Clear, 5 modes (Tape, Shimmer, Slice, Glitch, PingPong), Chaos, Speed, Reverse, Freeze, Start/Window, DJ filter, Feedback, Master + `t1..t4` outs. |
| `fx/tape_heads` | 4-playhead stereo SDRAM tape instrument with varispeed, loop region, head dispersion, fade/slant windowing, reverse, one-shot. |
| `fx/granular` | Stereo SDRAM granular processor (1.36–10.9 s), 8 Hann-windowed grains, ±24 st pitch, spray, spread, feedback, freeze, reverse. |
| `osc/osc_hybrid` | 4–8 voice stereo hybrid generator bank (PM Sine, variable-slope Triangle, PWM Rectangle, resonant LP→BP Filtered Noise) with Duck/Follow envelope follower. |
| `osc/osc_reson` | 4–6 voice tuned comb resonator bank with noise exciter, impulse strike, external audio input, chord dispersions, damping, stereo spread. |
| `osc/osc_morph` | PolyBLEP anti-aliased morphing oscillator (Sine → Tri → Saw → Sqr → Noise), Thru-Zero PM / Exp FM, Ring / AM, hard sync. |
| `lfo/lfo_morph` | Morphing LFO with Phase/Rate FM, Ring/AM, reset trigger, bipolar + unipolar outputs. |
| `lfo/drift_quad` | Quad organic drift modulator (4 decorrelated smooth-random outputs, stall, ease, slant, jitter, loop lock). |
| `env/adsr_chance` | Probabilistic transient envelope (pre-delay, hold, slant, ease, trigger chance, repeats/loop, gated trigger pass-through). |
| `filter/vcf_character` | Multimode VCF (LP/BP/HP/Notch) with 4 analog characters (Moog 24 dB, Korg MS-20, Oberheim SEM, Acid 303), 2× oversampling, drive, keytrack, mod attenuverter. |
| `ctrl/automation` | Host-side multi-target parameter automation looper (0 % Core DSP): drag `+ Target` onto any knob, arm/record (~30 s @ 60 Hz)/loop, live delta control (`AutomationModulator`), per-track Amp/Offset, global `run`/`speed`, saved inside the `.axp`. |

**Factory CV inlets**: `*_cv` modulation inlets were added to ~60 factory objects (`env/*`, `pulse/*`, `filter/*`, `kfilter/*`, `mix/mix 1..8*`, `dyn/comp`, `spat/pan`, `reverb/fdn4`, and Mutable Instruments `fx/clds/pitchshifter`, `fx/rngs/*`, `fx/strms`, `fx/wrps`).

### Whole-patch presets & MIDI switching

- **Preset menu & toolbar**: replaces Axoloti's per-control preset bar so every preset stores **all top-level controls** (and *on parent* subpatch controls). Toolbar has dropdown, ◀/▶, ☆/★ favourites, and **+**; *Preset* menu adds Save, Rename, Duplicate, Delete, Move Up/Down (all undoable). Stored in standard `<presets>` (compiled into the patch for standalone recall) plus a `<presetbank>` block for names/favourites (warning above 40 KB; patches with `<presetbank>` require this fix).
- **`midi/in/pgm preset`**: recalls presets instantly by MIDI Program Change or CC (no SD card required; choose channel or omni, `0 = preset 1` or `0 = init`).
- **`midi/in/pgm patch`**: loads patches from the SD card bank via Program Change (+ optional CC0/CC32 Bank Select). Put it at the top level of every bank patch; requires [firmware fix 16](#fixes--axoloti--mutable-instruments-compatibility) so SD reads don't crash the board. See `midi/in/pgm.axh`.

```bash
python3 -I tools/bank.py my_bank.axb synth.axp bass.axp --add   # build .axb & inject pgm patch
swift tools/midi_send.swift pc 1 2                              # test PC 2 on ch 1 (or cc 2 20 1)
```

### Neural Amp Modeler (`nam/amp` & `nam/cab`)

Runs [Neural Amp Modeler](https://www.neuralampmodeler.com) **A2-Lite** models via the unmodified **tone-3000/embedded** Cortex-M7 assembly engine (`a2lite-b16`, MIT), embedded at compile time (no SD card needed):

- **`nam/amp`**: input (−20…20 dB) → noise gate → A2-Lite model (~41 % Core CPU, ~95 KB internal RAM) → 3-band tone stack → 5 Hz DC blocker → output (−40…40 dB), with normalized/raw/calibrated modes.
- **`nam/cab`**: cab IR loader (256/512/1024/2048 taps, bypass, resampled to 48 kHz with −18 dB gain).

```bash
python3 -I tools/nam2akso.py "My amp.nam" "My cab.wav"   # writes headers to ~/Library/Akso/nam/
```

Set the `model` / `ir` attributes to the generated `.h` filenames (example `A2_example.h` included). Credits: NAM & AudioDSPTools © Steven Atkinson; tone-3000/embedded © TONE3000 (MIT).

## Fixes & Axoloti / Mutable Instruments compatibility

All Mutable Instruments ports (**Braids**, **Clouds**, **Rings**, **Elements**, **Warps**, **Streams**, and community `sss/MI/FX`) compile together and run on the board (DSP measured across `patches/1_braids.axp`…`8_sss_fx.axp`). Across the original Axoloti libraries: **179 / 182** factory help/demo patches compile (up from 171) and **~1,100 / 1,389** community patches compile (up from 920).

| # | Area | Fix |
|---|---|---|
| 1 | `akso-fix.jar` | Restore `parent` pointer in subpatches and polyphonic voices (`../table` references). |
| 2 | Libraries | Shared include guards (`AKSO_RINGS_FX_H_` / `AKSO_CLOUDS_FX_H_`) for duplicate MI headers. |
| 3 | Libraries | Fix 21 `sss/MI/FX` functions and 220 missing `return`s across ~140 objects (GCC 8 crash). |
| 4 | Factory | `fx/lmnts` (Elements) falls back to silent buffers when no SD card is present instead of crashing. |
| 5 | `akso-fix.jar` | Isolated zombie objects compile cleanly; connected zombies report a clear error. |
| 6 | `akso-fix.jar` | Add `parent` member to all objects (`script/param_automation.axh`, etc.). |
| 7 | Factory | Make `ThreadX2` a member function in `script/script`, `script2`, and `spectral/rfft 128`. |
| 8 | Factory | Replace obsolete `hipass~` with `filter/hp1` in `dist/inf.axh`. |
| 9 | `akso-fix.jar` | Prevent duplicate *on parent* controls when polymorphic objects change variant in subpatches. |
| 10 | `akso-fix.jar` | Collect `<include>`, `<depends>`, and modules recursively from subpatches (enables Braids in poly voices). |
| 11 | Community | Port STM32F4 objects to STM32H7 (38 SD `ff.h` paths, 8 `tiar/HW/OLED*` I2C/macros, 3 `jt/granular` DMA2D→CPU, `rbrt/old/loop_multi_stereo`). |
| 12 | `--jre` (opt.) | Replace Java 11 (OpenGL SIGILL crash) with Temurin 21 x86_64 (Metal renderer). |
| 13 | `akso-fix.jar` | Left-aligned label columns, clean tooltips, delta-based knob drag (no macOS Accessibility permission needed; Shift/Cmd 10×/100× fine). |
| 14 | `akso-fix.jar` | Remove obsolete per-control preset submenu & **P** badge. |
| 15 | `akso-fix.jar` | Collapse hundreds of startup git-status log lines into one summary line per library. |
| 16 | `--firmware` (opt.) | **SD card read fix**: non-cacheable 2 KB bounce buffer for SDMMC1 DMA (`fatfs_diskio_akso.c`), header bounds/error checks (`sdcard.c`), larger file-listing buffer/stack (`pconnection.c`), finite SD timeouts (`mcuconf.h`). Tested on 32 GB FAT32 SDHC: `/start.bin` boot, `pgm patch` bank switching, and *File manager > Refresh* all work without USB drops. **Note:** re-upload SD startup/bank patches after any firmware change. |

## Repository layout

```text
install.sh                   macOS install / uninstall script
app-fix/
  src/axoloti/…              Java fix sources (95 classes: codegen, presets, UI, favourites, micro-graphs, AI & HTTP API, Host Live)
  akso-fix.jar               compiled overlay jar (Java 8, loaded before Axoloti.jar; rebuild via app-fix/build.sh)
  test/                      PresetTest.java, HostLiveTest.java, AiApiTest.java
firmware-fix/                SD-card firmware fix sources, firmware.patch, build.sh, built axoloti.bin/.elf
libraries/                   complete akso-factory (797 files) & akso-community (4,044 files) + .patch diffs + AUTHORS
objects/factory/             Reborn objects installed into Factory (ctrl, env, filter, fx, lfo, midi/in, nam, osc)
objects/nam/                 example converted NAM model (A2_example.h)
patches/                     board & generative test patches (1_braids…14_generative_suite, bank_test/)
tools/                       bank.py, midi_send.swift, nam2akso.py, runtest.sh, library scan scripts
```

## Tests & Known limitations

```bash
# Headless patch compile (do not run two Akso instances concurrently)
/Applications/Akso.app/Contents/MacOS/Akso -runTest /path/to/patch.axp

# Automated Host Live test (no board required)
R=/Applications/Akso.app/Contents/Resources; T=$(mktemp -d)
javac --release 8 -nowarn -cp $R/akso-fix.jar:$R/Axoloti.jar -d $T app-fix/test/HostLiveTest.java
(cd $R && jre/bin/java -cp akso-fix.jar:Axoloti.jar:$T HostLiveTest)

# Automated AI API & HTTP server test (no board required)
javac --release 8 -nowarn -cp $R/akso-fix.jar:$R/Axoloti.jar -d $T app-fix/test/AiApiTest.java
(cd $R && jre/bin/java -cp akso-fix.jar:Axoloti.jar:$T AiApiTest)

# Automated Preset test (no board required)
javac --release 8 -nowarn -cp $R/akso-fix.jar:$R/Axoloti.jar -d $T app-fix/test/PresetTest.java
cp patches/11_pgm_presets.axp $T/p.axp
(cd $R && jre/bin/java -cp akso-fix.jar:Axoloti.jar:$T PresetTest $T/p.axp $T/out.axp | grep -E '^(OK|FAIL|ALL)')
```

**Board DSP reference (`patches/`):** `1_braids` 51 %, `2_tables` 6 %, `4_elements_alone` 88 %, `5_clouds` 66 %, `6_rings` 32 %, `7_warps_streams` 44 %, `8_sss_fx` 78 %, `9_mpe_poly` 10 %. (`3_fx_without_elements` and `akso_test_giant` are compile-only stress tests > 100 % DSP.)

**Known limitations:**
- **macOS only** for scripts, app bundle, tools, and firmware build.
- **Factory (3 / 182 failing)**: `23_stretcher`, `reverb/satrev.axh`, `reverb/schroeder_late_reverb.axh` depend on `flashwaveplay~` samples absent from Akso.
- **Community (~290 / 1,389 failing)**: ~230 reference unpublished private author objects, 76 use Axoloti's legacy preset API (`ParameterExchange_t`/`NPEXCH`), and a few target custom firmware or STM32F4 registers (see `tools/failing_objects.tsv`).
- **SD card loading** requires optional firmware fix 16 (`./install.sh --firmware`).

## Contributing & Licence

Fork and open a PR (Java changes in `app-fix/src/`, library fixes in `libraries/` with `.patch` kept in sync, new objects in `objects/factory/`). Bug reports with the `.axp` and Akso log, hardware/SD test reports, and Windows/Linux support are especially welcome.

Licensed under **[GNU GPL v3](COPYING)** (see [LICENSE.md](LICENSE.md)), except **`libraries/akso-community/`**, where every object and patch remains the work of its original author (credited in each file's `<author>` tag and [`libraries/akso-community-AUTHORS.md`](libraries/akso-community-AUTHORS.md)) and is redistributed non-commercially with fixes only — open an issue to change credit or request removal.
