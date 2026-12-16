package com.emili.adaptivekeyboard;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Exercise transfer failures without relying on a live network. */
public final class PackDownloadTest {
    static final URL[] URLS;
    static {try{URLS=new URL[]{new URL("https://github.com/pack"),new URL("https://api.github.com/pack")};}catch(Exception e){throw new RuntimeException(e);}}
    static int checks;
    static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    static final class Response extends HttpURLConnection {
        final int status;final byte[] bytes;final String range,location;int failAt=-1;boolean disconnected;
        Response(int status,byte[] bytes,String range)throws Exception{super(URLS[0]);this.status=status;this.bytes=bytes;this.range=range;location=null;}
        Response(String location)throws Exception{super(URLS[0]);status=302;bytes=new byte[0];range=null;this.location=location;}
        @Override public int getResponseCode(){return status;}
        @Override public String getHeaderField(String key){return key.equals("Content-Range")?range:key.equals("Location")?location:null;}
        @Override public InputStream getInputStream(){return new InputStream(){int offset;
            @Override public int read()throws IOException{if(failAt>=0&&offset>=failAt)throw new SocketException("Software caused connection abort");return offset<bytes.length?bytes[offset++]&255:-1;}
            @Override public int read(byte[] b,int start,int length)throws IOException{if(failAt>=0&&offset>=failAt)throw new SocketException("Software caused connection abort");if(offset>=bytes.length)return -1;int n=Math.min(length,bytes.length-offset);if(failAt>=0)n=Math.min(n,failAt-offset);System.arraycopy(bytes,offset,b,start,n);offset+=n;return n;}
        };}
        @Override public void disconnect(){disconnected=true;}@Override public boolean usingProxy(){return false;}@Override public void connect(){}
    }
    static final class Server implements PackDownload.Connection {
        final Queue<Object> replies=new ArrayDeque<>();final List<String> hosts=new ArrayList<>();final List<Response> opened=new ArrayList<>();
        Server(Object... replies){this.replies.addAll(Arrays.asList(replies));}
        @Override public HttpURLConnection open(URL url)throws IOException{
            hosts.add(url.getHost());Object next=replies.poll();if(next instanceof IOException)throw (IOException)next;if(next==null)throw new IOException("No more responses");Response result=(Response)next;opened.add(result);return result;
        }
    }
    static void fetch(File file,byte[] bytes,String sha,Server server)throws Exception{PackDownload.fetch(URLS,file,bytes.length,sha,()->true,state->{},server);check(Arrays.equals(Files.readAllBytes(file.toPath()),bytes),"exact downloaded bytes");for(Response r:server.opened)check(r.disconnected,"connection closed");}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Paths.get(args[0]),"download-test-");File file=dir.resolve("pack.download").toFile();byte[] bytes="offline dictionary content".getBytes("UTF-8");Files.write(file.toPath(),bytes);String sha=PackDownload.hash(file);file.delete();
        try{
            Server direct=new Server(new Response(200,bytes,null));fetch(file,bytes,sha,direct);check(direct.hosts.equals(Arrays.asList("github.com")),"normal host");file.delete();
            Server dns=new Server(new UnknownHostException("No address associated with hostname"),new Response(200,bytes,null));fetch(file,bytes,sha,dns);check(dns.hosts.equals(Arrays.asList("github.com","api.github.com")),"DNS fallback");file.delete();
            Response aborted=new Response(200,bytes,null);aborted.failAt=8;Response resumed=new Response(206,Arrays.copyOfRange(bytes,8,bytes.length),"bytes 8-"+(bytes.length-1)+"/"+bytes.length);
            fetch(file,bytes,sha,new Server(aborted,resumed));check("bytes=8-".equals(resumed.getRequestProperty("Range")),"resume starts after saved bytes");file.delete();
            aborted=new Response(200,bytes,null);aborted.failAt=8;Response restarted=new Response(200,bytes,null);fetch(file,bytes,sha,new Server(aborted,restarted));check("bytes=8-".equals(restarted.getRequestProperty("Range")),"ignored Range safely restarts");file.delete();
            Files.write(file.toPath(),Arrays.copyOf(bytes,8));Response wrongRange=new Response(206,bytes,"bytes 0-"+(bytes.length-1)+"/"+bytes.length);fetch(file,bytes,sha,new Server(wrongRange,new Response(200,bytes,null)));file.delete();
            byte[] corrupt=bytes.clone();corrupt[0]^=1;fetch(file,bytes,sha,new Server(new Response(200,corrupt,null),new Response(200,bytes,null)));file.delete();
            fetch(file,bytes,sha,new Server(new Response(200,Arrays.copyOf(bytes,bytes.length+1),null),new Response(200,bytes,null)));file.delete();
            Server cancelled=new Server(new Response(200,bytes,null));try{PackDownload.fetch(URLS,file,bytes.length,sha,()->false,state->{},cancelled);throw new AssertionError("cancel expected");}catch(InterruptedIOException expected){check(cancelled.hosts.isEmpty(),"unchecked before network");}
            AtomicBoolean wanted=new AtomicBoolean(true);Server active=new Server(new Response(200,bytes,null));try{PackDownload.fetch(URLS,file,bytes.length,sha,wanted::get,state->wanted.set(false),active);throw new AssertionError("cancel expected");}catch(InterruptedIOException expected){check(active.hosts.size()==1,"cancel does not retry");check(active.opened.get(0).disconnected,"cancel closes connection");}file.delete();
            Server bounded=new Server(new SocketException("abort"),new SocketException("abort"),new SocketException("abort"));try{fetch(file,bytes,sha,bounded);throw new AssertionError("failure expected");}catch(SocketException expected){check(bounded.hosts.size()==3,"three attempts only");}
            Server insecure=new Server(new Response("http://release-assets.githubusercontent.com/pack"),new Response("https://example.com/pack"),new Response("https://github.com.evil.test/pack"));try{fetch(file,bytes,sha,insecure);throw new AssertionError("redirect rejection expected");}catch(IOException expected){check(insecure.hosts.size()==3,"reject insecure and unrelated redirects");}
            Server redirect=new Server(new Response("https://release-assets.githubusercontent.com/pack"),new Response(200,bytes,null));fetch(file,bytes,sha,redirect);check(redirect.hosts.get(1).equals("release-assets.githubusercontent.com"),"approved redirect");
            check(LanguageEngine.CODES.length==39,"all experimental dictionaries retained, Sanskrit, Vietnamese, Arabic, Nordic, Valencian, Thai, Nahuatl, Maya and the second batch");check(LanguageEngine.AVAILABLE_CODES.length==37,"thirty-seven active languages (P6 items 13, 22 and 24; Hindi and Sanskrit; Japanese, rc43; Vietnamese, Arabic, Swedish, Norwegian, Danish, Icelandic and Valencian, 13 Dec 2026; Thai, Nahuatl, Yucatec Maya and K'iche', 14 Dec 2026)");check(!Arrays.asList(LanguageEngine.AVAILABLE_CODES).contains("ja-Kana"),"Japanese script packs stay hidden");
        }finally{Files.deleteIfExists(file.toPath());Files.delete(dir);}
        System.out.println(checks+" download recovery, cancellation, integrity and retained-library checks passed");
    }
}
