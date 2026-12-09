package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.look.Dust;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A body made of nanites running (in a form or suited up; as yourself you kick up the game's own dust): instead of the game's big flat specks of dirt, a grain or two of the real ground (in
 * the colors you see on top of it) kicked up behind each step.
 */
@Mixin(Entity.class)
public abstract class SprintDustMixin {
	@Inject(method = "spawnSprintParticle", at = @At("HEAD"), cancellable = true)
	private void nanotech$naniteDust(final CallbackInfo ci) {
		final Entity self = (Entity) (Object) this;
		if (!(self instanceof Player player) || !self.level().isClientSide() || !NanoSettings.enabled || !NanoLook.drawsCubes(player)) {
			return;
		}
		final com.jaymospowers.power.nanite.form.NanoState nano = com.jaymospowers.power.nanite.form.NanoAttachments.get(player);
		if (nano.form() == com.jaymospowers.power.nanite.form.NanoForm.HUMAN && !nano.suited()) {
			return; // running as yourself, in your real skin: the game's own dust (nothing to give you away)
		}
		ci.cancel();
		final BlockPos ground = self.getOnPosLegacy();
		final Vec3 motion = self.getDeltaMovement();
		Dust.kick(ground, self.getX(), self.getZ(), self.getBbWidth(), (float) (-motion.x * 5.0), 1.8F, (float) (-motion.z * 5.0),
			self.tickCount % 2 == 0 ? 2 : 1);
	}
}
