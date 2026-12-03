package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.FallingTree;
import com.jaymoskingdoms.Trees;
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
	/** Blocks torn up per tick at full strength. */
	static final int[] BLOCKS_PER_TICK = {0, 5, 12};
	/** How hard a block can be for it to tear it up (axe, hoe, plants), and for stone (a monster only). */
	static final float[] SOFT_HARDNESS = {0.0F, 2.5F, 3.0F}, STONE_HARDNESS = {-1.0F, -1.0F, 2.0F};
	/** At most this many torn-up blocks in the air at once per tornado (the rest are smashed). */
	static final int THROWN_MOST = 40;
	/** (0.6.12) Torn-up blocks and trees ride its winds this long (ticks), then fall like anything else. */
	static final int THROWN_RIDE = 50;
	/** (0.6.12) By size: the chance a tree it strikes is torn out whole (at full strength), its most logs, and the most
	 * torn-up trees in the air at once. */
	static final float[] UPROOT = {0.0F, 0.12F, 0.45F};
	static final int[] TREE_LOGS = {0, 12, 64}, TREES_MOST = {0, 3, 8};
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
	/** Players hear of a touchdown within this distance. */
	static final double NEWS_RANGE = 320.0;
	/** Jaymo's Powers' tags: a Wind user, and a Cyclone Lance cast (followed by the game time). */
	static final String WIND_TAG = "jaymospowers_wind", LANCE_TAG = "jaymospowers_wind_lance:";
	/** A lance shoves a tornado within this range and this close to its line, this hard, wearing off by this per tick. */
	static final double LANCE_RANGE = 48.0, LANCE_AIM = 10.0, LANCE_SHOVE = 0.22, SHOVE_DECAY = 0.985;

	static final List<Tornado> SERVER = new ArrayList<>();
	/** Each tornado's thrown blocks (by tornado id), to cap them. */
	private static final java.util.Map<Integer, List<FallingBlockEntity>> THROWN = new java.util.HashMap<>();
	/** Each tornado's torn-up trees in the air (by tornado id), to cap them. */
	private static final java.util.Map<Integer, List<FallingTree>> TREES = new java.util.HashMap<>();

	private Tornadoes() {
	}

	/** Each Wind user's last Cyclone Lance already counted (so one cast shoves once). */
	private static final java.util.Map<java.util.UUID, Long> LANCED = new java.util.HashMap<>();

	static void clear() {
		SERVER.clear();
		THROWN.clear();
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
		t.water = onWater(level, x, y, z);
		SERVER.add(t);
		if (size != Tornado.DUST_DEVIL && !quiet) {
			// (Andy, 2026-11-27) the guards near it shout everyone to the cellars
			com.jaymoskingdoms.GuardCries.disaster(level, x, z, TOUCHDOWN_CRY_REACH, "tornado");
			// over the sea it's a waterspout: the same funnel, its foot on the water
			String news = t.water ? "disaster.jaymoskingdoms.touchdown.waterspout." + Tornado.NAMES[size] : "disaster.jaymoskingdoms.touchdown." + Tornado.NAMES[size];
			for (ServerPlayer p : level.players()) {
				if (p.position().distanceToSqr(x, p.getY(), z) < NEWS_RANGE * NEWS_RANGE) {
					p.sendSystemMessage(Component.translatable(news, Storms.direction(p.getX(), p.getZ(), x, z)));
				}
			}
		}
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
			double in = INWARD[size] * reach * f, spin = SPIN[size] * (0.4 + reach) * f;
			v = v.add(-nx * in - nz * spin, 0.0, -nz * in + nx * spin);
			if (d < core) {
				if (h < carry) {
					v = v.add(0.0, LIFT[size] * f * (wind ? 1.3 : 1.0) + 0.08, 0.0);
				} else {
					// thrown out at the top (a Wind user simply leaves the winds there)
					double out = wind ? 0.3 : 0.9 + size * 0.4;
					v = new Vec3(v.x + nx * out, wind ? 0.6 : 0.25, v.z + nz * out);
				}
				if (!wind && e instanceof LivingEntity living && now % 20 == 0 && size > Tornado.DUST_DEVIL) {
					living.hurtServer(level, level.damageSources().flyIntoWall(), CORE_DAMAGE * size);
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
		int tries = Math.round(BLOCKS_PER_TICK[t.size] * t.formed());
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
			if (!breakable(level, pos, state, t.size)) {
				continue;
			}
			double nx = (x - t.x) / Math.max(0.5, r), nz = (z - t.z) / Math.max(0.5, r);
			if (state.is(BlockTags.LOGS) && trees.size() < TREES_MOST[t.size] && com.jaymoskingdoms.SettledTrees.settled(level, pos)) {
				// a fallen tree lying settled as blocks: it wakes, and the winds take it as they take any fallen tree
				FallingTree woken = com.jaymoskingdoms.SettledTrees.wake(level, pos);
				if (woken != null) {
					trees.add(woken);
					continue;
				}
			}
			if ((state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)) && trees.size() < TREES_MOST[t.size]
				&& random.nextFloat() < UPROOT[t.size] * t.formed()) {
				FallingTree tree = uproot(level, t, pos, nx, nz, random);
				if (tree != null) {
					trees.add(tree);
					continue;
				}
			}
			if (state.canBeReplaced() || state.getCollisionShape(level, pos).isEmpty()) {
				level.destroyBlock(pos, false);
			} else if (state.getSoundType() == SoundType.GLASS) {
				level.destroyBlock(pos, false);
			} else if (thrown.size() < THROWN_MOST && !state.getFluidState().isSource()) {
				FallingBlockEntity block = FallingBlockEntity.fall(level, pos, state);
				block.setDeltaMovement(-nz * 0.6 + nx * 0.1, 0.7 + random.nextDouble() * 0.5, nx * 0.6 + nz * 0.1);
				block.setHurtsEntities(THROWN_DAMAGE, 6);
				block.syncVelocity = true;
				thrown.add(block);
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
		return Trees.uproot(level, foot, TREE_LOGS[t.size], v, heading, tumble);
	}

	/** Whether a tornado of {@code size} tears up this block. */
	static boolean breakable(ServerLevel level, BlockPos pos, BlockState state, int size) {
		if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty() && state.canBeReplaced()) {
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
		if ((state.is(BlockTags.MINEABLE_WITH_AXE) || state.is(BlockTags.MINEABLE_WITH_HOE)) && hardness <= SOFT_HARDNESS[size]) {
			return true;
		}
		return state.is(BlockTags.MINEABLE_WITH_PICKAXE) && hardness <= STONE_HARDNESS[size];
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
		AABB box = new AABB(t.x - range, t.y - 30.0, t.z - range, t.x + range, t.y + 40.0, t.z + range);
		Vec3 foot = new Vec3(t.x, t.y, t.z);
		double danger = PULL[t.size] + 12.0;
		Villager nearest = null;
		for (Villager v : level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive() && !com.jaymoskingdoms.Downed.isDowned(v))) {
			Optional<GlobalPos> home = v.getBrain().getMemoryInternal(MemoryModuleType.HOME);
			BlockPos to;
			if (home != null && home.isPresent() && home.get().dimension() == level.dimension() && home.get().pos().closerThan(v.blockPosition(), HOME_NEAR)
				&& home.get().pos().distToCenterSqr(t.x, home.get().pos().getY(), t.z) > danger * danger) {
				to = home.get().pos();
			} else {
				to = away(level, v, foot);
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
			BlockPos to = away(level, folk, foot);
			folk.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 1.25);
		}
		if (nearest != null) {
			cry(level, t, nearest, "talk.jaymoskingdoms.twister.", TWISTER_LINES, now);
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
