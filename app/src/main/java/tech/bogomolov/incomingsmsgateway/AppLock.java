package tech.bogomolov.incomingsmsgateway;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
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
 *
 * Android 10 and older refuse "weak biometric or device credential" in one prompt, so
 * there the app opens the system's own credential screen instead. Same result for him,
 * and it works back to Android 5.
 */
public final class AppLock {

    private static final String PREFS = "app_lock";
    private static final String KEY_ENABLED = "enabled";
    public static final int REQUEST_DEVICE_CREDENTIAL = 4711;

    private static long unlockedAt = 0L;
    private static Runnable pendingUnlocked;
    private static Runnable pendingGiveUp;

    private AppLock() {
    }

    public static boolean isAvailable(Context context) {
        try {
            BiometricManager manager = BiometricManager.from(context);
            int result = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK
                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            if (result == BiometricManager.BIOMETRIC_SUCCESS) {
                return true;
            }
        } catch (Throwable ignored) {
            // Older platforms reject that combination; the check below still answers.
        }
        return hasDeviceCredential(context);
    }

    private static boolean hasDeviceCredential(Context context) {
        try {
            KeyguardManager manager = (KeyguardManager) context.getSystemService(Context.KEYGUARD_SERVICE);
            return manager != null && manager.isDeviceSecure();
        } catch (Throwable ignored) {
            return false;
        }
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
        try {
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
            return;
        } catch (Throwable ignored) {
            // Android 10 and older: fall through to the system credential screen.
        }
        if (!startCredentialScreen(activity, onUnlocked, onGiveUp)) {
            onGiveUp.run();
        }
    }

    private static boolean startCredentialScreen(final AppCompatActivity activity,
                                                 final Runnable onUnlocked,
                                                 final Runnable onGiveUp) {
        Intent intent;
        try {
            KeyguardManager manager = (KeyguardManager) activity.getSystemService(Context.KEYGUARD_SERVICE);
            if (manager == null || !manager.isDeviceSecure()) {
                return false;
            }
            intent = manager.createConfirmDeviceCredentialIntent(
                    activity.getString(R.string.lock_title),
                    activity.getString(R.string.lock_subtitle));
        } catch (Throwable ignored) {
            return false;
        }
        if (intent == null) {
            return false;
        }
        pendingUnlocked = onUnlocked;
        pendingGiveUp = onGiveUp;
        activity.startActivityForResult(intent, REQUEST_DEVICE_CREDENTIAL);
        return true;
    }

    /** Call first from the activity's onActivityResult; true when it was this one. */
    public static boolean handleActivityResult(int requestCode, int resultCode) {
        if (requestCode != REQUEST_DEVICE_CREDENTIAL) {
            return false;
        }
        Runnable unlocked = pendingUnlocked;
        Runnable giveUp = pendingGiveUp;
        pendingUnlocked = null;
        pendingGiveUp = null;
        if (resultCode == AppCompatActivity.RESULT_OK) {
            unlockedAt = System.currentTimeMillis();
            if (unlocked != null) {
                unlocked.run();
            }
        } else if (giveUp != null) {
            giveUp.run();
        }
        return true;
    }
}
