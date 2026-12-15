# Changelog

## 0.2.0 — design overhaul & offline enrichment

### Traffic & design

- Spacious aircraft card (approved variant B): aircraft glyph, callsign with
  emergency badge, resolved operator line, live-data cells with icons and
  climb/descent colour coding, ICAO + frame-count footer, age + watch star.
- Theme surface-container tokens pinned to neutral neutrals; the M3 default
  had been tinting the data cells purple against the neutral cards.

### Offline airline directory

- Bundled OpenFlights airlines dump (ODbL) resolved fully offline: callsign
  prefix → airline + country on the card and the detail header. No network is
  used for lookups.
- Type / registration by ICAO24 hex is not available offline (no clean
  redistributable database); documented as a limitation, not silently dropped.

### Map

- osmdroid replaced with MapLibre GL Native + OpenFreeMap vector tiles: no API
  key, attribution on the map, radar-blip markers, selected trail, fit-to-traffic
  and lifecycle-aware tile loading. The basemap style follows the app theme
  (light → positron, dark → dark) instead of a hardcoded dark map.
- ABI splits: MapLibre ships per-ABI native libs, so each installable APK is now
  12-16 MB instead of a 46 MB universal; MapLibre's JNI-referenced Java surface
  is kept unobfuscated so R8 cannot abort the native map at sprite load.

### Age & receiver clock

- The "N min ago" age no longer freezes at "0 s ago" after a refresh. A journal
  dump replays hours of records, and folding them inline held every live
  observation — and with it the board-clock anchor — behind the flood, so the
  replayed old frames looked like the newest traffic with a fabricated age. The
  replay now runs on a separate best-effort path that never delays the live
  stream; the journal stays the source of truth and the next dump backfills.
- The first boot signal (Ready/Status/Clock) no longer discards an anchor the
  live SXOBS stream already proved for the same epoch; only a proven reboot
  (a boot id change) resets it.
- The dump's "newest journal capture == now" claim is gone: after a quiet RF
  window that stamp is minutes stale and pinned every age at zero. Ages now
  come only from live board-now lines and the SXCLOCK heartbeat.
- Age strings tick every second while their screen is visible; before they only
  changed when some data event happened to recompose the list.
- An aircraft with no wall-clock anchor shows "—" instead of an invented age.

Known issue: on the minified build an abort inside libmaplibre's sprite-loaded
callback can still race a fast map-tab switch (pre-existing SDK race, not
deterministic; the acceptance tier is flaky on it). Left untouched deliberately.

### Stats & help

- DF17 type codes are shown with human-readable names ("Airborne velocity")
  instead of raw "TC n"; the type mix aggregates under those names.
- Jargon gets inline help: each message-type row carries an "i" tip that opens
  that type's definition, rather than a separate glossary screen.

## 0.1.0 — from prototype to production app

The raw prototype (manual DI, in-memory state, three tabs) became a complete
Android application following the house pattern of `lissen-android`.

### Receiver channel

- Full SX* line protocol: `SXREADY`, `SXWIFI`, `SXOBS`, `SXSUPPORT`, `SXDF11`,
  `SXSTATUS`, `SXCLOCK`, `SXLOG`, `SXIMPORT`, `SXERROR`, torn-line guard.
- Hardened session: exponential backoff with jitter (1→30 s), 150 s read-idle
  timeout, ConnectivityManager callback for instant retry on network return,
  serialized command writes, boot-change journal backfill fed only by
  Ready/Status/Clock (journal records carry old boots — reacting to them
  caused a dump storm).
- A rebooted board restarts its monotonic epoch; the clock anchor resets with
  the boot id so captures are never converted to negative wall times.

### Persistence

- Room v2: `aircraft`, `frames` (UNIQUE `(boot, block)`), `positions`,
  `subscriptions`; exported schemas plus a real 1→2 migration and a
  MigrationTestHelper test.
- Single-writer pipeline: in-memory fold drives the UI; batched Room writes
  under a mutex; startup seeding; pruning caps (500 frames / 300 positions per
  aircraft, 20 000 global, 30-day stale aircraft, watchlist never pruned).
- The persist queue suspends under pressure instead of dropping frames; the
  channel counts the remaining buffer drops.

### Features

- Four tabs: Traffic (search, pull-to-refresh, watch stars), Map (osmdroid
  OSM, markers, selected-aircraft trail), Stats (message totals, hour bars,
  TC mix, top aircraft, receiver health), Settings (connection, auto-connect,
  notification toggles, appearance, SAF JSON export, clear-with-confirm).
- Aircraft detail: interactive altitude trail, frames, single-aircraft JSON
  share via FileProvider.
- Foreground service (`specialUse` + declared subtype) keeps the LAN session
  alive with the screen off; low-importance status notification with a Stop
  action; watch notifications for detections and altitude changes.
- English-only aviation UI (values-ru removed by instruction).

### Engineering

- Hilt everywhere, kotlinter, jacoco unit-tier report, three test tiers:
  77 unit (JUnit 5 + mockk), 21 integration (Hilt runner, Room, migration,
  repository end-to-end), 2 acceptance (UIAutomator against the R8-minified
  build vs a firmware-faithful FakeReceiver).
- R8 full mode with resource shrinking; `minified` build type proven by the
  acceptance suite.
- `docs/architecture.md` carries the concurrency checklist and known
  limitations.

### Verified on an emulator

AVD `adsb-dev` (android-37.0, x86_64), headless: all three test tiers green,
plus a manual smoke against the physical receiver at 192.168.1.86:3333 —
live traffic, search, detail, watch, stats, map, settings, pull-to-refresh.