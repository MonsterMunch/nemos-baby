package ie.dory.pocket;

import java.util.concurrent.TimeUnit;
import okhttp3.Call;
import okhttp3.OkHttpClient;

/** Production local inference HTTP bounds and cancellation, shared with isolated loopback tests. */
final class CurationTransport {
    private CurationTransport(){}
    static OkHttpClient client(long readTimeout,long hardLimit){
        return new OkHttpClient.Builder().connectTimeout(5000,TimeUnit.MILLISECONDS).readTimeout(readTimeout,TimeUnit.MILLISECONDS).callTimeout(hardLimit,TimeUnit.MILLISECONDS).retryOnConnectionFailure(false).build();
    }
    static void cancel(Call call){if(call!=null)call.cancel();}
}
