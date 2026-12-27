package com.kierenboal.npcsnap.rendering;

import static com.kierenboal.npcsnap.rendering.TriangleRasterizer.blendPixel;

import com.kierenboal.npcsnap.RenderUpscale;
import lombok.RequiredArgsConstructor;

import com.kierenboal.npcsnap.occlusion.OcclusionMask;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.List;
import net.runelite.api.TileObject;

@RequiredArgsConstructor
public final class SpriteFrameBuffer
{
	public interface DepthSurfaceFactory
	{
		DepthSurface create(PreparedDraw draw);
	}

	private static final int DEBUG_OCCLUDED_PIXEL = new Color(255, 32, 32, 150).getRGB();

	private final OcclusionMask occlusionMask;
	private final DepthSurfaceFactory depthSurfaceFactory;
	private final Rectangle clipped = new Rectangle();
	private final Rectangle touched = new Rectangle();
	private long skippedPixels;

	public long skippedPixels()
	{
		return skippedPixels;
	}
	private int[] sourceColumns = new int[0];
	private int mappedSourceWidth;
	private int mappedDrawWidth;
	private int[] sampleTransmittance = new int[0];
	private final ProjectedQuad.Sample projectedSample = new ProjectedQuad.Sample();
	private BufferedImage image;
	private int[] pixels = new int[0];
	private char[] paintOrder = new char[0];
	private static final int BLOCK_SHIFT = 4;
	private static final int BLOCK_WIDTH = 1 << BLOCK_SHIFT;
	// A lazily proved lower bound on every pixel's paint order in a row block.
	private char[] blockOrder = new char[0];
	private boolean provedBlocks;
	private BufferedImage maskSource;
	private DrawGeometry maskGeometry;
	private Rectangle maskRegion;
	private int maskCutoff;
	private int[] nearestX = new int[0];
	private int width;
	private int height;
	private RenderUpscale upscale = RenderUpscale.NEAREST_NEIGHBOR;

	public void begin(int width, int height)
	{
		begin(width, height, RenderUpscale.NEAREST_NEIGHBOR);
	}

	public void begin(int width, int height, RenderUpscale upscale)
	{
		this.upscale = upscale;
		skippedPixels = 0;
		ensureCapacity(width, height);
		if (provedBlocks)
		{
			Arrays.fill(blockOrder, (char) 0);
			provedBlocks = false;
		}
		if (!touched.isEmpty())
		{
			if (touched.width == width)
			{
				clearRange(touched.y * width, (touched.y + touched.height) * width);
			}
			else
			{
				for (int y = touched.y; y < touched.y + touched.height; y++)
				{
					int start = y * width + touched.x;
					clearRange(start, start + touched.width);
				}
			}
			touched.setSize(0, 0);
		}
	}

	private void clearRange(int start, int end)
	{
		Arrays.fill(pixels, start, end, 0);
		Arrays.fill(paintOrder, start, end, (char) 0);
	}

	private void touch(Rectangle bounds, int viewportX, int viewportY)
	{
		int x = bounds.x - viewportX, y = bounds.y - viewportY;
		if (touched.isEmpty()) touched.setBounds(x, y, bounds.width, bounds.height);
		else
		{
			touched.add(x, y);
			touched.add(x + bounds.width, y + bounds.height);
		}
	}

	public void present(Graphics2D graphics, int x, int y, ScreenFade.Tint tint)
	{
		if (touched.isEmpty()) return;
		if (tint != null)
		{
			tint.apply(pixels, width, x, y, touched.x, touched.y,
				touched.x + touched.width, touched.y + touched.height);
		}
		if (touched.width == width && touched.height == height)
		{
			graphics.drawImage(image, x, y, null);
			return;
		}
		int left = touched.x, top = touched.y;
		int right = left + touched.width, bottom = top + touched.height;
		graphics.drawImage(image, x + left, y + top, x + right, y + bottom,
			left, top, right, bottom, null);
	}

	public BufferedImage image()
	{
		return image;
	}

	private boolean coveredBlock(int index, int order)
	{
		int block = index >>> BLOCK_SHIFT;
		if (blockOrder[block] > order) return true;
		int start = block << BLOCK_SHIFT;
		int end = Math.min(start + BLOCK_WIDTH, paintOrder.length);
		int lowest = Character.MAX_VALUE;
		for (int i = start; i < end; i++)
		{
			int current = paintOrder[i];
			if (current <= order) return false;
			lowest = Math.min(lowest, current);
		}
		blockOrder[block] = (char) lowest;
		provedBlocks = true;
		return true;
	}

	private boolean coveredRectangle(int viewportX, int viewportY, int order)
	{
		for (int y = 0; y < clipped.height; y++)
		{
			int first = (clipped.y - viewportY + y) * width + clipped.x - viewportX;
			int end = first + clipped.width;
			for (int i = first; i < end; i = (i | (BLOCK_WIDTH - 1)) + 1)
			{
				if (!coveredBlock(i, order)) return false;
			}
		}
		return true;
	}

	private boolean isFullyOccluded(PreparedDraw draw, DepthSurface surface)
	{
		if (surface == null || !surface.supportsWorldOcclusion() || !occlusionMask.mightFullyCover(clipped))
			return false;
		ProjectedQuad quad = draw.geometry == null ? null : draw.geometry.projectedQuad;
		double nearest;
		if (quad == null)
		{
			int height = draw.image.getHeight();
			nearest = Math.min(surface.depthAtRow(height, clipped.y), surface.depthAtRow(height, clipped.y + clipped.height - 1));
		}
		else
		{
			nearest = quad.nearestDepth();
		}
		return occlusionMask.fullyCovers(clipped, nearest, draw.occlusionIgnoredTileObject, draw.supportingGround);
	}

	/** Composites sprites supplied in ascending paint order, with all shadows behind them. */
	public void blitAll(List<PreparedDraw> draws, int viewportX, int viewportY, int viewportWidth,
		int viewportHeight, boolean debug, boolean proveOcclusion)
	{
		for (int i = draws.size() - 1; i >= 0; i--)
		{
			blitDraw(draws.get(i), viewportX, viewportY, viewportWidth, viewportHeight, debug, proveOcclusion);
		}
		// The framebuffer blends front-to-back, so the lowest-priority layers go last.
		for (int i = draws.size() - 1; i >= 0; i--)
		{
			blitShadows(draws.get(i), viewportX, viewportY, viewportWidth, viewportHeight, debug, proveOcclusion);
		}
	}

	public boolean blit(PreparedDraw draw, int viewportX, int viewportY, int viewportWidth,
		int viewportHeight, boolean debug, boolean proveOcclusion)
	{
		boolean hidden = blitDraw(draw, viewportX, viewportY, viewportWidth, viewportHeight, debug, proveOcclusion);
		blitShadows(draw, viewportX, viewportY, viewportWidth, viewportHeight, debug, proveOcclusion);
		return hidden;
	}

	private void blitShadows(PreparedDraw draw, int viewportX, int viewportY, int viewportWidth,
		int viewportHeight, boolean debug, boolean proveOcclusion)
	{
		for (PreparedDraw shadow = draw == null ? null : draw.shadowDraw(); shadow != null; shadow = shadow.shadowDraw())
		{
			blitDraw(shadow, viewportX, viewportY, viewportWidth, viewportHeight, debug, proveOcclusion);
		}
	}

	private boolean blitDraw(PreparedDraw draw, int viewportX, int viewportY, int viewportWidth,
		int viewportHeight, boolean debug, boolean proveOcclusion)
	{
		if (draw == null || draw.image == null || draw.bounds == null || draw.bounds.isEmpty()
			|| !(draw.image.getRaster().getDataBuffer() instanceof DataBufferInt))
			return false;

		int left = Math.max(draw.bounds.x, viewportX);
		int top = Math.max(draw.bounds.y, viewportY);
		int right = Math.min(draw.bounds.x + draw.bounds.width, viewportX + viewportWidth);
		int bottom = Math.min(draw.bounds.y + draw.bounds.height, viewportY + viewportHeight);
		if (!debug) bottom = Math.min(bottom, draw.surfaceOcclusionRow);
		clipped.setBounds(left, top, right - left, bottom - top);
		boolean highlight = draw.highlightWidth > 0;
		if (clipped.isEmpty() && !highlight) return false;
		// Paint order can only increase between clears for representable orders.
		if (draw.paintOrder > Character.MAX_VALUE && provedBlocks)
		{
			Arrays.fill(blockOrder, (char) 0);
			provedBlocks = false;
		}
		boolean checkBlocks = proveOcclusion && !debug && draw.paintOrder >= 0
			&& draw.paintOrder <= Character.MAX_VALUE && clipped.width >= BLOCK_WIDTH * 4;
		boolean covered = checkBlocks && coveredRectangle(viewportX, viewportY, draw.paintOrder);
		if (covered && !highlight)
		{
			skippedPixels += (long) clipped.width * clipped.height;
			return true;
		}
		DepthSurface depth = occlusionMask.coveredCellCount() == 0 ? null : depthSurfaceFactory.create(draw);
		if (proveOcclusion && !highlight && isFullyOccluded(draw, depth))
		{
			skippedPixels += (long) clipped.width * clipped.height;
			return true;
		}
		if (!covered && !clipped.isEmpty())
		{
			touch(clipped, viewportX, viewportY);
			blitLayer(draw, viewportX, viewportY, viewportWidth, debug, depth, checkBlocks);
		}
		if (highlight) blitHighlight(draw, viewportX, viewportY, depth);
		return false;
	}

	private void blitLayer(PreparedDraw draw, int viewportX, int viewportY,
		int viewportWidth, boolean drawOccludedPixels, DepthSurface billboardDepth, boolean checkBlocks)
	{
		int clipLeft = clipped.x, clipRight = clipLeft + clipped.width;
		int clipTop = clipped.y, clipBottom = clipTop + clipped.height;
		int[] sourcePixels = ((DataBufferInt) draw.image.getRaster().getDataBuffer()).getData();
		int sourceWidth = draw.image.getWidth();
		int sourceHeight = draw.image.getHeight();
		DrawGeometry geometry = draw.geometry != null
			? draw.geometry
			: DrawGeometry.rectangular(draw.bounds);
		int drawWidth = geometry.unskewedBounds.width;
		int drawHeight = geometry.unskewedBounds.height;
		ProjectedQuad quad = geometry.projectedQuad;
		SpriteSampler sampler = null;
		if (upscale != RenderUpscale.NEAREST_NEIGHBOR)
		{
			double scaleX = (quad == null ? drawWidth : quad.axisLength(true)) / sourceWidth;
			double scaleY = (quad == null ? drawHeight : quad.axisLength(false)) / sourceHeight;
			if (scaleX > 1 || scaleY > 1)
			{
				sampler = new SpriteSampler(sourcePixels, sourceWidth, sourceHeight, upscale, scaleX, scaleY);
			}
		}
		double nearestQuadDepth = quad == null ? Double.NaN : quad.nearestDepth();
		// Sheared rectangles translate whole rows and share one nearest-neighbour mapping.
		boolean cachedColumns = sampler == null && quad == null && drawWidth > 0 && drawWidth <= viewportWidth
			&& (long) (clipRight - clipLeft) * (clipBottom - clipTop) >= 4L * drawWidth;
		if (cachedColumns && (sourceWidth != mappedSourceWidth || drawWidth != mappedDrawWidth))
		{
			if (sourceColumns.length < drawWidth)
			{
				sourceColumns = new int[viewportWidth];
			}
			for (int column = 0; column < drawWidth; column++)
			{
				sourceColumns[column] = (int) ((long) column * sourceWidth / drawWidth);
			}
			mappedSourceWidth = sourceWidth;
			mappedDrawWidth = drawWidth;
		}
		int drawPaintOrder = draw.paintOrder;
		TileObject ignoredTileObject = draw.occlusionIgnoredTileObject;
		boolean hasActiveOcclusion = billboardDepth != null && billboardDepth.supportsWorldOcclusion();
		int occlusionSampleStep = hasActiveOcclusion ? occlusionMask.sampleStep() : 0;
		if (occlusionSampleStep > 1 && sampleTransmittance.length < occlusionSampleStep)
		{
			sampleTransmittance = new int[occlusionSampleStep];
		}
		for (int y = clipTop; y < clipBottom; y++)
		{
			int sourceY = quad == null ? geometry.sourceYAt(y, sourceHeight) : 0;
			if (sourceY < 0 || sourceY >= sourceHeight)
			{
				continue;
			}
			int destinationRow = (y - viewportY) * viewportWidth;
			int sourceRow = sourceY * sourceWidth;
			// Translate whole pixel rows, preserving the same nearest-neighbour
			// sampling at every slope, including zero. Compute the shear once per row.
			int rowLeft = geometry.rowLeftAt(y);
			boolean belowSurface = y >= draw.surfaceOcclusionRow;
			boolean rowHasOcclusion = hasActiveOcclusion && occlusionMask.hasCoverageAt(y);
			int cachedSampleX = Integer.MIN_VALUE;
			int endX = quad == null ? Math.min(clipRight, rowLeft + drawWidth) : clipRight;
			int startX = quad == null ? Math.max(clipLeft, rowLeft) : clipLeft;
			if (sampler == null && quad == null && draw.result.rowSpans != null)
			{
				int first = draw.result.rowSpans[2 * sourceY], after = draw.result.rowSpans[2 * sourceY + 1];
				if (first == after) continue;
				if (first > 0) startX = Math.max(startX, rowLeft + (int) (((long) first * drawWidth + sourceWidth - 1) / sourceWidth));
				if (after < sourceWidth) endX = Math.min(endX, rowLeft + (int) (((long) after * drawWidth + sourceWidth - 1) / sourceWidth));
			}
			double texelY = sampler == null ? 0 : (y + 0.5 - geometry.unskewedBounds.y) * sourceHeight / drawHeight;
			if (quad == null && rowHasOcclusion && !belowSurface)
			{
				if (startX < endX)
					blitMaskedRow(draw, billboardDepth.depthAtRow(sourceHeight, y), y, sourcePixels, sourceRow,
						sourceWidth, drawWidth, rowLeft, destinationRow - viewportX, startX, endX,
						cachedColumns, drawOccludedPixels, checkBlocks, sampler, texelY);
				continue;
			}
			if (cachedColumns && !rowHasOcclusion && !belowSurface)
			{
				blitVisibleSpan(sourcePixels, sourceRow, rowLeft, destinationRow - viewportX, startX, endX, drawPaintOrder);
				continue;
			}
			for (int x = startX; x < endX; x++)
			{
				int destinationIndex = destinationRow + (x - viewportX);
				if (paintOrder[destinationIndex] > drawPaintOrder)
				{
					if (checkBlocks && (destinationIndex & (BLOCK_WIDTH - 1)) == 0
						&& coveredBlock(destinationIndex, drawPaintOrder))
					{
						int skip = Math.min(BLOCK_WIDTH, endX - x);
						skippedPixels += skip;
						x += skip - 1;
					}
					continue;
				}

				int sourceX;
				if (quad != null)
				{
					if (rowHasOcclusion && !drawOccludedPixels)
					{
						int sample = occlusionMask.sampleX(x);
						if (sample != cachedSampleX)
						{
							cachedSampleX = sample;
							if (occlusionMask.opaqueCell(sample, y, nearestQuadDepth, ignoredTileObject, draw.supportingGround))
							{
								int skip = occlusionMask.sampleEndX(x, sample, endX) - x;
								skippedPixels += skip;
								x += skip - 1;
								continue;
							}
						}
					}
					if (!quad.sample(x + 0.5d, y + 0.5d, projectedSample))
					{
						continue;
					}
					sourceX = Math.min(sourceWidth - 1, (int) (projectedSample.u * sourceWidth));
					sourceY = Math.min(sourceHeight - 1, (int) (projectedSample.v * sourceHeight));
					sourceRow = sourceY * sourceWidth;
				}
				else
				{
					int rowX = x - rowLeft;
					sourceX = cachedColumns ? sourceColumns[rowX] : (int) ((long) rowX * sourceWidth / drawWidth);
				}
				int sourcePixel;
				if (sampler == null)
				{
					sourcePixel = sourcePixels[sourceRow + sourceX];
				}
				else if (quad != null)
				{
					sourcePixel = sampler.sample(projectedSample.u * sourceWidth, projectedSample.v * sourceHeight);
				}
				else
				{
					sourcePixel = sampler.sample((x - rowLeft + 0.5) * sourceWidth / drawWidth, texelY);
				}
				int sourceAlpha = (sourcePixel >>> 24) & 0xFF;
				if (sourceAlpha == 0)
				{
					continue;
				}
				if (belowSurface)
				{
					pixels[destinationIndex] = blendPixel(pixels[destinationIndex], DEBUG_OCCLUDED_PIXEL);
					continue;
				}

				if (rowHasOcclusion)
				{
					double pixelDepth = projectedSample.depth;
					int transmittance = occlusionMask.transmittanceAt(x, y, pixelDepth, ignoredTileObject, draw.supportingGround);
					if (transmittance < 255)
					{
						sourcePixel = applyOcclusion(draw, destinationIndex, x, y, pixelDepth, sourcePixel, transmittance, drawOccludedPixels);
						if (transmittance == 0) continue;
					}
				}

				// Draws arrive nearest-to-farthest. The accumulated destination is therefore
				// in front of this source pixel and must be composited over it. Reversing the
				// blend arguments preserves transparent foreground layers instead of allowing
				// later, farther pixels to draw on top of or replace them.
				compositePixel(destinationIndex, sourcePixel, sourceAlpha, drawPaintOrder);
			}
		}
	}

	// Depth is constant across a camera-facing row. Classify the span once, then
	// draw its pixels without re-entering the projected-quad and mask logic.
	private void blitMaskedRow(PreparedDraw draw, double depth, int y, int[] source, int sourceRow,
		int sourceWidth, int drawWidth, int rowLeft, int destinationRow, int start, int end,
		boolean cachedColumns, boolean debug, boolean checkBlocks, SpriteSampler sampler, double texelY)
	{
		int order = draw.paintOrder;
		for (int x = start; x < end;)
		{
			int index = destinationRow + x;
			if (paintOrder[index] > order)
			{
				if (checkBlocks && (index & (BLOCK_WIDTH - 1)) == 0 && coveredBlock(index, order))
				{
					int skip = Math.min(BLOCK_WIDTH, end - x);
					skippedPixels += skip;
					x += skip;
				}
				else x++;
				continue;
			}
			int cell = occlusionMask.sampleX(x);
			int after = occlusionMask.sampleEndX(x, cell, end);
			OcclusionMask.CellResult result = occlusionMask.classifySample(cell, y, depth,
				draw.occlusionIgnoredTileObject, draw.supportingGround);
			if (result == OcclusionMask.CellResult.REFINE)
				result = occlusionMask.refinedSampleTransmittance(cell, y, depth, sampleTransmittance,
					draw.occlusionIgnoredTileObject, draw.supportingGround);
			if (result == OcclusionMask.CellResult.VISIBLE)
			{
				after = occlusionMask.visibleRunEnd(cell, y, depth, after, end);
				if (cachedColumns)
				{
					blitVisibleSpan(source, sourceRow, rowLeft, destinationRow, x, after, order);
					x = after;
					continue;
				}
			}
			else if (result == OcclusionMask.CellResult.OCCLUDED && !debug)
			{
				skippedPixels += after - x;
				x = after;
				continue;
			}
			int base = x - occlusionMask.sampleOffset(x);
			for (; x < after; x++)
			{
				index = destinationRow + x;
				if (paintOrder[index] > order) continue;
				int offset = x - rowLeft;
				int sx = cachedColumns ? sourceColumns[offset] : (int) ((long) offset * sourceWidth / drawWidth);
				int color = sampler == null ? source[sourceRow + sx]
					: sampler.sample((offset + 0.5) * sourceWidth / drawWidth, texelY);
				int alpha = color >>> 24;
				if (alpha == 0) continue;
				int transmission = result == OcclusionMask.CellResult.VISIBLE ? 255
					: result == OcclusionMask.CellResult.OCCLUDED ? 0 : sampleTransmittance[x - base];
				if (transmission < 255)
				{
					color = applyOcclusion(draw, index, x, y, depth, color, transmission, debug);
					if (transmission == 0) continue;
				}
				compositePixel(index, color, alpha, order);
			}
		}
	}

	private void blitVisibleSpan(int[] source, int sourceRow, int rowLeft, int destinationRow,
		int start, int end, int order)
	{
		for (int x = start; x < end; x++)
		{
			int index = destinationRow + x;
			if (paintOrder[index] > order) continue;
			int color = source[sourceRow + sourceColumns[x - rowLeft]];
			int alpha = color >>> 24;
			if (alpha == 0) continue;
			compositePixel(index, color, alpha, order);
		}
	}

	private void compositePixel(int index, int color, int sourceAlpha, int order)
	{
		pixels[index] = blendPixel(color, pixels[index]);
		if (sourceAlpha == 255)
		{
			paintOrder[index] = (char) order;
		}
	}

	private int applyOcclusion(PreparedDraw draw, int index, int x, int y, double depth,
		int color, int transmittance, boolean debug)
	{
		if (debug) pixels[index] = blendPixel(pixels[index], debugOcclusionPixel(transmittance));
		return transmittance == 0 ? color : occlusionMask.tintTransmittedPixel(x, y, depth, color, transmittance,
			draw.occlusionIgnoredTileObject, draw.supportingGround);
	}

	/** For each row, remember the nearest opaque sprite pixel to each column.
	 * Searching the neighbouring rows then gives the exact screen-space distance
	 * and the surface depth of the closest silhouette point. */
	private void blitHighlight(PreparedDraw draw, int viewportX, int viewportY, DepthSurface depth)
	{
		int radius = draw.highlightWidth;
		Rectangle viewport = new Rectangle(viewportX, viewportY, width, height);
		Rectangle region = new Rectangle(draw.bounds);
		region.grow(radius, radius);
		Rectangle output = viewport.intersection(region);
		output.height = Math.min(output.height, (int) Math.min(Integer.MAX_VALUE, (long) draw.surfaceOcclusionRow - output.y));
		if (output.isEmpty()) return;
		touch(output, viewportX, viewportY);
		viewport.grow(radius, radius);
		region = region.intersection(viewport);
		int stride = region.width;
		DrawGeometry geometry = draw.geometry != null ? draw.geometry : DrawGeometry.rectangular(draw.bounds);
		if (draw.image != maskSource || draw.surfaceOcclusionRow != maskCutoff
			|| !region.equals(maskRegion) || !geometry.sameSampling(maskGeometry))
		{
			prepareHighlightMask(draw, geometry, region);
			maskSource = draw.image;
			maskCutoff = draw.surfaceOcclusionRow;
			maskRegion = region;
			maskGeometry = geometry;
		}
		int sourceHeight = draw.image.getHeight();
		double fade = draw.highlightFeather * 0.25 * (radius - 0.5);
		for (int y = output.y; y < output.y + output.height; y++)
		{
			int row = y - region.y;
			for (int x = output.x; x < output.x + output.width; x++)
			{
				int col = x - region.x, index = (y - viewportY) * width + x - viewportX;
				int nearest = nearestX[row * stride + col];
				if (nearest < 0)
				{
					// Solid run. Every pixel through its end is inside the silhouette.
					x += ~nearest - col;
					continue;
				}
				if (paintOrder[index] > draw.paintOrder) continue;
				int best = radius * radius + 1, seedX = 0, seedY = 0;
				int horizontalGap = output.x + output.width - x;
				for (int ry = Math.max(0, row - radius); ry <= Math.min(region.height - 1, row + radius); ry++)
				{
					int nx = nearestX[ry * stride + col];
					if (nx < 0) nx = col;
					int dx = nx - col, dy = ry - row;
					horizontalGap = Math.min(horizontalGap, Math.abs(dx) - radius);
					if (Math.abs(dx) > radius) continue;
					int distance = dx * dx + dy * dy;
					if (distance < best)
					{
						best = distance;
						seedX = region.x + nx;
						seedY = region.y + ry;
					}
				}
				if (best > radius * radius)
				{
					// Distance to the nearest seed can shrink by at most one per column.
					x += Math.max(0, horizontalGap - 1);
					continue;
				}
				int alpha = draw.highlight.getAlpha();
				if (fade > 0) alpha = (int) Math.round(alpha * Math.min(1, (radius + 0.5 - Math.sqrt(best)) / fade));
				int pixel = (draw.highlight.getRGB() & 0xffffff) | alpha << 24;
				if (depth != null && depth.supportsWorldOcclusion() && occlusionMask.hasCoverageAt(y))
				{
					double z = geometry.projectedQuad != null && geometry.projectedQuad.sample(seedX + 0.5, seedY + 0.5, projectedSample)
						? projectedSample.depth : depth.depthAtRow(sourceHeight, seedY);
					int transmission = occlusionMask.transmittanceAt(x, y, z, draw.occlusionIgnoredTileObject, draw.supportingGround);
					if (transmission == 0) continue;
					if (transmission < 255) pixel = occlusionMask.tintTransmittedPixel(x, y, z, pixel, transmission, draw.occlusionIgnoredTileObject, draw.supportingGround);
				}
				compositePixel(index, pixel, pixel >>> 24, draw.paintOrder);
			}
		}
	}

	private void prepareHighlightMask(PreparedDraw draw, DrawGeometry geometry, Rectangle region)
	{
		int stride = region.width;
		int size = stride * region.height;
		if (nearestX.length < size) nearestX = new int[size];
		int sourceWidth = draw.image.getWidth(), sourceHeight = draw.image.getHeight();
		int[] source = ((DataBufferInt) draw.image.getRaster().getDataBuffer()).getData();
		for (int row = 0; row < region.height; row++)
		{
			int y = region.y + row, offset = row * stride, nearest = Integer.MIN_VALUE / 2;
			for (int x = 0; x < stride; x++)
			{
				int canvasX = region.x + x;
				int sx, sy;
				if (geometry.projectedQuad != null && geometry.projectedQuad.sample(canvasX + 0.5, y + 0.5, projectedSample))
				{
					sx = Math.min(sourceWidth - 1, (int) (projectedSample.u * sourceWidth));
					sy = Math.min(sourceHeight - 1, (int) (projectedSample.v * sourceHeight));
				}
				else if (geometry.projectedQuad == null)
				{
					sx = geometry.sourceXAt(canvasX, y, sourceWidth);
					sy = geometry.sourceYAt(y, sourceHeight);
				}
				else sx = sy = -1;
				if (sx >= 0 && sy >= 0 && y < draw.surfaceOcclusionRow && source[sy * sourceWidth + sx] >>> 24 != 0) nearest = x;
				nearestX[offset + x] = nearest;
			}
			nearest = Integer.MAX_VALUE / 2;
			int solidEnd = -1;
			for (int x = stride - 1; x >= 0; x--)
			{
				int left = nearestX[offset + x];
				if (left == x)
				{
					if (nearest != x + 1) solidEnd = x;
					nearest = x;
					nearestX[offset + x] = ~solidEnd;
				}
				else if (left < 0 || nearest - x < x - left) nearestX[offset + x] = nearest;
			}
		}
	}

	public void clearHighlight()
	{
		maskSource = null;
		maskGeometry = null;
		maskRegion = null;
		nearestX = new int[0];
	}

	private static int debugOcclusionPixel(int transmittance)
	{
		int alpha = ((DEBUG_OCCLUDED_PIXEL >>> 24) & 0xFF) * (255 - transmittance) / 255;
		return (DEBUG_OCCLUDED_PIXEL & 0x00FFFFFF) | (alpha << 24);
	}

	private void ensureCapacity(int width, int height)
	{
		if (image != null && this.width == width && this.height == height)
		{
			return;
		}
		image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
		paintOrder = new char[width * height];
		blockOrder = new char[(paintOrder.length + BLOCK_WIDTH - 1) >>> BLOCK_SHIFT];
		touched.setSize(0, 0);
		this.width = width;
		this.height = height;
	}

}
