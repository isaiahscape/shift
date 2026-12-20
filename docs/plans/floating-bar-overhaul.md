# The floating bars, redrawn

Status: built and pushed. GitHub Actions passed on 138c6d3d for the first version; Search was then split into a button of its own at the user's request, which passed on eb23ac0a (Shift Check, Shift Preview APK). Not seen on a screen (see Open).
Source: a picture from the user of the bars as they should look. Built from it without a plan round, at the user's request.

## What changed

`ui/expressive/ExpressiveBars.kt`

- Mini player (`ExpressiveMiniPlayer`): a row of two pieces.
  - The card: cover, title and artist, and the progress wave beside them on the same line (it was under them). `MiniProgress` takes a modifier, is 16dp tall and has a 24dp wavelength.
  - The play button: outside the card, a slab as tall as it (`MINI_PLAY`, 66dp), in `play` / `onPlay`, with the bars' shadow. Round at rest, 20dp corners while playing, squarer under a finger.
  - The Next button is gone from the card, as in the picture. A swipe along the card still skips (`miniPlayerGestures`), and the card is still what the player grows out of (`playerDockBar`).
- Tabs (`NavigationBar`): the bar of tabs and, beside it, Search as a button of its own.
  - `NavigationPill` holds the tabs that are not `BottomTab.standsOut` (Home, Library). The selected one's pill is the bar's strongest colour, `play`, with its glyph and name in `onPlay` (it was `barPill` with `content`).
  - With Search open, none of the bar's tabs is: the pill fades where it last stood (`shown`) and the tabs close to glyphs.
  - `StandaloneTab` draws Search: a round button as tall as the bar (`NAV_HEIGHT`), 8dp from it, with the bars' shadow. `barPill` at rest, `play` with an `onPlay` glyph while Search is open.
  - The bar is measured short of the room the button needs, so a long tab name gives way first.
- `sharedUi/.../icons/ShiftIcons.kt`, `TabSearch`: the same glyph at a heavier weight (ring 54 units for 36, handle to match).

`ui/components/FloatingBottomBar.kt`: `BottomTab(standsOut = false)`.

Unchanged: the bars' height and the room lists leave for them, the side-by-side layout on wide short windows (the mini player there is the same two pieces), the colours themselves (`CoverColors`).

## Open

- Not compiled or run locally, at the user's standing request: GitHub Actions compiles, tests and builds the preview.
- Not seen on a screen and not reviewed. The proportions were read off the picture: the wave's share of the card, the disc's size and tint, the play button's corners.
- On a 320dp-wide screen the title has little room beside the wave.

## Known limits

- No Next button on the mini player: skipping is a swipe, or the player itself.
