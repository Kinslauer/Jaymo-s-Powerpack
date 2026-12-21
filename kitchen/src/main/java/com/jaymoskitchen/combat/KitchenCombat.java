package com.jaymoskitchen.combat;

import com.jaymoskitchen.freerun.KitchenFreerun;

/**
 * Jaymo's Powers' combat, carried into Kitchen for players without Powers (Andy's Vanilla+ picks, 2026-12-10): lock-ons,
 * guards and parries, clashes, bashes, kicks and shoves, grapples, staggers and posture, hit reactions, hit-stop and the
 * shakes, the mobs' tells and moves, and Kitchen's own combat mode and strings ({@code CombatMode}, in place of Combo
 * Clash) with Fiery Combat's swings. Left out: everything that needs a power, Kingdoms or Powers' wounds, and stamina
 * (moves are free). The code lives in {@code com.jaymoskitchen.pw}, laid out as Powers' own. With Powers installed all
 * of it stays off and Powers' own runs ({@link KitchenFreerun#enabled}; the mixins too).
 */
public final class KitchenCombat {
	/** Classes whose static attachment types must exist before the first world loads (so saved ones are read back). */
	private static final String[] HOLDERS = {
		"armory.Lodged", "combat.Armed", "combat.Bash", "combat.BeastMoments", "combat.BladeStyle", "combat.CombatMode", "combat.CombatStance",
		"combat.FieryCombat", "combat.Flourish", "combat.Grip", "combat.Grounded", "combat.Guard", "combat.GuardStances", "combat.GuardSets",
		"combat.HeavyHold", "combat.HitStreak", "combat.PassiveBlocks", "combat.Poise", "combat.ReflexBlock", "combat.Seize",
		"combat.Stagger", "combat.StringPicks", "combat.Tempo", "combat.Vulnerable", "core.Dismember", "core.LockOn", "mortal.AirCombo",
		"power.darktide.DarktideStatus",
	};

	private KitchenCombat() {
	}

	public static void init() {
		if (!KitchenFreerun.enabled()) {
			return;
		}
		// in Powers' own order
		com.jaymoskitchen.pw.core.Wrestle.init();
		com.jaymoskitchen.pw.core.LockOn.init();
		com.jaymoskitchen.pw.combat.LockedSwings.init();
		com.jaymoskitchen.pw.combat.Guard.init();
		com.jaymoskitchen.pw.combat.Grip.init();
		com.jaymoskitchen.pw.combat.StringPicks.init();
		com.jaymoskitchen.pw.combat.StringStances.init();
		com.jaymoskitchen.pw.combat.Vent.init();
		com.jaymoskitchen.pw.combat.HyperArmor.init();
		com.jaymoskitchen.pw.combat.WallBang.init();
		com.jaymoskitchen.pw.combat.GroundStab.init();
		com.jaymoskitchen.pw.combat.Chamber.init();
		// (Hellish Quart picks) the step blows, the feint step and the close blows inside arm's length
		com.jaymoskitchen.pw.combat.StepBlows.init();
		com.jaymoskitchen.pw.combat.CloseBlows.init();
		com.jaymoskitchen.pw.combat.QuartCuts.init();
		com.jaymoskitchen.pw.combat.Manners.init();
		com.jaymoskitchen.pw.combat.GuardKey.init();
		com.jaymoskitchen.pw.combat.BareGuard.init();
		com.jaymoskitchen.pw.combat.CombatAttrs.init();
		com.jaymoskitchen.pw.combat.CritCue.init();
		com.jaymoskitchen.pw.combat.ShieldBang.init();
		com.jaymoskitchen.pw.combat.Shove.init();
		com.jaymoskitchen.pw.combat.Bash.init();
		com.jaymoskitchen.pw.combat.GroundFight.init();
		com.jaymoskitchen.pw.combat.Seize.init();
		// the mid-fight weapon throw (Q in combat mode) and what it leaves stuck in a body
		com.jaymoskitchen.pw.armory.ThrownWeapon.register();
		com.jaymoskitchen.pw.armory.Lodged.init();
		com.jaymoskitchen.pw.combat.WeaponThrow.init();
		com.jaymoskitchen.pw.combat.ItemToss.init();
		// (Vanilla+ executions) finishing a foe on the ground and low, or one whose posture is broken
		com.jaymoskitchen.pw.core.finisher.Finishers.register();
		com.jaymoskitchen.pw.combat.SwapString.init();
		com.jaymoskitchen.pw.combat.Flourish.init();
		com.jaymoskitchen.pw.combat.FieryCombat.init();
		com.jaymoskitchen.pw.combat.DashAttack.init();
		// (Hellish Quart picks) the beat, the hand check, the leg slip, the leap-back thrust and afterblows
		com.jaymoskitchen.pw.combat.Footwork.init();
		com.jaymoskitchen.pw.combat.Beat.init();
		com.jaymoskitchen.pw.combat.Afterblow.init();
		com.jaymoskitchen.pw.combat.ClashFx.init();
		com.jaymoskitchen.pw.combat.MetalHits.init();
		com.jaymoskitchen.pw.combat.HitSounds.init();
		com.jaymoskitchen.pw.combat.HitWeight.init();
		com.jaymoskitchen.pw.combat.Edge.init();
		com.jaymoskitchen.pw.core.fx.MagicFx.init();
		com.jaymoskitchen.pw.combat.ShieldShatter.init();
		com.jaymoskitchen.pw.combat.AttackTells.init();
		com.jaymoskitchen.pw.combat.Pounce.init();
		com.jaymoskitchen.pw.combat.HuskBurrow.init();
		com.jaymoskitchen.pw.combat.IncomingBlows.init();
		com.jaymoskitchen.pw.combat.ShotWarnings.init();
		com.jaymoskitchen.pw.combat.Crowds.init();
		com.jaymoskitchen.pw.combat.HitStreak.init();
		com.jaymoskitchen.pw.combat.ShieldVault.init();
		// (Powers starts this from its wounds)
		com.jaymoskitchen.pw.combat.HitShare.init();
		com.jaymoskitchen.pw.core.Shakes.register();
		com.jaymoskitchen.pw.core.HitStop.register();
		com.jaymoskitchen.pw.core.HitReactions.register();
		com.jaymoskitchen.pw.core.Impacts.init();
		com.jaymoskitchen.pw.combat.Stagger.init();
		com.jaymoskitchen.pw.core.ArmourHoles.init();
		// Kitchen's own string in place of Combo Clash (combat mode, its stance and its tempo too), and the stun it hands out
		com.jaymoskitchen.pw.combat.CombatMode.init();
		com.jaymoskitchen.pw.power.darktide.DarktideStatus.init();
		// once the launcher has thrown a foe up: the juggle, the slam, the enemy step and the air dash; and the falling attacks
		com.jaymoskitchen.pw.mortal.AirCombo.init();
		com.jaymoskitchen.pw.mortal.FallingAttacks.init();
		// (Vanilla+, Andy's pick) a blade takes heads, arms and legs off mobs built like people (Powers' severing, slimmed)
		com.jaymoskitchen.pw.core.Severing.init();
		for (String holder : HOLDERS) {
			try {
				Class.forName("com.jaymoskitchen.pw." + holder, true, KitchenCombat.class.getClassLoader());
			} catch (ClassNotFoundException e) {
				throw new IllegalStateException(e);
			}
		}
	}
}
