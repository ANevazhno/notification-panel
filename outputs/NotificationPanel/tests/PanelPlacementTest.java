package local.notificationpanel;

public final class PanelPlacementTest {
    private static void expect(int expected,int actual){
        if(expected!=actual)throw new AssertionError("Expected "+expected+", got "+actual);
    }

    public static void main(String[] args){
        expect(PanelPlacement.CENTER,PanelPlacement.effective(PanelPlacement.CENTER,600,600));
        expect(PanelPlacement.LEFT,PanelPlacement.effective(PanelPlacement.LEFT,800,1280));
        expect(PanelPlacement.RIGHT,PanelPlacement.effective(PanelPlacement.RIGHT,800,1280));
        expect(PanelPlacement.FULL,PanelPlacement.effective(PanelPlacement.FULL,800,1280));
        expect(PanelPlacement.FULL,PanelPlacement.effective(PanelPlacement.LEFT,800,599));
        expect(PanelPlacement.FULL,PanelPlacement.effective(PanelPlacement.RIGHT,400,850));
        expect(PanelPlacement.CENTER,PanelPlacement.effective(-1,720,900));
        System.out.println("PASS PanelPlacement: tablet modes, narrow windows and landscape phones");
    }
}
