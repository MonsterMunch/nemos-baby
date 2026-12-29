package ie.dory.pocket;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure, host-testable policy. Token estimates are deliberately conservative, not tokenizer output. */
final class InferencePolicy {
    static final int CONTEXT = 4096;
    static final int MIN_OUTPUT = 256;
    static final int TEMPLATE_RESERVE = 192;
    static final long FIRST_PROGRESS_MS=90000, IDLE_MS=45000, TOTAL_MS=600000;
    private static final Pattern RANGE=Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)");
    private InferencePolicy() {}
    static int estimatedTokens(String value) {
        if(value==null||value.isEmpty())return 12;
        long bytes=value.getBytes(StandardCharsets.UTF_8).length;
        return (int)Math.min(Integer.MAX_VALUE,12+(bytes+2)/3);
    }
    static int outputBudget(int requested,int promptEstimate) {
        return Math.max(0,Math.min(Math.max(MIN_OUTPUT,requested),CONTEXT-TEMPLATE_RESERVE-promptEstimate));
    }
    static int historyBudget(int promptEstimate,int output) {
        return Math.max(0,CONTEXT-TEMPLATE_RESERVE-promptEstimate-output);
    }
    static int threads(int requested,int available) {
        return Math.max(1,Math.min(Math.max(1,available),Math.min(8,requested)));
    }
    static boolean validRange(String header,long offset,long expected,long length) {
        if(header==null||offset<0||expected<=0)return false;
        Matcher m=RANGE.matcher(header);
        if(!m.matches())return false;
        try{
            long start=Long.parseLong(m.group(1)),end=Long.parseLong(m.group(2)),total=Long.parseLong(m.group(3));
            return start==offset&&total==expected&&end>=start&&end==total-1&&(length<0||length==end-start+1);
        }catch(NumberFormatException e){return false;}
    }
    static boolean hasProgress(String answer,String reasoning,String finish) {
        return (answer!=null&&!answer.isEmpty())||(reasoning!=null&&!reasoning.isEmpty())||(finish!=null&&!finish.isEmpty());
    }
    static String timeout(long elapsed,long idle,boolean receivedProgress) {
        if(elapsed>=TOTAL_MS)return "Timed out after 10 minutes";
        if(idle>=(receivedProgress?IDLE_MS:FIRST_PROGRESS_MS))return receivedProgress?"Stalled: no model output for 45s":"No model output after 90s";
        return null;
    }
    static boolean profanitySignal(String value){return value!=null&&Pattern.compile("(?i)\\b(?:fuck(?:ing|ed|s)?|shit(?:ty)?|bullshit|damn(?:ed)?|asshole|bastard|crap)\\b").matcher(value).find();}
    static double charsPerSecond(int chars,long answerMs) {
        return chars>0&&answerMs>0?chars*1000.0/answerMs:0.0;
    }
}
