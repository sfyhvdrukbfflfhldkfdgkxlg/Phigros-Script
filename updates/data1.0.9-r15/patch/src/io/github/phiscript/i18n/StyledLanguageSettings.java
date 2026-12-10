package io.github.phiscript.i18n;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import io.github.phiscript.AppSettings;
import io.github.phiscript.root.RootPanel;
import io.github.phiscript.root.UiDesign;
import io.github.phiscript.root.UiMotion;

/** Solid-card language selector preserving auto / Simplified Chinese / English preferences. */
public final class StyledLanguageSettings {
    private StyledLanguageSettings() {}

    public static void open(Activity activity) {
        if (RootPanel.blocked(activity)) return;
        String[] values = {"auto", "zh", "en"};
        String[] labels = {UiText.text(tr("跟随系统")), "简体中文", "English"};
        String[] subtitles = {
                UiDesign.words("随系统语言自动切换", "Follow system locale"),
                "Simplified Chinese",
                "English interface"
        };
        String choice = new AppSettings(activity).text("ui_language", "auto");
        int selected = 0;
        for (int i = 0; i < values.length; i++) if (values[i].equals(choice)) selected = i;

        UiDesign.Palette p = UiDesign.palette(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(UiDesign.dp(activity, 18), UiDesign.dp(activity, 10), UiDesign.dp(activity, 18), UiDesign.dp(activity, 8));

        AlertDialog dialog = UiDesign.dialog(activity, tr("语言 / Language"))
                .setView(body)
                .setNegativeButton(UiText.text("取消"), null)
                .create();

        LinearLayout card = UiDesign.sectionCard(activity, UiDesign.words("界面语言", "DISPLAY LANGUAGE"));
        for (int i = 0; i < values.length; i++) {
            final int index = i;
            boolean active = i == selected;
            if (i > 0) card.addView(UiDesign.divider(activity));
            LinearLayout row = new LinearLayout(activity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(UiDesign.dp(activity, 54));
            row.setPadding(UiDesign.dp(activity, 10), UiDesign.dp(activity, 8), UiDesign.dp(activity, 10), UiDesign.dp(activity, 8));
            row.setBackground(UiDesign.ripple(activity, active ? p.surfaceAccent : Color.TRANSPARENT, UiDesign.RADIUS_ROW));
            row.setFocusable(true);
            row.setClickable(true);

            LinearLayout copy = new LinearLayout(activity);
            copy.setOrientation(LinearLayout.VERTICAL);
            copy.addView(UiDesign.text(activity, labels[i], 15, active ? p.accent : p.ink, true));
            copy.addView(UiDesign.text(activity, subtitles[i], 12, p.inkSecondary, false), UiDesign.space(activity, -1, -2, 2));
            row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));

            if (active) {
                TextView check = new TextView(activity);
                check.setCompoundDrawablesWithIntrinsicBounds(
                        UiDesign.mark(activity, UiDesign.CHECK, 18, p.accent), null, null, null);
                check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(check, new LinearLayout.LayoutParams(-2, -2));
            }
            row.setOnClickListener(v -> {
                new AppSettings(activity).save("ui_language", values[index]);
                UiText.attach(activity);
                dialog.dismiss();
                activity.recreate();
            });
            UiMotion.bindPress(row, 0.975f);
            card.addView(row, UiDesign.space(activity, -1, -2, i == 0 ? 6 : 0));
        }
        body.addView(card, new LinearLayout.LayoutParams(-1, -2));

        UiDesign.show(dialog);
    }
}
