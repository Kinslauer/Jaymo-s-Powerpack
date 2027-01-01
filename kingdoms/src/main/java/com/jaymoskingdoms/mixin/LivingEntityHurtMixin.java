package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.Careers;
import com.jaymoskingdoms.player.skills.ClassPerks;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.Flaws;
import com.jaymoskingdoms.Groups;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.fight.stealth.HiddenBlade;
import com.jaymoskingdoms.fight.stealth.Senses;
import com.jaymoskingdoms.monsters.VillagerHunters;
import com.jaymoskingdoms.Valor;
import com.jaymoskingdoms.ValorFolk;
import com.jaymoskingdoms.fight.combat.Will;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * (0.6.0) What a class's weapons do to whatever they hit ({@link ClassPerks#dealt}): an Archer's arrows hit harder. (0.6.5) Then
 * the Combat Arts' Momentum ({@link CombatArts#dealt}). (0.7.106) Then the heritages' own
 * ({@link Heritage#dealt}): a Dragonblood's fire halved, a Dawnborn against the undead. (0.7.102) Last, the hidden blade:
 * it jams in unskilled hands, and stabs a Crippled foe for ten times the blow ({@link HiddenBlade#dealt}).
 * (0.7.111) And if it left the blow alone, a sneak attack on a monster that doesn't know you're there ({@link Senses#dealt}).
 * (0.7.184) Then a player's group ({@link Groups#dealt}): a groupmate's blow lands at a quarter.
 * (0.7.217) Last, a monster's blow on a villager lands softer, and a golem's kills a creeper ({@link VillagerHunters#dealt}).
 * (0.7.640) First of all, a wooden skewer into a vampire bites like a stake ({@link com.jaymoskingdoms.night.vampires.Vampires#staked}),
 * then a mob vampire's torch, burning-arrow and silver weaknesses ({@link com.jaymoskingdoms.night.vampires.Vampires#weakness}).
 * Before all of it, fifth edition's upper hand and bad footing ({@link com.jaymoskingdoms.fight.combat.UpperHand}) and a moving body's
 * save against blasts ({@link com.jaymoskingdoms.fight.combat.Saves#dealt}). Then a held or sleeping body's crit ({@link com.jaymoskingdoms.fight.combat.HeldFast}),
 * a reckless blow, a Thief's sneak attack, a poisoned blade, and a foe caught unawares freezing ({@link com.jaymoskingdoms.fight.combat.Surprise}).
 * (Class trees) After the class perks, the class trees' own ({@link com.jaymoskingdoms.player.skills.TreePerks#dealt}).
 * First of all, lightning on a shocked body bites deeper ({@link com.jaymoskingdoms.storm.StormShock#dealt}).
 * Last of all, an awakened stranger's harm on a player, held down by the player's tier ({@link com.jaymoskingdoms.AwakenedStrangers#dealt}),
 * and then a training partner's share ({@link com.jaymoskingdoms.player.training.TrainingPartners#dealt}).
 */
@Mixin(LivingEntity.class)
abstract class LivingEntityHurtMixin {
	@ModifyVariable(method = "hurtServer", at = @At("HEAD"), argsOnly = true)
	private float jaymoskingdoms$classDamage(float amount, ServerLevel level, DamageSource source) {
		LivingEntity self = (LivingEntity) (Object) this;
		// (0.7.220) and a Master Hunter's on beasts
		// (the folded Awakening arts come first of this chain's own, so every cap after them still holds: fire on a Greenwarden, the Sun's
		// holders by the sun's height, a keeper's soul tier and brand)
		float dealt = com.jaymoskingdoms.SoulArts.dealt(self, source, com.jaymoskingdoms.SunArts.dealt(self, source, com.jaymoskingdoms.GreenArts.dealt(self, source, com.jaymoskingdoms.HushWard.dealt(self, source, com.jaymoskingdoms.world.hunters.HunterPack.dealt(self, source, Careers.dealt(self, source, Flaws.dealt(self, source, com.jaymoskingdoms.player.faith.Blessings.dealt(self, source, Heritage.dealt(self, source, com.jaymoskingdoms.Gravitas.dealt(self, source, Valor.dealt(self, source, Will.dealt(self, source, CombatArts.dealt(self, source, com.jaymoskingdoms.player.skills.BruteRage.dealt(self, source, com.jaymoskingdoms.player.skills.TreePerks.dealt(self, source, ClassPerks.dealt(self, source, com.jaymoskingdoms.night.vampires.Vampires.weakness(self, source, com.jaymoskingdoms.night.vampires.Vampires.staked(self, source, com.jaymoskingdoms.Concentration.dealt(self, source, com.jaymoskingdoms.fight.combat.Saves.dealt(self, source, com.jaymoskingdoms.fight.combat.Surprise.dealt(self, source, com.jaymoskingdoms.fight.combat.Poisons.dealt(self, source, com.jaymoskingdoms.player.skills.ThiefSneak.dealt(self, source, com.jaymoskingdoms.fight.combat.RecklessBlows.dealt(self, source, com.jaymoskingdoms.fight.combat.HeldFast.dealt(self, source, com.jaymoskingdoms.fight.combat.UpperHand.dealt(self, source, com.jaymoskingdoms.fight.combat.UnderWater.dealt(self, source, com.jaymoskingdoms.fight.combat.DamageKinds.dealt(self, source, com.jaymoskingdoms.night.vampires.BloodPage.dealt(self, source, com.jaymoskingdoms.storm.StormShock.dealt(self, source, amount))))))))))))))))))))))))))))));
		// (and the Ashborne Watch's seal, worn by the one they travel with, eases what a villager takes: GuildSeals)
		float stabbed = com.jaymoskingdoms.GuildSeals.taken(self, source, com.jaymoskingdoms.Feasting.taken(self, source, com.jaymoskingdoms.player.gear.FoundQuality.dealt(self, source, com.jaymoskingdoms.player.gear.GearDemands.dealt(self, source, HiddenBlade.dealt(self, source, dealt)))));
		// (0.7.184) and a groupmate's blow cut down, anyone else's eased by groupmates near
		// (0.7.361) Valor's: Reinforcement, Armament, King's coating, after Will's; last, a spar stops short of harm
		// (0.7.431) last, a tribe's captain takes it as his traits have it (Captains)
		// (0.7.433) a tribe's king, while his captains stand (SwornCaptains)
		// (0.7.492) last, a kneeling boss takes a riposte (BossPosture)
		// (and Watched, the gaze built from hiding, spends itself on the blow: RogueGambits)
		// (pawn picks) a companion who knows the kind hits it harder (FoeLore); (last of all, a feat's say and a path's)
		// (and the Reaper: the dead near by, its wings, its shroud)
		// (and an awakened stranger's on a player, held down by the player's tier: AwakenedStrangers)
		// (and the Cordon's Arbiter, as one of the Cordon's people, learns the harm it takes: CordonMen; the Unlit's Hierophant too: Unlit)
		// (and last of all, a training partner's blow, and one on them: TrainingPartners; chainmail cuts shark bites: BloodScent)
		return com.jaymoskingdoms.seas.BloodScent.biteDamage(self, source, com.jaymoskingdoms.player.training.TrainingPartners.dealt(self, source, com.jaymoskingdoms.night.undead.Unlit.taken(self, source, com.jaymoskingdoms.player.faith.CordonMen.taken(self, source, com.jaymoskingdoms.fight.tactics.MobBlocks.dealt(self, source, com.jaymoskingdoms.AwakenedStrangers.dealt(self, source, com.jaymoskingdoms.night.undead.Reaper.dealt(self, source, com.jaymoskingdoms.player.skills.Paths.dealt(self, source, com.jaymoskingdoms.player.skills.Feats.dealt(self, source, com.jaymoskingdoms.CampSuppers.dealt(self, source, com.jaymoskingdoms.fight.tactics.FoeLore.dealt(self, source, com.jaymoskingdoms.SettlerKit.dealt(self, source, com.jaymoskingdoms.player.skills.RogueGambits.dealt(self, source, com.jaymoskingdoms.bosses.BossPosture.dealt(self, source, com.jaymoskingdoms.SwornCaptains.guarded(self, source, com.jaymoskingdoms.Captains.dealt(self, source, ValorFolk.spar(self, source, VillagerHunters.dealt(self, source, Groups.dealt(self, source, stabbed != dealt ? stabbed : Senses.dealt(self, source, dealt))))))))))))))))))));
	}
}
