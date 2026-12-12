# Phigros Script 1.0.5

[APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.5/PhigrosScript_1.0.5.apk) · [ZIP](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.5/Phigros_Touch_Plans_4.1.0.1_v5.zip) · [Google Drive](https://drive.google.com/drive/folders/1dqjHbfzCcnakTyn5YP9HCVaaUO5MX4v1) · [小飞机 / Feijipan](https://share.feijipan.com/s/tbfjmtpP)

## 中文

**黄键间隔超过 70 毫秒时，默认抬指重按。** 以同一触点最近接住的黄键谱面时间为准。停留、延迟补判或中途划过红键不延长间隔。短间隔仍需满足移动距离、速度和噪域安全条件。仍在判定范围内的长按可以继续接黄键。

- 在「设置 → 连键手势与边缘避让」中可将间隔设为 20～300 毫秒。黄键连接和长按接黄键可以分别开关。调整后请用本地原谱重新计算触点。云端谱库按默认值生成。
- 删除固定六指占位、重复的旧连键计算和闲置设置菜单。Shizuku 诊断集中在「设置 → 无障碍与 Shizuku」。
- 重新计算 Phigros 4.1.0.1 全部 1,065 张谱面。共 684,987 个音符，其中黄键 212,341 个。演奏时读取已准备好的时间轴与触点。离线 ZIP 从 371.69 MiB 减至 178.14 MiB。
- 升级后可按曲自动下载。离线使用请导入 `Phigros_Touch_Plans_4.1.0.1_v5.zip`。Google 云盘的离线包分两卷，需先合并。GitHub 与小飞机提供单个 ZIP。v4 离线包和旧触点缓存不适用于新版，本地导入的谱面请重新预计算。

Android 版本号 11013。离线检查未发现漏排音符。10 张谱面上有 79 条轨迹在无法安全连接时短暂抬指，与上版数量一致。测试涵盖 Root 与无障碍模拟派发、《Desultory Signals》AT 18 回放标记的长按区间及所有下载区间。本版未进行真机成绩验证。

## English

**Yellow notes more than 70 ms apart start a fresh touch by default.** Each contact uses the chart timestamp of its last yellow note. Dwell time, retries and intervening flicks do not extend that interval. Shorter links still have to meet travel, speed and noise clearance limits. An active hold can catch yellow notes within its judgement area.

- In Settings, choose a gap of 20–300 ms. Linking yellow notes and catching them with holds have separate switches. Recalculate from the original charts for custom settings. Cloud plans use the defaults.
- Removed fixed six-finger positioning, the redundant gesture planner and the unused settings menu. Shizuku diagnostics are under Settings → Accessibility & Shizuku.
- Rebuilt all 1,065 Phigros 4.1.0.1 charts, covering 684,987 notes including 212,341 yellow notes. Playback reads the prepared timeline and touches. The offline ZIP shrank from 371.69 MiB to 178.14 MiB.
- Download on demand after upgrading or import `Phigros_Touch_Plans_4.1.0.1_v5.zip`. Google Drive offers two parts to combine. GitHub and Feijipan offer the single ZIP. Recalculate local charts to replace v4 caches.

Android version code 11013. Offline verification found no unscheduled notes. As in the previous release, 79 tracks on 10 charts briefly release where a continuous path would be unsafe. Tests cover simulated Root and Accessibility input, replay-indexed hold windows in Desultory Signals AT 18 and all chart download ranges. This release has no verified live-device score.

## 构建与验证 / Build and verify

在 `updates/data1.0.9-r15` 下执行。按 `patch/README.md` 准备工具与 R15 基础 APK。将本版 ZIP、`phigros-cloud-plans-v1.json` 和 `phigros-cloud-release-v1.json` 放入同一目录。用发行附件 `SHA256SUMS.txt` 核对文件。

Run in `updates/data1.0.9-r15` with the tools and R15 baseline described in `patch/README.md`. Place the ZIP, index and release receipt from this release together in the cloud directory. Check release files against `SHA256SUMS.txt`.

```sh
python patch/tests/planner/run_planner.py --replay /path/to/Desultory-Signals-AT.json
python patch/build_release.py upload/baseline-r15.apk --key /path/to/testkey.pk8 --cert /path/to/testkey.x509.pem --cloud-dir /path/to/cloud
python patch/tests/run_release.py deliverables/PhigrosScript_1.0.5.apk /path/to/cloud/Phigros_Touch_Plans_4.1.0.1_v5.zip
```

可去掉 `--replay` 运行合成谱面测试。省略回放测试时无需外部谱面。原版使用公开 AOSP 测试证书，证书相同只说明签名兼容，请另行核对发行文件散列值。

Omit `--replay` to run the synthetic fixtures without an external chart. The baseline uses the public AOSP test certificate. Check release digests separately from signature compatibility.
