# Changelog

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