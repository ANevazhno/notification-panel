package local.notificationpanel;

import android.graphics.drawable.GradientDrawable;

/** Tinted glass surfaces. Only backgrounds are translucent; text and controls stay opaque. */
final class PanelGlass {
    static final String TINT="panel_glass_tint", TRANSPARENCY="panel_glass_transparency";
    static final int DEFAULT_TINT=0, DEFAULT_TRANSPARENCY=1;
    static final int COLORLESS=4;
    private static final String[] TINT_LABELS={"Ледяной синий","Бирюзовый","Сиреневый","Графитовый","Без цвета"};
    private static final String[] TRANSPARENCY_LABELS={"Непрозрачная","Умеренная","Повышенная"};
    private static final int[][] PALETTES={
            // Three backdrop stops, stack highlight, card shadow, card highlight.
            {0x344c6c,0x101a2b,0x233d51,0x4b6986,0x283b53,0x304a64},
            {0x2d5255,0x102525,0x22463f,0x437474,0x263e40,0x2e5050},
            {0x494065,0x21182f,0x3c2a52,0x65577f,0x382e4c,0x4f4365},
            {0x3c4855,0x141b24,0x303943,0x526476,0x2c3542,0x3d4a57}
    };

    static int tint(int value){return value>=0&&value<TINT_LABELS.length?value:DEFAULT_TINT;}
    static int transparency(int value){return value>=0&&value<TRANSPARENCY_LABELS.length?value:DEFAULT_TRANSPARENCY;}
    static String tintLabel(int value){return TINT_LABELS[tint(value)];}
    static String transparencyLabel(int value){return TRANSPARENCY_LABELS[transparency(value)];}
    static String[] tintChoices(){return TINT_LABELS.clone();}
    static String[] transparencyChoices(){return TRANSPARENCY_LABELS.clone();}

    static boolean colorless(int tint){return tint==COLORLESS;}
    static boolean translucentBackdrop(int tint,int transparency){return colorless(tint)||transparency!=0;}

    static int[] backdropColors(int tint,int transparency){
        if(colorless(tint))return null;
        int[] p=PALETTES[tint(tint)];
        int alpha=transparency==0?0xff:transparency==2?0xa1:0xb5;
        return new int[]{withAlpha(p[0],alpha),withAlpha(p[1],alpha),withAlpha(p[2],alpha)};
    }

    static GradientDrawable backdrop(int tint,int transparency,int rim){
        int[] colors=backdropColors(tint,transparency);
        if(colors==null)return null; // No fill or rim, even without compositor blur.
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);
        if(rim>0)d.setStroke(rim,0x38d6ebff);
        return d;
    }

    static int[] cardColors(int tint){
        // Clear glass has no panel-wide scrim; keep local surfaces dark even over white wallpaper.
        if(colorless(tint))return new int[]{0xf0343434,0xf6252525};
        int[] p=PALETTES[tint(tint)];
        // Keep even the light end readable over white; the stack can stay brighter.
        return new int[]{withAlpha(p[5],0xf4),withAlpha(p[4],0xe8)};
    }

    static GradientDrawable card(int tint,int radius,int rim){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,cardColors(tint));
        d.setCornerRadius(radius);
        d.setStroke(rim,colorless(tint)?0x48ffffff:0x48d6ebff);
        return d;
    }

    static int stack(int tint,boolean back){
        if(colorless(tint))return back?0x9a252525:0xb8343434;
        int[] p=PALETTES[tint(tint)];
        return withAlpha(back?p[4]:p[3],back?0x9a:0xb8);
    }

    private static int withAlpha(int rgb,int alpha){return alpha<<24|rgb;}
}
