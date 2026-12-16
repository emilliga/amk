package com.emili.adaptivekeyboard;
import android.app.Activity;
import android.content.Context;
import java.util.function.Consumer;

/** Galaxy Store build (owner, 15 Dec 2026: "let's publish in galaxy store"): no Google Play Billing, Play Integrity, in-app
 * updates or Play review card, so cloud translation and AMK Plus stay off; Galaxy Store updates the app itself. */
final class StoreServices {
    static final class Plan {
        final String price, offerLine; final Object details; final String offerToken;
        Plan(String price,String offerLine,Object details,String offerToken){this.price=price;this.offerLine=offerLine;this.details=details;this.offerToken=offerToken;}
    }
    static boolean supported(){return false;}
    static String integrityToken(Context c,String requestHash) throws Exception {throw new UnsupportedOperationException("Play Integrity is unavailable in the Galaxy Store build");}
    static String activePurchaseToken(Context c){return null;}
    static void loadPlus(Activity activity,String productId,String[] allowedOffers,Consumer<Plan> done){done.accept(null);}
    static void purchase(Activity activity,Plan plan,String accountToken,Runnable completed,Consumer<String> failed){failed.accept("AMK Plus is available in the Google Play version.");}
    /** No Google Play in-app updates: the Update AMK button never shows (tests use UpdateButton.source). */
    static boolean updateAvailable(Context c){return false;}
    static void startUpdate(Activity activity){}
    static void resumeUpdate(Activity activity){}
    /** Not installed from Google Play: no Play rating card. */
    static void requestReview(Activity activity){}
}
