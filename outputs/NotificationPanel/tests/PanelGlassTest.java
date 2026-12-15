package local.notificationpanel;

public final class PanelGlassTest {
    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }

    private static double linear(int value){
        double v=value/255.0;
        return v<=.04045?v/12.92:Math.pow((v+.055)/1.055,2.4);
    }

    private static double luminance(int color){
        return .2126*linear((color>>>16)&255)+.7152*linear((color>>>8)&255)+.0722*linear(color&255);
    }

    private static int mix(int first,int second,int amount){
        int result=0;
        for(int shift=0;shift<=24;shift+=8){
            int a=(first>>>shift)&255,b=(second>>>shift)&255;
            result|=((a*(255-amount)+b*amount+127)/255)<<shift;
        }
        return result;
    }

    private static int over(int background,int foreground){
        return mix(background,foreground,foreground>>>24)|0xff000000;
    }

    private static double contrastOnCards(int tint,int background){
        int[] stops=PanelGlass.cardColors(tint);
        double brightest=0;
        // Sample both gradients independently: the child and its parent need not align.
        for(int i=0;i<=255;i+=15){
            int outer=over(background,mix(stops[0],stops[1],i));
            brightest=Math.max(brightest,luminance(outer));
            for(int j=0;j<=255;j+=15){
                int inner=over(outer,mix(stops[0],stops[1],j));
                brightest=Math.max(brightest,luminance(inner));
            }
        }
        double contrast=(luminance(PanelColors.MUTED)+.05)/(brightest+.05);
        check(contrast>=4.5,"muted text contrast at tint "+tint+" over "+Integer.toHexString(background)+": "+contrast);
        return contrast;
    }

    public static void main(String[] args){
        int clear=PanelGlass.CLEAR,full=PanelGlass.FULLY_TRANSPARENT;
        check(clear==4&&PanelGlass.tint(clear)==clear,"stored tint id retained");
        check("Прозрачный".equals(PanelGlass.tintLabel(clear)),"clear tint label");
        check(PanelGlass.tint(-1)==PanelGlass.DEFAULT_TINT&&PanelGlass.tint(5)==PanelGlass.DEFAULT_TINT,"invalid tint falls back to default");
        check(PanelGlass.transparencyChoices(clear).length==4,"three standard levels plus full transparency");
        check(!PanelGlass.levelKey(clear).equals(PanelGlass.TRANSPARENCY),"clear setting does not overwrite colored settings");
        check(PanelGlass.backdrop(clear,full,0)==null,"full transparency has no fill");
        check(PanelGlass.backdrop(clear,full,1)==null,"full transparency has no tablet rim");
        check(PanelGlass.translucentBackdrop(clear,full),"full transparency allows blur");
        check(PanelGlass.transparency(clear,full)==full&&PanelGlass.transparency(clear,full+1)==PanelGlass.DEFAULT_TRANSPARENCY,"clear level validation");
        java.util.Map<String,Integer> saved=new java.util.HashMap<>();
        Class<android.content.SharedPreferences> type=android.content.SharedPreferences.class;
        android.content.SharedPreferences prefs=type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(),new Class<?>[]{type},(proxy,method,params)->{
                    if(!method.getName().equals("getInt"))throw new AssertionError(method.getName());
                    return saved.getOrDefault(params[0],(Integer)params[1]);
                }));
        check(PanelGlass.savedTransparency(prefs,clear)==1,"new installation starts with moderate transparency");
        saved.put(PanelGlass.TRANSPARENCY,2);
        check(PanelGlass.savedTransparency(prefs,clear)==2,"inherit existing level after update");
        saved.put(PanelGlass.levelKey(clear),full);
        check(PanelGlass.savedTransparency(prefs,clear)==full&&PanelGlass.savedTransparency(prefs,1)==2,"independent clear and color levels");
        saved.put(PanelGlass.levelKey(clear),0);
        check(PanelGlass.savedTransparency(prefs,clear)==0,"clear level can be changed after full transparency");
        int[] oldStack={0xb84b6986,0xb8437474,0xb865577f,0xb8526476};
        int[] opacity={0xff,0xb5,0xa1};
        double minimum=Double.POSITIVE_INFINITY;
        for(int tint=0;tint<PanelGlass.tintChoices().length;tint++){
            check(PanelGlass.tint(tint)==tint,"stable tint ID");
            if(tint!=clear){
                check(PanelGlass.stack(tint,false)==oldStack[tint],"unchanged stack tint");
                check(PanelGlass.transparencyChoices(tint).length==3,"original levels for colored glass");
                check(PanelGlass.levelKey(tint).equals(PanelGlass.TRANSPARENCY),"existing transparency key");
                check(PanelGlass.transparency(tint,full)==PanelGlass.DEFAULT_TRANSPARENCY,"full transparency isolated from colored glass");
            }
            // Direct white also bounds every possible backdrop interpolation and wallpaper.
            minimum=Math.min(minimum,contrastOnCards(tint,0xffffffff));
            for(int mode=0;mode<opacity.length;mode++){
                int[] backdrop=PanelGlass.backdropColors(tint,mode);
                check(backdrop!=null&&backdrop.length==3,"standard levels have a real gradient");
                check(PanelGlass.translucentBackdrop(tint,mode)==(mode!=0),"opacity setting preserved");
                for(int stop:backdrop){
                    if(tint==clear)check((stop&255)==(stop>>>8&255)&&(stop&255)==(stop>>>16&255),"no color cast");
                    check((stop>>>24)==opacity[mode],"backdrop alpha preserved");
                    minimum=Math.min(minimum,contrastOnCards(tint,over(0xffffffff,stop)));
                }
            }
        }
        for(int stop:PanelGlass.cardColors(clear)){
            int shade=stop&255;
            check((stop>>>16&255)==shade&&(stop>>>8&255)==shade,"card is neutral gray");
        }
        System.out.printf(java.util.Locale.ROOT,"PASS PanelGlass: tint IDs, backdrop, card and nested card contrast (min %.2f:1)%n",minimum);
    }
}
