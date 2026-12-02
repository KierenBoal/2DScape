package com.kierenboal.npcsnap.occlusion;

import com.kierenboal.npcsnap.rendering.TextureSample;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.Path2D;
import net.runelite.api.geometry.SimplePolygon;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import lombok.RequiredArgsConstructor;
import net.runelite.api.TileObject;

public final class BillboardOcclusionMask
{
	public enum CellResult
	{
		VISIBLE,
		OCCLUDED,
		REFINE
	}

	private int[] heads = new int[0];
	private int[] next = new int[0];
	private int[] tintHeads = new int[0];
	private int[] nextTint = new int[0];
	private int[] candidates = new int[0];
	private int[] coverageRows = new int[0];
	private int[] coverageOffsets = new int[0];
	private int[] candidateTransmittance = new int[0];
	private int[] tintReferences = new int[8];
	private float[] tintDepths = new float[8];
	private int coverageRowCount;
	private float[] candidateNear = new float[0];
	private float[] candidateFar = new float[0];
	private float[] lower = new float[0];
	private float[] upper = new float[0];
	private int[] nearestOpaqueFullReference = new int[0];
	private boolean[] active = new boolean[0];
	private boolean[] fullRegion = new boolean[0];
	private int[] partialRegionOffsets = new int[0];
	private int[] partialRegionRows = new int[0];
	private int partialRegionRowCount;
	private boolean[] rowCoverage = new boolean[0];
	private List<Occluder> occluders = Collections.emptyList();
	private BillboardOcclusionRegions regions;
	private Rectangle bounds;
	private int width;
	private int height;
	private int step;
	private int references;
	private static final int MIN_FACES_FOR_NARROW_SPANS = 512;
	private static final int MAX_PROOF_OPERATIONS_PER_LAYER = 4096;
	private static final int MAX_PROOF_OPERATIONS_PER_FRAME = 32768;
	private int proofOperationsRemaining;
	private int coveredCellCount;
	private long uniformDecisions;
	private long refinedPixels;
	private long candidateTests;
	private int cutoutTexelTests;
	int activeCells;
	long triangleCellTests;
	long boundingBoxCells;
	long stripCells;

	public void prepare(List<Occluder> occluders, BillboardOcclusionQuality quality, BillboardOcclusionRegions interest)
	{
		prepare(occluders, quality, interest, false);
	}

	public void prepare(List<Occluder> occluders, BillboardOcclusionQuality quality,
		BillboardOcclusionRegions interest, boolean debug)
	{
		prepare(occluders, quality, interest.bounds() == null ? new Rectangle() : interest.bounds(), interest, debug);
	}

	// The worker only reads projected faces and completed interest regions. Each band
	// owns its reference lists until both builds finish on this frame.
	private BillboardOcclusionMask lowerBand;
	// One mask band owns these inclusive horizontal spans for the current cell row.
	private final int[] spanLeft = new int[16], spanRight = new int[16];

	public void prepare(List<Occluder> faces, BillboardOcclusionQuality quality,
		BillboardOcclusionRegions interest, boolean debug, Executor worker)
	{
		Rectangle clip = interest.bounds();
		int step = BillboardOcclusionQuality.normalize(quality).sampleStep();
		if (worker == null || clip == null || step == 0 || faces == null || faces.size() < 256
			|| clip.height < 8 * step || (long) clip.width * clip.height < 1024L * step * step)
		{
			prepare(faces, quality, interest, debug);
			return;
		}
		int split = ((clip.height / step + 1) / 2) * step;
		Rectangle bottom = new Rectangle(clip.x, clip.y + split, clip.width, clip.height - split);
		if (lowerBand == null) lowerBand = new BillboardOcclusionMask();
		BillboardOcclusionMask band = lowerBand;
		CompletableFuture<Void> pending = CompletableFuture.runAsync(
			() -> band.prepare(faces, quality, bottom, interest, debug), worker);
		try
		{
			try
			{
				prepare(faces, quality, clip, interest, debug, split / step);
			}
			finally
			{
				pending.join();
			}
			appendBand(band, split / step);
		}
		finally
		{
			band.clearFrame();
		}
	}

	public void clearFrame()
	{
		occluders = Collections.emptyList();
		regions = null;
		bounds = null;
		step = width = height = coveredCellCount = 0;
	}

	private void appendBand(BillboardOcclusionMask band, int firstRow)
	{
		int cells = band.width * band.height;
		int start = firstRow * width;
		System.arraycopy(band.rowCoverage, 0, rowCoverage, firstRow, band.height);
		System.arraycopy(band.fullRegion, 0, fullRegion, start, cells);
		System.arraycopy(band.lower, 0, lower, start, cells);
		System.arraycopy(band.upper, 0, upper, start, cells);
		for (int i = 0; i < cells; i++)
		{
			heads[start + i] = band.heads[i] < 0 ? -1 : references + band.heads[i];
			tintHeads[start + i] = band.tintHeads[i] < 0 ? -1 : references + band.tintHeads[i];
			nearestOpaqueFullReference[start + i] = references + band.nearestOpaqueFullReference[i];
		}
		ensureReferences(references + band.references);
		System.arraycopy(band.candidates, 0, candidates, references, band.references);
		System.arraycopy(band.candidateNear, 0, candidateNear, references, band.references);
		System.arraycopy(band.candidateFar, 0, candidateFar, references, band.references);
		System.arraycopy(band.candidateTransmittance, 0, candidateTransmittance, references, band.references);
		for (int i = 0; i < band.references; i++)
		{
			next[references + i] = band.next[i] < 0 ? -1 : references + band.next[i];
			if (band.candidateTransmittance[i] > 0 && band.candidateTransmittance[i] < 255)
			{
				nextTint[references + i] = band.nextTint[i] < 0 ? -1 : references + band.nextTint[i];
			}
			int offset = band.coverageOffsets[i];
			coverageOffsets[references + i] = offset < 0 ? offset : coverageRowCount + offset;
		}
		ensureCoverageRows(coverageRowCount + band.coverageRowCount);
		System.arraycopy(band.coverageRows, 0, coverageRows, coverageRowCount, band.coverageRowCount);
		references += band.references;
		coverageRowCount += band.coverageRowCount;
		coveredCellCount += band.coveredCellCount;
		cutoutTexelTests += band.cutoutTexelTests;
		activeCells += band.activeCells;
		triangleCellTests += band.triangleCellTests;
		boundingBoxCells += band.boundingBoxCells;
		stripCells += band.stripCells;
	}

	void prepare(List<Occluder> occluders, BillboardOcclusionQuality quality, Rectangle clip,
		BillboardOcclusionRegions interest, boolean debug)
	{
		prepare(occluders, quality, clip, interest, debug, Integer.MAX_VALUE);
	}

	private void prepare(List<Occluder> occluders, BillboardOcclusionQuality quality, Rectangle clip,
		BillboardOcclusionRegions interest, boolean debug, int rowLimit)
	{
		step = BillboardOcclusionQuality.normalize(quality).sampleStep();
		bounds = clip;
		regions = interest;
		proofOperationsRemaining = MAX_PROOF_OPERATIONS_PER_FRAME;
		references = coveredCellCount = coverageRowCount = cutoutTexelTests = 0;
		activeCells = 0;
		triangleCellTests = boundingBoxCells = stripCells = 0;
		partialRegionRowCount = 0;
		this.occluders = occluders == null ? Collections.emptyList() : occluders;
		if (step == 0 || bounds.isEmpty() || this.occluders.isEmpty())
		{
			step = width = height = 0;
			this.occluders = Collections.emptyList();
			return;
		}
		// All active quality levels use power-of-two cells (4, 8, or 16 pixels).
		cellShift = Integer.numberOfTrailingZeros(step);
		width = (bounds.width + step - 1) / step;
		height = (bounds.height + step - 1) / step;
		int rows = Math.min(height, rowLimit);
		int size = width * height;
		if (heads.length < size)
		{
			heads = new int[size];
			tintHeads = new int[size];
			lower = new float[size];
			upper = new float[size];
			nearestOpaqueFullReference = new int[size];
			active = new boolean[size];
			fullRegion = new boolean[size];
			partialRegionOffsets = new int[size];
		}
		if (rowCoverage.length < height)
		{
			rowCoverage = new boolean[height];
		}
		int bandCells = width * rows;
		Arrays.fill(heads, 0, bandCells, -1);
		Arrays.fill(tintHeads, 0, bandCells, -1);
		Arrays.fill(lower, 0, bandCells, Float.POSITIVE_INFINITY);
		Arrays.fill(upper, 0, bandCells, Float.POSITIVE_INFINITY);
		Arrays.fill(active, 0, bandCells, false);
		Arrays.fill(fullRegion, 0, bandCells, false);
		Arrays.fill(partialRegionOffsets, 0, bandCells, -1);
		Arrays.fill(rowCoverage, 0, rows, false);
		// Mark each rectangle's cell span directly, rather than visiting every region per cell.
		for (Rectangle region : regions.rectangles())
		{
			int left = (region.x - bounds.x) / step;
			int right = (region.x + region.width - 1 - bounds.x) / step;
			int top = Math.max(0, (region.y - bounds.y) / step);
			int bottom = Math.min(rows - 1, Math.floorDiv(region.y + region.height - 1 - bounds.y, step));
			int firstFull = (region.x - bounds.x + step - 1) / step;
			int end = region.x + region.width - bounds.x;
			int afterFull = end == bounds.width ? width : end / step;
			for (int cy = top; cy <= bottom; cy++)
			{
				int py = bounds.y + cy * step;
				int ch = Math.min(step, bounds.y + bounds.height - py);
				Arrays.fill(active, cy * width + left, cy * width + right + 1, true);
				if (firstFull < afterFull && py >= region.y && py + ch <= region.y + region.height)
				{
					Arrays.fill(fullRegion, cy * width + firstFull, cy * width + afterFull, true);
				}
			}
		}
		if (debug)
			for (int cell = 0; cell < bandCells; cell++)
				if (active[cell]) activeCells++;
		// Small masks are cheaper with the existing cell tests for narrow faces.
		boolean reuseNarrowSpans = this.occluders.size() >= MIN_FACES_FOR_NARROW_SPANS;
		for (int id = 0; id < this.occluders.size(); id++)
		{
			Occluder o = this.occluders.get(id);
			if (o == null || !o.intersectsBounds(bounds))
			{
				continue;
			}
			int left = Math.max(0, Math.floorDiv(o.boundsX - bounds.x, step));
			int top = Math.max(0, Math.floorDiv(o.boundsY - bounds.y, step));
			int right = Math.min(width - 1, Math.floorDiv(o.boundsX + o.boundsWidth - 1 - bounds.x, step));
			int bottom = Math.min(rows - 1, Math.floorDiv(o.boundsY + o.boundsHeight - 1 - bounds.y, step));
			if (top > bottom) continue;
			// Bound a wide triangle by a strip parallel to its longest-in-Y edge.
			// At each Y the third vertex's horizontal displacement bounds the
			// whole triangle. Exact coverage still decides every candidate cell.
			boolean canScanRows = o.triangle && o.scanWholeRow && o.boundsWidth <= 65536 && o.boundsHeight <= 65536;
			boolean narrowRows = canScanRows && right - left >= 12 && bottom - top >= 3;
			boolean spanEligible = canScanRows && o.texture == null && !o.excludeThirdWeightZero;
			boolean wideSpans = spanEligible && right - left >= 3;
			boolean useSpans = spanEligible && (wideSpans || (reuseNarrowSpans && left < right));
			double slope = 0, minIntercept = 0, maxIntercept = 0;
			if (narrowRows)
			{
				int dx = o.x1 - o.x0, dy = o.y1 - o.y0;
				if (Math.abs(o.y2 - o.y0) > Math.abs(dy))
				{
					dx = o.x2 - o.x0;
					dy = o.y2 - o.y0;
				}
				if (Math.abs(o.y2 - o.y1) > Math.abs(dy))
				{
					dx = o.x2 - o.x1;
					dy = o.y2 - o.y1;
				}
				slope = (double) dx / dy;
				double i0 = o.x0 - bounds.x;
				double i1 = o.x1 - bounds.x - slope * (o.y1 - o.y0);
				double i2 = o.x2 - bounds.x - slope * (o.y2 - o.y0);
				// A barycentric weight may extend 1e-6 beyond the geometric edge.
				// The bounded input spans keep that extension below one pixel.
				minIntercept = Math.min(i0, Math.min(i1, i2)) - 1;
				maxIntercept = Math.max(i0, Math.max(i1, i2)) + 1;
			}
			float near = o.vertical ? 0 : o.minimumDepth(0, 1);
			float far = o.vertical ? 0 : o.maximumDepth(0, 1);
			// Depth varies most across long grazing triangles. Bound reciprocal depth
			// over each cell so samples wholly behind or in front need no pixel-depth tests.
			boolean boundDepth = narrowRows && o.depth0 > 0 && o.depth1 > 0 && o.depth2 > 0;
			double dxDepth = 0, dyDepth = 0, originDepth = 0;
			if (boundDepth)
			{
				originDepth = 1d / o.depth2;
				double da = 1d / o.depth0 - originDepth, db = 1d / o.depth1 - originDepth;
				dxDepth = o.ax * da + o.bx * db;
				dyDepth = o.ay * da + o.by * db;
			}
			for (int cy = top; cy <= bottom; cy++)
			{
				int py = bounds.y + cy * step;
				int ch = Math.min(step, bounds.y + bounds.height - py);
				if (o.vertical)
				{
					near = o.minimumDepth(py, ch);
					far = o.maximumDepth(py, ch);
				}
				int rowLeft = left, rowRight = right;
				if (narrowRows)
				{
					double first = slope * (py - o.y0);
					double last = first + slope * (ch - 1);
					rowLeft = Math.max(left, (int) Math.floor((minIntercept + Math.min(first, last)) / step));
					rowRight = Math.min(right, (int) Math.floor((maxIntercept + Math.max(first, last)) / step));
				}
				if (debug && o.triangle) boundingBoxCells += right - left + 1;
				int spanStart = 0, spanEnd = 0;
				if (useSpans)
				{
					spanStart = Math.max(o.boundsX, bounds.x + rowLeft * step);
					spanEnd = Math.min(o.boundsX + o.boundsWidth - 1,
						Math.min(bounds.x + bounds.width, bounds.x + (rowRight + 1) * step) - 1);
				}
				int fullLeft = bounds.x, fullRight = bounds.x + bounds.width - 1;
				int scannedRows = 0;
				if (wideSpans)
				{
					int leftmost = Integer.MAX_VALUE, rightmost = Integer.MIN_VALUE;
					for (int row = 0; row < ch; row++)
					{
						o.scanSpan(py + row, spanStart, spanEnd, spanLeft, spanRight, row);
						fullLeft = Math.max(fullLeft, spanLeft[row]);
						fullRight = Math.min(fullRight, spanRight[row]);
						if (spanLeft[row] <= spanRight[row])
						{
							leftmost = Math.min(leftmost, spanLeft[row]);
							rightmost = Math.max(rightmost, spanRight[row]);
						}
					}
					if (leftmost > rightmost) continue;
					rowLeft = (leftmost - bounds.x) >>> cellShift;
					rowRight = (rightmost - bounds.x) >>> cellShift;
					scannedRows = (1 << ch) - 1;
				}
				if (debug && o.triangle)
				{
					stripCells += Math.max(0, rowRight - rowLeft + 1);
				}
				for (int cx = rowLeft; cx <= rowRight; cx++)
				{
					int cell = cy * width + cx;
					if (!active[cell])
					{
						continue;
					}
					int px = bounds.x + cx * step;
					int cw = Math.min(step, bounds.x + bounds.width - px);
					if (debug && o.triangle) triangleCellTests++;
					// Exact scanline endpoints already determine both full and partial cells.
					int coverage = wideSpans ? (px >= fullLeft && px + cw - 1 <= fullRight ? 2 : 1)
						: o.coverage(px, py, cw, ch);
					if (coverage == 0)
					{
						continue;
					}
					ensureReferences(references + 1);
					// Coverage bits retain crisp edges without repeating triangle membership
					// calculations for each overlapping billboard.
					if (coverage == 2)
					{
						// Negative offsets encode a constant full row, without allocating row data.
						coverageOffsets[references] = -((1 << cw) - 1);
					}
					else
					{
						ensureCoverageRows(coverageRowCount + ch);
						coverageOffsets[references] = coverageRowCount;
						int any = 0;
						int all = (1 << cw) - 1;
						int startX = Math.max(0, o.boundsX - px);
						int endX = Math.min(cw, o.boundsX + o.boundsWidth - px);
						int faceColumns = ((1 << endX) - 1) & (-1 << startX);
						int interestOffset = fullRegion[cell] ? -1 : partialRegionOffset(cell, px, py, cw, ch);
						for (int row = 0; row < ch; row++)
						{
							int y = py + row;
							int pixels = 0;
							if (y >= o.boundsY && y < o.boundsY + o.boundsHeight)
							{
								pixels = faceColumns;
								if (interestOffset >= 0)
								{
									pixels &= partialRegionRows[interestOffset + row];
								}
							}
							int bits;
							if (pixels == 0)
							{
								bits = 0;
							}
							else if (useSpans)
							{
								int rowBit = 1 << row;
								if ((scannedRows & rowBit) == 0)
								{
									o.scanSpan(y, spanStart, spanEnd, spanLeft, spanRight, row);
									scannedRows |= rowBit;
								}
								int first = Math.max(0, spanLeft[row] - px);
								int after = Math.min(cw, spanRight[row] - px + 1);
								bits = first >= after ? 0 : pixels & ((1 << after) - 1) & (-1 << first);
							}
							else bits = o.coverageRow(px, y, pixels, debug ? this : null);
							coverageRows[coverageRowCount++] = bits;
							any |= bits;
							all &= bits;
						}
						if (any == 0)
						{
							coverageRowCount -= ch;
							continue;
						}
						if (all == (1 << cw) - 1)
						{
							coverageRowCount -= ch;
							coverageOffsets[references] = -all;
							coverage = 2;
						}
					}
					if (heads[cell] == -1)
					{
						coveredCellCount++;
						rowCoverage[cy] = true;
					}
					int reference = references++;
					float cellNear = near, cellFar = far;
					if (boundDepth)
					{
						double reciprocal = originDepth + dxDepth * (px - o.x2) + dyDepth * (py - o.y2);
						double deltaX = dxDepth * (cw - 1), deltaY = dyDepth * (ch - 1);
						double min = reciprocal + Math.min(0, deltaX) + Math.min(0, deltaY) - 1e-9;
						double max = reciprocal + Math.max(0, deltaX) + Math.max(0, deltaY) + 1e-9;
						if (min > 0 && max > 0)
						{
							cellNear = Math.max(near, Math.nextDown((float) (1d / max + o.depthOffset)));
							cellFar = Math.min(far, Math.nextUp((float) (1d / min + o.depthOffset)));
						}
					}
					candidateNear[reference] = cellNear;
					candidateFar[reference] = cellFar;
					candidates[reference] = id;
					candidateTransmittance[reference] = o.transmittance;
					next[reference] = heads[cell];
					heads[cell] = reference;
					if (o.transmittance > 0 && o.transmittance < 255)
					{
						nextTint[reference] = tintHeads[cell];
						tintHeads[cell] = reference;
					}
					lower[cell] = Math.min(lower[cell], cellNear);
					if (coverage == 2 && candidateTransmittance[reference] == 0 && cellFar < upper[cell])
					{
						upper[cell] = cellFar;
						nearestOpaqueFullReference[cell] = reference;
					}
				}
			}
		}

	}

	private int partialRegionOffset(int cell, int x, int y, int w, int h)
	{
		int offset = partialRegionOffsets[cell];
		if (offset < 0)
		{
			offset = partialRegionOffsets[cell] = partialRegionRowCount;
			partialRegionRowCount += h;
			if (partialRegionRows.length < partialRegionRowCount)
			{
				partialRegionRows = Arrays.copyOf(partialRegionRows,
					Math.max(partialRegionRowCount, Math.max(256, partialRegionRows.length * 2)));
			}
			for (int row = 0; row < h; row++)
			{
				partialRegionRows[offset + row] = regions.rowBits(x, y + row, w);
			}
		}
		return offset;
	}

	private void ensureReferences(int required)
	{
		if (required <= next.length) return;
		int capacity = Math.max(required, Math.max(256, next.length + next.length / 2));
		next = Arrays.copyOf(next, capacity);
		candidates = Arrays.copyOf(candidates, capacity);
		candidateNear = Arrays.copyOf(candidateNear, capacity);
		candidateFar = Arrays.copyOf(candidateFar, capacity);
		coverageOffsets = Arrays.copyOf(coverageOffsets, capacity);
		candidateTransmittance = Arrays.copyOf(candidateTransmittance, capacity);
		nextTint = Arrays.copyOf(nextTint, capacity);
	}

	private void ensureCoverageRows(int required)
	{
		if (required > coverageRows.length)
			coverageRows = Arrays.copyOf(coverageRows, Math.max(required, Math.max(256, coverageRows.length * 2)));
	}

	public boolean mightFullyCover(Rectangle region)
	{
		if (coveredCellCount == 0 || proofOperationsRemaining == 0 || region.isEmpty() || !bounds.contains(region))
		{
			return false;
		}
		int firstColumn = (region.x - bounds.x) / step;
		int lastColumn = (region.x + region.width - 1 - bounds.x) / step;
		int firstRow = (region.y - bounds.y) / step * width;
		int lastRow = (region.y + region.height - 1 - bounds.y) / step * width;
		return heads[firstRow + firstColumn] != -1 && heads[firstRow + lastColumn] != -1
			&& heads[lastRow + firstColumn] != -1 && heads[lastRow + lastColumn] != -1;
	}

	/**
	 * Prove that every pixel in the rectangle has an opaque surface in front of
	 * even the nearest point on the sprite. Combine row bits at triangle seams
	 * without walking sprite pixels or refining silhouette edges.
	 */
	public boolean fullyCovers(Rectangle region, double nearestDepth, TileObject ignored, SupportingFootprint ground)
	{
		if (coveredCellCount == 0 || proofOperationsRemaining == 0 || region.isEmpty()
			|| !Double.isFinite(nearestDepth) || !bounds.contains(region))
		{
			return false;
		}
		int layerBudget = Math.min(MAX_PROOF_OPERATIONS_PER_LAYER, proofOperationsRemaining);
		int remaining = layerBudget;
		int left = (region.x - bounds.x) / step;
		int right = (region.x + region.width - 1 - bounds.x) / step;
		int top = (region.y - bounds.y) / step;
		int bottom = (region.y + region.height - 1 - bounds.y) / step;
		try
		{
			for (int cy = top; cy <= bottom; cy++)
			{
				int baseY = bounds.y + cy * step;
				int startRow = Math.max(0, region.y - baseY);
				int endRow = Math.min(step, region.y + region.height - baseY);
				for (int cx = left; cx <= right; cx++)
				{
					if (remaining == 0) return false;
					remaining--;
					int cell = cy * width + cx;
					if (heads[cell] == -1 || lower[cell] + depthBias() >= nearestDepth) return false;
					boolean solid = upper[cell] + depthBias() < nearestDepth
						&& !occluders.get(candidates[nearestOpaqueFullReference[cell]]).excludedBy(ignored, ground);
					if (fullRegion[cell] && solid) continue;
					int baseX = bounds.x + cx * step;
					int first = Math.max(0, region.x - baseX);
					int end = Math.min(step, region.x + region.width - baseX);
					int wanted = ((1 << end) - 1) & (-1 << first);
					for (int row = startRow; row < endRow; row++)
					{
						// Border cells can prove coverage for a sprite without covering
						// the entire cell. Every requested bit must be inside the mask.
						if (!fullRegion[cell])
						{
							if (remaining == 0) return false;
							remaining--;
							int interest = regions.rowBits(baseX + first, baseY + row, end - first);
							if ((interest << first) != wanted) return false;
							if (solid) continue;
						}
						int missing = wanted;
						for (int ref = heads[cell]; ref != -1 && missing != 0; ref = next[ref])
						{
							if (remaining == 0) return false;
							remaining--;
							if (candidateTransmittance[ref] == 0 && candidateFar[ref] + depthBias() < nearestDepth
								&& !occluders.get(candidates[ref]).excludedBy(ignored, ground))
							{
								missing &= ~coverageBits(ref, row);
							}
						}
						if (missing != 0) return false;
					}
				}
			}
			return true;
		}
		finally
		{
			proofOperationsRemaining -= layerBudget - remaining;
		}
	}

	private int cellShift;

	private int index(int x, int y)
	{
		if (step == 0 || !bounds.contains(x, y))
		{
			return -1;
		}
		int cell = ((y - bounds.y) >>> cellShift) * width + ((x - bounds.x) >>> cellShift);
		return fullRegion[cell] || regions.contains(x, y) ? cell : -1;
	}

	public boolean opaqueCell(int sampleX, int y, double nearest, TileObject ignored, SupportingFootprint ground)
	{
		if (sampleX < 0 || sampleX >= width || y < bounds.y || y >= bounds.y + bounds.height) return false;
		int cell = ((y - bounds.y) >>> cellShift) * width + sampleX;
		return fullRegion[cell] && upper[cell] + depthBias() < nearest
			&& !occluders.get(candidates[nearestOpaqueFullReference[cell]]).excludedBy(ignored, ground);
	}

	public CellResult classifySample(int sampleX, int y, double depth, TileObject ignoredTileObject, SupportingFootprint supportingGround)
	{
		if (step == 0 || !Double.isFinite(depth) || sampleX < 0 || sampleX >= width
			|| y < bounds.y || y >= bounds.y + bounds.height)
		{
			return CellResult.VISIBLE;
		}
		int cell = ((y - bounds.y) >>> cellShift) * width + sampleX;
		CellResult result = CellResult.REFINE;
		if (heads[cell] == -1 || lower[cell] + depthBias() >= depth)
		{
			result = CellResult.VISIBLE;
		}
		else if (fullRegion[cell] && upper[cell] + depthBias() < depth
			&& !occluders.get(candidates[nearestOpaqueFullReference[cell]]).excludedBy(ignoredTileObject, supportingGround))
		{
			result = CellResult.OCCLUDED;
		}
		if (result != CellResult.REFINE)
		{
			uniformDecisions++;
		}
		return result;
	}

	private int coverageBits(int ref, int row)
	{
		int offset = coverageOffsets[ref];
		return offset < 0 ? -offset : coverageRows[offset + row];
	}

	private boolean coversPixel(int reference, int x, int y)
	{
		return (coverageBits(reference, ((y - bounds.y) & (step - 1))) & (1 << (((x - bounds.x) & (step - 1))))) != 0;
	}

	/**
	 * Returns the amount of the billboard pixel which remains visible after all
	 * closer world geometry. 255 is fully visible and 0 is fully occluded.
	 */
	public int transmittanceAt(int x, int y, double depth, TileObject ignoredTileObject, SupportingFootprint supportingGround)
	{
		int cell = index(x, y);
		if (cell < 0 || !Double.isFinite(depth) || lower[cell] + depthBias() >= depth)
		{
			return 255;
		}
		refinedPixels++;
		int localX = ((x - bounds.x) & (step - 1));
		int localY = ((y - bounds.y) & (step - 1));
		int bit = 1 << localX;
		int transmittance = 255;
		for (int ref = heads[cell]; ref != -1; ref = next[ref])
		{
			candidateTests++;
			if (candidateNear[ref] + depthBias() >= depth || (coverageBits(ref, localY) & bit) == 0)
			{
				continue;
			}
			Occluder occluder = occluders.get(candidates[ref]);
			if (occluder.excludedBy(ignoredTileObject, supportingGround)) continue;
			if (candidateFar[ref] + depthBias() >= depth)
			{
				float value = occluder.coveredDepthAt(x, y);
				if (!Float.isFinite(value) || value + depthBias() >= depth)
				{
					continue;
				}
			}
			transmittance = multiplyTransmittance(transmittance, candidateTransmittance[ref]);
			if (transmittance == 0)
			{
				return 0;
			}
		}
		return transmittance;
	}

	/**
	 * Applies closer translucent face colours from farthest to nearest,
	 * preserving the billboard's original alpha rather than making it ghostly.
	 */
	public int tintTransmittedPixel(int x, int y, double depth, int pixel, int transmittance,
		TileObject ignored, SupportingFootprint ground)
	{
		// The transmittance query already proved that a translucent face covers this pixel.
		int ref = tintHeads[index(x, y)];
		if (ref >= 0 && nextTint[ref] == -1)
			return blendTint(pixel, occluders.get(candidates[ref]).tintRgb, transmittance);
		return tintPixel(x, y, depth, pixel, ignored, ground);
	}

	public int tintPixel(int x, int y, double depth, int pixel, TileObject ignoredTileObject, SupportingFootprint supportingGround)
	{
		int cell = index(x, y);
		if (cell < 0 || !Double.isFinite(depth))
		{
			return pixel;
		}
		int localX = ((x - bounds.x) & (step - 1));
		int localY = ((y - bounds.y) & (step - 1));
		int bit = 1 << localX;
		int count = 0;
		float bias = depthBias();
		for (int ref = tintHeads[cell]; ref != -1; ref = nextTint[ref])
		{
			if (candidateNear[ref] + bias >= depth || (coverageBits(ref, localY) & bit) == 0)
			{
				continue;
			}
			Occluder occluder = occluders.get(candidates[ref]);
			if (occluder.excludedBy(ignoredTileObject, supportingGround))
			{
				continue;
			}
			// Exact depth is needed for layer ordering even when the whole face is known to be in front.
			float value = occluder.coveredDepthAt(x, y);
			if (!Float.isFinite(value) || value + bias >= depth)
			{
				continue;
			}
			if (count == tintReferences.length)
			{
				tintReferences = Arrays.copyOf(tintReferences, count * 2);
				tintDepths = Arrays.copyOf(tintDepths, count * 2);
			}
			// Small per-cell lists favour insertion sorting without per-pixel allocations.
			// Equal depths retain the original occluder order, not linked-list order.
			int position = count;
			while (position > 0 && (tintDepths[position - 1] < value
				|| (tintDepths[position - 1] == value
					&& candidates[tintReferences[position - 1]] > candidates[ref])))
			{
				tintReferences[position] = tintReferences[position - 1];
				tintDepths[position] = tintDepths[position - 1];
				position--;
			}
			tintReferences[position] = ref;
			tintDepths[position] = value;
			count++;
		}
		for (int i = 0; i < count; i++)
		{
			int ref = tintReferences[i];
			pixel = blendTint(pixel, occluders.get(candidates[ref]).tintRgb, candidateTransmittance[ref]);
		}
		return pixel;
	}

	private static int blendTint(int pixel, int tintRgb, int transmittance)
	{
		int foregroundOpacity = 255 - transmittance;
		int red = blendChannel((pixel >>> 16) & 0xFF, (tintRgb >>> 16) & 0xFF, transmittance, foregroundOpacity);
		int green = blendChannel((pixel >>> 8) & 0xFF, (tintRgb >>> 8) & 0xFF, transmittance, foregroundOpacity);
		int blue = blendChannel(pixel & 0xFF, tintRgb & 0xFF, transmittance, foregroundOpacity);
		return (pixel & 0xFF000000) | (red << 16) | (green << 8) | blue;
	}

	private static int blendChannel(int source, int tint, int transmittance, int foregroundOpacity)
	{
		return (source * transmittance + tint * foregroundOpacity + 127) / 255;
	}

	private static int multiplyTransmittance(int left, int right)
	{
		return (left * right + 127) / 255;
	}

	/** Fills the row and identifies wholly visible or hidden spans for the compositor. */
	public CellResult refinedSampleTransmittance(int sampleX, int y, double depth, int[] output, TileObject ignoredTileObject, SupportingFootprint supportingGround)
	{
		if (output == null || output.length < step)
		{
			throw new IllegalArgumentException("Output must fit one occlusion sample row");
		}
		Arrays.fill(output, 0, step, 255);
		if (step == 0 || sampleX < 0 || sampleX >= width || !Double.isFinite(depth)
			|| y < bounds.y || y >= bounds.y + bounds.height)
		{
			return CellResult.VISIBLE;
		}

		int cell = ((y - bounds.y) >>> cellShift) * width + sampleX;
		int localY = ((y - bounds.y) & (step - 1));
		int x = bounds.x + sampleX * step;
		int rowWidth = Math.min(step, bounds.x + bounds.width - x);
		int unblocked = fullRegion[cell] ? (1 << rowWidth) - 1 : regions.rowBits(x, y, rowWidth);
		boolean anyOcclusion = false;
		float bias = depthBias();
		for (int ref = heads[cell]; ref != -1 && unblocked != 0; ref = next[ref])
		{
			candidateTests++;
			if (candidateNear[ref] + bias >= depth) continue;
			int covered = coverageBits(ref, localY) & unblocked;
			if (covered == 0) continue;
			Occluder o = occluders.get(candidates[ref]);
			if (o.excludedBy(ignoredTileObject, supportingGround)) continue;
			boolean inFront = candidateFar[ref] + bias < depth;
			if (!inFront && o.vertical)
			{
				// Every covered column of a vertical occluder has the same depth on this row.
				float value = o.verticalDepth(y);
				if (!Float.isFinite(value) || value + bias >= depth) continue;
				inFront = true;
			}
			for (; covered != 0; covered &= covered - 1)
			{
				int offset = Integer.numberOfTrailingZeros(covered);
				refinedPixels++;
				if (!inFront)
				{
					float value = o.coveredDepthAt(x + offset, y);
					if (!Float.isFinite(value) || value + bias >= depth) continue;
				}
				anyOcclusion = true;
				output[offset] = multiplyTransmittance(output[offset], candidateTransmittance[ref]);
				if (output[offset] == 0) unblocked &= ~(1 << offset);
			}
		}
		if (!anyOcclusion) return CellResult.VISIBLE;
		return unblocked == 0 && fullRegion[cell] ? CellResult.OCCLUDED : CellResult.REFINE;
	}

	public int sampleOffset(int x)
	{
		return ((x - bounds.x) & (step - 1));
	}
	SampleDebug debugAt(int x, int y, TileObject ignored, SupportingFootprint footprint)
	{
		int cell = index(x, y);
		if (cell < 0)
		{
			return new SampleDebug(Float.NaN, null, null, false);
		}
		float nearest = Float.POSITIVE_INFINITY;
		String source = null;
		TerrainSurface terrain = null;
		int winner = Integer.MAX_VALUE;
		boolean excluded = false;
		for (int ref = heads[cell]; ref != -1; ref = next[ref])
		{
			if (!coversPixel(ref, x, y)) continue;
			int id = candidates[ref];
			Occluder face = occluders.get(id);
			float depth = face.coveredDepthAt(x, y);
			if (!Float.isFinite(depth)) continue;
			if (footprint != null && footprint.contains(face.terrain))
			{
				excluded = true;
			}
			if (face.excludedBy(ignored, footprint)) continue;
			// Terrain diagnostics retain the first nearest face in traversal order.
			if (depth < nearest)
			{
				terrain = face.terrain;
			}
			if (depth < nearest || (depth == nearest && id < winner))
			{
				source = face.source;
				winner = id;
			}
			nearest = Math.min(nearest, depth);
		}
		return new SampleDebug(nearest, source, terrain, excluded);
	}

	@RequiredArgsConstructor
	static final class SampleDebug
	{
		final float depth;
		final String source;
		final TerrainSurface terrain;
		final boolean supportingGroundExcluded;

		String terrainSummary()
		{
			return "terrainWinner=" + (terrain == null ? "-" : terrain)
				+ " supportingGroundExcluded=" + supportingGroundExcluded;
		}
	}

	public boolean hasCoverageAt(int y)
	{
		return step > 0 && y >= bounds.y && y < bounds.y + bounds.height
			&& rowCoverage[(y - bounds.y) >>> cellShift];
	}

	public int sampleX(int x)
	{
		return step > 0 && x >= bounds.x && x < bounds.x + bounds.width ? ((x - bounds.x) >>> cellShift) : -1;
	}

	public int sampleEndX(int x, int sampleX, int limit)
	{
		if (bounds == null) return limit;
		if (sampleX < 0)
		{
			return x < bounds.x ? Math.min(limit, bounds.x) : limit;
		}
		return Math.min(limit, bounds.x + Math.min(bounds.width, (sampleX + 1) * step));
	}

	/** Extend a visible span across cells whose nearest possible face is behind this sprite row. */
	public int visibleRunEnd(int sampleX, int y, double depth, int end, int limit)
	{
		if (step == 0 || sampleX < 0 || end >= limit || !Double.isFinite(depth)) return end;
		int cell = ((y - bounds.y) >>> cellShift) * width + sampleX + 1;
		int remaining = width - sampleX - 1;
		float bias = depthBias();
		while (remaining-- > 0 && end < limit && lower[cell++] + bias >= depth)
			end += step;
		return Math.min(end, Math.min(limit, bounds.x + bounds.width));
	}

	public int sampleStep()
	{
		return step;
	}
	public int coveredCellCount()
	{
		return coveredCellCount;
	}
	private float depthBias()
	{
		return Math.max(8f, step * 2f);
	}
	public float occlusionDepthBias()
	{
		return depthBias();
	}

	// Read by the collector's existing throttled debug logger, after preceding frames blit.
	public String drainDebugStats()
	{
		String result = "candidates=" + references + " uniform=" + uniformDecisions
			+ " refinedPixels=" + refinedPixels + " candidateTests=" + candidateTests + " cutoutTexelTests=" + cutoutTexelTests;
		uniformDecisions = refinedPixels = candidateTests = 0;
		return result;
	}

	static Shape filledFallbackShape(Shape shape)
	{
		// SimplePolygon's rectangle intersection tests boundary crossings only.
		// Use Java2D's filled-area semantics for both contained and crossing cells.
		return shape instanceof SimplePolygon ? new Path2D.Double(shape) : shape;
	}
	public static final class Occluder
	{
		TerrainSurface terrain;
		private boolean excludedBy(TileObject object, SupportingFootprint footprint)
		{
			return belongsTo(object) || (footprint != null && footprint.contains(terrain));
		}
		float depthOffset;
		boolean excludeThirdWeightZero;
		private TextureSample texture;
		private double[] uvOverDepth;
		private boolean clampTextureU;

		void cutout(TextureSample sample, double[] a, double[] b, double[] c, boolean clampU)
		{
			texture = sample;
			clampTextureU = clampU;
			if (uvOverDepth == null) uvOverDepth = new double[6];
			uvOverDepth[0] = a[0] / depth0;
			uvOverDepth[1] = a[1] / depth0;
			uvOverDepth[2] = b[0] / depth1;
			uvOverDepth[3] = b[1] / depth1;
			uvOverDepth[4] = c[0] / depth2;
			uvOverDepth[5] = c[1] / depth2;
		}

		private boolean coversTexture(double a, double b, double c)
		{
			double inverseDepth = a / depth0 + b / depth1 + c / depth2;
			return texture.pixel((a * uvOverDepth[0] + b * uvOverDepth[2] + c * uvOverDepth[4]) / inverseDepth,
				(a * uvOverDepth[1] + b * uvOverDepth[3] + c * uvOverDepth[5]) / inverseDepth, clampTextureU) != 0;
		}
		private final Shape shape;
		private final float depth;
		private final boolean triangle;
		private final boolean vertical;
		private int x0, y0, x1, y1, x2, y2;
		private float depth0, depth1, depth2;
		private double barycentricDenominator, ax, ay, bx, by;
		private boolean scanWholeRow;
		private double inverseAx, inverseBx, inverseCx;
		private int boundsX, boundsY, boundsWidth, boundsHeight;
		private String source;
		private int transmittance, tintRgb;
		private TileObject owner;

		Occluder(Shape shape, float depth, String source, int transmittance, int tintRgb, TileObject owner)
		{
			this.shape = filledFallbackShape(shape);
			this.depth = depth;
			triangle = false;
			vertical = false;
			x0 = 0;
			y0 = 0;
			depth0 = Float.NaN;
			x1 = 0;
			y1 = 0;
			depth1 = Float.NaN;
			x2 = 0;
			y2 = 0;
			depth2 = Float.NaN;
			barycentricDenominator = Double.NaN;
			ax = ay = bx = by = 0d;
			scanWholeRow = false;
			if (shape != null) setShapeBounds(shape.getBounds());
			this.source = source;
			this.transmittance = clampTransmittance(transmittance);
			this.tintRgb = tintRgb & 0xFFFFFF;
			this.owner = owner;
		}

		static Occluder triangle(int x0, int y0, float depth0, int x1, int y1, float depth1, int x2, int y2, float depth2,
			String source, int transmittance, int tintRgb, TileObject owner)
		{
			if (!Float.isFinite(depth0) || !Float.isFinite(depth1) || !Float.isFinite(depth2))
			{
				return null;
			}

			Occluder occluder = new Occluder();
			occluder.setTriangle(x0, y0, depth0, x1, y1, depth1, x2, y2, depth2, source, transmittance, tintRgb, owner);
			return occluder;
		}

		Occluder()
		{
			shape = null;
			depth = Float.NaN;
			triangle = true;
			vertical = false;
		}

		void setTriangle(int x0, int y0, float depth0, int x1, int y1, float depth1, int x2, int y2, float depth2,
			String source, int transmittance, int tintRgb, TileObject owner)
		{
			this.x0 = x0;
			this.y0 = y0;
			this.depth0 = depth0;
			this.x1 = x1;
			this.y1 = y1;
			this.depth1 = depth1;
			this.x2 = x2;
			this.y2 = y2;
			this.depth2 = depth2;
			barycentricDenominator = ((y1 - y2) * (double) (x0 - x2))
				+ ((x2 - x1) * (double) (y0 - y2));
			ax = (y1 - y2) / barycentricDenominator;
			ay = (x2 - x1) / barycentricDenominator;
			bx = (y2 - y0) / barycentricDenominator;
			by = (x0 - x2) / barycentricDenominator;
			int minX = Math.min(x0, Math.min(x1, x2));
			int minY = Math.min(y0, Math.min(y1, y2));
			int maxX = Math.max(x0, Math.max(x1, x2));
			int maxY = Math.max(y0, Math.max(y1, y2));
			// Keep row endpoint arithmetic inside the edge tolerance even for slivers.
			double span = Math.max((long) maxX - minX, (long) maxY - minY);
			scanWholeRow = span <= Integer.MAX_VALUE && Math.abs(barycentricDenominator) * 4096d > span * span;
			boundsX = minX;
			boundsY = minY;
			boundsWidth = Math.max(1, maxX - minX + 1);
			boundsHeight = Math.max(1, maxY - minY + 1);
			if (scanWholeRow)
			{
				inverseAx = ax == 0 ? 0 : 1d / ax;
				inverseBx = bx == 0 ? 0 : 1d / bx;
				double cx = -ax - bx;
				inverseCx = cx == 0 ? 0 : 1d / cx;
			}
			this.source = source;
			this.transmittance = clampTransmittance(transmittance);
			this.tintRgb = tintRgb & 0xFFFFFF;
			this.owner = owner;
		}

		void releaseTriangle()
		{
			owner = null;
			source = null;
			terrain = null;
			texture = null;
		}

		private void setShapeBounds(Rectangle bounds)
		{
			boundsX = bounds.x;
			boundsY = bounds.y;
			boundsWidth = bounds.width;
			boundsHeight = bounds.height;
		}

		private boolean intersectsBounds(Rectangle clip)
		{
			return boundsWidth > 0 && boundsHeight > 0
				&& (long) boundsX + boundsWidth > clip.x && (long) clip.x + clip.width > boundsX
				&& (long) boundsY + boundsHeight > clip.y && (long) clip.y + clip.height > boundsY;
		}

		static Occluder vertical(Shape shape, int baseY, float baseDepth, int topY, float topDepth, String source)
		{
			return vertical(shape, baseY, baseDepth, topY, topDepth, source, null);
		}

		static Occluder vertical(Shape shape, int baseY, float baseDepth, int topY, float topDepth, String source, TileObject owner)
		{
			if (shape == null || shape.getBounds().isEmpty() || baseY == topY
				|| !Float.isFinite(baseDepth) || !Float.isFinite(topDepth) || baseDepth <= 0.0f || topDepth <= 0.0f)
			{
				return null;
			}

			return new Occluder(shape, baseY, baseDepth, topY, topDepth, source, owner);
		}

		private Occluder(Shape shape, int baseY, float baseDepth, int topY, float topDepth, String source, TileObject owner)
		{
			this.shape = filledFallbackShape(shape);
			depth = Float.NaN;
			triangle = false;
			vertical = true;
			x0 = 0;
			y0 = baseY;
			depth0 = baseDepth;
			x1 = 0;
			y1 = topY;
			depth1 = topDepth;
			x2 = 0;
			y2 = 0;
			depth2 = Float.NaN;
			barycentricDenominator = Double.NaN;
			ax = ay = bx = by = 0d;
			scanWholeRow = false;
			setShapeBounds(shape.getBounds());
			this.source = source;
			this.transmittance = 0;
			this.tintRgb = 0xFFFFFF;
			this.owner = owner;
		}

		private boolean belongsTo(TileObject tileObject)
		{
			return tileObject != null && owner == tileObject;
		}

		private static int clampTransmittance(int value)
		{
			return Math.max(0, Math.min(255, value));
		}

		// 0: outside, 1: uncertain/partial, 2: every integer pixel is covered.
		private int coverage(int x, int y, int w, int h)
		{
			if (!triangle)
			{
				if (shape == null || !shape.intersects(x, y, w, h))
				{
					return 0;
				}
				return shape.contains(x, y, w, h) ? 2 : 1;
			}
			if (Math.abs(barycentricDenominator) <= 1.0e-6d)
			{
				return 0;
			}
			double a = ax * (x - x2) + ay * (y - y2);
			double b = bx * (x - x2) + by * (y - y2);
			int ea = edgeCoverage(a, ax * (w - 1), ay * (h - 1));
			int eb = edgeCoverage(b, bx * (w - 1), by * (h - 1));
			int ec = edgeCoverage(1d - a - b, (-ax - bx) * (w - 1), (-ay - by) * (h - 1));
			return ea == 0 || eb == 0 || ec == 0 ? 0
				: excludeThirdWeightZero || texture != null ? 1 : Math.min(ea, Math.min(eb, ec));
		}

		private void scanSpan(int y, int left, int right, int[] starts, int[] ends, int row)
		{
			if (y < boundsY || y >= boundsY + boundsHeight)
			{
				starts[row] = 1;
				ends[row] = 0;
				return;
			}
			double rowA = ay * (y - y2), rowB = by * (y - y2);
			// Each barycentric inequality cuts the scanline at most once. Round
			// outwards, then test endpoints using the rasterizer's exact arithmetic.
			double crossingA = x2 + (-1e-6 - rowA) * inverseAx;
			double crossingB = x2 + (-1e-6 - rowB) * inverseBx;
			double crossingC = x2 + (-1e-6 - (1 - rowA - rowB)) * inverseCx;
			if (inverseAx > 0) left = Math.max(left, (int) Math.floor(crossingA - 1));
			if (inverseBx > 0) left = Math.max(left, (int) Math.floor(crossingB - 1));
			if (inverseCx > 0) left = Math.max(left, (int) Math.floor(crossingC - 1));
			if (inverseAx < 0) right = Math.min(right, (int) Math.ceil(crossingA + 1));
			if (inverseBx < 0) right = Math.min(right, (int) Math.ceil(crossingB + 1));
			if (inverseCx < 0) right = Math.min(right, (int) Math.ceil(crossingC + 1));
			while (left <= right && !insideRow(left, rowA, rowB)) left++;
			while (left <= right && !insideRow(right, rowA, rowB)) right--;
			starts[row] = left;
			ends[row] = right;
		}

		private boolean insideRow(int x, double rowA, double rowB)
		{
			double a = ax * (x - x2) + rowA, b = bx * (x - x2) + rowB;
			return a >= -1e-6 && b >= -1e-6 && 1 - a - b >= -1e-6;
		}

		private int coverageRow(int x, int y, int pixels, BillboardOcclusionMask debug)
		{
			int bits = 0;
			if (pixels == 0) return 0;
			if (!triangle)
			{
				for (int remaining = pixels; remaining != 0; remaining &= remaining - 1)
				{
					int dx = Integer.numberOfTrailingZeros(remaining);
					if (shape.contains(x + dx, y)) bits |= 1 << dx;
				}
				return bits;
			}
			double rowA = ay * (y - y2);
			double rowB = by * (y - y2);
			if (scanWholeRow && texture == null && !excludeThirdWeightZero)
			{
				int first = Integer.numberOfTrailingZeros(pixels);
				int span = 31 - Integer.numberOfLeadingZeros(pixels) - first;
				double a = ax * (x + first - x2) + rowA;
				int ea = edgeCoverage(a, ax * span, 0);
				if (ea == 0) return 0;
				double b = bx * (x + first - x2) + rowB;
				int eb = edgeCoverage(b, bx * span, 0);
				if (eb == 0) return 0;
				int ec = edgeCoverage(1d - a - b, (-ax - bx) * span, 0);
				if (ec == 0) return 0;
				if (ea == 2 && eb == 2 && ec == 2) return pixels;
			}
			for (int remaining = pixels; remaining != 0; remaining &= remaining - 1)
			{
				int dx = Integer.numberOfTrailingZeros(remaining);
				double a = ax * (x + dx - x2) + rowA;
				double b = bx * (x + dx - x2) + rowB;
				double c = 1d - a - b;
				if (a >= -1.0e-6d && b >= -1.0e-6d
					&& (excludeThirdWeightZero ? c > 1.0e-6d : c >= -1.0e-6d))
				{
					if (texture != null)
					{
						if (debug != null) debug.cutoutTexelTests++;
						if (!coversTexture(a, b, c)) continue;
					}
					bits |= 1 << dx;
				}
			}
			return bits;
		}
		private static int edgeCoverage(double origin, double dx, double dy)
		{
			// Leave a numerical guard around the exact point-in-triangle tolerance.
			double min = origin + Math.min(0d, dx) + Math.min(0d, dy);
			double max = origin + Math.max(0d, dx) + Math.max(0d, dy);
			return max < -1.0001e-6d ? 0 : min >= -0.9999e-6d ? 2 : 1;
		}

		private float minimumDepth(int y, int h)
		{
			if (vertical)
			{
				float a = verticalDepth(y);
				float b = verticalDepth(y + h - 1);
				return Float.isFinite(a) && Float.isFinite(b) ? Math.min(a, b) : Float.NEGATIVE_INFINITY;
			}
			if (!triangle)
			{
				return Float.isFinite(depth) ? depth : Float.NEGATIVE_INFINITY;
			}
			float min = Math.min(depth0, Math.min(depth1, depth2));
			float max = Math.max(depth0, Math.max(depth1, depth2));
			return Math.nextDown((float) (min + depthOffset - 3.0e-6d * ((double) max - min)));
		}

		private float maximumDepth(int y, int h)
		{
			if (vertical)
			{
				float a = verticalDepth(y);
				float b = verticalDepth(y + h - 1);
				return Float.isFinite(a) && Float.isFinite(b) ? Math.max(a, b) : Float.POSITIVE_INFINITY;
			}
			if (!triangle)
			{
				return Float.isFinite(depth) ? depth : Float.POSITIVE_INFINITY;
			}
			float min = Math.min(depth0, Math.min(depth1, depth2));
			float max = Math.max(depth0, Math.max(depth1, depth2));
			return Math.nextUp((float) (max + depthOffset + 3.0e-6d * ((double) max - min)));
		}

		private float verticalDepth(int y)
		{
			// Reciprocal camera depth is linear along the projected vertical anchor.
			double t = (y - y0) / (double) (y1 - y0);
			double reciprocalDepth = ((1.0d - t) / depth0) + (t / depth1);
			if (!Double.isFinite(reciprocalDepth) || reciprocalDepth <= 0d)
			{
				return Float.NaN;
			}
			return (float) (1d / reciprocalDepth);
		}
		// Every caller has already checked this face's exact coverage bit.
		private float coveredDepthAt(int canvasX, int canvasY)
		{
			if (vertical)
			{
				return verticalDepth(canvasY);
			}
			if (!triangle)
			{
				return depth;
			}

			double a = ax * (canvasX - x2) + ay * (canvasY - y2);
			double b = bx * (canvasX - x2) + by * (canvasY - y2);
			double c = 1.0d - a - b;
			double reciprocal = a / depth0 + b / depth1 + c / depth2;
			double interpolated = reciprocal > 0d ? 1d / reciprocal + depthOffset : Double.NaN;
			return Double.isFinite(interpolated) ? (float) interpolated : Float.NaN;
		}
	}

}
