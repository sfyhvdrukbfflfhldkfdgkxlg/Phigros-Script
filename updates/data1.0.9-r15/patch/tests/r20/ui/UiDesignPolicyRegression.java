package io.github.phiscript.root;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;

/** Focused host regression for solid EditText tint safety and dual-theme WCAG contrast tokens. */
public final class UiDesignPolicyRegression {
    private static int checks;

    private static void ok(boolean cond, String why) {
        checks++;
        if (!cond) throw new AssertionError(why);
    }

    private static double channel(int c) {
        double v = c / 255.0;
        return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    }

    private static double luminance(int argb) {
        return 0.2126 * channel((argb >> 16) & 0xff)
                + 0.7152 * channel((argb >> 8) & 0xff)
                + 0.0722 * channel(argb & 0xff);
    }

    private static double contrast(int fg, int bg) {
        double l1 = luminance(fg), l2 = luminance(bg);
        return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
    }

    private static void checkPalette(String name, UiDesign.Palette p) {
        ok(contrast(p.ink, p.surface) >= 12.0, name + " ink on surface too low");
        ok(contrast(p.ink, p.surfaceSubtle) >= 10.0, name + " ink on surfaceSubtle too low");
        ok(contrast(p.inkSecondary, p.surface) >= 6.5, name + " inkSecondary on surface too low");
        ok(contrast(p.inkSecondary, p.surfaceSubtle) >= 6.0, name + " inkSecondary on surfaceSubtle too low");
        ok(contrast(p.inkTertiary, p.surface) >= 5.0, name + " inkTertiary on surface below AA");
        ok(contrast(p.inkTertiary, p.surfaceSubtle) >= 4.5, name + " inkTertiary on surfaceSubtle below AA");
        ok(contrast(p.onAccent, p.accent) >= 5.0, name + " onAccent on accent below AA");
        ok(contrast(p.danger, p.dangerSurface) >= 4.5, name + " danger on dangerSurface below AA");
    }

    public static void main(String[] args) {
        // 1. Solid rounded EditText fields must never receive an accent BackgroundTintList.
        GradientDrawable solidBox = new GradientDrawable();
        Drawable stockUnderline = new Drawable() {};
        ok(UiDesign.usesSolidInputBackground(solidBox, null),
                "GradientDrawable EditText must skip accent background tint");
        ok(UiDesign.usesSolidInputBackground(null, null),
                "Borderless/null-background EditText must skip accent background tint");
        ok(UiDesign.usesSolidInputBackground(stockUnderline, Boolean.TRUE),
                "Explicitly tagged STYLED_INPUT must skip accent background tint");
        ok(!UiDesign.usesSolidInputBackground(stockUnderline, null),
                "Stock underline EditText should retain accent underline tint");

        // 2. Verify Light and Dark palettes meet contrast budgets on both surface and subtle wells.
        checkPalette("LIGHT", UiDesign.LIGHT);
        checkPalette("DARK", UiDesign.DARK);
        ok(!UiDesign.LIGHT.dark && UiDesign.DARK.dark, "Palette dark flags mismatched");

        System.out.println("PASS " + checks
                + " UiDesign policy checks: solid EditText tint guard and Light/Dark WCAG contrast.");
    }
}
