package com.kierenboal.npcsnap;

import java.awt.*;
import java.util.List;
import com.kierenboal.npcsnap.rendering.*;
import com.kierenboal.npcsnap.state.*;

import java.util.*;
import javax.inject.*;
import net.runelite.client.ui.FontManager;

import static java.lang.Math.*;

@Singleton
public class NpcSnapDebug {
    private static final Color BILLBOARD_RED = new Color(255,0,0,220);
    private static final Color READY_TO_REDRAW_MAGENTA = new Color(255,0,255,255);
    private static final Color READY_TO_REDRAW_LOW_PRIORITY = new Color(128,0,128,255);
    private static final Color TEXT_BACKGROUND = new Color(0,0,0,170);
    private static final Color TEXT_FOREGROUND = Color.WHITE;
    private static final Color METRIC_VALUE_FOREGROUND = new Color(220,220,220,255);
    private static final Color METRIC_HOTSPOT_FOREGROUND = new Color(255,80,80,255);
    private static final String[] METRIC_HEADERS = {"Method", "Min ms", "Avg ms", "Max ms", "% plugin"};
    private static final int HOTSPOT_METRIC_COUNT = 3;

    private final NpcSnapConfig config;

    // Rows are immutable and replaced together when a new timing snapshot is published.
    private final Map<RenderMetrics.MetricRow, String[]> metricLabels = new WeakHashMap<>();

    @Inject
    public NpcSnapDebug(NpcSnapConfig config){ this.config = config; }

    void recordBillboardRedraw(CachedBillboard current, Collection<RedrawReason> reasons){
        current.markDebugFrameRedrawn(reasons);
    }

    void drawShadowBounds(Graphics2D graphics, RenderResult shadow){
        if(!config.debugDrawBillboardOutline() || shadow == null) return;
        var color = graphics.getColor();
        var stroke = graphics.getStroke();
        try {
            graphics.setColor(Color.CYAN);
            graphics.setStroke(new BasicStroke(1));
            for(RenderResult layer = shadow; layer != null; layer = layer.shadow)
                if(layer.geometry != null) graphics.drawPolygon(layer.geometry.polygon());
        } finally {
            graphics.setColor(color);
            graphics.setStroke(stroke);
        }
    }

    void drawBillboardDebugForeground(Graphics2D graphics, RenderDebug detail){
        Rectangle bounds = detail.geometry != null ? detail.geometry.bounds : null;
        if(bounds == null) return;

        boolean drawBounds = config.debugDrawBillboardOutline();
        if(drawBounds){
            if(detail.geometry.isSheared() || detail.geometry.projectedQuad != null){
                var stroke = graphics.getStroke();
                graphics.setStroke(new BasicStroke(1));
                graphics.setColor(BILLBOARD_RED);
                graphics.drawPolygon(detail.geometry.polygon());
                graphics.setStroke(stroke);
            } else {
                drawDebugRect(graphics, bounds, 1,0,1, BILLBOARD_RED);
            }
        }

        if(config.debugShowFrameRedraws()){
            if(detail.readyToRedraw){
                Color color = detail.readyToRedrawColor != null ? detail.readyToRedrawColor : READY_TO_REDRAW_MAGENTA;
                drawDebugRect(graphics, bounds, 2,-2,4, color);
            }
            int width = detail.redrawOutlineWidth;
            if(width > 0){
                drawDebugRect(graphics, bounds, width, width/2, -width, frameRedrawColor(detail));
                String reasons = RedrawReason.format(detail.redrawReasons);
                if(!reasons.isEmpty()) drawRedrawReasons(graphics, reasons, bounds);
            }
        }

        if(drawBounds){
            drawCenteredText(graphics, Integer.toString(detail.paintOrder),
                bounds.x + bounds.width/2, bounds.y + bounds.height/2);
        }
    }

    private static void drawDebugRect(Graphics2D graphics, Rectangle bounds, int strokeWidth, int inset, int sizeChange, Color color){
        var stroke = graphics.getStroke();
        graphics.setStroke(new BasicStroke(strokeWidth));
        graphics.setColor(color);
        graphics.drawRect(bounds.x + inset, bounds.y + inset, bounds.width + sizeChange, bounds.height + sizeChange);
        graphics.setStroke(stroke);
    }

    void drawPerformanceMetrics(Graphics2D graphics, Rectangle viewport, List<RenderMetrics.MetricRow> rows){
        if(graphics == null || viewport == null || rows == null) return;
        var clipped = (Graphics2D) graphics.create();
        try {
            clipped.clip(new Rectangle(viewport.x+8, viewport.y+8,
                max(0, viewport.width-16), max(0, viewport.height-16)));
            clipped.setFont(metricsFont());
            clipped.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            clipped.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
            if(rows.isEmpty()){
                drawPerformanceCalculating(clipped, viewport);
            } else {
                drawPerformanceTable(clipped, viewport, rows);
            }
        } finally {
            clipped.dispose();
        }
    }

    private void drawPerformanceTable(Graphics2D graphics, Rectangle viewport, List<RenderMetrics.MetricRow> rows){
        var metrics = graphics.getFontMetrics();
        int padding = 5;
        int gap = 12;
        int lineHeight = metrics.getHeight();
        int capacity = max(0, (viewport.height-16 - padding*2) / max(1, lineHeight) - 1);
        rows = rows.subList(0, min(rows.size(), capacity));
        int[] columnWidths = new int[METRIC_HEADERS.length];
        for(int column=0; column<METRIC_HEADERS.length; column++)
            columnWidths[column] = metrics.stringWidth(METRIC_HEADERS[column]);
        for(var row : rows){
            String[] values = metricLabels.computeIfAbsent(row, this::metricValues);
            for(int column=0; column<values.length; column++)
                columnWidths[column] = max(columnWidths[column], metrics.stringWidth(values[column]));
        }

        int x = viewport.x+8, y = viewport.y+8;
        int[] columnX = new int[columnWidths.length];
        int nextX = x + padding;
        for(int column=0; column<columnWidths.length; column++){
            columnX[column] = nextX;
            nextX += columnWidths[column] + gap;
        }
        int height = lineHeight*(rows.size() + 1) + padding*2;
        graphics.setColor(TEXT_BACKGROUND);
        graphics.fillRect(x, y, nextX - x + padding - gap, height);
        int headerY = y + padding + metrics.getAscent();
        graphics.setColor(METRIC_VALUE_FOREGROUND);
        for(int column=0; column<METRIC_HEADERS.length; column++)
            graphics.drawString(METRIC_HEADERS[column], columnX[column], headerY);
        boolean[] hotspotRows = highestTotalTimeRows(rows);
        for(int i=0; i < rows.size(); i++){
            var row = rows.get(i);
            if(row == null) continue;

            int lineY = headerY + (i+1) * lineHeight;
            graphics.setColor(row.color);
            String[] values = metricLabels.computeIfAbsent(row, this::metricValues);
            graphics.drawString(values[0], columnX[0], lineY);
            for(int column=1; column<values.length; column++){
                graphics.setColor(column == values.length-1 && hotspotRows[i] ? METRIC_HOTSPOT_FOREGROUND : METRIC_VALUE_FOREGROUND);
                graphics.drawString(values[column], columnX[column], lineY);
            }
        }
    }

    private void drawPerformanceCalculating(Graphics2D graphics, Rectangle viewport){
        var metrics = graphics.getFontMetrics();
        String text = "Calculating...";
        int padding = 5;
        int x = viewport.x+8;
        int y = viewport.y+8;
        textBox(graphics, x + padding, y + padding, metrics.stringWidth(text), metrics.getHeight(), padding);
        graphics.drawString(text, x + padding, y + padding + metrics.getAscent());
    }

    private Font metricsFont(){
        Font font = FontManager.getDefaultBoldFont();
        if(font == null) font = FontManager.getDefaultFont();
        if(font == null) font = new Font(Font.SANS_SERIF, Font.BOLD, 12);
        return font.deriveFont(Font.BOLD, 12f);
    }

    private String indentedMetricName(RenderMetrics.MetricRow row){
        return " ".repeat(max(0, row.depth) * 2) + row.name;
    }

    private boolean[] highestTotalTimeRows(List<RenderMetrics.MetricRow> rows){
        boolean[] hotspots = new boolean[rows.size()];
        List<Integer> candidates = new ArrayList<>();
        for(int index=0; index < rows.size(); index++){
            var row = rows.get(index);
            if(row != null && row.depth > 0) candidates.add(index);
        }
        candidates.sort(Comparator.comparingDouble((Integer index) -> rows.get(index).percentOfOverall).reversed());
        for(int index=0; index < min(HOTSPOT_METRIC_COUNT, candidates.size()); index++)
            hotspots[candidates.get(index)] = true;
        return hotspots;
    }

    private String[] metricValues(RenderMetrics.MetricRow row){
        return new String[] {
            indentedMetricName(row),
            String.format(Locale.ROOT, "%.1f", row.minMillis),
            String.format(Locale.ROOT, "%.1f", row.avgMillis),
            String.format(Locale.ROOT, "%.1f", row.maxMillis),
            String.format(Locale.ROOT, "%.1f%%", row.percentOfOverall)
        };
    }

    private Color frameRedrawColor(RenderDebug detail){
        int seed = detail.redrawColorSeed;
        int first = brightChannel(seed, 0);
        int second = brightChannel(seed, 8);
        switch(floorMod(seed, 7)){
            case 0: return new Color(first, 0,0);
            case 1: return new Color(0, second, 0);
            case 2: return new Color(0,0, brightChannel(seed, 16));
            case 3: return new Color(first, second, 0);
            case 5: return new Color(0, first, second);
            default: return new Color(first, 0, second);
        }
    }

    private static int brightChannel(int seed, int shift){ return 192 + floorMod(seed >> shift, 64); }

    static Color readyToRedrawColor(double score, double minScore, double maxScore){
        if(!Double.isFinite(score) || !Double.isFinite(minScore) || !Double.isFinite(maxScore))
            return READY_TO_REDRAW_MAGENTA;

        double ratio = maxScore <= minScore ? 1d : (score - minScore) / (maxScore - minScore);
        ratio = max(0d, min(1d, ratio));
        int red = interpolate(READY_TO_REDRAW_LOW_PRIORITY.getRed(), READY_TO_REDRAW_MAGENTA.getRed(), ratio);
        int blue = interpolate(READY_TO_REDRAW_LOW_PRIORITY.getBlue(), READY_TO_REDRAW_MAGENTA.getBlue(), ratio);
        return new Color(red, 0, blue, 255);
    }

    private static int interpolate(int low, int high, double ratio){
        return low + (int)round((high - low) * ratio);
    }

    private static void textBox(Graphics2D graphics, int x, int y, int width, int height, int padding){
        graphics.setColor(TEXT_BACKGROUND);
        graphics.fillRect(x - padding, y - padding, width + padding*2, height + padding*2);
        graphics.setColor(TEXT_FOREGROUND);
    }

    private void drawCenteredText(Graphics2D graphics, String text, int centerX, int centerY){
        Font font = graphics.getFont().deriveFont(Font.BOLD, 12f);
        int y = centerY - graphics.getFontMetrics(font).getHeight() / 2;
        drawTextBlock(graphics, new String[] {text}, centerX, y, font);
    }

    private void drawRedrawReasons(Graphics2D graphics, String reasons, Rectangle bounds){
        if(bounds.width <= 8 || bounds.height <= 8) return;
        Font font = graphics.getFont().deriveFont(Font.BOLD, 12f);
        String[] lines;
        int textHeight;
        do {
            var metrics = graphics.getFontMetrics(font);
            lines = wrapReasonText(reasons, metrics, bounds.width-8);
            textHeight = lines.length*metrics.getHeight();
            if(textHeight <= bounds.height-8 || font.getSize() <= 7) break;
            font = font.deriveFont(font.getSize2D() - 1f);
        }
        while(true);
        var labelGraphics = (Graphics2D) graphics.create();
        try {
            labelGraphics.clipRect(bounds.x+2, bounds.y+2, bounds.width-4, bounds.height-4);
            drawTextBlock(labelGraphics, lines, bounds.x + bounds.width/2,
                bounds.y + max(4, (bounds.height - textHeight) / 2), font);
        } finally {
            labelGraphics.dispose();
        }
    }

    static String[] wrapReasonText(String text, FontMetrics metrics, int maxWidth){
        List<String> lines = new ArrayList<>();
        String line = "";
        for(String word : text.split(" ")){
            String candidate = line.isEmpty() ? word : line + " " + word;
            if(!line.isEmpty() && metrics.stringWidth(candidate) > maxWidth){
                lines.add(line);
                line = "";
            }
            while(metrics.stringWidth(word) > maxWidth && word.length() > 1){
                int end = word.length() - 1;
                while(end > 1 && metrics.stringWidth(word.substring(0, end)) > maxWidth) end--;
                lines.add(word.substring(0, end));
                word = word.substring(end);
            }
            line = line.isEmpty() ? word : line + " " + word;
        }
        if(!line.isEmpty()) lines.add(line);
        return lines.toArray(new String[0]);
    }

    private void drawTextBlock(Graphics2D graphics, String[] lines, int centerX, int topY, Font font){
        if(lines.length == 0) return;

        var oldFont = graphics.getFont();
        graphics.setFont(font);
        var metrics = graphics.getFontMetrics();
        int padding = 3;
        int lineHeight = metrics.getHeight();
        int maxWidth = 0;
        for(String line : lines) maxWidth = max(maxWidth, metrics.stringWidth(line));

        int totalHeight = lineHeight*lines.length;
        textBox(graphics, centerX - maxWidth/2, topY, maxWidth, totalHeight, padding);
        for(int i=0; i<lines.length; i++){
            String line = lines[i];
            int lineX = centerX - metrics.stringWidth(line) / 2;
            int lineY = topY + i*lineHeight + metrics.getAscent();
            graphics.drawString(line, lineX, lineY);
        }
        graphics.setFont(oldFont);
    }

    @lombok.RequiredArgsConstructor(access=lombok.AccessLevel.PACKAGE)
    static final class RenderDebug {
        private final DrawGeometry geometry;
        private final int paintOrder, redrawOutlineWidth, redrawColorSeed;
        private final boolean readyToRedraw;
        private final Color readyToRedrawColor;
        private final Collection<RedrawReason> redrawReasons;

    }
}
