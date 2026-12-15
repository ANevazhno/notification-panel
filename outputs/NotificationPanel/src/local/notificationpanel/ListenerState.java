package local.notificationpanel;

/** A successful rebind request is not evidence that the listener has connected. */
final class ListenerState {
    enum Status { NO_ACCESS, CONNECTED, WAITING, DISCONNECTED }
    private static final long WAIT_MS=6000L;
    private long deadline;
    void request(long now){deadline=now+WAIT_MS;}
    void reset(){deadline=0;}
    long remaining(long now){return Math.max(0,deadline-now);}
    Status check(boolean allowed,boolean connected,long now){
        if(!allowed||connected){reset();return allowed?Status.CONNECTED:Status.NO_ACCESS;}
        return remaining(now)>0?Status.WAITING:Status.DISCONNECTED;
    }
}
