package com.kierenboal.npcsnap.state;

@lombok.experimental.UtilityClass
public class UpdateScore {
    public double compute(
        boolean hasCachedBillboard, boolean forceActorResizeRedraw, boolean ownerIsLocalPlayer,
        boolean ownerIsPriorityActor, boolean actorSpotAnimation, UpdateState state,
        UpdateSnapshot snapshot, int cycle, int queueIndex){
        double score = hasCachedBillboard ? 0 : 10_000;
        if(forceActorResizeRedraw) score += 100_000;
        if(ownerIsLocalPlayer) score += 6_000.0d;
        if(ownerIsPriorityActor) score += 8_000.0d;
        if(actorSpotAnimation) score += 2_500.0d;

        score += state.changeScore(snapshot);
        double depth = Math.max(0d, snapshot.depth);
        score += 8_000.0d/Math.max(128d, depth + 128d);
        score += Math.min(4_000.0d, state.cyclesSinceRedraw(cycle) * 160d);
        score += Math.min(3_000.0d, state.overdueCycles(cycle) * 220d);
        return score - queueIndex*0.01;
    }
}
