package com.kierenboal.npcsnap.state;

import java.awt.Color;
import java.util.*;
import java.util.function.LongSupplier;
import lombok.*;

public final class RenderMetrics {
    private static final long SNAPSHOT_INTERVAL_NANOS = 500_000_000L;
    private final MetricNode root = new MetricNode("Overall");
    private final MetricNode inventory = new MetricNode("Inventory icons");
    private final List<MetricNode> nodes = new ArrayList<>();
    private final Deque<MetricNode> stack = new ArrayDeque<>();
    private final LongSupplier nanoTime;
    private List<MetricRow> published = Collections.emptyList();
    private boolean enabled;
    private boolean sceneFinished;
    private long rootStartNanos = -1L;
    private long intervalStartNanos = -1L;

    public RenderMetrics(){ this(System::nanoTime); }

    public RenderMetrics(LongSupplier nanoTime){
        this.nanoTime = nanoTime;
        nodes.add(root);
        nodes.add(inventory);
        root.children.add(inventory);
    }

    public void beginFrame(boolean enabled){
        if(!enabled && !this.enabled) return;
        long now = nanoTime.getAsLong();
        if(!enabled || !this.enabled || intervalStartNanos < 0L){
            intervalStartNanos = enabled ? now : -1L;
            resetInterval();
            published = Collections.emptyList();
        }

        this.enabled = enabled;
        sceneFinished = false;
        stack.clear();
        for(var node : nodes){
            node.currentNanos = 0L;
            node.startNanos = 0L;
            node.touched = false;
        }
        rootStartNanos = enabled ? now : -1L;
        if(enabled){
            root.touched = true;
            stack.push(root);
        }
    }

    public Timer time(String name){
        if(!enabled || stack.isEmpty()) return Timer.NOOP;
        return start(child(stack.peek(), name), false);
    }

    // Sum separate passes within a frame, excluding the time between widget layers.
    public Timer timeInventory(String stage){
        if(!enabled || stack.isEmpty()) return Timer.NOOP;
        inventory.touched = true;
        return start(child(inventory, stage), true);
    }

    private Timer start(MetricNode node, boolean itemPass){
        node.touched = true;
        node.startNanos = nanoTime.getAsLong();
        stack.push(node);
        return new Timer(this, node, itemPass);
    }

    public void finishScene(){
        if(!enabled || stack.isEmpty() || sceneFinished) return;
        root.currentNanos = Math.max(0L, nanoTime.getAsLong()-rootStartNanos);
        sceneFinished = true;
    }

    public void finishFrame(){
        if(!enabled || stack.isEmpty()){
            stack.clear();
            return;
        }

        long now = nanoTime.getAsLong();
        if(!sceneFinished) root.currentNanos = Math.max(0L, now - rootStartNanos);
        recordFrame();
        if(now - intervalStartNanos >= SNAPSHOT_INTERVAL_NANOS){
            List<MetricRow> rows = new ArrayList<>();
            appendRows(root, 0, rows);
            published = rows;
            resetInterval();
            intervalStartNanos = now;
        }
        stack.clear();
    }

    public List<MetricRow> rows(int maxRows){
        if(!enabled || maxRows <= 0 || published.isEmpty()) return Collections.emptyList();

        if(published.size() <= maxRows) return published;

        return new ArrayList<>(published.subList(0, maxRows));
    }

    public boolean isEnabled(){ return enabled; }

    private void close(Timer timer){
        if(!enabled || timer == null || timer.node == null || timer.closed) return;

        timer.closed = true;
        var node = timer.node;
        long elapsed = Math.max(0L, nanoTime.getAsLong() - node.startNanos);
        node.currentNanos += elapsed;
        stack.remove(node);
        if(timer.itemPass) inventory.currentNanos += elapsed;
        if(sceneFinished && stack.peek() == root) root.currentNanos += elapsed;
    }

    private void resetInterval(){
        for(var node : nodes) node.samples = new LongSummaryStatistics();
    }

    private void recordFrame(){
        for(var node : nodes) if(node.touched) node.samples.accept(node.currentNanos);
    }

    private MetricNode child(MetricNode parent, String name){
        for(var child : parent.children) if(child.name.equals(name)) return child;
        var child = new MetricNode(name);
        parent.children.add(child);
        nodes.add(child);
        return child;
    }

    private void appendRows(MetricNode node, int depth, List<MetricRow> rows){
        if(node.samples.getCount() == 0) return;
        var row = MetricRow.from(node, depth, root);
        if(depth == 0 || node == inventory || row.percentOfOverall >= 1) rows.add(row);
        if(node.children.isEmpty()) return;

        // Keep the inventory total in view even when the viewport clips the table.
        if(node == root) appendRows(inventory, 1, rows);
        List<MetricNode> children = new ArrayList<>();
        for(var child : node.children) if(child != inventory && child.samples.getCount() > 0) children.add(child);
        children.sort(Comparator.comparingDouble((MetricNode child) -> child.samples.getAverage()).reversed().thenComparing(child -> child.name));
        for(var child : children) appendRows(child, depth+1, rows);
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

        private static MetricRow from(MetricNode node, int depth, MetricNode root){
            var stats = node.samples;
            long total = root.samples.getSum();
            double percent = total > 0 ? stats.getSum()*100d/total : 0d;
            return new MetricRow(node.name, depth, stats.getMin()/1e6, stats.getAverage()/1e6,
                stats.getMax()/1e6, percent, colorForName(node.name));
        }
    }

    @RequiredArgsConstructor(access=AccessLevel.PRIVATE)
    public static final class Timer implements AutoCloseable {
        private static final Timer NOOP = new Timer(null, null, false);
        private final RenderMetrics metrics;
        private final MetricNode node;
        private final boolean itemPass;
        private boolean closed;

        @Override public void close(){ if(metrics != null) metrics.close(this); }
    }

    @RequiredArgsConstructor
    private static final class MetricNode {
        private final String name;
        private final List<MetricNode> children = new ArrayList<>();
        private long currentNanos, startNanos;
        private LongSummaryStatistics samples = new LongSummaryStatistics();
        private boolean touched;
    }
}
