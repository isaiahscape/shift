# Alerts: the last plain parts made expressive

Status: built and pushed. GitHub Actions passed on e1ebb14c (Shift Check, Shift Preview APK). Not seen on a screen.
Asked for after a check of the update pop-up found three parts still plain Material.

## What changed

- `ui/components/AlertParts.kt`, `AlertAction`: both kinds of button (filled and text) take `pressShape`, a 22dp pill that squares to 12dp while held, as the app's other buttons do. Every alert built from the kit gets it.
- `ui/components/AlertParts.kt`, `AlertScaffold`: the card rises on the theme's `motionScheme.defaultSpatialSpec()` and leaves on `fastEffectsSpec()`, in place of a spring and a tween set by hand. "Reduce animation" keeps its plain fade.
- `ui/components/UpdateAvailableDialog.kt`: the release notes are the app's `bodyMedium`, with `titleLarge`, `titleMedium` and `titleSmall` for their headings. The Markdown library's own headings start at 36sp.

## Open

- Not compiled or run locally, at the user's standing request.
- Not seen on a screen: how far the card overshoots on the theme's spring, and how the notes read with the new heading sizes.
