package local.notificationpanel;

import android.graphics.drawable.GradientDrawable;

/** Tinted glass surfaces. Only backgrounds are translucent; text and controls stay opaque. */
final class PanelGlass {
    static final String TINT="panel_glass_tint", TRANSPARENCY="panel_glass_transparency";
    static final int DEFAULT_TINT=0, DEFAULT_TRANSPARENCY=1;
    static final int CLEAR=4, FULLY_TRANSPARENT=3;
    private static final String CLEAR_LEVEL="panel_glass_clear_transparency";
    private static final String[] TINT_LABELS={"Ледяной синий","Бирюзовый","Сиреневый","Графитовый","Прозрачный"};
    private static final String[] TRANSPARENCY_LABELS={"Непрозрачная","Умеренная","Повышенная","Полная"};
    private static final int[][] PALETTES={
            // Three backdrop stops, stack highlight, card shadow, card highlight.
            {0x344c6c,0x101a2b,0x233d51,0x4b6986,0x283b53,0x304a64},
            {0x2d5255,0x102525,0x22463f,0x437474,0x263e40,0x2e5050},
            {0x494065,0x21182f,0x3c2a52,0x65577f,0x382e4c,0x4f4365},
            {0x3c4855,0x141b24,0x303943,0x526476,0x2c3542,0x3d4a57},
            {0x484848,0x1b1b1b,0x393939,0x343434,0x252525,0x343434}
    };

    static int tint(int value){return value>=0&&value<TINT_LABELS.length?value:DEFAULT_TINT;}
    static boolean clear(int tint){return tint==CLEAR;}
    static String levelKey(int tint){return clear(tint)?CLEAR_LEVEL:TRANSPARENCY;}
    static int transparency(int tint,int value){
        return value>=0&&value<=(clear(tint)?FULLY_TRANSPARENT:2)?value:DEFAULT_TRANSPARENCY;
    }
    static int savedTransparency(android.content.SharedPreferences prefs,int tint){
        // Inherit the existing shared level until the user adjusts clear glass independently.
        int shared=transparency(DEFAULT_TINT,prefs.getInt(TRANSPARENCY,DEFAULT_TRANSPARENCY));
        return clear(tint)?transparency(tint,prefs.getInt(CLEAR_LEVEL,shared)):shared;
    }
    static String tintLabel(int value){return TINT_LABELS[tint(value)];}
    static String transparencyLabel(int value){return TRANSPARENCY_LABELS[transparency(CLEAR,value)];}
    static String[] tintChoices(){return TINT_LABELS.clone();}
    static String[] transparencyChoices(int tint){return java.util.Arrays.copyOf(TRANSPARENCY_LABELS,clear(tint)?4:3);}

    static boolean translucentBackdrop(int tint,int transparency){return transparency(tint,transparency)!=0;}

    static int[] backdropColors(int tint,int transparency){
        if(clear(tint)&&transparency==FULLY_TRANSPARENT)return null;
        int[] p=PALETTES[tint(tint)];
        int alpha=transparency==0?0xff:transparency==2?0xa1:0xb5;
        return new int[]{withAlpha(p[0],alpha),withAlpha(p[1],alpha),withAlpha(p[2],alpha)};
    }

    static GradientDrawable backdrop(int tint,int transparency,int rim){
        int[] colors=backdropColors(tint,transparency);
        if(colors==null)return null; // No fill or rim, even without compositor blur.
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);
        if(rim>0)d.setStroke(rim,clear(tint)?0x38ffffff:0x38d6ebff);
        return d;
    }

    static int[] cardColors(int tint){
        int[] p=PALETTES[tint(tint)];
        // Keep local surfaces readable even if the neutral backdrop is completely clear.
        if(clear(tint))return new int[]{withAlpha(p[5],0xf0),withAlpha(p[4],0xf6)};
        // Keep even the light end readable over white; the stack can stay brighter.
        return new int[]{withAlpha(p[5],0xf4),withAlpha(p[4],0xe8)};
    }

    static GradientDrawable card(int tint,int radius,int rim){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,cardColors(tint));
        d.setCornerRadius(radius);
        d.setStroke(rim,clear(tint)?0x48ffffff:0x48d6ebff);
        return d;
    }

    static int stack(int tint,boolean back){
        int[] p=PALETTES[tint(tint)];
        return withAlpha(back?p[4]:p[3],back?0x9a:0xb8);
    }

    private static int withAlpha(int rgb,int alpha){return alpha<<24|rgb;}
}
