package io.github.phiscript.root;

import static io.github.phiscript.i18n.AdditionalEnglish.tr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import io.github.phiscript.AppSettings;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.assets.ChartLibrary;
import io.github.phiscript.assets.ChartLocation;
import io.github.phiscript.assets.ExternalCharts;
import io.github.phiscript.assets.PhiraLibrary;
import io.github.phiscript.input.PreparedChartStore;
import io.github.phiscript.input.PreparedTrajectory;
import io.github.phiscript.input.TouchService;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Three solid-card pages (Performance, Library, Settings & About) with independent scroll
 * positions, unified dual-theme tokens, and one exclusive Apple Liquid Glass floating dock.
 */
public final class HomeScreen {
    private static final int PERFORMANCE = 0, LIBRARY = 1, SETTINGS = 2;

    private final Activity activity;
    private final LinearLayout root;
    private UiDesign.Palette palette;

    private TextView badge, backendPill, summary, phigrosCount, phigrosSourcePill;
    private TextView phiraCount, phiraOnlinePill, libraryTotalPill, cacheStatPill;
    private TextView permission, settingsPermission, mode, modeTitle, recordingProfile;
    private LinearLayout summaryBox, recordingSettings;
    private EditText librarySearchInput;
    private Button primary;
    private Switch recording;

    private final ScrollView[] pages = new ScrollView[3];
    private final TextView[] tabs = new TextView[3];
    private final List<View> libraryActions = new ArrayList<>();
    private GlassStage stageView;
    private GlassTabs dockTabs;
    private int primaryState = -1, selectedPage = -1, statusTone = -1;
    private boolean motionPaused;
    private boolean cacheStatsLoaded;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (RootPanel.alive(activity) && root.isAttachedToWindow() && root.hasWindowFocus()) {
                update();
                root.postDelayed(this, 700);
            }
        }
    };
    private final ViewTreeObserver.OnWindowFocusChangeListener focusChanged = this::scheduleRefresh;

    private HomeScreen(Activity activity, LinearLayout root) {
        this.activity = activity;
        this.root = root;
        this.palette = UiDesign.palette(activity);
    }

    private void scheduleRefresh(boolean focused) {
        root.removeCallbacks(ticker);
        if (focused) root.post(ticker);
    }

    private void observeFocus() {
        root.getViewTreeObserver().addOnWindowFocusChangeListener(focusChanged);
        scheduleRefresh(root.hasWindowFocus());
    }

    public static void attach(Activity a) {
        io.github.phiscript.i18n.UiText.attach(a);
        io.github.phiscript.GamePackages.init(a);
        LinearLayout root = find(a.findViewById(android.R.id.content));
        if (root == null || root.getTag() instanceof HomeScreen) return;
        HomeScreen home = new HomeScreen(a, root);
        root.setTag(home);
        home.unwrapRoot();
        home.build();
        ExternalCharts.attach(a);
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { home.observeFocus(); }
            @Override public void onViewDetachedFromWindow(View v) {
                ViewTreeObserver observer = root.getViewTreeObserver();
                if (observer.isAlive()) observer.removeOnWindowFocusChangeListener(home.focusChanged);
                home.scheduleRefresh(false);
                UiMotion.cancelTree(root);
            }
        });
        if (root.isAttachedToWindow()) home.observeFocus();
    }

    public static void refresh(Activity a) {
        LinearLayout root = find(a.findViewById(android.R.id.content));
        if (root != null && root.getTag() instanceof HomeScreen) {
            HomeScreen home = (HomeScreen) root.getTag();
            home.cacheStatsLoaded = false;
            home.update();
        }
    }

    private void unwrapRoot() {
        if (!(root.getParent() instanceof ScrollView)) return;
        ScrollView old = (ScrollView) root.getParent();
        if (!(old.getParent() instanceof ViewGroup)) return;
        ViewGroup parent = (ViewGroup) old.getParent();
        int at = parent.indexOfChild(old);
        ViewGroup.LayoutParams layout = old.getLayoutParams();
        old.removeView(root);
        parent.removeView(old);
        parent.addView(root, at, layout);
    }

    private static LinearLayout find(View v) {
        if (v instanceof LinearLayout && ((LinearLayout) v).getOrientation() == LinearLayout.VERTICAL) {
            return (LinearLayout) v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                LinearLayout r = find(g.getChildAt(i));
                if (r != null) return r;
            }
        }
        return null;
    }

    private String w(String zh, String en) {
        return UiDesign.words(zh, en);
    }

    private String versionLabel() {
        try {
            PackageInfo info = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            if (!TextUtils.isEmpty(info.versionName)) return "v" + info.versionName;
        } catch (Exception ignored) {}
        return "";
    }

    private String fullVersionDetail() {
        try {
            PackageInfo info = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
            long code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            return "PhigrosScript " + (info.versionName == null ? "" : info.versionName) + " (" + code + ")";
        } catch (Exception ignored) {
            return "PhigrosScript";
        }
    }

    private LinearLayout page(FrameLayout viewport, int index, String title, View trailingAccessory) {
        ScrollView scroll = new ScrollView(activity);
        pages[index] = scroll;
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setTag(index == PERFORMANCE ? "data-performance-page"
                : index == LIBRARY ? "data-library-page" : "data-settings-page");
        viewport.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        scroll.setVisibility(View.GONE);

        LinearLayout content = new LinearLayout(activity) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                int side = Math.max(dp(width < dp(360) ? 14 : 18), (width - dp(920)) / 2);
                if (getPaddingLeft() != side) setPadding(side, dp(18), side, dp(22));
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        content.setOrientation(LinearLayout.VERTICAL);
        // Keep page containers focusable before descendants so embedded EditText inputs never steal initial focus.
        content.setFocusable(true);
        content.setFocusableInTouchMode(true);
        content.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        LinearLayout brand = new LinearLayout(activity);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.setPadding(dp(2), dp(2), dp(2), dp(4));
        content.addView(brand, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout logoFrame = new FrameLayout(activity);
        logoFrame.setBackground(UiDesign.outlinedShape(activity, palette.surface, palette.border, 10));
        int logoBox = dp(34);
        ImageView logo = new ImageView(activity);
        logo.setImageResource(activity.getApplicationInfo().icon);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER);
        logoFrame.addView(logo, iconLp);
        brand.addView(logoFrame, new LinearLayout.LayoutParams(logoBox, logoBox));

        TextView heading = UiDesign.heading(activity, title, 25);
        LinearLayout.LayoutParams flexible = new LinearLayout.LayoutParams(0, -2, 1f);
        flexible.setMarginStart(dp(10));
        flexible.setMarginEnd(dp(8));
        brand.addView(heading, flexible);

        if (trailingAccessory != null) {
            brand.addView(trailingAccessory, new LinearLayout.LayoutParams(-2, -2));
        } else {
            String version = versionLabel();
            if (!version.isEmpty()) {
                TextView badgeVer = UiDesign.text(activity, version, 11, palette.inkSecondary, true);
                badgeVer.setBackground(UiDesign.outlinedShape(activity, palette.surface, palette.border, 12));
                badgeVer.setPadding(dp(9), dp(4), dp(9), dp(4));
                brand.addView(badgeVer, new LinearLayout.LayoutParams(-2, -2));
            }
        }
        if (Build.VERSION.SDK_INT >= 28) {
            scroll.setAccessibilityPaneTitle(title);
        }
        return content;
    }

    private void navigation(GlassStage stage) {
        FrameLayout controls = new FrameLayout(activity) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                if (getChildCount() > 0) {
                    int available = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
                    LayoutParams slot = (LayoutParams) getChildAt(0).getLayoutParams();
                    int margin = Math.max(dp(16), (available - dp(410)) / 2);
                    slot.leftMargin = margin;
                    slot.rightMargin = margin;
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        stage.addView(controls, new FrameLayout.LayoutParams(-1, -1));

        GlassTabs bar = new GlassTabs(activity);
        dockTabs = bar;
        bar.setGravity(Gravity.CENTER);
        bar.setBackground(GlassSurface.dock(activity));
        if (Build.VERSION.SDK_INT >= 28) {
            bar.setElevation(dp(8));
            bar.setOutlineAmbientShadowColor(palette.dark ? 0x44000000 : 0x1c0e1c26);
            bar.setOutlineSpotShadowColor(palette.dark ? 0x66000000 : 0x260e1c26);
        } else {
            bar.setElevation(dp(3));
        }
        bar.setPadding(dp(7), dp(5), dp(7), dp(5));
        bar.setOnTabSelectedListener(this::selectPage);

        FrameLayout.LayoutParams dock = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        dock.setMargins(dp(16), dp(4), dp(16), dp(10));
        controls.addView(bar, dock);

        navItem(bar, PERFORMANCE, w("演奏", "Play"), UiDesign.PLAY);
        navItem(bar, LIBRARY, w("谱库", "Library"), UiDesign.LIBRARY);
        navItem(bar, SETTINGS, w("设置", "Settings"), UiDesign.SETTINGS);

        stage.setDock(bar);
        for (ScrollView page : pages) stage.followScroll(page);

        Runnable updateScrollPadding = () -> {
            int dockHeight = dock.bottomMargin + bar.getHeight() + dp(14);
            for (ScrollView page : pages) HomeInsets.padPage(page, controls, dockHeight);
        };
        bar.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            updateScrollPadding.run();
            stage.invalidate();
        });
        HomeInsets.install(activity.getWindow(), root, controls, updateScrollPadding);
    }

    private void navItem(LinearLayout bar, int index, String label, int kind) {
        Button tab = new Button(activity);
        tabs[index] = tab;
        tab.setText(io.github.phiscript.i18n.UiText.text(label));
        tab.setAllCaps(false);
        tab.setTextSize(12);
        tab.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        tab.setStateListAnimator(null);
        tab.setMinWidth(0);
        tab.setMinimumWidth(0);
        tab.setGravity(Gravity.CENTER);
        tab.setMinHeight(dp(50));
        tab.setMinimumHeight(dp(50));
        tab.setPadding(dp(4), dp(5), dp(4), dp(5));
        tab.setCompoundDrawablesWithIntrinsicBounds(null, UiDesign.mark(activity, kind, 20, palette.inkSecondary), null, null);
        tab.setCompoundDrawablePadding(dp(2));
        tab.setFocusable(true);
        tab.setTag(index == PERFORMANCE ? "data-tab-performance"
                : index == LIBRARY ? "data-tab-library" : "data-tab-settings");
        tab.setBackground(UiDesign.ripple(activity, Color.TRANSPARENT, 26));
        tab.setContentDescription(io.github.phiscript.i18n.UiText.text(label));
        tab.setOnClickListener(v -> selectPage(index));
        LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, -2, 1f);
        if (index > 0) slot.setMarginStart(dp(3));
        bar.addView(tab, slot);
    }

    private void selectPage(int index) {
        if (index < 0 || index >= pages.length || index == selectedPage) return;
        int direction = selectedPage < 0 ? 0 : (index > selectedPage ? 1 : -1);
        View prev = selectedPage >= 0 ? pages[selectedPage] : null;
        if (direction == 0) {
            UiMotion.switchPage(prev, pages[index]);
        } else {
            UiMotion.switchPage(prev, pages[index], direction);
        }
        dockTabs.select(index, selectedPage >= 0);
        selectedPage = index;
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setSelected(i == index);
        }
        if (stageView != null) stageView.onPageChanged();
        if (librarySearchInput != null && librarySearchInput.hasFocus()) {
            librarySearchInput.clearFocus();
        }
        View pageContent = pages[index].getChildAt(0);
        if (pageContent != null) pageContent.requestFocus();
        if (index == LIBRARY && !cacheStatsLoaded) refreshCacheStatistics();
        activity.getPreferences(0).edit().putInt("home_page", index).apply();
    }

    private void build() {
        TextView oldStatus = field("statusView"), oldAccess = field("accessibilityView"), oldLog = field("logView");
        palette = UiDesign.palette(activity);
        UiDesign.applyActivityTheme(activity);
        root.removeAllViews();
        root.setBackground(null);
        root.setPadding(0, 0, 0, 0);
        root.setGravity(Gravity.TOP);

        GlassStage stage = new GlassStage(activity);
        stageView = stage;
        root.addView(stage, new LinearLayout.LayoutParams(-1, -1));
        FrameLayout viewport = stage.pages;
        GlassWindows.home(activity.getWindow(), viewport);

        // Quick appearance toggle button in Performance header (Sun in Dark mode, Moon in Light mode).
        FrameLayout themeToggle = UiDesign.iconButton(
                activity, palette.dark ? UiDesign.SUN : UiDesign.THEME,
                palette.dark ? w("切换到浅色模式", "Switch to light theme") : w("切换到深色模式", "Switch to dark theme"),
                this::cycleTheme);
        LinearLayout performance = page(viewport, PERFORMANCE, w("演奏台", "Performance"), themeToggle);

        libraryTotalPill = UiDesign.pill(activity, w("谱库", "Library"), UiDesign.TONE_NEUTRAL);
        LinearLayout library = page(viewport, LIBRARY, w("谱库", "Library"), libraryTotalPill);

        LinearLayout settingsPage = page(viewport, SETTINGS, w("设置", "Settings"), null);

        buildPerformancePage(performance, oldStatus, oldAccess, oldLog);
        buildLibraryPage(library);
        buildSettingsPage(settingsPage);

        navigation(stage);
        int savedPage = activity.getPreferences(0).getInt("home_page", PERFORMANCE);
        if (savedPage < 0 || savedPage >= pages.length) savedPage = PERFORMANCE;
        selectPage(savedPage);
        update();
    }

    private void buildPerformancePage(LinearLayout performance, TextView oldStatus, TextView oldAccess, TextView oldLog) {
        LinearLayout playTools = panels(performance);

        // Card 1: Hero Solid Transport Card
        LinearLayout transport = card(playTools);
        LinearLayout statusRow = new LinearLayout(activity);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        transport.addView(statusRow, new LinearLayout.LayoutParams(-1, -2));

        badge = UiDesign.pill(activity, w("待机", "Idle"), UiDesign.TONE_NEUTRAL);
        badge.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        statusRow.addView(badge, new LinearLayout.LayoutParams(-2, -2));

        View spacer = new View(activity);
        statusRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        backendPill = UiDesign.text(activity, "", 11, palette.inkSecondary, true);
        backendPill.setBackground(UiDesign.outlinedShape(activity, palette.surfaceSubtle, palette.border, 12));
        backendPill.setPadding(dp(9), dp(4), dp(9), dp(4));
        statusRow.addView(backendPill, new LinearLayout.LayoutParams(-2, -2));

        // Interactive Solid Mode Selector Well
        LinearLayout modeBox = new LinearLayout(activity);
        modeBox.setGravity(Gravity.CENTER_VERTICAL);
        modeBox.setBackground(UiDesign.ripple(activity, palette.surfaceSubtle, UiDesign.RADIUS_CONTROL));
        modeBox.setPadding(dp(14), dp(12), dp(12), dp(12));
        modeBox.setMinimumHeight(dp(58));
        modeBox.setFocusable(true);
        modeBox.setClickable(true);
        modeBox.setOnClickListener(v -> PlayEntry.choose(activity));
        UiMotion.bindPress(modeBox, 0.975f);

        LinearLayout modeCopy = new LinearLayout(activity);
        modeCopy.setOrientation(LinearLayout.VERTICAL);
        modeCopy.addView(UiDesign.eyebrow(activity, w("当前演奏模式", "PLAYBACK MODE")));
        mode = UiDesign.text(activity, "", 19, palette.ink, true);
        mode.setLetterSpacing(-0.015f);
        modeCopy.addView(mode, params(-1, -2, 3));
        modeBox.addView(modeCopy, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView chevron = new TextView(activity);
        chevron.setCompoundDrawablesWithIntrinsicBounds(
                UiDesign.mark(activity, UiDesign.CHEVRON_DOWN, 20, palette.inkSecondary), null, null, null);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        modeBox.addView(chevron, new LinearLayout.LayoutParams(-2, -2));
        modeTitle = mode;
        transport.addView(modeBox, params(-1, -2, 12));

        // Solid inset live status / feedback container
        summaryBox = new LinearLayout(activity);
        summaryBox.setOrientation(LinearLayout.VERTICAL);
        summaryBox.setBackground(UiDesign.outlinedShape(activity, palette.surfaceSubtle, palette.border, UiDesign.RADIUS_ROW));
        summaryBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        summary = UiDesign.text(activity, "", 13, palette.inkSecondary, false);
        summary.setMinHeight(dp(36));
        summaryBox.addView(summary, new LinearLayout.LayoutParams(-1, -2));
        transport.addView(summaryBox, params(-1, -2, 10));

        // Primary Start / Stop / Cancel CTA
        primary = action(transport, w("开始打谱", "Start performance"), true, () -> {
            if (RootPhiraImport.isBusy() || PhiraImportControl.isBusy()) {
                RootPhiraImport.cancel();
                PhiraImportControl.cancel();
            } else if (RuntimeState.INSTANCE.getRunning().get() || ManualChartControl.isOpen()) {
                AutoEntry.stop(activity);
            } else {
                PlayEntry.start(activity, false);
            }
            update();
        });
        primary.setTag("data-primary-transport");

        // Compact bottom helper row + Preview quick action
        LinearLayout transportFooter = new LinearLayout(activity);
        transportFooter.setGravity(Gravity.CENTER_VERTICAL);
        TextView hint = UiDesign.text(activity, w("保持游戏横屏 · 音量减键停止", "Keep landscape · Vol-down stops"),
                12, palette.inkTertiary, false);
        transportFooter.addView(hint, new LinearLayout.LayoutParams(0, -2, 1f));
        Button previewChip = UiDesign.chipButton(activity, w("只识别预览", "Preview"), UiDesign.SPARK,
                () -> PlayEntry.start(activity, true));
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(-2, -2);
        previewLp.setMarginStart(dp(8));
        transportFooter.addView(previewChip, previewLp);
        transport.addView(transportFooter, params(-1, -2, 10));

        // Card 2: Solid Recording Card
        LinearLayout video = card(playTools);
        video.addView(UiDesign.eyebrow(activity, w("录屏", "RECORDING")));
        recording = new Switch(activity);
        recording.setText(w("演奏时自动录屏", "Record performances"));
        recording.setTextSize(16);
        recording.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        recording.setMinHeight(dp(48));
        recording.setSwitchPadding(dp(10));
        recording.setPadding(0, dp(4), 0, dp(4));
        UiDesign.styleSwitch(activity, recording);
        recording.setChecked(new AppSettings(activity).flag("recording_on_play", true));
        video.addView(recording, params(-1, -2, 4));
        recording.setOnCheckedChangeListener((v, on) -> {
            if (!RuntimeState.INSTANCE.getRunning().get() && !RootPanel.isBusy()) {
                new AppSettings(activity).saveFlag("recording_on_play", on);
                UiMotion.feedbackSuccess(recording);
            }
        });
        video.addView(UiDesign.divider(activity));
        recordingProfile = UiDesign.text(activity, "", 12, palette.inkSecondary, false);
        recordingSettings = UiDesign.rowWithDetail(activity, UiDesign.VIDEO, w("画质与声音", "Video & audio"),
                recordingProfile, () -> io.github.phiscript.record.RecordingSettings.show(activity));
        recordingSettings.setTag("data-recording-settings");
        video.addView(recordingSettings, new LinearLayout.LayoutParams(-1, -2));
        video.addView(UiDesign.row(activity, UiDesign.HISTORY, w("最近录屏", "Recent recordings"),
                w("查看或分享已保存的视频", "View or share saved videos"), () -> {
                    try {
                        activity.startActivity(io.github.phiscript.record.RecordingFiles.view(activity));
                    } catch (Exception e) {
                        RootPanel.message(activity, tr("录屏位置"),
                                tr("Android 10+：Movies/PhigrosScript；Android 8/9：应用录屏目录。\n\n") + e.getMessage());
                    }
                }), new LinearLayout.LayoutParams(-1, -2));

        // Second Row: Access Summary + Diagnostics Log
        LinearLayout systemTools = panels(performance);

        LinearLayout controls = card(systemTools);
        label(controls, w("权限与快捷入口", "Access & shortcuts"));
        permission = UiDesign.text(activity, "", 12, palette.inkSecondary, false);
        permission.setBackground(UiDesign.outlinedShape(activity, palette.surfaceSubtle, palette.border, UiDesign.RADIUS_ROW));
        permission.setPadding(dp(12), dp(9), dp(12), dp(9));
        controls.addView(permission, params(-1, -2, 10));
        controls.addView(UiDesign.row(activity, UiDesign.SHIELD, w("权限与触控", "Permissions & input"),
                w("无障碍、悬浮窗与 Root", "Accessibility, overlay and Root"), this::permissions), params(-1, -2, 6));
        controls.addView(UiDesign.row(activity, UiDesign.PLAY, w("启动 Phira Pro", "Open Phira Pro"),
                w("切换并打开 Phira Pro", "Switch to and launch Phira Pro"),
                () -> GameLaunch.phira(activity, true, true)), new LinearLayout.LayoutParams(-1, -2));
        controls.addView(UiDesign.row(activity, UiDesign.SETTINGS, w("设置与工具", "Settings & tools"),
                w("校准、识别、手势、主题与语言", "Calibration, recognition, gestures, theme & language"),
                () -> selectPage(SETTINGS)), new LinearLayout.LayoutParams(-1, -2));

        // Collapsible Solid Diagnostics / Activity Log Card
        LinearLayout diagnostics = card(systemTools);
        LinearLayout details = new LinearLayout(activity);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setVisibility(View.GONE);
        details.setBackground(UiDesign.outlinedShape(activity, palette.surfaceSubtle, palette.border, UiDesign.RADIUS_ROW));
        details.setPadding(dp(12), dp(8), dp(12), dp(8));

        LinearLayout expandRow = new LinearLayout(activity);
        expandRow.setGravity(Gravity.CENTER_VERTICAL);
        expandRow.setMinimumHeight(dp(46));
        expandRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        expandRow.setBackground(UiDesign.ripple(activity, Color.TRANSPARENT, UiDesign.RADIUS_ROW));
        expandRow.setFocusable(true);
        expandRow.setClickable(true);
        TextView expandLabel = UiDesign.text(activity, w("运行记录", "Activity log"), 15, palette.ink, true);
        expandRow.addView(expandLabel, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView expandState = UiDesign.text(activity, w("展开", "Show"), 12, palette.inkSecondary, true);
        expandState.setPadding(dp(8), dp(4), dp(8), dp(4));
        expandState.setBackground(UiDesign.shape(activity, palette.surfaceSubtle, 10));
        expandRow.addView(expandState, new LinearLayout.LayoutParams(-2, -2));
        expandRow.setContentDescription(w("展开运行记录", "Expand activity log"));
        expandRow.setOnClickListener(v -> {
            boolean open = !UiMotion.expanded(details);
            UiMotion.toggle(details, open);
            UiMotion.state(expandState, open ? w("收起", "Hide") : w("展开", "Show"));
            expandRow.setContentDescription(open ? w("收起运行记录", "Collapse activity log") : w("展开运行记录", "Expand activity log"));
        });
        UiMotion.bindPress(expandRow, 0.975f);
        diagnostics.addView(expandRow, new LinearLayout.LayoutParams(-1, -2));
        diagnostics.addView(details, params(-1, -2, 8));

        for (TextView v : new TextView[]{oldStatus, oldAccess, oldLog}) {
            if (v != null) {
                if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
                v.setTextColor(palette.inkSecondary);
                v.setTextSize(12);
                v.setTypeface(Typeface.MONOSPACE);
                v.setPadding(0, dp(6), 0, dp(6));
                details.addView(v, new LinearLayout.LayoutParams(-1, -2));
            }
        }
    }

    private void buildLibraryPage(LinearLayout library) {
        // Inline Solid Search Card (Section 4.3 Search)
        LinearLayout searchCard = card(library);
        LinearLayout searchRow = new LinearLayout(activity);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.setPadding(dp(12), dp(4), dp(8), dp(4));
        searchRow.setMinimumHeight(dp(48));

        Drawable blurredSearch = UiDesign.outlinedShape(activity, palette.surfaceSubtle, palette.border, UiDesign.RADIUS_CONTROL);
        GradientDrawable focusedSearch = UiDesign.shape(activity, palette.surfaceSubtle, UiDesign.RADIUS_CONTROL);
        focusedSearch.setStroke(Math.max(2, dp(1.5f)), palette.accent);

        TextView searchIcon = new TextView(activity);
        searchIcon.setCompoundDrawablesWithIntrinsicBounds(
                UiDesign.mark(activity, UiDesign.SEARCH, 18, palette.inkTertiary), null, null, null);
        searchIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        searchRow.addView(searchIcon, new LinearLayout.LayoutParams(-2, -2));

        EditText searchInput = new EditText(activity);
        librarySearchInput = searchInput;
        searchInput.setSingleLine(true);
        searchInput.setBackground(null);
        searchInput.setBackgroundTintList(null);
        searchInput.setHint(w("搜索 Phigros 曲名、ID 或难度…", "Search Phigros title, ID or difficulty…"));
        searchInput.setTextColor(palette.ink);
        searchInput.setHintTextColor(palette.inkTertiary);
        searchInput.setTextSize(14);
        searchInput.setPadding(dp(10), dp(10), dp(8), dp(10));
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        UiMotion.bindFocus(searchInput, searchRow, blurredSearch, focusedSearch);
        searchRow.addView(searchInput, new LinearLayout.LayoutParams(0, -2, 1f));

        Button goSearch = UiDesign.chipButtonStyled(activity, w("查找", "Search"), -1, true,
                () -> quickSearchPhigros(searchInput.getText().toString()));
        searchRow.addView(goSearch, new LinearLayout.LayoutParams(-2, -2));

        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                quickSearchPhigros(searchInput.getText().toString());
                return true;
            }
            return false;
        });
        searchCard.addView(searchRow, new LinearLayout.LayoutParams(-1, -2));

        // Quick library search/discovery chips
        LinearLayout searchChips = new LinearLayout(activity);
        searchChips.setOrientation(LinearLayout.HORIZONTAL);
        Button chipPhigros = UiDesign.chipButton(activity, w("手选 Phigros", "Pick Phigros"), UiDesign.LIBRARY,
                () -> RootPanel.choose(activity));
        Button chipSwordalt = UiDesign.chipButton(activity, w("Swordalt 原谱", "Swordalt"), UiDesign.DOWNLOAD,
                () -> io.github.phiscript.assets.SwordaltLibraryUi.open(activity));
        Button chipPhira = UiDesign.chipButton(activity, w("Phira 在线", "Phira Online"), UiDesign.SEARCH,
                () -> OnlinePhiraLibraryUi.open(activity));
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, -2, 1f);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, -2, 1f);
        c2.setMarginStart(dp(6));
        LinearLayout.LayoutParams c3 = new LinearLayout.LayoutParams(0, -2, 1f);
        c3.setMarginStart(dp(6));
        searchChips.addView(chipPhigros, c1);
        searchChips.addView(chipSwordalt, c2);
        searchChips.addView(chipPhira, c3);
        libraryActions.add(chipPhigros);
        libraryActions.add(chipSwordalt);
        libraryActions.add(chipPhira);
        searchCard.addView(searchChips, params(-1, -2, 10));

        // Row 1: Phigros + Phira Solid Library Cards
        LinearLayout libraries = panels(library);

        LinearLayout phigros = card(libraries);
        phigrosSourcePill = UiDesign.pill(activity, "", UiDesign.TONE_ACCENT);
        phigrosCount = libraryHeader(phigros, "Phigros", false, phigrosSourcePill);
        triad(phigros, "Phigros",
                new String[]{w("下载", "Get charts"), w("导入", "Import"), w("删除 / 清理", "Delete")},
                new Runnable[]{this::downloadCharts, this::importCharts, () -> PhigrosLibraryManagement.open(activity)},
                new String[]{"data-phigros-download", "data-import", "data-phigros-delete"});

        LinearLayout phira = card(libraries);
        phiraOnlinePill = UiDesign.pill(activity, "", UiDesign.TONE_NEUTRAL);
        phiraCount = libraryHeader(phira, "Phira / Pro", true, phiraOnlinePill);
        triad(phira, "Phira / Pro",
                new String[]{w("在线谱库", "Online"), w("导入", "Import"), w("删除", "Delete")},
                new Runnable[]{
                        () -> OnlinePhiraLibraryUi.open(activity),
                        () -> { if (!RootPanel.blocked(activity)) invoke(activity, "choosePhira"); },
                        () -> PhiraLibraryManagement.open(activity)
                },
                new String[]{"data-phira-online", "data-phira-import", "data-phira-delete"});

        // Row 2: Gesture Preparation, Cache & Library Updates Solid Card
        LinearLayout prepCard = card(library);
        LinearLayout prepHead = new LinearLayout(activity);
        prepHead.setGravity(Gravity.CENTER_VERTICAL);
        TextView prepTitle = UiDesign.heading(activity, w("触点预计算与缓存", "Touch preparation & cache"), 17);
        prepHead.addView(prepTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        cacheStatPill = UiDesign.pill(activity, w("读取缓存…", "Reading cache…"), UiDesign.TONE_NEUTRAL);
        prepHead.addView(cacheStatPill, new LinearLayout.LayoutParams(-2, -2));
        prepCard.addView(prepHead, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout prepare = UiDesign.row(activity, UiDesign.SLIDERS,
                w("预计算触点", "Prepare touch points"),
                w("调整手势参数或范围后，重新计算已缓存谱面", "Recalculate touch points after changing settings"),
                () -> PreparedChartsUi.open(activity));
        prepare.setTag("data-prepare-charts");
        prepCard.addView(prepare, params(-1, -2, 8));
        libraryActions.add(prepare);

        LinearLayout updateCatalog = UiDesign.row(activity, UiDesign.UPDATE,
                w("谱库目录与更新", "Library catalog & updates"),
                w("更新 Swordalt 原谱清单、噪域统计或导入离线包", "Update Swordalt catalog, noise stats or offline ZIPs"),
                () -> io.github.phiscript.assets.SwordaltLibraryUi.open(activity));
        prepCard.addView(updateCatalog, new LinearLayout.LayoutParams(-1, -2));
        libraryActions.add(updateCatalog);

        LinearLayout offlinePack = UiDesign.row(activity, UiDesign.DOWNLOAD,
                w("离线触点整包", "Offline touch packs"),
                w("小飞机网盘预计算触点包与原谱整包", "Feijipan prepared touch ZIP & full original chart ZIP"),
                () -> io.github.phiscript.assets.SwordaltLibraryUi.openFeijipan(activity));
        prepCard.addView(offlinePack, new LinearLayout.LayoutParams(-1, -2));
        libraryActions.add(offlinePack);

        LinearLayout cacheClean = UiDesign.row(activity, UiDesign.TRASH,
                w("下载管理与缓存清理", "Downloads & cache cleanup"),
                w("查看或删除已下载的谱面缓存文件", "Inspect or clear downloaded chart cache files"),
                () -> ExternalCharts.cacheSettings(activity));
        prepCard.addView(cacheClean, new LinearLayout.LayoutParams(-1, -2));
        libraryActions.add(cacheClean);
    }

    private void buildSettingsPage(LinearLayout settingsPage) {
        LinearLayout topPair = panels(settingsPage);

        // Card A: Appearance (Light / Dark / System) & Language
        LinearLayout appearanceCard = card(topPair);
        label(appearanceCard, w("外观与语言", "Appearance & language"));
        String modeKey = UiDesign.themeMode(activity);
        int selectedTheme = "light".equals(modeKey) ? 1 : "dark".equals(modeKey) ? 2 : 0;
        LinearLayout themeSeg = UiDesign.segmented(activity,
                new String[]{w("跟随系统", "System"), w("浅色", "Light"), w("深色", "Dark")},
                selectedTheme,
                idx -> applyThemeChoice(idx == 1 ? "light" : idx == 2 ? "dark" : "auto"));
        appearanceCard.addView(themeSeg, params(-1, -2, 12));
        appearanceCard.addView(UiDesign.divider(activity));
        appearanceCard.addView(UiDesign.row(activity, UiDesign.INFO, w("语言 / Language", "Language / 语言"),
                w("切换简体中文、English 或跟随系统", "Switch Chinese, English or system default"),
                () -> io.github.phiscript.i18n.LanguageSettings.open(activity)), new LinearLayout.LayoutParams(-1, -2));

        // Card B: Access & Touch Backend
        LinearLayout accessCard = card(topPair);
        label(accessCard, w("权限与触控后端", "Permissions & input backend"));
        settingsPermission = UiDesign.text(activity, "", 12, palette.inkSecondary, false);
        settingsPermission.setBackground(UiDesign.outlinedShape(activity, palette.surfaceSubtle, palette.border, UiDesign.RADIUS_ROW));
        settingsPermission.setPadding(dp(12), dp(9), dp(12), dp(9));
        accessCard.addView(settingsPermission, params(-1, -2, 10));
        accessCard.addView(UiDesign.row(activity, UiDesign.SHIELD, w("权限与触控", "Permissions & input"),
                w("切换 Root / 无障碍、悬浮窗授权", "Switch Root / Accessibility and overlay permission"),
                this::permissions), params(-1, -2, 6));
        accessCard.addView(UiDesign.row(activity, UiDesign.SLIDERS, w("无障碍与 Shizuku", "Accessibility & Shizuku"),
                w("Shizuku 辅助启用与无障碍诊断", "Enable via Shizuku and inspect diagnostics"),
                this::shizuku), new LinearLayout.LayoutParams(-1, -2));

        LinearLayout bottomPair = panels(settingsPage);

        // Card C: Calibration, Recognition & Gesture Calculator
        LinearLayout engineCard = card(bottomPair);
        label(engineCard, w("手势计算与校准", "Gesture calculator & calibration"));
        engineCard.addView(UiDesign.row(activity, UiDesign.SLIDERS, tr("连键手势与边缘避让"),
                w("黄键连接、红键方向、边缘安全留边", "Drag linking, flick direction and screen edge guard"),
                () -> GestureSettings.open(activity)), params(-1, -2, 6));
        engineCard.addView(UiDesign.row(activity, UiDesign.SHIELD, tr("噪域与随机点击"),
                w("噪域避让距离、时钟保护与随机偏移", "Noise avoidance distance, timing guard and touch drift"),
                () -> TapSettings.open(activity)), new LinearLayout.LayoutParams(-1, -2));
        engineCard.addView(UiDesign.row(activity, UiDesign.HISTORY, tr("Phigros / Phira · 重试校准"),
                w("分别校准 Phigros 与 Phira 的重试延迟", "Calibrate retry start delay per game"),
                () -> AutoEntry.settings(activity)), new LinearLayout.LayoutParams(-1, -2));
        engineCard.addView(UiDesign.row(activity, UiDesign.SETTINGS, tr("识别区域与设备设置"),
                w("视口、曲名/难度区域、暂停图标与偏移", "Viewport, title/difficulty ROI, pause icon & offsets"),
                () -> RecognitionSettings.open(activity)), new LinearLayout.LayoutParams(-1, -2));
        engineCard.addView(UiDesign.row(activity, UiDesign.SEARCH, tr("修正曲名识别"),
                w("为易误识别曲目设置自定义别名", "Set custom recognition aliases for songs"),
                () -> invoke(activity, "editAlias")), new LinearLayout.LayoutParams(-1, -2));
        engineCard.addView(UiDesign.row(activity, UiDesign.LIBRARY, tr("Phira · 自动识别 / 选择谱面"),
                w("切换到 Phira 模式并选择目标谱面", "Switch to Phira mode and choose target chart"),
                () -> {
                    if (!RootPanel.blocked(activity)) {
                        ModeRouting.select(new AppSettings(activity), 1);
                        invoke(activity, "choosePhiraChart");
                    }
                }), new LinearLayout.LayoutParams(-1, -2));
        engineCard.addView(UiDesign.row(activity, UiDesign.SPARK, tr("只识别预览"),
                w("只运行曲名与谱面识别，不发送触控", "Run song recognition preview without sending touches"),
                () -> PlayEntry.start(activity, true)), new LinearLayout.LayoutParams(-1, -2));

        // Card D: About & Updates (Section 4.3 About)
        LinearLayout aboutCard = card(bottomPair);
        label(aboutCard, w("关于与更新", "About & updates"));

        LinearLayout aboutBox = new LinearLayout(activity);
        aboutBox.setOrientation(LinearLayout.VERTICAL);
        aboutBox.setBackground(UiDesign.outlinedShape(activity, palette.surfaceSubtle, palette.border, UiDesign.RADIUS_ROW));
        aboutBox.setPadding(dp(12), dp(10), dp(12), dp(10));
        aboutBox.addView(UiDesign.text(activity,
                fullVersionDetail() + " · " + String.format(Locale.ROOT,
                        w("轨迹格式 v%d", "Trajectory v%d"), PreparedTrajectory.VERSION),
                14, palette.ink, true));
        aboutBox.addView(UiDesign.text(activity,
                w("仅本地计算触控与识别，不修改游戏安装包。支持 Root 与无障碍双触控后端。",
                  "Computes touches and recognition locally without modifying game APKs. Supports Root and Accessibility backends."),
                12, palette.inkSecondary, false), params(-1, -2, 4));
        aboutCard.addView(aboutBox, params(-1, -2, 10));

        aboutCard.addView(UiDesign.row(activity, UiDesign.UPDATE, tr("检查更新"),
                w("检查 GitHub 正式发布版本", "Check for stable GitHub releases"),
                () -> io.github.phiscript.update.UpdateChecker.check(activity)), params(-1, -2, 6));
        aboutCard.addView(UiDesign.row(activity, UiDesign.INFO, tr("RPE 兼容说明"),
                w("查看已支持的谱面格式、事件与限制", "View supported chart formats, events and limits"),
                this::showRpeCompatibility), new LinearLayout.LayoutParams(-1, -2));
        aboutCard.addView(UiDesign.row(activity, UiDesign.PLAY, w("启动 Phira Pro", "Open Phira Pro"),
                null, () -> GameLaunch.phira(activity, true, true)), new LinearLayout.LayoutParams(-1, -2));
    }

    private void showRpeCompatibility() {
        RootPanel.message(activity, tr("RPE 兼容说明"),
                tr("支持 JSON / ZIP / PEZ、长键多押、父子线、变 BPM、上下侧及已适配的多层事件。这里只计算触控，不渲染视频或特效；自定义脚本、带音符的 UI 绑定线及新版扩展仍有限制。不会保证所有谱面兼容或全连。"));
    }

    private void cycleTheme() {
        String current = UiDesign.themeMode(activity);
        String next = "auto".equals(current)
                ? (UiDesign.isDark(activity) ? "light" : "dark")
                : ("dark".equals(current) ? "light" : "dark");
        applyThemeChoice(next);
    }

    private void applyThemeChoice(String mode) {
        if (mode.equals(UiDesign.themeMode(activity))) return;
        new AppSettings(activity).save(UiDesign.THEME_PREF, mode);
        activity.recreate();
    }

    private void quickSearchPhigros(String rawQuery) {
        if (RootPanel.blocked(activity)) return;
        String text = rawQuery == null ? "" : rawQuery.trim().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            RootPanel.choose(activity);
            return;
        }
        if (!ExternalCharts.ensurePhigrosSelected(activity)) return;
        ChartLibrary library = RuntimeState.INSTANCE.getLibrary();
        if (library == null) {
            RootPanel.message(activity, tr("尚无 Phigros 谱库"),
                    tr("请先点击 Root 一键导入，或使用原有的扫描 / 手动导入 APK 按钮。"));
            return;
        }
        Map<String, String> titles = new HashMap<>();
        for (io.github.phiscript.vision.SongCandidate song : library.songs()) {
            titles.put(song.getId(), song.getTitle());
        }
        List<ChartLocation> entries = new ArrayList<>();
        for (ChartLocation loc : library.getLocations()) {
            String haystack = (titles.getOrDefault(loc.getSongId(), loc.getAssetKey())
                    + " " + loc.getSongId() + " " + loc.getDifficulty()).toLowerCase(Locale.ROOT);
            if (haystack.contains(text)) entries.add(loc);
        }
        Collections.sort(entries, (a, b) -> {
            int song = a.getSongId().compareTo(b.getSongId());
            return song != 0 ? song : a.getDifficulty().compareTo(b.getDifficulty());
        });
        if (entries.isEmpty()) {
            RootPanel.message(activity, tr("没有匹配谱面"), tr("请换一个曲名、歌曲 ID 或清空筛选。"));
            return;
        }
        List<UiDesign.ListItem> items = new ArrayList<>(entries.size());
        for (ChartLocation loc : entries) {
            String title = titles.getOrDefault(loc.getSongId(), loc.getAssetKey());
            items.add(new UiDesign.ListItem(
                    title,
                    loc.getSongId(),
                    loc.getDifficulty(),
                    UiDesign.difficultyTone(loc.getDifficulty()),
                    null, UiDesign.TONE_NEUTRAL,
                    title + " " + loc.getSongId() + " " + loc.getDifficulty()));
        }
        UiDesign.showItemPicker(activity,
                String.format(Locale.ROOT, w("搜索结果（%d）", "Search results (%d)"), entries.size()),
                w("选择谱面以开始演奏或预计算触点", "Select a chart to play or prepare touch points"),
                items, true, w("继续筛选曲名或难度…", "Refine search…"),
                tr("请换一个曲名、歌曲 ID 或清空筛选。"),
                idx -> {
                    ChartLocation chosen = entries.get(idx);
                    String label = titles.getOrDefault(chosen.getSongId(), chosen.getAssetKey())
                            + " / " + chosen.getDifficulty();
                    chooseChartAction(library, chosen, label);
                });
    }

    private void chooseChartAction(ChartLibrary library, ChartLocation location, String label) {
        if (RootPanel.blocked(activity)) return;
        UiDesign.show(UiDesign.dialog(activity, label)
                .setItems(new String[]{
                        w("手选此谱面并开始打谱", "Select and start playback"),
                        w("预计算此谱面触点", "Prepare touch points for this chart")
                }, (d, which) -> {
                    if (which == 0) {
                        try {
                            io.github.phiscript.assets.SessionChartSource.selectManual(activity, library, location);
                            HomeScreen.refresh(activity);
                            AutoEntry.launch(activity, false);
                        } catch (Exception error) {
                            RootPanel.message(activity, tr("无法选择谱面"), error.getMessage());
                        }
                    } else {
                        PreparedChartsUi.start(activity, library, location, label);
                    }
                })
                .setNegativeButton(io.github.phiscript.i18n.UiText.text("取消"), null)
                .create());
    }

    private void refreshCacheStatistics() {
        if (cacheStatPill == null || RuntimeState.INSTANCE.getRunning().get()) return;
        cacheStatsLoaded = true;
        new Thread(() -> {
            String text;
            int tone;
            try {
                long[] main = PreparedChartStore.statistics(activity);
                long[] local = PreparedChartStore.statistics(ExternalCharts.localStorage(activity));
                long count = main[0] + local[0];
                double mib = (main[1] + local[1]) / 1048576.0;
                text = String.format(Locale.getDefault(),
                        w("%d 份 · %.1f MiB", "%d cached · %.1f MiB"), count, mib);
                tone = count > 0 ? UiDesign.TONE_SUCCESS : UiDesign.TONE_NEUTRAL;
            } catch (Exception e) {
                text = w("缓存状态未知", "Cache unknown");
                tone = UiDesign.TONE_WARNING;
            }
            final String finalText = text;
            final int finalTone = tone;
            activity.runOnUiThread(() -> {
                if (RootPanel.alive(activity) && cacheStatPill != null) {
                    UiMotion.state(cacheStatPill, finalText);
                    UiDesign.stylePill(cacheStatPill, finalTone);
                }
            });
        }, "phi-home-cache-stats").start();
    }

    private TextView libraryHeader(LinearLayout card, String name, boolean phira, TextView trailingPill) {
        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(head, new LinearLayout.LayoutParams(-1, -2));

        TextView mark = UiDesign.iconTinted(activity, UiDesign.LIBRARY,
                phira ? palette.phiraSurface : palette.surfaceAccent,
                phira ? palette.phiraAccent : palette.accent);
        head.addView(mark, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout copy = new LinearLayout(activity);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, -2, 1f);
        slot.setMarginStart(dp(12));
        slot.setMarginEnd(dp(8));
        head.addView(copy, slot);

        TextView title = UiDesign.heading(activity, name, 20);
        copy.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView count = UiDesign.text(activity, "", 13, palette.inkSecondary, false);
        count.setPadding(0, dp(2), 0, 0);
        copy.addView(count, new LinearLayout.LayoutParams(-1, -2));

        if (trailingPill != null) {
            head.addView(trailingPill, new LinearLayout.LayoutParams(-2, -2));
        }
        return count;
    }

    private void triad(LinearLayout parent, String platform, String[] labels, Runnable[] actions, String[] tags) {
        ChartActions row = new ChartActions(activity);
        parent.addView(row, params(-1, -2, 12));
        for (int i = 0; i < labels.length; i++) {
            Button b = UiDesign.button(activity, labels[i], false, actions[i]);
            b.setTag(tags[i]);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setTextSize(13);
            b.setPadding(dp(8), dp(11), dp(8), dp(11));
            int iconKind = i == 0
                    ? ("Phira / Pro".equals(platform) ? UiDesign.CLOUD : UiDesign.DOWNLOAD)
                    : (i == 1 ? UiDesign.IMPORT : UiDesign.TRASH);
            int tintColor = i == 2 ? palette.danger : ("Phira / Pro".equals(platform) ? palette.phiraAccent : palette.accent);
            b.setCompoundDrawablesWithIntrinsicBounds(null, UiDesign.mark(activity, iconKind, 20, tintColor), null, null);
            b.setCompoundDrawablePadding(dp(5));
            b.setContentDescription(platform + ", " + labels[i]);
            row.addView(b);
            libraryActions.add(b);
        }
    }

    /** Re-evaluate against the measured label width on rotation, split screen and font scaling. */
    private static final class ChartActions extends LinearLayout {
        private final int gap;
        private int arranged = -1;

        ChartActions(Activity activity) {
            super(activity);
            gap = UiDesign.dp(activity, 8);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int widest = 0, count = getChildCount();
            for (int i = 0; i < count; i++) {
                Button b = (Button) getChildAt(i);
                int width = (int) Math.ceil(b.getPaint().measureText(b.getText().toString()));
                widest = Math.max(widest, width + b.getCompoundPaddingLeft() + b.getCompoundPaddingRight());
            }
            int available = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
            int layout = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                    && widest * count + gap * (count - 1) > available ? VERTICAL : HORIZONTAL;
            if (layout != arranged) {
                arranged = layout;
                boolean stack = layout == VERTICAL;
                setOrientation(layout);
                for (int i = 0; i < count; i++) {
                    LayoutParams p = (LayoutParams) getChildAt(i).getLayoutParams();
                    p.width = stack ? LayoutParams.MATCH_PARENT : 0;
                    p.height = LayoutParams.WRAP_CONTENT;
                    p.weight = stack ? 0 : 1;
                    p.setMarginStart(i > 0 && !stack ? gap : 0);
                    p.topMargin = i > 0 && stack ? gap : 0;
                    getChildAt(i).setLayoutParams(p);
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    private String sourceLabel(String prefValue) {
        if ("drive".equals(prefValue)) return w("Google 云盘", "Drive");
        if ("feijipan_plans".equals(prefValue)) return w("小飞机", "Feijipan");
        if ("swordalt".equals(prefValue)) return "Swordalt";
        if ("local".equals(prefValue)) return w("本地包", "Local");
        if ("apk".equals(prefValue)) return "APK";
        return w("云端", "Cloud");
    }

    private void update() {
        boolean running = RuntimeState.INSTANCE.getRunning().get() || ManualChartControl.isOpen();
        boolean busy = RootPanel.isBusy();
        boolean touch = RuntimeState.INSTANCE.getActiveTouchStop().get() != null;
        if ((running || touch) && !motionPaused) {
            UiMotion.cancelTree(root);
            if (dockTabs != null) dockTabs.settle();
        }
        motionPaused = running || touch;

        AppSettings prefs = new AppSettings(activity);
        String currentMode = io.github.phiscript.i18n.UiText.text(ModeRouting.label(prefs));
        UiMotion.state(mode, currentMode);
        String modeDescription = w("切换演奏模式：", "Change performance mode: ") + currentMode;
        if (modeTitle != null && modeTitle.getParent() instanceof View && modeTitle.getParent().getParent() instanceof View) {
            View modeContainer = (View) modeTitle.getParent().getParent();
            if (!TextUtils.equals(modeContainer.getContentDescription(), modeDescription)) {
                modeContainer.setContentDescription(modeDescription);
            }
        }

        boolean importing = RootPhiraImport.isBusy() || PhiraImportControl.isBusy();
        String lastError = !running && !busy ? prefs.text("phigros_last_error", "") : "";
        String status = !lastError.isEmpty() ? "上次自动检测已停止"
                : RootPanel.isRootPending() ? tr("正在等待 ROOT 授权")
                : running ? (touch ? tr("正在演奏") : tr("自动检测已开启"))
                : busy || importing ? tr("正在处理谱库") : tr("待机");
        UiMotion.state(badge, io.github.phiscript.i18n.UiText.text(status));
        showStatusTone(!lastError.isEmpty() ? UiDesign.TONE_DANGER
                : RootPanel.isRootPending() ? UiDesign.TONE_WARNING
                : running ? UiDesign.TONE_SUCCESS
                : busy || importing ? UiDesign.TONE_WARNING : UiDesign.TONE_NEUTRAL);

        UiMotion.state(backendPill, InputBackend.rootEnabled ? "Root" : w("无障碍", "Accessibility"));

        String log = running || busy || importing ? RuntimeState.INSTANCE.logText() : null;
        String value = log == null ? "" : log.trim();
        if (!value.isEmpty()) {
            int line = value.lastIndexOf('\n');
            if (line >= 0) value = value.substring(line + 1);
            UiMotion.state(summary, io.github.phiscript.i18n.UiText.text(
                    value.length() > 120 ? value.substring(0, 120) + "…" : value));
        } else if (!lastError.isEmpty()) {
            UiMotion.state(summary, io.github.phiscript.i18n.UiText.text(lastError));
        } else {
            UiMotion.state(summary, io.github.phiscript.i18n.UiText.text(
                    RootPanel.isRootPending()
                            ? tr("授权结束后会自动更新状态，返回游戏后继续确认曲目。")
                            : ModeRouting.kind(prefs) == ModeRouting.Kind.PHIGROS_AUTO
                                    ? tr("进入歌曲画面后自动暂停，再识别谱面并点击中央重试。")
                                    : tr("选择与游戏一致的模式，导入谱面后即可开始。")));
        }

        boolean cancelling = RootPhiraImport.isCancelling() || PhiraImportControl.isCancelling();
        UiMotion.state(primary, io.github.phiscript.i18n.UiText.text(
                cancelling ? tr("正在取消谱面导入…")
                        : importing ? tr("取消谱面导入")
                        : running ? tr("停止打谱")
                        : RootPanel.isRootPending() ? tr("等待 Root 授权…")
                        : busy ? tr("正在处理…") : tr("开始打谱")));
        boolean transportEnabled = !cancelling && (importing || running || !busy);
        primary.setEnabled(transportEnabled);
        int nextState = !transportEnabled ? 2 : (running || importing ? 1 : 0);
        if (primaryState != nextState) {
            primaryState = nextState;
            int bgColor = !transportEnabled ? palette.surfaceRaised : (nextState == 1 ? palette.danger : palette.accent);
            int txtColor = !transportEnabled ? palette.inkTertiary : (nextState == 1 ? palette.onDanger : palette.onAccent);
            primary.setBackground(UiDesign.ripple(activity, bgColor, UiDesign.RADIUS_CONTROL));
            primary.setTextColor(txtColor);
        }
        primary.setContentDescription(primary.getText());

        boolean libraryEnabled = !running && !busy && !importing;
        for (View action : libraryActions) {
            if (action.isEnabled() != libraryEnabled) action.setEnabled(libraryEnabled);
            float opacity = libraryEnabled ? 1f : 0.52f;
            if (action.getAlpha() != opacity) action.setAlpha(opacity);
        }

        ChartLibrary phi = RuntimeState.INSTANCE.getLibrary();
        PhiraLibrary phira = RuntimeState.INSTANCE.getPhiraLibrary();
        int phiCount = phi == null ? 0 : phi.getLocations().size();
        int phiraSize = phira == null ? 0 : phira.getEntries().size();
        UiMotion.state(phigrosCount, phi == null ? tr("未导入") : phiCount + tr(" 个谱面难度"));
        UiMotion.state(phiraCount, phira == null ? tr("未导入") : phiraSize + tr(" 个谱面"));

        if (phigrosSourcePill != null) {
            UiMotion.state(phigrosSourcePill, sourceLabel(prefs.text("phigros_library_source", "drive")));
            UiDesign.stylePill(phigrosSourcePill, phi != null ? UiDesign.TONE_ACCENT : UiDesign.TONE_NEUTRAL);
        }
        if (phiraOnlinePill != null) {
            boolean onlineOn = prefs.flag("phira_online_library", false);
            UiMotion.state(phiraOnlinePill, onlineOn ? w("联网识别开", "Online ON") : w("本地模式", "Local"));
            UiDesign.stylePill(phiraOnlinePill, onlineOn ? UiDesign.TONE_SUCCESS : UiDesign.TONE_NEUTRAL);
        }
        if (libraryTotalPill != null) {
            int total = phiCount + phiraSize;
            UiMotion.state(libraryTotalPill, total == 0
                    ? w("空谱库", "Empty")
                    : String.format(Locale.getDefault(), w("共 %d 项", "%d items"), total));
            UiDesign.stylePill(libraryTotalPill, total > 0 ? UiDesign.TONE_ACCENT : UiDesign.TONE_NEUTRAL);
        }

        String permText = io.github.phiscript.i18n.UiText.text(
                (InputBackend.rootEnabled ? tr("Root 触控") : tr("无障碍触控")) + "  ·  "
                        + (TouchService.Companion.getCurrent() != null ? tr("无障碍已连接") : tr("无障碍未连接"))
                        + "\n"
                        + (Settings.canDrawOverlays(activity) ? tr("悬浮窗已允许") : tr("悬浮窗待授权"))
                        + tr("  ·  截屏权限在开始时申请"));
        UiMotion.state(permission, permText);
        if (settingsPermission != null) UiMotion.state(settingsPermission, permText);

        recording.setEnabled(!running && !busy);
        boolean enabled = prefs.flag("recording_on_play", true);
        if (recording.isChecked() != enabled) recording.setChecked(enabled);
        String profile = io.github.phiscript.record.RecordingPreferences.load(activity).label()
                + " · " + io.github.phiscript.record.RecordingSettings.audioLabel(activity);
        if (!TextUtils.equals(recordingProfile.getText(), profile)) {
            UiMotion.state(recordingProfile, profile);
            recordingSettings.setContentDescription(w("画质与声音", "Video & audio") + ", " + profile);
        }
        if (selectedPage == LIBRARY && !cacheStatsLoaded && !busy && !running) {
            refreshCacheStatistics();
        }
    }

    private void showStatusTone(int tone) {
        if (tone == statusTone) return;
        statusTone = tone;
        UiDesign.stylePill(badge, tone);
        if (summaryBox != null) {
            boolean danger = tone == UiDesign.TONE_DANGER;
            summaryBox.setBackground(UiDesign.outlinedShape(
                    activity,
                    danger ? palette.dangerSurface : palette.surfaceSubtle,
                    danger ? palette.danger : palette.border,
                    UiDesign.RADIUS_ROW));
            summary.setTextColor(danger ? palette.danger : palette.inkSecondary);
        }
    }

    private void downloadCharts() {
        if (RootPanel.blocked(activity)) return;
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(10), dp(18), dp(10));

        ScrollView scroll = new ScrollView(activity);
        scroll.setScrollbarFadingEnabled(false);
        scroll.addView(body);
        AlertDialog dialog = UiDesign.dialog(activity, w("下载 Phigros 谱面", "Get Phigros charts"))
                .setView(scroll)
                .setNegativeButton(io.github.phiscript.i18n.UiText.text("取消"), null)
                .create();

        LinearLayout options = UiDesign.sectionCard(activity, w("选择下载来源", "DOWNLOAD SOURCES"));
        options.addView(UiDesign.row(activity, UiDesign.CLOUD,
                w("Google 云盘 · 识别后自动下载", "Google Drive · Download on song recognition"),
                w("识别曲目后自动拉取预计算触点，支持离线缓存", "Auto-download prepared touches on song recognition"),
                () -> {
                    dialog.dismiss();
                    ExternalCharts.useDrive(activity);
                }), params(-1, -2, 6));
        options.addView(UiDesign.divider(activity));
        options.addView(UiDesign.row(activity, UiDesign.CLOUD,
                w("小飞机网盘 · 识别后自动下载", "Feijipan · Download on song recognition"),
                w("通过小飞机网盘按曲下载预计算触点", "Download prepared touches per song via Feijipan"),
                () -> {
                    dialog.dismiss();
                    ExternalCharts.useFeijipan(activity);
                }), new LinearLayout.LayoutParams(-1, -2));
        options.addView(UiDesign.divider(activity));
        options.addView(UiDesign.row(activity, UiDesign.DOWNLOAD,
                w("Swordalt · 原谱与离线包", "Swordalt · Original charts and offline ZIPs"),
                w("浏览原谱目录、噪域统计或导入完整离线包", "Browse original charts, noise stats or offline ZIPs"),
                () -> {
                    dialog.dismiss();
                    io.github.phiscript.assets.SwordaltLibraryUi.open(activity);
                }), new LinearLayout.LayoutParams(-1, -2));
        options.addView(UiDesign.divider(activity));
        options.addView(UiDesign.row(activity, UiDesign.IMPORT,
                w("从链接导入谱面", "Import from a link"),
                w("输入小飞机分享链接或 HTTPS 谱面直链", "Enter a Feijipan share URL or direct HTTPS chart link"),
                () -> {
                    dialog.dismiss();
                    ExternalCharts.network(activity);
                }), new LinearLayout.LayoutParams(-1, -2));
        body.addView(options, new LinearLayout.LayoutParams(-1, -2));

        UiDesign.show(dialog);
    }

    private void importCharts() {
        if (RootPanel.blocked(activity)) return;
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(10), dp(18), dp(10));

        ScrollView scroll = new ScrollView(activity);
        scroll.setScrollbarFadingEnabled(false);
        scroll.addView(body);
        AlertDialog dialog = UiDesign.dialog(activity, w("导入 Phigros 谱库", "Import Phigros charts"))
                .setView(scroll)
                .setNegativeButton(io.github.phiscript.i18n.UiText.text("取消"), null)
                .create();

        LinearLayout options = UiDesign.sectionCard(activity, w("本地与离线导入", "LOCAL & OFFLINE IMPORT"));
        options.addView(UiDesign.row(activity, UiDesign.IMPORT,
                w("导入本地 PEZ / ZIP / JSON", "Import local PEZ / ZIP / JSON"),
                w("从本机存储选择单个或多个谱面文件", "Pick one or more chart files from device storage"),
                () -> {
                    dialog.dismiss();
                    ExternalCharts.choose(activity);
                }), params(-1, -2, 6));
        options.addView(UiDesign.divider(activity));
        options.addView(UiDesign.row(activity, UiDesign.DOWNLOAD,
                w("小飞机网盘 · 离线整包", "Feijipan · Full offline packs"),
                w("校验并安装预计算触点包或完整原谱 ZIP", "Verify and install prepared touch pack or full chart ZIP"),
                () -> {
                    dialog.dismiss();
                    io.github.phiscript.assets.SwordaltLibraryUi.openFeijipan(activity);
                }), new LinearLayout.LayoutParams(-1, -2));
        options.addView(UiDesign.divider(activity));
        options.addView(UiDesign.row(activity, UiDesign.LIBRARY,
                w("使用已导入的 PEZ / ZIP", "Use imported PEZ / ZIP"),
                w("切换到本机已导入的本地谱面库", "Switch active library to previously imported local charts"),
                () -> {
                    dialog.dismiss();
                    ExternalCharts.useLocal(activity);
                }), new LinearLayout.LayoutParams(-1, -2));
        options.addView(UiDesign.divider(activity));
        options.addView(UiDesign.row(activity, UiDesign.SHIELD,
                w("导入已安装游戏 APK", "Import installed game APK"),
                w("只读扫描本机已安装的 Phigros 资源索引", "Read-only scan of the installed Phigros APK"),
                () -> {
                    dialog.dismiss();
                    importInstalledCharts();
                }), new LinearLayout.LayoutParams(-1, -2));
        options.addView(UiDesign.divider(activity));
        options.addView(UiDesign.row(activity, UiDesign.FOLDER,
                w("选择 APK 文件", "Choose APK files"),
                w("手动选择 Phigros 安装包文件读取谱面", "Manually pick Phigros APK files to read charts"),
                () -> {
                    dialog.dismiss();
                    invoke(activity, "chooseApks");
                }), new LinearLayout.LayoutParams(-1, -2));
        body.addView(options, new LinearLayout.LayoutParams(-1, -2));

        UiDesign.show(dialog);
    }

    private void importInstalledCharts() {
        if (RootPanel.blocked(activity)) return;
        if (InputBackend.rootEnabled) RootPanel.scan(activity);
        else invoke(activity, "scan", new Class<?>[]{kotlin.jvm.functions.Function0.class}, new Object[]{null});
    }

    private void permissions() {
        UiDesign.show(UiDesign.dialog(activity, io.github.phiscript.i18n.UiText.text("权限与触控")).setItems(
                io.github.phiscript.i18n.UiText.text(new String[]{
                        tr("选择触控方式：Root / 无障碍"),
                        tr("启用无障碍服务"),
                        tr("允许悬浮窗"),
                        tr("Shizuku 辅助与诊断")
                }), (d, i) -> {
                    if (i == 0) {
                        if (RootPanel.blocked(activity)) return;
                        UiDesign.show(UiDesign.dialog(activity, io.github.phiscript.i18n.UiText.text("触控方式"))
                                .setSingleChoiceItems(
                                        io.github.phiscript.i18n.UiText.text(new String[]{tr("Root（需授权）"), tr("无障碍")}),
                                        InputBackend.rootEnabled ? 0 : 1,
                                        (dialog, index) -> {
                                            dialog.dismiss();
                                            if (index == 0) {
                                                if (!InputBackend.rootEnabled) RootPanel.requestRoot(activity);
                                            } else {
                                                RootPanel.useAccessibility(activity);
                                            }
                                        })
                                .setNegativeButton(io.github.phiscript.i18n.UiText.text("取消"), null)
                                .create());
                    } else if (i == 1) {
                        activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } else if (i == 2) {
                        activity.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + activity.getPackageName())));
                    } else {
                        shizuku();
                    }
                }).setNegativeButton(io.github.phiscript.i18n.UiText.text("关闭"), null).create());
    }

    private void settings() {
        UiDesign.show(UiDesign.dialog(activity, io.github.phiscript.i18n.UiText.text("设置与工具")).setItems(
                io.github.phiscript.i18n.UiText.text(new String[]{
                        tr("Phigros / Phira · 重试校准"),
                        tr("识别区域与设备设置"),
                        tr("修正曲名识别"),
                        tr("Phira · 自动识别 / 选择谱面"),
                        tr("只识别预览"),
                        tr("RPE 兼容说明"),
                        tr("连键手势与边缘避让"),
                        tr("语言 / Language"),
                        tr("检查更新"),
                        tr("噪域与随机点击")
                }), (d, i) -> {
                    switch (i) {
                        case 0: AutoEntry.settings(activity); break;
                        case 1: RecognitionSettings.open(activity); break;
                        case 2: invoke(activity, "editAlias"); break;
                        case 3:
                            if (!RootPanel.blocked(activity)) {
                                ModeRouting.select(new AppSettings(activity), 1);
                                invoke(activity, "choosePhiraChart");
                            }
                            break;
                        case 4: PlayEntry.start(activity, true); break;
                        case 5: showRpeCompatibility(); break;
                        case 6: GestureSettings.open(activity); break;
                        case 7: io.github.phiscript.i18n.LanguageSettings.open(activity); break;
                        case 8: io.github.phiscript.update.UpdateChecker.check(activity); break;
                        case 9: TapSettings.open(activity); break;
                    }
                }).setNegativeButton(io.github.phiscript.i18n.UiText.text("关闭"), null).create());
    }

    private void shizuku() {
        UiDesign.show(UiDesign.dialog(activity, io.github.phiscript.i18n.UiText.text("无障碍与 Shizuku")).setItems(
                io.github.phiscript.i18n.UiText.text(new String[]{
                        tr("连接 Shizuku"),
                        tr("通过 Shizuku 启用无障碍"),
                        tr("查看 / 复制无障碍诊断"),
                        tr("记录服务关闭原因")
                }), (d, i) -> {
                    if (i == 0) {
                        try {
                            io.github.phiscript.assets.ApkAccess.INSTANCE.requestPermission();
                        } catch (Exception e) {
                            RootPanel.message(activity, "Shizuku", e.getMessage());
                        }
                    } else {
                        invoke(activity, i == 1 ? "enableAccessibilityWithShizuku"
                                : i == 2 ? "accessibilityHelp" : "captureAccessibilityFailure");
                    }
                }).setNegativeButton(io.github.phiscript.i18n.UiText.text("关闭"), null).create());
    }

    public static void invoke(Activity a, String name) {
        invoke(a, name, new Class<?>[0], new Object[0]);
    }

    private static void invoke(Activity a, String name, Class<?>[] types, Object[] values) {
        try {
            Method m = a.getClass().getDeclaredMethod(name, types);
            m.setAccessible(true);
            m.invoke(a, values);
        } catch (Exception e) {
            Throwable t = e instanceof InvocationTargetException ? ((InvocationTargetException) e).getTargetException() : e;
            RootPanel.message(a, tr("操作未完成"), String.valueOf(t.getMessage()));
        }
    }

    private TextView field(String name) {
        try {
            Field f = activity.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return (TextView) f.get(activity);
        } catch (Exception e) {
            RuntimeState.INSTANCE.log(tr("界面状态字段未读取：") + name);
            return null;
        }
    }

    private LinearLayout card(LinearLayout page) {
        LinearLayout box = UiDesign.card(activity);
        page.addView(box, params(-1, -2, 12));
        return box;
    }

    private LinearLayout panels(LinearLayout page) {
        CardPair row = new CardPair(activity);
        page.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    /** The same two cards read in the same order in portrait, split screen and landscape. */
    static final class CardPair extends LinearLayout {
        CardPair(Activity activity) {
            super(activity);
            setOrientation(VERTICAL);
            setGravity(Gravity.TOP);
            setBaselineAligned(false);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int gap = UiDesign.dp(getContext(), 12);
            float fontScale = getResources().getConfiguration().fontScale;
            int minColumn = UiDesign.dp(getContext(), 280 * Math.max(1f, fontScale));
            boolean wide = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                    && MeasureSpec.getSize(widthSpec) >= 2 * minColumn + gap;
            int orientation = wide ? HORIZONTAL : VERTICAL;
            if (getOrientation() != orientation) {
                setOrientation(orientation);
                for (int i = 0; i < getChildCount(); i++) {
                    View child = getChildAt(i);
                    LayoutParams slot = (LayoutParams) child.getLayoutParams();
                    slot.width = wide ? 0 : LayoutParams.MATCH_PARENT;
                    slot.weight = wide ? 1 : 0;
                    slot.setMarginStart(wide && i > 0 ? gap : 0);
                    child.setLayoutParams(slot);
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    private void label(LinearLayout box, String title) {
        TextView name = UiDesign.heading(activity, title, 17);
        box.addView(name, new LinearLayout.LayoutParams(-1, -2));
    }

    private Button action(LinearLayout parent, String value, boolean main, Runnable click) {
        Button b = UiDesign.button(activity, value, main, click);
        parent.addView(b, params(-1, -2, 12));
        return b;
    }

    private LinearLayout.LayoutParams params(int w, int h, int top) {
        return UiDesign.space(activity, w, h, top);
    }

    private int dp(float n) {
        return UiDesign.dp(activity, n);
    }
}
