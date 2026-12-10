package io.github.phiscript.root;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import android.app.*;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
import io.github.phiscript.AppSettings;
import java.util.*;

/** Solid-card recognition/device parameters editor; retry delay remains owned by RetryCalibration. */
public final class RecognitionSettings {
    private RecognitionSettings() {}

    private static final String[][] ROI_FIELDS = {
            {"view", "玩法视口 x,y,宽,高", "0,0,1,1"},
            {"title", "曲名识别区域 x,y,宽,高", "0,0,1,1"},
            {"difficulty", "当前难度识别区域 x,y,宽,高", "0,0,1,1"},
            {"pauseRegion", "纯视觉暂停图标区域 x,y,宽,高", "0,0,0.18,0.24"},
            {"phiraPauseRegion", "读谱模式暂停图标区域 x,y,宽,高", "0,0,0.18,0.24"}
    };

    private static final String[][] TIMING_FIELDS = {
            {"doubleTapInterval", "双击暂停间隔（毫秒，80–300）", "140"},
            {"phiraRestartPoint", "Phira 重试键 x,y", "0.5,0.5"},
            {"pauseSettle", "暂停过渡等待（毫秒，900–4000）", "1000"},
            {"phiraGlobalOffset", "游戏全局偏移（毫秒，-2000–2000）", "0"},
            {"touchOffset", "触控偏移（毫秒，-500–500）", "0"},
            {"captureLag", "纯视觉截图补偿（毫秒，-500–500）", "0"}
    };

    public static void open(Activity activity) {
        if (RootPanel.blocked(activity)) return;
        AppSettings prefs = new AppSettings(activity);
        boolean phigros = !ModeRouting.needsPhira(prefs);

        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setFocusableInTouchMode(true);
        int side = UiDesign.dp(activity, 18);
        form.setPadding(side, UiDesign.dp(activity, 8), side, UiDesign.dp(activity, 12));

        LinearLayout scopeRow = new LinearLayout(activity);
        scopeRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView gamePill = UiDesign.pill(activity,
                phigros ? UiDesign.words("当前配置：Phigros", "Profile: Phigros")
                        : UiDesign.words("当前配置：Phira / Pro", "Profile: Phira / Pro"),
                UiDesign.TONE_ACCENT);
        scopeRow.addView(gamePill, new LinearLayout.LayoutParams(-2, -2));
        form.addView(scopeRow, new LinearLayout.LayoutParams(-1, -2));

        form.addView(UiDesign.stateBanner(activity, UiDesign.TONE_NEUTRAL, null,
                tr("Phigros 与 Phira 读谱均从重试按下时建立时钟。起始延迟请在“重试校准”设置；这里的全局偏移和触控偏移按所选游戏分别保存。Phigros 重试位置由三键菜单识别。")),
                UiDesign.space(activity, -1, -2, 10));

        Map<String, EditText> edits = new LinkedHashMap<>();

        // Section 1: Viewport & ROI
        LinearLayout roiCard = UiDesign.sectionCard(activity, UiDesign.words("视口与识别区域", "VIEWPORT & RECOGNITION ROI"));
        Switch automatic = UiDesign.switchRow(activity, roiCard, tr("按谱面比例计算居中玩法视口"),
                prefs.flag("phiraAutomaticViewport", true));
        for (String[] field : ROI_FIELDS) {
            EditText edit = UiDesign.formField(activity, roiCard, tr(field[1]),
                    io.github.phiscript.GameTiming.read(prefs, phigros, field[0], field[2]),
                    field[2], InputType.TYPE_CLASS_TEXT);
            edits.put(field[0], edit);
        }
        form.addView(roiCard, UiDesign.space(activity, -1, -2, 12));

        // Section 2: Timing & Offsets
        LinearLayout timingCard = UiDesign.sectionCard(activity, UiDesign.words("时序与偏移补偿", "TIMING & OFFSETS"));
        for (String[] field : TIMING_FIELDS) {
            int type = "phiraRestartPoint".equals(field[0])
                    ? InputType.TYPE_CLASS_TEXT
                    : (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
            EditText edit = UiDesign.formField(activity, timingCard, tr(field[1]),
                    io.github.phiscript.GameTiming.read(prefs, phigros, field[0], field[2]),
                    field[2], type);
            edits.put(field[0], edit);
        }
        form.addView(timingCard, UiDesign.space(activity, -1, -2, 12));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog dialog = UiDesign.dialog(activity, tr("识别区域与设备设置"))
                .setView(scroll)
                .setNegativeButton(tr("取消"), null)
                .setPositiveButton(tr("保存"), null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (RootPanel.blocked(activity)) return;
            try {
                for (String key : new String[]{"view", "title", "difficulty", "pauseRegion", "phiraPauseRegion"}) {
                    AppSettings.Companion.rect(value(edits, key));
                }
                AppSettings.Companion.point(value(edits, "phiraRestartPoint"));
                range(edits, "doubleTapInterval", 80, 300);
                range(edits, "pauseSettle", 900, 4000);
                range(edits, "phiraGlobalOffset", -2000, 2000);
                range(edits, "touchOffset", -500, 500);
                range(edits, "captureLag", -500, 500);
                prefs.saveFlag("phiraAutomaticViewport", automatic.isChecked());
                for (Map.Entry<String, EditText> edit : edits.entrySet()) {
                    prefs.save(io.github.phiscript.GameTiming.key(phigros, edit.getKey()),
                            edit.getValue().getText().toString().trim());
                }
                dialog.dismiss();
            } catch (Exception error) {
                UiMotion.feedbackError(form);
                Toast.makeText(activity, error.getMessage() == null ? tr("参数无效") : tr(error.getMessage()),
                        Toast.LENGTH_LONG).show();
            }
        }));
        UiDesign.show(dialog);
    }

    private static String value(Map<String, EditText> edits, String key) {
        return edits.get(key).getText().toString().trim();
    }

    private static void range(Map<String, EditText> edits, String key, int min, int max) {
        int value = Integer.parseInt(value(edits, key));
        if (value < min || value > max) {
            String message = tr("请输入 ") + min + "～" + max + tr(" 毫秒");
            edits.get(key).setError(message);
            edits.get(key).requestFocus();
            UiMotion.feedbackError(edits.get(key));
            throw new IllegalArgumentException(message);
        }
    }
}
