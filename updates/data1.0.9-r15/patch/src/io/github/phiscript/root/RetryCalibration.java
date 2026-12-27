package io.github.phiscript.root;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import android.app.*;
import android.text.InputType;
import android.widget.*;
import io.github.phiscript.AppSettings;
import io.github.phiscript.GameTiming;
import io.github.phiscript.capture.RetryVisualCalibration;

/** Solid-card retry start-delay calibration dialogs for Phigros and Phira / Phira Pro. */
public final class RetryCalibration {
    private RetryCalibration() {}

    public static void open(Activity activity) {
        if (RootPanel.blocked(activity)) return;
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiDesign.dp(activity, 18), UiDesign.dp(activity, 10), UiDesign.dp(activity, 18), UiDesign.dp(activity, 8));

        AlertDialog dialog = UiDesign.dialog(activity, tr("重试校准"))
                .setView(body)
                .setNegativeButton(tr("取消"), null)
                .create();

        LinearLayout choices = UiDesign.sectionCard(activity, UiDesign.words("选择游戏", "SELECT GAME"));
        choices.addView(UiDesign.row(activity, UiDesign.HISTORY, "Phigros",
                UiDesign.words("独立保存 Phigros 重试起始延迟", "Independent retry start delay for Phigros"),
                () -> {
                    dialog.dismiss();
                    edit(activity, true);
                }), UiDesign.space(activity, -1, -2, 6));
        choices.addView(UiDesign.divider(activity));
        choices.addView(UiDesign.row(activity, UiDesign.HISTORY, "Phira / Phira Pro",
                UiDesign.words("独立保存 Phira 重试起始延迟与谱面偏移", "Independent retry delay and chart offset for Phira"),
                () -> {
                    dialog.dismiss();
                    edit(activity, false);
                }), new LinearLayout.LayoutParams(-1, -2));
        body.addView(choices, new LinearLayout.LayoutParams(-1, -2));

        UiDesign.show(dialog);
    }

    private static void edit(Activity activity, boolean phigros) {
        AppSettings prefs = new AppSettings(activity);
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setFocusableInTouchMode(true);
        int pad = UiDesign.dp(activity, 18);
        form.setPadding(pad, UiDesign.dp(activity, 10), pad, UiDesign.dp(activity, 10));

        String defaultDelay = Integer.toString(phigros ? GameTiming.PHIGROS_DELAY_MS : GameTiming.PHIRA_DELAY_MS);
        LinearLayout card = UiDesign.sectionCard(activity,
                UiDesign.words("起始延迟参数", "START DELAY"));
        EditText delay = UiDesign.formField(activity, card,
                tr("重试起始延迟（毫秒，0–5000）"),
                GameTiming.read(prefs, phigros, "phiraRestartDelay", defaultDelay),
                defaultDelay, InputType.TYPE_CLASS_NUMBER);

        final Switch includeOffset;
        if (!phigros) {
            card.addView(UiDesign.divider(activity));
            includeOffset = UiDesign.switchRow(activity, card,
                    UiDesign.words("计入谱面自带偏移", "Apply the chart’s timing offset"),
                    prefs.flag(GameTiming.INCLUDE_PHIRA_CHART_OFFSET, false));
        } else {
            includeOffset = null;
        }
        final Switch visual;
        if (phigros) {
            card.addView(UiDesign.divider(activity));
            visual = UiDesign.switchRow(activity, card,
                    UiDesign.words("按移动音符微调时间", "Refine timing from moving notes"),
                    prefs.flag(RetryVisualCalibration.ENABLED, false));
        } else visual = null;
        form.addView(card, new LinearLayout.LayoutParams(-1, -2));

        form.addView(UiDesign.stateBanner(activity, UiDesign.TONE_NEUTRAL,
                UiDesign.words("校准提示", "Calibration tip"),
                phigros ? UiDesign.words("偏早时增大延迟，偏晚时减小。自动和手选模式可用画面微调本次时钟。只接受多键一致且在原时间前后 80 毫秒内的结果，不改写延迟。课题模式每首独立校准。",
                        "Increase the delay for early taps and decrease it for late taps. Auto and manual play can refine this run within 80 ms when multiple notes agree. The saved delay stays unchanged. Course songs align independently.")
                        : tr("点击偏早时增大，偏晚时减小。各游戏分别保存。")),
                UiDesign.space(activity, -1, -2, 10));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog dialog = UiDesign.dialog(activity,
                        phigros ? tr("Phigros · 重试校准") : tr("Phira / Pro · 重试校准"))
                .setView(scroll)
                .setNegativeButton(tr("取消"), null)
                .setPositiveButton(tr("保存"), null)
                .setNeutralButton(UiDesign.words("恢复默认", "Reset"), null)
                .create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                delay.setText(defaultDelay);
                delay.setError(null);
                if (includeOffset != null) includeOffset.setChecked(false);
                if (visual != null) visual.setChecked(false);
                UiMotion.feedbackSuccess(card);
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (RootPanel.blocked(activity)) return;
                try {
                    int value = Integer.parseInt(delay.getText().toString().trim());
                    if (value < 0 || value > 5000) throw new NumberFormatException();
                    prefs.save(GameTiming.key(phigros, "phiraRestartDelay"), Integer.toString(value));
                    if (visual != null) prefs.saveFlag(RetryVisualCalibration.ENABLED, visual.isChecked());
                    if (!phigros && includeOffset != null) {
                        prefs.saveFlag(GameTiming.INCLUDE_PHIRA_CHART_OFFSET, includeOffset.isChecked());
                    }
                    dialog.dismiss();
                } catch (NumberFormatException error) {
                    delay.setError(tr("请输入 0–5000 毫秒"));
                    UiMotion.feedbackError(delay);
                }
            });
        });
        UiDesign.show(dialog);
    }
}
