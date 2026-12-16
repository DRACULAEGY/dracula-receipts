package tech.bogomolov.incomingsmsgateway;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.drawerlayout.widget.DrawerLayout;

import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The home screen: the messages themselves, newest first, one card each, in the
 * shape of the reference app — top bar, one summary row, then the cards.
 *
 * Everything else (settings, blocked numbers, the masked preview, the cloud
 * receipts, the forwarding rules) sits in the drawer, behind the cards.
 *
 * Tapping a card opens the reference dialog: «إلغاء» and «مكتملة». A long press
 * opens the cancel question for a card whose receipt is still open. Both hand
 * actions go through the one atomic transaction in {@link DepositConfirmer}; a card
 * that is not tied to a cloud receipt yet says so instead of pretending.
 */
public class HomeActivity extends AppCompatActivity implements MessageCard.Actions {

    private DrawerLayout drawer;
    private LinearLayout cardList;
    private TextView balanceView;
    private TextView pendingView;
    private EditText searchInput;

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private ListenerRegistration depositsRegistration;
    private ListenerRegistration userRegistration;

    private final List<MessageItem> items = new ArrayList<>();
    private String search = "";
    private double balance = 0d;
    private boolean balanceKnown = false;

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(ArabicLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        AppLock.applyTo(this);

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

        setContentView(buildRoot());
        loadMessages();
        watchCloud();
    }

    // ---------- the shell ----------

    private View buildRoot() {
        drawer = new DrawerLayout(this);
        drawer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        drawer.setBackgroundColor(Ui.SCREEN);

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setBackgroundColor(Ui.SCREEN);
        main.addView(buildTopBar());

        FrameLayout summary = new FrameLayout(this);
        summary.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        summary.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));

        balanceView = Ui.text(this, getString(R.string.home_balance, "-"), 15f, Ui.TEXT, false);
        pendingView = Ui.text(this, getString(R.string.home_pending, 0), 15f, Ui.TEXT, false);
        FrameLayout.LayoutParams pendingParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        pendingParams.gravity = Gravity.LEFT | Gravity.CENTER_VERTICAL;
        summary.addView(pendingView, pendingParams);
        FrameLayout.LayoutParams balanceParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        balanceParams.gravity = Gravity.RIGHT | Gravity.CENTER_VERTICAL;
        summary.addView(balanceView, balanceParams);
        main.addView(summary);

        searchInput = new EditText(this);
        searchInput.setHint(R.string.receipts_search_hint);
        searchInput.setTextSize(14f);
        searchInput.setTextColor(Ui.TEXT);
        searchInput.setHintTextColor(Ui.TEXT_MUTED);
        searchInput.setBackground(Ui.rounded(Ui.CARD, 12, this));
        searchInput.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        searchParams.setMargins(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8));
        searchInput.setLayoutParams(searchParams);
        searchInput.setVisibility(View.GONE);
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
        main.addView(searchInput);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        cardList = new LinearLayout(this);
        cardList.setOrientation(LinearLayout.VERTICAL);
        cardList.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(cardList);
        main.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        drawer.addView(main, new DrawerLayout.LayoutParams(
                DrawerLayout.LayoutParams.MATCH_PARENT, DrawerLayout.LayoutParams.MATCH_PARENT));
        drawer.addView(buildDrawer(), new DrawerLayout.LayoutParams(
                Ui.dp(this, 300), DrawerLayout.LayoutParams.MATCH_PARENT, Gravity.START));
        return drawer;
    }

    private View buildTopBar() {
        FrameLayout bar = new FrameLayout(this);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 4));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title = Ui.text(this, getString(R.string.app_name), 21f, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        TextView subtitle = Ui.text(this, getString(R.string.home_all), 14f, Ui.TEXT_MUTED, false);
        subtitle.setGravity(Gravity.CENTER);
        titles.addView(title);
        titles.addView(subtitle);
        FrameLayout.LayoutParams titlesParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        titlesParams.gravity = Gravity.CENTER_HORIZONTAL;
        bar.addView(titles, titlesParams);

        android.widget.ImageView menu = Ui.icon(this, R.drawable.ic_menu,
                () -> drawer.openDrawer(Gravity.START));
        FrameLayout.LayoutParams menuParams = new FrameLayout.LayoutParams(
                Ui.dp(this, 24), Ui.dp(this, 24));
        menuParams.gravity = Gravity.START | Gravity.TOP;
        menuParams.topMargin = Ui.dp(this, 10);
        menuParams.leftMargin = Ui.dp(this, 6);
        bar.addView(menu, menuParams);

        android.widget.ImageView searchButton = Ui.icon(this, R.drawable.ic_search, () -> {
            searchInput.setVisibility(searchInput.getVisibility() == View.VISIBLE
                    ? View.GONE : View.VISIBLE);
            if (searchInput.getVisibility() == View.VISIBLE) {
                searchInput.requestFocus();
            }
        });
        FrameLayout.LayoutParams searchParams = new FrameLayout.LayoutParams(
                Ui.dp(this, 24), Ui.dp(this, 24));
        searchParams.gravity = Gravity.END | Gravity.TOP;
        searchParams.topMargin = Ui.dp(this, 10);
        searchParams.rightMargin = Ui.dp(this, 6);
        bar.addView(searchButton, searchParams);
        return bar;
    }

    private View buildDrawer() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        panel.setBackgroundColor(Ui.CARD);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 16), Ui.dp(this, 22), Ui.dp(this, 16), Ui.dp(this, 22));

        TextView avatar = Ui.text(this, "ل", 22f, 0xFFFFFFFF, true);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(Ui.rounded(0xFF4CAF50, 12, this));
        header.addView(avatar, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));

        LinearLayout who = new LinearLayout(this);
        who.setOrientation(LinearLayout.VERTICAL);
        who.setPadding(Ui.dp(this, 12), 0, 0, 0);
        who.addView(Ui.text(this, getString(R.string.app_name), 16f, Ui.TEXT, true));
        who.addView(Ui.text(this, getString(R.string.home_balance, "-"), 13f, Ui.TEXT_MUTED, false));
        header.addView(who);
        panel.addView(header);
        panel.addView(Ui.hairline(this));

        panel.addView(drawerRow(R.string.menu_cloud_receipts, R.drawable.ic_receipts, () -> {
            drawer.closeDrawers();
            startActivity(new Intent(this, ReceiptsActivity.class));
        }));
        panel.addView(drawerRow(R.string.menu_preview_hint, R.drawable.ic_preview, () -> {
            drawer.closeDrawers();
            startActivity(new Intent(this, SmsInboxActivity.class));
        }));
        panel.addView(drawerRow(R.string.label_blocked_section, R.drawable.ic_block, () -> {
            drawer.closeDrawers();
            startActivity(new Intent(this, SettingsActivity.class));
        }));
        panel.addView(Ui.hairline(this));
        panel.addView(drawerRow(R.string.menu_settings, R.drawable.ic_settings, () -> {
            drawer.closeDrawers();
            startActivity(new Intent(this, SettingsActivity.class));
        }));
        panel.addView(drawerRow(R.string.menu_rules, R.drawable.ic_rules, () -> {
            drawer.closeDrawers();
            startActivity(new Intent(this, MainActivity.class));
        }));
        return panel;
    }

    private View drawerRow(int titleRes, int iconRes, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));
        TextView label = Ui.text(this, getString(titleRes), 15f, Ui.TEXT, false);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        label.setGravity(Gravity.RIGHT);
        row.addView(label, labelParams);
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(iconRes);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        row.setOnClickListener(v -> action.run());
        return row;
    }

    // ---------- data ----------

    private void loadMessages() {
        items.clear();
        for (SeenSms.Entry entry : SeenSms.readAll(this)) {
            if (BlockList.isBlocked(this, entry.sender)) {
                continue;
            }
            items.add(new MessageItem(entry.sender, entry.body, entry.at, entry.state));
        }
    }

    private void watchCloud() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            render();
            return;
        }
        userRegistration = db.collection("users").document(user.getUid())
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
            if (snapshot == null) {
                return;
            }
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                String reference = doc.getString("ref");
                String id = doc.getId();
                for (MessageItem item : items) {
                    boolean match = (reference != null && !reference.isEmpty()
                            && reference.equals(item.parsed.reference))
                            || id.equals(item.parsed.reference);
                    if (match) {
                        item.depositId = id;
                        item.reviewState = doc.getString("reviewState");
                        item.reviewedBy = doc.getString("reviewedBy");
                        item.reviewedAt = doc.getString("reviewedAt");
                    }
                }
            }
            render();
        });
    }

    private List<MessageItem> filtered() {
        if (search.isEmpty()) {
            return items;
        }
        List<MessageItem> matches = new ArrayList<>();
        for (MessageItem item : items) {
            String haystack = (item.body + " " + item.sender + " " + item.walletLabel(this))
                    .toLowerCase(new Locale("ar"));
            if (haystack.contains(search)) {
                matches.add(item);
            }
        }
        return matches;
    }

    private int pendingCount() {
        int pending = 0;
        for (MessageItem item : items) {
            if (!"approved".equals(item.reviewState) && !"cancelled".equals(item.reviewState)) {
                pending++;
            }
        }
        return pending;
    }

    private void render() {
        if (balanceView == null) {
            return;
        }
        String balanceText = balanceKnown
                ? getString(R.string.home_balance, String.valueOf((long) balance))
                : getString(R.string.home_balance_unknown);
        balanceView.setText(balanceText);
        pendingView.setText(getString(R.string.home_pending, pendingCount()));

        cardList.removeAllViews();
        List<MessageItem> shown = filtered();
        if (shown.isEmpty()) {
            TextView empty = Ui.text(this, getString(R.string.home_empty), 14f, Ui.TEXT_MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 40), 0, 0);
            cardList.addView(empty);
            return;
        }
        for (MessageItem item : shown) {
            cardList.addView(MessageCard.build(this, item, this));
        }
    }

    // ---------- actions ----------

    @Override
    public void onOpen(final MessageItem item) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 8));

        TextView title = Ui.text(this, getString(R.string.app_name), 18f, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        body.addView(title);

        TextView question = Ui.text(this, getString(R.string.dialog_what), 15f, Ui.TEXT_MUTED, false);
        question.setGravity(Gravity.CENTER);
        question.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        body.addView(question);

        if (!item.hasReceipt()) {
            TextView note = Ui.text(this, getString(R.string.dialog_no_receipt), 12f,
                    Ui.TEXT_MUTED, false);
            note.setGravity(Gravity.CENTER);
            body.addView(note);
        }

        new AlertDialog.Builder(this, R.style.AppTheme_Dialog)
                .setView(body)
                .setNegativeButton(R.string.dialog_dismiss, null)
                .setPositiveButton(R.string.receipt_status_done,
                        (d, w) -> complete(item))
                .show();
    }

    private void complete(MessageItem item) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            toast(getString(R.string.receipts_need_login));
            return;
        }
        if (!item.hasReceipt()) {
            toast(getString(R.string.dialog_no_receipt));
            return;
        }
        String note = getString(R.string.receipt_tx_note);
        DepositConfirmer.confirm(db, user.getUid(), item.depositId, note, (outcome, error) -> {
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
                default:
                    toast(getString(R.string.receipt_failed, String.valueOf(outcome)));
                    break;
            }
            watchCloud();
        });
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadMessages();
        render();
    }

    @Override
    protected void onDestroy() {
        if (depositsRegistration != null) {
            depositsRegistration.remove();
            depositsRegistration = null;
        }
        if (userRegistration != null) {
            userRegistration.remove();
            userRegistration = null;
        }
        super.onDestroy();
    }
}
