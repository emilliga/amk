package com.emili.adaptivekeyboard;

import java.util.*;

/**
 * The Owl's target languages (owner, 1 Dec 2026). With two languages on, a tap translates straight into the
 * other one; with many, the bar lists every target by name, most used first, and scrolls. Pure;
 * ios/Shared/OwlTargets.swift mirrors it.
 */
final class OwlTargets {
    /** Up to this many targets share the strip's width; more scroll sideways at a readable size. */
    static final int FITS=4;

    /** Targets other than the source, most used first; ties keep the enabled order. */
    static List<String> order(List<String> enabled,String source,Map<String,Integer> uses){
        List<String> out=new ArrayList<>();
        for(String code:enabled)if(!code.equals(source))out.add(code);
        Map<String,Integer> position=new HashMap<>();for(int i=0;i<out.size();i++)position.put(out.get(i),i);
        out.sort((a,b)->{
            int ua=uses==null?0:uses.getOrDefault(a,0),ub=uses==null?0:uses.getOrDefault(b,0);
            return ua!=ub?Integer.compare(ub,ua):Integer.compare(position.get(a),position.get(b));
        });
        return out;
    }
    /**
     * With exactly two languages on: {source, target} to translate straight away, else null. When detection
     * is unsure (null source), the phrase is taken as the keyboard's language and goes into the other one.
     */
    static String[] direct(List<String> enabled,String detected,String keyboard){
        if(enabled==null||enabled.size()!=2)return null;
        String source=detected!=null&&enabled.contains(detected)?detected:enabled.contains(keyboard)?keyboard:enabled.get(0);
        String target=enabled.get(0).equals(source)?enabled.get(1):enabled.get(0);
        return new String[]{source,target};
    }
    static boolean scrolls(int targets){return targets>FITS;}
    /**
     * The chip's label (owner, 1 Dec 2026: "the language abreviations are enough"): the code in capitals, and
     * 简/繁 for Simplified/Traditional Chinese, which read as the script's own name. Full names go to accessibility.
     */
    static String label(String code){return "zh-Hans".equals(code)?"简":"zh-Hant".equals(code)?"繁":code.toUpperCase(Locale.ROOT);}
    /** Use counts kept as "code=count,code=count" in preferences. */
    static Map<String,Integer> parse(String stored){
        Map<String,Integer> out=new LinkedHashMap<>();if(stored==null)return out;
        for(String part:stored.split(",")){String[] kv=part.split("=");if(kv.length==2&&kv[1].matches("\\d{1,6}"))out.put(kv[0],Integer.parseInt(kv[1]));}
        return out;
    }
    static String used(String stored,String code){
        Map<String,Integer> uses=parse(stored);uses.put(code,Math.min(999999,uses.getOrDefault(code,0)+1));
        StringBuilder out=new StringBuilder();for(Map.Entry<String,Integer> e:uses.entrySet()){if(out.length()>0)out.append(',');out.append(e.getKey()).append('=').append(e.getValue());}
        return out.toString();
    }
}
