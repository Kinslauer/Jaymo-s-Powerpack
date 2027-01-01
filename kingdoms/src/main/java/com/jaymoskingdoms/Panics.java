package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.BladeClash;
import com.jaymoskingdoms.fight.stealth.BodySight;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-19), 45 dead in Ardenstead's streets and a guard beating a monk while everyone walked about: "LIFE IS TOO
 * CHEAP AROUND HERE AND NOONE CARES ... THEY SHOULD ALL FREAK OUT AND HIDE IF THERE IS THAT MUCH BLOODSHED AND THEY DONT
 * FIGHT". His picks c1 to c7:
 * <ul>
 * <li><b>What counts</b> (c1): anyone drawing a person's blood (a brawl, a guard beating someone, a killing, a player's blows,
 * a monster's), and bodies lying about. A friendly bout ({@link com.jaymoskingdoms.forms.FriendlyBouts}), a festival bout ({@code Bouts}) and a
 * sentence carried out at an audience ({@link Arrests#sentenced}) don't, nor a peaceful death ({@link #peaceful}).</li>
 * <li><b>The dread</b> (c2): each part of town keeps a score ({@link #MARKS}): a death {@link #DEATH}, a body found
 * {@link #BODY}, someone bleeding or downed {@link #HURT}, a scream {@link #SCREAM}. At {@link #PANIC_AT} within
 * {@link #REACH} blocks in {@link #WINDOW}, every non-fighter there panics ({@link Zone}).</li>
 * <li><b>Panic</b> (c3): they scream, take their own children ({@link Frights#panic}) and sprint home, where they shut the
 * door and keep from the windows; some crouch by the bed, some go down to the cellar if the house has one
 * ({@link #refine}).</li>
 * <li><b>Home too far or cut off</b> (c4): the nearest building with a roof and a door, anyone's, out to {@link #DOOR_REACH};
 * (Andy 2026-12-23, h1: "he is hiding in plain sight") with none, nobody crouches in the open: they run out of sight of the
 * danger and keep away from it, moving on whenever it comes back into view ({@link #seen}).</li>
 * <li><b>A fire beats hiding</b> (Andy 2026-12-23, f1/f2): a grown one hiding who hears the fire alarm goes to fight it, even
 * while the fighting goes on ({@link FireAlarm}); once it's out they hide again if the quiet minute isn't up, or go back to their day.</li>
 * <li><b>No one stands watching</b> (c5): a non-fighter with danger about who isn't running hides as well
 * ({@link #watching}; not from a fire, which everyone grown fights); Jade and their words say they're hiding ({@code TalkBusy.Why#HIDING}).</li>
 * <li><b>The all-clear</b> (c6): they stay hidden until {@link #QUIET} passes with no new blood near; then the bravest of them
 * peeks out ({@link #PEEK}) and calls it, and the rest come out after.</li>
 * <li><b>Who doesn't hide</b> (c7): guards and soldiers fight by temper as ever; the brave who carry a weapon go to help, at
 * whoever is drawing blood unless that's a guard about his work ({@link #help}); a healer comes out once the fighting has
 * stopped ({@link #HEALER_QUIET}) to tend the downed ({@link Downed}); a parent takes their child first.</li>
 * </ul>
 * <b>Only what they could know</b> (Andy, 2026-12-25: "they need to keep a realistic sightline to react to"): a body counts
 * once one of the people has seen it, and only a person's, not a beast's or a monster's carcass ({@link #bodies}); a panic
 * sends into hiding only those who see where it is or hear it through the walls and ground between ({@link #aware}).
 * <p>Nothing is saved: a zone lasts only while its town is about a player.
 */
final class Panics {
	/** How often the dread is weighed and the hiding looked after (ticks). */
	static final int EVERY = 20;
	/** The weights (c2). */
	static final int DEATH = 3, BODY = 1, HURT = 1, SCREAM = 1;
	/** Panic at this score, from marks this near each other, this recent (ticks). */
	static final int PANIC_AT = 6;
	static final double REACH = 24.0;
	static final long WINDOW = 20L * 120;
	/** Hidden till this long with no new blood near (ticks); the one who peeks out looks this long before the all-clear. */
	static final long QUIET = 20L * 60, PEEK = 20L * 5;
	/** A healer comes out to the downed after this long with no new blood (ticks). */
	static final long HEALER_QUIET = 20L * 20;
	/** The rest come out over this long after the all-clear (ticks). */
	static final int FOLLOW_SPREAD = 60;
	/** Home counts if it's this near; it's cut off if the danger is this near it. */
	static final double HOME_REACH = 64.0, CUT_OFF = 8.0;
	/** A door of a roofed building this near will do (h1: out to 48, the nearest first). */
	static final int DOOR_REACH = 48;
	/** Hiding in the open: the danger counts as in sight this near (blocks), and from this high on it (its eyes). */
	static final double SEEN_REACH = 48.0, EYE = 1.6;
	/** Within a house: how far from the bed a hiding spot may be; the chances of the cellar and of crouching by the bed. */
	static final int HOUSE_REACH = 4, CELLAR_REACH = 6, CELLAR_DEPTH = 3;
	static final float CELLAR_CHANCE = 0.5F, BY_BED_CHANCE = 0.35F;
	/** At the spot (blocks); the doors shut round it. */
	static final double AT_SPOT = 1.6;
	static final int DOORS_SHUT = 4;
	/** The most sent to hide in a zone each look (a whole street isn't looked over in one tick). */
	static final int MOST_EACH = 8;
	/** The chance each one panicking screams aloud; at most one line in this long per zone (ticks). */
	static final float SCREAM_CHANCE = 0.5F;
	static final long LINE_GAP = 40L;
	/** A brave one's blow at whoever's drawing blood: reach, damage, ticks between, pace. */
	static final double HELP_REACH = 2.2;
	static final float HELP_BLOW = 4.0F, HELP_SPEED = 0.9F;
	static final int HELP_TICKS = 25;
	static final int LINES = 4;
	static final double SAY_RANGE = 24.0;
	/**
	 * One near a panic who neither saw nor heard it is looked at again after this long (ticks); a body counts once one of the
	 * people sees it this near (blocks).
	 */
	static final long AWARE_EVERY = 60L;
	static final double BODY_SEEN = 24.0;

	/** One thing seen: where, when, how much, and what it was (each victim, body or scream counts once). */
	private record Mark(ResourceKey<Level> dimension, Vec3 at, long time, int weight, String key, boolean blood, @Nullable UUID by) {
	}

	private static final List<Mark> MARKS = new ArrayList<>();
	private static final Set<String> COUNTED = new HashSet<>();
	/** Bodies already counted, till when (they don't set the town off again every {@link #WINDOW} while they lie there). */
	private static final Map<UUID, Long> BODIES_SEEN = new HashMap<>();
	static final long BODY_MEMORY = 20L * 60 * 20;
	/** Those who died in their sleep or of their years (their bodies frighten nobody), till when it's remembered. */
	private static final Map<UUID, Long> PEACEFUL = new HashMap<>();

	/**
	 * One hiding: where, whether they crouch there, whether it's in the open (no roof found: they keep out of sight, h1),
	 * whether they've got there, whether they're off at a fire (f1), and (after the all-clear) when they come out.
	 */
	private static final class Hide {
		BlockPos spot;
		final boolean crouch, open;
		boolean there, fire;
		long out = -1L;

		Hide(BlockPos spot, boolean crouch) {
			this(spot, crouch, false);
		}

		Hide(BlockPos spot, boolean crouch, boolean open) {
			this.spot = spot;
			this.crouch = crouch;
			this.open = open;
		}
	}

	/** A part of town in a panic. */
	private static final class Zone {
		final ResourceKey<Level> dimension;
		Vec3 at;
		long blood;
		@Nullable UUID attacker, victim;
		final Map<UUID, Hide> hidden = new HashMap<>();
		/** Those near who neither saw nor heard it, till when ({@link #aware}). */
		final Map<UUID, Long> unaware = new HashMap<>();
		@Nullable UUID peeker;
		long peekFrom = -1L, cleared = -1L, said = Long.MIN_VALUE;

		Zone(ResourceKey<Level> dimension, Vec3 at, long blood) {
			this.dimension = dimension;
			this.at = at;
			this.blood = blood;
		}
	}

	private static final List<Zone> ZONES = new ArrayList<>();
	/** Who's hiding in which zone. */
	private static final Map<UUID, Zone> IN = new HashMap<>();
	/** Glass, by block (its name has "glass" in it: mods' windows too). */
	private static final Map<Block, Boolean> GLASS = new IdentityHashMap<>();
	private static final Map<UUID, Long> NEXT_BLOW = new HashMap<>();

	private Panics() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken <= 0.0F || !(entity.level() instanceof ServerLevel level) || !Bloodshed.person(entity)) {
				return;
			}
			Entity by = source.getEntity();
			if (!(by instanceof LivingEntity hurter) || hurter == entity || excused(entity, hurter)) {
				return;
			}
			long now = level.getGameTime();
			mark(level, entity.position(), now, HURT, "hurt/" + entity.getUUID(), true, hurter);
			if (entity instanceof Villager v && !v.isBaby() && !Downed.isGuard(v) && !McaCompat.isGuard(v) && !Bloodshed.fighter(v)) {
				// (a non-fighter struck cries out)
				mark(level, entity.position(), now, SCREAM, "scream/" + entity.getUUID(), true, hurter);
			}
			blooded(level, entity.position(), now, hurter, entity);
			// Bloodshed already alerts witnesses to attacks by predators.
			if (!(hurter instanceof net.minecraft.world.entity.Mob mob && Bloodshed.preys(mob))) {
				Frights.fight(level, entity, hurter, now);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity.level() instanceof ServerLevel level) || !Bloodshed.person(entity)) {
				return;
			}
			Entity by = source.getEntity();
			boolean bled = COUNTED.contains("hurt/" + entity.getUUID());
			if (by == null && !bled || PEACEFUL.containsKey(entity.getUUID())
				|| by instanceof LivingEntity hurter && hurter != entity && excused(entity, hurter)) {
				return;
			}
			long now = level.getGameTime();
			mark(level, entity.position(), now, DEATH, "death/" + entity.getUUID(), true, by instanceof LivingEntity l ? l : null);
			blooded(level, entity.position(), now, by instanceof LivingEntity l ? l : null, entity);
		});
		ServerTickEvents.END_SERVER_TICK.register(Panics::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MARKS.clear();
			COUNTED.clear();
			BODIES_SEEN.clear();
			PEACEFUL.clear();
			ZONES.clear();
			IN.clear();
			NEXT_BLOW.clear();
		});
	}

	/** {@code who} died peacefully (old age): their body frightens nobody (Andy's pick f2). */
	static void peaceful(LivingEntity who) {
		PEACEFUL.put(who.getUUID(), who.level().getGameTime() + 24000L * 2);
	}

	/** {@code body} (one the Kitchen keeps) is of one who died peacefully. */
	static boolean peacefulBody(Entity body) {
		return DeadBodies.owner(body).map(PEACEFUL::containsKey).orElse(false);
	}

	/** {@code at} is in a part of town in a panic, not yet called clear. */
	static boolean inPanic(ServerLevel level, Vec3 at) {
		for (Zone z : ZONES) {
			if (z.cleared < 0 && z.dimension.equals(level.dimension()) && z.at.distanceToSqr(at) < REACH * REACH) {
				return true;
			}
		}
		return false;
	}

	/** Blood drawn within {@code range} of {@code at} in the last {@code ticks}: a fight there. */
	static boolean bloodNear(ServerLevel level, Vec3 at, double range, long ticks) {
		long now = level.getGameTime();
		for (Mark m : MARKS) {
			if (m.blood() && now - m.time() <= ticks && m.dimension().equals(level.dimension()) && m.at().distanceToSqr(at) < range * range) {
				return true;
			}
		}
		return false;
	}

	/** {@code v} is hiding from bloodshed just now (not while off fighting a fire, f1). */
	static boolean hiding(Entity v) {
		Zone z = IN.get(v.getUUID());
		Hide h = z == null ? null : z.hidden.get(v.getUUID());
		return h != null && !h.fire;
	}

	/** A blow that isn't bloodshed to the town: a friendly bout, a festival bout, a sentence at an audience. */
	static boolean excused(LivingEntity victim, LivingEntity hurter) {
		if (com.jaymoskingdoms.forms.FriendlyBouts.between(victim, hurter) || Arrests.sentenced(victim)) {
			return true;
		}
		return victim instanceof Player a && com.jaymoskingdoms.forms.Bouts.entered(a.getUUID())
			|| hurter instanceof Player b && com.jaymoskingdoms.forms.Bouts.entered(b.getUUID());
	}

	private static void mark(ServerLevel level, Vec3 at, long now, int weight, String key, boolean blood, @Nullable Entity by) {
		if (!COUNTED.add(key)) {
			return;
		}
		MARKS.add(new Mark(level.dimension(), at, now, weight, key, blood, by == null ? null : by.getUUID()));
	}

	/** New blood at {@code at}: any zone round it starts its quiet over, and knows who did it to whom. */
	private static void blooded(ServerLevel level, Vec3 at, long now, @Nullable LivingEntity by, LivingEntity victim) {
		for (Zone z : ZONES) {
			if (z.dimension.equals(level.dimension()) && z.at.distanceToSqr(at) < REACH * REACH) {
				z.blood = now;
				z.attacker = by == null ? null : by.getUUID();
				z.victim = victim.getUUID();
				if (z.peeker != null || z.cleared >= 0) {
					// (more blood while the bravest looked out, or as they came out: back in)
					z.peeker = null;
					z.peekFrom = -1L;
					z.cleared = -1L;
				}
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		long now = server.overworld().getGameTime();
		PEACEFUL.values().removeIf(until -> until < now);
		BODIES_SEEN.values().removeIf(until -> until < now);
		MARKS.removeIf(m -> {
			if (now - m.time() > WINDOW) {
				COUNTED.remove(m.key());
				return true;
			}
			return false;
		});
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty()) {
				continue;
			}
			bodies(level, now);
			watching(level, now);
			weigh(level, now);
		}
		for (Zone z : new ArrayList<>(ZONES)) {
			ServerLevel level = server.getLevel(z.dimension);
			if (level == null || !level.isPositionEntityTicking(BlockPos.containing(z.at))) {
				end(level, z);
				continue;
			}
			step(level, z, now);
		}
	}

	/** Bodies (the downed, and the dead the Kitchen keeps) round the players that one of the people has seen, each counted once. */
	private static void bodies(ServerLevel level, long now) {
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			for (Entity e : level.getEntities((Entity)null, player.getBoundingBox().inflate(48.0),
				e -> e.isAlive() && (DeadBodies.isBody(e) || e instanceof LivingEntity l && Bloodshed.person(l) && Downed.isDowned(l)))) {
				if (DeadBodies.isBody(e)) {
					Optional<UUID> owner = DeadBodies.owner(e);
					if (owner.isPresent() && PEACEFUL.containsKey(owner.get())) {
						continue;
					}
					// (Andy, 2026-12-25) one of the people's bodies (not a beast's or a monster's carcass), once one of them has
					// seen it: a body under the ground or behind walls frightens nobody
					if (!BODIES_SEEN.containsKey(e.getUUID()) && personBody(level, e) && seenByAnyone(level, e)) {
						BODIES_SEEN.put(e.getUUID(), now + BODY_MEMORY);
						mark(level, e.position(), now, BODY, "body/" + e.getUUID(), false, null);
					}
				} else if (!com.jaymoskingdoms.forms.FriendlyBouts.in(e.getUUID()) && !Arrests.sentenced(e) && !COUNTED.contains("hurt/" + e.getUUID())
					&& seenByAnyone(level, e)) {
					mark(level, e.position(), now, HURT, "hurt/" + e.getUUID(), true, ((LivingEntity) e).getLastHurtByMob());
				}
			}
		}
	}

	/** {@code body} is a person's: a villager's, a folk's or a player's, not a beast's or a monster's. */
	private static boolean personBody(ServerLevel level, Entity body) {
		return DeadBodies.isPlayerBody(body) || DeadBodies.isVillagerBody(body) || Bearers.who(level, body).person();
	}

	/** One of the people awake within {@link #BODY_SEEN} sees {@code e} lying there ({@link BodySight}: the dark, cover and walls hide it). */
	private static boolean seenByAnyone(ServerLevel level, Entity e) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, e.getBoundingBox().inflate(BODY_SEEN),
			v -> v != e && v.isAlive() && !v.isSleeping() && !Downed.isDowned(v))) {
			if (BodySight.sees(level, v, e, BODY_SEEN)) {
				return true;
			}
		}
		return false;
	}

	/** Where the dread is up to {@link #PANIC_AT}: a zone (or the one already there, grown). */
	private static void weigh(ServerLevel level, long now) {
		List<Mark> here = MARKS.stream().filter(m -> m.dimension().equals(level.dimension())).toList();
		if (here.size() < 2) {
			return;
		}
		for (Mark m : here) {
			int score = 0;
			for (Mark o : here) {
				if (o.at().distanceToSqr(m.at()) < REACH * REACH) {
					score += o.weight();
				}
			}
			if (score < PANIC_AT) {
				continue;
			}
			Zone zone = null;
			for (Zone z : ZONES) {
				if (z.dimension.equals(level.dimension()) && z.at.distanceToSqr(m.at()) < REACH * REACH) {
					zone = z;
					break;
				}
			}
			Mark latest = here.stream().filter(o -> o.blood() && o.at().distanceToSqr(m.at()) < REACH * REACH)
				.max(java.util.Comparator.comparingLong(Mark::time)).orElse(null);
			long lastBlood = latest == null ? now : latest.time();
			if (zone == null) {
				zone = new Zone(level.dimension(), m.at(), lastBlood);
				zone.attacker = latest == null ? null : latest.by();
				ZONES.add(zone);
				JaymosKingdoms.LOGGER.info("[panic] bloodshed at {} (dread {}): the townsfolk hide", BlockPos.containing(m.at()).toShortString(), score);
			} else if (lastBlood > zone.blood && zone.cleared < 0) {
				zone.blood = lastBlood;
			}
		}
	}

	// ---- in a zone ----

	private static void step(ServerLevel level, Zone z, long now) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		long quiet = now - z.blood;
		int sent = 0;
		// (who's there: those hiding already, and every non-fighter within reach of it)
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(BlockPos.containing(z.at)).inflate(REACH), Villager::isAlive)) {
			if (IN.containsKey(v.getUUID()) || z.cleared >= 0 || !aware(level, z, v, now)) {
				continue;
			}
			if (helper(v)) {
				help(level, z, v, now);
				continue;
			}
			if (!hides(server, v) || quiet >= QUIET || healer(v) && quiet >= HEALER_QUIET || !v.isBaby() && FireAlarm.alarmed(v)) {
				// (f1: those with the fire alarm in their ears go to the fire, not into hiding)
				continue;
			}
			UUID parent = parentTaking(level, v);
			if (parent != null) {
				// (a parent has them: they go along)
				continue;
			}
			hide(level, z, v, z.at, now);
			if (++sent >= MOST_EACH) {
				break;
			}
		}
		for (Map.Entry<UUID, Hide> e : new ArrayList<>(z.hidden.entrySet())) {
			if (!(level.getEntity(e.getKey()) instanceof Villager v) || !v.isAlive() || Downed.isDowned(v)) {
				release(level, z, e.getKey());
				continue;
			}
			Hide h = e.getValue();
			if (!v.isBaby() && FireAlarm.alarmed(v)) {
				// (Andy 2026-12-23, f1: "could easily fight the fire instead") a fire in town beats hiding, even while the
				// fighting goes on: let go of the fright, and the alarm turns them out to it (FireAlarm, Firefighting)
				if (!h.fire) {
					h.fire = true;
					h.there = false;
					Frights.calm(v.getUUID());
					v.setShiftKeyDown(false);
					if (e.getKey().equals(z.peeker)) {
						z.peeker = null;
					}
				}
				continue;
			}
			if (h.fire) {
				// (f2) the fire's out: back into hiding while the quiet minute isn't up, otherwise back to their day
				h.fire = false;
				if (h.out >= 0 || quiet >= QUIET) {
					release(level, z, e.getKey());
					continue;
				}
			}
			if (h.out >= 0) {
				if (now >= h.out) {
					release(level, z, e.getKey());
				}
				continue;
			}
			if (healer(v) && quiet >= HEALER_QUIET) {
				// (c7: the fighting's stopped, the healer goes to the downed)
				release(level, z, e.getKey());
				continue;
			}
			if (e.getKey().equals(z.peeker)) {
				continue;
			}
			Frights.hold(v.getUUID(), now + EVERY * 3);
			BlockPos to = Frights.runningTo(v.getUUID());
			if (to == null) {
				// (its fright ran out, or something else took it over: sent again)
				Frights.panic(level, v, h.spot, z.at, now + EVERY * 3);
				to = h.spot;
			}
			Frights.keepOn(level, v, now);
			if (!h.there && v.position().distanceToSqr(Vec3.atBottomCenterOf(to)) <= AT_SPOT * AT_SPOT) {
				h.there = true;
				shutDoors(level, v);
			}
			if (h.open && h.there) {
				// (h1) no roof to be had: never standing still where the danger can see them; on, away from it again
				Vec3 danger = danger(level, z);
				if (seen(level, v, danger)) {
					h.spot = Frights.away(level, v, danger);
					h.there = false;
					Frights.calm(v.getUUID());
					Frights.panic(level, v, h.spot, danger, now + EVERY * 3);
					continue;
				}
			}
			if (h.there) {
				v.setShiftKeyDown(h.crouch || !level.canSeeSky(v.blockPosition().above()));
				v.getLookControl().setLookAt(z.at.x, z.at.y + 1.0, z.at.z);
			}
		}
		// (c6: quiet long enough, the bravest looks out; a while more, they call it, and everyone comes out)
		if (z.cleared < 0 && quiet >= QUIET) {
			if (z.peeker == null) {
				Villager bravest = bravest(level, z);
				if (bravest == null) {
					end(level, z);
					return;
				}
				z.peeker = bravest.getUUID();
				z.peekFrom = now;
				Frights.calm(bravest.getUUID());
				bravest.setShiftKeyDown(false);
				BehaviorUtils.setWalkAndLookTargetMemories(bravest, Construction.standable(level, BlockPos.containing(z.at), 3), 0.5F, 3);
			} else if (now - z.peekFrom >= PEEK) {
				Entity peeker = level.getEntity(z.peeker);
				if (peeker instanceof Villager v && v.isAlive()) {
					say(level, z, v, "clear", now, true);
				}
				z.cleared = now;
				for (Map.Entry<UUID, Hide> e : z.hidden.entrySet()) {
					e.getValue().out = now + random.nextInt(FOLLOW_SPREAD);
				}
				if (z.peeker != null) {
					release(level, z, z.peeker);
				}
				JaymosKingdoms.LOGGER.info("[panic] all clear at {}: {} come out", BlockPos.containing(z.at).toShortString(), z.hidden.size());
			}
		}
		if (z.cleared >= 0 && z.hidden.isEmpty()) {
			end(level, z);
		}
	}

	/**
	 * Andy (2026-12-25), a cellar of townsfolk hiding from nothing he could see: "they need to keep a realistic sightline to
	 * react to". {@code v} knows of the bloodshed only if it sees where it was ({@link Sightlines#sees}) or hears it (the
	 * screams and blows, {@link #REACH} in the open) through the walls and ground between ({@link Sightlines#hears}). One
	 * that doesn't is looked at again after {@link #AWARE_EVERY}.
	 */
	private static boolean aware(ServerLevel level, Zone z, Villager v, long now) {
		Long next = z.unaware.get(v.getUUID());
		if (next != null && now < next) {
			return false;
		}
		if (Sightlines.notices(level, v, z.at.add(0.0, 1.0, 0.0), REACH)) {
			z.unaware.remove(v.getUUID());
			return true;
		}
		z.unaware.put(v.getUUID(), now + AWARE_EVERY);
		return false;
	}

	/** {@code v} goes to hide from the bloodshed at {@code from}. */
	private static void hide(ServerLevel level, Zone z, Villager v, Vec3 from, long now) {
		if (v.isSleeping()) {
			v.stopSleeping();
		}
		Hide h = place(level, v, from);
		z.hidden.put(v.getUUID(), h);
		IN.put(v.getUUID(), z);
		Frights.panic(level, v, h.spot, from, now + EVERY * 3);
		if (!h.open && !h.spot.equals(Frights.runningTo(v.getUUID()))) {
			// (running from the fight already, to somewhere out in the open: it makes for its hiding place instead)
			Frights.redirect(v.getUUID(), h.spot);
		}
		if (!v.isBaby() && level.getRandom().nextFloat() < SCREAM_CHANCE) {
			say(level, z, v, "scream", now, false);
		}
	}

	private static void release(@Nullable ServerLevel level, Zone z, UUID id) {
		z.hidden.remove(id);
		IN.remove(id);
		if (id.equals(z.peeker)) {
			z.peeker = null;
		}
		Frights.calm(id);
		if (level != null && level.getEntity(id) instanceof Villager v) {
			v.setShiftKeyDown(false);
		}
	}

	private static void end(@Nullable ServerLevel level, Zone z) {
		for (UUID id : new ArrayList<>(z.hidden.keySet())) {
			release(level, z, id);
		}
		ZONES.remove(z);
		// (what was seen has been seen: it doesn't set them off again the moment they're out)
		MARKS.removeIf(m -> {
			if (m.dimension().equals(z.dimension) && m.at().distanceToSqr(z.at) < REACH * REACH) {
				COUNTED.remove(m.key());
				return true;
			}
			return false;
		});
	}

	private static void say(ServerLevel level, Zone z, Villager v, String kind, long now, boolean always) {
		if (!always && now - z.said < LINE_GAP) {
			return;
		}
		z.said = now;
		Speech.say(level, v, Component.translatable("panic.jaymoskingdoms." + kind + "." + level.getRandom().nextInt(LINES)),
			kind.equals("clear") ? Speech.WHITE : Speech.YELLOW, SAY_RANGE);
	}

	// ---- who ----

	/** A non-fighter who hides: not a guard or soldier, not one who stands firm (bar the brave with nothing in hand), not busy being held. */
	static boolean hides(MinecraftServer server, Villager v) {
		if (Downed.isGuard(v) || McaCompat.isGuard(v) || Bloodshed.fighter(v) || v instanceof Worker w && WarParties.isSoldier(w)) {
			return false;
		}
		if (Downed.isDowned(v) || Captives.bound(v) || Arrests.held(v) || McaCompat.following(v) != null || McaCompat.hiredMercenary(v)
			|| Downed.helping(v) || v.isPassenger()) {
			return false;
		}
		// (the brave stand, as ever: those with a weapon help, c7)
		return !Frights.standsFirm(server, v);
	}

	/** (c7) The brave with a weapon in hand: they help, not hide. */
	static boolean helper(Villager v) {
		return !v.isBaby() && Temperaments.fearless(v) && BladeClash.armed(v) && !Downed.isGuard(v) && !McaCompat.isGuard(v) && !Downed.isDowned(v)
			&& !Captives.bound(v) && !Arrests.held(v);
	}

	/** A healer: the town's cleric. */
	static boolean healer(Villager v) {
		return !v.isBaby() && v.getVillagerData().profession().is(VillagerProfession.CLERIC);
	}

	/** One of {@code v}'s parents taking them along just now (Frights), or null. */
	private static @Nullable UUID parentTaking(ServerLevel level, Villager v) {
		if (!v.isBaby()) {
			return null;
		}
		for (UUID parent : McaCompat.parents(v)) {
			if (v.getUUID().equals(Frights.taking(parent))) {
				return parent;
			}
		}
		return null;
	}

	/** The bravest of those hiding (grown): the brave, then the bold, the dutiful, the rest, the gloomy, the timid. */
	private static @Nullable Villager bravest(ServerLevel level, Zone z) {
		Villager best = null;
		int bestRank = Integer.MAX_VALUE;
		for (UUID id : z.hidden.keySet()) {
			Hide h = z.hidden.get(id);
			if (!(level.getEntity(id) instanceof Villager v) || !v.isAlive() || v.isBaby() || h.fire) {
				// (off at a fire: not the one to peek out)
				continue;
			}
			int rank = rank(v);
			if (rank < bestRank) {
				bestRank = rank;
				best = v;
			}
		}
		return best;
	}

	private static int rank(Villager v) {
		Temperaments.Temperament t = Temperaments.of(v);
		if (t == null) {
			return 3;
		}
		return switch (t) {
			case BRAVE -> 0;
			case PROUD, HOTHEADED -> 1;
			case DUTIFUL -> 2;
			case GLOOMY -> 4;
			case TIMID -> 5;
			default -> 3;
		};
	}

	/**
	 * (c7) A brave one with a weapon goes at whoever's drawing blood, unless that's a guard about his work or a friend of
	 * theirs; a monster is left to {@link TakeCover}'s brave as ever.
	 */
	private static void help(ServerLevel level, Zone z, Villager v, long now) {
		if (z.attacker == null || now - z.blood > HEALER_QUIET || !(level.getEntity(z.attacker) instanceof LivingEntity foe) || !foe.isAlive()
			|| Downed.isDowned(foe) || !Bloodshed.person(foe) || foe == v) {
			return;
		}
		if (foe instanceof Villager g && (Downed.isGuard(g) || McaCompat.isGuard(g)) || Arrests.busy(foe)
			|| foe instanceof ServerPlayer p && McaCompat.family(v, p) || v.distanceToSqr(foe) > REACH * REACH) {
			return;
		}
		if (v.distanceTo(foe) > HELP_REACH) {
			if (!Frights.walkingTo(v, foe, HELP_SPEED)) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(foe, true), HELP_SPEED, 1);
			}
			return;
		}
		if (now >= NEXT_BLOW.getOrDefault(v.getUUID(), 0L)) {
			NEXT_BLOW.put(v.getUUID(), now + HELP_TICKS);
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			foe.hurtServer(level, level.damageSources().mobAttack(v), HELP_BLOW);
		}
	}

	/** (c5) Non-fighters with danger in sight who aren't running: they hide too, rather than stand watching it. */
	private static void watching(ServerLevel level, long now) {
		MinecraftServer server = level.getServer();
		for (ServerPlayer player : level.players()) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(48.0),
				v -> v.isAlive() && !IN.containsKey(v.getUUID()) && !Frights.afraid(v.getUUID()))) {
				if (!hides(server, v) || helper(v) || parentTaking(level, v) != null) {
					continue;
				}
				Vec3 danger = Emergencies.threatSeen(v);
				if (danger == null || fire(danger) || FireAlarm.alarmed(v)) {
					// (a fire is fought by everyone grown, not hidden from: Firefighting)
					continue;
				}
				Zone z = null;
				for (Zone o : ZONES) {
					if (o.dimension.equals(level.dimension()) && o.at.distanceToSqr(danger) < REACH * REACH) {
						z = o;
						break;
					}
				}
				if (z == null) {
					// (a monster, a fire: the danger's own; it ends a while after nothing's been seen)
					z = new Zone(level.dimension(), danger, now);
					ZONES.add(z);
				} else if (z.cleared < 0) {
					z.blood = Math.max(z.blood, now);
				}
				hide(level, z, v, danger, now);
			}
		}
	}

	private static boolean fire(Vec3 at) {
		for (BlockPos fire : Firefighting.watched()) {
			if (fire.distToCenterSqr(at) < 1.0) {
				return true;
			}
		}
		return false;
	}

	// ---- where ----

	/** Where {@code v} hides from {@code danger}: home (c3), else a roofed building (c4), else away and out of its sight (h1). */
	private static Hide place(ServerLevel level, Villager v, Vec3 danger) {
		RandomSource random = level.getRandom();
		Optional<GlobalPos> home = McaCompat.home(v);
		if (home.isPresent() && home.get().dimension() == level.dimension()) {
			BlockPos bed = home.get().pos();
			// (a house in land that isn't made yet can't be looked over for a hiding place)
			if (Loaded.made(level, bed.offset(-CELLAR_REACH, 0, -CELLAR_REACH), bed.offset(CELLAR_REACH, 0, CELLAR_REACH))
				&& bed.closerThan(v.blockPosition(), HOME_REACH) && bed.distToCenterSqr(danger) > CUT_OFF * CUT_OFF) {
				return refine(level, bed, danger, random);
			}
		}
		BlockPos inside = indoors(level, v, danger);
		if (inside != null) {
			return new Hide(awayFromWindows(level, inside, danger), false);
		}
		// (h1) not crouched in plain sight: on their feet, away, kept out of its sight ({@link #step})
		return new Hide(Frights.away(level, v, danger), false, true);
	}

	/** Where the danger of {@code z} is now: whoever drew the blood while they're about, else where it was. */
	private static Vec3 danger(ServerLevel level, Zone z) {
		if (z.attacker != null && level.getEntity(z.attacker) instanceof LivingEntity foe && foe.isAlive() && foe.distanceToSqr(z.at) < SEEN_REACH * SEEN_REACH) {
			return foe.position();
		}
		return z.at;
	}

	/** (h1) The danger at {@code danger} would see {@code v} from there: near enough, and nothing solid between. */
	private static boolean seen(ServerLevel level, Villager v, Vec3 danger) {
		if (v.distanceToSqr(danger) > SEEN_REACH * SEEN_REACH) {
			return false;
		}
		Vec3 eye = danger.add(0.0, EYE, 0.0);
		return level.clip(new ClipContext(eye, v.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, v)).getType() != HitResult.Type.BLOCK;
	}

	/** In the house of {@code bed}: down the cellar, crouched by the bed, or somewhere in it away from the windows. */
	private static Hide refine(ServerLevel level, BlockPos bed, Vec3 danger, RandomSource random) {
		if (random.nextFloat() < CELLAR_CHANCE) {
			BlockPos cellar = cellar(level, bed);
			if (cellar != null) {
				return new Hide(cellar, true);
			}
		}
		if (random.nextFloat() < BY_BED_CHANCE) {
			return new Hide(Construction.standable(level, bed, 2), true);
		}
		return new Hide(awayFromWindows(level, bed, danger), false);
	}

	/** The foot of a ladder going down at least {@link #CELLAR_DEPTH} below {@code bed}'s floor, near it; null if none. */
	private static @Nullable BlockPos cellar(ServerLevel level, BlockPos bed) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -CELLAR_REACH; dx <= CELLAR_REACH; dx++) {
			for (int dz = -CELLAR_REACH; dz <= CELLAR_REACH; dz++) {
				for (int dy = -1; dy <= 1; dy++) {
					p.set(bed.getX() + dx, bed.getY() + dy, bed.getZ() + dz);
					if (!(level.getBlockState(p).getBlock() instanceof LadderBlock) || level.getBlockState(p.above()).getBlock() instanceof LadderBlock) {
						continue;
					}
					// (the top of a ladder: down it to its foot)
					BlockPos.MutableBlockPos down = p.mutable();
					while (level.getBlockState(down.below()).getBlock() instanceof LadderBlock && down.getY() > level.getMinY()) {
						down.move(Direction.DOWN);
					}
					if (bed.getY() - down.getY() >= CELLAR_DEPTH) {
						return down.immutable();
					}
				}
			}
		}
		return null;
	}

	/** A floor spot under a roof within {@link #HOUSE_REACH} of {@code at}, as far from glass as it gets (then nearest {@code at}). */
	private static BlockPos awayFromWindows(ServerLevel level, BlockPos at, Vec3 danger) {
		List<BlockPos> glass = new ArrayList<>();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		int r = HOUSE_REACH + 2;
		if (!Loaded.made(level, at.offset(-r, 0, -r), at.offset(r, 0, r))) {
			// (part of the house is in land not made yet: where they'd come in will do)
			return at;
		}
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				for (int dy = -1; dy <= 3; dy++) {
					p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
					if (glass(level.getBlockState(p))) {
						glass.add(p.immutable());
					}
				}
			}
		}
		BlockPos best = Construction.standable(level, at, 2);
		double bestScore = -1.0;
		for (int dx = -HOUSE_REACH; dx <= HOUSE_REACH; dx++) {
			for (int dz = -HOUSE_REACH; dz <= HOUSE_REACH; dz++) {
				for (int dy = -1; dy <= 1; dy++) {
					p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
					if (!standable(level, p) || level.canSeeSky(p.above())) {
						continue;
					}
					double fromGlass = 8.0;
					for (BlockPos g : glass) {
						fromGlass = Math.min(fromGlass, Math.sqrt(g.distSqr(p)));
					}
					// (out of the windows' line first; then the far side from it; then nearest the bed)
					double score = fromGlass * 4.0 + Math.min(4.0, Math.sqrt(p.distToCenterSqr(danger)) / 8.0) - Math.sqrt(p.distSqr(at)) * 0.25;
					if (score > bestScore) {
						bestScore = score;
						best = p.immutable();
					}
				}
			}
		}
		return best;
	}

	/**
	 * (c4, h1) The inside of the nearest wooden door of a roofed building not by the danger, out to {@link #DOOR_REACH}; null if
	 * none. Looked for ring by ring outward, so a near door ends it soon; columns in chunks not loaded are passed over.
	 */
	private static @Nullable BlockPos indoors(ServerLevel level, Villager v, Vec3 danger) {
		BlockPos o = v.blockPosition();
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int r = 0; r <= DOOR_REACH; r++) {
			for (int dx = -r; dx <= r; dx++) {
				// (only the ring's edge: whole rows at its two ends, two blocks on the rows between)
				int stepZ = Math.abs(dx) == r ? 1 : Math.max(1, 2 * r);
				for (int dz = -r; dz <= r; dz += stepZ) {
					p.set(o.getX() + dx, o.getY(), o.getZ() + dz);
					if (!Loaded.made(level, p)) {
						continue;
					}
					for (int dy = -3; dy <= 3; dy++) {
						p.setY(o.getY() + dy);
						BlockState s = level.getBlockState(p);
						if (!(s.getBlock() instanceof DoorBlock) || !DoorBlock.isWoodenDoor(s) || s.getValue(DoorBlock.HALF) != DoubleBlockHalf.LOWER) {
							continue;
						}
						double d = p.distSqr(o);
						// (the two blocks each side of the door are looked at too)
						if (d >= bestD || !Loaded.made(level, p.getX() - 2, p.getZ() - 2, p.getX() + 2, p.getZ() + 2)) {
							continue;
						}
						Direction facing = s.getValue(DoorBlock.FACING);
						for (Direction way : new Direction[] {facing, facing.getOpposite()}) {
							BlockPos side = p.relative(way);
							if (standable(level, side) && !level.canSeeSky(side.above()) && side.distToCenterSqr(danger) > CUT_OFF * CUT_OFF) {
								// (the roofed side: in through it, and a step further in)
								BlockPos in = side.relative(way);
								best = standable(level, in) ? in : side;
								bestD = d;
								break;
							}
						}
					}
				}
			}
			if (best != null && bestD <= (double)(r + 1) * (r + 1)) {
				// (every ring further out is further off)
				break;
			}
		}
		return best;
	}

	/** Feet and head free, something solid to stand on. */
	private static boolean standable(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
			&& level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP);
	}

	private static boolean glass(BlockState s) {
		return !s.isAir() && GLASS.computeIfAbsent(s.getBlock(), b -> BuiltInRegistries.BLOCK.getKey(b).getPath().contains("glass"));
	}

	/** (c3) The wooden doors near {@code v}, shut. */
	private static void shutDoors(ServerLevel level, Villager v) {
		BlockPos o = v.blockPosition();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -DOORS_SHUT; dx <= DOORS_SHUT; dx++) {
			for (int dz = -DOORS_SHUT; dz <= DOORS_SHUT; dz++) {
				for (int dy = -1; dy <= 1; dy++) {
					p.set(o.getX() + dx, o.getY() + dy, o.getZ() + dz);
					BlockState s = level.getBlockState(p);
					if (s.getBlock() instanceof DoorBlock door && DoorBlock.isWoodenDoor(s) && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER && door.isOpen(s)) {
						door.setOpen(v, level, s, p.immutable(), false);
					}
				}
			}
		}
	}
}
