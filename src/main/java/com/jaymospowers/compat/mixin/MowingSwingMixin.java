package com.jaymospowers.compat.mixin;

import com.jaymospowers.combat.Mowing;
import com.jaymospowers.moving.PetSafe;
import java.util.HashSet;
import java.util.Set;
import net.bettercombat.api.AttackHand;
import net.bettercombat.api.WeaponAttributes;
import net.bettercombat.logic.TargetHelper;
import net.bettercombat.network.Packets;
import net.bettercombat.network.ServerNetwork;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A player's scythe swing ({@link Mowing}): Better Combat's attack request lists every foe the swing's arc caught before
 * any blow lands. The foes it will really strike (alive, ones Better Combat lets it hit, not the player's own pets or
 * mount) are counted, the blows are dealt, and the swing is put away. This is the body of
 * {@code ServerNetwork.handleAttackRequest} that runs on the server thread (a lambda in Better Combat 3.2.2).
 */
@Mixin(value = ServerNetwork.class, remap = false)
abstract class MowingSwingMixin {
	@Inject(method = "lambda$handleAttackRequest$2", at = @At("HEAD"))
	private static void jaymospowers$count(ServerPlayer player, WeaponAttributes attributes, WeaponAttributes.Attack attack, AttackHand hand,
		ServerLevel level, Packets.C2S_AttackRequest request, boolean dual, ServerGamePacketListenerImpl handler, boolean useVanilla, CallbackInfo ci) {
		if (attributes == null || attack == null || !Mowing.CATEGORY.equalsIgnoreCase(attributes.category())) {
			Mowing.end(player);
			return;
		}
		Set<Integer> caught = new HashSet<>();
		Entity vehicle = player.getVehicle();
		for (int id : request.entityIds()) {
			Entity e = level.getEntity(id);
			if (!(e instanceof LivingEntity living) || !living.isAlive() || e == vehicle || PetSafe.spared(player, e)) {
				continue;
			}
			if (TargetHelper.isHitAllowed(id == request.cursorTarget(), TargetHelper.getRelation(player, e))) {
				caught.add(id);
			}
		}
		Mowing.begin(player, caught, attack.angle(), attack.animation());
	}

	@Inject(method = "lambda$handleAttackRequest$2", at = @At("RETURN"))
	private static void jaymospowers$dealt(ServerPlayer player, WeaponAttributes attributes, WeaponAttributes.Attack attack, AttackHand hand,
		ServerLevel level, Packets.C2S_AttackRequest request, boolean dual, ServerGamePacketListenerImpl handler, boolean useVanilla, CallbackInfo ci) {
		Mowing.end(player);
	}
}
