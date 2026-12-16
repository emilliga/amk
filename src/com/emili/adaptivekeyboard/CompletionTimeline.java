package com.emili.adaptivekeyboard;

/** One pass through the selected languages, followed by the closing screen. */
final class CompletionTimeline {
    private final long[] starts,durations;
    final long totalDuration;
    CompletionTimeline(String[] phrases){
        if(phrases.length==0)throw new IllegalArgumentException("At least one phrase is required");
        starts=new long[phrases.length];durations=new long[phrases.length];long total=0;
        for(int i=0;i<phrases.length;i++){
            starts[i]=total;
            durations[i]=350+phrases[i].codePointCount(0,phrases[i].length())*38L+2800;
            total+=durations[i];
        }
        totalDuration=total;
    }
    int pageAt(long elapsed){
        for(int i=0;i<starts.length;i++)if(elapsed<starts[i]+durations[i])return i;
        return -1;
    }
    long pageElapsed(int page,long elapsed){return Math.max(0,elapsed-starts[page]);}
    long remaining(int page,long elapsed){return Math.max(1,starts[page]+durations[page]-elapsed);}
}
