package io.github.phiscript.root;

import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

/**
 * Window chrome for solid-card screens and solid modal dialogs.
 * Cross-window blur and translucent wallpaper glass are deliberately disabled so
 * Apple Liquid Glass remains strictly exclusive to the floating navigation capsule.
 */
final class GlassWindows {
    private GlassWindows() {}

    static void home(Window window, View background) {
        UiDesign.Palette p = UiDesign.palette(window.getContext());
        window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER
                | WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
        if (Build.VERSION.SDK_INT >= 31) {
            WindowManager.LayoutParams attrs = window.getAttributes();
            attrs.setBlurBehindRadius(0);
            window.setAttributes(attrs);
            window.setBackgroundBlurRadius(0);
        }
        window.setBackgroundDrawable(new ColorDrawable(p.canvas));
        window.setFormat(PixelFormat.OPAQUE);
        if (background != null) {
            background.setBackgroundColor(p.canvas);
        }
    }

    static void dialog(Window window) {
        UiDesign.Palette p = UiDesign.palette(window.getContext());
        window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
        if (Build.VERSION.SDK_INT >= 31) {
            WindowManager.LayoutParams attrs = window.getAttributes();
            attrs.setBlurBehindRadius(0);
            window.setAttributes(attrs);
            window.setBackgroundBlurRadius(0);
        }
        window.setBackgroundDrawable(UiDesign.dialogSurface(window.getContext()));
        window.setDimAmount(p.dark ? 0.62f : 0.42f);
    }
}
