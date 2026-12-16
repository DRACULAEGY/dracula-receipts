package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The small set of shapes, colours and spacings every screen shares, so the app
 * reads as one product instead of a pile of screens.
 *
 * Palette taken from the reference app: near-black screen, a slightly lighter card
 * surface, muted labels on the right, bright values on the left, a red pill for
 * «غير مكتملة» and a green one for «مكتملة».
 */
public final class Ui {

    public static final int SCREEN = 0xFF12121A;
    public static final int CARD = 0xFF1E1E28;
    public static final int CARD_LINE = 0xFF2A2A36;
    public static final int TEXT = 0xFFF2F2F5;
    public static final int TEXT_FAINT = 0xFF86869A;
    public static final int TEXT_MUTED = 0xFF9A9AA8;
    public static final int PILL_RED = 0xFFB3352F;
    public static final int PILL_GREEN = 0xFF2FA37A;
    public static final int VIOLET = 0xFFB9A9FF;

    public static final int RADIUS_CARD = 16;
    public static final int RADIUS_PILL = 10;

    private Ui() {
    }

    public static int dp(Context context, float value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics());
    }

    public static GradientDrawable rounded(int color, int radiusDp, Context context) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setColor(color);
        shape.setCornerRadius(dp(context, radiusDp));
        return shape;
    }

    public static GradientDrawable outlined(int fill, int stroke, int radiusDp, Context context) {
        GradientDrawable shape = rounded(fill, radiusDp, context);
        shape.setStroke(dp(context, 1), stroke);
        return shape;
    }

    public static TextView text(Context context, String value, float size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    /** Label on the right, value on the left, as the reference app does it. */
    public static View row(Context context, String label, String value) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(context, 10), 0, dp(context, 10));

        TextView labelView = text(context, label, 15f, TEXT_MUTED, false);
        row.addView(labelView, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView valueView = text(context, value, 15f, TEXT, false);
        valueView.setGravity(Gravity.END);
        valueView.setTextIsSelectable(true);
        row.addView(valueView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return row;
    }

    public static TextView pill(Context context, String text, int color) {
        TextView pill = text(context, text, 13f, 0xFFFFFFFF, true);
        pill.setBackground(rounded(color, RADIUS_PILL, context));
        pill.setPadding(dp(context, 14), dp(context, 6), dp(context, 14), dp(context, 6));
        return pill;
    }

    public static View hairline(Context context) {
        View line = new View(context);
        line.setBackgroundColor(CARD_LINE);
        line.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(context, 0.6f))));
        return line;
    }

    /** Puts the same centred-title top bar at the top of a screen's content. */
    public static void attachTopBar(final android.app.Activity activity, int titleRes) {
        android.view.ViewGroup content =
                (android.view.ViewGroup) activity.findViewById(android.R.id.content);
        android.view.View existing = content.getChildAt(0);
        android.widget.FrameLayout bar = new android.widget.FrameLayout(activity);
        bar.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
        bar.setBackgroundColor(SCREEN);
        bar.setPadding(dp(activity, 8), dp(activity, 10), dp(activity, 8), dp(activity, 4));
        TextView title = text(activity, activity.getString(titleRes), 19f, TEXT, true);
        title.setGravity(android.view.Gravity.CENTER);
        android.widget.FrameLayout.LayoutParams titleParams = new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
        titleParams.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        bar.addView(title, titleParams);
        android.widget.ImageView back = icon(activity, R.drawable.ic_back,
                new Runnable() {
                    @Override
                    public void run() {
                        activity.finish();
                    }
                });
        android.widget.FrameLayout.LayoutParams backParams = new android.widget.FrameLayout.LayoutParams(
                dp(activity, 24), dp(activity, 24));
        backParams.gravity = android.view.Gravity.START | android.view.Gravity.TOP;
        backParams.topMargin = dp(activity, 10);
        bar.addView(back, backParams);
        content.addView(bar, 0, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        if (existing != null) {
            android.view.ViewGroup.LayoutParams params = existing.getLayoutParams();
            if (params instanceof android.widget.FrameLayout.LayoutParams) {
                ((android.widget.FrameLayout.LayoutParams) params).topMargin = dp(activity, 54);
                existing.setLayoutParams(params);
            }
        }
    }

    public static android.widget.ImageView icon(Context context, int drawable, Runnable action) {
        android.widget.ImageView view = new android.widget.ImageView(context);
        view.setImageResource(drawable);
        view.setContentDescription(null);
        view.setOnClickListener(v -> action.run());
        return view;
    }

    public static TextView iconButton(Context context, String glyph, Runnable action) {
        TextView view = text(context, glyph, 22f, TEXT, false);
        view.setGravity(Gravity.CENTER);
        int size = dp(context, 40);
        view.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        view.setOnClickListener(v -> action.run());
        return view;
    }
}
