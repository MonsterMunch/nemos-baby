package ie.dory.pocket;

import java.util.*;

/** Timestamped acoustic voice clustering, anonymous speaker assignments, conservative unknowns. */
final class SpeakerClusters {
    private static final int FEATURES=9,MAX_SPEAKERS=6;
    private static final class Window {final long start,end; final int speaker; final boolean ambiguous;Window(long a,long b,int s,boolean u){start=a;end=b;speaker=s;ambiguous=u;}}
    private final ArrayList<Window> timeline=new ArrayList<>();
    private final ArrayList<double[]> centroids=new ArrayList<>();
    private final ArrayList<Integer> counts=new ArrayList<>();
    private final double[] sum=new double[FEATURES];
    private long samples,windowStart,lastVoice;
    private int frames,ambiguousFrames;
    void add(short[] pcm,int n){
        long start=samples*1000/16000;samples+=n;long end=samples*1000/16000;
        if(n<1000)return;double energy=0;for(int i=0;i<n;i++)energy+=(double)pcm[i]*pcm[i];
        if(Math.sqrt(energy/n)<300){if(frames>0&&end-lastVoice>=260)flush(lastVoice);return;}
        double best=0;int period=0;double[] correlation=new double[121];
        for(int lag=40;lag<=240;lag+=2){double cross=0,a=0,b=0;for(int i=lag;i<n;i+=4){double x=pcm[i],y=pcm[i-lag];cross+=x*y;a+=x*x;b+=y*y;}double c=cross/(Math.sqrt(a*b)+1);correlation[lag/2]=c;if(c>best){best=c;period=lag;}}
        if(best<.52||period==0){if(frames>0&&end-lastVoice>=260)flush(lastVoice);return;}
        // Prefer the first strong local peak to reduce octave errors.
        for(int i=21;i<120;i++)if(correlation[i]>=best*.92&&correlation[i]>correlation[i-1]&&correlation[i]>=correlation[i+1]){period=i*2;break;}
        if(frames==0)windowStart=start;lastVoice=end;
        boolean mixed=false;for(int i=21;i<120;i++)if(correlation[i]>.66&&correlation[i]>correlation[i-1]&&correlation[i]>=correlation[i+1]){double ratio=(double)(i*2)/period;double harmonic=Math.abs(ratio-Math.rint(ratio));double inv=1.0/ratio;if(harmonic>.17&&Math.abs(inv-Math.rint(inv))>.17&&Math.abs(i*2-period)>20)mixed=true;}
        if(mixed)ambiguousFrames++;
        double[] f=new double[FEATURES];f[0]=Math.log(16000.0/period)*1.5;double total=0;double[] hz={250,400,630,1000,1600,2500,3500,5000};double[] tapered=new double[n];for(int i=0;i<n;i++)tapered[i]=pcm[i]*(.5-.5*Math.cos(2*Math.PI*i/(n-1)));
        for(int k=0;k<hz.length;k++){double coef=2*Math.cos(2*Math.PI*hz[k]/16000),s1=0,s2=0;for(double x:tapered){double z=x+coef*s1-s2;s2=s1;s1=z;}double p=Math.max(1,s1*s1+s2*s2-coef*s1*s2);f[k+1]=Math.log(p);total+=f[k+1];}
        for(int k=1;k<FEATURES;k++)f[k]=(f[k]-total/8)*.10;
        for(int k=0;k<FEATURES;k++)sum[k]+=f[k];frames++;
        if(end-windowStart>=1350)flush(end);
    }
    void finish(){if(frames>0)flush(lastVoice);}
    private void flush(long end){
        int speaker=0;boolean ambiguous=frames<3||ambiguousFrames>frames*.6;
        if(!ambiguous){double[] value=new double[FEATURES];for(int i=0;i<FEATURES;i++)value[i]=sum[i]/frames;
            int closest=-1;double best=Double.MAX_VALUE,runner=Double.MAX_VALUE;
            for(int i=0;i<centroids.size();i++){double d=distance(value,centroids.get(i));if(d<best){runner=best;best=d;closest=i;}else runner=Math.min(runner,d);}
            if(best>.85){if(centroids.size()<MAX_SPEAKERS){centroids.add(value);counts.add(1);speaker=centroids.size();}}
            else if(best<.68&&runner-best>=.12){int count=counts.get(closest);double[] c=centroids.get(closest);double alpha=1.0/Math.min(12,count+1);for(int i=0;i<FEATURES;i++)c[i]+=(value[i]-c[i])*alpha;counts.set(closest,count+1);speaker=closest+1;}
        }
        timeline.add(new Window(windowStart,Math.max(windowStart+1,end),speaker,ambiguous||speaker==0));Arrays.fill(sum,0);frames=ambiguousFrames=0;
    }
    int speakerAt(long start,long end){
        if(end<=start)end=start+1;long[] votes=new long[MAX_SPEAKERS+1];
        // Binary search to the first possible overlapping window, rather than rescanning an entire meeting.
        int lo=0,hi=timeline.size();while(lo<hi){int mid=(lo+hi)/2;if(timeline.get(mid).end<start-80)lo=mid+1;else hi=mid;}
        for(int i=lo;i<timeline.size();i++){Window w=timeline.get(i);if(w.start>end+80)break;long overlap=Math.max(0,Math.min(end+80,w.end)-Math.max(start-80,w.start));votes[w.ambiguous?0:w.speaker]+=overlap;}
        int best=0,second=0;for(int i=1;i<votes.length;i++)if(votes[i]>votes[best]){second=best;best=i;}else if(votes[i]>votes[second])second=i;
        if(best==0||votes[best]<Math.max(30,(end-start)*.25)||votes[second]*1.6>=votes[best])return 0;return best;
    }
    private static double distance(double[] a,double[] b){double s=0;for(int i=0;i<a.length;i++){double x=a[i]-b[i];s+=x*x;}return Math.sqrt(s);}
}
