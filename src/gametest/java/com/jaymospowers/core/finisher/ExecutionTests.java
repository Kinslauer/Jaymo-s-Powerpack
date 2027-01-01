package com.jaymospowers.core.finisher;

import com.jaymospowers.core.within.WithinExecutions;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.fight.MonsterBlowTests;
import com.jaymospowers.fight.Opening;
import com.jaymospowers.fight.Style;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Finishing the downed: whose move plays, how long it takes, what stops it, and who may. */
public final class ExecutionTests {
	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer player(GameTestHelper helper, double x, double z, ItemStack stack) {
		for (int i = 0; i < 64; i++) {
			helper.setBlock(i & 7, 0, i >> 3, Blocks.STONE);
		}
		ServerPlayer player = MonsterBlowTests.real(helper);
		Vec3 at = helper.absoluteVec(new Vec3(x, 1.0, z));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		player.setOnGround(true);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		return player;
	}

	private static Mob husk(GameTestHelper helper) {
		Mob husk = helper.spawn(EntityTypes.HUSK, new Vec3(4.5, 1.0, 4.5), EntitySpawnReason.MOB_SUMMONED);
		husk.setBaby(false);
		husk.setNoAi(true);
		husk.setPersistenceRequired();
		// (facing whoever comes: from behind it would be a stealth kill)
		husk.setYRot(180.0F);
		husk.setYBodyRot(180.0F);
		husk.setYHeadRot(180.0F);
		return husk;
	}

	private static void down(LivingEntity body) {
		body.setHealth(Math.min(6.0F, body.getMaxHealth()));
		body.setAttached(Downed.DOWNED, body.level().getGameTime() << 1);
	}

	private static void leave(GameTestHelper helper, ServerPlayer... players) {
		for (ServerPlayer player : players) {
			helper.getLevel().getServer().getPlayerList().remove(player);
		}
	}

	@GameTest
	public void aKillIsQuickInAFightAndLongerAtItsEnd(GameTestHelper helper) {
		for (Finishers.Kind kind : Finishers.Kind.values()) {
			if (kind.stealth() || kind.questioning()) {
				check(helper, Finishers.pace(kind, false) == 1.0F, "%s keeps its own time", kind);
				continue;
			}
			float mid = kind.length / Finishers.pace(kind, false), last = kind.length / Finishers.pace(kind, true);
			check(helper, mid <= Finishers.MID_TICKS + 0.01F, "%s takes about a second mid-fight, not %s ticks", kind, mid);
			check(helper, last >= Finishers.LAST_LEAST - 0.01F && last <= Finishers.LAST_MOST + 0.01F, "%s takes two to three seconds at the end, not %s ticks", kind, last);
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void anyoneCanStampOutOneWhoIsDown(GameTestHelper helper) {
		ServerPlayer player = player(helper, 4.5, 3.0, new ItemStack(Items.IRON_SWORD));
		Mob husk = husk(helper);
		Finishers.takedown(player, husk.getId(), true, false);
		check(helper, !Finishers.busy(player), "one on its feet and whole isn't finished");
		down(husk);
		boolean[] seen = {false};
		Finishers.takedown(player, husk.getId(), true, false);
		helper.onEachTick(() -> {
			Finishers.Finish finish = Finishers.of(player);
			if (finish != null) {
				check(helper, finish.type() == Finishers.Kind.STOMP, "a sword's owner stamps on the head, not %s", finish.type());
				seen[0] = true;
			}
		});
		helper.succeedWhen(() -> {
			check(helper, seen[0] && !husk.isAlive(), "it's finished");
			leave(helper, player);
		});
	}

	@GameTest(maxTicks = 100)
	public void movedOffTheSpotYouFallAndTheyAreSpared(GameTestHelper helper) {
		ServerPlayer player = player(helper, 4.5, 3.0, new ItemStack(Items.IRON_SWORD));
		Mob husk = husk(helper);
		down(husk);
		Finishers.takedown(player, husk.getId(), true, false);
		helper.startSequence().thenWaitUntil(() -> check(helper, Finishers.of(player) != null, "the move begins")).thenExecute(() -> {
			player.setPos(player.getX() + 1.0, player.getY(), player.getZ());
		}).thenExecuteAfter(3, () -> {
			check(helper, Finishers.of(player) == null, "knocked off the spot, it's over");
			check(helper, husk.isAlive() && !ExecutionLock.locked(husk), "and they're spared");
		}).thenExecuteAfter(40, () -> {
			check(helper, husk.isAlive(), "for good");
			husk.discard();
			leave(helper, player);
		}).thenSucceed();
	}

	@GameTest
	public void aBrokenGuardLaysThemOpenForAWhile(GameTestHelper helper) {
		ServerPlayer player = player(helper, 4.5, 3.0, new ItemStack(Items.IRON_SWORD));
		Mob husk = husk(helper);
		check(helper, !Finishers.finishable(player, husk), "on its feet and guarding, no");
		Opening.offer(husk, true);
		check(helper, Finishers.finishable(player, husk) && Finishers.standingBroken(husk) && Finishers.lethalTakedown(player, husk), "its guard broken, yes, where it stands");
		Opening.offer(husk, false);
		check(helper, !Finishers.finishable(player, husk), "and no more once it's back up");
		husk.discard();
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void theServerSaysWhetherPlayersExecutePlayers(GameTestHelper helper) {
		ServerPlayer player = player(helper, 4.5, 3.0, new ItemStack(Items.IRON_SWORD)), other = player(helper, 4.5, 4.5, ItemStack.EMPTY);
		down(other);
		var rules = helper.getLevel().getGameRules();
		var server = helper.getLevel().getServer();
		check(helper, rules.get(Finishers.PLAYERS_TOO) && Finishers.mayKill(player, other), "on unless told otherwise");
		check(helper, Finishers.mayBehead(player, other), "and so may their head be taken");
		try {
			rules.set(Finishers.PLAYERS_TOO, false, server);
			check(helper, !Finishers.mayKill(player, other) && !Finishers.mayBehead(player, other), "off, no");
			Finishers.takedown(player, other.getId(), true, false);
			check(helper, !Finishers.busy(player) && !Finishers.targeted(other), "and nothing plays");
			Mob husk = husk(helper);
			check(helper, Finishers.mayKill(player, husk), "a husk is anyone's");
			husk.discard();
		} finally {
			rules.set(Finishers.PLAYERS_TOO, true, server);
		}
		leave(helper, player, other);
		helper.succeed();
	}

	@GameTest
	public void thePageSetsWhichMovePlays(GameTestHelper helper) {
		ItemStack sword = new ItemStack(Items.IRON_SWORD), axe = new ItemStack(Items.IRON_AXE);
		ServerPlayer player = player(helper, 4.5, 3.0, sword);
		int downed = ExecutionPicks.WHATS.indexOf(ExecutionPicks.DOWNED);
		check(helper, Finishers.move(player, sword) == Finishers.Kind.STOMP, "a sword stamps on the head");
		WithinExecutions.set(player, sword, new WithinExecutions.Ask(0, downed, ExecutionPicks.THESE, List.of(Finishers.Kind.SLAM.ordinal(), 9999)));
		check(helper, ExecutionPicks.choose(player, ExecutionPicks.DOWNED, sword, player.getRandom()) == Finishers.Kind.SLAM, "the one picked plays");
		var page = WithinExecutions.page(player, Style.SWORD, sword);
		check(helper, page.rows().stream().anyMatch(r -> r.what() == downed && r.kind() == Finishers.Kind.SLAM.ordinal() && r.picked()), "and the page shows it");
		// (without Kingdoms there are no perks, so every weapon's own is open)
		check(helper, Finishers.move(player, axe) == Finishers.Kind.AXE, "an axe has its own");
		WithinExecutions.set(player, axe, new WithinExecutions.Ask(0, downed, ExecutionPicks.THESE, List.of(Finishers.Kind.HAMMER.ordinal())));
		check(helper, ExecutionPicks.choose(player, ExecutionPicks.DOWNED, axe, player.getRandom()) == null, "and can't be given a hammer's");
		WithinExecutions.set(player, sword, new WithinExecutions.Ask(0, downed, ExecutionPicks.USUAL, List.of()));
		check(helper, ExecutionPicks.choose(player, ExecutionPicks.DOWNED, sword, player.getRandom()) == null, "back to the usual");
		leave(helper, player);
		helper.succeed();
	}

	@GameTest
	public void aFallHurtsMoreWithStealth(GameTestHelper helper) {
		check(helper, DropAttacks.heavyTimes(0) == 2.0F && DropAttacks.heavyTimes(DropAttacks.STEALTH_FULL) == 4.0F, "twice the fall, four times at the top");
		for (int i = 0; i < DropAttacks.STEALTH_FULL; i++) {
			check(helper, DropAttacks.heavyTimes(i + 1) > DropAttacks.heavyTimes(i), "each level adds to it");
		}
		check(helper, DropAttacks.heavyTimes(99) == 4.0F, "and no further");
		helper.succeed();
	}
}
