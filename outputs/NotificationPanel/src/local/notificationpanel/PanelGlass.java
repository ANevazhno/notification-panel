package local.notificationpanel;

import android.graphics.drawable.GradientDrawable;

/** Tinted glass surfaces. Only backgrounds are translucent; text and controls stay opaque. */
final class PanelGlass {
    static final String TINT="panel_glass_tint", TRANSPARENCY="panel_glass_transparency";
    static final int DEFAULT_TINT=0, DEFAULT_TRANSPARENCY=1;
    private static final String[] TINT_LABELS={"Ледяной синий","Бирюзовый","Сиреневый","Графитовый"};
    private static final String[] TRANSPARENCY_LABELS={"Непрозрачная","Умеренная","Повышенная"};
    private static final int[][] PALETTES={
            {0x344c6c,0x101a2b,0x233d51,0x4b6986,0x283b53},
            {0x2d5255,0x102525,0x22463f,0x437474,0x263e40},
            {0x494065,0x21182f,0x3c2a52,0x65577f,0x382e4c},
            {0x3c4855,0x141b24,0x303943,0x526476,0x2c3542}
    };

    static int tint(int value){return value>=0&&value<PALETTES.length?value:DEFAULT_TINT;}
    static int transparency(int value){return value>=0&&value<TRANSPARENCY_LABELS.length?value:DEFAULT_TRANSPARENCY;}
    static String tintLabel(int value){return TINT_LABELS[tint(value)];}
    static String transparencyLabel(int value){return TRANSPARENCY_LABELS[transparency(value)];}
    static String[] tintChoices(){return TINT_LABELS.clone();}
    static String[] transparencyChoices(){return TRANSPARENCY_LABELS.clone();}

    static GradientDrawable backdrop(int tint,int transparency,int rim){
        int[] p=PALETTES[tint(tint)];
        int alpha=transparency==0?0xff:transparency==2?0xd4:0xe8;
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{withAlpha(p[0],alpha),withAlpha(p[1],alpha),withAlpha(p[2],alpha)});
        if(rim>0)d.setStroke(rim,0x38d6ebff);
        return d;
    }

    static GradientDrawable card(int tint,int radius,int rim){
        int[] p=PALETTES[tint(tint)];
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{withAlpha(p[3],0xde),withAlpha(p[4],0xe8)});
        d.setCornerRadius(radius);
        d.setStroke(rim,0x48d6ebff);
        return d;
    }

    static int stack(int tint,boolean back){
        int[] p=PALETTES[tint(tint)];
        return withAlpha(back?p[4]:p[3],back?0x9a:0xb8);
    }

    private static int withAlpha(int rgb,int alpha){return alpha<<24|rgb;}
}
