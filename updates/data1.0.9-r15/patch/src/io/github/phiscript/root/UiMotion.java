package io.github.phiscript.root;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import io.github.phiscript.RuntimeState;

/**
 * Global interruptible UI motion engine using physical spring and cubic-Bezier curves.
 * Strictly suppresses all animation under reduced-motion settings or active gameplay/touch playback,
 * and cleans up animators automatically on window detach.
 */
public final class UiMotion {
    private static final int LIFE = 0x7f0f7b01;
    private static final int ANIMATOR = 0x7f0f7b02;
    private static final int EXPANDED = 0x7f0f7b03;
    private static final int PULSE = 0x7f0f7b05;
    private static final int PROGRESS = 0x7f0f7b06;

    /** Crisp tactile spring for button/card rebound and switches. */
    public static final TimeInterpolator SPRING_SNAPPY = new SpringInterpolator(16.5f, 0.78f, 0.34f);
    /** Smooth near-critically-damped spring for pages, cards and modal dialogs. */
    public static final TimeInterpolator SPRING_SMOOTH = new SpringInterpolator(14.5f, 0.88f, 0.38f);
    /** Fluid spring for the Apple Liquid Glass navigation indicator. */
    public static final TimeInterpolator SPRING_LIQUID = new SpringInterpolator(13.5f, 0.70f, 0.44f);
    /** Emphasized deceleration curve for section expansion and smooth progress changes. */
    public static final TimeInterpolator EASE_EMPHASIZED = new CubicBezierInterpolator(0.05f, 0.70f, 0.10f, 1.00f);
    /** Standard easing curve for state transitions and focus highlights. */
    public static final TimeInterpolator EASE_STANDARD = new CubicBezierInterpolator(0.20f, 0.00f, 0.00f, 1.00f);
    /** Responsive press-down easing curve. */
    public static final TimeInterpolator EASE_PRESS = new CubicBezierInterpolator(0.20f, 0.00f, 0.20f, 1.00f);

    private UiMotion() {}

    /** Analytical underdamped harmonic spring curve normalized so f(0)=0 and f(1)=1. */
    public static final class SpringInterpolator implements TimeInterpolator {
        private final float omega;
        private final float zeta;
        private final float omegaD;
        private final float decayFactor;
        private final float durationSec;
        private final float endValue;

        public SpringInterpolator(float omega, float dampingRatio, float durationSec) {
            this.omega = omega;
            this.zeta = Math.max(0.25f, Math.min(0.995f, dampingRatio));
            float root = (float) Math.sqrt(1.0 - this.zeta * this.zeta);
            this.omegaD = omega * root;
            this.decayFactor = this.zeta / root;
            this.durationSec = Math.max(0.1f, durationSec);
            float rawEnd = evaluateRaw(this.durationSec);
            this.endValue = Math.abs(rawEnd) < 1e-4f ? 1f : rawEnd;
        }

        private float evaluateRaw(float t) {
            double decay = Math.exp(-zeta * omega * t);
            double angle = omegaD * t;
            return (float) (1.0 - decay * (Math.cos(angle) + decayFactor * Math.sin(angle)));
        }

        @Override
        public float getInterpolation(float x) {
            if (x <= 0f) return 0f;
            if (x >= 1f) return 1f;
            return evaluateRaw(x * durationSec) / endValue;
        }
    }

    /** Exact CSS-style cubic Bezier curve solved via Newton-Raphson with bisection fallback. */
    public static final class CubicBezierInterpolator implements TimeInterpolator {
        private final float x1, y1, x2, y2;

        public CubicBezierInterpolator(float x1, float y1, float x2, float y2) {
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
        }

        private static float sample(float a, float b, float t) {
            float u = 1f - t;
            return 3f * u * u * t * a + 3f * u * t * t * b + t * t * t;
        }

        private static float slope(float a, float b, float t) {
            float u = 1f - t;
            return 3f * u * u * a + 6f * u * t * (b - a) + 3f * t * t * (1f - b);
        }

        @Override
        public float getInterpolation(float x) {
            if (x <= 0f) return 0f;
            if (x >= 1f) return 1f;
            float t = x;
            for (int i = 0; i < 6; i++) {
                float dx = sample(x1, x2, t) - x;
                if (Math.abs(dx) < 1e-5f) return sample(y1, y2, t);
                float d = slope(x1, x2, t);
                if (Math.abs(d) < 1e-5f) break;
                t = Math.max(0f, Math.min(1f, t - dx / d));
            }
            float lo = 0f, hi = 1f;
            for (int i = 0; i < 10; i++) {
                float mid = (lo + hi) * 0.5f;
                if (sample(x1, x2, mid) < x) lo = mid;
                else hi = mid;
            }
            return sample(y1, y2, (lo + hi) * 0.5f);
        }
    }

    public static boolean enabled() {
        return ValueAnimator.areAnimatorsEnabled()
                && !RuntimeState.INSTANCE.getRunning().get()
                && RuntimeState.INSTANCE.getActiveTouchStop().get() == null;
    }

    private static void lifecycle(View view) {
        if (Boolean.TRUE.equals(view.getTag(LIFE))) return;
        view.setTag(LIFE, true);
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) { cancel(v); }
        });
    }

    private static void clearTagAnimator(View view, int key) {
        Object old = view.getTag(key);
        if (old instanceof Animator) {
            ((Animator) old).removeAllListeners();
            ((Animator) old).cancel();
            view.setTag(key, null);
        }
    }

    public static void cancel(View view) {
        clearTagAnimator(view, ANIMATOR);
        clearTagAnimator(view, PULSE);
        clearTagAnimator(view, PROGRESS);
        view.animate().cancel();
        view.setAlpha(1f);
        view.setTranslationY(0f);
        view.setScaleX(1f);
        view.setScaleY(1f);
        if (view.getTag(EXPANDED) instanceof Boolean) {
            ViewGroup.LayoutParams p = view.getLayoutParams();
            if (p != null) {
                p.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                view.setLayoutParams(p);
            }
            view.setVisibility(expanded(view) ? View.VISIBLE : View.GONE);
        }
    }

    public static void cancelTree(View view) {
        cancel(view);
        if (view instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) view;
            for (int i = 0; i < g.getChildCount(); i++) {
                cancelTree(g.getChildAt(i));
            }
        }
    }

    /** Smooth spring entrance for cards, dialogs and screens. Interruptible on rapid re-entry. */
    public static void enter(View view, int index) {
        lifecycle(view);
        if (!enabled()) {
            cancel(view);
            return;
        }
        view.animate().cancel();
        view.setAlpha(0f);
        view.setTranslationY(UiDesign.dp(view.getContext(), 12));
        view.setScaleX(0.985f);
        view.setScaleY(0.985f);
        view.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(Math.min(5, Math.max(0, index)) * 32L)
                .setDuration(340)
                .setInterpolator(SPRING_SMOOTH)
                .start();
    }

    /** Keep the inactive page attached so its controls and scroll position survive tab switches. */
    public static void switchPage(View previous, View next) {
        if (previous != null && previous != next) {
            cancel(previous);
            previous.setVisibility(View.GONE);
        }
        next.setVisibility(View.VISIBLE);
        enter(next, 0);
    }

    /** Directional page transition with subtle horizontal motion and full mid-flight interruption. */
    public static void switchPage(View previous, View next, int direction) {
        if (previous != null && previous != next) {
            cancel(previous);
            previous.setTranslationX(0f);
            previous.setVisibility(View.GONE);
        }
        next.setVisibility(View.VISIBLE);
        lifecycle(next);
        if (!enabled()) {
            cancel(next);
            next.setTranslationX(0f);
            return;
        }
        next.animate().cancel();
        float offsetX = direction == 0 ? 0f : UiDesign.dp(next.getContext(), direction > 0 ? 18 : -18);
        next.setAlpha(0f);
        next.setTranslationX(offsetX);
        next.setTranslationY(direction == 0 ? UiDesign.dp(next.getContext(), 10) : 0f);
        next.setScaleX(0.988f);
        next.setScaleY(0.988f);
        next.animate()
                .alpha(1f)
                .translationX(0f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(0)
                .setDuration(320)
                .setInterpolator(SPRING_SMOOTH)
                .start();
    }

    /** Tactile press-down + spring-rebound feedback for buttons, cards and rows. */
    public static void bindPress(View view) {
        bindPress(view, 0.968f);
    }

    /** Deeper tactile press feedback for compact icon buttons and chips. */
    public static void bindIconPress(View view) {
        bindPress(view, 0.90f);
    }

    public static void bindPress(View view, float pressedScale) {
        lifecycle(view);
        view.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN && v.isEnabled()) {
                if (enabled()) {
                    v.animate().cancel();
                    v.animate()
                            .scaleX(pressedScale)
                            .scaleY(pressedScale)
                            .setStartDelay(0)
                            .setDuration(85)
                            .setInterpolator(EASE_PRESS)
                            .start();
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (enabled()) {
                    v.animate().cancel();
                    v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setStartDelay(0)
                            .setDuration(300)
                            .setInterpolator(SPRING_SNAPPY)
                            .start();
                } else {
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                }
            }
            return false;
        });
    }

    /** Smooth search/input focus ring and micro-lift transition. */
    public static void bindFocus(View input, View container, Drawable blurred, Drawable focused) {
        lifecycle(container);
        container.setBackground(blurred);
        input.setOnFocusChangeListener((v, hasFocus) -> {
            container.setBackground(hasFocus ? focused : blurred);
            if (!enabled()) {
                container.setScaleX(1f);
                container.setScaleY(1f);
                return;
            }
            container.animate().cancel();
            container.animate()
                    .scaleX(hasFocus ? 1.008f : 1f)
                    .scaleY(hasFocus ? 1.008f : 1f)
                    .setStartDelay(0)
                    .setDuration(hasFocus ? 220 : 180)
                    .setInterpolator(hasFocus ? SPRING_SNAPPY : EASE_STANDARD)
                    .start();
        });
    }

    public static boolean expanded(View view) {
        return Boolean.TRUE.equals(view.getTag(EXPANDED));
    }

    /** Interruptible height + alpha expand/collapse that reverses smoothly from live height. */
    public static void toggle(View view, boolean open) {
        lifecycle(view);
        clearTagAnimator(view, ANIMATOR);
        view.setTag(EXPANDED, open);
        ViewGroup.LayoutParams p = view.getLayoutParams();
        if (p == null) return;
        int width = view.getWidth();
        if (width == 0 && view.getParent() instanceof View) {
            View parent = (View) view.getParent();
            width = parent.getWidth() - parent.getPaddingLeft() - parent.getPaddingRight();
        }
        if (!enabled() || width <= 0) {
            p.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            view.setLayoutParams(p);
            view.setVisibility(open ? View.VISIBLE : View.GONE);
            view.setAlpha(1f);
            return;
        }
        int from = view.getVisibility() == View.VISIBLE ? view.getHeight() : 0;
        view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int to = open ? view.getMeasuredHeight() : 0;
        if (from == to) {
            p.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            view.setLayoutParams(p);
            view.setVisibility(open ? View.VISIBLE : View.GONE);
            view.setAlpha(1f);
            return;
        }
        final float startAlpha = view.getVisibility() == View.VISIBLE ? view.getAlpha() : 0f;
        final float endAlpha = open ? 1f : 0f;
        view.setVisibility(View.VISIBLE);
        ValueAnimator animator = ValueAnimator.ofInt(from, to);
        view.setTag(ANIMATOR, animator);
        animator.setDuration(260);
        animator.setInterpolator(EASE_EMPHASIZED);
        animator.addUpdateListener(a -> {
            int current = (Integer) a.getAnimatedValue();
            p.height = current;
            view.setLayoutParams(p);
            float t = to == from ? 1f : (float) (current - from) / (float) (to - from);
            view.setAlpha(startAlpha + (endAlpha - startAlpha) * Math.max(0f, Math.min(1f, t)));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                if (view.getTag(ANIMATOR) != a) return;
                view.setTag(ANIMATOR, null);
                p.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                view.setLayoutParams(p);
                view.setAlpha(1f);
                view.setVisibility(open ? View.VISIBLE : View.GONE);
            }
        });
        animator.start();
    }

    /** Coalesces ticker updates; motion only occurs on an actual idle UI change. */
    public static void state(TextView view, CharSequence value) {
        if (TextUtils.equals(view.getText(), value)) return;
        view.setText(value);
        if (enabled() && view.isAttachedToWindow()) {
            lifecycle(view);
            view.animate().cancel();
            view.setAlpha(0.58f);
            view.animate()
                    .alpha(1f)
                    .setStartDelay(0)
                    .setDuration(190)
                    .setInterpolator(EASE_STANDARD)
                    .start();
        }
    }

    /** Smoothly animates a solid progress bar fill width without jumps. */
    public static void animateProgress(View fill, int trackWidth, float fraction) {
        lifecycle(fill);
        clearTagAnimator(fill, PROGRESS);
        float clamped = Math.max(0f, Math.min(1f, fraction));
        int target = Math.round(trackWidth * clamped);
        ViewGroup.LayoutParams lp = fill.getLayoutParams();
        if (lp == null) return;
        if (!enabled() || trackWidth <= 0) {
            lp.width = target;
            fill.setLayoutParams(lp);
            return;
        }
        int start = Math.max(0, lp.width < 0 ? fill.getWidth() : lp.width);
        if (start == target) return;
        ValueAnimator animator = ValueAnimator.ofInt(start, target);
        fill.setTag(PROGRESS, animator);
        animator.setDuration(240);
        animator.setInterpolator(EASE_EMPHASIZED);
        animator.addUpdateListener(a -> {
            lp.width = (Integer) a.getAnimatedValue();
            fill.setLayoutParams(lp);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (fill.getTag(PROGRESS) == a) fill.setTag(PROGRESS, null);
            }
        });
        animator.start();
    }

    /** Subtle breathing pulse for skeleton placeholders; automatically cancelled on detach or playback. */
    public static void pulse(View view) {
        lifecycle(view);
        clearTagAnimator(view, PULSE);
        if (!enabled()) {
            view.setAlpha(0.75f);
            return;
        }
        ValueAnimator animator = ValueAnimator.ofInt(45, 92);
        view.setTag(PULSE, animator);
        animator.setDuration(820);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setRepeatMode(ValueAnimator.REVERSE);
        animator.setInterpolator(EASE_STANDARD);
        animator.addUpdateListener(a -> {
            if (!enabled()) {
                clearTagAnimator(view, PULSE);
                view.setAlpha(1f);
                return;
            }
            view.setAlpha(((Integer) a.getAnimatedValue()) / 100f);
        });
        animator.start();
    }

    public static void stopPulse(View view) {
        clearTagAnimator(view, PULSE);
        view.setAlpha(1f);
    }

    /** Tactile confirmation pop for completed actions or status switches. */
    public static void feedbackSuccess(View view) {
        lifecycle(view);
        if (!enabled()) return;
        view.animate().cancel();
        view.setScaleX(0.95f);
        view.setScaleY(0.95f);
        view.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(0)
                .setDuration(320)
                .setInterpolator(SPRING_SNAPPY)
                .start();
    }

    /** Damped horizontal micro-shake for invalid inputs or failed actions. */
    public static void feedbackError(View view) {
        lifecycle(view);
        if (!enabled()) return;
        clearTagAnimator(view, ANIMATOR);
        float amp = UiDesign.dp(view.getContext(), 7);
        ValueAnimator shake = ValueAnimator.ofInt(0, 1000);
        view.setTag(ANIMATOR, shake);
        shake.setDuration(320);
        shake.setInterpolator(EASE_STANDARD);
        shake.addUpdateListener(a -> {
            float t = ((Integer) a.getAnimatedValue()) / 1000f;
            float damped = (float) (Math.sin(t * Math.PI * 5.0) * (1.0 - t) * amp);
            view.setTranslationX(damped);
        });
        shake.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (view.getTag(ANIMATOR) == a) view.setTag(ANIMATOR, null);
                view.setTranslationX(0f);
            }
        });
        shake.start();
    }

    /** Shows an AlertDialog with unified spring card entrance and no duplicate window transition. */
    public static AlertDialog show(AlertDialog dialog) {
        if (dialog.getWindow() != null) dialog.getWindow().setWindowAnimations(0);
        dialog.show();
        if (dialog.getWindow() != null) {
            View decor = dialog.getWindow().getDecorView();
            lifecycle(decor);
            if (!enabled()) {
                cancel(decor);
            } else {
                decor.animate().cancel();
                decor.setAlpha(0f);
                decor.setScaleX(0.94f);
                decor.setScaleY(0.94f);
                decor.setTranslationY(UiDesign.dp(decor.getContext(), 10));
                decor.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .setStartDelay(0)
                        .setDuration(300)
                        .setInterpolator(SPRING_SMOOTH)
                        .start();
            }
        }
        return dialog;
    }
}
