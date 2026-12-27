package com.kierenboal.npcsnap.rendering;

import net.runelite.api.Model;

public final class SpriteColors
{
	private static final int CAPE_ARTIFACT_FACE = 0xff938f8f;
	private static final int NO_COLOR = -1;

	private SpriteColors()
	{
	}

	public static int resolveFaceArgb(int face, int[] faceColors1, int[] faceColors2, int[] faceColors3,
		short[] unlitFaceColors, int alpha, Model model)
	{
		Model override = model != null && model.getOverrideAmount() > 0 ? model : null;
		int unlit = unlitFaceColors != null && face < unlitFaceColors.length && unlitFaceColors[face] != -1
			? faceRgb(Short.toUnsignedInt(unlitFaceColors[face]), override) : NO_COLOR;
		int lit = decodedLitFaceRgb(face, faceColors1, faceColors2, faceColors3, override);
		int rgb = unlit == NO_COLOR ? Math.max(0, lit) : unlit;
		if (unlit != NO_COLOR && lit != NO_COLOR && maxRgb(lit) > 2
			&& colorfulness(lit) > colorfulness(unlit) + 0.03f)
		{
			rgb = lit;
		}
		return Math.max(0, Math.min(255, alpha)) << 24 | rgb;
	}

	private static int decodedLitFaceRgb(int face, int[] faceColors1, int[] faceColors2, int[] faceColors3, Model model)
	{
		if (hasFlatFaceColor(face, faceColors1, faceColors3))
		{
			return faceRgb(faceColors1[face], model);
		}
		if (hasLitFaceColors(face, faceColors1, faceColors2, faceColors3))
		{
			return averageRgb(faceRgb(faceColors1[face], model), faceRgb(faceColors2[face], model), faceRgb(faceColors3[face], model));
		}
		return NO_COLOR;
	}

	static int applyHslOverride(int packedHsl, Model model)
	{
		int amount = model.getOverrideAmount();
		if (amount <= 0 || packedHsl < 0)
		{
			return packedHsl;
		}
		return overridePackedHsl(packedHsl, model.getOverrideHue(), model.getOverrideSaturation(),
			model.getOverrideLuminance(), amount);
	}

	public static int overridePackedHsl(int packedHsl, int hue, int saturation, int luminance, int amount)
	{
		int h = blend((packedHsl >>> 10) & 63, hue, amount);
		int s = blend((packedHsl >>> 7) & 7, saturation, amount);
		int l = blend(packedHsl & 127, luminance, amount);
		return ((h << 10) | (s << 7) | l) & 0xFFFF;
	}

	private static int blend(int original, int replacement, int amount)
	{
		// Match RuneLite's ModelUploader: 128-step interpolation, with -1 meaning
		// that this HSL component is left as it was.
		return replacement == -1 ? original : original + ((amount * (replacement - original)) >> 7);
	}

	public static boolean isSkippedCapeArtifactFaceColor(int argb)
	{
		return argb == CAPE_ARTIFACT_FACE;
	}

	public static boolean isInvisibleFace(int face, int[] faceColors3, byte[] transparencies)
	{
		// -1 is flat shading, not hidden. RuneLite stores transparency separately:
		// unsigned 0 is opaque, while unsigned 255 has no visible opacity.
		return face >= 0
			&& ((faceColors3 != null && face < faceColors3.length && faceColors3[face] == -2)
			|| faceTransmittance(face, transparencies) == 255);
	}

	public static int faceTransmittance(int face, byte[] transparencies)
	{
		return transparencies != null && face >= 0 && face < transparencies.length
			? Byte.toUnsignedInt(transparencies[face]) : 0;
	}

	public static int combineTransmittance(int faceTransparency, byte modelTransparency)
	{
		// Match RuneLite's ModelUploader when applying the model-wide fade.
		int modelValue = Byte.toUnsignedInt(modelTransparency);
		if (modelValue == 255)
		{
			return 255;
		}
		return modelValue > 0 && faceTransparency < 253
			? faceTransparency + (((253 - faceTransparency) * modelValue) >> 8) : faceTransparency;
	}

	public static int applyLightBoost(int argb, double lightBoostPercent)
	{
		double boost = lightBoostPercent / 100.0d;
		int red = Math.min(255, (int) Math.round((argb >>> 16 & 255) * boost));
		int green = Math.min(255, (int) Math.round((argb >>> 8 & 255) * boost));
		int blue = Math.min(255, (int) Math.round((argb & 255) * boost));
		return (argb & 0xff000000) | red << 16 | green << 8 | blue;
	}

	static int modulateTexturePixel(int samplePixel, int shade, int colorBands)
	{
		int sampleAlpha = (samplePixel >>> 24) & 0xFF;
		if (sampleAlpha == 0 && (samplePixel & 0xFFFFFF) != 0)
		{
			sampleAlpha = 0xFF;
		}

		int alpha = (sampleAlpha * (shade >>> 24)) / 255;
		int red = ((samplePixel >>> 16 & 255) * (shade >>> 16 & 255)) / 255;
		int green = ((samplePixel >>> 8 & 255) * (shade >>> 8 & 255)) / 255;
		int blue = ((samplePixel & 255) * (shade & 255)) / 255;
		int modulatedPixel = (alpha << 24) | (red << 16) | (green << 8) | blue;
		return NpcSnapColorBanding.snapTexturePixel(modulatedPixel, colorBands);
	}

	private static boolean hasLitFaceColors(int face, int[] faceColors1, int[] faceColors2, int[] faceColors3)
	{
		return hasLitFaceColor(faceColors1, face)
			&& hasLitFaceColor(faceColors2, face)
			&& hasLitFaceColor(faceColors3, face);
	}

	private static boolean hasLitFaceColor(int[] faceColors, int face)
	{
		return faceColors != null && face < faceColors.length && faceColors[face] >= 0;
	}

	private static boolean hasFlatFaceColor(int face, int[] faceColors1, int[] faceColors3)
	{
		return hasLitFaceColor(faceColors1, face)
			&& faceColors3 != null
			&& face < faceColors3.length
			&& faceColors3[face] == -1;
	}

	public static int averageRgb(int a, int b, int c)
	{
		int red = ((a >>> 16) + (b >>> 16) + (c >>> 16)) / 3;
		int green = ((a >>> 8 & 255) + (b >>> 8 & 255) + (c >>> 8 & 255)) / 3;
		int blue = ((a & 255) + (b & 255) + (c & 255)) / 3;
		return red << 16 | green << 8 | blue;
	}

	private static int maxRgb(int rgb)
	{
		return Math.max(rgb >>> 16, Math.max(rgb >>> 8 & 255, rgb & 255));
	}

	private static float colorfulness(int rgb)
	{
		int max = maxRgb(rgb);
		int min = Math.min(rgb >>> 16, Math.min(rgb >>> 8 & 255, rgb & 255));
		return max == 0 ? 0f : ((float) (max - min) / max) * (max / 255f);
	}

	private static int faceRgb(int packedHsl, Model model)
	{
		int hsl = model != null ? applyHslOverride(packedHsl, model) : packedHsl;
		return PackedHsl.RGB[hsl & 0xffff];
	}

	private static final class PackedHsl
	{
		private static final int[] RGB = buildRgb();

		private static int[] buildRgb()
		{
			int[] colors = new int[1 << 16];
			for (int hsl = 0; hsl < colors.length; hsl++) colors[hsl] = packedHslToRgb(hsl);
			return colors;
		}
	}

	private static int packedHslToRgb(int packedHsl)
	{
		int hue = (packedHsl >> 10) & 0x3F;
		int saturation = (packedHsl >> 7) & 0x07;
		int lightness = packedHsl & 0x7F;
		float h = hue / 64.0f;
		float s = saturation / 7.0f;
		float l = lightness / 128.0f;

		float r;
		float g;
		float b;

		if (s == 0.0f)
		{
			r = l;
			g = l;
			b = l;
		}
		else
		{
			float q = l < 0.5f ? l * (1.0f + s) : l + s - (l * s);
			float p = 2.0f * l - q;
			r = hueToRgb(p, q, h + (1.0f / 3.0f));
			g = hueToRgb(p, q, h);
			b = hueToRgb(p, q, h - (1.0f / 3.0f));
		}

		return clamp(r) << 16 | clamp(g) << 8 | clamp(b);
	}

	private static float hueToRgb(float p, float q, float t)
	{
		if (t < 0)
		{
			t += 1.0f;
		}
		if (t > 1)
		{
			t -= 1.0f;
		}
		if (t < (1.0f / 6.0f))
		{
			return p + ((q - p) * 6.0f * t);
		}
		if (t < 0.5f)
		{
			return q;
		}
		if (t < (2.0f / 3.0f))
		{
			return p + ((q - p) * ((2.0f / 3.0f) - t) * 6.0f);
		}
		return p;
	}

	private static int clamp(float component)
	{
		return Math.max(0, Math.min(255, Math.round(component * 255.0f)));
	}
}
