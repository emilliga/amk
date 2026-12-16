package com.emili.adaptivekeyboard;
public final class TesterUpgradeTest {
 private static int checks;
 private static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
 public static void main(String[] args){
  CompletionTimeline single=new CompletionTimeline(new String[]{"One"});
  check(single.pageAt(0)==0&&single.pageAt(single.totalDuration-1)==0,"single completion language is shown once");
  check(single.pageAt(single.totalDuration)==-1&&single.pageAt(single.totalDuration*2)==-1,"single language advances to closure without looping");
  CompletionTimeline multiple=new CompletionTimeline(new String[]{"One","Two","Three"});
  check(multiple.pageAt(single.totalDuration)==1&&multiple.pageElapsed(1,single.totalDuration)==0,"next language begins at its own typing origin");
  check(multiple.pageAt(single.totalDuration*2)==2,"all selected languages are visited in order");
  check(multiple.pageAt(multiple.totalDuration-1)==2&&multiple.pageAt(multiple.totalDuration)==-1,"last phrase finishes before automatic closure");
  check(multiple.pageAt(Long.MAX_VALUE)==-1,"delayed redraw never wraps to the first language");
  check(multiple.remaining(0,0)==single.totalDuration&&multiple.remaining(0,single.totalDuration-1)==1,"reduced motion schedules each page boundary");
  check(new CompletionTimeline(new String[]{"\uD83D\uDC41"}).totalDuration==350+38+2800,"typing duration counts Unicode code points");
  SuggestionEdit edit=SuggestionEdit.plan("say hel","","","hel","hello",true);
  check(edit.text.equals("hello ")&&edit.before==3&&edit.after==0&&edit.automaticSpace,"append one prose space");
  edit=SuggestionEdit.plan("hel",""," there","hel","hello",true);
  check(edit.text.equals("hello ")&&edit.after==1,"consume existing space so cursor is ready for the next word");
  check(SuggestionEdit.plan("hel","",",","hel","hello",true).text.equals("hello"),"preserve existing punctuation");
  check(SuggestionEdit.plan("hel","","\n","hel","hello",true).text.equals("hello"),"preserve newline");
  check(SuggestionEdit.plan("hel","","","hel","hello",false).text.equals("hello"),"URL/email identifiers do not gain spaces");
  check(SuggestionEdit.plan("hello","","","hel","hello",true)==null,"stale prefix rejected");
  check(SuggestionEdit.plan("shell","","","hell","hello",true)==null,"reject inside word");
  check(SuggestionEdit.plan("hel","selected","","hel","hello",true)==null,"reject selection");
  check(SuggestionEdit.plan("hel","","lo","hel","hello",true)==null,"reject middle of word");
  check(SuggestionEdit.plan("hel","","3","hel","hello",true)==null,"reject numeric continuation");
  check(SuggestionEdit.plan("say thank y","","","thank y","thank you",true).text.equals("thank you "),"phrase completion");
  check(SuggestionEdit.closingPunctuation(",")&&SuggestionEdit.closingPunctuation("!")&&!SuggestionEdit.closingPunctuation("¿")&&!SuggestionEdit.closingPunctuation("'"),"only closing punctuation absorbs owned space");
  EditMemory undo=new EditMemory();undo.remember("say ","next","hello ","hel ",1000);
  check(undo.valid("say hello ","next",1001)&&undo.deleteCount()==6&&undo.restore().equals("hel "),"undo exact insertion");
  check(!undo.valid("say hello ","changed",1001),"undo rejects changed following text");
  check(!undo.valid("other hello ","next",1001),"undo rejects moved cursor context");
  check(!undo.valid("say hello x","next",1001),"undo rejects later typing");
  check(!undo.valid("say hello ","next",16000),"undo expires");
  undo.clear();check(!undo.valid("say hello ","next",1002),"undo clears between editors");
  check(WordReplacement.plan("say thank you ","","","thank you","gracias",false,false).insert.equals("gracias "),"replace complete phrase");
  check(WordReplacement.plan("say gracias, ",""," next","gracias","thank you",false,false).insert.equals("thank you, "),"phrase translation preserves punctuation");
  check(WordReplacement.plan("unthank you ","","","thank you","gracias")==null,"phrase replacement boundary");
  check(ConversationPolicy.preferredConcept("es","bastante","tengo bastante ","").equals("enough"),"sufficient quantity context");
  check(ConversationPolicy.preferredConcept("es","bastante","es bastante"," bueno").equals("quite"),"degree before adjective");
  check(ConversationPolicy.preferredConcept("es","bastante","bastante ","").isEmpty(),"ambiguous context is not invented");
  check(ConversationPolicy.commonShared(219,192)&&!ConversationPolicy.commonShared(9822,192),"Spanish-Portuguese amigo versus borrowed English");
  check(!ConversationPolicy.commonShared(10104,88),"English subtitle hola cannot add a common label");
  check(ConversationPolicy.validSelection("hola")&&ConversationPolicy.validSelection("thank you")&&ConversationPolicy.validSelection("köszönöm")&&!ConversationPolicy.validSelection("hello\nthere")&&!ConversationPolicy.validSelection("a123"),"Unicode phrase selection validation");
  check(WordReplacement.plan("quanto custa? ","","","quanto custa?","how much",false,false).insert.equals("how much "),"phrase carrying its own punctuation can be replaced");
  check(WordReplacement.matchingEnd("thank you! ","thank you")==9&&WordReplacement.matchingEnd("mennyibe kerül? ","mennyibe kerül?")==15,"phrase detection preserves own punctuation and strips only suffix");
  check(WordReplacement.plan("how much? ","","","how much","quanto custa?",false,false).insert.equals("quanto custa? "),"phrase punctuation is not duplicated");
  System.out.println(checks+" Android tester-upgrade regression checks passed");
 }
}
