package com.nandu.ai.newapp;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.Toast;

import java.util.Locale;

public class SettingsActivity extends Activity {
    private static final String PREFS = "nandu_patela_settings";
    private static final String API_KEY = "api_key";
    private static final String LANGUAGE_KEY = "language";

    @Override
    protected void attachBaseContext(Context base) {
        String language = base.getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(LANGUAGE_KEY, "hi");
        Configuration configuration = new Configuration(base.getResources().getConfiguration());
        configuration.setLocale(Locale.forLanguageTag(language));
        super.attachBaseContext(base.createConfigurationContext(configuration));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        EditText apiKeyInput = findViewById(R.id.apiKeyInput);
        RadioGroup languageOptions = findViewById(R.id.languageOptions);
        String currentLanguage = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(LANGUAGE_KEY, "hi");
        apiKeyInput.setText(getSharedPreferences(PREFS, MODE_PRIVATE).getString(API_KEY, ""));
        languageOptions.check("en".equals(currentLanguage)
                ? R.id.languageEnglish : R.id.languageHindi);

        findViewById(R.id.saveSettingsButton).setOnClickListener(view -> {
            String language = languageOptions.getCheckedRadioButtonId() == R.id.languageEnglish
                    ? "en" : "hi";
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(API_KEY, apiKeyInput.getText().toString().trim())
                    .putString(LANGUAGE_KEY, language)
                    .apply();
            Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show();
            finish();
        });
        findViewById(R.id.cancelSettingsButton).setOnClickListener(view -> finish());
    }
}
