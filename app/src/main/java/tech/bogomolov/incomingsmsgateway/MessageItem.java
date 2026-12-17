package tech.bogomolov.incomingsmsgateway;

import android.app.Activity;

/**
 * One message on the home screen, with whatever the parser read out of it and, when
 * a cloud receipt matches it, that receipt's review state.
 *
 * The status comes from the receipt's reviewState when there is one, and stays
 * «غير مكتملة» otherwise. Nothing here invents a reading the parser did not make.
 */
public final class MessageItem {

    public final String sender;
    public final String body;
    public final long at;
    public final WalletSmsParser.Result parsed;
    public final String walletName;

    /** Filled only when a cloud receipt matches this message. */
    public String depositId;
    public String reviewState;
    public String reviewedBy;
    public String reviewedAt;

    /** How many copies of the same operation number arrived. 1 means just this one. */
    public int duplicates = 1;

    /** The action of the rule that touched this message, or null. Shown on the card. */
    public String ruleAction;

    /** What the owner typed against this transaction, kept on the phone. */
    public String note;
    public boolean withCustomer;

    public MessageItem(String sender, String body, long at, String localState) {
        this.sender = sender == null ? "" : sender;
        this.body = body == null ? "" : body;
        this.at = at;
        this.parsed = WalletSmsParser.parse(this.sender, this.body);
        this.walletName = WalletCatalog.walletFor(this.sender, this.body);
        this.reviewState = localState;
    }

    public boolean hasReceipt() {
        return depositId != null && !depositId.isEmpty();
    }

    public boolean canAct() {
        return hasReceipt() && (reviewState == null
                || "pending".equals(reviewState)
                || "cancelled".equals(reviewState));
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

    public int statusColor() {
        return "approved".equals(reviewState) ? Ui.PILL_GREEN : Ui.PILL_RED;
    }

    public String walletLabel(Activity activity) {
        return walletName == null ? activity.getString(R.string.receipt_wallet_unknown) : walletName;
    }

    public String amountLabel(Activity activity) {
        String amount = parsed.amount;
        if (amount == null || amount.isEmpty()) {
            return activity.getString(R.string.inbox_none);
        }
        return Amounts.mask(activity, amount + " " + activity.getString(R.string.currency_egp));
    }

    public String referenceLabel(Activity activity) {
        String reference = parsed.reference;
        if (reference == null || reference.isEmpty()) {
            return activity.getString(R.string.inbox_none);
        }
        return reference;
    }

    public String senderLabel(Activity activity) {
        if (parsed.senderNumber == null || parsed.senderNumber.isEmpty()) {
            return activity.getString(R.string.inbox_none);
        }
        return parsed.senderNumber;
    }

    public String dateLabel() {
        return MessageCard.formatDate(at);
    }
}
