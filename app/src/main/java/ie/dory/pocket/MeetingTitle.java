package ie.dory.pocket;

import java.util.Locale;

final class MeetingTitle {
    private static final int LIMIT=96;
    static boolean generic(String title){return title==null||title.trim().isEmpty()||title.trim().equalsIgnoreCase("meeting")||title.trim().toLowerCase(Locale.ROOT).startsWith("meeting · ");}
    static String clean(String value){
        if(value==null)return "";
        String line=value.trim().split("\\R",2)[0].replaceFirst("(?i)^\\s*(?:title\\s*:\\s*)","").replaceAll("^[#*\\s\"'“]+|[#*\\s\"'”]+$","").replaceAll("\\s+"," ").trim();
        if(line.codePointCount(0,line.length())>LIMIT){int end=line.offsetByCodePoints(0,LIMIT);int stop=line.lastIndexOf(' ',end);line=line.substring(0,stop>LIMIT/2?stop:end).trim();}
        return line;
    }
    static String fallback(String transcript){String cleaned=clean(transcript==null?"":transcript.replaceAll("\\s+"," "));return generic(cleaned)?"Untitled meeting":cleaned;}
}
