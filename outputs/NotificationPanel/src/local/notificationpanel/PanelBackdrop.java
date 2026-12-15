package local.notificationpanel;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.*;
import java.util.function.Consumer;

/** Compositor blur of the underlying window; no screenshots or bitmap copies. */
final class PanelBackdrop {
    private final Activity activity;
    private final View surface;
    private final Consumer<Boolean> listener=this::apply;
    private boolean registered,compact,blurAvailable;
    private int tint=PanelGlass.DEFAULT_TINT,transparency=PanelGlass.DEFAULT_TRANSPARENCY;
    PanelBackdrop(Activity activity,View surface){this.activity=activity;this.surface=surface;}
    void attach(){
        if(Build.VERSION.SDK_INT<31){apply(false);return;}
        WindowManager manager=activity.getWindowManager();
        try{manager.addCrossWindowBlurEnabledListener(activity.getMainExecutor(),listener);registered=true;apply(manager.isCrossWindowBlurEnabled());}
        catch(RuntimeException unavailable){apply(false);}
    }
    void setAppearance(boolean compact,int tint,int transparency){
        if(this.compact==compact&&this.tint==tint&&this.transparency==transparency)return;
        this.compact=compact;this.tint=tint;this.transparency=transparency;apply(blurAvailable);
    }
    private void apply(boolean available){
        blurAvailable=available;
        if(activity.isDestroyed())return;
        // Blur-behind affects the whole window, including the area outside a narrow panel.
        boolean enabled=available&&!compact&&PanelGlass.translucentBackdrop(tint,transparency);
        Window window=activity.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        if(Build.VERSION.SDK_INT>=31){
            WindowManager.LayoutParams params=window.getAttributes();
            if(enabled)params.flags|=WindowManager.LayoutParams.FLAG_BLUR_BEHIND;else params.flags&=~WindowManager.LayoutParams.FLAG_BLUR_BEHIND;
            params.setBlurBehindRadius(enabled?120:0);window.setAttributes(params);
        }
        int rim=compact?Math.max(1,Math.round(surface.getResources().getDisplayMetrics().density)):0;
        surface.setBackground(PanelGlass.backdrop(tint,transparency,rim));
        window.setStatusBarColor(Color.TRANSPARENT);window.setNavigationBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29){window.setStatusBarContrastEnforced(false);window.setNavigationBarContrastEnforced(false);}
    }
    void detach(){if(Build.VERSION.SDK_INT>=31&&registered){activity.getWindowManager().removeCrossWindowBlurEnabledListener(listener);registered=false;}}
}
