package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.pickup.Belongings;
import com.jaymospowers.power.nanite.pickup.PickupFilter;
import com.jaymospowers.power.nanite.server.JunkServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Junk picked up with a full stack of it already carried is eaten instead (see JunkServer), and, with "walking over it
 * leaves it" switched on in the pickup screen, what you've told your nanites to leave alone stays on the ground as you walk
 * over it. And two piles that become one stay whoever's either was (see Belongings).
 */
@Mixin(ItemEntity.class)
public abstract class NanitePickupMixin {
	@Inject(method = "playerTouch", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$pickup(final Player player, final CallbackInfo ci) {
		if (!(player instanceof ServerPlayer toucher) || !NanoAttachments.get(toucher).feature(NanoFeatures.MASTER)) {
			return;
		}
		final ItemEntity self = (ItemEntity) (Object) this;
		final PickupFilter filter = PickupFilter.of(toucher);
		if (filter.walkLeaves() && filter.leaves(self.getItem().getItem()) || JunkServer.eat(self, toucher)) {
			ci.cancel();
		}
	}

	@Inject(method = "merge(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/world/item/ItemStack;)V",
		at = @At("HEAD"))
	private static void jaymospowers$merged(final ItemEntity into, final ItemStack intoStack, final ItemEntity gone, final ItemStack goneStack, final CallbackInfo ci) {
		Belongings.merged(into, gone);
	}
}
