package com.emili.adaptivekeyboard;
import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.text.InputFilter;
import android.widget.*;
import org.json.*;
import java.io.*;
/** Explicit local reports only. Export uses Android's file picker, never a network endpoint. */
public final class FeedbackActivity extends Activity {
    private String pending="";private EditText correction;private TextView status;
    private JSONArray reports(){try{return new JSONArray(getSharedPreferences("tester_reports",0).getString("reports","[]"));}catch(JSONException e){throw new IllegalStateException("Cannot read saved reports",e);}}
    private String text(String value){return UiText.text(this,value);}
    private void button(LinearLayout body,String title,Runnable action){Button b=Ui.button(this,title);body.addView(b);b.setOnClickListener(v->action.run());}
    @Override public void onCreate(Bundle state){super.onCreate(state);if(state!=null)pending=state.getString("pending","");
        ScrollView scroll=Ui.scrollbars(new ScrollView(this));LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(Ui.dp(this,22),Ui.dp(this,24),Ui.dp(this,22),Ui.dp(this,24));scroll.addView(body);setContentView(scroll);Ui.insetScreen(scroll);
        TextView title=Ui.text(this,"Translation feedback",24,Ui.INK);body.addView(title);
        TextView privacy=Ui.text(this,"Only the displayed word, language pair, translation, meaning and your optional correction are saved. Surrounding messages are excluded. Nothing is sent automatically.",15,Ui.INK);body.addView(privacy);
        if(getIntent().hasExtra("word")){
            StringBuilder preview=new StringBuilder();for(String key:new String[]{"word","source","translation","target","sense"}){String value=getIntent().getStringExtra(key);if(value!=null&&!value.isEmpty())preview.append(key).append(": ").append(value).append('\n');}
            TextView details=Ui.text(this,preview.toString(),16,Ui.INK);details.setTextIsSelectable(true);body.addView(details);
            correction=new EditText(this);correction.setHint(text("Suggested correction (optional)"));correction.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});if(state!=null)correction.setText(state.getString("correction",""));body.addView(correction);
            button(body,"Save report on this device",()->{try{
                JSONArray existing=reports();if(existing.length()>=500){Toast.makeText(this,"Export and clear saved reports before adding more (500 maximum).",Toast.LENGTH_LONG).show();return;}
                JSONObject report=new JSONObject();for(String key:new String[]{"word","source","translation","target","sense","sense_id","kind"})report.put(key,getIntent().getStringExtra(key));
                report.put("correction",correction.getText().toString());report.put("created_at_utc",java.time.Instant.now().toString());report.put("app_version",getPackageManager().getPackageInfo(getPackageName(),0).versionName);report.put("status","unreviewed");existing.put(report);
                if(!getSharedPreferences("tester_reports",0).edit().putString("reports",existing.toString()).commit())throw new IOException("Save failed");
                getIntent().removeExtra("word");recreate();
            }catch(JSONException|IOException|android.content.pm.PackageManager.NameNotFoundException e){Toast.makeText(this,text("Could not save report. Try again."),Toast.LENGTH_LONG).show();}});
        }
        status=Ui.text(this,reports().length()+" "+text("saved reports"),16,Ui.INK);body.addView(status);
        JSONArray existing=reports();for(int i=Math.max(0,existing.length()-20);i<existing.length();i++){JSONObject r=existing.optJSONObject(i);TextView entry=Ui.text(this,r.optString("word")+" → "+r.optString("translation")+" ("+r.optString("source")+" / "+r.optString("target")+")\n"+r.optString("sense")+"\n"+r.optString("correction"),14,Ui.INK);entry.setPadding(0,12,0,12);body.addView(entry);}
        button(body,"Export saved reports",()->{try{pending=new JSONObject().put("schema_version",1).put("reports",reports()).toString(2);Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);intent.setType("application/json");intent.addCategory(Intent.CATEGORY_OPENABLE);intent.putExtra(Intent.EXTRA_TITLE,"AMK-translation-reports.json");startActivityForResult(intent,41);}catch(JSONException|ActivityNotFoundException e){Toast.makeText(this,text("Export unavailable on this device."),Toast.LENGTH_LONG).show();}});
        button(body,"Delete saved reports",()->new AlertDialog.Builder(this).setTitle(text("Delete saved reports?")).setMessage(text("Export first if you want to keep a copy.")).setNegativeButton(text("Cancel"),null).setPositiveButton(text("Delete"),(d,w)->{getSharedPreferences("tester_reports",0).edit().remove("reports").apply();recreate();}).show());
        button(body,"Close",()->finish());
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("pending",pending);if(correction!=null)out.putString("correction",correction.getText().toString());}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==41&&result==RESULT_OK&&data!=null&&data.getData()!=null&&!pending.isEmpty()){
        try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){if(out==null)throw new IOException("No output stream");out.write(pending.getBytes("UTF-8"));Toast.makeText(this,text("Reports exported."),Toast.LENGTH_LONG).show();}
        catch(IOException|SecurityException e){Toast.makeText(this,text("Could not export reports. Try again."),Toast.LENGTH_LONG).show();}finally{pending="";}
    }}
}
