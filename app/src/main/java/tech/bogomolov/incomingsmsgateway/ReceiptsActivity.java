package tech.bogomolov.incomingsmsgateway;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Receipts waiting for a decision, read live from Firestore.
 *
 * Every row shows the wallet (named only when the message or sender names it,
 * otherwise «غير معروف»), the status taken from reviewState alone, the transfer
 * reference and the sender number with a copy button, and the waiting count beside
 * the balance in the header.
 *
 * Nothing is confirmed by a single tap: a long press opens the question and only
 * the button inside it writes, through the one atomic transaction in
 * {@link DepositConfirmer}.
 */
public class ReceiptsActivity extends AppCompatActivity {

    private static final String TAG = "ReceiptsActivity";

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private ListenerRegistration depositsRegistration;
    private ListenerRegistration balanceRegistration;

    private TextView statusView;
    private TextView balanceView;
    private EditText searchInput;
    private LinearLayout listView;

    private String search = "";
    private double balance = 0d;
    private boolean balanceKnown = false;

    private final List<Item> waiting = new ArrayList<>();

    private static class Item {
        String id;
        String uid;
        String by;
        String note;
        String reference;
        String senderNumber;
        String reviewState;
        double amount;
        long at;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ArabicLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_receipts);
        AppLock.applyTo(this);

        statusView = findViewById(R.id.receipts_status);
        balanceView = findViewById(R.id.receipts_balance);
        searchInput = findViewById(R.id.receipts_search);
        listView = findViewById(R.id.receipts_list);

        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseOptions options = new FirebaseOptions.Builder()
                    .setApplicationId(getString(R.string.firebase_app_id))
                    .setApiKey(getString(R.string.firebase_api_key))
                    .setProjectId(getString(R.string.firebase_project_id))
                    .setStorageBucket(getString(R.string.firebase_storage_bucket))
                    .build();
            FirebaseApp.initializeApp(this, options);
        }
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        Button refresh = findViewById(R.id.receipts_refresh);
        refresh.setOnClickListener(v -> {
            attach();
            toast(getString(R.string.receipts_refreshed));
        });

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                search = s == null ? "" : s.toString().trim().toLowerCase(new Locale("ar"));
                render();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            statusView.setText(R.string.receipts_need_login);
            return;
        }
        attach();
    }

    private void attach() {
        detach();
        final FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            statusView.setText(R.string.receipts_need_login);
            return;
        }
        statusView.setText(R.string.receipts_loading);

        balanceRegistration = db.collection("users").document(user.getUid())
                .addSnapshotListener((snapshot, error) -> {
                    if (snapshot != null && snapshot.exists()) {
                        Object value = snapshot.get("balance");
                        if (value instanceof Number) {
                            balance = ((Number) value).doubleValue();
                            balanceKnown = true;
                        }
                    }
                    renderHeader();
                });

        depositsRegistration = db.collection("deposits").addSnapshotListener((snapshot, error) -> {
            if (error != null) {
                Log.e(TAG, "deposits listener: " + error.getMessage());
                statusView.setText(getString(R.string.receipt_failed,
                        error.getMessage() == null ? "" : error.getMessage()));
                return;
            }
            if (snapshot == null) {
                return;
            }
            waiting.clear();
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                Item item = toItem(doc);
                if (item != null && !BlockList.isBlocked(ReceiptsActivity.this, item.senderNumber)) {
                    waiting.add(item);
                }
            }
            Collections.sort(waiting, new Comparator<Item>() {
                @Override
                public int compare(Item a, Item b) {
                    return Long.compare(b.at, a.at);
                }
            });
            render();
        });
    }

    private Item toItem(DocumentSnapshot doc) {
        String state = doc.getString("reviewState");
        Boolean pendingFlag = doc.getBoolean("pending");
        Boolean rejectedFlag = doc.getBoolean("rejected");
        boolean done = doc.get("doneAt") != null;
        boolean waitingNow = !done
                && !Boolean.TRUE.equals(rejectedFlag)
                && (state == null ? Boolean.TRUE.equals(pendingFlag) : "pending".equals(state));
        if (!waitingNow) {
            return null;
        }
        Item item = new Item();
        item.id = doc.getId();
        item.uid = doc.getString("uid");
        String by = doc.getString("by");
        if (by == null || by.isEmpty()) {
            by = doc.getString("name");
        }
        item.by = by == null ? "" : by;
        item.note = doc.getString("note");
        String reference = doc.getString("ref");
        item.reference = TextUtils.isEmpty(reference) ? doc.getId() : reference;
        String sender = doc.getString("phone");
        if (TextUtils.isEmpty(sender)) {
            sender = doc.getString("from");
        }
        if (TextUtils.isEmpty(sender)) {
            sender = doc.getString("sender");
        }
        item.senderNumber = sender == null ? "" : sender;
        item.reviewState = state;
        Object amount = doc.get("amount");
        item.amount = amount instanceof Number ? ((Number) amount).doubleValue() : 0d;
        item.at = parseTime(doc.get("at"));
        return item;
    }

    private long parseTime(Object raw) {
        if (raw == null) {
            return 0L;
        }
        if (raw instanceof com.google.firebase.Timestamp) {
            return ((com.google.firebase.Timestamp) raw).toDate().getTime();
        }
        if (raw instanceof Number) {
            return ((Number) raw).longValue();
        }
        String text = String.valueOf(raw);
        try {
            String head = text.length() > 19 ? text.substring(0, 19) : text;
            java.text.SimpleDateFormat parser =
                    new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            parser.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return parser.parse(head).getTime();
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private String when(long at) {
        if (at <= 0L) {
            return "";
        }
        return new SimpleDateFormat("d MMM h:mm a", new Locale("ar")).format(new Date(at));
    }

    private List<Item> filtered() {
        if (search.isEmpty()) {
            return waiting;
        }
        List<Item> matches = new ArrayList<>();
        for (Item item : waiting) {
            String haystack = (item.by + " " + item.reference + " " + item.senderNumber + " "
                    + formatAmount(item.amount) + " " + (item.note == null ? "" : item.note))
                    .toLowerCase(new Locale("ar"));
            if (haystack.contains(search)) {
                matches.add(item);
            }
        }
        return matches;
    }

    private void renderHeader() {
        String balanceText = balanceKnown ? getString(R.string.receipt_balance, formatAmount(balance))
                : getString(R.string.receipt_balance_unknown);
        balanceView.setText(getString(R.string.receipts_header, balanceText, waiting.size()));
    }

    private void render() {
        renderHeader();
        listView.removeAllViews();
        if (!AppSwitches.smsReadingOn(this)) {
            statusView.setText(R.string.receipts_sms_off);
            return;
        }
        List<Item> items = filtered();
        if (waiting.isEmpty()) {
            statusView.setText(R.string.receipts_empty);
            return;
        }
        if (items.isEmpty()) {
            statusView.setText(R.string.receipts_no_match);
            return;
        }
        statusView.setText(getString(R.string.receipts_pending_count, items.size()));
        for (final Item item : items) {
            listView.addView(buildRow(item));
        }
    }

    private View buildRow(final Item item) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 18, 0, 18);
        row.setBackgroundResource(android.R.drawable.list_selector_background);
        row.setClickable(true);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);

        TextView amount = new TextView(this);
        amount.setText(getString(R.string.receipt_amount, formatAmount(item.amount)));
        amount.setTextSize(18f);
        amount.setTypeface(Typeface.DEFAULT_BOLD);
        amount.setTextColor(getColorCompat(R.color.colorPrimary));
        top.addView(amount);

        TextView wallet = new TextView(this);
        String walletName = WalletCatalog.walletFor(item.senderNumber,
                (item.note == null ? "" : item.note) + " " + item.by);
        wallet.setText(walletName == null ? getString(R.string.receipt_wallet_unknown) : walletName);
        wallet.setTextSize(12f);
        wallet.setPadding(16, 4, 0, 0);
        top.addView(wallet);

        row.addView(top);

        TextView state = new TextView(this);
        boolean approved = "approved".equals(item.reviewState);
        state.setText(approved ? getString(R.string.receipt_status_done)
                : getString(R.string.receipt_status_not_done));
        state.setTextSize(12f);
        state.setTextColor(approved
                ? getColorCompat(R.color.colorPrimary) : getColorCompat(R.color.colorDanger));
        row.addView(state);

        TextView who = new TextView(this);
        String byText = TextUtils.isEmpty(item.by) ? getString(R.string.receipt_unknown_customer) : item.by;
        who.setText(getString(R.string.receipt_who, byText, when(item.at)));
        who.setTextSize(13f);
        row.addView(who);

        LinearLayout numbers = new LinearLayout(this);
        numbers.setOrientation(LinearLayout.VERTICAL);
        numbers.addView(numberRow(getString(R.string.receipt_ref_label), item.reference));
        numbers.addView(numberRow(getString(R.string.receipt_sender_label), item.senderNumber));
        row.addView(numbers);

        if (!TextUtils.isEmpty(item.note)) {
            TextView note = new TextView(this);
            note.setText(item.note);
            note.setTextSize(12f);
            row.addView(note);
        }

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        Button blockButton = new Button(this);
        blockButton.setText(R.string.receipt_block_sender);
        blockButton.setEnabled(!TextUtils.isEmpty(item.senderNumber));
        blockButton.setOnClickListener(v -> {
            BlockList.block(this, item.senderNumber);
            toast(getString(R.string.receipt_blocked, item.senderNumber));
            render();
        });
        actions.addView(blockButton);

        TextView hint = new TextView(this);
        hint.setText(R.string.receipts_long_hint);
        hint.setTextSize(11f);
        actions.addView(hint);

        row.addView(actions);

        row.setOnLongClickListener(v -> {
            ask(item);
            return true;
        });
        return row;
    }

    private View numberRow(final String label, final String value) {
        LinearLayout line = new LinearLayout(this);
        line.setOrientation(LinearLayout.HORIZONTAL);

        TextView text = new TextView(this);
        text.setText(getString(R.string.receipt_number_line, label,
                TextUtils.isEmpty(value) ? getString(R.string.inbox_none) : value));
        text.setTextSize(12f);
        line.addView(text);

        Button copy = new Button(this);
        copy.setText(R.string.receipt_copy);
        copy.setEnabled(!TextUtils.isEmpty(value));
        copy.setOnClickListener(v -> {
            ClipboardManager clipboard =
                    (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
                toast(getString(R.string.inbox_copied));
            }
        });
        line.addView(copy);
        return line;
    }

    private int getColorCompat(int id) {
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            return getResources().getColor(id, getTheme());
        }
        return getResources().getColor(id);
    }

    private String formatAmount(double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return String.format(Locale.US, "%.2f", value);
    }

    private void ask(final Item item) {
        if (auth.getCurrentUser() == null) {
            toast(getString(R.string.receipts_need_login));
            return;
        }
        if (TextUtils.isEmpty(item.uid)) {
            toast(getString(R.string.receipt_no_uid));
            return;
        }
        String byText = TextUtils.isEmpty(item.by)
                ? getString(R.string.receipt_unknown_customer) : item.by;
        new AlertDialog.Builder(this)
                .setTitle(R.string.receipt_confirm_title)
                .setMessage(getString(R.string.receipt_confirm_body, formatAmount(item.amount), byText))
                .setPositiveButton(R.string.receipt_btn_confirm, (d, w) -> confirm(item))
                .setNegativeButton(R.string.receipt_btn_reject, (d, w) -> reject(item))
                .setNeutralButton(R.string.receipt_btn_cancel, null)
                .show();
    }

    private void confirm(final Item item) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            toast(getString(R.string.receipts_need_login));
            return;
        }
        String note = getString(R.string.receipt_tx_note)
                + (TextUtils.isEmpty(item.by) ? "" : " - " + item.by);
        DepositConfirmer.confirm(db, user.getUid(), item.id, note, (outcome, error) -> {
            if (outcome == null) {
                fail(error);
                return;
            }
            switch (outcome) {
                case CREDITED:
                    toast(getString(R.string.receipt_confirmed));
                    break;
                case ALREADY_DONE:
                    toast(getString(R.string.receipt_already_done));
                    break;
                case MISSING:
                    toast(getString(R.string.receipt_missing));
                    break;
                case NO_CUSTOMER:
                    toast(getString(R.string.receipt_no_uid));
                    break;
                case BAD_AMOUNT:
                    toast(getString(R.string.receipt_bad_amount));
                    break;
                default:
                    toast(getString(R.string.receipt_failed, String.valueOf(outcome)));
                    break;
            }
        });
    }

    private void reject(final Item item) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            toast(getString(R.string.receipts_need_login));
            return;
        }
        DepositConfirmer.reject(db, user.getUid(), item.id,
                getString(R.string.receipt_reject_reason), (outcome, error) -> {
                    if (outcome == null) {
                        fail(error);
                        return;
                    }
                    if (outcome == DepositConfirmer.Outcome.ALREADY_DONE) {
                        toast(getString(R.string.receipt_already_done));
                        return;
                    }
                    if (outcome == DepositConfirmer.Outcome.MISSING) {
                        toast(getString(R.string.receipt_missing));
                        return;
                    }
                    toast(getString(R.string.receipt_rejected));
                });
    }

    private void fail(String error) {
        Log.e(TAG, "write failed: " + error);
        toast(getString(R.string.receipt_failed, error == null ? "" : error));
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    private void detach() {
        if (depositsRegistration != null) {
            depositsRegistration.remove();
            depositsRegistration = null;
        }
        if (balanceRegistration != null) {
            balanceRegistration.remove();
            balanceRegistration = null;
        }
    }

    @Override
    protected void onDestroy() {
        detach();
        super.onDestroy();
    }
}
