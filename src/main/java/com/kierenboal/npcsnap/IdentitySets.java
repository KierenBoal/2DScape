package com.kierenboal.npcsnap;

import java.util.*;

@lombok.experimental.UtilityClass
public class IdentitySets {
    public <T> Set<T> create(){
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

    public <T> Set<T> copyOf(Collection<? extends T> source){
        Set<T> copy = create();
        copy.addAll(source);
        return copy;
    }
}
