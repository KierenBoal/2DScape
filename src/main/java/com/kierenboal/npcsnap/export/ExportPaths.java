package com.kierenboal.npcsnap.export;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import net.runelite.client.util.Filepath;

@lombok.experimental.UtilityClass
public class ExportPaths {
    private final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    public String sanitizeName(String name, String fallback){
        String value = stripTags(name);
        value = value.replaceAll("[\\p{Cntrl}\\\\/:*?\"<>|~]", " ").trim().replaceAll("\\s+", "_");
        value = value.replaceAll("[. ]+$", "");
        return value.isEmpty() ? fallback : value;
    }

    public String stripTags(String value){ return value == null ? "" : value.replaceAll("<[^>]*>", ""); }

    public Filepath uniqueExportDirectory(Filepath root, LocalDateTime time, String name){
        var candidate = root.joinSegment(TIMESTAMP.format(time) + "_" + name);
        return unique(candidate);
    }

    public Filepath unique(Filepath candidate){ return unique(candidate, false); }

    public Filepath uniquePng(Filepath candidate){ return unique(candidate, true); }

    private Filepath unique(Filepath candidate, boolean png){
        if(!candidate.exists()) return candidate;
        String base = candidate.getFileName();
        String extension = png ? ".png" : "";
        if(png && base.toLowerCase().endsWith(extension))
            base = base.substring(0, base.length() - extension.length());
        var parent = candidate.getParent();
        for(int suffix=2; ; suffix++){
            var next = parent.joinSegment(base + "_" + suffix + extension);
            if(!next.exists()) return next;
        }
    }
}
