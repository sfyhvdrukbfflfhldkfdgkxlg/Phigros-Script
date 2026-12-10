# Phigros Script 1.0.4

## 中文

Android 版本号 11012。谱库覆盖 Phigros 4.1.0.1 的 1,065 张谱面，全部使用新版手势计算器重新生成。导入阶段生成时间轴和触点，同一份谱面与设置可复现相同的结果。安装后首次离线使用时，在谱库的「离线触点包」选择本版 ZIP。小飞机共享目录由维护者另行上传。全库 684,987 个音符均有触点覆盖，10 张谱面仍有无法安全衔接的短段，计算器会在这些区间抬手。[APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.4/PhigrosScript_1.0.4.apk) · [ZIP](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.4/Phigros_Touch_Plans_4.1.0.1_v4.zip) · [Google Drive](https://drive.google.com/drive/folders/1R4Ew_s93izRmsbUwr4K1x2eBGG3meuiw) · [小飞机 / Feijipan](https://share.feijipan.com/s/tbfjmtpP)

- 同一判定窗口内的黄键统一分配触点。长条已能接取黄键时保持原位。判定线在判定瞬间移出屏幕时，会检查提前判定窗口。
- 红键符合时间与位置条件时，可在长条开头、中间或尾部沿用同一触点完成滑动。判定线突跳时保留先前的安全落点，并按后续噪域变化调整。
- 演奏、谱库和设置使用实体卡片，底部导航支持点击、拖动、弹簧反馈和深浅色主题。导航材质按 Android 图形能力调整。

## English

Android version code 11012. All 1,065 charts from Phigros 4.1.0.1 have been recalculated with the new planner. Import prepares the timeline and touch coordinates. Repeating the calculation with the same chart and settings produces the same data. For offline use, select this release’s ZIP in the Library under **Offline touch packs**. The maintainer will upload the Feijipan copy separately. The plan covers all 684,987 notes. On 10 charts, brief sections have no safe connection and the planner lifts the finger there. [APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.4/PhigrosScript_1.0.4.apk) · [ZIP](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.4/Phigros_Touch_Plans_4.1.0.1_v4.zip) · [Google Drive](https://drive.google.com/drive/folders/1R4Ew_s93izRmsbUwr4K1x2eBGG3meuiw) · [小飞机 / Feijipan](https://share.feijipan.com/s/tbfjmtpP)

- The planner matches drags across each judgement window. A hold stays still when it already covers a drag. If the judgement line jumps off screen at the hit time, the planner checks the early window.
- A flick can share the same finger at the start, middle or end of a hold when both timestamps and positions match. Holds retain a safe position through line jumps and adjust when a moving hazard reaches them.
- Performance, Library and Settings use solid cards. The floating navigation bar supports taps, drags, spring feedback and light and dark themes. Its rendering adapts to the Android graphics capabilities.

## 构建与验证 / Build and verify

把发行版的完整触点 ZIP 与 `phigros-cloud-plans-v1.json`、`phigros-cloud-release-v1.json` 放进同一目录。运行 `build_104.py` 时通过 `--cloud-dir` 指定此目录，并传入 R15 基础 APK、签名密钥和证书。可用发行资产 `SHA256SUMS.txt` 核对 APK、源码和触点数据。

Place the full touch-plan ZIP, `phigros-cloud-plans-v1.json` and `phigros-cloud-release-v1.json` in one directory. Pass that directory to `updates/data1.0.9-r15/patch/build_104.py --cloud-dir` with the R15 baseline APK, signing key and certificate. Verify the APK, source and chart assets against `SHA256SUMS.txt`.
