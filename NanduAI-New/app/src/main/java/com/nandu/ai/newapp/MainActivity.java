package com.nandu.ai.newapp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String PREFS = "nandu_patela_settings";
    private static final String HISTORY_KEY = "chat_history";
    private static final String API_KEY = "api_key";
    private static final String LANGUAGE_KEY = "language";
    private static final String MODEL = "claude-sonnet-4-5";
    private static final String SYSTEM_PROMPT =
            "You are Nandu Patel AI, a helpful assistant created by Nandu Patel. " +
            "Reply in the user's language, Hindi or English. Be clear, friendly, and concise.";

    private LinearLayout messageList;
    private ScrollView chatScroll;
    private EditText messageInput;
    private Button sendButton;
    private JSONArray history;
    private boolean sending;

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
        setContentView(R.layout.activity_main);

        messageList = findViewById(R.id.messageList);
        chatScroll = findViewById(R.id.chatScroll);
        messageInput = findViewById(R.id.messageInput);
        sendButton = findViewById(R.id.sendButton);
        history = loadHistory();

        findViewById(R.id.settingsButton).setOnClickListener(
                view -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.clearButton).setOnClickListener(view -> confirmClear());
        sendButton.setOnClickListener(view -> sendMessage());
        messageInput.setOnEditorActionListener((view, actionId, event) -> {
            sendMessage();
            return true;
        });

        renderHistory();
    }

    @Override
    protected void onResume() {
        super.onResume();
        String selected = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(LANGUAGE_KEY, "hi");
        String active = getResources().getConfiguration().getLocales().get(0).getLanguage();
        if (!selected.equals(active)) {
            recreate();
        }
    }

    private JSONArray loadHistory() {
        String stored = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(HISTORY_KEY, "[]");
        try {
            return new JSONArray(stored);
        } catch (JSONException exception) {
            Toast.makeText(this, R.string.history_load_error, Toast.LENGTH_LONG).show();
            return new JSONArray();
        }
    }

    private void saveHistory() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(HISTORY_KEY, history.toString())
                .apply();
    }

    private void renderHistory() {
        messageList.removeAllViews();
        if (history.length() == 0) {
            addBubble(getString(R.string.welcome_message), false, false);
        }
        for (int index = 0; index < history.length(); index++) {
            JSONObject message = history.optJSONObject(index);
            if (message != null) {
                addBubble(message.optString("content"), "user".equals(message.optString("role")), false);
            }
        }
        scrollToBottom();
    }

    private void addBubble(String text, boolean fromUser, boolean isError) {
        TextView bubble = new TextView(this);
        bubble.setText(text);
        bubble.setTextSize(16);
        bubble.setTextColor(isError ? getColor(R.color.error_text) : getColor(R.color.text_primary));
        bubble.setTextIsSelectable(true);
        bubble.setPadding(dp(16), dp(12), dp(16), dp(12));
        bubble.setMaxWidth(dp(320));
        bubble.setBackground(roundedBackground(
                isError ? R.color.error_bubble
                        : fromUser ? R.color.user_bubble : R.color.assistant_bubble));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = fromUser ? Gravity.END : Gravity.START;
        params.setMargins(dp(fromUser ? 44 : 0), dp(5), dp(fromUser ? 0 : 44), dp(5));
        messageList.addView(bubble, params);
    }

    private GradientDrawable roundedBackground(int colorResource) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(getColor(colorResource));
        background.setCornerRadius(dp(18));
        return background;
    }

    private void sendMessage() {
        if (sending) {
            return;
        }
        String text = messageInput.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        String key = getSharedPreferences(PREFS, MODE_PRIVATE).getString(API_KEY, "").trim();
        if (key.isEmpty()) {
            Toast.makeText(this, R.string.add_api_key_first, Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, SettingsActivity.class));
            return;
        }

        messageInput.setText("");
        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(messageInput.getWindowToken(), 0);
        appendMessage("user", text);
        saveHistory();
        renderHistory();
        setSending(true);

        JSONArray requestHistory;
        try {
            requestHistory = new JSONArray(history.toString());
        } catch (JSONException exception) {
            setSending(false);
            addBubble(getString(R.string.chat_error), false, true);
            return;
        }

        new Thread(() -> {
            try {
                String answer = requestAssistant(key, requestHistory);
                runOnUiThread(() -> {
                    appendMessage("assistant", answer);
                    saveHistory();
                    renderHistory();
                    setSending(false);
                });
            } catch (Exception exception) {
                runOnUiThread(() -> {
                    addBubble(getString(R.string.chat_error) + "\n" + exception.getMessage(), false, true);
                    setSending(false);
                });
            }
        }, "nandu-ai-request").start();
    }

    private String requestAssistant(String key, JSONArray messages) throws IOException, JSONException {
        HttpURLConnection connection = (HttpURLConnection) new URL(
                "https://api.anthropic.com/v1/messages").openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(90000);
        connection.setDoOutput(true);
        connection.setRequestProperty("content-type", "application/json");
        connection.setRequestProperty("x-api-key", key);
        connection.setRequestProperty("anthropic-version", "2023-06-01");

        JSONObject body = new JSONObject()
                .put("model", MODEL)
                .put("max_tokens", 2048)
                .put("system", SYSTEM_PROMPT)
                .put("messages", messages);
        try {
            try (java.io.OutputStream output = connection.getOutputStream()) {
                output.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            String response;
            if (stream == null) {
                response = "";
            } else {
                try (InputStream input = stream;
                     java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream()) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        bytes.write(buffer, 0, count);
                    }
                    response = bytes.toString(StandardCharsets.UTF_8.name());
                }
            }
            if (status < 200 || status >= 300) {
                throw new IOException(getString(R.string.api_error) + " " + status + ": "
                        + response.substring(0, Math.min(response.length(), 240)));
            }

            JSONArray content = new JSONObject(response).getJSONArray("content");
            StringBuilder answer = new StringBuilder();
            for (int index = 0; index < content.length(); index++) {
                JSONObject block = content.getJSONObject(index);
                if ("text".equals(block.optString("type"))) {
                    if (answer.length() > 0) {
                        answer.append('\n');
                    }
                    answer.append(block.optString("text"));
                }
            }
            if (answer.length() == 0) {
                throw new IOException(getString(R.string.empty_response));
            }
            return answer.toString();
        } finally {
            connection.disconnect();
        }
    }

    private void setSending(boolean active) {
        sending = active;
        sendButton.setEnabled(!active);
        sendButton.setText(active ? R.string.sending : R.string.send);
        findViewById(R.id.clearButton).setEnabled(!active);
        findViewById(R.id.settingsButton).setEnabled(!active);
    }

    private void appendMessage(String role, String content) {
        JSONObject message = new JSONObject();
        try {
            message.put("role", role);
            message.put("content", content);
        } catch (JSONException exception) {
            throw new IllegalStateException("Could not save chat message", exception);
        }
        history.put(message);
    }

    private void confirmClear() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.clear_chat_title)
                .setMessage(R.string.clear_chat_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.clear_chat, (dialog, which) -> {
                    history = new JSONArray();
                    saveHistory();
                    renderHistory();
                })
                .show();
    }

    private void scrollToBottom() {
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
