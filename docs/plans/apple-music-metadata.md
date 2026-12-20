# Apple Music artist and album info (metadata only)

Status: **approved 2026-12-18, in progress** (all of D1-D6 as recommended). Branch `claude/apple-music-metadata-e040e3`, based on `main` at `13bd3548`. Line numbers are from that commit.
Planning effort: **Medium**. Coding effort: **Medium** for info (new client + parser in `:shared`, one UI section on phone and TV detail pages, one setting); **High** for motion art (a second video-only player beside the bit-perfect audio path, and an edit near `NowPlayingScreen`'s register budget). Built as two phases so info can ship first.
Gap Audit: passed (5/5 checks), see the end. Decisions D1-D6: approved as recommended on 2026-12-18.

## In plain English (for the user)

When you open an artist or an album, Shift will look the name up on Apple Music's public catalogue and show what it finds under the header:

- **Artist page:** a short biography, the artist's genre, an artist photo (only when Shift has no picture of its own), "Top songs" (the ones you have play straight away; the rest are listed greyed out) and "Similar artists" (tapping one you have opens it).
- **Album page:** the album's editorial notes ("About this album"), release date, record label, genre and track count, and the Apple cover when the album has no artwork of its own.

Nothing plays from Apple Music and you never sign in. Shift uses the same two public, token-free sources the Flick player uses: the iTunes Search/Lookup service (names, ids, dates, label, covers, track lists, top songs) and the public music.apple.com web pages (biography, artist photo, similar artists, album notes). Results are remembered on the phone for a week, so pages open instantly the second time and still show the info offline. If the phone is offline or Apple does not answer, the page simply looks as it does today.

**Motion art (animated covers):** when Apple has an animated cover for the album, it plays silently in place of the still cover on the album page and on Now Playing. It is a short looping video with no sound, played by its own small video player that never touches the music output. It pauses whenever bit-perfect USB output is active. Its quality is adjustable, set separately for Wi-Fi and mobile data like audio quality: Off, Data saver, Auto (fits your screen), High or Maximum (up to 4K).

**Artist signatures:** Apple Music has no signature images, and neither does Flick. Shift's existing signature feature (your own signature API in Settings) stays the source for those; nothing changes there.

A new switch, **Settings → Lyrics & info → Artist and album info from Apple Music**, turns it all off. When off, Shift makes no Apple requests at all.

Two project rules are affected and need your OK (D1, D2): the "no online music platform" rule, and the "no hardcoded addresses" rule.

## Source studied: `moss-apps/flick`

- License: **MIT** (`LICENSE`, "Copyright (c) 2026 Flick Player Contributors"). We port the logic to Kotlin; `NOTICE` gets a credit line with the MIT notice.
- Code: `lib/services/apple_music/apple_music_metadata_service.dart` (~1,100 lines), `apple_music_cache.dart`, `apple_music_settings.dart`.
- Token: **none**. No developer JWT and no web-player token. Endpoints (checked live 2026-12-18, all answer):
  - `GET https://itunes.apple.com/search?term=<name>&media=music&entity=musicArtist&limit=5&country=<sf>` → `artistId`, `artistName`, `primaryGenreName`, `artistLinkUrl`.
  - `GET https://itunes.apple.com/lookup?id=<artistId>&entity=album&limit=200&country=<sf>` → discography: `collectionId`, `collectionName`, `releaseDate`, `primaryGenreName`, `trackCount`, `copyright` ("℗ 2016 … XL Recordings Ltd" → label), `artworkUrl100` (rewrite `100x100bb.` → `1500x1500bb.`).
  - `GET https://itunes.apple.com/lookup?id=<artistId>&entity=song&sort=popular&limit=10&country=<sf>` → top songs.
  - `GET https://itunes.apple.com/lookup?id=<collectionId>&entity=song&limit=300&country=<sf>` → album track list (`trackName`, `trackNumber`, `discNumber`, `trackTimeMillis`).
  - `GET https://music.apple.com/<sf>/artist/-/<artistId>` (follows a 301) → `<script type="application/ld+json">` `description` (bio) and `image`; fallback `og:description` / `og:image`; similar artists from the `aria-label="Similar Artists"` section's `data-testid="ellipse-lockup__title"` texts. Page is ~785 KB.
  - `GET https://music.apple.com/<sf>/album/-/<collectionId>` → `<script id="serialized-server-data">` JSON, `data[].data.sections[].items[].modalPresentationDescriptor.paragraphText` (editorial notes).
- Storefront: device locale country (`[a-z]{2}`), else `us`; page scrapes retry `us` when the local storefront page is empty.
- Matching: artist = exact normalized name, else first iTunes result. Album = within that artist's discography: exact normalized name → base name (cut at ` (`, ` [`, ` - `, `: `) → containment (both ≥ 4 chars).
- Hygiene: 12 s timeout; 429 → throttle for `Retry-After` (default 30 s); 403 → throttle 1 h; placeholder bios whose first sentence mentions "apple music" dropped; image `meta/apple-music.png` dropped.
- Cache: success 7 days (artist id 30 days, top songs 1 day), "not found" 2 h, transient errors 30 s in memory only, never on disk.

Motion art: Flick gets it from the third-party relay `artwork.boidu.dev` (`lib/services/motion_art/animated_artwork_service.dart`), which we will **not** use (third-party infrastructure). Checked live 2026-12-18: the public album page itself carries it. For an album with motion art (Midnights, id 1649434996) the page has `<amp-ambient-video class="editorial-video … editorial-video--cover" src="https://mvod.itunes.apple.com/itunes-assets/…/P…_default.m3u8">` (square cover video) plus a second `"video":"https://mvod.itunes.apple.com/…_default.m3u8"` entry in the serialized JSON (other variant, to be identified as tall/square from its `editorialVideo` key while coding). The playlist is HLS with no audio rendition. Its variant list (checked live) has SDR rungs at 360², 408², 456², 486², 768², 960², 1080², 1920² and 2160², in H.264 and HEVC, from ~0.26 Mbit/s (768² HEVC) and ~0.37 Mbit/s (360² H.264) up to ~11 Mbit/s (1080² H.264) and ~25 Mbit/s (2160² HEVC). An album without motion art (A Moon Shaped Pool) has none: the lookup then caches "none". Flick's motion-art widget mutes the video, never takes audio focus, and suppresses it during exclusive bit-perfect output: we copy those three rules.

Other Flick uses of Apple Music, **out of scope here** (see D5): cover-art import into the library (we cover the display part), album identification / auto tag fixing (writes tags; needs its own plan). Flick has no artist-signature source.

## What Shift has today (from the search scout, re-read at `13bd3548`)

- Detail page model: `DetailPage` at `shared/src/commonMain/kotlin/app/shift/player/data/model/Models.kt:518` (`browseId`, `title`, `subtitle`, `thumbnailUrl`, `songs: UiState<List<Song>>`, `type: BrowseType`, `sections`). `BrowseType` at `Models.kt:449`. Artist name = `title`; album artist is inside `subtitle`, split by `DetailPage.headerLines` at `DetailScreen.kt:3422`.
- Phone page: `DetailScreen` at `app/src/main/java/app/shift/player/ui/screens/DetailScreen.kt:346` (3,560 lines, a giant composable: DEX register budget applies). `ReleaseHeader` :1761, `ArtistHeader` :2322, artist hero image `effectiveLocalArtistHero` :611, artist signature lookup :579-:608 (the model to copy: a repository object with an in-memory LRU and an `updates` StateFlow; `app/src/main/java/app/shift/player/data/canvas/ArtistSignatures.kt:38`). Called from `MainActivity.kt:2254`.
- TV page: `TvDetailScreen` at `tv/src/main/java/app/shift/player/ui/tv/screens/TvDetailScreen.kt:65` (+ `TvDetailParts.kt`), reads the same `DetailPage` from `MainViewModel.detailStack`.
- HTTP: `Http.transportClient` at `shared/src/jvmSharedMain/kotlin/app/shift/player/data/Http.kt:146` (no WebDAV credential; the one third-party calls must use). `LrcLib` (`shared/.../data/lyrics/LrcLib.kt:27`) already hardcodes its public base URL `https://lrclib.net/api`: precedent for a public metadata endpoint.
- No existing artist bio / album info fetcher, no Last.fm / MusicBrainz / Deezer, no online-check helper (failures are handled as null returns).
- Settings: `AppSettings.kt` toggles are `MutableStateFlow`s (example `syncedLyrics` :779, load :1329, setter :1971, key :3158). `exportPrefs()` :2904 backs up every key not in `SECRETS` (:3000) or `DEVICE_LOCAL` (:3019): a new toggle is backed up automatically. Settings rows: `SettingsSheet.kt:1304-1311` (Synced lyrics), signature API row :1188.
- Memory trim: `ShiftApplication.trimUiCaches()` at `ShiftApplication.kt:256`, other repositories listed :270-:274.
- Guard test: `app/src/test/java/app/shift/player/RemovedPlatformsTest.kt` (forbidden terms :52-63, `ALLOWED` file/term pairs :67-77, plex.tv → `PlexAuth.kt` only).
- Tests: `:shared` jvmTest has `mockwebserver:5.3.2` (`shared/build.gradle.kts:56`).

## Decisions for the user

- **D1. Rule exception (required).** AGENTS.md "Music sources" and `.agents/rules/data-network.md` say no online music platform client or host. Proposal: add one narrow exception worded like plex.tv: *"`itunes.apple.com` and `music.apple.com` are called only from `AppleMusicClient.kt`, read-only and without sign-in, for artist and album information shown on detail pages; never for playback, streaming, search results or downloads."* `RemovedPlatformsTest` gains both hosts as forbidden terms with that single file allowlisted, so any other use fails CI. Recommended: yes.
- **D2. Hardcoded addresses.** The two Apple hosts are public, need no key, and are fixed by Apple, exactly like `lrclib.net` today. No token or secret exists to hide. Proposal: keep them as two `private const val`s in `AppleMusicClient.kt` (the only file allowed to name them), add nothing user-configurable. Recommended: yes.
- **D3. Default of the switch.** On (info appears straight after the update; artist/album names are sent to Apple when a page opens) or Off (privacy-first; user turns it on). Recommended: **On**, matching Flick and lyrics, with the toggle and a one-line subtitle saying names are looked up on Apple Music.
- **D4. Album track list from Apple.** Use it only to list "N more songs on this album" (tracks the user does not have, greyed, not playable), or skip it. Recommended: include, collapsed under the notes.
- **D5. Later, separate plan (not in this one):** album identification / auto tag fixing. Recommended: follow-up plan.
- **D6. Motion art defaults.** Two quality settings like audio quality: "Animated covers on Wi-Fi" (default Auto) and "Animated covers on mobile data" (default Off). Always paused during bit-perfect USB output and in battery saver. D1's exception then names three hosts: `itunes.apple.com`, `music.apple.com`, `mvod.itunes.apple.com` (video only, from `AppleMotionArt.kt`). Recommended: yes.

## Design

### 1. Client + parser in `:shared` (new package `shared/src/jvmSharedMain/kotlin/app/shift/player/data/metadata/applemusic/`)

- `AppleMusicModels.kt` — `@Serializable` data classes (kotlinx-serialization; versioned via `AppleMusicCache.SCHEMA = 1`):
  - `AmArtist(id, name, genre?, url)`
  - `AmArtistInfo(artistId, bio?, imageUrl?, similar: List<String>)`
  - `AmSong(title, album?, durationMs?, trackNumber?, discNumber?)`
  - `AmAlbum(id, name, artistName, url, artworkUrl?, releaseDate?, genre?, trackCount?, label?)`
  - `AmArtistData(artist, info?, topSongs)`, `AmAlbumData(album, notes?, tracks)`; each with `hasContent`.
- `AppleMusicParser.kt` — pure functions, no I/O, fully unit-tested: `parseArtistSearch(json)`, `bestArtist(query, list)`, `parseAlbums(json)`, `bestAlbum(query, list)`, `parseSongs(json)`, `parseArtistPage(html)` (JSON-LD → og: fallback, placeholder filter, entity decode, paragraph normalize, similar artists), `parseAlbumNotes(html)`, `artworkUrl(url, size)`, `labelFromCopyright(text)` (strip leading `℗`/`©`/`(P)`/`(C)` and a 4-digit year; null when nothing remains), `normalize(name)` (lowercase, collapse spaces, NFKC; shares `String.normalized()` if `ArtistSignatures.kt` exposes one in `:shared`, else one new helper used by both).
- `AppleMusicClient.kt` — the **only** file naming the two hosts.
  - `HttpUrl.Builder` for every URL (query values encoded; never string concatenation). Storefront validated `^[a-z]{2}$`.
  - `Http.transportClient.newBuilder().callTimeout(12, SECONDS).build()` (built once, lazily), header `User-Agent: Shift/<version>` (version passed in by `init`, no user data).
  - Bounded body read: 3 MB cap for HTML, 1 MB for JSON (reuse the bounded-read helper pattern from `data/sources/BoundedReads.kt`; if it is `:app`-only, add a 15-line `readCapped()` in the client).
  - Throttle: `@Volatile throttleUntilMs`; 429 → `Retry-After` or 30 s, 403 → 1 h. Throttled / timeout / IOException / non-200 (except 404) → `AmTransient` exception; 404 / no match → `null`.
- `AppleMusicCache.kt` — two layers:
  - Memory: `LinkedHashMap` LRU capped at 96 entries (`synchronized`), with `trimMemory()`.
  - Disk: `<cacheDir>/apple_music/<sha1(key)>.json`, each `{schema, savedAt, ttlMs, value|null}` written via `encodeToStream` to a temp file then renamed (fail closed: unreadable or wrong schema = miss, file deleted). Capped at 400 files: on write, if over, delete oldest by `lastModified` (one `listFiles` per write, no full-map snapshots). Being in `cacheDir`, Android may clear it, and it is not part of backups.
  - TTLs as in Flick: info 7 d, artist id 30 d, top songs 1 d, not-found 2 h (memory and disk), transient 30 s memory only, never disk.
  - Stale-while-error: when a refresh of an expired entry fails transiently, the old value is returned and kept (rule: retain valid cached data across transient failures).
  - In-flight dedupe: one `Deferred` per key in a bounded map, so two composables asking at once make one request.
- `AppleMusicRepository.kt` — `object AppleMusicRepository`:
  - `fun init(cacheDir: File, appVersion: String)` (called from `ShiftApplication.onCreate`, next to the other `init`s).
  - `suspend fun artist(name: String, storefront: String?): AmArtistData?` and `suspend fun album(album: String, artist: String, storefront: String?): AmAlbumData?` — run on `Dispatchers.IO`, never throw, artist info + top songs and album notes + tracks fetched in parallel (`coroutineScope { async }`, two at a time, no fan-out).
  - `fun cachedArtist(...)` / `cachedAlbum(...)` for the first frame; `val updates: StateFlow<Int>` like `ArtistSignatureRepository`.
  - `fun deviceStorefront(locale: Locale)`; `fun trimMemory()`; `fun clear()` (wipes memory + disk; used by the toggle going off and by a "Clear cache" path if any).
  - Skips generic names (reuse `GENERIC_ARTIST_NAMES` used at `DetailScreen.kt:575`; move it to `:shared` if it is in `:app`), blank names, and `local:all` / folder pages.

### 2. Setting

- `AppSettings.kt`: `val appleMusicInfo = MutableStateFlow(true /* D3 */)`, load next to :1329 with `KEY_APPLE_MUSIC_INFO = "apple_music_info"` (next to :3158), setter `setAppleMusicInfo(v)` next to :1971; turning it off calls `AppleMusicRepository.clear()`. Not added to `SECRETS` / `DEVICE_LOCAL`, so `exportPrefs()` backs it up and `importPrefs()` restores it (type-mismatch isolation already there).
- `SettingsSheet.kt` after the Synced lyrics row (:1311): `row(title, "apple", "music", "artist", "album", "biography", "info") { SettingsRow(icon = SfIcons.Info, title = R.string.apple_music_info, subtitle = R.string.apple_music_info_subtitle, toggle) }`. Collected value comes in through the existing settings-state holder (`SettingsSheet.kt:2226` pattern), not a new collector in the giant composable.
- TV settings: if `:tv` has a settings list with lyrics toggles, add the same row there; otherwise the phone/backup setting governs TV too.

### 3. Phone UI (`DetailScreen.kt`, giant: zero new locals or collectors inside `DetailScreen`)

- New file `app/src/main/java/app/shift/player/ui/screens/detail/AppleMusicInfo.kt`:
  - `@Composable fun rememberAppleMusicInfo(page: DetailPage, songs: List<Song>): AppleMusicInfoState` — owns the `collectAsStateWithLifecycle()` of `AppSettings.appleMusicInfo` and `AppleMusicRepository.updates`, the `LaunchedEffect` (waits for `nameSettled` exactly like the signature lookup at :589, so a multi-artist credit is never looked up), and the album artist from `headerLines`' credit part. Returns an `@Immutable` state with `artist: AmArtistData?`, `album: AmAlbumData?`.
  - `LazyListScope.appleMusicInfoItems(state, songs, onSongClick, onArtistClick)` — adds the list items: "About" card (bio / notes: 4 lines, "More" expands; Material 3 surface, Google Sans Flex text styles already in the theme), facts row (genre · release date · label · track count), Top songs (matched to the page's local `songs` with `TrackMatcher` from `:shared` by title + duration ±3 s; matched rows play, others greyed and not clickable), Similar artists chips (opens the local artist only if `LocalGroups` has one; otherwise plain text), "N more songs on this album" collapsed list (D4). Each item has a stable `key` and `contentType`.
- In `DetailScreen`: one call `val amInfo = rememberAppleMusicInfo(page, rawSongs)` replaces nothing but adds one local: to stay inside the 240-register budget, it goes into the existing per-page state holder that already groups `signature` and `localArtistFallbackCover` (:584-:611); if there is none, the signature lookup and the new lookup move together into one `rememberArtistExtras(page, rawSongs)` holder returning both, which removes three locals and adds one (net −2).
- Artist photo: `effectiveLocalArtistHero` (:611) becomes `page.thumbnailUrl ?: localArtistFallbackCover ?: amInfo.artist?.info?.imageUrl` only when the page has no image of its own; Apple images load through Coil from `mzstatic.com` with the normal memory/disk cache, size 1500 → requested at the hero's pixel size via the size rewrite (`artworkUrl(url, px)`), never full 1500 on small screens.
- Album cover: in `ReleaseHeader` (:1761) the sleeve falls back to `amInfo.album?.artworkUrl` only when `page.thumbnailUrl` is null and the songs have no cover. Display only; nothing is written into files or into `LocalArtwork`.
- The section is placed after the track list for albums and after the header/top shelves for artists. Hidden entirely while loading and when nothing came back (no spinner, no error text: "add no popups or wording unless asked").

### 3b. Motion art (album page + Now Playing)

- Parser: `AppleMusicParser.parseMotionArt(html): AmMotionArt?` (`squareHls`, `tallHls?`, `previewImage?`) from the same album page already fetched for notes, so no extra page request. Only `https://mvod.itunes.apple.com/…m3u8` URLs are accepted (host checked with `HttpUrl`); anything else is dropped. `AmAlbumData` gains `motion: AmMotionArt?`; the cache keeps it with the album (the HLS URLs are stable asset paths; 7 d TTL like the notes).
- Player: new `app/src/main/java/app/shift/player/ui/artwork/MotionArtPlayer.kt` (`:sharedUi` if Now Playing needs it there, since `NowPlayingScreen` lives at `sharedUi/src/jvmSharedMain/kotlin/app/shift/player/ui/player/NowPlayingScreen.kt:811`). One process-wide, lazily built Media3 `ExoPlayer` for video only:
  - `DefaultRenderersFactory` subclass that builds **no audio renderer** (`buildAudioRenderers` empty), `setAudioAttributes(…, handleAudioFocus = false)`, volume 0, `REPEAT_MODE_ONE`, `HlsMediaSource` over `OkHttpDataSource` with `Http.transportClient` (`media3-exoplayer-hls` and `media3-datasource-okhttp` are already dependencies, `app/build.gradle.kts:294`, `:299`).
  - Quality: `enum class MotionArtQuality { OFF, DATA_SAVER, AUTO, HIGH, MAXIMUM }` in `AppSettings` (stored by name; unknown names read as the default). Mapped to `TrackSelectionParameters` by one pure function `motionTrackParams(quality, viewPx): MotionLimits(maxSide, maxBitrate)`:
    - `DATA_SAVER`: max side 486, max bitrate 1.2 Mbit/s (≈ 0.3–1 Mbit/s rungs).
    - `AUTO`: max side = the view's pixel size (rounded up to the next rung), max bitrate 6 Mbit/s; ExoPlayer's adaptive selection picks within that.
    - `HIGH`: max side 1080, no bitrate cap (≈ 2–11 Mbit/s).
    - `MAXIMUM`: no caps (up to 2160², ≈ 25 Mbit/s); falls to the best rung the device can decode (HEVC 4K only where `MediaCodecList` reports support, which Media3 checks itself).
    - `OFF`: no player is created and no request is made.
    - SDR only (`setPreferredVideoMimeTypes` H.264 first on `DATA_SAVER`, HEVC preferred otherwise, since it is half the bitrate for the same picture).
  - The effective quality is `if (metered) motionArtQualityCellular else motionArtQualityWifi`, the same metered test `effectiveAudioQuality` uses (`AppSettings.kt:355`-`:356` audio pair, metered note at :376-:390). A network change while playing re-applies the parameters without restarting the loop.
  - Segment cache: its own Media3 `SimpleCache` in `<cacheDir>/motion_art/` with `LeastRecentlyUsedCacheEvictor(150 MB)` (separate from the audio cache, never shared with `AudioCache`). A loop replays from disk, so data is spent once per album and quality level, not per loop; the MB-per-minute figures are first-play figures. `clear()` of the repository also clears this cache.
  - It is completely separate from `PlaybackService`'s player: no session, no `AudioTrack`, nothing in `playback/`. `PlaybackService` and `PlaybackArchitectureTest` are untouched.
  - Released when no screen shows it, in `trimUiCaches(includeVisualSurfaces = true)` and on `onTrimMemory(UI_HIDDEN)`.
- Composable `MotionArt(album: AmMotionArt?, still: @Composable () -> Unit, modifier)`: shows `still` (today's cover) until the first video frame is rendered, then crossfades; falls back to `still` on any player error, while loading, when offline, and when any of these is true: the effective quality is Off, battery saver, `AppSettings` reduce-motion, or bit-perfect / exclusive USB output active (read from the existing output-state flow the DAC badge uses; to be located while coding, in `playback/` state exposed to UI). Pauses with `Lifecycle.ON_PAUSE`.
- Album page: `ReleaseHeader` (`DetailScreen.kt:1761`) wraps its sleeve in `MotionArt(...)` (square). Inside the header composable, not in `DetailScreen` itself, so the giant composable gains no locals.
- Now Playing: the artwork slot wraps its cover in `MotionArt(...)`, square variant; the full-bleed / background style uses the tall variant when present. The album lookup for the current song (`song.album`, `song.artist`) is done in a small `rememberNowPlayingMotionArt(song)` holder outside `NowPlayingScreen`'s body and passed in as one parameter, so the 240-register budget is not touched (`DexRegisterBudgetTest`, `assembleDevRelease` check). Skipped for songs with no album name.
- TV: album page header only (TV Now Playing unchanged in this plan).
- Settings rows under the info row, built like the audio quality picker (`SettingsSheet.kt:2296`, `:3838` pattern, a choice dialog): "Animated covers on Wi-Fi" and "Animated covers on mobile data" (`KEY_MOTION_ART_QUALITY_WIFI` default `AUTO`, `KEY_MOTION_ART_QUALITY_CELLULAR` default `OFF`; both backed up, neither device-local). Each option's subtitle names its size and rough data use per minute (Data saver ≈ up to 9 MB/min, Auto ≈ up to 45 MB/min, High ≈ up to 80 MB/min, Maximum ≈ up to 190 MB/min; numbers recomputed from the measured rungs while coding).

### 4. TV UI

- `TvDetailParts.kt`: `TvAppleMusicAbout(state)` — bio/notes (focusable card, opens a full-text dialog on click), facts line, top songs as a focusable row (matched rows play). Used from `TvDetailScreen.kt` under the header via the same `rememberAppleMusicInfo` (moved to `:sharedUi` if `:tv` cannot see `:app` code; the state function has no `:app` dependencies other than `AppSettings`, which `:tv` already reads).

### 5. Docs and notices (after D1/D2 approval)

- `AGENTS.md` "Music sources": add the Apple exception sentence (D1).
- `.agents/rules/data-network.md` Networking bullet: add Apple to the list of allowed metadata calls, same wording.
- `NOTICE`: "Apple Music metadata lookup adapted from Flick (https://github.com/moss-apps/flick), MIT License, Copyright (c) 2026 Flick Player Contributors" + MIT text.
- `README.md` features list: one line. Release notes are written at release time, not now.

## Tests

`:shared` jvmTest (`shared/src/jvmTest/kotlin/app/shift/player/data/metadata/applemusic/`):
- `AppleMusicParserTest` with hand-written, synthetic fixtures (no copied Apple text): artist search exact vs fallback; album match exact / base-name / containment / no match under 4 chars; "Fearless (Taylor's Version)" does not match "Fearless" when the exact edition exists; JSON-LD bio + og fallback; placeholder bio dropped; `apple-music.png` image dropped; entity decode (`&amp;`, `&#x27;`, `&#39;`); album notes from serialized-server-data; malformed JSON/HTML → null, never throws; `artworkUrl` rewrite; `labelFromCopyright` ("℗ 2016 X Ltd" → "X Ltd", "© 1997 Y" → "Y", "℗ 2016" → null).
- `AppleMusicClientTest` with MockWebServer (client takes a base-URL override for tests only, `internal`): 200 path; 404 → null; 429 with `Retry-After: 5` → transient and throttled; 403 → throttled; timeout → transient; body over cap → transient; storefront fallback to `us` when the local page is empty; query encoding of `AC/DC & "Friends"`.
- `AppleMusicCacheTest` with a fake clock and temp dir: TTL expiry; not-found cached 2 h; transient never written to disk; stale value kept on transient refresh failure; wrong schema / corrupt file → miss and deleted; 400-file cap evicts oldest; `trimMemory()` empties memory only; `clear()` empties both.
- Motion art parser: cover-variant `amp-ambient-video` src and JSON `video` entry found; non-`mvod.itunes.apple.com` or non-`.m3u8` URLs dropped; album page with no video → null.
- `AppleMusicRepositoryTest`: toggle off → zero requests; generic/blank names → zero requests; two concurrent calls → one request.

`:app` unit tests:
- `RemovedPlatformsTest`: add `itunes.apple.com`, `music.apple.com` to the forbidden list, allowlist `shared/.../metadata/applemusic/AppleMusicClient.kt` for both. Test files are not scanned, so fixtures may name the hosts.
- `AppSettings` backup round-trip test (existing settings backup test): `apple_music_info` exported and restored.
- `LocaleStringsTest` (19 locales) via `locale-writer`.
- `DexRegisterBudgetTest` and `PlaybackArchitectureTest` must stay green (no `PlaybackService` change).
- `MotionArtGateTest` (pure function `shouldPlayMotion(quality, batterySaver, reduceMotion, exclusiveOutput)`): every blocking condition returns false; Wi-Fi + defaults returns true; metered + defaults returns false (cellular default Off).
- `MotionArtQualityTest` (pure `motionTrackParams`): each level gives the stated max side / bitrate; `AUTO` follows view size (300 px → 360, 1000 px → 1080); unknown stored name → default; Wi-Fi vs metered picks the right setting.
- `RemovedPlatformsTest` also forbids `mvod.itunes.apple.com` outside `AppleMotionArt.kt` / the parser file.

## Strings (all 19 locales, via `locale-writer`)

- `apple_music_info` — "Artist and album info"
- `apple_music_info_subtitle` — "Biographies, album notes and top songs from Apple Music"
- `apple_music_about_artist` — "About"
- `apple_music_about_album` — "About this album"
- `apple_music_more` — "More" / `apple_music_less` — "Less"
- `apple_music_top_songs` — "Top songs"
- `apple_music_similar_artists` — "Similar artists"
- `apple_music_label` — "Label"
- `apple_music_released` — "Released %1$s"
- `apple_music_more_tracks` — plural `%d more song on this album` / `%d more songs on this album` (D4)
- `apple_music_source` — "From Apple Music" (small caption under the section, attribution)
- `motion_art_wifi` — "Animated covers on Wi-Fi" / `motion_art_cellular` — "Animated covers on mobile data"
- `motion_art_quality_off` — "Off", `_data_saver` — "Data saver", `_auto` — "Auto", `_high` — "High", `_maximum` — "Maximum"
- `motion_art_quality_data_saver_detail` — "Small, about %1$d MB per minute", `_auto_detail` — "Sized to your screen", `_high_detail` — "Sharp, up to %1$d MB per minute", `_maximum_detail` — "Up to 4K, up to %1$d MB per minute"

## Phases and verification

1. `:shared` models, parser (incl. motion art), client, cache, repository + all `:shared` tests (CI: `:shared:jvmTest`).
2. Info: setting, phone UI, TV UI, strings, `RemovedPlatformsTest`, docs, `NOTICE` (CI: `:app:testDevDebugUnitTest` incl. `LocaleStringsTest`, `DexRegisterBudgetTest`; `:app:assembleDevDebug`; `:tv:compileDevDebugKotlin`; `:app:assembleDevRelease -PshiftArm64Only=true "-Pshift.bundleWear=false"`).
3. Motion art: `MotionArtPlayer`, `MotionArt` composable, album header, Now Playing, settings rows, gate test; same CI set plus `DexRegisterBudgetTest`.
4. `ui-layout-reviewer` on the new section (phone, tablet, landscape, large font, TV), self-audit + `/neon-review` on the diff, fix, commit, push the branch, green `Shift Check`.

The PC has no JDK, Android SDK or emulator, so all builds and tests run on GitHub CI through `gradle-ci-scout`. The live emulator test that AGENTS.md asks for cannot run here: the Preview APK from CI must be checked on a device by the user (online: info appears; airplane mode after one visit: cached info still shows; airplane mode on an unvisited artist: page unchanged; toggle off: section gone, no requests; motion art: plays silently on an album that has it, follows each quality level on Wi-Fi (check the picked rung in Stats for nerds or logcat), stays off on mobile data by default, never plays and never glitches the audio while a USB DAC is in bit-perfect mode).

## Known limits

- Scraping music.apple.com pages can break if Apple changes its page markup; every parser fails soft to "no info", and the iTunes API part (dates, label, genre, top songs, covers) keeps working on its own.
- Artist matching by name can pick the wrong artist for common names ("Nirvana" 1960s UK band); the exact-name rule and genre shown make this visible, but there is no manual "this is the wrong artist" fix in this plan.
- Bios and notes are in the storefront's language (English for `us`), not always the app's language.
- No Apple cover is written into the music files or Shift's artwork store.
- Motion art exists only for albums Apple has made it for (mostly recent major releases), and only when Shift matched the album; a matched different edition may show that edition's video.
- Whether a second, video-only player disturbs USB bit-perfect output on real DAPs can only be proven on a device; the plan keeps it fully off in that mode.

## Gap Audit (5/5)

1. **Full pipeline and sibling surfaces:** producer (`AppleMusicClient`) → cache (`AppleMusicCache`, schema 1) → repository → consumers: phone `DetailScreen` (artist + album), TV `TvDetailScreen`, settings row, settings search keywords, backup. No CI trigger change; `RemovedPlatformsTest` updated. Now Playing (phone, `:sharedUi`) gets motion art; TV Now Playing, widgets, lock screen and Wear OS do not (still covers as today). Wear OS shows no detail pages: no change. Android Auto browse shows no bios: no change.
2. **Track edge cases:** pages built from Local, SMB, WebDAV, Jellyfin, Plex and Downloaded songs all use `DetailPage.title`/`subtitle`, so all get the lookup; device folder pages, `local:all`, playlists and generic names ("Various Artists", "Unknown Artist") are skipped. Top-song matching uses only the page's own songs, so rows from removed platforms are never offered as playable.
3. **Offline, errors, cache hygiene:** transient failures (offline, timeout, 429/403, non-200) are never written to disk and live 30 s in memory; stale valid data is kept on refresh failure; throttle prevents hammering; `AppleMusicRepository.trimMemory()` wired into `ShiftApplication.trimUiCaches()` (next to :274); disk cache capped at 400 files in `cacheDir`.
4. **Persistence, backup, localization:** one new boolean, auto-included in `exportPrefs()`/`importPrefs()`; cache schema version in the cache file; 11 new strings across all 19 locales checked by `LocaleStringsTest`; no data migration.
5. **Safety and budgets:** URLs built with `HttpUrl.Builder`; HTML/JSON bodies size-capped; parser never throws; `Http.transportClient` (no WebDAV credential leaks to Apple); no tokens, no user data in requests beyond the artist/album name and storefront; no `PlaybackService` change; `DetailScreen` gets net zero or fewer locals (lookups grouped in one holder); bounded concurrency (two parallel requests per page); one shared video-only ExoPlayer with no audio renderer, released on trim, never created in bit-perfect mode.

## Progress and differences from the plan (2026-12-18)

Done: `:shared` client, parser, cache, repository and tests (CI green on run 50255184248); settings; phone artist/album section; album sleeve and Now Playing motion art; TV About card; strings; `RemovedPlatformsTest`; NOTICE, AGENTS.md and data-network rule.

Differences:
- The Apple pages' own structured data (`serialized-server-data`) is the primary source for bio, artist photo, similar artists, album notes and motion art; JSON-LD and Open Graph are only the biography/photo fallback. Language-independent, unlike Flick's "Similar Artists" label scan.
- Settings sit in **Settings → Appearance**, beside the artist-signature and lyrics rows (that is where those already live), not in a new "Lyrics & info" group. The two quality rows appear only while the info switch is on.
- Motion art: one small video-only ExoPlayer per visible cover (at most two at once: album page under Now Playing), created on show and released on hide, instead of one process-wide player; a single player can only draw to one surface. Video starts only when the cover is at least 240 px (a docked mini-player thumbnail never plays) and only while the screen is resumed. Now Playing gets it through a new `PlayerHost.CoverMotion` hook drawn inside `AutoMixPlayerCover`, so `NowPlayingScreen` only passes `song` (two named arguments, no new locals).
- Similar artists are shown as plain chips, not links: checking whether each one exists in the library is left out.
- `DiscordArtworkLookup.kt` already searched iTunes for Discord status covers before this change; the rule text and `RemovedPlatformsTest` allowlist now name it. Moving it onto `AppleMusicClient` is a possible follow-up.
- `GENERIC_ARTIST_NAMES` in `DetailScreen.kt` now points at the one list in `AppleMusicParser`.
