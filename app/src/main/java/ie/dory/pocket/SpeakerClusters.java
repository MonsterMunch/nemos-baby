package ie.dory.pocket;

import java.util.ArrayList;
import java.util.Arrays;

/** Conservative anonymous voice clustering. Acoustic estimates, not identity recognition. */
final class SpeakerClusters {
    private static final int FEATURES=9,MAX_SPEAKERS=6;
    private final ArrayList<double[]> centroids=new ArrayList<>();
    private final ArrayList<Integer> counts=new ArrayList<>();
    private final double[] sum=new double[FEATURES];
    private int frames;
    void add(short[] pcm,int n){
        // 100 ms input: low-energy frames are ignored. Estimate pitch and spectral shape.
        if(n<1000)return;double energy=0;for(int i=0;i<n;i++)energy+=(double)pcm[i]*pcm[i];
        if(Math.sqrt(energy/n)<300)return;
        double best=0;int period=0;
        for(int lag=40;lag<=240;lag+=2){double cross=0,a=0,b=0;for(int i=lag;i<n;i+=4){double x=pcm[i],y=pcm[i-lag];cross+=x*y;a+=x*x;b+=y*y;}double c=cross/(Math.sqrt(a*b)+1);if(c>best){best=c;period=lag;}}
        if(best<.52||period==0)return;
        double[] f=new double[FEATURES];f[0]=Math.log(16000.0/period)*.8;
        double total=0;double[] hz={250,400,630,1000,1600,2500,3500,5000};
        for(int k=0;k<hz.length;k++){double coef=2*Math.cos(2*Math.PI*hz[k]/16000),s1=0,s2=0;for(int i=0;i<n;i++){double x=pcm[i]*(.5-.5*Math.cos(2*Math.PI*i/(n-1)));double z=x+coef*s1-s2;s2=s1;s1=z;}double p=Math.max(1,s1*s1+s2*s2-coef*s1*s2);f[k+1]=Math.log(p);total+=f[k+1];}
        for(int k=1;k<FEATURES;k++)f[k]=(f[k]-total/8)*.16;
        for(int k=0;k<FEATURES;k++)sum[k]+=f[k];frames++;
    }
    int finishSegment(){
        if(frames<4){reset();return 0;}double[] value=new double[FEATURES];for(int i=0;i<FEATURES;i++)value[i]=sum[i]/frames;
        reset();int closest=-1;double best=Double.MAX_VALUE,runner=Double.MAX_VALUE;
        for(int i=0;i<centroids.size();i++){double d=distance(value,centroids.get(i));if(d<best){runner=best;best=d;closest=i;}else runner=Math.min(runner,d);}
        if(best>.75){if(centroids.size()>=MAX_SPEAKERS)return 0;centroids.add(value);counts.add(1);return centroids.size();}
        if(best>.48||runner-best<.10)return 0;int count=counts.get(closest);double[] c=centroids.get(closest);double alpha=1.0/Math.min(12,count+1);for(int i=0;i<FEATURES;i++)c[i]+=(value[i]-c[i])*alpha;counts.set(closest,count+1);return closest+1;
    }
    private void reset(){Arrays.fill(sum,0);frames=0;}
    private static double distance(double[] a,double[] b){double s=0;for(int i=0;i<a.length;i++){double x=a[i]-b[i];s+=x*x;}return Math.sqrt(s);}
}
