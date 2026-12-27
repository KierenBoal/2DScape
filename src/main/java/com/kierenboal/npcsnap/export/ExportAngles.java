package com.kierenboal.npcsnap.export;

import static com.kierenboal.npcsnap.rendering.SpriteAngles.*;
import java.util.*;

@lombok.experimental.UtilityClass
public class ExportAngles {
    public List<Integer> yaws(int count){
        count = Math.max(1, count);
        List<Integer> angles = new ArrayList<>(count);
        for(int i=0; i<count; i++)
            angles.add((int)((long)i*BILLBOARD_FULL_CIRCLE/count));
        return angles;
    }

    public List<Integer> pitches(int count, boolean groundItem){
        count = Math.max(1, count);
        int minimum = groundItem ? GROUND_ITEM_MIN_PITCH : 0;
        List<Integer> angles = new ArrayList<>(count);
        int intervals = Math.max(1, count-1);
        for(int i=0; i<count; i++)
            angles.add(-minimum - (int)Math.round(i*(double)(MAX_PITCH - minimum)/intervals));
        return angles;
    }
}
