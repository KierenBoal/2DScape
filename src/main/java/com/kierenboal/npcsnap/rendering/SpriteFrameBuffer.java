package com.kierenboal.npcsnap.rendering;

import java.awt.*;
import java.util.List;
import static com.kierenboal.npcsnap.rendering.TriangleRasterizer.blendPixel;

import com.kierenboal.npcsnap.RenderUpscale;

import com.kierenboal.npcsnap.occlusion.OcclusionMask;

import java.awt.image.*;
import java.util.*;

import static java.lang.Math.*;

@lombok.RequiredArgsConstructor
@lombok.experimental.FieldDefaults(level=lombok.AccessLevel.PRIVATE)
public final class SpriteFrameBuffer {
    public interface DepthSurfaceFactory {
        DepthSurface create(PreparedDraw draw);
    }

    private static final int DEBUG_OCCLUDED_PIXEL = new Color(255,32,32,150).getRGB();

    final OcclusionMask mask;
    final DepthSurfaceFactory depthSurfaceFactory;
    // Shared by every body, shadow and highlight in a blit pass.
    final Rectangle view = new Rectangle();
    boolean debug, canSkip;
    final Rectangle clipped = new Rectangle();
    final Rectangle touched = new Rectangle();
    long skippedPixels;

    public long skippedPixels(){ return skippedPixels; }
    int[] sourceColumns = new int[0];
    int mappedSourceWidth, mappedDrawWidth;
    int[] transmissionRow = new int[0];
    final ProjectedQuad.Sample projection = new ProjectedQuad.Sample();
    BufferedImage image;
    int[] pixels = new int[0];
    char[] paintOrder = new char[0];
    private static final int BLOCK_SHIFT = 4;
    private static final int BLOCK_WIDTH = 1 << BLOCK_SHIFT;
    // A lazily proved lower bound on every pixel's paint order in a row block.
    char[] blockOrder = new char[0];
    boolean provedBlocks;
    BufferedImage maskSource;
    DrawGeometry maskGeometry;
    Rectangle maskRegion;
    int maskCutoff;
    int[] nearestX = new int[0];
    int width, height;
    RenderUpscale upscale = RenderUpscale.NEAREST_NEIGHBOR;

    public void begin(int width, int height){ begin(width, height, RenderUpscale.NEAREST_NEIGHBOR); }

    public void begin(int width, int height, RenderUpscale upscale){
        this.upscale = upscale;
        skippedPixels = 0;
        ensureCapacity(width, height);
        if(provedBlocks){
            Arrays.fill(blockOrder, (char) 0);
            provedBlocks = false;
        }
        if(!touched.isEmpty()){
            if(touched.width == width){
                clearRange(touched.y*width, (touched.y + touched.height) * width);
            } else {
                for(int y=touched.y; y < touched.y + touched.height; y++){
                    int start = y*width + touched.x;
                    clearRange(start, start + touched.width);
                }
            }
            touched.setSize(0,0);
        }
    }

    private void clearRange(int start, int end){
        Arrays.fill(pixels, start, end, 0);
        Arrays.fill(paintOrder, start, end, (char) 0);
    }

    private void touch(Rectangle bounds){
        int x = bounds.x - view.x, y = bounds.y - view.y;
        if(touched.isEmpty()) touched.setBounds(x, y, bounds.width, bounds.height);
        else {
            touched.add(x, y);
            touched.add(x + bounds.width, y + bounds.height);
        }
    }

    public void present(Graphics2D graphics, int x, int y, ScreenFade.Tint tint){
        if(touched.isEmpty()) return;
        if(tint != null){
            tint.apply(pixels, width, x, y, touched.x, touched.y,
                touched.x + touched.width, touched.y + touched.height);
        }
        if(touched.width == width && touched.height == height){
            graphics.drawImage(image, x, y, null);
            return;
        }
        int left = touched.x, top = touched.y;
        int right = left + touched.width, bottom = top + touched.height;
        graphics.drawImage(image, x + left, y + top, x + right, y + bottom,
            left, top, right, bottom, null);
    }

    public BufferedImage image(){ return image; }

    private boolean coveredBlock(int index, int order){
        int block = index >>> BLOCK_SHIFT;
        if(blockOrder[block] > order) return true;
        int start = block << BLOCK_SHIFT, end = min(start + BLOCK_WIDTH, paintOrder.length);
        int lowest = Character.MAX_VALUE;
        for(int i=start; i<end; i++){
            int current = paintOrder[i];
            if(current <= order) return false;
            lowest = min(lowest, current);
        }
        blockOrder[block] = (char) lowest;
        provedBlocks = true;
        return true;
    }

    private boolean coveredRectangle(int order){
        for(int y=0; y<clipped.height; y++){
            int first = (clipped.y - view.y + y) * width + clipped.x - view.x;
            int end = first + clipped.width;
            for(int i=first; i<end; i = (i | (BLOCK_WIDTH-1)) + 1){
                if(!coveredBlock(i, order)) return false;
            }
        }
        return true;
    }

    private boolean isFullyOccluded(PreparedDraw draw, DepthSurface surface){
        if(surface == null || !surface.supportsWorldOcclusion() || !mask.mightFullyCover(clipped))
            return false;
        var quad = draw.geometry == null ? null : draw.geometry.projectedQuad;
        double nearest;
        if(quad == null){
            int height = draw.image.getHeight();
            nearest = min(surface.depthAtRow(height, clipped.y), surface.depthAtRow(height, clipped.y + clipped.height-1));
        } else {
            nearest = quad.nearestDepth();
        }
        return mask.fullyCovers(clipped, nearest, draw.occlusionIgnoredTileObject, draw.supportingGround);
    }

    private void beginPass(int x, int y, int width, int height, boolean debug, boolean canSkip){
        view.setBounds(x, y, width, height);
        this.debug = debug;
        this.canSkip = canSkip;
    }

    /** Composites sprites supplied in ascending paint order, with all shadows behind them. */
    public void blitAll(List<PreparedDraw> draws, int x, int y, int width, int height, boolean debug, boolean canSkip){
        beginPass(x, y, width, height, debug, canSkip);
        for(int i=draws.size()-1; i>=0; i--) blitDraw(draws.get(i));
        // Front-to-back blending puts the lowest-priority layers last.
        for(int i=draws.size()-1; i>=0; i--) blitShadows(draws.get(i));
    }

    public boolean blit(PreparedDraw draw, int x, int y, int width, int height, boolean debug, boolean canSkip){
        beginPass(x, y, width, height, debug, canSkip);
        boolean hidden = blitDraw(draw);
        blitShadows(draw);
        return hidden;
    }

    private void blitShadows(PreparedDraw draw){
        if(draw == null) return;
        for(var shadow = draw.shadowDraw(); shadow != null; shadow = shadow.shadowDraw()) blitDraw(shadow);
    }

    private boolean blitDraw(PreparedDraw draw){
        if(draw == null || draw.image == null || draw.bounds == null || draw.bounds.isEmpty()
            || !(draw.image.getRaster().getDataBuffer() instanceof DataBufferInt))
            return false;

        int left = max(draw.bounds.x, view.x);
        int top = max(draw.bounds.y, view.y);
        int right = min(draw.bounds.x + draw.bounds.width, view.x + view.width);
        int bottom = min(draw.bounds.y + draw.bounds.height, view.y + view.height);
        if(!debug) bottom = min(bottom, draw.surfaceOcclusionRow);
        clipped.setBounds(left, top, right - left, bottom - top);
        boolean highlight = draw.highlightWidth > 0;
        if(clipped.isEmpty() && !highlight) return false;
        // Paint order can only increase between clears for representable orders.
        if(draw.paintOrder > Character.MAX_VALUE && provedBlocks){
            Arrays.fill(blockOrder, (char) 0);
            provedBlocks = false;
        }
        boolean checkBlocks = canSkip && !debug && draw.paintOrder >= 0
            && draw.paintOrder <= Character.MAX_VALUE && clipped.width >= BLOCK_WIDTH*4;
        boolean covered = checkBlocks && coveredRectangle(draw.paintOrder);
        if(covered && !highlight){
            skippedPixels += (long)clipped.width*clipped.height;
            return true;
        }
        var depth = mask.coveredCellCount() == 0 ? null : depthSurfaceFactory.create(draw);
        if(canSkip && !highlight && isFullyOccluded(draw, depth)){
            skippedPixels += (long)clipped.width*clipped.height;
            return true;
        }
        if(!covered && !clipped.isEmpty()){
            touch(clipped);
            blitLayer(draw, depth, checkBlocks);
        }
        if(highlight) blitHighlight(draw, depth);
        return false;
    }

    private void blitLayer(PreparedDraw draw, DepthSurface depth, boolean checkBlocks){
        int clipLeft = clipped.x, clipRight = clipLeft + clipped.width;
        int clipTop = clipped.y, clipBottom = clipTop + clipped.height;
        int[] sourcePixels = SpriteColors.pixels(draw.image);
        int width = draw.image.getWidth(), sourceHeight = draw.image.getHeight();
        DrawGeometry geometry = draw.geometry != null
            ? draw.geometry
            : DrawGeometry.rectangular(draw.bounds);
        int drawWidth = geometry.unskewedBounds.width, drawHeight = geometry.unskewedBounds.height;
        var quad = geometry.projectedQuad;
        SpriteSampler sampler = null;
        if(upscale != RenderUpscale.NEAREST_NEIGHBOR){
            double scaleX = (quad == null ? drawWidth : quad.axisLength(true)) / width;
            double scaleY = (quad == null ? drawHeight : quad.axisLength(false)) / sourceHeight;
            if(scaleX > 1 || scaleY > 1)
                sampler = new SpriteSampler(sourcePixels, width, sourceHeight, upscale, scaleX, scaleY);
        }
        double nearestQuadDepth = quad == null ? Double.NaN : quad.nearestDepth();
        // Sheared rectangles translate whole rows and share one nearest-neighbour mapping.
        boolean columns = sampler == null && quad == null && drawWidth > 0 && drawWidth <= view.width
            && (long)(clipRight - clipLeft) * (clipBottom - clipTop) >= 4L*drawWidth;
        if(columns && (width != mappedSourceWidth || drawWidth != mappedDrawWidth)){
            if(sourceColumns.length < drawWidth) sourceColumns = new int[view.width];
            for(int column=0; column<drawWidth; column++)
                sourceColumns[column] = (int)((long)column*width/drawWidth);
            mappedSourceWidth = width;
            mappedDrawWidth = drawWidth;
        }
        int drawPaintOrder = draw.paintOrder;
        var ignoredTileObject = draw.occlusionIgnoredTileObject;
        boolean hasActiveOcclusion = depth != null && depth.supportsWorldOcclusion();
        int sampleStep = hasActiveOcclusion ? mask.sampleStep() : 0;
        if(sampleStep > 1 && transmissionRow.length < sampleStep)
            transmissionRow = new int[sampleStep];
        for(int y=clipTop; y<clipBottom; y++){
            int sourceY = quad == null ? geometry.sourceYAt(y, sourceHeight) : 0;
            if(sourceY < 0 || sourceY >= sourceHeight) continue;
            int targetRow = (y - view.y) * view.width - view.x;
            int sourceRow = sourceY*width;
            // Translate whole pixel rows, preserving the same nearest-neighbour
            // sampling at every slope, including zero. Compute the shear once per row.
            int rowLeft = geometry.rowLeftAt(y);
            boolean belowSurface = y >= draw.surfaceOcclusionRow;
            boolean maskedRow = hasActiveOcclusion && mask.hasCoverageAt(y);
            int cachedSampleX = Integer.MIN_VALUE;
            int endX = quad == null ? min(clipRight, rowLeft + drawWidth) : clipRight;
            int startX = quad == null ? max(clipLeft, rowLeft) : clipLeft;
            if(sampler == null && quad == null && draw.result.rowSpans != null){
                int first = draw.result.rowSpans[2*sourceY], after = draw.result.rowSpans[2*sourceY+1];
                if(first == after) continue;
                if(first > 0) startX = max(startX, rowLeft + (int)(((long)first*drawWidth + width-1) / width));
                if(after < width) endX = min(endX, rowLeft + (int)(((long)after*drawWidth + width-1) / width));
            }
            double texelY = sampler == null ? 0 : (y + 0.5 - geometry.unskewedBounds.y) * sourceHeight/drawHeight;
            if(quad == null && maskedRow && !belowSurface){
                if(startX < endX)
                    blitMaskedRow(draw, depth.depthAtRow(sourceHeight, y), y, sourcePixels, sourceRow,
                        width, drawWidth, rowLeft, targetRow, startX, endX,
                        columns, checkBlocks, sampler, texelY);
                continue;
            }
            if(columns && !maskedRow && !belowSurface){
                blitVisibleSpan(sourcePixels, sourceRow, rowLeft, targetRow, startX, endX, drawPaintOrder);
                continue;
            }
            for(int x=startX; x<endX; x++){
                int targetIndex = targetRow + x;
                if(paintOrder[targetIndex] > drawPaintOrder){
                    x += coveredRun(targetIndex, drawPaintOrder, endX - x, checkBlocks)-1;
                    continue;
                }

                int color;
                if(quad == null){
                    color = rowPixel(sourcePixels, sourceRow, x - rowLeft, width, drawWidth,
                        columns, sampler, texelY);
                } else {
                    if(maskedRow && !debug){
                        int sample = mask.sampleX(x);
                        if(sample != cachedSampleX){
                            cachedSampleX = sample;
                            if(mask.opaqueCell(sample, y, nearestQuadDepth, ignoredTileObject, draw.supportingGround)){
                                int skip = mask.sampleEndX(x, sample, endX) - x;
                                skippedPixels += skip;
                                x += skip-1;
                                continue;
                            }
                        }
                    }
                    if(!quad.sample(x + 0.5, y + 0.5, projection)) continue;
                    color = sampler == null ? projection.pixel(sourcePixels, width, sourceHeight)
                        : sampler.sample(projection.u*width, projection.v*sourceHeight);
                }
                if((color >>> 24) == 0) continue;
                if(belowSurface){
                    pixels[targetIndex] = blendPixel(pixels[targetIndex], DEBUG_OCCLUDED_PIXEL);
                    continue;
                }
                int transmission = maskedRow ? mask.transmittanceAt(x, y, projection.depth,
                    ignoredTileObject, draw.supportingGround) : 255;
                paint(draw, targetIndex, x, y, projection.depth, color, transmission);
            }
        }
    }

    // Depth is constant across a camera-facing row. Classify the span once, then
    // draw its pixels without re-entering the projected-quad and mask logic.
    private void blitMaskedRow(PreparedDraw draw, double depth, int y, int[] source, int sourceRow,
        int width, int drawWidth, int rowLeft, int targetRow, int start, int end,
        boolean columns, boolean checkBlocks, SpriteSampler sampler, double texelY){
        int order = draw.paintOrder;
        for(int x=start; x<end;){
            int index = targetRow + x;
            if(paintOrder[index] > order){
                x += coveredRun(index, order, end - x, checkBlocks);
                continue;
            }
            int cell = mask.sampleX(x);
            int after = mask.sampleEndX(x, cell, end);
            var result = mask.classifySample(cell, y, depth,
                draw.occlusionIgnoredTileObject, draw.supportingGround);
            if(result == OcclusionMask.CellResult.REFINE)
                result = mask.refinedSampleTransmittance(cell, y, depth, transmissionRow,
                    draw.occlusionIgnoredTileObject, draw.supportingGround);
            if(result == OcclusionMask.CellResult.VISIBLE){
                after = mask.visibleRunEnd(cell, y, depth, after, end);
                if(columns){
                    blitVisibleSpan(source, sourceRow, rowLeft, targetRow, x, after, order);
                    x = after;
                    continue;
                }
            } else if(result == OcclusionMask.CellResult.OCCLUDED && !debug){
                skippedPixels += after - x;
                x = after;
                continue;
            }
            int base = x - mask.sampleOffset(x);
            for(; x < after; x++){
                index = targetRow + x;
                if(paintOrder[index] > order) continue;
                int color = rowPixel(source, sourceRow, x - rowLeft, width, drawWidth, columns, sampler, texelY);
                if((color >>> 24) == 0) continue;
                int transmission = result == OcclusionMask.CellResult.VISIBLE ? 255
                    : result == OcclusionMask.CellResult.OCCLUDED ? 0 : transmissionRow[x - base];
                paint(draw, index, x, y, depth, color, transmission);
            }
        }
    }

    private int coveredRun(int index, int order, int remaining, boolean checkBlocks){
        if(!checkBlocks || (index & (BLOCK_WIDTH-1)) != 0 || !coveredBlock(index, order)) return 1;
        int count = min(BLOCK_WIDTH, remaining);
        skippedPixels += count;
        return count;
    }

    private int rowPixel(int[] source, int row, int offset, int width, int drawWidth,
        boolean columns, SpriteSampler sampler, double texelY){
        if(sampler != null) return sampler.sample((offset + 0.5) * width/drawWidth, texelY);
        int column = columns ? sourceColumns[offset] : (int)((long)offset*width/drawWidth);
        return source[row + column];
    }

    private void blitVisibleSpan(int[] source, int sourceRow, int rowLeft, int targetRow,
        int start, int end, int order){
        for(int x=start; x<end; x++){
            int index = targetRow + x;
            if(paintOrder[index] > order) continue;
            int color = source[sourceRow + sourceColumns[x - rowLeft]];
            int alpha = color >>> 24;
            if(alpha == 0) continue;
            compositePixel(index, color, alpha, order);
        }
    }

    private void compositePixel(int index, int color, int sourceAlpha, int order){
        // The destination holds the nearer layers, so blend it over this source.
        pixels[index] = blendPixel(color, pixels[index]);
        if(sourceAlpha == 255) paintOrder[index] = (char) order;
    }

    private void paint(PreparedDraw draw, int index, int x, int y, double depth, int color, int transmission){
        int alpha = color >>> 24;
        if(transmission < 255){
            if(debug) pixels[index] = blendPixel(pixels[index], debugOcclusionPixel(transmission));
            if(transmission == 0) return;
            color = mask.tintTransmittedPixel(x, y, depth, color, transmission,
                draw.occlusionIgnoredTileObject, draw.supportingGround);
        }
        compositePixel(index, color, alpha, draw.paintOrder);
    }

    /** For each row, remember the nearest opaque sprite pixel to each column.
     * Searching the neighbouring rows then gives the exact screen-space distance
     * and the surface depth of the closest silhouette point. */
    private void blitHighlight(PreparedDraw draw, DepthSurface depth){
        int radius = draw.highlightWidth;
        var viewport = new Rectangle(view.x, view.y, width, height);
        var region = new Rectangle(draw.bounds);
        region.grow(radius, radius);
        var output = viewport.intersection(region);
        output.height = min(output.height, (int)min(Integer.MAX_VALUE, (long)draw.surfaceOcclusionRow - output.y));
        if(output.isEmpty()) return;
        touch(output);
        viewport.grow(radius, radius);
        region = region.intersection(viewport);
        int stride = region.width;
        var geometry = draw.geometry != null ? draw.geometry : DrawGeometry.rectangular(draw.bounds);
        if(draw.image != maskSource || draw.surfaceOcclusionRow != maskCutoff
            || !region.equals(maskRegion) || !geometry.sameSampling(maskGeometry)){
            prepareHighlightMask(draw, geometry, region);
            maskSource = draw.image;
            maskCutoff = draw.surfaceOcclusionRow;
            maskRegion = region;
            maskGeometry = geometry;
        }
        int sourceHeight = draw.image.getHeight();
        double fade = draw.highlightFeather*0.25*(radius - 0.5);
        for(int y=output.y; y < output.y + output.height; y++){
            int row = y - region.y;
            for(int x=output.x; x < output.x + output.width; x++){
                int col = x - region.x, index = (y - view.y) * width + x - view.x;
                int nearest = nearestX[row*stride + col];
                if(nearest < 0){
                    // Solid run. Every pixel through its end is inside the silhouette.
                    x += ~nearest - col;
                    continue;
                }
                if(paintOrder[index] > draw.paintOrder) continue;
                int best = radius*radius+1, seedX = 0, seedY = 0;
                int horizontalGap = output.x + output.width - x;
                for(int ry=max(0, row - radius); ry <= min(region.height-1, row + radius); ry++){
                    int nx = nearestX[ry*stride + col];
                    if(nx < 0) nx = col;
                    int dx = nx - col, dy = ry - row;
                    horizontalGap = min(horizontalGap, abs(dx) - radius);
                    if(abs(dx) > radius) continue;
                    int distance = dx*dx + dy*dy;
                    if(distance < best){
                        best = distance;
                        seedX = region.x + nx;
                        seedY = region.y + ry;
                    }
                }
                if(best > radius*radius){
                    // Distance to the nearest seed can shrink by at most one per column.
                    x += max(0, horizontalGap-1);
                    continue;
                }
                int alpha = draw.highlight.getAlpha();
                if(fade > 0) alpha = (int)round(alpha*min(1, (radius + 0.5 - sqrt(best)) / fade));
                int pixel = (draw.highlight.getRGB() & 0xffffff) | alpha << 24;
                if(depth != null && depth.supportsWorldOcclusion() && mask.hasCoverageAt(y)){
                    double z = geometry.projectedQuad != null && geometry.projectedQuad.sample(seedX + 0.5, seedY + 0.5, projection)
                        ? projection.depth : depth.depthAtRow(sourceHeight, seedY);
                    int transmission = mask.transmittanceAt(x, y, z, draw.occlusionIgnoredTileObject, draw.supportingGround);
                    if(transmission == 0) continue;
                    if(transmission < 255) pixel = mask.tintTransmittedPixel(x, y, z, pixel, transmission, draw.occlusionIgnoredTileObject, draw.supportingGround);
                }
                compositePixel(index, pixel, pixel >>> 24, draw.paintOrder);
            }
        }
    }

    private void prepareHighlightMask(PreparedDraw draw, DrawGeometry geometry, Rectangle region){
        int stride = region.width;
        int size = stride*region.height;
        if(nearestX.length < size) nearestX = new int[size];
        int width = draw.image.getWidth(), sourceHeight = draw.image.getHeight();
        int[] source = SpriteColors.pixels(draw.image);
        for(int row=0; row<region.height; row++){
            int y = region.y + row, offset = row*stride, nearest = Integer.MIN_VALUE/2;
            for(int x=0; x<stride; x++){
                int canvasX = region.x + x;
                if(y < draw.surfaceOcclusionRow){
                    int pixel = 0;
                    if(geometry.projectedQuad == null){
                        int sx = geometry.sourceXAt(canvasX, y, width), sy = geometry.sourceYAt(y, sourceHeight);
                        if(sx >= 0 && sy >= 0) pixel = source[sy*width + sx];
                    } else if(geometry.projectedQuad.sample(canvasX + 0.5, y + 0.5, projection))
                        pixel = projection.pixel(source, width, sourceHeight);
                    if(pixel >>> 24 != 0) nearest = x;
                }
                nearestX[offset + x] = nearest;
            }
            nearest = Integer.MAX_VALUE/2;
            int solidEnd = -1;
            for(int x=stride-1; x>=0; x--){
                int left = nearestX[offset + x];
                if(left == x){
                    if(nearest != x+1) solidEnd = x;
                    nearest = x;
                    nearestX[offset + x] = ~solidEnd;
                } else if(left < 0 || nearest - x < x - left) nearestX[offset + x] = nearest;
            }
        }
    }

    public void clearHighlight(){
        maskSource = null;
        maskGeometry = null;
        maskRegion = null;
        nearestX = new int[0];
    }

    private static int debugOcclusionPixel(int transmittance){
        int alpha = ((DEBUG_OCCLUDED_PIXEL >>> 24) & 0xFF) * (255 - transmittance) / 255;
        return (DEBUG_OCCLUDED_PIXEL & 0x00FFFFFF) | (alpha << 24);
    }

    private void ensureCapacity(int width, int height){
        if(image != null && this.width == width && this.height == height) return;
        image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        pixels = SpriteColors.pixels(image);
        paintOrder = new char[width*height];
        blockOrder = new char[(paintOrder.length + BLOCK_WIDTH-1) >>> BLOCK_SHIFT];
        touched.setSize(0,0);
        this.width = width;
        this.height = height;
    }
}
