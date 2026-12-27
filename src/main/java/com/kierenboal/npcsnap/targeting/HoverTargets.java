package com.kierenboal.npcsnap.targeting;

import com.kierenboal.npcsnap.features.TrackedGroundItem;
import java.util.*;
import static net.runelite.api.MenuAction.*;
import net.runelite.api.*;

@lombok.experimental.UtilityClass
public class HoverTargets {
    private final Set<MenuAction> ACTOR_ACTIONS = EnumSet.of(
        ITEM_USE_ON_NPC, WIDGET_TARGET_ON_NPC, NPC_FIRST_OPTION, NPC_SECOND_OPTION, NPC_THIRD_OPTION,
        NPC_FOURTH_OPTION, NPC_FIFTH_OPTION, ITEM_USE_ON_PLAYER, WIDGET_TARGET_ON_PLAYER,
        PLAYER_FIRST_OPTION, PLAYER_SECOND_OPTION, PLAYER_THIRD_OPTION, PLAYER_FOURTH_OPTION,
        PLAYER_FIFTH_OPTION, PLAYER_SIXTH_OPTION, PLAYER_SEVENTH_OPTION, PLAYER_EIGHTH_OPTION);
    private final Set<MenuAction> ITEM_ACTIONS = EnumSet.of(
        ITEM_USE_ON_GROUND_ITEM, WIDGET_TARGET_ON_GROUND_ITEM, GROUND_ITEM_FIRST_OPTION,
        GROUND_ITEM_SECOND_OPTION, GROUND_ITEM_THIRD_OPTION, GROUND_ITEM_FOURTH_OPTION,
        GROUND_ITEM_FIFTH_OPTION);
    private final Set<MenuAction> OBJECT_ACTIONS = EnumSet.of(
        ITEM_USE_ON_GAME_OBJECT, WIDGET_TARGET_ON_GAME_OBJECT, GAME_OBJECT_FIRST_OPTION,
        GAME_OBJECT_SECOND_OPTION, GAME_OBJECT_THIRD_OPTION, GAME_OBJECT_FOURTH_OPTION,
        GAME_OBJECT_FIFTH_OPTION);

    public Actor hoveredActor(Client client){
        var target = hoveredTarget(client, null);
        return target instanceof Actor ? (Actor) target : null;
    }

    public Renderable hoveredTarget(Client client, Iterable<Map.Entry<TileItem, TrackedGroundItem>> groundItems){
        return hoveredTarget(hoveredMenuEntry(client), groundItems);
    }

    Renderable hoveredTarget(MenuEntry hoveredEntry, Iterable<Map.Entry<TileItem, TrackedGroundItem>> groundItems){
        if(hoveredEntry == null) return null;

        if(isActorHoverAction(hoveredEntry.getType()) || hoveredEntry.getType() == EXAMINE_NPC)
            return hoveredEntry.getActor();
        return isGroundItemAction(hoveredEntry.getType()) || hoveredEntry.getType() == EXAMINE_ITEM_GROUND
            ? groundItem(hoveredEntry, groundItems)
            : null;
    }

    public Actor interactedActor(Client client, Actor explicitInteraction){
        if(explicitInteraction != null) return explicitInteraction;

        var localPlayer = client.getLocalPlayer();
        return localPlayer != null ? localPlayer.getInteracting() : null;
    }

    public boolean isActorHoverAction(MenuAction action){ return ACTOR_ACTIONS.contains(action); }

    public boolean isActorInteractionAction(MenuAction action){
        return isActorHoverAction(action) || action == WORLD_ENTITY_FIRST_OPTION;
    }

    public boolean isGroundItemAction(MenuAction action){ return ITEM_ACTIONS.contains(action); }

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

    public boolean isObjectAction(MenuAction action){ return OBJECT_ACTIONS.contains(action); }

    /** Resolve only the menu's tile, never scan the scene. */
    public TileObject tileObject(Client client, MenuEntry entry){
        if(entry == null || (!isObjectAction(entry.getType()) && entry.getType() != EXAMINE_OBJECT)) return null;
        var view = client.getWorldView(entry.getWorldViewId());
        if(view == null || view.getScene() == null) return null;
        int offset = view.isTopLevel()
            ? (Constants.EXTENDED_SCENE_SIZE - Constants.SCENE_SIZE) / 2 : 0;
        int x = entry.getParam0() + offset, y = entry.getParam1() + offset;
        Tile tile = SceneTiles.at(view.getScene().getExtendedTiles(), view.getPlane(), x, y);
        return SceneTiles.findObject(client, tile, entry.getIdentifier(), null);
    }

    private MenuEntry hoveredMenuEntry(Client client, MenuEntry[] menuEntries){
        Point mouse = client.getMouseCanvasPosition();
        int last = menuEntries.length-1;
        int offset = mouse.getY() - client.getMenuY()-19;
        int x = client.getMenuX();
        if(offset < 0 || mouse.getX() <= x || mouse.getX() >= x + client.getMenuWidth())
            return menuEntries[last];
        int row = last - offset/15;
        return menuEntries[row < 0 ? last : row];
    }
}
