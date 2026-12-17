package tech.bogomolov.incomingsmsgateway;

import java.util.Locale;

/**
 * Which wallet a message belongs to.
 *
 * Nothing is guessed. A wallet is named only when the sender or the message text
 * names it; otherwise the answer is UNKNOWN and the screens show «غير معروف».
 *
 * SENDER_RULES starts empty on purpose: the real Vodafone Cash / Orange Cash /
 * Etisalat Cash / WE sender IDs have to come from his own phone, and a made-up
 * sender would put the wrong wallet name on a money row.
 */
public final class WalletCatalog {

    public static final String UNKNOWN = null;

    /** {sender substring, wallet name} — filled only from real senders. */
    private static final String[][] SENDER_RULES = new String[][] {};

    /** {text fragment, wallet name} — the message naming its own wallet. */
    private static final String[][] TEXT_RULES = new String[][] {
            {"فودافون كاش", "فودافون كاش"},
            {"فودافون", "فودافون كاش"},
            {"vodafone cash", "فودافون كاش"},
            {"اورنج كاش", "اورنج كاش"},
            {"أورنج كاش", "اورنج كاش"},
            {"orange cash", "اورنج كاش"},
            {"اتصالات كاش", "اتصالات كاش"},
            {"إتصالات كاش", "اتصالات كاش"},
            {"etisalat cash", "اتصالات كاش"},
            {"we pay", "WE"},
            {"we كاش", "WE"},
            {"انستاباي", "انستاباي"},
            {"إنستاباي", "انستاباي"},
            {"instapay", "انستاباي"},
    };

    private WalletCatalog() {
    }

    /** The wallets this catalog knows, in the order it knows them. */
    public static java.util.List<String> names() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String[] rule : TEXT_RULES) {
            if (!out.contains(rule[1])) {
                out.add(rule[1]);
            }
        }
        for (String[] rule : SENDER_RULES) {
            if (!out.contains(rule[1])) {
                out.add(rule[1]);
            }
        }
        return out;
    }

    public static String walletFor(String sender, String body) {
        String fromSender = match(SENDER_RULES, sender);
        if (fromSender != null) {
            return fromSender;
        }
        return match(TEXT_RULES, body);
    }

    private static String match(String[][] rules, String haystack) {
        if (haystack == null || haystack.isEmpty()) {
            return null;
        }
        String lower = haystack.toLowerCase(new Locale("ar"));
        for (String[] rule : rules) {
            if (lower.contains(rule[0].toLowerCase(new Locale("ar")))) {
                return rule[1];
            }
        }
        return null;
    }
}
