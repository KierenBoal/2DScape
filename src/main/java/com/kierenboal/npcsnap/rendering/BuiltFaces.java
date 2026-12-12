package com.kierenboal.npcsnap.rendering;

import lombok.RequiredArgsConstructor;

import java.awt.Rectangle;
import java.util.List;

@RequiredArgsConstructor
public final class BuiltFaces
{
	public final List<FaceDraw> faces;
	public final Rectangle bounds;
	public final int textureStateHash;

}

