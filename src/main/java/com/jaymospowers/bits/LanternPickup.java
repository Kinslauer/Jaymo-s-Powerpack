package com.jaymospowers.bits;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;

/**
 * Andy (Z Fighter beat sheet wave 6, his note on the moon's lantern): "shift right clicking lanterns should pick them up
 * instantly, so they no longer need to be broken". Sneak and use any lantern, standing or hanging (vanilla's, the copper
 * ones, any mod's lantern block or block whose item is a lantern), and it comes straight into your pack (dropped at your feet
 * if the pack is full), whatever you hold. Water it sat in stays. It counts as breaking the block for anything that guards
 * blocks (a lock, a claim), so it can't take what breaking couldn't.
 */
public final class LanternPickup {
	/** Vanilla's lantern items (lanterns, soul lanterns, the copper ones). */
	static final TagKey<Item> LANTERNS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("minecraft", "lanterns"));

	private LanternPickup() {
	}

	public static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isSecondaryUseActive() || player.isSpectator()
				|| com.jaymospowers.power.zfighter.ZFighterOpenings.playing(player)) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			BlockState state = level.getBlockState(pos);
			if (!lantern(state)) {
				return InteractionResult.PASS;
			}
			if (level.isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			return take((ServerPlayer)player, (ServerLevel)level, pos, state) ? InteractionResult.SUCCESS_SERVER : InteractionResult.FAIL;
		});
	}

	/** Whether {@code state} is a lantern of any kind. */
	public static boolean lantern(BlockState state) {
		return state.getBlock() instanceof LanternBlock || state.getBlock().asItem().getDefaultInstance().is(LANTERNS);
	}

	private static boolean take(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
		if (!player.mayBuild() || !level.mayInteract(player, pos) || player.blockActionRestricted(level, pos, player.gameMode())) {
			return false;
		}
		BlockEntity entity = level.getBlockEntity(pos);
		if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, entity)) {
			PlayerBlockBreakEvents.CANCELED.invoker().onBlockBreakCanceled(level, player, pos, state, entity);
			return false;
		}
		ItemStack stack = new ItemStack(state.getBlock().asItem());
		level.setBlock(pos, state.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
		level.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(player, state));
		level.playSound(null, pos, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8F, 1.1F);
		PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(level, player, pos, state, entity);
		if (!player.hasInfiniteMaterials() && !stack.isEmpty()) {
			player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
		}
		return true;
	}
}
