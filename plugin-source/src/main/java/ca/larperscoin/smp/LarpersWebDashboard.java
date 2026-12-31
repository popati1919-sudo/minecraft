package ca.larperscoin.smp;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.Statistic;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.ArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Deque;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class LarpersWebDashboard {
    private final JavaPlugin plugin;
    private final LarpersCoin core;
    private HttpServer server;
    private java.util.concurrent.ExecutorService executor;
    private int failedAuth=0;
    private long authWindow=0;
    private synchronized boolean authLimited(){long now=System.currentTimeMillis();if(now-authWindow>=60000L){authWindow=now;failedAuth=0;}return failedAuth>=60;}
    private synchronized void countAuthFailure(){if(failedAuth<60)failedAuth++;}
    private String token;
    private final Deque<String> consoleLines = new ConcurrentLinkedDeque<>();
    private final Map<String, GrimAlertSummary> grimAlerts = new ConcurrentHashMap<>();
    private Handler consoleHandler;

    private static final class GrimAlertSummary {
        private int count;
        private String latest = "";
        private final Deque<String> recent = new ConcurrentLinkedDeque<>();
        synchronized void add(String line) {
            count++;
            latest = line;
            recent.addFirst(line);
            while (recent.size() > 5) recent.pollLast();
        }
        synchronized String toJson(String player, LarpersWebDashboard owner) {
            StringBuilder out = new StringBuilder("{\"player\":\"")
                    .append(owner.json(player)).append("\",\"count\":").append(count)
                    .append(",\"latest\":\"").append(owner.json(latest)).append("\",\"details\":[");
            boolean first = true;
            for (String item : recent) {
                if (!first) out.append(',');
                first = false;
                out.append("\"").append(owner.json(item)).append("\"");
            }
            return out.append("]}").toString();
        }
    }

    void recordGrimFlag(String player, String check, String verbose) {
        String name = (player == null || player.isBlank()) ? "Joueur inconnu" : player;
        String checkName = check == null ? "Check inconnu" : check;
        String category = classifyGrimCheck(checkName);
        String detail = java.time.LocalTime.now().withNano(0) + " [GRIM] " + name + " | "
                + category + " | " + checkName + " | " + (verbose == null ? "" : verbose);
        // Les alertes Grim restent dans leur panneau regroupé; ne pas les dupliquer dans la console web.
        grimAlerts.computeIfAbsent(name, ignored -> new GrimAlertSummary()).add(detail);
    }

    LarpersWebDashboard(JavaPlugin plugin, LarpersCoin core) {
        this.plugin = plugin;
        this.core = core;
        if (plugin.getConfig().getBoolean("network.auth-only", false)
                || !plugin.getConfig().getBoolean("web-admin.enabled", true)) return;
        try {
            // Resolve the policy before accepting requests on the HTTP worker threads.
            if(!WebInputPolicy.clean("/",128))throw new IOException("Validation web indisponible");
            // JDK HTTP server bounds slow requests and response writes (seconds).
            System.setProperty("sun.net.httpserver.maxReqTime","10");
            System.setProperty("sun.net.httpserver.maxRspTime","20");
            File file = new File(plugin.getDataFolder(), "web-admin.yml");
            YamlConfiguration cfg = new YamlConfiguration();
            if (file.exists()) cfg.load(file);
            token = cfg.getString("token", "");
            if (token == null || token.length() < 40) {
                byte[] bytes = new byte[32];
                new SecureRandom().nextBytes(bytes);
                token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
                cfg.set("token", token);
                cfg.save(file);
                plugin.getLogger().warning("Dashboard Larry: nouveau jeton administrateur créé. Il est enregistré dans "
                        + file.getAbsolutePath() + " — ne le partage jamais.");
            }
            String bind = plugin.getConfig().getString("web-admin.bind", "127.0.0.1");
            if (!"127.0.0.1".equals(bind) && !"::1".equals(bind)) {
                throw new IOException("Dashboard: adresse non locale refusée; utiliser un tunnel HTTPS authentifié.");
            }
            int port = Math.max(1, Math.min(65535, plugin.getConfig().getInt("web-admin.port", 8765)));
            try {
                server = HttpServer.create(new InetSocketAddress(bind, port), 32);
            } catch (IOException bindError) {
                if (port != 80) throw bindError;
                port = 8765;
                server = HttpServer.create(new InetSocketAddress(bind, port), 32);
                plugin.getLogger().warning("Le port 80 est occupé; dashboard déplacé sur le port 8765.");
            }
            server.createContext("/", this::handle);
            executor=new java.util.concurrent.ThreadPoolExecutor(3,3,0L,TimeUnit.MILLISECONDS,
                new java.util.concurrent.ArrayBlockingQueue<>(32),r->{
                    Thread t=new Thread(r,"Larry-WebAdmin");t.setDaemon(true);return t;
                },new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
            server.setExecutor(executor);
            consoleHandler = new Handler() {
                @Override public void publish(LogRecord record) {
                    if (record == null || !isLoggable(record)) return;
                    String message = record.getMessage();
                    if (message == null || message.isBlank()) return;
                    // Grim peut émettre une ligne par tick/flag. Les événements sont déjà
                    // conservés dans grimAlerts; ne pas les recopier dans la console temps réel.
                    if (message.contains("[GRIM]")) return;
                    if(message.toLowerCase(java.util.Locale.ROOT).matches("(?s).*(/login|/register|password|mot de passe|webhook|authorization|token|jeton|secret).*"))return;
                    String line = java.time.LocalTime.now().withNano(0) + " [" + record.getLevel().getName()
                            + "] " + message;
                    consoleLines.addLast(line);
                    while (consoleLines.size() > 400) consoleLines.pollFirst();
                    if (record.getThrown() != null) {
                        String detail = record.getThrown().toString();
                        if (!detail.toLowerCase(java.util.Locale.ROOT).matches("(?s).*(/login|/register|password|mot de passe|webhook|authorization|token|jeton|secret).*")) {
                            consoleLines.addLast(java.time.LocalTime.now().withNano(0) + " [ERROR] " + detail);
                            while (consoleLines.size() > 400) consoleLines.pollFirst();
                        }
                    }
                }
                @Override public void flush() { }
                @Override public void close() { }
            };
            Logger.getLogger("").addHandler(consoleHandler);
            // LarpersCoin est chargé tôt pour fournir le générateur du lobby.
            // Attendre le tick suivant garantit que GrimAC (chargé après STARTUP) est activé.
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (Bukkit.getPluginManager().isPluginEnabled("GrimAC")) {
                    try {
                        Class<?> hook = Class.forName("ca.larperscoin.smp.GrimAlertHook");
                        hook.getMethod("register", JavaPlugin.class, LarpersWebDashboard.class).invoke(null, plugin, this);
                    } catch (Throwable error) {
                        plugin.getLogger().severe("Impossible de connecter les alertes Grim au dashboard: " + error.getMessage());
                    }
                } else {
                    plugin.getLogger().warning("GrimAC absent: le panneau d'alertes Grim restera vide sur cette instance.");
                }
            }, 1L);
            server.start();
            String dashboardUrl = port == 80 ? "http://" + bind : "http://" + bind + ":" + port;
            plugin.getLogger().info("Dashboard Larry actif sur " + dashboardUrl
                    + " (jeton dans plugins/LarpersCoin/web-admin.yml).");
        } catch (LinkageError ex) {
            plugin.getLogger().severe("Dashboard désactivé. Réinstaller le JAR complet de LarpersCoin, serveur arrêté, puis redémarrer. Classe indisponible : "+ex.getMessage());
        } catch (Exception ex) {
            plugin.getLogger().severe("Impossible de démarrer le dashboard web: " + ex.getMessage());
        }
    }

    void shutdown() {
        if (server != null) server.stop(1);
        if(executor!=null)executor.shutdownNow();
        if (consoleHandler != null) {
            Logger.getLogger("").removeHandler(consoleHandler);
            consoleHandler.close();
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            if (!WebInputPolicy.clean(path, 128) || exchange.getRequestURI().toString().length() > 4096) {
                send(exchange,400,"application/json; charset=utf-8","{\"error\":\"Requête invalide\"}");return;
            }
            if (path.equals("/") && exchange.getRequestMethod().equals("GET")) {
                send(exchange, 200, "text/html; charset=utf-8", PAGE);
                return;
            }
            if (!authorized(exchange)) {
                if(authLimited()){exchange.getResponseHeaders().set("Retry-After","60");send(exchange,429,"application/json; charset=utf-8","{\"error\":\"Trop de tentatives\"}");return;}
                countAuthFailure();
                exchange.getResponseHeaders().set("WWW-Authenticate", "Bearer");
                send(exchange, 401, "application/json; charset=utf-8", "{\"error\":\"Authentification administrateur requise\"}");
                return;
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                String type = exchange.getRequestHeaders().getFirst("Content-Type");
                if (type == null || !type.split(";",2)[0].trim().equalsIgnoreCase("application/json")) {
                    send(exchange,415,"application/json; charset=utf-8","{\"error\":\"JSON requis\"}");return;
                }
            }
            if (path.equals("/api/status") && exchange.getRequestMethod().equals("GET")) {
                send(exchange, 200, "application/json; charset=utf-8", statusJsonOnMainThread());
                return;
            }
            if (path.equals("/api/alerts/clear") && exchange.getRequestMethod().equals("POST")) {
                try {
                    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
                    var future=Bukkit.getScheduler().callSyncMethod(plugin, () -> {
                        if(System.nanoTime()>=deadline)return false;
                        grimAlerts.clear();
                        consoleLines.removeIf(line -> line.contains("[GRIM]") || line.contains("[AntiCheat]"));
                        if (core.getAntiCheat() != null) core.getAntiCheat().clearDashboardReports();
                        return true;
                    });
                    try{if(!future.get(15,TimeUnit.SECONDS))throw new java.util.concurrent.TimeoutException();}catch(Exception ex){future.cancel(false);throw ex;}
                    send(exchange, 200, "application/json; charset=utf-8", "{\"ok\":true,\"message\":\"Signalements effacés. Les détections continuent normalement.\"}");
                } catch (Exception ex) {
                    plugin.getLogger().warning("Effacement des signalements impossible: " + ex.getMessage());
                    send(exchange, 503, "application/json; charset=utf-8", "{\"error\":\"Impossible d'effacer les signalements pour le moment.\"}");
                }
                return;
            }
            if (path.equals("/api/command") && exchange.getRequestMethod().equals("POST")) {
                byte[] request=exchange.getRequestBody().readNBytes(2049);
                if(request.length>2048){send(exchange,413,"application/json; charset=utf-8","{\"error\":\"Requête trop grande\"}");return;}
                String body=new String(request,StandardCharsets.UTF_8);
                String commandText=parseStringField(body,"command",512);
                if(commandText==null){send(exchange,400,"application/json; charset=utf-8","{\"error\":\"Commande JSON invalide\"}");return;}
                commandText=commandText.trim();
                if (commandText.startsWith("/")) commandText = commandText.substring(1).trim();
                if (!WebInputPolicy.command(commandText, plugin.getConfig().getBoolean("web-admin.unrestricted-commands", false))) {
                    send(exchange, 400, "application/json; charset=utf-8", "{\"error\":\"Commande invalide\"}");
                    return;
                }
                // Accepte aussi les termes courants "bois", "wood" et "log" pour le chêne.
                Matcher legacyLog = Pattern.compile("(?i)^give\\s+(\\S+)\\s+(?:log|wood|bois)(?:\\s+(\\d+))?(.*)$").matcher(commandText);
                if (legacyLog.matches()) {
                    String amount = legacyLog.group(1 + 1);
                    if (amount == null || amount.isBlank()) amount = "1";
                    String suffix = legacyLog.group(3) == null ? "" : legacyLog.group(3);
                    commandText = "give " + legacyLog.group(1) + " minecraft:oak_log " + amount + suffix;
                }
                final String safeCommand = commandText;
                try {
                    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
                    var future=Bukkit.getScheduler().callSyncMethod(plugin, () -> {
                        if(System.nanoTime()>=deadline)return false;
                        consoleLines.addLast(java.time.LocalTime.now().withNano(0) + " [WEB] Commande administrateur exécutée");
                        while (consoleLines.size() > 400) consoleLines.pollFirst();
                        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), safeCommand);
                    });
                    boolean accepted;
                    try{accepted=future.get(30,TimeUnit.SECONDS);}catch(java.util.concurrent.TimeoutException ex){future.cancel(false);throw ex;}
                    send(exchange, accepted ? 200 : 400, "application/json; charset=utf-8",
                            accepted ? "{\"ok\":true,\"message\":\"Commande exécutée par la console.\"}"
                                     : "{\"ok\":false,\"message\":\"Commande inconnue ou refusée; vérifie la syntaxe.\"}");
                } catch (Exception ex) {
                    plugin.getLogger().warning("Erreur de commande web: " + ex.getClass().getSimpleName()
                            + (ex.getMessage() == null ? "" : " - " + ex.getMessage()));
                    send(exchange, 503, "application/json; charset=utf-8", "{\"error\":\"Le serveur ne répond pas à temps. Réessaie.\"}");
                }
                return;
            }
            if (path.equals("/api/suggest") && exchange.getRequestMethod().equals("GET")) {
                String prefix = WebInputPolicy.query(exchange.getRequestURI().getRawQuery(), "q", 256);
                if(prefix==null){send(exchange,400,"application/json; charset=utf-8","{\"error\":\"Suggestion trop longue\"}");return;}
                final String completionInput = prefix.startsWith("/") ? prefix.substring(1) : prefix;
                if (completionInput.contains(";") || completionInput.contains("--") || completionInput.contains("/*") || completionInput.contains("*/")) {
                    send(exchange,400,"application/json; charset=utf-8","{\"error\":\"Suggestion invalide\"}");return;
                }
                if (completionInput.contains(" ") && !WebInputPolicy.command(completionInput, plugin.getConfig().getBoolean("web-admin.unrestricted-commands", false))) {
                    send(exchange,400,"application/json; charset=utf-8","{\"error\":\"Suggestion refusée\"}");return;
                }
                java.util.concurrent.CompletableFuture<List<String>> result = new java.util.concurrent.CompletableFuture<>();
                var task=Bukkit.getScheduler().runTask(plugin, () -> {
                    if(result.isCancelled())return;
                    try {
                        // Utilise la CommandMap Bukkit/Paper: elle connait les commandes vanilla
                        // ET celles des plugins, y compris les suggestions d'arguments.
                        Object commandMap = Bukkit.getServer().getClass().getMethod("getCommandMap")
                                .invoke(Bukkit.getServer());
                        Object raw = commandMap.getClass()
                                .getMethod("tabComplete", org.bukkit.command.CommandSender.class, String.class)
                                .invoke(commandMap, Bukkit.getConsoleSender(), completionInput);
                        if (raw instanceof List<?> values) {
                            result.complete(values.stream().filter(String.class::isInstance)
                                    .map(String.class::cast).distinct().limit(30).toList());
                        } else result.complete(List.of());
                    } catch (Throwable error) {
                        try {
                            // Compatibilité avec les implémentations qui exposent cette méthode.
                            Object raw = Bukkit.getServer().getClass().getMethod("tabCompleteCommand", String.class)
                                    .invoke(Bukkit.getServer(), completionInput);
                            if (raw instanceof List<?> values) {
                                result.complete(values.stream().filter(String.class::isInstance)
                                        .map(String.class::cast).distinct().limit(30).toList());
                            } else result.complete(List.of());
                        } catch (Throwable ignored) {
                            result.complete(List.of("list", "tps", "plugins", "version", "whitelist list", "save-all")
                                    .stream().filter(x -> x.startsWith(completionInput)).toList());
                        }
                    }
                });
                try {
                    StringBuilder json = new StringBuilder("{\"suggestions\":[");
                    boolean first = true;
                    for (String item : result.get(5, TimeUnit.SECONDS)) {
                        if (!first) json.append(',');
                        first = false;
                        json.append("\"").append(json(item)).append("\"");
                    }
                    send(exchange, 200, "application/json; charset=utf-8", json.append("]}").toString());
                } catch (Exception ex) { result.cancel(false);task.cancel();send(exchange, 503, "application/json; charset=utf-8", "{\"error\":\"Suggestions indisponibles\"}"); }
                return;
            }
            if (path.equals("/api/player") && exchange.getRequestMethod().equals("GET")) {
                final String playerName = WebInputPolicy.query(exchange.getRequestURI().getRawQuery(), "name", 17);
                if (!WebInputPolicy.player(playerName)) {
                    send(exchange,400,"application/json; charset=utf-8","{\"error\":\"Pseudo invalide\"}");return;
                }
                java.util.concurrent.CompletableFuture<String> result = new java.util.concurrent.CompletableFuture<>();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player target = Bukkit.getPlayerExact(playerName);
                    result.complete(target == null ? null : playerJson(target));
                });
                try {
                    String json = result.get(8, TimeUnit.SECONDS);
                    if (json == null) send(exchange, 404, "application/json; charset=utf-8", "{\"error\":\"Joueur non connecté. Les statistiques détaillées et l'inventaire sont disponibles lorsqu'il est en ligne.\"}");
                    else send(exchange, 200, "application/json; charset=utf-8", json);
                } catch (Exception ex) { send(exchange, 503, "application/json; charset=utf-8", "{\"error\":\"Lecture du joueur indisponible\"}"); }
                return;
            }
            if (path.equals("/api/reset-password") && exchange.getRequestMethod().equals("POST")) {
                byte[] request=exchange.getRequestBody().readNBytes(1025);
                if(request.length>1024){send(exchange,413,"application/json; charset=utf-8","{\"error\":\"Requête trop grande\"}");return;}
                String body=new String(request,StandardCharsets.UTF_8);
                String playerName=parseStringField(body,"player",16);
                if(!WebInputPolicy.resetPlayer(playerName)){send(exchange,400,"application/json; charset=utf-8","{\"error\":\"Pseudo invalide\"}");return;}
                java.util.concurrent.CompletableFuture<Boolean> result = new java.util.concurrent.CompletableFuture<>();
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
                var task=Bukkit.getScheduler().runTask(plugin, () -> {if(System.nanoTime()<deadline && !result.isCancelled())result.complete(core.resetAuthAccount(playerName));});
                boolean ok;
                try { ok = result.get(10, TimeUnit.SECONDS); }
                catch (Exception ex) { result.cancel(false);task.cancel();send(exchange, 503, "application/json; charset=utf-8", "{\"error\":\"Serveur occupé; vérifier avant de réessayer\"}"); return; }
                send(exchange, ok ? 200 : 404, "application/json; charset=utf-8",
                        ok ? "{\"ok\":true,\"message\":\"Compte réinitialisé; le joueur devra refaire /register.\"}"
                           : "{\"error\":\"Aucun compte enregistré pour ce pseudo\"}");
                return;
            }
            send(exchange, 404, "application/json; charset=utf-8", "{\"error\":\"Introuvable\"}");
        } finally {
            exchange.close();
        }
    }

    // Narrow JSON decoder: exactly one named string property, with standard escapes.
    private static String parseStringField(String body,String name,int max){
        var pattern=Pattern.compile("^\\s*\\{\\s*\""+Pattern.quote(name)+"\"\\s*:\\s*\"((?:[^\"\\\\\\x00-\\x1f]|\\\\(?:[\"\\\\/bfnrt]|u[0-9a-fA-F]{4}))*)\"\\s*\\}\\s*$");
        var matcher=pattern.matcher(body);
        if(!matcher.matches())return null;
        String encoded=matcher.group(1);
        StringBuilder out=new StringBuilder();
        for(int i=0;i<encoded.length();i++){
            char ch=encoded.charAt(i);
            if(ch=='\\'){
                ch=encoded.charAt(++i);
                switch(ch){
                    case 'u' -> {ch=(char)Integer.parseInt(encoded.substring(i+1,i+5),16);i+=4;}
                    case 'b' -> ch='\b';
                    case 'f' -> ch='\f';
                    case 'n' -> ch='\n';
                    case 'r' -> ch='\r';
                    case 't' -> ch='\t';
                    default -> {}
                }
            }
            if(ch<32||out.length()>=max)return null;
            out.append(ch);
        }
        return out.toString();
    }
    private boolean authorized(HttpExchange exchange) {
        String supplied = exchange.getRequestHeaders().getFirst("X-Larry-Token");
        if (supplied == null) supplied = exchange.getRequestHeaders().getFirst("X-LPC-Token");
        if (supplied == null) {
            String header = exchange.getRequestHeaders().getFirst("Authorization");
            if (header != null && header.startsWith("Bearer ")) supplied = header.substring(7);
        }
        return supplied != null && java.security.MessageDigest.isEqual(
                token.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }

    private String statusJsonOnMainThread() throws IOException {
        try { return Bukkit.getScheduler().callSyncMethod(plugin, this::statusJson).get(8, TimeUnit.SECONDS); }
        catch (Exception ex) { throw new IOException("Impossible de lire l'état du serveur", ex); }
    }

    private String statusJson() {
        StringBuilder out = new StringBuilder("{\"online\":[");
        boolean first = true;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!first) out.append(',');
            first = false;
            out.append("{\"name\":\"").append(json(p.getName())).append("\",\"uuid\":\"")
                    .append(p.getUniqueId()).append("\",\"ping\":").append(p.getPing()).append('}');
        }
        out.append("],\"bots\":[");
        boolean firstBot=true;
        for(String row:core.dashboardBots()){
            if(!firstBot)out.append(',');
            firstBot=false;out.append('"').append(json(row)).append('"');
        }
        Runtime runtime = Runtime.getRuntime();
        long ramUsed = runtime.totalMemory() - runtime.freeMemory();
        long ramAllocated = runtime.totalMemory();
        long ramMax = runtime.maxMemory();
        out.append("],\"onlineCount\":").append(Bukkit.getOnlinePlayers().size())
                .append(",\"ramUsed\":").append(ramUsed)
                .append(",\"ramAllocated\":").append(ramAllocated)
                .append(",\"ramMax\":").append(ramMax)
                .append(",\"alerts\":[");
        List<String> alerts = core.getAntiCheat() == null ? List.of() : core.getAntiCheat().dashboardEvidence();
        first = true;
        for (String alert : alerts) {
            if (!first) out.append(',');
            first = false;
            out.append("\"").append(json(alert)).append("\"");
        }
        out.append("],\"violations\":[");
        Map<UUID,Integer> counts = core.getAntiCheat() == null ? Map.of() : core.getAntiCheat().dashboardViolations();
        first = true;
        for (var entry : counts.entrySet()) {
            if (!first) out.append(',');
            first = false;
            String name = Bukkit.getOfflinePlayer(entry.getKey()).getName();
            out.append("{\"name\":\"").append(json(name == null ? entry.getKey().toString() : name))
                    .append("\",\"count\":").append(entry.getValue()).append('}');
        }
        out.append("],\"grimAlerts\":[");
        first = true;
        for (var entry : new java.util.TreeMap<>(grimAlerts).entrySet()) {
            if (!first) out.append(',');
            first = false;
            out.append(entry.getValue().toJson(entry.getKey(), this));
        }
        out.append("],\"console\":[");
        first = true;
        for (String line : new ArrayList<>(consoleLines)) {
            if (!first) out.append(',');
            first = false;
            out.append("\"").append(json(line)).append("\"");
        }
        YamlConfiguration market=YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(),"features.yml"));
        out.append("],\"market\":{\"catalogueSize\":").append(market.getConfigurationSection("shop.sell-prices")==null?0:market.getConfigurationSection("shop.sell-prices").getKeys(false).size())
                .append(",\"salesTotal\":").append(market.getLong("market.sales-total",0))
                .append(",\"purchaseTotal\":").append(market.getLong("market.purchase-total",0))
                .append(",\"salesCount\":").append(market.getLong("market.sales-count",0))
                .append(",\"lastRefresh\":").append(market.getLong("market.last-refresh",0))
                .append(",\"nextRefresh\":").append(market.getLong("market.next-refresh",0))
                .append(",\"history\":[");
        boolean firstSale=true;
        for(Map<?,?> sale:market.getMapList("market.history")){
            if(!firstSale)out.append(',');firstSale=false;
            out.append("{\"type\":\"").append(json(String.valueOf(sale.get("type")==null?"VENTE":sale.get("type"))))
                    .append("\",\"item\":\"").append(json(String.valueOf(sale.get("item"))))
                    .append("\",\"player\":\"").append(json(String.valueOf(sale.get("player"))))
                    .append("\",\"amount\":").append(sale.get("amount") instanceof Number n?n.longValue():0)
                    .append(",\"total\":").append(sale.get("total") instanceof Number n?n.doubleValue():0)
                    .append(",\"time\":").append(sale.get("time") instanceof Number n?n.longValue():0).append('}');
        }
        out.append("],\"priceHistory\":[");
        var priceSection=market.getConfigurationSection("market.price-history");
        List<String> tracked=priceSection==null?List.of():priceSection.getKeys(false).stream()
                .sorted((x,y)->Long.compare(market.getLong("market.total-sold."+y,0),market.getLong("market.total-sold."+x,0)))
                .limit(15).toList();
        boolean firstPrice=true;
        for(String key:tracked){
            if(!firstPrice)out.append(',');firstPrice=false;
            out.append("{\"item\":\"").append(json(key)).append("\",\"values\":[");
            List<Double> values=market.getDoubleList("market.price-history."+key);
            for(int index=0;index<values.size();index++){if(index>0)out.append(',');out.append(values.get(index));}
            out.append("]}");
        }
        out.append("]}}");
        return out.toString();
    }

    private String classifyGrimCheck(String check) {
        String value = check.toLowerCase(java.util.Locale.ROOT).replace("_", "").replace("-", "").replace(" ", "");
        if (value.contains("fly") || value.contains("flight") || value.contains("prediction") || value.contains("elytra")) return "Vol / Fly suspect";
        if (value.contains("speed") || value.contains("timer") || value.contains("velocity") || value.contains("strafe")) return "Speed / Timer suspect";
        if (value.contains("aura") || value.contains("reach") || value.contains("hitbox") || value.contains("aim") || value.contains("rotation") || value.contains("autoclick") || value.contains("attack")) return "Combat suspect";
        if (value.contains("scaffold") || value.contains("tower") || value.contains("jesus") || value.contains("nofall") || value.contains("step") || value.contains("vehicle")) return "Déplacement / Scaffold suspect";
        return "Autre vérification Grim";
    }

    private String itemJson(ItemStack item, int slot) {
        if (item == null || item.getType().isAir()) return "null";
        ItemMeta meta = item.getItemMeta();
        String display = meta != null && meta.hasDisplayName() ? meta.getDisplayName() : item.getType().name();
        return "{\"slot\":" + slot + ",\"type\":\"" + json(item.getType().getKey().toString())
                + "\",\"name\":\"" + json(display) + "\",\"amount\":" + item.getAmount() + "}";
    }

    private String playerJson(Player p) {
        StringBuilder out = new StringBuilder("{\"name\":\"").append(json(p.getName()))
                .append("\",\"uuid\":\"").append(p.getUniqueId())
                .append("\",\"ping\":").append(p.getPing())
                .append(",\"health\":").append(String.format(java.util.Locale.ROOT, "%.1f", p.getHealth()))
                .append(",\"maxHealth\":").append(String.format(java.util.Locale.ROOT, "%.1f", p.getMaxHealth()))
                .append(",\"food\":").append(p.getFoodLevel()).append(",\"level\":").append(p.getLevel())
                .append(",\"xp\":").append(String.format(java.util.Locale.ROOT, "%.1f", p.getExp()))
                .append(",\"world\":\"").append(json(p.getWorld().getName()))
                .append("\",\"x\":").append(p.getLocation().getBlockX())
                .append(",\"y\":").append(p.getLocation().getBlockY())
                .append(",\"z\":").append(p.getLocation().getBlockZ())
                .append(",\"gameMode\":\"").append(p.getGameMode().name())
                .append("\",\"playTicks\":").append(p.getStatistic(Statistic.PLAY_ONE_MINUTE))
                .append(",\"deaths\":").append(p.getStatistic(Statistic.DEATHS))
                .append(",\"playerKills\":").append(p.getStatistic(Statistic.PLAYER_KILLS))
                .append(",\"mobKills\":").append(p.getStatistic(Statistic.MOB_KILLS))
                .append(",\"inventory\":[");
        boolean first = true;
        ItemStack[] contents = p.getInventory().getStorageContents();
        for (int i = 0; i < contents.length; i++) {
            if (contents[i] == null || contents[i].getType().isAir()) continue;
            if (!first) out.append(',');
            first = false;
            out.append(itemJson(contents[i], i));
        }
        out.append("],\"armor\":[");
        first = true;
        ItemStack[] armor = p.getInventory().getArmorContents();
        for (int i = 0; i < armor.length; i++) {
            if (armor[i] == null || armor[i].getType().isAir()) continue;
            if (!first) out.append(',');
            first = false;
            out.append(itemJson(armor[i], i));
        }
        return out.append("],\"offhand\":").append(itemJson(p.getInventory().getItemInOffHand(), -1)).append('}').toString();
    }

    private String json(String value) {
        if(value==null)return "";
        StringBuilder out=new StringBuilder();
        for(char ch:value.toCharArray()){
            switch(ch){
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                default -> {if(ch<32)out.append(String.format("\\u%04x",(int)ch));else out.append(ch);}
            }
        }
        return out.toString();
    }

    private void send(HttpExchange exchange, int code, String type, String body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Content-Security-Policy", "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; object-src 'none'; base-uri 'none'; form-action 'self'");
        exchange.getResponseHeaders().set("X-Frame-Options", "DENY");
        exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static final String PAGE = """
<!doctype html><html lang="fr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Larry SMP — Administration</title><style>
*{box-sizing:border-box}body{margin:0;background:#0b1020;color:#e8edf8;font:15px system-ui}header{padding:24px 5%;background:#111a30;border-bottom:1px solid #263451}h1{margin:0;font-size:24px}main{max-width:1250px;margin:28px auto;padding:0 18px}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(230px,1fr));gap:16px}.card{background:#141e33;border:1px solid #293955;border-radius:14px;padding:18px;margin-bottom:16px}.muted{color:#9eacc5}input,button{font:inherit;border-radius:9px;padding:11px;border:1px solid #394c6c;background:#0d1628;color:#fff}button{background:#7658e8;border:0;cursor:pointer;font-weight:700}button:hover{filter:brightness(1.15)}.row{display:flex;gap:9px;flex-wrap:wrap}ul{padding-left:20px}li{padding:5px 0;border-bottom:1px solid #263451}.value{font-size:30px;font-weight:800}.hidden{display:none}.danger{background:#a83c52}#login{max-width:520px;margin:40px auto}small{color:#aab6ca}#consoleOutput{height:320px;overflow:auto;white-space:pre-wrap;background:#070b14;border:1px solid #293955;border-radius:10px;padding:12px;color:#c8f7d2;font:12px ui-monospace,monospace;margin:12px 0}#consoleCommand{flex:1;min-width:220px;font-family:ui-monospace,monospace}#suggestions{display:flex;gap:7px;flex-wrap:wrap;margin-top:9px}#suggestions button{font-size:12px;padding:7px 10px;background:#263858}.statgrid{display:grid;grid-template-columns:repeat(auto-fit,minmax(130px,1fr));gap:8px}.stat{background:#0d1628;border-radius:8px;padding:10px}.stat strong{display:block;font-size:20px}#inventoryGrid{display:grid;grid-template-columns:repeat(auto-fill,minmax(145px,1fr));gap:8px}.slot{background:#0d1628;border:1px solid #293955;border-radius:8px;padding:9px;font-size:13px}.slot b{display:block;color:#d8c9ff}:root{color-scheme:dark;--bg:#090e18;--panel:#111b2b;--line:#25344a;--accent:#62d7b1;--purple:#9a86ff}body{background:var(--bg);font-size:14px}header{position:sticky;top:0;z-index:5;padding:15px 4%;background:#101827;border-color:var(--line);display:flex;justify-content:space-between;align-items:center}h1{font-size:21px;letter-spacing:-.5px}h2{font-size:17px;margin:0 0 12px}h3{font-size:14px;color:#b8c7db}main{max-width:1450px;margin:20px auto}.card{background:var(--panel);border-color:var(--line);border-radius:12px;box-shadow:0 6px 25px #0002}.grid{grid-template-columns:repeat(3,minmax(0,1fr))}.grid .card{margin-bottom:0;border-top:3px solid var(--accent)}.grid .card:nth-child(2){border-top-color:var(--purple)}.grid .card:nth-child(3){border-top-color:#ff9d79}.value{font-size:34px;font-variant-numeric:tabular-nums}button{background:#6656ce}button.secondary,.nav button,.chip{background:#1c2a40;color:#c4d2e7;border:1px solid #35445e}button:disabled{opacity:.45;cursor:not-allowed}select{font:inherit;color:#e8edf8;background:#0d1628;border:1px solid #394c6c;border-radius:9px;padding:10px;min-width:0}input:focus,select:focus,button:focus-visible{outline:2px solid var(--accent);outline-offset:2px}.nav{display:flex;gap:8px;flex-wrap:wrap;margin:20px 0}.nav button[aria-selected=true]{background:#243f43;border-color:var(--accent);color:var(--accent)}.section-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:16px}.section-grid .card{margin:0;min-width:0}.span-two{grid-column:1/-1}.healthline{display:flex;align-items:center;gap:8px;color:var(--accent);font-size:12px}.healthline:before{content:"";width:8px;height:8px;border-radius:50%;background:currentColor}.builder{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px;margin:14px 0}.builder label{display:flex;flex-direction:column;gap:6px;color:#aab8cc;font-size:12px}.builder input,.builder select{width:100%}.preview{font:13px ui-monospace,monospace;background:#090e18;border:1px solid var(--line);border-radius:8px;padding:12px;overflow-wrap:anywhere;color:var(--accent);min-height:43px}.metric-chart{height:76px;width:100%;margin-top:8px}.chart-key{font-size:11px;color:#91a4be}.playerPick{background:#21334d;padding:7px 11px}#players{list-style:none;padding:0}#players li{display:flex;align-items:center;justify-content:space-between}#consoleOutput{height:350px}.console-actions{display:flex;gap:8px;flex-wrap:wrap;margin-top:10px}.inventoryGrid{display:grid;grid-template-columns:repeat(auto-fill,minmax(120px,1fr));gap:8px}.cmd-result{min-height:20px;overflow-wrap:anywhere}.status-error{color:#ff9d9d}.status-ok{color:var(--accent)}.hidden{display:none!important}@media(max-width:700px){header{position:static;align-items:flex-start;gap:10px}main{padding:0 12px}.grid,.section-grid,.builder{grid-template-columns:1fr}.span-two{grid-column:auto}.value{font-size:28px}.nav button{flex:1}.card{padding:14px}}</style></head>
<body><header><h1>◈ Larry SMP — Dashboard</h1><div class="row"><span id="connectionState" class="healthline">Hors connexion</span><button id="logout" class="secondary hidden">Déconnexion</button></div></header>
<main><section id="login" class="card"><h2>Connexion administrateur</h2><p class="muted">Colle le jeton contenu dans plugins/LarpersCoin/web-admin.yml.</p><div class="row"><input id="token" type="password" placeholder="Jeton administrateur" style="flex:1;min-width:220px"><button onclick="connect()">Connexion</button></div><p id="loginError"></p></section>
<section id="app" class="hidden"><div class="grid"><div class="card"><div class="muted">Joueurs connectés</div><div class="value" id="count">0</div><canvas id="playerChart" class="metric-chart" aria-label="Historique des joueurs connectés"></canvas><span class="chart-key">Dernières 2 minutes</span></div><div class="card"><div class="muted">RAM utilisée par le serveur Java</div><div class="value" id="ramUsed">—</div><div class="muted" id="ramDetails">Chargement…</div><div style="height:9px;background:#263451;border-radius:8px;overflow:hidden;margin-top:10px"><div id="ramBar" style="height:100%;width:0%;background:#8b75ed;border-radius:8px"></div></div><canvas id="ramChart" class="metric-chart" aria-label="Historique RAM"></canvas><span class="chart-key">Dernières 2 minutes</span></div><div class="card"><div class="muted">Alertes anti-triche en mémoire</div><div class="value" id="alertsCount">0</div><canvas id="alertChart" class="metric-chart" aria-label="Historique des alertes"></canvas><span class="chart-key">Dernières 2 minutes</span></div></div><nav class="nav" aria-label="Sections"><button data-tab="commands" aria-selected="true">Console & commandes</button><button data-tab="players" aria-selected="false">Joueurs</button><button data-tab="market" aria-selected="false">Économie</button><button data-tab="security" aria-selected="false">Anti-triche</button></nav><div class="section-grid">
<div class="card market span-two" data-panel="market"><h2>Marché Larry — statistiques</h2><p class="muted">Prix recalculés toutes les 6 heures; les ventes sont enregistrées immédiatement.</p><div class="statgrid" id="marketStats"></div><h3>Historique récent des ventes</h3><ul id="marketHistory"></ul><h3>Évolution des prix (objets les plus vendus)</h3><ul id="marketPrices"></ul></div><div class="card players" data-panel="players"><h2>Joueurs en ligne</h2><p class="muted">Clique sur un joueur pour afficher ses statistiques et son inventaire.</p><ul id="players"></ul></div><div class="card players" data-panel="players"><h2>Fiche joueur</h2><div class="row"><input id="inspectName" placeholder="Pseudo exact"><button id="inspectButton">Afficher</button></div><p id="playerError" class="muted"></p><div id="playerDetails"></div></div>
<div class="card players span-two" data-panel="players"><h2>Bots et inventaires</h2><div id="botRoster" style="overflow-wrap:anywhere"></div><h2>Réinitialiser un mot de passe</h2><p class="muted">Le compte est révoqué, le joueur est expulsé s'il est connecté et devra créer un nouveau mot de passe avec /register.</p><div class="row"><input id="playerName" placeholder="Pseudo exact"><button class="danger" onclick="resetPass()">Réinitialiser</button></div><p id="resetResult"></p></div>
<div class="card commands span-two" data-panel="commands"><h2>Construire une commande</h2><p class="muted">Choisis une action et complète les champs. La commande est préparée avant exécution.</p><div class="builder"><label>Action<select id="cmdAction"><optgroup label="Joueurs"><option value="give">Donner un objet</option><option value="gamemode">Changer le mode de jeu</option><option value="tp">Téléporter vers un joueur</option><option value="kick">Expulser</option><option value="ban">Bannir</option><option value="mute">Couper le chat</option><option value="unmute">Réactiver le chat</option></optgroup><optgroup label="Économie"><option value="eco">Modifier les Larry</option></optgroup><optgroup label="Serveur"><option value="say">Annonce générale</option><option value="time">Changer l'heure</option><option value="weather">Changer la météo</option><option value="whitelist">Liste blanche</option><option value="save-all">Sauvegarder les mondes</option><option value="list">Liste des joueurs</option><option value="tps">TPS</option></optgroup></select></label><label id="targetField">Joueur<input id="cmdTarget" list="onlineNames" placeholder="Choisir ou saisir un pseudo" maxlength="17"><datalist id="onlineNames"></datalist></label><label id="argField"><span id="argLabel">Objet</span><input id="cmdArg" maxlength="160" placeholder="minecraft:diamond"><select id="cmdOption" class="hidden"></select></label><label id="extraField"><span id="extraLabel">Quantité</span><input id="cmdExtra" maxlength="120" value="1"></label></div><div id="cmdPreview" class="preview">Choisis un joueur</div><div class="console-actions"><button id="prepareCommand">Mettre dans la console</button><button id="runBuilt" class="secondary">Exécuter maintenant</button></div><p id="builderResult" class="muted cmd-result"></p></div><div class="card commands span-two" data-panel="commands"><h2>Console du serveur — temps réel</h2><p class="muted">Les dernières lignes du journal. Les commandes sont exécutées comme console serveur.</p><pre id="consoleOutput">Connexion à la console…</pre><div class="row"><input id="consoleCommand" autocomplete="off" placeholder="Commande Minecraft (ex. list, say Bonjour, lp...)"><button onclick="sendCommand()">Exécuter</button></div><div id="suggestions"></div><div class="row" id="quickCommands"><button data-cmd="list">Joueurs</button><button data-cmd="tps">TPS</button><button data-cmd="plugins">Plugins</button><button data-cmd="version">Version</button><button data-cmd="whitelist list">Whitelist</button><button data-cmd="save-all">Sauvegarder</button></div><div class="console-actions"><button id="previousCommand" class="secondary">Commande précédente</button><button id="nextCommand" class="secondary">Commande suivante</button><button id="clearConsoleView" class="secondary">Vider la vue locale</button><label><input id="autoScroll" type="checkbox" checked> Défilement automatique</label></div><p id="commandResult" class="cmd-result" role="status"></p></div>
<div class="card security span-two" data-panel="security"><div class="row" style="justify-content:space-between;align-items:center"><h2>Alertes GrimAC — regroupées par joueur</h2><button id="clearReports" class="secondary">Effacer les signalements</button></div><small>Chaque joueur apparaît une seule fois. Les catégories indiquent le type de contrôle déclenché; une alerte est un indice à vérifier, pas une preuve certaine.</small><ul id="grimAlerts"></ul></div>
<div class="card security" data-panel="security"><h2>Alertes anti-triche Larry</h2><small>Les alertes ne déclenchent jamais de kick ni de ban automatique. Vérifie les preuves avant toute sanction manuelle.</small><ul id="alerts"></ul></div>
<div class="card security" data-panel="security"><h2>Joueurs signalés</h2><ul id="violations"></ul></div></div></section></main>
<script>
localStorage.removeItem('larry-admin-token');localStorage.removeItem('lpc-admin-token');let key='';
const $=id=>document.getElementById(id);

let activeTab='commands', onlinePlayers=[], refreshBusy=false, commandBusy=false, commandHistory=[], historyIndex=0, localConsoleCut=null;
const chartSeries={playerChart:[],ramChart:[],alertChart:[]};
function switchTab(tab){activeTab=tab;document.querySelectorAll('[data-panel]').forEach(el=>el.classList.toggle('hidden',el.dataset.panel!==tab));document.querySelectorAll('[data-tab]').forEach(el=>el.setAttribute('aria-selected',String(el.dataset.tab===tab)))}
document.querySelectorAll('[data-tab]').forEach(el=>el.addEventListener('click',()=>switchTab(el.dataset.tab)));switchTab('commands');
function drawChart(id,value,color,maxValue){const c=$(id);if(!c)return;const series=chartSeries[id];series.push(Number(value)||0);if(series.length>60)series.shift();const w=Math.max(1,c.clientWidth),h=76,scale=window.devicePixelRatio||1;c.width=w*scale;c.height=h*scale;const ctx=c.getContext('2d');ctx.scale(scale,scale);const ceiling=Math.max(1,maxValue||0,...series);ctx.strokeStyle='#25344a';ctx.lineWidth=1;for(let y of [12,38,64]){ctx.beginPath();ctx.moveTo(0,y);ctx.lineTo(w,y);ctx.stroke()}const points=series.map((v,i)=>[series.length===1?w:(i/(series.length-1))*w,64-(Math.max(0,v)/ceiling)*52]);ctx.beginPath();ctx.moveTo(points[0][0],64);points.forEach(p=>ctx.lineTo(p[0],p[1]));ctx.lineTo(points[points.length-1][0],64);ctx.closePath();ctx.fillStyle=color+'25';ctx.fill();ctx.beginPath();points.forEach((p,i)=>i?ctx.lineTo(p[0],p[1]):ctx.moveTo(p[0],p[1]));ctx.strokeStyle=color;ctx.lineWidth=2;ctx.stroke();const last=points[points.length-1];ctx.beginPath();ctx.arc(last[0],last[1],3,0,Math.PI*2);ctx.fillStyle=color;ctx.fill()}
function updateOverview(d,pct){onlinePlayers=(d.online||[]).map(p=>p.name);const list=$('onlineNames');if(list){list.replaceChildren(...onlinePlayers.map(name=>{const opt=document.createElement('option');opt.value=name;return opt}))}drawChart('playerChart',d.onlineCount,'#62d7b1',0);drawChart('ramChart',pct,'#9a86ff',100);drawChart('alertChart',(d.alerts||[]).length+(d.grimAlerts||[]).reduce((n,a)=>n+a.count,0),'#ff9d79',0);$('connectionState').textContent='Connecté · '+new Date().toLocaleTimeString('fr-CA');$('connectionState').classList.remove('status-error')}
function logout(){key='';$('app').classList.add('hidden');$('login').classList.remove('hidden');$('logout').classList.add('hidden');$('connectionState').textContent='Hors connexion';$('token').value='';$('consoleCommand').value='';$('consoleOutput').textContent='';$('playerDetails').replaceChildren();$('cmdTarget').value='';$('cmdArg').value='';$('cmdExtra').value='';$('onlineNames').replaceChildren();onlinePlayers=[];commandHistory=[];historyIndex=0;localConsoleCut=null;Object.values(chartSeries).forEach(a=>a.length=0)}
$('logout').addEventListener('click',logout);
const specs={
 give:{target:true,arg:'Objet Minecraft',hint:'minecraft:diamond',extra:'Quantité',extraDefault:'1'},
 gamemode:{target:true,arg:'Mode',options:['survival','creative','adventure','spectator']},
 tp:{target:true,arg:'Joueur de destination',hint:'Pseudo exact'},
 kick:{target:true,arg:'Raison facultative',hint:'Raison'},
 ban:{target:true,arg:'Raison facultative',hint:'Raison'},
 mute:{target:true,arg:'Durée',hint:'10m ou 1h',extra:'Raison facultative'},
 unmute:{target:true},
 eco:{target:true,arg:'Opération',options:['give','take','set'],extra:'Montant Larry',extraDefault:'100'},
 say:{arg:'Message',hint:'Bienvenue sur Larry SMP !'},
 time:{arg:'Heure',options:['day','night','noon','midnight']},
 weather:{arg:'Météo',options:['clear','rain','thunder']},
 whitelist:{arg:'Action',options:['list','on','off','add','remove']},
 'save-all':{},list:{},tps:{}
};
const validPlayer=v=>/^[+._]?[A-Za-z0-9_]{3,16}$/.test(v);
function configureBuilder(){const spec=specs[$('cmdAction').value];$('targetField').classList.toggle('hidden',!spec.target&&$('cmdAction').value!=='whitelist');$('argField').classList.toggle('hidden',!spec.arg);$('extraField').classList.toggle('hidden',!spec.extra);$('argLabel').textContent=spec.arg||'';$('extraLabel').textContent=spec.extra||'';$('cmdArg').value='';$('cmdArg').placeholder=spec.hint||'';$('cmdArg').classList.toggle('hidden',!!spec.options);$('cmdOption').classList.toggle('hidden',!spec.options);$('cmdOption').replaceChildren(...(spec.options||[]).map(v=>{const o=document.createElement('option');o.value=v;o.textContent=v;return o}));$('cmdExtra').value=spec.extraDefault||'';updateBuilder()}
function builtCommand(){const action=$('cmdAction').value,spec=specs[action],target=$('cmdTarget').value.trim(),arg=(spec.options?$('cmdOption').value:$('cmdArg').value).trim(),extra=$('cmdExtra').value.trim();if(spec.target&&!validPlayer(target))return '';switch(action){case 'give':return /^(?:[a-z0-9_]+:)?[a-z0-9_]+$/.test(arg)&&/^[0-9]{1,4}$/.test(extra)&&Number(extra)>=1&&Number(extra)<=2304?'give '+target+' '+arg+' '+extra:'';case 'gamemode':return 'gamemode '+arg+' '+target;case 'tp':return validPlayer(arg)?'tp '+target+' '+arg:'';case 'kick':case 'ban':return action+' '+target+(arg?' '+arg:'');case 'mute':return /^[1-9][0-9]{0,3}[mhd]$/.test(arg)?'mute '+target+' '+arg+(extra?' '+extra:''):'';case 'unmute':return 'unmute '+target;case 'eco':return /^[0-9]{1,10}(?:[.][0-9]{1,4})?$/.test(extra)?'eco '+arg+' '+target+' '+extra:'';case 'say':return arg?'say '+arg:'';case 'time':return 'time set '+arg;case 'weather':return 'weather '+arg;case 'whitelist':return ['add','remove'].includes(arg)?(validPlayer(target)?'whitelist '+arg+' '+target:''):'whitelist '+arg;default:return action}}
function updateBuilder(){const command=builtCommand();$('cmdPreview').textContent=command?'/'+command:'Complète les champs requis';$('prepareCommand').disabled=!command;$('runBuilt').disabled=!command||commandBusy;if($('cmdAction').value==='whitelist')$('targetField').classList.toggle('hidden',!['add','remove'].includes($('cmdOption').value))}
$('cmdAction').addEventListener('change',configureBuilder);for(const id of ['cmdTarget','cmdArg','cmdOption','cmdExtra'])$(id).addEventListener('input',updateBuilder);configureBuilder();
$('prepareCommand').addEventListener('click',()=>{const command=builtCommand();if(!command)return;$('consoleCommand').value=command;$('consoleCommand').focus();getSuggestions()});
$('runBuilt').addEventListener('click',async()=>{const command=builtCommand();if(command)await executeCommand(command,'builderResult')});
$('previousCommand').addEventListener('click',()=>{if(historyIndex>0)$('consoleCommand').value=commandHistory[--historyIndex]});
$('nextCommand').addEventListener('click',()=>{if(historyIndex<commandHistory.length)historyIndex++;$('consoleCommand').value=commandHistory[historyIndex]||''});
$('clearConsoleView').addEventListener('click',()=>{localConsoleCut=$('consoleOutput').textContent;$('consoleOutput').textContent=''});
async function executeCommand(command,resultId){if(commandBusy||!key)return false;command=command.trim();if(!command)return false;const root=command.replace(/^[/]/,'').split(' ')[0].split(':').pop().toLowerCase();if(['ban','kick','stop','eco','rank','clear','whitelist','lp','banip','mute','gamemode','tp','teleport','give'].includes(root)&&!confirm('Confirmer : /'+command))return false;commandBusy=true;updateBuilder();const session=key;const result=$(resultId);result.textContent='Envoi en cours…';result.classList.remove('status-error','status-ok');try{const r=await api('/api/command',{method:'POST',body:JSON.stringify({command})});const d=await r.json();if(key!==session)return false;result.textContent=d.message||d.error||('HTTP '+r.status);result.classList.add(r.ok?'status-ok':'status-error');if(r.ok){commandHistory.push(command);if(commandHistory.length>50)commandHistory.shift();historyIndex=commandHistory.length;refresh();return true}return false}catch(e){result.textContent='Erreur réseau : commande non confirmée.';result.classList.add('status-error');return false}finally{commandBusy=false;updateBuilder()}}

async function api(path,opts={}){return fetch(path,{...opts,headers:{'X-Larry-Token':key,'Content-Type':'application/json',...(opts.headers||{})}})}
async function connect(){key=$('token').value.trim();try{let r=await api('/api/status');if(!r.ok)throw Error('Jeton invalide ou accès refusé');$('token').value='';$('login').classList.add('hidden');$('app').classList.remove('hidden');$('logout').classList.remove('hidden');refresh()}catch(e){$('loginError').textContent=e.message}}
async function refresh(){if(refreshBusy||!key)return;refreshBusy=true;const session=key;try{let r=await api('/api/status');if(key!==session)return;if(r.status===401||r.status===403){logout();$('loginError').textContent='Session refusée. Reconnecte-toi.';return}if(!r.ok)throw Error();let d=await r.json();if(key!==session)return;$('count').textContent=d.onlineCount;$('botRoster').replaceChildren(...(d.bots?.length?d.bots:['Aucun bot']).map(row=>{let el=document.createElement('p');el.textContent=row;return el}));const mb=n=>(n/1024/1024).toFixed(0)+' Mo';const ramPct=d.ramMax>0?Math.min(100,Math.round(d.ramUsed/d.ramMax*100)):0;$('ramUsed').textContent=mb(d.ramUsed);$('ramDetails').textContent='Allouée : '+mb(d.ramAllocated)+' · Maximum : '+mb(d.ramMax)+' · '+ramPct+' % du maximum';$('ramBar').style.width=ramPct+'%';updateOverview(d,ramPct);const m=d.market||{};$('marketStats').innerHTML=[['Objets au catalogue',m.catalogueSize||0],['Objets vendus',m.salesTotal||0],['Transactions',m.salesCount||0],['Prochaine mise à jour',m.nextRefresh?new Date(m.nextRefresh).toLocaleString('fr-CA'):'Au démarrage']].map(x=>'<div class="stat"><small>'+x[0]+'</small><strong>'+esc(x[1])+'</strong></div>').join('');$('marketHistory').innerHTML=(m.history||[]).slice(0,20).map(x=>'<li><b>'+esc(x.player)+'</b> — '+esc(x.type||'VENTE')+' '+esc(x.amount)+' × '+esc(x.item)+' — '+esc(x.total)+' Larry <small>('+new Date(x.time).toLocaleString('fr-CA')+')</small></li>').join('')||'<li>Aucune transaction enregistrée</li>';$('marketPrices').innerHTML=(m.priceHistory||[]).map(x=>'<li><b>'+esc(x.item)+'</b> : '+x.values.map(v=>esc(v)).join(' → ')+' Larry/u</li>').join('')||'<li>Les premières valeurs apparaîtront après le prochain recalcul de six heures</li>';$('alertsCount').textContent=d.alerts.length+(d.grimAlerts||[]).reduce((n,a)=>n+a.count,0);
$('grimAlerts').innerHTML=(d.grimAlerts||[]).sort((a,b)=>b.count-a.count).map(a=>'<li><b>'+esc(a.player)+'</b> — <b>x'+a.count+'</b><br><small>Dernière alerte : '+esc(a.latest)+'</small><details><summary>Voir les 5 dernières</summary>'+a.details.map(x=>'<div>'+esc(x)+'</div>').join('')+'</details></li>').join('')||'<li>Aucune alerte Grim reçue dans le journal pour le moment</li>';$('players').innerHTML=d.online.map(p=>'<li><button data-player=\"'+esc(p.name)+'\" class=\"playerPick\">'+esc(p.name)+'</button> — ping '+p.ping+' ms</li>').join('')||'<li>Aucun joueur connecté</li>';$('alerts').innerHTML=d.alerts.map(x=>'<li>'+esc(x)+'</li>').join('')||'<li>Aucune alerte récente</li>';$('violations').innerHTML=d.violations.sort((a,b)=>b.count-a.count).map(x=>'<li>'+esc(x.name)+' — '+x.count+' signalement(s)</li>').join('')||'<li>Aucun joueur signalé</li>';let logs=(d.console||[]).join('\\n');if(localConsoleCut!==null){if(logs.startsWith(localConsoleCut))logs=logs.slice(localConsoleCut.length);else localConsoleCut=null}$('consoleOutput').textContent=logs||'Aucune ligne reçue';if($('autoScroll').checked)$('consoleOutput').scrollTop=$('consoleOutput').scrollHeight}catch(e){$('connectionState').textContent='Connexion interrompue · nouvelle tentative';$('connectionState').classList.add('status-error')}finally{refreshBusy=false}}
function applyConsoleSuggestion(suggestion){
 const input=$('consoleCommand'), value=input.value, split=value.lastIndexOf(' ');
 const prefix=split>=0?value.slice(0,split+1):'';
 input.value=prefix+suggestion;
 input.focus();
 input.setSelectionRange(input.value.length,input.value.length);
 getSuggestions();
}
async function getSuggestions(){let q=$('consoleCommand').value;if(!q.trim()){$('suggestions').innerHTML='';return}try{let r=await api('/api/suggest?q='+encodeURIComponent(q));let d=await r.json();$('suggestions').innerHTML=(d.suggestions||[]).slice(0,15).map(x=>'<button type="button" data-suggestion="'+esc(x)+'">'+esc(x)+'</button>').join('')}catch(e){$('suggestions').innerHTML=''}}
$('consoleCommand').addEventListener('input',getSuggestions);
$('suggestions').addEventListener('click',e=>{let b=e.target.closest('button[data-suggestion]');if(b)applyConsoleSuggestion(b.dataset.suggestion)});
// Tab insère la suggestion à la fin de la commande sans effacer les arguments déjà saisis.
$('consoleCommand').addEventListener('keydown',async e=>{
 if(e.key==='Tab'){
  e.preventDefault();
  let buttons=$('suggestions').querySelectorAll('button[data-suggestion]');
  if(buttons.length){applyConsoleSuggestion(buttons[0].dataset.suggestion);return}
  await getSuggestions();
  buttons=$('suggestions').querySelectorAll('button[data-suggestion]');
  if(buttons.length)applyConsoleSuggestion(buttons[0].dataset.suggestion);
 }
});
$('players').addEventListener('click',e=>{let b=e.target.closest('button[data-player]');if(b){$('cmdTarget').value=b.dataset.player;$('playerName').value=b.dataset.player;updateBuilder();viewPlayer(b.dataset.player)}});
$('inspectButton').addEventListener('click',()=>viewPlayer($('inspectName').value));
async function viewPlayer(name){name=String(name||'').trim();if(!name)return;$('inspectName').value=name;$('playerError').textContent='Chargement…';$('playerDetails').innerHTML='';try{let r=await api('/api/player?name='+encodeURIComponent(name).replace(/[+]/g,'%2B'));let d=await r.json();if(!r.ok)throw Error(d.error||'Impossible de charger le joueur');$('playerError').textContent='';let minutes=Math.floor(d.playTicks/20/60),hours=Math.floor(minutes/60);let stats=[['Vie',d.health+'/'+d.maxHealth],['Nourriture',d.food+'/20'],['Niveau',d.level],['XP',d.xp],['Ping',d.ping+' ms'],['Temps joué',hours+' h '+(minutes%60)+' min'],['Morts',d.deaths],['Kills joueurs',d.playerKills],['Kills mobs',d.mobKills],['Mode',d.gameMode],['Monde',d.world],['Position',d.x+', '+d.y+', '+d.z]];let item=x=>'<div class="slot"><b>'+esc(x.name)+'</b>'+esc(x.type)+' × '+x.amount+'</div>';$('playerDetails').innerHTML='<h3>'+esc(d.name)+'</h3><div class="statgrid">'+stats.map(x=>'<div class="stat"><small>'+x[0]+'</small><strong>'+esc(x[1])+'</strong></div>').join('')+'</div><h3>Inventaire</h3><div class="inventoryGrid">'+(d.inventory.map(item).join('')||'<p>Inventaire vide</p>')+'</div><h3>Armure</h3><div class="inventoryGrid">'+(d.armor.map(item).join('')||'<p>Aucune armure</p>')+'</div><h3>Main secondaire</h3>'+(d.offhand?item(d.offhand):'<p>Vide</p>');}catch(e){$('playerError').textContent=e.message}}

function esc(s){return String(s).replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]))}
$('quickCommands').addEventListener('click',e=>{let b=e.target.closest('button[data-cmd]');if(b){$('consoleCommand').value=b.dataset.cmd;sendCommand()}});
async function sendCommand(){let command=$('consoleCommand').value.trim();if(await executeCommand(command,'commandResult')){$('consoleCommand').value='';$('suggestions').replaceChildren()}}
async function clearReports(){if(!confirm('Effacer les signalements et remettre à zéro les compteurs anti-triche Larry ?'))return;let r=await api('/api/alerts/clear',{method:'POST'});let d=await r.json();$('commandResult').textContent=d.message||d.error||'Opération terminée';refresh()}
$('clearReports')?.addEventListener('click',clearReports);
$('consoleCommand')?.addEventListener('keydown',e=>{if(e.key==='Enter'){e.preventDefault();sendCommand()}});
async function resetPass(){let name=$('playerName').value.trim();if(!/^[A-Za-z0-9_]{3,16}$/.test(name)){$('resetResult').textContent='Pseudo invalide.';return}if(!confirm('Réinitialiser le compte de '+name+' ?'))return;let r=await api('/api/reset-password',{method:'POST',body:JSON.stringify({player:name})});let d=await r.json();$('resetResult').textContent=d.message||d.error;refresh()}
if(key){$('token').value=key;connect()}setInterval(()=>{if(!$('app').classList.contains('hidden'))refresh()},2000);
</script></body></html>
""";
}
