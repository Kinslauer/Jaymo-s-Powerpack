package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The Blackstone Pedestal: Soulslike Weaponry's {@code BlackstonePedestal}, rewritten. Set the Shard of Uncertainty the
 * Wither drops (anything in {@code #jaymoskingdoms:summons/chaos_monarch}) on it and the Monarch of Chaos rises above it;
 * anything in {@code #jaymoskingdoms:summons/decaying_king} (the old mod's demon heart, once Powers has it) calls the
 * Decaying King. The pedestal stays, so a second shard calls him again. Portal light drifts up from it.
 */
public class BlackstonePedestalBlock extends Block {
	public static final TagKey<Item> SUMMONS_MONARCH = TagKey.create(Registries.ITEM, JaymosKingdoms.id("summons/chaos_monarch"));
	public static final TagKey<Item> SUMMONS_KING = TagKey.create(Registries.ITEM, JaymosKingdoms.id("summons/decaying_king"));

	public BlackstonePedestalBlock(BlockBehaviour.Properties properties) {
		super(properties);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		boolean monarch = stack.is(SUMMONS_MONARCH), king = stack.is(SUMMONS_KING);
		if (!monarch && !king) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		SoulsBoss boss = monarch ? Souls.CHAOS_MONARCH.create(server, EntitySpawnReason.MOB_SUMMONED)
			: Souls.DECAYING_KING.create(server, EntitySpawnReason.MOB_SUMMONED);
		if (boss == null) {
			return InteractionResult.FAIL;
		}
		boss.snapTo(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, player.getYRot() + 180.0F, 0.0F);
		if (boss instanceof ChaosMonarch m) {
			m.rise();
		}
		server.playSound(null, pos, SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 1.0F, 1.0F);
		server.addFreshEntity(boss);
		stack.consume(1, player);
		return InteractionResult.SUCCESS_SERVER;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(3) == 0) {
			level.addParticle(ParticleTypes.PORTAL, pos.getX() + random.nextDouble(), pos.getY() + 1.0, pos.getZ() + random.nextDouble(),
				(random.nextDouble() - 0.5) * 0.5, random.nextDouble() * 0.5, (random.nextDouble() - 0.5) * 0.5);
		}
	}
}
