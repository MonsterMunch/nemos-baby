package ie.dory.pocket;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.Layout;
import java.io.OutputStream;
final class MeetingExport {
    static void writePdf(OutputStream output,String text)throws Exception{
        PdfDocument pdf=new PdfDocument();try{
            TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG);paint.setColor(0xff111111);paint.setTextSize(11);
            int at=0,page=1;while(at<text.length()){
                int end=Math.min(at+5000,text.length());if(end<text.length()&&Character.isHighSurrogate(text.charAt(end-1)))end--;
                String part=text.substring(at,end);StaticLayout layout=StaticLayout.Builder.obtain(part,0,part.length(),paint,515).setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build();
                int lines=0;while(lines<layout.getLineCount()&&layout.getLineBottom(lines)<762)lines++;
                if(lines==0)lines=1;int used=layout.getLineEnd(lines-1);if(used<=0)throw new java.io.IOException("PDF page layout failed");
                PdfDocument.Page sheet=pdf.startPage(new PdfDocument.PageInfo.Builder(595,842,page++).create());Canvas c=sheet.getCanvas();c.save();c.translate(40,40);c.clipRect(0,0,515,762);layout.draw(c);c.restore();pdf.finishPage(sheet);at+=used;
            }
            pdf.writeTo(output);
        }finally{pdf.close();}
    }
}
