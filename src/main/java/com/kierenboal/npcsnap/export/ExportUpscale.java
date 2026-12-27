package com.kierenboal.npcsnap.export;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public enum ExportUpscale
{
	X1(1), X2(2), X4(4), X8(8), X16(16), X32(32), X64(64), X128(128), X256(256), X512(512), X1024(1024);

	public final int factor;

	@Override
	public String toString()
	{
		return factor + "×";
	}
}
