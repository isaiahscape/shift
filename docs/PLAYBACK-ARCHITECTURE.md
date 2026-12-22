# Playback architecture

Phone playback in `app/src/main/java/app/shift/player/playback/`. `PlaybackService` owns the players, the session and the order things start and stop in; each job lives in its own unit.

## Path of a track

```
controllers -> session/SessionPlayer -> PlaybackService -> two ExoPlayers (active, spare)
queue item -> AudioCache -> resolve/PlaybackStreamResolver -> extractor and decoder
decoder -> BitPerfectRoutingSink -> normal sink (effects) or exclusive output -> device
```

## Who owns what

| Package | Owns |
|---|---|
| `output/` | Output routing, triggers, the coordinator, player rebuild order, output error ladder |
| `audio/` | Effects (`SessionDsp`), negotiation; `audio/bitperfect/` the exclusive outputs and DAC memory |
| `player/` | Building players (`PlayerFactory`), what a track change does (`TrackChangeDispatcher`) |
| `queue/` | `SessionQueue` state; one file each for saving, bounded context, continuing to the next album, the AutoPlay tail and undo |
| `resolve/` | Turning an add-on queue item into a stream, and measuring it. An id that names no file or add-on track fails once as unavailable |
| `recovery/` | Failed tracks: retry, skip; load policies |
| `cache/` | Read-ahead |
| `progress/` | Once-a-second sample and sleep timer |
| `library/` | Android Auto catalog and session command handling |
| `session/` | Session player, commands, notification buttons, audio effect session |
| `presence/`, `lyrics/`, `diagnostics/` | Scrobbles and Discord, lyric subtitle, stats for nerds |
| `render/` | Decoder and renderer selection |

Still in `PlaybackService`: the player and analytics listeners, crossfade wiring and AutoMix artwork, player handoff, widget publishing, settings observers, the rebuild steps and each unit's host object.

## Where a track comes from

| Queue item | Opened by |
|---|---|
| Device file (`content://`, `file://`) | Media3, directly |
| SMB (`smb://`) | `SmbDataSource` |
| WebDAV (`http(s)://` with the saved login) | Media3's HTTP source |
| Add-on (`shift://source`) | `PlaybackStreamResolver`, through `SourceResolver` |

There is no other kind of source.

## How units connect

A unit takes what it needs through its constructor or a small `Host` interface the service implements. `queue/` shares one state object, with extension functions per concern. A unit never reaches into another unit's private state.

## Output changes

Every trigger goes `OutputTriggers` -> `requestOutputReconfiguration` -> `OutputCoordinator` -> reroute (`OutputRouter`) or rebuild (`PlayerRebuilder`). The events of one USB plug are first made into one change by `UsbPlugSettle`. To add a trigger: report it from `OutputTriggers`, put the decision in `OutputTriggerPolicy` with a test, and never set a preferred device outside `OutputRouter`.

## Threads

- Players, queue and units: main thread.
- Stream resolver: Media3's loader thread; blocking is allowed there.
- Sinks, loudness gain and `SessionDsp.activeFilter` reads: playback and audio threads.

## Adding behaviour

Put it in the unit that owns the job, or a new one. `PlaybackArchitectureTest` fails if the service grows past its 2,000 line budget or output calls spread.

> Part of the Shift docs: see the [Documentation Map](../AGENTS.md#documentation-map).
