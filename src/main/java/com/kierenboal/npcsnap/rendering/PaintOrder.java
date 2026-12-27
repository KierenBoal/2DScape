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
        List<List<Entry<T>>> byRoot = new ArrayList<>(size);
        for(int i=0; i<size; i++){
            parent[i] = i;
            byRoot.add(null);
        }

        for(int i=0; i<size; i++){
            var left = entries.get(i).bounds;
            if(left == null) continue;

            for(int j=i+1; j<size; j++){
                var right = entries.get(j).bounds;
                if(right != null && left.intersects(right)) union(parent, i, j);
            }
        }

        for(int i=0; i<size; i++){
            int root = find(parent, i);
            List<Entry<T>> members = byRoot.get(root);
            if(members == null){
                members = new ArrayList<>();
                byRoot.set(root, members);
            }
            members.add(entries.get(i));
        }

        List<Group<T>> groups = new ArrayList<>();
        for(var members : byRoot){
            if(members != null) groups.add(Group.of(sortWithinGroup(members)));
        }

        groups.sort(Comparator
            .comparingDouble(Group<T>::getDepth).reversed()
            .thenComparingInt(Group::getTopY)
            .thenComparingLong(Group::getStableOrder));

        List<T> ordered = new ArrayList<>(size);
        for(var group : groups){
            for(var entry : group.entries) ordered.add(entry.value);
        }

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
        int firstDifferentPriority = 1;
        while(firstDifferentPriority < entries.size()
            && entries.get(firstDifferentPriority).renderPriority == entries.get(0).renderPriority)
            firstDifferentPriority++;
        if(firstDifferentPriority >= entries.size()) return;

        Map<Long, TileLayers> byTile = new HashMap<>();
        for(int i=0; i < entries.size(); i++){
            Entry<T> entry = entries.get(i);
            if(entry.priorityGroup == NO_PRIORITY_GROUP || entry.renderPriority == RENDER_PRIORITY_GROUND_ITEM)
                continue;
            TileLayers layers = byTile.computeIfAbsent(entry.priorityGroup, tile -> new TileLayers());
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
            Entry<T> entry = entries.get(i);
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
            int conflictsChange = 0;
            int bestChange = 0;
            for(int i=next; i < entries.size(); i++){
                conflictsChange += compareByDepth(entries.get(i), projectile) <= 0 ? -1 : 1;
                if(conflictsChange <= bestChange){
                    bestChange = conflictsChange;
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
        int root = index;
        while(parent[root] != root) root = parent[root];

        while(parent[index] != index){
            int next = parent[index];
            parent[index] = root;
            index = next;
        }

        return root;
    }

    private void union(int[] parent, int left, int right){
        int leftRoot = find(parent, left);
        int rightRoot = find(parent, right);
        if(leftRoot != rightRoot) parent[rightRoot] = leftRoot;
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

    @RequiredArgsConstructor
    private static final class Group<T> {
        private final List<Entry<T>> entries;
        private final double depth;
        private final int topY;
        private final long stableOrder;

        private static <T> Group<T> of(List<Entry<T>> entries){
            double maxDepth = Double.NEGATIVE_INFINITY;
            int minTopY = Integer.MAX_VALUE;
            long minStableOrder = Long.MAX_VALUE;
            for(var entry : entries){
                maxDepth = Math.max(maxDepth, entry.depth);
                minTopY = Math.min(minTopY, entry.bounds != null ? entry.bounds.y : entry.screenBottomY);
                minStableOrder = Math.min(minStableOrder, entry.stableOrder);
            }

            return new Group<>(entries, maxDepth, minTopY, minStableOrder);
        }

        private double getDepth(){ return depth; }

        private int getTopY(){ return topY; }

        private long getStableOrder(){ return stableOrder; }
    }
}
