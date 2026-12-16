package com.emili.adaptivekeyboard;

import android.content.Context;
import android.os.*;

/** Explicit AMK opt-in using the vibrator service and its normal manifest permission. */
final class KeyboardHaptics {
    private static long lastPulse;
    private static Vibrator vibrator(Context c){
        if(Build.VERSION.SDK_INT>=31){VibratorManager manager=c.getSystemService(VibratorManager.class);return manager==null?null:manager.getDefaultVibrator();}
        return c.getSystemService(Vibrator.class);
    }
    static boolean available(Context c){Vibrator v=vibrator(c);return v!=null&&v.hasVibrator();}
    static boolean press(Context c){return pulse(c,false);}
    static boolean wordDetails(Context c){return pulse(c,true);}
    private static synchronized boolean pulse(Context c,boolean strong){
        if(!Preferences.get(c).getBoolean("vibration",false))return false;
        long now=SystemClock.uptimeMillis();if(now-lastPulse<30)return false;
        Vibrator v=vibrator(c);if(v==null||!v.hasVibrator())return false;
        try{
            VibrationEffect effect=Build.VERSION.SDK_INT>=29?VibrationEffect.createPredefined(strong?VibrationEffect.EFFECT_HEAVY_CLICK:VibrationEffect.EFFECT_CLICK):VibrationEffect.createOneShot(strong?35:20,VibrationEffect.DEFAULT_AMPLITUDE);
            v.vibrate(effect);lastPulse=now;return true;
        }catch(SecurityException|IllegalArgumentException unavailable){return false;}
    }
}
