package local.notificationpanel;

/** Explicit user gesture only. The browser owns authentication and navigation. */
final class HermesWork {
    private static final String URL = "https://hermes.anselhome.ru/?ansel=work";
    private long nextTap;

    enum Result { IGNORED, OPENED, CLOSE_OVERLAY, UNAVAILABLE }
    interface Browser { void launch(String url); }

    Result open(boolean visible, boolean unlocked, boolean overlay, long elapsedMs, Browser browser) {
        if (!visible || !unlocked || elapsedMs < nextTap) return Result.IGNORED;
        try {
            browser.launch(URL);
        } catch (RuntimeException unavailable) {
            // Android may reject the intent even if the device has a default browser.
            return Result.UNAVAILABLE;
        }
        nextTap = elapsedMs + 1000;
        return overlay ? Result.CLOSE_OVERLAY : Result.OPENED;
    }
}
