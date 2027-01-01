package ie.dory.pocket;

import java.util.concurrent.TimeUnit;
import java.io.IOException;
import org.json.JSONObject;
import okhttp3.Call;
import okhttp3.OkHttpClient;

/** Production local inference HTTP bounds and cancellation, shared with isolated loopback tests. */
final class CurationTransport {
    private CurationTransport(){}
    static OkHttpClient client(long readTimeout,long hardLimit){
        return new OkHttpClient.Builder().connectTimeout(5000,TimeUnit.MILLISECONDS).readTimeout(readTimeout,TimeUnit.MILLISECONDS).callTimeout(hardLimit,TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build();
    }
    /** The SSE terminator alone does not establish model completion. Only stop is durable. */
    static final class Terminal {
        private String reason="";
        void observe(JSONObject choice)throws IOException{
            if(choice.isNull("finish_reason"))return;
            String next=choice.optString("finish_reason","");
            if(!"stop".equals(next)&&!"length".equals(next))throw new IOException("Abnormal model finish");
            if(!reason.isEmpty()&&!reason.equals(next))throw new IOException("Conflicting model finish");
            reason=next;
        }
        boolean finished(){return !reason.isEmpty();}
        String reason(){return reason;}
        void requireComplete()throws IOException{
            if("length".equals(reason))throw new IOException("Response reached token limit; partial output not committed. Increase token budget or retry.");
            if(!"stop".equals(reason))throw new IOException("Response interrupted before explicit model finish");
        }
    }
    static void cancel(Call call){if(call!=null)call.cancel();}
}
