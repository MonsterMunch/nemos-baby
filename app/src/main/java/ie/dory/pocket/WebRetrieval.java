package ie.dory.pocket;

import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import java.io.IOException;
import java.net.URI;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Keyless search-excerpt retrieval. No chat history or inference leaves the device. */
final class WebRetrieval {
    private static final String ENDPOINT="https://html.duckduckgo.com/html/";
    private WebRetrieval(){}
    static boolean safeLink(String value){
        try {
            URI uri=new URI(value);
            String scheme=uri.getScheme(),host=uri.getHost();
            return ("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))
                &&host!=null&&!host.isEmpty()&&uri.getUserInfo()==null;
        }catch(Exception e){return false;}
    }
    private static String target(String url){
        try{
            Uri u=Uri.parse(url);
            String host=u.getHost(),path=u.getPath();
            if(host!=null&&(host.equalsIgnoreCase("duckduckgo.com")||host.toLowerCase(Locale.ROOT).endsWith(".duckduckgo.com"))
                &&path!=null&&path.startsWith("/l/")){
                String direct=u.getQueryParameter("uddg");if(direct!=null)url=direct;
            }
        }catch(Exception ignored){}
        return safeLink(url)?url:"";
    }
    private static String cap(String value,int max){
        String clean=value.replaceAll("\\s+"," ").trim();
        if(clean.length()<=max)return clean;
        int end=max;if(Character.isHighSurrogate(clean.charAt(end-1)))end--;
        return clean.substring(0,end)+"…";
    }
    static JSONArray search(String query)throws IOException{
        try{
            Document page=Jsoup.connect(ENDPOINT).userAgent("NemosBaby Android").timeout(12000)
                .maxBodySize(512*1024).followRedirects(false).data("q",query).post();
            JSONArray results=new JSONArray();Set<String> seen=new HashSet<>();
            for(Element row:page.select(".result")){
                if(row.hasClass("result--ad"))continue;
                Element link=row.selectFirst("a.result__a"),snippet=row.selectFirst(".result__snippet");
                if(link==null||snippet==null)continue;
                String url=target(link.absUrl("href")),title=cap(link.text(),120),excerpt=cap(snippet.text(),360);
                if(url.isEmpty()||url.length()>2048||title.isEmpty()||excerpt.isEmpty()||!seen.add(url))continue;
                results.put(new JSONObject().put("url",url).put("title",title).put("excerpt",excerpt));
                if(results.length()>=4)break;
            }
            if(results.length()==0)throw new IOException("No web excerpts returned. Search may be unavailable; enable Web to retry, or retry offline.");
            return results;
        }catch(IOException e){
            if(e.getMessage()!=null&&e.getMessage().startsWith("No web excerpts"))throw e;
            throw new IOException("Web search unavailable. Enable Web to retry, or retry offline.");
        }catch(Exception e){throw new IOException("Web search unavailable. Enable Web to retry, or retry offline.");}
    }
    static String evidence(JSONArray results){
        StringBuilder data=new StringBuilder();
        for(int i=0;i<results.length();i++){
            JSONObject r=results.optJSONObject(i);if(r==null)continue;
            data.append("[").append(i+1).append("] ").append(JSONObject.quote(r.optString("title"))).append(": ").append(JSONObject.quote(r.optString("excerpt"))).append("\n");
        }
        return data.toString();
    }
}
