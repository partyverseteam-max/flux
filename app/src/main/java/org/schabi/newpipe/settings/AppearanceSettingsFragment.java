package org.schabi.newpipe.settings;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

import androidx.annotation.Nullable;
import androidx.preference.Preference;

import org.schabi.newpipe.R;
import org.schabi.newpipe.util.Constants;
import org.schabi.newpipe.util.ThemeHelper;

public class AppearanceSettingsFragment extends BasePreferenceFragment {
    private static final boolean CAPTIONING_SETTINGS_ACCESSIBLE =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT;
    private static final String KEY_HOME_FEATURED_HERO = "flux_home_featured_hero_enabled";
    private static final String KEY_HOME_COMPACT_FEED = "flux_home_compact_feed";

    /**
     * Theme that was applied when the settings was opened (or recreated after a theme change).
     */
    private String startThemeKey;
    private String captionSettingsKey;

    @Override
    public void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final String themeKey = getString(R.string.theme_key);

        startThemeKey = defaultPreferences.getString(themeKey,
                getString(R.string.default_theme_value));
        findPreference(themeKey).setOnPreferenceChangeListener(themePreferenceChange);

        final String nightThemeKey = getString(R.string.night_theme_key);
        findPreference(nightThemeKey).setEnabled(
                startThemeKey.equals(getString(R.string.auto_device_theme_key)));
        findPreference(nightThemeKey).setOnPreferenceChangeListener(themePreferenceChange);

        captionSettingsKey = getString(R.string.caption_settings_key);
        if (!CAPTIONING_SETTINGS_ACCESSIBLE) {
            final Preference captionSettings = findPreference(captionSettingsKey);
            getPreferenceScreen().removePreference(captionSettings);
        }

        setupMainTabsPositionGuard();
        setupHomeLayoutListeners();
    }

    @Override
    public void onCreatePreferences(final Bundle savedInstanceState, final String rootKey) {
        addPreferencesFromResourceRegistry();
    }

    @Override
    public boolean onPreferenceTreeClick(final Preference preference) {
        if (preference.getKey().equals(captionSettingsKey) && CAPTIONING_SETTINGS_ACCESSIBLE) {
            startActivity(new Intent(Settings.ACTION_CAPTIONING_SETTINGS));
        }
        return super.onPreferenceTreeClick(preference);
    }

    private void setupMainTabsPositionGuard() {
        final Preference tabsPositionPref =
                findPreference(getString(R.string.main_tabs_position_key));
        if (tabsPositionPref != null) {
            tabsPositionPref.setEnabled(false);
            tabsPositionPref.setSummary(
                    "Disabled while Flux floating dock is active (tabs stay at top)");
        }
    }

    private void setupHomeLayoutListeners() {
        final Preference.OnPreferenceChangeListener homeChangeListener = (pref, newValue) -> {
            defaultPreferences.edit()
                    .putBoolean(Constants.KEY_MAIN_PAGE_CHANGE, true)
                    .apply();
            return true;
        };

        final Preference heroPref = findPreference(KEY_HOME_FEATURED_HERO);
        if (heroPref != null) {
            heroPref.setOnPreferenceChangeListener(homeChangeListener);
        }

        final Preference compactPref = findPreference(KEY_HOME_COMPACT_FEED);
        if (compactPref != null) {
            compactPref.setOnPreferenceChangeListener(homeChangeListener);
        }
    }

    private final Preference.OnPreferenceChangeListener themePreferenceChange =
            (preference, newValue) -> {
                defaultPreferences.edit().putBoolean(Constants.KEY_THEME_CHANGE, true).apply();
                defaultPreferences.edit().putString(preference.getKey(), newValue.toString())
                        .apply();

                if (!newValue.equals(startThemeKey) && getActivity() != null) {
                    // If it's not the current theme
                    ThemeHelper.setDayNightMode(getActivity(), newValue.toString());
                    getActivity().recreate();
                }

                return false;
            };
}
