package ie.dory.pocket;

import android.content.Context;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.TextView;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.UnderlineSpan;
import android.util.Patterns;
import android.view.View;
import java.util.regex.Matcher;
import android.widget.Toast;
import io.noties.markwon.Markwon;
import io.noties.markwon.AbstractMarkwonPlugin;
import io.noties.markwon.MarkwonConfiguration;
import io.noties.markwon.core.MarkwonTheme;
import io.noties.markwon.ext.tables.TablePlugin;
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin;
import io.noties.markwon.ext.tasklist.TaskListPlugin;

/** Native, offline Markdown. Never load remote images or execute model-generated HTML. */
final class MarkdownRenderer {
    private static final int TEXT=0xffe6edf7, ACCENT=0xff65e6cf, PANEL=0xff151f30, EDGE=0xff29374b, BG=0xff0a101d;
    private final Markwon markwon;
    private final Context activity;
    MarkdownRenderer(Context activity) {
        this.activity=activity;
        float density=activity.getResources().getDisplayMetrics().density;
        markwon=Markwon.builder(activity)
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(TaskListPlugin.create(ACCENT,EDGE,BG))
            .usePlugin(TablePlugin.create(builder -> {
                builder.tableBorderColor(EDGE).tableBorderWidth(Math.max(1,Math.round(density)))
                    .tableCellPadding(Math.round(6*density)).tableHeaderRowBackgroundColor(EDGE)
                    .tableEvenRowBackgroundColor(PANEL).tableOddRowBackgroundColor(BG);
            }))
            .usePlugin(new AbstractMarkwonPlugin() {
                @Override public void configureTheme(MarkwonTheme.Builder builder) {
                    builder.linkColor(ACCENT).codeBackgroundColor(PANEL).codeTextColor(TEXT)
                        .codeBlockBackgroundColor(PANEL).codeBlockTextColor(TEXT)
                        .blockQuoteColor(ACCENT);
                }
                @Override public void configureConfiguration(MarkwonConfiguration.Builder builder) {
                    builder.linkResolver((view,link)->openLink(link));
                }
            }).build();
    }
    private void openLink(String link){
        Uri uri=Uri.parse(link);
        String scheme=uri.getScheme();
        if(!("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))||uri.getHost()==null||uri.getUserInfo()!=null){
            Toast.makeText(activity,"Only web links can be opened",Toast.LENGTH_SHORT).show();return;
        }
        new AlertDialog.Builder(activity).setTitle("Open external link?")
            .setMessage(uri.toString()).setNegativeButton("Cancel",null)
            .setPositiveButton("Open",(d,w)->{
                try{activity.startActivity(new Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE));}
                catch(Exception e){Toast.makeText(activity,"No browser available",Toast.LENGTH_SHORT).show();}
            }).show();
    }
    void render(TextView view,String raw) {
        String value=raw==null?"":raw;
        try{markwon.setMarkdown(view,value);}catch(RuntimeException e){view.setText(value);}
        CharSequence rendered=view.getText();
        Spannable spans=rendered instanceof Spannable?(Spannable)rendered:new SpannableString(rendered);
        // Keep Markdown spans, including tables and existing link destinations.
        for(ClickableSpan link:spans.getSpans(0,spans.length(),ClickableSpan.class)){
            int start=spans.getSpanStart(link),end=spans.getSpanEnd(link);
            if(start>=0&&end>start)spans.setSpan(new UnderlineSpan(),start,end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        // Plain URLs do not necessarily become Markdown links. Link them without
        // replacing existing spans or bypassing the explicit browser confirmation.
        Matcher urls=Patterns.WEB_URL.matcher(spans);
        while(urls.find()){
            int from=urls.start(),to=urls.end();
            if(from>0&&(spans.charAt(from-1)=='@'||spans.charAt(from-1)==':'))continue;
            while(to>from&&".,;:!?".indexOf(spans.charAt(to-1))>=0)to--;
            if(to<=from||spans.getSpans(from,to,ClickableSpan.class).length!=0)continue;
            String label=spans.subSequence(from,to).toString();
            final String target=label.contains("://")?label:"https://"+label;
            Uri uri=Uri.parse(target);String scheme=uri.getScheme();
            if(!("https".equalsIgnoreCase(scheme)||"http".equalsIgnoreCase(scheme))||uri.getHost()==null||uri.getUserInfo()!=null)continue;
            spans.setSpan(new ClickableSpan(){
                @Override public void onClick(View widget){openLink(target);}
                @Override public void updateDrawState(TextPaint paint){paint.setColor(ACCENT);paint.setUnderlineText(true);}
            },from,to,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        view.setLinkTextColor(ACCENT);view.setLinksClickable(true);
        if(rendered!=spans)view.setText(spans,TextView.BufferType.SPANNABLE);
        view.setMovementMethod(LinkMovementMethod.getInstance());
    }
}
