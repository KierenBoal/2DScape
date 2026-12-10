package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;

public final class FaceRasterizer
{
	private FaceRasterizer()
	{
	}

	public static void rasterizeFace(int[] imagePixels, int imageWidth, int imageHeight,
		Rectangle imageBounds, double qualityScale, FaceDraw face, int colorBands)
	{
		TextureSample texture = face.isTextured() ? face.getTextureSample() : null;
		int argb = NpcSnapColorBanding.snapFacePixel(face.getArgb(), colorBands);
		TriangleRasterizer.rasterizeTriangle(
			imagePixels,
			imageWidth,
			imageHeight,
			scaleCoordinate(face.x0, imageBounds.x, qualityScale),
			scaleCoordinate(face.y0, imageBounds.y, qualityScale),
			scaleCoordinate(face.x1, imageBounds.x, qualityScale),
			scaleCoordinate(face.y1, imageBounds.y, qualityScale),
			scaleCoordinate(face.x2, imageBounds.x, qualityScale),
			scaleCoordinate(face.y2, imageBounds.y, qualityScale),
			argb, texture, texture == null ? null : face.getTextureUvs(), texture == null ? 0 : colorBands
		);
	}

	private static float scaleCoordinate(int coordinate, int origin, double qualityScale)
	{
		return (float) ((coordinate - origin) * qualityScale);
	}
}
