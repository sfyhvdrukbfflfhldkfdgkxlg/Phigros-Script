package io.github.phiscript.root;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;
import static io.github.phiscript.root.UiDesign.words;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import io.github.phiscript.AppSettings;
import io.github.phiscript.input.TapMod;

/** Solid-card noise region avoidance and touch randomization settings dialog. */
public final class TapSettings {
    private TapSettings() {}

    public static void open(Activity activity) {
        if (RootPanel.blocked(activity)) return;
        AppSettings prefs = new AppSettings(activity);
        TapMod.Settings current = TapMod.readSettings(activity);
        UiDesign.Palette p = UiDesign.palette(activity);

        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setFocusableInTouchMode(true);
        int side = UiDesign.dp(activity, 18), vertical = UiDesign.dp(activity, 10);
        form.setPadding(side, vertical, side, vertical);

        String[] keys = {"tap_random_delay_ms", "tap_screen_drift_permille", "tap_vertical_permille",
                "tap_jitter_permille", "tap_noise_escape_permille"};
        float[] configured = {current.delay, current.drift, current.vertical, current.jitter, current.escape};
        int[] maximum = {20, 12, 200, 20, 2000};
        String[] labels = {
                words("单次手势最大随机延迟（0–20 毫秒）", "Maximum random delay per gesture (0–20 ms)"),
                words("屏幕上下浮动（玩法高度 ±‰，0–12）", "Vertical drift (±‰ of play area height, 0–12)"),
                tr("沿判定线法线偏移（屏幕高度 ‰，0–200）"),
                words("法线方向随机偏移（玩法高度 ±‰，0–20）", "Random offset perpendicular to the judgement line (±‰ of play area height, 0–20)"),
                tr("噪域避让最大距离（屏幕高度 ‰，0–2000）")
        };

        // Section 1: Touch randomization
        LinearLayout randCard = UiDesign.sectionCard(activity, words("随机化与偏移", "TOUCH RANDOMIZATION"));
        Switch enabled = UiDesign.switchRow(activity, randCard,
                words("调整触点位置与时机", "Adjust touch positions and timing"), current.enabled);
        EditText[] values = new EditText[keys.length];
        for (int i = 0; i < 4; i++) {
            int type = InputType.TYPE_CLASS_NUMBER | (i == 0 ? 0 : InputType.TYPE_NUMBER_FLAG_DECIMAL);
            values[i] = UiDesign.formField(activity, randCard, labels[i], numberText(configured[i]), "0", type);
        }
        randCard.addView(UiDesign.text(activity,
                words("每项填 0 可单独关闭。同一手势内保持相同的上下偏移。",
                        "Set a value to 0 to turn that adjustment off. Vertical drift stays constant within a gesture."),
                12, p.inkSecondary, false), UiDesign.space(activity, -1, -2, 8));
        form.addView(randCard, new LinearLayout.LayoutParams(-1, -2));

        // Section 2: Noise region avoidance
        LinearLayout noiseCard = UiDesign.sectionCard(activity, words("噪域避让", "NOISE AVOIDANCE"));
        Switch noise = UiDesign.switchRow(activity, noiseCard, tr("避开谱面噪域"), current.noiseAvoid);
        values[4] = UiDesign.formField(activity, noiseCard, labels[4], numberText(configured[4]), "0",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        TextView guardLabel = UiDesign.text(activity, tr("噪域时钟误差保护"), 13, p.inkSecondary, true);
        noiseCard.addView(guardLabel, UiDesign.space(activity, -1, -2, 10));
        Spinner guard = new Spinner(activity);
        guard.setId(View.generateViewId());
        guardLabel.setLabelFor(guard.getId());
        guard.setMinimumHeight(UiDesign.dp(activity, 46));
        guard.setBackground(UiDesign.outlinedShape(activity, p.surface, p.border, UiDesign.RADIUS_ROW));
        guard.setPadding(UiDesign.dp(activity, 8), 0, UiDesign.dp(activity, 8), 0);
        guard.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, new String[]{
                tr("标准：提前 4 ms / 滞后 12 ms"), tr("保守：前后 16 ms"), tr("更保守：前后 24 ms")}));
        guard.setSelection(current.clock == 16 ? 1 : current.clock == 24 ? 2 : 0);
        noiseCard.addView(guard, UiDesign.space(activity, -1, -2, 5));

        noiseCard.addView(UiDesign.text(activity,
                words("时间保护会检查手势前后是否有噪域启闭。扩大保护时间可能缩短可连续触控的安全时段。",
                        "The timing guard checks for noise just before and after each touch. A larger guard can shorten the window for a continuous gesture."),
                12, p.inkSecondary, false), UiDesign.space(activity, -1, -2, 8));
        form.addView(noiseCard, UiDesign.space(activity, -1, -2, 12));

        Runnable syncRand = () -> {
            boolean on = enabled.isChecked();
            for (int i = 0; i < 4; i++) {
                values[i].setEnabled(on);
                values[i].setAlpha(on ? 1f : 0.48f);
            }
        };
        Runnable syncNoise = () -> {
            boolean on = noise.isChecked();
            values[4].setEnabled(on);
            values[4].setAlpha(on ? 1f : 0.48f);
            guard.setEnabled(on);
            guard.setAlpha(on ? 1f : 0.48f);
        };
        syncRand.run();
        syncNoise.run();
        enabled.setOnCheckedChangeListener((button, checked) -> syncRand.run());
        noise.setOnCheckedChangeListener((button, checked) -> syncNoise.run());

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog dialog = UiDesign.dialog(activity, tr("噪域与随机点击"))
                .setView(scroll)
                .setPositiveButton(tr("保存"), null)
                .setNegativeButton(tr("取消"), null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            if (RootPanel.blocked(activity)) return;
            String[] inputs = new String[values.length];
            for (int i = 0; i < values.length; i++) {
                if (!values[i].isEnabled()) continue;
                inputs[i] = values[i].getText().toString().trim();
                try {
                    float value = i == 0 ? Integer.parseInt(inputs[i]) : Float.parseFloat(inputs[i]);
                    if (!Float.isFinite(value) || value < 0 || value > maximum[i]) throw new NumberFormatException();
                } catch (NumberFormatException invalid) {
                    values[i].requestFocus();
                    values[i].setError(i == 0
                            ? words("请输入 0 到 20 的整数", "Enter a whole number from 0 to 20")
                            : tr("请输入 0–") + maximum[i]);
                    UiMotion.feedbackError(values[i]);
                    return;
                }
            }
            prefs.save("tapmod_enabled", Boolean.toString(enabled.isChecked()));
            prefs.save("tap_noise_avoid", Boolean.toString(noise.isChecked()));
            if (noise.isChecked()) {
                prefs.save("tap_noise_clock_guard_ms",
                        guard.getSelectedItemPosition() == 1 ? "16" : guard.getSelectedItemPosition() == 2 ? "24" : "0");
            }
            for (int i = 0; i < inputs.length; i++) if (inputs[i] != null) prefs.save(keys[i], inputs[i]);
            TapMod.init(activity);
            dialog.dismiss();
        }));
        UiDesign.show(dialog);
    }

    private static String numberText(float value) {
        return value == (int) value ? Integer.toString((int) value) : Float.toString(value);
    }
}
