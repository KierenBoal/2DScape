package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.IdentitySets;
import java.util.*;
import net.runelite.api.Renderable;

@lombok.RequiredArgsConstructor
public final class FrameUpdatePlan {
    public final double qualityScale;
    public final EnumSet<RedrawReason> redrawReasons = EnumSet.noneOf(RedrawReason.class);
    public final UpdateState updateState;
    public final UpdateSnapshot snapshot;
    public final int gameCycle;
    public final double fullQualityScale, minimumAnimatedRedrawInterval;
    public final boolean forced;
    private boolean completed;
    private int expectedParts = 1;
    private Set<Renderable> successfulParts;

    public boolean isCompleted(){ return completed; }

    public void expectParts(int count){
        expectedParts = Math.max(1, count);
        if(expectedParts > 1 && successfulParts == null) successfulParts = IdentitySets.create();
    }

    public void partSucceeded(Renderable part){
        if(expectedParts == 1 || (successfulParts.add(part) && successfulParts.size() >= expectedParts))
            markRedrawSucceeded();
    }

    public void markRedrawSucceeded(){
        if(completed) return;
        completed = true;
        if(updateState != null){
            if(forced) updateState.resetCadence();
            updateState.advance(gameCycle, fullQualityScale, snapshot, minimumAnimatedRedrawInterval);
        }
    }
}

