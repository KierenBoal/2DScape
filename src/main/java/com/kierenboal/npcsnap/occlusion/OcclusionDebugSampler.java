package com.kierenboal.npcsnap.occlusion;

import lombok.RequiredArgsConstructor;

import com.kierenboal.npcsnap.rendering.DepthSurface;
import com.kierenboal.npcsnap.rendering.RenderRequest;
import com.kierenboal.npcsnap.rendering.PreparedDraw;

import java.awt.image.DataBufferInt;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import net.runelite.api.Point;

@RequiredArgsConstructor
public final class OcclusionDebugSampler
{
	private static final int SAMPLE_LIMIT = 24;
	private static final double[] X_FRACTIONS = {0.25d, 0.5d, 0.75d};
	private static final double[] Y_FRACTIONS = {0.25d, 0.5d, 0.75d, 0.9d};

	private final OcclusionMask occlusionMask;
	private final Function<PreparedDraw, DepthSurface> depthSurfaceFactory;
	private final List<String> samples = new ArrayList<>();

	public void clear()
	{
		samples.clear();
	}

	public List<String> samples()
	{
		return samples;
	}

	public void collect(List<PreparedDraw> draws, boolean enabled)
	{
		if (!enabled || draws == null || draws.isEmpty())
		{
			return;
		}
		for (PreparedDraw draw : draws)
		{
			if (samples.size() >= SAMPLE_LIMIT)
			{
				return;
			}
			collect(draw);
		}
	}

	private void collect(PreparedDraw draw)
	{
		if (draw == null || draw.image == null || draw.bounds == null || draw.bounds.isEmpty()
			|| !(draw.image.getRaster().getDataBuffer() instanceof DataBufferInt))
		{
			return;
		}

		int sourceWidth = draw.image.getWidth();
		int sourceHeight = draw.image.getHeight();
		int[] sourcePixels = ((DataBufferInt) draw.image.getRaster().getDataBuffer()).getData();
		DepthSurface depthSurface = depthSurfaceFactory.apply(draw);
		for (double yFraction : Y_FRACTIONS)
		{
			for (double xFraction : X_FRACTIONS)
			{
				if (samples.size() >= SAMPLE_LIMIT)
				{
					return;
				}

				int sourceX = clampSample(sourceWidth, xFraction);
				int sourceY = clampSample(sourceHeight, yFraction);
				Point canvasPoint = draw.geometry != null
					? draw.geometry.canvasPoint(xFraction, yFraction)
					: new Point(
						draw.bounds.x + clampSample(draw.bounds.width, xFraction),
						draw.bounds.y + clampSample(draw.bounds.height, yFraction));
				int canvasX = canvasPoint.getX();
				int canvasY = canvasPoint.getY();
				int sourceAlpha = (sourcePixels[(sourceY * sourceWidth) + sourceX] >>> 24) & 0xFF;
				if (sourceAlpha == 0)
				{
					continue;
				}

				DepthSurface.DebugPoint point = depthSurface.debugPointAt(sourceX, sourceY, sourceWidth, sourceHeight, canvasY);
				OcclusionMask.SampleDebug sample = occlusionMask.debugAt(
					canvasX, canvasY, draw.occlusionIgnoredTileObject, draw.supportingGround);
				float bias = occlusionMask.occlusionDepthBias();
				double margin = point.depth - (sample.depth + bias);
				boolean enabled = depthSurface.supportsWorldOcclusion();
				int transmittance = enabled
					? occlusionMask.transmittanceAt(canvasX, canvasY, point.depth, draw.occlusionIgnoredTileObject, draw.supportingGround) : 255;
				samples.add(format(
					draw, canvasX, canvasY, sourceX, sourceY, sourceAlpha, point,
					sample.depth, sample.source, bias, margin, transmittance, enabled) + " " + sample.terrainSummary());
			}
		}
	}

	private static int clampSample(int size, double fraction)
	{
		return Math.max(0, Math.min(size - 1, (int) Math.round((size - 1) * fraction)));
	}

	private static String format(
		PreparedDraw draw,
		int canvasX,
		int canvasY,
		int sourceX,
		int sourceY,
		int sourceAlpha,
		DepthSurface.DebugPoint point,
		float worldDepth,
		String worldSource,
		float bias,
		double worldDepthMargin,
		int transmittance,
		boolean worldOcclusionEnabled)
	{
		RenderRequest request = draw.request;
		String target = request != null && request.renderable != null ? request.renderable.getClass().getSimpleName() : "-";
		return String.format(
			Locale.ROOT,
			"{target=%s canvas=(%d,%d) src=(%d,%d) alpha=%d draw=%s sourceBounds=%s modelH=%d worldOcclusionEnabled=%s local=(%d,%d) h=%s xOff=%s zOff=%s billboardDepth=%s worldDepth=%s worldSource=%s bias=%s worldDepthMargin=%s transmittance=%d occluded=%s surfaceCutoff=%d surfaceOccluded=%s}",
			target, canvasX, canvasY, sourceX, sourceY, sourceAlpha, draw.bounds, draw.sourceBounds,
			draw.modelHeight, worldOcclusionEnabled,
			point.localX, point.localY, decimal(point.height), decimal(point.horizontalOffset),
			decimal(point.verticalOffset), decimal(point.depth), decimal(worldDepth),
			worldSource == null ? "-" : worldSource, decimal(bias), decimal(worldDepthMargin), transmittance, transmittance == 0,
			draw.surfaceOcclusionRow, canvasY >= draw.surfaceOcclusionRow);
	}

	private static String decimal(double value)
	{
		return Double.isFinite(value) ? String.format(Locale.ROOT, "%.2f", value) : "NaN";
	}
}
