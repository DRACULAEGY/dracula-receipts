package tech.bogomolov.incomingsmsgateway;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import java.util.Locale;

// The app ships Arabic only, so every screen runs in Arabic and right-to-left
// even when the phone itself is set to another language.
public class ArabicLocale {

    private static final Locale ARABIC = new Locale("ar", "EG");

    public static Context wrap(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR1) {
            return context;
        }
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(ARABIC);
        config.setLayoutDirection(ARABIC);
        return context.createConfigurationContext(config);
    }
}
