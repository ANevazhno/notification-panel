package local.notificationpanel;

/** Weather display and expiry policy, independent of the Android lifecycle. */
final class WeatherState {
    enum Sky {
        UNKNOWN(""), CLEAR("Ясно"), PARTLY("Переменная облачность"), CLOUD("Пасмурно"),
        FOG("Туман"), RAIN("Дождь"), SNOW("Снег"), STORM("Гроза");
        final String label;
        Sky(String label){this.label=label;}
    }
    static Sky sky(int code){
        switch(code){
            case 0:return Sky.CLEAR;
            case 1:case 2:return Sky.PARTLY;
            case 3:return Sky.CLOUD;
            case 45:case 48:return Sky.FOG;
            case 51:case 53:case 55:case 56:case 57:case 61:case 63:case 65:case 66:case 67:
            case 80:case 81:case 82:return Sky.RAIN;
            case 71:case 73:case 75:case 77:case 85:case 86:return Sky.SNOW;
            case 95:case 96:case 99:return Sky.STORM;
            default:return Sky.UNKNOWN;
        }
    }
    static final long MIN=60000L, UPDATE=15*MIN, STALE=30*MIN, EXPIRE=6*60*MIN;
    final int degrees,code;
    final boolean night;
    final long observed,received;
    final Sky sky;
    private WeatherState(int degrees,int code,boolean night,long observed,long received){
        this.degrees=degrees;this.code=code;this.night=night;this.observed=observed;this.received=received;
        sky=sky(code);
    }
    static WeatherState create(double celsius,int code,boolean night,long observed,long received,long now){
        if(!Double.isFinite(celsius)||celsius< -100||celsius>70||received<=0||received>now
                ||observed<=0||observed>received+5*MIN||now-observed>=EXPIRE)return null;
        return new WeatherState((int)Math.round(celsius),code,night,Math.min(observed,received),received);
    }
    boolean usable(long now){return now>=received&&now-observed<EXPIRE;}
    boolean stale(long now){return !usable(now)||now-observed>=STALE;}
    boolean refreshDue(long now){return !usable(now)||now-received>=UPDATE;}
    String temperature(){return degrees+"°";}
    String description(){
        switch(code){
            case 1:return "Преимущественно ясно";
            case 51:case 53:case 55:return "Морось";
            case 56:case 57:case 66:case 67:return "Ледяной дождь";
            case 61:return "Небольшой дождь";
            case 65:case 81:case 82:return "Сильный дождь";
            case 80:return "Ливневый дождь";
            case 71:return "Небольшой снег";
            case 75:case 86:return "Сильный снег";
            case 96:case 99:return "Гроза с градом";
            default:return sky.label;
        }
    }
    static long backoff(int failures){return Math.min(5*MIN,30000L<<Math.max(0,Math.min(4,failures-1)));}
    static boolean usableFix(long ageMillis,float metres){
        return ageMillis>=0&&ageMillis<=30*MIN&&metres>=0&&metres<=20000;
    }
}
