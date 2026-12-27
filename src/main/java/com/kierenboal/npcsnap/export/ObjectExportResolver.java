package com.kierenboal.npcsnap.export;

import com.kierenboal.npcsnap.targeting.SceneTiles;
import net.runelite.api.*;

@lombok.experimental.UtilityClass
public class ObjectExportResolver {
    public TileObject resolve(Client client, ObjectExportTarget target){
        var view = client.getWorldView(target.worldViewId);
        if(view == null || view.getId() != target.worldViewId || view.getPlane() != target.plane
            || view.getScene() == null)
            return null;
        Tile tile = SceneTiles.at(view.getScene().getTiles(), target.plane, target.sceneX, target.sceneY);
        return tile == null ? null : SceneTiles.findObject(client, tile, target.identifier, object -> matchesPlacement(object, target));
    }

    private boolean matchesPlacement(TileObject object, ObjectExportTarget target){
        if(object.getWorldView() == null
            || object.getWorldView().getId() != target.worldViewId || object.getPlane() != target.plane)
            return false;
        if(object instanceof GameObject){
            var gameObject = (GameObject) object;
            Point min = gameObject.getSceneMinLocation();
            Point max = gameObject.getSceneMaxLocation();
            return min != null && max != null && target.sceneX >= min.getX() && target.sceneX <= max.getX()
                && target.sceneY >= min.getY() && target.sceneY <= max.getY();
        }
        var location = object.getLocalLocation();
        return location != null && location.getSceneX() == target.sceneX && location.getSceneY() == target.sceneY;
    }
}
