package local.notificationpanel;

public final class MediaFreshnessTest {
    private static void expect(long expected,long actual){
        if(expected!=actual)throw new AssertionError("Expected "+expected+", got "+actual);
    }

    public static void main(String[] args){
        long pausedAt=10_000L, fiveMinutes=300_000L;
        expect(fiveMinutes,MediaFreshness.pauseRemaining(pausedAt,pausedAt));
        expect(1,MediaFreshness.pauseRemaining(pausedAt,pausedAt+fiveMinutes-1));
        expect(0,MediaFreshness.pauseRemaining(pausedAt,pausedAt+fiveMinutes));
        expect(0,MediaFreshness.pauseRemaining(pausedAt,pausedAt+2*60*60_000L));
        expect(0,MediaFreshness.pauseRemaining(0,pausedAt));
        expect(0,MediaFreshness.pauseRemaining(-1,pausedAt));
        expect(0,MediaFreshness.pauseRemaining(pausedAt+1,pausedAt));
        System.out.println("PASS MediaFreshness: recent, expired, unknown and invalid pause timestamps");
    }
}
