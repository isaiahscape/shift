# Credits

Shift is built on the work of several open-source projects, contributors, and design inspirations. Full third-party copyrights, adapted file paths, and license texts live in **[NOTICE](NOTICE)**.

## Origin & Base Projects

- **[BitChord](https://github.com/kushagrasinghx/BitChord)** by **[Kushagra Singh (`@kushagrasinghx`)](https://github.com/kushagrasinghx)** and [contributors](MAINTAINERS.md) *(GPL-3.0)* — Original codebase (core architecture, playback, lyrics, AutoMix, Listen Together, and Android TV module).
- **[ReChord](https://github.com/dabestakoh/ReChord)** by **[@dabestakoh](https://github.com/dabestakoh)** and contributors *(GPL-3.0)* — The codebase Shift was originally modified from (bit-perfect audio, local library, Vinyl and Poster skins, adaptive layouts).

## Design Inspirations & Adapted Components

- **[Mochy Music](https://github.com/realidkroo/Mochy-Music)** by **[@realidkroo](https://github.com/realidkroo)** *(GPL-3.0)* — Original design inspiration for the **Vinyl (black)** and **Poster** skin concepts, and the adapted **Mix it** transition editor (fade-point model, equal-power fade curves, presets, bass-swap point, per-pair start points and beat matching, the editor sheet and the mix preview, from Mochy Music's Mix It).
- **[usbdac](https://github.com/johnneerdael/usbdac)** by **[John Neerdael (`@johnneerdael`)](https://github.com/johnneerdael)** and contributors *(GPL-3.0-only)* — The Direct USB DAC engine Shift's bit-perfect USB playback runs on (direct USB with hardware volume, DSD and the bit-perfect indicator), vendored as `dev.usbdac:usbdac`. It is what fixed USB DAC playback in Shift.
- **[Mornye](https://github.com/mornyeapp/Mornye)** by **[@zarzet](https://github.com/zarzet)** *(LGPL-3.0-only)* — Stage layout concept and adapted bit-perfect USB DAC / exclusive AAudio output files.
- **[Flick](https://github.com/moss-apps/Flick)** by **[@ultraelectronica](https://github.com/ultraelectronica)** and contributors *(MIT)* — Home dashboard design inspiration and adapted approach for Apple Music artist/album info and motion-art lookup.
- **[Auris](https://github.com/OreoMuncher45/Auris)** by **[@OreoMuncher45](https://github.com/OreoMuncher45)** *(GPL-3.0)* — Inspiration and adapted utilities for the Audio Fidelity UI & score, skeleton loading, and cold-startup optimization.
- **[WinDiffuse](https://github.com/isaiahscape/windiffuse)** by **[@isaiahscape](https://github.com/isaiahscape)** — Synced lyrics spring motion, edge-melt blur, held-word glow, duet splitting, and waiting dots.
- **[Cider](https://cider.sh)** by the Cider Collective — UI design inspiration for the player bar and queue (no Cider code or assets used).

## Third-Party Libraries, Fonts & Providers

See **[NOTICE](NOTICE)** for full details and license notices covering `usbdac`, `iroh-ffi`, `Kyant0/backdrop`, Jetpack Compose Material 3, `Signalsmith Stretch`, `Oboe`, `DSD-Nexus`, `AutoMix`, `Orchard`, `Convx`, fonts (`Google Sans Flex`, `Vazirmatn`), and community lyrics providers.
