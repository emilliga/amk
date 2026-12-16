package com.emili.adaptivekeyboard;
import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.widget.*;
import org.json.*;
public final class FavoritesActivity extends Activity {
    @Override public void onCreate(Bundle state){super.onCreate(state);render();}
    private void render(){ScrollView scroll=Ui.scrollbars(new ScrollView(this));scroll.setBackgroundColor(Color.BLACK);LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(24,24,24,24);scroll.addView(body);setContentView(scroll);Ui.insetScreen(scroll);
        body.addView(Ui.text(this,"Favorites",26,Color.WHITE));
        // Owner, 28 Nov 2026: "Your words" inside Favorites opens the list of the user's own words.
        Button own=Ui.button(this,"Your words");own.setOnClickListener(v->startActivity(new android.content.Intent(this,PersonalWordsActivity.class)));body.addView(own);JSONArray words=SavedWords.all(this);if(words.length()==0)body.addView(Ui.text(this,"Save a word using the star in its word origin.",16,Color.WHITE));
        for(int i=0;i<words.length();i++){JSONObject o=words.optJSONObject(i);if(o==null)continue;String word=o.optString("word"),code=o.optString("language");Button b=Ui.button(this,word+" · "+code.toUpperCase(java.util.Locale.ROOT)+"  ×");b.setContentDescription(UiText.text(this,"Remove favorite")+" "+word);body.addView(b);b.setOnClickListener(v->{SavedWords.toggle(this,code,word);render();});}
        Button back=Ui.button(this,"Back");back.setOnClickListener(v->finish());body.addView(back);
    }
}
