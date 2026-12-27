# LocalCap Material 3 UI Design Specification

This specification summarizes a 3-round visual layout audit and defines the UI structure, typography, and component rules for LocalCap.

## 1. Typography Hierarchy (Strict 2-Tier Rule Inside Cards)

- **Page Heading**: `28sp`, bold, `colorOnSurface`, `24dp` horizontal page padding.
- **Section Heading**: `14sp`, bold, `colorPrimary`, placed outside and above each grouped card (`20dp–24dp` top margin, `8dp` bottom margin).
- **Primary Control / Row Title (Tier 1)**: `15sp`, `colorOnSurface` — used uniformly for switch titles, slider labels, picker row titles, and action rows.
- **Secondary Helper / Value Text (Tier 2)**: `13sp`, `colorOnSurfaceVariant` — used uniformly for helper text under switches/pickers, right-aligned slider values, and status notes.
- **Prohibited**: Never render helper/description text larger than or brighter than its control label (e.g., never mix `16sp onSurface` descriptions with `14sp` switches).

## 2. Grouped Cards & Control Layouts

- **Grouped `surfaceContainer` Cards**: `20dp` corner radius, `0dp` stroke/elevation, `16dp` internal padding. Group related controls for a single feature inside one card separated by `1dp` `MaterialDivider`s (`8dp–12dp` vertical breathing room). This zero-stroke rule applies to **all** cards including Plugins (`colorSecondaryContainer` active, `colorSurfaceContainer` installed, `colorSurfaceContainerLow` not installed — never mix `1dp` card borders across pages).
- **Modal Bottom Sheets & Dialogs**: All `BottomSheetDialog` instances use `ThemeOverlay.Material3.BottomSheetDialog` with `28dp` top-left/top-right rounded corners, `colorSurfaceContainerLow` background, `clipToOutline = true`, `maxWidth = 640dp`, and a centered `32dp × 4dp` `colorOutlineVariant` drag handle (`Views.createSheetRoot` + `Views.configureBottomSheet`). Never paint an opaque rectangular `setBackgroundColor` on a bottom sheet's root view.
- **Pill Badges & Filter Chips**: Status/parameter badges use `8dp` corner radius (`StatusCard`, `liveBadgeRow`, `metricPill`, `batchChip`). Filter chips inside modal sheets use full-pill `16dp` corner radius with tonal ripple feedback.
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

## 3. Information Architecture & Single Source of Truth

- **Settings (`SettingsPage`)** keeps compact grouped overview cards and uses rounded `28dp` modal bottom sheets for heavy visual previews or multi-field forms:
  1. **General**: App language.
  2. **Live captions**: `Overlay appearance` (opens preview + sliders sheet), `Use language model in live captions`, and `Enable live translation` (toggle only, shows active global target language).
  3. **Video subtitle generation**: `Audio track selection`, `Split by pauses`, `Use language model in video subtitles`, and `Enable subtitle translation` (toggle only, shows active global target language).
  4. **Translation** (dedicated global section): `Target language` (presets plus custom text input) and `Display mode` (visual preview bottom sheet for target-only, merged bilingual, and dual pane).
  5. **Language model**: Explicitly separates **Runtime mode** (`Online API` vs `Local model`), **Model engine** (follows mode: `OpenAI-compatible API` or `Qwen3 0.6B`), and **Configuration** (API configuration sheet for Online API, or installed status row linking to Plugins for Local model), plus test chat button.
  6. **Diagnostics**: Recording toggle + export action.
  7. **About**: App title, version/edition, and action rows (`Check for updates`, `Source code`, `Feedback`).
- **Live Captions & Video Subtitles Tabs**: Keep primary task controls on the tab and show both `Language model` and `Translation` pill badges inside wrapping `BadgeFlowLayout` rows (which must honor view padding in `onMeasure` and `onLayout` so badges never clip).

## 4. Plain-Language Copy (`说人话`) & Self-Explanatory UI

- State what each control does affirmatively (e.g., `"对识别完成的句子进行异步润色。"`), avoiding defensive negations (`"不影响……"`).
- Avoid over-compressing Chinese sentences by dropping subjects, prepositions, or conjunctions (use `"已经开始的任务"` instead of `"已有任务"`, and `"由 Zipformer 实时识别字幕，并由 Whisper 在每句结束后进行校正。"` instead of fragmented clauses).
- Do not add redundant instructional hints underneath self-explanatory buttons (e.g., omit `"下载插件后，点击「导入插件 ZIP 文件」"` beneath Download and Import buttons).
- Avoid repeating option explanations inside option labels (use `"自动"` / `"Auto"` as the option label and explain `"当设置为“自动”时，……"` in the helper text).
- Never use centered-dot (`·`) separators in user-visible UI copy.
- Replace technical `LLM` jargon in user-facing copy with `"大语言模型"` (ZH) / `"Language model"` (EN).
- Keep cross-page references exact (e.g., `"设置 → 大语言模型"` must match the exact section heading in Settings).

## 5. Multi-Parameter Summary Cards & Non-Fatal Callouts

- **Multi-parameter summary cards** (such as Live caption settings and Subtitle generation settings) must render each parameter as a separate Material 3 pill badge inside a wrapping badge row (`StatusCard.setBadges` / `StatusCard.BadgeFlowLayout`), never as comma-concatenated plain text.
- **Non-fatal caveats** inside cards (such as a model's higher-latency note) must use calm neutral tonal containers (`colorSurfaceContainerHigh` + `colorOnSurfaceVariant`). Reserve `colorErrorContainer` strictly for actual errors or failed states.

## 6. Credential Input & Security

- Store API keys encrypted via Android Keystore (`SecretStore`, AES-256-GCM) with app backup disabled.
- Mask API key fields by default (`PasswordTransformationMethod`), disable autofill (`IMPORTANT_FOR_AUTOFILL_NO`), and set `IME_FLAG_NO_PERSONALIZED_LEARNING`.
- Refuse sending API keys over plaintext `http://` to non-local hosts, disable automatic HTTP redirects, and redact keys from error messages.

## 7. Dynamic Color Roles (No Hardcoded Semantic Greens)

- Never hardcode semantic colors (such as `#2E7D4F` or `#DCEFE2`) in Java views or layouts. All active, completed, progress, and surface accents must resolve dynamically from the active Material 3 theme:
  - **Active / running / completed / progress indicator**: `colorPrimary`
  - **Active icon container / selected badge**: `colorPrimaryContainer` + `colorOnPrimaryContainer` (or solid `colorPrimary` + `colorOnPrimary` for the single highest-priority active state such as `使用中` in Plugins)
  - **Available / secondary badge**: `colorPrimaryContainer` or `colorSecondaryContainer` + matching `on*Container`
  - **Progress tracks & dividers**: `colorSurfaceContainerHighest`
  - **Actual errors / failures**: `colorError` + `colorErrorContainer` (never for non-fatal caveats)
  - **Text separators**: Do not use centered dots (`·`), vertical bars (`｜`/`|`), or slashes (`/`) as inline text parameter separators. Display parallel parameters as separate pill badges or separate lines (preserve `/` strictly for real filesystem paths, fractions/ratios, commands, and URLs).

## 8. Progress, Runtime Metrics & Processing Indicators

- **`CircularProgressIndicator`**: Use for compact spaces, calm preparing/loading notices (`status_preparing`, `file_preparing`, `file_scanning`, `file_pausing`, `file_cancelling`, `file_block_model_importing`), model ZIP import progress, concurrent file export status on Home, and the mini `24dp` CPU utilization ring inside the App Resource Usage tile.
- **Calm Waiting vs Warning/Error Icons (`AppIcons.isWaitingMessage`)**: Never display a warning triangle (`ic_state_warning`) or error icon for calm loading/preparing states (e.g., `"Preparing the model…"` / `"正在准备模型…"`). Loading and preparing states always render an indeterminate `CircularProgressIndicator`.
- **Android 16 M3 Expressive Morphing Shapes (`MorphingLoadingView`)**: Use next to `"Processing"` / `"处理中"` on File Subtitles (`20dp` placed `10dp` after `summaryPrimary` during active processing, and `14dp` placed `6dp` after the active queue row's `"Processing"` badge). Always honor reduced-motion (`ANIMATOR_DURATION_SCALE`) and stop immediately when hidden or detached.
- **Home Runtime Status Segmented Card (Scheme D)**: Render `App resource usage` and `Hardware acceleration` as an M3 Expressive segmented card pair (`AppCards.segmentedTop` `20dp/6dp` + `3dp` surface gap + `AppCards.segmentedBottom` `6dp/20dp`, zero harsh divider). Inside `App resource usage`, display permanent 2-column `14dp` `colorSurfaceContainerLow` tiles (`RAM` | `CPU`) with `--` placeholders until the first sample arrives (preventing pop-in layout shifts), smooth horizontally scrolling `MiniSparklineView` strip charts with a fixed `5s` time window (`WINDOW_MS = 5000`, constant horizontal time scale, growing leftward from the right edge during the first 5 seconds and sliding smoothly left as each 1-second sample arrives), and a `24dp` `CircularProgressIndicator` ring in the CPU tile.
- **File Subtitles Required Hero Cards (`FileSubtitlePage`)**: Both `Input files` and `Save to` share symmetric Material 3 state tones (`colorSecondaryContainer` when unselected; `colorPrimaryContainer` with solid `colorPrimary` icon container and `ic_state_check` badge when selected), while regular configuration cards below uniformly use `colorSurfaceContainer`.
- **Large-batch visualization (`FileSubtitlePage`)**:
  - `<= 12` files: show rounded per-file segments.
  - `> 12` files: switch to a continuous proportional stacked bar (`colorPrimary` completed, `colorError` failed, soft primary in-progress, `colorSurfaceContainerHighest` waiting) paired with separate count chips (`已完成 N`, `失败 M`, `等待 K`), and show a sliding-window queue centered around the active file.

## 9. Centralized Card & Icon System (`AppCards` & `AppIcons`)

All cards and semantic icons across `:app` must be instantiated through [`AppCards`](../app/src/main/java/org/offlinecaptions/ui/AppCards.java) and [`AppIcons`](../app/src/main/java/org/offlinecaptions/ui/AppIcons.java) — never assemble ad-hoc `MaterialCardView` corner radii, strokes, or mismatched status icons inline.

| Card Tier | Factory | Corner Radius | Surface Role | Interaction & Motion | Appear / Disappear |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Home Primary Hero** | `AppCards.hero(..., 28, ...)` | `28dp` | `colorPrimaryContainer` / `colorPrimary` / `colorErrorContainer` / `colorSurfaceContainerHigh` | Whole-card clickable + `UiMotion.attachPressFeedback` (`0.985f` scale) | Always present; color & icon transitions via `UiMotion.animateCardColor` & `animateIconSwap` |
| **File Subtitles Hero / Active Summary** | `AppCards.hero(..., 24, ...)` | `24dp` | `colorSecondaryContainer` → `colorPrimaryContainer` (Input/Output); `colorSurfaceContainerHigh` / `colorPrimaryContainer` (Summary) | Clickable Hero cards attach `UiMotion.attachPressFeedback` | Summary unfolds/reflows via `UiMotion.beginReflow` |
| **Standard Standalone Clickable Card** | `AppCards.clickableStandard(...)` | `20dp` | `colorSurfaceContainer` | Whole-card clickable + `UiMotion.attachPressFeedback` | Reflows via `UiMotion.beginReflow` when siblings appear/disappear |
| **Grouped Multi-Row Card / Plugins Card** | `AppCards.standard(...)` | `20dp` | `colorSurfaceContainer` (`colorSecondaryContainer` active plugin, `colorSurfaceContainerLow` uninstalled plugin) | No whole-card press scale; individual rows use corner-masked `Views.applyCardRowRipple` | Expandable rows use `UiMotion.beginExpand` (`220ms`) |
| **Segmented Card Pair** | `AppCards.segmentedTop` / `segmentedBottom` | `20dp` outer / `6dp` inner (`3dp` gap) | `colorSurfaceContainer` | Clickable bottom/top segments attach `UiMotion.attachPressFeedback` | Same as standard cards |
| **Top-Level Notice / Update Banner** | `AppCards.notice(...)` | `20dp` (never `16dp`/`18dp`) | `colorPrimaryContainer` (update), `colorSecondaryContainer` (actionable notice), `colorSurfaceContainerHigh` (info/progress), `colorErrorContainer` (error) | Clickable banners attach `UiMotion.attachPressFeedback` | Enters/exits via `UiMotion.beginReflow(parent, noticeCard)` (unfold/tuck `CardRevealTransition`) |
| **Nested Metric Tile / Callout** | `Views.rounded(..., 14)` / `AppCards.callout(...)` | `14dp` tile / `12dp` concentric callout | `colorSurfaceContainerLow` (tile) / `colorSurfaceContainerHigh` (callout) | Non-interactive display | Static inside parent card |

- **Plugins Card Layout**: Single unified `20dp` card with verbatim model title + 3-tier status badge + verbatim description (+ optional `12dp` callout) in the top body, separated by a soft `1dp` hairline divider (`AppCards.divider`) from a compact footer row showing **only the version number (`vX.Y`)** on the left and the single primary action on the right (`Inference options` toggle when active, Tonal `Use model` when installed, or Outlined `Download (size)` when not installed). Never add rounded-square icon boxes, extra section headings, or invented filler badges to plugin cards.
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
- **Tab Transitions**: Switching tabs uses Material 3 Fade-Through + subtle scale (`0.985f → 1f`) + directional horizontal shift (`16dp`) with `PathInterpolator` emphasized decelerate easing (`UiMotion.EMPHASIZED_DECELERATE`, `280ms`).
- **Conditional and temporary cards** animate smoothly using `UiMotion.beginReflow` / `UiMotion.beginTransition` (`ChangeBounds` + `CardRevealTransition` / `Fade`).
- **Inline expand/collapse rows** animate via `UiMotion.beginExpand` (`220ms`) with smooth chevron rotation.
- **Running-state indicators** (`WaveformBars`, `MiniSparklineView`, `MorphingLoadingView`) animate smoothly only while active and visible, and stop immediately on detach or backgrounding to conserve battery.
- All animations check `Settings.Global.ANIMATOR_DURATION_SCALE` and gracefully disable motion when reduced motion is enabled.
- Bounded progress updates use `setProgressCompat(value, true)` for smooth interpolation.
