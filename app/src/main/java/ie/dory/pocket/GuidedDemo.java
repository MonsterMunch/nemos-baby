package ie.dory.pocket;

import android.content.Context;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

/** Original fictional sample sources and attributed factual notes. Never mixed into personal retrieval. */
final class GuidedDemo {
    static final String PREFIX="tutorial:maison-ridicule:", PART="sample-v1";
    static final String HARVEST_URL="https://ask.ifas.ufl.edu/publication/EP656";
    static final String CULTIVATION_URL="https://ask.ifas.ufl.edu/publication/HS1348";
    static final String HARVEST="Reference note based on University of Florida IFAS, Natural Vanilla Extract Production. Commercial growers generally harvest Vanilla planifolia capsules when mature, roughly eight to nine months after pollination. Picking pods one at a time allows growers to select mature pods. Harvest before pods split. Curing develops the characteristic vanilla aroma, including vanillin.";
    static final String CULTIVATION="Reference note based on University of Florida IFAS, Vanilla Growing in South Florida. Vanilla planifolia is a climbing orchid. Commercial vanilla flowers are commonly pollinated by hand because natural pollination is unreliable. Successful pollination lets the ovary grow into a long seed capsule, often called a vanilla bean or pod. The plant needs physical support for its climbing stems.";
    static final String[][] REFERENCES={
        {"veblen","Economics · Veblen goods","Reference note: Economist Thorstein Veblen described conspicuous consumption in The Theory of the Leisure Class (1899). A Veblen good may become more desirable as its price rises because the price signals status. This is not true of all luxury products.","https://en.wikipedia.org/wiki/Veblen_good"},
        {"status","Economics · conspicuous consumption","Reference note: Conspicuous consumption is spending partly to communicate wealth or social standing. Positional goods derive some desirability from relative scarcity and status. This concept can help interpret luxury prices but cannot establish an individual buyer's motives.","https://en.wikipedia.org/wiki/Conspicuous_consumption"},
        {"ownership","Corporate ownership · Gucci and Kering","Reference note: Gucci is an Italian fashion house based in Florence. Kering is a French luxury group headquartered in Paris and owns Gucci. Luca de Meo is Kering's chief executive. Gucci is not the owner of Kering.","https://en.wikipedia.org/wiki/Kering"},
        {"news","News · reported Kering remarks and apology","Reuters reported on 30 December 2026 that Kering CEO Luca de Meo apologised after footage from an employee meeting appeared in public and showed him disparaging Gucci's biggest-spending customers, including comparing them to cows to be milked. His subsequent apology acknowledged that some remarks about clients and teams were wrong. The reported remarks are not clinical evidence of any customer's mental health.","https://www.reuters.com/business/retail-consumer/gucci-ceo-regrets-choice-words-leaked-video-says-remarks-taken-out-context-2026-12-30/"},
        {"harvest","Vanilla harvesting and curing",HARVEST,HARVEST_URL},
        {"cultivation","Vanilla cultivation and pollination",CULTIVATION,CULTIVATION_URL},
        {"memo","FICTIONAL · internal pricing memo","FICTIONAL DEMO — Maison Ridicule pricing memo, 3 January 2027. The signature handbag retails at €30,000; trainers cost €900. Project Overpriced Coffee Kiosk proposes €25 for a vanilla latte. The coffee ingredient cost estimate is €2.20; it excludes labour, rent and other expenses. The board wants the cafe to act as a status signal. No finding about actual consumer psychology is established.",""},
        {"supplier","FICTIONAL · supply chain record","FICTIONAL DEMO — Maison Ridicule sourcing memo, 5 January 2027. Maison Ridicule buys vanilla from fictional Orchid Trading. Orchid Trading purchases Vanilla planifolia from fictional Marava Farms in Madagascar. Maison Ridicule buys coffee from fictional Ember Beans. Northstar Roasters is the backup supplier. The purchasing manager is Claire Denis. A separate list mentions C. Denis; the identity is not confirmed.",""}
    };
    static final String[] MEETING_TITLES={"Maison Ridicule · private executive meeting","Maison Ridicule · public press conference","Maison Ridicule · crisis and coffee kiosk follow-up","Maison Ridicule · coffee procurement review"};
    static final String[] MEETINGS={
        "FICTIONAL DEMO — private executive meeting, 3 January 2027. Maison Ridicule is wholly invented. Elise Moreau: The signature handbag stays at €30,000 and trainers at €900. Our Project Overpriced Coffee Kiosk will charge €25 for a vanilla latte. Claire Denis: Orchid Trading supplies vanilla for the kiosk. I will check the costs by 8 January. Elise Moreau: We hope the high price itself signals exclusivity; our private objective is higher margin. No customer research has yet established that demand will increase.",
        "FICTIONAL DEMO — public press conference, 6 January 2027. Elise Moreau: Maison Ridicule says the €25 vanilla latte price reflects ingredient quality, not a deliberate exclusivity premium. We promise to review customer feedback. Journalist: Does the company intend to change its price? Elise Moreau: No change approved today.",
        "FICTIONAL DEMO — crisis and coffee kiosk follow-up, 12 January 2027. Elise Moreau: After the private memo became public, the board approved a revised vanilla latte price of €18 from 15 January, replacing €25. Claire Denis: Ingredient supplier Orchid Trading sources vanilla from Marava Farms in Madagascar; the supply chain memo confirms it. Our volunteer sheet lists C. Denis; please ask whether this means Claire Denis or another person. Omar Bell: I will evaluate sales and customer feedback by 29 January. The handbag and trainer prices remain unchanged.",
        "FICTIONAL DEMO — coffee procurement review, 13 January 2027. Claire Denis: Ember Beans supplies coffee beans to Maison Ridicule. Northstar Roasters is the backup supplier, as recorded in our sourcing memo. Elise Moreau: Where do we get the coffee beans from? Claire Denis: Our primary coffee bean supplier is Ember Beans. We have not confirmed the coffee growing country."
    };
    static final class Example {
        final String section,title,question,search,expected,source;
        Example(String section,String title,String question,String search,String expected,String source){this.section=section;this.title=title;this.question=question;this.search=search;this.expected=expected;this.source=source;}
    }
    static final Example[] EXAMPLES={
        new Example("01 · Retrieve","Why can a high price attract buyers?","Using the demo references, explain a Veblen good and conspicuous consumption. Cite the evidence.","demo Veblen good conspicuous consumption","A price can signal exclusivity or status, but not every luxury good is a Veblen good.","Economics reference notes"),
        new Example("02 · Connect","Who owns Gucci?","Using demo references, who owns Gucci and who was the CEO discussed in the reported controversy?","demo Gucci Kering Luca de Meo","Kering owns Gucci; Luca de Meo is Kering CEO. Do not confuse him with Gucci's CEO.","Corporate ownership and Reuters news notes"),
        new Example("03 · Investigate","What happened after the leak?","Using the demo news reference, distinguish the reported remarks from the subsequent apology and from speculation about customers.","demo Luca de Meo apology remarks","The remarks were reported from an employee meeting; he subsequently apologised. No diagnosis of customers is established.","Reuters · 30 December 2026"),
        new Example("04 · Compare","Public versus private claims","Compare the fictional Maison Ridicule private meeting, pricing memo and public press conference: what is inconsistent about its €25 coffee price? Cite each source.","demo Maison Ridicule private public exclusivity premium","Private records identify exclusivity and margin as objectives; the public statement emphasises ingredient quality and denies a deliberate exclusivity premium.","Private meeting, pricing memo and public press conference"),
        new Example("05 · Track","When did the price change?","From the fictional Maison Ridicule meetings, trace the price change, approval date and effective date for the vanilla latte.","demo Maison Ridicule vanilla latte price January","€25 was initially approved; €18 approved 12 January, effective 15 January. The 6 January public statement still described the old price.","Three fictional meetings"),
        new Example("06 · Traverse","Trace vanilla back to its origin","Using the demo records, connect Maison Ridicule to Orchid Trading, Marava Farms, Madagascar and Vanilla planifolia; cite the source passages.","demo Maison Ridicule Orchid Trading Marava Farms Madagascar","Maison Ridicule purchases from Orchid Trading; Orchid Trading buys Vanilla planifolia from Marava Farms in Madagascar. Check the actual graph for traversable edges.","Fictional supply chain memo and follow-up"),
        new Example("07 · Research","How is vanilla harvested?","Using the demo vanilla reference notes, connect hand pollination, pod harvesting and curing.","demo Vanilla planifolia harvest pollination curing","Commercial growers hand-pollinate flowers, harvest mature pods before splitting, then cure them to develop aroma, including vanillin.","UF/IFAS reference notes"),
        new Example("08 · Resolve","Are Claire Denis and C. Denis identical?","In the fictional demo, is Claire Denis the same person as C. Denis? Show evidence without assuming.","demo Claire Denis C Denis","The source explicitly leaves the identity unresolved; a human must decide and may undo the decision.","Supply chain memo and follow-up"),
        new Example("09 · Synthesise","Final investigation","Using all relevant demo sources, explain Maison Ridicule's fictional business model, the contradiction in its public/private coffee pricing claims, how the price changed, and its vanilla supply chain. Relate it to Veblen goods, but distinguish inference from fact. Cite source passages.","demo Maison Ridicule Veblen goods vanilla pricing public private","Connect economics, private and public meetings, revised price, and supply chain. Distinguish real reference concepts from fictional evidence. No guaranteed claim about demand.","Economics, meetings, pricing and supply chain notes")
    };
    private static String stableId(String value){return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8)).toString();}
    static String meetingId(int i){return stableId(PREFIX+"meeting:"+i);}
    static Set<String> importReferences(LocalDocuments lib)throws Exception{
        Set<String> ids=new LinkedHashSet<>();
        for(String[] ref:REFERENCES){String origin=PREFIX+ref[0];lib.importKnowledgeEntry(origin,PART,"DEMO · "+ref[1],ref[2],ref[3],true);ids.add(stableId("nemo-knowledge:"+origin+":"+PART));}
        return ids;
    }
    static int prepare(Context context,Consumer<String> stage)throws Exception{
        return prepareFixtures(new ChatVault(context,true),new LocalDocuments(context),stage);
    }
    static int prepareFixtures(ChatVault vault,LocalDocuments lib,Consumer<String> stage)throws Exception{
        synchronized(LocalDocuments.class){
            Set<String> ids=importReferences(lib);
            for(int i=0;i<MEETINGS.length;i++){String id=meetingId(i);JSONObject note=vault.read(id);
                if(note==null){long now=System.currentTimeMillis()+i;note=new JSONObject().put("id",id).put("title","DEMO · "+MEETING_TITLES[i]).put("titleEdited",true).put("created",now).put("updated",now).put("complete",true).put("demo",true).put("tutorial",true).put("transcript",MEETINGS[i]);vault.save(note,false);}
                if(!note.optBoolean("tutorial")||!MEETINGS[i].equals(note.optString("transcript")))throw new java.io.IOException("Unexpected sample meeting identity");
                stage.accept("Indexing tutorial transcripts");MeetingSourceIndex.index(lib,note);ids.add(stableId("nemo-meeting:"+id+":transcript:1"));
            }
            stage.accept("Connecting tutorial source mentions");lib.indexEntityBatch(ids.size(),stage,ids);
            for(int i=0;i<2;i++)lib.indexGraphBatch(ids.size(),stage,ids);
            for(String id:ids)if(lib.detail(id)==null)throw new java.io.IOException("Tutorial source missing");
            return ids.size();
        }
    }
    static final String AUDIO_ORIGIN=PREFIX+"decoded-audio";
    static final String AUDIO_REFERENCE="Our fictional Maison Ridicule coffee kiosk will charge twenty five euro for a vanilla latte. We hope the high price signals exclusivity. Orchid Trading supplies vanilla from Marava Farms in Madagascar. I will check the costs by the eighth of January.";
    static Set<String> importAssets(LocalDocuments lib,Consumer<String> stage)throws Exception{
        Set<String> ids=new LinkedHashSet<>();
        ids.add(lib.importTutorialAsset(PREFIX+"pricing-pdf","tutorial/maison-pricing.pdf","Fictional pricing memo (PDF)",stage));
        ids.add(lib.importTutorialAsset(PREFIX+"supplier-text","tutorial/maison-supplier.txt","Fictional supplier record (TXT)",stage));return ids;
    }
    static void connect(LocalDocuments lib,Set<String> ids,Consumer<String> stage)throws Exception{
        lib.indexEntityBatch(ids.size(),stage,ids);for(int i=0;i<(ids.size()+9)/10;i++)lib.indexGraphBatch(ids.size(),stage,ids);
    }
    static short[] audio(Context context)throws Exception{
        try(java.io.InputStream in=new java.util.zip.GZIPInputStream(context.getAssets().open("tutorial/maison-meeting.pcm.gz"));java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>4*1024*1024)throw new java.io.IOException("Audio fixture exceeds limit");out.write(b,0,n);}byte[] bytes=out.toByteArray();if(bytes.length==0||bytes.length%2!=0)throw new java.io.IOException("Invalid PCM fixture");short[] pcm=new short[bytes.length/2];java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);return pcm;
        }
    }
    static JSONObject transcribe(Context context)throws Exception{return TinyAsr.transcribePcm(context,audio(context));}
    static void remove(Context context)throws Exception{
        ChatVault vault=new ChatVault(context,true);LocalDocuments lib=new LocalDocuments(context);
        synchronized(LocalDocuments.class){
            for(String[] ref:REFERENCES)lib.deleteOrigin(PREFIX+ref[0]);
            for(String page:TutorialWikipedia.PAGES)lib.deleteOrigin(TutorialWikipedia.origin(page));
            lib.deleteOrigin(PREFIX+"pricing-pdf");lib.deleteOrigin(PREFIX+"supplier-text");lib.deleteOrigin(AUDIO_ORIGIN);
            for(int i=0;i<MEETINGS.length;i++){String id=meetingId(i);JSONObject note=vault.read(id);if(note!=null&&!note.optBoolean("tutorial"))throw new java.io.IOException("Unexpected sample meeting identity");lib.deleteOrigin("meeting:"+id);
                for(String prefs:new String[]{"meeting-curation","meeting-curation-errors","meeting-curation-attempts","meeting-source-index-v1"})if(!context.getSharedPreferences(prefs,0).edit().remove(id).commit())throw new java.io.IOException("Tutorial queue cleanup failed");
                if(note!=null&&!vault.delete(id))throw new java.io.IOException("Tutorial meeting deletion failed");
            }
        }
    }
}
