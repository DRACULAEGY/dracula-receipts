package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Senders whose messages are ignored completely: never listed, never forwarded,
 * never turned into a receipt.
 *
 * Held on the device. His Firestore rules let the owner write only pushToken,
 * pushTokenAt and phone on their own user document, so a blocked list stored there
 * would be rejected — a field would have to be added to the rules first.
 */
public final class BlockList {

    private static final String PREFS = "blocked_senders";
    private static final String KEY = "list";

    private BlockList() {
    }

    public static Set<String> all(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> stored = prefs.getStringSet(KEY, null);
        if (stored == null) {
            return new LinkedHashSet<>();
        }
        return new LinkedHashSet<>(stored);
    }

    public static boolean isBlocked(Context context, String sender) {
        if (sender == null || sender.trim().isEmpty()) {
            return false;
        }
        String key = normalize(sender);
        if (key.isEmpty()) {
            return false;
        }
        for (String blocked : all(context)) {
            String blockedKey = normalize(blocked);
            if (blockedKey.isEmpty()) {
                continue;
            }
            if (blockedKey.equals(key)) {
                return true;
            }
            if (blockedKey.length() >= 7 && key.length() >= 7
                    && (key.endsWith(blockedKey) || blockedKey.endsWith(key))) {
                return true;
            }
        }
        return false;
    }

    public static void block(Context context, String sender) {
        if (sender == null || sender.trim().isEmpty()) {
            return;
        }
        Set<String> list = all(context);
        list.add(sender.trim());
        save(context, list);
    }

    public static void unblock(Context context, String sender) {
        Set<String> list = all(context);
        list.remove(sender);
        save(context, list);
    }

    public static void clear(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY).apply();
    }

    private static void save(Context context, Set<String> list) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putStringSet(KEY, new HashSet<>(list)).apply();
    }

    /** Digits only, so +20 100 123 4567 and 01001234567 compare as one number. */
    static String normalize(String value) {
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            }
        }
        String result = digits.toString();
        if (result.isEmpty()) {
            return value.trim().toLowerCase();
        }
        // Local Egyptian numbers carry a leading 0 that international form drops.
        if (result.startsWith("20") && result.length() > 10) {
            result = "0" + result.substring(2);
        }
        return result;
    }

    public static Set<String> unmodifiable(Context context) {
        return Collections.unmodifiableSet(all(context));
    }
}
