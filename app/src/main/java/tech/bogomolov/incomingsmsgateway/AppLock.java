package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;

/**
 * Fingerprint (or the device PIN/pattern/password) before the app's screens show.
 *
 * The lock only engages when the device can actually authenticate, so a phone with
 * no fingerprint and no screen lock never gets stuck behind a prompt it cannot pass.
 * One unlock covers the whole process; a later stage adds the idle timeout.
 */
public final class AppLock {

    private static final String PREFS = "app_lock";
    private static final String KEY_ENABLED = "enabled";

    private static long unlockedAt = 0L;

    private AppLock() {
    }

    public static boolean isAvailable(Context context) {
        BiometricManager manager = BiometricManager.from(context);
        int result = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK
                | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        return result == BiometricManager.BIOMETRIC_SUCCESS;
    }

    public static boolean isEnabled(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return prefs.getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public static boolean shouldGate(Context context) {
        return isAvailable(context) && isEnabled(context);
    }

    public static boolean isUnlocked() {
        return unlockedAt > 0L;
    }

    /** Hides the screen until the device authenticates; closes it if the user backs out. */
    public static void applyTo(final AppCompatActivity activity) {
        if (!shouldGate(activity) || isUnlocked()) {
            return;
        }
        final View content = activity.findViewById(android.R.id.content);
        if (content != null) {
            content.setVisibility(View.INVISIBLE);
        }
        prompt(activity, () -> {
            if (content != null) {
                content.setVisibility(View.VISIBLE);
            }
        }, activity::finish);
    }

    public static void prompt(final AppCompatActivity activity, final Runnable onUnlocked,
                              final Runnable onGiveUp) {
        BiometricPrompt prompt = new BiometricPrompt(activity,
                ContextCompat.getMainExecutor(activity),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        unlockedAt = System.currentTimeMillis();
                        onUnlocked.run();
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        onGiveUp.run();
                    }
                });
        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(activity.getString(R.string.lock_title))
                .setSubtitle(activity.getString(R.string.lock_subtitle))
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build();
        prompt.authenticate(info);
    }
}
