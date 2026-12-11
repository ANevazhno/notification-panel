package local.notificationpanel;

import java.util.Arrays;
import java.util.Collections;

public final class PendingSwipeTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        String a=new String("a"), b=new String("b"), replacement=new String("a");
        PendingSwipe<String> pending=new PendingSwipe<>();
        pending.add(Collections.singletonList(a),100);
        check(pending.update(Arrays.asList(a,b),101)==2100,"retain while awaiting callback");
        check(pending.contains(a)&&!pending.contains(b)&&!pending.contains(replacement),"exact instances only");
        pending.add(Collections.singletonList(b),150);
        check(pending.update(Arrays.asList(replacement,b),160)==2150,"acknowledgement leaves next timeout");
        check(!pending.contains(a)&&pending.contains(b),"replacement visible immediately");
        check(pending.update(Collections.singletonList(b),2150)==Long.MAX_VALUE&&!pending.contains(b),"restore unconfirmed dismissal");
        System.out.println("PASS PendingSwipe: acknowledgement, repost, timeout and independent swipes");
    }
}
