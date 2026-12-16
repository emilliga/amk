package com.emili.adaptivekeyboard;
import android.app.*;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class PersonalWordsActivity extends Activity {
    private List<PersonalVocabulary.Language> languages;
    private LinearLayout body,wordList;
    private Spinner picker;
    private EditText search;
    @Override public void onCreate(Bundle saved){super.onCreate(saved);languages=PersonalVocabulary.load(this);render();}
    private void render(){
        ScrollView scroll=Ui.scrollbars(new ScrollView(this));scroll.setBackgroundColor(Ui.PAPER);
        body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(22),dp(24),dp(22),dp(32));scroll.addView(body);setContentView(scroll);Ui.insetScreen(scroll);
        TextView title=Ui.text(this,"Your own languages",28,Ui.INK);Ui.bold(title);add(title,0);
        add(Ui.text(this,"Name a personal vocabulary, add your words or slang, and turn it on for suggestions. Words stay on this device.",15,Ui.INK),12);
        CheckBox learn=new CheckBox(this);learn.setText(UiText.text(this,"Learn new words automatically (after 3 uses)"));learn.setChecked(PersonalVocabulary.learningEnabled(this));
        learn.setOnCheckedChangeListener((b,on)->PersonalVocabulary.setLearningEnabled(this,on));add(learn,12);
        Button create=Ui.button(this,"Create a language");create.setOnClickListener(v->nameDialog(null));add(create,16);
        if(languages.isEmpty()){add(Ui.text(this,"Create your first language to start adding words.",15,Ui.INK),20);return;}
        picker=new Spinner(this);List<String> names=new ArrayList<>();for(PersonalVocabulary.Language l:languages)names.add(UiText.text(this,l.name)+" · "+l.words.size()+" "+UiText.text(this,"words"));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names);picker.setAdapter(adapter);add(picker,12);
        CheckBox enabled=new CheckBox(this);enabled.setText(UiText.text(this,"Use this language in suggestions"));add(enabled,8);
        picker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(android.widget.AdapterView<?> p){}
            public void onItemSelected(android.widget.AdapterView<?> p,View v,int pos,long id){enabled.setOnCheckedChangeListener(null);enabled.setChecked(current().enabled);enabled.setOnCheckedChangeListener((b,on)->{current().enabled=on;persist();});renderWords();}
        });
        Button addWord=Ui.button(this,"Add a word");addWord.setOnClickListener(v->wordDialog(null,getIntent().getStringExtra("word")));add(addWord,10);
        Button rename=Ui.button(this,"Rename this language");rename.setOnClickListener(v->nameDialog(current()));add(rename,10);
        Button remove=Ui.button(this,"Delete this language");remove.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(UiText.text(this,"Delete")+" · "+current().name).setMessage(UiText.text(this,"Its saved words will be deleted from this device.")).setNegativeButton(UiText.text(this,"Cancel"),null).setPositiveButton(UiText.text(this,"Delete"),(d,w)->{PersonalVocabulary.Language gone=current();languages.remove(gone);for(PersonalVocabulary.Entry e:gone.words)PersonalVocabulary.forgetCount(this,e.word);persist();render();}).show());add(remove,10);
        search=new EditText(this);search.setHint(UiText.text(this,"Search your words"));search.setSingleLine(true);add(search,16);
        wordList=new LinearLayout(this);wordList.setOrientation(LinearLayout.VERTICAL);add(wordList,8);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){renderWords();}public void afterTextChanged(Editable e){}});
        if(getIntent().hasExtra("word")){String word=getIntent().getStringExtra("word");getIntent().removeExtra("word");wordDialog(null,word);}
    }
    private PersonalVocabulary.Language current(){return languages.get(Math.max(0,picker.getSelectedItemPosition()));}
    private void persist(){PersonalVocabulary.save(this,languages);}
    private void nameDialog(PersonalVocabulary.Language language){
        if(language==null&&languages.size()>=32){toast("You can create up to 32 personal languages");return;}
        EditText input=new EditText(this);input.setSingleLine(true);input.setHint(UiText.text(this,"For example: Emilio’s words"));if(language!=null)input.setText(language.name);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(UiText.text(this,language==null?"Name your language":"Rename language")).setView(input).setNegativeButton(UiText.text(this,"Cancel"),null).setPositiveButton(UiText.text(this,"Save"),null).create();
        dialog.setOnShowListener(x->dialog.getButton(-1).setOnClickListener(v->{
            String name=input.getText().toString().trim();if(name.isEmpty()||name.length()>40){input.setError(UiText.text(this,"Use 1–40 characters"));return;}
            for(PersonalVocabulary.Language l:languages)if(l!=language&&l.name.equalsIgnoreCase(name)){input.setError(UiText.text(this,"That name already exists"));return;}
            if(language==null)languages.add(new PersonalVocabulary.Language("personal:"+UUID.randomUUID(),name));else language.name=name;
            persist();dialog.dismiss();render();
        }));dialog.show();
    }
    private void wordDialog(PersonalVocabulary.Entry entry,String initial){
        PersonalVocabulary.Language language=current();
        if(entry==null&&language.words.size()>=10000){toast("This language holds up to 10,000 words");return;}
        LinearLayout fields=new LinearLayout(this);fields.setOrientation(LinearLayout.VERTICAL);fields.setPadding(dp(18),0,dp(18),0);
        EditText word=new EditText(this);word.setSingleLine(true);word.setHint(UiText.text(this,"Word or short phrase"));word.setText(entry!=null?entry.word:initial==null?"":initial);fields.addView(word);
        EditText english=new EditText(this);english.setSingleLine(true);english.setHint(UiText.text(this,"English meaning (optional)"));if(entry!=null)english.setText(entry.english);fields.addView(english);
        fields.addView(Ui.text(this,"An English meaning enables dictionary translations into your selected languages. You control what is saved.",13,Ui.INK));
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(entry==null?UiText.text(this,"Add a word")+" · "+language.name:UiText.text(this,"Edit word")).setView(fields).setNegativeButton(UiText.text(this,"Cancel"),null).setPositiveButton(UiText.text(this,"Save"),null);
        if(entry!=null)builder.setNeutralButton(UiText.text(this,"Delete"),(d,w)->{language.words.remove(entry);PersonalVocabulary.forgetCount(this,entry.word);persist();renderWords();});
        AlertDialog dialog=builder.create();dialog.setOnShowListener(x->dialog.getButton(-1).setOnClickListener(v->{
            String value=word.getText().toString().trim(),meaning=english.getText().toString().trim();
            if(value.isEmpty()||value.length()>80){word.setError(UiText.text(this,"Use 1–80 characters"));return;}
            if(meaning.length()>80){english.setError(UiText.text(this,"Use at most 80 characters"));return;}
            for(PersonalVocabulary.Entry existing:language.words)if(existing!=entry&&existing.word.equalsIgnoreCase(value)){word.setError(UiText.text(this,"This word already exists; edit it below"));return;}
            if(entry==null)language.words.add(new PersonalVocabulary.Entry(value,meaning));else{entry.word=value;entry.english=meaning;}
            persist();dialog.dismiss();renderWords();
        }));dialog.show();
    }
    private void renderWords(){
        if(wordList==null||picker==null)return;wordList.removeAllViews();String query=search==null?"":LanguageEngine.fold(search.getText().toString());int shown=0;
        for(PersonalVocabulary.Entry entry:current().words)if(LanguageEngine.fold(entry.word).contains(query)){
            if(shown++==100)break;Button b=Ui.rawButton(this,entry.word+(entry.english.isEmpty()?"":" · "+entry.english)+(entry.learned?" · "+UiText.text(this,"learned"):""));b.setOnClickListener(v->wordDialog(entry,null));wordList.addView(b,new LinearLayout.LayoutParams(-1,dp(52)));
        }
        TextView footer=Ui.text(this,shown==0?"No saved words match.":shown>100?"Showing 100 matches. Refine your search.":"Tap a word to edit or delete it.",13,Ui.INK);wordList.addView(footer);
    }
    private void add(View v,int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,v instanceof Button?dp(52):-2);p.topMargin=dp(top);body.addView(v,p);}
    private int dp(int n){return Ui.dp(this,n);}
    private void toast(String s){Toast.makeText(this,UiText.text(this,s),Toast.LENGTH_LONG).show();}
}
