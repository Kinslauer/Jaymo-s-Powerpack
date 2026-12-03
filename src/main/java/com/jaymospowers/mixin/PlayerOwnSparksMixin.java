package com.jaymospowers.mixin;

import com.jaymospowers.combat.OwnSparks;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

/**
 * A player's swing is worked out as their own blow ({@link OwnSparks}): its sweep isn't shown to them. Its crit stars
 * are {@code ServerPlayerOwnSparksMixin}'s.
 */
@Mixin(Player.class)
abstract class PlayerOwnSparksMixin {
	@WrapMethod(method = "attack")
	private void jaymospowers$ownSparks(Entity target, Operation<Void> original) {
		if ((Object) this instanceof ServerPlayer player) {
			OwnSparks.as(player, () -> original.call(target));
		} else {
			original.call(target);
		}
	}
}
