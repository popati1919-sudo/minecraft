package ca.larperscoin.smp;

import java.util.*;
import org.bukkit.inventory.meta.BookMeta;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

final class GuideIndex {
    private GuideIndex(){}
    static void prepend(BookMeta book){
        List<Component> pages=new ArrayList<>(book.pages());
        int count=(pages.size()+8)/9;
        List<Component> output=new ArrayList<>();
        for(int n=0;n<count;n++){
            Component index=Component.text("Sommaire"+(count>1?" "+(n+1)+"/"+count:"")+"\n\n",NamedTextColor.DARK_GREEN);
            for(int i=n*9;i<Math.min(pages.size(),(n+1)*9);i++){
                String label=PlainTextComponentSerializer.plainText().serialize(pages.get(i)).split("\n",2)[0].strip();
                if(label.length()>15)label=label.substring(0,14)+"…";
                int page=count+i+1;
                index=index.append(Component.text(page+" "+label+"\n",NamedTextColor.DARK_BLUE)
                    .clickEvent(ClickEvent.changePage(page)));
            }
            output.add(index);
        }
        output.addAll(pages);
        book.pages(output);
    }
}