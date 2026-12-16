package com.emili.adaptivekeyboard;

import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.function.BooleanSupplier;

/** Bounded retries with verified resume; no credentials or typing data. */
final class PackDownload {
    interface Progress {void update(String state);}
    interface Connection {HttpURLConnection open(URL url)throws IOException;}
    static void fetch(URL[] urls,File file,long bytes,String sha,BooleanSupplier wanted,Progress progress)throws IOException{
        fetch(urls,file,bytes,sha,wanted,progress,url->(HttpURLConnection)url.openConnection());
    }
    /** P6 item 7: an installed pack from an earlier catalog ("es-0123456789abcdef.sqlite" that is not the current file). */
    static boolean olderVersion(String name,String code,String current){
        return name!=null&&!name.equals(current)&&name.matches(java.util.regex.Pattern.quote(code)+"-[0-9a-f]{16}\\.sqlite");
    }
    /**
     * Free space a download needs: the expanded database twice (temporary copy and the combined
     * dictionary), the other installed packs (the combined dictionary is rebuilt from them), the
     * compressed file and a margin. An update frees its older file once the new one verifies,
     * so that file's size is credited and an update on a nearly full phone still succeeds.
     */
    static long requiredSpace(long expanded,long compressed,long existing,long replaced){
        long margin=32L*1024*1024,minimum=expanded+compressed+margin;
        return Math.max(minimum,expanded*2+existing+compressed+margin-Math.max(0,replaced));
    }
    /** Bytes between "is this language still selected?" checks while a pack decompresses. */
    static final long CHECK_INTERVAL=1024L*1024;
    /**
     * rc40 ANR fix: a lock-free "at most once per interval" gate. The keyboard calls it on the main
     * thread whenever a text field opens, so it must never wait for a running download.
     */
    static final class Throttle{
        private final long interval;private final java.util.concurrent.atomic.AtomicLong last=new java.util.concurrent.atomic.AtomicLong(Long.MIN_VALUE/2);
        Throttle(long interval){this.interval=interval;}
        boolean claim(long now){
            long previous=last.get();
            return now-previous>=interval&&last.compareAndSet(previous,now);
        }
    }
    /** Updates run in the background on unmetered networks only, for languages the user selected. */
    static boolean autoUpdate(boolean selected,boolean outdated,boolean unmetered){return selected&&outdated&&unmetered;}
    static void check(BooleanSupplier wanted)throws InterruptedIOException{if(!wanted.getAsBoolean())throw new InterruptedIOException("Download deselected");}
    static void fetch(URL[] urls,File file,long bytes,String sha,BooleanSupplier wanted,Progress progress,Connection factory)throws IOException{
        IOException failure=null;
        for(int attempt=0;attempt<3;attempt++){
            check(wanted);HttpURLConnection connection=null;
            try{
                long offset=file.length();if(offset>bytes){if(!file.delete())throw new IOException("Cannot clear download");offset=0;}
                if(offset<bytes){
                    URL url=urls[Math.min(attempt,urls.length-1)];
                    // Redirects may point at signed release-asset URLs. Only HTTPS GitHub hosts are allowed.
                    for(int redirect=0;;redirect++){
                        check(wanted);connection=factory.open(url);connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(15000);connection.setReadTimeout(20000);
                        connection.setRequestProperty("Accept","application/octet-stream");connection.setRequestProperty("Accept-Encoding","identity");connection.setRequestProperty("User-Agent","AMK-language-packs");
                        if(offset>0)connection.setRequestProperty("Range","bytes="+offset+"-");
                        int status=connection.getResponseCode();
                        if(status==301||status==302||status==303||status==307||status==308){
                            if(redirect>=5)throw new IOException("Too many dictionary redirects");
                            URL next=new URL(url,connection.getHeaderField("Location"));String host=next.getHost();
                            if(!next.getProtocol().equals("https")||!(host.equals("github.com")||host.equals("api.github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com")))throw new IOException("Invalid dictionary redirect");
                            connection.disconnect();connection=null;url=next;continue;
                        }
                        if(status==200)offset=0;
                        else if(status==206){String expected="bytes "+offset+"-"+(bytes-1)+"/"+bytes;if(!expected.equals(connection.getHeaderField("Content-Range")))throw new IOException("Invalid dictionary range");}
                        else throw new IOException("Download unavailable ("+status+")");
                        break;
                    }
                    long count=offset;int previous=-1;
                    try(InputStream input=connection.getInputStream();OutputStream output=new FileOutputStream(file,offset>0)){
                        byte[] buffer=new byte[32768];int n;
                        while((n=input.read(buffer))!=-1){check(wanted);count+=n;if(count>bytes){output.close();file.delete();throw new IOException("Dictionary size mismatch");}output.write(buffer,0,n);int percent=(int)(count*100/bytes);if(percent!=previous){previous=percent;progress.update("Downloading · "+percent+"%");}}
                    }
                    if(count!=bytes)throw new EOFException("Dictionary connection interrupted");
                }
                check(wanted);
                if(!hash(file).equals(sha)){file.delete();throw new IOException("Download integrity check failed");}
                return;
            }catch(InterruptedIOException e){check(wanted);failure=e;}
            catch(IOException e){failure=e;}
            finally{if(connection!=null)connection.disconnect();}
            if(attempt<2){check(wanted);progress.update("Connection interrupted · retrying ("+(attempt+2)+"/3)");}
        }
        throw failure;
    }
    static String hash(File file)throws IOException{
        try{
            MessageDigest hash=MessageDigest.getInstance("SHA-256");try(InputStream input=new FileInputStream(file)){byte[] buffer=new byte[32768];int n;while((n=input.read(buffer))!=-1)hash.update(buffer,0,n);}
            StringBuilder value=new StringBuilder();for(byte b:hash.digest())value.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return value.toString();
        }catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}
    }
}
