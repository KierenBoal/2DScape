package com.kierenboal.npcsnap.features;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

final class RetroChatRenderer
{
	private static final long RANDOM_BUCKET_MILLIS = 200L;
	private static final int EFFECT_MARGIN = 8;
	private static final Map<String, Color> RETRO_COLORS = retroColors();
	private static final Color[] FLASH_GREEN = {new Color(0x80FF80), new Color(0x008000)};
	private static final Color[] GLOW_WARM = {Color.RED, Color.ORANGE, Color.YELLOW, Color.GREEN, Color.CYAN};
	private static final Color[] GLOW_DARK = {Color.RED, Color.MAGENTA, Color.BLUE, new Color(0x800000)};
	private static final Color[] GLOW_LIGHT = {Color.WHITE, Color.GREEN, Color.WHITE, Color.CYAN};
	private static final Color[] RANDOM_COLORS = RETRO_COLORS.values().toArray(new Color[0]);

	static ParsedChat plain(String text)
	{
		return new ParsedChat(text, Color.YELLOW, ColorMode.SOLID, Motion.NONE, null, text.length());
	}

	static ParsedChat parse(String source)
	{
		String text = source == null ? "" : source.replace("<at>", "@");
		Color color = Color.YELLOW;
		ColorMode colorMode = ColorMode.SOLID;
		Motion motion = Motion.NONE;
		boolean colorFound = false;

		for (int pass = 0; pass < 2; pass++)
		{
			boolean retro = isRetroTag(text, 0);
			int end = retro ? 4 : text.indexOf(':');
			if (end <= 0 || end > 7) break;
			String code = text.substring(retro ? 1 : 0, end).toLowerCase(Locale.ROOT);
			Color namedColor = retro ? RETRO_COLORS.get(code) : builtInSolidColor(code);
			ColorMode mode = retro ? ("ran".equals(code) ? ColorMode.RANDOM : null) : builtInColor(code);
			Motion animation = retro ? null : motion(code);
			if (!colorFound && (namedColor != null || mode != null))
			{
				colorFound = true;
				colorMode = mode == null ? ColorMode.SOLID : mode;
				color = namedColor == null ? Color.YELLOW : namedColor;
			}
			else if (motion == Motion.NONE && animation != null)
			{
				motion = animation;
			}
			else break;
			text = text.substring(end + 1);
		}

		StringBuilder visible = null;
		Color[] inlineColors = null;
		int inlineStart = text.length();
		Color currentColor = null;
		for (int index = 0; index < text.length();)
		{
			if (isRetroTag(text, index))
			{
				String code = text.substring(index + 1, index + 4).toLowerCase(Locale.ROOT);
				Color inline = RETRO_COLORS.get(code);
				if (inline != null || "ran".equals(code))
				{
					if (visible == null)
					{
						inlineStart = index;
						visible = new StringBuilder(text.length()).append(text, 0, index);
						inlineColors = new Color[text.length() - index - 5];
					}
					currentColor = inline;
					index += 5;
					continue;
				}
			}
			if (visible != null)
			{
				inlineColors[visible.length() - inlineStart] = currentColor;
				visible.append(text.charAt(index));
			}
			index++;
		}
		return new ParsedChat(visible == null ? text : visible.toString(), color, colorMode, motion, inlineColors, inlineStart);
	}

	private static boolean isRetroTag(String text, int index)
	{
		return index + 4 < text.length() && text.charAt(index) == '@' && text.charAt(index + 4) == '@';
	}

	Rectangle bounds(ParsedChat chat, FontMetrics metrics, int centerX, int cursorY)
	{
		int width = metrics.stringWidth(chat.text);
		int margin = chat.motion == Motion.NONE ? 0 : EFFECT_MARGIN;
		return new Rectangle(centerX - width / 2 - margin, cursorY - metrics.getHeight() - margin,
			Math.max(1, width + margin * 2), metrics.getHeight() + margin * 2);
	}

	void draw(Graphics2D graphics, ParsedChat chat, Rectangle bounds, Object actor, long nowMillis, Color shadow)
	{
		FontMetrics metrics = graphics.getFontMetrics();
		int textWidth = metrics.stringWidth(chat.text);
		int margin = chat.motion == Motion.NONE ? 0 : EFFECT_MARGIN;
		int startX = bounds.x + margin + Math.max(0, (bounds.width - margin * 2 - textWidth) / 2);
		int baseline = bounds.y + margin + metrics.getAscent();
		Shape oldClip = graphics.getClip();
		graphics.clip(bounds);
		long phase = Math.floorMod(nowMillis, 4000L);
		int x = startX + wholeTextX(chat.motion, phase, bounds.width, textWidth);
		for (int i = 0; i < chat.text.length(); i++)
		{
			String character = chat.text.substring(i, i + 1);
			int y = baseline + characterY(chat.motion, phase, i);
			int charX = x + characterX(chat.motion, phase, i);
			Color color = color(chat, actor, nowMillis, i);
			graphics.setColor(shadow);
			graphics.drawString(character, charX + 1, y + 1);
			graphics.setColor(color);
			graphics.drawString(character, charX, y);
			x += metrics.stringWidth(character);
		}
		graphics.setClip(oldClip);
	}

	static Color color(ParsedChat chat, Object actor, long nowMillis, int characterIndex)
	{
		long phase = Math.floorMod(nowMillis, 4000L);
		boolean inline = characterIndex >= chat.inlineStart && characterIndex < chat.text.length();
		Color override = inline ? chat.inlineColors[characterIndex - chat.inlineStart] : null;
		if (override != null) return override;
		switch (inline ? ColorMode.RANDOM : chat.colorMode)
		{
			case RANDOM:
				long bucket = Math.floorDiv(nowMillis, RANDOM_BUCKET_MILLIS);
				int seed = System.identityHashCode(actor) * 31 + chat.text.hashCode() + characterIndex * 131;
				return RANDOM_COLORS[Math.floorMod(mix(seed, bucket), RANDOM_COLORS.length)];
			case FLASH1:
				return (phase / 250L) % 2 == 0 ? Color.RED : Color.YELLOW;
			case FLASH2:
				return (phase / 250L) % 2 == 0 ? Color.CYAN : Color.BLUE;
			case FLASH3:
				return FLASH_GREEN[(int) (phase / 250L % 2)];
			case GLOW1:
				return cycle(phase, characterIndex, GLOW_WARM);
			case GLOW2:
				return cycle(phase, characterIndex, GLOW_DARK);
			case GLOW3:
				return cycle(phase, characterIndex, GLOW_LIGHT);
			default:
				return chat.color;
		}
	}

	private static int mix(int seed, long bucket)
	{
		long value = bucket ^ seed;
		value ^= value >>> 33;
		value *= 0xff51afd7ed558ccdl;
		value ^= value >>> 33;
		return (int) value;
	}

	private static Color cycle(long phase, int characterIndex, Color[] colors)
	{
		return colors[Math.floorMod((int) (phase / 200L) + characterIndex / 2, colors.length)];
	}

	private static int characterY(Motion motion, long phase, int index)
	{
		if (motion == Motion.WAVE || motion == Motion.WAVE2)
		{
			return (int) Math.round(Math.sin((phase / 180.0) + index * (motion == Motion.WAVE ? 0.7 : 0.45)) * 5.0);
		}
		if (motion == Motion.SHAKE)
		{
			return Math.floorMod(mix(index, phase / 80L), 7) - 3;
		}
		if (motion == Motion.SLIDE)
		{
			return (int) Math.round(-7.0 * Math.cos(phase * Math.PI / 2000.0));
		}
		return 0;
	}

	private static int characterX(Motion motion, long phase, int index)
	{
		if (motion == Motion.WAVE2)
		{
			return (int) Math.round(Math.sin((phase / 210.0) + index * 0.55) * 3.0);
		}
		if (motion == Motion.SHAKE)
		{
			return Math.floorMod(mix(index + 17, phase / 80L), 5) - 2;
		}
		return 0;
	}

	private static int wholeTextX(Motion motion, long phase, int boundsWidth, int textWidth)
	{
		if (motion != Motion.SCROLL)
		{
			return 0;
		}
		int distance = boundsWidth + textWidth;
		return boundsWidth - (int) (distance * phase / 4000L);
	}

	private static ColorMode builtInColor(String code)
	{
		switch (code)
		{
			case "flash1": return ColorMode.FLASH1;
			case "flash2": return ColorMode.FLASH2;
			case "flash3": return ColorMode.FLASH3;
			case "glow1": return ColorMode.GLOW1;
			case "glow2": return ColorMode.GLOW2;
			case "glow3": return ColorMode.GLOW3;
			default: return null;
		}
	}

	private static Color builtInSolidColor(String code)
	{
		switch (code)
		{
			case "red": return Color.RED;
			case "green": return Color.GREEN;
			case "cyan": return Color.CYAN;
			case "purple": return new Color(0x800080);
			case "white": return Color.WHITE;
			case "yellow": return Color.YELLOW;
			default: return null;
		}
	}

	private static Motion motion(String code)
	{
		switch (code)
		{
			case "wave": return Motion.WAVE;
			case "wave2": return Motion.WAVE2;
			case "shake": return Motion.SHAKE;
			case "slide": return Motion.SLIDE;
			case "scroll": return Motion.SCROLL;
			default: return null;
		}
	}

	private static Map<String, Color> retroColors()
	{
		Map<String, Color> colors = new LinkedHashMap<>();
		colors.put("red", new Color(0xFF0000)); colors.put("dre", new Color(0x800000));
		colors.put("lre", new Color(0xFF6060)); colors.put("ora", new Color(0xFF9040));
		colors.put("or1", new Color(0xFF7F00)); colors.put("or2", new Color(0xC06000));
		colors.put("or3", new Color(0xFF4000)); colors.put("yel", new Color(0xFFFF00));
		colors.put("gr1", new Color(0xC0FF00)); colors.put("gre", new Color(0x00C000));
		colors.put("gr2", new Color(0x40FF40)); colors.put("gr3", new Color(0x80FF00));
		colors.put("blu", new Color(0x0000FF)); colors.put("cya", new Color(0x00FFFF));
		colors.put("mag", new Color(0xFF00FF)); colors.put("bla", Color.BLACK);
		colors.put("whi", Color.WHITE);
		return Collections.unmodifiableMap(colors);
	}

	@RequiredArgsConstructor(access = AccessLevel.PRIVATE)
	static final class ParsedChat
	{
		final String text;
		final Color color;
		final ColorMode colorMode;
		final Motion motion;
		// Inline tags override the leading style. A null entry selects the random palette.
		final Color[] inlineColors;
		final int inlineStart;
	}

	enum ColorMode { SOLID, RANDOM, FLASH1, FLASH2, FLASH3, GLOW1, GLOW2, GLOW3 }
	enum Motion { NONE, WAVE, WAVE2, SHAKE, SLIDE, SCROLL }

}
