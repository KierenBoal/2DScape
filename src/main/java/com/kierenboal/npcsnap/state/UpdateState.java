package com.kierenboal.npcsnap.state;

import static java.lang.Math.*;

import com.kierenboal.npcsnap.rendering.RenderQuality;
import static java.lang.Integer.MIN_VALUE;

public final class UpdateState {
    public double qualityScale;
    private double nextCycle = MIN_VALUE;
    private UpdateSnapshot captured;
    private double previousInterval;
    private int redrawCycle = MIN_VALUE;
    private UpdateSnapshot observed = UpdateSnapshot.empty();
    private UpdateSnapshot lastRedraw = UpdateSnapshot.empty();

    public UpdateState(double qualityScale){ this.qualityScale = qualityScale; }

    public boolean isReady(int cycle, boolean cached){ return !cached || cycle >= ceil(nextCycle - 1e-9); }

    double changeScore(UpdateSnapshot snapshot){
        if(snapshot == null) return 0;
        double score = 0;
        if(knownChanged(observed.modelStateHash, snapshot.modelStateHash)
            || knownChanged(lastRedraw.modelStateHash, snapshot.modelStateHash))
            score += 25_000;
        if(knownChanged(observed.animationHash, snapshot.animationHash)
            || knownChanged(lastRedraw.animationHash, snapshot.animationHash))
            score += 12_000;
        if(knownChanged(lastRedraw.viewHash, snapshot.viewHash)) score += 6_000;
        if(snapshot.hasPosition() && observed.hasPosition() && observed.positionKey != snapshot.positionKey){
            score += 1_200;
        } else if(knownChanged(observed.textureStateHash, snapshot.textureStateHash)
            || knownChanged(lastRedraw.textureStateHash, snapshot.textureStateHash) || snapshot.animated){
            score += 450;
        }
        return score;
    }

    private static boolean knownChanged(int previous, int current){
        return previous != MIN_VALUE && previous != current;
    }

    public boolean hasCaptureException(UpdateSnapshot snapshot, int resizePercent){
        return captured != null && snapshot != null
            && (captured.animationIdentityHash != snapshot.animationIdentityHash
                || captured.appearanceHash != snapshot.appearanceHash
                || captured.viewHash != snapshot.viewHash
                || (!snapshot.animated && captured.modelStateHash != snapshot.modelStateHash)
                || resized(snapshot, resizePercent));
    }

    public boolean resized(UpdateSnapshot snapshot, int percent){
        return captured != null && snapshot != null && snapshot.geometry != null
            && snapshot.geometry.exceeds(captured.geometry, percent);
    }

    public void resetCadence(){ nextCycle = MIN_VALUE; }

    public int cyclesSinceRedraw(int cycle){
        if(redrawCycle == MIN_VALUE) return 64;

        return max(0, cycle - redrawCycle);
    }

    public int overdueCycles(int cycle){
        if(nextCycle == MIN_VALUE) return cyclesSinceRedraw(cycle);

        return max(0, cycle - (int)ceil(nextCycle - 1e-9));
    }

    public void observe(UpdateSnapshot snapshot){
        if(snapshot == null) return;

        observed = snapshot;
    }

    public void defer(int cycle, int refreshInterval){ nextCycle = cycle + max(1, refreshInterval); }

    public void advance(int cycle, double fullQualityScale, UpdateSnapshot snapshot, double animatedInterval){
        double fullQuality = RenderQuality.clamp(fullQualityScale);
        double currentQuality = max(RenderQuality.MIN_RENDER_QUALITY, min(fullQuality, qualityScale));
        double interval = snapshot != null && snapshot.animated ? max(1d, animatedInterval) : 1d;
        boolean reset = captured == null || previousInterval != interval || !isReady(cycle, true)
            || hasCaptureException(snapshot, 0);
        if(reset || nextCycle == MIN_VALUE){
            nextCycle = cycle + interval;
        } else {
            // Preserve the fractional phase, skip missed deadlines, and never catch up in bursts.
            nextCycle += (floor((cycle - nextCycle) / interval) + 1) * interval;
        }
        nextCycle = max(cycle + 1d, nextCycle);
        previousInterval = interval;
        captured = snapshot;
        qualityScale = min(fullQuality, currentQuality*2d);
        redrawCycle = cycle;
        if(snapshot != null) lastRedraw = snapshot;
    }
}

