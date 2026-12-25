# RailTrace Design System (`v2.1.0`)

**Monochrome 2D Architectural Railway Instrument** — an original, high-contrast black-and-white design language built directly around RailTrace's 100% offline 2D vector cartography.

---

## 1. Visual Philosophy

1. **2D Offline Vector First**: Every surface in the app inherits the stark, flat, high-legibility clarity of a precision 2D vector railway map — matte canvases, razor-sharp `1dp` hairlines, coordinate graticules, dynamic kilometer scale bars, and zero faux-3D clutter.
2. **True Monochrome Discipline**: Chrome, typography, icons, and illustrations live strictly in **Black, White, and Architectural Graphite**. Color is never decorative; restrained semantic signals appear *only* for real railway state (on-time / live lock emerald, delay / wake-up alarm crimson).
3. **Tabular Precision (`tnum`)**: Every clock, ETA, countdown, delay delta, kilometer marker, speed (`km/h`), and coordinate enforces `fontFeatureSettings = "tnum"` so live ticks never jitter horizontally.
4. **Refined Purposeful Motion**: Custom 2D vector animations (wireframe locomotive schematic with live-speed millimeter distance ruler, gliding 2D corridor telemetry pulses, dual-ring radar reticle) use smooth cubic-bezier (`RailEaseOut`) and critically damped springs (`DampingRatioNoBouncy`) and automatically pause offscreen or when `ANIMATOR_DURATION_SCALE == 0`.

---

## 2. Color Tokens (`ui/theme/Color.kt`)

### Obsidian Monochrome *(Default)*

| Role | Token | Hex | Usage |
| --- | --- | --- | --- |
| Canvas | `bg` | `#090B0E` | App scaffold & base backdrop |
| Elevated Card | `surface1` | `#111419` | Instrument cards, sheets, nav bar |
| Recessed Surface | `surface2` | `#171B22` | Segmented tracks, telemetry chips |
| Track / Skeleton | `surface3` | `#212630` | Progress rail track, loading placeholders |
| Hairline Border | `outline` | `#262C36` | `1dp` card & divider borders |
| Focus Keyline | `inkBorder` | `#3E4654` | Active hero & callout card borders |
| Primary Ink | `onBg` | `#F5F6F8` | Primary titles, tabular clocks, wireframe art |
| Secondary Ink | `muted` | `#8B94A2` | Metadata, coordinates, secondary labels |
| Primary Action | `amber` / `onAmber` | `#FFFFFF` / `#090B0E` | Inverted monochrome CTAs & active pills |
| 2D Map Canvas | `mapBg` / `mapLand` / `mapStroke` | `#080A0D` / `#12161E` / `#323B49` | Offline vector cartography |
| Topographic Grid | `mapGrid` | `#171C25` | `1px` lat/lng graticule & CAD grid |
| Functional Signals | `green` / `red` | `#34D399` / `#F87171` | On-time / live lock vs delayed / alarm only |

### White Monochrome *(Daylight Train Windows)*

| Role | Hex | Notes |
| --- | --- | --- |
| `bg` / `surface1` / `surface2` | `#F7F7F5` / `#FFFFFF` / `#EEEEEC` | Crisp glare-free drafting paper contrast |
| `outline` / `inkBorder` | `#D8D8D4` / `#111214` | Clean flat `1dp` borders (zero heavy shadows) |
| `onBg` / `muted` | `#0A0B0D` / `#5F636B` | Pitch black ink & neutral graphite |
| Primary Action (`amber` / `onAmber`) | `#0A0B0D` / `#FFFFFF` | High-contrast monochrome CTAs |
| `mapBg` / `mapLand` / `mapStroke` | `#F3F3F0` / `#FFFFFF` / `#B8B8B2` | Daylight 2D architectural vector map |
| `green` / `red` | `#0E7C52` / `#C62828` | WCAG AA ≥ 4.5:1 on white |

### True OLED (`AMOLED`) & `System`
- **OLED**: `#000000` canvas & map backdrop, `#0A0C0F` cards, `#1E232C` hairlines for zero-glare night cabins.
- **System**: Automatically tracks Android OS dark/light mode (`Obsidian` ↔ `White`).

---

## 3. Original Brand Mark & Custom 2D Vector Components

| Component | File | Visual Language |
| --- | --- | --- |
| **Converging Rails Mark** | `RailInstrumentChrome.kt` (`RailTraceMark`) | Two converging 2D monochrome rails + 3 sleepers + breathing live telemetry apex node |
| **2D India Rail Vector Map** | `IndiaVectorNetworkMap.kt` | Offline vector India outline, subtle ridge contours, trunk rail corridors with gliding monochrome pulses, zoom/pan, dynamic `km` scale bar, tappable junctions |
| **2D Live Route Vector Map** | `OfflineRouteMapCanvas.kt` | Active train polyline from `rail.db` over India's 2D vector outline, collision-avoided station capsules, GPS accuracy dashed ring, dual-ring radar crosshair reticle, scale bar & North needle |
| **Wireframe Train Schematic** | `MonochromeTrainSchematic.kt` | 60fps pure B&W CAD side-profile locomotive + coaches, rotating spoked bogie wheels, diamond pantograph, scrolling millimeter ruler synced to live GPS speed (`km/h`) |
| **Monochrome Lottie Art** | `res/raw/anim_*.json` | Clean vector stroke animations for radar search, live pulse, destination check, and empty track state |

---

## 4. Typography, Spacing & Touch Targets

- **Typography (`ui/theme/Typography.kt`)**: Geometric sans-serif hierarchy (`displaySmall` → `labelSmall`) paired with `FontFamily.Monospace` for train numbers, station codes, coordinates, and debug telemetry. All numeric figures apply `.tabular()` (`tnum`).
- **Spacing**: Strict `4dp` / `8dp` grid; `16dp` outer screen margins; `14dp` card vertical rhythm.
- **Shapes**: Crisp architectural corners (`8dp` badges, `12dp` controls/buttons, `14–16dp` cards, `CircleShape` status capsules).
- **Accessibility**: Minimum `48dp × 48dp` interactive touch targets for all navigation, alarm, map zoom, and stop-action controls; WCAG AA contrast verified across Obsidian, White, and OLED modes.
