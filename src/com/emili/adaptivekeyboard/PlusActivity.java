package com.emili.adaptivekeyboard;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/**
 * The AMK Plus screen, in the keyboard's colours and the main menu's format: header, status (current plan and the
 * allowance left, from the gateway), benefits, the two plans with Play's localised prices and offers, one primary
 * call to action, then manage and privacy. Purchases go through the Play Billing sheet for the chosen base plan or
 * offer; the purchase token then reaches the gateway, which raises the allowance. The keyboard never shows prices.
 */
public final class PlusActivity extends Activity {
    private static final String INDIVIDUAL=CloudPolicy.PRODUCT, FAMILY=CloudPolicy.FAMILY_PRODUCT;
    private LinearLayout body;private TextView status;private Button cta;private Switch allow;
    private final java.util.Map<String,StoreServices.Plan> plans=new java.util.HashMap<>();
    private final java.util.Map<String,Button> cards=new java.util.HashMap<>();
    private String selected=INDIVIDUAL;private KeyboardTheme theme;
    private String text(String value){return UiText.text(this,value);}
    private int ink(){return Ui.contrast(theme.background,theme.symbol);}
    private int cardInk(){return Ui.contrast(theme.key,theme.symbol);}

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        theme=KeyboardTheme.get(this);
        ScrollView scroll=Ui.scrollbars(new ScrollView(this));scroll.setFillViewport(true);scroll.setBackgroundColor(theme.background);
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this,22),Ui.dp(this,24),Ui.dp(this,22),Ui.dp(this,24));scroll.addView(body);setContentView(scroll);Ui.insetScreen(scroll);
        getWindow().setStatusBarColor(theme.background);getWindow().setNavigationBarColor(theme.background);

        LinearLayout hero=new LinearLayout(this);hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(Ui.dp(this,20),Ui.dp(this,22),Ui.dp(this,20),Ui.dp(this,22));hero.setBackground(Ui.background(CompletionScreen.GREEN,16,this));
        TextView title=Ui.text(this,"AMK Plus",32,Color.WHITE);Ui.bold(title);hero.addView(title);
        TextView tagline=Ui.text(this,text("More cloud translations, for you or your whole family."),17,Color.WHITE);tagline.setPadding(0,Ui.dp(this,6),0,0);hero.addView(tagline);
        body.addView(hero);

        status=label("",16,true);status.setTextColor(cardInk());status.setPadding(Ui.dp(this,16),Ui.dp(this,14),Ui.dp(this,16),Ui.dp(this,14));
        status.setBackground(Ui.background(theme.key,12,this));add(status,18);

        add(label(text("What you get"),22,true),22);
        LinearLayout benefits=new LinearLayout(this);benefits.setOrientation(LinearLayout.VERTICAL);
        benefits.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),Ui.dp(this,12));benefits.setBackground(Ui.background(theme.key,12,this));
        for(String benefit:new String[]{"1,500 cloud phrase translations a month","Family: you and up to 5 people, 1,500 each","Offline dictionaries and on-device translation stay free","Only successful translations count"}){
            TextView row=Ui.text(this,"✓  "+text(benefit),16,cardInk());row.setPadding(0,Ui.dp(this,6),0,0);benefits.addView(row);
        }
        add(benefits,10);

        if(CloudTranslation.configured()){
            allow=Ui.toggle(this);allow.setText(text("Allow cloud translation"));allow.setTextColor(ink());allow.setChecked(CloudTranslation.allowed(this));
            add(allow,18);
            add(label(text("When on, AMK sends only the phrase you choose to translate to Google Cloud Translation, through AMK's server, when on-device translation can't do it or when you long-press a language. Never from password, private (incognito), web address or email fields. AMK does not store the text."),13,false),4);
            allow.setOnCheckedChangeListener((view,checked)->{CloudTranslation.setAllowed(this,checked);if(checked)CloudTranslation.refresh(this,this::render);});
        }

        add(label(text("Choose a plan"),22,true),22);
        for(String product:new String[]{INDIVIDUAL,FAMILY}){
            Button card=Ui.rawButton(this,"");card.setAllCaps(false);card.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            card.setPadding(Ui.dp(this,16),Ui.dp(this,14),Ui.dp(this,16),Ui.dp(this,14));
            card.setContentDescription(product.equals(FAMILY)?"AMK Plus Family":"AMK Plus");
            card.setOnClickListener(v->{selected=product;render();});
            cards.put(product,card);add(card,10);
        }
        cta=Ui.rawButton(this,"");cta.setAllCaps(false);cta.setGravity(Gravity.CENTER);cta.setTextColor(Color.WHITE);cta.setTextSize(18);cta.setTypeface(Typeface.DEFAULT_BOLD);
        cta.setBackground(Ui.background(CompletionScreen.GREEN,12,this));cta.setMinHeight(Ui.dp(this,52));
        cta.setOnClickListener(v->purchase());add(cta,18);

        footer("Manage subscription",()->open("https://play.google.com/store/account/subscriptions?sku="+(isFamily()?FAMILY:INDIVIDUAL)+"&package="+getPackageName()));
        footer("Privacy policy",()->open("https://emilliga.github.io/amk-language-packs/privacy.html"));
        add(label(text("Subscriptions renew automatically every month at the price shown until you cancel in Google Play. Cancel any time before the next renewal."),13,false),12);
        add(label(text("Cloud translation by Google Translate. Machine translation can be wrong."),13,false),6);
        footer("Close",this::finish);

        render();
        if(CloudTranslation.configured()){
            CloudTranslation.refresh(this,this::render);
            for(String product:new String[]{INDIVIDUAL,FAMILY})StoreServices.loadPlus(this,product,CloudTranslation.offers(this),loaded->{if(isFinishing())return;if(loaded!=null)plans.put(product,loaded);render();});
        }
    }

    private boolean isFamily(){return "family".equals(CloudTranslation.status(this).tier);}
    private TextView label(String value,int size,boolean bold){TextView t=Ui.text(this,value,size,ink());if(bold)Ui.bold(t);return t;}
    private void add(View view,int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=Ui.dp(this,top);body.addView(view,p);}
    private void footer(String title,Runnable action){
        Button b=Ui.button(this,title);b.setBackground(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));b.setTextColor(ink());
        b.setOnClickListener(v->action.run());add(b,4);
    }
    private void open(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(android.content.ActivityNotFoundException ignored){}}

    /** Status, plan cards and the call to action from the gateway's tier and Play's localised prices. */
    private void render(){
        if(isFinishing()||status==null)return;
        boolean available=CloudTranslation.configured();
        CloudTranslation.Status current=CloudTranslation.status(this);
        String reset=CloudPolicy.resetLabel(current.resetOn,getResources().getConfiguration().getLocales().get(0));
        status.setText(available?CloudPolicy.planStatus(current.tier,current.remaining,reset)
            :text("Cloud translation and AMK Plus are available in the Google Play version."));
        boolean paid=!"free".equals(current.tier);
        for(java.util.Map.Entry<String,Button> entry:cards.entrySet()){
            String product=entry.getKey();Button card=entry.getValue();StoreServices.Plan plan=plans.get(product);
            String name=product.equals(FAMILY)?"AMK Plus Family":"AMK Plus";
            String detail=text(product.equals(FAMILY)?"You + 5 people, 1,500 each":"1,500 cloud translations a month");
            String price=plan!=null?String.format(text("%s a month"),plan.price):available?text("Loading…"):text("Google Play version");
            // Plan and price in bold and a little larger, the details below.
            String head=name+" · "+price;
            android.text.SpannableString shown=new android.text.SpannableString(head+"\n"+detail+(plan!=null&&!plan.offerLine.isEmpty()?"\n"+plan.offerLine:""));
            shown.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),0,head.length(),0);
            shown.setSpan(new android.text.style.RelativeSizeSpan(1.2f),0,head.length(),0);
            card.setText(shown);card.setTextSize(15);card.setLineSpacing(Ui.dp(this,3),1f);
            boolean chosen=product.equals(selected);
            android.graphics.drawable.GradientDrawable shape=Ui.background(theme.key,12,this);shape.setStroke(Ui.dp(this,chosen?3:1),chosen?CompletionScreen.GREEN:theme.key);
            card.setBackground(shape);card.setTextColor(cardInk());card.setSelected(chosen);card.setVisibility(paid?View.GONE:View.VISIBLE);
        }
        cta.setText(text(INDIVIDUAL.equals(selected)?"Continue with AMK Plus":"Continue with AMK Plus Family"));
        cta.setEnabled(plans.get(selected)!=null);cta.setAlpha(cta.isEnabled()?1f:.5f);cta.setVisibility(paid?View.GONE:View.VISIBLE);
    }

    /** Play Billing sheet → purchase token → gateway session (verify, acknowledge, record) → new tier and allowance. */
    private void purchase(){
        StoreServices.Plan plan=plans.get(selected);if(plan==null)return;
        cta.setEnabled(false);
        StoreServices.purchase(this,plan,CloudTranslation.accountToken(this),()->CloudTranslation.refresh(this,this::render),
            message->{Toast.makeText(this,text(message),Toast.LENGTH_LONG).show();render();});
    }
}
