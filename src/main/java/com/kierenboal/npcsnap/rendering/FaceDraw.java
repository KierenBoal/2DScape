package com.kierenboal.npcsnap.rendering;

import lombok.*;

@RequiredArgsConstructor
public final class FaceDraw {
    public final int x0, y0, x1, y1, x2, y2;
    @Getter private final int argb;
    @Getter private final double depth;
    @Getter private final TextureSample textureSample;
    @Getter private final TextureUvs textureUvs;

    public boolean isTextured(){ return textureSample != null && textureUvs != null; }
}
