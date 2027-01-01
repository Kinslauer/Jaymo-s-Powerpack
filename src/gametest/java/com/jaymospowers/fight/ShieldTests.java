package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.*;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.gear.shield.NetheriteShield;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Shields on the new fight core (CR-9): buckler/round/tower kinds, real-face blocking (blows under or round land),
 * raise speeds, shield parry, shield bash, and arrows stopped only where they strike the shield.
 */
public final class ShieldTests {
	private static ItemStack roundShield() {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(JaymosPowers.id("iron_round_shield")));
	}

	private static ItemStack bronzeRoundShield() {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(JaymosPowers.id("bronze_round_shield")));
	}

	private static void equipShield(LivingEntity body, ItemStack shield) {
		body.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		body.setItemInHand(InteractionHand.OFF_HAND, shield);
	}

	@GameTest
	public void shieldKindsClassifyCoverageAndRaiseSpeed(GameTestHelper helper) {
		ItemStack vanilla = new ItemStack(Items.SHIELD);
		ItemStack netherite = new ItemStack(NetheriteShield.NETHERITE_SHIELD);
		ItemStack round = roundShield();
		ItemStack bronze = bronzeRoundShield();
		ItemStack staff = stack(Style.STAFF);

		check(helper, Shields.kind(vanilla) == Shields.Kind.TOWER && Shields.vanillaLook(vanilla), "vanilla shield is tower with vanilla look");
		check(helper, Shields.kind(netherite) == Shields.Kind.TOWER && Shields.vanillaLook(netherite), "netherite shield is tower with vanilla look");
		check(helper, Shields.kind(round) == Shields.Kind.ROUND && !Shields.vanillaLook(round), "iron round shield is round without vanilla look");
		check(helper, Shields.kind(bronze) == Shields.Kind.ROUND && !Shields.vanillaLook(bronze), "bronze round shield is round without vanilla look");
		check(helper, !Shields.isShield(staff), "quarterstaff is a weapon, not a shield");

		check(helper, Shields.Kind.BUCKLER.width < Shields.Kind.ROUND.width && Shields.Kind.ROUND.width < Shields.Kind.TOWER.width,
			"buckler < round < tower width");
		check(helper, Shields.Kind.BUCKLER.height < Shields.Kind.ROUND.height && Shields.Kind.ROUND.height < Shields.Kind.TOWER.height,
			"buckler < round < tower height");
		check(helper, Shields.Kind.BUCKLER.raiseTicks < Shields.Kind.ROUND.raiseTicks && Shields.Kind.ROUND.raiseTicks < Shields.Kind.TOWER.raiseTicks,
			"buckler raises faster than round, round faster than tower");
		helper.succeed();
	}

	@GameTest
	public void shieldRaiseSpeedDelaysTowerMoreThanRound(GameTestHelper helper) {
		floor(helper);
		LivingEntity b = dummy(helper);
		// Tower shield: raiseTicks = 5
		stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
		equipShield(b, new ItemStack(Items.SHIELD));
		Guard.hold(b, true, GuardStance.MIDDLE);
		run(helper, 1, b);
		check(helper, Guard.shielding(b) && Guard.active(b) == null, "tower shield is still coming up at tick 1");
		run(helper, Shields.Kind.TOWER.raiseTicks - 2, b);
		check(helper, Guard.active(b) == null, "tower shield is not yet active before raiseTicks");
		run(helper, 2, b);
		check(helper, Guard.active(b) != null, "tower shield is active once raiseTicks pass");
		done(helper, b);

		// Round shield: raiseTicks = 3 (comes up sooner than tower)
		stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
		equipShield(b, roundShield());
		Guard.hold(b, true, GuardStance.MIDDLE);
		run(helper, 1, b);
		check(helper, Guard.active(b) == null, "round shield is still coming up at tick 1");
		run(helper, Shields.Kind.ROUND.raiseTicks, b);
		check(helper, Guard.active(b) != null, "round shield is active after its raiseTicks");
		done(helper, b);
		helper.succeed();
	}

	@GameTest
	public void shieldStopsBladeOnFaceAndLetsBlowsUnderOrRoundLand(GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = someone(helper);
		LivingEntity b = dummy(helper);

		// Chest-level sword stroke meets a raised round shield
		ready(helper, a, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(Style.SWORD));
		stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
		ItemStack shield = roundShield();
		equipShield(b, shield);
		Guard.hold(b, true, GuardStance.MIDDLE);
		run(helper, 20, a, b);
		int damageBefore = shield.getDamageValue();
		Swing.press(a);
		Swing swing = Swing.of(a);
		run(helper, swing.move.duration(), a, b);
		check(helper, swing.recoil && b.getHealth() == b.getMaxHealth(), "round shield stops chest-level sword stroke");
		check(helper, shield.getDamageValue() > damageBefore, "blocking wears the shield, not the main hand");
		done(helper, a, b);

		// Spider bite at leg height: lands under HIGH round shield, stopped by LOW round shield
		for (boolean low : new boolean[] {false, true}) {
			LivingEntity target = dummy(helper);
			stand(helper, target, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
			equipShield(target, roundShield());
			Mob spider = helper.spawn(EntityTypes.SPIDER, new Vec3(4.5, 1.0, 2.6), EntitySpawnReason.MOB_SUMMONED);
			spider.setNoAi(true);
			Guard.hold(target, true, low ? GuardStance.LOW : GuardStance.HIGH);
			run(helper, 20, target);
			float whole = target.getHealth();
			target.hurtServer((ServerLevel) target.level(), target.damageSources().mobAttack(spider), 3.0F);
			boolean blocked = target.getHealth() == whole;
			spider.discard();
			done(helper, target);
			target.discard();
			check(helper, blocked == low, "spider bite under high shield lands, against low shield is blocked: low=%s blocked=%s", low, blocked);
		}

		// Blow from behind lands even with tower shield up
		LivingEntity backTarget = dummy(helper);
		stand(helper, backTarget, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
		equipShield(backTarget, new ItemStack(Items.SHIELD));
		Mob zombie = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 5.4), EntitySpawnReason.MOB_SUMMONED);
		zombie.setNoAi(true);
		Guard.hold(backTarget, true, GuardStance.MIDDLE);
		run(helper, 20, backTarget);
		float beforeBack = backTarget.getHealth();
		backTarget.hurtServer((ServerLevel) backTarget.level(), backTarget.damageSources().mobAttack(zombie), 4.0F);
		boolean backLanded = backTarget.getHealth() < beforeBack;
		zombie.discard();
		done(helper, backTarget);
		backTarget.discard();
		check(helper, backLanded, "a blow from behind lands around a tower shield");
		helper.succeed();
	}

	@GameTest
	public void shieldParryThrowsAttackerBackAndRespectsSwitch(GameTestHelper helper) {
		floor(helper);
		ServerPlayer defender = fighter(helper, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(Style.SWORD));
		ServerPlayer foe = fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(Style.SWORD));
		try {
			// Parry on: raising a round shield right before impact parries for free
			defender.setItemInHand(InteractionHand.OFF_HAND, roundShield());
			Guard.hold(defender, true, GuardStance.MIDDLE);
			run(helper, Shields.Kind.ROUND.raiseTicks + 1, defender, foe);
			int feathersBefore = Feathers.view(defender).spendable();
			Swing.cut(foe);
			Swing.press(foe);
			Guard guard = Guard.active(defender);
			check(helper, guard != null && guard.shield && guard.take(Swing.of(foe), guard.shieldFace().center()), "shield met stroke");
			check(helper, guard.parried && Guard.riposte(defender) > 1.0F, "fresh shield raise parries and opens riposte");
			check(helper, Posture.wear(defender) == 0 && Feathers.view(defender).spendable() == feathersBefore, "shield parry is free");
			done(helper, defender, foe);

			// Parry switch off: same timing blocks instead of parrying
			FightModules.testShieldParry = false;
			ServerPlayer defender2 = fighter(helper, new Vec3(4.5, 1.0, 4.1), 180.0F, stack(Style.SWORD));
			defender2.setItemInHand(InteractionHand.OFF_HAND, roundShield());
			ServerPlayer foe2 = fighter(helper, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(Style.SWORD));
			Guard.hold(defender2, true, GuardStance.MIDDLE);
			run(helper, Shields.Kind.ROUND.raiseTicks + 1, defender2, foe2);
			Swing.cut(foe2);
			Swing.press(foe2);
			Guard noParry = Guard.active(defender2);
			check(helper, noParry != null && noParry.take(Swing.of(foe2), noParry.shieldFace().center()), "shield still blocks with parry off");
			check(helper, !noParry.parried && Guard.riposte(defender2) == 1.0F, "shield_parry=false disables shield parries");
			done(helper, defender2, foe2);
		} finally {
			FightModules.testShieldParry = null;
		}
		helper.succeed();
	}

	@GameTest
	public void shieldBashShovesFoesAndRespectsSwitch(GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = ready(helper, someone(helper), new Vec3(4.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
		LivingEntity b = dummy(helper);
		try {
			// Bare-handed with shield in offhand: attack bashes
			a.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
			stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
			Guard.hold(a, true, GuardStance.MIDDLE);
			run(helper, Shields.Kind.TOWER.raiseTicks + 1, a, b);
			Swing.press(a);
			check(helper, Guard.shielding(a) && !Swing.busy(a), "clicking with shield up starts a shield bash");
			run(helper, GuardStance.BASH_LANDS, a, b);
			check(helper, b.getDeltaMovement().z > 0.3 && b.getHealth() == b.getMaxHealth(), "shield bash shoves without wounding: %s", b.getDeltaMovement());
			done(helper, a, b);

			// Shield bash switch off: does not shove
			FightModules.testShieldBash = false;
			ready(helper, a, new Vec3(4.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
			a.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
			stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
			Guard.hold(a, true, GuardStance.MIDDLE);
			run(helper, Shields.Kind.TOWER.raiseTicks + 1, a, b);
			Swing.press(a);
			run(helper, GuardStance.BASH_LANDS, a, b);
			check(helper, Math.abs(b.getDeltaMovement().z) < 0.05, "shield_bash=false disables shield bash");
			done(helper, a, b);
		} finally {
			FightModules.testShieldBash = null;
		}
		helper.succeed();
	}

	@GameTest
	public void arrowsStoppedOnlyWhereTheyStrikeTheShield(GameTestHelper helper) {
		floor(helper);
		boolean dirPos = helper.absoluteVec(new Vec3(0, 0, 1)).z > helper.absoluteVec(Vec3.ZERO).z;
		double vz = dirPos ? 2.0 : -2.0;

		// Chest-height arrow hits MIDDLE round shield; shin-height arrow passes under it; LOW round shield stops shin arrow
		record Case(GuardStance stance, double arrowY, boolean expectBlocked, String label) {}
		Case[] cases = {
			new Case(GuardStance.MIDDLE, 2.1, true, "chest arrow meets middle round shield"),
			new Case(GuardStance.MIDDLE, 1.2, false, "shin arrow passes under middle round shield"),
			new Case(GuardStance.LOW, 1.2, true, "shin arrow meets low round shield"),
			new Case(GuardStance.LOW, 2.55, false, "head arrow passes over low round shield"),
		};
		for (Case c : cases) {
			LivingEntity b = dummy(helper);
			stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
			equipShield(b, roundShield());
			Guard.hold(b, true, c.stance);
			run(helper, 20, b);
			Arrow arrow = helper.spawn(EntityTypes.ARROW, new Vec3(4.5, c.arrowY, 3.6), EntitySpawnReason.MOB_SUMMONED);
			arrow.setDeltaMovement(0.0, 0.0, vz);
			b.hurtServer((ServerLevel) b.level(), b.damageSources().arrow(arrow, null), 3.0F);
			boolean blocked = b.getHealth() == b.getMaxHealth();
			arrow.discard();
			done(helper, b);
			b.discard();
			check(helper, blocked == c.expectBlocked, "%s: expected blocked=%s got %s", c.label, c.expectBlocked, blocked);
		}
		helper.succeed();
	}

	/** Right click never raises a shield, standing or sneaking, in combat mode or out of it, and leaves the click for the other hand. */
	@GameTest
	public void onlyTheGuardKeyRaisesAShield(GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = ready(helper, someone(helper), new Vec3(4.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
		a.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
		for (boolean fighting : new boolean[] {true, false}) {
			for (boolean sneaking : new boolean[] {false, true}) {
				a.setAttached(FightMode.MODE, fighting);
				a.setShiftKeyDown(sneaking);
				boolean took = a.getOffhandItem().use(helper.getLevel(), a, InteractionHand.OFF_HAND).consumesAction();
				check(helper, !took && !a.isUsingItem(), "right click passes a shield by: fighting=%s sneaking=%s", fighting, sneaking);
				a.startUsingItem(InteractionHand.OFF_HAND);
				check(helper, !a.isUsingItem(), "nor does an item's own use raise one");
				Guard.hold(a, true, GuardStance.MIDDLE);
				run(helper, Shields.Kind.TOWER.raiseTicks + 2, a);
				check(helper, Guard.shielding(a) == fighting && a.isBlocking() == fighting, "the guard key does, in combat mode: fighting=%s sneaking=%s", fighting, sneaking);
				done(helper, a);
			}
		}
		a.setShiftKeyDown(false);
		helper.succeed();
	}

	/** Perks, bosses and shield breakers ask the game who blocks with what: a shield on the guard key answers as one in use did. */
	@GameTest
	public void theGameSeesARaisedShield(GameTestHelper helper) {
		floor(helper);
		ServerPlayer a = ready(helper, someone(helper), new Vec3(4.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
		ItemStack shield = new ItemStack(Items.SHIELD);
		a.setItemInHand(InteractionHand.OFF_HAND, shield);
		Guard.hold(a, true, GuardStance.MIDDLE);
		run(helper, 2, a);
		check(helper, !a.isBlocking(), "not while it's still coming up");
		run(helper, 8, a);
		check(helper, a.isBlocking() && a.getItemBlockingWith() == shield && a.getUseItem() == shield && a.getUsedItemHand() == InteractionHand.OFF_HAND
			&& a.getTicksUsingItem() >= Shields.Kind.TOWER.raiseTicks, "blocks with the shield in that hand");
		a.getCooldowns().addCooldown(shield, 100);
		a.stopUsingItem();
		check(helper, !a.isBlocking(), "a shield breaker beats it down");
		run(helper, 10, a);
		check(helper, !Guard.shielding(a) && !a.isBlocking(), "and it stays down while it's knocked aside");
		done(helper, a);
		helper.succeed();
	}

	@GameTest
	public void aRaisedShieldTakesABlastFromTheFront(GameTestHelper helper) {
		floor(helper);
		for (boolean front : new boolean[] {true, false}) {
			LivingEntity b = dummy(helper);
			stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
			equipShield(b, new ItemStack(Items.SHIELD));
			Mob creeper = helper.spawn(EntityTypes.CREEPER, new Vec3(4.5, 1.0, front ? 2.0 : 6.2), EntitySpawnReason.MOB_SUMMONED);
			creeper.setNoAi(true);
			Guard.hold(b, true, GuardStance.MIDDLE);
			run(helper, 20, b);
			b.hurtServer((ServerLevel) b.level(), b.damageSources().explosion(creeper, creeper), 10.0F);
			boolean blocked = b.getHealth() == b.getMaxHealth();
			creeper.discard();
			done(helper, b);
			b.discard();
			check(helper, blocked == front, "a blast from the front is taken on the shield: front=%s blocked=%s", front, blocked);
		}
		// (vanilla wears only a player's shield)
		ServerPlayer a = ready(helper, someone(helper), new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
		ItemStack shield = new ItemStack(Items.SHIELD);
		a.setItemInHand(InteractionHand.OFF_HAND, shield);
		Mob creeper = helper.spawn(EntityTypes.CREEPER, new Vec3(4.5, 1.0, 2.0), EntitySpawnReason.MOB_SUMMONED);
		creeper.setNoAi(true);
		Guard.hold(a, true, GuardStance.MIDDLE);
		run(helper, 20, a);
		float stopped = a.applyItemBlocking(helper.getLevel(), a.damageSources().explosion(creeper, creeper), 10.0F);
		creeper.discard();
		done(helper, a);
		check(helper, stopped == 10.0F && shield.getDamageValue() > 0, "a player's shield takes it and wears: stopped=%s wear=%s", stopped, shield.getDamageValue());
		helper.succeed();
	}

	/** Kingdoms' folk and the downed raise a shield by using it, as vanilla does: it stops what meets its face too, and only that. */
	@GameTest
	public void aMobsShieldInUseStopsWhatMeetsItsFace(GameTestHelper helper) {
		floor(helper);
		double vz = helper.absoluteVec(new Vec3(0, 0, 1)).z > helper.absoluteVec(Vec3.ZERO).z ? 2.0 : -2.0;
		for (boolean chest : new boolean[] {true, false}) {
			Mob mob = shieldMob(helper);
			Arrow arrow = helper.spawn(EntityTypes.ARROW, new Vec3(4.5, chest ? 2.2 : 1.2, 3.6), EntitySpawnReason.MOB_SUMMONED);
			arrow.setDeltaMovement(0.0, 0.0, vz);
			float whole = mob.getHealth();
			mob.hurtServer((ServerLevel) mob.level(), mob.damageSources().arrow(arrow, null), 3.0F);
			boolean blocked = mob.getHealth() == whole;
			arrow.discard();
			mob.discard();
			check(helper, blocked == chest, "an arrow at the chest meets the shield, one at the shins goes under: chest=%s blocked=%s", chest, blocked);
		}
		ServerPlayer a = someone(helper);
		for (boolean raised : new boolean[] {true, false}) {
			Mob mob = shieldMob(helper);
			if (!raised) {
				mob.stopUsingItem();
			}
			ready(helper, a, new Vec3(4.5, 1.0, 2.5), 0.0F, stack(Style.SWORD));
			float whole = mob.getHealth();
			Swing.press(a);
			run(helper, Swing.of(a).move.duration(), a);
			boolean blocked = mob.getHealth() == whole;
			done(helper, a);
			mob.discard();
			check(helper, blocked == raised, "a sword stroke at the chest: raised=%s blocked=%s", raised, blocked);
		}
		helper.succeed();
	}

	@GameTest
	public void aClubBeatsARaisedShieldAside(GameTestHelper helper) {
		floor(helper);
		Mob foe = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1, 2.8), EntitySpawnReason.MOB_SUMMONED);
		foe.setNoAi(true);
		foe.setBaby(false);
		Mob mob = shieldMob(helper);
		float whole = mob.getHealth();
		mob.hurtServer((ServerLevel) mob.level(), mob.damageSources().mobAttack(foe), 3.0F);
		check(helper, mob.getHealth() == whole && mob.isBlocking(), "a plain blow on the raised shield is blocked");
		// (in these tests a blaze rod is a club: Unparryable.THROUGH_GUARD)
		foe.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BLAZE_ROD));
		mob.hurtServer((ServerLevel) mob.level(), mob.damageSources().mobAttack(foe), 3.0F);
		check(helper, mob.getHealth() < whole, "the club's blow lands");
		// (only a player's shield has a cooldown to put it on)
		check(helper, !mob.isUsingItem(), "and beats the shield aside");
		foe.discard();
		mob.discard();
		helper.succeed();
	}

	/** A mob facing the striker with a vanilla shield up long enough to block. */
	private static Mob shieldMob(GameTestHelper helper) {
		Mob mob = helper.spawn(EntityTypes.HUSK, new Vec3(4.5, 1.0, 4.1), EntitySpawnReason.MOB_SUMMONED);
		mob.setBaby(false); // (one in twenty spawns small, with its shield down where the low arrow goes)
		mob.setNoAi(true);
		stand(helper, mob, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
		mob.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
		mob.startUsingItem(InteractionHand.OFF_HAND);
		for (int i = 0; i < 10; i++) {
			mob.tick();
		}
		stand(helper, mob, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
		check(helper, mob.isBlocking(), "the mob's shield is up");
		return mob;
	}

	@GameTest
	public void shieldModuleOffLeavesShieldsToVanilla(GameTestHelper helper) {
		floor(helper);
		LivingEntity b = dummy(helper);
		try {
			FightModules.testShields = false;
			stand(helper, b, new Vec3(4.5, 1.0, 4.1), 180.0F, ItemStack.EMPTY);
			equipShield(b, roundShield());
			Guard.hold(b, true, GuardStance.MIDDLE);
			run(helper, 10, b);
			check(helper, !Guard.shielding(b), "shields=false disables core shield guard");
			done(helper, b);
		} finally {
			FightModules.testShields = null;
		}
		helper.succeed();
	}
}
