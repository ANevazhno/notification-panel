package local.notificationpanel;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Foreground-only private view. Only the server origin is stored. */
public final class HermesDigestActivity extends Activity {
    private static final String INITIAL = "Введите адрес и токен, затем нажмите «Обновить».";
    // No queue: timed-out or cancelled requests cannot accumulate behind a stalled connection.
    private static final ThreadPoolExecutor NETWORK = new ThreadPoolExecutor(0, 1, 15, TimeUnit.SECONDS,
            new SynchronousQueue<>(), task -> new Thread(task, "hermes-digest"));

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) conceal();
        }
    };
    private SharedPreferences prefs;
    private EditText address, token;
    private Button refresh;
    private TextView status, digest;
    private boolean resumed;
    private HermesDigestClient.Request pending;
    private final Runnable timeout = () -> {
        stopRequest();
        if (canRead()) status.setText("Сервер не ответил вовремя. Попробуйте ещё раз.");
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        prefs = getSharedPreferences("hermes_digest", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(PanelColors.BACKGROUND);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if (Build.VERSION.SDK_INT >= 29) {
            root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        }
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets fit = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(fit.left, fit.top, fit.right, fit.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(8), 0, dp(16), 0);
        Button back = new Button(this, null, android.R.attr.borderlessButtonStyle);
        back.setText("Назад");
        back.setMinHeight(dp(48));
        back.setOnClickListener(v -> finish());
        header.addView(back);
        TextView title = label("Дайджест Hermes", 20, PanelColors.TEXT);
        title.setAccessibilityHeading(true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header, new LinearLayout.LayoutParams(-1, -2));

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(12), dp(20), dp(24));
        content.setFocusableInTouchMode(true);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        address = addField(content, "Адрес сервера (HTTPS)", "https://…",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, HermesDigestClient.MAX_ADDRESS);
        address.setText(prefs.getString("origin", ""));
        token = addField(content, "Токен доступа", "Введите токен",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, HermesDigestClient.MAX_TOKEN);
        token.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        TextView note = label("Запрос отправляется только по кнопке. Токен не сохраняется и очищается при уходе с экрана.",
                14, PanelColors.MUTED);
        note.setPadding(0, dp(8), 0, dp(8));
        content.addView(note);

        refresh = new Button(this);
        refresh.setText("Обновить");
        refresh.setMinimumHeight(dp(48));
        refresh.setOnClickListener(v -> refreshDigest());
        content.addView(refresh, new LinearLayout.LayoutParams(-1, -2));
        status = label(INITIAL, 15, PanelColors.MUTED);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setPadding(0, dp(12), 0, 0);
        content.addView(status);
        digest = label("", 16, PanelColors.TEXT);
        digest.setLinksClickable(false);
        digest.setAutoLinkMask(0);
        digest.setPadding(0, dp(12), 0, 0);
        digest.setVisibility(View.GONE);
        content.addView(digest);

        setContentView(root);
        content.requestFocus();
        root.requestApplyInsets();
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenOff, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenOff, filter);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
    }

    @Override protected void onPause() {
        resumed = false;
        conceal();
        super.onPause();
    }

    @Override protected void onStop() {
        unregisterReceiver(screenOff);
        super.onStop();
    }

    private boolean canRead() {
        KeyguardManager keyguard = getSystemService(KeyguardManager.class);
        PowerManager power = getSystemService(PowerManager.class);
        return resumed && !isFinishing() && keyguard != null && !keyguard.isKeyguardLocked()
                && !keyguard.isDeviceLocked() && power != null && power.isInteractive();
    }

    private void refreshDigest() {
        if (pending != null || !canRead()) return;
        clearDigest();
        String origin = HermesDigestClient.origin(address.getText().toString().trim());
        if (origin == null) {
            status.setText("Укажите HTTPS-адрес сервера без пути, параметров и пароля.");
            return;
        }
        String secret = token.getText().toString().trim();
        if (!HermesDigestClient.validToken(secret)) {
            status.setText("Введите токен доступа целиком, без пробелов.");
            return;
        }

        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(refresh.getWindowToken(), 0);
        prefs.edit().putString("origin", origin).apply();
        HermesDigestClient.Request request = new HermesDigestClient.Request();
        pending = request;
        setBusy(true);
        status.setText("Загружаем дайджест…");
        ui.postDelayed(timeout, HermesDigestClient.DEADLINE_MS);
        try {
            NETWORK.execute(() -> {
                HermesDigestClient.Result result = request.fetch(origin, secret);
                if (!request.isCancelled()) ui.post(() -> showResult(request, result));
            });
        } catch (RejectedExecutionException ignored) {
            stopRequest();
            status.setText("Предыдущий запрос ещё завершается. Попробуйте чуть позже.");
        }
    }

    private void showResult(HermesDigestClient.Request request, HermesDigestClient.Result result) {
        if (pending != request) return;
        pending = null;
        ui.removeCallbacks(timeout);
        setBusy(false);
        if (!canRead()) {
            conceal();
            return;
        }
        switch (result.status) {
            case OK:
                status.setText("Сформирован: " + result.generatedAt);
                digest.setText(result.text, TextView.BufferType.NORMAL);
                digest.setVisibility(View.VISIBLE);
                break;
            case EMPTY: status.setText("Дайджеста пока нет."); break;
            case AUTH: status.setText("Доступ отклонён. Проверьте токен."); break;
            case NETWORK: status.setText("Не удалось подключиться. Проверьте сеть и HTTPS-адрес."); break;
            case REDIRECT: status.setText("Сервер перенаправляет запрос. Укажите его прямой HTTPS-адрес."); break;
            case SERVER: status.setText("Ошибка ответа сервера. Попробуйте позже."); break;
            case INVALID: status.setText("Ответ сервера некорректен или слишком велик."); break;
        }
    }

    private void clearDigest() {
        digest.setText("");
        digest.setVisibility(View.GONE);
    }

    private void conceal() {
        stopRequest();
        clearDigest();
        token.getText().clear();
        status.setText(INITIAL);
    }

    private void stopRequest() {
        HermesDigestClient.Request request = pending;
        pending = null;
        ui.removeCallbacks(timeout);
        if (request != null) request.cancel();
        setBusy(false);
    }

    private void setBusy(boolean busy) {
        refresh.setEnabled(!busy);
        address.setEnabled(!busy);
        token.setEnabled(!busy);
    }

    private EditText addField(LinearLayout parent, String label, String hint, int inputType, int limit) {
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        field.setSaveEnabled(false);
        field.setSingleLine(true);
        field.setInputType(inputType);
        // Keep one extra character so an overlong input is rejected rather than sent truncated.
        field.setFilters(new InputFilter[] { new InputFilter.LengthFilter(limit + 1) });
        field.setTextColor(PanelColors.TEXT);
        field.setHintTextColor(PanelColors.MUTED);
        field.setHint(hint);
        field.setTextSize(16);
        TextView caption = label(label, 14, PanelColors.MUTED);
        caption.setLabelFor(field.getId());
        caption.setPadding(0, dp(8), 0, 0);
        parent.addView(caption);
        parent.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private TextView label(String value, int size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        return text;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
