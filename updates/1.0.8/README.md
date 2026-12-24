# Phigros Script 1.0.8

Stable Android release, versionCode 11018.

修复 4.2.0 谱库中较大原谱被误判为超出范围的问题。Swordalt 原谱、本地 JSON、链接下载和导入路径的单谱上限统一提升到 64 MiB，覆盖 4.2.0 中约 49.5 MiB 的谱面。云端预计算触点分片仍按独立范围下载，不会读取整包。

APK SHA-256: `0908ee0e99a219fc09b2bb18aa75c87543358bd8614b4707fe4b92825aa86fb4`

## English

Stable Android release, versionCode 11018.

Fixes 4.2.0 charts being rejected as oversized. The per-chart limit is now consistently 64 MiB for Swordalt originals, local JSON, URL downloads and imports, covering the approximately 49.5 MiB largest chart in 4.2.0. Cloud touch shards continue to use bounded range downloads.

APK SHA-256: `0908ee0e99a219fc09b2bb18aa75c87543358bd8614b4707fe4b92825aa86fb4`
