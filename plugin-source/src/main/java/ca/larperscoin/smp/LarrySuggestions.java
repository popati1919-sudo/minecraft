package ca.larperscoin.smp;

import java.util.*;

final class LarrySuggestions {
    private LarrySuggestions(){}
    private static final List<String> TARGET=List.of("retirer","menu","suivre","stop","ici","tp",
        "skin","soin","frapper","saluer","solde","donner","reprendre");
    static List<String> options(String cmd,String[] args,boolean admin,List<String> bots,List<String> visible){
        if(!admin||args.length==0)return List.of();
        if(cmd.equals("holo"))return args.length==1?List.of("help","creer","retirer","actualiser"):List.of();
        if(cmd.equals("setspawn"))return args.length==1?List.of("village"):List.of();
        if(!cmd.equals("fakeplayer")&&!cmd.equals("fakeplayers"))return List.of();
        String action=args[0].toLowerCase(Locale.ROOT);
        if(args.length==1){
            var names=new ArrayList<>(TARGET);
            names.addAll(List.of("help","ajouter","liste","vider"));
            return names;
        }
        if(args.length==2){
            if(!action.equals("ajouter"))return TARGET.contains(action)?bots:List.of();
            if(bots.size()>=20)return List.of();
            Set<String> taken=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            taken.addAll(bots);taken.addAll(visible);
            List<String> examples=new ArrayList<>();
            for(int i=1;i<=20;i++)if(!taken.contains("Bot_"+i))examples.add("Bot_"+i);
            return examples;
        }
        if(args.length!=3||bots.stream().noneMatch(b->b.equalsIgnoreCase(args[1])))return List.of();
        if(action.equals("donner")||action.equals("reprendre"))return List.of("1","10","50","100","500","1000","5000","10000");
        if(action.equals("skin")){
            var names=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
            names.addAll(List.of("Alex","Steve"));
            for(String name:visible)if(name.matches("[A-Za-z0-9_]{3,16}"))names.add(name);
            return List.copyOf(names);
        }
        return List.of();
    }
    static List<String> filter(Collection<String> choices,String input){
        String prefix=input.toLowerCase(Locale.ROOT);
        return choices.stream().filter(Objects::nonNull).filter(v->v.toLowerCase(Locale.ROOT).startsWith(prefix))
            .distinct().sorted(String.CASE_INSENSITIVE_ORDER).limit(1000).toList();
    }
}
