package com.kierenboal.npcsnap.occlusion;

import static java.lang.Double.isFinite;

import com.kierenboal.npcsnap.rendering.TextureSample;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Path2D;
import net.runelite.api.geometry.SimplePolygon;
import java.util.*;
import net.runelite.api.TileObject;

import static java.lang.Math.*;

@lombok.experimental.FieldDefaults(level=lombok.AccessLevel.PRIVATE)
public final class OcclusionMask {
    public enum CellResult {
        VISIBLE, OCCLUDED,
        REFINE
    }

    int[] heads = new int[0];
    int[] next = new int[0];
    int[] tintHeads = new int[0];
    int[] nextTint = new int[0];
    int[] candidates = new int[0];
    int[] coverageRows = new int[0];
    int[] coverageOffsets = new int[0];
    int[] tints = new int[0];
    int[] tintReferences = new int[8];
    float[] tintDepths = new float[8];
    int rowCount;
    float[] candidateNear = new float[0];
    float[] candidateFar = new float[0];
    float[] lower = new float[0];
    float[] upper = new float[0];
    int[] opaqueRef = new int[0];
    boolean[] active = new boolean[0];
    boolean[] fullRegion = new boolean[0];
    int[] regionOffsets = new int[0];
    int[] regionRows = new int[0];
    int regionRowCount;
    boolean[] rowCoverage = new boolean[0];
    int[] firstCol = new int[0];
    int[] lastColumn = new int[0];
    List<Occluder> occluders = Collections.emptyList();
    OcclusionRegions regions;
    Rectangle bounds;
    int width, height, step, references;
    private static final int MIN_FACES_FOR_NARROW_SPANS = 512;
    private static final int MAX_PROOF_OPERATIONS_PER_LAYER = 4096;
    private static final int MAX_PROOF_OPERATIONS_PER_FRAME = 32768;
    int proofBudget, coveredCellCount;
    long uniformCells, refinedPixels, candidateTests;
    int cutoutTexelTests;
    @lombok.experimental.PackagePrivate int activeCells;
    @lombok.experimental.PackagePrivate long triangleCellTests, boundingBoxCells, stripCells;

    public void prepare(List<Occluder> occluders, OcclusionQuality quality,
        OcclusionRegions interest, boolean debug){
        prepare(occluders, quality, interest.bounds() == null ? new Rectangle() : interest.bounds(), interest, debug);
    }

    // Inclusive horizontal spans for the current cell row.
    final int[] spanLeft = new int[16], spanRight = new int[16];

    public void clearFrame(){
        occluders = Collections.emptyList();
        regions = null;
        bounds = null;
        step = width = height = coveredCellCount = 0;
    }

    void prepare(List<Occluder> occluders, OcclusionQuality quality, Rectangle clip,
        OcclusionRegions interest, boolean debug){
        step = OcclusionQuality.normalize(quality).sampleStep();
        bounds = clip;
        regions = interest;
        proofBudget = MAX_PROOF_OPERATIONS_PER_FRAME;
        references = coveredCellCount = rowCount = cutoutTexelTests = 0;
        activeCells = 0;
        triangleCellTests = boundingBoxCells = stripCells = 0;
        regionRowCount = 0;
        this.occluders = occluders == null ? Collections.emptyList() : occluders;
        if(step == 0 || bounds.isEmpty() || this.occluders.isEmpty()){
            step = width = height = 0;
            this.occluders = Collections.emptyList();
            return;
        }
        // All active quality levels use power-of-two cells (4, 8, or 16 pixels).
        cellShift = Integer.numberOfTrailingZeros(step);
        width = (bounds.width + step-1) / step;
        height = (bounds.height + step-1) / step;
        int size = width*height;
        if(heads.length < size){
            heads = new int[size];
            tintHeads = new int[size];
            lower = new float[size];
            upper = new float[size];
            opaqueRef = new int[size];
            active = new boolean[size];
            fullRegion = new boolean[size];
            regionOffsets = new int[size];
        }
        if(rowCoverage.length < height) rowCoverage = new boolean[height];
        if(firstCol.length < height){
            firstCol = new int[height];
            lastColumn = new int[height];
        }
        Arrays.fill(heads, 0, size, -1);
        Arrays.fill(tintHeads, 0, size, -1);
        Arrays.fill(lower, 0, size, Float.POSITIVE_INFINITY);
        Arrays.fill(upper, 0, size, Float.POSITIVE_INFINITY);
        Arrays.fill(active, 0, size, false);
        Arrays.fill(fullRegion, 0, size, false);
        Arrays.fill(regionOffsets, 0, size, -1);
        Arrays.fill(rowCoverage, 0, height, false);
        Arrays.fill(firstCol, 0, height, width);
        Arrays.fill(lastColumn, 0, height, -1);
        // Mark each rectangle's cell span directly, rather than visiting every region per cell.
        for(var region : regions.rectangles()){
            int left = (region.x - bounds.x) / step;
            int right = (region.x + region.width-1 - bounds.x) / step;
            int top = max(0, (region.y - bounds.y) / step);
            int bottom = min(height-1, floorDiv(region.y + region.height-1 - bounds.y, step));
            int firstFull = (region.x - bounds.x + step-1) / step;
            int end = region.x + region.width - bounds.x;
            int afterFull = end == bounds.width ? width : end/step;
            for(int cy=top; cy<=bottom; cy++){
                int py = bounds.y + cy*step, ch = min(step, bounds.y + bounds.height - py);
                Arrays.fill(active, cy*width + left, cy*width + right+1, true);
                firstCol[cy] = min(firstCol[cy], left);
                lastColumn[cy] = max(lastColumn[cy], right);
                if(firstFull < afterFull && py >= region.y && py + ch <= region.y + region.height)
                    Arrays.fill(fullRegion, cy*width + firstFull, cy*width + afterFull, true);
            }
        }
        if(debug)
            for(int cell=0; cell<size; cell++)
                if(active[cell]) activeCells++;
        boolean restrictRows = false;
        for(int cy=0; cy<height; cy++){
            if(firstCol[cy] != 0 || lastColumn[cy] != width-1){
                restrictRows = true;
                break;
            }
        }
        // Small masks are cheaper with the existing cell tests for narrow faces.
        boolean reuseNarrowSpans = this.occluders.size() >= MIN_FACES_FOR_NARROW_SPANS;
        for(int id=0; id < this.occluders.size(); id++){
            var o = this.occluders.get(id);
            if(o == null || !o.intersectsBounds(bounds)) continue;
            int left = max(0, floorDiv(o.boundsX - bounds.x, step));
            int top = max(0, floorDiv(o.boundsY - bounds.y, step));
            int right = min(width-1, floorDiv(o.boundsX + o.boundsWidth-1 - bounds.x, step));
            int bottom = min(height-1, floorDiv(o.boundsY + o.boundsHeight-1 - bounds.y, step));
            if(top > bottom) continue;
            // Bound a wide triangle by a strip parallel to its longest-in-Y edge.
            // At each Y the third vertex's horizontal displacement bounds the
            // whole triangle. Exact coverage still decides every candidate cell.
            boolean canScanRows = o.triangle && o.scanWholeRow && o.boundsWidth <= 65536 && o.boundsHeight <= 65536;
            boolean narrowRows = canScanRows && right - left >= 12 && bottom - top >= 3;
            boolean cutout = o.texture != null;
            boolean unrestrictedSpan = !cutout && !o.excludeThirdWeightZero;
            boolean wideSpans = canScanRows && right - left >= 3;
            boolean useSpans = wideSpans || (canScanRows && unrestrictedSpan && reuseNarrowSpans && left < right);
            double slope = 0, minIntercept = 0, maxIntercept = 0;
            if(narrowRows){
                int dx = o.x1 - o.x0, dy = o.y1 - o.y0;
                if(abs(o.y2 - o.y0) > abs(dy)){
                    dx = o.x2 - o.x0;
                    dy = o.y2 - o.y0;
                }
                if(abs(o.y2 - o.y1) > abs(dy)){
                    dx = o.x2 - o.x1;
                    dy = o.y2 - o.y1;
                }
                slope = (double)dx/dy;
                double i0 = o.x0 - bounds.x, i1 = o.x1 - bounds.x - slope*(o.y1 - o.y0);
                double i2 = o.x2 - bounds.x - slope*(o.y2 - o.y0);
                // A barycentric weight may extend 1e-6 beyond the geometric edge.
                // The bounded input spans keep that extension below one pixel.
                minIntercept = min(i0, min(i1, i2)) - 1;
                maxIntercept = max(i0, max(i1, i2)) + 1;
            }
            float near = o.vertical ? 0 : o.depthBound(0,1, true);
            float far = o.vertical ? 0 : o.depthBound(0,1, false);
            // Depth varies most across long grazing triangles. Bound reciprocal depth
            // over each cell so samples wholly behind or in front need no pixel-depth tests.
            boolean boundDepth = narrowRows && o.depth0 > 0 && o.depth1 > 0 && o.depth2 > 0;
            double dxDepth = 0, dyDepth = 0, originDepth = 0;
            if(boundDepth){
                originDepth = 1d/o.depth2;
                double da = 1d/o.depth0 - originDepth, db = 1d/o.depth1 - originDepth;
                dxDepth = o.ax*da + o.bx*db;
                dyDepth = o.ay*da + o.by*db;
            }
            for(int cy=top; cy<=bottom; cy++){
                if(debug && o.triangle) boundingBoxCells += right - left+1;
                int rowLeft = left, rowRight = right;
                if(restrictRows){
                    rowLeft = max(left, firstCol[cy]);
                    rowRight = min(right, lastColumn[cy]);
                    if(rowLeft > rowRight) continue;
                }
                int py = bounds.y + cy*step, ch = min(step, bounds.y + bounds.height - py);
                if(o.vertical){
                    near = o.depthBound(py, ch, true);
                    far = o.depthBound(py, ch, false);
                }
                if(narrowRows){
                    double first = slope*(py - o.y0), last = first + slope*(ch-1);
                    rowLeft = max(rowLeft, (int)floor((minIntercept + min(first, last)) / step));
                    rowRight = min(rowRight, (int)floor((maxIntercept + max(first, last)) / step));
                    if(rowLeft > rowRight) continue;
                }
                int spanStart = 0, spanEnd = 0;
                if(useSpans){
                    spanStart = max(o.boundsX, bounds.x + rowLeft*step);
                    spanEnd = min(o.boundsX + o.boundsWidth-1,
                        min(bounds.x + bounds.width, bounds.x + (rowRight+1) * step) - 1);
                }
                int fullLeft = bounds.x, fullRight = bounds.x + bounds.width-1;
                int scannedRows = 0;
                if(wideSpans){
                    int leftmost = Integer.MAX_VALUE, rightmost = Integer.MIN_VALUE;
                    for(int row=0; row<ch; row++){
                        o.scanSpan(py + row, spanStart, spanEnd, spanLeft, spanRight, row);
                        fullLeft = max(fullLeft, spanLeft[row]);
                        fullRight = min(fullRight, spanRight[row]);
                        if(spanLeft[row] <= spanRight[row]){
                            leftmost = min(leftmost, spanLeft[row]);
                            rightmost = max(rightmost, spanRight[row]);
                        }
                    }
                    if(leftmost > rightmost) continue;
                    rowLeft = (leftmost - bounds.x) >>> cellShift;
                    rowRight = (rightmost - bounds.x) >>> cellShift;
                    scannedRows = (1 << ch) - 1;
                }
                if(debug && o.triangle) stripCells += max(0, rowRight - rowLeft+1);
                for(int cx=rowLeft; cx<=rowRight; cx++){
                    int cell = cy*width + cx;
                    if(!active[cell]) continue;
                    int px = bounds.x + cx*step, cw = min(step, bounds.x + bounds.width - px);
                    if(debug && o.triangle) triangleCellTests++;
                    // Exact scanline endpoints already determine both full and partial cells.
                    int coverage = wideSpans ? ((unrestrictedSpan || (!cutout && fullRegion[cell]))
                        && px >= fullLeft && px + cw-1 <= fullRight ? 2 : 1)
                        : o.coverage(px, py, cw, ch);
                    if(coverage == 0) continue;
                    ensureReferences(references+1);
                    // Coverage bits retain crisp edges without repeating triangle membership
                    // calculations for each overlapping billboard.
                    if(coverage == 2){
                        // Negative offsets encode a constant full row, without allocating row data.
                        coverageOffsets[references] = -((1 << cw) - 1);
                    } else {
                        ensureCoverageRows(rowCount + ch);
                        coverageOffsets[references] = rowCount;
                        int any = 0, all = (1 << cw) - 1;
                        int startX = max(0, o.boundsX - px);
                        int endX = min(cw, o.boundsX + o.boundsWidth - px);
                        int faceColumns = ((1 << endX) - 1) & (-1 << startX);
                        int interestOffset = fullRegion[cell] ? -1 : partialRegionOffset(cell, px, py, cw, ch);
                        for(int row=0; row<ch; row++){
                            int y = py + row;
                            int pixels = 0;
                            if(y >= o.boundsY && y < o.boundsY + o.boundsHeight){
                                pixels = faceColumns;
                                if(interestOffset >= 0) pixels &= regionRows[interestOffset + row];
                            }
                            int bits;
                            if(pixels == 0){
                                bits = 0;
                            } else if(useSpans){
                                int rowBit = 1 << row;
                                if((scannedRows & rowBit) == 0){
                                    o.scanSpan(y, spanStart, spanEnd, spanLeft, spanRight, row);
                                    scannedRows |= rowBit;
                                }
                                int first = max(0, spanLeft[row] - px);
                                int after = min(cw, spanRight[row] - px+1);
                                bits = first >= after ? 0 : pixels & ((1 << after) - 1) & (-1 << first);
                                if(cutout) bits = o.triangleCoverageRow(px, y, bits, debug ? this : null, false);
                            } else bits = o.coverageRow(px, y, pixels, debug ? this : null);
                            coverageRows[rowCount++] = bits;
                            any |= bits;
                            all &= bits;
                        }
                        if(any == 0){
                            rowCount -= ch;
                            continue;
                        }
                        if(all == (1 << cw) - 1){
                            rowCount -= ch;
                            coverageOffsets[references] = -all;
                            coverage = 2;
                        }
                    }
                    if(heads[cell] == -1){
                        coveredCellCount++;
                        rowCoverage[cy] = true;
                    }
                    int reference = references++;
                    float cellNear = near, cellFar = far;
                    if(boundDepth){
                        double reciprocal = originDepth + dxDepth*(px - o.x2) + dyDepth*(py - o.y2);
                        double deltaX = dxDepth*(cw-1), deltaY = dyDepth*(ch-1);
                        double min = reciprocal + min(0, deltaX) + min(0, deltaY) - 1e-9;
                        double max = reciprocal + max(0, deltaX) + max(0, deltaY) + 1e-9;
                        if(min > 0 && max > 0){
                            cellNear = max(near, nextDown((float)(1d/max + o.depthOffset)));
                            cellFar = min(far, nextUp((float)(1d/min + o.depthOffset)));
                        }
                    }
                    candidateNear[reference] = cellNear;
                    candidateFar[reference] = cellFar;
                    candidates[reference] = id;
                    tints[reference] = o.transmittance;
                    next[reference] = heads[cell];
                    heads[cell] = reference;
                    if(o.transmittance > 0 && o.transmittance < 255){
                        nextTint[reference] = tintHeads[cell];
                        tintHeads[cell] = reference;
                    }
                    lower[cell] = min(lower[cell], cellNear);
                    if(coverage == 2 && tints[reference] == 0 && cellFar < upper[cell]){
                        upper[cell] = cellFar;
                        opaqueRef[cell] = reference;
                    }
                }
            }
        }

    }

    private int partialRegionOffset(int cell, int x, int y, int w, int h){
        int offset = regionOffsets[cell];
        if(offset < 0){
            offset = regionOffsets[cell] = regionRowCount;
            regionRowCount += h;
            if(regionRows.length < regionRowCount){
                regionRows = Arrays.copyOf(regionRows,
                    max(regionRowCount, max(256, regionRows.length*2)));
            }
            for(int row=0; row<h; row++) regionRows[offset + row] = regions.rowBits(x, y + row, w);
        }
        return offset;
    }

    private void ensureReferences(int required){
        if(required <= next.length) return;
        int capacity = max(required, max(256, next.length + next.length/2));
        next = Arrays.copyOf(next, capacity);
        candidates = Arrays.copyOf(candidates, capacity);
        candidateNear = Arrays.copyOf(candidateNear, capacity);
        candidateFar = Arrays.copyOf(candidateFar, capacity);
        coverageOffsets = Arrays.copyOf(coverageOffsets, capacity);
        tints = Arrays.copyOf(tints, capacity);
        nextTint = Arrays.copyOf(nextTint, capacity);
    }

    private void ensureCoverageRows(int required){
        if(required > coverageRows.length)
            coverageRows = Arrays.copyOf(coverageRows, max(required, max(256, coverageRows.length*2)));
    }

    public boolean mightFullyCover(Rectangle region){
        if(coveredCellCount == 0 || proofBudget == 0 || region.isEmpty() || !bounds.contains(region))
            return false;
        int firstCol = (region.x - bounds.x) / step;
        int lastColumn = (region.x + region.width-1 - bounds.x) / step;
        int firstRow = (region.y - bounds.y) / step*width;
        int lastRow = (region.y + region.height-1 - bounds.y) / step*width;
        return heads[firstRow + firstCol] != -1 && heads[firstRow + lastColumn] != -1
            && heads[lastRow + firstCol] != -1 && heads[lastRow + lastColumn] != -1;
    }

    /**
     * Prove that every pixel in the rectangle has an opaque surface in front of
     * even the nearest point on the sprite. Combine row bits at triangle seams
     * without walking sprite pixels or refining silhouette edges.
     */
    public boolean fullyCovers(Rectangle region, double nearestDepth, TileObject ignored, SupportingFootprint ground){
        if(coveredCellCount == 0 || proofBudget == 0 || region.isEmpty()
            || !isFinite(nearestDepth) || !bounds.contains(region))
            return false;
        int layerBudget = min(MAX_PROOF_OPERATIONS_PER_LAYER, proofBudget);
        int remaining = layerBudget;
        int left = (region.x - bounds.x) / step, right = (region.x + region.width-1 - bounds.x) / step;
        int top = (region.y - bounds.y) / step, bottom = (region.y + region.height-1 - bounds.y) / step;
        try {
            for(int cy=top; cy<=bottom; cy++){
                int baseY = bounds.y + cy*step;
                int startRow = max(0, region.y - baseY);
                int endRow = min(step, region.y + region.height - baseY);
                for(int cx=left; cx<=right; cx++){
                    if(remaining == 0) return false;
                    remaining--;
                    int cell = cy*width + cx;
                    if(heads[cell] == -1 || lower[cell] + occlusionDepthBias() >= nearestDepth) return false;
                    boolean solid = opaqueInFront(cell, nearestDepth, ignored, ground);
                    if(fullRegion[cell] && solid) continue;
                    int baseX = bounds.x + cx*step;
                    int first = max(0, region.x - baseX);
                    int end = min(step, region.x + region.width - baseX);
                    int wanted = ((1 << end) - 1) & (-1 << first);
                    for(int row=startRow; row<endRow; row++){
                        // Border cells can prove coverage for a sprite without covering
                        // the entire cell. Every requested bit must be inside the mask.
                        if(!fullRegion[cell]){
                            if(remaining == 0) return false;
                            remaining--;
                            int interest = regions.rowBits(baseX + first, baseY + row, end - first);
                            if((interest << first) != wanted) return false;
                            if(solid) continue;
                        }
                        int missing = wanted;
                        for(int ref=heads[cell]; ref != -1 && missing != 0; ref = next[ref]){
                            if(remaining == 0) return false;
                            remaining--;
                            if(tints[ref] == 0 && candidateFar[ref] + occlusionDepthBias() < nearestDepth
                                && !occluders.get(candidates[ref]).excludedBy(ignored, ground))
                                missing &= ~coverageBits(ref, row);
                        }
                        if(missing != 0) return false;
                    }
                }
            }
            return true;
        } finally {
            proofBudget -= layerBudget - remaining;
        }
    }

    int cellShift;

    private int index(int x, int y){
        if(step == 0 || !bounds.contains(x, y)) return -1;
        int cell = ((y - bounds.y) >>> cellShift) * width + ((x - bounds.x) >>> cellShift);
        return fullRegion[cell] || regions.contains(x, y) ? cell : -1;
    }

    private int sampleIndex(int sampleX, int y){
        if(sampleX < 0 || sampleX >= width || y < bounds.y || y >= bounds.y + bounds.height) return -1;
        return ((y - bounds.y) >>> cellShift) * width + sampleX;
    }

    public boolean opaqueCell(int sampleX, int y, double nearest, TileObject ignored, SupportingFootprint ground){
        int cell = sampleIndex(sampleX, y);
        return cell >= 0 && fullRegion[cell] && opaqueInFront(cell, nearest, ignored, ground);
    }

    private boolean opaqueInFront(int cell, double nearest, TileObject ignored, SupportingFootprint ground){
        return upper[cell] + occlusionDepthBias() < nearest
            && !occluders.get(candidates[opaqueRef[cell]]).excludedBy(ignored, ground);
    }

    public CellResult classifySample(int sampleX, int y, double depth, TileObject ignored, SupportingFootprint ground){
        if(!isFinite(depth)) return CellResult.VISIBLE;
        int cell = sampleIndex(sampleX, y);
        if(cell < 0) return CellResult.VISIBLE;
        var result = CellResult.REFINE;
        if(heads[cell] == -1 || lower[cell] + occlusionDepthBias() >= depth){
            result = CellResult.VISIBLE;
        } else if(fullRegion[cell] && opaqueInFront(cell, depth, ignored, ground)){
            result = CellResult.OCCLUDED;
        }
        if(result != CellResult.REFINE) uniformCells++;
        return result;
    }

    private int coverageBits(int ref, int row){
        int offset = coverageOffsets[ref];
        return offset < 0 ? -offset : coverageRows[offset + row];
    }

    private boolean coversPixel(int reference, int x, int y){
        return (coverageBits(reference, ((y - bounds.y) & (step-1))) & (1 << (((x - bounds.x) & (step-1))))) != 0;
    }

    /**
     * Returns the amount of the billboard pixel which remains visible after all
     * closer world geometry. 255 is fully visible and 0 is fully occluded.
     */
    public int transmittanceAt(int x, int y, double depth, TileObject ignored, SupportingFootprint ground){
        int cell = index(x, y);
        if(cell < 0 || !isFinite(depth) || lower[cell] + occlusionDepthBias() >= depth) return 255;
        refinedPixels++;
        int localX = ((x - bounds.x) & (step-1)), localY = ((y - bounds.y) & (step-1));
        int bit = 1 << localX;
        int transmittance = 255;
        for(int ref=heads[cell]; ref != -1; ref = next[ref]){
            candidateTests++;
            if(candidateNear[ref] + occlusionDepthBias() >= depth || (coverageBits(ref, localY) & bit) == 0)
                continue;
            var occluder = occluders.get(candidates[ref]);
            if(occluder.excludedBy(ignored, ground)) continue;
            if(candidateFar[ref] + occlusionDepthBias() >= depth){
                float value = occluder.coveredDepthAt(x, y);
                if(!Float.isFinite(value) || value + occlusionDepthBias() >= depth) continue;
            }
            transmittance = multiplyTransmittance(transmittance, tints[ref]);
            if(transmittance == 0) return 0;
        }
        return transmittance;
    }

    /**
     * Applies closer translucent face colours from farthest to nearest,
     * preserving the billboard's original alpha rather than making it ghostly.
     */
    public int tintTransmittedPixel(int x, int y, double depth, int pixel, int transmittance,
        TileObject ignored, SupportingFootprint ground){
        // The transmittance query already proved that a translucent face covers this pixel.
        int ref = tintHeads[index(x, y)];
        if(ref >= 0 && nextTint[ref] == -1)
            return blendTint(pixel, occluders.get(candidates[ref]).tintRgb, transmittance);
        return tintPixel(x, y, depth, pixel, ignored, ground);
    }

    public int tintPixel(int x, int y, double depth, int pixel, TileObject ignored, SupportingFootprint ground){
        int cell = index(x, y);
        if(cell < 0 || !isFinite(depth)) return pixel;
        int localX = ((x - bounds.x) & (step-1)), localY = ((y - bounds.y) & (step-1));
        int bit = 1 << localX;
        int count = 0;
        float bias = occlusionDepthBias();
        for(int ref=tintHeads[cell]; ref != -1; ref = nextTint[ref]){
            if(candidateNear[ref] + bias >= depth || (coverageBits(ref, localY) & bit) == 0) continue;
            var occluder = occluders.get(candidates[ref]);
            if(occluder.excludedBy(ignored, ground)) continue;
            // Exact depth is needed for layer ordering even when the whole face is known to be in front.
            float value = occluder.coveredDepthAt(x, y);
            if(!Float.isFinite(value) || value + bias >= depth) continue;
            if(count == tintReferences.length){
                tintReferences = Arrays.copyOf(tintReferences, count*2);
                tintDepths = Arrays.copyOf(tintDepths, count*2);
            }
            // Small per-cell lists favour insertion sorting without per-pixel allocations.
            // Equal depths retain the original occluder order, not linked-list order.
            int position = count;
            while(position > 0 && (tintDepths[position-1] < value
                || (tintDepths[position-1] == value
                    && candidates[tintReferences[position-1]] > candidates[ref]))){
                tintReferences[position] = tintReferences[position-1];
                tintDepths[position] = tintDepths[position-1];
                position--;
            }
            tintReferences[position] = ref;
            tintDepths[position] = value;
            count++;
        }
        for(int i=0; i<count; i++){
            int ref = tintReferences[i];
            pixel = blendTint(pixel, occluders.get(candidates[ref]).tintRgb, tints[ref]);
        }
        return pixel;
    }

    private static int blendTint(int pixel, int tintRgb, int transmittance){
        int opacity = 255 - transmittance;
        int red = blendChannel((pixel >>> 16) & 0xFF, (tintRgb >>> 16) & 0xFF, transmittance, opacity);
        int green = blendChannel((pixel >>> 8) & 0xFF, (tintRgb >>> 8) & 0xFF, transmittance, opacity);
        int blue = blendChannel(pixel & 0xFF, tintRgb & 0xFF, transmittance, opacity);
        return (pixel & 0xFF000000) | (red << 16) | (green << 8) | blue;
    }

    private static int blendChannel(int source, int tint, int transmittance, int opacity){
        return (source*transmittance + tint*opacity+127) / 255;
    }

    private static int multiplyTransmittance(int left, int right){ return (left*right+127) / 255; }

    /** Fills the row and identifies wholly visible or hidden spans for the compositor. */
    public CellResult refinedSampleTransmittance(int sampleX, int y, double depth, int[] output, TileObject ignored, SupportingFootprint ground){
        if(output == null || output.length < step)
            throw new IllegalArgumentException("Output must fit one occlusion sample row");
        Arrays.fill(output, 0, step, 255);
        if(!isFinite(depth)) return CellResult.VISIBLE;
        int cell = sampleIndex(sampleX, y);
        if(cell < 0) return CellResult.VISIBLE;
        int localY = ((y - bounds.y) & (step-1));
        int x = bounds.x + sampleX*step;
        int rowWidth = min(step, bounds.x + bounds.width - x);
        int unblocked = fullRegion[cell] ? (1 << rowWidth) - 1 : regions.rowBits(x, y, rowWidth);
        boolean anyOcclusion = false;
        float bias = occlusionDepthBias();
        for(int ref=heads[cell]; ref != -1 && unblocked != 0; ref = next[ref]){
            candidateTests++;
            if(candidateNear[ref] + bias >= depth) continue;
            int covered = coverageBits(ref, localY) & unblocked;
            if(covered == 0) continue;
            var o = occluders.get(candidates[ref]);
            if(o.excludedBy(ignored, ground)) continue;
            boolean inFront = candidateFar[ref] + bias < depth;
            if(!inFront && o.vertical){
                // Every covered column of a vertical occluder has the same depth on this row.
                float value = o.verticalDepth(y);
                if(!Float.isFinite(value) || value + bias >= depth) continue;
                inFront = true;
            }
            for(; covered != 0; covered &= covered-1){
                int offset = Integer.numberOfTrailingZeros(covered);
                refinedPixels++;
                if(!inFront){
                    float value = o.coveredDepthAt(x + offset, y);
                    if(!Float.isFinite(value) || value + bias >= depth) continue;
                }
                anyOcclusion = true;
                output[offset] = multiplyTransmittance(output[offset], tints[ref]);
                if(output[offset] == 0) unblocked &= ~(1 << offset);
            }
        }
        if(!anyOcclusion) return CellResult.VISIBLE;
        return unblocked == 0 && fullRegion[cell] ? CellResult.OCCLUDED : CellResult.REFINE;
    }

    public int sampleOffset(int x){ return ((x - bounds.x) & (step-1)); }
    SampleDebug debugAt(int x, int y, TileObject ignored, SupportingFootprint footprint){
        int cell = index(x, y);
        if(cell < 0) return new SampleDebug(Float.NaN, null, null, false);
        float nearest = Float.POSITIVE_INFINITY;
        String source = null;
        TerrainSurface terrain = null;
        int winner = Integer.MAX_VALUE;
        boolean excluded = false;
        for(int ref=heads[cell]; ref != -1; ref = next[ref]){
            if(!coversPixel(ref, x, y)) continue;
            int id = candidates[ref];
            var face = occluders.get(id);
            float depth = face.coveredDepthAt(x, y);
            if(!Float.isFinite(depth)) continue;
            if(footprint != null && footprint.contains(face.terrain)) excluded = true;
            if(face.excludedBy(ignored, footprint)) continue;
            // Terrain diagnostics retain the first nearest face in traversal order.
            if(depth < nearest) terrain = face.terrain;
            if(depth < nearest || (depth == nearest && id < winner)){
                source = face.source;
                winner = id;
            }
            nearest = min(nearest, depth);
        }
        return new SampleDebug(nearest, source, terrain, excluded);
    }

    @lombok.RequiredArgsConstructor
    static final class SampleDebug {
        final float depth;
        final String source;
        final TerrainSurface terrain;
        final boolean supportingGroundExcluded;

        String terrainSummary(){
            return "terrainWinner=" + (terrain == null ? "-" : terrain)
                + " supportingGroundExcluded=" + supportingGroundExcluded;
        }
    }

    public boolean hasCoverageAt(int y){
        return step > 0 && y >= bounds.y && y < bounds.y + bounds.height
            && rowCoverage[(y - bounds.y) >>> cellShift];
    }

    public int sampleX(int x){
        return step > 0 && x >= bounds.x && x < bounds.x + bounds.width ? ((x - bounds.x) >>> cellShift) : -1;
    }

    public int sampleEndX(int x, int sampleX, int limit){
        if(bounds == null) return limit;
        if(sampleX < 0) return x < bounds.x ? min(limit, bounds.x) : limit;
        return min(limit, bounds.x + min(bounds.width, (sampleX+1) * step));
    }

    /** Extend a visible span across cells whose nearest possible face is behind this sprite row. */
    public int visibleRunEnd(int sampleX, int y, double depth, int end, int limit){
        if(step == 0 || sampleX < 0 || end >= limit || !isFinite(depth)) return end;
        int cell = ((y - bounds.y) >>> cellShift) * width + sampleX+1;
        int remaining = width - sampleX-1;
        float bias = occlusionDepthBias();
        while(remaining-- > 0 && end < limit && lower[cell++] + bias >= depth)
            end += step;
        return min(end, min(limit, bounds.x + bounds.width));
    }

    public int sampleStep(){ return step; }
    public int coveredCellCount(){ return coveredCellCount; }
    public float occlusionDepthBias(){ return max(8f, step*2f); }
    // Read by the collector's existing throttled debug logger, after preceding frames blit.
    public String drainDebugStats(){
        String result = "candidates=" + references + " uniform=" + uniformCells
            + " refinedPixels=" + refinedPixels + " candidateTests=" + candidateTests + " cutoutTexelTests=" + cutoutTexelTests;
        uniformCells = refinedPixels = candidateTests = 0;
        return result;
    }

    static Shape filledFallbackShape(Shape shape){
        // SimplePolygon's rectangle intersection tests boundary crossings only.
        // Use Java2D's filled-area semantics for both contained and crossing cells.
        return shape instanceof SimplePolygon ? new Path2D.Double(shape) : shape;
    }
    public static final class Occluder {
        TerrainSurface terrain;
        private boolean excludedBy(TileObject object, SupportingFootprint footprint){
            return belongsTo(object) || (footprint != null && footprint.contains(terrain));
        }
        float depthOffset;
        boolean excludeThirdWeightZero;
        private TextureSample texture;
        private double[] projectedUvs;
        private boolean clampTextureU;

        void cutout(TextureSample sample, double[] a, double[] b, double[] c, boolean clampU){
            texture = sample;
            clampTextureU = clampU;
            if(projectedUvs == null) projectedUvs = new double[6];
            projectedUvs[0] = a[0] / depth0;
            projectedUvs[1] = a[1] / depth0;
            projectedUvs[2] = b[0] / depth1;
            projectedUvs[3] = b[1] / depth1;
            projectedUvs[4] = c[0] / depth2;
            projectedUvs[5] = c[1] / depth2;
        }

        private boolean coversTexture(double a, double b, double c){
            double inverseDepth = a/depth0 + b/depth1 + c/depth2;
            return texture.pixel((a*projectedUvs[0] + b*projectedUvs[2] + c*projectedUvs[4]) / inverseDepth,
                (a*projectedUvs[1] + b*projectedUvs[3] + c*projectedUvs[5]) / inverseDepth, clampTextureU) != 0;
        }
        private final Shape shape;
        private final float depth;
        private final boolean triangle, vertical;
        private int x0, y0, x1, y1, x2, y2;
        private float depth0, depth1, depth2;
        private double denominator, ax, ay, bx, by;
        private boolean scanWholeRow;
        private double inverseAx, inverseBx, inverseCx;
        private int boundsX, boundsY, boundsWidth, boundsHeight;
        private String source;
        private int transmittance, tintRgb;
        private TileObject owner;

        Occluder(Shape shape, float depth, String source, int transmittance, int tintRgb, TileObject owner){
            this(shape, depth, false, source, transmittance, tintRgb, owner);
        }

        private Occluder(Shape shape, float depth, boolean vertical, String source, int transmittance, int tintRgb, TileObject owner){
            this.shape = filledFallbackShape(shape);
            this.depth = depth;
            triangle = false;
            this.vertical = vertical;
            depth0 = depth1 = depth2 = Float.NaN;
            denominator = Double.NaN;
            if(shape != null) setShapeBounds(shape.getBounds());
            setMaterial(source, transmittance, tintRgb, owner);
        }

        Occluder(){
            shape = null;
            depth = Float.NaN;
            triangle = true;
            vertical = false;
        }

        void setTriangle(int x0, int y0, float depth0, int x1, int y1, float depth1, int x2, int y2, float depth2,
            String source, int transmittance, int tintRgb, TileObject owner){
            this.x0 = x0;
            this.y0 = y0;
            this.depth0 = depth0;
            this.x1 = x1;
            this.y1 = y1;
            this.depth1 = depth1;
            this.x2 = x2;
            this.y2 = y2;
            this.depth2 = depth2;
            denominator = ((y1 - y2) * (double)(x0 - x2))
                + (x2 - x1) * (double)(y0 - y2);
            ax = (y1 - y2) / denominator;
            ay = (x2 - x1) / denominator;
            bx = (y2 - y0) / denominator;
            by = (x0 - x2) / denominator;
            int minX = min(x0, min(x1, x2)), minY = min(y0, min(y1, y2));
            int maxX = max(x0, max(x1, x2)), maxY = max(y0, max(y1, y2));
            // Keep row endpoint arithmetic inside the edge tolerance even for slivers.
            double span = max((long)maxX - minX, (long)maxY - minY);
            scanWholeRow = span <= Integer.MAX_VALUE && abs(denominator) * 4096d > span*span;
            boundsX = minX;
            boundsY = minY;
            boundsWidth = max(1, maxX - minX+1);
            boundsHeight = max(1, maxY - minY+1);
            if(scanWholeRow){
                inverseAx = ax == 0 ? 0 : 1d/ax;
                inverseBx = bx == 0 ? 0 : 1d/bx;
                double cx = -ax - bx;
                inverseCx = cx == 0 ? 0 : 1d/cx;
            }
            setMaterial(source, transmittance, tintRgb, owner);
        }

        private void setMaterial(String source, int transmittance, int tintRgb, TileObject owner){
            this.source = source;
            this.transmittance = clampTransmittance(transmittance);
            this.tintRgb = tintRgb & 0xFFFFFF;
            this.owner = owner;
        }

        void releaseTriangle(){
            owner = null;
            source = null;
            terrain = null;
            texture = null;
        }

        private void setShapeBounds(Rectangle bounds){
            boundsX = bounds.x;
            boundsY = bounds.y;
            boundsWidth = bounds.width;
            boundsHeight = bounds.height;
        }

        private boolean intersectsBounds(Rectangle clip){
            return boundsWidth > 0 && boundsHeight > 0
                && (long)boundsX + boundsWidth > clip.x && (long)clip.x + clip.width > boundsX
                && (long)boundsY + boundsHeight > clip.y && (long)clip.y + clip.height > boundsY;
        }

        static Occluder vertical(Shape shape, int baseY, float baseDepth, int topY, float topDepth, String source, TileObject owner){
            if(shape == null || shape.getBounds().isEmpty() || baseY == topY
                || !Float.isFinite(baseDepth) || !Float.isFinite(topDepth) || baseDepth <= 0 || topDepth <= 0)
                return null;

            return new Occluder(shape, baseY, baseDepth, topY, topDepth, source, owner);
        }

        private Occluder(Shape shape, int baseY, float baseDepth, int topY, float topDepth, String source, TileObject owner){
            this(shape, Float.NaN, true, source, 0,0xFFFFFF, owner);
            y0 = baseY;
            depth0 = baseDepth;
            y1 = topY;
            depth1 = topDepth;
        }

        private boolean belongsTo(TileObject object){ return object != null && owner == object; }

        private static int clampTransmittance(int value){ return max(0, min(255, value)); }

        // 0: outside, 1: uncertain/partial, 2: every integer pixel is covered.
        private int coverage(int x, int y, int w, int h){
            if(!triangle){
                if(shape == null || !shape.intersects(x, y, w, h)) return 0;
                return shape.contains(x, y, w, h) ? 2 : 1;
            }
            if(abs(denominator) <= 1.0e-6d) return 0;
            double a = ax*(x - x2) + ay*(y - y2), b = bx*(x - x2) + by*(y - y2);
            int ea = edgeCoverage(a, ax*(w-1), ay*(h-1));
            int eb = edgeCoverage(b, bx*(w-1), by*(h-1));
            int ec = edgeCoverage(1d - a - b, (-ax - bx) * (w-1), (-ay - by) * (h-1));
            return ea == 0 || eb == 0 || ec == 0 ? 0
                : excludeThirdWeightZero || texture != null ? 1 : min(ea, min(eb, ec));
        }

        private void scanSpan(int y, int left, int right, int[] starts, int[] ends, int row){
            // The third edge joins vertices 0 and 1. When it is horizontal and
            // exclusive, every pixel on that scanline is outside the triangle.
            if(y < boundsY || y >= boundsY + boundsHeight || (excludeThirdWeightZero && y == y0 && y == y1)){
                starts[row] = 1;
                ends[row] = 0;
                return;
            }
            double rowA = ay*(y - y2), rowB = by*(y - y2);
            // The next representable double expresses the strict terrain edge.
            double limitC = excludeThirdWeightZero ? nextUp(1e-6) : -1e-6;
            // Keep a full pixel of slack around each crossing, then select the
            // integer endpoints inside that interval and verify them exactly.
            double crossingA = x2 + (-1e-6 - rowA) * inverseAx;
            double crossingB = x2 + (-1e-6 - rowB) * inverseBx;
            double crossingC = x2 + (limitC - (1 - rowA - rowB)) * inverseCx;
            if(inverseAx > 0) left = max(left, (int)ceil(crossingA-1));
            if(inverseBx > 0) left = max(left, (int)ceil(crossingB-1));
            if(inverseCx > 0) left = max(left, (int)ceil(crossingC-1));
            if(inverseAx < 0) right = min(right, (int)floor(crossingA+1));
            if(inverseBx < 0) right = min(right, (int)floor(crossingB+1));
            if(inverseCx < 0) right = min(right, (int)floor(crossingC+1));
            while(left <= right && !insideRow(left, rowA, rowB, limitC)) left++;
            while(left <= right && !insideRow(right, rowA, rowB, limitC)) right--;
            starts[row] = left;
            ends[row] = right;
        }

        private boolean insideRow(int x, double rowA, double rowB, double limitC){
            double a = ax*(x - x2) + rowA, b = bx*(x - x2) + rowB;
            return a >= -1e-6 && b >= -1e-6 && 1 - a - b >= limitC;
        }

        private int coverageRow(int x, int y, int pixels, OcclusionMask debug){
            int bits = 0;
            if(pixels == 0) return 0;
            if(!triangle){
                for(int remaining=pixels; remaining != 0; remaining &= remaining-1){
                    int dx = Integer.numberOfTrailingZeros(remaining);
                    if(shape.contains(x + dx, y)) bits |= 1 << dx;
                }
                return bits;
            }
            if(scanWholeRow && texture == null && !excludeThirdWeightZero){
                double rowA = ay*(y - y2), rowB = by*(y - y2);
                int first = Integer.numberOfTrailingZeros(pixels);
                int span = 31 - Integer.numberOfLeadingZeros(pixels) - first;
                double a = ax*(x + first - x2) + rowA;
                int ea = edgeCoverage(a, ax*span, 0);
                if(ea == 0) return 0;
                double b = bx*(x + first - x2) + rowB;
                int eb = edgeCoverage(b, bx*span, 0);
                if(eb == 0) return 0;
                int ec = edgeCoverage(1d - a - b, (-ax - bx) * span, 0);
                if(ec == 0) return 0;
                if(ea == 2 && eb == 2 && ec == 2) return pixels;
            }
            return triangleCoverageRow(x, y, pixels, debug, true);
        }

        private int triangleCoverageRow(int x, int y, int pixels, OcclusionMask debug, boolean testEdges){
            double rowA = ay*(y - y2), rowB = by*(y - y2);
            int covered = 0;
            for(int remaining=pixels; remaining != 0; remaining &= remaining-1){
                int dx = Integer.numberOfTrailingZeros(remaining);
                double a = ax*(x + dx - x2) + rowA, b = bx*(x + dx - x2) + rowB;
                double c = 1d - a - b;
                if(testEdges && !(a >= -1e-6 && b >= -1e-6 && (excludeThirdWeightZero ? c > 1e-6 : c >= -1e-6)))
                    continue;
                if(texture != null){
                    if(debug != null) debug.cutoutTexelTests++;
                    if(!coversTexture(a, b, c)) continue;
                }
                covered |= 1 << dx;
            }
            return covered;
        }
        private static int edgeCoverage(double origin, double dx, double dy){
            // Leave a numerical guard around the exact point-in-triangle tolerance.
            double min = origin + min(0d, dx) + min(0d, dy), max = origin + max(0d, dx) + max(0d, dy);
            return max < -1.0001e-6d ? 0 : min >= -0.9999e-6d ? 2 : 1;
        }

        private float depthBound(int y, int height, boolean minimum){
            float unbounded = minimum ? Float.NEGATIVE_INFINITY : Float.POSITIVE_INFINITY;
            if(vertical){
                float first = verticalDepth(y), last = verticalDepth(y + height-1);
                if(!Float.isFinite(first) || !Float.isFinite(last)) return unbounded;
                return minimum ? min(first, last) : max(first, last);
            }
            if(!triangle) return Float.isFinite(depth) ? depth : unbounded;
            float min = min(depth0, min(depth1, depth2)), max = max(depth0, max(depth1, depth2));
            double margin = 3.0e-6d*((double)max - min);
            return minimum ? nextDown((float)(min + depthOffset - margin))
                : nextUp((float)(max + depthOffset + margin));
        }

        private float verticalDepth(int y){
            // Reciprocal camera depth is linear along the projected vertical anchor.
            double t = (y - y0) / (double)(y1 - y0);
            double reciprocalDepth = (1d - t) / depth0 + t/depth1;
            if(!isFinite(reciprocalDepth) || reciprocalDepth <= 0) return Float.NaN;
            return (float)(1d/reciprocalDepth);
        }
        // Every caller has already checked this face's exact coverage bit.
        private float coveredDepthAt(int canvasX, int canvasY){
            if(vertical) return verticalDepth(canvasY);
            if(!triangle) return depth;

            double a = ax*(canvasX - x2) + ay*(canvasY - y2);
            double b = bx*(canvasX - x2) + by*(canvasY - y2);
            double c = 1d - a - b;
            double reciprocal = a/depth0 + b/depth1 + c/depth2;
            double interpolated = reciprocal > 0 ? 1d/reciprocal + depthOffset : Double.NaN;
            return isFinite(interpolated) ? (float)interpolated : Float.NaN;
        }
    }
}
