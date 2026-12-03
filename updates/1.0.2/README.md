# Phigros Script 1.0.2

## 中文

1.0.2（Android 版本号 11010）改进了 Phira / Phira Pro 的红键和长按。复用上一根手指划红键时，打谱器会为下一次滑动留出停顿或选择合适的反向动作。靠近屏幕边缘的红键优先朝有足够空间的一侧滑动。长按遇到变化的噪域时会沿可判定的安全区域连续移动，减少突然横跳造成的断触。

在 iQOO 15 上通过无障碍触控实测 Phira Pro《Desultory Signals》AT Lv.18，1× 速度、谱面偏移 0，取得 **1,000,000 分、2026 全连，零 Good、Bad、Miss**。本局的 Phira 重试延迟为 **727 毫秒**，应用默认值为 **715 毫秒**。回放中 16.040 秒的红键、46.114 秒的双红键和 84.208 秒开始的双长按均获得 Perfect。[实机回放](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.2/Desultory_Signals_AT18_AP.ppr) · [结算截图](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.2/Desultory_Signals_AT18_AP.png)

**升级后**，在「谱库 → 预计算触点 → 准备 Phira / Pro 谱面」选择此前导入的曲目与难度一次，生成新版轨迹。之后演奏会读取已准备的时间轴和坐标。1.0.1 用户可直接覆盖安装。[下载 APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.2/PhigrosScript_1.0.2.apk) · [源码包](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.2/PhigrosScript_1.0.2_Source.zip) · [SHA-256 校验值](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.2/SHA256SUMS.txt)

Phigros 谱库新增「小飞机网盘 · 识别后自动下载」。选定曲目和难度后，应用会从公开分片读取所需数据并缓存供离线使用。小飞机读取失败时会尝试 GitHub 镜像。

## English

Version 1.0.2 (Android version code 11010) improves flicks and holds in Phira and Phira Pro. When reusing a finger for a flick, the planner allows time for it to settle or picks a suitable reversal. Flicks near a screen edge prefer a direction with enough room for the swipe. During a hold, the finger follows a continuous path through the safe part of the judgement area as noise areas change.

On an iQOO 15 using Android accessibility input, Phira Pro recorded **1,000,000 points and a 2,026-note full combo** on *Desultory Signals* AT Lv.18, with zero Good, Bad or Miss judgements. The run used 1× speed, zero chart offset and a **727 ms** Phira retry delay. The app default is **715 ms**. The replay records Perfect judgements for the flick at 16.040 s, both flicks at 46.114 s and both holds starting at 84.208 s. [Device replay](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.2/Desultory_Signals_AT18_AP.ppr) · [Result screenshot](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.2/Desultory_Signals_AT18_AP.png)

**After updating**, open **Library → Prepare touch points → Prepare a Phira / Pro chart** and select a previously imported song and difficulty once to generate the new touch paths. Playback then reads the prepared timeline and coordinates. The APK installs over 1.0.1. [Download APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.2/PhigrosScript_1.0.2.apk) · [Source archive](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.2/PhigrosScript_1.0.2_Source.zip) · [SHA-256 checksums](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.2/SHA256SUMS.txt)

The Phigros library also adds **Feijipan · Download on song recognition**. After a song and difficulty are selected, the app reads the required chart data from the public shards and caches it for offline use. A GitHub mirror is available if the Feijipan download fails.

## 构建与验证 / Build and verify

在 `updates/data1.0.9-r15` 目录执行以下命令。需要 R15 基线 APK、补丁工具链和签名密钥及证书。用官方 1.0.1 APK 可以同时检查升级兼容性。[构建环境](../data1.0.9-r15/DATA1.1.0.md)

Run these commands from `updates/data1.0.9-r15` with the R15 baseline APK, patch toolchain, signing key and certificate. Supply the official 1.0.1 APK to include upgrade checks. [Build environment](../data1.0.9-r15/DATA1.1.0.md)

```sh
python patch/build_102.py upload/baseline-r15.apk --key testkey.pk8 --cert testkey.x509.pem --output deliverables/PhigrosScript_1.0.2.apk
python patch/tests/run_102.py deliverables/PhigrosScript_1.0.2.apk --previous deliverables/PhigrosScript_1.0.1.apk
```

本地有 AT 谱面和离线包时，可以附加以下参数测试整张原谱及两种 ZIP 导入。To test the full chart and both offline import formats, append the following arguments using the paths to your local copies.

```text
--replay desultory-AT.json --offline-plans Phigros_Touch_Plans_4.1.0_20261122.zip --offline-sources Phigros_Charts_4.1.0_20261122.zip
```
