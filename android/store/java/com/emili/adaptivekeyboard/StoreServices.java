package com.emili.adaptivekeyboard;
import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.google.android.play.core.review.ReviewManager;
import com.google.android.play.core.review.ReviewManagerFactory;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import com.google.android.gms.tasks.Tasks;
import com.google.android.play.core.appupdate.AppUpdateInfo;
import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.appupdate.AppUpdateOptions;
import com.google.android.play.core.install.InstallStateUpdatedListener;
import com.google.android.play.core.install.model.AppUpdateType;
import com.google.android.play.core.install.model.InstallStatus;
import com.google.android.play.core.install.model.UpdateAvailability;
import com.google.android.play.core.integrity.IntegrityManagerFactory;
import com.google.android.play.core.integrity.StandardIntegrityManager;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Play Store build: Play Billing for the AMK Plus subscription, the Standard Play Integrity API for /session, and
 * Play In-App Updates for the Update AMK button. Purchases are acknowledged by the gateway after it verifies them.
 */
final class StoreServices {
    static final class Plan {
        final String price, offerLine; final Object details; final String offerToken;
        Plan(String price,String offerLine,Object details,String offerToken){this.price=price;this.offerLine=offerLine;this.details=details;this.offerToken=offerToken;}
    }
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static StandardIntegrityManager.StandardIntegrityTokenProvider provider;
    private static BillingClient purchaseClient;
    static final int UPDATE_REQUEST=4701;
    /** Set once the user taps Update AMK, so returning to the app resumes an interrupted update (Play's guidance). */
    private static volatile boolean updateStarted;

    /** Blocking; call from a background thread. An update to start, resume or finish installing. */
    static boolean updateAvailable(Context c) throws Exception {
        AppUpdateInfo info=Tasks.await(AppUpdateManagerFactory.create(c.getApplicationContext()).getAppUpdateInfo(),15,TimeUnit.SECONDS);
        if(info.installStatus()==InstallStatus.DOWNLOADED||info.updateAvailability()==UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS)return true;
        return info.updateAvailability()==UpdateAvailability.UPDATE_AVAILABLE&&(info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)||info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE));
    }

    /**
     * The tap: an IMMEDIATE update, Play's full-screen flow that downloads, installs and restarts AMK by itself. The
     * user asked for the update, and the keyboard process restarts cleanly with no half-updated state to manage.
     * Only if Play allows just a FLEXIBLE update, it downloads in the background and installs once downloaded.
     */
    static void startUpdate(Activity activity){
        AppUpdateManager manager=AppUpdateManagerFactory.create(activity.getApplicationContext());
        manager.getAppUpdateInfo().addOnSuccessListener(info->{
            if(activity.isFinishing())return;
            if(info.installStatus()==InstallStatus.DOWNLOADED){manager.completeUpdate();return;}
            boolean resume=info.updateAvailability()==UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS;
            if(!resume&&info.updateAvailability()!=UpdateAvailability.UPDATE_AVAILABLE)return;
            int type=resume||info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)?AppUpdateType.IMMEDIATE:info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)?AppUpdateType.FLEXIBLE:-1;
            if(type<0)return;
            if(type==AppUpdateType.FLEXIBLE){
                InstallStateUpdatedListener[] listener=new InstallStateUpdatedListener[1];
                listener[0]=state->{
                    if(state.installStatus()==InstallStatus.DOWNLOADED){manager.unregisterListener(listener[0]);manager.completeUpdate();}
                    else if(state.installStatus()==InstallStatus.FAILED||state.installStatus()==InstallStatus.CANCELED)manager.unregisterListener(listener[0]);
                };
                manager.registerListener(listener[0]);
            }
            updateStarted=true;
            try{manager.startUpdateFlowForResult(info,activity,AppUpdateOptions.newBuilder(type).build(),UPDATE_REQUEST);}
            catch(android.content.IntentSender.SendIntentException ignored){}
        });
    }

    /** On return to the app after a tap: resume an interrupted immediate update, or install a downloaded one. */
    static void resumeUpdate(Activity activity){
        if(!updateStarted)return;
        AppUpdateManager manager=AppUpdateManagerFactory.create(activity.getApplicationContext());
        manager.getAppUpdateInfo().addOnSuccessListener(info->{
            if(activity.isFinishing())return;
            if(info.installStatus()==InstallStatus.DOWNLOADED)manager.completeUpdate();
            else if(info.updateAvailability()==UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS){
                try{manager.startUpdateFlowForResult(info,activity,AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build(),UPDATE_REQUEST);}
                catch(android.content.IntentSender.SendIntentException ignored){}
            }
        });
    }

    /** Rate AMK (RatePrompt): Google Play's own in-app review card. Play decides whether it actually shows. */
    static void requestReview(Activity activity){
        ReviewManager manager=ReviewManagerFactory.create(activity.getApplicationContext());
        manager.requestReviewFlow().addOnCompleteListener(request->{
            if(activity.isFinishing()||!request.isSuccessful())return;
            manager.launchReviewFlow(activity,request.getResult());
        });
    }

    static boolean supported(){return BuildConfig.AMK_CLOUD_PROJECT_NUMBER>0;}

    /** Blocking; call from a background thread. */
    static synchronized String integrityToken(Context c,String requestHash) throws Exception {
        if(provider==null){
            StandardIntegrityManager manager=IntegrityManagerFactory.createStandard(c.getApplicationContext());
            provider=Tasks.await(manager.prepareIntegrityToken(StandardIntegrityManager.PrepareIntegrityTokenRequest.builder()
                .setCloudProjectNumber(BuildConfig.AMK_CLOUD_PROJECT_NUMBER).build()),30,TimeUnit.SECONDS);
        }
        try{
            return Tasks.await(provider.request(StandardIntegrityManager.StandardIntegrityTokenRequest.builder()
                .setRequestHash(requestHash).build()),30,TimeUnit.SECONDS).token();
        }catch(ExecutionException e){provider=null;throw e;}
    }

    private static BillingClient client(Context c,PurchasesUpdatedListener listener){
        return BillingClient.newBuilder(c.getApplicationContext()).setListener(listener)
            .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()).build();
    }

    private static boolean connect(BillingClient client) throws InterruptedException {
        CountDownLatch ready=new CountDownLatch(1);AtomicReference<Boolean> ok=new AtomicReference<>(false);
        client.startConnection(new BillingClientStateListener(){
            @Override public void onBillingSetupFinished(BillingResult result){ok.set(result.getResponseCode()==BillingClient.BillingResponseCode.OK);ready.countDown();}
            @Override public void onBillingServiceDisconnected(){ready.countDown();}
        });
        return ready.await(15,TimeUnit.SECONDS)&&ok.get();
    }

    /** The purchase token of an active AMK Plus subscription on this Google account, or null. Blocking. */
    static String activePurchaseToken(Context c) throws Exception {
        BillingClient client=client(c,(result,purchases)->{});
        try{
            if(!connect(client))return null;
            CountDownLatch done=new CountDownLatch(1);AtomicReference<String> token=new AtomicReference<>();
            client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build(),(result,purchases)->{
                if(result.getResponseCode()==BillingClient.BillingResponseCode.OK)for(Purchase purchase:purchases){
                    if(purchase.getPurchaseState()==Purchase.PurchaseState.PURCHASED&&CloudPolicy.paidProduct(purchase.getProducts()))token.set(purchase.getPurchaseToken());
                }
                done.countDown();
            });
            done.await(15,TimeUnit.SECONDS);
            return token.get();
        }finally{client.endConnection();}
    }

    /** Loads a subscription's base plan and the offer this user may take; reports null on the main thread when unavailable. */
    static void loadPlus(Activity activity,String productId,String[] allowedOffers,Consumer<Plan> done){
        new Thread(()->{
            Plan plan=null;BillingClient client=client(activity,(result,purchases)->{});
            try{
                if(connect(client)){
                    CountDownLatch ready=new CountDownLatch(1);AtomicReference<ProductDetails> found=new AtomicReference<>();
                    QueryProductDetailsParams params=QueryProductDetailsParams.newBuilder().setProductList(Collections.singletonList(
                        QueryProductDetailsParams.Product.newBuilder().setProductId(productId).setProductType(BillingClient.ProductType.SUBS).build())).build();
                    client.queryProductDetailsAsync(params,(result,details)->{
                        if(result.getResponseCode()==BillingClient.BillingResponseCode.OK&&!details.getProductDetailsList().isEmpty())found.set(details.getProductDetailsList().get(0));
                        ready.countDown();
                    });
                    ready.await(15,TimeUnit.SECONDS);
                    if(found.get()!=null)plan=choose(activity,found.get(),allowedOffers);
                }
            }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
            finally{client.endConnection();}
            final Plan result=plan;main.post(()->done.accept(result));
        }).start();
    }

    private static Plan choose(Context c,ProductDetails details,String[] allowedOffers){
        List<ProductDetails.SubscriptionOfferDetails> offers=details.getSubscriptionOfferDetails();
        if(offers==null)return null;
        ProductDetails.SubscriptionOfferDetails base=null,intro=null;
        String[] developer=new String[offers.size()];
        for(int i=0;i<offers.size();i++){
            ProductDetails.SubscriptionOfferDetails offer=offers.get(i);
            if(!CloudPolicy.BASE_PLAN.equals(offer.getBasePlanId()))continue;
            if(offer.getOfferId()==null)base=offer;
            else if(offer.getOfferId().contains("intro-"))intro=offer; // intro-199 / family-intro-399: Play lists them only for eligible new customers.
            else developer[i]=offer.getOfferId();
        }
        if(base==null)return null;
        List<ProductDetails.PricingPhase> basePhases=base.getPricingPhases().getPricingPhaseList();
        String price=basePhases.get(basePhases.size()-1).getFormattedPrice();
        String allowed=CloudPolicy.preferredOffer(developer,allowedOffers);
        ProductDetails.SubscriptionOfferDetails chosen=base;
        if(!allowed.isEmpty())for(ProductDetails.SubscriptionOfferDetails offer:offers)if(allowed.equals(offer.getOfferId()))chosen=offer;
        if(chosen==base&&intro!=null)chosen=intro;
        String line="";
        if(chosen!=base){
            String first=chosen.getPricingPhases().getPricingPhaseList().get(0).getFormattedPrice();
            line=first+" "+UiText.text(c,"for the first month, then")+" "+price+" "+UiText.text(c,"a month.");
        }
        return new Plan(price,line,details,chosen.getOfferToken());
    }

    /** Starts the Play purchase sheet. Success hands the token to the gateway through CloudTranslation.purchased. */
    static void purchase(Activity activity,Plan plan,String accountToken,Runnable completed,Consumer<String> failed){
        if(purchaseClient!=null)purchaseClient.endConnection();
        Context app=activity.getApplicationContext();
        purchaseClient=client(activity,(result,purchases)->main.post(()->{
            if(result.getResponseCode()==BillingClient.BillingResponseCode.OK&&purchases!=null){
                for(Purchase purchase:purchases)if(CloudPolicy.paidProduct(purchase.getProducts())&&purchase.getPurchaseState()==Purchase.PurchaseState.PURCHASED){
                    CloudTranslation.purchased(app,purchase.getPurchaseToken());completed.run();
                }
            }else if(result.getResponseCode()!=BillingClient.BillingResponseCode.USER_CANCELED)failed.accept("Purchase unavailable. Try again later.");
        }));
        final BillingClient client=purchaseClient;
        client.startConnection(new BillingClientStateListener(){
            @Override public void onBillingSetupFinished(BillingResult result){
                main.post(()->{
                    if(result.getResponseCode()!=BillingClient.BillingResponseCode.OK){failed.accept("Google Play billing is unavailable.");return;}
                    BillingFlowParams.Builder flow=BillingFlowParams.newBuilder().setProductDetailsParamsList(Collections.singletonList(
                        BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails((ProductDetails)plan.details).setOfferToken(plan.offerToken).build()));
                    if(!accountToken.isEmpty())flow.setObfuscatedAccountId(accountToken);
                    client.launchBillingFlow(activity,flow.build());
                });
            }
            @Override public void onBillingServiceDisconnected(){}
        });
    }
}
