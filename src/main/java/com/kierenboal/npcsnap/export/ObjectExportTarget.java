package com.kierenboal.npcsnap.export;

import com.kierenboal.npcsnap.targeting.SceneTiles;
import net.runelite.api.*;

/** Immutable object menu context: RuneLite can reuse the original menu entry. */
@lombok.RequiredArgsConstructor
public final class ObjectExportTarget {
    public final int identifier, sceneX, sceneY, worldViewId, plane;

    public static ObjectExportTarget snapshot(Client client, MenuEntry entry){
        var view = client.getWorldView(entry.getWorldViewId());
        return new ObjectExportTarget(entry.getIdentifier(), entry.getParam0(), entry.getParam1(),
            entry.getWorldViewId(), view == null ? -1 : view.getPlane());
    }

    public TileObject resolve(Client client){
        var view = client.getWorldView(worldViewId);
        if(view == null || view.getId() != worldViewId || view.getPlane() != plane
            || view.getScene() == null)
            return null;
        Tile tile = SceneTiles.at(view.getScene().getTiles(), plane, sceneX, sceneY);
        return tile == null ? null : SceneTiles.findObject(client, tile, identifier, this::matchesPlacement);
    }

    private boolean matchesPlacement(TileObject object){
        if(object.getWorldView() == null
            || object.getWorldView().getId() != worldViewId || object.getPlane() != plane)
            return false;
        if(object instanceof GameObject){
            var gameObject = (GameObject) object;
            Point min = gameObject.getSceneMinLocation(), max = gameObject.getSceneMaxLocation();
            return min != null && max != null && sceneX >= min.getX() && sceneX <= max.getX()
                && sceneY >= min.getY() && sceneY <= max.getY();
        }
        var location = object.getLocalLocation();
        return location != null && location.getSceneX() == sceneX && location.getSceneY() == sceneY;
    }
}
