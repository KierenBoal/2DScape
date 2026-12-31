package com.kierenboal.npcsnap.state;

import java.awt.Color;
import java.util.*;
import java.util.function.LongSupplier;
import lombok.*;

public final class RenderMetrics {
    private static final long INTERVAL_NANOS = 500_000_000L;
    private final Stage root = new Stage("Overall"), inventory = new Stage("Inventory icons");
    private final List<Stage> nodes = new ArrayList<>(List.of(root, inventory));
    private final Timer noop = new Timer(null, false);
    private final Deque<Stage> stack = new ArrayDeque<>();
    private final LongSupplier nanoTime;
    private List<MetricRow> published = Collections.emptyList();
    private boolean enabled, sceneFinished;
    private long intervalStart = -1L;

    public RenderMetrics(){ this(System::nanoTime); }

    public RenderMetrics(LongSupplier nanoTime){
        this.nanoTime = nanoTime;
        root.children.add(inventory);
    }

    public void beginFrame(boolean enabled){
        if(!enabled && !this.enabled) return;
        long now = nanoTime.getAsLong();
        if(!enabled || !this.enabled || intervalStart < 0L){
            intervalStart = enabled ? now : -1L;
            resetInterval();
            published = Collections.emptyList();
        }

        this.enabled = enabled;
        sceneFinished = false;
        stack.clear();
        for(var node : nodes){
            node.start = node.elapsed = 0L;
            node.touched = false;
        }
        if(enabled){
            root.start = now;
            root.touched = true;
            stack.push(root);
        }
    }

    public Timer time(String name){ return start(name, false); }

    // Sum separate passes within a frame, excluding the time between widget layers.
    public Timer timeInventory(String stage){ return start(stage, true); }

    private Timer start(String name, boolean itemPass){
        if(stack.isEmpty()) return noop;
        if(itemPass) inventory.touched = true;
        var node = child(itemPass ? inventory : stack.peek(), name);
        node.touched = true;
        node.start = nanoTime.getAsLong();
        stack.push(node);
        return new Timer(node, itemPass);
    }

    public void finishScene(){
        if(stack.isEmpty() || sceneFinished) return;
        root.elapsed = Math.max(0L, nanoTime.getAsLong()-root.start);
        sceneFinished = true;
    }

    public void finishFrame(){
        if(stack.isEmpty()) return;

        long now = nanoTime.getAsLong();
        if(!sceneFinished) root.elapsed = Math.max(0L, now - root.start);
        for(var node : nodes) if(node.touched) node.samples.accept(node.elapsed);
        if(now - intervalStart >= INTERVAL_NANOS){
            List<MetricRow> rows = new ArrayList<>();
            appendRows(root, 0, rows);
            published = rows;
            resetInterval();
            intervalStart = now;
        }
        stack.clear();
    }

    public List<MetricRow> rows(int maxRows){
        if(maxRows <= 0) return Collections.emptyList();
        return published.size() <= maxRows ? published : new ArrayList<>(published.subList(0, maxRows));
    }

    public boolean isEnabled(){ return enabled; }

    private void resetInterval(){
        for(var node : nodes) node.samples = new LongSummaryStatistics();
    }

    private Stage child(Stage parent, String name){
        for(var child : parent.children) if(child.name.equals(name)) return child;
        var child = new Stage(name);
        parent.children.add(child);
        nodes.add(child);
        return child;
    }

    private void appendRows(Stage node, int depth, List<MetricRow> rows){
        if(node.samples.getCount() == 0) return;
        var row = MetricRow.from(node, depth, root);
        if(depth == 0 || node == inventory || row.percentOfOverall >= 1) rows.add(row);
        if(node.children.isEmpty()) return;

        // Keep the inventory total in view even when the viewport clips the table.
        if(node == root) appendRows(inventory, 1, rows);
        node.children.sort(Comparator.comparingDouble((Stage child) -> child.samples.getAverage())
            .reversed().thenComparing(child -> child.name));
        for(var child : node.children) if(child != inventory) appendRows(child, depth+1, rows);
    }

    public static Color colorForName(String name){
        int hash = name != null ? name.hashCode() : 0;
        return new Color(brightChannel(hash), brightChannel(hash >> 8), brightChannel(hash >> 16));
    }

    private static int brightChannel(int value){ return 140 + Math.floorMod(value, 116); }

    @RequiredArgsConstructor(access=AccessLevel.PRIVATE)
    public static final class MetricRow {
        public final String name;
        public final int depth;
        public final double minMillis, avgMillis, maxMillis, percentOfOverall;
        public final Color color;

        private static MetricRow from(Stage node, int depth, Stage root){
            var stats = node.samples;
            long total = root.samples.getSum();
            double percent = total > 0 ? stats.getSum()*100d/total : 0d;
            return new MetricRow(node.name, depth, stats.getMin()/1e6, stats.getAverage()/1e6,
                stats.getMax()/1e6, percent, colorForName(node.name));
        }
    }

    @AllArgsConstructor(access=AccessLevel.PRIVATE)
    public final class Timer implements AutoCloseable {
        private Stage node;
        private final boolean itemPass;

        @Override public void close(){
            if(node == null || !enabled) return;
            long duration = Math.max(0L, nanoTime.getAsLong() - node.start);
            node.elapsed += duration;
            stack.remove(node);
            node = null;
            if(itemPass) inventory.elapsed += duration;
            if(sceneFinished && stack.peek() == root) root.elapsed += duration;
        }
    }

    @RequiredArgsConstructor
    private static final class Stage {
        private final String name;
        private final List<Stage> children = new ArrayList<>();
        private long elapsed, start;
        private LongSummaryStatistics samples = new LongSummaryStatistics();
        private boolean touched;
    }
}
