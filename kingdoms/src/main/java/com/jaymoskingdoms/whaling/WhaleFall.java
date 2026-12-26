package com.jaymoskingdoms.whaling;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.seas.OpenSea;
import com.jaymoskingdoms.seas.WildSea;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A dead whale on the sea floor (Andy's ocean picks, 2026-12-26). A whale nobody cut up sinks when it has rotted, all the
 * way to the bottom, and lies there: for {@link #DAYS} it feeds the crabs, lobsters, eels and small sharks that find it, a
 * little less of it each day (days pass for it whether or not anyone is there), and then only its bones are left, ribs
 * standing up out of the sand: real bone blocks, to swim through or mine.
 * <p>
 * Whales die of old age too: now and then one lies on the deep floor somewhere near a player out at sea, as fresh or as
 * far gone as it happens to be, and never two near each other ({@link #APART}; the places are kept with the world).
 */
public final class WhaleFall {
	/** How long the flesh lasts on the bottom (ticks): three days. */
	static final long DAYS = 72000L;
	/** How often (ticks) it's looked over, how near (blocks) a player must be for its feeders to come, and the most of them at once. */
	static final int LOOK_EVERY = 40, COME_EVERY = 80;
	static final double SEEN = 64.0;
	static final int MOST = 9;
	/** How far off its feeders come in, and how far round it they're counted (blocks). */
	static final double IN_MIN = 9.0, IN_MAX = 15.0, ROUND = 16.0;
	static final float BITE = 0.25F;
	/** What feeds on it, likelier kinds written more often. */
	private static final List<String> FEEDERS = List.of("jaymospowers:crab", "jaymospowers:crab", "jaymospowers:crab", "jaymospowers:crab",
		"jaymospowers:lobster", "jaymospowers:eel", "jaymospowers:eel", "jaymospowers:eel", "jaymospowers:catshark", "jaymospowers:catshark",
		"jaymospowers:dogfish", "jaymospowers:dogfish");
	private static final Set<String> FEEDS = Set.copyOf(FEEDERS);

	/** Old falls: how often a player at sea is looked at, the chance one lies near then, how deep the sea must be, and how deep one is looked for. */
	static final int CHECK_TICKS = 1200;
	static final float CHANCE = 0.06F;
	static final int DEEP_LEAST = 16, DEEP_MOST = 96;
	/** How far (blocks) from the player it lies, and how far falls lie from each other. */
	static final int OFF_MIN = 36, OFF_MAX = 72;
	static final double APART = 480.0;
	/** The share of old falls that are bones already. */
	static final float BONES = 0.35F;
	/** Where old falls were laid (packed positions), on the Overworld; the oldest forgotten past {@link #KEPT}. */
	static final AttachmentType<List<Long>> LAID = AttachmentRegistry.create(JaymosKingdoms.id("whale_falls"),
		builder -> builder.persistent(Codec.LONG.listOf()));
	static final int KEPT = 256;

	private WhaleFall() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WhaleFall::sea);
	}

	// ---- one on the bottom -------------------------------------------------------------------------------------------------

	/** The turn of a carcass that lies on the bottom. */
	static void tick(ServerLevel level, WhaleCarcass carcass) {
		int age = carcass.tickCount;
		if (age % LOOK_EVERY != 0) {
			return;
		}
		if (carcass.wane(level, DAYS) <= 0) {
			bones(level, carcass.blockPosition(), carcass.getYRot(), carcass.size());
			carcass.discard();
			return;
		}
		RandomSource random = carcass.getRandom();
		if (level.getNearestPlayer(carcass, SEEN) == null) {
			return;
		}
		List<Mob> feeders = level.getEntitiesOfClass(Mob.class, carcass.getBoundingBox().inflate(ROUND),
			m -> m.isAlive() && FEEDS.contains(BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).toString()));
		if (age % COME_EVERY == 0 && feeders.size() < MOST) {
			come(level, carcass, random);
		}
		double reach = carcass.getBbWidth() * 0.5 + 1.8;
		for (Mob feeder : feeders) {
			if (WildSea.hooked(feeder)) {
				continue;
			}
			// round its flank, each its own spot, and a new one now and then
			double a = (feeder.getId() * 2.4) + (age / 400) * 0.9, r = carcass.getBbWidth() * 0.5 + 0.3;
			BlockPos to = BlockPos.containing(carcass.getX() + Math.cos(a) * r, carcass.getY() + 0.2, carcass.getZ() + Math.sin(a) * r);
			if (!WildSea.walkTo(feeder, to)) {
				feeder.getNavigation().moveTo(to.getX() + 0.5, to.getY() + 0.3 + (feeder.getId() % 3) * 0.6, to.getZ() + 0.5, 1.0);
			}
			if (feeder.distanceToSqr(carcass) <= reach * reach && random.nextFloat() < BITE) {
				level.sendParticles(PowersCompat.blood(0x6A2A22, 0.9F), feeder.getX(), feeder.getY() + 0.2, feeder.getZ(), 5, 0.2, 0.1, 0.2, 0.0);
				level.sendParticles(ParticleTypes.BUBBLE, feeder.getX(), feeder.getY() + 0.3, feeder.getZ(), 3, 0.15, 0.1, 0.15, 0.0);
				if (random.nextInt(3) == 0) {
					level.playSound(null, feeder.getX(), feeder.getY(), feeder.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.35F, 0.6F);
				}
			}
		}
	}

	/** One more feeder comes in along the floor. */
	private static void come(ServerLevel level, WhaleCarcass carcass, RandomSource random) {
		String kind = FEEDERS.get(random.nextInt(FEEDERS.size()));
		for (int tries = 0; tries < 6; tries++) {
			double a = random.nextDouble() * Math.PI * 2.0, d = Mth.nextDouble(random, IN_MIN, IN_MAX);
			BlockPos at = BlockPos.containing(carcass.getX() + Math.cos(a) * d, carcass.getY() + 4.0, carcass.getZ() + Math.sin(a) * d);
			if (!open(level, at)) {
				continue;
			}
			// down to the floor
			for (int i = 0; i < 10 && open(level, at.below()); i++) {
				at = at.below();
			}
			Mob feeder = OpenSea.make(level, kind, at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5);
			if (feeder != null) {
				level.addFreshEntity(feeder);
			}
			return;
		}
	}

	private static boolean open(ServerLevel level, BlockPos pos) {
		return level.getFluidState(pos).is(FluidTags.WATER) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	// ---- its bones ---------------------------------------------------------------------------------------------------------

	/**
	 * A whale's bones on the sea floor, its spine along {@code yaw} (to the nearest of the four ways) and its first water
	 * block {@code at}: it died belly up, so the spine lies on the sand and the ribs stand up from it. Only water is filled.
	 */
	static void bones(ServerLevel level, BlockPos at, float yaw, float size) {
		Direction ahead = Direction.fromYRot(yaw), side = ahead.getClockWise();
		int half = Math.max(2, Math.round(5 * size));
		boolean big = size > 0.6F;
		for (int i = -half - 2; i <= half; i++) {
			bone(level, at.relative(ahead, i), ahead);
		}
		for (int i = -half + 1; i <= half; i += 2) {
			// the longest ribs in the middle
			int tall = !big ? 1 : Math.abs(i) >= half - 1 ? 2 : 3;
			for (int s = -1; s <= 1; s += 2) {
				BlockPos foot = at.relative(ahead, i).relative(side, s);
				bone(level, foot, side);
				for (int y = 1; y <= tall; y++) {
					bone(level, foot.relative(side, big ? s : 0).above(y), Direction.UP);
				}
				if (big && tall == 3) {
					bone(level, foot.above(4), side);
				}
			}
		}
		// the skull, and the jaws reaching out from it
		int wide = big ? 1 : 0;
		for (int i = half + 1; i <= half + (big ? 3 : 1); i++) {
			for (int s = -wide; s <= wide; s++) {
				bone(level, at.relative(ahead, i).relative(side, s), ahead);
				if (big && i < half + 3) {
					bone(level, at.relative(ahead, i).relative(side, s).above(), ahead);
				}
			}
		}
		if (big) {
			for (int s = -1; s <= 1; s += 2) {
				bone(level, at.relative(ahead, half + 4).relative(side, s), ahead);
				bone(level, at.relative(ahead, half + 5).relative(side, s), ahead);
			}
		}
	}

	private static void bone(ServerLevel level, BlockPos pos, Direction along) {
		if (open(level, pos)) {
			BlockState bone = Blocks.BONE_BLOCK.defaultBlockState().setValue(RotatedPillarBlock.AXIS, along.getAxis());
			level.setBlockAndUpdate(pos, bone);
		}
	}

	// ---- old ones ----------------------------------------------------------------------------------------------------------

	private static void sea(MinecraftServer server) {
		ServerLevel level = server.getLevel(Level.OVERWORLD);
		if (level == null || level.getGameTime() % CHECK_TICKS != 377) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (level.getRandom().nextFloat() < CHANCE && OpenSea.out(level, player) && !near(level, player.blockPosition())) {
				lay(level, player, level.getRandom().nextFloat() < BONES);
			}
		}
	}

	/** Whether an old fall was laid near {@code at}. */
	private static boolean near(ServerLevel level, BlockPos at) {
		for (long laid : level.getAttachedOrElse(LAID, List.of())) {
			BlockPos p = BlockPos.of(laid);
			double dx = p.getX() - at.getX(), dz = p.getZ() - at.getZ();
			if (dx * dx + dz * dz < APART * APART) {
				return true;
			}
		}
		return false;
	}

	/** Lays an old fall on the floor off {@code player} ({@code bones}: only its bones are left); false if there's nowhere deep enough. */
	public static boolean lay(ServerLevel level, ServerPlayer player, boolean bones) {
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < 12; tries++) {
			double a = random.nextDouble() * Math.PI * 2.0, d = Mth.nextDouble(random, OFF_MIN, OFF_MAX);
			BlockPos at = OpenSea.floor(level, Mth.floor(player.getX() + Math.cos(a) * d), Mth.floor(player.getZ() + Math.sin(a) * d), DEEP_MOST);
			if (at == null || com.jaymoskingdoms.Stacked.seaLevel(level) - at.getY() < DEEP_LEAST || !flat(level, at)) {
				continue;
			}
			float yaw = random.nextInt(4) * 90.0F;
			if (bones) {
				bones(level, at, yaw, 1.0F);
			} else {
				WhaleCarcass carcass = new WhaleCarcass(Whaling.WHALE_CARCASS, level);
				carcass.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw + random.nextInt(31) - 15.0F, 0.0F);
				carcass.old(level, random.nextInt(GreatWhale.LOOKS), (long)(random.nextFloat() * 0.6F * DAYS));
				level.addFreshEntity(carcass);
			}
			List<Long> laid = new ArrayList<>(level.getAttachedOrElse(LAID, List.of()));
			laid.add(at.asLong());
			while (laid.size() > KEPT) {
				laid.removeFirst();
			}
			level.setAttached(LAID, List.copyOf(laid));
			return true;
		}
		return false;
	}

	/** Whether a whale could lie at {@code at}: the floor within a couple of blocks of level four blocks each way. */
	private static boolean flat(ServerLevel level, BlockPos at) {
		for (Direction way : Direction.Plane.HORIZONTAL) {
			BlockPos p = at.relative(way, 4);
			if (!open(level, p.above(2)) || open(level, p.below(3))) {
				return false;
			}
		}
		return true;
	}
}
