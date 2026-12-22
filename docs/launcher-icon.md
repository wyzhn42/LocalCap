# LocalCap launcher icon

The colored icon layers a rounded lilac subtitle card with a bottom-left speech tail, a mint live-status dot, and two dark caption bars over an opaque deep indigo gradient. The monochrome layer uses a hollow subtitle card outline with the same solid dot and caption marks so that the launcher can tint the entire glyph with one color. Neither layer bakes in an OEM mask, a border around the outer icon, or a background shadow.

## Android resources

- Both the normal and round manifest names (`ic_localcap` and `ic_localcap_round`) resolve to adaptive-icon XML. Android 10–12L use the API 26 resource pair with separate foreground/background vectors; Android 13+ uses the API 33 pair, which additionally points to the monochrome vector.
- A launcher chooses its own mask from the same sources for both entries. The monochrome appearance also depends on launcher support and the user's themed-icons setting.
- On supported launchers check circle, squircle, rounded-square and teardrop. Preview ordinary and themed icons around 48 dp. On Android 12, check the full-color icon. On Android 13 or later, enable themed icons and test both light and dark wallpaper-derived themes. A launcher can cache the icon; use a fresh install or refresh the launcher before judging artwork updates.

## Safe-zone geometry

The [Android adaptive icon guide](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive) specifies 108 by 108 dp layers and 66 by 66 dp safe artwork. The center in our vector viewports is (54, 54); the opaque background reaches all four canvas edges. The content fits inside the centered 66 dp **circle** (radius 33 dp):

- The subtitle card spans x ∈ [30, 78], y ∈ [36, 68] with corner radius 9 dp. Its farthest rounded corner arc is at most sqrt(15² + 9²) + 9 ≈ 26.5 dp from center.
- The speech tail reaches (39, 75), which is sqrt(15² + 21²) ≈ 25.8 dp from center.
- All inner dot and caption bar strokes lie strictly inside the card body.

Keep these bounds when replacing artwork. Treat this calculation as a clipping check, not a substitute for testing how an OEM launcher renders or caches its icon.
