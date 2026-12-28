package ca.larperscoin.smp;

import java.util.*;

/** Conservative widths for the default Minecraft book font (114 px, 14 lines). */
final class BookPages {
    private BookPages(){}
    static int width(String s){
        int pixels=0;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            pixels+=switch(c){
                case 'i','!','.',',',':',';','|','\'' -> 2;
                case 'l' -> 3;
                case ' ','I','t','[',']','(',')' -> 4;
                case 'f','k','<','>','"' -> 5;
                case '@','~','•','…','œ','→' -> 9;
                default -> 6;
            };
        }
        return pixels;
    }
    static List<String> lines(String text){
        List<String> result=new ArrayList<>();
        for(String raw:text.replaceAll("§[0-9a-fklmnorA-FK-OR]","").split("\n",-1)){
            String rest=raw.strip();
            while(width(rest)>106){
                int cut=1;
                while(cut<rest.length()&&width(rest.substring(0,cut+1))<=106)cut++;
                int space=rest.lastIndexOf(' ',cut);
                if(space>0)cut=space;
                result.add(rest.substring(0,cut));
                rest=rest.substring(cut).stripLeading();
            }
            result.add(rest);
        }
        return result;
    }
    static List<List<String>> split(String text){
        List<String> input=lines(text);
        List<List<String>> pages=new ArrayList<>();
        for(int i=0;i<input.size();){
            if(input.get(i).isBlank()){i++;continue;}
            int end=Math.min(i+11,input.size());
            if(end<input.size()&&input.size()-end<=2)end-=2;
            pages.add(List.copyOf(input.subList(i,end)));
            i=end;
        }
        return pages;
    }
}
