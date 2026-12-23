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

LocalCap is an offline Android app for live captions and SRT subtitle export, built with Vibe Coding. Recognition runs locally on device.

- **Live Captions**: Floating overlay captions for playback audio, with optional correction and translation. (Requests screen-sharing permission to capture audio.)
- **Transcribe files**: Export SRT subtitles from local media files or folders, with optional correction and translation.

## Download

Get the installer from [GitHub Releases](https://github.com/wyzhn42/LocalCap/releases) (Android 10+). Editions differ only in pre-bundled plugins:

| Edition | Pre-bundled Plugins |
| --- | --- |
| Lite | None |
| Standard | Nemotron |
| Large | Nemotron, Whisper, Qwen3 0.6B |

### Model Plugins

Download plugin ZIPs from Releases, then tap **Import ZIP** in the **Plugins** tab.

| Plugin | Purpose |
| --- | --- |
| Nemotron | English real-time recognition |
| Zipformer + Whisper | English recognition |
| Qwen3 ASR | [Multilingual](docs/multilingual-asr.md) recognition |
| Qwen3 0.6B | Offline correction & translation |

See the [Plugin Development Guide](docs/plugin-development.md) to add custom models.

## License

Original source code is licensed under [MIT + NO CLAUDE License (MITNC-1.0)](LICENSE). Models and third-party libraries follow their own licenses in [`docs/model-licenses/`](docs/model-licenses/) and [`speech-recognition/src/main/assets/`](speech-recognition/src/main/assets/).
