package ca.larperscoin.smp;

import java.util.*;
import org.bukkit.entity.Player;
import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import static net.kyori.adventure.text.format.NamedTextColor.*;

final class LarryBooks {
    private final String title;
    private final List<String> labels=new ArrayList<>();
    private final List<Integer> starts=new ArrayList<>();
    private final List<Component> pages=new ArrayList<>();
    LarryBooks(String title){this.title=title;}

    LarryBooks add(String label,List<String> sections){
        if(sections.isEmpty())return this;
        labels.add(label);
        starts.add(pages.size()+2);
        for(String section:sections){
            boolean first=true;
            for(List<String> lines:BookPages.split(section)){
                Component page=Component.empty();
                for(int i=0;i<lines.size();i++){
                    String line=lines.get(i);
                    var color=first&&i==0?DARK_GREEN:line.startsWith("/")?DARK_BLUE:BLACK;
                    page=page.append(Component.text(line+"\n",color));
                }
                pages.add(page.append(Component.text("\n‹ Sommaire",DARK_RED).clickEvent(ClickEvent.changePage(1))));
                first=false;
            }
        }
        return this;
    }

    void open(Player player){
        Component index=Component.text("Larry SMP\n",DARK_GREEN);
        for(int i=0;i<labels.size();i++){
            int page=starts.get(i);
            index=index.append(Component.text("\n"+page+"  "+labels.get(i),DARK_BLUE).clickEvent(ClickEvent.changePage(page)));
        }
        index=index.append(Component.text("\nChoisis un sujet.",DARK_GRAY));
        List<Component> result=new ArrayList<>();
        result.add(index);result.addAll(pages);
        player.openBook(Book.book(Component.text(title),Component.text("Larry SMP"),result));
    }

    static final List<String> INVENTORY=List.of(
        "Inventaires\n\nHors surveillance, tape /invsee Alex pour voir son sac, son armure et sa main secondaire.\n\nRemplace Alex par le pseudo exact.",
        "Coffre de l’Ender\n\n/endersee Alex\nou /ecsee Alex\n\nLe coffre contient 27 cases. Les modos peuvent consulter les objets.",
        "Joueur hors ligne\n\nLe joueur doit déjà avoir quitté le SMP avec cette version. Tu consultes sa dernière sauvegarde.",
        "Sac des bots\n\n/invsee Bot_1\n\nLe bot doit être actif. Les bots n’ont pas de coffre de l’Ender. Un vrai joueur connecté a priorité sur le pseudo."
    );
    static final List<String> EDIT=List.of(
        "Éditer un sac\n\nAdmin hors /modo.\n/helps inventaire\n\nPrends une pile dans ton sac. Clique à gauche sur la case du joueur pour les échanger. Curseur vide pour retirer.",
        "Équipement\n\nDernière ligne du sac de gauche à droite : bottes, jambières, plastron, casque, main secondaire.",
        "Hors ligne\n\nLes modifications sont vérifiées au retour du joueur. En cas de conflit, consulte la console et conserve les fichiers invsee.",
        "Sac d’un bot\n\nLa première case équipe la main droite. La dernière ligne contient aussi quatre cases de rangement. Ferme pour enregistrer."
    );
    static final List<String> BOTS=List.of(
        "Suggestions TAB\n\n/fakeplayers et /fakeplayer sont équivalents. Ajoute une espace puis TAB après chaque argument pour voir les choix.",
        "Menu des bots\n\n/fakeplayer\nOuvre la gestion.\n/fakeplayer menu Sam\nOuvre la fiche de Sam. Remplace Sam par le nom du bot. /fakeplayer help rouvre ce livre.",
        "Créer un bot\n\n/fakeplayer ajouter Sam\n\n3 à 16 caractères. Lettres anglaises, chiffres et _. Maximum 20 bots. Le TAB indique [Bot].",
        "Gérer les bots\n\n/fakeplayer liste\n/fakeplayer retirer Sam\n/fakeplayer vider\n\nAttention, vider retire tous les bots actifs.",
        "Changer le skin\n\n/fakeplayer skin Sam Alex\n\nSam est le bot. Alex est le profil Java du skin. Le rendu dépend du client.",
        "Déplacements\n\n/fakeplayer suivre Sam\nSam te suit.\n/fakeplayer stop Sam\nInterrompt le suivi.",
        "Téléportation\n\n/fakeplayer ici Sam\nAmène Sam à toi.\n/fakeplayer tp Sam\nTe déplace vers Sam.",
        "Vie et animation\n\n/fakeplayer soin Sam\n/fakeplayer frapper Sam\n/fakeplayer saluer Sam\n\nFrapper demande 4 points de dégâts.",
        "Larry Coins\n\n/fakeplayer solde Sam\n/fakeplayer donner Sam 100\n/fakeplayer reprendre Sam 50\n\nMontants entiers positifs.",
        "Sauvegarde\n\nLes bots actifs sont restaurés au démarrage. Après une mort ou un retrait, recrée le même nom pour retrouver son sac et son solde."
    );
    static final List<String> HOLO=List.of(
        "Hologrammes\n\n/holo creer\nPlace le top 10 des fortunes deux blocs au-dessus de toi. Garde plus de cinq blocs entre deux classements.",
        "Actualisation\n\n/holo actualiser\nForce la mise à jour. Elle se fait aussi toutes les 30 secondes.\n\n/holo retirer\nRetire le plus proche à 5 blocs maximum.\n/holo help pour ce guide."
    );

    static LarryBooks tools(LarryBooks book,boolean admin){
        book.add("Inventaires",INVENTORY);
        if(admin)book.add("Édition",EDIT).add("Bots",BOTS).add("Hologrammes",HOLO);
        return book;
    }
}
