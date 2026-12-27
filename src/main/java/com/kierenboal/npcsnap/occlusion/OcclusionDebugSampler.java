package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.*;

import java.awt.image.DataBufferInt;
import java.util.*;
import java.util.function.Function;
import net.runelite.api.Point;

@lombok.RequiredArgsConstructor
public final class OcclusionDebugSampler {
    private static final int SAMPLE_LIMIT = 24;
    private static final double[] X_FRACTIONS = {0.25,0.5,0.75};
    private static final double[] Y_FRACTIONS = {0.25,0.5,0.75,0.9};

    private final OcclusionMask occlusionMask;
    private final Function<PreparedDraw, DepthSurface> depthSurfaceFactory;
    private final List<String> samples = new ArrayList<>();

    public void clear(){ samples.clear(); }

    public List<String> samples(){ return samples; }

    public void collect(List<PreparedDraw> draws, boolean enabled){
        if(!enabled || draws == null || draws.isEmpty()) return;
        for(var draw : draws){
            if(samples.size() >= SAMPLE_LIMIT) return;
            collect(draw);
        }
    }

    private void collect(PreparedDraw draw){
        if(draw == null || draw.image == null || draw.bounds == null || draw.bounds.isEmpty()
            || !(draw.image.getRaster().getDataBuffer() instanceof DataBufferInt))
            return;

        int width = draw.image.getWidth(), sourceHeight = draw.image.getHeight();
        int[] pixels = SpriteColors.pixels(draw.image);
        var depthSurface = depthSurfaceFactory.apply(draw);
        for(double yFraction : Y_FRACTIONS){
            for(double xFraction : X_FRACTIONS){
                if(samples.size() >= SAMPLE_LIMIT) return;

                int sourceX = clampSample(width, xFraction);
                int sourceY = clampSample(sourceHeight, yFraction);
                Point canvasPoint = draw.geometry != null
                    ? draw.geometry.canvasPoint(xFraction, yFraction)
                    : new Point(
                        draw.bounds.x + clampSample(draw.bounds.width, xFraction),
                        draw.bounds.y + clampSample(draw.bounds.height, yFraction));
                int canvasX = canvasPoint.getX(), canvasY = canvasPoint.getY();
                int sourceAlpha = (pixels[sourceY*width + sourceX] >>> 24) & 0xFF;
                if(sourceAlpha == 0) continue;

                var point = depthSurface.debugPointAt(sourceX, sourceY, width, sourceHeight, canvasY);
                var sample = occlusionMask.debugAt(
                    canvasX, canvasY, draw.occlusionIgnoredTileObject, draw.supportingGround);
                float bias = occlusionMask.occlusionDepthBias();
                boolean enabled = depthSurface.supportsWorldOcclusion();
                int transmittance = enabled
                    ? occlusionMask.transmittanceAt(canvasX, canvasY, point.depth, draw.occlusionIgnoredTileObject, draw.supportingGround) : 255;
                samples.add(format(draw, canvasX, canvasY, sourceX, sourceY, sourceAlpha,
                    point, sample, bias, transmittance, enabled));
            }
        }
    }

    private static int clampSample(int size, double fraction){
        return Math.max(0, Math.min(size-1, (int)Math.round((size-1) * fraction)));
    }

    private static String format(
        PreparedDraw draw, int canvasX, int canvasY, int sourceX,
        int sourceY, int sourceAlpha, DepthSurface.DebugPoint point,
        OcclusionMask.SampleDebug sample, float bias, int transmittance,
        boolean worldOcclusionEnabled){
        var request = draw.request;
        String target = request != null && request.renderable != null ? request.renderable.getClass().getSimpleName() : "-";
        return String.format(
            Locale.ROOT,
            "{target=%s canvas=(%d,%d) src=(%d,%d) alpha=%d draw=%s sourceBounds=%s modelH=%d worldOcclusionEnabled=%s local=(%d,%d) h=%s xOff=%s zOff=%s billboardDepth=%s worldDepth=%s worldSource=%s bias=%s worldDepthMargin=%s transmittance=%d occluded=%s surfaceCutoff=%d surfaceOccluded=%s}",
            target, canvasX, canvasY, sourceX, sourceY, sourceAlpha, draw.bounds, draw.sourceBounds,
            draw.modelHeight, worldOcclusionEnabled,
            point.localX, point.localY, decimal(point.height), decimal(point.horizontalOffset),
            decimal(point.verticalOffset), decimal(point.depth), decimal(sample.depth),
            sample.source == null ? "-" : sample.source, decimal(bias), decimal(point.depth - (sample.depth + bias)), transmittance, transmittance == 0,
            draw.surfaceOcclusionRow, canvasY >= draw.surfaceOcclusionRow) + " " + sample.terrainSummary();
    }

    private static String decimal(double value){
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%.2f", value) : "NaN";
    }
}
