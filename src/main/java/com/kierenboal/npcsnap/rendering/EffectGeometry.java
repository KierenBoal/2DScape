package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.GameIds;
import static java.lang.Math.*;

import net.runelite.api.*;
import static net.runelite.api.gameval.SpotanimID.*;

@lombok.experimental.UtilityClass
public class EffectGeometry {
    private final GameIds THROWN = new GameIds(
        BRONZE_TKNIFE_LAUNCH, IRON_TKNIFE_LAUNCH, STEEL_TKNIFE_LAUNCH, BLACK_TKNIFE_LAUNCH,
        MITHRIL_TKNIFE_LAUNCH, ADAMANT_TKNIFE_LAUNCH, RUNE_TKNIFE_LAUNCH, DRAGON_TKNIFE_LAUNCH,
        GOLD_TKNIFE_LAUNCH, BRONZE_DART_LAUNCH, IRON_DART_LAUNCH, STEEL_DART_LAUNCH, BLACK_DART_LAUNCH,
        MITHRIL_DART_LAUNCH, ADAMANT_DART_LAUNCH, RUNE_DART_LAUNCH, AMETHYST_DART_LAUNCH, II_DRAGONDART_LAUNCH,
        WASP_DART_LAUNCH, KILLER_WASP_DART_LAUNCH, BRONZE_TAXE_LAUNCH, IRON_TAXE_LAUNCH, STEEL_TAXE_LAUNCH,
        MITHRIL_TAXE_LAUNCH, ADAMANT_TAXE_LAUNCH, RUNE_TAXE_LAUNCH, DRAGON_TAXE_LAUNCH, DRAGON_TAXE_LAUNCH_SPEC,
        MORRIGANS_TAXE_LAUNCH);

    public boolean thrownLaunch(int id){ return THROWN.contains(id); }

    // Only the held weapon has a reach limit. Casts and impacts can sit above the head.
    int attachmentLift(Model model, int height, int reachLimit){
        if(height <= 0 && reachLimit <= 0) return 0;
        if(model == null || model.getVerticesCount() == 0) return max(0, height);
        float[] y = model.getVerticesY();
        if(y == null || y.length < model.getVerticesCount()) return max(0, height);
        float top = y[0], bottom = y[0];
        for(int i=1, count = model.getVerticesCount(); i<count; i++){
            top = min(top, y[i]);
            bottom = max(bottom, y[i]);
        }
        // A model spanning its origin has its own height, not a baked-in displacement.
        int raised = bottom < 0 ? round(-(top + bottom)/2f) : 0, centre = max(raised, height);
        // Keep the held weapon within reach even if a frame includes a second lift.
        if(reachLimit > 0) centre = min(centre, reachLimit);
        return centre - raised;
    }

    public int projectedLift(int lift, int pitch){
        int angle = floorMod(pitch, SpriteAngles.BILLBOARD_TURN);
        return (int)round(lift*(Perspective.COSINE14[angle]/65536.0));
    }

    public double spotCenterOffset(Actor actor, ActorSpotAnim spot){
        double offset = spot.getModelHeight()/2.0;
        if(isGroundContactEffect(spot)) return offset;
        int lift = spot.getHeight();
        offset += max(0, lift);
        if(!(actor instanceof Player) || !thrownLaunch(spot.getId()))
            return lift > 0 ? actor.getAnimationHeightOffset() + offset : offset;
        int height = actor.getModelHeight();
        return actor.getAnimationHeightOffset() + (height > 0 ? min(offset, height) : offset);
    }

    public boolean isGroundContactEffect(ActorSpotAnim spot){
        if(spot == null) return false;

        int id = spot.getId();
        return id == BIND_IMPACT || id == SNARE_IMPACT
            || id == ENTANGLE_IMPACT || id == ENTANGLE_IMPACT_NO_RED;
    }

    public int graphicsVerticalOffset(Client client, GraphicsObject object){
        return (int)round(SceneProjection.worldHeight(
            Perspective.getTileHeight(client, object.getLocation(), object.getLevel()), object.getZ()));
    }
}
