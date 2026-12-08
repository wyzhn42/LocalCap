# 本地识别模型对照

本次对照使用 AMD EPYC 9V74 的 x86_64 Linux 测试环境，容器限制为 2 个 CPU 核时和 8 GiB 内存。Sherpa-ONNX 使用 2.0.3，流式输入统一为 16 kHz 单声道 PCM，每次喂入 100 ms。保留原版 Zipformer 分句、Whisper 校正和回退逻辑。Nemotron 使用 560 ms INT8 导出。Qwen 使用 INT8 导出、单独校正句尾，应用指定英语。Moonshine 使用官方 Python SDK 0.1.6 和 Small Streaming 英语量化模型。

B 站样本为用户给出的片段 1:30 至 2:00。参考按当集台词对齐，约 36 个词，剪辑边界和部分叠话会影响计数。另一段为 Sherpa Qwen 模型的公开英语带噪样本 `noise1-en.wav`，使用上游提供的 384 词参考。第三段是 21 词的干净合成语音。词错误率按忽略大小写和标点的编辑距离计算。 [B 站样本](https://b23.tv/mxg5Yw4) [公开带噪样本及参考](https://huggingface.co/csukuangfj2/sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25/tree/68818b2313fe77bd06f6a7c5068ff3ef59d02b8a/test_wavs)

| 方案 | B 站错词 / 参考词 | 公开带噪样本词错误率 | 干净样本错词 | 进程峰值内存 |
| --- | ---: | ---: | ---: | ---: |
| Zipformer + Whisper base.en | 17 / 36 | 65.9% | 0 / 21 | 624 MiB |
| Nemotron Streaming EN | 13 / 36 | 43.0% | 2 / 21 | 964 MiB |
| Zipformer + Qwen3-ASR 0.6B（指定英语） | 12 / 36 | 37.8% | 0 / 21 | 约 2.1 GiB |
| Moonshine v2 Small Streaming | 19 / 36 | 49.2% | 0 / 21 | 522 MiB |

以上进程的 12 秒静音测试均没有字幕输出。进程峰值内存包含运行库与模型，平板还需要同时为 Android 和播放器留出内存。ZIP 安装大小与运行内存不同。

在无模拟器并发的测试中，带噪样本的处理时间比为 Zipformer + Whisper 0.12、Nemotron 0.30、Qwen 英语版 0.39、Moonshine 0.78。比值为模型耗时除以音频时长，包含流式分块处理，越低代表余量越大。平板的芯片、可用内存和散热会改变实际延迟。Qwen 自动语言的带噪样本词错误率为 31.0%，在 B 站片尾误出了中文。上表是当时指定英语配置的复测结果，不适用于现行的 [Qwen 多语言识别](multilingual-asr.md) 路径。Moonshine 的峰值内存较低，B 站准确率和两段样本的推理余量未达到这次的发布选择，因此只保留为对照组。

实际使用可以从 Nemotron 开始。内存较小或长时间播放积压时试原版轻量包。有较多可用内存且优先关注最终字幕时试 Qwen。需要在目标平板和实际播放器上验证持续播放时的字幕延迟、内存、发热和停止释放。

## 实时出字参数对照

在同一两线程 Linux 环境用 Nemotron 560 ms 回放同样的 PCM，比较原 100 ms 读块和 200 ms 显示检查，与 20 ms 读块和文字变化后发布。模拟按实际读块时间到达，推理使用真实耗时。首条可见字幕从样本开头计时。

| 样本 | 原配置 | 20 ms 读块和按变化发布 |
| --- | ---: | ---: |
| B 站 1:30 起 | 1,983 ms | 1,968 ms |
| 干净合成语音 | 1,492 ms | 1,460 ms |

两组配置在这两个样本上得到相同的最终文本。表中时间适合比较这次回放的出字变化。判断耳机观看时是否达到 500 ms 或 200 ms，需要在目标设备上按单词结束到字幕可见计时，并记录播放采集、队列、推理和绘制耗时。

发布 APK 与模型包分开构建。Android 软件模拟器的共享存储挂载异常，系统文件选择器的端到端测试未完成。模型 ZIP 的校验与解包使用与应用相同的 Java 代码进行了独立验证。

## Nemotron 的 NNAPI 检查

用 ONNX Runtime 1.26.0 的 [Mobile Model Usability Checker](https://onnxruntime.ai/docs/tutorials/mobile/helpers/#ort-mobile-model-usability-checker) 扫描了当前 Nemotron 560 ms INT8 插件中的三个 ONNX 文件。文件大小与 SHA-256 均通过应用模型清单的校验。

| 模型部分 | 工具判为可能交给 NNAPI 的节点 | 分区数 |
| --- | ---: | ---: |
| 编码器 | 1,024 / 3,976（25.8%） | 256 |
| 解码器 | 2 / 16（12.5%） | 1 |
| 合并网络 | 3 / 24（12.5%） | 2 |

编码器含有 NNAPI 检查器未列为支持的动态量化、整数矩阵乘法等算子。按固定输入形状估算时，编码器仍分为 419 个分区。细碎的分区可能增加 CPU 与加速器之间的拷贝和同步开销，因此当前版本继续用 CPU 运行该模型。这次扫描是静态检查，未测量高通驱动兼容性或推理速度。

复查命令：

```sh
python -m onnxruntime.tools.check_onnx_model_mobile_usability nemotron/encoder.int8.onnx
```

将路径换为该插件的 `decoder.int8.onnx` 和 `joiner.int8.onnx` 可复查另外两个模型文件。
