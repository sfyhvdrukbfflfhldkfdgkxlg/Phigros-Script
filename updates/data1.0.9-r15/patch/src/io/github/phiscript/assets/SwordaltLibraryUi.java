package io.github.phiscript.assets;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.Gravity;
import android.widget.*;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.root.RootPanel;
import io.github.phiscript.root.UiDesign;
import org.json.*;
import java.io.*;
import java.util.*;

/** Separate original-chart source with solid-card catalog stats, recycled search browser, and offline-package imports. */
public final class SwordaltLibraryUi {
    private static final int PICK_PACK = 42372;
    private static final int PICK_FEIJIPAN_PACK = 42373;
    private static final int PICK_OFFLINE_TOUCHES = 42374;

    private SwordaltLibraryUi() {}

    public static void open(Activity a) {
        if (RootPanel.blocked(a)) return;
        try {
            JSONObject catalog = SwordaltSource.saved(a);
            JSONArray entries = catalog.getJSONArray("entries");
            int noise = 0, visible = 0;
            for (int i = 0; i < entries.length(); i++) {
                JSONObject e = entries.getJSONObject(i);
                if (e.optInt("noiseCount", 0) > 0) noise++;
                if (e.optBoolean("siteVisible", true)) visible++;
            }
            String version = catalog.optString("version", "—");
            String headingText = String.format(Locale.ROOT, UiDesign.words(
                    "Swordalt 谱库与噪域\n版本 %s · %d 张（网站列出 %d 张）\n已知含噪域 %d 张",
                    "Swordalt charts and noise areas\nVersion %s · %d charts (%d listed online)\n%d charts with known noise areas"),
                    version, entries.length(), visible, noise);

            UiDesign.Palette p = UiDesign.palette(a);
            LinearLayout body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(UiDesign.dp(a, 18), UiDesign.dp(a, 10), UiDesign.dp(a, 18), UiDesign.dp(a, 8));

            // Live solid-card catalog version & noise statistics header.
            LinearLayout statsCard = UiDesign.sectionCard(a, UiDesign.words("谱库目录统计", "CATALOG OVERVIEW"));
            LinearLayout pills = new LinearLayout(a);
            pills.setGravity(Gravity.CENTER_VERTICAL);
            TextView verPill = UiDesign.pill(a, "v" + version, UiDesign.TONE_ACCENT);
            pills.addView(verPill, new LinearLayout.LayoutParams(-2, -2));
            TextView noisePill = UiDesign.pill(a,
                    String.format(Locale.ROOT, UiDesign.words("噪域 %d 张", "%d noise"), noise),
                    noise > 0 ? UiDesign.TONE_WARNING : UiDesign.TONE_NEUTRAL);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
            np.setMarginStart(UiDesign.dp(a, 8));
            pills.addView(noisePill, np);
            statsCard.addView(pills, UiDesign.space(a, -1, -2, 8));
            statsCard.addView(UiDesign.text(a,
                    String.format(Locale.ROOT, UiDesign.words(
                            "共 %d 张谱面（网站列出 %d 张）",
                            "%d total charts (%d listed online)"), entries.length(), visible),
                    12, p.inkSecondary, false), UiDesign.space(a, -1, -2, 6));
            body.addView(statsCard, new LinearLayout.LayoutParams(-1, -2));

            ScrollView scroll = new ScrollView(a);
            scroll.addView(body);
            AlertDialog dialog = UiDesign.dialog(a, UiDesign.words("Swordalt 谱库", "Swordalt library"))
                    .setView(scroll)
                    .setNegativeButton(UiDesign.words("关闭", "Close"), null)
                    .create();

            LinearLayout actions = UiDesign.sectionCard(a, UiDesign.words("目录与下载", "ACTIONS"));
            actions.addView(UiDesign.row(a, UiDesign.CHECK,
                    UiDesign.words("启用 Swordalt 谱库", "Use the Swordalt library"),
                    UiDesign.words("将 Phigros 识别与读谱源切换为 Swordalt 原谱", "Switch Phigros playback source to Swordalt charts"),
                    () -> {
                        dialog.dismiss();
                        ExternalCharts.useSwordalt(a);
                    }), UiDesign.space(a, -1, -2, 6));
            actions.addView(UiDesign.divider(a));
            actions.addView(UiDesign.row(a, UiDesign.SEARCH,
                    UiDesign.words("选择谱面 · 下载并准备触点", "Choose, download and prepare a chart"),
                    UiDesign.words("实时筛选曲名、曲师、难度与噪域信息", "Live filter by title, composer, difficulty and noise"),
                    () -> {
                        dialog.dismiss();
                        browseCatalog(a, catalog);
                    }), new LinearLayout.LayoutParams(-1, -2));
            actions.addView(UiDesign.divider(a));
            actions.addView(UiDesign.row(a, UiDesign.UPDATE,
                    UiDesign.words("更新联网目录（原谱）", "Update online chart catalog"),
                    UiDesign.words("从线上同步最新曲目列表与校验信息", "Sync latest online song index and hashes"),
                    () -> {
                        dialog.dismiss();
                        ExternalCharts.swordaltWork(a,
                                UiDesign.words("更新 Swordalt 目录", "Update Swordalt catalog"),
                                cancel -> ExternalCharts.fromSwordaltCatalog(a, SwordaltSource.refresh(a, cancel)));
                    }), new LinearLayout.LayoutParams(-1, -2));
            actions.addView(UiDesign.divider(a));
            actions.addView(UiDesign.row(a, UiDesign.IMPORT,
                    UiDesign.words("导入离线 ZIP · 按曲准备触点", "Import an offline ZIP and prepare charts individually"),
                    UiDesign.words("从本机选择完整的原谱离线压缩包", "Select a local full original-chart ZIP archive"),
                    () -> {
                        dialog.dismiss();
                        pickPack(a, PICK_PACK);
                    }), new LinearLayout.LayoutParams(-1, -2));
            actions.addView(UiDesign.divider(a));
            actions.addView(UiDesign.row(a, UiDesign.INFO,
                    UiDesign.words("谱库版本与统计", "Library version and statistics"),
                    null,
                    () -> {
                        dialog.dismiss();
                        ExternalCharts.message(a, UiDesign.words("谱库信息", "Library information"), headingText);
                    }), new LinearLayout.LayoutParams(-1, -2));
            body.addView(actions, UiDesign.space(a, -1, -2, 12));

            UiDesign.show(dialog);
        } catch (Exception e) {
            ExternalCharts.message(a, UiDesign.words("原谱目录不可用", "Chart catalog unavailable"), e.getMessage());
        }
    }

    private static long touchPackBytes(Context a) {
        try {
            return CloudPlanSource.receipt(a).optLong("packBytes", 0L);
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static String touchPackName(Context a) {
        try {
            String name = CloudPlanSource.receipt(a).optString("packName", "");
            if (!name.isEmpty()) return name;
        } catch (Exception ignored) {}
        return OfflineCloudPlans.NAME;
    }

    private static String formatMiB(long bytes) {
        return String.format(Locale.ROOT, "%.1f MiB", bytes / 1048576.0);
    }

    public static void openFeijipan(Activity a) {
        if (RootPanel.blocked(a)) return;
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiDesign.dp(a, 18), UiDesign.dp(a, 10), UiDesign.dp(a, 18), UiDesign.dp(a, 8));

        ScrollView scroll = new ScrollView(a);
        scroll.addView(body);
        AlertDialog dialog = UiDesign.dialog(a, UiDesign.words("小飞机网盘 · 离线谱库", "Feijipan · Offline chart library"))
                .setView(scroll)
                .setNegativeButton(UiDesign.words("关闭", "Close"), null)
                .create();

        long packBytes = touchPackBytes(a);
        String touchSubtitle = packBytes > 0
                ? String.format(Locale.ROOT, UiDesign.words(
                        "%s · 校验安装后可离线识别与打谱",
                        "%s · Verify and install for offline recognition & playback"), formatMiB(packBytes))
                : UiDesign.words(
                        "校验安装后即可离线识别曲目、读取时间轴和触点",
                        "Verify and install for offline recognition, timeline and touch playback");
        String rawSubtitle = String.format(Locale.ROOT, UiDesign.words(
                "%s · 导入完整原谱后按曲准备触点",
                "%s · Import original charts and prepare touches per song"), formatMiB(FeijipanOfflinePack.SIZE));

        LinearLayout options = UiDesign.sectionCard(a, UiDesign.words("离线整包类型", "OFFLINE PACKAGES"));
        options.addView(UiDesign.row(a, UiDesign.SPARK,
                UiDesign.words("预计算触点包 · 离线演奏（推荐）", "Prepared touch pack · Offline playback (recommended)"),
                touchSubtitle,
                () -> {
                    dialog.dismiss();
                    openFeijipanPack(a, true);
                }), UiDesign.space(a, -1, -2, 6));
        options.addView(UiDesign.divider(a));
        options.addView(UiDesign.row(a, UiDesign.IMPORT,
                UiDesign.words("原谱 ZIP · 按曲准备触点", "Original chart ZIP · Prepare touches per song"),
                rawSubtitle,
                () -> {
                    dialog.dismiss();
                    openFeijipanPack(a, false);
                }), new LinearLayout.LayoutParams(-1, -2));
        body.addView(options, new LinearLayout.LayoutParams(-1, -2));

        UiDesign.show(dialog);
    }

    private static void openFeijipanPack(Activity a, boolean touches) {
        String shareUrl = touches ? OfflineCloudPlans.packShareUrl(a) : FeijipanOfflinePack.SHARE_URL;
        String name = touches ? touchPackName(a) : FeijipanOfflinePack.NAME;
        long packBytes = touches ? touchPackBytes(a) : FeijipanOfflinePack.SIZE;
        String instructions;
        if (touches) {
            instructions = packBytes > 0
                    ? String.format(Locale.ROOT, UiDesign.words(
                            "打开分享页下载预计算触点 ZIP（%s）。网盘可能要求使用官方客户端。回到此处选择 ZIP，校验安装后即可离线识别曲目、读取时间轴和触点。",
                            "Open the share page to download the prepared touch ZIP (%s). You may need the official Feijipan app. Return here to select, verify and install it. Song recognition and touch playback then work offline."),
                            formatMiB(packBytes))
                    : UiDesign.words(
                            "打开分享页下载预计算触点 ZIP。网盘可能要求使用官方客户端。回到此处选择 ZIP，校验安装后即可离线识别曲目、读取时间轴和触点。",
                            "Open the share page to download the prepared touch ZIP. You may need the official Feijipan app. Return here to select, verify and install it. Song recognition and touch playback then work offline.");
        } else {
            instructions = String.format(Locale.ROOT, UiDesign.words(
                    "打开分享页，通过小飞机网盘下载完整原谱 ZIP（%s）。网盘可能要求使用官方客户端。下载完成后回到此处，选择 ZIP 校验并导入，触点可按曲准备。",
                    "Open the share page and download the complete original chart ZIP (%s) from Feijipan. You may need the official Feijipan app. Return here to select, verify and import the ZIP, then prepare touch coordinates per song."),
                    formatMiB(FeijipanOfflinePack.SIZE));
        }

        UiDesign.Palette p = UiDesign.palette(a);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiDesign.dp(a, 20), UiDesign.dp(a, 10), UiDesign.dp(a, 20), UiDesign.dp(a, 8));
        body.addView(UiDesign.stateBanner(a, UiDesign.TONE_ACCENT, name, instructions), new LinearLayout.LayoutParams(-1, -2));
        body.addView(UiDesign.text(a, shareUrl, 12, p.inkSecondary, false), UiDesign.space(a, -1, -2, 8));

        AlertDialog dialog = UiDesign.dialog(a,
                        touches ? UiDesign.words("预计算触点包", "Prepared touch pack") : UiDesign.words("原谱 ZIP", "Original chart ZIP"))
                .setView(body)
                .setPositiveButton(UiDesign.words("打开分享页", "Open share page"), null)
                .setNeutralButton(UiDesign.words("选择已下载 ZIP", "Choose downloaded ZIP"),
                        (d, w) -> pickPack(a, touches ? PICK_OFFLINE_TOUCHES : PICK_FEIJIPAN_PACK))
                .setNegativeButton(UiDesign.words("关闭", "Close"), null)
                .create();
        UiDesign.show(dialog);
        // Keep both steps available when the browser returns to this activity.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(shareUrl)).addCategory(Intent.CATEGORY_BROWSABLE));
            } catch (ActivityNotFoundException | SecurityException failure) {
                UiDesign.show(UiDesign.dialog(a, UiDesign.words("无法打开分享页", "Could not open the share page"))
                        .setMessage(shareUrl)
                        .setPositiveButton(UiDesign.words("复制链接", "Copy link"), (d, w) -> {
                            android.content.ClipboardManager clipboard =
                                    (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (clipboard != null) {
                                clipboard.setPrimaryClip(ClipData.newPlainText("Feijipan", shareUrl));
                                if (android.os.Build.VERSION.SDK_INT < 33) {
                                    Toast.makeText(a, UiDesign.words("链接已复制", "Link copied"), Toast.LENGTH_SHORT).show();
                                }
                            }
                        })
                        .setNegativeButton(UiDesign.words("关闭", "Close"), null)
                        .create());
            }
        });
    }

    static boolean openPublishedFeijipan(Activity a, java.net.URI link) {
        String address = publishedFeijipanShare(link);
        if (address == null) return false;
        if (FeijipanSource.PLAN_SHARE_URL.equals(address)) {
            ExternalCharts.useFeijipan(a, address);
            return true;
        }
        openFeijipanPack(a, OfflineCloudPlans.SHARE_URL.equals(address));
        return true;
    }

    static String publishedFeijipanShare(java.net.URI link) {
        if (!"https".equalsIgnoreCase(link.getScheme()) || !"share.feijipan.com".equalsIgnoreCase(link.getHost())
                || link.getUserInfo() != null || (link.getPort() != -1 && link.getPort() != 443)) return null;
        String path = link.getPath();
        if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        if (("/s/" + FeijipanSource.PLAN_SHARE).equals(path)) return FeijipanSource.PLAN_SHARE_URL;
        if (java.net.URI.create(OfflineCloudPlans.SHARE_URL).getPath().equals(path)) return OfflineCloudPlans.SHARE_URL;
        if (java.net.URI.create(FeijipanOfflinePack.SHARE_URL).getPath().equals(path)) return FeijipanOfflinePack.SHARE_URL;
        return null;
    }

    private static void pickPack(Activity a, int request) {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try {
            a.startActivityForResult(pick, request);
        } catch (ActivityNotFoundException | SecurityException failure) {
            ExternalCharts.message(a, UiDesign.words("无法选择 ZIP", "Could not select a ZIP"),
                    UiDesign.words("请启用系统文件选择器后重试。", "Enable the system file picker and try again."));
        }
    }

    /** High-density ViewHolder-recycled Swordalt browser (1,000+ entries) with live search and noise badges. */
    private static void browseCatalog(Activity a, JSONObject catalog) {
        try {
            JSONArray list = catalog.getJSONArray("entries");
            List<JSONObject> entries = new ArrayList<>(list.length());
            List<UiDesign.ListItem> items = new ArrayList<>(list.length());
            for (int i = 0; i < list.length(); i++) {
                JSONObject e = list.getJSONObject(i);
                String title = e.getString("title");
                String difficulty = e.getString("difficulty");
                String level = e.optString("level", "?");
                String composer = e.optString("composer", "");
                int noiseCount = e.optInt("noiseCount", -1);
                boolean alt = !e.optBoolean("siteVisible", true);

                String subtitle = composer;
                if (alt) {
                    subtitle = subtitle.isEmpty()
                            ? UiDesign.words("额外变体", "Alternate chart")
                            : subtitle + UiDesign.words(" · 额外变体", " · Alternate chart");
                }
                String tag = noiseCount > 0
                        ? UiDesign.words("噪域 ", "Noise ") + noiseCount
                        : (noiseCount < 0 ? UiDesign.words("噪域待读", "Noise ?") : "");
                int tagTone = noiseCount > 0 ? UiDesign.TONE_WARNING : UiDesign.TONE_NEUTRAL;
                String badge = difficulty + " " + level;
                String searchKey = title + " " + difficulty + " " + level + " " + composer + " " + e.optString("path", "");

                entries.add(e);
                items.add(new UiDesign.ListItem(
                        title, subtitle, badge, UiDesign.difficultyTone(difficulty),
                        tag, tagTone, searchKey));
            }
            if (entries.isEmpty()) {
                ExternalCharts.message(a, UiDesign.words("没有匹配曲目", "No matching charts"),
                        UiDesign.words("目录为空，请尝试更新联网目录。", "The catalog is empty. Try updating the online catalog."));
                return;
            }
            UiDesign.showItemPicker(a,
                    String.format(Locale.ROOT, UiDesign.words("选择谱面（%d）", "Choose a chart (%d)"), entries.size()),
                    UiDesign.words("点击曲目下载原谱并预计算触点", "Tap a chart to download and prepare touch points"),
                    items, true,
                    UiDesign.words("曲名 / 曲师 / 难度…", "Song title / Composer / Difficulty…"),
                    UiDesign.words("请使用部分曲名或曲师重新查找。", "Try part of the song title or composer name."),
                    index -> {
                        JSONObject selected = entries.get(index);
                        confirmChartDownload(a, catalog, selected);
                    });
        } catch (Exception e) {
            ExternalCharts.message(a, UiDesign.words("无法选取谱面", "Unable to select chart"), e.getMessage());
        }
    }

    private static void confirmChartDownload(Activity a, JSONObject catalog, JSONObject selected) {
        try {
            String title = selected.getString("title");
            String diff = selected.getString("difficulty");
            String level = selected.optString("level", "?");
            String composer = selected.optString("composer", "");
            int noiseCount = selected.optInt("noiseCount", -1);

            UiDesign.Palette p = UiDesign.palette(a);
            LinearLayout body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(UiDesign.dp(a, 20), UiDesign.dp(a, 10), UiDesign.dp(a, 20), UiDesign.dp(a, 8));

            LinearLayout detail = UiDesign.sectionCard(a, UiDesign.words("谱面详情", "CHART DETAILS"));
            detail.addView(UiDesign.heading(a, title, 18), UiDesign.space(a, -1, -2, 6));
            if (!composer.isEmpty()) {
                detail.addView(UiDesign.text(a, composer, 13, p.inkSecondary, false), UiDesign.space(a, -1, -2, 3));
            }
            LinearLayout badges = new LinearLayout(a);
            badges.setGravity(Gravity.CENTER_VERTICAL);
            badges.addView(UiDesign.pill(a, diff + " · Lv." + level, UiDesign.difficultyTone(diff)),
                    new LinearLayout.LayoutParams(-2, -2));
            if (noiseCount > 0) {
                TextView np = UiDesign.pill(a,
                        UiDesign.words("含噪域 ", "Noise areas: ") + noiseCount, UiDesign.TONE_WARNING);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.setMarginStart(UiDesign.dp(a, 8));
                badges.addView(np, lp);
            }
            detail.addView(badges, UiDesign.space(a, -1, -2, 10));
            body.addView(detail, new LinearLayout.LayoutParams(-1, -2));

            UiDesign.show(UiDesign.dialog(a, UiDesign.words("下载并准备谱面", "Download and prepare chart"))
                    .setView(body)
                    .setNegativeButton(UiDesign.words("取消", "Cancel"), null)
                    .setPositiveButton(UiDesign.words("下载并准备", "Download & prepare"), (d, w) ->
                            ExternalCharts.swordaltWork(a, UiDesign.words("下载并准备谱面", "Download and prepare chart"), cancel -> {
                                SwordaltSource.loadChart(a, catalog, selected, cancel);
                                SwordaltSource.saveCatalog(a, catalog);
                                return ExternalCharts.fromSwordaltCatalog(a, catalog);
                            }))
                    .create());
        } catch (Exception e) {
            ExternalCharts.message(a, UiDesign.words("无法选取谱面", "Unable to select chart"), e.getMessage());
        }
    }

    public static boolean result(Activity a, int request, int result, Intent data) {
        if (request != PICK_PACK && request != PICK_FEIJIPAN_PACK && request != PICK_OFFLINE_TOUCHES) return false;
        if (result != Activity.RESULT_OK || data == null || data.getData() == null) return true;
        Uri uri = data.getData();
        if (request == PICK_OFFLINE_TOUCHES) {
            ExternalCharts.installOfflineTouches(a, uri);
            return true;
        }
        if (request == PICK_FEIJIPAN_PACK) {
            ExternalCharts.swordaltWork(a, UiDesign.words("校验并导入离线谱库", "Verify and import offline charts"), cancel -> {
                RuntimeState.INSTANCE.log(UiDesign.words("正在校验整个 ZIP 的 SHA-256…", "Checking the SHA-256 of the complete ZIP…"));
                JSONObject catalog = FeijipanOfflinePack.install(a, uri, cancel);
                RuntimeState.INSTANCE.log(UiDesign.words("离线谱面已保存。请在预计算触点中选择要演奏的曲目。",
                        "Offline charts saved. Use Prepare touches for the songs you plan to play."));
                return ExternalCharts.fromSwordaltCatalog(a, catalog);
            });
            return true;
        }
        ExternalCharts.swordaltWork(a, UiDesign.words("导入 Swordalt 离线谱库", "Import Swordalt offline library"), cancel -> {
            InputStream stream = a.getContentResolver().openInputStream(uri);
            if (stream == null) throw new IOException(UiDesign.words("无法读取离线包", "Unable to read the offline ZIP"));
            ChartLibrary library = ExternalCharts.fromSwordaltCatalog(a, SwordaltSource.importPack(a, stream, cancel));
            RuntimeState.INSTANCE.log(UiDesign.words("离线谱面已保存。请在预计算触点中选择要演奏的曲目。",
                    "Offline charts saved. Use Prepare touches for the songs you plan to play."));
            return library;
        });
        return true;
    }
}
