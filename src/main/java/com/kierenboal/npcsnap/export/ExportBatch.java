package com.kierenboal.npcsnap.export;

import com.kierenboal.npcsnap.RenderUpscale;

import java.awt.image.BufferedImage;
import java.util.List;

@lombok.AllArgsConstructor(access = lombok.AccessLevel.PRIVATE)
public final class ExportBatch {
    public final String name;
    public final List<ExportFrame> frames;
    public final RenderUpscale filter;
    public final ExportUpscale upscale;
    public final boolean icon;

    public ExportBatch(String name, BufferedImage icon, RenderUpscale filter, ExportUpscale upscale){
        this(name, List.of(new ExportFrame(0, 0, 0, icon)), filter, upscale, true);
    }

    public ExportBatch(String name, List<ExportFrame> frames, RenderUpscale filter, ExportUpscale upscale){
        this(name, frames, filter, upscale, false);
    }
}
