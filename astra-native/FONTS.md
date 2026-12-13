# Fonts

`app/src/main/res/font/` holds the same variable fonts the installed app ships, converted
losslessly from its WOFF2 files (GRIT-AXIOM-Theme.apk `assets/public/assets/`, identical
hashes to the files the Astra bundle preloads) to TTF with fontTools:

| File | Source | Axis |
|---|---|---|
| `fraunces_italic_variable.ttf` | `fraunces-latin-wght-italic-Py8at3oI.woff2` | wght 100–900 |
| `fraunces_variable.ttf` | `fraunces-latin-wght-normal-ukD16Tqj.woff2` | wght 100–900 |
| `inter_variable.ttf` | `inter-latin-wght-normal-Dx4kXJAl.woff2` | wght 100–900 |

Fraunces (Undercase Type) and Inter (Rasmus Andersson) are licensed under the SIL Open Font
License 1.1. Only the Latin subsets are included; Latin-Extended, Cyrillic, Greek and
Vietnamese subsets are still to be added for full text parity.

## Ethereal Optical fonts (redesign Step 1)

Downloaded from the Google Fonts repository (`ofl/martianmono`, `ofl/instrumentserif`) and
subset to the Google Fonts Latin range (plus arrows and ✓) with `pyftsubset`, keeping all
OpenType features and variation axes:

| File | Source | Axes | Size |
|---|---|---|---|
| `martian_mono_variable.ttf` | `MartianMono[wdth,wght].ttf` (Evil Martians) | wght 100–800, wdth 75–112.5 | 83 KB |
| `instrument_serif_italic.ttf` | `InstrumentSerif-Italic.ttf` (Instrument) | none (400 italic only) | 55 KB |

Both are licensed under the SIL Open Font License 1.1; license texts are in `licenses/`.
Roles: Inter = interface, Instrument Serif Italic = one editorial accent word, Martian Mono =
wordmark, technical labels, data, timers. Fraunces stays until no screen uses it (all current
screens do); it is removed in a later step after that is verified.
