package com.kierenboal.npcsnap.targeting;

import java.util.List;
import net.runelite.api.TileObject;

public final class ObjectObservation
{
	public final TileObject tileObject;
	public final List<RenderablePart> parts;
	public ObjectClassification classifiedType;
	public ObjectClassification lastLoggedClassification;
	public String lastLoggedClassificationReason;

	public ObjectObservation(TileObject tileObject, List<RenderablePart> parts, ObjectClassification classifiedType)
	{
		this.tileObject = tileObject;
		this.parts = parts;
		this.classifiedType = classifiedType;
		this.lastLoggedClassification = null;
		this.lastLoggedClassificationReason = null;
	}
}

