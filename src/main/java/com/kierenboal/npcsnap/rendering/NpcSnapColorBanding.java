package com.kierenboal.npcsnap.rendering;

import java.awt.Color;

public final class NpcSnapColorBanding
{
	private NpcSnapColorBanding()
	{
	}

	public static int snapRgb(int red, int green, int blue, int colorBands)
	{
		// Keep the same operation order as Color.RGBtoHSB without a per-pixel array.
		int max = Math.max(red, Math.max(green, blue));
		int min = Math.min(red, Math.min(green, blue));
		float saturation = max == 0 ? 0f : (float) (max - min) / max;
		float hue = 0f;
		if (saturation != 0f)
		{
			float redPart = (float) (max - red) / (max - min);
			float greenPart = (float) (max - green) / (max - min);
			float bluePart = (float) (max - blue) / (max - min);
			if (red == max) hue = bluePart - greenPart;
			else if (green == max) hue = 2f + redPart - bluePart;
			else hue = 4f + greenPart - redPart;
			hue /= 6f;
			if (hue < 0f) hue += 1f;
		}
		float brightness = snapBrightness(max / 255f, colorBands);

		return Color.HSBtoRGB(hue, clamp01(saturation * 1.15f), brightness) & 0xFFFFFF;
	}

	public static int snapFacePixel(int argb, int colorBands)
	{
		return (argb >>> 24) == 0 ? argb : snapTexturePixel(argb, colorBands);
	}

	public static int snapTexturePixel(int pixel, int colorBands)
	{
		int alpha = (pixel >>> 24) & 0xFF;
		int red = (pixel >> 16) & 0xFF;
		int green = (pixel >> 8) & 0xFF;
		int blue = pixel & 0xFF;
		int snapped = snapRgb(red, green, blue, colorBands);

		if (alpha == 0)
		{
			return snapped;
		}

		return (alpha << 24) | snapped;
	}

	private static float snapBrightness(float brightness, int colorBands)
	{
		int bands = Math.max(1, colorBands);
		float minBrightness = 0.1f;
		float maxBrightness = 0.9f;
		float compressed = minBrightness + clamp01(brightness) * (maxBrightness - minBrightness);

		if (bands == 1)
		{
			return (minBrightness + maxBrightness) * 0.5f;
		}

		float normalized = (compressed - minBrightness) / (maxBrightness - minBrightness);
		float snapped = Math.round(normalized * (bands - 1)) / (float) (bands - 1);
		return minBrightness + snapped * (maxBrightness - minBrightness);
	}

	private static float clamp01(float value)
	{
		return Math.max(0.0f, Math.min(1.0f, value));
	}
}
