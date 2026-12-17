package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

/**
 * Everything that does not add up, in one place: a message whose format is not
 * known, a message with no amount in it, the same operation that arrived twice,
 * and a message whose own words say it failed or was cancelled.
 *
 * Read only. Nothing is confirmed from here; the note and the «اتأكدت مع العميل»
 * mark are the only things this screen writes, and they stay on the phone.
 */
public class ReviewActivity extends AppCompatActivity {

    private LinearLayout list;
    private TextView statusView;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ArabicLocale.wrap(newBase));
    }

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

        statusView = Ui.text(this, "", 13f, Ui.TEXT_MUTED, false);
        statusView.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        statusView.setPadding(0, 0, 0, Ui.dp(this, 12));
        column.addView(statusView);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        column.addView(list);

        setContentView(scroll);
        Ui.attachTopBar(this, R.string.review_title);
        AppLock.applyTo(this);

        render();
    }

    private void render() {
        list.removeAllViews();
        List<Ledger.Row> rows = Ledger.needingReview(Ledger.rows(this));
        if (rows.isEmpty()) {
            statusView.setText(getString(R.string.review_empty));
            return;
        }
        statusView.setText(getString(R.string.review_count, rows.size()));
        for (final Ledger.Row row : rows) {
            list.addView(buildCard(row));
        }
    }

    private View buildCard(final Ledger.Row row) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(Ui.rounded(Ui.CARD, Ui.RADIUS_CARD, this));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = Ui.dp(this, 12);
        card.setLayoutParams(params);

        TextView reason = Ui.text(this, Ledger.reasonText(this, row), 12f, Ui.PILL_RED, true);
        reason.setGravity(Gravity.RIGHT);
        reason.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.addView(reason);

        TextView amount = Ui.text(this, row.item.amountLabel(this), 19f, Ui.TEXT, true);
        amount.setGravity(Gravity.RIGHT);
        amount.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(amount);

        TextView meta = Ui.text(this,
                row.item.walletLabel(this) + " \u00b7 " + row.item.dateLabel(),
                13f, Ui.TEXT_MUTED, false);
        meta.setGravity(Gravity.RIGHT);
        card.addView(meta);

        TextView message = Ui.text(this, row.item.body, 12f, Ui.TEXT_FAINT, false);
        message.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        message.setMaxLines(3);
        message.setEllipsize(android.text.TextUtils.TruncateAt.END);
        message.setPadding(0, Ui.dp(this, 8), 0, 0);
        card.addView(message);

        if (row.item.withCustomer) {
            TextView flag = Ui.text(this, getString(R.string.with_customer), 12f, Ui.PILL_GREEN, true);
            flag.setGravity(Gravity.RIGHT);
            flag.setPadding(0, Ui.dp(this, 6), 0, 0);
            card.addView(flag);
        } else if (row.item.note != null && !row.item.note.trim().isEmpty()) {
            TextView note = Ui.text(this, row.item.note, 12f, Ui.TEXT_MUTED, false);
            note.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            note.setPadding(0, Ui.dp(this, 6), 0, 0);
            card.addView(note);
        }

        card.setOnClickListener(v -> NoteDialog.show(ReviewActivity.this, row, this::render));
        card.setClickable(true);
        return card;
    }
}
