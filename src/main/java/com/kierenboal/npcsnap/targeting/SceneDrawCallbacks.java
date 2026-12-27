package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.NpcSnapConfig;

import net.runelite.api.*;

public final class SceneDrawCallbacks {
    public interface OverlayAccess {
        void noteSceneRenderable(Renderable renderable);

        default void noteSceneActorDraw(Actor actor){
        }

        void observeTileObject(TileObject tileObject);

        boolean shouldHideRenderable(Renderable renderable);

        boolean shouldHideActor2d(Renderable renderable);

        boolean shouldHideTileObject(TileObject tileObject);
    }

    private final NpcSnapConfig config;
    private final OverlayAccess overlay;
    // Read once per frame: drawObject runs for every object, on the renderer's threads too.
    private volatile boolean observesTileObjects;

    public SceneDrawCallbacks(NpcSnapConfig config, OverlayAccess overlay){
        this.config = config;
        this.overlay = overlay;
        beginFrame();
    }

    /** Picks up the settings that decide whether drawn objects are worth observing. */
    public void beginFrame(){
        observesTileObjects = ObjectClassifier.isEnabled(ObjectClassification.OBJECT, config)
            || config.applyToGraphicsObjects();
    }

    public boolean addEntity(Renderable renderable, boolean drawingUi){
        if(drawingUi) return !overlay.shouldHideActor2d(renderable);
        overlay.noteSceneRenderable(renderable);
        // addEntity() controls whether RuneLite adds the temporary entity at all.
        // It must not be used for visual suppression: returning false removes the
        // entity from the scene traversal before the draw callback can hide its
        // model.
        // Keep every entity in the callback chain and apply suppression in draw().
        return true;
    }

    public boolean draw(Renderable entity, boolean drawingUi){
        if(drawingUi) return !overlay.shouldHideActor2d(entity);
        return shouldDraw(entity);
    }

    public boolean drawObject(TileObject tileObject){

        if(tileObject instanceof GameObject)
            return shouldDrawObservedObject(tileObject, ((GameObject) tileObject).getRenderable());

        if(tileObject instanceof GroundObject)
            return shouldDrawObservedObject(tileObject, ((GroundObject) tileObject).getRenderable());

        if(tileObject instanceof DecorativeObject){
            if(observeAndHide(tileObject)) return false;
            var object = (DecorativeObject) tileObject;
            return shouldDrawAll(object.getRenderable(), object.getRenderable2());
        }

        if(tileObject instanceof WallObject){
            if(observeAndHide(tileObject)) return false;
            var object = (WallObject) tileObject;
            return shouldDrawAll(object.getRenderable1(), object.getRenderable2());
        }

        if(tileObject instanceof ItemLayer){
            var layer = (ItemLayer) tileObject;
            var bottom = layer.getBottom();
            var middle = layer.getMiddle();
            var top = layer.getTop();
            overlay.noteSceneRenderable(bottom);
            overlay.noteSceneRenderable(middle);
            overlay.noteSceneRenderable(top);
            return (bottom == null && middle == null && top == null)
                || drawsNativeItem(bottom) || drawsNativeItem(middle) || drawsNativeItem(top);
        }

        return true;
    }

    private boolean shouldDrawObservedObject(TileObject object, Renderable entity){
        overlay.noteSceneRenderable(entity);
        return !observeAndHide(object) && shouldDraw(entity);
    }

    private boolean observeAndHide(TileObject object){
        if(!observesTileObjects) return false;

        overlay.observeTileObject(object);
        return overlay.shouldHideTileObject(object);
    }

    private boolean shouldDrawAll(Renderable first, Renderable second){
        return shouldDraw(first) && shouldDraw(second);
    }

    private boolean drawsNativeItem(Renderable part){
        return part != null && !overlay.shouldHideRenderable(part);
    }

    private boolean shouldDraw(Renderable entity){
        overlay.noteSceneRenderable(entity);
        if(entity instanceof Actor) overlay.noteSceneActorDraw((Actor) entity);
        return !overlay.shouldHideRenderable(entity);
    }
}
