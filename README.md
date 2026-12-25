# Phigros Script

<img src="updates/data1.0.9-r15/patch/icon/icon.svg" width="112" alt="Phigros Script 图标">

[中文](#中文) · [English](#english)

## 中文

**[1.0.9-r1 正式版](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/tag/1.0.9-r1)** 修复 4.2.0 云端完整 v10 触点被误判为缺少旧增量文件的问题，内置 1,075 张谱面。 [发行说明](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.9-r1/release.json) · [APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.9-r1/PhigrosScript_1.0.9-r1.apk) · [Google Drive 谱库](https://drive.google.com/drive/u/3/folders/1SK1rN_iRdJjAQc9Nb6ggvcrrcm3vIhRK)

**[1.0.8 正式版](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/tag/1.0.8)** 修复 4.2.0 大谱面被误判超出范围，单谱原始 JSON 上限统一为 64 MiB。 [发行说明](updates/1.0.8/README.md) · [APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.8/PhigrosScript_1.0.8.apk)\n\n**[1.0.7 正式版](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/tag/1.0.7)** 支持 Phigros 4.2.0 谱库与 gesture-clearance-v10 预计算触点。APK 版本号 11017，按需下载谱面分片并缓存。 [发行说明](updates/1.0.7/README.md) · [APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.7/PhigrosScript_1.0.7.apk)\n\n**[1.0.6 正式版](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/tag/1.0.6)** 优化黄键续接和移动噪域避让，新增离线触点模拟器。第九章 8 张 AT 在零额外偏移的模拟中全部 AP，实际游戏成绩仍需实测。[第九章单文件](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6/TouchLab-IX.html) · [完整模拟器](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6/TouchLab_1.0.6.zip) · [测试范围与已知问题](updates/1.0.6/README.md)

**谱库 4.2.0** 已更新到 1,075 张预计算谱面，包含 10 张新增谱面。[离线谱库 ZIP](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6/Phigros_Touch_Plans_4.2.0_v5.zip) · [云端清单](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6/phigros-cloud-plans-v1.json)

**1.0.5（Android 版本号 11013）** 默认在相邻黄键相隔超过 70 毫秒时改用新触点。已从原谱重新计算 1,065 张谱面。[APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.5/PhigrosScript_1.0.5.apk) · [ZIP](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.5/Phigros_Touch_Plans_4.1.0.1_v5.zip) · [Google Drive](https://drive.google.com/drive/folders/1dqjHbfzCcnakTyn5YP9HCVaaUO5MX4v1) · [小飞机 / Feijipan](https://share.feijipan.com/s/tbfjmtpP) · [更新说明](updates/1.0.5/README.md)

[GitHub 发行版](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases) · [data1.1.0 使用与构建](updates/data1.1.0/README.md) · [data1.1.0 验证记录](updates/data1.1.0/TESTING.md)

旧 `data` 版在「检查更新」中看到 `data1.1.4-to-1.0.0` 时，可先覆盖安装官方 1.0.0，再次检查更新至 1.0.5。也可直接下载安装 1.0.5。

Phigros 默认使用云端预处理谱库。确认曲目和难度后，首次只下载该谱的时间轴、触点与噪域数据，下次可离线演奏。Phira 与本地导入的谱面在准备阶段生成触点。遇到噪域时保留可安全通过的拖动、长按和红键手势，只调整受阻的路径。

Phira 在线谱库支持曲名识别或编号导入；Phigros 下载、本地导入删除与 Phira 管理并列显示。课题模式三首歌逐首校准；录屏提供 720p / 1080p、30 / 60fps 档位。界面采用统一卡片与图标，支持弹簧动效与减少动态效果，演奏时停止动效。

打开「演奏 → 画质与声音」，启用「录制游戏声音」并保存，首次使用时允许系统录音权限。Android 10 及以上可录制当前游戏允许捕获的内部声音。手动和自动录屏共用此设置。游戏限制捕获或没有可用音轨时，仍会保存视频。可从「最近录屏」查看成片。

支持 Root 与无障碍输入。Phigros 谱库可选择「小飞机网盘 · 识别后自动下载」，按难度读取并缓存触点，小飞机不可用时会尝试 GitHub 镜像。离线演奏请从 GitHub 或小飞机下载 v5 整包，也可将 Google 云盘的两卷合并后导入。本地谱面请重新预计算。[离线导入说明](updates/1.0.1/README.md)

使用补丁构建脚本生成 APK。根目录保留旧版 Alpha Gradle 工程。[预发行版构建脚本](updates/data1.0.9-r15/patch/build_release.py) · [1.0.5 构建脚本](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/blob/1.0.5/updates/data1.0.9-r15/patch/build_release.py) · [1.0.0 发行记录](updates/1.0.0/README.md)

## English

**[1.0.9-r1 stable release](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/tag/1.0.9-r1)** fixes the false stop when a 4.2.0 cloud chart already contains a complete v10 track. It includes 1,075 prepared charts. [Release metadata](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.9-r1/release.json) · [APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.9-r1/PhigrosScript_1.0.9-r1.apk) · [Google Drive library](https://drive.google.com/drive/u/3/folders/1SK1rN_iRdJjAQc9Nb6ggvcrrcm3vIhRK)

**[1.0.8 stable release](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/tag/1.0.8)** fixes oversized 4.2.0 chart rejection and raises the per-chart source JSON limit to 64 MiB. [Release notes](updates/1.0.8/README.md) · [APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.8/PhigrosScript_1.0.8.apk)\n\n**[1.0.7 stable release](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/tag/1.0.7)** supports the Phigros 4.2.0 chart library and the gesture-clearance-v10 prepared-touch planner. [Release notes](updates/1.0.7/README.md) · [APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.7/PhigrosScript_1.0.7.apk)\n\n**[1.0.6 stable release](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/tag/1.0.6)** improves drag transitions and moving noise avoidance and adds an offline touch simulator. All eight Chapter IX AT charts scored All Perfect in simulation at zero added offset. In-game results remain unverified. [Chapter IX viewer](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6/TouchLab-IX.html) · [Full simulator](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6/TouchLab_1.0.6.zip) · [Test coverage and known issues](updates/1.0.6/README.md#english)

**Chart library 4.2.0** now contains 1,075 prepared charts, including 10 new charts. [Offline chart ZIP](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6/Phigros_Touch_Plans_4.2.0_v5.zip) · [Cloud index](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.6/phigros-cloud-plans-v1.json)

Phigros Script is an Android chart player for Phigros, Phira and Phira Pro. It recognizes the song and difficulty, then plays the chart using Android accessibility gestures or root touch input. [Download the latest APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/latest)

**1.0.5 (Android version code 11013)** starts a new touch when yellow notes are more than 70 ms apart by default. All 1,065 charts were recalculated from source. [APK](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.5/PhigrosScript_1.0.5.apk) · [ZIP](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases/download/1.0.5/Phigros_Touch_Plans_4.1.0.1_v5.zip) · [Google Drive](https://drive.google.com/drive/folders/1dqjHbfzCcnakTyn5YP9HCVaaUO5MX4v1) · [小飞机 / Feijipan](https://share.feijipan.com/s/tbfjmtpP) · [Release notes](updates/1.0.5/README.md)

If **Check for updates** in an older `data` release offers `data1.1.4-to-1.0.0`, install the official 1.0.0 APK it provides. Check again to upgrade to 1.0.5, or install the 1.0.5 APK directly.

- **Phigros.** Confirm the song and difficulty to download its timeline, touch coordinates and noise areas. Once cached, the chart can be played offline. In Challenge Mode, the app recalibrates at the start of each of the three songs.
- **Phira and Phira Pro.** Import a local chart, or find one in the online library by song recognition or chart ID. The app prepares its touch coordinates during import.
- **Timing and recording.** The default retry delay is 1,700 ms for Phigros and 715 ms for Phira. Phira's chart offset is excluded by default. Recording supports 720p or 1080p at 30 or 60 fps.
- **Game audio.** Open **Performance → Video & audio**, enable **Record game audio**, tap **Save**, and allow the audio permission. On Android 10 and later, both recording modes can include the active game's internal audio when the game permits capture. If audio is unavailable, the app saves the video. Open **Recent recordings** to view it.

The Phigros library can download a single difficulty and cache it for offline play. GitHub and Feijipan provide the v5 offline ZIP. Combine the two Google Drive parts before importing. Recalculate locally imported charts after upgrading. [Offline import guide](updates/1.0.1/README.md)

<details>
<summary>原 Alpha 版本说明</summary>

# Phigros Script · Alpha

在未 root 的安卓手机上，通过录屏识别和无障碍触控演奏。v0.1.7 改进纯视觉蓝键、红键和长按识别，并扩展 Phira 的 PGR / RPE / PEC / PBC 导入。提供两种模式：**Phigros 纯视觉**和**Phira 导入谱面**。文件均在手机本地解析。

## 下载

在 [Releases](https://github.com/sfyhvdrukbfflfhldkfdgkxlg/Phigros-Script/releases) 下载 **Phigros-Script-v0.1.7.apk**，附带 SHA256SUMS.txt。后续开发构建可从 Actions 的 Phigros-Script-debug 附件下载并解压。

仍为调试签名的 Alpha 版本。v0.1.7 延续 v0.1.3 起的证书，可覆盖安装 v0.1.3–v0.1.6。v0.1.2 或更早版本需先记录设置，卸载后重新安装。构建会核对已发布证书，缓存丢失时停止，避免静默更换签名。

## Phigros 纯视觉

1. 在主页选择“Phigros · 纯视觉”。无需读取 APK 或导入谱库。
2. 保持无障碍服务已连接，允许悬浮窗和系统录屏，启动“悬浮窗识别 / 确认演奏”。
3. 进入歌曲，悬浮窗检测到稳定的暂停图标和可见判定线后显示开始按钮。无需识别曲名或 EZ/HD/IN/AT。
4. 确认后悬浮窗隐藏，直接跟踪当前画面中的 tap、drag、hold、flick；不再自动暂停、恢复或等待谱面音符对齐。
5. 暂停、退出游戏、截图过期、尺寸变化或无法持续检测判定线时停止本次演奏。再次演奏需从主页重新启动。

识别使用颜色、形状、判定线和连续帧轨迹；分析宽度提高到 960，合并描边、白芯和长按双边框，红色箭头不再要求长矩形。点击时机通过画面运动预测，高速音符可凭两帧穿线证据触发，仍拒绝单帧或静止音符。长按和接触型音符使用无障碍连续手势；同一个音符 ID 不反复点击。录屏目标约 30 帧/秒，实际帧率取决于设备。

这是实验算法，回归测试覆盖合成画面；新版识别率和处理帧率仍需真机验证，不能保证全连或 AP。隐藏判定线、交叉线、特殊皮肤、遮挡、密集音符、高速移动和复杂背景可能无法识别，系统注入与截图延迟也会造成漏打。进入歌曲中途确认不会补打此前音符。默认玩法视口为全屏，有黑边时请在设置中调整。

## Phira 谱面演奏

1. 选择“导入 Phira 谱面包”，通过系统文件选择器导入从 Phira 导出的 PEZ / ZIP，或独立的 PGR / RPE JSON、PEC、PBC。导入成功后切换到 Phira 模式。
2. 在 Phira 安卓版（包名 org.flos.phira）打开对应谱面。请使用 **1 倍速、关闭镜像**；游戏全局偏移须填写在本应用设置中。
3. 悬浮窗匹配导入谱面的曲名和自定义难度，唯一匹配后等待确认。识别不到时，在主页“Phira 曲名识别 / 手动选谱”选择已导入谱面；请在 Phira 打开同一谱面。手选仍须识别到游戏或暂停菜单，悬浮窗显示所选名称并等待确认。多个自动候选不会猜测。
4. 确认后隐藏悬浮窗，确认暂停菜单并点击**正中间的重试键**。右侧继续键会倒退已有进度，不作为谱面起点。
5. 按重试时刻、开场动画延迟和谱面偏移建立时钟，再按谱面发送触控；不做音符对齐。默认起始延迟为上游 Phira 的 700 毫秒动画，可在设置中调整。

支持上游 Phira 的四类谱面格式：PGR JSON v1/v3、RPE JSON、PEC、官方 PBC 二进制。RPE 支持多层事件、29 种缓动、贝塞尔、缓动裁剪、父子线和旋转继承；PBC 保留分层动画与动态音符位置。按 Phira 的判定坐标计算触点，透明度、大小、位置控件和 yOffset 等渲染效果不再阻止导入。谱面包偏移和 aspectRatio / forceAspectRatio 自动计入并保存。缺少名称或难度时以文件名和“未知难度”导入，可手选演奏。

兼容范围以解析器校验为准，尚不能保证任意自定义或未来版本谱面全部可演奏。损坏数据、未知 PBC 布局、事件重叠、循环父线、完全出屏的判定区和超过系统同时触点上限仍会失败。导入限制：单谱 64 MiB、10 万音符、4096 判定线，谱库 64 条；容器最多 2048 条目、解压总量 256 MiB。

未 root 时不能直接读取 Phira 的私有下载目录；请使用导出谱面包导入，不需要上传服务器。导入失败会保留原有谱库，成功导入的谱库可在重启后恢复。原始文件不会被修改。

重试时钟受触控和界面动画延迟影响，需要设备校准；这不是从游戏内部读取到的精确音乐时钟。重试后验证游戏画面会耗时，开头过早的音符可能被跳过。游戏速度、镜像、全局偏移或谱面版本不一致都会使触控不准。

## 控制与工具

- “悬浮窗只识别”不会发送任何游戏触控。
- 演奏时悬浮窗隐藏，通知栏“停止”和音量减键仍可停止。
- 切换前台应用、手势被系统取消、屏幕旋转或坐标越界会停止。
- 主页仍保留 Phigros APK 扫描、Shizuku 读取和 APK 文件解析工具；它们不是纯视觉模式的前置条件。
- 无障碍服务用于触控和前台窗口观察，不提供其他应用私有文件权限。
- 使用 APK 内打包的 OCR 模型，不下载在线谱库。

## 无障碍退出设置后关闭或未连接

先看主页显示的真实系统开关与连接状态；“未连接”不一定表示权限被关闭。可在系统中关闭后重新开启本服务。仅当系统提示“受限制的设置”时，按系统要求在应用详情允许。

如果开关确实自动关闭，可点“无障碍自查 / 复制诊断”查看服务事件。已允许受限设置且无其他自动管理工具时，按以下流程采集更具体的系统线索：

1. 启动 Shizuku，在本应用点“连接 Shizuku”，等待显示已连接。
2. 停止识别/演奏，点“记录无障碍关闭原因（Shizuku）”，阅读范围说明并点“开始并打开设置”。
3. 在打开的系统设置中重新开启本应用服务，然后退出设置回到应用。先不启动演奏。
4. 等待约 30 秒，出现“系统诊断采集结束”后点“无障碍自查 / 复制诊断”，查看内容后复制。

采集只执行固定只读命令：20 秒 logcat 和本应用所属用户的两项 AppOps 前后查询；远程结果最多 48 KiB。仅保留匹配本应用包名/UID 的无障碍与权限系统日志，不记录全部系统日志，不执行 settings put 或修改任何开关。匹配行可能包含其他应用名称或标识，复制前请查看内容。数据仅保存在本机，下次采集覆盖，不会自动上传。

系统可能不输出撤销来源，权限不足、命令不支持、超时或截断会显示在结果中；没有匹配日志不能证明没有系统限制。AppOps 的 allow/default 也不等同于已排除 ECM 或设备管理策略。设置变化记录只表明变更时刻，不能单独确定修改方。


## 历史版本

以下为当时版本的行为，v0.1.7 的演奏流程以本页前述两种模式为准。

## v0.1.5 Alpha 的变化

- 修正自动暂停后不再开始的问题：已确认的歌曲和难度在本次暂停操作中保留，暂停菜单不显示这些文字也可继续；明确识别到冲突曲目或结算仍会停止。
- 根据设备反馈，暂停后的开始按钮默认设为屏幕正中间 `0.5,0.5`，不再要求识别“继续 / Resume”按钮文字。可在“校准暂停键、识别区域与延迟”调整开始按钮坐标和暂停后等待时间。
- 发出暂停操作后默认等待 1000 ms，再核对连续新截图，最多点击一次开始按钮。仍检测到运行画面时继续等待；超过 12 秒停止，不反复点击。
- 点击后必须重新检测到稳定的左上角暂停图标、且暂停菜单文字消失，才从移动音符重新对齐。支持按钮实际作用为继续播放或重新开曲，不把点击时刻当作音乐起点。
- 已手动暂停的入口仍需要识别到暂停菜单，不能仅凭空白画面猜测状态。仅图标的手动暂停菜单识别仍有限制。

## v0.1.4 Alpha 的变化

- 改为悬浮窗显示识别状态、歌曲和难度。识别到后等待你确认开始演奏，确认前不自动点击暂停或游戏控件。
- 确认后隐藏悬浮窗，重新核对游戏画面，再双击左上角暂停键。已处于暂停菜单时直接核对继续按钮。
- 从暂停恢复后丢弃旧截图和旧时钟，以移动音符重新校准时间，再开始演奏；识别或对齐失败就停止。演奏中手动暂停后会重新显示确认窗口，再次确认才恢复并校准。
- 新增“导入 Phigros APK 解析谱面”：通过系统文件选择器选择 APK；拆分安装包可同时选择 base.apk 和资源 APK，在手机上复制和解析，不上传服务器，不需要 Shizuku 读取权限。
- 本机扫描失败会提供导入入口。导入后的谱库可在应用重启后恢复；更换游戏版本后请重新导入同版本安装包。应用会复制安装包并保留当前及上一代副本，请预留存储空间；不会删除所选的原始文件。
- 需要“显示在其他应用上层”权限。只识别模式也显示悬浮窗，但不会发送触摸。

## v0.1.3 Alpha 的变化

- 新增“通过 Shizuku 启用本服务”：用户在应用内确认后，仅提交一次本应用的无障碍启用请求，然后只读核对连接 10 秒。用于测试绕开“从服务详情返回无障碍列表就关闭”的触发路径，尚未在 vivo V2505A / Android 17 上验证效果。
- 读取已有服务列表并追加本服务，保留原有条目与顺序；写入前重复读取、写后核对。发现列表变化、拒绝写入或系统撤销即停止，不自动回滚整个列表或反复开启。
- 系统 Secure 设置没有原子的比较并写入接口，仍存在极小的并发修改窗口；操作期间请勿同时切换其他服务或使用自动管理工具。
- 不修改 AppOps、受限设置或设备管理策略。你仍可在系统设置中随时关闭本服务。
- 修正“系统授权已移除，但服务尚未解绑”时仍显示已连接的问题；未连接时不再自动跳转可能触发关闭的系统页面。

操作：连接 Shizuku 并授权 → 通过 Shizuku 启用本服务 → 仅启用本服务一次 → 留在应用内等待 10 秒核对 → 状态保持已连接后开始演奏。失败时复制诊断；此入口不是已确认的根因修复。

## v0.1.2 Alpha 的变化

- 新增“记录无障碍关闭原因（Shizuku）”：用户主动开始后，限时采集系统中涉及本应用的无障碍/权限日志，并读取本应用的 ACCESS_RESTRICTED_SETTINGS 和 BIND_ACCESSIBILITY_SERVICE AppOps 查询结果。
- 记录本服务启用状态及系统启用条目数量的变化，不保存其他服务名称；增加系统版本、应用 UID、安装来源，提前安装崩溃记录器以覆盖 ContentProvider 初始化。
- 这是诊断更新。目前已知 vivo V2505A / Android 17 上出现过“服务成功连接后正常解绑，系统移除启用状态”，具体撤销方尚未确定。此次更新不宣称已修复自动关闭。

## v0.1.1 Alpha 的变化

- 自动演奏默认先检测左上角暂停图标，连续新截图确认后双击，再在暂停菜单识别曲名/难度并加载谱面。
- 唯一识别“继续 / Resume / Continue”按钮后恢复；丢弃暂停前截图和时钟，从移动音符重新对齐。不会用倒计时静止画面启动触控。
- 可在校准页面修改暂停图标搜索区域、双击间隔，或关闭先暂停功能。默认左上区域为 0,0,0.18,0.24，双击间隔 140ms。
- 改善曲名与难度在同一行、IN15 连写、较长曲名单个 OCR 字符错误等匹配；扩大对齐时间范围，不再只看前20个非长按音符。
- 区分“系统开关已开启但服务未连接”和“系统未开启”，保护无障碍初始窗口读取，增加“无障碍自查 / 复制诊断”、崩溃与连接事件记录。


## 构建

需要 JDK 17、Android SDK 35、Gradle 8.9：

```sh
gradle testDebugUnitTest lintDebug assembleDebug
```

输出：app/build/outputs/apk/debug/app-debug.apk。工程不含二进制 Gradle wrapper，可通过 GitHub Actions 构建。

## 代码结构

- assets/：Phira 本地谱面包解析、Phigros APK / Unity 资源工具、Shizuku 与诊断。
- engine/：谱面时间、判定线坐标与触控事件。
- vision/：OCR、纯视觉音符检测和轨迹跟踪。
- input/：谱面与实时视觉的无障碍多指连续手势。
- capture/：录屏、悬浮窗确认、两种演奏会话。

格式与时间规则参考：[Phira](https://github.com/TeamFlos/phira)、[Phigros_Resource](https://github.com/7aGiven/Phigros_Resource)、[UnityPy](https://github.com/K0lb3/UnityPy)。Shizuku 接口参考 [Shizuku-API](https://github.com/RikkaApps/Shizuku-API)。


</details>






