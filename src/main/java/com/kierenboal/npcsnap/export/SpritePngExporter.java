package com.kierenboal.npcsnap.export;

import com.kierenboal.npcsnap.rendering.SpriteSampler;
import java.awt.Color;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import javax.inject.*;
import net.runelite.api.*;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.util.*;

@lombok.extern.slf4j.Slf4j
@Singleton
public class SpritePngExporter {
    private static final long MAX_EXPORT_PIXELS = 16L*1024*1024;
    private final Client client;
    private final ClientThread clientThread;
    private ExecutorService executor;

    @Inject public SpritePngExporter(Client client, ClientThread clientThread){
        this.client = client;
        this.clientThread = clientThread;
    }

    public synchronized void start(){
        if(executor == null || executor.isShutdown()){
            executor = Executors.newSingleThreadExecutor(runnable -> {
                var thread = new Thread(runnable, "2dscape-png-export");
                thread.setDaemon(true);
                return thread;
            });
        }
    }

    public void export(ExportBatch batch, Callable<Filepath> rootProvider){
        ExecutorService current;
        synchronized(this){
            start();
            current = executor;
        }
        current.execute(() -> write(batch, rootProvider));
    }

    public synchronized void shutDown(){
        if(executor != null){
            executor.shutdownNow();
            executor = null;
        }
    }

    private void write(ExportBatch batch, Callable<Filepath> rootProvider){
        Filepath directory = null;
        try {
            // Leave heap space for the captured frames, PNG encoder, and running client.
            long pixelBudget = Math.min(MAX_EXPORT_PIXELS, Runtime.getRuntime().maxMemory() / 32);
            int maximum = maximumScale(batch.frames, pixelBudget);
            if(batch.upscale.factor > maximum){
                String suggestion = maximum == 0 ? "The original frames exceed the export size limit."
                    : "Set Export upscale to " + maximum + "× or lower.";
                throw new IOException("Frames are too large at " + batch.upscale + ". " + suggestion);
            }
            var root = rootProvider.call();
            root.createDirectories();
            directory = ExportPaths.uniqueExportDirectory(root, LocalDateTime.now(), batch.name);
            directory.createDirectory();
            for(var frame : batch.frames){
                if(Thread.currentThread().isInterrupted()) throw new IOException("Export cancelled");
                String filename = batch.name + "_Pitch" + frame.pitch + "_Yaw" + frame.yaw
                    + "_frame" + frame.animationFrame + ".png";
                var output = ExportPaths.uniquePng(directory.joinSegment(filename));
                var image = SpriteSampler.upscale(frame.image, batch.filter, batch.upscale.factor);
                try (OutputStream outputStream = output.openOutputStream()){
                    if(!ImageIO.write(image, "PNG", outputStream))
                        throw new IOException("No PNG writer is available");
                } finally {
                    if(image != frame.image) image.flush();
                }
            }
            Filepath completedDirectory = directory;
            boolean copied = copyToClipboard(completedDirectory.toString());
            log.debug("Exported {} billboard PNGs to {}", batch.frames.size(), completedDirectory);
            String displayName = ColorUtil.wrapWithColorTag(batch.name.replace('_', ' '), Color.WHITE);
            notifyPlayer("Exported " + batch.frames.size() + " animation frames for " + displayName
                + ": <u=ffffff>" + completedDirectory + "</u>"
                + (copied ? " (path copied to clipboard)" : ""));
        } catch(Exception ex){
            log.debug("Unable to export billboard PNGs to {}", directory, ex);
            notifyPlayer("2DScape sprite export failed: " + ex.getMessage());
        }
    }

    static int maximumScale(List<ExportFrame> frames, long pixelBudget){
        long largestFrame = 0;
        for(var frame : frames)
            largestFrame = Math.max(largestFrame, (long)frame.image.getWidth() * frame.image.getHeight());
        int maximum = 0;
        for(var scale : ExportUpscale.values()){
            if(largestFrame > pixelBudget/(scale.factor*scale.factor)) break;
            maximum = scale.factor;
        }
        return maximum;
    }

    private boolean copyToClipboard(String value){
        try {
            var selection = new StringSelection(value);
            var clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            clipboard.setContents(selection, selection);
            return true;
        } catch(RuntimeException ex){
            log.debug("Unable to copy the export directory to the clipboard", ex);
            return false;
        }
    }

    private void notifyPlayer(String message){
        clientThread.invokeLater(() ->
            client.addChatMessage(ChatMessageType.GAMEMESSAGE, "2DScape", message, null));
    }
}
