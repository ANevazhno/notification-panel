package local.notificationpanel;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Common navigation and controls for the update and portal screens. */
final class AuxiliaryUi {
    static final int ACCENT=0xff82e6d3;
    final Activity activity;
    AuxiliaryUi(Activity activity){this.activity=activity;}
    int dp(int value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    LinearLayout column(){
        LinearLayout result=new LinearLayout(activity);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }
    TextView text(String value,int sp,int color){
        TextView t=new TextView(activity);t.setText(value);t.setTextSize(sp);t.setTextColor(color);
        return t;
    }
    private RippleDrawable surface(int fill){
        GradientDrawable bg=new GradientDrawable();bg.setColor(fill);bg.setCornerRadius(dp(13));
        return new RippleDrawable(ColorStateList.valueOf(PanelColors.RIPPLE),bg,null);
    }
    Button button(String label,boolean primary,Runnable action){
        Button b=new Button(activity);b.setText(label);b.setAllCaps(false);b.setTextSize(16);
        b.setTextColor(primary?PanelColors.TEXT:ACCENT);b.setStateListAnimator(null);
        b.setMinimumHeight(dp(primary?56:48));b.setMinHeight(dp(primary?56:48));
        b.setBackground(surface(primary?0xff305551:Color.TRANSPARENT));b.setPadding(dp(12),dp(10),dp(12),dp(10));
        b.setOnClickListener(v->action.run());return b;
    }
    LinearLayout page(String title,int logo,Runnable back){
        activity.getWindow().setStatusBarColor(PanelColors.BACKGROUND);
        activity.getWindow().setNavigationBarColor(PanelColors.BACKGROUND);
        LinearLayout page=column();page.setBackgroundColor(PanelColors.BACKGROUND);
        page.setOnApplyWindowInsetsListener((v,i)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets edges=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(edges.left,edges.top,edges.right,edges.bottom);
            }else v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        LinearLayout nav=new LinearLayout(activity);nav.setGravity(Gravity.CENTER_VERTICAL);nav.setMinimumHeight(dp(56));
        nav.setPadding(dp(4),0,dp(16),0);
        ImageButton arrow=new ImageButton(activity);arrow.setContentDescription("Назад");
        arrow.setImageResource(R.drawable.ic_expand_more);arrow.setRotation(90);arrow.setColorFilter(PanelColors.ACCENT);
        arrow.setBackground(surface(Color.TRANSPARENT));arrow.setOnClickListener(v->back.run());
        nav.addView(arrow,new LinearLayout.LayoutParams(dp(48),dp(48)));
        if(logo!=0){
            ImageView image=new ImageView(activity);image.setImageResource(logo);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(28),dp(28));lp.rightMargin=dp(10);nav.addView(image,lp);
        }
        TextView heading=text(title,20,PanelColors.TEXT);heading.setAccessibilityHeading(true);
        heading.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        nav.addView(heading,new LinearLayout.LayoutParams(0,-2,1));page.addView(nav);
        return page;
    }
}
