package tech.bogomolov.incomingsmsgateway;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.Gravity;
import android.widget.CompoundButton;

/**
 * A switch drawn by us: one track, one thumb, the thumb inside the track in both
 * states. Nothing here depends on a widget style or a tint list, so what renders
 * is exactly what is drawn.
 */
public class Toggle extends CompoundButton {

    private static final int TRACK_W = 46;
    private static final int TRACK_H = 26;
    private static final int TRACK_ON = 0xFF4A3F7A;
    private static final int TRACK_OFF = 0xFF3A3A4A;
    private static final int THUMB_ON = 0xFFB9A9FF;
    private static final int THUMB_OFF = 0xFF8A8A99;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float fraction;

    public Toggle(Context context) {
        super(context);
        init();
    }

    public Toggle(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        setPadding((int) dp(TRACK_W + 10), 0, 0, 0);
        fraction = isChecked() ? 1f : 0f;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setTextColor(enabled ? 0xFFF2F2F5 : 0xFF8A8A99);
    }

    @Override
    public void setChecked(boolean checked) {
        boolean changed = isChecked() != checked;
        super.setChecked(checked);
        if (changed) {
            animateTo(checked ? 1f : 0f);
        }
    }

    private void animateTo(final float target) {
        if (fraction == target) {
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(fraction, target);
        animator.setDuration(140L);
        animator.addUpdateListener(a -> {
            fraction = (Float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = (int) dp(TRACK_W + 24);
        if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY) {
            width = MeasureSpec.getSize(widthMeasureSpec);
        }
        int height = (int) dp(48);
        CharSequence label = getText();
        if (label != null && label.length() > 0) {
            int available = width - getPaddingLeft() - getPaddingRight();
            if (available > 0) {
                android.text.StaticLayout layout = android.text.StaticLayout.Builder
                        .obtain(label, 0, label.length(), getPaint(), available)
                        .setIncludePad(false)
                        .build();
                height = Math.max(height, layout.getHeight() + (int) dp(12));
            }
        }
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            height = MeasureSpec.getSize(heightMeasureSpec);
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        float trackW = dp(TRACK_W);
        float trackH = dp(TRACK_H);
        float top = (getHeight() - trackH) / 2f;
        float left = 0f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(blend(TRACK_OFF, TRACK_ON, fraction));
        canvas.drawRoundRect(left, top, left + trackW, top + trackH,
                trackH / 2f, trackH / 2f, paint);

        float thumbR = trackH / 2f - dp(3);
        float minX = left + trackH / 2f;
        float maxX = left + trackW - trackH / 2f;
        float cx = minX + (maxX - minX) * fraction;
        paint.setColor(blend(THUMB_OFF, THUMB_ON, fraction));
        canvas.drawCircle(cx, top + trackH / 2f, thumbR, paint);
    }

    private static int blend(int from, int to, float t) {
        int a = (int) ((from >>> 24 & 0xFF) + ((to >>> 24 & 0xFF) - (from >>> 24 & 0xFF)) * t);
        int r = (int) ((from >> 16 & 0xFF) + ((to >> 16 & 0xFF) - (from >> 16 & 0xFF)) * t);
        int g = (int) ((from >> 8 & 0xFF) + ((to >> 8 & 0xFF) - (from >> 8 & 0xFF)) * t);
        int b = (int) ((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
