package com.swishai.mobile;

import android.content.Context;
import android.util.Log;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Internal diagnostics only, no video, media export or analysis history. */
public final class AppLog {
    private final File file;
    public AppLog(Context context){file=new File(context.getFilesDir(),"camera-diagnostics.log");}
    public synchronized void write(String event,Throwable error){
        if(error==null)Log.i("SwishAI",event);else Log.e("SwishAI",event,error);
        try{
            if(file.length()>512*1024){File previous=new File(file.getParentFile(),"camera-diagnostics.previous.log");if(previous.exists()&&!previous.delete())Log.w("SwishAI","Could not rotate diagnostics");if(!file.renameTo(previous))Log.w("SwishAI","Could not rename diagnostics");}
            try(PrintWriter out=new PrintWriter(new FileWriter(file,true))){
                out.println(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS",Locale.US).format(new Date())+" ["+Thread.currentThread().getName()+"] "+event);
                if(error!=null)error.printStackTrace(out);
            }
        }catch(IOException loggingError){Log.e("SwishAI","Cannot write diagnostics",loggingError);}
    }
}
