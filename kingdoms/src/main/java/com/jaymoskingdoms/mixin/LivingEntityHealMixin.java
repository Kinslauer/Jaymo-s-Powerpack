package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Necromancy;
import com.jaymoskingdoms.player.faith.Turning;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * (0.7.231) A death blight ({@link Necromancy#blighted}): no healing reaches the body (food, potions, regeneration) till it
 * wears off. Nor a hungry ship's hand's ({@code Provisions}) till she has food again.
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityHealMixin {
	/** (0.7.513) The Hearthkeeper's trial and scar: a player heals slower (food, potions; Powers' part heals read it in healPart). */
	@ModifyVariable(method = "heal", at = @At("HEAD"), argsOnly = true)
	private float jaymoskingdoms$turnedHeal(float amount) {
		return (Object)this instanceof Player p && !p.level().isClientSide() ? amount * (1.0F - Turning.healing(p)) : amount;
	}

	/** (Hunter's Road 3) Grave rot, from a heavy bone-burrower's bite: wounds mend slowly while it lasts. */
	@ModifyVariable(method = "heal", at = @At("HEAD"), argsOnly = true)
	private float jaymoskingdoms$rottingHeal(float amount) {
		LivingEntity self = (LivingEntity) (Object) this;
		return !self.level().isClientSide() && com.jaymoskingdoms.monsters.corpse.CorpseEaters.rotting(self)
			? amount * (1.0F - com.jaymoskingdoms.monsters.corpse.CorpseEaters.ROT_HEAL_LOST) : amount;
	}

	/** The Sanguine coat, worn whole: healing counts for more (FrontierPerks). */
	@ModifyVariable(method = "heal", at = @At("HEAD"), argsOnly = true)
	private float jaymoskingdoms$sanguineHeal(float amount) {
		LivingEntity self = (LivingEntity) (Object) this;
		return self.level().isClientSide() ? amount : com.jaymoskingdoms.FrontierPerks.healing(self, amount);
	}

	@Inject(method = "heal", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$blighted(float amount, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		// (and a ship's hand gone hungry, her provisions run out: Provisions)
		if (!self.level().isClientSide() && (Necromancy.blighted(self) || com.jaymoskingdoms.night.vampires.BloodShards.unhealing(self) || self.entityTags().contains(com.jaymoskingdoms.Provisions.STARVING))) {
			ci.cancel();
		}
	}
}
