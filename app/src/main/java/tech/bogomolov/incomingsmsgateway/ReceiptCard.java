package tech.bogomolov.incomingsmsgateway;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * One transaction as a card: the status badge first, then the wallet, the amount,
 * the transfer reference, the sender number and the date, each with its label on
 * the right and its value on the left.
 *
 * The same card is the home screen and the receipts list, because they are the same
 * surface. The two actions on it go through the one atomic transaction in
 * {@link DepositConfirmer}: اكتمال credits exactly once, إلغاء moves no money.
 */
public final class ReceiptCard {

    public interface Actions {
        void onComplete(ReceiptRow row);

        void onCancel(ReceiptRow row);

        void onBlock(ReceiptRow row);

        void onCopy(String label, String value);
    }

    private ReceiptCard() {
    }

    public static View build(Activity activity, final ReceiptRow row, final String currentUid, final Actions actions) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(24, 20, 24, 16);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = 12;
        card.setLayoutParams(cardParams);
        card.setBackgroundResource(android.R.drawable.editbox_background_normal);

        TextView badge = new TextView(activity);
        badge.setText(row.statusLabel(activity));
        badge.setTextSize(13f);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextColor(row.statusColor(activity));
        card.addView(badge);

        card.addView(line(activity, activity.getString(R.string.card_wallet), row.walletLabel(activity)));
        card.addView(line(activity, activity.getString(R.string.card_amount), row.amountLabel()));
        card.addView(line(activity, activity.getString(R.string.card_reference), row.reference));
        card.addView(line(activity, activity.getString(R.string.card_sender), row.senderNumber));
        card.addView(line(activity, activity.getString(R.string.card_date), row.dateLabel()));
        card.addView(line(activity, activity.getString(R.string.card_by), row.reviewLabel(activity, currentUid)));

        LinearLayout actionsRow = new LinearLayout(activity);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        if (row.canAct()) {
            Button complete = new Button(activity);
            complete.setText(R.string.card_complete);
            complete.setOnClickListener(v -> actions.onComplete(row));
            actionsRow.addView(complete);

            Button cancel = new Button(activity);
            cancel.setText(R.string.card_cancel);
            cancel.setOnClickListener(v -> actions.onCancel(row));
            actionsRow.addView(cancel);
        }

        Button block = new Button(activity);
        block.setText(R.string.card_block);
        block.setEnabled(row.senderNumber != null && !row.senderNumber.isEmpty());
        block.setOnClickListener(v -> actions.onBlock(row));
        actionsRow.addView(block);

        card.addView(actionsRow);
        return card;
    }

    private static View line(Activity activity, String label, String value) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setPadding(0, 6, 0, 0);

        TextView labelView = new TextView(activity);
        labelView.setText(label);
        labelView.setTextSize(12f);
        labelView.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(labelView);

        TextView valueView = new TextView(activity);
        String shown = value == null || value.isEmpty()
                ? activity.getString(R.string.inbox_none) : value;
        valueView.setText(shown);
        valueView.setTextSize(13f);
        valueView.setPadding(12, 0, 0, 0);
        valueView.setTextIsSelectable(true);
        row.addView(valueView);
        return row;
    }

    public static String formatDate(long at) {
        if (at <= 0L) {
            return "";
        }
        return new SimpleDateFormat("d MMM yyyy - h:mm a", new Locale("ar")).format(new Date(at));
    }
}
