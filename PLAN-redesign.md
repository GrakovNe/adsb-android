# Pocket ADS-B — redesign & enrichment plan

Anchor document for the design-overhaul + enrichment work that follows the closed
P0–P10 production build (see `PLAN.md`). Direction approved by the user on
2026-12-15: **card variant B (spacious, Flighty-style)**, plus the four work
streams below. Work autonomously, commit+push per phase, verify on the emulator.

Reference app for house design patterns: `~/projects/lissen-android`
(Material3, surfaceContainer cards, Light/Dark/Black schemes, settings sheets,
shimmering images, adaptive headings).

## Constraints & decisions

- Theme identity stays "night radar" (Beacon cyan `#039BE5` on `#0D1117`); we
  adopt lissen's *structural* patterns, not its orange.
- The `Aircraft` model carries ICAO24 + callsign + flight data only — **no type,
  no registration, no airline**. Offline enrichment is therefore *airline +
  country from the callsign prefix*. There is **no clean redistributable
  ICAO24→type/registration database** (only paid/online APIs); this limitation is
  documented, not silently dropped.
- Offline DB: OpenFlights `airlines.dat` (ODbL, ~400 KB, 6162 rows), bundled as
  an asset. Columns: `AirlineID,Name,Alias,IATA,ICAO,Callsign,Country,Active`.
  Lookup: leading alpha prefix of the callsign → IATA (2) / ICAO (3) → name +
  country. Attribution (ODbL + OpenStreetMap for tiles) goes in an About/Licenses
  surface.
- Map: **osmdroid → MapLibre GL Native (`org.maplibre.gl:android-sdk:13.7.1`) +
  OpenFreeMap** vector tiles (`https://tiles.openfreemap.org/styles/...`), no API
  key, attribution automatic. Style picked to match the dark theme.
- Stats/help: DF17 type codes get human-readable names; receiver counters get
  explanations; a Help/glossary screen explains the domain terms.

## Phases

- [x] **R1. Offline aircraft directory.** Bundle `airlines.dat`; an
      `AircraftDirectory` singleton parses it at startup; resolve callsign →
      airline + country; surface on the card and the detail screen; unit +
      integration tests; ODbL attribution.
      Done: `directory/AircraftDirectory.kt` (AircraftIndex + RFC4180 parser +
      prefix lookup), `di/DirectoryModule.kt` (@Binds @IntoSet RunningComponent,
      loads at app start on IO), wired into Traffic/AircraftDetail ViewModels via
      `airlineIndex`. 9 new unit tests (parser + lookup). Verified on emulator
      against the live receiver: CCA856→Air China·China, LLM9723→Yamal·Russia,
      SBI5005→S7·Russia; numeric callsigns correctly show no operator. ODbL
      attribution still owed in the About surface (R4).
- [x] **R2. Card redesign (variant B) + theme polish.** Rebuild `AircraftCard`
      with the approved hierarchy (glyph, callsign + emergency badge, airline ·
      country, data cells with icons and trend colours, ICAO/frames footer,
      age + watch star). Tune typography/spacing to the lissen pattern. Update
      the detail screen to match.
      Done: new AircraftCard (variant B); detail TopAppBar shows the operator;
      theme container tokens pinned neutral (the uncontrolled M3 surfaceContainerHigh
      was tinting data cells purple against the neutral cards). Verified light +
      dark on emulator. Altitude grouped with thousands separators.
- [x] **R3. Map migration.** Replace osmdroid with MapLibre + OpenFreeMap;
      aircraft markers, trail polyline, tap→detail, lifecycle, attribution.
      Done: osmdroid fully removed; MapLibre GL Native 11.8.0 + OpenFreeMap
      "dark" style (no API key, attribution on map). Radar-blip markers tinted
      by selection, selected trail, fit-to-traffic, lifecycle-aware tile
      loading, tap-empty→deselect / tap-marker→select. R8 minified build and
      both device tiers green. NOTE: MapLibre 13.x dropped the Mapbox-compatible
      annotation API (addOnMarkerClickListener, IconFactory.fromBitmap, public
      LatLngBounds ctor); 11.8.0 keeps it and is still far newer than osmdroid.
- [x] **R4. Stats humanisation + help.** Human-readable DF17 type names,
      explained receiver counters, a Help/glossary screen + nav entry, About
      with licences.
      Done: `adsb/Df17Type.kt` maps type codes to friendly names; StatsScreen
      aggregates typeMix under those names (no more "TC n"); new `HelpScreen`
      (message types, aviation terms, receiver counters, data & licences) reached
      from a Settings "Help & glossary" button; ROUTE_HELP + showHelp() wired.
      Verified on emulator: Stats shows "Altitude report · 66" etc., Help renders
      all sections. ODbL/OSM attribution lives in the Help data section.
- [x] **R5. Verify & ship.** All tiers green, lint, `formatKotlin`, emulator
      smoke + screenshots of every screen, CHANGELOG + `docs/architecture.md`
      update (map provider, offline DB, limitations), commit+push per phase.
- [x] **R6. Feedback polish pass (user screenshots, 2026-12-15).**
      - Altitude-trail chart: sort + collapse duplicate timestamps (the stored
        trail is not time-ascending, which drew doubled/backwards segments and a
        fill that did not follow the line); round joins; hide the whole section
        below two samples instead of drawing an empty canvas.
      - Detail TopAppBar: two-line title (callsign + ICAO); the operator moved
        into the body — a three-line title overflowed the fixed-height bar.
      - Traffic: "Watched only" chip row replaced by a star toggle in the header.
      - Navigation: horizontal slide transitions replaced with cross-fade; the
        slide made back-navigation visibly stall on the heavy map screen.
      - Map basemap now follows the theme (positron light / dark) instead of
        being hardcoded dark.
      - Help is no longer a separate glossary screen; each message-type row
        carries an "i" tip opening that type's definition. HelpScreen, ROUTE_HELP
        and the Settings button removed.
      - Detail "Message types" humanized via the shared aggregateTypeMix.
      - Minified APK: ABI splits (MapLibre ships per-ABI native libs) cut it from
        46 MB to 12-16 MB; added MapLibre JNI keep rules because R8 renaming the
        SDK's Java callbacks aborted libmaplibre.so on sprite load (minified-only
        crash the acceptance tier caught).
- [x] **R7. Frozen-age bug hunt (user report, 2026-12-15).**
      Symptom: after a manual refresh the age stayed "0 s ago" and frame counts
      did not move. Field measurement on the real board (DIAG logs, socket
      capture) plus code reading gave the chain: a dump replays hours of
      SXLOG records; folding them inline delayed the live SXOBS lines that
      carry the board clock, so until the flood drained there was no anchor and
      the replayed old frames read as newest with fabricated ages; the dump
      anchor ("journal newest capture == now") then pinned ages at zero after
      quiet RF, and a late first Status wiped a live-proven anchor.
      - Replay (SXLOG) now feeds a separate best-effort flow (DROP_OLDEST
        buffer) so the live stream is never behind it; journal stays the truth
        and the next dump backfills drops.
      - noteBoot resets the anchor only on a proven reboot (boot id change).
      - anchorFromDump removed; ages come from live board-now / SXCLOCK only.
      - formatAircraft takes an explicit `now`; no-anchor aircraft show "—".
      - Age text ticks at 1 Hz per visible card (TrafficAgeText), so ages
        advance between data events.
      - Tests: two integration tests red on the old code (anchor wipe, dump
        anchor), unit tests for the now-plumbing and the no-clock branch;
        emulator-verified: honest ages right after connect and ticking ages
        with no interaction.
      - Known issue left alone by user decision: intermittent minified-only
        abort inside libmaplibre's onSpriteLoaded when the map tab is switched
        away mid-load (SDK race; acceptance tier flaky on it).

## Progress log

- 2026-12-15: R7 frozen-age fix shipped (replay/live split, anchor rules,
  1 Hz age tick). Acceptance tier stays flaky on a pre-existing libmaplibre
  race; deliberately untouched.
- 2026-12-15: direction approved (variant B). Research done: lissen theme,
  FR24/FlightAware/Flighty card patterns, MapLibre+OpenFreeMap, OpenFlights
  airlines.dat format confirmed, MapLibre 13.7.1 is current.