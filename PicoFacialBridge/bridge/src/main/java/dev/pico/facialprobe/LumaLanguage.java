package dev.pico.facialprobe;

import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

/** Per-app locale on Android 10. This never mutates the system or the default VM locale. */
final class LumaLanguage {
    static final String KEY = "lf_language";
    static final String[] LANGUAGES = {"auto", "en", "de", "zh"};

    static int index(Context base) {
        String tag = BridgePreferences.get(base).getString(KEY, LANGUAGES[0]);
        for (int i = 1; i < LANGUAGES.length; ++i) if (LANGUAGES[i].equals(tag)) return i;
        return 0;
    }

    /**
     * Resolve the explicit choice or the current system locale, then create an activity-local
     * configuration with English fallback.
     */
    static Context wrap(Context base) {
        int selected = index(base);
        String tag =
                selected == 0
                        ? base.getResources().getConfiguration().getLocales().get(0).getLanguage()
                        : LANGUAGES[selected];
        Locale locale =
                tag.equals("zh")
                        ? Locale.SIMPLIFIED_CHINESE
                        : tag.equals("de") ? Locale.GERMAN : Locale.ENGLISH;
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(locale);
        return base.createConfigurationContext(config);
    }

    private LumaLanguage() {}
}
