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
        for(int width:new int[]{360,390,412,480,800,1280}){
            expect(128,PanelPlacement.weatherWidth(width));
            expect(60,PanelPlacement.weatherIcon(width));
        }
        expect(108,PanelPlacement.weatherWidth(320));
        expect(50,PanelPlacement.weatherIcon(320));
        for(int width=280;width<=480;width++){
            int weather=PanelPlacement.weatherWidth(width),icon=PanelPlacement.weatherIcon(width);
            int clock=width-2*18-48-weather;
            if(clock<108||weather-icon-4<44||clock<width-2*18-2*48-80)
                throw new AssertionError("Insufficient space at "+width+" dp");
        }
        System.out.println("PASS PanelPlacement: tablet modes, narrow windows, header and weather sizing");
    }
}
