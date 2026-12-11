package com.jaymoskitchen.pw.mixin;

import com.jaymoskitchen.pw.combat.CritCue;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player's jumping crit on something living: the crit cue, and a heavy weapon's ring ({@link CritCue}). */
@Mixin(Player.class)
abstract class PlayerCritMixin {
	@Inject(method = "attackVisualEffects", at = @At("HEAD"))
	private void jaymoskitchen$critCue(Entity target, boolean criticalAttack, boolean sweepAttack, boolean fullStrengthAttack,
		boolean stabAttack, float magicBoost, CallbackInfo ci) {
		// (Vanilla+) a vanilla crit out of combat mode keeps vanilla's own look only
		if (criticalAttack && (Object) this instanceof ServerPlayer player && target instanceof LivingEntity victim
			&& com.jaymoskitchen.pw.combat.Fights.ours(player)) {
			CritCue.crit(player, victim);
		}
	}
}
