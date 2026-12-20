# Replay stories fill the screen

Status: built and pushed. GitHub Actions passed on 0551cdd5 (Shift Check, Shift Preview APK). Not seen on a screen (see Open).
Gap Audit: passed (5/5 checks).

## Cause

`StoryFrame` (`ui/replay/ReplayStories.kt`) held both stories to 9:16 inside a black box padded for the system bars. On a phone taller than 9:16 that left a black band above and below. Read in the code, not reproduced on a device.

## What changed

- `ReplayStories.kt`, `StoryFrame(modifier, backdrop, content)`:
  - `backdrop` fills the window, under the system bars.
  - `content` sits inside the status bar, navigation bar and horizontal safe insets. Taller than 9:16 it fills that area; wider (tablet, landscape) it is a centred 9:16 column.
  - `modifier` carries the story's gestures, so tap zones are measured against the window.
- `ReplayStories.kt`, `ReplayStories` / `Stage`: the black padded root box is gone; `Stage` hands the mesh and scrim to `backdrop` and the pager and chrome to `content`.
- `year/ReplayYearStories.kt`: the same for the year story, which also gains the horizontal safe insets.
- `MainActivity.kt`, `SystemBarIcons`: light icons while the year story is open too (`yearStoryOpen`); there is colour under the status bar now.
- Comments in `ReplayPoster.kt`, `ReplayYearShareSheet.kt` and the two story files no longer describe a fixed frame.

Unchanged: the shared pictures (`renderReplayPoster` at 1080 x 1920, `YearCardStill` at 405 x 720 dp), the cards' own layouts, the Replay page, the share sheets.

## Open

- Not compiled or run locally, at the user's standing request: GitHub Actions compiles, tests and builds the preview.
- Not seen on a screen. How each card uses the extra height (Leaderboard, Genres, Habits, the year slides) needs a look in the preview on a phone.

## Known limits

- On a tablet or in landscape the card stays a 9:16 column; only the backdrop fills the window.
- The Replay page itself keeps the app's top and bottom bars.
