package com.kierenboal.npcsnap.export;

import com.kierenboal.npcsnap.RenderUpscale;
import lombok.RequiredArgsConstructor;

import java.util.List;

@RequiredArgsConstructor
public final class ExportBatch
{
	public final String name;
	public final List<ExportFrame> frames;
	public final RenderUpscale filter;
	public final ExportUpscale upscale;
}
