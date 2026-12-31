package ie.dory.pocket;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Conservative lexical candidate discovery. Never infers identity or truth. */
final class EntityCandidates {
    private static final String WORD="[\\p{Lu}][\\p{L}\\p{M}’'\\-]{1,39}";
    private static final Pattern MULTI=Pattern.compile("(?<![\\p{L}\\p{N}])"+WORD+"(?:[ \\t]+"+WORD+"){1,3}(?![\\p{L}\\p{N}])");
    private static final Pattern SINGLE=Pattern.compile("(?<=[\\p{Ll},] )"+WORD+"(?![\\p{L}\\p{N}])");
    private static final Pattern SPEAKER=Pattern.compile("(?<![\\p{L}\\p{N}])("+WORD+")\\s*:");
    private static final Set<String> OMIT=new HashSet<>(Arrays.asList("ai notes","full transcript","key decisions","action items","open questions","relevant facts","fictional demo","source","meeting","section","speaker","unknown","user","assistant","title","conversation","decision","note","notes","project","example","summary","transcript","location","date","time","owner","http","https","data","the","i"));
    static final class Mention {
        final int start,end; final String label,type;
        Mention(int start,int end,String label,String type){this.start=start;this.end=end;this.label=label;this.type=type;}
    }
    static String normalize(String s){return Normalizer.normalize(s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[’']","'").replaceAll("\\s+"," ").trim();}
    private static String type(String value){String key=normalize(value);
        if(key.startsWith("project "))return "Project name candidate";
        if(key.matches(".* (ltd|limited|inc|corp|corporation|gmbh|ag|llc|plc|university|bank)$"))return "Organisation name candidate";
        return "Name candidate";
    }
    static List<Mention> extract(String input){
        ArrayList<Mention> out=new ArrayList<>();Set<String> seen=new HashSet<>();
        Matcher multi=MULTI.matcher(input);while(multi.find()&&out.size()<16){String v=multi.group();String n=normalize(v);if(n.length()>100||OMIT.contains(n)||n.startsWith("fictional demo")||!seen.add(n))continue;out.add(new Mention(multi.start(),multi.end(),v,type(v)));}
        Matcher speaker=SPEAKER.matcher(input);while(speaker.find()&&out.size()<24){String v=speaker.group(1),n=normalize(v);if(OMIT.contains(n)||!seen.add(n))continue;out.add(new Mention(speaker.start(1),speaker.end(1),v,"Speaker label candidate"));}
        Matcher single=SINGLE.matcher(input);while(single.find()&&out.size()<32){String v=single.group(),n=normalize(v);if(n.length()<4||OMIT.contains(n)||!seen.add(n))continue;boolean covered=false;for(Mention m:out)if(single.start()>=m.start&&single.end()<=m.end){covered=true;break;}if(!covered)out.add(new Mention(single.start(),single.end(),v,"Name candidate"));}
        out.sort(Comparator.comparingInt(m->m.start));return out;
    }
    /** A spelling resemblance is only a question, never a merge. */
    static boolean resembles(String x,String y){
        x=normalize(x);y=normalize(y);if(x.equals(y))return true;
        String a=Normalizer.normalize(x,Normalizer.Form.NFD).replaceAll("\\p{M}",""),b=Normalizer.normalize(y,Normalizer.Form.NFD).replaceAll("\\p{M}","");if(a.equals(b))return true;
        if(x.length()>=6&&y.length()>=6&&(x.equals("c"+y)||y.equals("c"+x)))return true;
        if(Math.min(x.length(),y.length())<5||Math.abs(x.length()-y.length())>1)return false;
        int i=0,j=0,edits=0;while(i<x.length()&&j<y.length()){if(x.charAt(i)==y.charAt(j)){i++;j++;continue;}if(++edits>1)return false;if(x.length()>=y.length())i++;if(y.length()>=x.length())j++;}
        return edits+x.length()-i+y.length()-j<=1;
    }
    private EntityCandidates(){}
}
