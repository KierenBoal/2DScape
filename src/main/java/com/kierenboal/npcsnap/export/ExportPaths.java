package com.kierenboal.npcsnap.export;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import net.runelite.client.util.Filepath;

public final class ExportPaths
{
	private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

	private ExportPaths()
	{
	}

	public static String sanitizeName(String name, String fallback)
	{
		String value = stripTags(name);
		value = value.replaceAll("[\\p{Cntrl}\\\\/:*?\"<>|~]", " ").trim().replaceAll("\\s+", "_");
		value = value.replaceAll("[. ]+$", "");
		return value.isEmpty() ? fallback : value;
	}

	public static String stripTags(String value)
	{
		return value == null ? "" : value.replaceAll("<[^>]*>", "");
	}

	public static Filepath uniqueExportDirectory(Filepath root, LocalDateTime time, String name)
	{
		Filepath candidate = root.joinSegment(TIMESTAMP.format(time) + "_" + name);
		return unique(candidate);
	}

	public static Filepath unique(Filepath candidate)
	{
		return unique(candidate, false);
	}

	public static Filepath uniquePng(Filepath candidate)
	{
		return unique(candidate, true);
	}

	private static Filepath unique(Filepath candidate, boolean png)
	{
		if (!candidate.exists()) return candidate;
		String base = candidate.getFileName();
		String extension = png ? ".png" : "";
		if (png && base.toLowerCase().endsWith(extension))
		{
			base = base.substring(0, base.length() - extension.length());
		}
		Filepath parent = candidate.getParent();
		for (int suffix = 2; ; suffix++)
		{
			Filepath next = parent.joinSegment(base + "_" + suffix + extension);
			if (!next.exists()) return next;
		}
	}
}
