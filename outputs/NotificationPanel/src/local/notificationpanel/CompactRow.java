package local.notificationpanel;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A notification row and its nested menu share a drag threshold, not a click target. */
final class CompactRow extends LinearLayout {
    private final CompactRowPolicy.Tap tap;
    CompactRow(Context context){
        super(context);
        setOrientation(VERTICAL);
        tap=new CompactRowPolicy.Tap(ViewConfiguration.get(context).getScaledTouchSlop());
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN)tap.begin(event.getRawX(),event.getRawY());
        else if(action!=MotionEvent.ACTION_CANCEL){
            // A right drag, diagonal scroll or aborted swipe must not open the chat.
            // Leave interception to the enclosing SwipeDismissLayout and ListView.
            if(!tap.active())return true;
            if(!tap.update(event.getRawX(),event.getRawY(),event.getPointerCount())){
                MotionEvent cancel=MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                try{super.dispatchTouchEvent(cancel);}finally{cancel.recycle();}
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    /** Measure after icon, time and menu have taken their space, including on tablets. */
    static final class Caption extends LinearLayout {
        private final TextView title,source;
        private final int gap;
        Caption(Context context,TextView title,TextView source,int gap){
            super(context);this.title=title;this.source=source;this.gap=gap;
            setGravity(android.view.Gravity.CENTER_VERTICAL);
            addView(title,new LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT));
            if(source!=null){
                LayoutParams params=new LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT);
                params.setMarginStart(gap);addView(source,params);
            }
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            if(source!=null){
                float a=android.text.Layout.getDesiredWidth(title.getText(),title.getPaint());
                float b=android.text.Layout.getDesiredWidth(source.getText(),source.getPaint());
                boolean show=MeasureSpec.getMode(widthSpec)==MeasureSpec.UNSPECIFIED
                        ||CompactRowPolicy.fits(MeasureSpec.getSize(widthSpec),a,b,gap);
                source.setVisibility(show?VISIBLE:GONE);
            }
            super.onMeasure(widthSpec,heightSpec);
        }
    }
}
