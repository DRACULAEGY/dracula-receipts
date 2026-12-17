package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

/**
 * One card per wallet: how many messages it sent, the last balance it printed, and
 * the balance the phone expects from those messages.
 *
 * When the two disagree the card says so. The owner can also give a wallet a
 * starting balance, which is the only number the app accepts from a hand.
 */
public class WalletActivity extends AppCompatActivity {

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

        statusView = Ui.text(this, getString(R.string.wallets_subtitle), 13f, Ui.TEXT_MUTED, false);
        statusView.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        statusView.setPadding(0, 0, 0, Ui.dp(this, 12));
        column.addView(statusView);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        column.addView(list);

        setContentView(scroll);
        Ui.attachTopBar(this, R.string.wallets_title);
        AppLock.applyTo(this);

        render();
    }

    private void render() {
        list.removeAllViews();
        final List<WalletBook.Entry> entries =
                WalletBook.book(this, Ledger.rows(this));
        if (entries.isEmpty()) {
            list.addView(Ui.text(this, getString(R.string.wallets_empty), 14f, Ui.TEXT_MUTED, false));
            return;
        }
        for (final WalletBook.Entry entry : entries) {
            list.addView(buildCard(entry));
        }
    }

    private View buildCard(final WalletBook.Entry entry) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(Ui.rounded(Ui.CARD, Ui.RADIUS_CARD, this));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = Ui.dp(this, 12);
        card.setLayoutParams(params);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = Ui.text(this, entry.name, 17f, Ui.VIOLET, true);
        name.setGravity(Gravity.RIGHT);
        head.addView(name, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (entry.mismatch) {
            head.addView(Ui.pill(this, getString(R.string.wallet_mismatch), Ui.PILL_RED));
        }
        card.addView(head);

        // A disagreement is either the newest message's own business, in which case the
        // printed row already carries its number, or an older message's, which then needs
        // to be named. Never print the same number twice on one card.
        final boolean badIsNewest = entry.mismatch
                && Math.abs(entry.badPrinted - entry.lastPrinted) <= 0.01d;
        card.addView(Ui.row(this, getString(R.string.wallet_printed), entry.printedLabel(this)));
        if (badIsNewest) {
            card.addView(Ui.row(this, getString(R.string.wallet_expected),
                    WalletBook.Entry.format(entry.badExpected)));
        } else if (entry.expected >= 0d && Math.abs(entry.expected - entry.lastPrinted) > 0.01d) {
            card.addView(Ui.row(this, getString(R.string.wallet_expected), entry.expectedLabel(this)));
        }
        card.addView(Ui.row(this, getString(R.string.wallet_count),
                String.valueOf(entry.count)));
        if (entry.mismatch && !badIsNewest) {
            card.addView(Ui.row(this, getString(R.string.wallet_bad_printed),
                    WalletBook.Entry.format(entry.badPrinted)));
            card.addView(Ui.row(this, getString(R.string.wallet_bad_expected),
                    WalletBook.Entry.format(entry.badExpected)));
        }

        card.setOnClickListener(v -> askStarting(entry));
        card.setClickable(true);
        return card;
    }

    private void askStarting(final WalletBook.Entry entry) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(Ui.dp(this, 24), Ui.dp(this, 18), Ui.dp(this, 24), Ui.dp(this, 8));

        TextView title = Ui.text(this, getString(R.string.wallet_start_title, entry.name),
                16f, Ui.TEXT, true);
        title.setGravity(Gravity.RIGHT);
        body.addView(title);

        final EditText input = new EditText(this);
        input.setHint(R.string.wallet_start_hint);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setTextSize(15f);
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.TEXT_MUTED);
        input.setBackgroundResource(R.drawable.field_box);
        input.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        input.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        input.setGravity(Gravity.RIGHT);
        if (entry.starting >= 0d) {
            input.setText(WalletBook.Entry.format(entry.starting));
        }
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inputParams.topMargin = Ui.dp(this, 12);
        body.addView(input, inputParams);

        AlertDialog dialog = new AlertDialog.Builder(this, R.style.AppTheme_Dialog)
                .setView(body)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_save, (dialogView, which) -> {
                    String typed = input.getText() == null ? "" : input.getText().toString().trim();
                    double value = Ledger.parseAmount(typed);
                    WalletBook.saveStarting(this, entry.name, value);
                    Toast.makeText(this, getString(R.string.wallet_start_saved),
                            Toast.LENGTH_SHORT).show();
                    render();
                })
                .create();
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }
}
