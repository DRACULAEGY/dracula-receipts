package tech.bogomolov.incomingsmsgateway;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

/**
 * The activity log: one line per change, newest first. Read-only by design.
 */
public class ActivityLogActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTheme(R.style.AppTheme_NoBar);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.SCREEN);
        scroll.setFillViewport(true);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        column.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(column);

        setContentView(scroll);
        Ui.attachTopBar(this, R.string.log_title);
        AppLock.applyTo(this);

        List<ActivityLog.Entry> entries = ActivityLog.read(this);
        if (entries.isEmpty()) {
            TextView empty = Ui.text(this, getString(R.string.log_empty), 15f, Ui.TEXT_MUTED, false);
            empty.setGravity(Gravity.RIGHT);
            column.addView(empty);
            return;
        }
        for (ActivityLog.Entry entry : entries) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            card.setBackground(Ui.rounded(Ui.CARD, Ui.RADIUS_CARD, this));
            card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = Ui.dp(this, 10);
            card.setLayoutParams(params);

            TextView text = Ui.text(this, entry.text, 14f, Ui.TEXT, false);
            text.setGravity(Gravity.RIGHT);
            card.addView(text);

            TextView when = Ui.text(this, entry.when(), 12f, Ui.TEXT_FAINT, false);
            when.setGravity(Gravity.RIGHT);
            when.setPadding(0, Ui.dp(this, 4), 0, 0);
            card.addView(when);

            column.addView(card);
        }
    }
}
