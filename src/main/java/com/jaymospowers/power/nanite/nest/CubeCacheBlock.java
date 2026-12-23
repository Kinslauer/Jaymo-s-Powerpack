package com.jaymospowers.power.nanite.nest;

import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.Txt;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Cube Cache: a crate of nanite steel, 27 slots, that tamed Tumblers call home. Crouch and right-click it
 * with an empty hand and your tamed Tumblers within 16 blocks take it as their home: from then on they gather what's
 * lying within 24 blocks of it and bring it here (see Tumbler), for good, until it's broken or they're called to
 * another. Right-click to open it; hoppers pull from it and a comparator reads how full it is.
 */
public class CubeCacheBlock extends BaseEntityBlock {
	/** How far your Tumblers may be to answer the call (blocks). */
	public static final double CALLS = 16.0;
	private static final int GLOW = 0xC98CFF;

	public CubeCacheBlock(final Properties properties) {
		super(properties);
	}

	@Override
	public @Nullable BlockEntity newBlockEntity(final BlockPos pos, final BlockState state) {
		return new CubeCacheBlockEntity(pos, state);
	}

	@Override
	protected InteractionResult useWithoutItem(final BlockState state, final Level level, final BlockPos pos, final Player player, final BlockHitResult hit) {
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		if (player.isSecondaryUseActive()) {
			this.call(server, pos, player);
		} else if (level.getBlockEntity(pos) instanceof CubeCacheBlockEntity cache) {
			player.openMenu(cache);
			level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.6F, 1.2F);
		}
		return InteractionResult.SUCCESS;
	}

	/** This player's tamed Tumblers near enough take this cache as their home; a thread of cubes runs from each to it. */
	private void call(final ServerLevel level, final BlockPos pos, final Player player) {
		final List<Tumbler> tumblers = level.getEntitiesOfClass(Tumbler.class, new AABB(pos).inflate(CALLS), t -> t.isTame() && t.isOwnedBy(player)
			&& t.isAlive() && t.distanceToSqr(Vec3.atCenterOf(pos)) <= CALLS * CALLS);
		final Vec3 to = Vec3.atCenterOf(pos);
		for (Tumbler tumbler : tumblers) {
			tumbler.callHome(pos);
			final Vec3 from = tumbler.position().add(0.0, tumbler.getBbHeight() * 0.5, 0.0);
			for (int i = 0; i <= 16; i++) {
				final Vec3 at = from.lerp(to, i / 16.0);
				level.sendParticles(new DustParticleOptions(GLOW, 0.7F), at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0.0);
			}
		}
		level.playSound(null, pos, NanoSounds.TUMBLER_CLACK, SoundSource.BLOCKS, 0.9F, tumblers.isEmpty() ? 0.7F : 1.3F);
		player.sendOverlayMessage(tumblers.isEmpty()
			? Txt.t("cube_cache.no_tumblers", "None of your tamed Tumblers is near enough (16 blocks) to call it home").withStyle(ChatFormatting.GRAY)
			: tumblers.size() == 1 ? Txt.t("cube_cache.one", "A Tumbler calls this Cube Cache home").withStyle(ChatFormatting.LIGHT_PURPLE)
			: Txt.t("cube_cache.many", "%s Tumblers call this Cube Cache home", tumblers.size()).withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	@Override
	protected boolean hasAnalogOutputSignal(final BlockState state) {
		return true;
	}

	@Override
	protected int getAnalogOutputSignal(final BlockState state, final Level level, final BlockPos pos, final net.minecraft.core.Direction direction) {
		return AbstractContainerMenu.getRedstoneSignalFromBlockEntity(level.getBlockEntity(pos));
	}

	@Override
	protected void affectNeighborsAfterRemoval(final BlockState state, final ServerLevel level, final BlockPos pos, final boolean moved) {
		Containers.updateNeighboursAfterDestroy(state, level, pos);
	}
}
