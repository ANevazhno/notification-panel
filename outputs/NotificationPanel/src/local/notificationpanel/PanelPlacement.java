package local.notificationpanel;

/** Width policy for the panel, independent of resolution and screen density. */
final class PanelPlacement {
    static final String SETTING="tablet_panel_placement", LABEL="Шторка на планшете";
    static final int CENTER=0, LEFT=1, RIGHT=2, FULL=3;
    static final int COMPACT_WIDTH_DP=480;
    private static final int TABLET_MIN_DP=600;

    static int effective(int preference,int smallestWidthDp,int availableWidthDp){
        if(smallestWidthDp<TABLET_MIN_DP||availableWidthDp<TABLET_MIN_DP)return FULL;
        return preference>=CENTER&&preference<=FULL?preference:CENTER;
    }

    static String label(int placement){
        switch(placement){
            case LEFT:return "Слева";
            case RIGHT:return "Справа";
            case FULL:return "На весь экран";
            default:return "По центру";
        }
    }
}
