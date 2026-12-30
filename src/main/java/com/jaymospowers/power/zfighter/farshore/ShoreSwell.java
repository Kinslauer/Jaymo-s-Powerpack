package com.jaymospowers.power.zfighter.farshore;

import com.jaymospowers.power.zfighter.farshore.land.LandPiece;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneDig;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneRun;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneShelter;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneSounds;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneSplinter;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Longbone's hide moves (docs/Longbone-Wakes-Plan.md): with each beat of its heart ({@link ShoreWeather}) a low swell runs down the body under
 * whoever is out on it, and lifts them as it goes by. It's the ground's own blocks that rise ({@link LandPiece#roll}), and nothing is dug or
 * left behind. Only hide gives: ribs, camps and whatever anybody has built or dug hold it still, and it dies away around them.
 */
public final class ShoreSwell {
	/** How one is made: how high, from its middle to its foot, how far in a tick, how long and wide its ground is, and how far back it starts (blocks); and over how
	 * much of half its width it dies away to the sides. */
	private record Kind(float high, float foot, float speed, int wide, int across, int back, double edge) {
	}

	/** A heartbeat's, walked over without noticing much; and one to run from, a little slower than a sprint and faster than a walk. */
	private static final Kind BEAT = new Kind(1.0F, 6.5F, 0.35F, 121, 31, 50, 0.75), CHASE = new Kind(5.0F, 7.0F, 0.26F, 181, 21, 24, 0.75);
	/** The one at the run ({@link LongboneRun}): from under the camp to just past the rib, and too wide to step out of the way of. */
	private static final Kind RUN = new Kind(5.0F, 7.0F, 0.26F, 161, 45, 42, 0.35);
	/** Two people this near share one (blocks). */
	private static final double SHARED = 40.0;
	/** How far the ground may step from one column to the next, before it's a cliff; and how far from what holds still it gives all it can (blocks). */
	private static final int STEP = 3, EASES = 5;
	/** Round a camp it's still, and this much further out it gives all it can (blocks). */
	private static final double CAMP_EASES = 12.0;

	private static final List<LandPiece> ROLLING = new ArrayList<>();

	private ShoreSwell() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ROLLING.clear());
	}

	/** The heart has beaten: one for everybody who's out on the hide, or one for a few together. */
	static void beats(ServerLevel level) {
		if (LongboneRun.on() || LongboneShelter.on() || LongboneSplinter.on()) {
			return;
		}
		List<Vec3> had = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isSpectator() && had.stream().noneMatch(at -> at.distanceTo(player.position()) < SHARED) && rolls(level, player, BEAT, 3)) {
				had.add(player.position());
			}
		}
	}

	/** (an operator's) One now, for {@code player}: a heartbeat's, or one to run from, coming from behind them. */
	static boolean now(ServerPlayer player, boolean chase) {
		int quarters = Math.floorMod(Math.round((-player.getYRot() - 90.0F) / 90.0F), 4);
		return player.level().dimension() == ShoreWorld.LONGBONE.level() && rolls(player.level(), player, chase ? CHASE : BEAT, chase ? quarters : 3);
	}

	/** Every tick: what those rolling now sound like and throw up, where their tops are. */
	static void tick(ServerLevel level) {
		ROLLING.removeIf(LandPiece::isRemoved);
		for (LandPiece swell : ROLLING) {
			if (level.getGameTime() % 12 != 0L) {
				continue;
			}
			Vec3 at = swell.crest();
			BlockPos under = BlockPos.containing(at);
			if (level.isLoaded(under)) {
				level.playSound(null, at.x, at.y, at.z, LongboneSounds.RUBBLE, SoundSource.AMBIENT, 1.8F, 0.7F + level.getRandom().nextFloat() * 0.2F);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ShoreLand.Of.PACKED_MUD), at.x, at.y + 1.0, at.z, 24, 6.0, 0.6, 1.5, 0.05);
			}
		}
	}

	/** Sends one off under {@code player}, going east turned anticlockwise by {@code quarters}. False if they aren't stood on hide. */
	private static boolean rolls(ServerLevel level, ServerPlayer player, Kind kind, int quarters) {
		LandPiece swell = rolls(level, player.blockPosition(), kind, quarters, List.of());
		return swell != null && ROLLING.add(swell);
	}

	/** (game tests) A heartbeat's, going south under {@code feet}. */
	static @Nullable LandPiece beat(ServerLevel level, BlockPos feet) {
		return rolls(level, feet, BEAT, 3, List.of());
	}

	/** The one to run from, south from under {@code feet}'s end of the camp; round each of {@code ribs} it's still, as far as is safe there. */
	public static @Nullable LandPiece run(ServerLevel level, BlockPos feet, List<BlockPos> ribs) {
		LandPiece swell = rolls(level, feet, RUN, 3, ribs);
		if (swell != null) {
			ROLLING.add(swell);
		}
		return swell;
	}

	private static @Nullable LandPiece rolls(ServerLevel level, BlockPos feet, Kind kind, int quarters, List<BlockPos> ribs) {
		int dx = quarters == 0 ? 1 : quarters == 2 ? -1 : 0, dz = quarters == 1 ? -1 : quarters == 3 ? 1 : 0;
		// (along it is the way it goes; across it is that turned a quarter to the right)
		int ax = -dz, az = dx, half = kind.wide / 2, side = kind.across / 2, start = kind.back;
		int[][] tops = new int[kind.wide][kind.across];
		boolean[][] holds = new boolean[kind.wide][kind.across];
		int own = top(level, feet.getX(), feet.getZ(), feet.getY() - 1);
		if (own == Integer.MIN_VALUE || Math.abs(own + 1 - feet.getY()) > 2) {
			return null;
		}
		// the ground, followed out from under them: along the middle both ways, then out to the sides
		for (int way = -1; way <= 1; way += 2) {
			int near = own;
			for (int x = way < 0 ? start : start + 1; x >= 0 && x < kind.wide; x += way) {
				int px = feet.getX() + dx * (x - start), pz = feet.getZ() + dz * (x - start);
				int middle = follow(level, px, pz, near, tops, holds, x, side);
				near = middle;
				for (int out = -1; out <= 1; out += 2) {
					int by = middle;
					for (int z = side + out; z >= 0 && z < kind.across; z += out) {
						by = follow(level, px + ax * (z - side), pz + az * (z - side), by, tops, holds, x, z);
					}
				}
			}
		}
		// told from the height they're stood at
		int base = own + 1;
		byte[] high = new byte[kind.wide * kind.across], gives = new byte[kind.wide * kind.across];
		for (int x = 0; x < kind.wide; x++) {
			for (int z = 0; z < kind.across; z++) {
				int up = tops[x][z] + 1 - base;
				int px = feet.getX() + dx * (x - start) + ax * (z - side), pz = feet.getZ() + dz * (x - start) + az * (z - side);
				double camp = Math.min(ShoreCamp.LONGBONE.off(px, pz) - ShoreCamp.REACH, LongboneDig.off(px, pz) - LongboneDig.REACH);
				double give = Math.min(ease(camp / CAMP_EASES), ease((side + 1 - Math.abs(z - side)) / (side * kind.edge)));
				give = Math.min(give, ease(Math.min(x, kind.wide - 1 - x) / (double) kind.foot));
				for (BlockPos rib : ribs) {
					give = Math.min(give, ease((Math.hypot(px - rib.getX(), pz - rib.getZ()) - LongboneRun.SAFE) / CAMP_EASES));
				}
				if (give > 0.0) {
					give *= still(holds, x, z);
				}
				boolean told = Math.abs(up) <= 120;
				high[x * kind.across + z] = (byte) (told ? up : 0);
				gives[x * kind.across + z] = (byte) (told ? Math.round(100.0 * give) : 0);
			}
		}
		int cx = feet.getX() + dx * (half - start), cz = feet.getZ() + dz * (half - start);
		return LandPiece.roll(level, new Vec3(cx + 0.5, base, cz + 0.5), kind.wide, kind.across, quarters, new LandPiece.Ground(kind.high, kind.foot, kind.speed, high, gives));
	}

	private static double ease(double t) {
		double u = Math.clamp(t, 0.0, 1.0);
		return u * u * (3.0 - 2.0 * u);
	}

	/** How much of a swell a column takes for what's near it that holds still: none at it, all of it {@link #EASES} off. */
	private static double still(boolean[][] holds, int x, int z) {
		double near = EASES;
		for (int i = Math.max(0, x - EASES); i <= Math.min(holds.length - 1, x + EASES); i++) {
			for (int j = Math.max(0, z - EASES); j <= Math.min(holds[0].length - 1, z + EASES); j++) {
				if (holds[i][j]) {
					near = Math.min(near, Math.hypot(i - x, j - z));
				}
			}
		}
		return ease(near / EASES);
	}

	/** Notes the ground at one column, looked for from the height of the last; gives what the next is to be looked for from. */
	private static int follow(ServerLevel level, int px, int pz, int near, int[][] tops, boolean[][] holds, int x, int z) {
		int top = top(level, px, pz, near);
		if (top == Integer.MIN_VALUE) {
			tops[x][z] = near;
			holds[x][z] = true;
			return near;
		}
		tops[x][z] = top;
		return top;
	}

	/** The top block of the hide at a column, no further than {@link #STEP} from {@code near}; MIN_VALUE if there's none, or something else is there. */
	private static int top(ServerLevel level, int x, int z, int near) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) {
			return Integer.MIN_VALUE;
		}
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int y = near + STEP; y >= near - STEP; y--) {
			BlockState state = chunk.getBlockState(at.set(x, y, z));
			if (state.isAir() || state.is(ShoreLand.Of.DRY.getBlock()) || state.is(ShoreLand.Of.TALL_DRY.getBlock())) {
				continue;
			}
			// (reaching this from the very top of the look means there's more on it: a wall, a rib)
			return y < near + STEP && hide(state) && hide(chunk.getBlockState(at.set(x, y - 1, z))) ? y : Integer.MIN_VALUE;
		}
		return Integer.MIN_VALUE;
	}

	private static boolean hide(BlockState state) {
		return state == ShoreLand.Of.PACKED_MUD || state == ShoreLand.Of.COARSE || state == ShoreLand.Of.BROWN || state == ShoreLand.Of.WART || state == ShoreLand.Of.NETHERRACK;
	}
}
