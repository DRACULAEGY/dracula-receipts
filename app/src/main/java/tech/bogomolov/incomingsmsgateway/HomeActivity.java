package tech.bogomolov.incomingsmsgateway;

import android.app.DatePickerDialog;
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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The home screen: today's numbers, then the messages themselves, newest first,
 * one card each, in the shape of the reference app.
 *
 * A tap opens the reference dialog: «إلغاء» and «مكتملة». A long press opens the
 * message in full with the note field and the «اتأكدت مع العميل» mark. Both hand
 * actions that touch money go through the one atomic transaction in
 * {@link DepositConfirmer}; a card that is not tied to a cloud receipt yet says so
 * instead of pretending.
 */
public class HomeActivity extends AppCompatActivity implements MessageCard.Actions {

    private DrawerLayout drawer;
    private LinearLayout cardList;
    private TextView balanceView;
    private TextView pendingView;
    private EditText searchInput;
    private LinearLayout filterBar;
    private LinearLayout chipsRow;
    private TextView periodButton;
    private TextView todayTotal;
    private TextView todayCount;
    private TextView todayPending;

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private ListenerRegistration depositsRegistration;
    private ListenerRegistration userRegistration;

    private final List<Ledger.Row> rows = new ArrayList<>();
    private final Map<String, String[]> cloud = new HashMap<>();
    private String search = "";
    private String statusFilter = Ledger.ALL;
    private long fromDay = 0L;
    private long toDay = 0L;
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
        View todayCard = buildTodayCard();
        if (CustomerMode.isOne(this)) {
            // One receipt only: the today card would put a total in front of a customer.
            todayCard.setVisibility(View.GONE);
        }
        main.addView(todayCard);
        View customerBar = buildCustomerBar();
        if (customerBar != null) {
            main.addView(customerBar);
        }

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
        if (CustomerMode.isOne(this)) {
            summary.setVisibility(View.GONE);
        }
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
        main.addView(buildFilterBar());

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
        titles.addView(title);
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
        // No menu while a customer holds the phone: everything behind it is a leak,
        // and a menu that opens to nothing reads as a broken app. The bar above the
        // list is the way out.
        if (!CustomerMode.isOn(this)) {
            bar.addView(menu, menuParams);
        }

        android.widget.ImageView searchButton = Ui.icon(this, R.drawable.ic_search, () -> {
            boolean showing = searchInput.getVisibility() != View.VISIBLE;
            searchInput.setVisibility(showing ? View.VISIBLE : View.GONE);
            filterBar.setVisibility(showing ? View.VISIBLE : View.GONE);
            if (showing) {
                searchInput.requestFocus();
            } else {
                search = "";
                searchInput.setText("");
                statusFilter = Ledger.ALL;
                fromDay = 0L;
                toDay = 0L;
                updatePeriodButton();
                rebuildChips();
                render();
            }
        });
        // In customer mode the list is not searchable: the phone is in someone else's
        // hands and a search box would pull up another customer's receipt.
        if (!CustomerMode.isOn(this)) {
            FrameLayout.LayoutParams searchParams = new FrameLayout.LayoutParams(
                    Ui.dp(this, 24), Ui.dp(this, 24));
            searchParams.gravity = Gravity.END | Gravity.TOP;
            searchParams.topMargin = Ui.dp(this, 10);
            searchParams.rightMargin = Ui.dp(this, 6);
            bar.addView(searchButton, searchParams);
        }
        return bar;
    }

    /** While the customer view is on, one tap here turns it off. */
    private View buildCustomerBar() {
        if (!CustomerMode.isOn(this)) {
            return null;
        }
        int label = CustomerMode.isOne(this) ? R.string.customer_bar_one : R.string.customer_bar;
        TextView bar = Ui.text(this, getString(label), 14f, Ui.VIOLET, true);
        bar.setGravity(Gravity.CENTER);
        bar.setBackground(Ui.rounded(Ui.CARD, Ui.RADIUS_PILL, this));
        bar.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), 0);
        bar.setLayoutParams(params);
        bar.setOnClickListener(v -> CustomerExit.ask(HomeActivity.this, () -> {
            CustomerMode.setOff(HomeActivity.this);
            ActivityLog.add(HomeActivity.this, getString(R.string.log_customer_off));
            recreate();
        }));
        return bar;
    }

    /** Today: the confirmed total, how many arrived, how many still open. */
    private View buildTodayCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(Ui.outlined(Ui.CARD, Ui.CARD_LINE, Ui.RADIUS_CARD, this));
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), 0);
        card.setLayoutParams(params);

        TextView title = Ui.text(this, getString(R.string.today_title), 13f, Ui.TEXT_MUTED, false);
        title.setGravity(Gravity.RIGHT);
        card.addView(title);

        todayTotal = Ui.text(this, getString(R.string.today_none), 24f, Ui.VIOLET, true);
        todayTotal.setGravity(Gravity.RIGHT);
        todayTotal.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 6));
        card.addView(todayTotal);

        LinearLayout counts = new LinearLayout(this);
        counts.setOrientation(LinearLayout.HORIZONTAL);
        counts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        counts.setGravity(Gravity.CENTER_VERTICAL);
        todayCount = Ui.text(this, "", 12f, Ui.TEXT_MUTED, false);
        todayCount.setGravity(Gravity.RIGHT);
        counts.addView(todayCount, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        todayPending = Ui.text(this, "", 12f, Ui.TEXT_MUTED, false);
        todayPending.setGravity(Gravity.LEFT);
        counts.addView(todayPending, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(counts);
        return card;
    }

    private View buildFilterBar() {
        filterBar = new LinearLayout(this);
        filterBar.setOrientation(LinearLayout.VERTICAL);
        filterBar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        filterBar.setVisibility(View.GONE);
        filterBar.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 8));

        chipsRow = new LinearLayout(this);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        chipsRow.setGravity(Gravity.CENTER_VERTICAL);
        filterBar.addView(chipsRow);

        periodButton = Ui.text(this, getString(R.string.period_all), 12f, Ui.TEXT_MUTED, false);
        periodButton.setBackground(Ui.outlined(Ui.CARD, Ui.CARD_LINE, Ui.RADIUS_PILL, this));
        periodButton.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        periodButton.setOnClickListener(v -> showPeriodDialog());
        LinearLayout.LayoutParams periodParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        periodParams.topMargin = Ui.dp(this, 8);
        filterBar.addView(periodButton, periodParams);
        return filterBar;
    }

    private void rebuildChips() {
        if (chipsRow == null) {
            return;
        }
        chipsRow.removeAllViews();
        chipsRow.addView(chip(R.string.filter_all, Ledger.ALL));
        chipsRow.addView(chip(R.string.filter_done, Ledger.DONE));
        chipsRow.addView(chip(R.string.filter_pending, Ledger.PENDING));
        chipsRow.addView(chip(R.string.filter_cancelled, Ledger.CANCELLED));
    }

    private View chip(int labelRes, final String value) {
        boolean selected = value.equals(statusFilter);
        TextView view = Ui.text(this, getString(labelRes), 12f,
                selected ? Ui.SCREEN : Ui.TEXT_MUTED, selected);
        view.setBackground(selected
                ? Ui.rounded(Ui.VIOLET, Ui.RADIUS_PILL, this)
                : Ui.outlined(Ui.CARD, Ui.CARD_LINE, Ui.RADIUS_PILL, this));
        view.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 6));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.leftMargin = Ui.dp(this, 6);
        view.setLayoutParams(params);
        view.setOnClickListener(v -> {
            statusFilter = value;
            rebuildChips();
            render();
        });
        return view;
    }

    private void showPeriodDialog() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(Ui.dp(this, 24), Ui.dp(this, 18), Ui.dp(this, 24), Ui.dp(this, 8));

        TextView title = Ui.text(this, getString(R.string.period_title), 16f, Ui.TEXT, true);
        title.setGravity(Gravity.RIGHT);
        body.addView(title);

        final long[] range = new long[] {fromDay, toDay};
        final TextView fromRow = Ui.text(this, dateLine(R.string.filter_from, range[0]),
                14f, Ui.TEXT_MUTED, false);
        fromRow.setGravity(Gravity.RIGHT);
        fromRow.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
        fromRow.setOnClickListener(v -> pickDate(range, 0, fromRow));
        body.addView(fromRow);
        body.addView(Ui.hairline(this));

        final TextView toRow = Ui.text(this, dateLine(R.string.filter_to, range[1]),
                14f, Ui.TEXT_MUTED, false);
        toRow.setGravity(Gravity.RIGHT);
        toRow.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 14));
        toRow.setOnClickListener(v -> pickDate(range, 1, toRow));
        body.addView(toRow);
        body.addView(Ui.hairline(this));

        body.addView(presetRow(R.string.period_today, range, 0));
        body.addView(presetRow(R.string.period_week, range, 7));
        body.addView(presetRow(R.string.period_month, range, 30));

        AlertDialog dialog = new AlertDialog.Builder(this, R.style.AppTheme_Dialog)
                .setView(body)
                .setNegativeButton(R.string.filter_clear, (dialogView, which) -> {
                    fromDay = 0L;
                    toDay = 0L;
                    updatePeriodButton();
                    render();
                })
                .setPositiveButton(R.string.filter_apply, (dialogView, which) -> {
                    fromDay = range[0];
                    toDay = range[1];
                    updatePeriodButton();
                    render();
                })
                .create();
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private View presetRow(int labelRes, final long[] range, final int days) {
        TextView row = Ui.text(this, getString(labelRes), 14f, Ui.TEXT, false);
        row.setGravity(Gravity.RIGHT);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        row.setOnClickListener(v -> {
            Calendar end = Calendar.getInstance();
            end.set(Calendar.HOUR_OF_DAY, 0);
            end.set(Calendar.MINUTE, 0);
            end.set(Calendar.SECOND, 0);
            end.set(Calendar.MILLISECOND, 0);
            if (days == 0) {
                range[0] = end.getTimeInMillis();
                range[1] = end.getTimeInMillis();
            } else {
                Calendar start = (Calendar) end.clone();
                start.add(Calendar.DAY_OF_MONTH, -(days - 1));
                range[0] = start.getTimeInMillis();
                range[1] = end.getTimeInMillis();
            }
            fromDay = range[0];
            toDay = range[1];
            updatePeriodButton();
            render();
        });
        return row;
    }

    private void pickDate(final long[] range, final int slot, final TextView row) {
        Calendar start = Calendar.getInstance();
        if (range[slot] > 0L) {
            start.setTimeInMillis(range[slot]);
        }
        new DatePickerDialog(this, (view, year, month, day) -> {
            Calendar picked = Calendar.getInstance();
            picked.set(year, month, day, 0, 0, 0);
            picked.set(Calendar.MILLISECOND, 0);
            range[slot] = picked.getTimeInMillis();
            row.setText(dateLine(slot == 0 ? R.string.filter_from : R.string.filter_to, range[slot]));
        }, start.get(Calendar.YEAR), start.get(Calendar.MONTH),
                start.get(Calendar.DAY_OF_MONTH)).show();
    }

    private String dateLine(int labelRes, long day) {
        String label = getString(labelRes);
        if (day <= 0L) {
            return label + " : " + getString(R.string.inbox_none);
        }
        return label + " : " + new SimpleDateFormat("d MMM", new Locale("ar")).format(new Date(day));
    }

    private void updatePeriodButton() {
        if (periodButton == null) {
            return;
        }
        if (fromDay <= 0L && toDay <= 0L) {
            periodButton.setText(getString(R.string.period_all));
            return;
        }
        SimpleDateFormat format = new SimpleDateFormat("d MMM", new Locale("ar"));
        String from = fromDay <= 0L ? getString(R.string.inbox_none) : format.format(new Date(fromDay));
        String to = toDay <= 0L ? getString(R.string.inbox_none) : format.format(new Date(toDay));
        periodButton.setText(from + " - " + to);
    }

    private View buildDrawer() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        panel.setBackgroundColor(Ui.CARD);

        // A plain two-line header: the name, then the balance. Nothing sits beside
        // the title, so nothing can overlap it on a narrow drawer.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        header.setPadding(Ui.dp(this, 18), Ui.dp(this, 24), Ui.dp(this, 18), Ui.dp(this, 18));

        TextView drawerTitle = Ui.text(this, getString(R.string.app_name), 17f, Ui.TEXT, true);
        drawerTitle.setGravity(Gravity.RIGHT);
        header.addView(drawerTitle);

        TextView drawerBalance = Ui.text(this,
                getString(R.string.home_balance, "-"), 13f, Ui.TEXT_MUTED, false);
        drawerBalance.setGravity(Gravity.RIGHT);
        drawerBalance.setPadding(0, Ui.dp(this, 4), 0, 0);
        header.addView(drawerBalance);
        panel.addView(header);
        panel.addView(Ui.hairline(this));

        // While a customer holds the phone the drawer has no rows at all: every one
        // of them opens a screen with amounts, message bodies, sender numbers or the
        // forwarding secrets. The way back out is the bar above the list.
        if (!CustomerMode.isOn(this)) {
            panel.addView(drawerRow(R.string.menu_review, R.drawable.ic_review_list, () -> {
                drawer.closeDrawers();
                startActivity(new Intent(this, ReviewActivity.class));
            }));
            panel.addView(drawerRow(R.string.menu_cloud_receipts, R.drawable.ic_cloud_receipt, () -> {
                drawer.closeDrawers();
                startActivity(new Intent(this, ReceiptsActivity.class));
            }));
            panel.addView(drawerRow(R.string.menu_preview_hint, R.drawable.ic_preview, () -> {
                drawer.closeDrawers();
                startActivity(new Intent(this, SmsInboxActivity.class));
            }));
            panel.addView(drawerRow(R.string.label_blocked_section, R.drawable.ic_number_off, () -> {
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
            panel.addView(drawerRow(R.string.menu_wallets, R.drawable.ic_wallet, () -> {
                drawer.closeDrawers();
                startActivity(new Intent(this, WalletActivity.class));
            }));
            panel.addView(drawerRow(R.string.menu_report, R.drawable.ic_report, () -> {
                drawer.closeDrawers();
                startActivity(new Intent(this, WeeklyActivity.class));
            }));
            panel.addView(drawerRow(R.string.menu_log, R.drawable.ic_log_history, () -> {
                drawer.closeDrawers();
                startActivity(new Intent(this, ActivityLogActivity.class));
            }));
            panel.addView(drawerRow(R.string.menu_rules_mine, R.drawable.ic_rules_auto, () -> {
                drawer.closeDrawers();
                startActivity(new Intent(this, RulesActivity.class));
            }));
        }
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
        rows.clear();
        rows.addAll(Ledger.rows(this));
        applyCloud();
        WalletBook.book(this, rows);
    }

    /** The cloud review state, keyed by the operation number it came with. */
    private void applyCloud() {
        for (Ledger.Row row : rows) {
            String reference = row.item.parsed.reference;
            String[] state = reference == null ? null : cloud.get(reference);
            if (state == null) {
                continue;
            }
            row.item.depositId = state[0];
            row.item.reviewState = state[1];
            row.item.reviewedBy = state[2];
            row.item.reviewedAt = state[3];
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
                String state = doc.getString("reviewState");
                String by = doc.getString("reviewedBy");
                String at = doc.getString("reviewedAt");
                if (reference != null && !reference.isEmpty()) {
                    cloud.put(reference, new String[] {id, state, by, at});
                }
                cloud.put(id, new String[] {id, state, by, at});
            }
            applyCloud();
            render();
        });
    }

    private List<Ledger.Row> filtered() {
        return Ledger.filter(rows, search, statusFilter, fromDay, toDay);
    }

    private int pendingCount() {
        int pending = 0;
        for (Ledger.Row row : rows) {
            if (!row.isClosed()) {
                pending++;
            }
        }
        return pending;
    }

    private void updateTodayCard() {
        if (todayTotal == null) {
            return;
        }
        Ledger.Today today = Ledger.today(rows);
        if (today.count == 0) {
            todayTotal.setText(getString(R.string.today_none));
        } else {
            String total = today.total == Math.rint(today.total)
                    ? String.valueOf((long) today.total)
                    : String.format(Locale.US, "%.2f", today.total);
            todayTotal.setText(CustomerMode.isOn(this)
                    ? "\u2022\u2022\u2022\u2022"
                    : Amounts.mask(this, total + " " + getString(R.string.currency_egp)));
        }
        todayCount.setText(getString(R.string.today_count, today.count));
        todayPending.setText(getString(R.string.today_pending, today.pending));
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
        updateTodayCard();

        cardList.removeAllViews();
        List<Ledger.Row> shown;
        if (CustomerMode.isOne(this)) {
            String pinned = CustomerMode.pinnedKey(this);
            shown = new ArrayList<>();
            for (Ledger.Row row : rows) {
                if (row.key.equals(pinned)) {
                    shown.add(row);
                    break;
                }
            }
            if (shown.isEmpty()) {
                // The receipt it was pinned to is gone: back to the whole list, never an
                // empty screen with nothing to read on it.
                CustomerMode.setOn(this, true);
                recreate();
                return;
            }
        } else {
            shown = filtered();
        }
        if (shown.isEmpty()) {
            TextView empty = Ui.text(this, getString(R.string.home_empty), 14f, Ui.TEXT_MUTED, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 40), 0, 0);
            cardList.addView(empty);
            return;
        }
        for (Ledger.Row row : shown) {
            cardList.addView(MessageCard.build(this, row.item, this));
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
                .setNeutralButton(R.string.customer_one_view, (d, w) -> {
                    String key = keyOf(item);
                    if (key == null) {
                        toast(getString(R.string.customer_one_missing));
                        return;
                    }
                    CustomerMode.setOne(this, key);
                    ActivityLog.add(this, getString(R.string.log_customer_one));
                    recreate();
                })
                .setNegativeButton(R.string.dialog_dismiss, null)
                .setPositiveButton(R.string.receipt_status_done,
                        (d, w) -> complete(item))
                .show();
    }

    private String keyOf(MessageItem item) {
        for (Ledger.Row row : rows) {
            if (row.item == item) {
                return row.key;
            }
        }
        return null;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (AppLock.handleActivityResult(requestCode, resultCode)) {
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onHold(MessageItem item) {
        for (Ledger.Row row : rows) {
            if (row.item == item) {
                NoteDialog.show(this, row, this::render);
                return;
            }
        }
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
        rebuildChips();
        updatePeriodButton();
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
