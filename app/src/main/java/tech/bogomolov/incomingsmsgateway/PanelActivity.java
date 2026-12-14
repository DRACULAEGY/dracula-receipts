package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QuerySnapshot;

// Native admin panel entry point. Signs in with Google through the Google
// Identity SDK (allowed in a native app, refused inside a WebView), exchanges the
// ID token for a Firebase credential on the same project the web panel uses, and
// then reads the same Firestore collections with the signed-in user's token.
public class PanelActivity extends AppCompatActivity {

    private static final String TAG = "PanelActivity";
    private static final int RC_SIGN_IN = 4101;

    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private GoogleSignInClient googleClient;

    private Button signInButton;
    private Button signOutButton;
    private Button receiptsButton;
    private TextView statusView;
    private TextView countsView;

    private ListenerRegistration ordersRegistration;
    private ListenerRegistration depositsRegistration;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ArabicLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_panel);
        AppLock.applyTo(this);

        signInButton = findViewById(R.id.btn_google_sign_in);
        signOutButton = findViewById(R.id.btn_sign_out);
        receiptsButton = findViewById(R.id.btn_receipts);
        statusView = findViewById(R.id.panel_status);
        countsView = findViewById(R.id.panel_counts);

        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseOptions options = new FirebaseOptions.Builder()
                    .setApplicationId(getString(R.string.firebase_app_id))
                    .setApiKey(getString(R.string.firebase_api_key))
                    .setProjectId(getString(R.string.firebase_project_id))
                    .setStorageBucket(getString(R.string.firebase_storage_bucket))
                    .build();
            FirebaseApp.initializeApp(this, options);
        }
        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();

        GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(getString(R.string.web_client_id))
                .requestEmail()
                .build();
        googleClient = GoogleSignIn.getClient(this, gso);

        signInButton.setOnClickListener(v -> startSignIn());
        signOutButton.setOnClickListener(v -> signOut());
        receiptsButton.setOnClickListener(v -> startActivity(new Intent(this, ReceiptsActivity.class)));

        FirebaseUser current = auth.getCurrentUser();
        if (current == null) {
            showSignedOut(getString(R.string.panel_subtitle));
        } else {
            onSignedIn(current);
        }
    }

    private void startSignIn() {
        signInButton.setEnabled(false);
        statusView.setText(R.string.panel_signing_in);
        startActivityForResult(googleClient.getSignInIntent(), RC_SIGN_IN);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != RC_SIGN_IN) {
            return;
        }
        Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(data);
        try {
            GoogleSignInAccount account = task.getResult(ApiException.class);
            String idToken = account == null ? null : account.getIdToken();
            if (idToken == null) {
                showSignedOut(getString(R.string.panel_signin_failed));
                return;
            }
            AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null);
            auth.signInWithCredential(credential).addOnCompleteListener(this, result -> {
                if (result.isSuccessful()) {
                    FirebaseUser user = auth.getCurrentUser();
                    if (user != null) {
                        onSignedIn(user);
                    } else {
                        showSignedOut(getString(R.string.panel_signin_failed));
                    }
                } else {
                    String detail = result.getException() == null
                            ? "" : " " + result.getException().getMessage();
                    showSignedOut(getString(R.string.panel_signin_failed) + detail);
                }
            });
        } catch (ApiException e) {
            Log.e(TAG, "google sign-in failed: " + e.getStatusCode(), e);
            showSignedOut(getString(R.string.panel_signin_failed) + " (" + e.getStatusCode() + ")");
        }
    }

    private void onSignedIn(@NonNull FirebaseUser user) {
        signInButton.setVisibility(View.GONE);
        signOutButton.setVisibility(View.VISIBLE);
        statusView.setText(getString(R.string.panel_signed_in,
                user.getEmail() == null ? user.getUid() : user.getEmail()));
        countsView.setText(R.string.panel_checking_admin);

        // The panel treats an account as admin only when admins/{uid} exists, so the
        // app asks the same question instead of keeping its own list.
        db.collection("admins").document(user.getUid()).get()
                .addOnCompleteListener(task -> {
                    boolean isAdmin = task.isSuccessful() && task.getResult() != null
                            && task.getResult().exists();
                    if (!isAdmin) {
                        countsView.setText(R.string.panel_not_admin);
                        return;
                    }
                    countsView.setText(R.string.panel_loading);
                    attachCounters();
                });
    }

    private void attachCounters() {
        detachCounters();
        countsView.setText(R.string.panel_loading);
        ordersRegistration = db.collection("orders").addSnapshotListener((snapshot, error) -> {
            if (error != null) {
                Log.e(TAG, "orders listener: " + error.getMessage());
                return;
            }
            renderCounts(snapshot, null);
        });
        depositsRegistration = db.collection("deposits").addSnapshotListener((snapshot, error) -> {
            if (error != null) {
                Log.e(TAG, "deposits listener: " + error.getMessage());
                return;
            }
            renderCounts(null, snapshot);
        });
    }

    private int lastOrders = -1;
    private int lastDeposits = -1;

    private void renderCounts(QuerySnapshot orders, QuerySnapshot deposits) {
        if (orders != null) {
            lastOrders = orders.size();
        }
        if (deposits != null) {
            lastDeposits = deposits.size();
        }
        if (lastOrders < 0 || lastDeposits < 0) {
            countsView.setText(R.string.panel_loading);
            return;
        }
        countsView.setText(getString(R.string.panel_counts, lastOrders, lastDeposits));
    }

    private void detachCounters() {
        if (ordersRegistration != null) {
            ordersRegistration.remove();
            ordersRegistration = null;
        }
        if (depositsRegistration != null) {
            depositsRegistration.remove();
            depositsRegistration = null;
        }
    }

    private void signOut() {
        detachCounters();
        auth.signOut();
        googleClient.signOut();
        lastOrders = -1;
        lastDeposits = -1;
        showSignedOut(getString(R.string.panel_subtitle));
    }

    private void showSignedOut(String message) {
        signInButton.setEnabled(true);
        signInButton.setVisibility(View.VISIBLE);
        signOutButton.setVisibility(View.GONE);
        statusView.setText(message);
        countsView.setText("");
    }

    @Override
    protected void onDestroy() {
        detachCounters();
        super.onDestroy();
    }
}
