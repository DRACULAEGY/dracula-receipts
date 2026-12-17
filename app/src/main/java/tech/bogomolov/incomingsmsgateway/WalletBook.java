package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * One line per wallet: how many messages it sent, the last balance it printed, and
 * the balance the phone expects from the messages it has seen.
 *
 * The expectation only ever moves from a number the wallet printed itself, or from
 * the starting balance the owner typed. Nothing is assumed.
 */
public final class WalletBook {

    private static final String TAG = "WalletBook";
    private static final String FILE = "wallets.json";

    private WalletBook() {
    }

    public static final class Entry {
        public String name = "";
        public int count;
        public int mismatches;
        public double lastPrinted = -1d;
        public long lastPrintedAt;
        public double expected = -1d;
        public double starting = -1d;
        public boolean mismatch;
        public double badPrinted = -1d;
        public double badExpected = -1d;

        public String printedLabel(Context context) {
            if (lastPrinted < 0d) {
                return context.getString(R.string.inbox_none);
            }
            return Amounts.mask(context, format(lastPrinted));
        }

        public String expectedLabel(Context context) {
            if (expected < 0d) {
                return context.getString(R.string.inbox_none);
            }
            return Amounts.mask(context, format(expected));
        }

        public static String format(double value) {
            if (value == Math.rint(value)) {
                return String.valueOf((long) value);
            }
            return String.format(java.util.Locale.US, "%.2f", value);
        }
    }

    /** Walks every wallet's messages from the oldest to the newest. */
    public static List<Entry> book(Context context, List<Ledger.Row> rows) {
        Map<String, Double> starting = loadStarting(context);
        Map<String, Entry> entries = new java.util.LinkedHashMap<>();
        List<Ledger.Row> oldestFirst = new ArrayList<>(rows);
        java.util.Collections.sort(oldestFirst, new java.util.Comparator<Ledger.Row>() {
            @Override
            public int compare(Ledger.Row a, Ledger.Row b) {
                if (a.item.at == b.item.at) {
                    return 0;
                }
                return a.item.at < b.item.at ? -1 : 1;
            }
        });

        for (Ledger.Row row : oldestFirst) {
            String name = row.item.walletName;
            if (name == null || name.isEmpty()) {
                continue;
            }
            Entry entry = entries.get(name);
            if (entry == null) {
                entry = new Entry();
                entry.name = name;
                Double saved = starting.get(name);
                entry.starting = saved == null ? -1d : saved;
                entry.expected = entry.starting;
                entries.put(name, entry);
            }
            entry.count++;
            if (entry.expected >= 0d && row.amount > 0d && row.isDone()) {
                entry.expected += row.amount;
            }
            if (row.balanceValue >= 0d) {
                if (entry.expected >= 0d) {
                    double diff = row.balanceValue - entry.expected;
                    if (Math.abs(diff) > 0.01d) {
                        entry.mismatch = true;
                        entry.mismatches++;
                        entry.badPrinted = row.balanceValue;
                        entry.badExpected = entry.expected;
                        row.balanceMismatch = true;
                        row.balanceExpected = entry.expected;
                    }
                }
                entry.expected = row.balanceValue;
                entry.lastPrinted = row.balanceValue;
                entry.lastPrintedAt = row.item.at;
            }
        }
        return new ArrayList<>(entries.values());
    }

    public static synchronized Map<String, Double> loadStarting(Context context) {
        Map<String, Double> values = new HashMap<>();
        File file = new File(context.getFilesDir(), FILE);
        if (!file.exists()) {
            return values;
        }
        try {
            InputStream in = new FileInputStream(file);
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int read;
            while ((read = in.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
            in.close();
            JSONObject root = new JSONObject(new String(buffer.toByteArray(), Charset.forName("UTF-8")));
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                values.put(key, root.optDouble(key, -1d));
            }
        } catch (Exception e) {
            Log.e(TAG, "could not read the wallet balances: " + e.getMessage());
        }
        return values;
    }

    public static synchronized void saveStarting(Context context, String wallet, double value) {
        Map<String, Double> values = loadStarting(context);
        if (value < 0d) {
            values.remove(wallet);
        } else {
            values.put(wallet, value);
        }
        try {
            JSONObject root = new JSONObject();
            for (Map.Entry<String, Double> entry : values.entrySet()) {
                root.put(entry.getKey(), entry.getValue());
            }
            FileOutputStream out = context.openFileOutput(FILE, Context.MODE_PRIVATE);
            try {
                out.write(root.toString().getBytes(Charset.forName("UTF-8")));
            } finally {
                out.close();
            }
        } catch (Exception e) {
            Log.e(TAG, "could not keep the wallet balance: " + e.getMessage());
        }
    }
}
