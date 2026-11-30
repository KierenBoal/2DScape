package com.kierenboal.npcsnap.export;

import lombok.RequiredArgsConstructor;

import java.util.List;

@RequiredArgsConstructor
public final class BillboardExportBatch
{
	public final String name;
	public final List<BillboardExportFrame> frames;

}
