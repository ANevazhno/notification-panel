package local.notificationpanel;

public final class CompactRowPolicyTest {
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);}
    public static void main(String[] args){
        check(CompactRowPolicy.fits(150,90,52,8),"exact fit");
        check(!CompactRowPolicy.fits(150,90.01f,52,8),"do not clip the label");
        check(!CompactRowPolicy.fits(126,135,40,8),"keep long title over secondary label");
        check(CompactRowPolicy.fits(360,135,40,8),"restore label when wider");
        CompactRowPolicy.Tap tap=new CompactRowPolicy.Tap(8);
        tap.begin(100,300);check(tap.update(103,304,1)&&tap.update(100,302,1),"tap with jitter");
        for(int[] d:new int[][]{{12,0},{-12,0},{0,14},{6,-6},{-90,1}}){
            tap.begin(100,300);check(!tap.update(100+d[0],300+d[1],1),"drag must not open");
            check(!tap.active()&&!tap.update(100,300,1),"returning to origin cannot open");
        }
        tap.begin(1,1);check(!tap.update(1,1,2),"second pointer cancels");
        tap.begin(1,1);check(tap.update(1,1,1),"fresh tap after cancellation");
        System.out.println("PASS CompactRowPolicy: label fit, narrow/large type, taps, drag cancellation and multitouch");
    }
}
