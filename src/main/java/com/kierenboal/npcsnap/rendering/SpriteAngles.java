package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

@lombok.experimental.UtilityClass
public class SpriteAngles {
    public final int LEGACY_FULL_CIRCLE = 2048;
    public final int BILLBOARD_FULL_CIRCLE = 16384;
    public final int CAMERA_FULL_CIRCLE = BILLBOARD_FULL_CIRCLE;
    public final int ACTOR_FULL_CIRCLE = LEGACY_FULL_CIRCLE;
    public final int PROJECTILE_FULL_CIRCLE = LEGACY_FULL_CIRCLE;
    public final int MAX_PITCH = angleToBillboardUnits(512, LEGACY_FULL_CIRCLE);
    public final int GROUND_ITEM_MIN_PITCH = angleToBillboardUnits(128, LEGACY_FULL_CIRCLE);
    public final int COMBAT_YAW = angleToBillboardUnits(512, LEGACY_FULL_CIRCLE);
    public final int OPPOSITE_COMBAT_YAW = angleToBillboardUnits(1536, LEGACY_FULL_CIRCLE);

    public int angleToBillboardUnits(int angle, int sourceFullCircle){
        int sourceUnits = max(1, sourceFullCircle);
        int normalized = floorMod(angle, sourceUnits);
        return floorMod((int)round(normalized*(double)BILLBOARD_FULL_CIRCLE/sourceUnits), BILLBOARD_FULL_CIRCLE);
    }

    public int combatYaw(int rawRelativeYaw){
        // The two combat directions are at quarter turns. Both ties favor COMBAT_YAW.
        return floorMod(rawRelativeYaw, BILLBOARD_FULL_CIRCLE) <= BILLBOARD_FULL_CIRCLE/2
            ? COMBAT_YAW : OPPOSITE_COMBAT_YAW;
    }

    public int snapJauByAngles(int jau, int angleCount){
        int step = max(1, BILLBOARD_FULL_CIRCLE/max(1, angleCount));
        int normalized = floorMod(jau, BILLBOARD_FULL_CIRCLE);
        return floorMod((normalized + step/2) / step*step, BILLBOARD_FULL_CIRCLE);
    }

    public int snapPitchByAngles(int pitch, int minPitch, int angleCount){
        int minimum = max(0, min(minPitch, MAX_PITCH));
        int limitedPitch = max(minimum, min(pitch, MAX_PITCH));
        int steps = max(1, angleCount);
        int pitchRange = max(1, MAX_PITCH - minimum);
        if(steps == 1) return minimum;

        int snappedIndex = max(0, min(steps-1, (limitedPitch - minimum) * steps/pitchRange));
        if(snappedIndex == 0) return minimum;
        if(snappedIndex == steps-1) return MAX_PITCH;

        int snappedPitch = minimum + (int)round((snappedIndex + 0.5) * pitchRange/steps);
        return max(minimum, min(MAX_PITCH, snappedPitch));
    }
}
