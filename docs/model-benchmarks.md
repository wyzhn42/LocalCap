# 本地识别模型对照

本次对照使用 AMD EPYC 9V74 的 x86_64 Linux 测试环境，容器限制为 2 个 CPU 核时和 8 GiB 内存。Sherpa-ONNX 使用 2.0.3，流式输入统一为 16 kHz 单声道 PCM，每次喂入 100 ms。保留原版 Zipformer 分句、Whisper 校正和回退逻辑。Nemotron 使用 560 ms INT8 导出。Qwen 使用 INT8 导出、单独校正句尾，应用指定英语。Moonshine 使用官方 Python SDK 0.1.6 和 Small Streaming 英语量化模型。

B 站样本为用户给出的片段 1:30 至 2:00。参考按当集台词对齐，约 36 个词，剪辑边界和部分叠话会影响计数。另一段为 Sherpa Qwen 模型的公开英语带噪样本 `noise1-en.wav`，使用上游提供的 384 词参考。第三段是 21 词的干净合成语音。词错误率按忽略大小写和标点的编辑距离计算。 [B 站样本](https://b23.tv/mxg5Yw4) · [公开带噪样本及参考](https://huggingface.co/csukuangfj2/sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25/tree/68818b2313fe77bd06f6a7c5068ff3ef59d02b8a/test_wavs)

| 方案 | B 站错词 / 参考词 | 公开带噪样本词错误率 | 干净样本错词 | 进程峰值内存 |
| --- | ---: | ---: | ---: | ---: |
| Zipformer + Whisper base.en | 17 / 36 | 65.9% | 0 / 21 | 624 MiB |
| Nemotron Streaming EN | 13 / 36 | 43.0% | 2 / 21 | 964 MiB |
| Zipformer + Qwen3-ASR 0.6B（指定英语） | 12 / 36 | 37.8% | 0 / 21 | 约 2.1 GiB |
| Moonshine v2 Small Streaming | 19 / 36 | 49.2% | 0 / 21 | 522 MiB |

以上进程的 12 秒静音测试均没有字幕输出。进程峰值内存包含运行库与模型，平板还需要同时为 Android 和播放器留出内存。ZIP 安装大小与运行内存不同。

在无模拟器并发的测试中，带噪样本的处理时间比为 Zipformer + Whisper 0.12、Nemotron 0.30、Qwen 英语版 0.39、Moonshine 0.78。比值为模型耗时除以音频时长，包含流式分块处理，越低代表余量越大。平板的芯片、可用内存和散热会改变实际延迟。Qwen 自动语言的带噪样本词错误率为 31.0%，在 B 站片尾误出了中文。发布配置指定英语，上表为该配置的复测结果。Moonshine 的峰值内存较低，B 站准确率和两段样本的推理余量未达到这次的发布选择，因此只保留为对照组。

实际使用可以从 Nemotron 开始。内存较小或长时间播放积压时试原版轻量包。有较多可用内存且优先关注最终字幕时试 Qwen。需要在目标平板和实际播放器上验证持续播放时的字幕延迟、内存、发热和停止释放。

发布 APK 与模型包分开构建。Android 软件模拟器的共享存储挂载异常，系统文件选择器的端到端测试未完成。模型 ZIP 的校验与解包使用与应用相同的 Java 代码进行了独立验证。
