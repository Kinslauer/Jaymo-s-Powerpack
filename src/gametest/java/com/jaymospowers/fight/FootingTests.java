package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.fighter;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.run;
import static com.jaymospowers.fight.GuardTests.stack;

import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.stamina.Feathers;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Who keeps their feet ({@link Footing}), and what a Solmeri's plates and any raised guard take. */
public final class FootingTests {
	private static final int KNOCKS = 2000;

	private static int knockedDown(ServerPlayer player, Integer reach) {
		int fell = 0;
		Footing.testReach = reach;
		try {
			for (int i = 0; i < KNOCKS; i++) {
				if (Tripped.knockDown(player, 40)) {
					fell++;
					Tripped.clear(player);
				}
			}
		} finally {
			Footing.testReach = null;
		}
		return fell;
	}

	@GameTest
	public void aPlayerIsFlooredAFifthAsOften(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		int anyone = knockedDown(player, null), solmeri = knockedDown(player, 4);
		check(helper, Math.abs(anyone / (float) KNOCKS - Footing.FALLS) < 0.05F, "one knock in five floors a player: %s of %s", anyone, KNOCKS);
		check(helper, solmeri < KNOCKS / 40, "a Solmeri plated to the shoulder hardly ever: %s of %s", solmeri, KNOCKS);
		check(helper, Tripped.lay(player, 40) && Tripped.tripped(player), "a scripted fall always does");
		Tripped.clear(player);
		Mob mob = helper.spawn(EntityTypes.PILLAGER, new Vec3(2.5, 1, 2.5), EntitySpawnReason.MOB_SUMMONED);
		check(helper, Tripped.knockDown(mob, 40), "and a pillager goes down as it did");
		mob.discard();
		check(helper, Footing.share(100, -1) == 0.5F && Footing.share(-1, -1) == 1.0F, "full Might halves it");
		done(helper, player);
		helper.succeed();
	}

	/** A guard that breaks leaves most players reeling on their feet, and the guard still comes back. */
	@GameTest
	public void aBrokenGuardSeldomFloors(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		ServerPlayer foe = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		int fell = 0;
		for (int i = 0; i < KNOCKS; i++) {
			Posture.breakGuard(player, foe, false);
			if (Tripped.tripped(player)) {
				fell++;
				Tripped.clear(player);
			}
		}
		check(helper, Math.abs(fell / (float) KNOCKS - Footing.FALLS) < 0.05F, "one break in five: %s of %s", fell, KNOCKS);
		check(helper, Posture.broken(player), "the guard is broken all the same");
		done(helper, player, foe);
		helper.succeed();
	}

	@GameTest
	public void aSolmerisGuardStrainsLessAndCoversMore(GameTestHelper helper) {
		floor(helper);
		ServerPlayer foe = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		float[] wear = new float[2];
		int[] spent = new int[2];
		double[] gap = new double[2];
		for (int i = 0; i < 2; i++) {
			ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 4.1), 180, net.minecraft.world.item.ItemStack.EMPTY);
			Guard.hold(player, true, GuardStance.MIDDLE);
			run(helper, 20, player);
			check(helper, Guard.bare(player), "bare arms are up");
			Footing.testReach = i == 0 ? null : 4;
			try {
				int before = Feathers.view(player).spendable();
				gap[i] = Guard.up(player).bladeGap();
				Posture.strain(player, foe, 20.0F, false, true);
				wear[i] = Posture.wear(player);
				spent[i] = before - Feathers.view(player).spendable();
			} finally {
				Footing.testReach = null;
			}
			done(helper, player);
		}
		check(helper, wear[1] > 0 && wear[1] < wear[0] * 0.5F, "the stance wears far less: %s to %s", wear[0], wear[1]);
		check(helper, spent[1] > 0 && spent[1] < spent[0], "and stamina: %s to %s", spent[0], spent[1]);
		check(helper, gap[1] > gap[0] * 2, "the forearms cover more: %s to %s", gap[0], gap[1]);
		done(helper, foe);
		helper.succeed();
	}

	@GameTest
	public void aRaisedGuardTakesSomeOfABlast(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		// (facing -z)
		DamageSource front = blast(helper, player, -2.0), back = blast(helper, player, 2.0);
		check(helper, Guard.againstBlast(player, front, 10.0F) == 10.0F, "arms down, all of it");
		Guard.hold(player, true, GuardStance.MIDDLE);
		run(helper, 20, player);
		check(helper, Math.abs(Guard.againstBlast(player, front, 10.0F) - 8.0F) < 0.01F, "anyone's guard takes a fifth");
		check(helper, Guard.againstBlast(player, back, 10.0F) == 10.0F, "none from behind");
		check(helper, Guard.againstBlast(player, helper.getLevel().damageSources().onFire(), 10.0F) == 10.0F, "nor of a fire");
		Footing.testReach = 4;
		try {
			check(helper, Math.abs(Guard.againstBlast(player, front, 10.0F) - 2.5F) < 0.01F, "a Solmeri's at the shoulder takes three quarters");
		} finally {
			Footing.testReach = null;
		}
		check(helper, Posture.wear(player) > 0, "and the stance feels it");
		done(helper, player);
		helper.succeed();
	}

	private static DamageSource blast(GameTestHelper helper, ServerPlayer player, double z) {
		return new DamageSource(helper.getLevel().damageSources().explosion(null, null).typeHolder(), player.position().add(0, 0.5, z));
	}
}
