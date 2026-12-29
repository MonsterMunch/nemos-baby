package ie.dory.pocket;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.widget.TextView;
import android.widget.Toast;
import io.noties.markwon.Markwon;
import io.noties.markwon.AbstractMarkwonPlugin;
import io.noties.markwon.MarkwonConfiguration;
import io.noties.markwon.core.MarkwonTheme;
import io.noties.markwon.ext.tables.TablePlugin;
import io.noties.markwon.ext.tables.TableTheme;
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin;
import io.noties.markwon.ext.tasklist.TaskListPlugin;

/** Native, offline Markdown. Never load remote images or execute model-generated HTML. */
final class MarkdownRenderer {
    private static final int TEXT=0xffe6edf7, ACCENT=0xff65e6cf, PANEL=0xff151f30, EDGE=0xff29374b, BG=0xff0a101d;
    private final Markwon markwon;
    MarkdownRenderer(Activity activity) {
        float density=activity.getResources().getDisplayMetrics().density;
        markwon=Markwon.builder(activity)
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(TaskListPlugin.create(ACCENT,EDGE,BG))
            .usePlugin(TablePlugin.create(TableTheme.builder()
                .tableBorderColor(EDGE).tableBorderWidth(Math.max(1,Math.round(density)))
                .tableCellPadding(Math.round(6*density)).tableHeaderRowBackgroundColor(EDGE)
                .tableEvenRowBackgroundColor(PANEL).tableOddRowBackgroundColor(BG).build()))
            .usePlugin(new AbstractMarkwonPlugin() {
                @Override public void configureTheme(MarkwonTheme.Builder builder) {
                    builder.linkColor(ACCENT).codeBackgroundColor(PANEL).codeTextColor(TEXT)
                        .codeBlockBackgroundColor(PANEL).codeBlockTextColor(TEXT)
                        .blockQuoteColor(ACCENT);
                }
                @Override public void configureConfiguration(MarkwonConfiguration.Builder builder) {
                    builder.linkResolver((view,link)->{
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
                    });
                }
            }).build();
    }
    void render(TextView view,String raw) {
        String value=raw==null?"":raw;
        try{markwon.setMarkdown(view,value);}catch(RuntimeException e){view.setText(value);}
    }
}
