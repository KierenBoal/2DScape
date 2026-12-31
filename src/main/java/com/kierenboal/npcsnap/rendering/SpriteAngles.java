package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

@lombok.experimental.UtilityClass
public class SpriteAngles {
    public final int LEGACY_TURN = 2048, BILLBOARD_TURN = 16384;
    public final int CAMERA_TURN = BILLBOARD_TURN, ACTOR_TURN = LEGACY_TURN;
    public final int PROJECTILE_TURN = LEGACY_TURN;
    public final int MAX_PITCH = toBillboard(512, LEGACY_TURN);
    public final int GROUND_ITEM_MIN_PITCH = toBillboard(128, LEGACY_TURN);
    public final int COMBAT_YAW = toBillboard(512, LEGACY_TURN);
    public final int OPPOSITE_COMBAT_YAW = toBillboard(1536, LEGACY_TURN);

    public int toBillboard(int angle, int sourceFullCircle){
        int sourceUnits = max(1, sourceFullCircle), normalized = floorMod(angle, sourceUnits);
        return floorMod((int)round(normalized*(double)BILLBOARD_TURN/sourceUnits), BILLBOARD_TURN);
    }

    public int combatYaw(int rawRelativeYaw){
        // The two combat directions are at quarter turns. Both ties favor COMBAT_YAW.
        return floorMod(rawRelativeYaw, BILLBOARD_TURN) <= BILLBOARD_TURN/2
            ? COMBAT_YAW : OPPOSITE_COMBAT_YAW;
    }

    public int snapJauByAngles(int jau, int angleCount){
        int step = max(1, BILLBOARD_TURN/max(1, angleCount));
        int normalized = floorMod(jau, BILLBOARD_TURN);
        return floorMod((normalized + step/2)/step*step, BILLBOARD_TURN);
    }

    public int snapPitchByAngles(int pitch, int minPitch, int angleCount){
        int minimum = max(0, min(minPitch, MAX_PITCH)), limitedPitch = max(minimum, min(pitch, MAX_PITCH));
        int steps = max(1, angleCount), pitchRange = max(1, MAX_PITCH - minimum);
        if(steps == 1) return minimum;

        int snappedIndex = max(0, min(steps-1, (limitedPitch - minimum)*steps/pitchRange));
        if(snappedIndex == 0) return minimum;
        if(snappedIndex == steps-1) return MAX_PITCH;

        int snappedPitch = minimum + (int)round((snappedIndex + 0.5)*pitchRange/steps);
        return max(minimum, min(MAX_PITCH, snappedPitch));
    }
}
