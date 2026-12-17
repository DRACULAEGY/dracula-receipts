package tech.bogomolov.incomingsmsgateway;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.Charset;

/**
 * Global app settings. Currently hosts the heartbeat / app-alive monitor
 * (issue #31); the heartbeat itself runs in {@link SmsReceiverService}.
 */
public class SettingsActivity extends AppCompatActivity {

    // Backup export/import (issue #76). Uses the Storage Access Framework, which is
    // API 19+; the buttons hosting these flows are hidden on older devices.
    private static final int REQUEST_EXPORT = 1;
    private static final int REQUEST_IMPORT = 2;

    /** Lives only for the moment between the password sheet and the file being written. */
    private String pendingPassword;
    /** The file he picked, kept until the password opens it. */
    private Uri pendingImportUri;
    private static final String BACKUP_FILENAME = "sms-gateway-backup.json";
    private static final String BACKUP_MIME_TYPE = "application/json";

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ArabicLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTheme(R.style.AppTheme_NoBar);
        setContentView(R.layout.activity_settings);
        Ui.attachTopBar(this, R.string.menu_settings);

        HeartbeatSettings settings = HeartbeatSettings.load(this);

        final Toggle smsSwitch = findViewById(R.id.input_sms_reading);
        smsSwitch.setChecked(AppSwitches.smsReadingOn(this));
        smsSwitch.setOnCheckedChangeListener((button, checked) -> {
            AppSwitches.setSmsReadingOn(this, checked);
            Toast.makeText(this, checked ? R.string.switch_sms_on_toast : R.string.switch_sms_off_toast,
                    Toast.LENGTH_LONG).show();
        });

        final Toggle notificationsSwitch = findViewById(R.id.input_notifications);
        notificationsSwitch.setChecked(AppSwitches.notificationsOn(this));
        notificationsSwitch.setOnCheckedChangeListener(
                (button, checked) -> AppSwitches.setNotificationsOn(this, checked));

        final Toggle customerMode = (Toggle) findViewById(R.id.input_customer_mode);
        if (customerMode != null) {
            customerMode.setChecked(CustomerMode.isOn(this));
            customerMode.setOnCheckedChangeListener((button, checked) -> {
                CustomerMode.setOn(SettingsActivity.this, checked);
                ActivityLog.add(SettingsActivity.this, getString(checked
                        ? R.string.log_customer_on : R.string.log_customer_off));
            });
        }

        final LinearLayout walletSwitches =
                (LinearLayout) findViewById(R.id.wallet_switches);
        if (walletSwitches != null) {
            for (String wallet : WalletCatalog.names()) {
                final String name = wallet;
                final Toggle toggle = new Toggle(this);
                toggle.setText(name);
                toggle.setTextSize(15f);
                toggle.setTextColor(Ui.TEXT);
                toggle.setChecked(WalletChoice.isOn(this, name));
                toggle.setOnCheckedChangeListener((button, checked) -> {
                    WalletChoice.setOn(SettingsActivity.this, name, checked);
                    ActivityLog.add(SettingsActivity.this, getString(R.string.log_setting,
                            getString(R.string.settings_wallets_section) + " \u00b7 " + name));
                });
                walletSwitches.addView(toggle);
            }
        }

        final Toggle hideAmounts = (Toggle) findViewById(R.id.input_hide_amounts);
        if (hideAmounts != null) {
            hideAmounts.setChecked(Amounts.hidden(this));
            hideAmounts.setOnCheckedChangeListener((button, checked) -> {
                Amounts.setHidden(SettingsActivity.this, checked);
                ActivityLog.add(SettingsActivity.this, getString(R.string.log_setting,
                        getString(R.string.settings_hide_amounts)));
            });
        }

        final EditText retentionInput = (EditText) findViewById(R.id.input_retention_days);
        if (retentionInput != null) {
            int savedDays = Housekeeping.days(this);
            if (savedDays > 0) {
                retentionInput.setText(String.valueOf(savedDays));
            }
            retentionInput.addTextChangedListener(new android.text.TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void onTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void afterTextChanged(android.text.Editable s) {
                    String raw = s == null ? "" : s.toString().trim();
                    int before = Housekeeping.days(SettingsActivity.this);
                    int days = 0;
                    if (!raw.isEmpty()) {
                        try {
                            days = Integer.parseInt(raw);
                        } catch (NumberFormatException ignored) {
                            return;
                        }
                    }
                    if (days > 0 && days < 7) {
                        return;
                    }
                    Housekeeping.setDays(SettingsActivity.this, days);
                    if (days != before) {
                        ActivityLog.add(SettingsActivity.this, getString(R.string.log_retention,
                                days > 0 ? String.valueOf(days) : getString(R.string.inbox_none)));
                    }
                }
            });
        }

        final EditText pinInput = (EditText) findViewById(R.id.input_settings_pin);
        if (pinInput != null) {
            pinInput.addTextChangedListener(new android.text.TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void onTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void afterTextChanged(android.text.Editable s) {
                    String raw = s == null ? "" : s.toString().trim();
                    if (raw.isEmpty()) {
                        if (SettingsPin.isSet(SettingsActivity.this)) {
                            SettingsPin.clear(SettingsActivity.this);
                            ActivityLog.add(SettingsActivity.this,
                                    getString(R.string.log_setting,
                                            getString(R.string.settings_pin_section)));
                        }
                        return;
                    }
                    if (raw.length() >= 4 && !SettingsPin.matches(SettingsActivity.this, raw)) {
                        SettingsPin.set(SettingsActivity.this, raw);
                        ActivityLog.add(SettingsActivity.this, getString(R.string.log_setting,
                                getString(R.string.settings_pin_section)));
                    }
                }
            });
        }

        final EditText capInput = (EditText) findViewById(R.id.input_daily_cap);
        if (capInput != null) {
            double savedCap = Alerts.dailyCap(this);
            if (savedCap > 0d) {
                capInput.setText(WalletBook.Entry.format(savedCap));
            }
            capInput.addTextChangedListener(new SettingsFieldWatcher(this, getString(R.string.settings_cap_section)) {
                @Override
                public void onValue(String raw) {
                    double before = Alerts.dailyCap(SettingsActivity.this);
                    double value = 0d;
                    if (!raw.isEmpty()) {
                        try {
                            value = Double.parseDouble(raw);
                        } catch (NumberFormatException ignored) {
                            return;
                        }
                    }
                    Alerts.setDailyCap(SettingsActivity.this, value);
                    if (Math.abs(value - before) > 0.001d) {
                        ActivityLog.add(SettingsActivity.this, getString(R.string.log_setting,
                                getString(R.string.settings_cap_section)));
                    }
                }
            });
        }

        final EditText quietFromInput = (EditText) findViewById(R.id.input_quiet_from);
        final EditText quietToInput = (EditText) findViewById(R.id.input_quiet_to);
        if (quietFromInput != null) {
            if (Alerts.quietFrom(this) >= 0) {
                quietFromInput.setText(String.valueOf(Alerts.quietFrom(this)));
            }
        }
        if (quietToInput != null) {
            if (Alerts.quietTo(this) >= 0) {
                quietToInput.setText(String.valueOf(Alerts.quietTo(this)));
            }
        }
        android.text.TextWatcher quietWatcher = new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                int before = Alerts.quietFrom(SettingsActivity.this) * 100
                        + Math.max(0, Alerts.quietTo(SettingsActivity.this));
                int from = -1;
                int to = -1;
                try {
                    String rawFrom = quietFromInput == null || quietFromInput.getText() == null
                            ? "" : quietFromInput.getText().toString().trim();
                    if (!rawFrom.isEmpty()) {
                        from = Integer.parseInt(rawFrom);
                    }
                } catch (NumberFormatException ignored) {
                    from = -1;
                }
                try {
                    String rawTo = quietToInput == null || quietToInput.getText() == null
                            ? "" : quietToInput.getText().toString().trim();
                    if (!rawTo.isEmpty()) {
                        to = Integer.parseInt(rawTo);
                    }
                } catch (NumberFormatException ignored) {
                    to = -1;
                }
                Alerts.setQuietHours(SettingsActivity.this, from, to);
                int now = from * 100 + Math.max(0, to);
                if (now != before && from >= 0 && to >= 0) {
                    ActivityLog.add(SettingsActivity.this, getString(R.string.log_setting,
                            getString(R.string.settings_quiet_section)));
                }
            }
        };
        if (quietFromInput != null) {
            quietFromInput.addTextChangedListener(quietWatcher);
        }
        if (quietToInput != null) {
            quietToInput.addTextChangedListener(quietWatcher);
        }

        final EditText thresholdInput = (EditText) findViewById(R.id.input_alert_threshold);
        if (thresholdInput != null) {
            double savedThreshold = Alerts.threshold(this);
            if (savedThreshold > 0d) {
                thresholdInput.setText(WalletBook.Entry.format(savedThreshold));
            }
            thresholdInput.addTextChangedListener(new android.text.TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void onTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void afterTextChanged(android.text.Editable s) {
                    String raw = s == null ? "" : s.toString().trim();
                    if (raw.isEmpty()) {
                        Alerts.setThreshold(SettingsActivity.this, 0d);
                        return;
                    }
                    try {
                        Alerts.setThreshold(SettingsActivity.this, Double.parseDouble(raw));
                    } catch (NumberFormatException ignored) {
                        // A half-typed number is not a threshold; keep the last good one.
                    }
                }
            });
        }

        final TextView blockedSummary = findViewById(R.id.blocked_summary);
        blockedSummary.setText(BlockList.all(this).isEmpty()
                ? getString(R.string.blocked_none)
                : getString(R.string.blocked_count, BlockList.all(this).size()));
        TextView clearBlocked = findViewById(R.id.btn_clear_blocked);
        clearBlocked.setOnClickListener(v -> {
            BlockList.clear(this);
            blockedSummary.setText(R.string.blocked_none);
        });

        final Toggle lockSwitch = findViewById(R.id.input_app_lock);
        boolean lockAvailable = AppLock.isAvailable(this);
        lockSwitch.setChecked(lockAvailable && AppLock.isEnabled(this));
        lockSwitch.setEnabled(lockAvailable);
        if (!lockAvailable) {
            lockSwitch.setText(R.string.label_app_lock_unavailable);
        }
        lockSwitch.setOnCheckedChangeListener((button, checked) -> AppLock.setEnabled(this, checked));

        final Toggle enabledCheckbox = findViewById(R.id.input_heartbeat_enabled);
        enabledCheckbox.setChecked(settings.isEnabled());

        final EditText urlInput = findViewById(R.id.input_heartbeat_url);
        urlInput.setText(settings.getUrl());

        final EditText intervalInput = findViewById(R.id.input_heartbeat_interval);
        intervalInput.setText(String.valueOf(settings.getIntervalMinutes()));

        TextView saveButton = findViewById(R.id.btn_heartbeat_save);
        saveButton.setOnClickListener(v -> {
            HeartbeatSettings updated = readSettings();
            if (updated == null) {
                return;
            }
            updated.save(this);
            applyHeartbeat(updated);
            Toast.makeText(this, R.string.heartbeat_saved_toast, Toast.LENGTH_SHORT).show();
            finish();
        });

        TextView testButton = findViewById(R.id.btn_heartbeat_test);
        testButton.setOnClickListener(v -> testHeartbeat());

        setupBackupSection();
    }

    // The Storage Access Framework intents used for backup require API 19+; hide
    // the whole section on older devices rather than offer a button that can't
    // resolve an activity.
    private void setupBackupSection() {
        View backupSection = findViewById(R.id.backup_section);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.KITKAT) {
            backupSection.setVisibility(View.GONE);
            return;
        }

        findViewById(R.id.btn_export).setOnClickListener(v -> confirmExport());
        findViewById(R.id.btn_import).setOnClickListener(v -> startImport());
    }

    // Warn before exporting: the file holds webhook URLs, custom headers and HMAC
    // secrets in plain text. Only on confirmation do we open the file picker.
    private void confirmExport() {
        askPassword(R.string.backup_password_title, password -> {
            pendingPassword = password;
            startExport();
        });
    }

    /** Asks for the password, uses it, and keeps no copy of it anywhere. */
    private void askPassword(int titleRes, final PasswordSink sink) {
        final EditText input = new EditText(this);
        input.setHint(R.string.backup_password_hint);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 4));
        box.addView(input);
        TextView note = Ui.text(this, getString(R.string.backup_password_note), 12f,
                Ui.TEXT_MUTED, false);
        note.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        note.setPadding(0, Ui.dp(this, 10), 0, 0);
        box.addView(note);

        new AlertDialog.Builder(this, R.style.AppTheme_Dialog)
                .setTitle(titleRes)
                .setView(box)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_export, (dialog, which) -> {
                    String typed = input.getText() == null ? "" : input.getText().toString();
                    if (typed.trim().length() < 4) {
                        Toast.makeText(this, R.string.backup_password_short,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    sink.use(typed);
                })
                .show();
    }

    private interface PasswordSink {
        void use(String password);
    }

    private void startExport() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(BACKUP_MIME_TYPE);
        intent.putExtra(Intent.EXTRA_TITLE, BACKUP_FILENAME);
        startActivityForResult(intent, REQUEST_EXPORT);
    }

    private void startImport() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        // Some file managers tag .json files as octet-stream, so accept any type
        // and let the JSON parser reject a wrong file.
        intent.setType("*/*");
        startActivityForResult(intent, REQUEST_IMPORT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (AppLock.handleActivityResult(requestCode, resultCode)) {
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQUEST_EXPORT) {
            exportTo(uri);
        } else if (requestCode == REQUEST_IMPORT) {
            importFrom(uri);
        }
    }

    private void exportTo(Uri uri) {
        final String password = pendingPassword;
        pendingPassword = null;
        try (OutputStream output = getContentResolver().openOutputStream(uri)) {
            String content = ForwardingConfig.exportToJson(this);
            byte[] sealed = password == null || password.isEmpty()
                    ? content.getBytes(Charset.forName("UTF-8"))
                    : BackupCrypto.seal(BackupCrypto.utf8(content), password);
            output.write(sealed);
            int count = ForwardingConfig.getAll(this).size();
            Toast.makeText(this, getString(R.string.backup_export_success, count),
                    Toast.LENGTH_LONG).show();
            // The log records that a backup was made, and nothing about the password.
            ActivityLog.add(this, getString(R.string.log_backup_made));
        } catch (Exception e) {
            Log.e("SettingsActivity", "export failed");
            Toast.makeText(this, R.string.backup_export_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void importFrom(Uri uri) {
        final byte[] bytes;
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            bytes = readBytes(input);
        } catch (IOException e) {
            Log.e("SettingsActivity", "import failed");
            Toast.makeText(this, R.string.backup_import_failed, Toast.LENGTH_LONG).show();
            return;
        }
        if (!BackupCrypto.looksEncrypted(bytes)) {
            // An older, unsealed backup still opens: he should not lose the files he
            // already made before the password existed.
            applyBackup(new String(bytes, Charset.forName("UTF-8")));
            return;
        }
        pendingImportUri = uri;
        askPassword(R.string.backup_import_password, password -> {
            try {
                applyBackup(BackupCrypto.text(BackupCrypto.open(bytes, password)));
            } catch (Exception e) {
                Log.e("SettingsActivity", "import failed to open");
                Toast.makeText(this, R.string.backup_password_wrong, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void applyBackup(String content) {
        try {
            int count = ForwardingConfig.importFromJson(this, content);
            Toast.makeText(this, getString(R.string.backup_import_success, count),
                    Toast.LENGTH_LONG).show();
            // New rules need the SMS-listening service running, just as adding one
            // through MainActivity would.
            startServiceIfNeeded();
        } catch (JSONException e) {
            Log.e("SettingsActivity", "import failed to read");
            Toast.makeText(this, R.string.backup_import_failed, Toast.LENGTH_LONG).show();
        }
    }

    private static byte[] readBytes(InputStream input) throws IOException {
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int read;
        while ((read = input.read(chunk)) > 0) {
            buffer.write(chunk, 0, read);
        }
        return buffer.toByteArray();
    }

    private String readStream(InputStream input) throws IOException {
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, Charset.forName("UTF-8")));
        StringBuilder builder = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            builder.append(line).append('\n');
        }
        return builder.toString();
    }

    // Starts the foreground SMS service if it isn't already running, so imported
    // rules take effect without a restart. Mirrors MainActivity.startService().
    private void startServiceIfNeeded() {
        if (isServiceRunning()) {
            return;
        }
        Intent intent = new Intent(this, SmsReceiverService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getApplicationContext().startForegroundService(intent);
        } else {
            getApplicationContext().startService(intent);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // Validates the form and returns the entered settings, or null (with an inline
    // error set) when invalid. URL/interval are only enforced when the heartbeat is
    // enabled, so a user can clear the toggle without filling a valid URL first.
    private HeartbeatSettings readSettings() {
        final Toggle enabledCheckbox = findViewById(R.id.input_heartbeat_enabled);
        boolean enabled = enabledCheckbox.isChecked();

        final EditText urlInput = findViewById(R.id.input_heartbeat_url);
        String url = urlInput.getText().toString().trim();

        final EditText intervalInput = findViewById(R.id.input_heartbeat_interval);
        String intervalText = intervalInput.getText().toString().trim();
        int interval = intervalText.isEmpty() ? 0 : Integer.parseInt(intervalText);

        if (enabled) {
            if (TextUtils.isEmpty(url)) {
                urlInput.setError(getString(R.string.error_empty_url));
                return null;
            }
            try {
                new URL(url);
            } catch (MalformedURLException e) {
                urlInput.setError(getString(R.string.error_wrong_url));
                return null;
            }
            if (interval < HeartbeatSettings.MIN_INTERVAL_MINUTES) {
                intervalInput.setError(getString(R.string.error_wrong_interval));
                return null;
            }
        } else if (interval < HeartbeatSettings.MIN_INTERVAL_MINUTES) {
            interval = HeartbeatSettings.DEFAULT_INTERVAL_MINUTES;
        }

        return new HeartbeatSettings(enabled, url, interval);
    }

    // Pushes the new settings to the service. Starting it with the reschedule action
    // both (re)schedules a running service and starts one if needed (e.g. heartbeat
    // turned on while no forwarding rules exist). When disabling with no service
    // running, there is nothing to do — don't spin one up just to stop the ping.
    private void applyHeartbeat(HeartbeatSettings settings) {
        if (!settings.isEnabled() && !isServiceRunning()) {
            return;
        }

        Intent intent = new Intent(this, SmsReceiverService.class);
        intent.setAction(SmsReceiverService.ACTION_RESCHEDULE_HEARTBEAT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getApplicationContext().startForegroundService(intent);
        } else {
            getApplicationContext().startService(intent);
        }
    }

    private void testHeartbeat() {
        final EditText urlInput = findViewById(R.id.input_heartbeat_url);
        String url = urlInput.getText().toString().trim();
        if (TextUtils.isEmpty(url)) {
            urlInput.setError(getString(R.string.error_empty_url));
            return;
        }
        try {
            new URL(url);
        } catch (MalformedURLException e) {
            urlInput.setError(getString(R.string.error_wrong_url));
            return;
        }

        new Thread(() -> {
            Request request = new Request(url, "");
            request.setUseChunkedMode(false);
            String result = request.execute();
            runOnUiThread(() ->
                    Toast.makeText(getApplicationContext(), result, Toast.LENGTH_LONG).show());
        }).start();
    }

    private boolean isServiceRunning() {
        ActivityManager manager = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        for (ActivityManager.RunningServiceInfo service : manager.getRunningServices(Integer.MAX_VALUE)) {
            if (SmsReceiverService.class.getName().equals(service.service.getClassName())) {
                return true;
            }
        }
        return false;
    }

    /** Saves a numeric field as it is typed, and reports only real changes. */
    @Override
    protected void onResume() {
        super.onResume();
        SettingsGate.apply(this);
    }

    private abstract static class SettingsFieldWatcher implements android.text.TextWatcher {
        private final String label;
        private final android.content.Context context;

        SettingsFieldWatcher(android.content.Context context, String label) {
            this.context = context;
            this.label = label;
        }

        public abstract void onValue(String raw);

        @Override
        public void beforeTextChanged(CharSequence s, int a, int b, int c) {
        }

        @Override
        public void onTextChanged(CharSequence s, int a, int b, int c) {
        }

        @Override
        public void afterTextChanged(android.text.Editable s) {
            onValue(s == null ? "" : s.toString().trim());
        }
    }
}
