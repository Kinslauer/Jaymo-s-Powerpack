package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.player.skills.ClassForks;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.FoulWater;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Skills;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Read the Ground, a Survival perk for anyone ({@link Skills.Perk#READ_THE_GROUND}; Andy: "this should instead be added to
 * the survivalist tree. available for everyone").
 * <p>
 * Everything that walks leaves prints: once a second every creature on the ground near any player that has gone at least
 * {@link #STRIDE} blocks since its last print leaves one where it stands, with the way it was heading ({@link #record}).
 * They last {@link #KEEP_TICKS} and are kept in memory only (a restart wipes the ground clean). Nobody sees them as they
 * are made.
 * <p>
 * Someone with the perk who crouches and holds still for {@link #READ_AFTER} ticks reads the ground: every print within
 * reach that is young enough shows to them alone as a faint mote that drifts the way its maker went, larger for a larger
 * creature, fainter with age, pale for people, rust for monsters and moss for beasts. Rank 2 reads further and older.
 * A player who sneaks with Soft Step leaves no prints, nor does anything in water or in the air.
 * <p>
 * Held still the same way, a reader (the perk, or any Ranger) also reads the water they look at ({@link FoulWater#read}).
 * <p>
 * Blood and drag marks need no perk: they are already on the ground for all to see (Jaymo's Powers' blood trail).
 * <p>
 * The perk also reads the dead (Andy: corpse names "hidden unless you have a skill from the survivalist tree for it ...
 * identifying corpses and kills ... pelt quality"): with Jaymo's Kitchen, a body is named for what it was and how it was
 * killed only to someone with it ({@code CorpseEntity#setReader}), and only they are told at the first cut what the
 * killing did to the carcass.
 */
public final class TrailReading {
	// ---- tuning ----
	/** Prints are laid this often (ticks), by creatures within this many blocks of a player, a stride apart. */
	static final int RECORD_EVERY = 20;
	static final double RECORD_RANGE = 40.0, STRIDE = 1.6;
	/** How long a print lasts, and how many a world keeps (the oldest go first). */
	static final int KEEP_TICKS = 20 * 60 * 8, KEEP_MOST = 6000;
	/** Crouched and still this long (ticks) before the ground gives anything up; then it is read this often. */
	static final int READ_AFTER = 20, READ_EVERY = 10;
	/** Per rank: how far the reading reaches (blocks) and how old a print it finds (ticks). */
	public static final double[] READ_RANGE = {18.0, 32.0};
	static final int[] READ_AGE = {20 * 60 * 3, KEEP_TICKS};
	/** The most prints shown in one reading. */
	static final int READ_MOST = 160;
	/** A tracker's own quarry's prints are drawn this much larger. */
	static final float QUARRY_SIZE = 1.6F;
	/** Colours: people, monsters, beasts. */
	static final int PEOPLE = 0xE8DFC4, MONSTER = 0xC0644E, BEAST = 0xA9BD86;
	/** A print's mote: size for a creature a block wide, when fresh; an old one is this share of it. Its drift along the heading. */
	static final float SIZE = 0.9F, OLD_SIZE = 0.45F;
	static final double DRIFT = 0.035;

	private record Print(double x, double y, double z, float hx, float hz, int color, float size, int maker, long at) {
	}

	private static final Map<ResourceKey<Level>, ArrayDeque<Print>> PRINTS = new HashMap<>();
	private static final Map<LivingEntity, Vec3> LAST = new WeakHashMap<>();
	/** Reader → ticks crouched and still. */
	private static final Map<ServerPlayer, Integer> STILL = new WeakHashMap<>();

	private TrailReading() {
	}

	public static void register() {
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
			try {
				java.util.function.Predicate<Player> reads = player -> Skills.rank(player, Skills.Perk.READ_THE_GROUND) > 0;
				Class.forName("com.jaymoskitchen.corpse.CorpseEntity").getMethod("setReader", java.util.function.Predicate.class)
					.invoke(null, reads);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old to keep corpses' names to trackers: {}", e.toString());
			}
			// Andy: "can different land animals drop different piles? so rangers have a new way to track?" Spoor (Kitchen's
			// droppings) is read by a Ranger or anyone with Read the Ground: what left it, how old, and that animal's trail
			try {
				Class<?> droppings = Class.forName("com.jaymoskitchen.farm.ManurePileBlock");
				java.util.function.Predicate<Player> reads = player -> Skills.rank(player, Skills.Perk.READ_THE_GROUND) > 0
					|| Classes.is(player, Classes.PlayerClass.RANGER);
				java.util.function.BiConsumer<ServerPlayer, net.minecraft.world.entity.Entity> trail = (player, maker) -> {
					read(player.level(), player, READ_RANGE.length - 1, e -> e == maker, true);
					ClassTrees.giveEvery(player, Classes.PlayerClass.RANGER, ClassTrees.XP_TRACK, "spoor", 200L);
				};
				droppings.getMethod("setReader", java.util.function.Predicate.class).invoke(null, reads);
				droppings.getMethod("setTrail", java.util.function.BiConsumer.class).invoke(null, trail);
				// (Field Guide) the kind that left it gets its page
				java.util.function.BiConsumer<ServerPlayer, net.minecraft.world.entity.EntityType<?>> told = com.jaymoskingdoms.fieldguide.FieldGuide::told;
				droppings.getMethod("setRead", java.util.function.BiConsumer.class).invoke(null, told);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for trackers to read droppings: {}", e.toString());
			}
		}
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PRINTS.clear();
			LAST.clear();
			STILL.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(TrailReading::tick);
	}

	private static void tick(MinecraftServer server) {
		boolean laying = server.getTickCount() % RECORD_EVERY == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Loaded.under(player)) {
				continue;
			}
			if (player.isSpectator()) {
				continue;
			}
			ServerLevel level = player.level();
			if (laying) {
				record(level, player);
			}
			int rank = Skills.rank(player, Skills.Perk.READ_THE_GROUND);
			// a Ranger reads water without the perk (FoulWater.read); only the perk reads the ground
			boolean ranger = Classes.is(player, Classes.PlayerClass.RANGER);
			if (rank <= 0 && !ranger) {
				STILL.remove(player);
				continue;
			}
			boolean still = player.isShiftKeyDown() && player.onGround() && player.getKnownMovement().horizontalDistanceSqr() < 1.0E-4;
			int ticks = still ? STILL.merge(player, 1, Integer::sum) : 0;
			if (!still) {
				STILL.remove(player);
			} else if (ticks >= READ_AFTER && (ticks - READ_AFTER) % READ_EVERY == 0) {
				if (rank > 0) {
					read(level, player, Math.min(rank, READ_RANGE.length) - 1);
				}
				FoulWater.read(player);
			}
		}
	}

	/** Every walker near {@code player} that has gone a stride since its last print leaves one. */
	private static void record(ServerLevel level, ServerPlayer player) {
		ArrayDeque<Print> prints = PRINTS.computeIfAbsent(level.dimension(), key -> new ArrayDeque<>());
		long now = level.getGameTime();
		while (!prints.isEmpty() && (prints.size() > KEEP_MOST || now - prints.peekFirst().at > KEEP_TICKS)) {
			prints.pollFirst();
		}
		for (LivingEntity walker : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RECORD_RANGE),
			e -> e.isAlive() && e.onGround() && !e.isInWater() && !e.isSpectator() && !e.isPassenger())) {
			Vec3 at = walker.position(), last = LAST.get(walker);
			if (last == null) {
				LAST.put(walker, at);
				continue;
			}
			double far = at.distanceToSqr(last);
			if (far < STRIDE * STRIDE) {
				continue;
			}
			LAST.put(walker, at);
			if (far > 64.0 * 64.0 || walker instanceof Player sneaker && sneaker.isShiftKeyDown() && Skills.rank(sneaker, Skills.Perk.SOFT_STEP) > 0) {
				// (a teleport leaves no heading; a soft step leaves nothing)
				continue;
			}
			double dx = at.x - last.x, dz = at.z - last.z, flat = Math.sqrt(dx * dx + dz * dz);
			if (flat < 0.3) {
				continue;
			}
			int color = walker instanceof Player || walker instanceof net.minecraft.world.entity.npc.Npc ? PEOPLE : walker instanceof Enemy ? MONSTER : BEAST;
			float size = SIZE * Mth.clamp(0.6F + walker.getBbWidth() * 0.5F, 0.6F, 2.2F);
			prints.addLast(new Print(at.x, at.y + 0.06, at.z, (float)(dx / flat), (float)(dz / flat), color, size, walker.getId(), now));
		}
	}

	/**
	 * How well {@code player} can follow one beast's trail picked out from the rest ({@link #follow}): as the best reader for a
	 * Ranger, as their rank for anyone with the perk, -1 for everyone else.
	 */
	public static int follows(Player player) {
		return Classes.is(player, Classes.PlayerClass.RANGER) ? READ_RANGE.length - 1
			: Math.min(Skills.rank(player, Skills.Perk.READ_THE_GROUND), READ_RANGE.length) - 1;
	}

	/** Shows {@code player} the prints {@code maker} (an entity id) left, and no others, as rank {@code rank} (0 or 1) reads them. It teaches nothing. */
	public static void follow(ServerLevel level, ServerPlayer player, int rank, int maker) {
		ArrayDeque<Print> prints = PRINTS.get(level.dimension());
		if (prints == null) {
			return;
		}
		long now = level.getGameTime();
		int shown = 0;
		for (Iterator<Print> it = prints.descendingIterator(); it.hasNext() && shown < READ_MOST;) {
			Print print = it.next();
			if (now - print.at > READ_AGE[rank]) {
				break;
			}
			if (print.maker == maker && player.distanceToSqr(print.x, print.y, print.z) <= READ_RANGE[rank] * READ_RANGE[rank]) {
				show(level, player, print, now - print.at, true);
				shown++;
			}
		}
	}

	/** One print's mote, for {@code player} alone (count 0: the offsets are the mote's own drift, the way the maker went). */
	private static void show(ServerLevel level, ServerPlayer player, Print print, long age, boolean prey) {
		float size = print.size * Mth.lerp(age / (float)KEEP_TICKS, 1.0F, OLD_SIZE) * (prey ? QUARRY_SIZE : 1.0F);
		level.sendParticles(player, Fx.mote(print.color, size), true, false, print.x, print.y, print.z, 0, print.hx, 0.0, print.hz, DRIFT);
	}

	/** Shows {@code player} the prints round them (not their own), nearest in time last so the freshest stand out. */
	/** Shows {@code player} the prints round them at once (a Ranger tracking), as far as rank {@code rank} (0 or 1) reads. */
	static void read(ServerLevel level, ServerPlayer player, int rank) {
		read(level, player, rank, null);
	}

	/**
	 * As {@link #read(ServerLevel, ServerPlayer, int)}, but the prints of whatever {@code quarry} picks out (a Ranger's favoured foe)
	 * are read as far and as old as the best tracker reads, and stand out larger ({@link #QUARRY_SIZE}).
	 */
	public static void read(ServerLevel level, ServerPlayer player, int rank, java.util.function.@org.jspecify.annotations.Nullable Predicate<net.minecraft.world.entity.Entity> quarry) {
		read(level, player, rank, quarry, false);
	}

	/**
	 * As above; {@code only}: nothing but the quarry's prints are shown (a Ranger's favoured foe on favoured land, unasked).
	 * Returns the ids of the quarry whose prints were shown.
	 */
	public static java.util.Set<Integer> read(ServerLevel level, ServerPlayer player, int rank, java.util.function.@org.jspecify.annotations.Nullable Predicate<net.minecraft.world.entity.Entity> quarry,
		boolean only) {
		java.util.Set<Integer> found = new java.util.HashSet<>();
		ArrayDeque<Print> prints = PRINTS.get(level.dimension());
		if (prints == null) {
			return found;
		}
		long now = level.getGameTime();
		int best = READ_RANGE.length - 1;
		double reach = READ_RANGE[rank] * READ_RANGE[rank], far = READ_RANGE[best] * READ_RANGE[best];
		// (class trees) a Hunter follows the favoured foe's trail further
		far *= ClassForks.trackReach(player) * ClassForks.trackReach(player);
		int shown = 0;
		java.util.Map<Integer, Boolean> hunted = new java.util.HashMap<>();
		java.util.Set<Integer> paged = new java.util.HashSet<>();
		// newest first, so a crowded patch of ground shows what is fresh
		for (Iterator<Print> it = prints.descendingIterator(); it.hasNext() && shown < READ_MOST;) {
			Print print = it.next();
			long age = now - print.at;
			if (age > READ_AGE[quarry == null ? rank : best]) {
				break;
			}
			if (print.maker == player.getId()) {
				continue;
			}
			boolean prey = quarry != null && hunted.computeIfAbsent(print.maker, id -> {
				net.minecraft.world.entity.Entity maker = level.getEntity(id);
				return maker != null && quarry.test(maker);
			});
			if (only && !prey || age > READ_AGE[prey ? best : rank] || player.distanceToSqr(print.x, print.y, print.z) > (prey ? far : reach)) {
				continue;
			}
			show(level, player, print, age, prey);
			shown++;
			// (Field Guide) a beast read by its prints gets its page, if it's still about
			if (paged.add(print.maker)) {
				com.jaymoskingdoms.fieldguide.FieldGuide.tracked(player, level.getEntity(print.maker));
			}
			if (prey) {
				found.add(print.maker);
				// (class trees) the favoured foe's tracks, followed: the Ranger's and the Hunter's, once in a while
				ClassTrees.giveEvery(player, Classes.PlayerClass.RANGER, ClassTrees.XP_TRACK, "track", 200L);
				ClassTrees.giveEvery(player, Classes.PlayerClass.HUNTER, ClassTrees.XP_TRACK, "track", 200L);
			}
		}
		return found;
	}
}
