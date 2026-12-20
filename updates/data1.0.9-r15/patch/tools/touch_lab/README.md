# Touch Lab · 离线触点分析

在 Edge 或 Chrome 打开 `index.html`，保留同目录的脚本、样式、`catalog.js` 和 `data`。也可单独打开 `TouchLab-IX.html` 验证第九章的 8 张 AT。整个过程本地运行，无需联网、授权或启动游戏。

## 复现一次误触

1. 从《Desultory Signals》AT 开始，打开轨迹版本下拉框，选 **1.0.5 · APK 导入缓存**。点选“当前判定异常”中的事件，核对触点、音符编号、横向距离和时间差。
2. 切回 **1.0.6-rc2 · APK 导入缓存**，在“对照版异常”中打开同一事件。勾选“叠加对照”可一起查看旧触点和本版轨迹。
3. 选 **无障碍发送模拟**，查看对应分辨率下手势批次、续接和抬指转成的实点。第九章内置两档分辨率的新版和旧版缓存，以及每档 2、4、8 ms 三组发送轨迹。叠加对照自动使用同分辨率的缓存。点击“第九章测试”使用当前版本和参数重新跑 8 张 AT。手动导入单曲文件时，批量测试切回内置缓存，结果标题会显示所用版本。
4. 点“判定设置”调整采样率、采样相位或偏移。把偏移改为 +110 ms 可模拟整条时间轴落后，再点“恢复默认”和“重新模拟”。“导出报告”提供逐音符 CSV 与包含参数、摘要和事件的 JSON。
5. 查看无障碍发送轨迹时，在事件筛选中选“逐毫秒扫描噪域”。这会逐一核查回调等待和抬指末点。连续触及噪域的采样点合并为一条事件，红圈标出对应位置。扫描结果单独写入 JSON 的 `current.audit`，不会修改按帧判定成绩。可用 `&probe=毫秒数` 直接复查对应时刻。

空格播放或暂停，左右键逐帧，Shift 加左右键逐毫秒，上下键跳转事件。输入时间如 `01:38.148` 或毫秒数 `98148` 可直接定位。输入音符 ID 会切到“全部音符”。页面右上角可切换中英文。

## 什么数据能判断什么问题

| 轨迹 | 来源 | 用途 |
| --- | --- | --- |
| APK 导入缓存 | 签名 APK 的导入逻辑在宿主测试环境生成的设备级 PTG | 核查本机边界、时间偏移、随机漂移和共享触点 |
| 预计算数据 | 谱库的可移植计划 | 比较不同版本的路径。非第九章谱面默认使用这一层 |
| 无障碍发送模拟 | APK 播放器调用模拟的 Android 无障碍服务，记录 TST3 | 核查按下、续接、回调等待和最终抬指。两种分辨率都换算为 1920 × 1080 的分析画布 |
| 导入轨迹 | 当前曲目的 `.ptg`、`.ptg.gz` 或 `.strokes` | 校验文件对应的谱面后重跑。原始 JSON、视频和 PPR 不能在此直接打开 |

- 蓝键和长条头按 DOWN 时刻及移动判定带匹配，同一时刻的触点一对一分配。黄键由有效触点覆盖，红键检查速度及重新起滑，长条检测判定带内的持续覆盖。触点进入噪域后保持失效直到抬起。
- “首 8 ms”记录黄键或红键起手至第 8 毫秒靠近蓝键判定带的几何风险。“抢蓝”记录实际领到蓝键判定的触点。两项数字按黄键/红键排列，连用触点按起手音符归类。只有带来源编号的计划能归因，只有坐标和时间的记录显示“—”。所有成绩均由坐标、时间及判定带计算，来源编号只参与事后分析。
- 章节清单对照[曲目表](https://wikiwiki.jp/phigros/%E6%A5%BD%E6%9B%B2%E4%B8%80%E8%A6%A7)，具体音符与几何位置取自本地 4.1.0.1 数据。普通模式的 Perfect ±80 ms、Good ±160 ms 和蓝键过早 Bad 至 180 ms 参考[判定说明](https://wikiwiki.jp/phigros/howtoplay)。默认模拟使用 120 Hz、相位 0、横向半宽 226.8 px、长条离带容差 50 ms、尾部宽限 80 ms、滑动速度下限 1.10 px/ms、最多 10 指。
- 判定半宽、配对顺序、黄红键窗口、长条容差、滑速、噪域采样及 Android 回调均为可复现实验假设。模型不执行游戏程序，不含音频、设备触控驱动、帧调度或录屏延迟。**AP 只代表本模型所有音符 Perfect，且计划没有省略音符或超限。** 另用逐毫秒扫描核查遮挡，实际成绩以游戏内为准。

## Offline touch diagnostics

Open `index.html` with the adjacent data folder, or use the standalone Chapter IX page in a recent Edge or Chrome. Select **EN**. Start with the 1.0.5 APK cache and inspect a missed note. Switch to the new cache and enable the overlay to see the same time in both runs. **Accessibility output** replays the sender's recorded paths on the chosen virtual display. **Chapter IX** runs all eight AT charts with your current settings. A single custom import applies to its chart only. The batch title identifies the built-in trace set used for a chapter run.

Use the arrow keys for frames, Shift plus left/right for milliseconds and up/down for events. Enter a timestamp or a note ID to jump. Export CSV for individual judgements or JSON for inputs and events. A positive offset delays the contacts. Try +110 ms as a negative control and restore defaults. The two counters show drag/flick values in that order, classified by the first note of each contact. An 8 ms overlap warns about proximity. A tap claim means the model assigned the tap to that contact. Unlabelled stroke captures cannot identify the original intended notes, so both attribution metrics are unavailable.

For recorded strokes, select **1 ms mask audit** to inspect every millisecond, including final UP coordinates. The audit groups consecutive masked samples and exports them under `current.audit` in JSON. Frame judgements stay unchanged. This tool uses an independent timing model and a virtual Android service. It never runs the game. Scores estimate the input behaviour under the stated assumptions. They cannot establish an in-game result.

## 命令行复核 / Reproduce

在已解压的 TouchLab 目录用 Node.js 22 或更高版本运行。无需安装 npm 依赖。下列相对路径采用交付目录的布局。Run these commands from TouchLab with Node.js 22 or newer.

```powershell
node --test engine.test.cjs
node verify.cjs --lab . --report ../recheck/cache-1920 --device ../verification/device-1920 --reference ../verification/baseline-1920 --audit --masks ../verification/masks
node verify.cjs --lab . --report ../recheck/cache-1600 --device ../verification/device-1600 --reference ../verification/baseline-1600 --secondary --audit --masks ../verification/masks
node dispatch.cjs . ../verification/traces-1920 ../recheck/sent-1920.json 12345678 --matrix --audit --csv --embedded --timing
node dispatch.cjs . ../verification/traces-1600 ../recheck/sent-1600.json 12345678 --matrix --audit --csv --embedded --timing
foreach ($w in 1920,1600) {
    foreach ($ms in 4,8) {
        node dispatch.cjs . "../verification/traces-$w/callback-${ms}ms" "../recheck/sent-$w-${ms}ms.json" 12345678 --matrix --audit --csv --embedded --timing
        if ($LASTEXITCODE) { throw "Dispatch check failed" }
    }
}
node verify.cjs --lab . --all --portable --report ../recheck/library --audit
```

要在相同判定参数下与上版比对，把 `--portable --members ../plans/members` 传给新版 `verify.cjs`，`--lab` 指向上版 TouchLab 文件夹。该命令校验谱面指纹、显示区域和设置，`previous` 取上版预计算数据。To compare with an earlier release under the same rules, use the new verifier with `--lab` pointing to the previous TouchLab and `--portable --members ../plans/members` pointing to the new compiled plans.

`verify.cjs` 执行 9 组采样检查、来源编号清除对照和空输入对照。默认按 `chapter9.json` 固定曲目，缺失或错配会报错。`dispatch.cjs` 对每张曲目测试 60、90、120、144、240 Hz 在零相位与半帧相位的 10 种组合，并逐毫秒扫描实际发送路径。TST3 重建按路径弧长插值，回调间隔保持末点。CSV 中的 contact 是本次按下的编号。不同模拟之间用音符 ID 对照。

可选的 `--timing` 以 120 Hz、零相位把整段触点平移 0、±1、±2、±4、±8、±12、±16 毫秒。报告的 `timing` 字段列出各偏移量的首次判定异常与逐毫秒噪域命中。此项独立于正常对齐的采样测试，不自动挑选最佳延迟。页面可用 `#chart=谱面编号&version=sent0&offset=-8&note=音符编号` 复现。谱面编号取自 `chapter9.json` 的 `sha1`，版本 `sent0` 和 `sent1` 分别对应交付示例中的 1920 和 1600 宽度。指定 `offset` 后其余判定参数恢复默认。

Use `--timing` to shift the entire stream by up to 16 ms in either direction at 120 Hz. The independent sensitivity scan reports the first grading error and the first blocked sample at each tested offset. It leaves both the normal matrix and default offset unchanged.

## 从源码生成 / Build from source

在仓库 `updates/data1.0.9-r15` 运行。使用本项目的构建工具、JDK、Python 3.11+、NumPy 和 Node.js。以下示例假设 `raw.zip` 是含 `swordalt-catalog.json` 的原始谱库，`v5` 目录保留 1.0.5 的索引、分片与完整包，签名文件和 1.0.5 APK 由构建者提供。源码包不含密钥或游戏资源。Run from the patch root with your own chart files, the previous v5 release and signing material.

```powershell
$lab = 'patch/tools/touch_lab'
$pack = 'v5/Phigros_Touch_Plans_4.1.0.1_v5.zip'
python patch/tools/build_cloud_plans.py raw.zip --source-base upload/baseline-r15.apk --work plans --members-only --jobs 2 --heap 640m
python patch/build_release.py upload/baseline-r15.apk --key signing.pk8 --cert signing.x509.pem --cloud-dir v5 --plan-work plans --output candidate.apk
python patch/tests/run_release.py candidate.apk $pack --previous previous.apk --plan-work plans --device-tracks d1920 --reference-tracks d105 --dispatch-tracks s1920 --callback-ms 2 4 8
python patch/tests/run_release.py candidate.apk $pack --previous previous.apk --plan-work plans --display 1600 900 240 --device-tracks d1600 --reference-tracks d105-1600 --dispatch-tracks s1600 --callback-ms 2 4 8
python "$lab/prepare.py" --archive raw.zip --v5 $pack --plan-work plans --work review --chapter-only
python "$lab/pack.py" --archive raw.zip --models review/models --previous review/previous --plans plans/members --device d1920 --reference d105 --second-device d1600 --second-reference d105-1600 --traces s1920 s1600 s1920/callback-4ms s1600/callback-4ms s1920/callback-8ms s1600/callback-8ms --out lab --partial --inline-chapter ../TouchLab-IX.html
node lab/verify.cjs --lab lab --device d1920 --reference d105 --report cache --masks review/masks --audit
node lab/dispatch.cjs lab s1920 results.json 12345678 --matrix --audit --csv
```

去掉 `--chapter-only` 和 `--partial` 可构建整库。使用新的工作目录重建不同版本，确认构建完成后再打开页面或开始复测。上例的 4、8 毫秒记录保存在 `s1920/callback-4ms`、`s1920/callback-8ms` 及另一分辨率的对应目录。页面的 `sent0` 到 `sent5` 按 `--traces` 的传入顺序编号。For a full catalog omit both options. Use fresh folders for new compiler revisions and wait for a complete build before replaying. The six streams appear under the corresponding display and callback time. Use `--embedded` to check each recording against the one included in the page.

单张本地谱面也可单独制作分析页。For a supported local JSON chart, use the following commands after compiling the planner.

```powershell
python "$lab/prepare.py" --json my-chart.json --plan-work plans --work local
python "$lab/pack.py" --title "Local chart" --difficulty AT --models local/models --plans local/models --out local/page --inline ../chart.html
```

### 核对 Phira 导入后的触点 / Check an imported Phira chart

使用一份本地 PEZ 调用测速工具，在 `--export` 指定的目录可以找到同名的规范化 JSON 和设备 PTG。下例自动选择这一对文件。单曲页面默认显示 APK 导入缓存，版本菜单还可以查看重新规划的轨迹。导出目录包含本地谱面，请自行保管。The optional export contains local chart data. For a single PEZ the following commands load the saved device cache on first open. Use the version menu to inspect the corresponding portable plan.

```powershell
python patch/tests/benchmark_pez.py candidate.apk song.pez --rounds 1 --warmup 0 --export exported
$source = Get-ChildItem -LiteralPath exported/current -Filter '*.json' | Select-Object -First 1
$track = [System.IO.Path]::ChangeExtension($source.FullName, '.ptg')
python "$lab/prepare.py" --json $source.FullName --plan-work plans --work local-import
python "$lab/pack.py" --title "Local chart" --difficulty AT --models local-import/models --plans local-import/models --local-cache $track --out local-import/page --inline ../saved-chart.html
node "$lab/verify.cjs" --lab local-import/page --all --audit --report local-import/results
```

### 密集红键复查 / Rapid flicks

用 `--chart` 指定目录中的谱面编号。`--phases 8` 在每档刷新率的一帧内均匀取 8 个起点，合计 40 组，适合复查短回拉以及滑动开始时间。下例选取《DevIAtiOn (short ver.)》IN。对于上一节的 PEZ 单曲页面，把 `--lab` 改为 `local-import/page`，把谱面编号改为 `local`，去掉 `--portable` 即可使用设备缓存。

With `--chart` select a catalog ID. With `--phases 8` test eight evenly spaced sample phases at each of 60, 90, 120, 144 and 240 Hz. To test an exported PEZ use `--lab local-import/page --chart local` without `--portable`.

```powershell
node verify.cjs --lab . --chart d6d517664ee7a687226dd6a0aaba1942f344a81d --portable --phases 8 --audit --report ../recheck/dense
```

### 红键窗口复查 / Flick timing stress test

将待测谱面在 `catalog.js` 里的 ID 保存成 JSON 数组。比如在本地验收包根目录执行下面的命令，可以用 40 毫秒的对称红键窗口复测 30 张谱面。默认窗口仍为 80 毫秒。结果属于离线模拟，不代表官方判定参数。

Save distinct IDs from the catalog as a JSON array. From the verification bundle, run the following command to retest the selected charts with a narrower ±40 ms flick window. The default remains ±80 ms. These are simulation parameters. The command writes a separate report and one CSV per chart.

```sh
node TouchLab/verify.cjs --lab TouchLab --portable --chart-list verification/red-matrix-ids.json --flick-window 40 --phases 8 --audit --report check-40ms
```
