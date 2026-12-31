package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;

public final class BillboardDepthSurfaceFixture
{
	private BillboardDepthSurfaceFixture()
	{
	}

	public static DepthSurface verticalPlane(SceneProjection calculator, int localX, int localY,
		double baseHeight, int modelHeight, Rectangle sourceBounds, Rectangle drawBounds)
	{
		java.util.Objects.requireNonNull(drawBounds);
		java.util.Objects.requireNonNull(sourceBounds);
		return new DepthSurface(calculator, localX, localY, baseHeight, Math.max(0, modelHeight),
			modelHeight > 0, null);
	}

	public static DepthSurface fromRequest(SceneProjection calculator, RenderRequest request,
		Rectangle sourceBounds, Rectangle drawBounds, double baseHeight)
	{
		PreparedDraw draw = new PreparedDraw(request,
			new RenderResult(DrawGeometry.rectangular(drawBounds), null, sourceBounds), 0, null);
		return DepthSurface.from(calculator, draw, baseHeight);
	}
}
