# Licence

This repository contains three kinds of files, under different terms.

## 1. Original work: CC BY-NC-SA 4.0

Licensed under the **Creative Commons Attribution-NonCommercial-ShareAlike 4.0 International** licence (CC BY-NC-SA 4.0):
https://creativecommons.org/licenses/by-nc-sa/4.0/
Full legal text: https://creativecommons.org/licenses/by-nc-sa/4.0/legalcode

Files covered:

- `README.md`, `LICENSE.md`
- `install.sh`, `app-fix/build.sh`
- `outils/` (all files)
- `objets/aksofix/` (all files)
- `patchs/` (all files, except `patchs/9_mpe_poly.axp`)

In short, you may copy, share and modify these files if:

- **Attribution**: you credit this project and indicate whether you made changes;
- **NonCommercial**: you do not use them for commercial purposes;
- **ShareAlike**: you share your modified versions under the same licence.

## 2. Parts derived from Axoloti: GNU GPL v3

Licensed under the **GNU General Public License, version 3**:
https://www.gnu.org/licenses/gpl-3.0.html

Files covered:

- `app-fix/src/` (all files), `app-fix/akso-fix.jar`, `app-fix/test/`
- `libraries/akso-factory/` (all files), `libraries/akso-factory.patch`
- `patchs/9_mpe_poly.axp` (made from the factory help file `midi/ctrl/mpe.axh`)

Axoloti (Johannes Taelman) and Akso's `akso-factory` library are under GPL v3. These files are modified copies or extensions of that code, so they keep the GPL v3. The GPL does not allow further restrictions: the non-commercial clause of section 1 does not apply to them.

## 3. `akso-community` fixes: authors' own terms

Files covered: `libraries/akso-community/` (all files), `libraries/akso-community.patch`.

The `akso-community` library has no licence file. Each object belongs to its author, named in its `.axo` file. These files are the original objects, redistributed with only the fixes described in the README.
