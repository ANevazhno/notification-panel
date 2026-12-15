package local.notificationpanel;

public final class PanelGlassTest {
    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }

    private static double linear(int value){
        double v=value/255.0;
        return v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4);
    }

    public static void main(String[] args){
        int clear=PanelGlass.COLORLESS;
        check(clear==4&&PanelGlass.tint(clear)==clear,"new tint uses a stable, appended setting value");
        check("Без цвета".equals(PanelGlass.tintLabel(clear)),"clear tint label");
        check(PanelGlass.tint(-1)==PanelGlass.DEFAULT_TINT&&PanelGlass.tint(5)==PanelGlass.DEFAULT_TINT,"invalid tint falls back to default");
        for(int transparency=0;transparency<3;transparency++){
            check(PanelGlass.backdrop(clear,transparency,0)==null,"full-width clear glass has no fill");
            check(PanelGlass.backdrop(clear,transparency,1)==null,"compact clear glass has no fill or rim");
            check(PanelGlass.translucentBackdrop(clear,transparency),"clear tint overrides saved opacity");
        }
        int[] oldTop={0xde4b6986,0xde437474,0xde65577f,0xde526476};
        for(int tint=0;tint<oldTop.length;tint++){
            check(PanelGlass.tint(tint)==tint&&PanelGlass.cardColors(tint)[0]==oldTop[tint],"existing tint ID and color preserved");
            check(!PanelGlass.translucentBackdrop(tint,0)&&PanelGlass.translucentBackdrop(tint,1)&&PanelGlass.translucentBackdrop(tint,2),"existing opacity settings unchanged");
        }
        double mutedLuminance=.2126*linear(0xba)+.7152*linear(0xca)+.0722*linear(0xdb);
        for(int stop:PanelGlass.cardColors(clear)){
            int shade=stop&255,alpha=stop>>>24;
            check((stop>>>16&255)==shade&&(stop>>>8&255)==shade,"card is neutral gray");
            int worstCaseBackground=(shade*alpha+255*(255-alpha)+127)/255;
            double contrast=(mutedLuminance+.05)/(linear(worstCaseBackground)+.05);
            check(contrast>=4.5,"muted text remains readable on cards over white");
        }
        System.out.println("PASS PanelGlass: stable tint IDs, clear backdrop and card contrast");
    }
}
