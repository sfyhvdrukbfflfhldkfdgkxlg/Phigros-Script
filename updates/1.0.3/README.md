# Phigros Script 1.0.3

## 中文

安装 1.0.3（Android 版本号 11011）可升级到 Phigros 4.1.0.1 触点库。全部 1,065 张谱面中，《OMG》IN 和《STARGAZERS》HD、IN、AT 使用新版时间轴和触点。应用内置这四张谱面的更新，已导入 4.1.0 离线包的用户可以直接使用。

首次离线使用可在谱库的离线触点包入口选择 `Phigros_Touch_Plans_4.1.0.1.zip`。Google Drive 提供按难度读取的分卷和可合并的 ZIP 分片，小飞机提供共享目录。[APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.3/PhigrosScript_1.0.3.apk) · [ZIP](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.3/Phigros_Touch_Plans_4.1.0.1.zip) · [Google Drive](https://drive.google.com/drive/folders/1tIyOjMGi0vRKCaYzkJyLzBbxAcHy7_OD) · [小飞机 / Feijipan](https://share.feijipan.com/s/tbfjmtpP)

导入时复用已解析的 JSON，同一时刻的候选触点共享噪域计算结果。在相同桌面环境和设置下，《Desultory Signals》AT 的解析和轨迹生成从 5.79 秒降至 4.20 秒，IN 从 1.66 秒降至 1.27 秒。两种难度在固定随机参数下生成的轨迹均与上一版逐字节一致。

## English

Version 1.0.3 (Android version code 11011) updates the prepared touch library to Phigros 4.1.0.1. Of the 1,065 charts, OMG IN and STARGAZERS HD, IN and AT have updated timelines and touch points. All four updates ship inside the APK. Existing 4.1.0 offline installations can keep using their installed data.

For a fresh offline installation, select `Phigros_Touch_Plans_4.1.0.1.zip` in the offline touch-pack importer. Google Drive also provides individual shards and a split ZIP with assembly instructions. The Feijipan link opens the shared chart folder. [APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.3/PhigrosScript_1.0.3.apk) · [ZIP](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.3/Phigros_Touch_Plans_4.1.0.1.zip) · [Google Drive](https://drive.google.com/drive/folders/1tIyOjMGi0vRKCaYzkJyLzBbxAcHy7_OD) · [小飞机 / Feijipan](https://share.feijipan.com/s/tbfjmtpP)

Import reuses the parsed JSON and shares noise-area calculations between touch candidates at the same timestamp. Desktop median parse and trajectory time for Desultory Signals fell from 5.79 to 4.20 seconds on AT and from 1.66 to 1.27 seconds on IN. Both charts produced byte-identical trajectories at a fixed random seed.

## 构建与验证 / Build and verify

Use the pinned R15 baseline, matching signing key and certificate with `patch/build_103.py`. Run `patch/tests/run_103.py` on the resulting APK. The receipt in `patch/assets/phigros-cloud-release-v1.json` pins the full offline pack and index.
