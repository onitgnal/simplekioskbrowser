package com.example.kioskvandroid14;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;

public class SettingsActivity extends Activity {
    private EditText urlInput;
    private EditText refreshInput;
    private CheckBox javascriptCheckbox;
    private CheckBox desktopCheckbox;
    private CheckBox wakeCheckbox;
    private CheckBox bootCheckbox;
    private CheckBox backCheckbox;
    private CheckBox diagnosticsCheckbox;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        urlInput = findViewById(R.id.url_input);
        refreshInput = findViewById(R.id.refresh_input);
        javascriptCheckbox = findViewById(R.id.javascript_checkbox);
        desktopCheckbox = findViewById(R.id.desktop_checkbox);
        wakeCheckbox = findViewById(R.id.wake_checkbox);
        bootCheckbox = findViewById(R.id.boot_checkbox);
        backCheckbox = findViewById(R.id.back_checkbox);
        diagnosticsCheckbox = findViewById(R.id.diagnostics_checkbox);

        bindButtons();
        populateFields();
    }

    private void bindButtons() {
        Button saveButton = findViewById(R.id.save_button);
        Button cancelButton = findViewById(R.id.cancel_button);

        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                saveAndFinish();
            }
        });

        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                finish();
            }
        });
    }

    private void populateFields() {
        ConfigStore.Config config = ConfigStore.load(this);
        urlInput.setText(config.getNormalizedUrl());
        refreshInput.setText(String.valueOf(config.refreshSeconds));
        javascriptCheckbox.setChecked(config.javascriptEnabled);
        desktopCheckbox.setChecked(config.desktopUserAgent);
        wakeCheckbox.setChecked(config.keepAwake);
        bootCheckbox.setChecked(config.startOnBoot);
        backCheckbox.setChecked(config.allowBackNavigation);
        diagnosticsCheckbox.setChecked(config.diagnosticsEnabled);
    }

    private void saveAndFinish() {
        ConfigStore.Config config = new ConfigStore.Config();
        config.url = urlInput.getText().toString();
        config.refreshSeconds = parseRefreshSeconds(refreshInput.getText().toString());
        config.javascriptEnabled = javascriptCheckbox.isChecked();
        config.desktopUserAgent = desktopCheckbox.isChecked();
        config.keepAwake = wakeCheckbox.isChecked();
        config.startOnBoot = bootCheckbox.isChecked();
        config.allowBackNavigation = backCheckbox.isChecked();
        config.diagnosticsEnabled = diagnosticsCheckbox.isChecked();

        ConfigStore.save(this, config);
        Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show();
        finish();
    }

    private int parseRefreshSeconds(String value) {
        if (value == null) {
            return ConfigStore.DEFAULT_REFRESH_SECONDS;
        }

        try {
            int parsed = Integer.parseInt(value.trim());
            if (parsed < 0) {
                return 0;
            }
            return parsed;
        } catch (NumberFormatException ignored) {
            return ConfigStore.DEFAULT_REFRESH_SECONDS;
        }
    }
}
