package local.notificationpanel;

import static local.notificationpanel.ListenerState.Status.*;

public final class ListenerStateTest {
    static void expect(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        ListenerState status=new ListenerState();
        expect(status.check(false,true,1)==NO_ACCESS);
        expect(status.check(true,false,2)==DISCONNECTED);
        status.request(100);
        expect(status.check(true,false,101)==WAITING);
        expect(status.check(true,false,6099)==WAITING);
        expect(status.check(true,false,6100)==DISCONNECTED);
        status.request(6500);
        expect(status.check(true,true,6600)==CONNECTED);
        expect(status.check(true,false,6699)==DISCONNECTED);
        status.request(7000);
        expect(status.check(false,false,7100)==NO_ACCESS);
        expect(status.remaining(7200)==0);
        System.out.println("PASS ListenerState: permission, rebind, timeout, connection, revocation");
    }
}
