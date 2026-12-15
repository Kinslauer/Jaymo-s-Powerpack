package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.forms.FriendlyBouts;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.Memories;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy (2026-12-15), sparring with the guard Ranbir: "all his friends jumped in when it was supposed to be a friendly spar".
 * MCA's {@code hurtServer} counts every blow a villager takes from anyone who isn't a monster as an attack on the village:
 * it adds to the striker's small bounty and every villager within 32 blocks hears of it, its guards warning them ("I'm
 * warning you, don't attack our people!") and then setting on them once the warnings run out. It takes hearts for the blow
 * and has the one struck say "I'm hit!" too. A blow between the two in a friendly bout ({@link FriendlyBouts}: a training
 * spar, a drill, an honour duel, a Valor teacher's spar) does none of that: MCA is told the striker is a friend, which
 * skips the bounty and the bystanders, no hearts are taken, and nothing is said.
 */
@Mixin(VillagerEntityMCA.class)
abstract class McaSparHushMixin {
	@WrapOperation(method = "hurtServer", at = @At(value = "INVOKE",
		target = "Lnet/conczin/mca/entity/VillagerEntityMCA;isFriend(Lnet/minecraft/world/entity/EntityType;)Z"))
	private boolean jaymoskingdoms$sparNoBounty(VillagerEntityMCA self, EntityType<?> type, Operation<Boolean> original,
		@Local(argsOnly = true) DamageSource source) {
		return FriendlyBouts.between(self, source.getEntity()) || original.call(self, type);
	}

	@WrapOperation(method = "hurtServer", at = @At(value = "INVOKE", target = "Lnet/conczin/mca/entity/ai/Memories;modHearts(I)V"))
	private void jaymoskingdoms$sparKeepsHearts(Memories memories, int by, Operation<Void> original, @Local(argsOnly = true) DamageSource source) {
		if (!FriendlyBouts.between((VillagerEntityMCA)(Object)this, source.getEntity())) {
			original.call(memories, by);
		}
	}

	@WrapOperation(method = "hurtServer", at = @At(value = "INVOKE",
		target = "Lnet/conczin/mca/entity/VillagerEntityMCA;sendChatMessage(Lnet/minecraft/world/entity/player/Player;Ljava/lang/String;[Ljava/lang/Object;)V"))
	private void jaymoskingdoms$sparQuiet(VillagerEntityMCA self, Player player, String key, Object[] args, Operation<Void> original) {
		if (!FriendlyBouts.between(self, player)) {
			original.call(self, player, key, args);
		}
	}
}
