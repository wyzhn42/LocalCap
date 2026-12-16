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

## 4. Plain-Language Copy (`说人话`) & Self-Explanatory UI

- State what each control does affirmatively (e.g., `"对识别完成的句子进行异步润色（仅支持在线 API）。"`), avoiding defensive negations (`"不影响……"`).
- Avoid over-compressing Chinese sentences by dropping subjects, prepositions, or conjunctions (use `"已经开始的任务"` instead of `"已有任务"`, and `"由 Zipformer 实时识别字幕，并由 Whisper 在每句结束后进行校正。"` instead of fragmented clauses).
- Do not add redundant instructional hints underneath self-explanatory buttons (e.g., omit `"下载插件后，点击「导入插件 ZIP 文件」"` beneath Download and Import buttons).
- Avoid repeating option explanations inside option labels (use `"自动"` / `"Auto"` as the option label and explain `"当设置为“自动”时，……"` in the helper text).
- Never use centered-dot (`·`) separators in user-visible UI copy.
- Keep cross-page references exact (e.g., `"设置 → LLM 校正配置"` must match the exact section heading in Settings).

## 5. Multi-Parameter Summary Cards & Non-Fatal Callouts

- **Multi-parameter summary cards** (such as Live caption settings and Subtitle generation settings) must render each parameter as a separate Material 3 pill badge inside a wrapping badge row (`StatusCard.setBadges`), never as comma-concatenated plain text.
- **Non-fatal caveats** inside cards (such as a model's higher-latency note) must use calm neutral tonal containers (`colorSurfaceContainerHigh` + `colorOnSurfaceVariant`). Reserve `colorErrorContainer` strictly for actual errors or failed states.

## 6. Credential Input & Security

- Store API keys encrypted via Android Keystore (`SecretStore`, AES-256-GCM) with app backup disabled.
- Mask API key fields by default (`PasswordTransformationMethod`), disable autofill (`IMPORTANT_FOR_AUTOFILL_NO`), and set `IME_FLAG_NO_PERSONALIZED_LEARNING`.
- Refuse sending API keys over plaintext `http://` to non-local hosts, disable automatic HTTP redirects, and redact keys from error messages.
