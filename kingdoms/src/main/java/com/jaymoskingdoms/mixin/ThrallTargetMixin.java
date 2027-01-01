package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.night.vampires.NightbornBlood;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.night.undead.Thralls;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * (0.5.37) A necromancer's thralls never take their own side for a foe, nor their side's folk them ({@link Thralls#refuses}).
 * Every mob's targeting (goals, brains, {@code setTarget}) asks {@code canAttack}. (0.7.88) Nor do the dead risen under a
 * Blood Moon go for a Nightborn vampire ({@link NightbornBlood#spares}). (0.7.186) Nor does a kindhearted or devout mob
 * go for someone who's down ({@link Temperaments#spares}). (0.7.535) Nor does one of The Truth's folk go for the unarmed
 * and innocent ({@link com.jaymoskingdoms.player.faith.Commandments#spares}). Nor anyone at someone hidden inside their werewolf
 * ({@link com.jaymoskingdoms.night.werewolves.Lycans#hidden}). (0.7.584) Nor a captor at a captive keeping their place
 * ({@link com.jaymoskingdoms.CaptiveConduct#spares}). Nor a villager, guard, golem or captor at a downed player
 * ({@link Downed#holdsFire}). Nor a band at someone who paid its tongue-speaker's toll, or is hearing it out
 * ({@link com.jaymoskingdoms.fight.tactics.Parleys#spares}). Nor a masterless bandit's men their leader, or each other
 * ({@link com.jaymoskingdoms.Masterless#sameBand}). Nor an illager at someone it is hearing out or keeping a truce with
 * ({@link com.jaymoskingdoms.IllagerTalk#spares}). Nor the dead at one who wears the Reaper's shroud ({@link com.jaymoskingdoms.night.undead.Reaper#spares}).
 * Nor a siege's side at one it leaves be ({@link com.jaymoskingdoms.Sieges#spares}), anyone at one standing under a white
 * flag ({@link com.jaymoskingdoms.WhiteFlags#spares}), nor a realm's guards at one passing in its colours
 * ({@link com.jaymoskingdoms.Colours#spares}).
 * Nor one a Redeemer spared at that Redeemer, nor a studied beast at a Druid who speaks its tongue
 * ({@link com.jaymoskingdoms.player.skills.FaithExtras#spares}).
 * Nor anyone at a Druid small enough to ride a bigger creature unnoticed ({@link com.jaymoskingdoms.SizeArts#unnoticed}).
 * Nor anyone hogtied or grabbed on a lasso ({@link com.jaymoskingdoms.forms.Lasso#pinned}) at anybody.
 * Nor anyone under a tavern's roof at one of the adventurers there, or they at anyone ({@link com.jaymoskingdoms.Adventurers#spares}).
 * Nor a Mohknee camp and the pillager band living with it at each other ({@link com.jaymoskingdoms.MohkneeBands#spares}).
 * Nor a raid's raiders and a Night Bleeder villager who came with it at each other ({@link com.jaymoskingdoms.night.vampires.NpcVampires#raidSpares}).
 * Nor one dozing at a camp's post, at anyone, till it wakes ({@link com.jaymoskingdoms.CampPosts#dozing}), nor (Andy,
 * 2026-12-18) one asleep at a camp's night, till it's up ({@link com.jaymoskingdoms.CampNights#asleep}). Nor a hedge witch
 * who took one in, a troll owed its toll, or a wakeup's sleeper ({@link com.jaymoskingdoms.Wakeups#spares}). Nor the
 * Unlit and their thralls at each other, the downed, a captive or one they let pass ({@link com.jaymoskingdoms.night.undead.Unlit#spares}).
 * Nor one let live at the player who spared them, for a day ({@link com.jaymoskingdoms.SparedMemory#spares}).
 * Nor a monster the Gatekeeper has turned at anyone but his foe ({@link com.jaymoskingdoms.starlight.boss.GatekeeperSpells#spares}).
 */
@Mixin(LivingEntity.class)
public abstract class ThrallTargetMixin {
	@Inject(method = "canAttack(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$spareOwnSide(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
		if (Thralls.refuses((LivingEntity)(Object)this, target) || NightbornBlood.spares((LivingEntity)(Object)this, target)
			|| (Object)this instanceof Mob mob && Downed.isDowned(target) && Temperaments.spares(mob, target)
			|| Downed.holdsFire((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.player.faith.Commandments.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.night.werewolves.Lycans.hidden(target)
			|| com.jaymoskingdoms.HindsMen.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.CaptiveConduct.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.Loans.sameBand((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.fight.tactics.Parleys.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.Masterless.sameBand((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.IllagerTalk.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.IllagerBlood.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.night.undead.Reaper.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.Sieges.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.WhiteFlags.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.Colours.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.player.skills.FaithExtras.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.SizeArts.unnoticed((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.McaCompat.LOADED && com.jaymoskingdoms.Adventurers.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.MohkneeBands.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.night.vampires.NpcVampires.raidSpares((LivingEntity)(Object)this, target)
			|| (Object)this instanceof Mob fleeing && com.jaymoskingdoms.fight.combat.Dread.frightened(fleeing) && !com.jaymoskingdoms.FightToSafety.turned(fleeing)
			|| com.jaymoskingdoms.forms.Lasso.pinned((LivingEntity)(Object)this)
			|| com.jaymoskingdoms.CampPosts.dozing((LivingEntity)(Object)this)
			|| com.jaymoskingdoms.CampNights.asleep((LivingEntity)(Object)this)
			|| com.jaymoskingdoms.Staging.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.Wakeups.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.SparedMemory.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.starlight.boss.GatekeeperSpells.spares((LivingEntity)(Object)this, target)
			|| com.jaymoskingdoms.night.undead.Unlit.spares((LivingEntity)(Object)this, target)) {
			cir.setReturnValue(false);
		}
	}
}
