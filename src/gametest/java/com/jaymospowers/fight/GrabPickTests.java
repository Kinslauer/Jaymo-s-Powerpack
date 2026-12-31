package com.jaymospowers.fight;

import com.jaymospowers.mortal.gravitas.NeckGrab;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * F + left click's grab ({@link GrabPick}): the grapple for anyone without the Solmeri blood until they pick Grab and Carry, a tap
 * and a held press, a blow and a throw from the hold, and nothing at all out of combat mode.
 */
public final class GrabPickTests {
	/** A real player in the world (the grapple looks its holder up on the server), facing +z in combat mode with empty hands. */
	private static ServerPlayer fighter(final GameTestHelper helper) {
		GuardTests.floor(helper);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		GuardTests.ready(helper, player, new Vec3(3.5, 1.0, 2.5), 0.0F, ItemStack.EMPTY);
		return player;
	}

	private static Mob foe(final GameTestHelper helper, final EntityType<? extends Mob> type) {
		final Mob foe = helper.spawn(type, new Vec3(3.5, 1.0, 4.0), EntitySpawnReason.MOB_SUMMONED);
		foe.setBaby(false);
		foe.removeFreeWill();
		return foe;
	}

	private static void done(final GameTestHelper helper, final ServerPlayer player) {
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	private static void press(final ServerPlayer player, final int what) {
		GrabPick.key(player, what, Strings.NONE);
	}

	@GameTest(maxTicks = 60)
	public void aTapTakesAFoeAndAThrowLetsItGo(final GameTestHelper helper) {
		final ServerPlayer player = fighter(helper);
		final Mob foe = foe(helper, EntityTypes.HUSK);
		GuardTests.check(helper, GrabPick.of(player) == GrabPick.GRAPPLE, "without the blood the grapple should be the one to start with");
		helper.runAfterDelay(2, () -> {
			press(player, GrabPick.Key.DOWN);
			press(player, GrabPick.Key.UP);
			GuardTests.check(helper, Seize.grappling(player), "a tap should start the grab");
		});
		helper.runAfterDelay(14, () -> {
			GuardTests.check(helper, Seize.holding(player) && Seize.held(foe), "the tap's grab should have the husk");
			final float before = foe.getHealth();
			Seize.pressed(player, 0, true);
			Seize.pressed(player, 0, false);
			GuardTests.check(helper, foe.getHealth() < before && Seize.held(foe), "a jab should hurt it and keep hold");
			player.setShiftKeyDown(true);
			Seize.pressed(player, 1, true);
		});
		helper.runAfterDelay(26, () -> {
			Seize.pressed(player, 1, false);
			GuardTests.check(helper, !Seize.grappling(player) && !Seize.held(foe), "the throw should let it go");
			done(helper, player);
		});
	}

	/** A tap in the middle of a punch isn't lost: it grabs as the punch is over. */
	@GameTest(maxTicks = 40)
	public void aTapMidPunchGrabsAfterIt(final GameTestHelper helper) {
		final ServerPlayer player = fighter(helper);
		foe(helper, EntityTypes.HUSK);
		helper.runAfterDelay(2, () -> Swing.press(player));
		helper.runAfterDelay(4, () -> {
			GuardTests.check(helper, Swing.busy(player), "the punch should be under way");
			press(player, GrabPick.Key.DOWN);
			press(player, GrabPick.Key.UP);
			GuardTests.check(helper, Swing.busy(player) && !Seize.grappling(player), "the tap waits for it");
		});
		helper.runAfterDelay(15, () -> {
			GuardTests.check(helper, Seize.grappling(player), "then it grabs");
			done(helper, player);
		});
	}

	@GameTest(maxTicks = 80)
	public void aHeldPressWaitsToBeLetGo(final GameTestHelper helper) {
		final ServerPlayer player = fighter(helper);
		final Mob foe = foe(helper, EntityTypes.HUSK);
		helper.runAfterDelay(2, () -> press(player, GrabPick.Key.DOWN));
		helper.runAfterDelay(2 + Seize.HOLD_TO_GRAB + 4, () -> {
			final Seize.Grab grab = player.getAttached(Seize.GRAB);
			GuardTests.check(helper, grab != null && grab.phase() == Seize.READY && !Seize.held(foe), "held, the hands should only draw back: %s", grab);
			press(player, GrabPick.Key.UP);
		});
		helper.runAfterDelay(2 + Seize.HOLD_TO_GRAB + 4 + Seize.CHARGE_TICKS + 3, () -> {
			GuardTests.check(helper, Seize.held(foe), "let go, the grab should land");
			done(helper, player);
		});
	}

	@GameTest(maxTicks = 40)
	public void grabAndCarryIsAnyonesToPick(final GameTestHelper helper) {
		final ServerPlayer player = fighter(helper);
		final Mob foe = foe(helper, EntityTypes.HUSK);
		GrabPick.pick(player, 7);
		GuardTests.check(helper, GrabPick.of(player) == GrabPick.GRAPPLE, "a pick that isn't one should change nothing");
		GrabPick.pick(player, GrabPick.CARRY);
		helper.runAfterDelay(2, () -> {
			press(player, GrabPick.Key.DOWN);
			press(player, GrabPick.Key.UP);
		});
		helper.runAfterDelay(8, () -> {
			GuardTests.check(helper, NeckGrab.body(player) == foe && !Seize.grappling(player), "the husk should hang by its neck from the hand (has %s, grappling %s, strong %s, tall %s, at %s, on its feet %s, alive %s)", NeckGrab.body(player),
				Seize.grappling(player), Seize.strongEnough(player, foe), foe.getBbHeight(), foe.position().subtract(player.position()),
				!com.jaymospowers.core.wounds.Tripped.tripped(foe), foe.isAlive());
			GuardTests.check(helper, !Seize.canSeize(player, foe), "one already held can't be taken again");
		});
		helper.runAfterDelay(30, () -> {
			press(player, GrabPick.Key.DOWN);
			GuardTests.check(helper, NeckGrab.body(player) == null, "the click again should throw it");
			done(helper, player);
		});
	}

	@GameTest(maxTicks = 40)
	public void aGiantAndPeaceAreLeftAlone(final GameTestHelper helper) {
		final ServerPlayer player = fighter(helper);
		final Mob golem = foe(helper, EntityTypes.IRON_GOLEM);
		golem.setTarget(player);
		GrabPick.pick(player, GrabPick.CARRY);
		helper.runAfterDelay(2, () -> {
			GuardTests.check(helper, !Seize.strongEnough(player, golem), "an iron golem should be too much for bare arms");
			press(player, GrabPick.Key.DOWN);
			GuardTests.check(helper, NeckGrab.body(player) == null && !com.jaymospowers.core.Carry.isCarrying(player), "and Grab and Carry shouldn't take it either");
			GrabPick.pick(player, GrabPick.GRAPPLE);
			player.removeAttached(FightMode.MODE);
			press(player, GrabPick.Key.DOWN);
			press(player, GrabPick.Key.UP);
			GuardTests.check(helper, !Seize.grappling(player), "out of combat mode the click grabs nobody");
			done(helper, player);
		});
	}
	/** (Andy, 2026-12-30) A calm villager is taken up in the arms, combat mode or not, and stays there: it was let go the next tick. */
	@GameTest(maxTicks = 60)
	public void aCalmVillagerGoesUpInTheArmsAndStays(final GameTestHelper helper) {
		final ServerPlayer player = fighter(helper);
		final Mob villager = foe(helper, EntityTypes.VILLAGER);
		GrabPick.pick(player, GrabPick.CARRY);
		helper.runAfterDelay(2, () -> {
			press(player, GrabPick.Key.DOWN);
			press(player, GrabPick.Key.UP);
			GuardTests.check(helper, NeckGrab.body(player) == null, "a villager who isn't fighting shouldn't go by the neck");
			GuardTests.check(helper, com.jaymospowers.core.Carry.inArms(player) == villager, "the villager should be in the arms, not %s", com.jaymospowers.core.Carry.inArms(player));
		});
		helper.runAfterDelay(40, () -> {
			GuardTests.check(helper, com.jaymospowers.core.Carry.inArms(player) == villager, "and still there after two seconds, not %s", com.jaymospowers.core.Carry.inArms(player));
			done(helper, player);
		});
	}

	/** (Andy, 2026-12-30) The grab takes whoever the crosshair is on, not whoever stands nearest the eyes' line. */
	@GameTest(maxTicks = 40)
	public void theGrabTakesWhoTheCrosshairIsOn(final GameTestHelper helper) {
		final ServerPlayer player = fighter(helper);
		final Mob ahead = foe(helper, EntityTypes.VILLAGER);
		final Mob aside = helper.spawn(EntityTypes.VILLAGER, new Vec3(5.0, 1.0, 3.5), EntitySpawnReason.MOB_SUMMONED);
		aside.setBaby(false);
		aside.removeFreeWill();
		GrabPick.pick(player, GrabPick.CARRY);
		helper.runAfterDelay(2, () -> {
			com.jaymospowers.mortal.gravitas.GrabAim.sent(player, new com.jaymospowers.mortal.gravitas.GrabAim.Aim(com.jaymospowers.mortal.gravitas.GrabAim.BODY,
				aside.getId(), net.minecraft.core.BlockPos.ZERO, 0));
			press(player, GrabPick.Key.DOWN);
			press(player, GrabPick.Key.UP);
			GuardTests.check(helper, com.jaymospowers.core.Carry.inArms(player) == aside, "the one under the crosshair should be taken, not %s (ahead: %s)",
				com.jaymospowers.core.Carry.inArms(player), ahead);
			done(helper, player);
		});
	}

	/** (Andy, 2026-12-30) Somebody who was hit lately is still a foe, and goes by the neck. */
	@GameTest(maxTicks = 40)
	public void aVillagerYouStruckGoesByTheNeck(final GameTestHelper helper) {
		final ServerPlayer player = fighter(helper);
		final Mob villager = foe(helper, EntityTypes.VILLAGER);
		GrabPick.pick(player, GrabPick.CARRY);
		helper.runAfterDelay(2, () -> {
			player.setLastHurtMob(villager);
			press(player, GrabPick.Key.DOWN);
			press(player, GrabPick.Key.UP);
			GuardTests.check(helper, NeckGrab.body(player) == villager, "one you've been fighting should hang by the neck, not %s", NeckGrab.body(player));
			done(helper, player);
		});
	}
}
