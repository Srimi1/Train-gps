# RailTrace Android design

The pilot follows a single train. A passenger should be able to read the last stop, the next halt and the source of a position in one glance. The design takes its spacing and contrast from printed railway timetables.

## Ink and paper

[RailColors](app/src/main/java/com/railtrace/app/ui/theme/Color.kt) supplies the interface palette. Use the semantic role for a control, including its paired foreground. Legacy names such as `green` and `amber` resolve to neutral tones.

| Role | Obsidian | White | OLED |
| --- | --- | --- | --- |
| Background | #0A0A0A | #F9F9F9 | #000000 |
| Surface | #131313 | #FFFFFF | #0A0A0A |
| Primary text | #F7F7F7 | #0C0C0C | #F7F7F7 |
| Secondary text | #B1B1B1 | #585858 | #B1B1B1 |
| Action | #F6F6F6 | #0E0E0E | #F6F6F6 |

System mode follows Android. Use the same neutral palette for the launcher, progress animations and model materials. A station stop, a hold and an alarm each need a label and a distinct icon. Selected tabs have an underline, and selected stations have a radio mark.

## Reading a journey

- Search opens on a train number or a local ticket. The illustrated viaduct sets the scene. Its animation represents no live data.
- The route uses a solid line behind the train and a dashed line ahead. Rings mark scheduled stops. Smaller points mark stations passed without stopping. Place station names away from the train marker.
- Keep the position source and the previous and next stops visible below the route and 3D view. Only a fresh authorized assignment may display a platform number.
- In Stations, prioritize station names, align distances and keep time and platform information at scheduled stops. Use IST and tabular figures for times.
- Onboard tracking requires a deliberate start. The destination alarm offers scheduled stops after boarding and requires confirmation.

## Motion and checks

The [Compose screens](app/src/main/java/com/railtrace/app/ui/map) follow Android reduced motion. The three interactive models use editable [Blender sources](design) and bundled GLBs. Station scenery illustrates an approach and does not identify a real platform.

Check both light and dark themes, long station names, keyboard and file picker flows, an unavailable position, and the active alarm. Keep touch targets at least 48 dp. Use the built-in Material type scale and allow labels to wrap.

## Emulator previews

| Ticket entry | Stations | Camera rotation |
| --- | --- | --- |
| ![White ticket screen](docs/pilot-2.4/ticket.png) | ![Dark timeline](docs/pilot-2.4/stations.png) | ![3D train from the front](docs/pilot-2.4/orbit.png) |
