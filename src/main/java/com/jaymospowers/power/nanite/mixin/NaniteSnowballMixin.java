package com.jaymospowers.power.nanite.mixin;

import com.jaymospowers.power.nanite.form.ArrowRules;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.server.ChillServer;
import com.jaymospowers.power.nanite.wild.NaniteCold;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A nanite snow golem's snowballs freeze and slow what they hit (worked out as the hit is), and anyone's snowball freezes
 * nanites stiff for a moment (see wild.NaniteCold; a player's, form.ChillRules).
 */
@Mixin(Snowball.class)
public abstract class NaniteSnowballMixin {
	@Inject(method = "onHitEntity", at = @At("HEAD"))
	private void nanotech$freezingSnow(final EntityHitResult hit, final CallbackInfo ci) {
		final Snowball self = (Snowball) (Object) this;
		if (!self.level().isClientSide() && self.getOwner() instanceof SnowGolem golem && NaniteMobs.is(golem)
			&& hit.getEntity() instanceof LivingEntity target) {
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 50, 1), golem);
			target.setTicksFrozen(Math.min(target.getTicksFrozen() + 50, target.getTicksRequiredToFreeze() + 30));
		}
		if (self.level() instanceof ServerLevel level && hit.getEntity() instanceof Mob mob) {
			NaniteCold.chill(level, mob);
		} else if (hit.getEntity() instanceof ServerPlayer player && !ArrowRules.caught(player, self)) {
			ChillServer.chill(player, "a snowball");
		}
	}
}
