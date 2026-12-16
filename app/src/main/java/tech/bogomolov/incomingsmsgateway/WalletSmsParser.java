package tech.bogomolov.incomingsmsgateway;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a wallet receipt out of an SMS. Deliberately cautious.
 *
 * The real Vodafone Cash and InstaPay formats are not known yet, so KNOWN_FORMATS
 * is empty and every message comes back as NOT UNDERSTOOD with the reason. The
 * parser never guesses a receipt out of a message that does not match a known
 * format, and it never decides that money arrived.
 *
 * What it does report factually: the numbers that appear in the message, and
 * whether the wording hints at a wallet at all. Those are observations, not a parse.
 */
public final class WalletSmsParser {

    /** Filled in only from real messages, one entry per known sender format. */
    private static final Format[] KNOWN_FORMATS = new Format[] {};

    private static final String[] WALLET_HINTS = new String[] {
            "فودافون كاش", "فودافون", "instapay", "انستاباي", "إنستاباي",
            "تم تحويل", "استلمت", "تم استلام", "رصيدك", "vodafone cash",
    };

    private static final Pattern NUMBER = Pattern.compile("[0-9][0-9.,]{1,14}");

    private WalletSmsParser() {
    }

    public static final class Result {
        public final boolean understood;
        public final boolean walletHint;
        public final String amount;
        public final String senderNumber;
        public final String reference;
        public final String reason;
        public final List<String> visibleNumbers;

        Result(boolean understood, boolean walletHint, String amount, String senderNumber,
               String reference, String reason, List<String> visibleNumbers) {
            this.understood = understood;
            this.walletHint = walletHint;
            this.amount = amount;
            this.senderNumber = senderNumber;
            this.reference = reference;
            this.reason = reason;
            this.visibleNumbers = visibleNumbers;
        }
    }

    private static final class Format {
        final Pattern pattern;
        final int amountGroup;
        final int referenceGroup;

        Format(String regex, int amountGroup, int referenceGroup) {
            this.pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            this.amountGroup = amountGroup;
            this.referenceGroup = referenceGroup;
        }
    }

    public static Result parse(String sender, String body) {
        String text = body == null ? "" : body;
        List<String> numbers = new ArrayList<>();
        Set<String> unique = new LinkedHashSet<>();
        Matcher matcher = NUMBER.matcher(text);
        while (matcher.find() && unique.size() < 12) {
            unique.add(matcher.group());
        }
        numbers.addAll(unique);

        boolean walletHint = false;
        String lower = text.toLowerCase(new Locale("ar"));
        for (String hint : WALLET_HINTS) {
            if (lower.contains(hint.toLowerCase(new Locale("ar")))) {
                walletHint = true;
                break;
            }
        }

        for (Format format : KNOWN_FORMATS) {
            Matcher match = format.pattern.matcher(text);
            if (!match.find()) {
                continue;
            }
            String amount = group(match, format.amountGroup);
            String reference = group(match, format.referenceGroup);
            if (amount == null) {
                continue;
            }
            return new Result(true, true, amount, sender, reference, null, numbers);
        }

        // No known format yet, so this stays NOT UNDERSTOOD. What it reports is only
        // what the text plainly says: a number beside a currency word, digits after a
        // reference word, a phone number after the word for "from".
        String amount = extractAmount(text);
        String reference = extractReference(text);
        String senderNumber = extractSender(text);
        if (senderNumber == null && sender != null && sender.matches("\\+?[0-9]{8,15}")) {
            senderNumber = sender;
        }
        return new Result(false, walletHint, amount, senderNumber, reference,
                "صيغة مش معروفة — محتاجين نموذج حقيقي من الراسل", numbers);
    }


    private static final Pattern AMOUNT_NEAR_CURRENCY = Pattern.compile(
            "([0-9][0-9.,\u066B\u066C]*)\\s*(?:\u062c\u0646\u064a\u0647|\u062c(?!\\S)|EGP|LE|L\\.E)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern REFERENCE_AFTER_WORD = Pattern.compile(
            "(?:\u0631\u0642\u0645\\s*\u0627\u0644\u0639\u0645\u0644\u064a\u0629|\u0631\u0642\u0645\\s*\u0627\u0644\u0645\u0631\u062c\u0639|\u0645\u0631\u062c\u0639|\u0643\u0648\u062f)\\s*[:\uff1a]?\\s*([0-9]{3,})",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SENDER_AFTER_FROM = Pattern.compile(
            "(?:\u0645\u0646|\u0645\u0646\\s*\u0631\u0642\u0645)\\s*[:\uff1a]?\\s*(\\+?[0-9]{8,15})",
            Pattern.CASE_INSENSITIVE);

    /** A number sitting next to a currency word, if there is one. */
    static String extractAmount(String text) {
        Matcher matcher = AMOUNT_NEAR_CURRENCY.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** Digits right after a reference word, if there are any. */
    static String extractReference(String text) {
        Matcher matcher = REFERENCE_AFTER_WORD.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    /** A phone number right after the word for "from", if there is one. */
    static String extractSender(String text) {
        Matcher matcher = SENDER_AFTER_FROM.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String group(Matcher match, int index) {
        if (index <= 0 || index > match.groupCount()) {
            return null;
        }
        String value = match.group(index);
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }
}
