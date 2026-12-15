package local.notificationpanel;

import android.animation.ValueAnimator;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;

/** Decorative weather glyph. The parent supplies the condition and accessible description. */
final class WeatherIcon extends View {
    private static final float TAU = (float) (Math.PI * 2);
    private static final float[] LANES = { -15f, 0f, 15f };
    private static final float[] OFFSETS = { .30f, .73f, .44f };
    private static final Shader.TileMode CLAMP = Shader.TileMode.CLAMP;

    // Geometry is in a 64 x 64 viewport. All paths and gradients are built once.
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cloud = new Path(), moon = new Path(), bolt = new Path();
    private final Path star = new Path(), flake = new Path();
    private final Shader ice = new LinearGradient(-7, -16, 3, 15,
            new int[]{0xfff9ffff, 0xffc7eafa, 0xff83b9e8}, null, CLAMP);
    private final Shader dusk = new LinearGradient(-7, -16, 3, 15,
            new int[]{0xffe6f4ff, 0xffadcaf0, 0xff7992cc}, null, CLAMP);
    private final Shader rim = new LinearGradient(0, -16, 0, 14,
            0xe6ffffff, 0x408ec9ff, CLAMP);
    private final Shader sun = new RadialGradient(-4, -5, 19,
            new int[]{0xfffff8c3, 0xffffcd65, 0xffff9949}, null, CLAMP);
    private final Shader crescent = new LinearGradient(-10, -15, 5, 18,
            0xfffcffff, 0xffa4caff, CLAMP);
    private final Shader lightning = new LinearGradient(0, 33, 0, 59,
            0xfffff6a4, 0xffffad45, CLAMP);
    private final Shader water = new LinearGradient(0, -4, 0, 4,
            0xffb5f7ff, 0xff56bfff, CLAMP);

    private WeatherState.Sky sky = WeatherState.Sky.UNKNOWN;
    private final PowerManager power;
    private boolean night, requested, attached, visible, running, pending;
    private boolean listeningPower, listeningScale;
    private long start;

    WeatherIcon(Context context) {
        super(context);
        power = context.getSystemService(PowerManager.class);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);

        cloud.moveTo(-14, 14);
        cloud.cubicTo(-29, 14, -30, -6, -16, -7);
        cloud.cubicTo(-11, -22, 10, -20, 13, -7);
        cloud.cubicTo(28, -9, 31, 14, 15, 14);
        cloud.close();

        moon.moveTo(2, -19);
        moon.cubicTo(-11, -19, -20, -10, -20, 1);
        moon.cubicTo(-20, 22, 9, 29, 19, 7);
        moon.cubicTo(2, 13, -8, -5, 2, -19);
        moon.close();

        star.moveTo(0, -1);
        star.quadTo(.14f, -.14f, .85f, 0);
        star.quadTo(.14f, .14f, 0, 1);
        star.quadTo(-.14f, .14f, -.85f, 0);
        star.quadTo(-.14f, -.14f, 0, -1);
        star.close();
        flake.moveTo(0, -4.5f); flake.lineTo(0, 4.5f);
        flake.moveTo(-3.9f, -2.25f); flake.lineTo(3.9f, 2.25f);
        flake.moveTo(-3.9f, 2.25f); flake.lineTo(3.9f, -2.25f);

        bolt.moveTo(32, 32); bolt.lineTo(43, 32);
        bolt.lineTo(35, 43); bolt.lineTo(42, 43);
        bolt.lineTo(25, 60); bolt.lineTo(30, 47);
        bolt.lineTo(23, 47); bolt.close();
    }

    void show(WeatherState.Sky sky, boolean night, boolean animate) {
        if (sky == null) sky = WeatherState.Sky.UNKNOWN;
        if (this.sky == sky && this.night == night && requested == animate) return;
        this.sky = sky;
        this.night = night;
        requested = animate;
        updateMotion();
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int side = Math.round(38 * getResources().getDisplayMetrics().density);
        int w = Math.max(getSuggestedMinimumWidth(), side + getPaddingLeft() + getPaddingRight());
        int h = Math.max(getSuggestedMinimumHeight(), side + getPaddingTop() + getPaddingBottom());
        setMeasuredDimension(resolveSize(w, widthSpec), resolveSize(h, heightSpec));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        visible = isShown() && getWindowVisibility() == VISIBLE;
        updateMotion();
    }

    @Override protected void onDetachedFromWindow() {
        attached = false;
        updateMotion();
        super.onDetachedFromWindow();
    }

    @Override public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        visible = isVisible;
        if (attached) updateMotion();
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (attached) updateMotion();
    }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (attached) updateMotion();
    }

    private final BroadcastReceiver powerChange = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { updateMotion(); }
    };
    private final ContentObserver scaleChange = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { updateMotion(); }
    };
    private final Runnable frame = () -> {
        pending = false;
        if (!running) return;
        if (!ValueAnimator.areAnimatorsEnabled()) updateMotion();
        else invalidate();
    };

    private void updateMotion() {
        boolean active = requested && sky != WeatherState.Sky.UNKNOWN && attached && visible
                && isEnabled() && hasWindowFocus() && getWindowVisibility() == VISIBLE;
        Context context = getContext();
        if (active && !listeningPower) {
            IntentFilter filter = new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
            try {
                if (Build.VERSION.SDK_INT >= 33)
                    context.registerReceiver(powerChange, filter, Context.RECEIVER_NOT_EXPORTED);
                else context.registerReceiver(powerChange, filter);
                listeningPower = true;
            } catch (RuntimeException unavailable) { /* Keep the still frame on limited ROMs. */ }
        } else if (!active && listeningPower) {
            context.unregisterReceiver(powerChange);
            listeningPower = false;
        }
        if (active && !listeningScale) {
            try {
                context.getContentResolver().registerContentObserver(Settings.Global.getUriFor(
                        Settings.Global.ANIMATOR_DURATION_SCALE), false, scaleChange);
                listeningScale = true;
            } catch (RuntimeException unavailable) { /* Frame callback checks animator state too. */ }
        } else if (!active && listeningScale) {
            context.getContentResolver().unregisterContentObserver(scaleChange);
            listeningScale = false;
        }
        boolean run = active && listeningPower && power != null && !power.isPowerSaveMode()
                && ValueAnimator.areAnimatorsEnabled();
        if (run == running) return;
        running = run;
        if (run) start = SystemClock.uptimeMillis();
        else if (pending) {
            removeCallbacks(frame);
            pending = false;
        }
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (sky == WeatherState.Sky.UNKNOWN) return;
        int w = getWidth() - getPaddingLeft() - getPaddingRight();
        int h = getHeight() - getPaddingTop() - getPaddingBottom();
        float scale = Math.min(w, h) / 64f;
        if (scale <= 0) return;
        int save = canvas.save();
        canvas.translate(getPaddingLeft() + (w - 64 * scale) / 2,
                getPaddingTop() + (h - 64 * scale) / 2);
        canvas.scale(scale, scale);
        canvas.clipRect(0, 0, 64, 64);
        long ms = running ? SystemClock.uptimeMillis() - start : 0;
        float drift = wave(ms, 6400);
        float lift = wave(ms, 4800);
        switch (sky) {
            case CLEAR:
                celestial(canvas, 32, 32, 1, ms, lift);
                break;
            case PARTLY:
                celestial(canvas, 42, 21, .70f, ms, lift);
                drawCloud(canvas, 28 + drift * 1.7f, 39, .92f, false);
                break;
            case CLOUD:
                drawCloud(canvas, 41 - drift, 23, .72f, true);
                drawCloud(canvas, 29 + drift * 1.5f, 37, .98f, false);
                break;
            case FOG:
                drawCloud(canvas, 32 + drift, 24, .90f, false);
                stroke(0xffccecff, 3.2f);
                canvas.drawLine(9 + drift * 3, 44, 49 + drift * 3, 44, line);
                stroke(0xd4a9d8fa, 3.2f);
                canvas.drawLine(18 - lift * 4, 52, 55 - lift * 4, 52, line);
                break;
            case STORM:
            case RAIN:
            case SNOW:
                drawCloud(canvas, 32 + drift * 1.3f, 23, 1, false);
                precipitation(canvas, ms);
                if (sky == WeatherState.Sky.STORM) {
                    stroke(0x80506b8d, 2.8f);
                    canvas.drawPath(bolt, line);
                    fill.setShader(lightning);
                    canvas.drawPath(bolt, fill);
                }
                break;
            default: break;
        }
        canvas.restoreToCount(save);
        // Request just one future redraw. A clipped/offscreen view won't keep posting frames.
        if (running && !pending) {
            boolean falling = sky == WeatherState.Sky.RAIN || sky == WeatherState.Sky.SNOW
                    || sky == WeatherState.Sky.STORM;
            pending = postDelayed(frame, falling ? 50 : 100);
        }
    }

    private static float wave(long ms, int period) {
        return (float) Math.sin((ms % period) * TAU / period);
    }

    private void stroke(int color, float width) {
        line.setShader(null);
        line.setColor(color);
        line.setStrokeWidth(width);
    }

    private void drawCloud(Canvas canvas, float x, float y, float size, boolean behind) {
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(size, size);
        fill.setShader(behind || night ? dusk : ice);
        fill.setAlpha(behind ? 160 : 255);
        canvas.drawPath(cloud, fill);
        fill.setAlpha(255);
        line.setShader(rim);
        line.setAlpha(behind ? 110 : 255);
        line.setStrokeWidth(1.6f);
        canvas.drawPath(cloud, line);
        canvas.restoreToCount(save);
    }

    private void celestial(Canvas canvas, float x, float y, float size, long ms, float lift) {
        int save = canvas.save();
        canvas.translate(x, y + lift * .9f);
        canvas.scale(size, size);
        if (night) {
            fill.setShader(crescent);
            canvas.drawPath(moon, fill);
            stroke(0xbde9f7ff, 1.4f);
            canvas.drawPath(moon, line);
            fill.setShader(null);
            fill.setColor(0xffe8faff);
            sparkle(canvas, 12, -12, 6 + lift * .8f);
            sparkle(canvas, 22, -2, 3.2f - lift * .45f);
        } else {
            fill.setShader(sun);
            canvas.drawCircle(0, 0, 15, fill);
            stroke(0xffffe9a7, 1.5f);
            canvas.drawCircle(0, 0, 15, line);
            stroke(0xffffd477, 3.8f);
            canvas.rotate((ms % 9000) * (45f / 9000));
            for (int i = 0; i < 8; i++) {
                canvas.drawLine(0, -21, 0, -26, line);
                canvas.rotate(45);
            }
        }
        canvas.restoreToCount(save);
    }

    private void sparkle(Canvas canvas, float x, float y, float size) {
        int save = canvas.save();
        canvas.translate(x, y);
        canvas.scale(size, size);
        canvas.drawPath(star, fill);
        canvas.restoreToCount(save);
    }

    private void precipitation(Canvas canvas, long ms) {
        boolean snow = sky == WeatherState.Sky.SNOW;
        boolean storm = sky == WeatherState.Sky.STORM;
        int period = snow ? 2450 : 1320;
        stroke(0xffe2f8ff, snow ? 2.2f : 3.8f);
        if (!snow) line.setShader(water);
        for (int i = 0; i < LANES.length; i++) {
            if (storm && i == 1) continue;
            float t = ((ms % period) / (float) period + OFFSETS[i]) % 1f;
            float x = 32 + LANES[i] * (storm ? 1.14f : 1f);
            x += snow ? (float) Math.sin(TAU * t + i) * 1.9f : 2.5f - 5f * t;
            line.setAlpha(Math.round(255 * Math.min(1f, 6f * Math.min(t, 1f - t))));
            int save = canvas.save();
            canvas.translate(x, 41 + t * 17);
            if (snow) {
                canvas.rotate(t * 60 + i * 19);
                canvas.drawPath(flake, line);
            } else canvas.drawLine(1.3f, -3.4f, -1.3f, 3.4f, line);
            canvas.restoreToCount(save);
        }
    }
}
