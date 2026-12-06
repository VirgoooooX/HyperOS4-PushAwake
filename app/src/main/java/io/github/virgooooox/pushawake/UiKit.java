package io.github.virgooooox.pushawake;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Lightweight native UI kit: palette, modern pill switch, vector glyphs, and rounded card dialogs. */
final class UiKit {
    final Activity act;
    final boolean dark;
    final int bg, surface, surfaceSubtle, ink, inkSecondary, muted, border, divider;
    final int accent, accentBg, accentText, heroBg, heroBorder;
    final int green, greenBg, amber, amberBg, danger, dangerBg, switchTrackOff, rippleColor;

    UiKit(Activity activity) {
        this.act = activity;
        this.dark = (activity.getResources().getConfiguration().uiMode & 0x30) == 0x20;
        bg             = dark ? 0xFF0E1412 : 0xFFF5F7F6;
        surface        = dark ? 0xFF17201C : 0xFFFFFFFF;
        surfaceSubtle  = dark ? 0xFF1F2B26 : 0xFFF0F4F2;
        ink            = dark ? 0xFFEBF2EE : 0xFF111C17;
        inkSecondary   = dark ? 0xFFB8C7BF : 0xFF4A5B53;
        muted          = dark ? 0xFF82968C : 0xFF72827A;
        border         = dark ? 0xFF26332D : 0xFFE5ECE8;
        divider        = dark ? 0xFF202C26 : 0xFFEDF2EF;
        accent         = dark ? 0xFF4CD3A1 : 0xFF0F7657;
        accentBg       = dark ? 0xFF1B382D : 0xFFE6F4EE;
        accentText     = dark ? 0xFF0B2219 : 0xFFFFFFFF;
        heroBg         = dark ? 0xFF15251F : 0xFFFFFFFF;
        heroBorder     = dark ? 0xFF244337 : 0xFFD9EAE2;
        green          = dark ? 0xFF5CE0AE : 0xFF16794B;
        greenBg        = dark ? 0xFF18382B : 0xFFE6F6EE;
        amber          = dark ? 0xFFF0BE6F : 0xFFA6620C;
        amberBg        = dark ? 0xFF382D19 : 0xFFFDF3E3;
        danger         = dark ? 0xFFF29991 : 0xFFB9382C;
        dangerBg       = dark ? 0xFF3B211F : 0xFFFCECEB;
        switchTrackOff = dark ? 0xFF314039 : 0xFFD2DDD7;
        rippleColor    = dark ? 0x28FFFFFF : 0x18000000;
    }

    void applySystemBars() {
        Window w = act.getWindow();
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(surface);
        w.getDecorView().setSystemUiVisibility(
            dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        );
    }

    int dp(float n) {
        return Math.round(n * act.getResources().getDisplayMetrics().density);
    }

    GradientDrawable rounded(int fill, float radiusDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) d.setStroke(dp(1), strokeColor);
        return d;
    }

    RippleDrawable ripple(int fill, float radiusDp, int strokeColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), rounded(fill, radiusDp, strokeColor), null);
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(act);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(act);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    void space(LinearLayout parent, float heightDp) {
        parent.addView(new View(act), new LinearLayout.LayoutParams(1, dp(heightDp)));
    }

    void gap(LinearLayout parent, float widthDp) {
        parent.addView(new View(act), new LinearLayout.LayoutParams(dp(widthDp), 1));
    }

    View dividerLine(LinearLayout parent, float verticalMarginDp) {
        View v = new View(act);
        v.setBackgroundColor(divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.topMargin = dp(verticalMarginDp);
        lp.bottomMargin = dp(verticalMarginDp);
        parent.addView(v, lp);
        return v;
    }

    TextView text(String s, float sizeSp, int color, boolean medium) {
        TextView v = new TextView(act);
        v.setText(s);
        v.setTextSize(sizeSp);
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setLineSpacing(dp(3), 1f);
        if (medium) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return v;
    }

    TextView boldText(String s, float sizeSp, int color) {
        TextView v = text(s, sizeSp, color, false);
        v.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return v;
    }

    LinearLayout card(LinearLayout parent) {
        LinearLayout c = column();
        c.setBackground(rounded(surface, 18, border));
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(12);
        parent.addView(c, lp);
        return c;
    }

    LinearLayout statusBadge(String label, int fg, int bgFill, boolean withDot) {
        LinearLayout pill = row();
        pill.setBackground(rounded(bgFill, 99, 0));
        pill.setPadding(dp(withDot ? 8 : 10), dp(5), dp(10), dp(5));
        if (withDot) {
            View dot = new View(act);
            dot.setBackground(rounded(fg, 99, 0));
            pill.addView(dot, new LinearLayout.LayoutParams(dp(6), dp(6)));
            gap(pill, 6);
        }
        TextView t = text(label, 11.5f, fg, true);
        t.setSingleLine(true);
        pill.addView(t);
        return pill;
    }

    TextView primaryButton(String label, Runnable onClick) {
        TextView t = text(label, 14, accentText, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(46));
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setBackground(ripple(accent, 14, 0));
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    TextView tonalButton(String label, Runnable onClick) {
        TextView t = text(label, 13.5f, accent, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(42));
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        t.setBackground(ripple(accentBg, 13, 0));
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    TextView subtleButton(String label, Runnable onClick) {
        TextView t = text(label, 13.5f, inkSecondary, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(42));
        t.setPadding(dp(14), dp(8), dp(14), dp(8));
        t.setBackground(ripple(surfaceSubtle, 13, 0));
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    TextView ghostAction(String label, int color, Runnable onClick) {
        TextView t = text(label, 13, color, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(36));
        t.setPadding(dp(10), dp(6), dp(10), dp(6));
        t.setBackground(ripple(Color.TRANSPARENT, 10, 0));
        t.setOnClickListener(v -> onClick.run());
        return t;
    }

    FrameLayout iconBadge(int glyph, int fg, int bgFill, int boxDp, int iconDp) {
        FrameLayout box = new FrameLayout(act);
        box.setBackground(rounded(bgFill, boxDp >= 40 ? 14 : 10, 0));
        GlyphView icon = new GlyphView(act, glyph, fg);
        box.addView(icon, new FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER));
        box.setLayoutParams(new LinearLayout.LayoutParams(dp(boxDp), dp(boxDp)));
        return box;
    }

    Dialog createCardDialog(String titleText, String subtitleText, View contentView, View footerView) {
        Dialog dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        LinearLayout card = column();
        card.setBackground(rounded(surface, 24, border));
        card.setPadding(dp(20), dp(20), dp(20), dp(18));

        card.addView(text(titleText, 19, ink, true));
        if (subtitleText != null && !subtitleText.isEmpty()) {
            space(card, 4);
            card.addView(text(subtitleText, 12.5f, muted, false));
        }
        space(card, 14);

        ScrollView scroller = new ScrollView(act);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroller.addView(contentView, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, 0, 1);
        card.addView(scroller, slp);

        if (footerView != null) {
            space(card, 16);
            card.addView(footerView, new LinearLayout.LayoutParams(-1, -2));
        }

        FrameLayout wrapper = new FrameLayout(act);
        wrapper.setPadding(dp(18), dp(24), dp(18), dp(24));
        wrapper.addView(card, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        wrapper.setOnClickListener(v -> dialog.dismiss());
        card.setOnClickListener(v -> {});

        dialog.setContentView(wrapper);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = act.getResources().getDisplayMetrics().widthPixels;
            int targetW = Math.min(screenW, dp(420));
            w.setLayout(targetW, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = dark ? 0.62f : 0.42f;
            w.setAttributes(lp);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        return dialog;
    }

    /** Modern animated pill toggle switch with zero external UI dependencies. */
    final class PillSwitch extends View {
        interface OnCheckedChangeListener {
            void onCheckedChanged(PillSwitch view, boolean isChecked);
        }

        private boolean checked;
        private float progress;
        private ValueAnimator animator;
        private OnCheckedChangeListener listener;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final ArgbEvaluator colorEval = new ArgbEvaluator();

        PillSwitch(Context context) {
            super(context);
            setClickable(true);
            setFocusable(true);
            setOnClickListener(v -> {
                if (!isEnabled()) return;
                setChecked(!checked, true);
                if (listener != null) listener.onCheckedChanged(this, checked);
            });
        }

        void setOnCheckedChangeListener(OnCheckedChangeListener l) {
            this.listener = l;
        }

        boolean isChecked() {
            return checked;
        }

        void setChecked(boolean on, boolean animate) {
            if (this.checked == on && (!animate || (animator == null && progress == (on ? 1f : 0f)))) {
                return;
            }
            this.checked = on;
            float target = on ? 1f : 0f;
            if (animator != null) {
                animator.cancel();
                animator = null;
            }
            if (animate) {
                animator = ValueAnimator.ofFloat(progress, target);
                animator.setDuration(170);
                animator.setInterpolator(new DecelerateInterpolator());
                animator.addUpdateListener(a -> {
                    progress = (float) a.getAnimatedValue();
                    invalidate();
                });
                animator.start();
            } else {
                progress = target;
                invalidate();
            }
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            setAlpha(enabled ? 1f : 0.4f);
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(dp(44), dp(26));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float r = h / 2f;

            trackRect.set(0, 0, w, h);
            int trackColor = (int) colorEval.evaluate(progress, switchTrackOff, accent);
            trackPaint.setColor(trackColor);
            canvas.drawRoundRect(trackRect, r, r, trackPaint);

            float pad = dp(3);
            float thumbR = (h - pad * 2f) / 2f;
            float cx = pad + thumbR + progress * (w - pad * 2f - thumbR * 2f);
            float cy = h / 2f;

            shadowPaint.setColor(dark ? 0x33000000 : 0x22000000);
            canvas.drawCircle(cx, cy + dp(0.8f), thumbR, shadowPaint);

            thumbPaint.setColor(Color.WHITE);
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);
        }

        @Override
        public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            info.setClassName("android.widget.Switch");
            info.setCheckable(true);
            info.setChecked(checked);
        }
    }

    /** Crisp 24x24 vector glyph renderer. */
    static final class GlyphView extends View {
        static final int OVERVIEW = 0;
        static final int APPS = 1;
        static final int BOLT = 2;
        static final int MOON = 3;
        static final int SEARCH = 4;
        static final int CLOSE = 5;
        static final int PLUS = 6;
        static final int HELP = 7;
        static final int CHEVRON = 8;
        static final int CHECK = 9;
        static final int SCAN = 10;

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int kind;
        int color;

        GlyphView(Context context, int kind, int color) {
            super(context);
            this.kind = kind;
            this.color = color;
        }

        void setColor(int c) {
            if (this.color != c) {
                this.color = c;
                invalidate();
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.scale(getWidth() / 24f, getHeight() / 24f);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.9f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            path.reset();

            switch (kind) {
                case OVERVIEW -> {
                    path.moveTo(12f, 3.0f);
                    path.lineTo(19.5f, 6.0f);
                    path.lineTo(19.5f, 11.8f);
                    path.cubicTo(19.5f, 16.4f, 16.2f, 19.6f, 12f, 21.0f);
                    path.cubicTo(7.8f, 19.6f, 4.5f, 16.4f, 4.5f, 11.8f);
                    path.lineTo(4.5f, 6.0f);
                    path.close();
                    canvas.drawPath(path, p);
                    path.reset();
                    path.moveTo(7.8f, 12.2f);
                    path.lineTo(10.4f, 12.2f);
                    path.lineTo(11.6f, 9.2f);
                    path.lineTo(13.2f, 14.6f);
                    path.lineTo(14.5f, 12.2f);
                    path.lineTo(16.4f, 12.2f);
                    canvas.drawPath(path, p);
                }
                case APPS -> {
                    canvas.drawRoundRect(3.2f, 3.2f, 10.6f, 10.6f, 2.5f, 2.5f, p);
                    canvas.drawRoundRect(13.4f, 3.2f, 20.8f, 10.6f, 2.5f, 2.5f, p);
                    canvas.drawRoundRect(3.2f, 13.4f, 10.6f, 20.8f, 2.5f, 2.5f, p);
                    canvas.drawRoundRect(13.4f, 13.4f, 20.8f, 20.8f, 2.5f, 2.5f, p);
                }
                case BOLT -> {
                    p.setStyle(Paint.Style.FILL);
                    path.moveTo(13.5f, 2.5f);
                    path.lineTo(5.8f, 13.4f);
                    path.lineTo(11.3f, 13.4f);
                    path.lineTo(9.8f, 21.5f);
                    path.lineTo(18.2f, 10.4f);
                    path.lineTo(12.6f, 10.4f);
                    path.close();
                    canvas.drawPath(path, p);
                }
                case MOON -> {
                    path.moveTo(19.2f, 14.8f);
                    path.cubicTo(17.8f, 15.5f, 16.2f, 15.8f, 14.5f, 15.5f);
                    path.cubicTo(10.8f, 14.8f, 8.2f, 11.4f, 8.7f, 7.6f);
                    path.cubicTo(8.9f, 6.2f, 9.5f, 4.9f, 10.4f, 3.9f);
                    path.cubicTo(6.3f, 4.6f, 3.5f, 8.4f, 4.1f, 12.6f);
                    path.cubicTo(4.7f, 16.9f, 8.5f, 20.0f, 12.8f, 19.7f);
                    path.cubicTo(15.6f, 19.5f, 18.0f, 17.6f, 19.2f, 14.8f);
                    path.close();
                    canvas.drawPath(path, p);
                }
                case SEARCH -> {
                    canvas.drawCircle(10.8f, 10.8f, 6.6f, p);
                    canvas.drawLine(15.7f, 15.7f, 20.2f, 20.2f, p);
                }
                case CLOSE -> {
                    canvas.drawLine(6.5f, 6.5f, 17.5f, 17.5f, p);
                    canvas.drawLine(17.5f, 6.5f, 6.5f, 17.5f, p);
                }
                case PLUS -> {
                    canvas.drawLine(12f, 5f, 12f, 19f, p);
                    canvas.drawLine(5f, 12f, 19f, 12f, p);
                }
                case HELP -> {
                    canvas.drawCircle(12f, 12f, 8.8f, p);
                    path.moveTo(9.4f, 9.4f);
                    path.cubicTo(9.4f, 7.8f, 10.6f, 7.0f, 12.0f, 7.0f);
                    path.cubicTo(13.5f, 7.0f, 14.6f, 7.9f, 14.6f, 9.3f);
                    path.cubicTo(14.6f, 10.5f, 13.7f, 11.1f, 12.8f, 11.7f);
                    path.cubicTo(12.2f, 12.1f, 12.0f, 12.5f, 12.0f, 13.3f);
                    canvas.drawPath(path, p);
                    p.setStyle(Paint.Style.FILL);
                    canvas.drawCircle(12f, 16.7f, 1.15f, p);
                }
                case CHEVRON -> {
                    path.moveTo(9.2f, 6.5f);
                    path.lineTo(14.8f, 12f);
                    path.lineTo(9.2f, 17.5f);
                    canvas.drawPath(path, p);
                }
                case CHECK -> {
                    path.moveTo(5.2f, 12.4f);
                    path.lineTo(9.8f, 17.0f);
                    path.lineTo(18.8f, 7.6f);
                    canvas.drawPath(path, p);
                }
                case SCAN -> {
                    path.moveTo(4f, 8.5f); path.lineTo(4f, 5.5f); path.lineTo(7f, 5.5f);
                    path.moveTo(17f, 5.5f); path.lineTo(20f, 5.5f); path.lineTo(20f, 8.5f);
                    path.moveTo(20f, 15.5f); path.lineTo(20f, 18.5f); path.lineTo(17f, 18.5f);
                    path.moveTo(7f, 18.5f); path.lineTo(4f, 18.5f); path.lineTo(4f, 15.5f);
                    canvas.drawPath(path, p);
                    canvas.drawLine(6.5f, 12f, 17.5f, 12f, p);
                }
                default -> {}
            }
            canvas.restore();
        }
    }
}
