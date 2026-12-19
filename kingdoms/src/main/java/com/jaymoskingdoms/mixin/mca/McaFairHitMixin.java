package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.SelfDefence;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy (2026-12-19), fireballed by the Hollow Salih in Ardenstead: he hit back, and the guards Davorka, Marin and Asim
 * warned him ("That's enough!", "You have been warned!") and then cut him down. MCA's {@code hurtServer} counts every blow
 * from someone who isn't a monster as an attack on the village: the striker's small bounty goes up, and every villager
 * within 32 blocks hears of it, its guards warning and then setting on them. A blow at one who had it coming
 * ({@link SelfDefence#why}: self-defence, a Hollow or other outlaw, a vampire shown, a werewolf turned) is none of that:
 * MCA is told the striker is a friend, which skips the bounty and the bystanders (as {@code McaSparHushMixin} does for a
 * friendly bout). Its guards still go for a fair-game foe through their own sensor ({@code McaGuardFoesMixin}).
 * <p>
 * A guard or soldier on you for the law's sake isn't counted here: fight one back, and the rest still come.
 */
@Mixin(VillagerEntityMCA.class)
abstract class McaFairHitMixin {
	@WrapOperation(method = "hurtServer", at = @At(value = "INVOKE",
		target = "Lnet/conczin/mca/entity/VillagerEntityMCA;isFriend(Lnet/minecraft/world/entity/EntityType;)Z"))
	private boolean jaymoskingdoms$fairHitNoBounty(VillagerEntityMCA self, EntityType<?> type, Operation<Boolean> original,
		@Local(argsOnly = true) DamageSource source) {
		return SelfDefence.mcaSpares(self, source.getEntity()) || original.call(self, type);
	}
}
