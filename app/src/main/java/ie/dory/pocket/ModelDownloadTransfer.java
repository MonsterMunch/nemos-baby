package ie.dory.pocket;

import java.io.*;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/** Actual direct-model transfer: validate before opening the partial file, preserve interrupted bytes. */
final class ModelDownloadTransfer {
    private ModelDownloadTransfer(){}
    static long responseOffset(int code,String range,long length,long existing,long size)throws IOException{
        if(size<=0||existing<0||existing>size)throw new IOException("Invalid partial size");
        if(code==206){if(!InferencePolicy.validRange(range,existing,size,length))throw new IOException("Server returned invalid download range");return existing;}
        if(code==200){if(length>=0&&length!=size)throw new IOException("Unexpected model response length");return 0;}
        throw new IOException("Model download HTTP "+code);
    }
    static void copy(InputStream in,File part,long offset,long size,BooleanSupplier cancelled,LongConsumer progress)throws IOException{
        if(cancelled.getAsBoolean())throw new InterruptedIOException("Partial model retained");
        if(offset<0||offset>size||(offset>0&&part.length()!=offset))throw new IOException("Partial download changed");
        try(FileOutputStream out=new FileOutputStream(part,offset>0)){
            byte[] buffer=new byte[262144];long done=offset;int n;
            try{while((n=in.read(buffer))!=-1){if(cancelled.getAsBoolean())throw new InterruptedIOException("Partial model retained");if(n>size-done)throw new IOException("Model response exceeds expected size");out.write(buffer,0,n);done+=n;progress.accept(done);}}
            finally{out.getFD().sync();}
        }
        if(part.length()!=size)throw new EOFException("Download incomplete; partial retained");
    }
}
