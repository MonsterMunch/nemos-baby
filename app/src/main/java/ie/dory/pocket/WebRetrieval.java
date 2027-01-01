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
    static String canonical(String value){
        try{URI u=new URI(value);if(!safeLink(value))return value;return new URI(u.getScheme().toLowerCase(Locale.ROOT),null,u.getHost().toLowerCase(Locale.ROOT),u.getPort(),u.getPath().isEmpty()?"/":u.getPath(),u.getQuery(),null).normalize().toASCIIString();}catch(Exception e){return value;}
    }
    private static java.util.List<java.net.InetAddress> publicAddresses(String host)throws java.net.UnknownHostException{
        if(host==null||host.indexOf('.')<0||host.endsWith(".local")||host.endsWith(".internal"))throw new java.net.UnknownHostException("Not a public host");
        java.net.InetAddress[] addresses=java.net.InetAddress.getAllByName(host);
        for(java.net.InetAddress address:addresses){if(address.isAnyLocalAddress()||address.isLoopbackAddress()||address.isLinkLocalAddress()||address.isSiteLocalAddress()||address.isMulticastAddress()||address instanceof java.net.Inet6Address)throw new java.net.UnknownHostException("Non-public address");byte[] ip=address.getAddress();int a=ip[0]&255,b=ip[1]&255;if(a==0||a==100&&b>=64&&b<=127||a==169&&b==254||a==192&&b==0||a==198&&(b==18||b==19)||a>=224)throw new java.net.UnknownHostException("Reserved address");}
        return java.util.Arrays.asList(addresses);
    }
    private static boolean publicPage(String value){
        try{URI uri=new URI(value);if(!safeLink(value)||!"https".equalsIgnoreCase(uri.getScheme())||(uri.getPort()!=-1&&uri.getPort()!=443))return false;
            return !publicAddresses(uri.getHost()).isEmpty();
        }catch(Exception e){return false;}
    }
    /** Bounded public HTTPS HTML only; never follow redirects or execute JavaScript. */
    static void fetchPages(JSONArray results){
        for(int i=0;i<Math.min(3,results.length());i++){JSONObject source=results.optJSONObject(i);if(source==null)continue;
            try{String url=source.optString("url");if(!publicPage(url))continue;
                okhttp3.OkHttpClient client=new okhttp3.OkHttpClient.Builder().dns(WebRetrieval::publicAddresses).proxy(java.net.Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false).callTimeout(6500,java.util.concurrent.TimeUnit.MILLISECONDS).build();
                Document doc;try(okhttp3.Response response=client.newCall(new okhttp3.Request.Builder().url(url).header("User-Agent","NemosBaby Android").build()).execute()){
                    okhttp3.ResponseBody body=response.body();String type=response.header("Content-Type","");if(response.code()!=200||body==null||!type.toLowerCase(Locale.ROOT).contains("html"))continue;
                    java.io.ByteArrayOutputStream data=new java.io.ByteArrayOutputStream();try(java.io.InputStream in=body.byteStream()){byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(data.size()+n>1024*1024)break;data.write(buffer,0,n);}}doc=Jsoup.parse(new java.io.ByteArrayInputStream(data.toByteArray()),null,url);
                }doc.select("script,style,nav,footer,header,aside,iframe,form,noscript,svg").remove();
                Element main=doc.selectFirst("article, main, [role=main]");if(main==null)main=doc.body();if(main==null)continue;
                String body=cap(main.text(),80000);if(body.length()<100)continue;source.put("pageText",body);source.put("pageFetched",true);source.put("pagePreview",cap(body,320));
            }catch(Exception ignored){}
        }
    }
    static JSONArray citationCopy(JSONArray results)throws org.json.JSONException{
        JSONArray copy=new JSONArray();for(int i=0;i<results.length();i++){JSONObject source=results.optJSONObject(i);if(source==null||!safeLink(source.optString("url")))continue;JSONObject row=new JSONObject(source.toString());row.remove("pageText");copy.put(row);}return copy;
    }
    static String evidence(JSONArray results){
        StringBuilder data=new StringBuilder();
        for(int i=0;i<results.length();i++){
            JSONObject r=results.optJSONObject(i);if(r==null)continue;
            data.append("[").append(i+1).append("] ").append(JSONObject.quote(r.optString("title"))).append(": ").append(JSONObject.quote(r.optString("excerpt"))).append(r.optBoolean("pageFetched")?" | Page preview: "+JSONObject.quote(r.optString("pagePreview")):"").append("\n");
        }
        return data.toString();
    }
}
