package com.jaymoskingdoms.disasters;

import com.jaymoskingdoms.fight.blasts.Collapse;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.creatures.Creatures;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * Soft ground by water in a quake (Andy's Disasterpiece picks, q-soft; our own code). While a strong enough quake shakes,
 * sand, gravel, mud and clay by water go soft under whoever stands on them: the block under their feet turns to
 * {@link Creatures#QUICKSAND} (it looks like the shore it was), so they sink to the waist and wade at a crawl, and it sets
 * back as it was a few seconds after the shaking stops (whoever's still in it is lifted out first). Buildings on that
 * ground go first ({@link #settle}): the soft layer under them squeezes out and they drop a block and come apart
 * ({@link Collapse}).
 */
public final class SoftGround {
	/** From this magnitude the ground by water goes soft; water this far across (and level with it, or a block up) wets it. */
	static final int FROM = 2, WET_REACH = 3;
	/** How often (ticks) the ground under each person and the creatures near them is looked at, how far round them
	 * creatures, how many at most, and how shaken it must be there (0..1). */
	static final int EVERY = 10, CREATURES_MOST = 24;
	static final double CREATURES = 16.0;
	static final float SHAKEN = 0.3F;
	/** How long (ticks) soft ground stays soft after it last shook under someone; the odds each block beside it goes too. */
	static final int STAYS_SOFT = 60;
	static final float SPREAD = 0.5F;
	/** The most soft blocks at once; the most set back a tick. */
	static final int MOST = 400, BACK_PER_TICK = 32;
	/** Under a building: how far round the shaken spot it's looked for, how far down under the top, the fewest blocks of a
	 * building over soft ground that settle (fewer is a post, not a building), and the most squeezed out at once. */
	static final int SETTLE_REACH = 6, SETTLE_DOWN = 16, SETTLE_FEWEST = 4, SETTLE_MOST = 64;

	/** A block gone soft: what it was, and until when it stays soft. */
	private static final class Soft {
		final BlockState was;
		long until;

		Soft(BlockState was, long until) {
			this.was = was;
			this.until = until;
		}
	}

	private static final Map<BlockPos, Soft> SOFT = new HashMap<>();

	private SoftGround() {
	}

	/** Whether {@code state} is ground a quake can turn soft by water. */
	static boolean soft(BlockState state) {
		return (state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.MUD) || state.is(Blocks.CLAY)) && !state.hasBlockEntity()
			&& !state.is(Disasters.STORM_PROOF);
	}

	/** Whether there's water within {@link #WET_REACH} across of {@code pos}, level with it or a block up. */
	static boolean wet(ServerLevel level, BlockPos pos) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dy = 0; dy <= 1; dy++) {
			for (int dx = -WET_REACH; dx <= WET_REACH; dx++) {
				for (int dz = -WET_REACH; dz <= WET_REACH; dz++) {
					p.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
					if (level.getFluidState(p).is(FluidTags.WATER)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** A quake of magnitude {@code m} shakes round {@code p} ({@code here}, 0..1): the wet ground under them and the creatures
	 * near them goes soft. */
	static void shake(ServerLevel level, ServerPlayer p, int m, float here, long now) {
		if (m < FROM || here < SHAKEN || (now + p.getId()) % EVERY != 0) {
			return;
		}
		sink(level, p, now);
		int n = 0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(CREATURES),
			e -> e != p && e.isAlive() && !e.isSpectator())) {
			if (++n > CREATURES_MOST) {
				break;
			}
			sink(level, e, now);
		}
	}

	/** The ground under {@code e} goes soft, if it's soft ground by water, and a little round it. */
	private static void sink(ServerLevel level, Entity e, long now) {
		// already in it: it stays soft while they're in it, but goes no deeper
		Soft in = SOFT.get(e.blockPosition());
		if (in != null) {
			in.until = now + STAYS_SOFT;
			return;
		}
		if (!e.onGround()) {
			return;
		}
		BlockPos under = e.getOnPos();
		Soft already = SOFT.get(under);
		if (already != null) {
			already.until = now + STAYS_SOFT;
			return;
		}
		BlockState state = level.getBlockState(under);
		if (!soft(state) || !wet(level, under)) {
			return;
		}
		soften(level, under, state, now);
		for (BlockPos beside : List.of(under.north(), under.south(), under.east(), under.west())) {
			BlockState s = level.getBlockState(beside);
			if (level.getRandom().nextFloat() < SPREAD && soft(s) && level.getBlockState(beside.above()).isAir()) {
				soften(level, beside, s, now);
			}
		}
		level.playSound(null, under, SoundEvents.MUD_STEP, SoundSource.BLOCKS, 1.0F, 0.6F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), under.getX() + 0.5, under.getY() + 1.0, under.getZ() + 0.5,
			10, 0.5, 0.1, 0.5, 0.05);
		level.sendParticles(ParticleTypes.SPLASH, under.getX() + 0.5, under.getY() + 1.0, under.getZ() + 0.5, 6, 0.4, 0.05, 0.4, 0.1);
	}

	private static void soften(ServerLevel level, BlockPos pos, BlockState was, long now) {
		if (SOFT.size() >= MOST || Creatures.QUICKSAND == null || !BlockBudget.set(BlockBudget.Of.QUAKE, level, pos, Creatures.QUICKSAND.defaultBlockState())) {
			return;
		}
		SOFT.put(pos.immutable(), new Soft(was, now + STAYS_SOFT));
	}

	/** Soft ground whose time is up sets back as it was, whoever's still in it lifted out first. */
	static void settleBack(ServerLevel level, long now) {
		if (SOFT.isEmpty()) {
			return;
		}
		int done = 0;
		for (Iterator<Map.Entry<BlockPos, Soft>> it = SOFT.entrySet().iterator(); it.hasNext() && done < BACK_PER_TICK;) {
			Map.Entry<BlockPos, Soft> e = it.next();
			if (e.getValue().until > now) {
				continue;
			}
			it.remove();
			back(level, e.getKey(), e.getValue());
			done++;
		}
	}

	/** Everything soft sets back now (the server is stopping). */
	static void settleAll(ServerLevel level) {
		for (Map.Entry<BlockPos, Soft> e : SOFT.entrySet()) {
			back(level, e.getKey(), e.getValue());
		}
		SOFT.clear();
	}

	private static void back(ServerLevel level, BlockPos pos, Soft soft) {
		if (!Loaded.made(level, pos) || Creatures.QUICKSAND == null || !level.getBlockState(pos).is(Creatures.QUICKSAND)) {
			return;
		}
		for (Entity in : level.getEntitiesOfClass(Entity.class, new AABB(pos))) {
			in.teleportTo(in.getX(), pos.getY() + 1.0, in.getZ());
		}
		level.setBlock(pos, soft.was, Block.UPDATE_ALL);
	}

	/**
	 * A quake shakes the buildings round {@code centre} (from {@code Earthquakes}, between {@link Collapse#shaken} and
	 * {@link Collapse#after}): if a building stands there on soft ground by water, the soft layer under it squeezes out,
	 * and the building drops into the gap and comes apart.
	 */
	static void settle(ServerLevel level, BlockPos centre, int m) {
		if (m < FROM) {
			return;
		}
		List<BlockPos> under = new ArrayList<>();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -SETTLE_REACH; dx <= SETTLE_REACH && under.size() < SETTLE_MOST; dx++) {
			for (int dz = -SETTLE_REACH; dz <= SETTLE_REACH && under.size() < SETTLE_MOST; dz++) {
				int x = centre.getX() + dx, z = centre.getZ() + dz;
				if (!Loaded.made(level, x, z)) {
					continue;
				}
				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				for (int y = top - 1; y > top - SETTLE_DOWN && y > level.getMinY(); y--) {
					p.set(x, y, z);
					BlockState state = level.getBlockState(p);
					if (state.isAir() || !Collapse.built(level, p, state)) {
						continue;
					}
					// the foot of this built stretch: what's under it? (a roof over a room goes on down to the floor)
					BlockPos below = p.below();
					BlockState ground = level.getBlockState(below);
					if (ground.isAir() || Collapse.built(level, below, ground)) {
						continue;
					}
					if (soft(ground) && wet(level, below)) {
						under.add(below.immutable());
					}
					break;
				}
			}
		}
		if (under.size() < SETTLE_FEWEST) {
			return;
		}
		for (BlockPos q : under) {
			BlockState was = level.getBlockState(q);
			if (BlockBudget.set(BlockBudget.Of.QUAKE, level, q, Blocks.AIR.defaultBlockState()) && level.getRandom().nextInt(4) == 0) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, was), q.getX() + 0.5, q.getY() + 0.5, q.getZ() + 0.5, 8, 0.5, 0.3, 0.5, 0.1);
				level.sendParticles(ParticleTypes.SPLASH, q.getX() + 0.5, q.getY() + 0.8, q.getZ() + 0.5, 8, 0.5, 0.1, 0.5, 0.1);
			}
		}
		BlockPos mid = under.get(under.size() / 2);
		level.playSound(null, mid, SoundEvents.MUD_BREAK, SoundSource.BLOCKS, 2.0F, 0.4F);
		level.playSound(null, mid, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 2.0F, 0.5F);
	}
}
