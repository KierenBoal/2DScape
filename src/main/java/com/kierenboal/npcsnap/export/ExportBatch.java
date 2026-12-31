package com.kierenboal.npcsnap.export;

import com.kierenboal.npcsnap.RenderUpscale;

import java.awt.image.BufferedImage;
import java.util.*;
import java.util.function.IntUnaryOperator;

import static com.kierenboal.npcsnap.rendering.SpriteAngles.*;
import static java.lang.Math.*;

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

    private static List<Integer> samples(int count, IntUnaryOperator value){
        List<Integer> result = new ArrayList<>(count);
        for(int i=0; i<count; i++) result.add(value.applyAsInt(i));
        return result;
    }

    public static List<Integer> yaws(int count){
        int n = max(1, count);
        return samples(n, i -> (int)((long)i*BILLBOARD_TURN/n));
    }

    public static List<Integer> pitches(int count, boolean groundItem){
        int minimum = groundItem ? GROUND_ITEM_MIN_PITCH : 0;
        int n = max(1, count), intervals = max(1, n-1);
        return samples(n, i -> -minimum - (int)round(i*(double)(MAX_PITCH - minimum)/intervals));
    }

    public static List<Integer> sampledFrames(int total, int visible){
        int frames = max(1, total), n = max(1, min(frames, visible));
        return samples(n, i -> i*frames/n);
    }
}
