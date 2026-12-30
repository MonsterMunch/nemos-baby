package ie.dory.pocket;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.util.ArrayList;
import java.util.Random;

/** A small, procedural neural visualization. Animated only while visible. */
public final class BrainView extends View {
    public static final int IDLE=0, LISTEN=1, THINK=2, REPLY=3, LOAD=4, ERROR=5;
    private static final String GLYPHS="·:∘+*#";
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayList<Node> nodes=new ArrayList<>();
    private final long born=SystemClock.elapsedRealtime();
    private int mode=IDLE;
    private float energy=.18f, rms=0;
    private static final class Node {
        float x,y,depth,phase; int glyph;
        Node(float x,float y,float depth,float phase,int glyph){this.x=x;this.y=y;this.depth=depth;this.phase=phase;this.glyph=glyph;}
    }
    public BrainView(Context c) {
        super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Random random=new Random(731);
        for(float y=-91;y<=91;y+=4.5f) for(float x=-116;x<=116;x+=4.5f){
            float xx=Math.abs(x);
            double rim=Math.pow((xx-50)/65,2)+Math.pow((y+15)/72,2);
            double lower=Math.pow((xx-45)/51,2)+Math.pow((y-39)/38,2);
            double stem=Math.pow(x/15,2)+Math.pow((y-68)/21,2);
            double shape=Math.min(rim,Math.min(lower,stem));
            double edgeNoise=.07*Math.sin(x*.31+y*.12)+.045*Math.cos(y*.25-x*.19);
            if(shape>1+edgeNoise || (xx<5 && y<52)) continue;
            double fold=Math.sin(x*.22+3.4*Math.sin(y*.08))+Math.cos(y*.29+2.6*Math.cos(x*.10));
            float depth=(float)(.28+.5*Math.sqrt(Math.max(0,1-shape))+.17*fold);
            if(random.nextFloat()>.92f)continue;
            nodes.add(new Node(x,y,Math.max(.09f,depth),random.nextFloat()*6.28f,random.nextInt(GLYPHS.length())));
        }
    }
    public void mode(int value){mode=value;invalidate();}
    public void amplitude(float level){rms=Math.max(0,Math.min(1,(level+2)/12));}
    private static int mix(int a,int b,float f){
        return Color.rgb((int)(Color.red(a)+(Color.red(b)-Color.red(a))*f),(int)(Color.green(a)+(Color.green(b)-Color.green(a))*f),(int)(Color.blue(a)+(Color.blue(b)-Color.blue(a))*f));
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        boolean animate=ValueAnimator.areAnimatorsEnabled();
        float t=animate?(SystemClock.elapsedRealtime()-born)/1000f:0;
        float target= mode==THINK?.94f:mode==LISTEN?.66f+rms*.32f:mode==REPLY?.73f:mode==LOAD?.45f:.20f;
        energy=animate?energy+(target-energy)*.12f:target;
        float scale=Math.min(getWidth()/300f,getHeight()/235f);
        if(scale<=0)return;
        c.save();c.translate(getWidth()/2f,getHeight()/2f);c.scale(scale,scale);
        // The large idle artwork is ambient rather than a status beacon.
        // Keep the small header icon and active-state contrast unchanged.
        boolean subtle=mode==IDLE&&getWidth()>100*getResources().getDisplayMetrics().density;
        int a=mode==ERROR?0xffff7187:mode==THINK?0xff9b8cff:0xff59efd6;
        int b=mode==LISTEN?0xff58c5ff:0xffa89aff;
        p.setShader(new RadialGradient(0,0,124,new int[]{Color.argb((int)((22+24*energy)*(subtle?.70f:1f)),Color.red(a),Color.green(a),Color.blue(a)),0x00000000},null,Shader.TileMode.CLAMP));
        c.drawCircle(0,0,125,p);p.setShader(null);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.65f);p.setColor(subtle?0x174adbcf:0x244adbcf);
        c.drawOval(-137,-91,137,91,p);
        p.setColor(subtle?0x166f8cce:0x226f8cce);c.drawOval(-130,-104,130,104,p);
        p.setColor(Color.argb((int)((70+100*energy)*(subtle?.72f:1f)),Color.red(a),Color.green(a),Color.blue(a)));
        p.setStrokeWidth(1.3f);c.drawArc(-137,-91,137,91,animate?t*13:32,42+energy*40,false,p);
        p.setStrokeWidth(.8f);p.setColor(subtle?0x387d86ea:0x567d86ea);c.drawArc(-130,-104,130,104,-(animate?t*9:24),35,false,p);
        p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.MONOSPACE);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(5.5f);
        for(Node n:nodes){
            float f=(n.x+116)/232f;
            int rgb=mix(a,b,f);
            float wave=(float)(.5+.5*Math.sin(n.x*.081+n.y*.10-t*(1.4+energy*4)+n.phase*.23));
            float wave2=(float)(.5+.5*Math.cos(Math.hypot(n.x,n.y)*.105-t*(2+energy*4)));
            int alpha=(int)Math.min(255,subtle?14+178*n.depth*(.36+.64*wave*wave)+energy*65*wave2*n.depth:24+178*n.depth*(.60+.40*wave)+energy*65*wave2*n.depth);
            p.setColor(Color.argb(alpha,Color.red(rgb),Color.green(rgb),Color.blue(rgb)));
            if(n.depth>.68 && (wave>.83 || wave2>.91)){c.drawCircle(n.x,n.y,1.12f+energy*.40f,p);}
            else c.drawText(GLYPHS.substring(n.glyph,n.glyph+1),n.x,n.y+1.6f,p);
        }
        // Travelling signals on the rim; motion represents state, not measured model internals.
        for(int i=0;i<5;i++){
            double ang=i*1.256+(animate?t*(.22+energy*.45):.7);
            float x=(float)(137*Math.cos(ang)),y=(float)(91*Math.sin(ang));
            p.setColor(Color.argb((int)((80+100*energy)*(subtle?.75f:1f)),Color.red(a),Color.green(a),Color.blue(a)));
            c.drawCircle(x,y,1.7f+energy,p);
        }
        c.restore();
        if(animate&&isShown()&&getWindowVisibility()==VISIBLE)postInvalidateDelayed(mode==IDLE?65:42);
    }
    @Override protected void onWindowVisibilityChanged(int visibility){super.onWindowVisibilityChanged(visibility);if(visibility==VISIBLE)invalidate();}
}
