package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.targeting.TargetKey;
import java.util.*;
import java.util.function.ObjIntConsumer;

public final class UpdateQueue {
    private final Deque<Entry> order = new ArrayDeque<>();
    private final Map<TargetKey, Entry> entries = new HashMap<>();
    public double minScore, maxScore;

    @lombok.RequiredArgsConstructor
    public static final class Entry {
        public final TargetKey key;
        public final UpdateState state;
        // Rebuilt on every scoring pass, even when the game cycle has not advanced.
        public UpdateSnapshot snapshot;
        public FrameUpdatePlan plan;
        public double score;
    }

    public void clear(){
        order.clear();
        entries.clear();
    }

    public Entry get(TargetKey key){ return entries.get(key); }

    public void addFirst(TargetKey key, double quality){
        Entry entry = entries.get(key);
        if(entry == null){
            entry = new Entry(key, new UpdateState(quality));
            entries.put(key, entry);
            order.addFirst(entry);
        } else {
            // Duplicate new candidates keep their first position and last quality seed.
            entry.state.qualityScale = quality;
        }
    }

    public void prune(Set<TargetKey> validKeys){
        order.removeIf(entry -> {
            if(validKeys.contains(entry.key)) return false;
            entries.remove(entry.key);
            return true;
        });
    }

    public void prioritize(ObjIntConsumer<Entry> score, boolean debug){
        List<Entry> ranked = new ArrayList<>(order);
        minScore = Double.POSITIVE_INFINITY;
        maxScore = Double.NEGATIVE_INFINITY;
        for(int i=0; i < ranked.size(); i++){
            Entry entry = ranked.get(i);
            entry.plan = null;
            entry.snapshot = null;
            score.accept(entry, i);
            if(debug){
                minScore = Math.min(minScore, entry.score);
                maxScore = Math.max(maxScore, entry.score);
            }
        }
        // List.sort is stable, so tied scores retain the previous rotation.
        ranked.sort(Comparator.comparingDouble((Entry entry) -> entry.score).reversed());
        order.clear();
        order.addAll(ranked);
    }

    public int size(){ return order.size(); }

    public Entry rotateFirst(){
        Entry entry = order.removeFirst();
        order.addLast(entry);
        return entry;
    }
}
