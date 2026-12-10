package io.github.phiscript.root;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import io.github.phiscript.assets.ExternalCharts;
import io.github.phiscript.assets.PhiraEntry;
import io.github.phiscript.assets.PhiraLibraryDeletion;
import java.util.ArrayList;
import java.util.List;

/** Phigros local imports and downloaded charts share the solid-card library management hub. */
public final class PhigrosLibraryManagement {
    private PhigrosLibraryManagement() {}

    public static void open(Activity a) {
        if (RootPanel.blocked(a)) return;
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiDesign.dp(a, 18), UiDesign.dp(a, 10), UiDesign.dp(a, 18), UiDesign.dp(a, 8));

        ScrollView scroll = new ScrollView(a);
        scroll.addView(body);
        AlertDialog dialog = UiDesign.dialog(a, tr("管理 Phigros 本机谱面"))
                .setView(scroll)
                .setNegativeButton(tr("关闭"), null)
                .create();

        LinearLayout actions = UiDesign.sectionCard(a, UiDesign.words("清理选项", "CLEANUP OPTIONS"));
        actions.addView(UiDesign.row(a, UiDesign.TRASH,
                tr("删除本地导入谱面"),
                UiDesign.words("移除通过 PEZ / ZIP / JSON 导入的本地副本", "Remove copies imported from local PEZ / ZIP / JSON"),
                () -> {
                    dialog.dismiss();
                    local(a);
                }), UiDesign.space(a, -1, -2, 6));
        actions.addView(UiDesign.divider(a));
        actions.addView(UiDesign.row(a, UiDesign.DOWNLOAD,
                tr("删除已下载谱面缓存"),
                UiDesign.words("清理已下载的联网谱面缓存（保留曲目目录）", "Clear downloaded chart cache while keeping the catalog"),
                () -> {
                    dialog.dismiss();
                    ExternalCharts.cacheSettings(a);
                }), new LinearLayout.LayoutParams(-1, -2));
        body.addView(actions, new LinearLayout.LayoutParams(-1, -2));

        UiDesign.show(dialog);
    }

    private static void local(Activity a) {
        if (RootPanel.blocked(a)) return;
        try {
            List<PhiraEntry> entries = PhiraLibraryDeletion.list(a, true);
            if (entries.isEmpty()) {
                RootPanel.message(a, tr("本地导入谱面"), tr("没有可删除的 Phigros 本地导入谱面。"));
                return;
            }
            List<UiDesign.ListItem> items = new ArrayList<>(entries.size());
            for (PhiraEntry e : entries) {
                items.add(new UiDesign.ListItem(
                        e.getTitle(), e.getId(), e.getLevel(), UiDesign.difficultyTone(e.getLevel()),
                        null, UiDesign.TONE_NEUTRAL, e.getTitle() + " " + e.getLevel()));
            }
            UiDesign.showItemPicker(a,
                    tr("删除 Phigros 本地导入谱面"),
                    UiDesign.words("选择要从本应用移除的本地副本", "Select a local copy to remove from this app"),
                    items, entries.size() > 6,
                    UiDesign.words("筛选曲名或难度…", "Filter by title or difficulty…"),
                    tr("没有可删除的 Phigros 本地导入谱面。"),
                    i -> confirm(a, entries.get(i)));
        } catch (Exception e) {
            RootPanel.message(a, tr("无法读取本地谱库"), String.valueOf(e.getMessage()));
        }
    }

    private static void confirm(Activity a, PhiraEntry entry) {
        if (RootPanel.blocked(a)) return;
        try {
            PhiraLibraryDeletion.Plan plan = PhiraLibraryDeletion.prepare(a, entry.getId(), true);
            LinearLayout body = new LinearLayout(a);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(UiDesign.dp(a, 20), UiDesign.dp(a, 10), UiDesign.dp(a, 20), UiDesign.dp(a, 8));
            body.addView(UiDesign.stateBanner(a, UiDesign.TONE_DANGER,
                    plan.title + " / " + plan.level,
                    UiDesign.words("移除本应用导入的副本。原始文件、Phira 谱库和游戏安装文件会保留。",
                            "This removes the app's copy. Your source file, Phira library and game files are kept.")),
                    new LinearLayout.LayoutParams(-1, -2));

            AlertDialog confirmation = UiDesign.show(UiDesign.dialog(a, tr("删除此 Phigros 本地谱面？"))
                    .setView(body)
                    .setNegativeButton(tr("取消"), null)
                    .setPositiveButton(tr("删除"), (d, w) -> {
                        if (RootPanel.blocked(a)) return;
                        try {
                            PhiraLibraryDeletion.Result result = PhiraLibraryDeletion.commit(a, plan, true);
                            HomeScreen.refresh(a);
                            RootPanel.message(a, tr("本地谱面已删除"),
                                    tr("剩余 ") + result.remaining + tr(" 个本地谱面。")
                                            + (result.fileDeleted ? "" : tr("部分副本文件清理失败，请重试。")));
                        } catch (Exception e) {
                            HomeScreen.refresh(a);
                            RootPanel.message(a, tr("删除未完成"), String.valueOf(e.getMessage()));
                        }
                    }).create());
            confirmation.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(UiDesign.palette(a).danger);
        } catch (Exception e) {
            RootPanel.message(a, tr("无法删除谱面"), String.valueOf(e.getMessage()));
        }
    }
}
