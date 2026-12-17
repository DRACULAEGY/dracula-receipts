package tech.bogomolov.incomingsmsgateway;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The week's confirmed money in one screen: the total, how many transactions, the
 * biggest customer and the wallet that carried the most.
 *
 * A rolling seven days, and the window is printed on the screen so the numbers can
 * never be mistaken for a calendar week. A week with nothing confirmed says so
 * instead of showing zeros.
 */
public class WeeklyActivity extends AppCompatActivity {

    private static final long WINDOW_MS = 7L * 24L * 60L * 60L * 1000L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTheme(R.style.AppTheme_NoBar);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.SCREEN);
        scroll.setFillViewport(true);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(build());
        setContentView(scroll);
        Ui.attachTopBar(this, R.string.report_title);
        AppLock.applyTo(this);
    }

    private View build() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        column.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 24));

        long now = System.currentTimeMillis();
        long from = now - WINDOW_MS;

        double total = 0d;
        int count = 0;
        Map<String, Double> customers = new LinkedHashMap<>();
        Map<String, Double> methods = new LinkedHashMap<>();
        List<Ledger.Row> rows = Ledger.rows(this);
        for (Ledger.Row row : rows) {
            if (!row.isDone() || row.item.at < from || row.amount <= 0d) {
                continue;
            }
            total += row.amount;
            count++;
            String customer = row.note != null && row.note.customer != null
                    ? row.note.customer.trim() : "";
            if (customer.isEmpty() && row.item.parsed != null
                    && row.item.parsed.senderNumber != null) {
                customer = row.item.parsed.senderNumber;
            }
            if (customer.isEmpty()) {
                customer = getString(R.string.receipt_wallet_unknown);
            }
            add(customers, customer, row.amount);
            String method = row.item.walletName == null || row.item.walletName.isEmpty()
                    ? getString(R.string.receipt_wallet_unknown) : row.item.walletName;
            add(methods, method, row.amount);
        }

        TextView window = Ui.text(this, getString(R.string.report_window,
                day(from), day(now)), 13f, Ui.TEXT_MUTED, false);
        window.setGravity(Gravity.RIGHT);
        window.setPadding(0, 0, 0, Ui.dp(this, 12));
        column.addView(window);

        if (count == 0) {
            TextView empty = Ui.text(this, getString(R.string.report_empty), 15f, Ui.TEXT_MUTED, false);
            empty.setGravity(Gravity.RIGHT);
            column.addView(empty);
            return column;
        }

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(Ui.rounded(Ui.CARD, Ui.RADIUS_CARD, this));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        TextView totalLabel = Ui.text(this, getString(R.string.report_total), 13f, Ui.TEXT_MUTED, false);
        totalLabel.setGravity(Gravity.RIGHT);
        card.addView(totalLabel);
        TextView totalValue = Ui.text(this,
                Amounts.mask(this, WalletBook.Entry.format(total) + " "
                        + getString(R.string.currency_egp)),
                34f, Ui.VIOLET, true);
        totalValue.setGravity(Gravity.RIGHT);
        card.addView(totalValue);
        column.addView(card);

        column.addView(Ui.row(this, getString(R.string.report_count), String.valueOf(count)));
        column.addView(Ui.row(this, getString(R.string.report_top_customer), top(customers)));
        column.addView(Ui.row(this, getString(R.string.report_top_method), top(methods)));
        return column;
    }

    private static void add(Map<String, Double> map, String key, double amount) {
        Double old = map.get(key);
        map.put(key, old == null ? amount : old + amount);
    }

    private String top(Map<String, Double> map) {
        String best = null;
        double bestValue = -1d;
        for (Map.Entry<String, Double> entry : map.entrySet()) {
            if (entry.getValue() > bestValue) {
                bestValue = entry.getValue();
                best = entry.getKey();
            }
        }
        if (best == null) {
            return getString(R.string.inbox_none);
        }
        return best + " \u00b7 " + WalletBook.Entry.format(bestValue);
    }

    private static String day(long at) {
        return new SimpleDateFormat("d MMM", new Locale("ar")).format(new Date(at));
    }
}
