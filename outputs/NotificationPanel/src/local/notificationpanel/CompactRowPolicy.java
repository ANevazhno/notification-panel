package local.notificationpanel;

/** Pure layout and tap rules for expanded notifications. */
final class CompactRowPolicy {
    private CompactRowPolicy(){}
    static boolean fits(int available,float title,float source,int gap){
        return Math.ceil(title)+Math.ceil(source)+gap<=available;
    }
    static final class Tap {
        private final float slopSquared;
        private float startX,startY;
        private boolean active;
        Tap(int slop){slopSquared=(float)slop*slop;}
        void begin(float x,float y){startX=x;startY=y;active=true;}
        boolean active(){return active;}
        boolean update(float x,float y,int pointers){
            float dx=x-startX,dy=y-startY;
            active=active&&pointers==1&&dx*dx+dy*dy<=slopSquared;
            return active;
        }
    }
}
