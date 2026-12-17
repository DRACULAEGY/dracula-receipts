package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * His own rules: a trigger (a word, or a sender number) and one action.
 *
 * The first matching rule wins, and the order is the order he sees on screen, so a
 * rule he puts above another is the one that decides.
 */
public final class Rules {

    public static final String IGNORE = "ignore";
    public static final String FLAG = "flag";
    public static final String CONFIRM = "confirm";

    private static final String TAG = "Rules";
    private static final String FILE = "rules.json";

    private Rules() {
    }

    public static final class Rule {
        public String trigger = "";
        public boolean sender;
        public String action = IGNORE;

        public String actionLabel(Context context) {
            if (CONFIRM.equals(action)) {
                return context.getString(R.string.rule_action_confirm);
            }
            if (FLAG.equals(action)) {
                return context.getString(R.string.rule_action_flag);
            }
            return context.getString(R.string.rule_action_ignore);
        }
    }

    public static synchronized List<Rule> all(Context context) {
        List<Rule> out = new ArrayList<>();
        File file = new File(context.getFilesDir(), FILE);
        if (!file.exists()) {
            return out;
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
            JSONArray array = new JSONArray(new String(buffer.toByteArray(), Charset.forName("UTF-8")));
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                Rule rule = new Rule();
                rule.trigger = item.optString("trigger", "");
                rule.sender = item.optBoolean("sender", false);
                rule.action = item.optString("action", IGNORE);
                if (!rule.trigger.isEmpty()) {
                    out.add(rule);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "could not read the rules: " + e.getMessage());
        }
        return out;
    }

    private static synchronized void save(Context context, List<Rule> rules) {
        try {
            JSONArray array = new JSONArray();
            for (Rule rule : rules) {
                JSONObject item = new JSONObject();
                item.put("trigger", rule.trigger);
                item.put("sender", rule.sender);
                item.put("action", rule.action);
                array.put(item);
            }
            FileOutputStream out = context.openFileOutput(FILE, Context.MODE_PRIVATE);
            try {
                out.write(array.toString().getBytes(Charset.forName("UTF-8")));
            } finally {
                out.close();
            }
        } catch (Exception e) {
            Log.e(TAG, "could not keep the rules: " + e.getMessage());
        }
    }

    public static synchronized void add(Context context, Rule rule) {
        if (rule == null || rule.trigger == null || rule.trigger.trim().isEmpty()) {
            return;
        }
        List<Rule> rules = all(context);
        rules.add(rule);
        save(context, rules);
    }

    public static synchronized void remove(Context context, int index) {
        List<Rule> rules = all(context);
        if (index < 0 || index >= rules.size()) {
            return;
        }
        rules.remove(index);
        save(context, rules);
    }

    /** One line describing a rule, for the log. */
    public static String describe(Context context, Rule rule) {
        if (rule == null) {
            return "";
        }
        return rule.trigger + " \u00b7 " + rule.actionLabel(context);
    }

    /** The first rule that fits this message, or null. */
    public static Rule match(Context context, String sender, String body) {
        String from = sender == null ? "" : sender;
        String text = body == null ? "" : body.toLowerCase(new Locale("ar"));
        for (Rule rule : all(context)) {
            String trigger = rule.trigger.trim();
            if (trigger.isEmpty()) {
                continue;
            }
            if (rule.sender) {
                if (from.contains(trigger)) {
                    return rule;
                }
            } else if (text.contains(trigger.toLowerCase(new Locale("ar")))) {
                return rule;
            }
        }
        return null;
    }
}
