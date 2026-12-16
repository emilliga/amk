package com.emili.adaptivekeyboard;
import java.util.Arrays;
import java.util.regex.Pattern;
/** Pure rules for AMK Plus cloud translation, kept free of Android types so they can be regression-tested. */
public final class CloudPolicy {
    public static final String PRODUCT="amk_plus", FAMILY_PRODUCT="amk_plus_family", BASE_PLAN="monthly";
    /** P6 item 10: the gateway reports AMK Plus or Family, so the keyboard drops its AMK Plus row and the app says it is active. */
    public static boolean plusActive(String tier){return "plus".equals(tier)||"family".equals(tier);}
    /** Owl phrases after which AMK Plus becomes visible (owner, 28 Nov 2026). */
    public static final int PLUS_VISIBLE_AFTER=30;
    /**
     * Owner decision (28 Nov 2026): nothing about AMK Plus shows until this user has used 30 cloud phrases this
     * month; from then on the AMK Plus entry and keyboard row show as before, whatever the tier (everyone keeps
     * full access). A store purchase always shows them. Per month (assumption): after the reset day the count is
     * stale and treated as 0. today and resetOn are YYYY-MM-DD.
     */
    public static boolean showPlus(int used,String resetOn,String today,boolean purchased){
        if(purchased)return true;
        if(used<PLUS_VISIBLE_AFTER)return false;
        return resetOn==null||resetOn.isEmpty()||today==null||today.compareTo(resetOn)<0;
    }
    /** Phrases used this month: the gateway's count, or, from a gateway that doesn't report it, allowance minus remaining. */
    public static int usedPhrases(int reported,String tier,int remaining){
        if(reported>=0)return reported;
        if(remaining<0)return -1;
        int allowance=tier==null||"free".equals(tier)?FREE_PHRASES:PAID_PHRASES;
        return Math.max(0,allowance-remaining);
    }
    /** The main menu's AMK Plus entry. */
    public static String menuLabel(String tier){return plusActive(tier)?"AMK Plus active":"AMK Plus";}
    /** Either AMK Plus subscription (individual or family). */
    public static boolean paidProduct(java.util.List<String> products){return products!=null&&(products.contains(PRODUCT)||products.contains(FAMILY_PRODUCT));}
    public static final int FREE_PHRASES=30;
    /** D4 (owner, 25 Nov 2026): AMK Plus 1,500 a month (fair use); Family 1,500 for each member. */
    public static final int PAID_PHRASES=1500;
    // Every language the gateway accepts (TranslationLanguages.CLOUD, owner 1 Dec 2026: Latin and Chinese).
    private static final String[] LANGUAGES=TranslationLanguages.CLOUD.toArray(new String[0]);
    private static final Pattern TOKEN=Pattern.compile("v2\\.[A-Za-z0-9_-]{1,400}\\.[A-Za-z0-9_-]{43}");
    private static final Pattern INSTALL=Pattern.compile("[A-Za-z0-9_-]{43}");
    private CloudPolicy(){}
    private static final String FREE_LIMIT="Monthly limit reached, resets %s. Offline translation still works. Open AMK for AMK Plus.";
    private static final String PAID_LIMIT="This month's fair-use limit is reached. Cloud translation resumes %s.";
    /** The strip message's template (English key for UiText) when the monthly cloud allowance is used up. No prices. */
    public static String limitTemplate(String tier){return tier==null||"free".equals(tier)?FREE_LIMIT:PAID_LIMIT;}
    /** The strip message: reset date, offline still works and, for free users, where to get AMK Plus. */
    public static String limitMessage(String tier,String reset){return String.format(limitTemplate(tier),reset);}
    /** The AMK Plus screen's status line: current plan and how much of this month's allowance is left. */
    public static String planStatus(String tier,int remaining,String reset){
        String name="plus".equals(tier)?"AMK Plus":"family".equals(tier)?"AMK Plus Family":"Free";
        int allowance=tier==null||"free".equals(tier)?FREE_PHRASES:PAID_PHRASES;
        if(remaining<0)return "Your plan: "+name+" · "+allowance+" cloud translations a month";
        return "Your plan: "+name+" · "+remaining+" of "+allowance+" cloud translations left this month · resets "+reset;
    }
    public static boolean isLimitTemplate(String template){return FREE_LIMIT.equals(template)||PAID_LIMIT.equals(template);}
    /** "Jan 1" for the gateway's reset day (YYYY-MM-DD); the input itself when it isn't a date. */
    public static String resetLabel(String isoDay,java.util.Locale locale){
        try{return java.time.LocalDate.parse(isoDay).format(java.time.format.DateTimeFormatter.ofPattern("MMM d",locale));}
        catch(RuntimeException e){return isoDay==null?"":isoDay;}
    }
    /** The gateway's X-AMK-Remaining header, or -1 when absent or malformed. */
    public static int remainingHeader(String value){
        if(value==null||!value.matches("\\d{1,7}"))return -1;
        return Integer.parseInt(value);
    }
    public static boolean supportedPair(String source,String target){
        return source!=null&&target!=null&&!source.equals(target)&&Arrays.asList(LANGUAGES).contains(source)&&Arrays.asList(LANGUAGES).contains(target);
    }
    public static boolean validToken(String token){return token!=null&&TOKEN.matcher(token).matches();}
    public static boolean validInstallId(String id){return id!=null&&INSTALL.matcher(id).matches();}
    /** The first developer-determined Play offer the gateway allows for this user, or "" for the base plan or store-decided intro offer. */
    public static String preferredOffer(String[] available,String[] allowed){
        for(String offer:available)for(String permitted:allowed)if(offer!=null&&offer.equals(permitted))return offer;
        return "";
    }
}
