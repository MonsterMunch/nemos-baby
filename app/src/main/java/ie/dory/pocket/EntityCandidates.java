package ie.dory.pocket;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Bounded, exact-span candidate discovery. It does not infer a person's identity. */
final class EntityCandidates {
    private static final String WORD="[\\p{Lu}][\\p{L}\\p{M}’'\\-]{1,39}";
    private static final String NAME=WORD+"(?:[ \\t]+"+WORD+"){0,3}";
    private static final Pattern MULTI=Pattern.compile("(?<![\\p{L}\\p{N}])"+WORD+"(?:[ \\t]+"+WORD+"){1,3}(?![\\p{L}\\p{N}])");
    private static final Pattern SINGLE=Pattern.compile("(?<![\\p{L}\\p{N}])"+WORD+"(?![\\p{L}\\p{N}])");
    private static final Pattern SPEAKER=Pattern.compile("(?<![\\p{L}\\p{N}])("+NAME+")\\s*:");
    private static final Pattern PROJECT=Pattern.compile("(?<![\\p{L}\\p{N}])(?:Project|Programme|Program|Initiative) "+WORD+"(?: "+WORD+"){0,2}");
    private static final Pattern CONTEXT=Pattern.compile("(?i:\\b(?:met|called|contacted|named|with|from|by|at|in|to|manages|owns|selected|reports to|works for|works with|supplier is|venue is)\\s+)("+NAME+")");
    private static final Pattern CONCEPT=Pattern.compile("(?i)\\b(?:graph retrieval|entity resolution|semantic search|machine learning|artificial intelligence|accessibility inspection|offline payments?|card payments?|volunteer training|supplier selection|data protection|test automation|knowledge graph|conspicuous consumption|status signalling|status signaling|veblen goods?|positional goods?|luxury goods?|vanilla planifolia|hand pollination|glucovanillin|vanillin|curing|supply chain|price elasticity|carbon dioxide|photosynthesis|natural selection|renewable energy|gross domestic product|interest rates?|inflation|machine translation|neural networks?)\\b");
    // Conservative exact-span noun phrases adjacent to relationship wording, including lower-case concepts.
    private static final Pattern LOWER_REL=Pattern.compile("(?i)\\b([a-z][a-z-]{2,}(?: [a-z][a-z-]{2,}){0,2})\\s+(?:is a type of|is a form of|is derived from|is used in|contains|produces|requires|depends on|converts into|causes)\\s+([a-z][a-z-]{2,}(?: [a-z][a-z-]{2,}){0,2})\\b");
    private static final Set<String> OMIT=new HashSet<>(Arrays.asList("ai notes","full transcript","key decisions","action items","open questions","relevant facts","fictional demo","source","meeting","section","speaker","unknown","user","assistant","title","conversation","decision","note","notes","project","example","summary","transcript","location","date","time","owner","http","https","data","the","i","we","it","our","this","that","if","let","let's","confirmed","decision","open question","january","february","march","april","may","june","july","august","september","october","november","december","monday","tuesday","wednesday","thursday","friday","saturday","sunday","fictional","demo","ai","no","yes","first","last","next","will","please"));
    static final class Mention {
        final int start,end; final String label,type;
        Mention(int start,int end,String label,String type){this.start=start;this.end=end;this.label=label;this.type=type;}
    }
    static String normalize(String s){return Normalizer.normalize(s,Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replaceAll("[’']","'").replaceAll("[\\p{Punct}&&[^'\\-]]"," ").replaceAll("\\s+"," ").trim();}
    private static boolean omit(String value){String key=normalize(value);return key.length()<2||key.length()>100||OMIT.contains(key)||key.startsWith("fictional demo")||key.matches("(speaker|unknown|participant|person|voice)( \\d+)?")||key.matches(".*\\b(?:january|february|march|april|may|june|july|august|september|october|november|december)\\b.*");}
    private static String type(String value){String key=normalize(value);
        if(key.matches("^(project|programme|program|initiative) .+"))return "Project name candidate";
        if(key.matches(".* (ltd|limited|inc|corp|corporation|gmbh|ag|llc|plc|university|bank|roasters|beans|systems|technologies|group|foundation)$"))return "Organisation name candidate";
        if(key.matches(".* (hall|library|street|road|park|airport|station|square|city|county|centre|center)$"))return "Place name candidate";
        return "Name candidate";
    }
    static int kind(String type){return type.startsWith("Project")?1:type.startsWith("Organisation")?2:type.startsWith("Speaker")?3:type.startsWith("Person")?4:type.startsWith("Place")?5:type.startsWith("Concept")?6:0;}
    static String kindLabel(int kind){return kind==1?"Project":kind==2?"Organisation":kind==3?"Speaker label":kind==4?"Person":kind==5?"Place":kind==6?"Concept":"Name";}
    static String confidence(int kind){return kind==0?"Low · capitalization only":kind==3?"Medium · named speaker syntax":"Medium · contextual or lexical pattern";}
    private static void add(List<Mention> out,String input,int a,int b,String typed){
        if(out.size()>=48||a<0||b<=a||b>input.length())return;String v=input.substring(a,b);if(omit(v))return;
        for(Mention m:out)if(a<m.end&&b>m.start)return;
        out.add(new Mention(a,b,v,typed==null?type(v):typed));
    }
    static List<Mention> extract(String input){
        ArrayList<Mention> out=new ArrayList<>();Set<String> namedSpeakers=new HashSet<>();
        Matcher project=PROJECT.matcher(input);while(project.find())add(out,input,project.start(),project.end(),"Project name candidate");
        Matcher speaker=SPEAKER.matcher(input);while(speaker.find()){String v=speaker.group(1);if(omit(v))continue;namedSpeakers.add(normalize(v));add(out,input,speaker.start(1),speaker.end(1),"Person name candidate");}
        Matcher concept=CONCEPT.matcher(input);while(concept.find())add(out,input,concept.start(),concept.end(),"Concept candidate");
        Matcher lower=LOWER_REL.matcher(input);while(lower.find()){for(int group=1;group<=2;group++){String phrase=lower.group(group);if(!phrase.matches("(?i).*(?:\\bthe\\b|\\ba\\b|\\ban\\b|\\bthis\\b|\\bthat\\b) .*"))add(out,input,lower.start(group),lower.end(group),"Concept candidate");}}
        Matcher multi=MULTI.matcher(input);while(multi.find())add(out,input,multi.start(),multi.end(),null);
        Matcher context=CONTEXT.matcher(input);while(context.find()){if(context.groupCount()>0){int a=context.start(1),b=context.end(1);String v=input.substring(a,b);String typed=type(v);if(namedSpeakers.contains(normalize(v)))typed="Person name candidate";else if(typed.equals("Name candidate")&&context.group().toLowerCase(Locale.ROOT).startsWith("at "))typed="Place name candidate";add(out,input,a,b,typed);}}
        Matcher single=SINGLE.matcher(input);while(single.find()){String v=single.group();boolean known=namedSpeakers.contains(normalize(v));if(!known&&(v.length()<4||single.start()==0||!Character.isLowerCase(input.charAt(Math.max(0,single.start()-2)))))continue;add(out,input,single.start(),single.end(),known?"Person name candidate":null);}
        out.sort(Comparator.comparingInt(m->m.start));return out;
    }
    /** A spelling resemblance is only a question, never a merge. */
    static boolean resembles(String x,String y){
        x=normalize(x);y=normalize(y);if(x.equals(y))return true;
        String a=Normalizer.normalize(x,Normalizer.Form.NFD).replaceAll("\\p{M}",""),b=Normalizer.normalize(y,Normalizer.Form.NFD).replaceAll("\\p{M}","");if(a.equals(b))return true;
        if(a.length()>=6&&b.length()>=6&&(a.equals("c"+b)||b.equals("c"+a)))return true;
        if(Math.min(a.length(),b.length())<5||Math.abs(a.length()-b.length())>1)return false;
        int i=0,j=0,edits=0;while(i<a.length()&&j<b.length()){if(a.charAt(i)==b.charAt(j)){i++;j++;continue;}if(++edits>1)return false;if(a.length()>=b.length())i++;if(b.length()>=a.length())j++;}
        return edits+a.length()-i+b.length()-j<=1;
    }
    private EntityCandidates(){}
}
