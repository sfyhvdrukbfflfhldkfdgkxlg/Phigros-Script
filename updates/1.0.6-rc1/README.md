# Phigros Script 1.0.6-rc1 · Touch Lab

[Android APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6-rc1/PhigrosScript_1.0.6-rc1.apk) · [第九章单文件 / Chapter IX](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6-rc1/TouchLab-IX.html) · [完整模拟器 / Full Touch Lab](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6-rc1/TouchLab_1.0.6-rc1.zip) · [源码 / Source](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6-rc1/PhigrosScript_1.0.6-rc1_Source.zip) · [SHA-256](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6-rc1/SHA256SUMS.txt)

## 中文

这是 Android 版本号 11014 的预发行版。需要正式版的用户可以继续使用 [1.0.5](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/tag/1.0.5)。

- 移动噪域的避让优先于长条纵向锁定。检查整段移动路径，避免起点和终点安全、途中却穿过噪域。
- 黄键续接或重新按下前检查附近的蓝键和长条头，减少提前触发。红键连续滑动时给下一次手势留出复位时间。
- 继续使用 [1.0.5 的 v5 谱库](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.5/Phigros_Touch_Plans_4.1.0.1_v5.zip)。应用在导入时校验轨迹并应用内置的 v9 更新，打谱时读取缓存。升级后请对本地导入的谱面重新预计算。
- 只查第九章时，下载并在 Edge 或 Chrome 打开 `TouchLab-IX.html`。检查整库时，完整解压 `TouchLab_1.0.6-rc1.zip`，打开根目录的 `index.html`。可逐键查看新旧轨迹、判定时间和噪域交集。[操作说明](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/blob/1.0.6-rc1/updates/data1.0.9-r15/patch/tools/touch_lab/README.md)

**离线模拟结果**　零额外偏移下，第九章全部 8 张 AT 共 11,314 个音符均为 Perfect。两种分辨率、三档回调时间、五档刷新率和两种采样相位共 480 次发送模拟全部 AP。逐毫秒检查 7,604,155 个触点样本，未发现触点进入噪域。

120 Hz 整库预计算轨迹模拟中，AP 从 1,003 张提升到 1,064 张（共 1,065 张），黄键抢判从 87 次降到 0 次。仍有一张《Stardust:RAY》AT 在判定带移出屏幕时丢失两条长按。额外延迟 8 毫秒的压力测试中，《ハテ》仍可能出现 Good。以上结果仅来自模拟器，实际设备的触控回调和游戏判定可能不同。

APK 沿用 1.0.5 的公开 AOSP 测试证书。请从本仓库下载，并核对 SHA-256。公开测试证书本身无法证明文件来源。

## English

This is a prerelease for Android (version code 11014). [1.0.5](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/tag/1.0.5) remains the stable release.

- Moving noise areas take priority over vertical hold locking. The planner checks the entire segment between safe endpoints.
- Drag continuations and new touch-downs check nearby taps and hold heads to reduce early hits. Consecutive flicks get time to rearm.
- Keep the [1.0.5 v5 library](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.5/Phigros_Touch_Plans_4.1.0.1_v5.zip). The app verifies tracks and applies bundled v9 updates on import. Playback reads the cached timeline. Recalculate locally imported charts after upgrading.
- Download and open `TouchLab-IX.html` in Edge or Chrome for Chapter IX. For the full library, extract `TouchLab_1.0.6-rc1.zip` and open the top-level `index.html`. Compare tracks, step through notes and inspect noise-area intersections offline.

**Offline simulation**　All 11,314 notes across eight Chapter IX AT charts scored Perfect at zero added offset. All 480 runs passed across two resolutions, three callback delays, five refresh rates and two sampling phases. A millisecond scan found no noise-area intersections in 7,604,155 contact samples.

At 120 Hz, the portable plans scored All Perfect on 1,064 of 1,065 charts, up from 1,003. Early claims by drag touches fell from 87 to zero. Two holds on Stardust:RAY AT still break as their judgment bands leave the screen. A stress test with 8 ms of added delay can still produce a Good on ハテ. Device timing and in-game results may differ.

The APK uses the same public AOSP test certificate as 1.0.5. Download from this repository and verify SHA-256. The public test certificate alone cannot establish provenance.
