# Pocket ADS-B — architecture

A mobile client for the SX1262 ADS-B receiver (`github.com/GrakovNe/sx1262-adsb`).
The board speaks a line protocol over TCP :3333; the app folds every observation
into a live traffic view and persists it in Room.

## Layers

```
channel/receiver/   TCP session, SxLineParser (every SX* line), backoff,
                    boot-change detection, network callback
traffic/            TrafficRepository (single writer), TrafficStoreImpl
                    (in-memory fold), Df17 decoder, BoardClock
persistence/        Room v2: aircraft, frames, positions, subscriptions
service/            MonitorService (foreground, specialUse) — lifecycle only
notifications/      WatchRules (pure) + WatchNotifier (posting)
export/             DumpBuilder (pure JSON assembly)
viewmodel/ ui/      one @HiltViewModel per screen, Compose M3
```

Data flow: socket lines → `ReceiverChannel` → `SxLineParser` → repository
ingest coroutine → dedupe `(boot, block)` → fold (UI StateFlow) + batched Room
writes. On startup the fold is seeded from Room, so restarts lose nothing.

## Concurrency checklist (AGENTS.md rule)

**Who else touches this state at the same time?**

- The fold (`TrafficStoreImpl`) is touched by the ingest collector (now on
  `Dispatchers.IO`) and by seed/clear from other coroutines; those three
  serialise on `foldLock`. The lock is never held across the persist-queue
  send, or a full queue would deadlock against clear. Every read for the UI
  goes through the snapshot StateFlow, never the mutable structures directly.
- Room is touched by the batched persist loop, the watch/unwatch suspend
  functions, export reads, prune and clear. All of them hold `dbLock` (Mutex);
  the persist loop is the only writer of frames/positions.
- The socket is touched by the session loop (reads), the command path
  (`sendCommand`, serialized by `writeLock`) and `closeSocket` from
  disconnect/reconnect. `connect()` closes the old socket before starting a
  new session, and the old session's cleanup only clears the field when it
  still owns that socket, so a late `finally` cannot blind the new session.
  `wantConnected`/`sessionHost`/`sessionPort` are `@Volatile`: Main writes
  them, the IO loop reads them.
- The foreground service holds no state of its own; it observes connection
  state (one collector, guarded against stacking) and posts/cancels
  notifications.

**What happens between the read and the write?** Any snapshot can be stale by
the time it is acted on: the traffic list is rebuilt from the snapshot on every
emission, and watch toggles re-read the subscription table inside `dbLock`
rather than trusting the list's `watched` flag. The detail screen merges the
watch flag from the same `watchedIcaos` flow the list uses.

**Where does exactly-once live?** In the database: `frames` has
`UNIQUE(boot, block)` and inserts are `IGNORE`-conflict-able, so a journal
replay after reconnect (or after an app restart re-seeding and re-dumping)
cannot duplicate a frame even if the in-memory dedupe set is gone. The
in-memory set is a latency optimization, not the guarantee. The persist queue
uses a suspending send, so a full queue slows ingest instead of dropping
frames; the only remaining drop point is the channel's event buffer when the
ingest backlog saturates, and those drops are counted in `ChannelStats.dropped`.

**Timeouts and leases: from which moment do they tick?**

- Read-idle (150 s): from the last byte received on the socket; the board
  prints at least every 60 s (SXCLOCK), so 150 s of silence means a dead link
  and triggers reconnect.
- Backoff: 1→2→4→8→16→30 s + jitter, armed after a failed session, reset on a
  successful connect; a network-appears callback cuts the wait short.
- Pull-to-refresh spinner: 15 s cap from the moment the dump is requested; the
  board answers with SXEND, which is what clears it.
- Nothing here is a lease: no work is ever "owned" by one actor waiting on
  another, so there is no expiry-while-pending hazard.

**Partial failure: side effect done, state not persisted?**

- A frame is persisted before the UI depends on it for exports; if the process
  dies between fold update and persist, the next dump (connect or manual)
  replays the journal and the UNIQUE key heals the gap. Losing a batch is
  acceptable by design; duplicating is not.
- Watch subscription writes are small and synchronous under `dbLock`; a failed
  insert surfaces as a failed toggle rather than a half-state.
- Notifications: a hit is emitted from the ingest path only after the frame is
  in the fold; a crash before posting loses the notification but never
  double-posts (the hit flow is in-memory, re-derived per frame).

**How do local fixes interact with the rest of the pipeline?**

- Boot-change re-dump is fed ONLY by Ready/Status/Clock. Journal records carry
  the boot they were captured in; reacting to those caused a dump storm
  (observed on the emulator against the real receiver, fixed 2026-12-15).
- The wall-clock anchor is a single (boardNow, wallMs) pair updated by Clock,
  anchored observations and dump end. Aircraft ages derive from it at combine
  time; older boots have no shared epoch and are flagged `sessionStale`
  ("previous session") instead of being given a fabricated time. A boot-id
  change resets `BoardClock` (its no-rewind guard would otherwise reject the
  restarted board's near-zero stamps and convert them to negative walls). The
  `traffic` combine and `observeDetail` both merge the same `watchedIcaos`
  flow, so list and detail can never disagree about the star.
- `clearTraffic` resets fold, DB and dump marker together under the same
  coroutine; the UI observes the reset through the snapshot flow (tests poll
  for it rather than assuming synchronous propagation through `stateIn`).

## Known limitations (deliberate)

- No crash reporter (ACRA): field tool, no backend. Noted, not an omission.
- Map tiles come from OpenFreeMap (MapLibre GL vector tiles over OpenStreetMap
  data); no offline tile pack, and the attribution renders on the map.
- Aircraft type / registration by ICAO24 hex is not resolvable offline: no
  cleanly redistributable hex→type database exists. The bundled offline
  directory resolves callsign→airline/country only.
- The board has no wall clock; ages before the first SXCLOCK anchor read as
  board-relative ("N s ago" against board now) or "previous session".
- Watch notifications fire from the live session only; a watched aircraft that
  appears while the app is dead notifies on next start (detection rule is
  "seen after absence", evaluated per ingest). Replay-proofed: hits for
  provably stale captures (older boot, or far behind board now) are dropped so
  a journal replay cannot notify for hours-old traffic.
- `ReceiverChannel`'s session/backoff loop has no unit tier of its own (it
  needs an Android Context and ConnectivityManager); the acceptance tier
  drives it against a firmware-faithful fake instead.
- `allowBackup=true` ships the database (receiver address, watchlist) to cloud
  backup — accepted for a field tool; flip to `false` if that ever matters.

## Test tiers

- `app/src/test` — pure JVM: protocol parsing (firmware fixtures), decoder
  book examples, fold, clock, watch rules, export builder, ViewModels.
- `app/src/androidTest` — Hilt runner: Room DAOs, schema + 1→2 migration
  (MigrationTestHelper against exported schemas), repository end-to-end with
  an in-process fake receiver.
- `acceptanceTest` — lissen `minifiedTest` mirror: self-instrumenting
  UIAutomator suite driving the R8-minified build against a
  firmware-faithful `FakeReceiver` on the device loopback; proves Hilt, Room,
  kotlinx.serialization and Compose survive minification.

Coverage: `./gradlew :app:jacocoTestReport` measures the **unit tier only**
(AGP 9 built-in Kotlin classes live in `intermediates/built_in_kotlinc`, not
`tmp/kotlin-classes`). The integration and acceptance tiers assert behaviour
on-device instead of contributing line coverage; merging their exec files into
this report would need a nonstandard agent-attachment pipeline that no house
project uses. The unit tier covers the pure logic: protocol parsing, decoder,
fold, clock, watch rules, export builder, view-model filters and map selection.