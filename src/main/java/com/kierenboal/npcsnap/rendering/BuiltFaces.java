package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;
import java.util.List;

@lombok.RequiredArgsConstructor
public final class BuiltFaces {
    public final List<FaceDraw> faces;
    public final Rectangle bounds;
    public final int textureStateHash;
}

