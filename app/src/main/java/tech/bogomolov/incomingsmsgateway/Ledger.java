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
import java.util.Calendar;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The phone's own reading of its messages: what each one says, which ones repeat
 * the same operation, and what the owner wrote against them.
 *
 * Nothing here is sent anywhere and nothing here invents a number. An amount that
 * is not printed in the message stays -1, and the screens show it as unknown.
 */
public final class Ledger {

    private static final String TAG = "Ledger";
    private static final String FILE = "ledger_local.json";

    public static final String ALL = "all";
    public static final String DONE = "done";
    public static final String PENDING = "pending";
    public static final String CANCELLED = "cancelled";

    /** «رصيدك الحالي 1420.75 جنيه» — the balance the sender printed. */
    private static final Pattern BALANCE = Pattern.compile(
            "رصيد(?:ك)?[^0-9\\n]{0,20}([0-9][0-9.,٫٬]*)");

    private static final String[] FAILED_WORDS = new String[] {
            "فشلت", "فشل", "ملغي",
            "ملغية", "ملغاة",
            "تم الإلغاء", "مرفوض",
            "رفضت", "غير كافي",
            "failed", "declined", "cancelled", "canceled"
    };

    private Ledger() {
    }

    /** What the owner typed against one transaction. */
    public static final class Note {
        public String note = "";
        public boolean withCustomer;
        public String customer = "";

        public boolean isEmpty() {
            return (note == null || note.trim().isEmpty())
                    && !withCustomer
                    && (customer == null || customer.trim().isEmpty());
        }
    }

    /** One line on the screens: a message plus what the ledger made of it. */
    public static final class Row {
        public final MessageItem item;
        public final String key;
        public double amount = -1d;
        public int duplicates = 1;
        public boolean understood;
        public boolean failedWording;
        /** The action of the first rule that fitted this message, or null. */
        public String ruleAction;
        public String balanceText;
        public double balanceValue = -1d;
        public double balanceExpected = -1d;
        public boolean balanceMismatch;
        public Note note = new Note();

        Row(MessageItem item, String key) {
            this.item = item;
            this.key = key;
        }

        public String state() {
            return item.reviewState == null ? "" : item.reviewState;
        }

        public boolean isDone() {
            return "approved".equals(state());
        }

        public boolean isClosed() {
            return isDone() || "cancelled".equals(state()) || "rejected".equals(state());
        }

        public boolean needsReview() {
            return amount < 0d || duplicates > 1 || failedWording || balanceMismatch;
        }
    }

    /** Today's three numbers for the card at the top of the home screen. */
    public static final class Today {
        public double total;
        public int count;
        public int pending;
    }

    /** Does this message read as a failure or a cancellation? */
    public static boolean saysFailed(String body) {
        if (body == null || body.isEmpty()) {
            return false;
        }
        for (String word : FAILED_WORDS) {
            if (body.contains(word)) {
                return true;
            }
        }
        return false;
    }

    public static List<Row> rows(Context context) {
        Map<String, Note> notes = loadNotes(context);
        List<Row> out = new ArrayList<>();
        Map<String, Row> seen = new HashMap<>();
        for (SeenSms.Entry entry : SeenSms.readAll(context)) {
            if (BlockList.isBlocked(context, entry.sender)) {
                continue;
            }
            MessageItem item = new MessageItem(entry.sender, entry.body, entry.at, entry.state);
            if (item.walletName != null && !WalletChoice.isOn(context, item.walletName)) {
                // A wallet he turned off: its messages stay stored and stay out of every number.
                continue;
            }
            String reference = item.parsed.reference;
            String key = reference != null && !reference.isEmpty()
                    ? "r:" + reference
                    : "t:" + entry.at;
            Row already = seen.get(key);
            if (already != null) {
                already.duplicates++;
                already.item.duplicates = already.duplicates;
                continue;
            }
            Row row = new Row(item, key);
            row.amount = parseAmount(item.parsed.amount);
            row.understood = item.parsed.understood;
            row.failedWording = hasFailedWording(item.body);
            row.balanceText = extractBalance(item.body);
            row.balanceValue = parseAmount(row.balanceText);
            Note saved = notes.get(key);
            if (saved != null) {
                row.note = saved;
            }
            item.duplicates = row.duplicates;
            item.note = row.note.note;
            item.withCustomer = row.note.withCustomer;
            Rules.Rule rule = Rules.match(context, entry.sender, entry.body);
            if (rule != null) {
                if (Rules.IGNORE.equals(rule.action)) {
                    // He asked for this one to stay out of every number and screen.
                    continue;
                }
                row.ruleAction = rule.action;
                item.ruleAction = rule.action;
                if (Rules.CONFIRM.equals(rule.action) && item.reviewState == null) {
                    item.reviewState = "approved";
                }
            }
            seen.put(key, row);
            out.add(row);
        }
        return out;
    }

    public static List<Row> filter(List<Row> all, String query, String status,
                                   long from, long to) {
        List<Row> out = new ArrayList<>();
        String needle = query == null ? "" : query.trim().toLowerCase(new Locale("ar"));
        for (Row row : all) {
            if (!matchesStatus(row, status)) {
                continue;
            }
            if (!inRange(row, from, to)) {
                continue;
            }
            if (!needle.isEmpty() && !haystack(row).contains(needle)) {
                continue;
            }
            out.add(row);
        }
        return out;
    }

    static boolean matchesStatus(Row row, String status) {
        if (status == null || ALL.equals(status)) {
            return true;
        }
        if (DONE.equals(status)) {
            return row.isDone();
        }
        if (CANCELLED.equals(status)) {
            return "cancelled".equals(row.state()) || "rejected".equals(row.state());
        }
        if (PENDING.equals(status)) {
            return !row.isClosed();
        }
        return true;
    }

    static boolean inRange(Row row, long from, long to) {
        if (from > 0L && row.item.at < from) {
            return false;
        }
        if (to > 0L && row.item.at > to + 86399999L) {
            return false;
        }
        return true;
    }

    private static String haystack(Row row) {
        StringBuilder text = new StringBuilder();
        text.append(row.item.body).append(' ').append(row.item.sender).append(' ');
        if (row.item.walletName != null) {
            text.append(row.item.walletName).append(' ');
        }
        if (row.item.parsed.reference != null) {
            text.append(row.item.parsed.reference).append(' ');
        }
        if (row.item.parsed.amount != null) {
            text.append(row.item.parsed.amount).append(' ');
        }
        if (row.item.note != null) {
            text.append(row.item.note).append(' ');
        }
        return text.toString().toLowerCase(new Locale("ar"));
    }

    public static Today today(List<Row> rows) {
        Today today = new Today();
        Calendar start = Calendar.getInstance();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        long from = start.getTimeInMillis();
        for (Row row : rows) {
            if (row.item.at < from) {
                continue;
            }
            today.count++;
            if (row.isDone()) {
                if (row.amount > 0d) {
                    today.total += row.amount;
                }
            } else if (!row.isClosed()) {
                today.pending++;
            }
        }
        return today;
    }

    public static List<Row> needingReview(List<Row> rows) {
        List<Row> out = new ArrayList<>();
        for (Row row : rows) {
            if (row.needsReview()) {
                out.add(row);
            }
        }
        return out;
    }

    public static String reasonText(Context context, Row row) {
        StringBuilder text = new StringBuilder();
        if (row.amount < 0d) {
            text.append(context.getString(R.string.review_reason_amount));
        }
        if (row.duplicates > 1) {
            if (text.length() > 0) {
                text.append(" \u00b7 ");
            }
            text.append(context.getString(R.string.review_reason_duplicate, row.duplicates));
        }
        if (row.failedWording) {
            if (text.length() > 0) {
                text.append(" \u00b7 ");
            }
            text.append(context.getString(R.string.review_reason_failed));
        }
        if (row.balanceMismatch) {
            if (text.length() > 0) {
                text.append(" \u00b7 ");
            }
            text.append(context.getString(R.string.review_reason_balance,
                    WalletBook.Entry.format(row.balanceExpected)));
        }
        return text.toString();
    }

    /** A printed amount as a number, or -1 when the message carries none. */
    public static double parseAmount(String raw) {
        if (raw == null) {
            return -1d;
        }
        String cleaned = raw.replace("٬", "").replace(",", "")
                .replace("٫", ".").trim();
        if (cleaned.isEmpty()) {
            return -1d;
        }
        try {
            return Double.parseDouble(cleaned);
        } catch (Throwable ignored) {
            return -1d;
        }
    }

    static String extractBalance(String body) {
        if (body == null || body.isEmpty()) {
            return null;
        }
        Matcher matcher = BALANCE.matcher(body);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    static boolean hasFailedWording(String body) {
        if (body == null || body.isEmpty()) {
            return false;
        }
        String lower = body.toLowerCase(new Locale("ar"));
        for (String word : FAILED_WORDS) {
            if (lower.contains(word.toLowerCase(new Locale("ar")))) {
                return true;
            }
        }
        return false;
    }

    public static synchronized Map<String, Note> loadNotes(Context context) {
        Map<String, Note> notes = new HashMap<>();
        File file = new File(context.getFilesDir(), FILE);
        if (!file.exists()) {
            return notes;
        }
        try {
            String text = readText(file);
            JSONObject root = new JSONObject(text);
            Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject stored = root.optJSONObject(key);
                if (stored == null) {
                    continue;
                }
                Note note = new Note();
                note.note = stored.optString("note", "");
                note.withCustomer = stored.optBoolean("withCustomer", false);
                note.customer = stored.optString("customer", "");
                notes.put(key, note);
            }
        } catch (Exception e) {
            Log.e(TAG, "could not read the notes: " + e.getMessage());
        }
        return notes;
    }

    public static synchronized void saveNote(Context context, String key, Note note) {
        Map<String, Note> notes = loadNotes(context);
        if (note == null || note.isEmpty()) {
            notes.remove(key);
        } else {
            notes.put(key, note);
        }
        try {
            JSONObject root = new JSONObject();
            for (Map.Entry<String, Note> entry : notes.entrySet()) {
                JSONObject stored = new JSONObject();
                stored.put("note", entry.getValue().note == null ? "" : entry.getValue().note);
                stored.put("withCustomer", entry.getValue().withCustomer);
                stored.put("customer", entry.getValue().customer == null ? "" : entry.getValue().customer);
                root.put(entry.getKey(), stored);
            }
            FileOutputStream out = context.openFileOutput(FILE, Context.MODE_PRIVATE);
            try {
                out.write(root.toString().getBytes(Charset.forName("UTF-8")));
            } finally {
                out.close();
            }
        } catch (Exception e) {
            Log.e(TAG, "could not keep the note: " + e.getMessage());
        }
    }

    private static String readText(File file) throws Exception {
        InputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int read;
            while ((read = in.read(chunk)) > 0) {
                buffer.write(chunk, 0, read);
            }
            return new String(buffer.toByteArray(), Charset.forName("UTF-8"));
        } finally {
            in.close();
        }
    }
}
