package com.kierenboal.npcsnap.state;

import com.kierenboal.npcsnap.rendering.*;

import net.runelite.api.*;
import java.util.Arrays;
import net.runelite.api.coords.LocalPoint;

@lombok.RequiredArgsConstructor
public final class UpdateSnapshot {
    private static final UpdateSnapshot EMPTY = forDepth(Double.POSITIVE_INFINITY);

    public final double depth;
    public final long positionKey;
    public final int animationHash, modelStateHash, textureStateHash, viewHash;
    public final boolean animated;
    public final int animationIdentityHash, appearanceHash;
    public final ModelBounds geometry;
    public final boolean attachedEffect, compositeResize;

    public UpdateSnapshot(
        double depth, long positionKey, int animationHash, int modelStateHash,
        int textureStateHash, int viewHash, boolean animated){
        this(depth, positionKey, animationHash, modelStateHash, textureStateHash, viewHash,
            animated, animationHash, modelStateHash, null, false, false);
    }

    public static UpdateSnapshot empty(){ return EMPTY; }

    public static UpdateSnapshot forDepth(double depth){
        return new UpdateSnapshot(
            depth, Long.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE,
            Integer.MIN_VALUE, Integer.MIN_VALUE, false);
    }

    private static int animationHash(RenderRequest request){
        int hash = 31 + request.animationId;
        hash = 31*hash + request.animationFrame;
        hash = 31*hash + request.poseAnimationId;
        return 31*hash + request.poseAnimationFrame;
    }

    private static int textureHash(RenderRequest request, int offsetHash){
        return 31*(31 + request.animatedTextureId) + offsetHash;
    }

    /** Stable identity is deliberately separate from frames, deformed vertices and texture offsets. */
    public static UpdateSnapshot forCapture(RenderRequest request, double depth,
        int offsetHash, int viewHash, boolean cadenceControlled, int style, ModelBounds geometry){
        int modelStateHash = ModelStateHash.hash(request.model);
        int identity = 31*request.animationId + request.poseAnimationId;
        var effectAnimation = request.renderable instanceof Projectile ? ((Projectile) request.renderable).getAnimation()
            : request.renderable instanceof GraphicsObject ? ((GraphicsObject) request.renderable).getAnimation() : null;
        if(effectAnimation != null) identity = 31*identity + effectAnimation.getId();
        int appearance = ModelStateHash.appearanceHash(request.model);
        if(request.renderable instanceof TileItem){
            var item = (TileItem) request.renderable;
            identity = -1;
            appearance = 31*appearance + item.getId();
            appearance = 31*appearance + item.getQuantity();
        } else if(request.renderable instanceof Actor){
            appearance = actorAppearanceHash((Actor) request.renderable, appearance);
        }
        return new UpdateSnapshot(depth, positionKey(request.localPoint, request.plane), animationHash(request),
            modelStateHash, textureHash(request, offsetHash), viewHash, cadenceControlled,
            identity, 31*appearance + style, geometry, request.attachmentOwner != null, false);
    }

    public static int actorAppearanceHash(Actor actor, int hash){
        if(actor instanceof NPC) return 31*hash + ((NPC) actor).getId();
        if(actor instanceof Player){
            var composition = ((Player) actor).getPlayerComposition();
            if(composition != null){
                hash = 31*hash + Arrays.hashCode(composition.getEquipmentIds());
                hash = 31*hash + Arrays.hashCode(composition.getColors());
            }
        }
        return hash;
    }

    public boolean hasPosition(){ return positionKey != Long.MIN_VALUE; }

    public static long positionKey(LocalPoint point, int plane){
        if(point == null) return Long.MIN_VALUE;

        long x = point.getX() & 0x1FFFFL, y = point.getY() & 0x1FFFFL;
        long z = plane & 0x3L;
        return (z << 34) | (x << 17) | y;
    }
}

