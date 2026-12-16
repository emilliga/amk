package com.emili.adaptivekeyboard;
import android.content.Context;
import org.json.*;
import java.io.*;
import java.util.*;
final class UiText {
 private static JSONObject strings,origins;
 private static JSONObject load(Context c,String file){try(InputStream in=c.getAssets().open(file)){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);return new JSONObject(out.toString("UTF-8"));}catch(Exception e){return new JSONObject();}}
 static String language(Context c){String code=c.getResources().getConfiguration().getLocales().get(0).getLanguage();return Arrays.asList("en","de","es","fr","it","hu","pt","tr","ru","pl","nl","cs").contains(code)?code:"en";}
 static String text(Context c,String value){
  if(value==null)return "";
  for(int i=0;i<LanguageEngine.NAMES.length;i++)if(value.equals(LanguageEngine.NAMES[i])){
   Locale phone=c.getResources().getConfiguration().getLocales().get(0);
   // Owner, 16 Dec 2026: names the system has no word for (Valencian, Sanskrit, Nahuatl, Yucatec Maya) come from ui-localizations.json.
   if(TRANSLATED_NAMES.contains(LanguageEngine.CODES[i]))return LanguageMenu.capitalized(textInLanguage(c,language(c),value),phone);
   return languageName(LanguageEngine.CODES[i],phone);
  }
  return textInLanguage(c,language(c),value);
 }
 /** A language's name in the phone's language, first letter capital (owner, 16 Dec 2026). Norwegian is named by "no", not
  *  "nb", so it reads "Noruego", not "noruego bokmål"; Bokmål is the written standard AMK's Norwegian follows. */
 static final List<String> TRANSLATED_NAMES=Arrays.asList("ca","sa","nah","yua");
 static String languageName(String code,Locale phone){
  String name=code.startsWith("zh-")?Locale.forLanguageTag(code).getDisplayName(phone):LanguageEngine.fixedName(code)?LanguageEngine.name(code):Locale.forLanguageTag(code.equals("nb")?"no":code).getDisplayLanguage(phone);
  return LanguageMenu.capitalized(name,phone);
 }
 static List<Integer> languageOrder(Context c){
  java.text.Collator collator=java.text.Collator.getInstance(c.getResources().getConfiguration().getLocales().get(0));
  List<Integer> order=new ArrayList<>();
  // P6 item 13: a language appears only once the pack catalog lists it, so nothing breaks before P4 publishes.
  for(int i=0;i<LanguageEngine.AVAILABLE_CODES.length;i++)if(LanguagePacks.offered(c,LanguageEngine.AVAILABLE_CODES[i]))order.add(i);
  order.sort((a,b)->collator.compare(text(c,LanguageEngine.name(LanguageEngine.AVAILABLE_CODES[a])),text(c,LanguageEngine.name(LanguageEngine.AVAILABLE_CODES[b]))));
  return order;
 }
 static String textInLanguage(Context c,String language,String value){
  if(value==null)return "";if(strings==null)strings=load(c,"ui-localizations.json");JSONObject pack=strings.optJSONObject(language);
  return pack==null?value:pack.optString(value,value);
 }
 static JSONObject originNote(Context c,String code,String word){
  if(origins==null)origins=load(c,"origins-localized.json");
  JSONObject aliases=origins.optJSONObject("word_aliases"),legacy=origins.optJSONObject("aliases"),notes=origins.optJSONObject("notes");
  String folded=LanguageEngine.fold(word),key=aliases==null?"":aliases.optString(code+":"+folded,"");
  if(key.isEmpty()&&legacy!=null)key=legacy.optString(folded,"");
  return notes==null?null:notes.optJSONObject(key);
 }
 static String origin(Context c,String code,String word,String original){
  JSONObject note=originNote(c,code,word);String language=language(c);
  if(note!=null&&!note.optString(language).trim().isEmpty())return note.optString(language);
  if(original==null||original.trim().isEmpty())return "";
  return language.equals("en")?original:text(c,"Original dictionary note (English)")+"\n\n"+original;
 }
}
