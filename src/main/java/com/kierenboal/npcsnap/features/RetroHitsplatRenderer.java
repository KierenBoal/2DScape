package com.kierenboal.npcsnap.features;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import net.runelite.api.HitsplatID;

/** Flat vector demakes of native hitsplats. No game sprites or textures are required. */
public final class RetroHitsplatRenderer
{
	// Unnamed in RuneLite 1.13.10. OSRS build 243, config group 32, matched to sprite group 8.
	static final int DODGE = 8, DODGE_OTHER = 9;
	static final int PRAYER = 59, PRAYER_MAX = 61;
	static final int WARMTH = 75, WARMTH_OTHER = 76, CORROSION = 78;
	static final int SHIP = 79, SHIP_OTHER = 80, SHIP_MAX = 81;

	private static final Color GOLD = new Color(0xFFD65A);
	private static final Color TINTED_DAMAGE_BORDER = new Color(0x752B28);
	private static final Color TINTED_BLOCK_BORDER = new Color(0x252F72);
	private static final Stroke OUTLINE = new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL);
	private static final Stroke TRIM_BACKING = new BasicStroke(3, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL);
	private static final Map<Integer, UnknownStyle> UNKNOWN_STYLES = new HashMap<>();
	private static final int UNKNOWN_BLOCK_SIZE = 32;

	enum UnknownShape { CIRCLE, SQUARE, TRIANGLE }

	@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
	private static final class UnknownStyle
	{
		final Color color;
		final UnknownShape shape;

	}

	enum Style
	{
		DAMAGE(0xFF0000, 0xFF0000, null), BLOCK(0x8484FF, 0x8484FF, null),
		SHIELD(0x0DAB93, 0x08737D, polygon(1,1, 19,1, 19,12, 16,16, 10,20, 4,16, 1,12)),
		ARMOUR(0xBD4B00, 0xA72400, polygon(0,4, 6,0, 10,3, 14,0, 20,4, 18,10, 16,8, 16,18, 10,20, 4,18, 4,8, 2,10)),
		CHARGE(0xBCBD00, 0x666600, arrow(true)), UNCHARGE(0x9A9A9A, 0x343826, arrow(false)),
		ALT_CHARGE(0x086758, 0x086758, arrow(true)), ALT_UNCHARGE(0x05454B, 0x05454B, arrow(false)),
		POISE(0xBCBD00, 0x6E6C00, polygon(0,0, 5,5, 14,3, 18,7, 20,20, 15,15, 6,17, 2,13)),
		POISON(0x00C000, 0x00C000, burst(8)), VENOM(0x40957E, 0x40957E, burst(8)),
		DISEASE(0xFCB712, 0xFCB712, burst(6)),
		HEAL(0x9813AA, 0x9813AA, polygon(5,0, 15,0, 15,5, 20,5, 20,15, 15,15, 15,20, 5,20, 5,15, 0,15, 0,5, 5,5)),
		PRAYER(0x6D4AB2, 0x453369, arrow(false)),
		CORRUPTION(0x9030FF, 0x9030FF, polygon(0,0, 10,5, 20,0, 15,10, 20,20, 10,15, 0,20, 5,10)),
		BLEED(0xDB001C, 0xDB001C, polygon(10,0, 18,10, 18,15, 13,20, 7,20, 2,15, 2,10)),
		BURN(0xF88100, 0xF88100, polygon(0,5, 6,8, 10,0, 14,8, 20,5, 17,16, 10,20, 3,16)),
		SANITY(0x89626D, 0x89626D, brain()), SANITY_RESTORE(0x9813AA, 0x9813AA, brain()),
		DOOM(0x343826, 0x343826, polygon(0,0, 5,5, 7,2, 13,2, 15,5, 20,0, 18,12, 15,15, 15,20, 5,20, 5,15, 2,12)),
		DODGE(0x356E2F, 0x1B3327, polygon(0,20, 6,14, 4,7, 8,3, 20,0, 14,6, 16,13, 12,17)),
		WARMTH(0x3A92F5, 0x0307AD, burst(10)),
		CORROSION(0xB4BA00, 0xB4BA00, polygon(0,0, 6,4, 14,4, 20,0, 18,15, 10,20, 2,15)),
		SHIP(0xBE5B19, 0x744227, burst(8)),
		UNKNOWN(0xFFFFFF, 0xFFFFFF, null);

		final Color fill;
		final Color tintedFill;
		final Shape shape;

		Style(int fill, int tintedFill, Shape shape)
		{
			this.fill = new Color(fill);
			this.tintedFill = new Color(tintedFill);
			this.shape = shape;
		}
	}

	private RetroHitsplatRenderer()
	{
	}

	static Style style(int type, int amount)
	{
		switch (type)
		{
			case HitsplatID.BLOCK_ME: case HitsplatID.BLOCK_OTHER: return Style.BLOCK;
			case HitsplatID.DAMAGE_ME: case HitsplatID.DAMAGE_OTHER: case HitsplatID.DAMAGE_MAX_ME: return Style.DAMAGE;
			case HitsplatID.DAMAGE_ME_CYAN: case HitsplatID.DAMAGE_OTHER_CYAN: case HitsplatID.DAMAGE_MAX_ME_CYAN: return Style.SHIELD;
			case HitsplatID.DAMAGE_ME_ORANGE: case HitsplatID.DAMAGE_OTHER_ORANGE: case HitsplatID.DAMAGE_MAX_ME_ORANGE: return Style.ARMOUR;
			case HitsplatID.DAMAGE_ME_YELLOW: case HitsplatID.DAMAGE_OTHER_YELLOW: case HitsplatID.DAMAGE_MAX_ME_YELLOW: return Style.CHARGE;
			case HitsplatID.DAMAGE_ME_WHITE: case HitsplatID.DAMAGE_OTHER_WHITE: case HitsplatID.DAMAGE_MAX_ME_WHITE: return Style.UNCHARGE;
			case HitsplatID.CYAN_UP: return Style.ALT_CHARGE;
			case HitsplatID.CYAN_DOWN: return Style.ALT_UNCHARGE;
			case HitsplatID.DAMAGE_ME_POISE: case HitsplatID.DAMAGE_OTHER_POISE: case HitsplatID.DAMAGE_MAX_ME_POISE: return Style.POISE;
			case HitsplatID.POISON: return Style.POISON;
			case HitsplatID.VENOM: return Style.VENOM;
			case HitsplatID.DISEASE: case HitsplatID.DISEASE_BLOCKED: return Style.DISEASE;
			case HitsplatID.HEAL: return Style.HEAL;
			case PRAYER: case HitsplatID.PRAYER_DRAIN: case PRAYER_MAX: return Style.PRAYER;
			case DODGE: case DODGE_OTHER: return Style.DODGE;
			case WARMTH: case WARMTH_OTHER: return Style.WARMTH;
			case CORROSION: return Style.CORROSION;
			case SHIP: case SHIP_OTHER: case SHIP_MAX: return Style.SHIP;
			case HitsplatID.CORRUPTION: return Style.CORRUPTION;
			case HitsplatID.BLEED: return Style.BLEED;
			case HitsplatID.BURN: return Style.BURN;
			case HitsplatID.SANITY_DRAIN: return Style.SANITY;
			case HitsplatID.SANITY_RESTORE: return Style.SANITY_RESTORE;
			case HitsplatID.DOOM: return Style.DOOM;
			default: return Style.UNKNOWN;
		}
	}

	static boolean tinted(int type)
	{
		switch (type)
		{
			case HitsplatID.BLOCK_OTHER: case HitsplatID.DAMAGE_OTHER:
			case HitsplatID.DAMAGE_OTHER_CYAN: case HitsplatID.DAMAGE_OTHER_ORANGE:
			case HitsplatID.DAMAGE_OTHER_YELLOW: case HitsplatID.DAMAGE_OTHER_WHITE:
			case DODGE_OTHER: case WARMTH_OTHER: case SHIP_OTHER:
			case HitsplatID.PRAYER_DRAIN: case HitsplatID.DAMAGE_OTHER_POISE: return true;
			default: return false;
		}
	}

	static boolean maxHit(int type)
	{
		switch (type)
		{
			case PRAYER_MAX: case SHIP_MAX:
			case HitsplatID.DAMAGE_MAX_ME: case HitsplatID.DAMAGE_MAX_ME_CYAN:
			case HitsplatID.DAMAGE_MAX_ME_ORANGE: case HitsplatID.DAMAGE_MAX_ME_YELLOW:
			case HitsplatID.DAMAGE_MAX_ME_WHITE: case HitsplatID.DAMAGE_MAX_ME_POISE: return true;
			default: return false;
		}
	}

	static Color fill(int type, int amount)
	{
		Style style = style(type, amount);
		if (style == Style.UNKNOWN)
		{
			return unknownStyle(type).color;
		}
		return tinted(type) ? style.tintedFill : style.fill;
	}

	/** Stable, conspicuous pastel: two full/half channels and one intermediate channel. */
	private static Color rollUnknownColor(Random random)
	{
		int[] channels = {random.nextBoolean() ? 255 : 128, random.nextBoolean() ? 255 : 128,
			129 + random.nextInt(126)};
		int intermediate = random.nextInt(3);
		int temporary = channels[intermediate];
		channels[intermediate] = channels[2];
		channels[2] = temporary;
		return new Color(channels[0], channels[1], channels[2]);
	}

	static UnknownShape unknownShape(int type)
	{
		return unknownStyle(type).shape;
	}

	private static UnknownStyle rollUnknownStyle(int type, UnknownStyle previous, UnknownStyle next)
	{
		Random random = new Random(type * 0x9E3779B97F4A7C15L);
		Color color;
		do
		{
			color = rollUnknownColor(random);
		}
		while ((previous != null && color.equals(previous.color)) || (next != null && color.equals(next.color)));
		UnknownShape shape;
		do
		{
			shape = UnknownShape.values()[random.nextInt(3)];
		}
		while ((previous != null && shape == previous.shape) || (next != null && shape == next.shape));
		return new UnknownStyle(color, shape);
	}

	private static UnknownStyle unknownStyle(int type)
	{
		UnknownStyle cached = UNKNOWN_STYLES.get(type);
		if (cached != null)
		{
			return cached;
		}
		// Fixed-size ID blocks keep generation bounded and independent of lookup
		// order. The last entry also avoids the next block's seeded anchor, so
		// neighbours cannot repeat across a block boundary either.
		int start = type & ~(UNKNOWN_BLOCK_SIZE - 1);
		UnknownStyle next = rollUnknownStyle(start + UNKNOWN_BLOCK_SIZE, null, null);
		UnknownStyle previous = null;
		for (int offset = 0; offset < UNKNOWN_BLOCK_SIZE; offset++)
		{
			int id = start + offset;
			UnknownStyle generated = rollUnknownStyle(id, previous, offset == UNKNOWN_BLOCK_SIZE - 1 ? next : null);
			UNKNOWN_STYLES.put(id, generated);
			previous = generated;
		}
		return UNKNOWN_STYLES.get(type);
	}

	static int unknownWidth(int type, int diameter)
	{
		return unknownShape(type) == UnknownShape.TRIANGLE ? diameter * 2 : diameter;
	}

	private static Shape unknownGeometry(int type, int centerX, int centerY, int diameter)
	{
		double top = centerY - diameter / 2.0, left = centerX - diameter / 2.0;
		switch (unknownShape(type))
		{
			case SQUARE: return new Rectangle2D.Double(left, top, diameter, diameter);
			case TRIANGLE:
				// A wider base leaves room for the number below the pointed tip.
				return polygon(centerX, top, centerX + diameter, top + diameter, centerX - diameter, top + diameter);
			default: return new Ellipse2D.Double(left, top, diameter, diameter);
		}
	}

	static Color border(int type, int amount)
	{
		if (maxHit(type))
		{
			return GOLD;
		}
		Style style = style(type, amount);
		return tinted(type) && (style == Style.DAMAGE || style == Style.BLOCK)
			? (style == Style.DAMAGE ? TINTED_DAMAGE_BORDER : TINTED_BLOCK_BORDER) : Color.BLACK;
	}

	/** Caller supplies the existing hitsplat font and the number's baseline. */
	public static void draw(Graphics2D graphics, int type, int amount, int centerX, int baselineY)
	{
		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
			FontMetrics metrics = g.getFontMetrics();
			String text = Integer.toString(amount);
			Style style = style(type, amount);
			int textWidth = metrics.stringWidth(text);
			int width = style == Style.UNKNOWN ? Math.max(20, textWidth + 12) : Math.max(20, textWidth + 8);
			int x = centerX - width / 2, y = baselineY - 18;
			Shape shape = style == Style.UNKNOWN
				? unknownGeometry(type, centerX, baselineY - 8, width)
				: style.shape == null ? classicStar(x, y, width, 20)
				: new AffineTransform(width / 20.0, 0, 0, 1, x, y).createTransformedShape(style.shape);
			g.setStroke(maxHit(type) ? TRIM_BACKING : OUTLINE);
			g.setColor(Color.BLACK);
			g.draw(shape);
			g.setColor(fill(type, amount));
			g.fill(shape);
			g.setStroke(OUTLINE);
			g.setColor(border(type, amount));
			g.draw(shape);
			int textX = centerX - textWidth / 2;
			g.setColor(Color.BLACK);
			g.drawString(text, textX + 1, baselineY + 1);
			g.setColor(Color.WHITE);
			g.drawString(text, textX, baselineY);
		}
		finally
		{
			g.dispose();
		}
	}

	private static Shape polygon(double... coordinates)
	{
		Path2D.Double path = new Path2D.Double();
		path.moveTo(coordinates[0], coordinates[1]);
		for (int i = 2; i < coordinates.length; i += 2)
		{
			path.lineTo(coordinates[i], coordinates[i + 1]);
		}
		path.closePath();
		return path;
	}

	private static Shape arrow(boolean up)
	{
		Shape down = polygon(4,0, 10,3, 16,0, 16,13, 20,13, 10,20, 0,13, 4,13);
		return up ? new AffineTransform(1, 0, 0, -1, 0, 20).createTransformedShape(down) : down;
	}

	private static Shape burst(int points)
	{
		Path2D.Double path = new Path2D.Double();
		for (int i = 0; i < points * 2; i++)
		{
			double angle = -Math.PI / 2 + i * Math.PI / points;
			double radius = i % 2 == 0 ? 10 : 6;
			double x = 10 + Math.cos(angle) * radius, y = 10 + Math.sin(angle) * radius;
			if (i == 0) { path.moveTo(x, y); } else { path.lineTo(x, y); }
		}
		path.closePath();
		return path;
	}

	private static Shape brain()
	{
		return polygon(0,7, 6,0, 10,3, 14,0, 20,7, 20,13, 14,20, 10,17, 6,20, 0,13);
	}

	static Polygon classicStar(int x, int y, int width, int height)
	{
		int right = x + width, bottom = y + height;
		int midX = x + width / 2, midY = y + height / 2;
		int top = y + height / 4, low = bottom - height / 4;
		int left = x + width / 6, inner = right - width / 6;
		return new Polygon(
			new int[] {midX, midX + 4, right, inner, right, midX + 4, midX, midX - 4, x, left, x, midX - 4},
			new int[] {y, top, top, midY, low, low, bottom, low, low, midY, top, top}, 12);
	}
}
