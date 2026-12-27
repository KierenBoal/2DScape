package com.kierenboal.npcsnap.targeting;

import java.util.List;
import net.runelite.api.TileObject;

public final class ObjectObservation {
    public final TileObject tileObject;
    public final List<RenderablePart> parts;
    public ObjectClassification classifiedType;
    ObjectClassifier.ClassificationDecision lastLoggedDecision;

    public ObjectObservation(TileObject object, List<RenderablePart> parts, ObjectClassification classifiedType){
        this.tileObject = object;
        this.parts = parts;
        this.classifiedType = classifiedType;
    }
}

