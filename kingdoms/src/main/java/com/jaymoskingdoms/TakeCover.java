package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Elbowroom;
import com.jaymoskingdoms.fight.pathing.WalkSearches;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.night.vampires.Vampires;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Who goes where when the weather or the dark turns (Reference Mods patch 4, U7; Andy: "villagers also need to run for
 * cover at night, near fire, or monsters. only the brave and guards should ever fight"). It extends the fear that is
 * already there ({@link Frights}, {@link Firefighting}) rather than a second system: cover is a {@link Frights#cover} (going in, not frightened).
 * <ul>
 * <li><b>Heavy rain</b>: whoever carries an umbrella opens it on their way ({@link Parasols}); of the rest, half pull
 * a hood up and carry on (taken off when it eases), half run for cover: home if it's near, else the nearest roofed spot.</li>
 * <li><b>Night</b>: whoever is caught out under the open sky goes under cover too.</li>
 * <li><b>Guards and the brave</b> ({@link Temperaments#fearless}) stand: they don't take cover, and don't run from
 * monsters or fire ({@link Frights#standsFirm}, {@link Firefighting}). A brave villager goes at a monster that comes
 * near and strikes it ({@link #fight}); everyone else runs.</li>
 * </ul>
 */
final class TakeCover {
	/** How often the people are looked at (ticks); how close to a seat they're watched. */
	static final int EVERY = 20, LOOK = 10;
	static final double WATCHED = 96.0;
	/** Rain this hard is heavy (the sky's rain level, 0..1). */
	static final float HEAVY = 0.8F;
	/** How long they stay under cover (ticks). */
	static final long COVER_TICKS = 400L;
	/** A roofed spot is looked for within this many blocks, in this many tries. */
	static final int SEARCH = 12, TRIES = 30;
	/** Of the roofed spots found, this many (nearest first) are tried for a way there. */
	static final int PATHS = 4;
	/** Home counts as near within this many blocks. */
	static final int HOME_NEAR = 40;
	/**
	 * At most this many ways are looked for each tick by these two, across everyone: to a roofed spot ({@link #shelter}) and
	 * somewhere to run from a monster ({@link Frights}, {@link #spendPath}). Only these searches are counted: the walks the
	 * game then makes there (and every other walk of a villager's) are searched for where the game walks them, and held back
	 * there instead ({@link WalkSearches}). Ways in out of the night may take at most all but {@link #FRIGHT_RESERVE} of them,
	 * counted on their own, so the frightened always have those whichever looks first on a tick (as it is, the frightened look first); the
	 * people are looked at from a different one each time ({@link #rotated}), so the same few aren't the ones always left
	 * over. Whoever's left waits for their next turn. One who found no way waits {@link #FAILED_WAIT} ticks (and a share of
	 * {@link #FAILED_SPREAD} by who they are) before looking again: the Deck, a war on in a big town at night, 15 of 188
	 * samples of the busy server thread were these searches, repeated every second for the same people.
	 */
	static final int PATH_BUDGET = 12, FRIGHT_RESERVE = 4;
	static final long FAILED_WAIT = 200L, FAILED_SPREAD = 100L;
	/**
	 * A spot one gave up walking to ({@link #gaveUp}) isn't gone for again for this long (ticks), home or not; the last
	 * {@link #GAVE_UP_MOST} given up are kept for each, so it doesn't go back and forth between two it can't reach.
	 */
	static final long GAVE_UP_TICKS = 1200L;
	static final int GAVE_UP_MOST = 4;
	/** A brave villager's blow: reach, damage, ticks between blows, speed going at it. */
	static final double REACH = 2.0;
	static final float PUNCH = 2.0F, SPEED = 0.8F;
	static final int PUNCH_TICKS = 25;
	static final String HOOD = "jaymoskingdoms_rainhood";
	/** A hood's cloth (RGB). */
	static final int HOOD_CLOTH = 0x6B5A44;

	/** Who has a hood up, and who may strike next. */
	private static final Set<UUID> HOODED = new HashSet<>();
	private static final Map<UUID, Long> NEXT_PUNCH = new HashMap<>();
	/** Who found no roofed spot they could reach, and when they may look again. */
	private static final Map<UUID, Long> NEXT_SEARCH = new HashMap<>();
	/** The spots each gave up walking to ({@link #gaveUp}), oldest first, and till when each isn't gone for again. */
	private static final Map<UUID, LinkedHashMap<BlockPos, Long>> GAVE_UP = new HashMap<>();
	/** Ways looked for on tick {@link #pathsTick}, by everyone and by those going in ({@link #PATH_BUDGET}); the last search was cut short by it. */
	private static int paths, coverPaths;
	private static long pathsTick = Long.MIN_VALUE;
	private static boolean cutShort;

	private TakeCover() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TakeCover::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HOODED.clear();
			NEXT_PUNCH.clear();
			pathsTick = Long.MIN_VALUE;
			NEXT_SEARCH.clear();
			GAVE_UP.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % LOOK != 0) {
			return;
		}
		boolean heavy = level.isRaining() && level.getRainLevel(1.0F) >= HEAVY;
		if (!heavy && !HOODED.isEmpty() && now % EVERY == 0) {
			unhood(level);
		}
		boolean night = Vampires.night(level.getOverworldClockTime());
		boolean sweep = heavy || night;
		// (each villager is looked at once every EVERY ticks, on its own turn of the LOOK ticks in between, so a town's
		// searches aren't all on one tick; the turn is read from another bit of who they are than the hood is, so in heavy
		// rain by day the hoodless aren't all on one turn)
		int turns = EVERY / LOOK, turn = (int)Math.floorMod(now / LOOK, (long)turns);
		if (now % EVERY == 0 && !NEXT_SEARCH.isEmpty()) {
			NEXT_SEARCH.values().removeIf(t -> t <= now);
		}
		if (now % EVERY == 0 && !NEXT_PUNCH.isEmpty()) {
			NEXT_PUNCH.values().removeIf(t -> t <= now);
		}
		if (now % EVERY == 0 && !GAVE_UP.isEmpty()) {
			GAVE_UP.values().removeIf(spots -> {
				spots.values().removeIf(t -> t <= now);
				return spots.isEmpty();
			});
		}
		long round = now / LOOK;
		for (Faction f : rotated(Factions.all(server), round)) {
			if (f.fallen() || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			// (the spots others are already going in to, taken as they're handed out, so a town without beds doesn't all
			// crowd under the one roof by its bell: Andy, 2026-12-11, twenty-odd of Fenmere's in one block, two squished)
			Set<BlockPos> taken = sweep ? Frights.headedTo() : Set.of();
			for (Villager v : rotated(level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(WATCHED), v -> v.isAlive() && !v.isBaby()), round)) {
				if (Temperaments.fearless(v) && !BlastFright.standsGround(v)) {
					fight(level, v, f, now);
				}
				if (sweep && Math.floorMod(v.getUUID().hashCode() >> 1, turns) == turn && wantsCover(v)) {
					cover(level, v, heavy, night, now, taken);
				}
			}
		}
	}

	/** Who takes cover: not a guard at a post, not the brave, not a hermit come down to the town or anyone staying up to look at a falling world, not anyone at the full moon festival (it's held in the open, at night, and never in the rain: {@link MoonFestival}), not anyone busy being held, hurt or asleep. */
	private static boolean wantsCover(Villager v) {
		return !Temperaments.fearless(v) && !BlastFright.standsGround(v) && !v.isSleeping() && !v.isPassenger() && !Downed.isDowned(v)
			&& !v.hasAttached(Captives.CAPTIVE) && !Thralls.isThrall(v) && !Drifters.is(v)
			&& !Hermits.is(v) && !SkyBelief.up(v) && !MoonFestival.going(v);
	}

	private static void cover(ServerLevel level, Villager v, boolean heavy, boolean night, long now, Set<BlockPos> taken) {
		BlockPos at = v.blockPosition();
		if (!level.canSeeSky(at.above())) {
			return;
		}
		boolean rained = heavy && level.isRainingAt(at);
		if (!rained && !night) {
			return;
		}
		if (rained && Parasols.owns(v)) {
			return; // it's open in the rain already (Parasols), and they carry on
		}
		if (rained && !night && Math.floorMod(v.getUUID().hashCode(), 2) == 0) {
			hood(v);
			return;
		}
		UUID id = v.getUUID();
		if (Frights.scared(id)) {
			return; // a real fright stands (Frights#cover): no use looking for a roof
		}
		BlockPos going = Frights.covering(id);
		if (going != null) {
			// on its way in already: it keeps going where it was going (Frights#cover keeps that spot), and stays in longer,
			// without the way being looked for again
			Frights.cover(level, v, going, now + COVER_TICKS, rained);
			return;
		}
		Long next = NEXT_SEARCH.get(id);
		if (next != null && now < next) {
			// found no way in just now, or gave up on one: another time (home too, so it doesn't go back and forth between
			// home and a spot it can't reach)
			return;
		}
		Map<BlockPos, Long> gaveUp = GAVE_UP.get(id);
		Set<BlockPos> gave = gaveUp != null ? gaveUp.keySet() : Set.of();
		BlockPos home = nearHome(level, v);
		if (home != null && !gave.contains(home)) {
			Frights.cover(level, v, home, now + COVER_TICKS, rained);
			return;
		}
		if (!pathsLeft(now, true)) {
			return; // enough ways looked for this tick: another time
		}
		BlockPos to = shelter(level, v, gave, taken, now);
		if (to != null) {
			taken.add(to);
			NEXT_SEARCH.remove(id);
			Frights.cover(level, v, to, now + COVER_TICKS, rained);
		} else if (!cutShort) {
			NEXT_SEARCH.put(id, now + FAILED_WAIT + Math.floorMod(id.hashCode(), FAILED_SPREAD));
		}
	}

	/**
	 * {@code villager} gave up walking in to {@code spot} ({@link Frights#headway}: the game found no way there, or it got
	 * nowhere and is still out under the sky). It waits as after a search that found no way in ({@link #FAILED_WAIT}), then
	 * looks for another way in; the spot (its home too) isn't gone for again for {@link #GAVE_UP_TICKS}, nor are the others
	 * it gave up on lately (the last {@link #GAVE_UP_MOST}).
	 */
	static void gaveUp(UUID villager, BlockPos spot, long now) {
		LinkedHashMap<BlockPos, Long> spots = GAVE_UP.computeIfAbsent(villager, k -> new LinkedHashMap<>());
		BlockPos at = spot.immutable();
		spots.remove(at);
		spots.put(at, now + GAVE_UP_TICKS);
		for (Iterator<BlockPos> it = spots.keySet().iterator(); spots.size() > GAVE_UP_MOST && it.hasNext(); ) {
			it.next();
			it.remove();
		}
		NEXT_SEARCH.put(villager, now + FAILED_WAIT + Math.floorMod(villager.hashCode(), FAILED_SPREAD));
	}

	/**
	 * One more way may be looked for on tick {@code now} ({@link #pathsLeft}), by one going in ({@code cover}) or one
	 * frightened: it's counted.
	 */
	static boolean spendPath(long now, boolean cover) {
		if (!pathsLeft(now, cover)) {
			return false;
		}
		paths++;
		if (cover) {
			coverPaths++;
		}
		return true;
	}

	/**
	 * Some of this tick's {@link #PATH_BUDGET} ways are left to look for; for one going in ({@code cover}), and those going
	 * in have had fewer than all but {@link #FRIGHT_RESERVE} of them this tick.
	 */
	static boolean pathsLeft(long now, boolean cover) {
		if (pathsTick != now) {
			pathsTick = now;
			paths = 0;
			coverPaths = 0;
		}
		return paths < PATH_BUDGET && (!cover || coverPaths < PATH_BUDGET - FRIGHT_RESERVE);
	}

	/** {@code all} from a different one each {@code round} (and round to the start again), so the same few aren't always last. */
	static <T> List<T> rotated(List<T> all, long round) {
		if (all.size() < 2) {
			return all;
		}
		int from = (int)Math.floorMod(round, (long)all.size());
		List<T> out = new ArrayList<>(all.size());
		out.addAll(all.subList(from, all.size()));
		out.addAll(all.subList(0, from));
		return out;
	}

	/** Home if it's near (no way there looked for); null if it isn't. */
	private static @Nullable BlockPos nearHome(ServerLevel level, Villager v) {
		Optional<GlobalPos> home = v.getBrain().getMemoryInternal(MemoryModuleType.HOME);
		if (home != null && home.isPresent() && home.get().dimension() == level.dimension() && home.get().pos().closerThan(v.blockPosition(), HOME_NEAR)) {
			return home.get().pos();
		}
		return null;
	}

	/** Somewhere under a roof for it, home if that's near ({@link UpfallFolk}); null if there's none, or no looking left this tick. */
	static @Nullable BlockPos roof(ServerLevel level, Villager v, long now) {
		BlockPos home = nearHome(level, v);
		return home != null ? home : shelter(level, v, Set.of(), Set.of(), now);
	}

	/**
	 * The nearest roofed spot within reach that it can walk to, not one of {@code not} (those it gave up on) nor one somebody
	 * stands in or is going in to ({@code taken}: it stays out, rather than squeeze in under a roof that's full); null if
	 * there's none. Counts its searches against {@link #spendPath} (as one going in), and stops when that's spent
	 * ({@link #cutShort}: it looks again on its next turn).
	 */
	private static @Nullable BlockPos shelter(ServerLevel level, Villager v, Set<BlockPos> not, Set<BlockPos> taken, long now) {
		cutShort = false;
		java.util.List<BlockPos> roofed = new java.util.ArrayList<>();
		for (int i = 0; i < TRIES; i++) {
			BlockPos spot = Construction.standable(level, v.blockPosition().offset(v.getRandom().nextInt(2 * SEARCH + 1) - SEARCH, 0,
				v.getRandom().nextInt(2 * SEARCH + 1) - SEARCH), 1);
			if (Math.abs(spot.getY() - v.getBlockY()) <= 3 && !level.canSeeSky(spot.above(2)) && !not.contains(spot) && !DenWays.near(spot)
				&& !taken.contains(spot) && !roofed.contains(spot) && !Elbowroom.occupied(level, spot, v)) {
				roofed.add(spot);
			}
		}
		// (the nearest it can walk to: a roof behind a wall had them pacing at the wall all night)
		roofed.sort(java.util.Comparator.comparingDouble(p -> p.distSqr(v.blockPosition())));
		for (int i = 0; i < Math.min(PATHS, roofed.size()); i++) {
			if (!spendPath(now, true)) {
				cutShort = true;
				return null;
			}
			net.minecraft.world.level.pathfinder.Path path = v.getNavigation().createPath(roofed.get(i), 1);
			if (path != null && path.canReach()) {
				return roofed.get(i);
			}
		}
		return null;
	}

	// ---- hoods ----

	private static void hood(Villager v) {
		if (!v.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
			return; // already covered
		}
		ItemStack hood = Outfits.dyed(Items.LEATHER_HELMET, HOOD_CLOTH);
		CustomData.update(DataComponents.CUSTOM_DATA, hood, tag -> tag.putBoolean(HOOD, true));
		v.setItemSlot(EquipmentSlot.HEAD, hood);
		v.setDropChance(EquipmentSlot.HEAD, 0.0F);
		HOODED.add(v.getUUID());
	}

	/** The rain has eased: the hoods come down. */
	private static void unhood(ServerLevel level) {
		HOODED.removeIf(id -> {
			if (level.getEntity(id) instanceof LivingEntity who) {
				ItemStack head = who.getItemBySlot(EquipmentSlot.HEAD);
				CustomData data = head.get(DataComponents.CUSTOM_DATA);
				if (data != null && data.copyTag().getBooleanOr(HOOD, false)) {
					who.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
				}
			}
			return true;
		});
	}

	// ---- the brave ----

	/** A brave villager goes at a monster that has come near, and strikes it. */
	private static void fight(ServerLevel level, Villager v, Faction f, long now) {
		LivingEntity monster = Frights.monster(level, v, f);
		if (monster == null) {
			return;
		}
		if (v.distanceTo(monster) > REACH) {
			if (!Frights.walkingTo(v, monster, SPEED) && !WalkSearches.failedLately(v, monster, now)) {
				// (after it already: not set again, so the game isn't asked for a fresh way after it every look; nor just after
				// no way to it was found, wherever it has moved since: it stands ready for it instead. How often its way
				// after a moving monster is looked for again is held back where the game walks it: WalkSearches)
				BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(monster, false), SPEED, 1);
			}
			return;
		}
		if (now >= NEXT_PUNCH.getOrDefault(v.getUUID(), 0L)) {
			NEXT_PUNCH.put(v.getUUID(), now + PUNCH_TICKS);
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			monster.hurtServer(level, level.damageSources().mobAttack(v), PUNCH);
		}
	}
}
