# 识别加速测试

## Nemotron 实时字幕

在「实时字幕」页打开「硬件加速」卡片。先开启「记录识别诊断日志」，并关闭「降低 Nemotron 实时识别的 CPU 占用」。选用 Nemotron，在同一个播放器里播放同一段约 2 至 4 分钟的英语视频。停止实时字幕，打开 CPU 选项，从头再测一次。停止后点「导出诊断日志」，保存 TXT 文件。

这个选项将 ONNX Runtime 推理线程等待新任务时的空转时间限制为 1 毫秒。它只调整实时识别的线程调度，模型参数、线程数和文件识别的设置保持不变。测试时保持两次的播放起点、音量和其他正在运行的应用一致。

日志中的 `process_cpu_ms` 是 TonSentence 进程累计使用的 CPU 时间，结合 `wall_ms` 对照。首条字幕耗时从音频采集就绪开始计时，包含视频开头的静音。字幕更新耗时从音频分帧进入识别队列开始计时。丢失帧数来自识别线程发现的队列缺口，每个完整音频帧约为 20 毫秒。日志保存在设备上，包含型号、后端、计时和错误代码。

参考：[ONNX Runtime 的线程设置](https://onnxruntime.ai/docs/performance/tune-performance/threading.html)、[Sherpa-ONNX 2.0.3 的 provider 配置文件](https://github.com/k2-fsa/sherpa-onnx/blob/v2.0.3/sherpa-onnx/csrc/session.cc)。
