package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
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
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Receipts waiting for a decision, read live from Firestore.
 *
 * Nothing is confirmed by a single tap: a long press opens the question and only
 * the button inside it writes.
 *
 * The writes follow the deployed Firestore rules (proven 2026-12-14 against the
 * live project), not the old panel code:
 *   tx        add    {uid, amount, kind: 'deposit_credit', ref, note, at}
 *   deposits  update {reviewState, reviewedAt, reviewedBy, creditId}
 *   users     update {balance: increment(amount), balanceAt, updatedAt}
 * Reject writes reviewState/reviewedAt/reviewedBy/rejectReason and never touches a
 * balance. The rules do not allow clearing `pending`, so reviewState decides
 * whether a deposit is still waiting.
 */
public class ReceiptsActivity extends AppCompatActivity {

    private static final String TAG = "ReceiptsActivity";

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private ListenerRegistration depositsRegistration;

    private TextView statusView;
    private LinearLayout listView;

    private final List<Item> waiting = new ArrayList<>();

    private static class Item {
        String id;
        String uid;
        String by;
        String note;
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

        statusView = findViewById(R.id.receipts_status);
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

        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            statusView.setText(R.string.receipts_need_login);
            listView.removeAllViews();
            return;
        }
        statusView.setText(R.string.receipts_loading);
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
                if (item != null) {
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

    private void render() {
        listView.removeAllViews();
        if (waiting.isEmpty()) {
            statusView.setText(R.string.receipts_empty);
            return;
        }
        statusView.setText(getString(R.string.receipts_pending_count, waiting.size()));
        for (final Item item : waiting) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, 18, 0, 18);
            row.setBackgroundResource(android.R.drawable.list_selector_background);
            row.setClickable(true);

            TextView amount = new TextView(this);
            amount.setText(getString(R.string.receipt_amount, formatAmount(item.amount)));
            amount.setTextSize(18f);
            amount.setTypeface(Typeface.DEFAULT_BOLD);
            amount.setTextColor(getColorCompat(R.color.colorPrimary));
            row.addView(amount);

            TextView who = new TextView(this);
            String byText = TextUtils.isEmpty(item.by)
                    ? getString(R.string.receipt_unknown_customer) : item.by;
            who.setText(getString(R.string.receipt_who, byText, when(item.at)));
            who.setTextSize(13f);
            row.addView(who);

            if (!TextUtils.isEmpty(item.note)) {
                TextView note = new TextView(this);
                note.setText(item.note);
                note.setTextSize(12f);
                row.addView(note);
            }

            TextView hint = new TextView(this);
            hint.setText(R.string.receipts_long_hint);
            hint.setTextSize(11f);
            row.addView(hint);

            row.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    ask(item);
                    return true;
                }
            });
            listView.addView(row);
        }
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
        final FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            toast(getString(R.string.receipts_need_login));
            return;
        }
        final String iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                .format(new Date());
        Map<String, Object> tx = new HashMap<>();
        tx.put("uid", item.uid);
        tx.put("amount", item.amount);
        tx.put("kind", "deposit_credit");
        tx.put("ref", item.id);
        tx.put("note", getString(R.string.receipt_tx_note)
                + (TextUtils.isEmpty(item.by) ? "" : " - " + item.by));
        tx.put("at", iso);
        db.collection("tx").add(tx).addOnCompleteListener(task -> {
            if (!task.isSuccessful() || task.getResult() == null) {
                fail(task.getException());
                return;
            }
            String creditId = task.getResult().getId();
            Map<String, Object> update = new HashMap<>();
            update.put("reviewState", "approved");
            update.put("reviewedAt", iso);
            update.put("reviewedBy", user.getUid());
            update.put("creditId", creditId);
            db.collection("deposits").document(item.id).update(update)
                    .addOnCompleteListener(task2 -> {
                        if (!task2.isSuccessful()) {
                            fail(task2.getException());
                            return;
                        }
                        Map<String, Object> balance = new HashMap<>();
                        balance.put("balance", FieldValue.increment(item.amount));
                        balance.put("balanceAt", iso);
                        balance.put("updatedAt", iso);
                        db.collection("users").document(item.uid).update(balance)
                                .addOnCompleteListener(task3 -> {
                                    if (!task3.isSuccessful()) {
                                        fail(task3.getException());
                                        return;
                                    }
                                    toast(getString(R.string.receipt_confirmed));
                                });
                    });
        });
    }

    private void reject(final Item item) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            toast(getString(R.string.receipts_need_login));
            return;
        }
        String iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                .format(new Date());
        Map<String, Object> update = new HashMap<>();
        update.put("reviewState", "rejected");
        update.put("reviewedAt", iso);
        update.put("reviewedBy", user.getUid());
        update.put("rejectReason", getString(R.string.receipt_reject_reason));
        db.collection("deposits").document(item.id).update(update)
                .addOnCompleteListener(task -> {
                    if (!task.isSuccessful()) {
                        fail(task.getException());
                        return;
                    }
                    toast(getString(R.string.receipt_rejected));
                });
    }

    private void fail(Exception error) {
        String detail = error == null ? "" : String.valueOf(error.getMessage());
        Log.e(TAG, "write failed: " + detail);
        toast(getString(R.string.receipt_failed, detail));
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        if (depositsRegistration != null) {
            depositsRegistration.remove();
            depositsRegistration = null;
        }
        super.onDestroy();
    }
}
