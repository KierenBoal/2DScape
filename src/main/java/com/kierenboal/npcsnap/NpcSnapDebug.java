package com.kierenboal.npcsnap;

import java.awt.*;
import java.util.List;
import com.kierenboal.npcsnap.rendering.*;
import com.kierenboal.npcsnap.state.*;
import com.kierenboal.npcsnap.state.RenderMetrics.MetricRow;

import java.util.*;
import javax.inject.*;
import net.runelite.client.ui.FontManager;

import static java.lang.Math.*;

@Singleton
public class NpcSnapDebug {
    private static final Color BILLBOARD_RED = new Color(255,0,0,220);
    private static final Color READY_TO_REDRAW_LOW_PRIORITY = new Color(128,0,128,255);
    private static final Color TEXT_BACKGROUND = new Color(0,0,0,170);
    private static final Color TEXT_FOREGROUND = Color.WHITE;
    private static final Color METRIC_VALUE_FOREGROUND = new Color(220,220,220,255);
    private static final Color METRIC_HOTSPOT_FOREGROUND = new Color(255,80,80,255);
    private static final String[] METRIC_HEADERS = {"Method", "Min ms", "Avg ms", "Max ms", "% plugin"};
    private static final int HOTSPOT_METRIC_COUNT = 3;

    private final NpcSnapConfig config;

    // Rows are immutable and replaced together when a new timing snapshot is published.
    private List<MetricRow> visibleRows;
    private String[][] labels;
    private Set<MetricRow> hotspots;

    @Inject
    public NpcSnapDebug(NpcSnapConfig config){ this.config = config; }

    void draw(Graphics2D graphics, PreparedDraw draw, CachedBillboard cached){
        // Age debug state even with the overlay disabled, so re-enabling it cannot replay old redraws.
        int width = cached == null ? 0 : cached.consumeDebugRedrawOutlineWidth();
        Color ready = cached == null ? null : cached.consumeDebugFrameInvalidatedColor();
        if(!config.debugShowFrameRedraws() && !config.debugDrawBillboardOutline()) return;

        int seed = cached == null ? 0 : Long.hashCode(cached.lastRedrawMillis()) ^ System.identityHashCode(draw.request.renderable);
        drawBillboardDebugForeground(graphics, draw.geometry, draw.paintOrder, width, seed, ready,
            cached == null ? Collections.emptySet() : cached.debugRedrawReasons());
        drawShadowBounds(graphics, draw.shadow);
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

    void drawBillboardDebugForeground(Graphics2D graphics, DrawGeometry geometry, int order,
        int width, int seed, Color ready, Collection<RedrawReason> redrawReasons){
        Rectangle bounds = geometry != null ? geometry.bounds : null;
        if(bounds == null) return;

        boolean drawBounds = config.debugDrawBillboardOutline();
        if(drawBounds){
            if(geometry.isSheared() || geometry.projectedQuad != null){
                var stroke = graphics.getStroke();
                graphics.setStroke(new BasicStroke(1));
                graphics.setColor(BILLBOARD_RED);
                graphics.drawPolygon(geometry.polygon());
                graphics.setStroke(stroke);
            } else {
                drawDebugRect(graphics, bounds, 1,0,1, BILLBOARD_RED);
            }
        }

        if(config.debugShowFrameRedraws()){
            if(ready != null) drawDebugRect(graphics, bounds, 2,-2,4, ready);
            if(width > 0){
                drawDebugRect(graphics, bounds, width, width/2, -width, frameRedrawColor(seed));
                String reasons = RedrawReason.format(redrawReasons);
                if(!reasons.isEmpty()) drawRedrawReasons(graphics, reasons, bounds);
            }
        }

        if(drawBounds){
            drawCenteredText(graphics, Integer.toString(order),
                bounds.x + bounds.width/2, bounds.y + bounds.height/2);
        }
    }

    static void drawIconRedraw(Graphics2D graphics, Rectangle bounds, long built, long frame){
        long age = frame - built;
        if(age < 0 || age >= 3) return;
        var color = graphics.getColor();
        int width = 3 - (int)age;
        drawDebugRect(graphics, bounds, width, width/2, -width, frameRedrawColor(Long.hashCode(built)));
        graphics.setColor(color);
    }

    private static void drawDebugRect(Graphics2D graphics, Rectangle bounds, int strokeWidth, int inset, int sizeChange, Color color){
        var stroke = graphics.getStroke();
        graphics.setStroke(new BasicStroke(strokeWidth));
        graphics.setColor(color);
        graphics.drawRect(bounds.x + inset, bounds.y + inset, bounds.width + sizeChange, bounds.height + sizeChange);
        graphics.setStroke(stroke);
    }

    void drawPerformanceMetrics(Graphics2D graphics, Rectangle viewport, List<MetricRow> rows){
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

    private void drawPerformanceTable(Graphics2D graphics, Rectangle viewport, List<MetricRow> rows){
        var metrics = graphics.getFontMetrics();
        int padding = 5;
        int gap = 12;
        int lineHeight = metrics.getHeight();
        int capacity = max(0, (viewport.height-16 - padding*2) / max(1, lineHeight) - 1);
        rows = rows.subList(0, min(rows.size(), capacity));
        if(!rows.equals(visibleRows)){
            visibleRows = List.copyOf(rows);
            labels = new String[rows.size()+1][];
            labels[0] = METRIC_HEADERS;
            for(int i=0; i<rows.size(); i++) labels[i+1] = metricValues(rows.get(i));
            hotspots = new HashSet<>();
            rows.stream().filter(row -> row.depth > 0)
                .sorted(Comparator.comparingDouble((MetricRow row) -> row.percentOfOverall).reversed())
                .limit(HOTSPOT_METRIC_COUNT).forEachOrdered(hotspots::add);
        }

        int x = viewport.x+8, y = viewport.y+8;
        int[] left = new int[METRIC_HEADERS.length];
        int next = x + padding;
        for(int col=0; col<left.length; col++){
            int width = 0;
            for(var line : labels) width = max(width, metrics.stringWidth(line[col]));
            left[col] = next;
            next += width + gap;
        }
        graphics.setColor(TEXT_BACKGROUND);
        graphics.fillRect(x, y, next - x + padding - gap, lineHeight*labels.length + padding*2);
        int baseline = y + padding + metrics.getAscent();
        for(int i=0; i<labels.length; i++){
            graphics.setColor(i == 0 ? METRIC_VALUE_FOREGROUND : rows.get(i-1).color);
            for(int col=0; col<left.length; col++){
                if(col == 1) graphics.setColor(METRIC_VALUE_FOREGROUND);
                if(col == left.length-1 && i > 0 && hotspots.contains(rows.get(i-1))) graphics.setColor(METRIC_HOTSPOT_FOREGROUND);
                graphics.drawString(labels[i][col], left[col], baseline);
            }
            baseline += lineHeight;
        }
    }

    private void drawPerformanceCalculating(Graphics2D graphics, Rectangle viewport){
        var metrics = graphics.getFontMetrics();
        String text = "Calculating...";
        int x = viewport.x+13, y = viewport.y+13;
        textBox(graphics, x, y, metrics.stringWidth(text), metrics.getHeight(), 5);
        graphics.drawString(text, x, y + metrics.getAscent());
    }

    private Font metricsFont(){
        Font font = FontManager.getDefaultBoldFont();
        if(font == null) font = FontManager.getDefaultFont();
        if(font == null) font = new Font(Font.SANS_SERIF, Font.BOLD, 12);
        return font.deriveFont(Font.BOLD, 12f);
    }

    private String[] metricValues(MetricRow row){
        return new String[] {
            " ".repeat(max(0, row.depth)*2) + row.name,
            String.format(Locale.ROOT, "%.1f", row.minMillis),
            String.format(Locale.ROOT, "%.1f", row.avgMillis),
            String.format(Locale.ROOT, "%.1f", row.maxMillis),
            String.format(Locale.ROOT, "%.1f%%", row.percentOfOverall)
        };
    }

    private static Color frameRedrawColor(int seed){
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
            return Color.MAGENTA;

        double ratio = maxScore <= minScore ? 1d : (score - minScore) / (maxScore - minScore);
        ratio = max(0d, min(1d, ratio));
        int low = READY_TO_REDRAW_LOW_PRIORITY.getRed();
        int channel = low + (int)round((Color.MAGENTA.getRed() - low)*ratio);
        return new Color(channel, 0, channel);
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
}
