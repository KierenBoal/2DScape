package com.kierenboal.npcsnap.export;

import java.awt.image.BufferedImage;

@lombok.RequiredArgsConstructor
public final class ExportFrame {
    public final int animationFrame, pitch, yaw;
    public final BufferedImage image;
}
