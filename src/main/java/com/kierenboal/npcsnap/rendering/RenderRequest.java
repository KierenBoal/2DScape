package com.kierenboal.npcsnap.rendering;

import com.kierenboal.npcsnap.targeting.WorldViewCoordinates.ResolvedLocation;
import net.runelite.api.*;
import net.runelite.api.coords.LocalPoint;

@lombok.AllArgsConstructor(access=lombok.AccessLevel.PRIVATE)
public final class RenderRequest {
    public final Renderable renderable;
    @lombok.With
    public final Model model;
    public final LocalPoint localPoint;
    public final int plane, verticalOffset, relativeYaw, relativePitch;
    public final boolean lowProfile;
    public final int animationId, animationFrame, poseAnimationId, poseAnimationFrame;
    public final int animatedTextureId;
    public final VerticalAnchor verticalAnchor;
    public final ResolvedLocation sceneLocation;
    public final double resolvedWorldHeight;
    public final Actor attachmentOwner;
    public final int attachmentLift, attachmentPitch;
    public final ModelBounds.ActorMeasurement measurement;

    public RenderRequest measured(Model model, ModelBounds.ActorMeasurement profile, int pitch){
        return new RenderRequest(renderable, model, localPoint, plane, verticalOffset, relativeYaw, pitch, lowProfile,
            animationId, animationFrame, poseAnimationId, poseAnimationFrame, animatedTextureId,
            verticalAnchor, sceneLocation, resolvedWorldHeight, attachmentOwner, attachmentLift, attachmentPitch, profile);
    }

    public RenderRequest attachedTo(Actor owner, int lift, int yaw, int pitch){
        return attachedTo(owner, lift, yaw, pitch, pitch, measurement);
    }

    public RenderRequest attachedTo(Actor owner, int lift, int yaw, int bodyPitch, int spritePitch,
        ModelBounds.ActorMeasurement profile){
        return new RenderRequest(renderable, model, localPoint, plane, verticalOffset, yaw, spritePitch, lowProfile,
            animationId, animationFrame, poseAnimationId, poseAnimationFrame, animatedTextureId,
            VerticalAnchor.ACTOR_ATTACHED, sceneLocation, resolvedWorldHeight, owner, lift, bodyPitch, profile);
    }

    public RenderRequest atSceneLocation(net.runelite.api.Client client,
        ResolvedLocation location){
        if(location == null) return null;
        int mainPlane = client.getTopLevelWorldView().getPlane();
        double terrain = net.runelite.api.Perspective.getTileHeight(client, location.mainPoint, mainPlane);
        return new RenderRequest(renderable, model, location.mainPoint, mainPlane,
            verticalOffset + (int)Math.round(terrain - location.height), relativeYaw, relativePitch, lowProfile,
            animationId, animationFrame, poseAnimationId, poseAnimationFrame, animatedTextureId,
            verticalAnchor, location, location.height - verticalOffset, attachmentOwner, attachmentLift, attachmentPitch, measurement);
    }

    public RenderRequest(
        Renderable entity, Model model, LocalPoint point, int plane,
        int verticalOffset, int yaw, int pitch, int animationId,
        int frame, int poseAnimationId, int poseAnimationFrame, int textureId,
        VerticalAnchor verticalAnchor, boolean lowProfile){
        this(entity, model, point, plane, verticalOffset, yaw, pitch, lowProfile,
            animationId, frame, poseAnimationId, poseAnimationFrame, textureId,
            verticalAnchor, null, Double.NaN, null, 0, 0, null);
    }
}
