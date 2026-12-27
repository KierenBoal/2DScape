package com.kierenboal.npcsnap.features;

import com.kierenboal.npcsnap.NpcSnapConfig;
import com.kierenboal.npcsnap.rendering.ProjectilePosition;
import java.util.*;
import net.runelite.api.*;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.SpotanimID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;

import static net.runelite.api.gameval.AnimationID.*;

@lombok.extern.slf4j.Slf4j
@lombok.RequiredArgsConstructor
public final class RetroProjectileTracker {
    private static final int TICK = Constants.GAME_TICK_LENGTH/Constants.CLIENT_TICK_LENGTH;
    private static final int VENATOR_RICOCHET_CYCLES = 15;
    private final Client client;
    private final NpcSnapConfig config;
    // Cache the launch decision, including null, independently of the display toggles.
    private final Map<Projectile, RetroProjectile> flights = new IdentityHashMap<>();
    private final Map<Projectile, Shot> launches = new IdentityHashMap<>();
    private final Map<Projectile, ProjectilePosition> starts = new IdentityHashMap<>();
    private final Map<Projectile, ProjectilePosition> endpoints = new IdentityHashMap<>();
    private final Map<Projectile, ProjectilePosition> positions = new IdentityHashMap<>();
    private final Map<Projectile, Set<String>> traces = new IdentityHashMap<>();
    private final Set<Projectile> extensions = Collections.newSetFromMap(new IdentityHashMap<>());
    private Shot attack;
    private Shot lastCast;
    private Shot previous;
    private int lastMagicXp = -1;
    private int magicGain;

    public void trace(Projectile p, String stage){
        if(log.isDebugEnabled() && config.debugLogClassifications()
            && traces.computeIfAbsent(p, ignored -> new HashSet<>()).add(stage))
            log.debug("Retro projectile id={} start={} stage={}", p.getId(), p.getStartCycle(), stage);
    }

    private static final class Shot {
        final WorldPoint origin;
        final Actor target;
        final WorldPoint targetTile;
        final int animation, cycle;

        Shot(Player player, int cycle){
            origin = player.getWorldLocation();
            target = player.getInteracting();
            targetTile = target == null ? null : target.getWorldLocation();
            animation = player.getAnimation();
            this.cycle = cycle;
        }

        boolean atOrigin(Projectile p){
            return origin != null && origin.equals(p.getSourcePoint()) && Math.abs(p.getStartCycle() - cycle) <= TICK;
        }

        boolean matches(Projectile p){
            if(!atOrigin(p) || target == null) return false;
            Actor victim = p.getTargetActor();
            return victim != null ? victim == target : targetTile != null && targetTile.equals(p.getTargetPoint());
        }
    }

    public void onLocalAnimation(){
        if(!enabled()) return;
        var local = client.getLocalPlayer();
        attack = local == null ? null : new Shot(local, client.getGameCycle());
        if(attack != null && attackStyle(attack.animation) == RetroProjectile.MAGE) lastCast = attack;
    }

    private boolean enabled(){
        return config.applyToProjectiles() && (config.useRetroRangeProjectiles() || config.useRetroMageProjectiles());
    }

    public void moved(Projectile p){
        if(p == null || flights.containsKey(p) || launches.containsKey(p) || !enabled()) return;
        var local = client.getLocalPlayer();
        Actor source = p.getSourceActor();
        Player player = source instanceof Player ? (Player) source : source == null ? local : null;
        if(player == null) return;
        var shot = new Shot(player, client.getGameCycle());
        launches.put(p, shot);
        if(source != null || shot.atOrigin(p))
            starts.put(p, ProjectilePosition.midpoint(client, player));
    }

    /** Called once per candidate collection. Never change the client's projectile. */
    public ProjectilePosition updatePosition(Projectile p, RetroProjectile style){
        if(style == null){
            positions.remove(p);
            endpoints.remove(p);
            extensions.remove(p);
            return null;
        }
        Actor source = p.getSourceActor();
        if(source == null) source = client.getLocalPlayer();
        Actor target = p.getTargetActor();
        if(target == null && source != null && source.getInteracting() != null
            && p.getTargetPoint() != null && p.getTargetPoint().equals(source.getInteracting().getWorldLocation()))
            target = source.getInteracting();
        if(!starts.containsKey(p)){
            boolean aligned = source != null && (p.getSourcePoint() == null || p.getSourcePoint().equals(source.getWorldLocation()));
            starts.put(p, aligned ? ProjectilePosition.midpoint(client, source) : null);
        }
        var start = starts.get(p);
        if(target != null){
            var endpoint = ProjectilePosition.midpoint(client, target);
            if(endpoint != null) endpoints.put(p, endpoint);
        }
        var endpoint = endpoints.get(p);
        if(start == null || endpoint == null) return positions.get(p);
        extensions.add(p);
        var position = start.towards(endpoint, p.getStartCycle(), extendedEndCycle(p.getEndCycle()),
            client.getGameCycle());
        if(position != null) positions.put(p, position);
        return position;
    }

    /** Adds tracked retro shots that outlive the game's projectile object by one tick. */
    public void addExtendedProjectiles(Collection<Projectile> destination, Set<Projectile> included){
        if(!enabled()) return;
        int cycle = client.getGameCycle();
        for(var p : extensions){
            if(cycle <= p.getEndCycle() || cycle > extendedEndCycle(p.getEndCycle())
                || !positions.containsKey(p)
                || RetroProjectile.enabled(flights.get(p), config) == null)
                continue;
            if(included.add(p)) destination.add(p);
        }
    }

    public int displayEndCycle(Projectile p, RetroProjectile style){
        return style != null && extensions.contains(p) && positions.containsKey(p)
            ? extendedEndCycle(p.getEndCycle()) : p.getEndCycle();
    }

    static int extendedEndCycle(int endCycle){ return endCycle + TICK; }

    private int trackedEnd(Projectile p){
        return extensions.contains(p) ? extendedEndCycle(p.getEndCycle()) : p.getEndCycle();
    }

    public ProjectilePosition position(Projectile p){ return positions.get(p); }

    private static RetroProjectile attackStyle(int animation){
        switch(animation){
            case HUMAN_CASTSTRIKE: case HUMAN_CASTSTRIKE_STAFF:
            case HUMAN_CASTWAVE: case HUMAN_CASTWAVE_STAFF:
            case HUMAN_CAST_SURGE: case HUMAN_CAST_SURGE_FAST: case HUMAN_CAST_SURGE_WALKMERGE:
            case HUMAN_SPELLCAST_GRASP: case HUMAN_SPELLCAST_DEMONBANE:
            case HUMAN_CASTCONFUSE: case HUMAN_CASTCONFUSE_STAFF: case HUMAN_CASTCURSE: case HUMAN_CASTCURSE_STAFF:
            case HUMAN_CASTWEAKEN: case HUMAN_CASTWEAKEN_STAFF: case HUMAN_CASTENFEEBLE: case HUMAN_CASTENFEEBLE_STAFF:
            case HUMAN_CASTSTUN: case HUMAN_CASTSTUN_STAFF: case HUMAN_CASTCRUMBLEUNDEAD: case HUMAN_CASTCRUMBLEUNDEAD_STAFF:
            case HUMAN_CASTING_TELE_BLOCK: case HUMAN_CASTING_TELE_BLOCK_STAFF:
            case HUMAN_CASTIBANBLAST: case HUMAN_CASTENTANGLE: case HUMAN_CASTENTANGLE_STAFF:
            case TFA_HUMAN_ZORYA_TOME_ATTACK: case TFA_HUMAN_ZORYA_TOME_ATTACK_FEMALE:
            case TFA_HUMAN_ZORYA_TOME_SPECIAL_ATTACK: case TFA_HUMAN_ZORYA_TOME_SPECIAL_ATTACK_FEMALE:
                return RetroProjectile.MAGE;
            case HUMAN_BOW: case HUMAN_CROSSBOW: case HUMAN_THROW:
            case XBOWS_HUMAN_FIRE_AND_RELOAD: case XBOWS_HUMAN_FIRE_AND_RELOAD_PVN:
            case BARROWS_REPEATING_CROSSBOW_FIRE:
            case TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_LEFT: case TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_LEFT_PVN:
            case TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_RIGHT: case TFA_HUMAN_ASCENSION_CROSSBOW_FIRE_RIGHT_PVN:
            case HUMAN_WEAPON_BOW_VENATOR01_SHOOT: case HUMAN_WEAPON_BOW_SCORCHED_01_SPEC:
            case HUMAN_ATLATL_ATTACK_RANGED_01:
            case HUMAN_THROW_DART1: case HUMAN_THROW_DART2: case II_HUMAN_DART_THROW:
            case HUMAN_DRAGON_KNIFE: case HUMAN_DRAGON_KNIFE_P:
            case HUMAN_SPECIAL01_WEBWEAVER:
            case HUMAN_GLAIVE_RALOS01_CHARGED_THROW: case HUMAN_GLAIVE_RALOS01_UNCHARGED_THROW:
            case HUMAN_GLAIVE_RALOS01_CHARGED_SPECIAL: case HUMAN_GLAIVE_RALOS01_UNCHARGED_SPECIAL:
            case SNAKEBOSS_BLOWPIPE_ATTACK:
            case SNAKEBOSS_BLOWPIPE_ATTACK_ORNAMENT:
            case DRYGORE_BLOWPIPE_ATTACK:
            case CAMPHOR_BLOWPIPE_ATTACK:
            case IRONWOOD_BLOWPIPE_ATTACK:
            case ROSEWOOD_BLOWPIPE_ATTACK:
            case ROSEWOOD_BLOWPIPE_SPECIAL_ATTACK: return RetroProjectile.RANGE;
            default: return null;
        }
    }

    public void tick(){
        int cycle = client.getGameCycle();
        if(!flights.isEmpty()) flights.entrySet().removeIf(entry -> {
            var p = entry.getKey();
            // Keep the previous hit available when the bounce arrives after the native flight expires.
            return trackedEnd(p) < cycle && (entry.getValue() != RetroProjectile.RANGE
                || venatorRicochetId(p.getId()) == -1 || p.getEndCycle() + TICK < cycle);
        });
        if(!starts.isEmpty()) starts.keySet().removeIf(p -> trackedEnd(p) < cycle);
        if(!endpoints.isEmpty()) endpoints.keySet().removeIf(p -> trackedEnd(p) < cycle);
        if(!positions.isEmpty()) positions.keySet().removeIf(p -> trackedEnd(p) < cycle);
        if(!traces.isEmpty()) traces.keySet().removeIf(p -> trackedEnd(p) < cycle);
        if(!launches.isEmpty()) launches.keySet().removeIf(p -> p.getEndCycle() < cycle);
        if(!extensions.isEmpty()) extensions.removeIf(p -> extendedEndCycle(p.getEndCycle()) < cycle);
        if(attack != null && cycle - attack.cycle > TICK) attack = null;
        if(lastCast != null && cycle - lastCast.cycle > TICK) lastCast = null;
        var local = client.getLocalPlayer();
        previous = local == null || !enabled() ? null : new Shot(local, cycle);
        if(log.isDebugEnabled() && config.debugLogClassifications()){
            int xp = client.getSkillExperience(Skill.MAGIC);
            magicGain = lastMagicXp < 0 ? 0 : Math.max(0, xp - lastMagicXp);
            lastMagicXp = xp;
        } else lastMagicXp = -1;
    }

    public void clear(){
        flights.clear();
        starts.clear();
        endpoints.clear();
        positions.clear();
        traces.clear();
        launches.clear();
        extensions.clear();
        attack = lastCast = previous = null;
        lastMagicXp = -1;
        magicGain = 0;
    }

    public void observe(Projectile p, boolean ambiguous){
        if(flights.containsKey(p)) return;
        Actor source = p.getSourceActor();
        int id = p.getId();
        var known = RetroProjectile.travel(id);
        RetroProjectile result = source instanceof Player ? known : null;
        String reason = source == null ? "unresolved source" : source instanceof Player ? "travel" : "non-player";
        if(isVenatorRicochet(p, id)){
            result = RetroProjectile.RANGE;
            reason = "Venator ricochet";
            // The native hop starts at the previous target, so it needs no player launch offset.
            starts.put(p, null);
        } else if(source == null && ambiguous) reason = "stacked source";
        else if(result == null && (source == null || source instanceof Player)
            && id != SpotanimID.CANNONBALL_TRAVEL && id != SpotanimID.TELEGRAB_TRAVEL
            && id != SpotanimID.NEX_FINALE_ATTACK_PROJ){
            Shot shot = match(p, (Player) source);
            // A manual spell can leave the previous weapon target selected.
            if(shot == null && source == null && known == RetroProjectile.MAGE) shot = castAtOrigin(p);
            if(shot != null){
                result = known != null ? known : attackStyle(shot.animation);
                reason = known != null ? "matched launch" : result != null ? "attack animation" : "unknown graphic";
            }
        }
        // Wait for launch before finalizing an unresolved queued shot.
        if(!ambiguous && result == null && p.getStartCycle() > client.getGameCycle()) return;
        flights.put(p, result);
        launches.remove(p);

        if(log.isDebugEnabled() && config.debugLogClassifications()){
            var local = client.getLocalPlayer();
            log.debug("Retro projectile origin={} localTile={} start={} id={} source={} animation={} localAnimation={} category={} style={} magicXpDelta={} result={} reason={}",
                p.getSourcePoint(), local == null ? null : local.getWorldLocation(), p.getStartCycle(), p.getId(), source == null ? "none" : source == local ? "local" : source instanceof Player ? "player" : "npc",
                source == null ? -1 : source.getAnimation(), local == null ? -1 : local.getAnimation(),
                client.getVarbitValue(VarbitID.COMBAT_WEAPON_CATEGORY), client.getVarpValue(VarPlayerID.COM_MODE),
                magicGain, RetroProjectile.enabled(result, config), reason);
        }
    }

    private boolean isVenatorRicochet(Projectile p, int id){
        if((id != SpotanimID.LEAGUE_5_VENTATOR_PROJ && id != SpotanimID.NEX_FINALE_ATTACK_PROJ)
            || !(p.getTargetActor() instanceof NPC)
            || p.getEndCycle() - p.getStartCycle() != VENATOR_RICOCHET_CYCLES)
            return false;
        var origin = p.getSourcePoint();
        if(origin == null) return false;

        // Captured hops start on the previous target's tile in the cycle that shot lands.
        for(var entry : flights.entrySet()){
            var previous = entry.getKey();
            if(entry.getValue() == RetroProjectile.RANGE && previous.getEndCycle() == p.getStartCycle()
                && venatorRicochetId(previous.getId()) == id && origin.equals(previous.getTargetPoint()))
                return true;
        }
        return false;
    }

    private static int venatorRicochetId(int previousId){
        switch(previousId){
            case SpotanimID.LEAGUE_5_VENTATOR_PROJ: return SpotanimID.LEAGUE_5_VENTATOR_PROJ;
            case SpotanimID.ARROW_VENATOR01_TRAVEL01:
            case SpotanimID.ARROW_VENATOR01_TRAVEL01_NOGLOW:
            case SpotanimID.NEX_FINALE_ATTACK_PROJ: return SpotanimID.NEX_FINALE_ATTACK_PROJ;
            default: return -1;
        }
    }

    private Shot castAtOrigin(Projectile p){
        if(lastCast != null && lastCast.atOrigin(p)) return lastCast;
        Shot launch = launches.get(p);
        if(launch != null && launch.atOrigin(p) && attackStyle(launch.animation) == RetroProjectile.MAGE) return launch;
        var local = client.getLocalPlayer();
        if(local == null || attackStyle(local.getAnimation()) != RetroProjectile.MAGE) return null;
        var now = new Shot(local, client.getGameCycle());
        return now.atOrigin(p) ? now : null;
    }

    private Shot match(Projectile p, Player source){
        var local = client.getLocalPlayer();
        Player shooter = source == null ? local : source;
        if(shooter == null) return null;
        Shot launch = launches.get(p);
        if(shooter == local && launch != null && launch.matches(p) && attackStyle(launch.animation) != null)
            return launch;
        var now = new Shot(shooter, client.getGameCycle());
        if(now.matches(p)) return now;
        if(shooter != local) return null;
        if(launch != null && launch.matches(p)) return launch;
        if(attack != null && attack.matches(p)) return attack;
        return previous != null && previous.matches(p) ? previous : null;
    }

    public RetroProjectile resolve(Projectile p){
        if(!enabled()) return null;
        observe(p, false);
        return RetroProjectile.enabled(flights.get(p), config);
    }
}
