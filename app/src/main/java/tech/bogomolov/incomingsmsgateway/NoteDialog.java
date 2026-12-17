package tech.bogomolov.incomingsmsgateway;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

/**
 * The details of one message: what it says in full, and the two things the owner
 * can add to it — a note of his own, and the «اتأكدت مع العميل» mark.
 *
 * Both stay on the phone. Nothing here writes to the cloud.
 */
public final class NoteDialog {

    public interface After {
        void done();
    }

    private NoteDialog() {
    }

    public static void show(final Activity activity, final Ledger.Row row, final After after) {
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(Ui.dp(activity, 24), Ui.dp(activity, 20),
                Ui.dp(activity, 24), Ui.dp(activity, 8));

        TextView amount = Ui.text(activity, row.item.amountLabel(activity), 20f, Ui.TEXT, true);
        amount.setGravity(Gravity.RIGHT);
        body.addView(amount);

        TextView meta = Ui.text(activity,
                row.item.walletLabel(activity) + " \u00b7 " + row.item.dateLabel(),
                13f, Ui.TEXT_MUTED, false);
        meta.setGravity(Gravity.RIGHT);
        body.addView(meta);

        TextView message = Ui.text(activity, row.item.body, 13f, Ui.TEXT_MUTED, false);
        message.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        message.setPadding(0, Ui.dp(activity, 10), 0, Ui.dp(activity, 10));
        message.setTextIsSelectable(true);
        android.widget.ScrollView messageBox = new android.widget.ScrollView(activity);
        messageBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        messageBox.addView(message);
        body.addView(messageBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final EditText input = new EditText(activity);
        input.setHint(R.string.note_hint);
        input.setTextSize(14f);
        input.setTextColor(Ui.TEXT);
        input.setHintTextColor(Ui.TEXT_MUTED);
        input.setBackgroundResource(R.drawable.field_box);
        input.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 8),
                Ui.dp(activity, 14), Ui.dp(activity, 8));
        input.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        input.setText(row.note.note == null ? "" : row.note.note);
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inputParams.topMargin = Ui.dp(activity, 6);
        body.addView(input, inputParams);

        final Toggle flag = new Toggle(activity);
        flag.setText(activity.getString(R.string.with_customer));
        flag.setTextSize(15f);
        flag.setTextColor(Ui.TEXT);
        flag.setChecked(row.note.withCustomer);
        LinearLayout.LayoutParams flagParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        flagParams.topMargin = Ui.dp(activity, 8);
        body.addView(flag, flagParams);

        AlertDialog dialog = new AlertDialog.Builder(activity, R.style.AppTheme_Dialog)
                .setView(body)
                .setNegativeButton(R.string.btn_cancel, null)
                .setNeutralButton(R.string.share_receipt, (dialogView, which) -> {
                    keep(activity, row, input, flag, after);
                    ReceiptShare.share(activity, row);
                })
                .setPositiveButton(R.string.btn_save, (dialogView, which) ->
                        keep(activity, row, input, flag, after))
                .create();
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    /** Saves what he typed and marked, exactly as the save button does. */
    private static void keep(Activity activity, Ledger.Row row, EditText input,
                             Toggle flag, After after) {
        Ledger.Note note = new Ledger.Note();
        note.note = input.getText() == null ? "" : input.getText().toString().trim();
        note.withCustomer = flag.isChecked();
        note.customer = row.note.customer == null ? "" : row.note.customer;
        Ledger.saveNote(activity, row.key, note);
        ActivityLog.add(activity, activity.getString(R.string.log_note,
                row.item.amountLabel(activity)));
        row.note = note;
        row.item.note = note.note;
        row.item.withCustomer = note.withCustomer;
        if (after != null) {
            after.done();
        }
    }
}
