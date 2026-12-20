package io.github.phiscript.root;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import io.github.phiscript.AppSettings;
import io.github.phiscript.i18n.UiText;
import io.github.phiscript.input.GestureProfile;

/** Solid-card gesture calculator and edge-avoidance settings dialog. */
public final class StyledGestureSettings {
    private StyledGestureSettings() {}

    public static void open(Activity activity) {
        if (RootPanel.blocked(activity)) return;
        AppSettings prefs = new AppSettings(activity);
        UiDesign.Palette p = UiDesign.palette(activity);

        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setFocusableInTouchMode(true);
        int side = UiDesign.dp(activity, 18);
        form.setPadding(side, UiDesign.dp(activity, 8), side, UiDesign.dp(activity, 12));

        // Overview banner
        form.addView(UiDesign.stateBanner(activity, UiDesign.TONE_ACCENT,
                UiDesign.words("手势与多触点规则", "Gesture & multitouch behavior"),
                UiDesign.words("相邻黄键、红键默认在 70 毫秒内尝试共用触点。间隔过长、距离过远或途中有噪域时会重新按下。红键保留独立的滑动动作。",
                        "Yellow and red notes can share a touch up to 70 ms apart by default. Longer gaps, distant notes or unsafe paths start a new touch. Each red note keeps its own swipe.")),
                new LinearLayout.LayoutParams(-1, -2));

        // Section 1: Gesture linking switches
        LinearLayout strategyCard = UiDesign.sectionCard(activity, UiDesign.words("手势规划策略", "GESTURE STRATEGY"));
        Switch enabled = UiDesign.switchRow(activity, strategyCard, UiDesign.words("连接相邻黄键", "Link nearby yellow notes"), prefs.flag("gesture_connect_drags", true));
        strategyCard.addView(UiDesign.divider(activity));
        Switch catches = UiDesign.switchRow(activity, strategyCard, UiDesign.words("允许长按接住黄键", "Catch yellow notes with active holds"), prefs.flag("gesture_catch_drags", true));
        strategyCard.addView(UiDesign.divider(activity));
        Switch flicks = UiDesign.switchRow(activity, strategyCard, UiDesign.words("连接相邻红键，逐个滑动", "Link nearby red notes with individual swipes"), prefs.flag("gesture_connect_flicks", true));
        strategyCard.addView(UiDesign.divider(activity));
        Switch combos = UiDesign.switchRow(activity, strategyCard, "蓝键后接红键或黄键：点按后滑动", prefs.flag("gesture_combine_shots", true));
        strategyCard.addView(UiDesign.divider(activity));
        Switch inward = UiDesign.switchRow(activity, strategyCard, "红键朝屏幕内侧滑动", prefs.flag("gesture_flick_inward", true));
        form.addView(strategyCard, UiDesign.space(activity, -1, -2, 12));

        // Section 2: Linking thresholds
        LinearLayout linkCard = UiDesign.sectionCard(activity, UiDesign.words("连接阈值", "LINK THRESHOLDS"));
        EditText gap = UiDesign.formField(activity, linkCard, UiDesign.words("黄键、红键最大间隔（20～300 毫秒）", "Maximum yellow and red gap (20–300 ms)"),
                prefs.text("gesture_link_gap_ms", "70"), "70", InputType.TYPE_CLASS_NUMBER);
        EditText distance = UiDesign.formField(activity, linkCard, UiDesign.words("黄键、红键连接距离上限 / 玩法高度（0.01～0.50）", "Maximum link distance / play area height (0.01–0.50)"),
                prefs.text("gesture_link_distance", "0.12"), "0.12",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        linkCard.addView(UiDesign.text(activity, UiDesign.words(
                "间隔按谱面时间计算，距离只限制两键之间的移动。云端谱库使用默认值，修改后请在本地重新计算触点。",
                "Gaps use chart time. The distance limit applies only between notes. Cloud plans use the defaults. Recalculate locally after changing these settings."),
                12, p.inkSecondary, false), UiDesign.space(activity, -1, -2, 8));
        form.addView(linkCard, UiDesign.space(activity, -1, -2, 12));

        // Section 3: Screen edge guard
        LinearLayout edgeCard = UiDesign.sectionCard(activity, UiDesign.words("屏幕边缘避让", "SCREEN EDGE GUARD"));
        Switch edges = UiDesign.switchRow(activity, edgeCard, "避开通知栏、导航条与返回手势区域",
                prefs.flag("gesture_edge_guard", true));
        edgeCard.addView(UiDesign.text(activity,
                UiText.text("按系统边缘范围和以下最小留边共同避让，划键朝可用区域移动。适用于 Root / 无障碍、谱面 / 视觉演奏。边缘落点移入后可能影响判定；暂停和重试按钮仍按原位置点击。"),
                12, p.inkSecondary, false), UiDesign.space(activity, -1, -2, 4));
        EditText sideField = UiDesign.formField(activity, edgeCard, tr("左右最小留边（0～96 dp）"),
                prefs.text("gesture_edge_side_dp", "20"), "20", InputType.TYPE_CLASS_NUMBER);
        EditText topField = UiDesign.formField(activity, edgeCard, tr("顶部最小留边（0～96 dp）"),
                prefs.text("gesture_edge_top_dp", "24"), "24", InputType.TYPE_CLASS_NUMBER);
        EditText bottomField = UiDesign.formField(activity, edgeCard, tr("底部最小留边（0～96 dp）"),
                prefs.text("gesture_edge_bottom_dp", "32"), "32", InputType.TYPE_CLASS_NUMBER);

        Runnable syncEdgeState = () -> {
            boolean on = edges.isChecked();
            sideField.setEnabled(on);
            topField.setEnabled(on);
            bottomField.setEnabled(on);
            float alpha = on ? 1f : 0.48f;
            sideField.setAlpha(alpha);
            topField.setAlpha(alpha);
            bottomField.setAlpha(alpha);
        };
        syncEdgeState.run();
        edges.setOnCheckedChangeListener((btn, checked) -> syncEdgeState.run());
        form.addView(edgeCard, UiDesign.space(activity, -1, -2, 12));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog dialog = UiDesign.dialog(activity, tr("连键手势与边缘避让"))
                .setView(scroll)
                .setNegativeButton(UiText.text("取消"), null)
                .setPositiveButton(UiText.text("保存"), null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (RootPanel.blocked(activity)) return;
            try {
                GestureProfile profile = new GestureProfile(
                        enabled.isChecked(),
                        Integer.parseInt(gap.getText().toString().trim()),
                        Float.parseFloat(distance.getText().toString().trim()),
                        catches.isChecked(),
                        flicks.isChecked(),
                        combos.isChecked());
                int sideValue = margin(sideField);
                int topValue = margin(topField);
                int bottomValue = margin(bottomField);
                prefs.saveFlag("gesture_connect_flicks", profile.connectFlicks);
                prefs.saveFlag("gesture_combine_shots", profile.combineShots);
                prefs.saveFlag("gesture_connect_drags", profile.connectDrags);
                prefs.saveFlag("gesture_catch_drags", profile.catchDrags);
                prefs.saveFlag("gesture_flick_inward", inward.isChecked());
                prefs.save("gesture_link_gap_ms", Integer.toString(profile.gapMs));
                prefs.save("gesture_link_distance", Float.toString(profile.distance));
                prefs.saveFlag("gesture_edge_guard", edges.isChecked());
                prefs.save("gesture_edge_side_dp", Integer.toString(sideValue));
                prefs.save("gesture_edge_top_dp", Integer.toString(topValue));
                prefs.save("gesture_edge_bottom_dp", Integer.toString(bottomValue));
                dialog.dismiss();
            } catch (Exception e) {
                UiMotion.feedbackError(form);
                RootPanel.message(activity, tr("参数无效"), e.getMessage());
            }
        }));
        UiDesign.show(dialog);
    }

    private static int margin(EditText edit) {
        int value = Integer.parseInt(edit.getText().toString().trim());
        if (value < 0 || value > 96) {
            edit.setError(tr("留边应为 0～96 dp"));
            UiMotion.feedbackError(edit);
            throw new IllegalArgumentException(tr("留边应为 0～96 dp"));
        }
        return value;
    }
}
