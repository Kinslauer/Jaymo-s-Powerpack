package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoTools;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Where tools have to be earned, a block dug with the nano hand counts as dug with the tool it copied (see
 * NanoTools.carriedTool): that tool's Fortune or Silk Touch decide the drops, and the tool takes the wear.
 */
@Mixin(ServerPlayerGameMode.class)
public abstract class BlockBreakMixin {
	@Shadow
	@Final
	protected ServerPlayer player;

	/** The copied tool wears down (one use, as if it had been in your hand). */
	@WrapOperation(
		method = "destroyBlock",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;mineBlock(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;)V")
	)
	private void nanotech$toolWear(final ItemStack held, final Level level, final BlockState state, final BlockPos pos, final Player owner,
		final Operation<Void> original) {
		final ItemStack tool = this.nanotech$copied(held, state);
		if (tool != null && com.jaymospowers.power.nanite.form.SuitEnchants.spares(this.player, this.player.getRandom(), tool)) {
			return; // the suit's Unbreaking spared it this time
		}
		final boolean inside = tool != null && com.jaymospowers.power.nanite.form.Inside.of(this.player).holds(tool);
		original.call(tool != null ? tool : held, level, state, pos, owner);
		if (inside) {
			com.jaymospowers.power.nanite.server.InsideServer.touched(this.player); // (worn inside your nanites: saved and sent)
		}
	}

	/** The drops are worked out with the copied tool (enchantments and all), and the suit's hand enchantments. */
	@WrapOperation(
		method = "destroyBlock",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/Block;playerDestroy(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/item/ItemStack;)V")
	)
	private void nanotech$toolDrops(final Block block, final ServerLevel level, final ServerPlayer owner, final BlockPos pos, final BlockState state,
		final @Nullable BlockEntity blockEntity, final ItemStack destroyedWith, final Operation<Void> original) {
		final ItemStack tool = this.nanotech$copied(destroyedWith, state);
		// the suit's hand enchantments on top (Fortune, Silk Touch): on the copied tool, or on the nanites' own
		if (destroyedWith.isEmpty() && this.player.getMainHandItem().isEmpty() && NanoTools.active(this.player)
			&& !com.jaymospowers.power.nanite.form.SuitEnchants.active(this.player, com.jaymospowers.power.nanite.form.SuitEnchants.Part.HANDS).isEmpty()) {
			original.call(block, level, owner, pos, state, blockEntity, com.jaymospowers.power.nanite.form.SuitEnchants.onHand(this.player, tool));
			return;
		}
		original.call(block, level, owner, pos, state, blockEntity, tool != null ? tool.copy() : destroyedWith);
	}

	/**
	 * What a block dug with the nano tool drops goes straight into your inventory, your other arm grabbing it (see
	 * DropGrab): its own drops, the Seed Nanites in it (they drop out as it breaks), and whatever comes off with it.
	 */
	@Inject(method = "destroyBlock", at = @At("HEAD"))
	private void nanotech$catchDrops(final BlockPos pos, final CallbackInfoReturnable<Boolean> cir) {
		com.jaymospowers.power.nanite.server.DropGrab.begin(this.player, pos);
	}

	@Inject(method = "destroyBlock", at = @At("RETURN"))
	private void nanotech$caughtDrops(final BlockPos pos, final CallbackInfoReturnable<Boolean> cir) {
		com.jaymospowers.power.nanite.server.DropGrab.end();
	}

	/** The tool the nano hand copied for this block, or null (something in hand, powers free, or no tool better than stone). */
	@Unique
	private @Nullable ItemStack nanotech$copied(final ItemStack held, final BlockState state) {
		if (!held.isEmpty() || !(this.player.level() instanceof ServerLevel) || !EnergyRules.fair(this.player)
			|| !this.player.getMainHandItem().isEmpty() || !NanoTools.active(this.player)) {
			return null;
		}
		final ItemStack tool = NanoTools.carriedTool(this.player, state);
		return tool.isEmpty() ? null : tool;
	}
}
