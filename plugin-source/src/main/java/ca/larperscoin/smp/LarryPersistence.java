package ca.larperscoin.smp;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.bukkit.plugin.java.JavaPlugin;

/** Local, pre-migration backup; never automatically rolls back transaction data. */
final class LarryPersistence {
    private LarryPersistence(){}
    static void snapshot(JavaPlugin plugin)throws IOException{
        Path root=plugin.getDataFolder().toPath().toAbsolutePath().normalize();
        Path backups=root.resolve("startup-backups");
        List<Path> sources;
        try(var files=Files.list(root)){
            sources=files.filter(p->!p.equals(backups)&&!Set.of("queue","handoff").contains(p.getFileName().toString())).toList();
        }
        if(sources.isEmpty())return;
        Files.createDirectories(backups);
        Path temporary=Files.createTempDirectory(backups,"pending-");
        try{
            for(Path source:sources){
                try(var walk=Files.walk(source)){
                    for(Path path:walk.toList()){
                        if(Files.isSymbolicLink(path))throw new IOException("Lien non sauvegardé : "+path);
                        Path dest=temporary.resolve(root.relativize(path));
                        if(Files.isDirectory(path))Files.createDirectories(dest);
                        else if(Files.isRegularFile(path)){
                            Files.copy(path,dest,StandardCopyOption.COPY_ATTRIBUTES);
                            if(Files.mismatch(path,dest)!=-1)throw new IOException("Copie différente : "+path);
                        }
                    }
                }
            }
            Path finalPath=backups.resolve("backup-"+System.currentTimeMillis()+"-"+UUID.randomUUID());
            Files.move(temporary,finalPath);
            plugin.getLogger().info("Sauvegarde locale des données avant initialisation : "+finalPath.getFileName());
            // Retain five complete snapshots, never touch the active data.
            try(var list=Files.list(backups)){
                var old=list.filter(p->p.getFileName().toString().startsWith("backup-")).sorted(Comparator.reverseOrder()).toList();
                for(int i=5;i<old.size();i++)try{delete(old.get(i));}catch(IOException e){plugin.getLogger().warning("Ancienne sauvegarde conservée : "+e.getMessage());}
            }
        }finally{if(Files.exists(temporary))delete(temporary);}
    }
    private static void delete(Path p)throws IOException{
        try(var walk=Files.walk(p)){for(Path entry:walk.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(entry);}
    }
}
