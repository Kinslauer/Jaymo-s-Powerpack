package com.jaymospowers.armory;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import com.jaymospowers.fight.FightMode;
import com.jaymospowers.fight.Guard;
import com.jaymospowers.fight.GuardStance;

/** A flail's next blow, built up behind a guard ({@link FlailBuildUp}). */
public final class FlailBuildUpTests {
	/** Long enough for the guard to come up and then hold for the whole build-up (ticks). */
	private static final int LONG_ENOUGH = FlailBuildUp.FULL + 30;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static float blow(final ServerPlayer player, final LivingEntity foe) {
		return FlailBuildUp.adjust(player, foe, 10.0F);
	}

	/** Two seconds of F's guard make a flail's next blow far harder, once; a Morning Star's plain blow is a weak one. */
	@GameTest(maxTicks = 200)
	public void aGuardBuildsAFlailsNextBlowUp(final GameTestHelper helper) {
		final LivingEntity foe = helper.spawn(EntityTypes.MANNEQUIN, 2, 1, 4);
		foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 at = helper.absoluteVec(new Vec3(2.5, 1.0, 1.5));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		player.setNoGravity(true);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MorningStars.MORNING_STAR));
		player.setAttached(FightMode.MODE, true);
		final float plain = blow(player, foe);
		check(helper, plain >= 10.0F * MorningStarItem.WEAK_LEAST && plain <= 10.0F * MorningStarItem.WEAK_MOST, "a plain blow is a weak one: %s", plain);
		Guard.hold(player, true, GuardStance.MIDDLE);
		helper.runAfterDelay(LONG_ENOUGH, () -> {
			check(helper, Guard.guards(player), "the guard is up with a flail in hand");
			check(helper, FlailBuildUp.built(player) == FlailBuildUp.FULL, "two seconds of guard build it up: %s", FlailBuildUp.built(player));
			final float built = blow(player, foe);
			check(helper, built >= 10.0F * FlailBuildUp.STRONG_LEAST && built <= 10.0F * FlailBuildUp.STRONG_MOST, "the built-up blow is a hard one: %s", built);
			check(helper, blow(player, foe) < 10.0F, "and the next is plain again");
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			check(helper, blow(player, foe) == 10.0F, "a sword's blow is its own");
			Guard.hold(player, false, GuardStance.MIDDLE);
			player.removeAttached(FightMode.MODE);
			helper.getLevel().getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}

	/** The guard drops to swing, and the ball takes its time to land: the blow is still the hard one, and a guard let go long before is lost. */
	@GameTest(maxTicks = 300)
	public void theBlowIsStillHardWhenTheBallLands(final GameTestHelper helper) {
		final LivingEntity foe = helper.spawn(EntityTypes.MANNEQUIN, 2, 1, 4);
		foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 at = helper.absoluteVec(new Vec3(2.5, 1.0, 1.5));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		player.setNoGravity(true);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(MorningStars.MORNING_STAR));
		player.setAttached(FightMode.MODE, true);
		Guard.hold(player, true, GuardStance.MIDDLE);
		helper.runAfterDelay(LONG_ENOUGH, () -> Guard.hold(player, false, GuardStance.MIDDLE));
		helper.runAfterDelay(LONG_ENOUGH + 12, () -> {
			check(helper, !Guard.guards(player), "the guard is down");
			final float built = blow(player, foe);
			check(helper, built >= 10.0F * FlailBuildUp.STRONG_LEAST, "half a second on, the blow is still the hard one: %s", built);
			Guard.hold(player, true, GuardStance.MIDDLE);
		});
		helper.runAfterDelay(LONG_ENOUGH * 2 + 12, () -> {
			check(helper, FlailBuildUp.ready(player), "built up again");
			Guard.hold(player, false, GuardStance.MIDDLE);
		});
		helper.runAfterDelay(LONG_ENOUGH * 2 + 12 + FlailBuildUp.FULL + 10, () -> {
			final float late = blow(player, foe);
			check(helper, late < 10.0F, "two seconds on it has run out: %s", late);
			player.removeAttached(FightMode.MODE);
			helper.getLevel().getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}
}
