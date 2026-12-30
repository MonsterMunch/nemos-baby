package ie.dory.pocket;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.util.*;
import java.io.*;
import java.util.function.Consumer;

/** Scans only a folder explicitly authorised with Android's tree picker. */
final class FolderLibrary {
    static int[] sync(Context context,Uri tree,Consumer<String> progress)throws Exception{
        LocalDocuments library=new LocalDocuments(context);ArrayDeque<String> queue=new ArrayDeque<>();Set<String> visited=new HashSet<>();
        queue.add(DocumentsContract.getTreeDocumentId(tree));int added=0,failed=0,seen=0;
        String[] projection={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED};
        while(!queue.isEmpty()){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Folder scan interrupted");
            String parent=queue.removeFirst();if(!visited.add(parent))continue;
            Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parent);
            try(Cursor c=context.getContentResolver().query(children,projection,null,null,null)){
                if(c==null)throw new IOException("Folder provider unavailable");
                while(c.moveToNext()){
                    if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Folder scan interrupted");
                    String id=c.getString(0),name=c.getString(1),mime=c.getString(2);
                    if(DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)){if(!visited.contains(id))queue.add(id);continue;}
                    String lower=name==null?"":name.toLowerCase(Locale.ROOT);
                    if(!lower.endsWith(".epub")&&!"application/epub+zip".equals(mime)&&!lower.endsWith(".pdf")&&!lower.endsWith(".txt")&&!lower.endsWith(".md")&&!lower.endsWith(".markdown")&&!"application/pdf".equals(mime)&&!"text/plain".equals(mime)&&!"text/markdown".equals(mime))continue;
                    Uri uri=DocumentsContract.buildDocumentUriUsingTree(tree,id);String signature=uri.toString()+"|"+c.getLong(3)+"|"+c.getLong(4);
                    if(library.folderSeen(signature)){seen++;continue;}
                    try{progress.accept("Indexing "+name);library.importDocument(uri,phase->progress.accept(name+" · "+phase));library.rememberFolder(signature);added++;}catch(Exception e){failed++;}
                }
            }
        }
        return new int[]{added,failed,seen};
    }
}
