package tech.bogomolov.incomingsmsgateway;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Build;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The home screen: every transaction as a card, the balance and the waiting count
 * above them, search and «تحديث المعلقة» in a single compact row so they never push
 * the cards down.
 *
 * Both actions on a card go through the one atomic transaction in
 * {@link DepositConfirmer}: اكتمال credits exactly once and answers already-done on
 * a second press, إلغاء writes the cancelled state and moves no money. A cancelled
 * card stays in the list with its state.
 */
public class ReceiptsActivity extends AppCompatActivity implements ReceiptCard.Actions {

    private static final String TAG = "ReceiptsActivity";
    private static final int PERMISSION_CODE = 4401;

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private ListenerRegistration depositsRegistration;
    private ListenerRegistration balanceRegistration;

    private TextView headerView;
    private EditText searchInput;
    private LinearLayout listView;

    private String search = "";
    private double balance = 0d;
    private boolean balanceKnown = false;

    private final List<ReceiptRow> rows = new ArrayList<>();

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ArabicLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_receipts);
        AppLock.applyTo(this);

        headerView = findViewById(R.id.receipts_header);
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
            Toast.makeText(this, R.string.receipts_refreshed, Toast.LENGTH_SHORT).show();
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

        requestPermissionsIfNeeded();
        attach();
    }

    private void requestPermissionsIfNeeded() {
        List<String> needed = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECEIVE_SMS);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), PERMISSION_CODE);
        }
    }

    private void attach() {
        detach();
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            headerView.setText(R.string.receipts_need_login);
            listView.removeAllViews();
            return;
        }
        headerView.setText(R.string.receipts_loading);

        balanceRegistration = db.collection("users").document(user.getUid())
                .addSnapshotListener((snapshot, error) -> {
                    if (snapshot != null && snapshot.exists()) {
                        Object value = snapshot.get("balance");
                        if (value instanceof Number) {
                            balance = ((Number) value).doubleValue();
                            balanceKnown = true;
                        }
                    }
                    render();
                });

        depositsRegistration = db.collection("deposits").addSnapshotListener((snapshot, error) -> {
            if (error != null) {
                Log.e(TAG, "deposits listener: " + error.getMessage());
                headerView.setText(getString(R.string.receipt_failed,
                        error.getMessage() == null ? "" : error.getMessage()));
                return;
            }
            if (snapshot == null) {
                return;
            }
            rows.clear();
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                ReceiptRow row = toRow(doc);
                if (row != null && !BlockList.isBlocked(this, row.senderNumber)) {
                    rows.add(row);
                }
            }
            Collections.sort(rows, new Comparator<ReceiptRow>() {
                @Override
                public int compare(ReceiptRow a, ReceiptRow b) {
                    return Long.compare(b.at, a.at);
                }
            });
            render();
        });
    }

    private ReceiptRow toRow(DocumentSnapshot doc) {
        ReceiptRow row = new ReceiptRow();
        row.id = doc.getId();
        row.uid = doc.getString("uid");
        String by = doc.getString("by");
        if (by == null || by.isEmpty()) {
            by = doc.getString("name");
        }
        row.by = by == null ? "" : by;
        row.note = doc.getString("note");
        String reference = doc.getString("ref");
        row.reference = TextUtils.isEmpty(reference) ? doc.getId() : reference;
        String sender = doc.getString("phone");
        if (TextUtils.isEmpty(sender)) {
            sender = doc.getString("from");
        }
        if (TextUtils.isEmpty(sender)) {
            sender = doc.getString("sender");
        }
        row.senderNumber = sender == null ? "" : sender;
        row.reviewState = doc.getString("reviewState");
        row.reviewedBy = doc.getString("reviewedBy");
        row.reviewedAt = doc.getString("reviewedAt");
        row.walletName = WalletCatalog.walletFor(row.senderNumber, row.note);
        Object amount = doc.get("amount");
        row.amount = amount instanceof Number ? ((Number) amount).doubleValue() : 0d;
        row.at = parseTime(doc.get("at"));
        return row;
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

    private int waitingCount() {
        int waiting = 0;
        for (ReceiptRow row : rows) {
            if (row.canAct()) {
                waiting++;
            }
        }
        return waiting;
    }

    private List<ReceiptRow> filtered() {
        if (search.isEmpty()) {
            return rows;
        }
        List<ReceiptRow> matches = new ArrayList<>();
        for (ReceiptRow row : rows) {
            String haystack = (row.by + " " + row.reference + " " + row.senderNumber + " "
                    + row.amountLabel() + " " + (row.note == null ? "" : row.note))
                    .toLowerCase(new Locale("ar"));
            if (haystack.contains(search)) {
                matches.add(row);
            }
        }
        return matches;
    }

    private void render() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            headerView.setText(R.string.receipts_need_login);
            listView.removeAllViews();
            return;
        }
        String balanceText = balanceKnown
                ? getString(R.string.receipt_balance, String.valueOf((long) balance))
                : getString(R.string.receipt_balance_unknown);
        headerView.setText(getString(R.string.receipts_header, balanceText, waitingCount()));

        listView.removeAllViews();
        if (!AppSwitches.smsReadingOn(this)) {
            TextView off = new TextView(this);
            off.setText(R.string.receipts_sms_off);
            off.setTextSize(13f);
            listView.addView(off);
        }
        List<ReceiptRow> shown = filtered();
        if (shown.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(rows.isEmpty() ? R.string.receipts_empty : R.string.receipts_no_match);
            empty.setTextSize(13f);
            listView.addView(empty);
            return;
        }
        for (ReceiptRow row : shown) {
            listView.addView(ReceiptCard.build(this, row, user.getUid(), this));
        }
    }

    @Override
    public void onComplete(ReceiptRow row) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            toast(getString(R.string.receipts_need_login));
            return;
        }
        String note = getString(R.string.receipt_tx_note)
                + (TextUtils.isEmpty(row.by) ? "" : " - " + row.by);
        DepositConfirmer.confirm(db, user.getUid(), row.id, note, (outcome, error) -> {
            if (outcome == null) {
                toast(getString(R.string.receipt_failed, error == null ? "" : error));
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

    @Override
    public void onCancel(ReceiptRow row) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            toast(getString(R.string.receipts_need_login));
            return;
        }
        DepositConfirmer.cancel(db, user.getUid(), row.id,
                getString(R.string.receipt_cancel_reason), (outcome, error) -> {
                    if (outcome == null) {
                        toast(getString(R.string.receipt_failed, error == null ? "" : error));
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
                    toast(getString(R.string.receipt_cancelled));
                });
    }

    @Override
    public void onBlock(ReceiptRow row) {
        BlockList.block(this, row.senderNumber);
        toast(getString(R.string.receipt_blocked, row.senderNumber));
        render();
    }

    @Override
    public void onCopy(String label, String value) {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
            toast(getString(R.string.inbox_copied));
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.receipts_menu, menu);
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_receipts_rules) {
            startActivity(new Intent(this, MainActivity.class));
            return true;
        }
        if (id == R.id.action_receipts_inbox) {
            startActivity(new Intent(this, SmsInboxActivity.class));
            return true;
        }
        if (id == R.id.action_receipts_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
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
