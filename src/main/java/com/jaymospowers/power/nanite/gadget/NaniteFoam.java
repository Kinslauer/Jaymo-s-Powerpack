package com.jaymospowers.power.nanite.gadget;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Nanite Foam bursting: it swells into a lump of hard foam, about three blocks across, round where it burst. It only
 * fills empty space, water, lava and fire (never a block, a plant or anyone standing there: a mob it hits ends up in a
 * shell of foam, not inside it), and it crumbles away again after about a minute.
 */
public final class NaniteFoam {
	private NaniteFoam() {
	}

	/** How far out it swells (blocks, from where it burst to a block's middle). */
	public static final double RADIUS = 1.8;
	/** The most blocks of foam one can makes. */
	public static final int MOST = 24;

	/** Bursts here; returns how many blocks of foam it made. */
	public static int burst(final ServerLevel level, final Vec3 at, final @Nullable Entity thrower) {
		final BlockPos center = BlockPos.containing(at);
		final List<BlockPos> spots = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-2, -2, -2), center.offset(2, 2, 2))) {
			if (Vec3.atCenterOf(pos).distanceToSqr(at) <= RADIUS * RADIUS) {
				spots.add(pos.immutable());
			}
		}
		// nearest first, but water and lava before air: thrown into a pool, it plugs the top of it
		spots.sort(Comparator.comparingDouble(pos -> Vec3.atCenterOf(pos).distanceTo(at) - (level.getFluidState(pos).isEmpty() ? 0.0 : 0.75)));
		// whoever's in there keeps their space
		final List<AABB> bodies = new ArrayList<>();
		for (Entity entity : level.getEntities((Entity) null, new AABB(center).inflate(3.0),
			entity -> entity.isAlive() && !entity.isSpectator() && !(entity instanceof ItemEntity) && !(entity instanceof Projectile))) {
			bodies.add(entity.getBoundingBox());
		}
		final ServerPlayer player = thrower instanceof ServerPlayer p ? p : null;
		final BlockState foam = NanoBlocks.NANITE_FOAM.defaultBlockState();
		int made = 0;
		boolean hissed = false, plugged = false;
		for (BlockPos pos : spots) {
			if (made >= MOST) {
				break;
			}
			final BlockState there = level.getBlockState(pos);
			if (!fills(there) || player != null && !level.mayInteract(player, pos)) {
				continue;
			}
			final AABB box = new AABB(pos);
			if (bodies.stream().anyMatch(body -> body.intersects(box))) {
				continue;
			}
			plugged |= there.is(Blocks.LAVA);
			hissed |= there.is(Blocks.LAVA) || there.is(BlockTags.FIRE);
			level.setBlock(pos, foam, Block.UPDATE_ALL);
			made++;
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SPONGE_ABSORB, SoundSource.BLOCKS, 1.0F, 1.25F + level.getRandom().nextFloat() * 0.15F);
		level.playSound(null, at.x, at.y, at.z, com.jaymospowers.power.nanite.NanoSounds.GATHER, SoundSource.BLOCKS, 0.5F, 1.4F);
		if (hissed) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.7F, 1.2F);
		}
		if (plugged && player != null) {
			com.jaymospowers.power.nanite.server.NaniteDeeds.award(player, "hold_back_the_lava");
		}
		SeedServer.effect(level, center, SeedPayloads.Effect.FOAMED, made);
		return made;
	}

	/** Can foam go here: empty space, water, lava, fire (and nothing else, so it never buries a plant or a block). */
	public static boolean fills(final BlockState state) {
		return state.isAir() || state.getBlock() instanceof LiquidBlock || state.is(BlockTags.FIRE) || state.is(Blocks.BUBBLE_COLUMN);
	}
}
