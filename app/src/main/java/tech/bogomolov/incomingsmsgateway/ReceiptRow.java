package tech.bogomolov.incomingsmsgateway;

import android.app.Activity;
import android.graphics.Color;

/**
 * The facts a card shows. Built once from a Firestore document, so the card itself
 * holds no logic about money.
 */
public final class ReceiptRow {

    public String id;
    public String uid;
    public String by;
    public String note;
    public String reference;
    public String senderNumber;
    public String reviewState;
    public String reviewedBy;
    public String reviewedAt;
    public String walletName;
    public double amount;
    public long at;

    public boolean canAct() {
        return reviewState == null || "pending".equals(reviewState)
                || "cancelled".equals(reviewState);
    }

    public String amountLabel() {
        if (amount == Math.rint(amount)) {
            return String.valueOf((long) amount) + " ج";
        }
        return String.format(java.util.Locale.US, "%.2f", amount) + " ج";
    }

    public String dateLabel() {
        return ReceiptCard.formatDate(at);
    }

    public String walletLabel(Activity activity) {
        return walletName == null ? activity.getString(R.string.receipt_wallet_unknown) : walletName;
    }

    public String statusLabel(Activity activity) {
        if ("approved".equals(reviewState)) {
            return activity.getString(R.string.receipt_status_done);
        }
        if ("cancelled".equals(reviewState)) {
            return activity.getString(R.string.receipt_status_cancelled);
        }
        if ("rejected".equals(reviewState)) {
            return activity.getString(R.string.receipt_status_rejected);
        }
        return activity.getString(R.string.receipt_status_not_done);
    }

    public int statusColor(Activity activity) {
        if ("approved".equals(reviewState)) {
            return activity.getResources().getColor(R.color.colorPrimary);
        }
        if ("cancelled".equals(reviewState) || "rejected".equals(reviewState)) {
            return activity.getResources().getColor(R.color.colorDanger);
        }
        return Color.parseColor("#F0A000");
    }

    /**
     * Who closed it and when. A reviewer that is not the signed-in owner came from
     * the automatic path; the owner's own uid means a hand did it.
     */
    public String reviewLabel(Activity activity, String currentUid) {
        if (reviewedBy == null || reviewedBy.isEmpty()) {
            return activity.getString(R.string.card_by_none);
        }
        String who = currentUid != null && currentUid.equals(reviewedBy)
                ? activity.getString(R.string.card_by_manual)
                : activity.getString(R.string.card_by_auto);
        String when = ReceiptCard.formatDate(parse(reviewedAt));
        return when.isEmpty() ? who : who + " - " + when;
    }

    private static long parse(String iso) {
        if (iso == null || iso.isEmpty()) {
            return 0L;
        }
        try {
            String head = iso.length() > 19 ? iso.substring(0, 19) : iso;
            java.text.SimpleDateFormat parser = new java.text.SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
            parser.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return parser.parse(head).getTime();
        } catch (Throwable ignored) {
            return 0L;
        }
    }
}
