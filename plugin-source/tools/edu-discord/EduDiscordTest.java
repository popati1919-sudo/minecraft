package ca.larperscoin.edu;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.net.*;
import javax.imageio.ImageIO;
import com.sun.net.httpserver.HttpServer;
public class EduDiscordTest {
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("education");
        var d=new EduDiscord(null,dir,null);d.load();
        String[] names={"Book","WaterBucket","Agent","Llama"};
        try{d.render(names);throw new AssertionError();}catch(EduDiscord.Problem e){assert e.getMessage().contains("Book.png");}
        for(int i=0;i<4;i++){
            var img=new BufferedImage(2,1,BufferedImage.TYPE_INT_ARGB);
            img.setRGB(0,0,0xff112230+i);
            ImageIO.write(img,"png",dir.resolve("education-icons/"+names[i]+".png").toFile());
        }
        var output=ImageIO.read(new ByteArrayInputStream(d.render(names)));
        assert output.getWidth()==1024&&output.getHeight()==256;
        for(int i=0;i<4;i++){
            assert output.getRGB(256*i,70)==0xff112230+i;
            assert output.getRGB(256*i,0)==0 && output.getRGB(256*i+180,128)==0;
        }
        var h=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var calls=new java.util.concurrent.CopyOnWriteArrayList<String>();
        var replies=new java.util.concurrent.ConcurrentLinkedQueue<Integer>();
        h.createContext("/",x->{
            String method=x.getRequestMethod();calls.add(method);
            String payload=new String(x.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.ISO_8859_1);
            Integer next=replies.poll();int n=next==null?200:next;
            if((method.equals("POST")||method.equals("PATCH"))&&(!payload.contains("files[0]")||!payload.contains("attachment://code.png")||!payload.contains("allowed_mentions")))n=400;
            byte[] data=(n==404?"{\"code\":10008}":n==429?"{\"retry_after\":8}":"{\"id\":\"12345\"}").getBytes();
            x.sendResponseHeaders(n,data.length);x.getResponseBody().write(data);x.close();
        });
        h.start();
        try{
            String url="http://127.0.0.1:"+h.getAddress().getPort();
            d.endpoint=url;
            var c=new EduDiscord.Code("a",names,"https://example.invalid/");
            d.sync(c,"poll");d.sync(c,"poll");
            var changed=new EduDiscord.Code("a",new String[]{"Agent","Book","WaterBucket","Llama"},c.link());
            d.sync(changed,"poll");
            d.sync(c,"poll");
            d=new EduDiscord(null,dir,null);d.load();d.endpoint=url;
            d.sync(c,"poll");replies.add(404);d.sync(c,"poll");
            d.sync(c,"recreate");
            assert calls.equals(List.of("POST","GET","PATCH","PATCH","PATCH","GET","POST","GET","DELETE","POST")):calls;
            for(int n:new int[]{503,429}){
                replies.add(n);
                try{d.sync(c,"update");throw new AssertionError();}catch(EduDiscord.Problem expected){}
                assert d.state.getProperty("a").equals("12345");
            }
            assert d.blockedUntil>System.currentTimeMillis()+7000;
            d.blockedUntil=0;replies.add(503);
            var second=new EduDiscord.Code("b",names,"https://example.invalid/");
            try{d.sync(second,"poll");throw new AssertionError();}catch(EduDiscord.Problem expected){}
            int before=calls.size();
            try{d.sync(second,"poll");throw new AssertionError();}catch(EduDiscord.Problem expected){}
            assert calls.size()==before;
            System.out.println("Tests PNG et Discord locaux réussis");
        }finally{h.stop(0);}
    }
}