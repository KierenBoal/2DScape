package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.IdentitySets;
import java.util.Set;

/**
 * Tracks renderables observed by the renderer across two frame buffers.
 *
 * <p>GPU rendering can call the draw callbacks concurrently. The identity
 * sets therefore need a small, explicit critical section around both writes
 * and frame rollover.</p>
 */
public final class FrameRenderableTracker<T> {
    private final Object lock = new Object();
    private Set<T> current = IdentitySets.create();
    private Set<T> previous = IdentitySets.create();

    public void record(T entity){
        if(entity == null) return;

        synchronized(lock){
            current.add(entity);
        }
    }

    public void clear(){
        synchronized(lock){
            current.clear();
            previous.clear();
        }
    }

    public void advanceFrame(){
        synchronized(lock){
            Set<T> oldPrevious = previous;
            previous = current;
            current = oldPrevious;
            current.clear();
        }
    }

    public boolean containsCurrent(T entity){
        if(entity == null) return false;

        synchronized(lock){
            return current.contains(entity);
        }
    }

    public boolean containsPrevious(T entity){
        if(entity == null) return false;

        synchronized(lock){
            return previous.contains(entity);
        }
    }

    public Set<T> previousSnapshot(){
        synchronized(lock){
            return IdentitySets.copyOf(previous);
        }
    }
}
