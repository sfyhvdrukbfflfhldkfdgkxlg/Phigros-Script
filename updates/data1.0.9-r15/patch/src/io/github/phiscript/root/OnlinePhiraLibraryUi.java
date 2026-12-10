package io.github.phiscript.root;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import io.github.phiscript.*;
import io.github.phiscript.assets.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Solid-card Phira online search, chart detail confirmation, and recognition-based import controller. */
public final class OnlinePhiraLibraryUi {
    private static final AtomicBoolean busy = new AtomicBoolean();

    private interface Work {
        void run(AtomicBoolean cancel) throws Exception;
    }

    private OnlinePhiraLibraryUi() {}

    public static void open(Activity activity) {
        if (RootPanel.blocked(activity)) return;
        boolean enabled = new AppSettings(activity).flag("phira_online_library", false);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiDesign.dp(activity, 18), UiDesign.dp(activity, 10), UiDesign.dp(activity, 18), UiDesign.dp(activity, 8));

        LinearLayout status = UiDesign.stateBanner(activity,
                enabled ? UiDesign.TONE_SUCCESS : UiDesign.TONE_NEUTRAL,
                enabled ? UiDesign.words("按识别结果联网导入：已开启", "Recognition-based import: ON")
                        : UiDesign.words("按识别结果联网导入：已关闭", "Recognition-based import: OFF"),
                enabled ? UiDesign.words("Phira 识别到唯一曲名和难度后自动下载导入。",
                                "Unique recognized songs in Phira download and import automatically.")
                        : UiDesign.words("可手动按编号或曲名搜索导入，或启用识别后自动导入。",
                                "Search and import manually by ID or title, or enable automatic online import."));
        body.addView(status, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body);
        AlertDialog dialog = UiDesign.dialog(activity, UiDesign.words("Phira 在线谱库", "Phira online library"))
                .setView(scroll)
                .setNegativeButton(tr("取消"), null)
                .create();

        LinearLayout actions = UiDesign.sectionCard(activity, UiDesign.words("在线操作", "ONLINE ACTIONS"));
        actions.addView(UiDesign.row(activity, UiDesign.DOWNLOAD,
                UiDesign.words("按谱面编号导入（如 8825）", "Import by chart ID (e.g. 8825)"),
                UiDesign.words("精确拉取 Phira 中显示的谱面编号", "Fetch the exact chart ID shown in Phira"),
                () -> {
                    dialog.dismiss();
                    input(activity, true);
                }), UiDesign.space(activity, -1, -2, 6));
        actions.addView(UiDesign.divider(activity));
        actions.addView(UiDesign.row(activity, UiDesign.SEARCH,
                UiDesign.words("按曲名搜索并选择导入", "Search by song title"),
                UiDesign.words("浏览在线搜索结果并查看谱师与难度", "Browse online results with charter and difficulty"),
                () -> {
                    dialog.dismiss();
                    input(activity, false);
                }), new LinearLayout.LayoutParams(-1, -2));
        actions.addView(UiDesign.divider(activity));
        actions.addView(UiDesign.row(activity, UiDesign.CLOUD,
                enabled ? UiDesign.words("关闭按识别结果联网导入", "Disable recognition-based imports")
                        : UiDesign.words("启用按识别结果联网导入", "Enable recognition-based imports"),
                enabled ? UiDesign.words("仅使用本地已导入谱面进行演奏", "Use only local imported charts for playback")
                        : UiDesign.words("切到 Phira / Pro 后识别到唯一曲目自动下载", "Auto-download unique recognized charts in Phira / Pro"),
                () -> {
                    dialog.dismiss();
                    AppSettings prefs = new AppSettings(activity);
                    prefs.saveFlag("phira_online_library", !enabled);
                    if (!enabled) {
                        prefs.save("phiraChartId", "");
                        prefs.save("mode", "PHIRA");
                    }
                    HomeScreen.refresh(activity);
                    RootPanel.message(activity, tr("Phira 在线识别"),
                            enabled ? tr("已关闭联网识别导入，现有本地谱面仍可演奏。")
                                    : tr("已启用。切到 Phira 或 Phira Pro 后开始打谱，识别到唯一曲名和难度后，会下载并保存谱面，再进入原确认与重试演奏流程。\n\n有同名同难度谱面时不会猜测，请使用编号导入。在线服务不可用时可先导入本地 PEZ。"));
                }), new LinearLayout.LayoutParams(-1, -2));
        body.addView(actions, UiDesign.space(activity, -1, -2, 12));

        UiDesign.show(dialog);
    }

    private static void input(Activity activity, boolean byId) {
        EditText field = new EditText(activity);
        field.setSingleLine();
        field.setHint(byId ? "8825" : UiDesign.words("曲名", "Song title"));
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        if (byId) field.setInputType(InputType.TYPE_CLASS_NUMBER);

        AlertDialog dialog = UiDesign.dialog(activity,
                        byId ? UiDesign.words("按 Phira 编号导入", "Import by Phira ID")
                                : UiDesign.words("搜索 Phira 在线谱库", "Search Phira charts"))
                .setView(UiDesign.inputBox(activity,
                        byId ? UiDesign.words("输入游戏中显示的谱面编号。", "Enter the chart ID shown in the game.")
                                : UiDesign.words("输入部分曲名，再从结果中选择。", "Enter part of a title, then choose from the results."),
                        field))
                .setNegativeButton(io.github.phiscript.i18n.UiText.text("取消"), null)
                .setPositiveButton(io.github.phiscript.i18n.UiText.text("查询"), null)
                .create();

        dialog.setOnShowListener(d -> {
            Button submit = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            submit.setOnClickListener(v -> {
                String query = field.getText().toString().trim();
                if (query.isEmpty()) {
                    field.setError(byId ? tr("请输入 Phira 谱面正整数编号，例如 8825")
                            : tr("请输入 2–200 字符的曲名"));
                    UiMotion.feedbackError(field);
                    return;
                }
                dialog.dismiss();
                background(activity,
                        byId ? UiDesign.words("查询 Phira 谱面", "Looking up Phira chart")
                                : UiDesign.words("搜索 Phira 在线谱库", "Searching Phira library"),
                        UiDesign.words("正在连接 Phira 在线服务…", "Connecting to Phira online service…"),
                        cancel -> {
                            OnlinePhiraLibrary api = new OnlinePhiraLibrary();
                            List<OnlinePhiraLibrary.Entry> entries;
                            if (byId) {
                                entries = Collections.singletonList(api.fetch(OnlinePhiraLibrary.id(query), cancel));
                            } else {
                                entries = api.search(query, cancel).entries;
                            }
                            activity.runOnUiThread(() -> choose(activity, entries));
                        });
            });
        });

        field.setOnEditorActionListener((v, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if (!enter && actionId != EditorInfo.IME_ACTION_SEARCH && actionId != EditorInfo.IME_ACTION_DONE) return false;
            if (!enter || event.getAction() == KeyEvent.ACTION_UP) {
                Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                if (positive != null) positive.performClick();
            }
            return true;
        });
        UiDesign.show(dialog);
    }

    private static void choose(Activity activity, List<OnlinePhiraLibrary.Entry> entries) {
        if (!RootPanel.alive(activity)) return;
        if (entries.isEmpty()) {
            RootPanel.message(activity, tr("未找到谱面"), tr("请核对曲名，或使用 Phira 中显示的谱面编号。"));
            return;
        }
        List<UiDesign.ListItem> items = new ArrayList<>(entries.size());
        for (OnlinePhiraLibrary.Entry entry : entries) {
            String display = entry.display();
            String[] lines = display.split("\n", 2);
            String first = lines[0];
            String second = lines.length > 1 ? lines[1] : "";
            String badge = "";
            int slash = first.lastIndexOf(" / ");
            String title = first;
            if (slash > 0 && slash + 3 < first.length()) {
                title = first.substring(0, slash);
                badge = first.substring(slash + 3);
            }
            items.add(new UiDesign.ListItem(
                    title, second, badge, UiDesign.difficultyTone(badge),
                    null, UiDesign.TONE_NEUTRAL, display));
        }
        UiDesign.showItemPicker(activity,
                tr("选择要导入的谱面"),
                UiDesign.words("点击查看详情并下载导入此谱面", "Select a chart to review details and import"),
                items, entries.size() > 6,
                UiDesign.words("筛选搜索结果…", "Filter results…"),
                tr("未找到谱面"),
                index -> confirmImport(activity, entries.get(index)));
    }

    private static void confirmImport(Activity activity, OnlinePhiraLibrary.Entry chosen) {
        if (RootPanel.blocked(activity)) return;
        UiDesign.Palette p = UiDesign.palette(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiDesign.dp(activity, 20), UiDesign.dp(activity, 10), UiDesign.dp(activity, 20), UiDesign.dp(activity, 8));

        LinearLayout detailCard = UiDesign.sectionCard(activity, UiDesign.words("谱面详情", "CHART DETAILS"));
        detailCard.addView(UiDesign.text(activity, chosen.display(), 14, p.ink, true), UiDesign.space(activity, -1, -2, 6));
        detailCard.addView(UiDesign.text(activity,
                UiDesign.words("下载完成后将自动选中为当前本地 Phira 谱面，并预计算触点。",
                        "After download, this chart is selected for Phira playback and its touch points are prepared."),
                12, p.inkSecondary, false), UiDesign.space(activity, -1, -2, 8));
        body.addView(detailCard, new LinearLayout.LayoutParams(-1, -2));

        UiDesign.show(UiDesign.dialog(activity, UiDesign.words("导入 Phira 谱面", "Import Phira chart"))
                .setView(body)
                .setNegativeButton(tr("取消"), null)
                .setPositiveButton(UiDesign.words("下载并导入", "Download & import"), (d, w) -> {
                    if (RootPanel.blocked(activity)) return;
                    background(activity,
                            UiDesign.words("导入 Phira 谱面", "Importing Phira chart"),
                            chosen.display(),
                            cancel -> {
                                PhiraEntry entry = new OnlinePhiraLibrary().importEntry(activity, chosen, cancel);
                                AppSettings prefs = new AppSettings(activity);
                                prefs.save("mode", "PHIRA");
                                prefs.save("phiraChartId", entry.getId());
                                prefs.saveFlag("phira_online_library", false);
                                activity.runOnUiThread(() -> {
                                    if (RootPanel.alive(activity)) {
                                        HomeScreen.refresh(activity);
                                        RootPanel.message(activity, tr("Phira 谱面已导入"),
                                                chosen.display() + tr("\n\n已选中本地谱面。请在 Phira 打开同一编号，再开始打谱。可随时启用按识别结果联网导入。"));
                                    }
                                });
                            });
                })
                .create());
    }

    private static void background(Activity activity, String title, String message, Work work) {
        if (!busy.compareAndSet(false, true)) {
            RootPanel.message(activity, tr("正在处理"), tr("请等待当前在线查询或导入结束。"));
            return;
        }
        AtomicBoolean cancel = new AtomicBoolean();
        TextView[] statusView = new TextView[1];
        AlertDialog progress = UiDesign.dialog(activity, title)
                .setCancelable(false)
                .setView(UiDesign.progressContent(activity, message, statusView))
                .setNegativeButton(tr("取消"), (d, w) -> cancel.set(true))
                .create();
        UiDesign.show(progress);
        RuntimeState.INSTANCE.log(tr("正在查询或导入 Phira 在线谱库…"));
        new Thread(() -> {
            try {
                work.run(cancel);
                activity.runOnUiThread(() -> {
                    if (RootPanel.alive(activity) && progress.isShowing()) progress.dismiss();
                });
            } catch (Exception e) {
                RuntimeState.INSTANCE.log(tr("Phira 在线谱库：") + e.getMessage());
                activity.runOnUiThread(() -> {
                    if (RootPanel.alive(activity)) {
                        if (progress.isShowing()) progress.dismiss();
                        if (!cancel.get()) {
                            RootPanel.message(activity, tr("Phira 在线谱库"), String.valueOf(e.getMessage()));
                        }
                    }
                });
            } finally {
                busy.set(false);
            }
        }, "phi-online-library").start();
    }
}
