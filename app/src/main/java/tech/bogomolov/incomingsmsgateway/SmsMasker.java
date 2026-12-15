package tech.bogomolov.incomingsmsgateway;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a real message into a shape that is safe to paste anywhere.
 *
 * Everything that carries a number is masked by pattern, never by position: the
 * wording, the punctuation and the length stay, the digits become X. An amount
 * keeps its decimal shape (1250.00 becomes 1XXX.XX), a plain run of four digits or
 * more becomes Xs of the same length, and a short number next to an amount word
 * (ج / جنيه / EGP / LE) is masked too.
 *
 * The sender label is kept only when it contains letters, because that is what
 * identifies the format; a sender that is just a phone number is masked like one.
 */
public final class SmsMasker {

    /** A number with optional decimal or thousands separators. */
    private static final Pattern TOKEN =
            Pattern.compile("[0-9][0-9.,\\u066B\\u066C]*[0-9]|[0-9]");

    private static final Pattern AMOUNT_AFTER =
            Pattern.compile("^[\\s]*(ج|جنيه|EGP|LE|L\\.E)", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT_BEFORE =
            Pattern.compile("(ج|جنيه|EGP|LE)\\s*$", Pattern.CASE_INSENSITIVE);

    private SmsMasker() {
    }

    public static String mask(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        Matcher matcher = TOKEN.matcher(text);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            out.append(text, last, matcher.start());
            String token = matcher.group();
            out.append(maskToken(text, matcher.start(), matcher.end(), token));
            last = matcher.end();
        }
        out.append(text.substring(last));
        return out.toString();
    }

    private static String maskToken(String text, int start, int end, String token) {
        int digits = 0;
        boolean hasSeparator = false;
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (Character.isDigit(c)) {
                digits++;
            } else if (c == '.' || c == ',' || c == '\u066B' || c == '\u066C') {
                hasSeparator = true;
            }
        }
        String after = text.substring(end, Math.min(text.length(), end + 8));
        String before = text.substring(Math.max(0, start - 8), start);
        boolean amountContext = AMOUNT_AFTER.matcher(after).find()
                || AMOUNT_BEFORE.matcher(before).find();

        if (digits >= 4) {
            return maskDigits(token, hasSeparator);
        }
        if (amountContext) {
            return maskDigits(token, hasSeparator);
        }
        return token;
    }

    /**
     * Keeps the first digit and every separator, masks the rest: 1250.00 -> 1XXX.XX.
     * A token with no separator is masked entirely.
     */
    private static String maskDigits(String token, boolean hasSeparator) {
        if (!hasSeparator) {
            StringBuilder all = new StringBuilder();
            for (int i = 0; i < token.length(); i++) {
                char c = token.charAt(i);
                all.append(Character.isDigit(c) ? 'X' : c);
            }
            return all.toString();
        }
        StringBuilder out = new StringBuilder();
        boolean keptFirst = false;
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (Character.isDigit(c)) {
                if (!keptFirst) {
                    out.append(c);
                    keptFirst = true;
                } else {
                    out.append('X');
                }
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    public static String senderLabel(String sender) {
        if (sender == null || sender.trim().isEmpty()) {
            return "";
        }
        String trimmed = sender.trim();
        boolean hasLetters = false;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isLetter(trimmed.charAt(i))) {
                hasLetters = true;
                break;
            }
        }
        return hasLetters ? trimmed : mask(trimmed);
    }

    /** The whole thing that goes on the clipboard: sender label, then the masked body. */
    public static String maskedModel(String sender, String body) {
        return "من: " + senderLabel(sender) + "\n\n" + mask(body);
    }
}
