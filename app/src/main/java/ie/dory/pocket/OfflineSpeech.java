package ie.dory.pocket;

import android.speech.tts.Voice;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Shared production and device-QA offline voice selection and bounded utterances. */
final class OfflineSpeech {
    static boolean installedEnglish(Voice voice){
        return voice!=null&&!voice.isNetworkConnectionRequired()
            &&(voice.getFeatures()==null||!voice.getFeatures().contains("notInstalled"))
            &&"en".equals(voice.getLocale().getLanguage());
    }
    static Voice choose(Set<Voice> voices){
        Voice selected=null;
        if(voices!=null)for(Voice voice:voices)if(installedEnglish(voice)&&(selected==null||voice.getQuality()>selected.getQuality()))selected=voice;
        return selected;
    }
    static List<String> chunks(String text,int limit){
        if(limit<2)throw new IllegalArgumentException("Speech limit too small");
        ArrayList<String> result=new ArrayList<>();
        for(int start=0;start<text.length();){
            int end=Math.min(start+limit,text.length());
            if(end<text.length()){
                int cut=text.lastIndexOf(' ',end);
                if(cut>start+limit/2)end=cut;
                else if(Character.isHighSurrogate(text.charAt(end-1)))end--;
            }
            result.add(text.substring(start,end));start=end;
        }
        return result;
    }
}
