# LocalCap Design Specification

> **Single Source of Truth**: Any change to LocalCap UI — including layouts, cards, typography, colors, icons, motion, dialogs, sheets, overlays, launcher icon, or user-visible copy — **must** read and follow this document before editing code. Do not silently remove existing animations, swap icon containers, or diverge badge/card styling across tabs without explicit user approval.

This specification consolidates all UI design rules previously spread across `docs/ui-design-spec.md`, `docs/ui-copy-and-states.md`, `docs/launcher-icon.md`, and `AGENTS.md`. Copy and visual review draw inspiration from [Humanizer Chinese](https://github.com/jiji262/humanizer-chinese) and [Impeccable](https://impeccable.style/) (review references only, not app dependencies).

---

## 1. Typography Hierarchy (Strict 2-Tier Rule Inside Cards)

- **Page Heading**: `28sp`, bold, `colorOnSurface`, `24dp` horizontal page padding.
- **Section Heading**: `14sp`, bold, `colorPrimary`, placed outside and above each grouped card (`20dp–24dp` top margin, `8dp` bottom margin).
- **Primary Control / Row Title (Tier 1)**: `15sp`, `colorOnSurface` — used uniformly for switch titles, slider labels, picker row titles, and action rows.
- **Secondary Helper / Value Text (Tier 2)**: `13sp`, `colorOnSurfaceVariant` — used uniformly for helper text under switches/pickers, right-aligned slider values, and status notes.
- **Prohibited**: Never render helper/description text larger than or brighter than its control label (e.g., never mix `16sp onSurface` descriptions with `14sp` switches).

## 2. Grouped Cards, Grid & Control Layouts

- **4dp / 8dp Spacing Grid**: Align indents, gaps, and control heights cleanly on the `4dp` / `8dp` grid (e.g., folder tree step `24dp`, standard horizontal inset `16dp`).
- **Grouped `surfaceContainer` Cards**: `20dp` corner radius, `0dp` stroke/elevation, `16dp` internal padding. Group related controls for a single feature inside one card separated by `1dp` `MaterialDivider`s (`8dp–12dp` vertical breathing room). This zero-stroke rule applies to **all** cards including Plugins (`colorSecondaryContainer` active, `colorSurfaceContainer` installed, `colorSurfaceContainerLow` not installed — never mix `1dp` card borders across pages).
- **Modal Bottom Sheets & Dialogs**: All `BottomSheetDialog` instances use `ThemeOverlay.Material3.BottomSheetDialog` with `28dp` top-left/top-right rounded corners, `colorSurfaceContainerLow` background, `clipToOutline = true`, `maxWidth = 640dp`, and a centered `32dp × 4dp` `colorOutlineVariant` drag handle (`Views.createSheetRoot` + `Views.configureBottomSheet`). Never paint an opaque rectangular `setBackgroundColor` on a bottom sheet's root view.
- **Pill Badges, Folder Headers & Filter Chips**: Status/parameter badges use `8dp` corner radius (`StatusCard`, `liveBadgeRow`, `metricPill`, `batchChip`). Task-tree folder headers use `12dp` all-four-corner rounded containers (`AppCards.RADIUS_CALLOUT`, `colorSurfaceContainerHigh`) with matching `12dp` `RippleDrawable` masks and `4dp` vertical breathing gaps (inset `8dp` horizontally inside `20dp` outer cards for concentric `20 - 8 = 12dp` corners; flush with list padding inside modal sheets). Filter chips use full-pill `16dp` corner radius with tonal ripple feedback and smooth in-place color transitions (`AppExpandable.animateChipColors`).
- **Slider Rows**:
  - Row 1: `label (15sp onSurface, weight=1)` on the left, `formatted value (13sp onSurfaceVariant)` on the right.
  - Row 2: Full-width Material 3 `Slider` below Row 1 (never squeeze label + slider + value onto a single horizontal line).
- **Switch Rows**:
  - Left column (`weight=1`): `title (15sp onSurface)` + optional `helper (13sp onSurfaceVariant)` directly underneath.
  - Right: `MaterialSwitch` vertically centered, `minHeight = 48dp`.
  - Entire row is clickable (`toggle()`) with native bounded Material 3 ripple (`Views.applyRipple`).
- **Picker / Navigation Rows**:
  - Left (`weight=1`): `title (15sp onSurface)` + optional `helper (13sp onSurfaceVariant)`.
  - Right: `current value (14sp onSurfaceVariant)` + chevron icon.
  - Entire row uses native bounded Material 3 ripple (`Views.applyRipple`).
- **Minimum Touch Target**: Real interactive controls preserve at least `48dp` touch height/area. Navigable status uses Material 3 cards with label and value on separate lines.
- **Disabled / Unavailable Options (Default Rule)**: Keep unavailable options visible and grayed out instead of hiding them (`alpha = 0.55f`, disabled interaction, ripple cleared). On picker rows, hide the trailing value and chevron while displaying the prerequisite explanation in the Tier-2 (`13sp colorOnSurfaceVariant`) subtitle underneath the title (including unavailable language model states displaying `"需要一个可用的大语言模型"` / `"Requires an available language model"` and parent-toggle-off states for dependent choices). Preserve stored preferences while disabled so re-enabling the prerequisite restores the user's previous selection.
- **`CardView` Ripple Safety**: Never apply `Views.applyCardRowRipple` or `Views.applyCornerRipple` (which create a `RippleDrawable` with `content = null`) directly on a `CardView` or `MaterialCardView`. Those views enable `clipToOutline = true`, and a content-less `RippleDrawable` returns an empty outline that clips all child views to invisible. Grouped rows embedded inside a `MaterialCardView` (such as `StatusCard`) must extend `LinearLayout` or `FrameLayout`.

## 3. Information Architecture & Single Source of Truth

- **Settings (`SettingsPage`)** keeps compact grouped overview cards and uses rounded `28dp` modal bottom sheets for heavy visual previews or multi-field forms:
  1. **General**: App language.
  2. **Live captions**: `Overlay appearance` (opens preview + sliders sheet), `Use language model in live captions`, `Enable live translation`, independent live `Target language` (presets plus custom text input), and live `Display mode` (visual preview bottom sheet for target-only, merged bilingual, and dual pane). Dependent rows remain visible and grayed out when no language model is available or live translation is off.
  3. **Video subtitle generation**: `Audio track selection`, `Split by pauses`, `Opening info cue`, `Use language model in video subtitles`, `Enable subtitle translation`, independent file `Target language` (presets plus custom text input), and `Export language`. Dependent rows remain visible and grayed out when no language model is available or subtitle translation is off.
  4. **Language model**: Saved multi-model list with single-choice radio selection, type pill badges (`Local` / `Online`), overflow menu actions (edit, delete, or install plugin), missing-plugin jump callout when an uninstalled local model is active, `Add model` button opening a rounded `28dp` sheet (`Local model` → `Qwen3 0.6B`; `Online model` → `AiCorrectionSheet` requiring verified connectivity before save), and test chat button.
  5. **Diagnostics**: Recording toggle + export action.
  6. **About**: App title, version/edition, and action rows (`Check for updates`, `Source code`, `Feedback`).
- **Live Captions & File Subtitles Tabs**: Keep primary task controls on the tab and show both `Language model` and `Translation` pill badges inside wrapping `BadgeFlowLayout` rows (which must honor view padding in `onMeasure` and `onLayout` so badges never clip).

## 4. Plain-Language Copy (`说人话`), De-Slop & Bilingual States

### Copy Purpose & Structure
- Every string serves navigation, action, status, or error recovery. Delete duplicate intros, slogans, and permanent how-it-works explanations. Provide actionable entry points whenever a model or permission is missing.
- Buttons state the actual concrete action (e.g., `导入插件 ZIP 文件`, `下载插件`). Status text describes what happened. Helper text only adds facts not already clear from the label or button.
- State what each control does affirmatively (e.g., `"对识别完成的句子进行异步润色。"`), avoiding defensive negations (`"不影响……"`).
- Do not drop subjects, prepositions, or conjunctions in Chinese sentences just to save characters (use `"已经开始的任务"` instead of `"已有任务"`, and `"由 Zipformer 实时识别字幕，并由 Whisper 在每句结束后进行校正。"` instead of fragmented clauses).
- Preserve conditions when shortening copy: screen-lock vs app-exit are distinct; only persistent sources support resuming after exit. Never display a guessed ETA when duration is unknown.
- Model descriptions specify subject, action, and object (e.g., which model drafts and which refines text). Do not promise unmeasured quality or performance.
- Do not add redundant instructional hints underneath self-explanatory buttons (e.g., omit `"下载插件后，点击「导入插件 ZIP 文件」"` beneath Download and Import buttons).
- Do not repeat option explanations inside option labels (use `"自动"` / `"Auto"` as the label and explain `"当设置为“自动”时，……"` in helper text).
- Replace technical `LLM` jargon in user-facing copy with `"大语言模型"` (ZH) / `"Language model"` (EN).
- Keep cross-page references exact (e.g., `"设置 → 大语言模型"` must match the exact section heading in Settings).
- Write Chinese (`values-zh/`) and English (`values/`) naturally in their own idioms and keep both resources strictly in sync. Audit dynamic fields, error messages, empty states, notifications, and disabled states — not just page titles.
- **Forbidden Inline Separators**: Never use centered dots (`·`), vertical bars (`|` or `｜`), bullets (`•`), or slashes (`/`) as inline parameter separators in user-visible UI copy. Display parallel parameters as separate pill badges or separate lines (preserve `/` strictly for real filesystem paths, fractions/ratios, commands, and URLs).

### Visual Hierarchy & Accessibility
- Emphasize only one primary action per region. Keep release entry visible above import on Plugins; show `"使用中"` for the selected plugin instead of a disabled duplicate button.
- Pair status icons with status text consistently across Live Captions, File Subtitles, and Plugins — color is strictly supplementary.
- Mark decorative icons `IMPORTANT_FOR_ACCESSIBILITY_NO` so TalkBack does not announce them redundantly.

## 5. Multi-Parameter Summary Cards, Cross-Tab Badge Consistency & Callouts

- **Multi-parameter summary cards** (Live caption settings and File subtitle settings) must render each parameter as a separate Material 3 pill badge inside a wrapping badge row (`StatusCard.setBadges` / `StatusCard.BadgeFlowLayout`), never as comma-concatenated plain text.
- **Cross-Tab Settings Badge Consistency (Mandatory)**: Live Captions (`MainScreen.renderLiveBadges`) and File Subtitles (`StatusCard.setBadges`) **must** follow the exact same color and weight rule:
  - Active/enabled feature badges (`active = true`): `colorPrimaryContainer` background, `colorOnPrimaryContainer` foreground, `Typeface.BOLD`, `8dp` corner radius.
  - Passive non-default parameter badges (`active = false`, e.g., custom audio track): `colorSurfaceContainerHighest` background, `colorOnSurfaceVariant` foreground, `Typeface.BOLD`, `8dp` corner radius.
  - Never restyle badges on only one tab. Any change to badge palette or weight must apply simultaneously to both tabs and be approved by the user.
- **Non-fatal caveats** inside cards (such as a model's higher-latency note) must use calm neutral tonal containers (`colorSurfaceContainerHigh` + `colorOnSurfaceVariant`). Reserve `colorErrorContainer` strictly for actual errors or failed states.

## 6. Credential Input & Security

- Store per-profile API keys and custom headers encrypted via Android Keystore (`SecretStore`, AES-256-GCM) with app backup disabled; remove encrypted entries immediately when a saved model is deleted.
- Mask API key fields by default (`PasswordTransformationMethod`), disable autofill (`IMPORTANT_FOR_AUTOFILL_NO`), and set `IME_FLAG_NO_PERSONALIZED_LEARNING`.
- Refuse sending API keys over plaintext `http://` to non-local hosts, disable automatic HTTP redirects, and redact keys from error messages.

## 7. Dynamic Color Roles (No Hardcoded Semantic Greens)

- Never hardcode semantic colors (such as `#2E7D4F` or `#DCEFE2`) in Java views or layouts. All active, completed, progress, and surface accents must resolve dynamically from the active Material 3 theme:
  - **Active / running / completed / progress indicator**: `colorPrimary`
  - **Active icon container / selected badge**: `colorPrimaryContainer` + `colorOnPrimaryContainer` (or solid `colorPrimary` + `colorOnPrimary` for the single highest-priority active state such as `使用中` in Plugins)
  - **Available / secondary badge**: `colorPrimaryContainer` or `colorSecondaryContainer` + matching `on*Container`
  - **Progress tracks & dividers**: `colorSurfaceContainerHighest`
  - **Actual errors / failures**: `colorError` + `colorErrorContainer` (never for non-fatal caveats)

## 8. Progress, Runtime Metrics & Processing Indicators

- **`CircularProgressIndicator`**: Use for compact spaces, calm preparing/loading notices (`status_preparing`, `file_preparing`, `file_scanning`, `file_pausing`, `file_cancelling`, `file_block_model_importing`), model ZIP import progress, concurrent file export status on Home, the mini `24dp` CPU utilization ring inside the App Resource Usage tile, and the **left-side `16dp` spinning ring on active (`Step.PROCESSING`) queue rows** in `FileSubtitlePage`.
- **Processing Indicator Preservation & Alignment**: Active queue rows in `FileSubtitlePage.buildResultRow` keep **both**:
  1. Left column: `CircularProgressIndicator` (`16dp`, `indicatorInset = 0`, `trackThickness = 2dp`) centered inside the same fixed `20dp × 20dp` `indicatorSlot` used for static `8dp`/`9dp` status dots on non-processing rows — preserving spinning motion and strict left-column alignment simultaneously.
  2. Status indicator: `MorphingLoadingView` (`14dp`) placed `6dp` **after** `"Processing"` / `"处理中"`, alongside the top summary card's `20dp` `summaryMorph`.
  - Never silently remove or downgrade an existing processing animation without explicit user approval.
- **Calm Waiting vs Warning/Error Icons (`AppIcons.isWaitingMessage`)**: Never display a warning triangle (`ic_state_warning`) or error icon for calm loading/preparing states (e.g., `"Preparing the model…"` / `"正在准备模型…"`). Loading and preparing states always render an indeterminate `CircularProgressIndicator`.
- **Android 16 M3 Expressive Morphing Shapes (`MorphingLoadingView`)**: Use next to `"Processing"` / `"处理中"` on File Subtitles (`20dp` placed `10dp` after `summaryPrimary` during active processing, and `14dp` placed `6dp` after the active queue row's `"Processing"` text). Always honor reduced-motion (`ANIMATOR_DURATION_SCALE`) and stop immediately when hidden or detached.
- **Home Runtime Status Segmented Card (Scheme D)**: Render `App resource usage` and `Hardware acceleration` as an M3 Expressive segmented card pair (`AppCards.segmentedTop` `20dp/6dp` + `3dp` surface gap + `AppCards.segmentedBottom` `6dp/20dp`, zero harsh divider). Inside `App resource usage`, display permanent 2-column `14dp` `colorSurfaceContainerLow` tiles (`RAM` and `CPU`) with `--` placeholders until the first sample arrives (preventing pop-in layout shifts), smooth horizontally scrolling `MiniSparklineView` strip charts with a fixed `5s` time window (`WINDOW_MS = 5000`, constant horizontal time scale, growing leftward from the right edge during the first 5 seconds and sliding smoothly left as each 1-second sample arrives), and a `24dp` `CircularProgressIndicator` ring in the CPU tile.
- **File Subtitles Required Hero Cards (`FileSubtitlePage`)**: Communicate selection state clearly through surface color and shape — **never** via corner checkmark icons:
  - **Unselected**: `colorSurfaceContainerHigh` card surface with a `48dp` neutral Circle (`ExpressiveShapeDrawable`, `morph = 0f`, `colorSurfaceContainerHighest` fill, `colorOnSurfaceVariant` icon).
  - **Selected**: `colorPrimaryContainer` card surface with a `48dp` solid `colorPrimary` 8-sided soft Cookie (`ExpressiveShapeDrawable`, `morph = 1f`, `colorOnPrimary` icon), transitioned smoothly via `UiMotion.animateCardColor` and `UiMotion.animateExpressiveBadge`.
  - **Icons**: Official Material Symbols `AppIcons.INPUT` (`ic_action_input`) and `AppIcons.OUTPUT` (`ic_action_output`).
  - Regular configuration cards below uniformly use `colorSurfaceContainer`.
- **Large-batch visualization (`FileSubtitlePage`)**:
  - `<= 12` files: show rounded per-file segments.
  - `> 12` files: switch to a continuous proportional stacked bar (`colorPrimary` completed, `colorError` failed, soft primary in-progress, `colorSurfaceContainerHighest` waiting) and show a sliding-window queue centered around the active file.
- **Batch File Task Tree & Queue Conventions (`FileSubtitlePage` & `TaskFolderTree`)**:
  - Unified `configCard` groups `Current model` and `File subtitles settings` (`StatusCard` extending `LinearLayout`, never `MaterialCardView`) inside one `20dp` card separated by `divider(16)` (updating `options.updateGroupCorners` dynamically when `modelRow` hides). Both rows align their `22dp` leading icon at `16dp` start and text/badges at `52dp`. `Current model` stays visible whenever no files are selected yet or the planned inputs contain media transcription tasks (`files.isEmpty() || plannedTasks.isEmpty() || totalTrTasks > 0`) — clearing task checkboxes never hides it.
  - Subfolder task tree uses `24dp` per-depth indent (aligned to the `4dp` grid), `2dp` vertical guide lines drawn outside nested pills, `12dp` all-four-corner rounded folder headers (`colorSurfaceContainerHigh` with matching `12dp` `RippleDrawable` mask and `4dp` vertical breathing gap), tri-state whole-folder checkboxes (`checked` / `indeterminate` / `unchecked`), plain folder icon with no background box, and task rows without duplicate colored leading icon boxes.
  - Tree nodes remain mounted across expand/collapse, checkbox toggles, and filtering (never `removeAllViews()` on interaction). Checkboxes update in place with a re-entrancy guard only when state differs so native Android `MaterialCheckBox` animations and row ripples run without interruption (never add artificial custom checkbox scale pulses).
  - Task type badges (`识别` / `整理` / `翻译` / `双语`) use compact neutral tonal pills (`colorSurfaceContainerHighest`, `colorOnSurfaceVariant`, `12sp`, `minWidth = 44dp`, `6dp` radius) so high-saturation accent colors stay reserved for primary actions, processing, and failures.
  - Queue rows display subfolder relative paths underneath the file name when non-root, align separators at `48dp` inset, bold `处理中` and `失败`, and append a trailing `colorError` chevron on clickable failed rows.
  - Processing summary text separates concurrent active tasks (`正在识别` / `正在整理` / `正在翻译`) onto separate lines (`maxLines = 2`).

## 9. Centralized Card, Icon & Expandable System (`AppCards`, `AppIcons` & `AppExpandable`)

All cards, semantic icons, expandable sections, and filter-chip color transitions across `:app` must be instantiated or dispatched through [`AppCards`](app/src/main/java/org/offlinecaptions/ui/AppCards.java), [`AppIcons`](app/src/main/java/org/offlinecaptions/ui/AppIcons.java), and [`AppExpandable`](app/src/main/java/org/offlinecaptions/ui/AppExpandable.java) — never assemble ad-hoc `MaterialCardView` corner radii, strokes, expand/collapse animators, or mismatched status icons inline.

| Card Tier | Factory | Corner Radius | Surface Role | Interaction & Motion | Appear / Disappear |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Home Primary Hero** | `AppCards.hero(..., 28, ...)` | `28dp` | `colorPrimaryContainer` / `colorPrimary` / `colorErrorContainer` / `colorSurfaceContainerHigh` | Whole-card clickable + `UiMotion.attachPressFeedback` (`0.985f` scale) | Always present; color & icon transitions via `UiMotion.animateCardColor` & `animateIconSwap` |
| **File Subtitles Hero / Active Summary** | `AppCards.hero(..., 24, ...)` | `24dp` | `colorSurfaceContainerHigh` → `colorPrimaryContainer` (Input/Output); `colorSurfaceContainerHigh` / `colorPrimaryContainer` (Summary) | Clickable Hero cards attach `UiMotion.attachPressFeedback` | Summary unfolds/reflows via `UiMotion.beginReflow` / `beginBoundsReflow` |
| **Standard Standalone Clickable Card** | `AppCards.clickableStandard(...)` | `20dp` | `colorSurfaceContainer` | Whole-card clickable + `UiMotion.attachPressFeedback` | Reflows via `UiMotion.beginReflow` when siblings appear/disappear |
| **Grouped Multi-Row Card / Plugins Card** | `AppCards.standard(...)` | `20dp` | `colorSurfaceContainer` (`colorSecondaryContainer` active plugin, `colorSurfaceContainerLow` uninstalled plugin) | No whole-card press scale; individual plain `LinearLayout`/`FrameLayout` rows use corner-masked `Views.applyCardRowRipple` (never `MaterialCardView` rows) | Expandable rows use `AppExpandable.setExpanded` (`230–300ms` expand / `185–230ms` collapse) |
| **Segmented Card Pair** | `AppCards.segmentedTop` / `segmentedBottom` | `20dp` outer / `6dp` inner (`3dp` gap) | `colorSurfaceContainer` | Clickable bottom/top segments attach `UiMotion.attachPressFeedback` | Same as standard cards |
| **Top-Level Notice / Update Banner** | `AppCards.notice(...)` | `20dp` (never `16dp`/`18dp`) | `colorPrimaryContainer` (update), `colorSecondaryContainer` (actionable notice), `colorSurfaceContainerHigh` (info/progress), `colorErrorContainer` (error) | Clickable banners attach `UiMotion.attachPressFeedback` | Enters/exits via `UiMotion.beginReflow(parent, noticeCard)` (unfold/tuck `CardRevealTransition`) |
| **Nested Metric Tile / Callout** | `Views.rounded(..., 14)` / `AppCards.callout(...)` | `14dp` tile / `12dp` concentric callout | `colorSurfaceContainerLow` (tile) / `colorSurfaceContainerHigh` (callout) | Non-interactive display | Static inside parent card |

- **Plugins Card Layout**: Single unified `20dp` card with verbatim model title + 3-tier status badge + verbatim description (+ optional `12dp` callout) in the top body, separated by a soft `1dp` hairline divider (`AppCards.divider`) from a compact footer row. For **uninstalled** plugins, omit any per-card footer download button and integrate the download click action (outlined `1dp` `colorOutline` pill with `colorPrimary` download icon, label, and `RippleDrawable`, accessible description including package size) directly into the `"未安装"` / `"Not installed"` header pill, showing version number (`vX.Y`) on the footer left and package size on the footer right. Installed/active cards keep version on the footer left and either the `Inference options` toggle (when active) or Tonal `Use model` button (when installed and inactive) on the right. Keep the top-of-page Import and Release download buttons above the list. Never add rounded-square icon boxes, extra section headings, or invented filler badges to plugin cards.
- **Experimental Feature Tags**: Never wrap `"Experimental"` / `"实验性"` in parentheses inside control labels. Render it as a subtle tonal M3 pill badge (`colorSecondaryContainer` + `colorOnSecondaryContainer`, `11sp` bold, `8dp` radius) next to the switch title.
- **Quick Settings Tile Confirmation**: Unify all user-facing terminology to `"磁贴"` / `"tile"`. Before invoking Android 13+'s uncustomizable `requestAddTileService` system dialog, present `QuickSettingsTileSheet` (M3 bottom sheet with a pixel-accurate native AOSP dark Quick Settings preview featuring Android 16 M3 Expressive active tile morphing and `Cancel` / `Add tile` buttons).

## 10. Motion, Collapsing Toolbar Title & Cross-Page Jump Highlighting

- **Touch / Ripple Feedback**: Every interactive row, accordion header, link, switch row, filter chip, and clickable card must provide immediate Material 3 ink ripple feedback (`Views.applyRipple` / `Views.applyCardRowRipple` / `Views.applyRoundedRipple`). Every standalone clickable card across Live Captions, File Subtitles, and modal option sheets uniformly attaches subtle press scale (`0.985f`) via `AppCards.makeInteractive` / `UiMotion.attachPressFeedback`.
- **Scroll-Linked Collapsing Toolbar Title (`UiMotion.ToolbarTitleSwitcher`)**:
  - When a scrollable tab scrolls downward past its `28sp` page heading (`scrollY > heading.getBottom() - 6dp`), the top `MaterialToolbar` smoothly replaces the app title (`LocalCap`) with the active page title (`Live captions` / `File subtitles` / `Models and plugins` / `Settings`) using a simultaneous cross-fade + `10dp` upward slide (`140ms` exit / `220ms` enter, M3 emphasized curves).
  - Scrolling back above the threshold reverses the transition downward back to `LocalCap`.
  - Switching tabs immediately syncs the toolbar title to the destination tab's current scroll position without animation flicker.
- **Universal Cross-Page Jump Scroll & 3-Second Highlight (`UiMotion.scrollAndHighlight`)**:
  - Every cross-page navigation jump (e.g., Settings missing local LLM → Plugins `Qwen3 0.6B` card; Home/File `Current model` → Plugins active model card; Home/File settings entry → Settings section card; Home active export hero → File Subtitles summary card) must smoothly scroll the destination `InterceptingScrollView` to bring the target card/section into view and highlight the target card with a Material 3 tonal overlay (`colorPrimary` soft tint + `2dp` rim with gentle breathing pulse).
  - The highlight automatically fades out after **3 seconds (`3000ms`)**, OR cancels and fades out immediately (`220ms`) upon the first user touch (`ACTION_DOWN`) anywhere on the destination page.
- **Dynamic Text Height & Card Reflow (`UiMotion.beginBoundsReflow`)**: Whenever dynamic active-status text (e.g., `summarySubtitle` switching between 1 and 2 lines during active recognition/translation) changes predicted height (measured via `StaticLayout`), trigger pure `ChangeBounds` reflow (`220ms`, `EMPHASIZED_DECELERATE`, no `Fade` flash) across the page container, `summaryBody`, and `summarySubtitle` so card height and sibling positions glide smoothly.
- **Tab Transitions**: Switching tabs uses Material 3 Fade-Through + subtle scale (`0.985f → 1f`) + directional horizontal shift (`16dp`) with `PathInterpolator` emphasized decelerate easing (`UiMotion.EMPHASIZED_DECELERATE`, `280ms`).
- **Conditional and temporary cards** animate smoothly using `UiMotion.beginReflow` / `UiMotion.beginTransition` (`ChangeBounds` + `CardRevealTransition` / `Fade`).
- **Unified Expand/Collapse & Filter Motion (`AppExpandable`)**:
  - **Pure Y-axis height animation**: Never scale expandable lists or add Z-axis elevation lift. Animate height directly with `UiMotion.EMPHASIZED_DECELERATE` (`230–300ms` expand) and `UiMotion.EMPHASIZED_ACCELERATE` (`185–230ms` collapse), scaled by travel distance and interruptible mid-flight from current height/alpha.
  - **Decoupled M3 Clean Fades**: On expand, content opacity ramps from `0 → 1` over raw progress `[0.15, 0.75]` while inner children settle vertically (`-4dp/-6dp → 0dp`) inside the clipped container (never translate the clipping container itself). On collapse, content opacity drops cleanly from `1 → 0` over raw progress `[0.00, 0.35]` so text vanishes before container edges close.
  - **Synchronized Chevron Rotation**: Rotate chevrons (`0° ↔ 90°` for folder trees, `90° ↔ 270°` for FAQs and accordions) from the exact same `ValueAnimator` progress driving container height so icons and content stay locked in phase.
  - **Single-Line ↔ Multi-Line Text Expansion**: Use `AppExpandable.animateTextExpand` for inline path rows (`ChangeBounds` reflow + synchronized `220ms` chevron rotation).
  - **Persistent Trees & Native Checkboxes**: Keep hierarchical list rows and `MaterialCheckBox` instances mounted across expand/collapse, toggle, and filter interactions so native Android check/uncheck/indeterminate animations run naturally with zero custom scale hacks.
  - **Filter Chip Color Transitions & Viewport Scoping**: Use `AppExpandable.animateChipColors` (`180ms`, `EMPHASIZED_DECELERATE`) to mutate the inner `GradientDrawable` of the existing `RippleDrawable` in place so active ink ripples are never killed. When filtering changes more than `24` rows at once, animate visible/nearby rows within the viewport and snap off-screen rows cleanly.
  - **FAQ Scroll Tracking**: Track expanding FAQ cards on every frame via `AppExpandable.keepVisibleInScrollView` instead of delayed post-animation jumps.
- **Running-state indicators** (`WaveformBars`, `MiniSparklineView`, `MorphingLoadingView`) animate smoothly only while active and visible, and stop immediately on detach or backgrounding to conserve battery.
- All animations check `Settings.Global.ANIMATOR_DURATION_SCALE` and gracefully disable motion when reduced motion is enabled.
- Bounded progress updates use `setProgressCompat(value, true)` for smooth interpolation.

## 11. Launcher Icon (Adaptive Icon Specification)

The colored icon layers a rounded lilac subtitle card with a bottom-left speech tail, a mint live-status dot, and two dark caption bars over an opaque deep indigo gradient. The monochrome layer uses a hollow subtitle card outline with the same solid dot and caption marks so that the launcher can tint the entire glyph with one color. Neither layer bakes in an OEM mask, a border around the outer icon, or a background shadow.

### Android Resources
- Both the normal and round manifest names (`ic_localcap` and `ic_localcap_round`) resolve to adaptive-icon XML. Android 10–12L use the API 26 resource pair with separate foreground/background vectors; Android 13+ uses the API 33 pair, which additionally points to the monochrome vector.
- A launcher chooses its own mask from the same sources for both entries. The monochrome appearance also depends on launcher support and the user's themed-icons setting.
- On supported launchers check circle, squircle, rounded-square, and teardrop. Preview ordinary and themed icons around `48dp`. On Android 12, check the full-color icon. On Android 13 or later, enable themed icons and test both light and dark wallpaper-derived themes. Refresh or fresh-install when judging artwork updates due to launcher caching.

### Safe-Zone Geometry
Following the [Android adaptive icon guide](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive), layers are `108 × 108dp` with `66 × 66dp` safe artwork centered at `(54, 54)` (radius `33dp`), and an opaque background reaching all four edges:
- The subtitle card spans `x ∈ [30, 78]`, `y ∈ [36, 68]` with corner radius `9dp`. Its farthest rounded corner arc is at most `sqrt(15² + 9²) + 9 ≈ 26.5dp` from center.
- The speech tail reaches `(39, 75)`, which is `sqrt(15² + 21²) ≈ 25.8dp` from center.
- All inner dot and caption bar strokes lie strictly inside the card body.

Keep these bounds when replacing artwork, and verify visually on OEM launchers rather than relying solely on geometry math.

## 12. UI Verification Paths

Walk through both Chinese and English flows whenever changing UI:
- **Live captions**: stopped, running, and permission denied.
- **File subtitles**: task tree (root + nested subfolders, tri-state folder toggle), active queue (processing spinner + morphing indicator + subfolder relative path), saved, failed (error chevron + detail dialog), and resumable.
- **Plugins**: not installed, installed, built-in, and active (`使用中`); verify release entry remains above import even when all plugins are available.
- **About & settings**: version, privacy, project links, cross-tab badge consistency, and bilingual string parity.
- **Launcher icon & accessibility**: themed icons and mask shapes; larger font scales and TalkBack focus/announcement order.
- **Tablet orientation**: landscape, portrait, rotation recovery, and no-model entry points.
