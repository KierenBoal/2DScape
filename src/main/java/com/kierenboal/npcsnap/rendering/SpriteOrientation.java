package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.NpcSnapConfig;

import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;
import static com.kierenboal.npcsnap.rendering.SpriteAngles.*;

@lombok.RequiredArgsConstructor
public final class SpriteOrientation {
    private final Client client;
    private final NpcSnapConfig config;

    public int relativeYaw(){ return snappedYaw(cameraYaw()); }

    public int relativeYaw(Actor actor){
        return relativeYaw(actor, actor != null ? actor.getCurrentOrientation() : 0);
    }

    public int relativeYaw(Actor actor, int actorOrientation){
        int relative = cameraYaw() + angleToBillboardUnits(actorOrientation, ACTOR_FULL_CIRCLE);
        if(shouldCombatSnap(actor)) return combatYaw(relative);

        return snappedYaw(relative);
    }

    public int relativeYaw(Projectile projectile){
        return snappedYaw(cameraYaw() + projectileYaw(projectile));
    }

    /** Actor bodies and their attached effects share the same viewing bearing. */
    public int relativeActorBodyYaw(Actor actor, int actorOrientation, LocalPoint mainWorldLocation){
        int yaw = actorBodyRawYaw(actorOrientation, mainWorldLocation);
        return shouldCombatSnap(actor) ? combatYaw(yaw) : snappedYaw(yaw);
    }

    public int actorBodyRawYaw(int actorOrientation, LocalPoint mainWorldLocation){
        double bearing = ActorWorldPlane.viewingBearing(client, mainWorldLocation);
        int viewYaw = (int)Math.round(bearing*BILLBOARD_FULL_CIRCLE/(2d*Math.PI));
        return Math.floorMod(viewYaw + angleToBillboardUnits(actorOrientation,
            ACTOR_FULL_CIRCLE), BILLBOARD_FULL_CIRCLE);
    }

    public int relativeGroundItemYaw(){ return snappedYaw(cameraYaw()); }

    public int relativePitch(){ return relativePitch(false); }

    public int relativePitch(boolean lowProfile){
        int rawPitch = cameraPitch();
        if(!config.enableRotationSnapping()) return -rawPitch;

        int minimumPitch = lowProfile ? GROUND_ITEM_MIN_PITCH : 0;
        int snappedPitch = snapPitchByAngles(rawPitch, minimumPitch, config.numberOfPitchRotationAngles());
        // Invert because model pitch is applied opposite to camera pitch.
        return -snappedPitch;
    }

    public int relativePitch(Actor actor){ return relativePitch(actor, false); }

    public int relativePitch(Actor actor, boolean lowProfile){
        if(shouldCombatSnap(actor)) return 0;

        return relativePitch(lowProfile);
    }

    public int relativeGroundItemPitch(){ return relativePitch(true); }

    private int snappedYaw(int relative){
        if(!config.enableRotationSnapping()) return Math.floorMod(relative, BILLBOARD_FULL_CIRCLE);

        return snapJauByAngles(relative, config.numberOfYawRotationAngles());
    }

    private int cameraYaw(){ return angleToBillboardUnits(client.getCameraYaw(), CAMERA_FULL_CIRCLE); }

    private int cameraPitch(){
        int pitch = angleToBillboardUnits(client.getCameraPitch(), CAMERA_FULL_CIRCLE);
        return Math.max(0, Math.min(MAX_PITCH, pitch));
    }

    private static int projectileYaw(Projectile projectile){
        return projectile == null
            ? 0
            : angleToBillboardUnits(projectile.getOrientation(), PROJECTILE_FULL_CIRCLE);
    }

    private boolean shouldCombatSnap(Actor actor){
        return config.enableBillboardCombatSnapping() && isMutuallyInteracting(actor);
    }

    private static boolean isMutuallyInteracting(Actor actor){
        if(actor == null) return false;

        Actor interacting = actor.getInteracting();
        return interacting != null && interacting.getInteracting() == actor;
    }
}
