package ie.dory.pocket;
public final class InferencePolicyTest {
    private static void check(boolean b,String description){if(!b)throw new AssertionError(description);}
    public static void main(String[] args) {
        check(InferencePolicy.validRange("bytes 100-199/200",100,200,100),"resume valid");
        check(!InferencePolicy.validRange("bytes 0-199/200",100,200,200),"wrong offset");
        check(!InferencePolicy.validRange("bytes 100-200/200",100,200,101),"outside expected size");
        check(!InferencePolicy.validRange("bytes 100-199/200",100,200,99),"bad content length");
        check(!InferencePolicy.validRange("bytes 100-199/*",100,200,-1),"unknown total");
        check(!InferencePolicy.validRange("bytes 100-199/201",100,200,100),"wrong total");
        check(!InferencePolicy.validRange("bytes 100-149/200",100,200,50),"open-ended resume must match expected end");
        check(InferencePolicy.profanitySignal("This is fucking broken."),"style signal");
        check(!InferencePolicy.profanitySignal("A broken toaster."),"style signal not invented");
        check(!InferencePolicy.hasProgress("","",null),"empty SSE event isn't progress");
        check(InferencePolicy.hasProgress("hello","",null),"answer progress");
        check(InferencePolicy.hasProgress("","thinking",null),"reasoning progress");
        check(InferencePolicy.hasProgress("","","stop"),"finish progress");
        check(InferencePolicy.timeout(89999,89999,false)==null,"prefill budget");
        check(InferencePolicy.timeout(90000,90000,false)!=null,"prefill timeout");
        check(InferencePolicy.timeout(60000,45000,true)!=null,"stream timeout");
        check(InferencePolicy.timeout(600000,0,true)!=null,"hard deadline");
        check(InferencePolicy.outputBudget(2048,500)==2048,"normal response budget");
        check(InferencePolicy.outputBudget(3072,3200)==704,"large prompt reduces budget");
        check(InferencePolicy.outputBudget(2048,5000)==0,"oversize prompt");
        check(InferencePolicy.historyBudget(500,2048)==1356,"history is bounded");
        check(InferencePolicy.estimatedTokens("ééé")>InferencePolicy.estimatedTokens("aaa"),"unicode accounting");
        check(InferencePolicy.threads(8,4)==4&&InferencePolicy.threads(0,8)==1,"thread bounds");
        check(InferencePolicy.charsPerSecond(100,2000)==50,"throughput");
        System.out.println("24 inference policy checks passed");
    }
}
