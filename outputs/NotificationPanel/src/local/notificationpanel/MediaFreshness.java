package local.notificationpanel;

/** A paused session is resumable for a short time, not an item of listening history. */
final class MediaFreshness {
    static final long PAUSE_LIMIT_MS=5*60_000L;

    /** Both times are in the elapsed-realtime clock domain. */
    static long pauseRemaining(long updatedAt,long now){
        if(updatedAt<=0||updatedAt>now)return 0;
        return Math.max(0,PAUSE_LIMIT_MS-(now-updatedAt));
    }
}
