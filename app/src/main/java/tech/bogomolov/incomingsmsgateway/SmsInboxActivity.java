package tech.bogomolov.incomingsmsgateway;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * What the app saw, and what it understood, with nothing written anywhere.
 *
 * Every message the phone received is listed with its sender and its text. The
 * parser's verdict is shown plainly: until the real wallet formats are known,
 * every message is marked NOT UNDERSTOOD. There is a copy button per message so a
 * real one can be sent on, and there is no Firestore write, no credit, no deposit
 * and no notification anywhere in this screen.
 */
public class SmsInboxActivity extends AppCompatActivity {

    private LinearLayout listView;
    private TextView statusView;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ArabicLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTheme(R.style.AppTheme_NoBar);
        setContentView(R.layout.activity_sms_inbox);
        Ui.attachTopBar(this, R.string.inbox_title);
        AppLock.applyTo(this);

        listView = findViewById(R.id.inbox_list);
        statusView = findViewById(R.id.inbox_status);

        render();
    }

    private void render() {
        listView.removeAllViews();
        List<SeenSms.Entry> entries = new ArrayList<>();
        int hidden = 0;
        for (SeenSms.Entry entry : SeenSms.readAll(this)) {
            if (BlockList.isBlocked(this, entry.sender)) {
                hidden++;
            } else {
                entries.add(entry);
            }
        }
        StringBuilder status = new StringBuilder();
        if (!AppSwitches.smsReadingOn(this)) {
            status.append(getString(R.string.inbox_sms_off));
        }
        if (entries.isEmpty()) {
            if (status.length() > 0) {
                status.append("\n");
            }
            status.append(getString(R.string.inbox_empty));
        } else {
            if (status.length() > 0) {
                status.append("\n");
            }
            status.append(getString(R.string.inbox_count, entries.size()));
            if (hidden > 0) {
                status.append(" · ").append(getString(R.string.inbox_blocked_hidden, hidden));
            }
        }
        statusView.setText(status.toString());
        for (final SeenSms.Entry entry : entries) {
            listView.addView(buildRow(entry));
        }
    }

    private View buildRow(final SeenSms.Entry entry) {
        WalletSmsParser.Result parsed = WalletSmsParser.parse(entry.sender, entry.body);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 16, 0, 16);

        TextView head = Ui.text(this,
                getString(R.string.inbox_row_head, entry.sender, when(entry.at)),
                14f, Ui.TEXT, true);
        row.addView(head, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView walletLine = new TextView(this);
        String walletName = WalletCatalog.walletFor(entry.sender, entry.body);
        walletLine.setText(getString(R.string.inbox_wallet,
                walletName == null ? getString(R.string.receipt_wallet_unknown) : walletName));
        walletLine.setTextSize(12f);
        row.addView(walletLine);

        TextView verdict = new TextView(this);
        verdict.setText(parsed.understood
                ? getString(R.string.inbox_understood)
                : getString(R.string.inbox_not_understood));
        verdict.setTextSize(12f);
        verdict.setTextColor(parsed.understood
                ? getColorCompat(R.color.colorPrimary) : getColorCompat(R.color.colorDanger));
        row.addView(verdict);

        TextView body = Ui.text(this, entry.body, 13f, Ui.TEXT, false);
        body.setTextIsSelectable(true);
        body.setMaxLines(2);
        body.setEllipsize(android.text.TextUtils.TruncateAt.END);
        body.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 2));
        row.addView(body, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        String amount = TextUtils.isEmpty(parsed.amount) ? getString(R.string.inbox_none) : parsed.amount;
        String senderNumber = TextUtils.isEmpty(parsed.senderNumber)
                ? getString(R.string.inbox_none) : parsed.senderNumber;
        String reference = TextUtils.isEmpty(parsed.reference)
                ? getString(R.string.inbox_none) : parsed.reference;
        row.addView(labelledRow(getString(R.string.card_amount), amount));
        row.addView(labelledRow(getString(R.string.card_reference), reference));
        row.addView(labelledRow(getString(R.string.card_sender), senderNumber));

        if (!parsed.understood && !TextUtils.isEmpty(parsed.reason)) {
            TextView reason = new TextView(this);
            reason.setText(parsed.reason);
            reason.setTextSize(12f);
            row.addView(reason);
        }

        TextView copy = Ui.text(this, getString(R.string.inbox_copy), 14f, Ui.TEXT_MUTED, true);
        copy.setGravity(android.view.Gravity.CENTER);
        copy.setBackground(Ui.rounded(Ui.CARD, 12, this));
        copy.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        copy.setOnClickListener(v -> copyToClipboard(entry.body, R.string.inbox_copied));
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        copyParams.topMargin = Ui.dp(this, 6);
        row.addView(copy, copyParams);

        TextView masked = Ui.text(this, getString(R.string.inbox_copy_masked), 14f,
                0xFF12121A, true);
        masked.setGravity(android.view.Gravity.CENTER);
        masked.setBackground(Ui.rounded(Ui.VIOLET, 12, this));
        masked.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        masked.setOnClickListener(v -> {
            android.content.Intent preview =
                    new android.content.Intent(this, MaskPreviewActivity.class);
            preview.putExtra(MaskPreviewActivity.EXTRA_SENDER, entry.sender);
            preview.putExtra(MaskPreviewActivity.EXTRA_BODY, entry.body);
            startActivity(preview);
        });
        LinearLayout.LayoutParams maskedParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        maskedParams.topMargin = Ui.dp(this, 10);
        row.addView(masked, maskedParams);

        TextView maskedNote = Ui.text(this, getString(R.string.inbox_masked_note), 11f,
                Ui.TEXT_FAINT, false);
        maskedNote.setPadding(0, Ui.dp(this, 8), 0, 0);
        row.addView(maskedNote, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.rounded(Ui.CARD, 16, this));
        card.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 18));
        card.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = Ui.dp(this, 12);
        card.setLayoutParams(cardParams);

        return card;
    }

    private View labelledRow(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));
        TextView labelView = Ui.text(this, label, 12f, Ui.TEXT_MUTED, false);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        labelView.setGravity(android.view.Gravity.RIGHT);
        row.addView(labelView, labelParams);
        TextView valueView = Ui.text(this, value, 13f, Ui.TEXT, false);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        valueView.setGravity(android.view.Gravity.LEFT);
        row.addView(valueView, valueParams);
        return row;
    }

    private void copyToClipboard(String text, int toastRes) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("sms", text));
            Toast.makeText(this, toastRes, Toast.LENGTH_SHORT).show();
        }
    }

    private int getColorCompat(int id) {
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            return getResources().getColor(id, getTheme());
        }
        return getResources().getColor(id);
    }

    private String when(long at) {
        if (at <= 0L) {
            return "";
        }
        return new SimpleDateFormat("d MMM h:mm a", new Locale("ar")).format(new Date(at));
    }
}
