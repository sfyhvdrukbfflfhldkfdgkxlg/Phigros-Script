package io.github.phiscript.root;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.assets.ChartLibrary;
import io.github.phiscript.assets.ChartLocation;
import io.github.phiscript.assets.ExternalCharts;
import io.github.phiscript.assets.PhiraEntry;
import io.github.phiscript.assets.PhiraLibrary;
import io.github.phiscript.input.PreparedChartStore;
import io.github.phiscript.input.PreparedTrajectory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Solid-card hub and non-blocking progress controller for touch trajectory pre-computation. */
public final class PreparedChartsUi {
    private static final AtomicBoolean busy = new AtomicBoolean();

    public static boolean isBusy() {
        return busy.get();
    }

    private PreparedChartsUi() {}

    public static void open(Activity a) {
        if (RootPanel.blocked(a)) return;
        UiDesign.Palette p = UiDesign.palette(a);

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiDesign.dp(a, 18), UiDesign.dp(a, 10), UiDesign.dp(a, 18), UiDesign.dp(a, 8));

        // Live cache summary card with skeleton placeholder while async disk scan completes.
        LinearLayout summaryCard = UiDesign.sectionCard(a,
                String.format(Locale.ROOT, UiDesign.words("触点缓存状态 · 格式 v%d", "TOUCH CACHE · FORMAT v%d"),
                        PreparedTrajectory.VERSION));
        LinearLayout statRow = new LinearLayout(a);
        statRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView cachePill = UiDesign.pill(a, UiDesign.words("正在读取触点缓存…", "Reading saved coordinates…"),
                UiDesign.TONE_NEUTRAL);
        cachePill.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        statRow.addView(cachePill, new LinearLayout.LayoutParams(-2, -2));
        View skeletonBar = UiDesign.skeleton(a, 64, 10);
        LinearLayout.LayoutParams skLp = new LinearLayout.LayoutParams(UiDesign.dp(a, 64), UiDesign.dp(a, 10));
        skLp.setMarginStart(UiDesign.dp(a, 10));
        statRow.addView(skeletonBar, skLp);
        summaryCard.addView(statRow, UiDesign.space(a, -1, -2, 8));

        String help = UiDesign.words(
                "导入或下载时计算落点。更改触控参数、手势算法或屏幕范围后，请在演奏前重新准备谱面。",
                "Importing or downloading prepares touch coordinates. Prepare them again after changing touch settings, planner updates, or play area.");
        summaryCard.addView(UiDesign.text(a, help, 12, p.inkSecondary, false), UiDesign.space(a, -1, -2, 8));
        body.addView(summaryCard, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(a);
        scroll.addView(body);
        AlertDialog dialog = UiDesign.dialog(a, tr("预计算触点"))
                .setView(scroll)
                .setNegativeButton(UiDesign.words("关闭", "Close"), null)
                .create();

        LinearLayout actions = UiDesign.sectionCard(a, UiDesign.words("选择预计算范围", "PREPARE SCOPE"));
        actions.addView(UiDesign.row(a, UiDesign.LIBRARY,
                UiDesign.words("准备 Phigros 谱面", "Prepare a Phigros chart"),
                UiDesign.words("搜索并选择单曲与难度", "Search and choose a song and difficulty"),
                () -> {
                    dialog.dismiss();
                    RootPanel.choosePreparation(a);
                }), UiDesign.space(a, -1, -2, 6));
        actions.addView(UiDesign.divider(a));
        actions.addView(UiDesign.row(a, UiDesign.LIBRARY,
                UiDesign.words("准备 Phira / Pro 谱面", "Prepare a Phira / Pro chart"),
                UiDesign.words("从已导入的歌曲和难度中选择", "Choose from imported songs and difficulties"),
                () -> {
                    dialog.dismiss();
                    choosePhira(a);
                }), new LinearLayout.LayoutParams(-1, -2));
        actions.addView(UiDesign.divider(a));
        actions.addView(UiDesign.row(a, UiDesign.IMPORT,
                UiDesign.words("准备已导入谱面", "Prepare imported charts"),
                UiDesign.words("批量重新计算本地谱面和已缓存的下载", "Batch recalculate local charts and cached downloads"),
                () -> {
                    dialog.dismiss();
                    start(a, null, null, null);
                }), new LinearLayout.LayoutParams(-1, -2));
        body.addView(actions, UiDesign.space(a, -1, -2, 12));

        UiDesign.show(dialog);
        new Thread(() -> {
            String value;
            int tone;
            try {
                long[] main = PreparedChartStore.statistics(a);
                long[] local = PreparedChartStore.statistics(ExternalCharts.localStorage(a));
                long count = main[0] + local[0];
                String format = UiDesign.words("已缓存 %d 份轨迹 · %.1f MiB", "Saved trajectories: %d · %.1f MiB");
                value = String.format(Locale.getDefault(), format, count, (main[1] + local[1]) / 1048576.0);
                tone = count > 0 ? UiDesign.TONE_SUCCESS : UiDesign.TONE_NEUTRAL;
            } catch (Exception e) {
                value = tr("无法读取触点缓存");
                tone = UiDesign.TONE_DANGER;
            }
            final String result = value;
            final int finalTone = tone;
            a.runOnUiThread(() -> {
                if (RootPanel.alive(a) && dialog.isShowing()) {
                    UiMotion.stopPulse(skeletonBar);
                    skeletonBar.setVisibility(View.GONE);
                    UiMotion.state(cachePill, result);
                    UiDesign.stylePill(cachePill, finalTone);
                }
            });
        }, "phi-prepare-statistics").start();
    }

    private static void choosePhira(Activity a) {
        if (RootPanel.blocked(a)) return;
        try {
            PhiraLibrary library = PhiraLibrary.Companion.restore(a);
            if (library == null || library.getEntries().isEmpty()) {
                RootPanel.message(a, tr("预计算触点"),
                        UiDesign.words("请先导入 Phira 谱面。", "Import a Phira chart first."));
                return;
            }
            List<PhiraEntry> entries = library.getEntries();
            List<UiDesign.ListItem> items = new ArrayList<>(entries.size());
            for (PhiraEntry e : entries) {
                items.add(new UiDesign.ListItem(
                        e.getTitle(),
                        e.getId(),
                        e.getLevel(),
                        UiDesign.difficultyTone(e.getLevel()),
                        null, UiDesign.TONE_NEUTRAL,
                        e.getTitle() + " " + e.getLevel() + " " + e.getId()));
            }
            UiDesign.showItemPicker(a,
                    UiDesign.words("选择 Phira / Pro 谱面", "Select a Phira / Pro chart"),
                    UiDesign.words("选择需要重新预计算触点的已导入谱面", "Choose an imported chart to prepare touch points"),
                    items, true,
                    UiDesign.words("按曲名或难度筛选…", "Filter by title or difficulty…"),
                    UiDesign.words("没有匹配的已导入谱面。", "No matching imported charts."),
                    index -> {
                        PhiraEntry chosen = entries.get(index);
                        start(a, null, null, chosen.getTitle() + " / " + chosen.getLevel(), library, chosen);
                    });
        } catch (Exception failure) {
            RootPanel.message(a, tr("无法读取本机谱库"), String.valueOf(failure.getMessage()));
        }
    }

    static void start(Activity a, ChartLibrary selectedLibrary, ChartLocation selected, String label) {
        start(a, selectedLibrary, selected, label, null, null);
    }

    private static void start(Activity a, ChartLibrary selectedLibrary, ChartLocation selected,
                              String label, PhiraLibrary phira, PhiraEntry imported) {
        start(a, selectedLibrary, selected, label, phira, imported, null);
    }

    static void course(Activity a, ChartLibrary library, ChartLocation[] picks) {
        start(a, library, null, UiDesign.words("检查课题触点…", "Checking course touches…"), null, null, picks);
    }

    private static void start(Activity a, ChartLibrary selectedLibrary, ChartLocation selected,
                              String label, PhiraLibrary phira, PhiraEntry imported, ChartLocation[] course) {
        if (RootPanel.blocked(a) || !busy.compareAndSet(false, true)) return;
        AtomicBoolean stop = new AtomicBoolean();
        TextView[] statusView = new TextView[1];
        LinearLayout content = UiDesign.progressContent(a,
                label == null ? UiDesign.words("正在读取本地谱库…", "Reading local libraries…") : label,
                statusView);
        AlertDialog dialog = UiDesign.dialog(a, tr("预计算触点"))
                .setCancelable(false)
                .setView(content)
                .setNegativeButton(tr("取消"), null)
                .create();
        UiDesign.show(dialog);
        Button cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        cancel.setOnClickListener(v -> {
            stop.set(true);
            PhiraImportControl.cancel();
            cancel.setEnabled(false);
            UiMotion.state(statusView[0],
                    UiDesign.words("正在取消，已保存的谱面会保留。", "Cancelling. Your saved charts will be kept."));
        });
        new Thread(() -> {
            String result;
            try (PhiraImportControl.Session session = PhiraImportControl.begin()) {
                if (stop.get() || RuntimeState.INSTANCE.getRunning().get()) {
                    throw new java.util.concurrent.CancellationException(tr("已取消"));
                }
                int count = 0;
                if (course != null) {
                    java.util.Map<String,ChartLocation> charts = CourseSetup.unique(course);
                    for (ChartLocation item : charts.values()) {
                        if (stop.get()) throw new java.util.concurrent.CancellationException(tr("已取消"));
                        if (RuntimeState.INSTANCE.getLibrary() != selectedLibrary) throw ExternalCharts.selectionChanged();
                        String title = item.getSongId() + " / " + item.getDifficulty();
                        progress(a, dialog, statusView[0], stop, (count + 1) + " / " + charts.size() + "\n" + title);
                        try {
                            ExternalCharts.importSelected(a, selectedLibrary, item.getSongId(), item.getDifficulty(), stop);
                        } catch (Exception failure) {
                            throw new IllegalStateException(title + "\n" + failure.getMessage(), failure);
                        }
                        count++;
                    }
                } else if (imported != null) {
                    PreparedChartStore.preparePhira(a, phira, imported, stop);
                    count = 1;
                } else if (selected != null) {
                    ExternalCharts.importSelected(a, selectedLibrary, selected.getSongId(), selected.getDifficulty(), stop);
                    count = 1;
                } else {
                    Context local = ExternalCharts.localStorage(a);
                    long nextUpdate = 0;
                    for (Context context : new Context[]{a, local}) {
                        PhiraLibrary library = PhiraLibrary.Companion.restore(context);
                        if (library != null) {
                            for (PhiraEntry entry : library.getEntries()) {
                                if (stop.get()) throw new java.util.concurrent.CancellationException(tr("已取消"));
                                long now = SystemClock.uptimeMillis();
                                if (now >= nextUpdate) {
                                    String status = String.format(Locale.getDefault(),
                                            UiDesign.words("已完成 %d 张", "Charts prepared: %d"), count)
                                            + "\n" + entry.getTitle() + " / " + entry.getLevel();
                                    progress(a, dialog, statusView[0], stop, status);
                                    nextUpdate = now + 200;
                                }
                                PreparedChartStore.preparePhira(context, library, entry, stop);
                                count++;
                            }
                        }
                    }
                    progress(a, dialog, statusView[0], stop,
                            UiDesign.words("正在准备已缓存的下载…", "Preparing cached downloads…"));
                    count += ExternalCharts.prepareCached(a, stop);
                }
                result = course != null ? UiDesign.words(
                        "三首课题曲的触点已就绪。请在课题选曲页启动打谱，等待通道就绪后开始第一首。重复选择的难度只准备一次。",
                        "All three songs are ready. Start detection on the course selection screen and wait for readiness before playing. Duplicate selections were prepared once.")
                        : String.format(Locale.ROOT,
                        UiDesign.words("已完成 %d 张谱面的触点预计算。", "Touch coordinates prepared for %d charts."), count);
            } catch (Exception e) {
                result = stop.get() || Thread.currentThread().isInterrupted()
                        ? tr("已取消；已保存的谱面会保留。")
                        : tr("预计算未完成：") + e.getMessage();
            } finally {
                busy.set(false);
            }
            final String message = result;
            a.runOnUiThread(() -> {
                if (RootPanel.alive(a)) {
                    dialog.dismiss();
                    HomeScreen.refresh(a);
                    RootPanel.message(a, tr("预计算触点"), message);
                }
            });
        }, "phi-prepare-charts").start();
        HomeScreen.refresh(a);
    }

    private static void progress(Activity a, AlertDialog dialog, TextView statusView,
                                 AtomicBoolean stop, String message) {
        a.runOnUiThread(() -> {
            if (stop.get() || !RootPanel.alive(a) || !dialog.isShowing()) return;
            if (statusView != null) UiMotion.state(statusView, message);
            else dialog.setMessage(message);
        });
    }
}
