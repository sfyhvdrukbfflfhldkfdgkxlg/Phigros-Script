# Phigros Script 1.0.6

## 中文

- 正式版，Android versionCode 11016。
- 导入阶段预计算触点坐标和时间轴，播放阶段只读取准备结果。
- 红键采用与黄键一致的续接限制，并保留独立滑动，降低蓝键误判。
- Phira 重复导入复用已验证的标准化 JSON，同时校验曲包、谱面、元数据和噪域指纹。
- 噪域路径和触点规划增加回归覆盖。
- TouchLab 离线验证覆盖双分辨率、2/4/8 ms 回调、1,065 张谱面和红键压力集。

## English

Stable Android release, versionCode 11016. Coordinates and timelines are prepared during import so playback only reads prepared data. Red notes use the yellow-note continuation limits while retaining an independent swipe to reduce blue-note attribution errors. Phira imports reuse normalized JSON only after package, chart, metadata and noise fingerprints match. TouchLab verification covers both displays, 2/4/8 ms callbacks, 1,065 charts and the red-note stress set.

The APK was signed with the same AOSP test certificate as the verified candidate. In-game AP remains device-dependent and is not claimed by the host simulator.
