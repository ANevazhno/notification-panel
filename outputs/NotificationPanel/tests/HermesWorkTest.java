package local.notificationpanel;

import java.util.ArrayList;
import java.util.List;
import static local.notificationpanel.HermesWork.Result.*;

public final class HermesWorkTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Unexpected work shortcut behaviour");
    }

    public static void main(String[] args) {
        HermesWork work = new HermesWork();
        List<String> opened = new ArrayList<>();
        check(work.open(false,true,false,0,opened::add)==IGNORED);
        check(work.open(true,false,true,0,opened::add)==IGNORED);
        check(opened.isEmpty());
        check(work.open(true,true,true,10,url->{throw new SecurityException();})==UNAVAILABLE);
        check(work.open(true,true,false,11,url->{throw new RuntimeException();})==UNAVAILABLE);
        check(work.open(true,true,false,12,opened::add)==OPENED);
        check(work.open(true,true,false,13,opened::add)==IGNORED);
        check(work.open(true,true,true,1011,opened::add)==IGNORED);
        check(opened.size()==1);
        check(work.open(true,true,true,1012,opened::add)==CLOSE_OVERLAY);
        check(opened.size()==2);
        for (String url:opened) check(url.equals("https://hermes.anselhome.ru/?ansel=work"));
        System.out.println("PASS HermesWork: exact URL, visibility, lock, failure, retry, repeated tap, overlay");
    }
}
