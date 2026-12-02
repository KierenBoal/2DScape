package com.kierenboal.npcsnap.rendering;

import java.awt.Rectangle;

public final class BillboardFaceRasterizer
{
	private BillboardFaceRasterizer()
	{
	}

	public static void rasterizeTexturedFace(
		int[] imagePixels,
		int imageWidth,
		int imageHeight,
		Rectangle imageBounds,
		double qualityScale,
		FaceDraw face,
		int colorBands)
	{
		TextureSample textureSample = face.getTextureSample();
		if (textureSample == null)
		{
			return;
		}

		int shade = NpcSnapColorBanding.snapFacePixel(face.getArgb(), colorBands);
		rasterizeFace(imagePixels, imageWidth, imageHeight, imageBounds, qualityScale, face, shade, textureSample, colorBands);
	}

	public static void rasterizeSolidFace(
		int[] imagePixels,
		int imageWidth,
		int imageHeight,
		Rectangle imageBounds,
		double qualityScale,
		FaceDraw face,
		int argb)
	{
		rasterizeFace(imagePixels, imageWidth, imageHeight, imageBounds, qualityScale, face, argb, null, 0);
	}

	private static void rasterizeFace(int[] imagePixels, int imageWidth, int imageHeight,
		Rectangle imageBounds, double qualityScale, FaceDraw face, int argb, TextureSample texture, int colorBands)
	{
		BillboardTriangleRasterizer.rasterizeTriangle(
			imagePixels,
			imageWidth,
			imageHeight,
			scaleCoordinate(face.x0, imageBounds.x, qualityScale),
			scaleCoordinate(face.y0, imageBounds.y, qualityScale),
			scaleCoordinate(face.x1, imageBounds.x, qualityScale),
			scaleCoordinate(face.y1, imageBounds.y, qualityScale),
			scaleCoordinate(face.x2, imageBounds.x, qualityScale),
			scaleCoordinate(face.y2, imageBounds.y, qualityScale),
			argb, texture, texture == null ? null : face.getTextureUvs(), colorBands
		);
	}

	private static float scaleCoordinate(int coordinate, int origin, double qualityScale)
	{
		return (float) ((coordinate - origin) * qualityScale);
	}
}
