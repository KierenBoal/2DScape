package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.features.TrackedGroundItem;
import java.util.Map;
import net.runelite.api.*;

@lombok.experimental.UtilityClass
public class HoverTargets {
    public Actor hoveredActor(Client client){
        var target = hoveredTarget(client, null);
        return target instanceof Actor ? (Actor) target : null;
    }

    public Renderable hoveredTarget(Client client, Iterable<Map.Entry<TileItem, TrackedGroundItem>> groundItems){
        return hoveredTarget(hoveredMenuEntry(client), groundItems);
    }

    Renderable hoveredTarget(MenuEntry hoveredEntry, Iterable<Map.Entry<TileItem, TrackedGroundItem>> groundItems){
        if(hoveredEntry == null) return null;

        if(isActorHoverAction(hoveredEntry.getType()) || hoveredEntry.getType() == MenuAction.EXAMINE_NPC)
            return hoveredEntry.getActor();
        return isGroundItemAction(hoveredEntry.getType()) || hoveredEntry.getType() == MenuAction.EXAMINE_ITEM_GROUND
            ? groundItem(hoveredEntry, groundItems)
            : null;
    }

    public Actor interactedActor(Client client, Actor explicitInteraction){
        if(explicitInteraction != null) return explicitInteraction;

        var localPlayer = client.getLocalPlayer();
        return localPlayer != null ? localPlayer.getInteracting() : null;
    }

    public boolean isActorHoverAction(MenuAction action){
        if(action == null) return false;

        switch(action){
            case ITEM_USE_ON_NPC:
            case WIDGET_TARGET_ON_NPC:
            case NPC_FIRST_OPTION:
            case NPC_SECOND_OPTION:
            case NPC_THIRD_OPTION:
            case NPC_FOURTH_OPTION:
            case NPC_FIFTH_OPTION:
            case ITEM_USE_ON_PLAYER:
            case WIDGET_TARGET_ON_PLAYER:
            case PLAYER_FIRST_OPTION:
            case PLAYER_SECOND_OPTION:
            case PLAYER_THIRD_OPTION:
            case PLAYER_FOURTH_OPTION:
            case PLAYER_FIFTH_OPTION:
            case PLAYER_SIXTH_OPTION:
            case PLAYER_SEVENTH_OPTION:
            case PLAYER_EIGHTH_OPTION: return true;
            default: return false;
        }
    }

    public boolean isActorInteractionAction(MenuAction action){
        return isActorHoverAction(action) || action == MenuAction.WORLD_ENTITY_FIRST_OPTION;
    }

    public boolean isGroundItemAction(MenuAction action){
        if(action == null) return false;
        switch(action){
            case ITEM_USE_ON_GROUND_ITEM:
            case WIDGET_TARGET_ON_GROUND_ITEM:
            case GROUND_ITEM_FIRST_OPTION:
            case GROUND_ITEM_SECOND_OPTION:
            case GROUND_ITEM_THIRD_OPTION:
            case GROUND_ITEM_FOURTH_OPTION:
            case GROUND_ITEM_FIFTH_OPTION: return true;
            default: return false;
        }
    }

    public TileItem groundItem(MenuEntry entry, Iterable<Map.Entry<TileItem, TrackedGroundItem>> groundItems){
        if(entry == null || groundItems == null) return null;
        for(var candidate : groundItems){
            var item = candidate.getKey();
            var billboard = candidate.getValue();
            if(item != null && billboard != null && item.getId() == entry.getIdentifier()
                && billboard.localPoint.getSceneX() == entry.getParam0()
                && billboard.localPoint.getSceneY() == entry.getParam1()
                && billboard.localPoint.getWorldView() == entry.getWorldViewId())
                return item;
        }
        return null;
    }

    public MenuEntry hoveredMenuEntry(Client client){
        var entries = client.getMenuEntries();
        return entries == null || entries.length == 0 ? null
            : client.isMenuOpen() ? hoveredMenuEntry(client, entries) : entries[entries.length-1];
    }

    public boolean isObjectAction(MenuAction action){
        if(action == null) return false;
        switch(action){
            case ITEM_USE_ON_GAME_OBJECT:
            case WIDGET_TARGET_ON_GAME_OBJECT:
            case GAME_OBJECT_FIRST_OPTION:
            case GAME_OBJECT_SECOND_OPTION:
            case GAME_OBJECT_THIRD_OPTION:
            case GAME_OBJECT_FOURTH_OPTION:
            case GAME_OBJECT_FIFTH_OPTION: return true;
            default: return false;
        }
    }

    /** Resolve only the menu's tile, never scan the scene. */
    public TileObject tileObject(Client client, MenuEntry entry){
        if(entry == null || (!isObjectAction(entry.getType()) && entry.getType() != MenuAction.EXAMINE_OBJECT)) return null;
        var view = client.getWorldView(entry.getWorldViewId());
        if(view == null || view.getScene() == null) return null;
        int offset = view.isTopLevel()
            ? (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2 : 0;
        int x = entry.getParam0() + offset, y = entry.getParam1() + offset;
        Tile tile = SceneTiles.at(view.getScene().getExtendedTiles(), view.getPlane(), x, y);
        return SceneTiles.findObject(client, tile, entry.getIdentifier(), null);
    }

    private MenuEntry hoveredMenuEntry(Client client, MenuEntry[] menuEntries){
        int menuX = client.getMenuX(), menuY = client.getMenuY();
        int menuWidth = client.getMenuWidth();
        Point mouse = client.getMouseCanvasPosition();
        int row = mouse.getY() - menuY-19;
        if(row < 0) return menuEntries[menuEntries.length-1];

        row = menuEntries.length-1 - row/15;
        if(mouse.getX() > menuX && mouse.getX() < menuX + menuWidth && row >= 0 && row < menuEntries.length)
            return menuEntries[row];

        return menuEntries[menuEntries.length-1];
    }
}
