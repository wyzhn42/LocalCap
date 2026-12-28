<div align="center">

# LocalCap

[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-blue.svg)](LICENSE)
[![Release](https://img.shields.io/github/v/release/wyzhn42/LocalCap?color=6750A4)](https://github.com/wyzhn42/LocalCap/releases)
[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?logo=android&logoColor=white)](https://github.com/wyzhn42/LocalCap/releases)

**English** | [简体中文](README_ZH.md)

<br />

<img src="docs/media/tonsentence-hero-en.png" alt="LocalCap tablet UI render" width="820" />

</div>

LocalCap is an offline subtitle app for Android, supporting live captions for internal playback audio and video as well as file subtitle recognition and translation.

- **Live captions**: The app can generate real-time subtitles for audio and video playing on your device and display them in a floating overlay.
- **File subtitles**: You can select audio/video files or folders to transcribe speech and export SRT subtitle files in one tap, with optional online or local language model correction and translation, as well as translating existing subtitles.

## Download

You can download the installer from [GitHub Releases](https://github.com/wyzhn42/LocalCap/releases). LocalCap supports Android 10 and newer.

You can choose the edition that fits your needs; editions differ only in the number of pre-bundled plugins in the APK.

| Edition | Pre-bundled Model Plugins |
| --- | --- |
| Lite | None |
| Standard | Nemotron |
| Large | Nemotron, Whisper, Qwen3 0.6B |

### Model Plugins

You can download model plugin ZIP files from [GitHub Releases](https://github.com/wyzhn42/LocalCap/releases) and import them on the **Plugins** tab in the app.

| Model Plugin | Purpose |
| --- | --- |
| Nemotron | English real-time recognition |
| Zipformer + Whisper | English recognition with Whisper refinement |
| Qwen3 ASR | [Multilingual](docs/multilingual-asr.md) recognition |
| Qwen3 0.6B | Offline subtitle correction and translation |

To add your own model to the app, see the [Plugin Development Guide](docs/plugin-development.md).

## Maintenance

This application is developed and maintained with generative AI (Vibe Coding). If you have concerns about that approach, please do not use this project.

If you would like to optimize features or contribute further development, contributions are welcome.

## License

This project's source code is licensed under [MITNC-1.0](LICENSE). Pre-bundled and optional speech recognition model plugins and third-party inference libraries remain under their respective licenses; see [`docs/model-licenses/`](docs/model-licenses/) and [`speech-recognition/src/main/assets/`](speech-recognition/src/main/assets/).
