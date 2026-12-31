package ie.dory.pocket;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/** Explicit user-initiated public Wikipedia downloads. No private query or document leaves the phone. */
final class TutorialWikipedia {
    static final String[] PAGES={"Veblen good","Conspicuous consumption","Gucci","Kering","Vanilla"};
    static final String PART="wiki-v1";
    static String origin(String page){return GuidedDemo.PREFIX+"wiki:"+page;}
    static final class Article {
        final String title,url,body;
        Article(String title,String url,String body){this.title=title;this.url=url;this.body=body;}
    }
    static Article parse(String json,long acquired)throws Exception{
        JSONObject pages=new JSONObject(json).getJSONObject("query").getJSONObject("pages");
        Iterator<String> it=pages.keys();if(!it.hasNext())throw new IOException("Wikipedia page absent");
        JSONObject page=pages.getJSONObject(it.next());if(page.has("missing")||it.hasNext())throw new IOException("Wikipedia page missing or ambiguous");
        String title=page.getString("title"),extract=page.getString("extract").trim();
        long revision=page.getJSONArray("revisions").getJSONObject(0).getLong("revid");
        if(revision<=0||title.trim().isEmpty()||extract.isEmpty())throw new IOException("Wikipedia provenance missing");
        if(extract.length()>12000){int end=extract.lastIndexOf(' ',12000);extract=extract.substring(0,end>10000?end:12000)+" [extract truncated]";}
        String url="https://en.wikipedia.org/w/index.php?oldid="+revision;
        String body="Wikipedia contributors · "+title+" · revision "+revision+" · acquired "+new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).format(new Date(acquired))+"\nSource/history: "+url+"\nLicense: CC BY-SA 4.0, https://creativecommons.org/licenses/by-sa/4.0/ · introductory plain-text subset, formatting removed and possibly truncated. See original article for contributor history and notices.\n\n"+extract;
        return new Article(title,url,body);
    }
    private static Article fetch(String page)throws Exception{
        String q="https://en.wikipedia.org/w/api.php?action=query&format=json&prop=extracts%7Crevisions&exintro=1&explaintext=1&rvprop=ids&redirects=1&titles="+URLEncoder.encode(page,"UTF-8");
        HttpURLConnection conn=(HttpURLConnection)new URL(q).openConnection();
        conn.setConnectTimeout(12000);conn.setReadTimeout(18000);conn.setInstanceFollowRedirects(false);conn.setRequestProperty("User-Agent","ORAK Android tutorial/1.0 (https://github.com/MonsterMunch/orak)");
        try{
            if(conn.getResponseCode()!=200)throw new IOException("Wikipedia HTTP "+conn.getResponseCode());
            try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>512*1024)throw new IOException("Wikipedia response exceeds limit");out.write(b,0,n);}return parse(out.toString("UTF-8"),System.currentTimeMillis());}
        }finally{conn.disconnect();}
    }
    static Set<String> download(LocalDocuments lib,Consumer<String> status)throws Exception{
        Set<String> ids=new LinkedHashSet<>();
        for(String page:PAGES){String origin=origin(page);
            if(!lib.hasKnowledgeEntry(origin,PART)){status.accept("Downloading public Wikipedia · "+page);Article article=fetch(page);lib.importKnowledgeEntry(origin,PART,"DEMO · Wikipedia · "+article.title,article.body,article.url,true);}
            ids.add(UUID.nameUUIDFromBytes(("nemo-knowledge:"+origin+":"+PART).getBytes(StandardCharsets.UTF_8)).toString());
        }
        return ids;
    }
}
