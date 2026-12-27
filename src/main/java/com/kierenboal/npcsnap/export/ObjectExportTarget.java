package com.kierenboal.npcsnap.export;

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
}
