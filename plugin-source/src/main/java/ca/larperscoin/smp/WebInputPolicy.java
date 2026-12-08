package ca.larperscoin.smp;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Narrow boundary validation for the privileged web API; not a generic SQL sanitizer. */
final class WebInputPolicy {
    private WebInputPolicy() {}
    private static final Pattern PLAYER = Pattern.compile("[+._]?[A-Za-z0-9_]{3,16}");
    private static final Pattern SQL = Pattern.compile(
        "(?i)(?:\\bunion\\s+(?:all\\s+)?select\\b|\\bselect\\b.{0,160}\\bfrom\\b|\\b(?:drop|alter|truncate|create)\\s+(?:table|database|schema)\\b|\\binsert\\s+into\\b|\\bdelete\\s+from\\b|\\bupdate\\b.{0,160}\\bset\\b|\\b(?:sleep|benchmark|pg_sleep)\\s*\\(|\\binformation_schema\\b|['\"]\\s*(?:or|and)\\s+[^ ]+\\s*=)");
    private static final Pattern ROOT = Pattern.compile("[a-zA-Z0-9_-]+(?::[a-zA-Z0-9_-]+)?");
    private static final Set<String> SAFE = Set.of("list","tps","mspt","plugins","version","whitelist","save-all","say","tell","msg","kick","ban","pardon","banlist","stop","give","clear","gamemode","time","weather","difficulty","tp","teleport","effect","experience","xp","eco","ac","admin","rank","mute","unmute","listban","banip","lp");
    static boolean clean(String input, int max) {
        if (input == null || input.length() > max) return false;
        return input.codePoints().noneMatch(c -> Character.isISOControl(c) || Character.getType(c)==Character.FORMAT || Character.getType(c)==Character.SURROGATE);
    }
    static boolean player(String input) { return clean(input,17) && PLAYER.matcher(input).matches(); }
    static boolean resetPlayer(String input) { return clean(input,16) && input.matches("[A-Za-z0-9_]{3,16}"); }
    static boolean sqlLike(String input) { return input != null && SQL.matcher(input).find(); }
    static boolean command(String input, boolean unrestricted) {
        if (!clean(input,512) || input.isBlank() || sqlLike(input)) return false;
        // Multiple statements and SQL comment syntax are never needed for this console.
        if(input.indexOf(';')>=0 || input.contains("/*") || input.contains("*/") || input.contains("--")) return false;
        String root=input.split(" ",2)[0].toLowerCase(Locale.ROOT);
        if(!ROOT.matcher(root).matches())return false;
        if(unrestricted)return true;
        if(root.contains(":")) {
            if(!root.startsWith("minecraft:") && !root.startsWith("bukkit:"))return false;
            root=root.substring(root.indexOf(':')+1);
        }
        return SAFE.contains(root);
    }
    static String query(String raw,String expected,int max) {
        if(raw==null||raw.length()>max*12+32)return null;
        String[] parts=raw.split("&",-1);
        if(parts.length!=1)return null;
        String[] pair=parts[0].split("=",2);
        if(pair.length!=2||!pair[0].equals(expected))return null;
        try {
            String value=URLDecoder.decode(pair[1],StandardCharsets.UTF_8);
            return clean(value,max)&&!sqlLike(value)?value:null;
        } catch(IllegalArgumentException ex) { return null; }
    }
}
