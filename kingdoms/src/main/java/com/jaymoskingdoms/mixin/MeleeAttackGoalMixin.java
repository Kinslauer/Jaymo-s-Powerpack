package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.bosses.Duellists;
import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.fight.tactics.ClosingLunge;
import com.jaymoskingdoms.fight.tactics.CreedTactics;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.MobShields;
import com.jaymoskingdoms.fight.tactics.NpcDodge;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.fight.tactics.ShieldSense;
import com.jaymoskingdoms.fight.tactics.Turns;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands a humanoid's melee attacks to {@link MobCombat} (Better Combat's weapon moves) when it fights that way; every
 * other mob, and every mob without Better Combat, keeps vanilla's attack. (0.7.105) First, a mob with a shield may hold
 * it up instead of striking ({@link MobShields}).
 * <p>
 * Fighting AI patch 3 ({@link Blows}): the game's blow, for a humanoid without Better Combat, comes at once just after a blow
 * taken on its shield (sh-counter), never sooner than its weapon's full charge, maybe from a jump's fall (ml-crit); it lands from
 * the game's own reach. After its blow it steps back toward its weapon's reach, never past where it can strike from (ml-reach;
 * every fighter the goal runs).
 * <p>
 * Fighting AI patch 7 (st-dodge): a bandit or assassin may roll out of the blow as it comes due ({@link NpcDodge#incoming}); the blow
 * rolled out of is spent ({@link NpcDodge#dodged}).
 */
@Mixin(MeleeAttackGoal.class)
abstract class MeleeAttackGoalMixin {
	@Shadow
	@Final
	protected PathfinderMob mob;

	@Shadow
	private int ticksUntilNextAttack;

	@Shadow
	protected abstract void resetAttackCooldown();

	/** A fighter waiting its turn in a fight among people ({@link Turns}) neither closes in nor strikes: Turns walks it round the ring. */
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$waitTurn(CallbackInfo ci) {
		if (Turns.waiting(this.mob)) {
			ci.cancel();
		}
	}

	@Inject(method = "checkAndPerformAttack", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$weaponMoves(LivingEntity target, CallbackInfo ci) {
		if (ShieldSense.staggered(this.mob) || CreedTactics.holdsBack(this.mob, target)) {
			ci.cancel();
			return;
		}
		// its foe eating, or with their back turned, and close: the guard comes down and the blow comes at once
		Duellists.punish(this.mob, target);
		// (0.7.105) a shield held up: no blow until it comes down (MobShields)
		if (MobShields.guard(this.mob, target)) {
			ci.cancel();
			return;
		}
		Duellists.engaged(this.mob);
		// a foe who stands off: now and then it leaps in at them
		if (ClosingLunge.consider(this.mob, target)) {
			ci.cancel();
			return;
		}
		if (MobCombat.ENABLED && !PowersCompat.armedFighter(this.mob) && MobCombat.handles(this.mob)) {
			MobCombat.attackTick(this.mob, target);
			ci.cancel();
			return;
		}
		// (sh-counter) a blow just taken on its shield: its own comes at once
		if (MobShields.countering(this.mob)) {
			this.ticksUntilNextAttack = 0;
		}
		// (a hard blow has put its next off: Powers' strokes, which don't ask Blows, wait for this)
		if (Blows.held(this.mob)) {
			this.ticksUntilNextAttack = Math.max(this.ticksUntilNextAttack, 1);
		}
		boolean armed = PowersCompat.armedFighter(this.mob);
		// (ml-crit) never sooner than a full charge, and a heavy weapon's blow may wait for the fall of a jump (one who fights
		// with Powers' strokes has their own pace, and no falling blow to jump for)
		if (this.ticksUntilNextAttack <= 0 && !armed && Blows.holds(this.mob, target)) {
			ci.cancel();
			return;
		}
		// (a person's stroke under way was read as it began; other armed mobs' as ever)
		boolean wasStriking = armed && com.jaymoskingdoms.BetterCombatBridge.nearby(this.mob) && PowersCompat.striking(this.mob);
		// (st-dodge) a bandit or assassin it swings at may read the blow coming and roll out of it
		if (!wasStriking && this.ticksUntilNextAttack <= NpcDodge.ROLL_LEAD && this.mob.isWithinMeleeAttackRange(target) && this.mob.getSensing().hasLineOfSight(target)) {
			NpcDodge.incoming(target, this.mob, this.ticksUntilNextAttack);
		}
		// the blow it rolled out of goes by, swung at the air, and is spent: the next waits its full recovery
		if (!wasStriking && this.ticksUntilNextAttack <= 0 && NpcDodge.dodged(target, this.mob)) {
			this.resetAttackCooldown();
			this.mob.swingForAttack(InteractionHand.MAIN_HAND);
			ci.cancel();
			return;
		}
		if (com.jaymoskingdoms.BetterCombatBridge.fight(this.mob, target, this.ticksUntilNextAttack <= 0)) {
			if (!wasStriking && PowersCompat.striking(this.mob)) {
				this.resetAttackCooldown();
			}
			ci.cancel();
		}
	}

	/** (ml-reach) After its own tick: just after a blow, stepping back to its weapon's reach. */
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskingdoms$spacing(CallbackInfo ci) {
		LivingEntity target = this.mob.getTarget();
		if (target != null) {
			Blows.space(this.mob, target);
		}
	}
}
