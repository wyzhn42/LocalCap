# TS Captions Material 3 UI Design Specification

This specification summarizes a 3-round visual layout audit and defines the UI structure, typography, and component rules for TS Captions.

## 1. Typography Hierarchy (Strict 2-Tier Rule Inside Cards)

- **Page Heading**: `28sp`, bold, `colorOnSurface`, `24dp` horizontal page padding.
- **Section Heading**: `14sp`, bold, `colorPrimary`, placed outside and above each grouped card (`20dp–24dp` top margin, `8dp` bottom margin).
- **Primary Control / Row Title (Tier 1)**: `15sp`, `colorOnSurface` — used uniformly for switch titles, slider labels, picker row titles, and action rows.
- **Secondary Helper / Value Text (Tier 2)**: `13sp`, `colorOnSurfaceVariant` — used uniformly for helper text under switches/pickers, right-aligned slider values, and status notes.
- **Prohibited**: Never render helper/description text larger than or brighter than its control label (e.g., never mix `16sp onSurface` descriptions with `14sp` switches).

## 2. Grouped Cards & Control Layouts

- **Grouped `surfaceContainer` Cards**: `20dp` corner radius, `0dp` stroke/elevation, `16dp` internal padding. Group related controls for a single feature inside one card separated by `1dp` `MaterialDivider`s (`12dp` vertical breathing room).
- **Slider Rows**:
  - Row 1: `label (15sp onSurface, weight=1)` on the left, `formatted value (13sp onSurfaceVariant)` on the right.
  - Row 2: Full-width Material 3 `Slider` below Row 1 (never squeeze label + slider + value onto a single horizontal line).
- **Switch Rows**:
  - Left column (`weight=1`): `title (15sp onSurface)` + optional `helper (13sp onSurfaceVariant)` directly underneath.
  - Right: `MaterialSwitch` vertically centered, `minHeight = 48dp`.
- **Picker / Navigation Rows**:
  - Left (`weight=1`): `title (15sp onSurface)` + optional `helper (13sp onSurfaceVariant)`.
  - Right: `current value (14sp onSurfaceVariant)` + chevron icon.

## 3. Information Architecture & Single Source of Truth

- **Settings (`SettingsPage`)** is the single source of truth for all persistent preferences, expanded directly in-page without hiding core settings inside nested modal sheets:
  1. **General**: App language.
  2. **Live captions**: Compact floating preview, appearance sliders (`font size`, `width`, `opacity`, `lines`), `Show stop button`, and `Use LLM in live captions` (Online API only).
  3. **Video subtitle generation**: `Audio track selection`, `Split by pauses`, and `Use LLM in video subtitle generation`.
  4. **LLM correction engine**: `Local / Online engine` selector (`Online API` vs `Local Qwen3 0.6B plugin`) and API endpoint/key/model configuration + endpoint scanner.
  5. **Diagnostics**: Recording toggle + export action.
  6. **About**: App title, version/edition, and action rows (`Check for updates`, `Source code`, `Feedback`). No marketing summary paragraph and no Q&A block in About.
- **Live Captions & Video Subtitles Tabs**: Keep primary task controls on the tab and provide a single summary card that jumps directly to the corresponding section in Settings.

## 4. Plain-Language Copy (`说人话`)

- State what each control does affirmatively (e.g., `"对识别完成的句子进行异步润色（仅支持在线 API）。"`), avoiding defensive negations (`"不影响……"`).
- Never use centered-dot (`·`) separators in user-visible UI copy.
- Keep cross-page references exact (e.g., `"设置 → LLM 校正配置"` must match the exact section heading in Settings).
