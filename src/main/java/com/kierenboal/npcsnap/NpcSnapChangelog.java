package com.kierenboal.npcsnap;

import java.util.*;
import java.util.function.*;
import java.util.stream.Collectors;

/** Local release history, announced once per RuneLite configuration profile. */
final class NpcSnapChangelog {
    static final String LAST_SEEN_VERSION_KEY = "lastSeenVersion";
    static final String BASELINE_VERSION = "1.0.0";
    private static final int MAX_RELEASES = 5, MAX_ANNOUNCEMENT_LINES = 10;
    private static final List<Release> RELEASES = List.of(
        // Releases before the announcement window.
        // new Release("1.0.1", "World object exports fixed; boat hiding; XP bubble scaling; occlusion edge fixes"),
        // new Release("1.0.2", "Improved rotation calculation with camera location; Version system added; Projectile arc and height rendering fixed; Billboarded world objects no longer clip other sprites; World object occlusion and overlapping sprite ordering stabilized; Optional actor world-plane projection fits sprites to live bounds; Actor world-plane sprites now face the camera on yaw"),
        // new Release("1.0.3", "Improved click accuracy mode in Rendering config (less RSC, better accuracy though); Retro hitsplats now respect damage types and max hits."),
        // new Release("1.0.4", "Land/boat/animation occlusion fixes; Skilling XP bubble improvements; Unified frame rates across players/projectiles/objects/etc; Improved transparency blending"),
        // new Release("1.0.5", "Reduced changelog spam; Roof and hidden static scenery now occlude correctly; Camera clipping occlusion depth now match real rendering"),
        // new Release("1.1.0", "Backend RetroNPC Swapper support (pending compatibility)"),
        // new Release("1.1.1", "Retro NPC Swapper support"),
        // new Release("1.1.2", "Config cleanup; Outlines improved & plugin override; RSC chat colours fixes; Optional wildy/PvP toggle"),
        // new Release("1.2.0", "Added new shadow settings (legacy option available);Fixed ground clipping visuals;Improved click accuracy mode improvements"),
        // new Release("1.2.1", "Code reduction and deprecated unused features"),
        //new Release("1.3.0", "Support for rendering more world objects like trees and rocks (Thanks AJD!)"),
        //new Release("1.3.1", "Better shadows"),
        //new Release("1.3.2", "Removed more unused features;Improved directional shadows; Ground items more efficient"),
        new Release("1.3.3", "Performance improvements;Render order stability improved"),
        //new Release("1.3.5", "Backface culling improvements;Fixes to interaction highlights;Less sprite flickering"),
        new Release("1.3.6", "Flying NPC fixes;Sprites now respect screen fades"),
        //new Release("1.3.8", "Faster rendering;Flying NPC and flicker fixes"),
        //new Release("1.3.9", "Optional changelogs"),
        new Release("1.4.0", "Retro range/mage projectiles"),
        new Release("1.4.1", "Reworked hitsplats;Fixed pop-in"),
        //new Release("1.4.2", "Effects align better (fixes issues with ranged weapons and teleports);Retro range/mage improvements"),
        new Release("1.4.3", "Fixed missing retro range/mage projectiles;Fixed missing transparency for some models;"),
		new Release("1.4.4", "Added render filters (xBr, Bilinear, etc);Added upscaling for PNG export;Removed camera and lantern shadow modes;Rendering order fixes"),
        new Release("1.4.5", "Shadows hide when a sprite is transparent;Flying NPC fixes"),
        new Release("1.5.0", "Retro inventory icons with PNG export"),
        new Release("1.5.1", "Support for inventory tags for retro inventory icons;Improved shadow stability"),
        new Release("1.5.2", "Retro clue rewards"),
        new Release("1.5.3", "Config section cleanup"),
        new Release("1.6.0", "2D chat heads;Leaner render queue;Classic grid;UI quality;Quiver slot fix"));

    static final String CURRENT_VERSION = RELEASES.get(RELEASES.size()-1).version;

    private final List<Release> releases;
    private final String currentVersion;
    private volatile boolean pending = true;

    NpcSnapChangelog(){
        this(RELEASES);
    }

    NpcSnapChangelog(List<Release> releases){
        this.releases = List.copyOf(releases);
        String previous = BASELINE_VERSION;
        for(var release : this.releases){
            if(compareVersions(release.version, previous) <= 0)
                throw new IllegalArgumentException("Changelog releases must increase in version order");
            previous = release.version;
        }
        currentVersion = previous;
    }

    void requestCheck(){ pending = true; }

    void check(boolean enabled, boolean developerMode, Supplier<String> readVersion, Consumer<String> sendMessage,
        Consumer<String> saveVersion){
        if(!pending || !enabled) return;
        if(developerMode){
            if(!releases.isEmpty()){
                announce(previousReleaseVersion(),
                    Collections.singletonList(releases.get(releases.size()-1)), sendMessage);
            }
            pending = false;
            return;
        }
        String seenVersion = readVersion.get();
        try {
            parseVersion(seenVersion);
        } catch(IllegalArgumentException ex){
            seenVersion = BASELINE_VERSION;
        }
        // Never move the cache backwards when an older development build is run.
        if(compareVersions(seenVersion, currentVersion) < 0){
            if(!releases.isEmpty()){
                int firstMissed = releases.size()-1;
                while(firstMissed > 0 && compareVersions(releases.get(firstMissed-1).version, seenVersion) > 0)
                    firstMissed--;
                announce(seenVersion, releases.subList(firstMissed, releases.size()), sendMessage);
            }
            // Advance only after the changelog has been sent to chat.
            saveVersion.accept(currentVersion);
        }
        pending = false;
    }

    private String previousReleaseVersion(){
        return releases.size() < 2 ? BASELINE_VERSION : releases.get(releases.size()-2).version;
    }

    private static void announce(String fromVersion, List<Release> releases, Consumer<String> sendMessage){
        int firstRelease = Math.max(0, releases.size() - MAX_RELEASES);
        List<String> changes = new ArrayList<>();
        for(int i=firstRelease; i < releases.size(); i++){
            var release = releases.get(i);
            for(String change : release.changes) changes.add("- " + change + " (v" + release.version + ")");
        }
        int firstChange = Math.max(0, changes.size() - (MAX_ANNOUNCEMENT_LINES-1));
        sendMessage.accept("2DScape has updated from v" + fromVersion + " to v"
            + releases.get(releases.size()-1).version);
        for(int i=firstChange; i < changes.size(); i++) sendMessage.accept(changes.get(i));
    }

    static int compareVersions(String left, String right){
        int[] leftParts = parseVersion(left), rightParts = parseVersion(right);
        for(int i=0; i<leftParts.length; i++){
            int comparison = Integer.compare(leftParts[i], rightParts[i]);
            if(comparison != 0) return comparison;
        }
        return 0;
    }

    private static int[] parseVersion(String version){
        if(version == null || !version.matches("[0-9]+\\.[0-9]+\\.[0-9]+"))
            throw new IllegalArgumentException("Expected a major.minor.patch version");
        return Arrays.stream(version.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }

    static final class Release {
        final String version;
        final List<String> changes;

        Release(String version, String change){
            parseVersion(version);
            if(change == null || change.isBlank()
                || change.indexOf('\n') >= 0 || change.indexOf('\r') >= 0)
                throw new IllegalArgumentException("Changelog text must contain semicolon-separated changes on one line");
            List<String> entries = Arrays.stream(change.split(";"))
                .map(String::trim)
                .filter(entry -> !entry.isEmpty())
                .collect(Collectors.toList());
            if(entries.isEmpty())
                throw new IllegalArgumentException("Changelog must contain at least one change");
            this.version = version;
            this.changes = List.copyOf(entries);
        }
    }
}
