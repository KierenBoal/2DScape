package com.kierenboal.npcsnap.rendering;

import static com.kierenboal.npcsnap.BillboardConstants.*;
import java.awt.Rectangle;
import java.util.*;
import lombok.*;

@lombok.experimental.UtilityClass
public class PaintOrder {
    public final long NO_PRIORITY_GROUP = Long.MIN_VALUE;

    public <T> List<T> sort(List<Entry<T>> entries){
        if(entries.isEmpty()) return new ArrayList<>();

        int size = entries.size();
        int[] parent = new int[size];
        Arrays.setAll(parent, i -> i);
        for(int i=0; i<size; i++){
            var left = entries.get(i).bounds;
            if(left == null) continue;

            for(int j=i+1; j<size; j++){
                var right = entries.get(j).bounds;
                if(right != null && left.intersects(right)) parent[find(parent, j)] = find(parent, i);
            }
        }

        // Keep root order for ties, independent of the order entries joined each group.
        List<Group<T>> groups = new ArrayList<>(Collections.nCopies(size, null));
        for(int i=0; i<size; i++){
            int root = find(parent, i);
            if(groups.get(root) == null) groups.set(root, new Group<>());
            groups.get(root).add(entries.get(i));
        }
        groups.removeIf(Objects::isNull);
        groups.sort(Comparator.comparingDouble((Group<T> g) -> g.depth).reversed()
            .thenComparingInt(g -> g.top).thenComparingLong(g -> g.order));

        List<T> ordered = new ArrayList<>(size);
        for(var group : groups)
            for(var entry : sortWithinGroup(group.entries)) ordered.add(entry.value);
        return ordered;
    }

    private <T> List<Entry<T>> sortWithinGroup(List<Entry<T>> entries){
        if(entries.size() < 2) return entries;

        List<Entry<T>> projectiles = new ArrayList<>();
        entries.removeIf(entry -> {
            if(!entry.depthFirst) return false;
            projectiles.add(entry);
            return true;
        });
        entries.sort(PaintOrder::compareByScreenBottom);
        applyTilePriorities(entries);
        return projectiles.isEmpty() ? entries : insertProjectilesByDepth(entries, projectiles);
    }

    private <T> void applyTilePriorities(List<Entry<T>> entries){
        // A group of only players and NPCs needs no tile buckets.
        if(entries.size() < 2) return;
        int first = entries.get(0).renderPriority, same = 1;
        while(same < entries.size() && entries.get(same).renderPriority == first) same++;
        if(same == entries.size()) return;

        Map<Long, TileLayers> byTile = new HashMap<>();
        for(int i=0; i < entries.size(); i++){
            var entry = entries.get(i);
            if(entry.priorityGroup == NO_PRIORITY_GROUP || entry.renderPriority == RENDER_PRIORITY_GROUND_ITEM)
                continue;
            var layers = byTile.computeIfAbsent(entry.priorityGroup, tile -> new TileLayers());
            if(entry.renderPriority == RENDER_PRIORITY_ACTOR){
                layers.firstActor = Math.min(layers.firstActor, i);
                layers.lastActor = i;
            } else if(entry.renderPriority == RENDER_PRIORITY_EFFECT){
                layers.firstEffect = Math.min(layers.firstEffect, i);
            }
        }

        // Leave room between original positions for items and effects that need to move.
        // Actors keep their screen order, even when another tile shares the overlap group.
        Map<Entry<T>, Integer> positions = new HashMap<>();
        boolean moved = false;
        for(int i=0; i < entries.size(); i++){
            var entry = entries.get(i);
            int position = 2*i;
            var layers = byTile.get(entry.priorityGroup);
            if(layers != null && entry.renderPriority == RENDER_PRIORITY_GROUND_ITEM){
                int firstAbove = layers.lastActor >= 0 ? layers.firstActor : layers.firstEffect;
                if(firstAbove < i) position = 2*firstAbove-1;
            } else if(layers != null && entry.renderPriority == RENDER_PRIORITY_EFFECT && i < layers.lastActor){
                position = 2*layers.lastActor+1;
            }
            moved |= position != 2*i;
            positions.put(entry, position);
        }
        if(moved) entries.sort(Comparator.comparingInt(positions::get));
    }

    private static final class TileLayers {
        private int firstActor = Integer.MAX_VALUE;
        private int firstEffect = Integer.MAX_VALUE;
        private int lastActor = -1;
    }

    private <T> List<Entry<T>> insertProjectilesByDepth(List<Entry<T>> entries, List<Entry<T>> projectiles){
        projectiles.sort(PaintOrder::compareByDepth);
        List<Entry<T>> ordered = new ArrayList<>(entries.size() + projectiles.size());
        int next = 0;
        for(var projectile : projectiles){
            // Keep the established sprite order. Choose the slot with the fewest depth conflicts,
            // preferring the foreground when two slots fit equally well.
            int slot = next;
            int change = 0, best = 0;
            for(int i=next; i < entries.size(); i++){
                change += compareByDepth(entries.get(i), projectile) <= 0 ? -1 : 1;
                if(change <= best){
                    best = change;
                    slot = i+1;
                }
            }
            while(next < slot) ordered.add(entries.get(next++));
            ordered.add(projectile);
        }
        ordered.addAll(entries.subList(next, entries.size()));
        return ordered;
    }

    private int compareByDepth(Entry<?> left, Entry<?> right){
        int byDepth = Double.compare(right.depth, left.depth);
        return byDepth != 0 ? byDepth : compareByScreenBottom(left, right);
    }

    private int compareByScreenBottom(Entry<?> left, Entry<?> right){
        int byBottom = Integer.compare(left.screenBottomY, right.screenBottomY);
        if(byBottom != 0) return byBottom;

        int byDepth = Double.compare(right.depth, left.depth);
        if(byDepth != 0) return byDepth;

        return Long.compare(left.stableOrder, right.stableOrder);
    }

    private int find(int[] parent, int index){
        while(index != parent[index]){
            parent[index] = parent[parent[index]];
            index = parent[index];
        }
        return index;
    }

    @RequiredArgsConstructor
    public static final class Entry<T> {
        private final T value;
        private final Rectangle bounds;
        private final int renderPriority;
        private final long priorityGroup;
        private final int screenBottomY;
        private final double depth;
        private final boolean depthFirst;
        private final long stableOrder;

    }

    private static final class Group<T> {
        final List<Entry<T>> entries = new ArrayList<>();
        double depth = Double.NEGATIVE_INFINITY;
        int top = Integer.MAX_VALUE;
        long order = Long.MAX_VALUE;

        void add(Entry<T> entry){
            entries.add(entry);
            depth = Math.max(depth, entry.depth);
            top = Math.min(top, entry.bounds == null ? entry.screenBottomY : entry.bounds.y);
            order = Math.min(order, entry.stableOrder);
        }
    }
}
