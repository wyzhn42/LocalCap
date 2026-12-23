<div align="center">

# LocalCap

**An Offline Captions & Subtitles App for Android Devices.**

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-blue.svg)](LICENSE)
[![Release](https://img.shields.io/github/v/release/wyzhn42/LocalCap?include_prereleases&color=6750A4)](https://github.com/wyzhn42/LocalCap/releases)
[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)](https://github.com/wyzhn42/LocalCap/releases)

**English** | [简体中文](README_ZH.md)

<br />

<img src="docs/media/tonsentence-hero-en.png" alt="LocalCap tablet UI render" width="820" />

</div>

LocalCap is an offline Android app for real-time live captions and video subtitle generation, developed and maintained through Vibe Coding. All audio and video recognition runs locally on your device.

- **Live Captions**: Generates real-time subtitles for audio and video playing on your device and displays them in a floating overlay, with optional online or local LLM proofreading and translation (translation only, merged bilingual, or dual pane). (On start, Android requests screen-sharing permission so the app can capture playback audio.)
- **Transcribe files**: Select audio/video files or folders to transcribe speech locally and export SRT subtitle files in one tap, with optional online or local LLM proofreading and translation (translation only or merged bilingual).

## Download

Download the installer from [GitHub Releases](https://github.com/wyzhn42/LocalCap/releases). LocalCap supports Android 10 and newer.

Choose the edition that fits your needs. The three editions differ only in which model plugins are pre-bundled in the APK; you can switch anytime by importing model plugin ZIPs manually.

| Edition | Pre-bundled Model Plugins |
| --- | --- |
| Lite | None |
| Standard | Nemotron |
| Large | Nemotron, Whisper, Qwen3 0.6B |

### Model Plugins

Download model plugin ZIP files from the Releases page, then tap **Import ZIP** on the **Plugins** tab in the app.

| Model Plugin | Purpose |
| --- | --- |
| Nemotron | English real-time recognition |
| Zipformer + Whisper | English recognition with Whisper refinement |
| Qwen3 ASR | [Multilingual](docs/multilingual-asr.md) recognition |
| Qwen3 0.6B | Offline subtitle correction and translation |

To add your own model to the app, see the [Plugin Development Guide](docs/plugin-development.md).

## Maintenance

As noted above, this application is developed and maintained with generative AI (Vibe Coding). If you have concerns about that approach, please do not use this project.

If you would like to optimize features or contribute further development, contributions are welcome.

## License

This project's original source code is licensed under the [MIT + NO CLAUDE License (MITNC-1.0)](LICENSE) (MIT terms for everyone except Anthropic, PBC and its Affiliates). Pre-bundled and optional speech recognition model plugins and third-party inference libraries remain under their respective licenses; see [`docs/model-licenses/`](docs/model-licenses/) and [`speech-recognition/src/main/assets/`](speech-recognition/src/main/assets/).
