package tech.bogomolov.incomingsmsgateway;

import android.text.InputType;
import android.view.View;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

/**
 * Stands in front of the Settings screen when a passcode is set.
 *
 * Forgetting it must not cost him anything: «نسيت الرمز؟» asks for the phone's own
 * unlock, and if that succeeds the passcode is cleared so he can set a new one.
 * Nothing on this path reads, moves or deletes a stored message.
 */
public final class SettingsGate {

    private static boolean unlocked;

    private SettingsGate() {
    }

    /** Called once the activity's own screen is ready. */
    public static void apply(final AppCompatActivity activity) {
        if (!SettingsPin.isSet(activity) || unlocked) {
            return;
        }
        final View content = activity.findViewById(android.R.id.content);
        if (content != null) {
            content.setVisibility(View.INVISIBLE);
        }
        ask(activity, content);
    }

    private static void ask(final AppCompatActivity activity, final View content) {
        final EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint(R.string.pin_hint);
        input.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        AlertDialog dialog = new AlertDialog.Builder(activity, R.style.AppTheme_Dialog)
                .setTitle(R.string.pin_title)
                .setView(input)
                .setCancelable(false)
                .setNegativeButton(R.string.pin_forgot, (d, which) -> recover(activity, content))
                .setPositiveButton(R.string.pin_enter, (d, which) -> {
                    String typed = input.getText() == null ? "" : input.getText().toString();
                    if (SettingsPin.matches(activity, typed)) {
                        unlocked = true;
                        if (content != null) {
                            content.setVisibility(View.VISIBLE);
                        }
                    } else {
                        activity.finish();
                    }
                })
                .create();
        dialog.setOnCancelListener(d -> activity.finish());
        dialog.show();
    }

    private static void recover(final AppCompatActivity activity, final View content) {
        AppLock.prompt(activity, () -> {
            SettingsPin.clear(activity);
            ActivityLog.add(activity, activity.getString(R.string.log_pin_cleared));
            unlocked = true;
            if (content != null) {
                content.setVisibility(View.VISIBLE);
            }
        }, activity::finish);
    }
}
