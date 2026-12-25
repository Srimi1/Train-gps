# RailTrace v2.0.0 — Design System (`DESIGN.md`)

**Aesthetic Direction:** *MySkap Editorial Paper & Electric Cobalt Railway Instrument* — directly adopting the exact color gamut, tactile stationery warmth, deep royal navy hero bands, hard-offset ink shadows, and fluid `cubic-bezier(0.16, 1, 0.3, 1)` motion choreography of [myskap.com](https://myskap.com) (`myskap.vercel.app`), paired with a native 60fps **360° Interactive 3D Globe** and **Animated Express Train** visualizations for Indian Railways.

---

## 1. Color Gamut (Extracted Directly from MySkap CSS)

### 1.1 MySkap Paper (Default Theme — Tactile Daylight Editorial)
| Token | Hex | MySkap CSS Origin | Role | Contrast vs Sheet |
| --- | --- | --- | --- | --- |
| `Bg` (`background`) | `#F4F0E7` | `--paper` | Warm editorial paper scaffold | — |
| `Surface1` (`surface`) | `#FFFDF7` | `--sheet` | Crisp ivory cards & navigation bar | — |
| `Surface2` (`surfaceVariant`) | `#EBE5D8` | `--cream` | Secondary warm cream containers, search inputs | — |
| `Surface3` | `#DFD8C8` | warm paper step | Progress tracks, inactive chips | — |
| `Outline` | `#D9D2C4` | `--line` | 1dp structural hairline dividers | — |
| `InkBorder` | `#111316` | `--ink` | Tactile 1.5dp ink frames & 3dp hard-offset print shadows | — |
| `OnBg` (`onBackground`) | `#111316` | `--ink` | Primary headlines, station names, tabular clocks | **18.2:1** |
| `Muted` (`onSurfaceVariant`) | `#4E4F4C` | `--muted` | Secondary metadata, schedule labels | **7.9:1** |
| `Primary` (`cobalt`) | `#145CFF` | `--blue` | Primary CTA buttons, brand mark, hand-drawn underline, live train beacon | **5.1:1** on Sheet |
| `OnPrimary` | `#FFFFFF` | `#ffffff` | Crisp white text/icons on cobalt CTAs | **5.1:1** |
| `PrimaryContainer` | `#E4EEFF` | `#e4eeff` / `#d9efff` | Selected rows, soft cobalt station pills | — |
| `Navy` (`heroBand`) | `#0D347F` | `--navy` | Full-bleed feature cards, 360° globe ocean, express train backdrop | **11.4:1** with white |
| `NavyBright` | `#0B48D1` | gradient start | Deep blue hero gradient stop (`#0B48D1 → #0D347F`) | — |
| `SkyGlow` | `#52B8FC` | radial glow | Luminous atmospheric globe rim & cobalt highlights | — |
| `Amber` | `#B87A00` / `#FFCC54` | `#ffcc54` | Favorite stars, warm locomotive headlight, manual anchor pill | **4.6:1** (text) |
| `Green` | `#006842` | `#006842` | On-time status, GPS lock, completed route | **6.8:1** |
| `Red` | `#CC1717` | `#cc1717` | Late delay (`≥ +3 min`), End Ride destructive CTA, wake-up alert | **5.4:1** |

### 1.2 Midnight Navy (Night Cabin Dark Theme)
| Token | Hex | Role | Contrast vs Surface1 |
| --- | --- | --- | --- |
| `Bg` | `#090E1A` | Deep night-rail navy canvas | — |
| `Surface1` | `#111829` | Elevated royal-navy instrument cards | — |
| `Surface2` | `#18233A` | Search fields, recessed telemetry bars | — |
| `Surface3` | `#22304D` | Tracks, inactive chips | — |
| `Outline` | `#2A3B5E` | Structural dividers | — |
| `OnBg` | `#F4F0E7` | Warm MySkap paper ink for eye-friendly night reading | **15.8:1** |
| `Muted` | `#9CB0D1` | Cool slate-blue secondary metadata | **7.8:1** |
| `Primary` (`cobalt`) | `#3B82FF` | High-luminance cobalt primary CTA & live ETA | **5.6:1** |
| `SkyGlow` | `#52B8FC` | Orbital arcs, GPS accuracy ring, globe rim | **9.4:1** |
| `Navy` | `#0D347F` | Deep royal navy hero gradient band | — |
| `Amber` | `#FFCC54` | MySkap warm amber headlight & stars | **12.2:1** |
| `Green` | `#34D399` | Luminous emerald on-time & GPS | **10.4:1** |
| `Red` | `#FF6B6B` | Crisp coral-red delay badge | **6.2:1** |

### 1.3 AMOLED Ink (Overnight Battery Saver)
- True `#000000` canvas, `#0A0F1A` panels, `#131C2E` elevated controls, `#1E2C47` borders, sharing the luminous Midnight Navy accents (`#3B82FF`, `#52B8FC`, `#FFCC54`, `#34D399`, `#FF6B6B`) and warm `#F4F0E7` ink.

### 1.4 System Theme
- Automatically switches between **MySkap Paper** (light) and **Midnight Navy** (dark).

---

## 2. Typography & Editorial Hierarchy

- **Font Stack:** Clean humanist geometric sans-serif (`FontFamily.SansSerif`) matching MySkap's crisp `Source Sans 3` proportions, paired with `FontFamily.Monospace` for station codes, train numbers, cell tower IDs, and engineering telemetry.
- **Editorial Accent:** Display headlines pair bold upright ink (`"Track every"`) with bold italic Cobalt (`"train live."`) underscored by an animated hand-drawn cobalt brush stroke (inspired by MySkap's `ink-line`).
- **Tabular Numerals (`tnum`):** Strictly applied to every clock, ETA, countdown, delay delta, km distance, speed (`km/h`), and station count so live telemetry never jitters horizontally.

---

## 3. Signature Tactile Surfaces & Motion Choreography

1. **MySkap Offset Print Shadow (`EditorialCard`):** Key cards, brand emblem, and floating buttons feature crisp `1.5dp` ink borders with a tactile `3dp` hard-offset shadow (`#111316` on Paper, `#145CFF` glow on Navy/Dark).
2. **MySkap Deep Navy Feature Bands:** Active Ride Hero, 360° Globe showcase, and Favorites Rail Shelf use the signature `#0B48D1 → #0D347F` linear gradient with a `#52B8FC` top-left radial sky glow and subtle diagonal sheen.
3. **Interactive 360° 3D Spinning Globe (`Interactive360Globe`):**
   - Pure native Compose `Canvas` 3D orthographic spherical projection — 100% offline, 60fps, zero WebView.
   - Smooth 360° touch drag rotation (`yaw` + `pitch`), pinch-to-zoom, gentle auto-orbit, and 1-tap snap-to-India / snap-to-Train spring animation.
   - Plots world landmasses, detailed India silhouette, major Indian Railways hubs (`NDLS`, `MMCT`, `HWH`, `MAS`, `SBC`, `ADI`, `PUNE`, `SC`, `BRC`), animated glowing railway corridor arcs on Home, and the **real active train route + live GPS/cell beacon** directly on the 3D sphere on the Live Ride screen!
4. **Animated Express Train Scene (`AnimatedExpressTrainBanner`):**
   - Native 60fps Compose Canvas moving express train in MySkap Cobalt (`#145CFF`), Ivory (`#FFFDF7`), and Warm Amber (`#FFCC54`) headlight beam racing past parallax overhead catenary masts, sleepers, and speed lines — dynamically scaling animation speed with live GPS `speedKmh`!
5. **Reduced Motion & Battery Discipline:**
   - Honors Android `ANIMATOR_DURATION_SCALE == 0` (freezes globe auto-spin, train parallax, and Lottie loops onto crisp static frames) and pauses animations automatically when lifecycle is not `RESUMED`.
