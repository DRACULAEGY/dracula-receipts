package tech.bogomolov.incomingsmsgateway;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Transaction;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * One deposit, one credit, one commit.
 *
 * Confirming a deposit is a single Firestore transaction that writes all four
 * documents together: the ledger row, the deposit review state, the customer
 * balance increment and the write-once reference guard. Either all four land or
 * none of them do, so there is no state where a customer is marked credited
 * without the money, and no state where the guard is used up without a credit.
 *
 * Retrying is safe. The transaction reads the deposit and the guard first: if the
 * deposit is no longer pending, or the guard already exists, the answer is
 * ALREADY_DONE and nothing is written. Two devices confirming the same deposit at
 * the same time cannot both win, because Firestore retries the loser and it then
 * sees the new review state.
 *
 * The writes follow the deployed rules:
 *   tx           create  {uid, amount, kind: 'deposit_credit', ref, note, at}
 *   deposits     update  {reviewState, reviewedAt, reviewedBy, creditId}
 *   users        update  {balance: increment, balanceAt, updatedAt}
 *   deposit_refs create  {depositId, at}
 */
public final class DepositConfirmer {

    public enum Outcome {
        CREDITED,
        REJECTED,
        CANCELLED,
        ALREADY_DONE,
        MISSING,
        NO_CUSTOMER,
        BAD_AMOUNT
    }

    public interface Callback {
        void onResult(Outcome outcome, String error);
    }

    private DepositConfirmer() {
    }

    public static void confirm(final FirebaseFirestore db, final String adminUid,
                               final String depositId, final String note,
                               final Callback callback) {
        final DocumentReference depositRef = db.collection("deposits").document(depositId);
        db.runTransaction((Transaction.Function<Outcome>) transaction -> {
            DocumentSnapshot deposit = transaction.get(depositRef);
            if (!deposit.exists()) {
                return Outcome.MISSING;
            }
            String state = deposit.getString("reviewState");
            // A card he cancelled by hand may be completed later by hand. Anything
            // already credited or rejected stays closed, and the guard below is the
            // final word on a second credit.
            boolean open = state == null || "pending".equals(state) || "cancelled".equals(state);
            if (!open) {
                return Outcome.ALREADY_DONE;
            }
            String uid = deposit.getString("uid");
            if (uid == null || uid.trim().isEmpty()) {
                return Outcome.NO_CUSTOMER;
            }
            Double amount = deposit.getDouble("amount");
            if (amount == null || amount <= 0d) {
                return Outcome.BAD_AMOUNT;
            }
            String walletRef = deposit.getString("ref");
            String guardKey = (walletRef == null || walletRef.trim().isEmpty())
                    ? depositId : walletRef.trim();
            DocumentReference guardRef = db.collection("deposit_refs").document(guardKey);
            if (transaction.get(guardRef).exists()) {
                return Outcome.ALREADY_DONE;
            }

            String iso = iso();
            DocumentReference ledgerRef = db.collection("tx").document();

            Map<String, Object> ledger = new HashMap<>();
            ledger.put("uid", uid);
            ledger.put("amount", amount);
            ledger.put("kind", "deposit_credit");
            ledger.put("ref", depositId);
            ledger.put("note", note);
            ledger.put("at", iso);
            transaction.set(ledgerRef, ledger);

            Map<String, Object> review = new HashMap<>();
            review.put("reviewState", "approved");
            review.put("reviewedAt", iso);
            review.put("reviewedBy", adminUid);
            review.put("creditId", ledgerRef.getId());
            transaction.update(depositRef, review);

            Map<String, Object> balance = new HashMap<>();
            balance.put("balance", FieldValue.increment(amount));
            balance.put("balanceAt", iso);
            balance.put("updatedAt", iso);
            transaction.update(db.collection("users").document(uid), balance);

            Map<String, Object> guard = new HashMap<>();
            guard.put("depositId", depositId);
            guard.put("at", iso);
            transaction.set(guardRef, guard);

            return Outcome.CREDITED;
        }).addOnCompleteListener(task -> {
            if (!task.isSuccessful()) {
                callback.onResult(null, task.getException() == null
                        ? "" : String.valueOf(task.getException().getMessage()));
                return;
            }
            callback.onResult(task.getResult(), null);
        });
    }

    public static void reject(final FirebaseFirestore db, final String adminUid,
                              final String depositId, final String reason,
                              final Callback callback) {
        final DocumentReference depositRef = db.collection("deposits").document(depositId);
        db.runTransaction((Transaction.Function<Outcome>) transaction -> {
            DocumentSnapshot deposit = transaction.get(depositRef);
            if (!deposit.exists()) {
                return Outcome.MISSING;
            }
            String state = deposit.getString("reviewState");
            if (state != null && !"pending".equals(state)) {
                return Outcome.ALREADY_DONE;
            }
            Map<String, Object> review = new HashMap<>();
            review.put("reviewState", "rejected");
            review.put("reviewedAt", iso());
            review.put("reviewedBy", adminUid);
            review.put("rejectReason", reason);
            transaction.update(depositRef, review);
            return Outcome.REJECTED;
        }).addOnCompleteListener(task -> {
            if (!task.isSuccessful()) {
                callback.onResult(null, task.getException() == null
                        ? "" : String.valueOf(task.getException().getMessage()));
                return;
            }
            callback.onResult(task.getResult(), null);
        });
    }

    public static void cancel(final FirebaseFirestore db, final String adminUid,
                              final String depositId, final String reason,
                              final Callback callback) {
        final DocumentReference depositRef = db.collection("deposits").document(depositId);
        db.runTransaction((Transaction.Function<Outcome>) transaction -> {
            DocumentSnapshot deposit = transaction.get(depositRef);
            if (!deposit.exists()) {
                return Outcome.MISSING;
            }
            String state = deposit.getString("reviewState");
            if (state != null && !"pending".equals(state)) {
                return Outcome.ALREADY_DONE;
            }
            Map<String, Object> review = new HashMap<>();
            review.put("reviewState", "cancelled");
            review.put("reviewedAt", iso());
            review.put("reviewedBy", adminUid);
            review.put("rejectReason", reason);
            transaction.update(depositRef, review);
            return Outcome.CANCELLED;
        }).addOnCompleteListener(task -> {
            if (!task.isSuccessful()) {
                callback.onResult(null, task.getException() == null
                        ? "" : String.valueOf(task.getException().getMessage()));
                return;
            }
            callback.onResult(task.getResult(), null);
        });
    }

    private static String iso() {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(new Date());
    }
}
