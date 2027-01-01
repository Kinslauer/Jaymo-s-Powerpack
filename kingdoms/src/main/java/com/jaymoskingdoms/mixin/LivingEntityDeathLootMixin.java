package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Echoes;
import com.jaymoskingdoms.MageSchools;
import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.player.gear.NamedGear;
import com.jaymoskingdoms.NpcPockets;
import com.jaymoskingdoms.Scraps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An NPC's belt and pockets drop as its gear does (NpcPockets#died), and any scrap it carried (Scraps#died): inside the
 * death's drops, so Jaymo's Kitchen's corpse gathers them onto the body's loot screen. As it dies its gear takes its name
 * (NamedGear#dying), and a killing is kept for the lantern (Echoes#dying).
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityDeathLootMixin {
	@Inject(method = "dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;dropEquipment(Lnet/minecraft/server/level/ServerLevel;)V"))
	private void jaymoskingdoms$pockets(ServerLevel level, DamageSource source, CallbackInfo ci) {
		NpcPockets.died(level, (LivingEntity) (Object) this);
		MobAmmo.died(level, (LivingEntity) (Object) this);
		// (Andy's pick B2: one in three of the dead carries a scrap of the people they had)
		Scraps.died(level, (LivingEntity) (Object) this, source);
	}

	/** (Andy, 2026-12-06) What a school's spell called up (the Spectral Steed, the Spectral Hounds) leaves nothing and no experience when it dies. */
	@Inject(method = "dropAllDeathLoot(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)V", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$summonedLeavesNothing(ServerLevel level, DamageSource source, CallbackInfo ci) {
		if (((LivingEntity) (Object) this).entityTags().contains(MageSchools.SUMMONED_TAG)) {
			ci.cancel();
		}
	}

	/** (Andy's pick B3) Before anything comes off the dead (Jaymo's Kitchen copies what a body keeps on), their gear carries their name. */
	@Inject(method = "die", at = @At("HEAD"))
	private void jaymoskingdoms$named(DamageSource source, CallbackInfo ci) {
		NamedGear.dying((LivingEntity) (Object) this);
		// (Andy's pick B1) a person's killing is kept where it happened, by the figures as they stood
		Echoes.dying((LivingEntity) (Object) this, source);
	}
}
