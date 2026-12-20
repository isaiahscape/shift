# Library: short category list, no Play / Shuffle, Recently Added grid

Status: built and pushed. GitHub Actions passed on b8007038 (parts 1 to 3: Shift Check, Shift Preview APK, TV) and on 0551cdd5 (part 4: Shift Check, Shift Preview APK). Not run on a device (see Open).
Gap Audit: passed (5/5 checks).

## What changed

### 1. Header (hub layout of `local:all` only)

- `DetailScreen.kt`, `item(key = "header")`: the hub draws its name alone in place of `ReleaseHeader` (`LibraryListHeader`, see 4).
- The name is Home's heading (`LibraryScreen.kt`, `displayLarge`, `PAGE_GUTTER`, 8dp), started at `topBarContentPadding()` as Home's list is.
- `DetailScreen.kt`, search-open effect: the `HEADER_COLLAPSE_MS` wait is skipped on the hub, which has no pills to fold.
- Albums, playlists, artists and folders keep `ReleaseHeader` and its Play / Shuffle pills. The Tabs layout, category pages and Downloads followed in part 4.
- `MainActivity.kt` is untouched. Its `DETAIL_TITLE_DROP` threshold only feeds the bar's collapsing title, which is commented out in `FrostedTopBar.kt`.

### 2. Default categories

- `data/settings/HubCategories.kt` (pure): `DEFAULT_HIDDEN` (the eight categories off at first), `hidden(off, on)`, `switched(off, on, tab, visible, total)`.
- `AppSettings.kt`:
  - `localHubHiddenCategories` is the effective set, `(DEFAULT_HIDDEN - on) + off`. Readers unchanged: `DetailScreen.kt`, `LocalFolderPickerDialog.kt`, `MainActivity.localFolderTabsFor` (Tabs layout).
  - `localHubSwitchedOff`: what the listener switched off. Stored under the existing `local_hub_hidden_categories`.
  - `localHubSwitchedOn` (private): which of `DEFAULT_HIDDEN` were switched on. Stored under the new `local_hub_shown_categories`.
  - `setLocalHubCategoryVisible` writes both keys; `resetLocalHubCategories` removes both.
- `HomeDashboard.kt`, `ShortcutRow`: reads `localHubSwitchedOff`, so Home's shortcuts are as before and still drop what the listener hides.
- `LocalMusicHub.kt`, `LocalHubCustomizeDialog`: the reset button shows when the list differs from `DEFAULT_HIDDEN`.
- Downloads keeps its place after the leading four (`hubRows`).

Upgrade: the stored key keeps its meaning, so what was hidden stays hidden. Every install gets the short list on update; the other eight come back from the sort button > Customize categories.
Backup: both keys are ordinary prefs in `exportPrefs()`. An older backup restores as "switched off" plus the new defaults.

### 3. Recently Added grid

- `data/RecentlyAdded.kt` (pure): `recentlyAdded(songs, limit = 60)` returns `RecentlyAdded(entries, tracks)`.
  - Albums from `LocalGroups.albumsOf("local:all", songs, emptyList())`, so a card holds its whole album.
  - Two tracks or more: `RecentEntry.Release`. One-track album or no album tag: `RecentEntry.Track`.
  - As new as its newest `localDateAddedSeconds`; none or 0 is left out.
  - Newest first, then by title. Keys `rel:<browseId>` / `trk:<videoId>`, made unique.
  - `tracks` is every track on the cards in grid order; `Track.queueIndex` is a single's place in it, so a tapped single plays on through the grid.
- `LocalMusicHub.kt`:
  - `rememberHubRecentlyAdded(active, songs)`: groups on `Dispatchers.Default`, one library snapshot at a time (`snapshotFlow.conflate`), keeping the cards on screen until the next are ready.
  - `localMusicHubItems(recent = ...)`: after the categories, a `SectionHeader` ("Recently Added", Show all opens the full category) and `gridRows` of `AlbumGridCard` / `SongGridCard`, `libraryGrid(availableWidth - PAGE_GUTTER * 2).columns` wide (2 to 5).
  - Not drawn while searching, before the library is set up, or with nothing dated.
- `DetailScreen.kt`: `val hubRecent = rememberHubRecentlyAdded(isLocalHub, rawSongs)`, passed in the `UiState.Success` call.
- `LocalFolder.kt`: `gridRows`, `SongGridCard`, `AlbumGridCard` are `internal` (were `private`).
- `sharedUi/.../ShelfCards.kt`: `SectionHeader` is public (was `internal`), so `:app` uses Home's own heading.

No new strings, no new cache.

### 4. Library's other list pages (second change)

Pages: `local:all` (hub and Tabs layout), the twelve `local:cat:<TAB>` pages, `local:downloads`. One predicate, `DetailPage.isLibraryList()` in `DetailScreen.kt`.

- `DetailScreen.kt`, `LibraryListHeader`: the name as above (`headlineMedium` in compact landscape), then, on a list of songs, one line: "51 songs · 3h 13m" and two 48dp icon-only buttons, Shuffle and Play.
  - Track-list category (Songs, Hi-Res, Recently Added, Recently Played, Most Played): count line and buttons.
  - Group category (Playlists, Artists, Albums, Album Artists, Genres, Years, Folders): the name only. Play / Shuffle there played the whole library; the Songs page still does.
  - Tabs layout and Downloads: the count line on every tab, so the header keeps its height; buttons on the track-list tabs.
  - While a search is open the buttons fade out in place (the search field has its own), so nothing under the header moves and the `HEADER_COLLAPSE_MS` wait is skipped on these pages.
- `ActionPill(iconOnly = true)`: the same colours, press shape and haptic as the labelled pills, as a circle.
- `ReleaseHeader` loses `showSleeve`, which was false only for these pages.
- `localBestCover` is null for these pages: Downloads is no longer tinted from a cover it does not show.
- `LibraryHubTitle` (`LocalMusicHub.kt`) is gone; the hub uses `LibraryListHeader` with no count and no buttons.
- Not covered, unchanged: Cached songs, WebDAV, SMB and media-server pages.

## Tests

- `HubCategoriesTest`: the four it opens on, switching on and off, the last-one guard, an older saved set, Home's shortcuts.
- `RecentlyAddedTest`: whole album on one card, singles, order, undated left out, queue positions, limit and unique keys, empty.

## Review

- Layout review (read-only): no must-fix. Its scroll-threshold note does not apply (the bar title it drives is disabled); the search-open wait was fixed.
- Gemini Neon did not review: the `agy` CLI is not installed on this machine. The workflow's self-audit was run instead; it led to grouping one snapshot at a time.

## Open

- Not compiled or run locally, at the user's request. GitHub Actions did it on b8007038: Shift Check (compile, unit tests, DEX register budget), Shift Preview APK (`Shift-Preview-v1.2.0-b38-20261218-arm64.apk`) and TV all passed.
- Not checked on the emulator or a physical device: nobody has looked at the page on a screen yet.

## Known limits

- The grid covers Library's own songs with an added date, the same source as the Recently Added list. SMB, WebDAV, Jellyfin and Plex songs are not in it.
- The heading sits under the top-bar buttons as on Home, not beside them: beside them it would be clipped on 320dp screens and in longer languages.
- The top-bar button that opens Customize categories keeps its sort icon.
