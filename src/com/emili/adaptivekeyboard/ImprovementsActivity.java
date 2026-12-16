package com.emili.adaptivekeyboard;
import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.graphics.Color;
import android.text.InputFilter;
import android.view.Gravity;
import android.widget.*;
/** Explicit suggestions: retain a private draft and hand sending to the user's email app. */
public final class ImprovementsActivity extends Activity {
    private EditText suggestion;
    private String text(String s){return UiText.text(this,s);}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        ScrollView scroll=Ui.scrollbars(new ScrollView(this));scroll.setBackgroundColor(Color.BLACK);LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);int pad=Ui.dp(this,22);body.setPadding(pad,pad,pad,pad);scroll.addView(body);setContentView(scroll);Ui.insetScreen(scroll);
        TextView title=Ui.text(this,"Help us improve AMK",26,Color.WHITE);Ui.bold(title);body.addView(title);
        suggestion=new EditText(this);suggestion.setTextColor(Color.WHITE);suggestion.setHintTextColor(Color.LTGRAY);suggestion.setHint(text("Your suggestions"));suggestion.setGravity(Gravity.TOP|Gravity.START);suggestion.setMinLines(6);suggestion.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);suggestion.setFilters(new InputFilter[]{new InputFilter.LengthFilter(5000)});suggestion.setText(state==null?getPreferences(0).getString("draft",""):state.getString("draft",""));body.addView(suggestion,new LinearLayout.LayoutParams(-1,-2));
        Button send=Ui.button(this,"Send suggestion");body.addView(send);send.setOnClickListener(v->{String message=suggestion.getText().toString().trim();if(message.isEmpty()){suggestion.setError(text("Write a suggestion first"));return;}saveDraft();
            Uri address=Uri.parse("mailto:dealbaemilio@gmail.com?subject="+Uri.encode("AMK Android improvements")+"&body="+Uri.encode(message));
            try{startActivity(new Intent(Intent.ACTION_SENDTO,address));}catch(ActivityNotFoundException e){new android.app.AlertDialog.Builder(this).setMessage(text("Email your suggestion to")+" dealbaemilio@gmail.com").setPositiveButton(text("Copy suggestion"),(d,w)->{((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("AMK suggestion",message));}).setNegativeButton(text("Close"),null).show();}
        });
        TextView help=Ui.text(this,"Your email app opens so you can send your suggestion to the AMK team. Your draft stays here until you clear it.",14,Color.LTGRAY);body.addView(help);
        Button clear=Ui.button(this,"Clear draft");body.addView(clear);clear.setOnClickListener(v->{suggestion.setText("");saveDraft();});
    }
    private void saveDraft(){if(suggestion!=null)getPreferences(0).edit().putString("draft",suggestion.getText().toString()).apply();}
    @Override protected void onPause(){saveDraft();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("draft",suggestion.getText().toString());}
}
