# 验证实时字幕是否闪烁

选 Whisper，开始实时字幕后在 Android 的屏幕共享弹窗选择整个屏幕。进入 YouTube，用相同画面和相同音量分别测试修复前后。观察 TonSentence 浮窗时先关闭播放器自己的 CC；需要核对原文时，再单独打开官方英文字幕或查 TED 原稿。

| 视频 | 对照文字 | 看什么 |
| --- | --- | --- |
| [Julian Treasure: How to Speak So That People Want to Listen](https://www.youtube.com/watch?v=eIho2S0ZahI) | [TED 逐字稿](https://www.ted.com/talks/julian_treasure_how_to_speak_so_that_people_want_to_listen?view=transcript) | 从开头听一两分钟。挑几处有明显停顿的句子，确认初稿以普通句式显示，校正时不会整句由全大写跳成小写，也不会退回初稿或闪一下空白。像 NASA、TV 这样的常见缩写仍应保留。 |
| [Tim Urban: Inside the Mind of a Master Procrastinator](https://www.youtube.com/watch?v=arj7oStGLkU) | [TED 逐字稿](https://www.ted.com/talks/tim_urban_inside_the_mind_of_a_master_procrastinator?view=transcript) | 从开头听一两分钟。看语速变化和接着说下一句时，新的内容是否仍能出现，字幕是否在两句间来回跳。 |

字幕准确度和显示稳定性分开看：识别错词是模型误差；校正后的同一句被大写初稿覆盖、或者新初稿消失后闪回上一句，是显示问题。可用另一台设备录像逐帧核对；不要把设备录屏造成的音频采集竞争误判成闪烁。若要比较延迟，记录新一句开始到浮窗首次显示新内容的时间。用 Nemotron 再走一次，确认单阶段模型的初稿仍即时出现。

JVM 回归测试向字幕会话重放人工构造的初稿和定稿序列，覆盖上述覆盖问题。它不运行 Whisper，也不能替代 Android 真机的 YouTube 播放验证。

## 查阅 Whisper 硬件加速的历史闪退记录

在发生闪退的设备上保留 CPU 设置。设备已通过 ADB 连接时，可以先读取 Android 保存的退出记录，无需重新触发闪退：

```sh
adb shell dumpsys activity exit-info org.offlinecaptions
```

按闪退时间找对应的 `org.offlinecaptions` 条目，记录退出原因、信号和描述。有 `CRASH_NATIVE` 只能说明进程发生了原生崩溃；定位到驱动或运行库还需要堆栈。Android 12 及以上的应用可用 [ApplicationExitInfo.getTraceInputStream()](https://developer.android.com/reference/android/app/ApplicationExitInfo#getTraceInputStream()) 读取系统仍保留的原生崩溃堆栈。报告问题时只提供该应用对应的条目，避免发出整机日志。

## 验证 Qwen 多语言识别

1. 在同一台设备上回放带自然停顿的普通话、日语和英语片段。核对输出语言、首次显示字幕的时间，以及长时间播放是否漏掉整段。
2. 用同一组文件导出 SRT。检查静音期间是否误出字幕、时间是否按顺序排列，以及文件结尾的最后一句是否保留。
3. 切回 Nemotron，核对英语实时字幕。确认切换模型后，字幕识别页已选择的文件和保存目录仍然保留。

主机上的 Qwen 分段对照和测试方法见[模型对照](model-benchmarks.md#qwen-实时分段与-whisper-初稿)。
