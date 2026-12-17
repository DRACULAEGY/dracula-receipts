package tech.bogomolov.incomingsmsgateway;

import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

/**
 * The way out of the customer view.
 *
 * The bar above the list used to leave with one tap, which meant the person the mode
 * exists for could open the whole app with one tap. Now it asks for the settings
 * passcode when one is set, and for the phone's own unlock when it is not. Forgetting
 * the passcode costs nothing: «نسيت الرمز؟» asks for the device unlock, the same way
 * the settings screen already recovers, and then clears the passcode.
 *
 * A phone with no passcode and no screen lock has nothing left to check, so there the
 * bar leaves and says so, rather than trapping him inside a mode with no exit.
 */
public final class CustomerExit {

    private CustomerExit() {
    }

    public static void ask(final AppCompatActivity activity, final Runnable onExit) {
        if (SettingsPin.isSet(activity)) {
            askPasscode(activity, onExit);
            return;
        }
        if (AppLock.isAvailable(activity)) {
            AppLock.prompt(activity, onExit, () -> {
                // Backing out of the phone's unlock leaves the mode on, as it should.
            });
            return;
        }
        Toast.makeText(activity, R.string.customer_exit_no_lock, Toast.LENGTH_LONG).show();
        onExit.run();
    }

    private static void askPasscode(final AppCompatActivity activity, final Runnable onExit) {
        final EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint(R.string.pin_hint);
        input.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        new AlertDialog.Builder(activity, R.style.AppTheme_Dialog)
                .setTitle(R.string.pin_title)
                .setView(input)
                .setCancelable(true)
                .setNegativeButton(R.string.pin_forgot, (d, w) -> AppLock.prompt(activity, () -> {
                    SettingsPin.clear(activity);
                    ActivityLog.add(activity, activity.getString(R.string.log_pin_cleared));
                    onExit.run();
                }, () -> {
                }))
                .setPositiveButton(R.string.pin_enter, (d, w) -> {
                    String typed = input.getText() == null ? "" : input.getText().toString();
                    if (SettingsPin.matches(activity, typed)) {
                        onExit.run();
                    } else {
                        Toast.makeText(activity, R.string.customer_pin_wrong, Toast.LENGTH_LONG).show();
                    }
                })
                .show();
    }
}
