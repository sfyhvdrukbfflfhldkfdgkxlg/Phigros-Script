package io.github.phiscript.record;

import static io.github.phiscript.root.UiDesign.words;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.Toast;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.i18n.UiText;
import io.github.phiscript.root.HomeScreen;
import io.github.phiscript.root.RootPanel;
import io.github.phiscript.root.UiDesign;

/** Solid-card video resolution, frame rate and internal game-audio recording settings dialog. */
public final class RecordingSettings {
    private static final int AUDIO_REQUEST = 0x4a71;
    private static final int START_AUDIO_REQUEST = 0x4a72;
    private static java.lang.ref.WeakReference<Activity> pending=new java.lang.ref.WeakReference<>(null);

    /** Never start projection before a requested audio permission is resolved.
     * Explicit silent choices, recognition previews and non-recorded runs are untouched. */
    public static boolean beforePlayback(Activity a){
        if(Build.VERSION.SDK_INT<29 || !new io.github.phiscript.AppSettings(a).flag("recording_on_play",true)
                || !RecordingPreferences.gameAudioEnabled(a) || granted(a))return false;
        if(pending.get()==a)return true;
        UiDesign.show(UiDesign.dialog(a,words("录制游戏声音","Record game audio"))
                .setMessage(words("游戏内录需要 Android 的录音权限。仅采集当前游戏允许共享的声音，麦克风保持关闭。选择仅录画面后，可在「画质与声音」重新开启。",
                        "Android requires audio permission for playback capture. Only audio shared by this game is recorded. The microphone stays off. You can change this later in Video & audio."))
                .setNegativeButton(words("取消","Cancel"),null)
                .setNeutralButton(words("仅录画面","Video only"),(d,w)->startSilent(a))
                .setPositiveButton(words("授权内录","Allow audio"),(d,w)->{
                    pending=new java.lang.ref.WeakReference<>(a);
                    a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},START_AUDIO_REQUEST);
                }).create());
        return true;
    }

    private static void startSilent(Activity a){
        RecordingPreferences.setGameAudio(a,false);
        HomeScreen.refresh(a);
        io.github.phiscript.root.PlayEntry.resumeAfterAudio(a);
    }

    private RecordingSettings() {}

    private static boolean granted(Context context) {
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    public static String audioLabel(Context context) {
        if (Build.VERSION.SDK_INT < 29 || !RecordingPreferences.gameAudioEnabled(context)) {
            return words("静音", "Silent");
        }
        return granted(context) ? words("游戏声音", "Game audio") : words("游戏声音需授权", "Game audio permission needed");
    }

    public static void show(Activity activity) {
        if (blocked(activity)) return;
        RecordingPolicy.Profile current = RecordingPreferences.load(activity);
        UiDesign.Palette p = UiDesign.palette(activity);

        ScrollView scroll = new ScrollView(activity);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = UiDesign.dp(activity, 18);
        content.setPadding(pad, UiDesign.dp(activity, 10), pad, UiDesign.dp(activity, 12));
        scroll.addView(content);

        // Video Quality Solid Card
        LinearLayout qualityCard = UiDesign.sectionCard(activity, words("视频画质与帧率", "VIDEO QUALITY"));
        RadioGroup profiles = new RadioGroup(activity);
        qualityCard.addView(profiles, UiDesign.space(activity, -1, -2, 6));
        for (int edge : new int[]{720, 1080}) {
            for (int fps : new int[]{30, 60}) {
                RadioButton option = new RadioButton(activity);
                option.setId(View.generateViewId());
                String hint = edge == 1080 && fps == 60 ? words(" · 清晰流畅", " · Crisp & smooth")
                        : edge == 1080 ? words(" · 清晰", " · High resolution")
                        : fps == 60 ? words(" · 流畅", " · Smooth")
                        : words(" · 省资源", " · Lower load");
                option.setText(edge + "p · " + fps + " fps" + hint);
                option.setTextColor(p.ink);
                option.setTextSize(14);
                option.setMinHeight(UiDesign.dp(activity, 46));
                option.setTag(RecordingPolicy.profile(edge, fps));
                profiles.addView(option);
                if (edge == current.shortEdge && fps == current.fps) profiles.check(option.getId());
            }
        }
        content.addView(qualityCard, new LinearLayout.LayoutParams(-1, -2));

        // Game Audio Solid Card
        LinearLayout audioCard = UiDesign.sectionCard(activity, words("声音捕获", "AUDIO CAPTURE"));
        Switch sound = UiDesign.switchRow(activity, audioCard, words("录制游戏声音", "Record game audio"),
                Build.VERSION.SDK_INT >= 29 && RecordingPreferences.gameAudioEnabled(activity));
        sound.setEnabled(Build.VERSION.SDK_INT >= 29);
        if (!sound.isEnabled()) sound.setAlpha(0.5f);
        String help = Build.VERSION.SDK_INT < 29
                ? words("此设备只能录制静音视频。游戏内录需要 Android 10 或更高版本。",
                        "This device records silent video. Game audio requires Android 10 or later.")
                : words("Android 会请求录音权限。视频可收录游戏允许捕获的声音，麦克风保持关闭。",
                        "Android requests audio permission. The video includes audio the game allows to be captured. The microphone stays off.");
        audioCard.addView(UiDesign.text(activity, help, 12, p.inkSecondary, false), UiDesign.space(activity, -1, -2, 4));
        content.addView(audioCard, UiDesign.space(activity, -1, -2, 12));

        UiDesign.show(UiDesign.dialog(activity, words("录屏设置", "Recording settings"))
                .setView(scroll)
                .setNegativeButton(UiText.text("取消"), null)
                .setPositiveButton(UiText.text("保存"), (dialog, which) -> {
                    if (blocked(activity)) return;
                    RadioButton selected = profiles.findViewById(profiles.getCheckedRadioButtonId());
                    RecordingPreferences.save(activity, (RecordingPolicy.Profile) selected.getTag());
                    boolean enable = sound.isChecked();
                    RecordingPreferences.setGameAudio(activity, enable);
                    HomeScreen.refresh(activity);
                    if (enable && !granted(activity)) {
                        activity.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_REQUEST);
                    } else {
                        saved(activity);
                    }
                }).create());
    }

    public static boolean onPermissionResult(Activity activity, int code) {
        if (code == START_AUDIO_REQUEST) {
            if(pending.get()!=activity)return true;
            pending.clear();
            if(activity.isFinishing()||activity.isDestroyed())return true;
            HomeScreen.refresh(activity);
            if(granted(activity)){
                activity.getWindow().getDecorView().post(()->io.github.phiscript.root.PlayEntry.resumeAfterAudio(activity));
            }else{
                UiDesign.show(UiDesign.dialog(activity,words("尚未获得游戏声音权限","Audio permission is missing"))
                        .setMessage(words("可以在系统设置中允许录音后重新开始，或选择仅录画面。",
                                "Allow audio recording in system settings and restart, or choose video only."))
                        .setNegativeButton(words("取消","Cancel"),null)
                        .setNeutralButton(words("仅录画面","Video only"),(d,w)->startSilent(activity))
                        .setPositiveButton(words("系统设置","Settings"),(d,w)->activity.startActivity(
                                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:"+activity.getPackageName())))).create());
            }
            return true;
        }
        if (code != AUDIO_REQUEST) return false;
        HomeScreen.refresh(activity);
        if (granted(activity)) saved(activity);
        else if (!activity.isFinishing() && !activity.isDestroyed()) {
            UiDesign.show(UiDesign.dialog(activity, words("游戏声音未授权", "Game audio permission needed"))
                    .setMessage(words("本次可以继续录制静音视频。要录下游戏声音，请在系统设置中允许录音。",
                            "You can still record silent video. To include game audio, allow audio recording in the app’s system settings."))
                    .setNegativeButton(words("关闭", "Close"), null)
                    .setPositiveButton(words("系统设置", "System settings"), (dialog, which) -> activity.startActivity(
                            new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + activity.getPackageName())))).create());
        }
        return true;
    }

    private static void saved(Activity activity) {
        Toast.makeText(activity, RecordingPreferences.load(activity).label() + " · " + audioLabel(activity),
                Toast.LENGTH_SHORT).show();
    }

    private static boolean blocked(Activity activity) {
        if (!RuntimeState.INSTANCE.getRunning().get() && !RootPanel.isBusy() && !ManualRecordingService.ready()) {
            return false;
        }
        Toast.makeText(activity, UiText.text("请先停止当前演奏或录屏，再修改录屏档位"), Toast.LENGTH_LONG).show();
        return true;
    }
}
