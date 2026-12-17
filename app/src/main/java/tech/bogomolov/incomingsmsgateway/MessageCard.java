package tech.bogomolov.incomingsmsgateway;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * One wallet message as a card, shaped exactly like the reference app: a status
 * pill in the corner, then labelled rows with the label on the right and the value
 * on the left — الحالة، المحفظة، المبلغ، رقم العملية، رقم المرسل، التاريخ.
 */
public final class MessageCard {

    public interface Actions {
        void onOpen(MessageItem item);

        /** A long press: the message in full, with the note and the customer mark. */
        void onHold(MessageItem item);
    }

    private MessageCard() {
    }

    public static View build(Activity activity, MessageItem item, Actions actions) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(Ui.rounded(Ui.CARD, Ui.RADIUS_CARD, activity));
        card.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 14),
                Ui.dp(activity, 16), Ui.dp(activity, 10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = Ui.dp(activity, 12);
        card.setLayoutParams(params);

        // Status pill in the corner, then the first labelled row beside it.
        FrameLayout header = new FrameLayout(activity);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView stateLabel = Ui.text(activity, activity.getString(R.string.card_state), 15f,
                Ui.TEXT_MUTED, false);
        FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        labelParams.gravity = Gravity.TOP | Gravity.END;
        labelParams.topMargin = Ui.dp(activity, 6);
        header.addView(stateLabel, labelParams);

        LinearLayout pillRow = new LinearLayout(activity);
        pillRow.setOrientation(LinearLayout.HORIZONTAL);
        pillRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        pillRow.setGravity(Gravity.CENTER_VERTICAL);
        pillRow.addView(Ui.pill(activity, item.statusLabel(activity), item.statusColor()));
        if (item.duplicates > 1) {
            TextView duplicate = Ui.text(activity,
                    activity.getString(R.string.duplicate_mark, item.duplicates),
                    12f, Ui.VIOLET, true);
            LinearLayout.LayoutParams duplicateParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            duplicateParams.leftMargin = Ui.dp(activity, 10);
            pillRow.addView(duplicate, duplicateParams);
        }
        FrameLayout.LayoutParams pillParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        pillParams.gravity = Gravity.TOP | Gravity.START;
        header.addView(pillRow, pillParams);
        header.setPadding(0, 0, 0, Ui.dp(activity, 6));
        card.addView(header);

        card.addView(Ui.row(activity, activity.getString(R.string.card_wallet),
                item.walletLabel(activity)));
        card.addView(Ui.row(activity, activity.getString(R.string.card_amount),
                item.amountLabel(activity)));
        card.addView(Ui.row(activity, activity.getString(R.string.card_reference),
                item.referenceLabel(activity)));
        if (!CustomerMode.isOn(activity)) {
            card.addView(Ui.row(activity, activity.getString(R.string.card_sender),
                    item.senderLabel(activity)));
        }
        card.addView(Ui.row(activity, activity.getString(R.string.card_date),
                item.dateLabel()));

        final boolean customer = CustomerMode.isOn(activity);
        if (customer) {
            // Only the five fields a customer may see, and no way into the note sheet.
            card.setOnClickListener(v -> actions.onOpen(item));
            card.setClickable(true);
            return card;
        }
        TextView preview = Ui.text(activity, item.body, 11f, Ui.TEXT_FAINT, false);
        preview.setMaxLines(2);
        preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
        preview.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        preview.setPadding(0, Ui.dp(activity, 6), 0, 0);
        card.addView(preview);

        if (item.ruleAction != null) {
            final boolean flagged = Rules.FLAG.equals(item.ruleAction);
            TextView ruleLine = Ui.text(activity,
                    flagged ? activity.getString(R.string.rule_flagged)
                            : activity.getString(R.string.rule_confirmed),
                    12f, flagged ? Ui.VIOLET : Ui.PILL_GREEN, true);
            ruleLine.setGravity(Gravity.RIGHT);
            ruleLine.setPadding(0, Ui.dp(activity, 6), 0, 0);
            card.addView(ruleLine);
        }
        if (item.withCustomer) {
            TextView flag = Ui.text(activity, activity.getString(R.string.with_customer),
                    12f, Ui.PILL_GREEN, true);
            flag.setGravity(Gravity.RIGHT);
            flag.setPadding(0, Ui.dp(activity, 6), 0, 0);
            card.addView(flag);
        }
        if (item.note != null && !item.note.trim().isEmpty()) {
            TextView note = Ui.text(activity, item.note, 12f, Ui.TEXT_MUTED, false);
            note.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            note.setMaxLines(2);
            note.setEllipsize(android.text.TextUtils.TruncateAt.END);
            note.setPadding(0, Ui.dp(activity, 6), 0, 0);
            card.addView(note);
        }

        card.setOnClickListener(v -> actions.onOpen(item));
        card.setOnLongClickListener(v -> {
            actions.onHold(item);
            return true;
        });
        card.setClickable(true);
        return card;
    }

    static String formatDate(long at) {
        if (at <= 0L) {
            return "";
        }
        return new SimpleDateFormat("d MMM yyyy - h:mm a", new Locale("ar")).format(new Date(at));
    }

    static Typeface bold() {
        return Typeface.DEFAULT_BOLD;
    }
}
