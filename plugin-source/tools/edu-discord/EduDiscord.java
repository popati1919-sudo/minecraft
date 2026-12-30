package ca.larperscoin.edu;

import com.google.inject.Inject;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.google.gson.*;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.command.*;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.proxy.*;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

public final class EduDiscord implements SimpleCommand {
    static final String[] ICONS="Book Balloon Rail Alex Cookie Fish Agent Cake Pickaxe WaterBucket Steve Apple Carrot Panda Sign Potion Map Llama".split(" ");
    static final List<String> ACTIONS=List.of("status","update","reload","test","recreate","recover");
    final ProxyServer server;
    final Path dir;
    final Logger log;
    final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"Larry-Education");t.setDaemon(true);return t;});
    final Properties state=new Properties();
    final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    Map<String,String> config=Map.of();
    String endpoint="";
    volatile String status="Initialisation";
    long blockedUntil,nextCheck;
    int failures;
    boolean ready,probe;
    final Set<String> refreshed=new HashSet<>();
    @Inject public EduDiscord(ProxyServer server,@DataDirectory Path dir,Logger log){
        this.server=server;this.dir=dir;this.log=log;
    }
    String lastCodes="";
    boolean joinPending;
    long lastJoinRefresh;
    @Subscribe public void connected(ServerConnectedEvent event){
        if(event.getPreviousServer().isPresent())return;
        var player=event.getPlayer();
        String expected="education:"+player.getUniqueId();
        if(player.getGameProfileProperties().stream().anyMatch(p->
            "larry_edition".equals(p.getName())&&expected.equals(p.getValue())))
            worker.execute(()->joinPending=true);
    }
    static String fingerprint(Collection<Code> codes)throws Exception{
        List<String> keys=new ArrayList<>();
        for(Code c:codes)keys.add(c.key()+"="+c.link());
        Collections.sort(keys);
        return hash(String.join("\n",keys).getBytes(StandardCharsets.UTF_8));
    }
    void check(){
        long now=System.currentTimeMillis();
        if(!ready&&!Boolean.getBoolean("larry.edu.probe")||now<blockedUntil)return;
        try{
            var list=accounts();
            if(!probe){probe=true;log.info("Extension Education accessible en lecture.");}
            if(!ready)return;
            List<Code> codes=new ArrayList<>();
            for(Object account:list){
                Code c=decode(account);
                if(c!=null)codes.add(c);
            }
            String current=fingerprint(codes);
            boolean joined=joinPending&&now-lastJoinRefresh>=10000&&!codes.isEmpty();
            if(joined||now>=nextCheck||!current.equals(lastCodes)){
                run(joined?"update":"poll",null,new String[0]);
                if(failures==0){
                    lastCodes=current;
                    if(joined){joinPending=false;lastJoinRefresh=now;}
                }
            }
        }catch(Exception unavailable){
            probe=false;
            status="En attente d’EduGeyser. Nouvelle vérification automatique.";
            if(flag("debug"))log.info(status+" "+unavailable.getClass().getSimpleName());
        }
    }
    @Subscribe public void init(ProxyInitializeEvent event){
        var cm=server.getCommandManager();
        cm.register(cm.metaBuilder("edudiscord").plugin(this).build(),this);
        worker.execute(()->run("reload",null,new String[0]));
        worker.scheduleWithFixedDelay(this::check,2,2,TimeUnit.SECONDS);
    }
    @Subscribe public void stop(ProxyShutdownEvent event){worker.shutdownNow();}
    public boolean hasPermission(Invocation i){return i.source() instanceof ConsoleCommandSource || i.source().hasPermission("larrysmp.edudiscord.admin");}
    public List<String> suggest(Invocation i){
        String[] a=i.arguments();
        return !hasPermission(i)||a.length>1?List.of():ACTIONS.stream().filter(x->a.length==0||x.startsWith(a[0])).toList();
    }
    public void execute(Invocation i){
        if(!hasPermission(i))return;
        var a=i.arguments();String op=a.length==0?"status":a[0].toLowerCase(Locale.ROOT);
        if(op.equals("status"))i.source().sendMessage(Component.text(status));
        else if(!ACTIONS.contains(op))i.source().sendMessage(Component.text(String.join(" | ",ACTIONS)));
        else worker.execute(()->run(op,i.source(),a));
    }
    static class Problem extends IOException { Problem(String s){super(s);} }
    boolean flag(String k){return Boolean.parseBoolean(config.get(k));}
    int number(String k){return Integer.parseInt(config.get(k));}
    void load()throws Exception{
        ready=false;
        Files.createDirectories(dir);
        Path file=dir.resolve("config.yml");
        if(Files.notExists(file))try(var in=getClass().getResourceAsStream("/config.yml")){Files.copy(in,file);}
        Map<String,String> values=new HashMap<>();
        for(String raw:Files.readAllLines(file)){
            String line=raw.strip();
            if(line.isBlank()||line.startsWith("#")||line.equals("education-discord:"))continue;
            String[] parts=line.split(":",2);String v=parts[1].strip();
            if(v.startsWith("\"")&&v.endsWith("\""))v=JsonParser.parseString(v).getAsString();
            values.put(parts[0],v);
        }
        config=values;
        if(number("image-width")<4||number("image-width")>4096||number("image-height")<1||number("image-height")>1024||
           !values.get("embed-color").matches("#[a-fA-F0-9]{6}"))throw new Problem("Dimensions ou couleur invalides.");
        Files.createDirectories(dir.resolve(values.get("icon-folder")));
        state.clear();
        Path ids=dir.resolve("messages.properties");
        if(Files.exists(ids))try(var in=Files.newInputStream(ids)){state.load(in);}
        endpoint=values.get("webhook-url");
        if(!flag("enabled")||endpoint.isEmpty()){status="Synchronisation inactive. Vérifie enabled et webhook-url.";return;}
        if(!endpoint.matches("https://discord[.]com/api/(v10/)?webhooks/[0-9]+/[A-Za-z0-9_.-]+"))throw new Problem("Adresse du webhook Discord invalide.");
        if(!endpoint.contains("/v10/"))endpoint=endpoint.replace("/api/","/api/v10/");
        nextCheck=0;ready=true;status="Configuration chargée, en attente des codes.";
    }
    void save()throws IOException{
        Path tmp=dir.resolve("messages.tmp"),dst=dir.resolve("messages.properties");
        try(var out=new FileOutputStream(tmp.toFile())){state.store(out,"Messages Education");out.getFD().sync();}
        Files.move(tmp,dst,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
    }
    static Object read(Object obj,String name)throws Exception{
        var field=obj.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(obj);
    }
    Collection<?> accounts()throws Exception{
        Object plugin=server.getPluginManager().getPlugin("geyser").flatMap(c->c.getInstance()).orElseThrow();
        Class<?> impl=plugin.getClass().getClassLoader().loadClass("org.geysermc.geyser.GeyserImpl");
        var manager=impl.getMethod("extensionManager").invoke(impl.getMethod("getInstance").invoke(null));
        Object ext=manager.getClass().getMethod("extension",String.class).invoke(manager,"edu");
        if(!probe){
            var loader=ext.getClass().getClassLoader();
            var api=loader.loadClass("org.geysermc.extension.edugeyser.DiscoveryClient");
            var symbols=api.getDeclaredField("CODE_SYMBOLS");
            symbols.setAccessible(true);
            if(!Arrays.equals(ICONS,(String[])symbols.get(null)))throw new Problem("Table de symboles EduGeyser incompatible.");
            api.getDeclaredMethod("createShareLink",String.class);
            api.getDeclaredMethod("parseJoinCode",String.class);
            var account=loader.loadClass("org.geysermc.extension.edugeyser.JoinCodeAccount");
            for(String f:List.of("active","tenantId","passcode","humanReadableCode"))account.getDeclaredField(f);
        }
        return (Collection<?>)read(read(ext,"joinCodeManager"),"accounts");
    }
    record Code(String key,String[] names,String link){}
    static Code decode(Object account)throws Exception{
        if(!Boolean.TRUE.equals(read(account,"active")))return null;
        String tenant=(String)read(account,"tenantId"),pass=(String)read(account,"passcode");
        if(tenant==null||tenant.isBlank()||pass==null||pass.split(",",-1).length!=4)return null;
        Class<?> api=account.getClass().getClassLoader().loadClass("org.geysermc.extension.edugeyser.DiscoveryClient");
        var parse=api.getDeclaredMethod("parseJoinCode",String.class);
        var link=api.getDeclaredMethod("createShareLink",String.class);
        parse.setAccessible(true);link.setAccessible(true);
        String labels=(String)parse.invoke(null,pass);
        if(!labels.equals(read(account,"humanReadableCode"))||!pass.equals(read(account,"passcode"))||!Boolean.TRUE.equals(read(account,"active")))return null;
        String url=(String)link.invoke(null,pass);
        if(!url.startsWith("https://education.minecraft.net/joinworld/"))return null;
        return new Code(hash(tenant.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)).substring(0,16),labels.split(", "),url);
    }
    static String hash(byte[] data)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}
    BufferedImage icon(String name)throws IOException{
        if(!Arrays.asList(ICONS).contains(name))throw new Problem("Symbole Education inconnu.");
        Path path=dir.resolve(config.get("icon-folder")).resolve(name+".png");
        try{
            BufferedImage img=ImageIO.read(path.toFile());
            if(img!=null)return img;
        }catch(IOException ignored){}
        throw new Problem("Texture manquante ou illisible : "+path);
    }
    byte[] render(String[] names)throws IOException{
        if(names.length!=4)throw new Problem("Quatre symboles sont nécessaires.");
        int w=number("image-width"),h=number("image-height"),cell=w/4;
        var canvas=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        var g=canvas.createGraphics();
        try{
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            for(int i=0;i<4;i++){
                var image=icon(names[i]);
                double scale=Math.min(Math.min(256,cell)/(double)image.getWidth(),Math.min(256,h)/(double)image.getHeight());
                int x=Math.max(1,(int)Math.round(image.getWidth()*scale)),y=Math.max(1,(int)Math.round(image.getHeight()*scale));
                g.drawImage(image,i*cell+(cell-x)/2,(h-y)/2,x,y,null);
            }
        }finally{g.dispose();}
        var out=new ByteArrayOutputStream();ImageIO.write(canvas,"png",out);return out.toByteArray();
    }
    byte[] multipart(Code code,byte[] image,String boundary)throws IOException{
        String name=config.get("server-name"),logo=config.get("server-logo-url");
        String title=name+" | Minecraft Education";
        String desc="Rejoins "+name+" directement depuis Minecraft Education grâce au code de connexion ci-dessous.\n\n"+
            "**Comment rejoindre le serveur ?**\n1. Ouvre Minecraft Education.\n2. Clique sur Jouer.\n3. Sélectionne Rejoindre un monde.\n4. Entre les quatre symboles dans l’ordre indiqué.\n\n"+
            "[Rejoindre "+name+"]("+code.link()+")\nActualisé <t:"+Instant.now().getEpochSecond()+":F>\n\n**Code de connexion**";
        Map<String,Object> embed=new LinkedHashMap<>();
        embed.put("title",title);embed.put("description",desc);embed.put("color",Integer.decode(config.get("embed-color")));
        embed.put("footer",Map.of("text",name+" • Minecraft Education"));
        embed.put("image",Map.of("url","attachment://code.png"));
        if(logo.startsWith("https://")&&!logo.contains("/webhooks/"))embed.put("thumbnail",Map.of("url",logo));
        Path logoPath=Path.of("server-icon.png");
        boolean local=logo.isEmpty()&&Files.isRegularFile(logoPath)&&Files.size(logoPath)<512000;
        var files=new ArrayList<Map<String,Object>>();
        files.add(Map.of("id",0,"filename","code.png"));
        if(local){
            embed.put("thumbnail",Map.of("url","attachment://logo.png"));
            files.add(Map.of("id",1,"filename","logo.png"));
        }
        var button=Map.of("type",2,"style",5,"label","Rejoindre "+name,"url",code.link());
        var body=Map.of("embeds",List.of(embed),"allowed_mentions",Map.of("parse",List.of()),"flags",4096,
            "components",List.of(Map.of("type",1,"components",List.of(button))),
            "attachments",files);
        var out=new ByteArrayOutputStream();
        out.write(("--"+boundary+"\r\nContent-Disposition: form-data; name=\"payload_json\"\r\nContent-Type: application/json\r\n\r\n"+
            new Gson().toJson(body)+"\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"files[0]\"; filename=\"code.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(image);
        if(local){out.write(("\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"files[1]\"; filename=\"logo.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));out.write(Files.readAllBytes(logoPath));}
        out.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.US_ASCII));return out.toByteArray();
    }
    static JsonObject json(String s){try{return JsonParser.parseString(s).getAsJsonObject();}catch(Exception e){return new JsonObject();}}
    void delay(double seconds){blockedUntil=Math.max(blockedUntil,System.currentTimeMillis()+(long)Math.ceil(seconds*1000)+250);}
    String request(String method,String id,Code code,byte[] image)throws Exception{
        if(System.currentTimeMillis()<blockedUntil)throw new Problem("Pause temporaire demandée par Discord.");
        String url=endpoint+(id==null?"":"/messages/"+id);
        if(code!=null)url+="?with_components=true"+(id==null?"&wait=true":"");
        var b=HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(18));
        var data=HttpRequest.BodyPublishers.noBody();
        if(code!=null){
            String boundary="Larry"+UUID.randomUUID().toString().replace("-","");
            b.header("Content-Type","multipart/form-data; boundary="+boundary);
            data=HttpRequest.BodyPublishers.ofByteArray(multipart(code,image,boundary));
        }
        boolean post=method.equals("POST");
        if(post){state.setProperty(code.key(),"pending");save();}
        HttpResponse<String> response;
        try{response=http.send(b.method(method,data).build(),HttpResponse.BodyHandlers.ofString());}
        catch(java.net.ConnectException|java.net.http.HttpConnectTimeoutException e){
            if(post){state.remove(code.key());save();}
            throw new Problem("Connexion à Discord impossible. Nouvelle tentative prévue.");
        }
        var result=json(response.body());int httpCode=response.statusCode();
        if(response.headers().firstValue("X-RateLimit-Remaining").orElse("").equals("0"))
            delay(Double.parseDouble(response.headers().firstValue("X-RateLimit-Reset-After").orElse("2")));
        if(post&&httpCode>=400&&httpCode<500){state.remove(code.key());save();}
        if(httpCode==429){
            delay(result.has("retry_after")?result.get("retry_after").getAsDouble():Double.parseDouble(response.headers().firstValue("Retry-After").orElse("60")));
            throw new Problem("Limite Discord atteinte, reprise différée.");
        }
        if(httpCode==404&&id!=null&&result.has("code")&&result.get("code").getAsInt()==10008)return null;
        if(httpCode<200||httpCode>=300)throw new Problem("Discord HTTP "+httpCode+".");
        if(method.equals("DELETE"))return id;
        String received=result.has("id")?result.get("id").getAsString():"";
        if(!received.matches("[0-9]{1,20}")||id!=null&&!id.equals(received))throw new Problem("Identifiant Discord non confirmé.");
        return received;
    }
    void sync(Code code,String op)throws Exception{
        String key=code.key(),id=state.getProperty(key);
        if("pending".equals(id))throw new Problem("Envoi incertain pour "+key+" : utilise edudiscord recover en console.");
        if(id!=null&&!id.matches("[0-9]{1,20}"))throw new Problem("Identifiant enregistré invalide.");
        byte[] png=render(code.names());
        String signature=hash((code.link()+hash(png)).getBytes(StandardCharsets.UTF_8));
        boolean force=!op.equals("poll")||flag("update-on-startup")&&!refreshed.contains(key);
        if(id!=null){
            if(op.equals("recreate")){
                request("GET",null,null,null);
                request("DELETE",id,null,null);
                state.remove(key);save();
            }else{
                boolean edit=force||!signature.equals(state.getProperty(key+".signature"));
                String found=edit?request("PATCH",id,code,png):request("GET",id,null,null);
                if(found!=null){
                    if(edit){state.setProperty(key+".signature",signature);save();}
                    refreshed.add(key);return;
                }
                if(!flag("recreate-deleted-message"))throw new Problem("Message supprimé, recréation désactivée.");
            }
        }
        String created=request("POST",null,code,png);
        state.setProperty(key,created);state.setProperty(key+".signature",signature);save();refreshed.add(key);
    }
    void recover(String[] args,CommandSource sender)throws Exception{
        if(!(sender instanceof ConsoleCommandSource)||args.length!=3||!"pending".equals(state.getProperty(args[1])))
            throw new Problem("Console : edudiscord recover <référence> <id ou absent>");
        if(args[2].equals("absent"))state.remove(args[1]);
        else{
            if(!args[2].matches("[0-9]{1,20}")||request("GET",args[2],null,null)==null||state.containsValue(args[2]))throw new Problem("Message inaccessible ou déjà associé.");
            state.setProperty(args[1],args[2]);
        }
        save();nextCheck=0;status="État rétabli.";
    }
    void run(String op,CommandSource sender,String[] args){
        String previous=status;
        try{
            if(op.equals("reload")){probe=false;load();}
            else if(!ready)status="Synchronisation inactive. Vérifie config.yml puis recharge.";
            else if(op.equals("test")){
                for(String icon:ICONS)icon(icon);
                request("GET",null,null,null);status="Webhook et 18 textures accessibles.";
            }else if(op.equals("recover"))recover(args,sender);
            else{
                int count=0;String error=null;
                Set<String> seen=new HashSet<>();
                for(Object account:accounts()){
                    try{
                        Code c=decode(account);if(c==null||!seen.add(c.key()))continue;
                        sync(c,op);count++;
                    }catch(Problem e){if(error==null)error=e.getMessage();}
                    catch(Exception e){error="Connexion ou lecture impossible ("+e.getClass().getSimpleName()+").";}
                }
                if(error!=null)throw new Problem(error);
                status=count==0?"Aucun code actif à quatre symboles. Nouvelle tentative prévue.":"Organisations synchronisées : "+count+".";
                failures=0;nextCheck=System.currentTimeMillis()+1000L*Math.max(5,number("check-interval-seconds"));
            }
            if(config.containsKey("debug")&&flag("debug")&&!status.equals(previous))log.info(status);
        }catch(Exception e){
            status=e instanceof Problem?e.getMessage():"Extension ou configuration indisponible ("+e.getClass().getSimpleName()+").";
            if(!status.equals(previous))log.warn(status);
            if(!op.equals("reload")){delay(Math.min(600,5L<<Math.min(7,failures++)));nextCheck=blockedUntil;}
        }
        if(sender!=null)sender.sendMessage(Component.text(status));
    }
}
