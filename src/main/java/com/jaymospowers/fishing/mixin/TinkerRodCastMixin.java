package com.jaymospowers.fishing.mixin;

import com.jaymospowers.fishing.FishCast;
import com.jaymospowers.fishing.HookBait;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import slimeknights.tconstruct.library.TinkerData;
import slimeknights.tconstruct.library.modifiers.ModifierEntry;
import slimeknights.tconstruct.library.modifiers.hook.interaction.GeneralInteractionModifierHook;
import slimeknights.tconstruct.library.modifiers.hook.interaction.InteractionSource;
import slimeknights.tconstruct.library.tools.stack.ToolStackView;
import slimeknights.tconstruct.tools.modules.interaction.FishingModule;

/**
 * Tinkers' fishing rod casts as every other rod here does: holding use draws it back, letting go throws, farther the longer
 * it was held; sneak + use turns the drag ({@link FishCast}). Only for the rod itself used with the use key: a cast from
 * another tool, from the attack key or from armour is thrown at once, as Tinkers' does.
 */
@Mixin(FishingModule.class)
abstract class TinkerRodCastMixin implements GeneralInteractionModifierHook {
	@WrapMethod(method = "onToolUse")
	private InteractionResult jaymospowers$chargeCast(ToolStackView tool, ModifierEntry modifier, Player player, InteractionHand hand,
		InteractionSource source, Operation<InteractionResult> cast) {
		if (source != InteractionSource.RIGHT_CLICK || tool.isBroken() || !HookBait.isRod(player.getItemInHand(hand))) {
			return cast.call(tool, modifier, player, hand, source);
		}
		// The tool asks its active modifier how long it can be used, so that has to be set before the use starts.
		tool.set(TinkerData.ACTIVE_MODIFIER, modifier.id());
		InteractionResult charging = FishCast.use(player.level(), player, hand);
		if (!player.isUsingItem()) {
			tool.remove(TinkerData.ACTIVE_MODIFIER);
		}
		return charging != null ? charging : cast.call(tool, modifier, player, hand, source);
	}

	@Override
	public int getUseDuration(ToolStackView tool, ModifierEntry modifier) {
		return FishCast.USE_TICKS;
	}

	@Override
	public void onStoppedUsing(ToolStackView tool, ModifierEntry modifier, LivingEntity entity, int timeLeft) {
		if (!(entity instanceof Player player)) {
			return;
		}
		InteractionHand hand = entity.getUsedItemHand();
		FishCast.release(entity.getItemInHand(hand), entity.level(), entity, timeLeft,
			() -> this.onToolUse(tool, modifier, player, hand, InteractionSource.RIGHT_CLICK));
	}
}
