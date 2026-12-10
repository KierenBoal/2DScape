package com.kierenboal.npcsnap;

import com.kierenboal.npcsnap.rendering.DrawGeometry;
import com.kierenboal.npcsnap.rendering.RenderResult;
import com.kierenboal.npcsnap.state.RenderMetrics;
import com.kierenboal.npcsnap.state.RedrawReason;
import com.kierenboal.npcsnap.state.CachedBillboard;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import javax.inject.Inject;
import javax.inject.Singleton;
import lombok.RequiredArgsConstructor;
import net.runelite.api.Actor;
import net.runelite.client.ui.FontManager;

@Singleton
public class NpcSnapDebug
{
	private static final Color BILLBOARD_RED = new Color(255, 0, 0, 220);
	private static final Color READY_TO_REDRAW_MAGENTA = new Color(255, 0, 255, 255);
	private static final Color READY_TO_REDRAW_LOW_PRIORITY = new Color(128, 0, 128, 255);
	private static final Color TEXT_BACKGROUND = new Color(0, 0, 0, 170);
	private static final Color TEXT_FOREGROUND = Color.WHITE;
	private static final Color METRIC_VALUE_FOREGROUND = new Color(220, 220, 220, 255);
	private static final Color METRIC_HOTSPOT_FOREGROUND = new Color(255, 80, 80, 255);
	private static final String[] METRIC_HEADERS = {"Method", "Min ms", "Avg ms", "Max ms", "% plugin"};
	private static final int HOTSPOT_METRIC_COUNT = 3;

	private final NpcSnapConfig config;
	private final Map<Actor, FrameDebugInfo> actorFrames = new IdentityHashMap<>();

	// Rows are immutable and replaced together when a new timing snapshot is published.
	private final Map<RenderMetrics.MetricRow, String[]> metricLabels = new WeakHashMap<>();

	@Inject
	public NpcSnapDebug(NpcSnapConfig config)
	{
		this.config = config;
	}

	void clearFrameStates()
	{
		actorFrames.clear();
	}

	void recordBillboardRedraw(CachedBillboard current, Collection<RedrawReason> reasons)
	{
		current.markDebugFrameRedrawn(reasons);
	}

	void recordActorFrames(Actor actor, int animationId, int animationFrame, int forcedAnimationFrame, int poseFrame, int forcedPoseFrame)
	{
		if (actor == null)
		{
			return;
		}

		actorFrames.put(actor, new FrameDebugInfo(animationId, animationFrame, forcedAnimationFrame, poseFrame, forcedPoseFrame));
	}

	public FrameDebugInfo actorFrameDebugInfo(Actor actor)
	{
		if (actor == null)
		{
			return null;
		}

		FrameDebugInfo state = actorFrames.get(actor);
		if (state == null)
		{
			return new FrameDebugInfo(actor.getAnimation(), actor.getAnimationFrame(), actor.getAnimationFrame(), actor.getPoseAnimationFrame(), actor.getPoseAnimationFrame());
		}

		return state;
	}

	void drawShadowBounds(Graphics2D graphics, RenderResult shadow)
	{
		if (!config.debugDrawBillboardOutline() || shadow == null) return;
		Color color = graphics.getColor();
		Stroke stroke = graphics.getStroke();
		try
		{
			graphics.setColor(Color.CYAN);
			graphics.setStroke(new BasicStroke(1));
			for (RenderResult layer = shadow; layer != null; layer = layer.shadow)
				if (layer.geometry != null) graphics.drawPolygon(layer.geometry.polygon());
		}
		finally
		{
			graphics.setColor(color);
			graphics.setStroke(stroke);
		}
	}

	void drawBillboardDebugForeground(Graphics2D graphics, RenderDebug renderDebug)
	{
		Rectangle bounds = renderDebug.geometry != null ? renderDebug.geometry.bounds : null;
		if (bounds == null)
		{
			return;
		}

		boolean drawBounds = config.debugDrawBillboardOutline();
		if (drawBounds)
		{
			if (renderDebug.geometry.isSheared() || renderDebug.geometry.projectedQuad != null)
			{
				Stroke stroke = graphics.getStroke();
				graphics.setStroke(new BasicStroke(1));
				graphics.setColor(BILLBOARD_RED);
				graphics.drawPolygon(renderDebug.geometry.polygon());
				graphics.setStroke(stroke);
			}
			else
			{
				drawDebugRect(graphics, bounds, 1, 0, 1, BILLBOARD_RED);
			}
		}

		if (config.debugShowFrameRedraws())
		{
			if (renderDebug.readyToRedraw)
			{
				Color color = renderDebug.readyToRedrawColor != null ? renderDebug.readyToRedrawColor : READY_TO_REDRAW_MAGENTA;
				drawDebugRect(graphics, bounds, 2, -2, 4, color);
			}
			int width = renderDebug.redrawOutlineWidth;
			if (width > 0)
			{
				drawDebugRect(graphics, bounds, width, width / 2, -width, frameRedrawColor(renderDebug));
				String reasons = RedrawReason.format(renderDebug.redrawReasons);
				if (!reasons.isEmpty()) drawRedrawReasons(graphics, reasons, bounds);
			}
		}

		if (drawBounds)
		{
			drawCenteredText(graphics, Integer.toString(renderDebug.paintOrder),
				bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
		}
	}

	private static void drawDebugRect(Graphics2D graphics, Rectangle bounds, int strokeWidth, int inset, int sizeChange, Color color)
	{
		Stroke stroke = graphics.getStroke();
		graphics.setStroke(new BasicStroke(strokeWidth));
		graphics.setColor(color);
		graphics.drawRect(bounds.x + inset, bounds.y + inset, bounds.width + sizeChange, bounds.height + sizeChange);
		graphics.setStroke(stroke);
	}

	void drawPerformanceMetrics(Graphics2D graphics, Rectangle viewport, List<RenderMetrics.MetricRow> rows)
	{
		if (graphics == null || viewport == null || rows == null)
		{
			return;
		}
		Graphics2D clipped = (Graphics2D) graphics.create();
		try
		{
			clipped.clip(new Rectangle(viewport.x + 8, viewport.y + 8,
				Math.max(0, viewport.width - 16), Math.max(0, viewport.height - 16)));
			clipped.setFont(metricsFont());
			clipped.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			clipped.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
			if (rows.isEmpty())
			{
				drawPerformanceCalculating(clipped, viewport);
			}
			else
			{
				drawPerformanceTable(clipped, viewport, rows);
			}
		}
		finally
		{
			clipped.dispose();
		}
	}

	private void drawPerformanceTable(Graphics2D graphics, Rectangle viewport, List<RenderMetrics.MetricRow> rows)
	{
		FontMetrics metrics = graphics.getFontMetrics();
		int padding = 5;
		int gap = 12;
		int lineHeight = metrics.getHeight();
		int capacity = Math.max(0, (viewport.height - 16 - padding * 2) / Math.max(1, lineHeight) - 1);
		rows = rows.subList(0, Math.min(rows.size(), capacity));
		int[] columnWidths = new int[METRIC_HEADERS.length];
		for (int column = 0; column < METRIC_HEADERS.length; column++)
		{
			columnWidths[column] = metrics.stringWidth(METRIC_HEADERS[column]);
		}
		for (RenderMetrics.MetricRow row : rows)
		{
			String[] values = metricLabels.computeIfAbsent(row, this::metricValues);
			for (int column = 0; column < values.length; column++)
			{
				columnWidths[column] = Math.max(columnWidths[column], metrics.stringWidth(values[column]));
			}
		}

		int x = viewport.x + 8;
		int y = viewport.y + 8;
		int width = (padding * 2) + (gap * (columnWidths.length - 1));
		for (int columnWidth : columnWidths)
		{
			width += columnWidth;
		}
		int height = (lineHeight * (rows.size() + 1)) + (padding * 2);
		graphics.setColor(TEXT_BACKGROUND);
		graphics.fillRect(x, y, width, height);
		int[] columnX = metricColumnPositions(x + padding, columnWidths, gap);
		int headerY = y + padding + metrics.getAscent();
		graphics.setColor(METRIC_VALUE_FOREGROUND);
		for (int column = 0; column < METRIC_HEADERS.length; column++)
		{
			graphics.drawString(METRIC_HEADERS[column], columnX[column], headerY);
		}
		boolean[] hotspotRows = highestTotalTimeRows(rows);
		for (int i = 0; i < rows.size(); i++)
		{
			RenderMetrics.MetricRow row = rows.get(i);
			if (row == null)
			{
				continue;
			}

			int lineY = headerY + ((i + 1) * lineHeight);
			graphics.setColor(row.color);
			String[] values = metricLabels.computeIfAbsent(row, this::metricValues);
			graphics.drawString(values[0], columnX[0], lineY);
			for (int column = 1; column < values.length; column++)
			{
				graphics.setColor(column == values.length - 1 && hotspotRows[i] ? METRIC_HOTSPOT_FOREGROUND : METRIC_VALUE_FOREGROUND);
				graphics.drawString(values[column], columnX[column], lineY);
			}
		}
	}

	private void drawPerformanceCalculating(Graphics2D graphics, Rectangle viewport)
	{
		FontMetrics metrics = graphics.getFontMetrics();
		String text = "Calculating...";
		int padding = 5;
		int x = viewport.x + 8;
		int y = viewport.y + 8;
		graphics.setColor(TEXT_BACKGROUND);
		graphics.fillRect(x, y, metrics.stringWidth(text) + padding * 2, metrics.getHeight() + padding * 2);
		graphics.setColor(TEXT_FOREGROUND);
		graphics.drawString(text, x + padding, y + padding + metrics.getAscent());
	}

	private Font metricsFont()
	{
		Font font = FontManager.getDefaultBoldFont();
		if (font == null)
		{
			font = FontManager.getDefaultFont();
		}
		if (font == null)
		{
			font = new Font(Font.SANS_SERIF, Font.BOLD, 12);
		}
		return font.deriveFont(Font.BOLD, 12.0f);
	}

	private String indentedMetricName(RenderMetrics.MetricRow row)
	{
		int spaces = Math.max(0, row.depth) * 2;
		StringBuilder builder = new StringBuilder(spaces + row.name.length());
		for (int i = 0; i < spaces; i++)
		{
			builder.append(' ');
		}
		builder.append(row.name);
		return builder.toString();
	}

	private int[] metricColumnPositions(int firstColumnX, int[] columnWidths, int gap)
	{
		int[] columnX = new int[columnWidths.length];
		int x = firstColumnX;
		for (int column = 0; column < columnWidths.length; column++)
		{
			columnX[column] = x;
			x += columnWidths[column] + gap;
		}
		return columnX;
	}

	private boolean[] highestTotalTimeRows(List<RenderMetrics.MetricRow> rows)
	{
		boolean[] hotspots = new boolean[rows.size()];
		List<Integer> candidates = new ArrayList<>();
		for (int index = 0; index < rows.size(); index++)
		{
			RenderMetrics.MetricRow row = rows.get(index);
			if (row != null && row.depth > 0)
			{
				candidates.add(index);
			}
		}
		candidates.sort(Comparator.comparingDouble((Integer index) -> rows.get(index).percentOfOverall).reversed());
		for (int index = 0; index < Math.min(HOTSPOT_METRIC_COUNT, candidates.size()); index++)
		{
			hotspots[candidates.get(index)] = true;
		}
		return hotspots;
	}

	private String[] metricValues(RenderMetrics.MetricRow row)
	{
		return new String[]
		{
			indentedMetricName(row),
			String.format(Locale.ROOT, "%.1f", row.minMillis),
			String.format(Locale.ROOT, "%.1f", row.avgMillis),
			String.format(Locale.ROOT, "%.1f", row.maxMillis),
			String.format(Locale.ROOT, "%.1f%%", row.percentOfOverall)
		};
	}

	private Color frameRedrawColor(RenderDebug renderDebug)
	{
		int seed = renderDebug.redrawColorSeed;
		
		int pattern = Math.floorMod(seed, 7);
		
		int red = 0;
		int green = 0;
		int blue = 0;
		
		switch (pattern)
		{
			case 0: red = brightColorChannel(seed, 0); break;
			case 1: green = brightColorChannel(seed, 8); break;
			case 2: blue = brightColorChannel(seed, 16); break;
			case 3:
				red = brightColorChannel(seed, 0);
				green = brightColorChannel(seed, 8);
				break;
			case 4:
			case 6:
				red = brightColorChannel(seed, 0);
				blue = brightColorChannel(seed, 8);
				break;
			case 5:
				green = brightColorChannel(seed, 0);
				blue = brightColorChannel(seed, 8);
				break;
		}

		return new Color(red, green, blue, 255);
	}

	private static int brightColorChannel(int seed, int shift)
	{
		return 192 + Math.floorMod(seed >> shift, 64);
	}

	static Color readyToRedrawColor(double score, double minScore, double maxScore)
	{
		if (!Double.isFinite(score) || !Double.isFinite(minScore) || !Double.isFinite(maxScore))
		{
			return READY_TO_REDRAW_MAGENTA;
		}

		double ratio = maxScore <= minScore ? 1.0d : (score - minScore) / (maxScore - minScore);
		ratio = Math.max(0.0d, Math.min(1.0d, ratio));
		int red = interpolate(READY_TO_REDRAW_LOW_PRIORITY.getRed(), READY_TO_REDRAW_MAGENTA.getRed(), ratio);
		int blue = interpolate(READY_TO_REDRAW_LOW_PRIORITY.getBlue(), READY_TO_REDRAW_MAGENTA.getBlue(), ratio);
		return new Color(red, 0, blue, 255);
	}

	private static int interpolate(int low, int high, double ratio)
	{
		return low + (int) Math.round((high - low) * ratio);
	}

	private void drawCenteredText(Graphics2D graphics, String text, int centerX, int centerY)
	{
		Font font = graphics.getFont().deriveFont(Font.BOLD, 12.0f);
		Font oldFont = graphics.getFont();
		graphics.setFont(font);
		FontMetrics metrics = graphics.getFontMetrics();
		int padding = 3;
		int width = metrics.stringWidth(text);
		int height = metrics.getHeight();
		int x = centerX - (width / 2);
		int y = centerY - (height / 2);

		graphics.setColor(TEXT_BACKGROUND);
		graphics.fillRect(x - padding, y - padding, width + (padding * 2), height + (padding * 2));
		graphics.setColor(TEXT_FOREGROUND);
		graphics.drawString(text, x, y + metrics.getAscent());
		graphics.setFont(oldFont);
	}

	private void drawRedrawReasons(Graphics2D graphics, String reasons, Rectangle bounds)
	{
		if (bounds.width <= 8 || bounds.height <= 8)
		{
			return;
		}
		Font font = graphics.getFont().deriveFont(Font.BOLD, 12.0f);
		String[] lines;
		int textHeight;
		do
		{
			FontMetrics metrics = graphics.getFontMetrics(font);
			lines = wrapReasonText(reasons, metrics, bounds.width - 8);
			textHeight = lines.length * metrics.getHeight();
			if (textHeight <= bounds.height - 8 || font.getSize() <= 7)
			{
				break;
			}
			font = font.deriveFont(font.getSize2D() - 1.0f);
		}
		while (true);
		Graphics2D labelGraphics = (Graphics2D) graphics.create();
		try
		{
			labelGraphics.clipRect(bounds.x + 2, bounds.y + 2, bounds.width - 4, bounds.height - 4);
			drawCenteredTextBlock(labelGraphics, lines, bounds.x + bounds.width / 2,
				bounds.y + Math.max(4, (bounds.height - textHeight) / 2), font);
		}
		finally
		{
			labelGraphics.dispose();
		}
	}

	static String[] wrapReasonText(String text, FontMetrics metrics, int maxWidth)
	{
		List<String> lines = new ArrayList<>();
		String line = "";
		for (String word : text.split(" "))
		{
			String candidate = line.isEmpty() ? word : line + " " + word;
			if (!line.isEmpty() && metrics.stringWidth(candidate) > maxWidth)
			{
				lines.add(line);
				line = "";
			}
			while (metrics.stringWidth(word) > maxWidth && word.length() > 1)
			{
				int end = word.length() - 1;
				while (end > 1 && metrics.stringWidth(word.substring(0, end)) > maxWidth)
				{
					end--;
				}
				lines.add(word.substring(0, end));
				word = word.substring(end);
			}
			line = line.isEmpty() ? word : line + " " + word;
		}
		if (!line.isEmpty())
		{
			lines.add(line);
		}
		return lines.toArray(new String[0]);
	}

	private void drawCenteredTextBlock(Graphics2D graphics, String[] lines, int centerX, int topY, Font font)
	{
		if (lines == null || lines.length == 0)
		{
			return;
		}

		Font oldFont = graphics.getFont();
		graphics.setFont(font);
		FontMetrics metrics = graphics.getFontMetrics();
		int padding = 3;
		int lineHeight = metrics.getHeight();
		int maxWidth = 0;
		for (String line : lines)
		{
			if (line != null)
			{
				maxWidth = Math.max(maxWidth, metrics.stringWidth(line));
			}
		}

		int totalHeight = lineHeight * lines.length;
		int x = centerX - (maxWidth / 2);
		int y = topY;
		graphics.setColor(TEXT_BACKGROUND);
		graphics.fillRect(x - padding, y - padding, maxWidth + (padding * 2), totalHeight + (padding * 2));
		graphics.setColor(TEXT_FOREGROUND);
		for (int i = 0; i < lines.length; i++)
		{
			String line = lines[i];
			if (line == null)
			{
				continue;
			}

			int lineX = centerX - (metrics.stringWidth(line) / 2);
			int lineY = y + (i * lineHeight) + metrics.getAscent();
			graphics.drawString(line, lineX, lineY);
		}
		graphics.setFont(oldFont);
	}

	@RequiredArgsConstructor(access = lombok.AccessLevel.PACKAGE)
	static final class RenderDebug
	{
		private final DrawGeometry geometry;
		private final int paintOrder;
		private final int redrawOutlineWidth;
		private final int redrawColorSeed;
		private final boolean readyToRedraw;
		private final Color readyToRedrawColor;
		private final Collection<RedrawReason> redrawReasons;

	}

	@RequiredArgsConstructor(access = lombok.AccessLevel.PRIVATE)
	public static final class FrameDebugInfo
	{
		final int animationId;
		final int animationFrame;
		final int forcedAnimationFrame;
		final int poseFrame;
		final int forcedPoseFrame;


		public static FrameDebugInfo of(int animationId, int animationFrame, int forcedAnimationFrame)
		{
			return new FrameDebugInfo(animationId, animationFrame, forcedAnimationFrame, -1, -1);
		}
	}
}
