package io.github.phiscript.root;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.TextView;
import io.github.phiscript.RuntimeState;

/** Lifecycle/animation-policy host model; no Android pixels or rendering claim. */
public final class UiMotionRegression {
    private static int checks;

    private static void ok(boolean value, String why) {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static void nonLinear(View view, String path) {
        ok(!view.motion.startedInterpolators.isEmpty(), path + " did not animate");
        for (TimeInterpolator value : view.motion.startedInterpolators) {
            ok(value != null && !(value instanceof LinearInterpolator),
                    path + " used a linear or null interpolator");
            ok(value instanceof UiMotion.SpringInterpolator || value instanceof UiMotion.CubicBezierInterpolator,
                    path + " did not use a unified UiMotion spring or cubic-bezier curve");
        }
    }

    private static void checkCurveMath() {
        TimeInterpolator[] curves = {
                UiMotion.SPRING_SNAPPY, UiMotion.SPRING_SMOOTH, UiMotion.SPRING_LIQUID,
                UiMotion.EASE_EMPHASIZED, UiMotion.EASE_STANDARD, UiMotion.EASE_PRESS
        };
        for (TimeInterpolator curve : curves) {
            ok(Math.abs(curve.getInterpolation(0f)) < 1e-4f, "curve did not start at 0");
            ok(Math.abs(curve.getInterpolation(1f) - 1f) < 1e-4f, "curve did not end at 1");
            ok(Math.abs(curve.getInterpolation(0.5f) - 0.5f) > 0.05f, "curve degenerated to linear");
        }
        float peak = 0f;
        for (int i = 1; i < 100; i++) {
            peak = Math.max(peak, UiMotion.SPRING_LIQUID.getInterpolation(i / 100f));
        }
        ok(peak > 1.01f && peak < 1.15f, "liquid spring overshoot outside natural physical range: " + peak);
    }

    public static void main(String[] args) {
        checkCurveMath();
        Context c = new Context();
        ValueAnimator.enabled = true;
        RuntimeState.INSTANCE.getRunning().set(false);

        View v = new View(c);
        v.motion.setInterpolator(new LinearInterpolator());
        UiMotion.enter(v, 2);
        ok(v.motion.starts == 1 && v.getAlpha() == 0, "entry must start once");
        nonLinear(v, "entry");
        v.detach();
        ok(v.getAlpha() == 1 && v.getTranslationY() == 0 && v.getScaleX() == 1 && v.getScaleY() == 1,
                "detached entry not reset");

        ValueAnimator.enabled = false;
        View reduced = new View(c);
        UiMotion.enter(reduced, 0);
        ok(reduced.motion.starts == 0 && reduced.getAlpha() == 1, "system animation scale zero must be immediate");

        ValueAnimator.enabled = true;
        RuntimeState.INSTANCE.getRunning().set(true);
        View playing = new View(c);
        UiMotion.enter(playing, 0);
        ok(playing.motion.starts == 0, "animation started during playback");
        RuntimeState.INSTANCE.getRunning().set(false);

        RuntimeState.INSTANCE.getActiveTouchStop().set(new Object());
        ok(!UiMotion.enabled(), "touch transport must also suppress animations");
        RuntimeState.INSTANCE.getActiveTouchStop().set(null);

        TextView state = new TextView(c);
        state.motion.setInterpolator(new LinearInterpolator());
        UiMotion.state(state, "Ready");
        nonLinear(state, "state alpha");
        int count = state.motion.starts;
        UiMotion.state(state, new String("Ready"));
        ok(state.textWrites == 1 && state.motion.starts == count, "unchanged ticker state was rebound");

        ViewGroup parent = new ViewGroup(c);
        View details = new View(c);
        details.width = 0;
        details.setVisibility(View.GONE);
        parent.addView(details);
        UiMotion.toggle(details, true);
        ok(UiMotion.expanded(details) && details.getVisibility() == View.VISIBLE, "first GONE expansion failed");
        ValueAnimator.finishAll();
        ok(details.getLayoutParams().height == -2 && details.getVisibility() == View.VISIBLE,
                "expanded content fixed to obsolete height");

        UiMotion.toggle(details, false);
        details.detach();
        ValueAnimator.finishAll();
        ok(!UiMotion.expanded(details) && details.getVisibility() == View.GONE && details.getLayoutParams().height == -2,
                "collapse after detach leaked animation/end callback");

        UiMotion.toggle(details, true);
        UiMotion.toggle(details, false);
        UiMotion.toggle(details, true);
        ValueAnimator.finishAll();
        ok(details.getVisibility() == View.VISIBLE && UiMotion.expanded(details) && details.getAlpha() == 1f,
                "rapid toggle ended in stale state");
        for (ValueAnimator animator : ValueAnimator.all) {
            ok(animator.interpolator instanceof UiMotion.CubicBezierInterpolator,
                    "expand/collapse/rapid-toggle animator did not use emphasized easing curve");
        }

        int beforeReduced = ValueAnimator.all.size();
        ValueAnimator.enabled = false;
        UiMotion.toggle(details, false);
        ok(details.getVisibility() == View.GONE && ValueAnimator.all.size() == beforeReduced,
                "reduced-motion collapse was delayed or allocated an animation");

        View press = new View(c);
        UiMotion.bindPress(press);
        press.touch.onTouch(press, new MotionEvent(MotionEvent.ACTION_DOWN));
        ok(press.motion.starts == 0, "press ignored reduced-motion setting");

        ValueAnimator.enabled = true;
        press.motion.setInterpolator(new DecelerateInterpolator());
        int cancelsBefore = press.motion.cancels;
        press.touch.onTouch(press, new MotionEvent(MotionEvent.ACTION_DOWN));
        nonLinear(press, "press down");
        press.touch.onTouch(press, new MotionEvent(MotionEvent.ACTION_UP));
        ok(press.motion.cancels > cancelsBefore, "rapid press reversal did not cancel in-flight animator");
        nonLinear(press, "press up");
        press.touch.onTouch(press, new MotionEvent(MotionEvent.ACTION_CANCEL));
        nonLinear(press, "press cancel");
        ok(press.motion.targetX == 1 && press.motion.targetY == 1, "cancelled press remained scaled");

        ViewGroup tree = new ViewGroup(c);
        View child = new View(c);
        tree.addView(child);
        child.setAlpha(0.1f);
        UiMotion.cancelTree(tree);
        ok(child.getAlpha() == 1, "subtree animation not reset");

        android.app.AlertDialog dialog = new android.app.AlertDialog();
        UiMotion.show(dialog);
        ok(dialog.shown && dialog.getWindow().getDecorView().motion.starts == 1
                        && dialog.getWindow().animations == 0,
                "dialog entry not attached to actual shown dialog or duplicate window animation enabled");
        nonLinear(dialog.getWindow().getDecorView(), "dialog entry");

        View play = new View(c), library = new View(c), settings = new View(c);
        library.setVisibility(View.GONE);
        settings.setVisibility(View.GONE);
        UiMotion.switchPage(null, play);
        ok(play.getVisibility() == View.VISIBLE, "initial page hidden");
        UiMotion.switchPage(play, library);
        ok(play.getVisibility() == View.GONE && library.getVisibility() == View.VISIBLE,
                "two visible or zero visible pages");
        nonLinear(library, "library tab");
        UiMotion.switchPage(library, settings);
        ok(library.getVisibility() == View.GONE && settings.getVisibility() == View.VISIBLE,
                "settings tab switch left stale page");
        UiMotion.switchPage(settings, play);
        ok(settings.getVisibility() == View.GONE && play.getVisibility() == View.VISIBLE,
                "quick tab return restored wrong page");

        ValueAnimator.enabled = false;
        int starts = library.motion.starts;
        UiMotion.switchPage(play, library);
        ok(play.getVisibility() == View.GONE && library.getAlpha() == 1 && library.motion.starts == starts,
                "reduced-motion page switch animated");

        System.out.println("PASS " + checks
                + " native UI lifecycle checks: spring/bezier physics, interruption, multi-page visibility, reduced motion, playback exclusion, state coalescing and detach.");
    }
}
