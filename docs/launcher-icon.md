# TonSentence launcher icon

The colored icon layers a warm waveform and a lilac closed-caption capsule over an opaque indigo gradient. The monochrome layer keeps the waveform, using a hollow caption capsule and two solid internal caption marks so that the launcher can tint the entire glyph with one color. Neither layer bakes in an OEM mask, a border around the outer icon, or a background shadow.

## Android resources

- Both the normal and round manifest names resolve to adaptive-icon XML. Android 10–12L use the API 26 resource pair with separate foreground/background vectors; Android 13+ uses the API 33 pair, which additionally points to the monochrome vector.
- A launcher chooses its own mask from the same sources for both entries. The monochrome appearance also depends on launcher support and the user's themed-icons setting.
- On supported launchers check circle, squircle, rounded-square and teardrop. Preview ordinary and themed icons around 48 dp. On Android 12, check the full-color icon. On Android 13 or later, enable themed icons and test both light and dark wallpaper-derived themes. A launcher can cache the icon; use a fresh install or refresh the launcher before judging artwork updates.

## Safe-zone geometry

The [Android adaptive icon guide](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive) specifies 108 by 108 dp layers and 66 by 66 dp safe artwork. The center in our vector viewports is (54, 54); the opaque background reaches all four canvas edges. The content fits even inside the centered 66 dp **circle**, not merely within the 66 dp square:

- The waveform uses round 6 dp strokes. Its most distant centerline endpoint is (54, 28), 26 dp from the viewport center; after adding the stroke radius the conservative limit is 29 dp.
- The caption capsule is the region within 10 dp of the segment from (40, 71) to (68, 71), so its farthest point is no more than sqrt(14² + 17²) + 10 ≈ 32.0 dp from center. The monochrome outline has the same outer extent (radius 8 + half-stroke 2); both internal caption dashes are contained by the capsule.

Keep these bounds when replacing artwork. Treat this calculation as a clipping check, not a substitute for testing how an OEM launcher renders or caches its icon.
