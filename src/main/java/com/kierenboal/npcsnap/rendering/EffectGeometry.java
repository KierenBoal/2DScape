package com.kierenboal.npcsnap.rendering;

import static java.lang.Math.*;

import net.runelite.api.*;
import static net.runelite.api.gameval.SpotanimID.*;

@lombok.experimental.UtilityClass
public class EffectGeometry {
    public boolean thrownLaunch(int id){
        switch(id){
            case BRONZE_TKNIFE_LAUNCH: case IRON_TKNIFE_LAUNCH:
            case STEEL_TKNIFE_LAUNCH: case BLACK_TKNIFE_LAUNCH:
            case MITHRIL_TKNIFE_LAUNCH: case ADAMANT_TKNIFE_LAUNCH:
            case RUNE_TKNIFE_LAUNCH: case DRAGON_TKNIFE_LAUNCH:
            case GOLD_TKNIFE_LAUNCH:
            case BRONZE_DART_LAUNCH: case IRON_DART_LAUNCH:
            case STEEL_DART_LAUNCH: case BLACK_DART_LAUNCH:
            case MITHRIL_DART_LAUNCH: case ADAMANT_DART_LAUNCH:
            case RUNE_DART_LAUNCH: case AMETHYST_DART_LAUNCH:
            case II_DRAGONDART_LAUNCH: case WASP_DART_LAUNCH:
            case KILLER_WASP_DART_LAUNCH:
            case BRONZE_TAXE_LAUNCH: case IRON_TAXE_LAUNCH:
            case STEEL_TAXE_LAUNCH: case MITHRIL_TAXE_LAUNCH:
            case ADAMANT_TAXE_LAUNCH: case RUNE_TAXE_LAUNCH:
            case DRAGON_TAXE_LAUNCH: case DRAGON_TAXE_LAUNCH_SPEC:
            case MORRIGANS_TAXE_LAUNCH: return true;
            default: return false;
        }
    }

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
        int raised = bottom < 0 ? round(-(top + bottom) / 2f) : 0;
        int centre = max(raised, height);
        // Keep the held weapon within reach even if a frame includes a second lift.
        if(reachLimit > 0) centre = min(centre, reachLimit);
        return centre - raised;
    }

    public int projectedLift(int lift, int pitch){
        int angle = floorMod(pitch, SpriteAngles.BILLBOARD_FULL_CIRCLE);
        return (int)round(lift*(Perspective.COSINE14[angle] / 65536.0));
    }

    public double spotCenterOffset(Actor actor, ActorSpotAnim spot){
        double offset = actorSpotVerticalOffset(spot) + spot.getModelHeight() / 2.0;
        if(isGroundContactEffect(spot)) return offset;
        if(!(actor instanceof Player) || !thrownLaunch(spot.getId()))
            return spot.getHeight() > 0 ? actor.getAnimationHeightOffset() + offset : offset;
        int height = actor.getModelHeight();
        return actor.getAnimationHeightOffset() + (height > 0 ? min(offset, height) : offset);
    }

    public int actorSpotVerticalOffset(ActorSpotAnim spot){
        if(spot == null) return 0;

        // Binding impacts are drawn around the actor's feet in the client. Their
        // model origin is not a reliable ground point, so the caller aligns the
        // lowest visible sprite pixel to the actor's base instead.
        if(isGroundContactEffect(spot)) return 0;

        // Spot height is expressed in model units before projection.
        return max(0, spot.getHeight());
    }

    public VerticalAnchor actorSpotVerticalAnchor(ActorSpotAnim spot){
        return isGroundContactEffect(spot) ? VerticalAnchor.GROUND_CONTACT : VerticalAnchor.BOTTOM;
    }

    public boolean isGroundContactEffect(ActorSpotAnim spot){
        if(spot == null) return false;

        int id = spot.getId();
        return id == BIND_IMPACT
            || id == SNARE_IMPACT
            || id == ENTANGLE_IMPACT || id == ENTANGLE_IMPACT_NO_RED;
    }

    public int graphicsVerticalOffset(Client client, GraphicsObject object){
        return (int)round(SceneProjection.worldHeight(
            Perspective.getTileHeight(client, object.getLocation(), object.getLevel()), object.getZ()));
    }
}
