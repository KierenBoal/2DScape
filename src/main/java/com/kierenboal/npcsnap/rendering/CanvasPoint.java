package com.kierenboal.npcsnap.rendering;

@lombok.RequiredArgsConstructor
public final class CanvasPoint {
    public final double x, y, depth;
    // Screen-space world-up derivative, divided by scale / depth.
    public final double verticalRight, verticalUp;
}
