package com.kierenboal.npcsnap.export;

import lombok.RequiredArgsConstructor;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.api.WorldView;

/** Immutable object menu context: RuneLite can reuse the original menu entry. */
@RequiredArgsConstructor
public final class ObjectExportTarget
{
	public final int identifier;
	public final int sceneX;
	public final int sceneY;
	public final int worldViewId;
	public final int plane;

	public static ObjectExportTarget snapshot(Client client, MenuEntry entry)
	{
		WorldView view = client.getWorldView(entry.getWorldViewId());
		return new ObjectExportTarget(entry.getIdentifier(), entry.getParam0(), entry.getParam1(),
			entry.getWorldViewId(), view == null ? -1 : view.getPlane());
	}
}
