package local.notificationpanel;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;

/** Main-thread state shared by the regular and overlay panels. No scheduled requests. */
final class HermesCard extends LinearLayout {
    static final String ENABLED = "enabled", ADDRESS = "origin";
    private static final String SUCCESS = "last_success", COUNTS = "counts", FAILED = "failed",
            RESTORED = "restored", REVISION = "revision";
    private static long pending = -1;
    private final SharedPreferences prefs;
    private final TextView title, status, counts;
    private final Button refresh;
    private boolean visiblePanel;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener =
            (settings, key) -> update(visiblePanel);

    static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("hermes_card", Context.MODE_PRIVATE);
    }

    static void configure(SharedPreferences prefs, boolean enabled, String address) {
        String origin = HermesStatus.origin(address);
        if (enabled && origin == null) throw new IllegalArgumentException();
        if (enabled == prefs.getBoolean(ENABLED, false) && prefs.getString(ADDRESS, "").equals(origin)) return;
        // A late response cannot restore data after disable or a change A -> B -> A.
        long next = prefs.getLong(REVISION, 0) + 1;
        prefs.edit().clear().putLong(REVISION, next).putBoolean(ENABLED, enabled)
                .putString(ADDRESS, origin == null ? "" : origin).apply();
    }

    HermesCard(Context context, Button button) {
        super(context);
        prefs = settings(context);
        setVisibility(GONE);
        setOrientation(VERTICAL);
        setPadding(dp(14), dp(8), dp(10), dp(10));
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(VERTICAL);
        title = PanelDialog.label(context, "Гермес", 16, PanelColors.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setAccessibilityHeading(true);
        labels.addView(title);
        status = PanelDialog.label(context, "", 13, PanelColors.MUTED);
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        labels.addView(status);
        row.addView(labels, new LayoutParams(0, -2, 1));
        refresh = button;
        refresh.setContentDescription("Обновить статус Гермеса");
        row.addView(refresh, new LayoutParams(-2, -2));
        addView(row, new LayoutParams(-1, -2));
        counts = PanelDialog.label(context, "", 13, PanelColors.BODY);
        counts.setPadding(0, dp(4), 0, 0);
        addView(counts, new LayoutParams(-1, -2));
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        prefs.registerOnSharedPreferenceChangeListener(listener);
        update(visiblePanel);
    }

    @Override protected void onDetachedFromWindow() {
        prefs.unregisterOnSharedPreferenceChangeListener(listener);
        super.onDetachedFromWindow();
    }

    private boolean allowed() {
        if (!visiblePanel || !prefs.getBoolean(ENABLED, false)) return false;
        KeyguardManager guard = getContext().getSystemService(KeyguardManager.class);
        return guard != null && !guard.isDeviceLocked();
    }

    void update(boolean visible) {
        visiblePanel = visible;
        if (!allowed()) { setVisibility(GONE); return; }
        setVisibility(VISIBLE);
        long now = System.currentTimeMillis(), last = prefs.getLong(SUCCESS, 0);
        boolean failed = prefs.getBoolean(FAILED, false);
        boolean loading = pending == prefs.getLong(REVISION, 0);
        refresh.setEnabled(!loading);
        refresh.setAlpha(loading ? .55f : 1f);
        String time = last == 0 ? "" : new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())
                .format(new Date(last));
        title.setText(last == 0 ? "Гермес" : "Гермес  ·  " + time);
        title.setContentDescription(last == 0 ? "Гермес" : "Гермес. Последняя успешная проверка " + time);
        status.setText(HermesStatus.label(last, now, failed, prefs.getBoolean(RESTORED, false), loading));
        status.setTextColor(failed || HermesStatus.stale(last, now, false) ? 0xffffd6a5 :
                last == 0 || loading ? PanelColors.MUTED : 0xff93e6ce);
        counts.setVisibility(last == 0 ? GONE : VISIBLE);
        counts.setText(prefs.getString(COUNTS, ""));
    }

    void request() {
        if (!allowed()) return;
        long revision = begin(prefs);
        if (revision < 0) return;
        update(true);
        start(prefs, revision, prefs.getString(ADDRESS, ""));
    }

    static long begin(SharedPreferences prefs) {
        long revision = prefs.getLong(REVISION, 0);
        if (!prefs.getBoolean(ENABLED, false) || pending == revision) return -1;
        pending = revision;
        return revision;
    }

    static void complete(SharedPreferences prefs, long revision, String summary, long now) {
        if (revision < 0 || pending != revision) return;
        pending = -1;
        if (!prefs.getBoolean(ENABLED, false) || prefs.getLong(REVISION, 0) != revision) return;
        boolean restored = summary != null && prefs.getBoolean(FAILED, false);
        SharedPreferences.Editor edit = prefs.edit().putBoolean(FAILED, summary == null)
                .putBoolean(RESTORED, restored);
        if (summary != null) edit.putString(COUNTS, summary).putLong(SUCCESS, now);
        // Repeated failures must also release the button in every visible panel.
        edit.putLong("attempt", prefs.getLong("attempt", 0) + 1).apply();
    }

    // Only application preferences and the request identity survive closing the panel.
    private static void start(SharedPreferences prefs, long revision, String origin) {
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String result;
            try {
                result = HermesStatus.fetch(origin, url -> (HttpsURLConnection) url.openConnection());
            } catch (Exception | StackOverflowError badResponse) {
                result = null;
            }
            String summary = result;
            main.post(() -> complete(prefs, revision, summary, System.currentTimeMillis()));
        }, "HermesStatus").start();
    }
}
