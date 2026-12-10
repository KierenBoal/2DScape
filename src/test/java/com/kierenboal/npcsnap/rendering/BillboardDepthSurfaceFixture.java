package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;

public final class BillboardDepthSurfaceFixture
{
	private BillboardDepthSurfaceFixture()
	{
	}

	public static BillboardDepthSurface verticalPlane(BillboardDepthCalculator calculator, int localX, int localY,
		double baseHeight, int modelHeight, Rectangle sourceBounds, Rectangle drawBounds)
	{
		return new BillboardDepthSurface(calculator, localX, localY, baseHeight, Math.max(0, modelHeight),
			modelHeight > 0, new Rectangle(sourceBounds), new Rectangle(drawBounds));
	}

	public static BillboardDepthSurface fromRequest(BillboardDepthCalculator calculator, BillboardRenderRequest request,
		Rectangle sourceBounds, Rectangle drawBounds, double baseHeight)
	{
		PreparedBillboardDraw draw = new PreparedBillboardDraw(request,
			new BillboardRenderResult(BillboardDrawGeometry.rectangular(drawBounds), null, sourceBounds), 0, null);
		return BillboardDepthSurface.from(calculator, draw, baseHeight);
	}
}
