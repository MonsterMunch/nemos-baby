package ie.dory.pocket;

import java.util.*;
import java.util.regex.*;

/** Exact source excerpts only. Values and dates are not interpreted as verified facts. */
final class KnowledgeEvidence {
    private static final String DATE="(?:\\d{1,2}\\s+(?:January|February|March|April|May|June|July|August|September|October|November|December)(?:\\s+\\d{4})?|\\d{4}-\\d{2}-\\d{2})";
    private static final String MONEY="(?:[€£$]\\s?\\d[\\d,.]*(?:\\s?(?:million|billion|k))?)";
    private static final Pattern DATE_PATTERN=Pattern.compile("(?i)\\b"+DATE+"\\b");
    private static final Pattern PROJECT=Pattern.compile("\\b(?:Project|Programme|Initiative) [\\p{Lu}][\\p{L}\\p{M}'’\\-]*(?: [\\p{Lu}][\\p{L}\\p{M}'’\\-]*){0,2}");
    private static final Pattern PROJECT_TITLE=Pattern.compile("\\b(?:Project|Programme|Initiative) [\\p{Lu}][\\p{L}\\p{M}'’\\-]*");
    private static final Pattern MOVE=Pattern.compile("(?i)\\b(?:opening|launch(?: date)?|pilot(?: opening)?|delivery(?: date)?)\\b[^.!?;]{0,80}?\\b(?:moved|changed|rescheduled)\\s+from\\s+("+DATE+")\\s+to\\s+("+DATE+")");
    private static final Pattern LAUNCH=Pattern.compile("(?i)\\b(?:pilot opens|launch(?: date)?(?: is| remains| on|:)?|pilot opening(?: is| remains| on|:)?|opening date(?: is| remains| on|:)?)\\s+("+DATE+")");
    private static final Pattern BUDGET=Pattern.compile("(?i)(?:\\bbudget(?:\\s+(?:is|still|remains|of|:))*\\s*("+MONEY+")|("+MONEY+")\\s+(?:launch\\s+)?budget)");
    private static final Pattern OLD_BUDGET=Pattern.compile("(?i)\\b(?:not the|original(?:ly proposed)?|reduced from|previous(?:ly proposed)?)\\s+("+MONEY+")\\b");
    private static final Pattern NEW_SUPPLIER=Pattern.compile("(?i:\\b(?:we selected|selected supplier is|supplier selected:)\\s+)([\\p{Lu}][\\p{L}\\p{M}'’\\-]*(?:\\s+[\\p{Lu}][\\p{L}\\p{M}'’\\-]*){0,3})");
    private static final Pattern PREF_SUPPLIER=Pattern.compile("(?i:\\bpreferred supplier is\\s+(?:fictional\\s+)?)([\\p{Lu}][\\p{L}\\p{M}'’\\-]*(?:\\s+[\\p{Lu}][\\p{L}\\p{M}'’\\-]*){0,3})");
    private static final Pattern PRICE_REPLACE=Pattern.compile("(?i)\\b(?:price|rate|fee)\\s+(?:of\\s+)?("+MONEY+")\\s+(?:from|effective)\\s+("+DATE+")[^.!?;]{0,50}?\\b(?:replacing|instead of)\\s+("+MONEY+")");
    private static final Pattern PRICE=Pattern.compile("(?i)(?:\\b(?:price|rate|fee)\\s+(?:of |is |at |remains )?("+MONEY+")|("+MONEY+")\\s+[^.!?;]{0,35}?\\bprice\\b)");
    private static final Pattern PREDICATE=Pattern.compile("(?i)^(works (?:for|with)|reports to|manages|owns|supplies|is part of|is located in|joined|selected|chairs|leads|coordinates|supports|founded|employs|uses|partnered with|is based in|has hired|buys from|purchases from|sells to|sources from|owns|is owned by|contains|produces|requires|depends on|converts into|is a type of|is a form of|causes|leads to|is harvested in|is grown in|is supplied by|is headquartered in|is located in|is converted into|is derived from|is used in|is an example of|is associated with)$");
    static final class Claim {
        final String topic,property,value,status,date,quote;final int start,end;
        Claim(String t,String p,String v,String status,String date,String q,int a,int b){topic=t;property=p;value=v;this.status=status;this.date=date;quote=q;start=a;end=b;}
    }
    static String topic(String title,String first){
        Matcher m=PROJECT_TITLE.matcher(title);if(m.find())return m.group();m=PROJECT.matcher(first);if(m.find())return m.group();String cleaned=title.replaceFirst("(?i)^DEMO · ","");int divider=cleaned.indexOf(" · ");return divider>0?cleaned.substring(0,divider):cleaned;
    }
    static String firstDate(String text){Matcher m=DATE_PATTERN.matcher(text);return m.find()?m.group():"";}
    static String predicate(String between){String s=between.trim();return PREDICATE.matcher(s).matches()?s:"";}
    private static Claim claim(String topic,String property,String value,String status,String text,int a,int b){
        int l=a,r=b;while(l>0&&a-l<120&&".!?;\n".indexOf(text.charAt(l-1))<0)l--;while(r<text.length()&&r-b<120&&".!?;\n".indexOf(text.charAt(r))<0)r++;
        String q=text.substring(l,r).trim();return new Claim(topic,property,value,status,firstDate(value),q,a,b);
    }
    static List<Claim> extract(String topic,String text){
        List<Claim> out=new ArrayList<>();if(topic.isEmpty())return out;
        Matcher replacement=PRICE_REPLACE.matcher(text);while(replacement.find()){
            Claim old=claim(topic,"Price",replacement.group(3),"Explicitly superseded",text,replacement.start(),replacement.end());out.add(old);
            Claim next=claim(topic,"Price",replacement.group(1),"Explicit replacement · unverified",text,replacement.start(),replacement.end());out.add(new Claim(next.topic,next.property,next.value,next.status,replacement.group(2),next.quote,next.start,next.end));
        }
        Matcher pricing=PRICE.matcher(text);while(pricing.find()){boolean covered=false;for(Claim c:out)if(pricing.start()>=c.start&&pricing.end()<=c.end){covered=true;break;}if(!covered)out.add(claim(topic,"Price",pricing.group(1)!=null?pricing.group(1):pricing.group(2),"Source assertion · unverified",text,pricing.start(),pricing.end()));}
        Matcher move=MOVE.matcher(text);while(move.find()){out.add(claim(topic,"Launch date",move.group(1),"Explicitly superseded",text,move.start(),move.end()));out.add(claim(topic,"Launch date",move.group(2),"Explicit replacement · unverified",text,move.start(),move.end()));}
        Matcher launch=LAUNCH.matcher(text);while(launch.find())out.add(claim(topic,"Launch date",launch.group(1),"Source assertion · unverified",text,launch.start(),launch.end()));
        Matcher budget=BUDGET.matcher(text);while(budget.find()){String value=budget.group(1)!=null?budget.group(1):budget.group(2);out.add(claim(topic,"Budget",value,"Source assertion · unverified",text,budget.start(),budget.end()));}
        Matcher old=OLD_BUDGET.matcher(text);while(old.find())out.add(claim(topic,"Budget",old.group(1),"Historical or unapproved · source wording",text,old.start(),old.end()));
        Matcher selected=NEW_SUPPLIER.matcher(text);while(selected.find())out.add(claim(topic,"Supplier",selected.group(1),"Selected · source assertion",text,selected.start(),selected.end()));
        Matcher preferred=PREF_SUPPLIER.matcher(text);while(preferred.find())out.add(claim(topic,"Supplier",preferred.group(1),"Provisional preference",text,preferred.start(),preferred.end()));
        Matcher dates=DATE_PATTERN.matcher(text);int n=0;while(dates.find()&&n++<6){boolean covered=false;for(Claim c:out)if(dates.start()>=c.start&&dates.end()<=c.end){covered=true;break;}if(!covered)out.add(claim(topic,"Date mention",dates.group(),"Date wording · unverified",text,dates.start(),dates.end()));}
        return out;
    }
    static String normalizedValue(String property,String value){
        String v=value.toLowerCase(Locale.ROOT).replaceAll("\\s+"," ").trim();if("Budget".equals(property)||"Price".equals(property))v=v.replace(",","").replace(" ","");
        return v;
    }

    private static final Pattern SPEAKER_LINE=Pattern.compile("(?m)^([\\p{Lu}][\\p{L}\\p{M}'’\\-]*(?: [\\p{Lu}][\\p{L}\\p{M}'’\\-]*){0,2}):\\s*");
    private static final Pattern COMMITMENT=Pattern.compile("(?i)\\b(?:I(?:'ll|’ll| will| am going to)|we(?:'ll|’ll| will)|[\\p{Lu}][\\p{L}\\p{M}'’\\-]+ will)\\s+[^.!?\\n;]{5,240}");
    static List<Claim> actions(String transcript,int offset,int end){
        List<Claim> out=new ArrayList<>();String source=transcript.substring(0,Math.min(end,transcript.length()));Matcher m=COMMITMENT.matcher(source);String owner="";Matcher speaker=SPEAKER_LINE.matcher(source);int speakerEnd=-1;String nextOwner="";boolean more=speaker.find();if(more){speakerEnd=speaker.end();nextOwner=speaker.group(1);}
        while(m.find()&&out.size()<40){while(more&&speakerEnd<=m.start()){owner=nextOwner;more=speaker.find();if(more){speakerEnd=speaker.end();nextOwner=speaker.group(1);}}
            if(m.start()<offset||m.end()>end)continue;String value=m.group();String lower=value.toLowerCase(Locale.ROOT);if(lower.matches("^(i|we) will not\\b.*")||lower.startsWith("i will never"))continue;
            int a=m.start(),b=m.end();int line=source.lastIndexOf('\n',a);if(line>=0&&a-line<=100)a=line+1;String quote=source.substring(a,b);
            String who=lower.startsWith("i ")||lower.startsWith("i'")||lower.startsWith("i’")?owner:"";
            if(who.matches("(?i)(speaker|unknown|participant)( \\d+)?"))who="";
            out.add(new Claim(who,"Action candidate",value,"Exact stated wording · review before confirming",firstDate(value),quote,a,b));
        }return out;
    }
    private KnowledgeEvidence(){}
}
