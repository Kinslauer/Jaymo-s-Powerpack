package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.world.woodland.FallingTree;
import com.jaymoskingdoms.world.woodland.Trees;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.6.12) Tornadoes on the ground. Each one wanders under its storm, pulls in and spins everything near it, lifts
 * what's in its core and flings it out, and (unless the {@link Disasters#DISASTER_DAMAGE} rule is off) tears up the
 * land in its path: plants and leaves, glass, wood, wool, roofs; a monster tears up stone too. What it tears loose
 * is thrown as falling blocks (the rest smashed). Settlements put back their ruined buildings in time ({@code Rebuilds}).
 *
 * <p>Townsfolk near one run home to their beds. Jaymo's Powers' Wind users (tagged by Powers) ride its winds instead
 * of being thrown, and a Cyclone Lance fired into one shoves it off course.
 */
public final class Tornadoes {
	/** By size (dust devil, tornado, monster): the core's radius, how far the winds pull, the funnel's height. */
	static final float[] CORE = {2.5F, 6.0F, 11.0F}, PULL = {7.0F, 20.0F, 34.0F}, HEIGHT = {22.0F, 75.0F, 115.0F};
	/** Lifetimes (ticks), min and max. */
	static final int[] LIFE_MIN = {500, 2400, 3600}, LIFE_MAX = {1200, 4800, 6000};
	/** How hard the winds pull in, spin round and lift (blocks/tick², at full strength). */
	static final double[] INWARD = {0.03, 0.07, 0.1}, SPIN = {0.06, 0.13, 0.18}, LIFT = {0.1, 0.2, 0.26};
	/** How high above the ground the winds carry a player before throwing them out (Wind users ride higher). */
	static final double[] CARRY = {4.0, 22.0, 38.0};
	/** Blocks a dust devil tears up per tick (it only flattens plants; a tornado's are by its strength, {@link #TEARS}). */
	static final int[] BLOCKS_PER_TICK = {0, 5, 12};
	/**
	 * By strength (0..5, {@link Tornado#ef}; a tornado rolls 0 to 3, a monster 4 or 5): its width (times its size's own),
	 * how long it lasts and how hard its winds are (times its size's own; a tornado's own is its 2, a monster's its 4),
	 * blocks it tears up a tick, the hardest wood and other soft things it tears up and the hardest stone (-1 none), the
	 * chance a tree it strikes is torn out whole, its most logs, the most torn-up trees in the air at once, the chance a
	 * tree too big to tear out snaps halfway up instead, the most torn-up blocks in the air at once (the rest are
	 * smashed), and how many patches of ground a tick it scours bare.
	 */
	static final float[] WIDTH = {0.8F, 0.9F, 1.0F, 1.15F, 1.0F, 1.35F}, LASTS = {0.6F, 0.8F, 1.0F, 1.15F, 1.0F, 1.25F},
		POWER = {0.55F, 0.8F, 1.0F, 1.2F, 1.0F, 1.3F};
	static final int[] TEARS = {2, 4, 5, 8, 12, 18};
	static final float[] SOFT_EF = {0.5F, 1.0F, 2.0F, 2.5F, 3.0F, 3.0F}, STONE_EF = {-1.0F, -1.0F, -1.0F, 1.5F, 2.0F, 3.0F};
	static final float[] UPROOT_EF = {0.0F, 0.04F, 0.12F, 0.25F, 0.45F, 0.65F}, SNAP_EF = {0.0F, 0.0F, 0.25F, 0.4F, 0.5F, 0.5F};
	static final int[] LOGS_EF = {0, 6, 12, 24, 64, 96}, TREES_EF = {0, 1, 3, 5, 8, 12}, THROWN_EF = {10, 20, 30, 45, 60, 90}, SCOUR_EF = {0, 0, 0, 2, 4, 7};
	/** The odds a monster is the very worst (5) instead of a 4. */
	static final float WORST = 0.25F;
	/** It leans its track toward the herds and houses in its path: looked for this often (ticks), this far off, at least
	 * this many, pulling this hard (blocks a tick, against a storm's drift of about 0.06). */
	static final int HUNT_EVERY = 100, HUNT_LEAST = 3;
	static final double HUNT_RANGE = 96.0, HUNT_PULL = 0.012;
	/** A fire whirl: how long it lasts (ticks), how often it lights a spot round its foot and how far out (times its foot), how
	 * often it flings a burning ember and how hard; how long those it catches burn (seconds). */
	static final int WHIRL_LIFE_MIN = 500, WHIRL_LIFE_MAX = 1100, WHIRL_LIGHT_EVERY = 5, WHIRL_EMBER_EVERY = 25, WHIRL_BURN = 4;
	static final float WHIRL_LIGHT_REACH = 2.5F;
	static final double WHIRL_EMBER = 0.7;
	/** At most this many torn-up blocks in the air at once per dust devil. */
	static final int THROWN_MOST = 10;
	/** (0.6.12) Torn-up blocks and trees ride its winds this long (ticks), then fall like anything else. */
	static final int THROWN_RIDE = 50;
	/** The share of smashed blocks that drop as items. */
	static final float SMASHED_DROP = 0.25F;
	/** The fastest anything moves in its winds (blocks/tick). */
	static final double FASTEST = 2.2;
	/** How far past the funnel's drawn radius its grip reaches (its soft edge). */
	static final double GRIP = 1.15;
	/** Damage to the living caught in its core (per second) and to anything a thrown block hits. */
	static final float CORE_DAMAGE = 1.0F, THROWN_DAMAGE = 1.5F;
	/** How long it takes to touch down or rope out (ticks). */
	public static final int FORM_TICKS = 200;
	/** How much it weaves about its course (barely: it keeps a steady line with its storm), and how far from its storm's
	 * middle it may stray (share of the radius). */
	static final double WANDER = 0.006, LEASH = 0.45;
	/** Over its last this many ticks it hooks left as it dies, turning at most this far (radians) and slowing by this share. */
	static final int HOOK_TICKS = 1200;
	static final double HOOK_TURN = 1.4, HOOK_SLOW = 0.4;
	/** How long a tornado gathers in the cloud before its funnel comes down (ticks): the sky closes over first. */
	public static final int BUILDUP = 240;
	/** By size: how fast the funnel's top catches up with its foot (share a tick), so it leans back along its track; and
	 * the farthest it may lean (share of its height). */
	static final float[] FOLLOW = {0.03F, 0.0067F, 0.005F};
	static final float LEAN_MOST = 0.45F;
	/** Its foot is looked for this far down through trees and buildings, to the land itself. */
	static final int THROUGH_DEPTH = 32;
	/** Townsfolk this near one run home (or away) (by size). */
	static final double[] SHELTER = {0.0, 110.0, 150.0};
	static final double HOME_NEAR = 64.0;
	/** How long townsfolk keep under cover once a tornado sends them there (ticks), and how far they run when home's no good. */
	static final long COVER_TICKS = 20L * 30;
	static final double COVER_RUN = 30.0;
	/** Townsfolk this near a dust devil scatter from it (blocks). */
	static final double DEVIL_SCARE = 10.0;
	/** Someone near a tornado cries out about it this often (ticks), heard this far (blocks); lines of each (lang {@code talk.jaymoskingdoms.twister.<n>}, {@code .dust_devil.<n>}). */
	static final long CRY_EVERY = 60L;
	static final double CRY_RANGE = 48.0;
	static final int TWISTER_LINES = 6, DEVIL_LINES = 4;
	/** When each tornado (by id) last had someone cry out about it. */
	private static final java.util.Map<Integer, Long> CRIED = new java.util.HashMap<>();
	/** Guards this near a touchdown shout everyone under cover ({@link com.jaymoskingdoms.GuardCries#disaster}). */
	static final double TOUCHDOWN_CRY_REACH = 48.0;
	/**
	 * (Disasterpiece picks, w-signs) The signs before a touchdown, by its age while it gathers (negative ticks): a burst of
	 * hail from the storm at once (this wide round the storm, gone in this long), a sudden hush from {@link #HUSH_FROM}
	 * (the rain and wind die away on clients near it), then from {@link #ROAR_AT} a roar like a herd stampeding (a thump of
	 * hooves every so often round it, this far, heard this loud), and then it comes down.
	 */
	public static final int HUSH_FROM = -90, ROAR_AT = -24;
	static final float HAIL_BURST_RADIUS = 90.0F;
	static final int HAIL_BURST_LIFE = 260, STAMPEDE_EVERY = 2;
	static final double STAMPEDE_SPREAD = 24.0;
	static final float STAMPEDE_LOUD = 5.0F;
	/** Jaymo's Powers' tags: a Wind user, and a Cyclone Lance cast (followed by the game time). */
	static final String WIND_TAG = "jaymospowers_wind", LANCE_TAG = "jaymospowers_wind_lance:";
	/** A lance shoves a tornado within this range and this close to its line, this hard, wearing off by this per tick. */
	static final double LANCE_RANGE = 48.0, LANCE_AIM = 10.0, LANCE_SHOVE = 0.22, SHOVE_DECAY = 0.985;

	static final List<Tornado> SERVER = new ArrayList<>();
	/** Each tornado's thrown blocks (by tornado id), to cap them. */
	private static final java.util.Map<Integer, List<FallingBlockEntity>> THROWN = new java.util.HashMap<>();
	/** Each tornado's torn-up trees in the air (by tornado id), to cap them. */
	private static final java.util.Map<Integer, List<FallingTree>> TREES = new java.util.HashMap<>();
	/** Every block thrown and still in the air, whichever tornado threw it (it may outlive its tornado). */
	private static final List<FallingBlockEntity> FLYING = new ArrayList<>();

	/** A thrown block that came down as a block: where, and when. The wreck a town clears ({@code StormCellars}). */
	public record Wreck(BlockPos pos, net.minecraft.world.level.block.Block block, long at) {
	}

	/** Where thrown blocks have landed lately, oldest first, kept {@link #WRECK_KEPT} ticks, {@link #WRECK_MOST} at most. */
	public static final List<Wreck> WRECK = new ArrayList<>();
	static final long WRECK_KEPT = 48_000L;
	static final int WRECK_MOST = 4096;

	private Tornadoes() {
	}

	/** Each Wind user's last Cyclone Lance already counted (so one cast shoves once). */
	private static final java.util.Map<java.util.UUID, Long> LANCED = new java.util.HashMap<>();

	static void clear() {
		SERVER.clear();
		THROWN.clear();
		FLYING.clear();
		WRECK.clear();
		TREES.clear();
		LANCED.clear();
		CRIED.clear();
	}

	/** A tornado of {@code size} touches down at (x, z) (under {@code storm}, or alone for a dust devil). */
	static Tornado spawn(ServerLevel level, int size, @Nullable Storm storm, double x, double z, RandomSource random) {
		return spawn(level, size, storm, x, z, random, false);
	}

	/** The same, {@code quiet}: no word of it in chat (a hurricane's own tornadoes). */
	static Tornado spawn(ServerLevel level, int size, @Nullable Storm storm, double x, double z, RandomSource random, boolean quiet) {
		int life = Mth.nextInt(random, LIFE_MIN[size], LIFE_MAX[size]);
		double vx, vz;
		if (storm != null) {
			vx = storm.vx;
			vz = storm.vz;
		} else {
			vx = Math.cos(Storms.windAngle) * Storms.windSpeed;
			vz = Math.sin(Storms.windAngle) * Storms.windSpeed;
		}
		double y = ground(level, x, z, level.getSeaLevel());
		// a dust devil whirls up off the ground; anything under a storm gathers in the cloud first
		int age = size == Tornado.DUST_DEVIL ? 0 : -BUILDUP;
		Tornado t = new Tornado(Storms.nextId(), size, storm == null ? -1 : storm.id, x, y, z, vx, vz, age, life, random.nextFloat() * 100.0F);
		t.ef = strength(level, size, random);
		if (size != Tornado.DUST_DEVIL) {
			t.life = Math.max(FORM_TICKS * 2, Math.round(life * LASTS[t.ef]));
		}
		t.water = onWater(level, x, y, z);
		SERVER.add(t);
		if (size != Tornado.DUST_DEVIL && !quiet) {
			// (Andy, 2026-11-27) the guards near it shout everyone to the cellars. (Disasterpiece picks, w-nochat) No word of
			// it in chat: you learn of it from the sky, the town's horn ({@link StormHorns}) and the cries.
			com.jaymoskingdoms.GuardCries.disaster(level, x, z, TOUCHDOWN_CRY_REACH, "tornado");
		}
		return t;
	}

	/**
	 * How strong a tornado of {@code size} is on the damage scale: a tornado by the magnitude it rolls (minor 0 up to
	 * great and worse 3), a monster 4, or now and then (and under a Blood Moon) 5. A dust devil is 0.
	 */
	static int strength(ServerLevel level, int size, RandomSource random) {
		if (size == Tornado.DUST_DEVIL) {
			return 0;
		}
		if (size == Tornado.MONSTER) {
			return random.nextFloat() < WORST || Calamities.bloodMoon(level) ? 5 : 4;
		}
		return Mth.clamp(Magnitude.roll(level, random, Magnitude.MINOR) - 1, 0, 3);
	}

	/**
	 * A fire whirl at (x, z): off the front of a great wildfire in a strong wind, a whirl of flame and black smoke with a
	 * dust devil's strength that lights what it crosses and flings burning embers ahead of it. Null if the land there
	 * isn't loaded.
	 */
	public static @Nullable Tornado fireWhirl(ServerLevel level, double x, double z, RandomSource random) {
		if (!com.jaymoskingdoms.Loaded.made(level, BlockPos.containing(x, level.getSeaLevel(), z))) {
			return null;
		}
		Tornado t = spawn(level, Tornado.DUST_DEVIL, null, x, z, random);
		t.fire = true;
		t.life = Mth.nextInt(random, WHIRL_LIFE_MIN, WHIRL_LIFE_MAX);
		level.playSound(null, x, t.y + 3.0, z, SoundEvents.BLAZE_SHOOT, SoundSource.WEATHER, 4.0F, 0.5F);
		return t;
	}

	/**
	 * A fair-weather waterspout: one of the sea's own, out of a towering cloud on a still warm day, under no storm. It has a
	 * dust devil's strength, drifts with the wind, and dies as soon as its foot comes ashore. Null if (x, z) isn't open water.
	 */
	public static @Nullable Tornado waterspout(ServerLevel level, double x, double z, RandomSource random) {
		double y = ground(level, x, z, level.getSeaLevel());
		if (!onWater(level, x, y, z)) {
			return null;
		}
		Tornado t = spawn(level, Tornado.DUST_DEVIL, null, x, z, random);
		t.spout = true;
		return t;
	}

	/** The tornadoes and waterspouts on the ground just now (the sea's ships ask, {@code SeaEvents}). */
	public static List<Tornado> active() {
		return java.util.Collections.unmodifiableList(SERVER);
	}

	/** Whether a funnel standing at (x, y, z) (y its foot) has open water under it. */
	static boolean onWater(ServerLevel level, double x, double y, double z) {
		BlockPos foot = BlockPos.containing(x, y - 1.0, z);
		return com.jaymoskingdoms.Loaded.made(level, foot) && level.getFluidState(foot).is(net.minecraft.tags.FluidTags.WATER)
			&& level.getFluidState(foot.below()).is(net.minecraft.tags.FluidTags.WATER);
	}

	static void tick(ServerLevel level) {
		RandomSource random = level.getRandom();
		long now = level.getGameTime();
		for (Tornado t : SERVER) {
			Storm storm = storm(t);
			steer(t, storm);
			lance(level, t, now);
			t.x += t.vx;
			t.z += t.vz;
			t.age++;
			t.follow();
			BlockPos column = BlockPos.containing(t.x, t.y, t.z);
			if (!com.jaymoskingdoms.Loaded.made(level, column)) {
				continue;
			}
			t.y = ground(level, t.x, t.z, t.y);
			t.water = onWater(level, t.x, t.y, t.z);
			if (t.gathering()) {
				// still up in the cloud: nothing on the ground is touched yet, but folk can see what's coming
				if (now % 20 == 0 && SHELTER[t.size] > 0.0) {
					shelter(level, t, now);
				}
				if (t.size > Tornado.DUST_DEVIL) {
					signs(level, t, random);
				}
				continue;
			}
			if (t.age == 1 && t.size > Tornado.DUST_DEVIL) {
				// it comes down with a crack of thunder
				level.playSound(null, t.x, t.y + 30.0, t.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 12.0F, 0.6F + random.nextFloat() * 0.1F);
			}
			if (t.spout && !t.water && t.age < t.life - FORM_TICKS) {
				// a fair-weather spout come ashore falls apart
				cut(t);
			}
			winds(level, t, now);
			if (t.water) {
				spray(level, t, random);
			} else if (level.getGameRules().get(Disasters.DISASTER_DAMAGE)) {
				tear(level, t, random);
				if (t.fire) {
					burn(level, t, now, random);
				}
			}
			if (t.fire && t.age < t.life - FORM_TICKS && (t.water || level.isRainingAt(BlockPos.containing(t.x, t.y + 1.0, t.z)))) {
				// rain or the sea puts a fire whirl out
				cut(t);
			}
			if (now % HUNT_EVERY == t.id % HUNT_EVERY && t.size > Tornado.DUST_DEVIL) {
				hunt(level, t);
			}
			if (now % 40 == t.id % 40) {
				roar(level, t, random);
			}
			if (now % 20 == 0) {
				if (SHELTER[t.size] > 0.0) {
					shelter(level, t, now);
				} else if (!t.water) {
					scatter(level, t, now);
				}
			}
		}
		if (now % 5 == 0 && !FLYING.isEmpty()) {
			landed(level, now);
		}
		SERVER.removeIf(t -> {
			boolean gone = t.age >= t.life || t.storm >= 0 && storm(t) == null && t.age < t.life - FORM_TICKS && cut(t);
			if (gone) {
				THROWN.remove(t.id);
				TREES.remove(t.id);
				CRIED.remove(t.id);
			}
			return gone;
		});
	}

	/** Its storm broke up under it: it ropes out now. */
	private static boolean cut(Tornado t) {
		t.life = t.age + FORM_TICKS;
		return false;
	}

	private static @Nullable Storm storm(Tornado t) {
		for (Storm s : Storms.SERVER) {
			if (s.id == t.storm) {
				return s;
			}
		}
		return null;
	}

	/**
	 * Its course: a steady line with its storm's drift (a faint unsteadiness of its own), kept under the storm, hooking
	 * left over its last minute as it dies the way real ones do, plus any shove.
	 */
	private static void steer(Tornado t, @Nullable Storm storm) {
		double bx = storm != null ? storm.vx : Math.cos(Storms.windAngle) * Storms.windSpeed;
		double bz = storm != null ? storm.vz : Math.sin(Storms.windAngle) * Storms.windSpeed;
		double weave = Math.sin(t.age / 90.0 + t.seed) * WANDER, weave2 = Math.cos(t.age / 130.0 + t.seed * 1.7) * WANDER;
		double vx = bx + weave, vz = bz + weave2;
		int left = t.life - t.age;
		if (storm != null && left > HOOK_TICKS) {
			double dx = storm.x - t.x, dz = storm.z - t.z, d = Math.sqrt(dx * dx + dz * dz), leash = storm.radius * LEASH;
			if (d > leash) {
				vx += dx / d * 0.02;
				vz += dz / d * 0.02;
			}
		}
		if (left > HOOK_TICKS) {
			// a lean toward the herds and houses in its path
			vx += t.huntX;
			vz += t.huntZ;
		}
		if (left < HOOK_TICKS && t.size > Tornado.DUST_DEVIL) {
			// the hook: its heading swings round to the left (left of (x, z) is (z, -x) here) and it slows
			double p = 1.0 - Math.max(0, left) / (double)HOOK_TICKS, turn = HOOK_TURN * p * p, slow = 1.0 - HOOK_SLOW * p;
			double c = Math.cos(turn), s = Math.sin(turn);
			double hx = vx * c + vz * s, hz = vz * c - vx * s;
			vx = hx * slow;
			vz = hz * slow;
		}
		t.vx = vx + t.shoveX;
		t.vz = vz + t.shoveZ;
		t.shoveX *= SHOVE_DECAY;
		t.shoveZ *= SHOVE_DECAY;
	}

	/**
	 * The land under (x, z), or {@code was} if it isn't loaded. Its foot ploughs through trees and houses at ground level
	 * instead of climbing over them, so trunks, timber, walls and roofs are looked down through to the land itself.
	 */
	static double ground(ServerLevel level, double x, double z, double was) {
		BlockPos column = BlockPos.containing(x, level.getMinY(), z);
		if (!com.jaymoskingdoms.Loaded.made(level, column)) {
			return was;
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(column.getX(), top - 1, column.getZ());
		for (int i = 0; i < THROUGH_DEPTH && at.getY() > level.getMinY(); i++, at.move(0, -1, 0)) {
			BlockState state = level.getBlockState(at);
			if (land(state)) {
				return at.getY() + 1;
			}
		}
		return top;
	}

	/** Whether a block is the land itself (earth, sand, stone, snow and ice, or water), not a tree or something built. */
	static boolean land(BlockState state) {
		return !state.getFluidState().isEmpty() || state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD)
			|| state.is(BlockTags.TERRACOTTA) || state.is(BlockTags.SNOW) || state.is(BlockTags.ICE) || state.is(net.minecraft.world.level.block.Blocks.GRAVEL)
			|| state.is(net.minecraft.world.level.block.Blocks.CLAY)
			|| state.is(net.minecraft.world.level.block.Blocks.MUD) || state.is(net.minecraft.world.level.block.Blocks.DIRT_PATH);
	}

	/** Everything in reach is pulled in and spun round; what's in the core is lifted and, high up, thrown out. */
	private static void winds(ServerLevel level, Tornado t, long now) {
		int size = t.size;
		double pull = t.pull(), height = t.height(), f = t.formed();
		AABB box = new AABB(Math.min(t.x, t.topX) - pull, t.y - 4.0, Math.min(t.z, t.topZ) - pull, Math.max(t.x, t.topX) + pull, t.y + height,
			Math.max(t.z, t.topZ) + pull);
		for (Entity e : level.getEntities((Entity)null, box, e -> e.isAlive() && !e.isSpectator()
			&& !(e instanceof Player p && (p.isCreative() || p.getAbilities().flying)) && !e.isPassenger() && !letGo(e)
			&& !(e instanceof com.jaymoskingdoms.sailing.Ship))) {
			// measured from the funnel's own middle at the height they're at, so its lean carries its grip with it
			double h = e.getY() - t.y;
			float fh = (float)Math.max(0.0, h);
			double dx = e.getX() - t.centreX(fh), dz = e.getZ() - t.centreZ(fh), d = Math.sqrt(dx * dx + dz * dz);
			if (d > pull || d < 1.0E-3) {
				continue;
			}
			double nx = dx / d, nz = dz / d;
			double reach = 1.0 - d / pull;
			// if it looks like you're in it, you are: the grip reaches the funnel's drawn width (and a little past its soft edge)
			double core = t.radiusAt(fh) * GRIP;
			boolean wind = e.entityTags().contains(WIND_TAG);
			boolean player = e instanceof Player;
			double carry = wind ? height * 0.9 : player ? CARRY[size] : height * 0.7;
			Vec3 v = e.getDeltaMovement().scale(0.92);
			double power = size == Tornado.DUST_DEVIL ? 1.0 : POWER[t.ef];
			double in = INWARD[size] * reach * f * power, spin = SPIN[size] * (0.4 + reach) * f * power;
			v = v.add(-nx * in - nz * spin, 0.0, -nz * in + nx * spin);
			if (d < core) {
				// (Disasterpiece picks, n-missing) high enough up, a townsman or a beast is carried off and dropped far away
				if (!wind && !player && h > com.jaymoskingdoms.TornadoMissing.CARRY_AT && com.jaymoskingdoms.TornadoMissing.carry(level, t, e, h)) {
					continue;
				}
				if (h < carry) {
					v = v.add(0.0, LIFT[size] * f * power * (wind ? 1.3 : 1.0) + 0.08, 0.0);
				} else {
					// thrown out at the top (a Wind user simply leaves the winds there)
					double out = wind ? 0.3 : 0.9 + size * 0.4;
					v = new Vec3(v.x + nx * out, wind ? 0.6 : 0.25, v.z + nz * out);
				}
				if (!wind && e instanceof LivingEntity living && now % 20 == 0 && size > Tornado.DUST_DEVIL) {
					living.hurtServer(level, level.damageSources().flyIntoWall(), CORE_DAMAGE * (1.0F + t.ef * 0.5F));
				}
				if (t.fire && !wind && !e.fireImmune()) {
					e.igniteForSeconds(WHIRL_BURN);
				}
				if (wind) {
					e.resetFallDistance();
				}
			}
			double speed = v.length();
			if (speed > FASTEST) {
				v = v.scale(FASTEST / speed);
			}
			e.setDeltaMovement(v);
			e.syncVelocity = true;
		}
	}

	/** The thrown blocks that have come down: those that landed as blocks are wreck ({@link #WRECK}). */
	private static void landed(ServerLevel level, long now) {
		for (java.util.Iterator<FallingBlockEntity> it = FLYING.iterator(); it.hasNext();) {
			FallingBlockEntity e = it.next();
			if (e.isAlive()) {
				continue;
			}
			it.remove();
			BlockPos at = e.blockPosition();
			if (e.getRemovalReason() == Entity.RemovalReason.DISCARDED && level.getBlockState(at).is(e.getBlockState().getBlock())) {
				WRECK.add(new Wreck(at, e.getBlockState().getBlock(), now));
			}
		}
		WRECK.removeIf(w -> now - w.at() > WRECK_KEPT);
		while (WRECK.size() > WRECK_MOST) {
			WRECK.removeFirst();
		}
	}

	/** The nearest funnel (not a dust devil) within {@code range} of {@code x, z}; null if there's none. */
	public static @Nullable Tornado funnelNear(double x, double z, double range) {
		Tornado best = null;
		double bestSq = range * range;
		for (Tornado t : SERVER) {
			double dx = t.x - x, dz = t.z - z, d = dx * dx + dz * dz;
			if (t.size > Tornado.DUST_DEVIL && d < bestSq) {
				best = t;
				bestSq = d;
			}
		}
		return best;
	}

	/** (0.6.12) A torn-up block or tree it has carried long enough (or a tree only toppling): it falls on its own now. */
	private static boolean letGo(Entity e) {
		if (e instanceof FallingBlockEntity block) {
			return block.time > THROWN_RIDE;
		}
		if (e instanceof FallingTree tree) {
			int flown = tree.flown();
			return flown < 0 || flown > THROWN_RIDE;
		}
		return false;
	}

	/** A waterspout's foot: the sea thrown up in a ring of spray (it has nothing to tear up out there). */
	private static void spray(ServerLevel level, Tornado t, RandomSource random) {
		if (level.getGameTime() % 4 != t.id % 4) {
			return;
		}
		float r = t.core() * 1.2F;
		int n = 6 + t.size * 10;
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, t.x, t.y + 0.2, t.z, n, r * 0.6, 0.3, r * 0.6, 0.4);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.FALLING_WATER, t.x, t.y + 3.0 + t.size * 3.0, t.z, n / 2, r * 0.7, 2.0, r * 0.7, 0.0);
		if (random.nextInt(4) == 0) {
			level.playSound(null, t.x, t.y, t.z, SoundEvents.GENERIC_SPLASH, SoundSource.WEATHER, 2.0F + t.size * 2.0F, 0.5F + random.nextFloat() * 0.2F);
		}
	}

	/** It tears up a few blocks in its path. */
	private static void tear(ServerLevel level, Tornado t, RandomSource random) {
		int tries = Math.round((t.size == Tornado.DUST_DEVIL ? BLOCKS_PER_TICK[0] : TEARS[t.ef]) * t.formed());
		if (t.size > Tornado.DUST_DEVIL) {
			scour(level, t, random);
		}
		if (tries <= 0) {
			return;
		}
		List<FallingBlockEntity> thrown = THROWN.computeIfAbsent(t.id, k -> new ArrayList<>());
		thrown.removeIf(e -> !e.isAlive());
		List<FallingTree> trees = TREES.computeIfAbsent(t.id, k -> new ArrayList<>());
		trees.removeIf(e -> !e.isAlive());
		// as wide as the foot you see (a wedge's broad foot tears a broad path)
		double swath = t.radiusAt(0.0F) * 1.15;
		for (int i = 0; i < tries; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = Math.sqrt(random.nextDouble()) * swath;
			int x = Mth.floor(t.x + Math.cos(a) * r), z = Mth.floor(t.z + Math.sin(a) * r);
			BlockPos column = new BlockPos(x, level.getMinY(), z);
			if (!com.jaymoskingdoms.Loaded.made(level, column)) {
				continue;
			}
			BlockPos pos = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, column).below();
			if (pos.getY() < t.y - 6) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (!breakable(level, pos, state, t.size, t.ef)) {
				continue;
			}
			double nx = (x - t.x) / Math.max(0.5, r), nz = (z - t.z) / Math.max(0.5, r);
			int treesMost = t.size == Tornado.DUST_DEVIL ? 0 : TREES_EF[t.ef];
			if (state.is(BlockTags.LOGS) && trees.size() < treesMost && com.jaymoskingdoms.world.woodland.SettledTrees.settled(level, pos)) {
				// a fallen tree lying settled as blocks: it wakes, and the winds take it as they take any fallen tree
				FallingTree woken = com.jaymoskingdoms.world.woodland.SettledTrees.wake(level, pos);
				if (woken != null) {
					trees.add(woken);
					continue;
				}
			}
			if ((state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)) && trees.size() < treesMost
				&& random.nextFloat() < UPROOT_EF[t.ef] * t.formed()) {
				FallingTree tree = uproot(level, t, pos, nx, nz, random);
				if (tree != null) {
					trees.add(tree);
					continue;
				}
			}
			if (state.is(BlockTags.LOGS) && trees.size() < treesMost && random.nextFloat() < SNAP_EF[t.ef] * t.formed()) {
				// too big to tear out whole: it snaps halfway up, the top flung off and the stump left stripped bare
				double power = 1.0 + t.ef * 0.12;
				Vec3 v = new Vec3(-nz * 0.5 + nx * 0.1, 0.45 + random.nextDouble() * 0.3, nx * 0.5 + nz * 0.1).scale(power);
				FallingTree top = com.jaymoskingdoms.world.woodland.Trees.snap(level, pos, v, (float)Math.atan2(v.z, v.x), 4.0F + random.nextFloat() * 6.0F);
				if (top != null) {
					trees.add(top);
					continue;
				}
			}
			if (state.canBeReplaced() || state.getCollisionShape(level, pos).isEmpty()) {
				level.destroyBlock(pos, false);
			} else if (state.getSoundType() == SoundType.GLASS) {
				level.destroyBlock(pos, false);
			} else if (thrown.size() < (t.size == Tornado.DUST_DEVIL ? THROWN_MOST : THROWN_EF[t.ef]) && !state.getFluidState().isSource()) {
				FallingBlockEntity block = FallingBlockEntity.fall(level, pos, state);
				block.setDeltaMovement(-nz * 0.6 + nx * 0.1, 0.7 + random.nextDouble() * 0.5, nx * 0.6 + nz * 0.1);
				block.setHurtsEntities(THROWN_DAMAGE, 6);
				block.syncVelocity = true;
				thrown.add(block);
				FLYING.add(block);
			} else {
				level.destroyBlock(pos, random.nextFloat() < SMASHED_DROP);
			}
		}
	}

	/**
	 * (0.6.12) The tree {@code hit} (a leaf or log at the top of its column) belongs to is torn out whole and flung round
	 * its winds ({@code nx, nz}: out from its middle), if it's small enough for this tornado. Null if it isn't.
	 */
	private static @Nullable FallingTree uproot(ServerLevel level, Tornado t, BlockPos hit, double nx, double nz, RandomSource random) {
		BlockPos log = null;
		double best = Double.MAX_VALUE;
		for (BlockPos q : BlockPos.betweenClosed(hit.offset(-2, -8, -2), hit.offset(2, 0, 2))) {
			double d = q.distSqr(hit);
			if (d < best && level.getBlockState(q).is(BlockTags.LOGS)) {
				best = d;
				log = q.immutable();
			}
		}
		if (log == null) {
			return null;
		}
		BlockPos foot = log;
		while (foot.getY() > level.getMinY() && level.getBlockState(foot.below()).is(BlockTags.LOGS)) {
			foot = foot.below();
		}
		double power = 1.0 + (t.size - Tornado.TORNADO) * 0.35;
		Vec3 v = new Vec3(-nz * 0.55 + nx * 0.1, 0.55 + random.nextDouble() * 0.35, nx * 0.55 + nz * 0.1).scale(power);
		float heading = (float)Math.atan2(v.z, v.x), tumble = 4.0F + random.nextFloat() * 6.0F;
		return Trees.uproot(level, foot, LOGS_EF[t.ef], v, heading, tumble);
	}

	/** Whether a tornado of {@code size} at its usual strength tears up this block. */
	static boolean breakable(ServerLevel level, BlockPos pos, BlockState state, int size) {
		return breakable(level, pos, state, size, size == Tornado.MONSTER ? 4 : size == Tornado.TORNADO ? 2 : 0);
	}

	/**
	 * Whether a tornado of {@code size} and strength {@code ef} tears up this block: the weakest only plants, leaves, wool,
	 * fences and the like; stronger ones timber of rising hardness (roofs, then walls), the strongest stone too. Nothing
	 * storm-proof ({@link Disasters#STORM_PROOF}) ever goes.
	 */
	static boolean breakable(ServerLevel level, BlockPos pos, BlockState state, int size, int ef) {
		if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty() && state.canBeReplaced()) {
			return false;
		}
		if (state.is(Disasters.STORM_PROOF)) {
			return false;
		}
		if (state.is(Disasters.STORM_BELL) || state.is(Disasters.WEATHERVANE)) {
			return false;
		}
		float hardness = state.getDestroySpeed(level, pos);
		if (hardness < 0.0F) {
			return false;
		}
		boolean plant = state.canBeReplaced() || state.getCollisionShape(level, pos).isEmpty() && hardness == 0.0F;
		if (size == Tornado.DUST_DEVIL) {
			return plant && !state.is(BlockTags.CROPS);
		}
		if (plant || state.is(BlockTags.LEAVES) || state.is(BlockTags.WOOL) || state.getSoundType() == SoundType.GLASS) {
			return true;
		}
		if (state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WOODEN_TRAPDOORS) || state.is(BlockTags.WOOL_CARPETS)
			|| state.is(net.minecraft.world.level.block.Blocks.LADDER) || state.is(net.minecraft.world.level.block.Blocks.SCAFFOLDING)) {
			return true;
		}
		if ((state.is(BlockTags.MINEABLE_WITH_AXE) || state.is(BlockTags.MINEABLE_WITH_HOE)) && hardness <= SOFT_EF[ef]) {
			return true;
		}
		return state.is(BlockTags.MINEABLE_WITH_PICKAXE) && hardness <= STONE_EF[ef];
	}

	/**
	 * A strong one (3 and up) scours the ground in its foot: grass, moss and farmland torn down to bare dirt (the worst
	 * leaves coarse, stony dirt), so the path it took shows from a hill. Through the shared {@link BlockBudget}.
	 */
	private static void scour(ServerLevel level, Tornado t, RandomSource random) {
		int n = Math.round(SCOUR_EF[t.ef] * t.formed());
		double foot = t.radiusAt(0.0F);
		for (int i = 0; i < n; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = Math.sqrt(random.nextDouble()) * foot;
			BlockPos column = BlockPos.containing(t.x + Math.cos(a) * r, level.getMinY(), t.z + Math.sin(a) * r);
			if (!com.jaymoskingdoms.Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
			if (top.getY() < t.y - 4 || top.getY() > t.y + 4) {
				continue;
			}
			BlockState s = level.getBlockState(top);
			if (s.is(Disasters.STORM_PROOF)) {
				continue;
			}
			boolean worst = t.ef >= 5 && random.nextInt(3) == 0;
			if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM) || s.is(Blocks.FARMLAND) || s.is(Blocks.MOSS_BLOCK)
				|| s.is(Blocks.DIRT_PATH) || worst && s.is(Blocks.DIRT)) {
				BlockBudget.set(BlockBudget.Of.TORNADO, level, top, (worst ? Blocks.COARSE_DIRT : Blocks.DIRT).defaultBlockState());
			}
		}
	}

	/**
	 * It leans its track toward the living in its path: where three or more animals or villagers are gathered within
	 * {@link #HUNT_RANGE} of it, a little of its drift turns toward them (folk say it follows the herds). A nudge, not a
	 * chase: its storm's drift is several times stronger.
	 */
	private static void hunt(ServerLevel level, Tornado t) {
		AABB box = new AABB(t.x - HUNT_RANGE, t.y - 24.0, t.z - HUNT_RANGE, t.x + HUNT_RANGE, t.y + 40.0, t.z + HUNT_RANGE);
		double sx = 0.0, sz = 0.0;
		int n = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive()
			&& (e instanceof net.minecraft.world.entity.animal.Animal || e instanceof net.minecraft.world.entity.npc.villager.AbstractVillager))) {
			sx += e.getX();
			sz += e.getZ();
			n++;
		}
		double dx = n == 0 ? 0.0 : sx / n - t.x, dz = n == 0 ? 0.0 : sz / n - t.z, d = Math.sqrt(dx * dx + dz * dz);
		if (n < HUNT_LEAST || d < 4.0) {
			t.huntX = 0.0;
			t.huntZ = 0.0;
			return;
		}
		t.huntX = dx / d * HUNT_PULL;
		t.huntZ = dz / d * HUNT_PULL;
	}

	/**
	 * A fire whirl lights what it crosses: now and then a spot of the ground round its foot catches, and it flings a
	 * burning ember (a small fireball) out ahead of it, which lights wherever it lands.
	 */
	private static void burn(ServerLevel level, Tornado t, long now, RandomSource random) {
		if (t.formed() < 0.3F) {
			return;
		}
		if (now % WHIRL_LIGHT_EVERY == 0) {
			double a = random.nextDouble() * Math.PI * 2.0, r = Math.sqrt(random.nextDouble()) * t.radiusAt(0.0F) * WHIRL_LIGHT_REACH;
			BlockPos column = BlockPos.containing(t.x + Math.cos(a) * r, level.getMinY(), t.z + Math.sin(a) * r);
			if (com.jaymoskingdoms.Loaded.made(level, column)) {
				BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				BlockState here = level.getBlockState(at);
				BlockState fire = net.minecraft.world.level.block.BaseFireBlock.getState(level, at);
				if ((here.isAir() || here.canBeReplaced() && here.getFluidState().isEmpty()) && fire.canSurvive(level, at)) {
					level.setBlock(at, fire, net.minecraft.world.level.block.Block.UPDATE_ALL);
				}
			}
		}
		if (now % WHIRL_EMBER_EVERY == t.id % WHIRL_EMBER_EVERY) {
			double a = random.nextDouble() * Math.PI * 2.0;
			Vec3 out = new Vec3(Math.cos(a) * WHIRL_EMBER, 0.35 + random.nextDouble() * 0.3, Math.sin(a) * WHIRL_EMBER);
			float h = 4.0F + random.nextFloat() * t.height() * 0.5F;
			level.addFreshEntity(new net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball(level, t.centreX(h), t.y + h, t.centreZ(h), out));
		}
	}

	/** Its roar, heard a long way off. */
	private static void roar(ServerLevel level, Tornado t, RandomSource random) {
		float volume = 3.0F + t.size * 3.0F;
		float pitch = 0.45F + (2 - t.size) * 0.12F + random.nextFloat() * 0.1F;
		level.playSound(null, t.x, t.y + 4.0, t.z, SoundEvents.ELYTRA_FLYING, SoundSource.WEATHER, volume * t.formed(), pitch);
		if (t.size > Tornado.DUST_DEVIL && random.nextInt(3) == 0) {
			level.playSound(null, t.x, t.y + 8.0, t.z, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.WEATHER, volume * 0.6F, 0.5F);
		}
	}

	/**
	 * Villagers near it (MCA's too) run home to their beds if home is near and not toward the funnel, else well away from
	 * it, and keep under cover a while ({@link com.jaymoskingdoms.Frights#takeCover}: whatever else they were running from,
	 * this is worse, and the grown ones bring a child along). Andy (2026-11-26): "NPCs should be far more alarmed during
	 * disasters like fire and Tornadoes". The settlement's own folk run too, and someone cries out as it comes.
	 */
	private static void shelter(ServerLevel level, Tornado t, long now) {
		double range = SHELTER[t.size];
		shelter(level, t, new AABB(t.x - range, t.y - 30.0, t.z - range, t.x + range, t.y + 40.0, t.z + range), now);
	}

	/** The same for everyone in {@code box} (a town's horn sends a whole town under cover, {@link StormHorns}). */
	static void shelter(ServerLevel level, Tornado t, AABB box, long now) {
		Vec3 foot = new Vec3(t.x, t.y, t.z);
		double danger = PULL[t.size] + 12.0;
		Villager nearest = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !com.jaymoskingdoms.Downed.isDowned(v))) {
			Optional<GlobalPos> home = v.getBrain().getMemoryInternal(MemoryModuleType.HOME);
			// (Disasterpiece picks, n-cellar) the town's storm cellar first, while its hatch is open
			BlockPos to = com.jaymoskingdoms.StormCellars.take(level, v, now);
			if (to == null) {
				to = home != null && home.isPresent() && home.get().dimension() == level.dimension() && home.get().pos().closerThan(v.blockPosition(), HOME_NEAR)
					&& home.get().pos().distToCenterSqr(t.x, home.get().pos().getY(), t.z) > danger * danger ? home.get().pos() : away(level, v, foot);
			}
			com.jaymoskingdoms.Frights.takeCover(level, v, to, now + COVER_TICKS);
			// (a guard stands firm against monsters, so Frights lets go of him: the walk is set here as well)
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, 0.85F, 1);
			if (!v.isBaby() && (nearest == null || v.distanceToSqr(foot) < nearest.distanceToSqr(foot))) {
				nearest = v;
			}
		}
		// a settlement's own folk (its builders, farmers, guards) not in a fight run from it as well
		for (com.jaymoskingdoms.Folk folk : level.getEntitiesOfClass(com.jaymoskingdoms.Folk.class, box, f -> f.isAlive() && f.getTarget() == null)) {
			BlockPos to = com.jaymoskingdoms.StormCellars.take(level, folk, now);
			if (to == null) {
				to = away(level, folk, foot);
			}
			folk.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.25);
		}
		if (nearest != null) {
			cry(level, t, nearest, "talk.jaymoskingdoms.twister.", TWISTER_LINES, now);
		}
	}

	/**
	 * (Disasterpiece picks, w-signs) The signs while it gathers: a burst of hail out of its storm first, then (on clients) a
	 * sudden hush, then a roar like a herd stampeding just before it comes down. The sky turns green over it on clients.
	 */
	private static void signs(ServerLevel level, Tornado t, RandomSource random) {
		if (t.age == -BUILDUP + 1 && t.storm >= 0) {
			Storm s = null;
			for (Storm each : Storms.SERVER) {
				if (each.id == t.storm) {
					s = each;
				}
			}
			if (s != null) {
				// a hail shower riding the storm, caught already falling and soon spent
				Calamities.SERVER.add(new Calamity(Storms.nextId(), Calamity.HAIL, s.x, s.z, s.vx, s.vz, Math.max(HAIL_BURST_RADIUS, s.radius),
					Calamities.GATHER_TICKS, Calamities.GATHER_TICKS + HAIL_BURST_LIFE, s.id).magnitude(Magnitude.MODERATE));
			}
		}
		if (t.age == ROAR_AT) {
			level.playSound(null, t.x, t.y + 6.0, t.z, SoundEvents.ELYTRA_FLYING, SoundSource.WEATHER, 14.0F, 0.3F);
			level.playSound(null, t.x, t.y + 20.0, t.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 6.0F, 0.3F);
		}
		if (t.age >= ROAR_AT && t.age % STAMPEDE_EVERY == 0) {
			double a = random.nextDouble() * Math.PI * 2.0, d = random.nextDouble() * STAMPEDE_SPREAD;
			level.playSound(null, t.x + Math.cos(a) * d, t.y, t.z + Math.sin(a) * d, random.nextBoolean() ? SoundEvents.RAVAGER_STEP : SoundEvents.HORSE_GALLOP,
				SoundSource.WEATHER, STAMPEDE_LOUD, 0.4F + random.nextFloat() * 0.2F);
		}
	}

	/** A dust devil: those right by it scatter from the whirl (dust in the eyes, hats and washing gone), and one of them says so. */
	private static void scatter(ServerLevel level, Tornado t, long now) {
		Vec3 foot = new Vec3(t.x, t.y, t.z);
		AABB box = new AABB(foot, foot).inflate(DEVIL_SCARE, 6.0, DEVIL_SCARE);
		Villager first = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !com.jaymoskingdoms.Downed.isDowned(v)
			&& v.distanceToSqr(foot.x, v.getY(), foot.z) < DEVIL_SCARE * DEVIL_SCARE)) {
			com.jaymoskingdoms.Frights.scare(level, v, foot);
			if (first == null && !v.isBaby()) {
				first = v;
			}
		}
		if (first != null) {
			cry(level, t, first, "talk.jaymoskingdoms.dust_devil.", DEVIL_LINES, now);
		}
	}

	/** {@code who} cries out about {@code t} (a line of {@code key}), no more than once every {@link #CRY_EVERY} for it. */
	private static void cry(ServerLevel level, Tornado t, LivingEntity who, String key, int lines, long now) {
		Long last = CRIED.get(t.id);
		if (last != null && now - last < CRY_EVERY) {
			return;
		}
		CRIED.put(t.id, now);
		com.jaymoskingdoms.Speech.say(level, who, Component.translatable(key + level.getRandom().nextInt(lines)), com.jaymoskingdoms.Speech.RED, CRY_RANGE);
	}

	/** A spot on the ground {@link #COVER_RUN} blocks from the funnel's foot, the way {@code who} already is from it. */
	private static BlockPos away(ServerLevel level, LivingEntity who, Vec3 foot) {
		Vec3 away = who.position().subtract(foot.x, who.getY(), foot.z);
		if (away.lengthSqr() < 1.0E-3) {
			away = new Vec3(1.0, 0.0, 0.0);
		}
		Vec3 at = who.position().add(away.normalize().scale(COVER_RUN));
		int x = Mth.floor(at.x), z = Mth.floor(at.z);
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
	}

	/** A Wind user's Cyclone Lance, cast just now toward this tornado, shoves it the way they were looking. */
	private static void lance(ServerLevel level, Tornado t, long now) {
		if (now % 2 != 0) {
			return;
		}
		for (ServerPlayer p : level.players()) {
			if (p.position().distanceToSqr(t.x, p.getY(), t.z) > LANCE_RANGE * LANCE_RANGE) {
				continue;
			}
			long cast = -1;
			for (String tag : p.entityTags()) {
				if (tag.startsWith(LANCE_TAG)) {
					try {
						cast = Long.parseLong(tag.substring(LANCE_TAG.length()));
					} catch (NumberFormatException ignored) {
						// not ours
					}
				}
			}
			if (cast < 0 || now - cast > 2 || Long.valueOf(cast).equals(LANCED.get(p.getUUID()))) {
				continue;
			}
			Vec3 look = p.getLookAngle().multiply(1.0, 0.0, 1.0);
			if (look.lengthSqr() < 1.0E-4) {
				continue;
			}
			look = look.normalize();
			Vec3 to = new Vec3(t.x - p.getX(), 0.0, t.z - p.getZ());
			double along = to.dot(look);
			double off = to.subtract(look.scale(along)).length();
			if (along > 0.0 && off < LANCE_AIM + t.core()) {
				double shove = LANCE_SHOVE / (1 + t.size * 0.5);
				LANCED.put(p.getUUID(), cast);
				t.shoveX += look.x * shove;
				t.shoveZ += look.z * shove;
				level.playSound(null, t.x, t.y + 6.0, t.z, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 4.0F, 0.7F);
			}
		}
	}
}
