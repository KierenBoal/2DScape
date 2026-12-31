package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.IdentitySets;
import java.util.Set;
import lombok.Synchronized;

/**
 * Tracks renderables observed by the renderer across two frame buffers.
 *
 * <p>GPU rendering can call the draw callbacks concurrently. The identity
 * sets therefore need a small, explicit critical section around both writes
 * and frame rollover.</p>
 */
public final class FrameRenderableTracker<T> {
    private Set<T> current = IdentitySets.create(), previous = IdentitySets.create();

    @Synchronized public void record(T entity){
        if(entity != null) current.add(entity);
    }

    @Synchronized public void clear(){
        current.clear();
        previous.clear();
    }

    @Synchronized public void advanceFrame(){
        var spare = previous;
        previous = current;
        current = spare;
        current.clear();
    }

    @Synchronized public boolean containsCurrent(T entity){ return current.contains(entity); }

    @Synchronized public boolean containsPrevious(T entity){ return previous.contains(entity); }

    @Synchronized public Set<T> previousSnapshot(){ return IdentitySets.copyOf(previous); }
}
