package io.github.phiscript.root;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import io.github.phiscript.AppSettings;
import io.github.phiscript.i18n.UiText;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Unified Solid-Card Design System shared across all screens, cards, lists and dialogs.
 * Supports full Light ("Porcelain Studio") and Dark ("Obsidian Studio") palettes.
 * Liquid Glass is intentionally excluded here and reserved solely for the floating navigation bar.
 */
public final class UiDesign {
    private static final int STYLED_TEXT = 0x7f0f7b04;
    private static final int PILL_TONE = 0x7f0f7b07;
    private static final int STYLED_INPUT = 0x7f0f7b08;
    public static final String THEME_PREF = "ui_theme";

    // Preserved legacy public color constants for binary compatibility with secondary callers.
    public static final int BG = 0xfff4f6f8;
    public static final int SURFACE = 0xffffffff;
    public static final int RAISED = 0xfff0f3f6;
    public static final int INK = 0xff111c24;
    public static final int MUTED = 0xff465866;
    public static final int ACCENT = 0xff0e6e6a;
    public static final int DANGER = 0xffc6364b;
    public static final int LINE = 0xffdde5eb;
    public static final int MINT = 0xffe3f2f0;
    public static final int ON_ACCENT = 0xffffffff;

    // Unified spacing, radius and typography tokens.
    public static final int SPACE_XS = 4, SPACE_SM = 8, SPACE_MD = 12, SPACE_LG = 16, SPACE_XL = 20, SPACE_2XL = 24;
    public static final int RADIUS_CARD = 20, RADIUS_DIALOG = 24, RADIUS_CONTROL = 14, RADIUS_ROW = 12, RADIUS_CHIP = 10;

    // Status pill tones.
    public static final int TONE_NEUTRAL = 0, TONE_SUCCESS = 1, TONE_WARNING = 2, TONE_DANGER = 3, TONE_ACCENT = 4;

    // Preserved icon IDs (0..8) plus expanded geometric icon catalog (9..23).
    public static final int PLAY = 0, LIBRARY = 1, DOWNLOAD = 2, IMPORT = 3, TRASH = 4,
            SETTINGS = 5, SHIELD = 6, VIDEO = 7, HISTORY = 8;
    public static final int SEARCH = 9, INFO = 10, UPDATE = 11, THEME = 12, SLIDERS = 13,
            CHEVRON_DOWN = 14, CHEVRON_RIGHT = 15, CHECK = 16, CLOSE = 17, STOP = 18, SPARK = 19,
            SUN = 20, CLOUD = 21, ALERT = 22, FOLDER = 23;

    /** Theme-aware semantic token set for solid cards, typography and controls. */
    public static final class Palette {
        public final boolean dark;
        public final int canvas, surface, surfaceSubtle, surfaceRaised, surfaceAccent;
        public final int ink, inkSecondary, inkTertiary;
        public final int accent, accentPressed, onAccent;
        public final int phiraAccent, phiraSurface;
        public final int danger, dangerSurface, onDanger;
        public final int warning, warningSurface;
        public final int success, successSurface;
        public final int border, borderStrong;
        public final int rippleOnSurface, rippleOnAccent;

        Palette(boolean dark,
                int canvas, int surface, int surfaceSubtle, int surfaceRaised, int surfaceAccent,
                int ink, int inkSecondary, int inkTertiary,
                int accent, int accentPressed, int onAccent,
                int phiraAccent, int phiraSurface,
                int danger, int dangerSurface, int onDanger,
                int warning, int warningSurface,
                int success, int successSurface,
                int border, int borderStrong,
                int rippleOnSurface, int rippleOnAccent) {
            this.dark = dark;
            this.canvas = canvas;
            this.surface = surface;
            this.surfaceSubtle = surfaceSubtle;
            this.surfaceRaised = surfaceRaised;
            this.surfaceAccent = surfaceAccent;
            this.ink = ink;
            this.inkSecondary = inkSecondary;
            this.inkTertiary = inkTertiary;
            this.accent = accent;
            this.accentPressed = accentPressed;
            this.onAccent = onAccent;
            this.phiraAccent = phiraAccent;
            this.phiraSurface = phiraSurface;
            this.danger = danger;
            this.dangerSurface = dangerSurface;
            this.onDanger = onDanger;
            this.warning = warning;
            this.warningSurface = warningSurface;
            this.success = success;
            this.successSurface = successSurface;
            this.border = border;
            this.borderStrong = borderStrong;
            this.rippleOnSurface = rippleOnSurface;
            this.rippleOnAccent = rippleOnAccent;
        }
    }

    public static final Palette LIGHT = new Palette(
            false,
            0xfff4f6f8, 0xffffffff, 0xfff0f3f6, 0xffe7edf2, 0xffe3f2f0,
            0xff111c24, 0xff425462, 0xff526573,
            0xff0e6e6a, 0xff0a5653, 0xffffffff,
            0xff52489c, 0xffeeecfa,
            0xffc6364b, 0xfffcecef, 0xffffffff,
            0xff9a6012, 0xfffdf3df,
            0xff0e7551, 0xffe3f6ee,
            0xffdde5eb, 0xffc5d2dc,
            0x1f0e6e6a, 0x33ffffff
    );

    public static final Palette DARK = new Palette(
            true,
            0xff0b0f14, 0xff151b23, 0xff1e2631, 0xff293444, 0xff123333,
            0xffeff4f8, 0xffa6b7c5, 0xff8a9cac,
            0xff2ab3aa, 0xff20948c, 0xff06201f,
            0xff9e96f2, 0xff242142,
            0xfff47182, 0xff3b1820, 0xff1f0509,
            0xfff2b84b, 0xff382a12,
            0xff34c98b, 0xff113426,
            0xff26313e, 0xff3d4d61,
            0x292ab3aa, 0x3006201f
    );

    public interface ChoiceCallback {
        void onSelected(int index);
    }

    /** Data model for high-density ViewHolder-recycled chart/item pickers. */
    public static final class ListItem {
        public final String title;
        public final String subtitle;
        public final String badge;
        public final int badgeTone;
        public final String tag;
        public final int tagTone;
        public final String searchKey;

        public ListItem(String title, String subtitle, String badge, int badgeTone,
                        String tag, int tagTone, String searchKey) {
            this.title = title == null ? "" : title;
            this.subtitle = subtitle == null ? "" : subtitle;
            this.badge = badge == null ? "" : badge;
            this.badgeTone = badgeTone;
            this.tag = tag == null ? "" : tag;
            this.tagTone = tagTone;
            this.searchKey = (searchKey == null ? (this.title + " " + this.subtitle + " " + this.badge) : searchKey)
                    .toLowerCase(Locale.ROOT);
        }
    }

    private UiDesign() {}

    public static String themeMode(Context c) {
        if (c == null) return "auto";
        try {
            String saved = new AppSettings(c).text(THEME_PREF, "auto");
            if ("light".equals(saved) || "dark".equals(saved) || "auto".equals(saved)) return saved;
        } catch (Throwable ignored) {}
        return "auto";
    }

    public static boolean isDark(Context c) {
        String mode = themeMode(c);
        if ("dark".equals(mode)) return true;
        if ("light".equals(mode)) return false;
        if (c == null || c.getResources() == null || c.getResources().getConfiguration() == null) return false;
        int night = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    public static Palette palette(Context c) {
        return isDark(c) ? DARK : LIGHT;
    }

    public static void applyActivityTheme(Activity a) {
        a.setTheme(isDark(a)
                ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
    }

    public static int dp(Context c, float n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }

    public static String words(String chinese, String english) {
        return UiText.english() ? english : UiText.text(chinese);
    }

    public static GradientDrawable shape(Context c, int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radius));
        return d;
    }

    public static GradientDrawable outlinedShape(Context c, int fill, int stroke, int radius) {
        GradientDrawable d = shape(c, fill, radius);
        d.setStroke(Math.max(1, dp(c, 1)), stroke);
        return d;
    }

    /** Solid architectural card surface used for dialogs; never translucent glass. */
    public static Drawable dialogSurface(Context c) {
        Palette p = palette(c);
        return outlinedShape(c, p.surface, p.border, RADIUS_DIALOG);
    }

    /** Maps legacy static light color constants to the active solid Light/Dark palette. */
    private static int resolveSolidColor(Context c, int color) {
        Palette p = palette(c);
        if (color == ACCENT) return p.accent;
        if (color == DANGER) return p.danger;
        if (color == RAISED) return p.surfaceSubtle;
        if (color == MINT) return p.surfaceAccent;
        if (color == SURFACE) return p.surface;
        if (color == BG) return p.canvas;
        if (color == LINE) return p.border;
        return color;
    }

    /** Solid tactile ripple background for buttons, rows and chips (strictly non-glass). */
    public static RippleDrawable ripple(Context c, int color, int radius) {
        Palette p = palette(c);
        int resolved = resolveSolidColor(c, color);
        boolean filledAccent = color == ACCENT || color == DANGER || resolved == p.accent || resolved == p.danger;
        ColorStateList tint = ColorStateList.valueOf(filledAccent ? p.rippleOnAccent : p.rippleOnSurface);
        Drawable mask = shape(c, 0xffffffff, radius);
        if (resolved == Color.TRANSPARENT) {
            return new RippleDrawable(tint, null, mask);
        }
        Drawable content;
        if (filledAccent) {
            content = shape(c, resolved, radius);
        } else if (resolved == p.surfaceSubtle || resolved == p.surfaceRaised || resolved == p.surface) {
            content = outlinedShape(c, resolved, p.border, radius);
        } else if (resolved == p.surfaceAccent) {
            content = outlinedShape(c, resolved, p.borderStrong, radius);
        } else {
            content = shape(c, resolved, radius);
        }
        return new RippleDrawable(tint, content, mask);
    }

    public static LinearLayout.LayoutParams space(Context c, int width, int height, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, height);
        p.topMargin = dp(c, top);
        return p;
    }

    public static TextView text(Context c, String value, int size, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(UiText.text(value));
        v.setTextSize(size);
        v.setTextColor(color);
        v.setLineSpacing(dp(c, 3), 1f);
        v.setIncludeFontPadding(false);
        v.setTag(STYLED_TEXT, true);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return v;
    }

    public static TextView heading(Context c, String value, int sizeSp) {
        Palette p = palette(c);
        TextView v = text(c, value, sizeSp, p.ink, true);
        if (sizeSp >= 19) v.setLetterSpacing(-0.018f);
        if (Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true);
        return v;
    }

    public static TextView eyebrow(Context c, String value) {
        Palette p = palette(c);
        TextView v = text(c, value, 11, p.inkTertiary, true);
        v.setLetterSpacing(0.05f);
        return v;
    }

    /** Primary solid architectural card container (opaque surface, 1dp border, restrained shadow). */
    public static LinearLayout card(Context c) {
        Palette p = palette(c);
        return cardStyled(c, p.surface, p.border, RADIUS_CARD, SPACE_LG);
    }

    /** Solid card with custom fill and border colors; avoids heavy software shadows on API 26-27. */
    public static LinearLayout cardStyled(Context c, int fill, int stroke, int radiusDp, int paddingDp) {
        Palette p = palette(c);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(outlinedShape(c, fill, stroke, radiusDp));
        int pad = dp(c, paddingDp);
        box.setPadding(pad, pad, pad, pad);
        if (p.dark) {
            box.setElevation(0f);
        } else if (Build.VERSION.SDK_INT >= 28) {
            box.setElevation(dp(c, 1.5f));
            box.setOutlineAmbientShadowColor(0x140e1c26);
            box.setOutlineSpotShadowColor(0x1a0e1c26);
        } else {
            // API 26-27 default shadow alpha is heavy; rely on the crisp 1dp border + whisper elevation.
            box.setElevation(0f);
        }
        box.setClipToPadding(false);
        return box;
    }

    /** Grouped solid inset section container inside dialogs and forms. */
    public static LinearLayout sectionCard(Context c, String title) {
        Palette p = palette(c);
        LinearLayout section = new LinearLayout(c);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setBackground(outlinedShape(c, p.surfaceSubtle, p.border, RADIUS_CONTROL));
        int pad = dp(c, 14);
        section.setPadding(pad, dp(c, 12), pad, dp(c, 12));
        if (!TextUtils.isEmpty(title)) {
            section.addView(eyebrow(c, title), new LinearLayout.LayoutParams(-1, -2));
        }
        return section;
    }

    /** Unified solid state banner for loading, empty, downloading, calculating, success or error states. */
    public static LinearLayout stateBanner(Context c, int tone, String title, String detail) {
        Palette p = palette(c);
        int fill, stroke, ink, iconKind;
        switch (tone) {
            case TONE_SUCCESS:
                fill = p.successSurface; stroke = blendAlpha(p.success, p.dark ? 0x55 : 0x40);
                ink = p.success; iconKind = CHECK; break;
            case TONE_WARNING:
                fill = p.warningSurface; stroke = blendAlpha(p.warning, p.dark ? 0x55 : 0x40);
                ink = p.warning; iconKind = SPARK; break;
            case TONE_DANGER:
                fill = p.dangerSurface; stroke = blendAlpha(p.danger, p.dark ? 0x5c : 0x42);
                ink = p.danger; iconKind = ALERT; break;
            case TONE_ACCENT:
                fill = p.surfaceAccent; stroke = blendAlpha(p.accent, p.dark ? 0x55 : 0x40);
                ink = p.accent; iconKind = INFO; break;
            default:
                fill = p.surfaceSubtle; stroke = p.border;
                ink = p.inkSecondary; iconKind = INFO; break;
        }
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.TOP);
        box.setBackground(outlinedShape(c, fill, stroke, RADIUS_ROW));
        box.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));

        TextView glyph = new TextView(c);
        glyph.setCompoundDrawablesWithIntrinsicBounds(mark(c, iconKind, 18, ink), null, null, null);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams glyphLp = new LinearLayout.LayoutParams(-2, -2);
        glyphLp.topMargin = dp(c, 2);
        box.addView(glyph, glyphLp);

        LinearLayout copy = new LinearLayout(c);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginStart(dp(c, 10));
        if (!TextUtils.isEmpty(title)) {
            copy.addView(text(c, title, 13, ink, true));
        }
        if (!TextUtils.isEmpty(detail)) {
            copy.addView(text(c, detail, 12, tone == TONE_DANGER ? ink : p.inkSecondary, false),
                    space(c, -1, -2, TextUtils.isEmpty(title) ? 0 : 2));
        }
        box.addView(copy, lp);
        return box;
    }

    /** Crisp 1dp hairline divider inside solid cards. */
    public static View divider(Context c) {
        Palette p = palette(c);
        View line = new View(c);
        line.setBackgroundColor(p.border);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(c, 1)));
        lp.topMargin = dp(c, 6);
        lp.bottomMargin = dp(c, 6);
        line.setLayoutParams(lp);
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return line;
    }

    /** Solid status pill with leading circular indicator dot. */
    public static TextView pill(Context c, String label, int tone) {
        TextView v = text(c, label, 12, palette(c).ink, true);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(c, 10), dp(c, 5), dp(c, 10), dp(c, 5));
        v.setCompoundDrawablePadding(dp(c, 6));
        stylePill(v, tone);
        return v;
    }

    public static void stylePill(TextView pill, int tone) {
        Object prev = pill.getTag(PILL_TONE);
        if (prev instanceof Integer && ((Integer) prev) == tone && pill.getBackground() != null) {
            return;
        }
        pill.setTag(PILL_TONE, tone);
        Context c = pill.getContext();
        Palette p = palette(c);
        int ink, fill, stroke;
        switch (tone) {
            case TONE_SUCCESS:
                ink = p.success;
                fill = p.successSurface;
                stroke = blendAlpha(p.success, p.dark ? 0x55 : 0x33);
                break;
            case TONE_WARNING:
                ink = p.warning;
                fill = p.warningSurface;
                stroke = blendAlpha(p.warning, p.dark ? 0x55 : 0x38);
                break;
            case TONE_DANGER:
                ink = p.danger;
                fill = p.dangerSurface;
                stroke = blendAlpha(p.danger, p.dark ? 0x5c : 0x38);
                break;
            case TONE_ACCENT:
                ink = p.accent;
                fill = p.surfaceAccent;
                stroke = blendAlpha(p.accent, p.dark ? 0x55 : 0x33);
                break;
            default:
                ink = p.inkSecondary;
                fill = p.surfaceSubtle;
                stroke = p.border;
                break;
        }
        pill.setTextColor(ink);
        pill.setBackground(outlinedShape(c, fill, stroke, 20));
        GradientDrawable dot = shape(c, ink, 8);
        int dotSize = dp(c, 7);
        dot.setBounds(0, 0, dotSize, dotSize);
        pill.setCompoundDrawablesRelative(dot, null, null, null);
    }

    /** Compact difficulty/tag chip without leading dot (used inside recycled chart lists). */
    public static void styleChip(TextView chip, int tone) {
        Context c = chip.getContext();
        Palette p = palette(c);
        int ink, fill, stroke;
        switch (tone) {
            case TONE_SUCCESS:
                ink = p.success; fill = p.successSurface; stroke = blendAlpha(p.success, 0x38); break;
            case TONE_WARNING:
                ink = p.warning; fill = p.warningSurface; stroke = blendAlpha(p.warning, 0x38); break;
            case TONE_DANGER:
                ink = p.danger; fill = p.dangerSurface; stroke = blendAlpha(p.danger, 0x42); break;
            case TONE_ACCENT:
                ink = p.accent; fill = p.surfaceAccent; stroke = blendAlpha(p.accent, 0x38); break;
            default:
                ink = p.inkSecondary; fill = p.surfaceSubtle; stroke = p.border; break;
        }
        chip.setTextColor(ink);
        chip.setBackground(outlinedShape(c, fill, stroke, 8));
    }

    /** Maps Phigros/Phira difficulty strings to semantic chip tones. */
    public static int difficultyTone(String difficulty) {
        if (difficulty == null) return TONE_NEUTRAL;
        String d = difficulty.toUpperCase(Locale.ROOT);
        if (d.startsWith("AT")) return TONE_DANGER;
        if (d.startsWith("IN")) return TONE_WARNING;
        if (d.startsWith("HD")) return TONE_ACCENT;
        if (d.startsWith("EZ")) return TONE_SUCCESS;
        return TONE_NEUTRAL;
    }

    private static int blendAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | ((alpha & 0xff) << 24);
    }

    /** Solid tactile primary or secondary button with interruptible spring press animation. */
    public static Button button(Context c, String title, boolean primary, Runnable click) {
        Palette p = palette(c);
        Button b = new Button(c);
        b.setText(UiText.text(title));
        b.setAllCaps(false);
        b.setTextSize(primary ? 16 : 14);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(primary ? p.onAccent : p.ink);
        b.setStateListAnimator(null);
        int h = dp(c, primary ? 54 : 46);
        b.setMinHeight(h);
        b.setMinimumHeight(h);
        b.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        b.setBackground(ripple(c, primary ? p.accent : p.surfaceSubtle, RADIUS_CONTROL));
        b.setContentDescription(UiText.text(title));
        b.setOnClickListener(v -> click.run());
        UiMotion.bindPress(b);
        return b;
    }

    /** Solid compact chip/tonal action button with optional leading icon. */
    public static Button chipButton(Context c, String title, int iconKind, Runnable click) {
        return chipButtonStyled(c, title, iconKind, false, click);
    }

    public static Button chipButtonStyled(Context c, String title, int iconKind, boolean filledAccent, Runnable click) {
        Palette p = palette(c);
        Button b = new Button(c);
        b.setText(UiText.text(title));
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setTextColor(filledAccent ? p.onAccent : p.ink);
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, 38));
        b.setMinimumHeight(dp(c, 38));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        b.setBackground(ripple(c, filledAccent ? p.accent : p.surfaceSubtle, RADIUS_CHIP));
        if (iconKind >= 0) {
            Drawable icon = mark(c, iconKind, 16, filledAccent ? p.onAccent : p.accent);
            b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon, null, null, null);
            b.setCompoundDrawablePadding(dp(c, 6));
        }
        b.setContentDescription(UiText.text(title));
        b.setOnClickListener(v -> click.run());
        UiMotion.bindPress(b, 0.955f);
        return b;
    }

    /** Crisp 42dp solid icon button with deeper spring press feedback. */
    public static FrameLayout iconButton(Context c, int kind, String description, Runnable click) {
        Palette p = palette(c);
        FrameLayout box = new FrameLayout(c);
        int size = dp(c, 42);
        box.setMinimumWidth(size);
        box.setMinimumHeight(size);
        box.setBackground(ripple(c, p.surface, RADIUS_ROW));
        box.setFocusable(true);
        box.setClickable(true);
        box.setContentDescription(UiText.text(description));
        TextView glyph = new TextView(c);
        glyph.setCompoundDrawablesWithIntrinsicBounds(mark(c, kind, 20, p.ink), null, null, null);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        box.addView(glyph, lp);
        box.setOnClickListener(v -> click.run());
        UiMotion.bindIconPress(box);
        return box;
    }

    /** Solid pill segmented control with bright elevated active thumb in both Light and Dark modes. */
    public static LinearLayout segmented(Context c, String[] labels, int selectedIndex, ChoiceCallback onSelect) {
        Palette p = palette(c);
        LinearLayout track = new LinearLayout(c);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(outlinedShape(c, p.surfaceSubtle, p.border, RADIUS_CONTROL));
        int pad = dp(c, 4);
        track.setPadding(pad, pad, pad, pad);
        int activeFill = p.dark ? p.surfaceRaised : p.surface;
        int activeStroke = p.dark ? p.borderStrong : p.border;
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            boolean active = i == selectedIndex;
            Button item = new Button(c);
            item.setText(UiText.text(labels[i]));
            item.setAllCaps(false);
            item.setTextSize(13);
            item.setTypeface(Typeface.DEFAULT, active ? Typeface.BOLD : Typeface.NORMAL);
            item.setTextColor(active ? p.ink : p.inkSecondary);
            item.setStateListAnimator(null);
            item.setMinWidth(0);
            item.setMinimumWidth(0);
            item.setMinHeight(dp(c, 40));
            item.setMinimumHeight(dp(c, 40));
            item.setPadding(dp(c, 8), dp(c, 6), dp(c, 8), dp(c, 6));
            item.setSelected(active);
            if (active) {
                item.setBackground(outlinedShape(c, activeFill, activeStroke, RADIUS_CHIP));
                item.setElevation(0f);
            } else {
                item.setBackground(ripple(c, Color.TRANSPARENT, RADIUS_CHIP));
                item.setElevation(0f);
            }
            item.setOnClickListener(v -> onSelect.onSelected(index));
            UiMotion.bindPress(item, 0.96f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            if (i > 0) lp.setMarginStart(dp(c, 4));
            track.addView(item, lp);
        }
        return track;
    }

    /** Solid rounded icon badge inside list rows and card headers. */
    public static TextView icon(Context c, int kind) {
        Palette p = palette(c);
        return iconTinted(c, kind, p.surfaceSubtle, p.accent);
    }

    public static TextView iconTinted(Context c, int kind, int bgColor, int tintColor) {
        TextView v = new TextView(c);
        v.setBackground(shape(c, bgColor, RADIUS_ROW));
        v.setCompoundDrawablesWithIntrinsicBounds(mark(c, kind, 20, tintColor), null, null, null);
        v.setGravity(Gravity.CENTER);
        int pad = dp(c, 10);
        v.setPadding(pad, pad, pad, pad);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    /** Solid interactive row with leading icon badge, title, optional subtitle and geometric chevron. */
    public static LinearLayout row(Context c, int kind, String title, String subtitle, Runnable click) {
        Palette p = palette(c);
        TextView detail = TextUtils.isEmpty(subtitle) ? null : text(c, subtitle, 12, p.inkSecondary, false);
        return rowWithDetail(c, kind, title, detail, click);
    }

    public static LinearLayout rowWithDetail(Context c, int kind, String title, TextView detail, Runnable click) {
        Palette p = palette(c);
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 8), dp(c, 10), dp(c, 8), dp(c, 10));
        row.setMinimumHeight(dp(c, 58));
        row.setBackground(ripple(c, Color.TRANSPARENT, RADIUS_ROW));
        row.addView(icon(c, kind), new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)));
        LinearLayout copy = new LinearLayout(c);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.setMarginStart(dp(c, 12));
        cp.setMarginEnd(dp(c, 6));
        row.addView(copy, cp);
        copy.addView(text(c, title, 15, p.ink, true));
        if (detail != null) {
            detail.setTextColor(p.inkSecondary);
            copy.addView(detail, space(c, -1, -2, 3));
        }
        TextView arrow = new TextView(c);
        arrow.setCompoundDrawablesWithIntrinsicBounds(mark(c, CHEVRON_RIGHT, 18, p.inkTertiary), null, null, null);
        arrow.setGravity(Gravity.CENTER);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(arrow, new LinearLayout.LayoutParams(-2, -2));
        row.setFocusable(true);
        row.setClickable(true);
        row.setContentDescription(UiText.text(title) + (detail == null ? "" : ", " + detail.getText()));
        copy.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.setOnClickListener(v -> click.run());
        UiMotion.bindPress(row, 0.975f);
        return row;
    }

    /** Styled solid switch row used inside settings dialogs. */
    public static Switch switchRow(Context c, LinearLayout parent, String label, boolean checked) {
        Switch sw = new Switch(c);
        sw.setText(UiText.text(label));
        sw.setTextSize(14);
        sw.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        sw.setMinHeight(dp(c, 48));
        sw.setSwitchPadding(dp(c, 12));
        sw.setPadding(0, dp(c, 4), 0, dp(c, 4));
        styleSwitch(c, sw);
        sw.setChecked(checked);
        parent.addView(sw, new LinearLayout.LayoutParams(-1, -2));
        return sw;
    }

    /** Labeled solid rounded EditText field inside settings dialogs with animated focus ring. */
    public static EditText formField(Context c, LinearLayout parent, String labelText, String value, String hint, int inputType) {
        Palette p = palette(c);
        TextView label = text(c, labelText, 13, p.inkSecondary, true);
        parent.addView(label, space(c, -1, -2, 10));
        EditText edit = new EditText(c);
        edit.setId(View.generateViewId());
        label.setLabelFor(edit.getId());
        edit.setSingleLine(true);
        edit.setInputType(inputType);
        edit.setTextColor(p.ink);
        edit.setHintTextColor(p.inkTertiary);
        edit.setTextSize(14);
        edit.setMinHeight(dp(c, 46));
        edit.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        edit.setTag(STYLED_INPUT, true);
        edit.setBackgroundTintList(null);
        if (!TextUtils.isEmpty(hint)) edit.setHint(UiText.text(hint));
        if (value != null) edit.setText(value);
        Drawable blurred = outlinedShape(c, p.surface, p.border, RADIUS_ROW);
        GradientDrawable focused = shape(c, p.surface, RADIUS_ROW);
        focused.setStroke(Math.max(2, dp(c, 1.5f)), p.accent);
        UiMotion.bindFocus(edit, edit, blurred, focused);
        parent.addView(edit, space(c, -1, -2, 5));
        return edit;
    }

    /** Applies Light/Dark semantic tints to native Switch controls. */
    public static void styleSwitch(Context c, Switch sw) {
        Palette p = palette(c);
        sw.setTextColor(p.ink);
        int[][] states = {{-android.R.attr.state_enabled}, {android.R.attr.state_checked}, {}};
        int disabledThumb = p.dark ? 0xff4c5968 : 0xff9fb0bc;
        int offThumb = p.dark ? 0xffb8c7d4 : 0xff627684;
        int onTrack = blendAlpha(p.accent, p.dark ? 0x66 : 0x55);
        int offTrack = p.dark ? 0xff2d3846 : 0xffcfd9e0;
        sw.setThumbTintList(new ColorStateList(states, new int[]{disabledThumb, p.accent, offThumb}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{p.border, onTrack, offTrack}));
    }

    /** Solid progress dialog body with indeterminate horizontal bar and live message view. */
    public static LinearLayout progressContent(Context c, String initialMessage, TextView[] outMessage) {
        Palette p = palette(c);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 22), dp(c, 12), dp(c, 22), dp(c, 14));
        ProgressBar bar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        bar.setIndeterminateTintList(ColorStateList.valueOf(p.accent));
        box.addView(bar, new LinearLayout.LayoutParams(-1, dp(c, 6)));
        TextView msg = text(c, initialMessage == null ? "" : initialMessage, 14, p.inkSecondary, false);
        msg.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(msg, space(c, -1, -2, 12));
        if (outMessage != null && outMessage.length > 0) outMessage[0] = msg;
        return box;
    }

    /**
     * High-density ViewHolder-recycled chart/item picker dialog with optional inline search filter,
     * difficulty badges, metadata chips and empty state. Never re-renders offscreen rows.
     */
    public static AlertDialog showItemPicker(Activity a, String title, String subtitle,
                                             List<ListItem> allItems, boolean searchable,
                                             String searchHint, String emptyMessage,
                                             ChoiceCallback onSelect) {
        Palette p = palette(a);
        LinearLayout container = new LinearLayout(a);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setFocusableInTouchMode(true);
        container.setPadding(dp(a, 18), dp(a, 8), dp(a, 18), dp(a, 8));

        if (!TextUtils.isEmpty(subtitle)) {
            container.addView(text(a, subtitle, 12, p.inkSecondary, false), space(a, -1, -2, 0));
        }

        final List<Integer> visibleIndices = new ArrayList<>(allItems.size());
        for (int i = 0; i < allItems.size(); i++) visibleIndices.add(i);

        final TextView countLabel = text(a,
                String.format(Locale.getDefault(), words("共 %d 项", "%d items"), allItems.size()),
                12, p.inkTertiary, true);

        final LinearLayout emptyView = stateBanner(a, TONE_NEUTRAL,
                words("没有匹配项", "No matching items"),
                TextUtils.isEmpty(emptyMessage) ? words("请尝试其他关键词。", "Try a different keyword.") : emptyMessage);
        emptyView.setVisibility(allItems.isEmpty() ? View.VISIBLE : View.GONE);

        final RecycledItemAdapter adapter = new RecycledItemAdapter(a, allItems, visibleIndices);

        if (searchable && allItems.size() > 6) {
            LinearLayout searchBox = new LinearLayout(a);
            searchBox.setGravity(Gravity.CENTER_VERTICAL);
            searchBox.setPadding(dp(a, 10), dp(a, 2), dp(a, 8), dp(a, 2));
            Drawable blurred = outlinedShape(a, p.surfaceSubtle, p.border, RADIUS_ROW);
            GradientDrawable focused = shape(a, p.surfaceSubtle, RADIUS_ROW);
            focused.setStroke(Math.max(2, dp(a, 1.5f)), p.accent);

            TextView glass = new TextView(a);
            glass.setCompoundDrawablesWithIntrinsicBounds(mark(a, SEARCH, 16, p.inkTertiary), null, null, null);
            glass.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            searchBox.addView(glass, new LinearLayout.LayoutParams(-2, -2));

            EditText filter = new EditText(a);
            filter.setSingleLine(true);
            filter.setBackground(null);
            filter.setTag(STYLED_INPUT, true);
            filter.setBackgroundTintList(null);
            filter.setTextColor(p.ink);
            filter.setHintTextColor(p.inkTertiary);
            filter.setTextSize(14);
            filter.setHint(TextUtils.isEmpty(searchHint)
                    ? words("输入关键词筛选…", "Filter list…") : UiText.text(searchHint));
            filter.setPadding(dp(a, 8), dp(a, 10), dp(a, 8), dp(a, 10));
            filter.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            UiMotion.bindFocus(filter, searchBox, blurred, focused);
            searchBox.addView(filter, new LinearLayout.LayoutParams(0, -2, 1f));
            container.addView(searchBox, space(a, -1, -2, 8));

            filter.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(Editable s) {
                    String needle = s == null ? "" : s.toString().trim().toLowerCase(Locale.ROOT);
                    visibleIndices.clear();
                    for (int i = 0; i < allItems.size(); i++) {
                        if (needle.isEmpty() || allItems.get(i).searchKey.contains(needle)) {
                            visibleIndices.add(i);
                        }
                    }
                    adapter.notifyDataSetChanged();
                    countLabel.setText(String.format(Locale.getDefault(),
                            words("显示 %d / %d", "Showing %d of %d"), visibleIndices.size(), allItems.size()));
                    emptyView.setVisibility(visibleIndices.isEmpty() ? View.VISIBLE : View.GONE);
                }
            });
        }

        container.addView(countLabel, space(a, -1, -2, 8));
        container.addView(emptyView, space(a, -1, -2, 8));

        ListView list = new ListView(a);
        list.setAdapter(adapter);
        list.setDivider(new ColorDrawable(p.border));
        list.setDividerHeight(Math.max(1, dp(a, 1)));
        list.setSelector(ripple(a, Color.TRANSPARENT, 10));
        list.setFastScrollEnabled(allItems.size() > 40);
        int maxH = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.56f);
        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(-1, allItems.size() > 6 ? maxH : -2);
        listLp.topMargin = dp(a, 6);
        container.addView(list, listLp);

        AlertDialog dialog = dialog(a, title)
                .setView(container)
                .setNegativeButton(UiText.text("取消"), null)
                .create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= visibleIndices.size()) return;
            int originalIndex = visibleIndices.get(position);
            dialog.dismiss();
            onSelect.onSelected(originalIndex);
        });
        return show(dialog);
    }

    /** Zero-allocation ViewHolder adapter for smooth 60/90/120Hz scrolling across 1,000+ charts. */
    private static final class RecycledItemAdapter extends BaseAdapter {
        private final Context context;
        private final Palette p;
        private final List<ListItem> items;
        private final List<Integer> indices;

        private static final class Holder {
            final TextView title, subtitle, badge, tag;
            int badgeTone = -1;
            int tagTone = -1;
            Holder(TextView title, TextView subtitle, TextView badge, TextView tag) {
                this.title = title; this.subtitle = subtitle; this.badge = badge; this.tag = tag;
            }
        }

        RecycledItemAdapter(Context context, List<ListItem> items, List<Integer> indices) {
            this.context = context;
            this.p = palette(context);
            this.items = items;
            this.indices = indices;
        }

        @Override public int getCount() { return indices.size(); }
        @Override public Object getItem(int position) { return items.get(indices.get(position)); }
        @Override public long getItemId(int position) { return indices.get(position); }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            if (convertView == null) {
                LinearLayout row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(context, 6), dp(context, 10), dp(context, 6), dp(context, 10));
                row.setMinimumHeight(dp(context, 56));

                LinearLayout copy = new LinearLayout(context);
                copy.setOrientation(LinearLayout.VERTICAL);
                TextView title = text(context, "", 14, p.ink, true);
                title.setMaxLines(2);
                title.setEllipsize(TextUtils.TruncateAt.END);
                copy.addView(title, new LinearLayout.LayoutParams(-1, -2));

                TextView sub = text(context, "", 12, p.inkSecondary, false);
                sub.setMaxLines(1);
                sub.setEllipsize(TextUtils.TruncateAt.END);
                copy.addView(sub, space(context, -1, -2, 2));
                row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));

                LinearLayout chips = new LinearLayout(context);
                chips.setOrientation(LinearLayout.HORIZONTAL);
                chips.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams chipsLp = new LinearLayout.LayoutParams(-2, -2);
                chipsLp.setMarginStart(dp(context, 8));

                TextView tag = text(context, "", 11, p.inkSecondary, true);
                tag.setPadding(dp(context, 7), dp(context, 3), dp(context, 7), dp(context, 3));
                chips.addView(tag, new LinearLayout.LayoutParams(-2, -2));

                TextView badge = text(context, "", 11, p.ink, true);
                badge.setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 3));
                LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(-2, -2);
                badgeLp.setMarginStart(dp(context, 5));
                chips.addView(badge, badgeLp);
                row.addView(chips, chipsLp);

                h = new Holder(title, sub, badge, tag);
                row.setTag(h);
                convertView = row;
            } else {
                h = (Holder) convertView.getTag();
            }

            ListItem item = items.get(indices.get(position));
            h.title.setText(item.title);
            if (item.subtitle.isEmpty()) {
                h.subtitle.setVisibility(View.GONE);
            } else {
                h.subtitle.setVisibility(View.VISIBLE);
                h.subtitle.setText(item.subtitle);
            }
            if (item.badge.isEmpty()) {
                h.badge.setVisibility(View.GONE);
            } else {
                h.badge.setVisibility(View.VISIBLE);
                h.badge.setText(item.badge);
                if (h.badgeTone != item.badgeTone) {
                    h.badgeTone = item.badgeTone;
                    styleChip(h.badge, item.badgeTone);
                }
            }
            if (item.tag.isEmpty()) {
                h.tag.setVisibility(View.GONE);
            } else {
                h.tag.setVisibility(View.VISIBLE);
                h.tag.setText(item.tag);
                if (h.tagTone != item.tagTone) {
                    h.tagTone = item.tagTone;
                    styleChip(h.tag, item.tagTone);
                }
            }
            return convertView;
        }
    }

    /** Solid rounded skeleton placeholder bar with reduced-motion-safe pulse. */
    public static View skeleton(Context c, int widthDp, int heightDp) {
        Palette p = palette(c);
        View bar = new View(c);
        bar.setBackground(shape(c, p.surfaceRaised, Math.max(4, heightDp / 2)));
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                widthDp < 0 ? widthDp : dp(c, widthDp), dp(c, heightDp)));
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        UiMotion.pulse(bar);
        return bar;
    }

    /** Solid-card AlertDialog builder matching the active Light/Dark palette (zero glass blur). */
    public static AlertDialog.Builder dialog(Activity a, String title) {
        int theme = isDark(a)
                ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert;
        AlertDialog.Builder builder = new AlertDialog.Builder(a, theme);
        if (title != null && !title.isEmpty()) {
            builder.setTitle(UiText.text(title));
        }
        return builder;
    }

    public static AlertDialog show(AlertDialog dialog) {
        Window window = dialog.getWindow();
        if (window != null) {
            int state = window.getAttributes().softInputMode & ~WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST;
            window.setSoftInputMode(state | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            GlassWindows.dialog(window);
        }
        UiMotion.show(dialog);
        if (window != null && Build.VERSION.SDK_INT >= 29) {
            window.getDecorView().setForceDarkAllowed(false);
        }
        Palette p = palette(dialog.getContext());
        if (window != null) {
            tint(window.getDecorView(), p);
        }
        for (int id : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button b = dialog.getButton(id);
            if (b != null) {
                b.setTextColor(id == AlertDialog.BUTTON_POSITIVE ? p.accent : p.inkSecondary);
                b.setAllCaps(false);
                b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                b.setMinHeight(dp(b.getContext(), 48));
                UiMotion.bindPress(b, 0.95f);
            }
        }
        ListView list = dialog.getListView();
        if (list != null) {
            list.setDividerHeight(Math.max(1, dp(list.getContext(), 1)));
            list.setDivider(new ColorDrawable(p.border));
            list.setSelector(ripple(list.getContext(), Color.TRANSPARENT, 10));
            list.setScrollbarFadingEnabled(false);
            list.setPadding(0, dp(list.getContext(), 4), 0, dp(list.getContext(), 6));
            list.setClipToPadding(false);
            list.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                @Override public void onChildViewAdded(View parent, View child) { tint(child, p); }
                @Override public void onChildViewRemoved(View parent, View child) {}
            });
        }
        return dialog;
    }

    /** Hook target for glass_dialog_hooks.py (MainActivity & UpdateChecker native dialogs). */
    public static AlertDialog showNative(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        return show(dialog);
    }

    private static void tint(View view, Palette p) {
        if (view == null) return;
        if (view instanceof TextView) {
            TextView t = (TextView) view;
            if (!Boolean.TRUE.equals(t.getTag(STYLED_TEXT))) {
                int current = t.getCurrentTextColor();
                if (p.dark && (current == INK || current == 0xff162d38 || current == Color.BLACK)) {
                    t.setTextColor(p.ink);
                } else if (p.dark && (current == MUTED || current == 0xff304852)) {
                    t.setTextColor(p.inkSecondary);
                } else if (t.getId() == android.R.id.message) {
                    t.setTextColor(p.inkSecondary);
                } else if (!(view instanceof Button)) {
                    t.setTextColor(p.ink);
                }
            }
            if (view instanceof EditText) {
                t.setTextColor(p.ink);
                t.setHintTextColor(p.inkTertiary);
                if (usesSolidInputBackground(t.getBackground(), t.getTag(STYLED_INPUT))) {
                    t.setBackgroundTintList(null);
                } else {
                    t.setBackgroundTintList(ColorStateList.valueOf(p.accent));
                }
            } else if (view instanceof Switch) {
                styleSwitch(view.getContext(), (Switch) view);
            } else if (view instanceof CheckBox || view instanceof RadioButton) {
                t.setTextColor(p.ink);
                ((android.widget.CompoundButton) view).setButtonTintList(
                        new ColorStateList(
                                new int[][]{{android.R.attr.state_checked}, {}},
                                new int[]{p.accent, p.inkTertiary}));
            } else if (t.getId() == android.R.id.text1) {
                t.setTextColor(p.ink);
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                tint(group.getChildAt(i), p);
            }
        }
    }

    /** Solid rounded inputs must not inherit an accent BackgroundTintList that floods the fill. */
    static boolean usesSolidInputBackground(Drawable background, Object styledTag) {
        return Boolean.TRUE.equals(styledTag) || background == null || background instanceof GradientDrawable;
    }

    /** Solid rounded input box container for search and form dialogs. */
    public static LinearLayout inputBox(Activity a, String description, EditText field) {
        Palette p = palette(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(a, 22), dp(a, 10), dp(a, 22), dp(a, 10));
        if (description != null && !description.isEmpty()) {
            box.addView(text(a, description, 13, p.inkSecondary, false), space(a, -1, -2, 0));
        }
        field.setTextColor(p.ink);
        field.setHintTextColor(p.inkTertiary);
        field.setMinHeight(dp(a, 50));
        field.setPadding(dp(a, 14), dp(a, 12), dp(a, 14), dp(a, 12));
        field.setTag(STYLED_INPUT, true);
        field.setBackgroundTintList(null);
        Drawable blurred = outlinedShape(a, p.surfaceSubtle, p.border, RADIUS_ROW);
        GradientDrawable focused = shape(a, p.surfaceSubtle, RADIUS_ROW);
        focused.setStroke(Math.max(2, dp(a, 1.5f)), p.accent);
        UiMotion.bindFocus(field, field, blurred, focused);
        box.addView(field, space(a, -1, -2, description != null && !description.isEmpty() ? 12 : 4));
        return box;
    }

    public static Drawable mark(Context c, int kind) {
        return new Mark(c, kind, 22, palette(c).accent);
    }

    public static Drawable mark(Context c, int kind, int sizeDp, int color) {
        return new Mark(c, kind, sizeDp, color);
    }

    /** Geometric 24dp-grid stroke icons rendered cleanly at any DPI without bitmap scaling. */
    private static final class Mark extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path q = new Path();
        final int size, kind;
        private ColorStateList tint;

        Mark(Context c, int kind, int sizeDp, int color) {
            this.size = dp(c, sizeDp);
            this.kind = kind;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.85f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            setBounds(0, 0, size, size);
        }

        @Override public void setTintList(ColorStateList colors) {
            tint = colors;
            onStateChange(getState());
        }

        @Override public void setTint(int tintColor) {
            tint = ColorStateList.valueOf(tintColor);
            if (p.getColor() != tintColor) {
                p.setColor(tintColor);
                invalidateSelf();
            }
        }

        @Override public boolean isStateful() {
            return tint != null && tint.isStateful();
        }

        @Override protected boolean onStateChange(int[] state) {
            if (tint == null) return false;
            int color = tint.getColorForState(state, tint.getDefaultColor());
            if (p.getColor() == color) return false;
            p.setColor(color);
            invalidateSelf();
            return true;
        }

        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }

        @Override public void draw(Canvas canvas) {
            canvas.save();
            canvas.translate(getBounds().left, getBounds().top);
            canvas.scale(size / 24f, size / 24f);
            q.reset();
            switch (kind) {
                case PLAY:
                    q.moveTo(8, 5); q.lineTo(19, 12); q.lineTo(8, 19); q.close();
                    canvas.drawPath(q, p);
                    break;
                case STOP:
                    canvas.drawRoundRect(6, 6, 18, 18, 2.5f, 2.5f, p);
                    break;
                case DOWNLOAD:
                    canvas.drawLine(12, 3.5f, 12, 15, p);
                    q.moveTo(7.5f, 10.5f); q.lineTo(12, 15); q.lineTo(16.5f, 10.5f);
                    canvas.drawPath(q, p);
                    canvas.drawLine(5, 20, 19, 20, p);
                    break;
                case IMPORT:
                case FOLDER:
                    // Distinct folder-tray import icon (visually separate from Download arrow).
                    q.moveTo(3.5f, 7.5f); q.lineTo(9.5f, 7.5f); q.lineTo(11.5f, 9.5f);
                    q.lineTo(20.5f, 9.5f); q.lineTo(20.5f, 19f); q.lineTo(3.5f, 19f); q.close();
                    canvas.drawPath(q, p);
                    if (kind == IMPORT) {
                        canvas.drawLine(12, 12.5f, 12, 16.5f, p);
                        canvas.drawLine(10, 14.5f, 14, 14.5f, p);
                    }
                    break;
                case CLOUD:
                    // Distinct cloud/online globe icon for Phira Online & cloud sources.
                    q.moveTo(7, 18.5f);
                    q.lineTo(17.5f, 18.5f);
                    q.cubicTo(20.2f, 18.5f, 21.5f, 16.5f, 21f, 14.2f);
                    q.cubicTo(20.6f, 12.4f, 19.1f, 11.2f, 17.3f, 11.1f);
                    q.cubicTo(16.8f, 7.9f, 14.1f, 5.8f, 11.0f, 6.1f);
                    q.cubicTo(8.3f, 6.4f, 6.2f, 8.6f, 6.0f, 11.3f);
                    q.cubicTo(4.0f, 11.8f, 2.8f, 13.7f, 3.2f, 15.7f);
                    q.cubicTo(3.6f, 17.4f, 5.1f, 18.5f, 7, 18.5f);
                    canvas.drawPath(q, p);
                    break;
                case TRASH:
                    canvas.drawLine(5, 6, 19, 6, p);
                    canvas.drawRoundRect(7, 6, 17, 21, 2, 2, p);
                    canvas.drawLine(10, 3, 14, 3, p);
                    canvas.drawLine(10, 10, 10, 17, p);
                    canvas.drawLine(14, 10, 14, 17, p);
                    break;
                case VIDEO:
                    canvas.drawRoundRect(3, 6, 16, 18, 3, 3, p);
                    q.moveTo(16, 10); q.lineTo(21, 7); q.lineTo(21, 17); q.lineTo(16, 14);
                    canvas.drawPath(q, p);
                    break;
                case SHIELD:
                    q.moveTo(12, 3); q.lineTo(20, 6); q.lineTo(19, 14);
                    q.quadTo(17, 19, 12, 22); q.quadTo(7, 19, 5, 14); q.lineTo(4, 6); q.close();
                    canvas.drawPath(q, p);
                    q.reset();
                    q.moveTo(8.5f, 12); q.lineTo(11, 14.5f); q.lineTo(16, 9.5f);
                    canvas.drawPath(q, p);
                    break;
                case SETTINGS:
                    canvas.drawCircle(12, 12, 6.8f, p);
                    canvas.drawCircle(12, 12, 2.5f, p);
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4.0;
                        canvas.drawLine(
                                12 + (float) Math.cos(a) * 7.8f, 12 + (float) Math.sin(a) * 7.8f,
                                12 + (float) Math.cos(a) * 10f, 12 + (float) Math.sin(a) * 10f, p);
                    }
                    break;
                case HISTORY:
                    canvas.drawCircle(12, 12, 9, p);
                    canvas.drawLine(12, 6.5f, 12, 12, p);
                    canvas.drawLine(12, 12, 16, 14.5f, p);
                    break;
                case SEARCH:
                    canvas.drawCircle(10.5f, 10.5f, 6.5f, p);
                    canvas.drawLine(15.5f, 15.5f, 20.5f, 20.5f, p);
                    break;
                case INFO:
                    canvas.drawCircle(12, 12, 9, p);
                    canvas.drawLine(12, 11, 12, 16.5f, p);
                    canvas.drawCircle(12, 7.8f, 0.5f, p);
                    break;
                case ALERT:
                    q.moveTo(12, 4); q.lineTo(21, 19.5f); q.lineTo(3, 19.5f); q.close();
                    canvas.drawPath(q, p);
                    canvas.drawLine(12, 9.5f, 12, 14, p);
                    canvas.drawCircle(12, 16.8f, 0.5f, p);
                    break;
                case UPDATE:
                    canvas.drawArc(4.5f, 4.5f, 19.5f, 19.5f, -45, 290, false, p);
                    q.moveTo(15.5f, 4.5f); q.lineTo(19.5f, 4.5f); q.lineTo(19.5f, 8.5f);
                    canvas.drawPath(q, p);
                    break;
                case THEME:
                    q.moveTo(15.5f, 4.5f);
                    q.cubicTo(10.2f, 5.2f, 7.8f, 11.2f, 10.5f, 15.8f);
                    q.cubicTo(12.2f, 18.6f, 15.8f, 19.8f, 19.2f, 18.4f);
                    q.cubicTo(16.0f, 21.2f, 10.5f, 21.0f, 7.2f, 17.6f);
                    q.cubicTo(3.8f, 14.2f, 4.0f, 8.4f, 7.8f, 5.4f);
                    q.cubicTo(10.0f, 3.6f, 13.0f, 3.4f, 15.5f, 4.5f);
                    canvas.drawPath(q, p);
                    break;
                case SUN:
                    canvas.drawCircle(12, 12, 4.5f, p);
                    for (int i = 0; i < 8; i++) {
                        double a = i * Math.PI / 4.0;
                        canvas.drawLine(
                                12 + (float) Math.cos(a) * 7.2f, 12 + (float) Math.sin(a) * 7.2f,
                                12 + (float) Math.cos(a) * 9.8f, 12 + (float) Math.sin(a) * 9.8f, p);
                    }
                    break;
                case SLIDERS:
                    canvas.drawLine(4, 7, 20, 7, p);
                    canvas.drawLine(4, 12, 20, 12, p);
                    canvas.drawLine(4, 17, 20, 17, p);
                    canvas.drawCircle(9, 7, 2, p);
                    canvas.drawCircle(15, 12, 2, p);
                    canvas.drawCircle(10, 17, 2, p);
                    break;
                case CHEVRON_DOWN:
                    q.moveTo(6.5f, 9.5f); q.lineTo(12, 15); q.lineTo(17.5f, 9.5f);
                    canvas.drawPath(q, p);
                    break;
                case CHEVRON_RIGHT:
                    q.moveTo(9.5f, 6.5f); q.lineTo(15, 12); q.lineTo(9.5f, 17.5f);
                    canvas.drawPath(q, p);
                    break;
                case CHECK:
                    q.moveTo(5.5f, 12.5f); q.lineTo(10, 17); q.lineTo(18.5f, 7.5f);
                    canvas.drawPath(q, p);
                    break;
                case CLOSE:
                    canvas.drawLine(6.5f, 6.5f, 17.5f, 17.5f, p);
                    canvas.drawLine(17.5f, 6.5f, 6.5f, 17.5f, p);
                    break;
                case SPARK:
                    q.moveTo(12, 3.5f); q.lineTo(14, 10); q.lineTo(20.5f, 12);
                    q.lineTo(14, 14); q.lineTo(12, 20.5f); q.lineTo(10, 14);
                    q.lineTo(3.5f, 12); q.lineTo(10, 10); q.close();
                    canvas.drawPath(q, p);
                    break;
                case LIBRARY:
                default:
                    canvas.drawRoundRect(4, 5, 20, 20, 3, 3, p);
                    canvas.drawLine(8.5f, 5, 8.5f, 20, p);
                    canvas.drawLine(11.5f, 10, 16.5f, 10, p);
                    canvas.drawLine(11.5f, 14.5f, 16.5f, 14.5f, p);
                    break;
            }
            canvas.restore();
        }

        @Override public void setAlpha(int alpha) { p.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
