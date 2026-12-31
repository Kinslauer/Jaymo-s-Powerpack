package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.SolmeriTests;
import com.jaymoskingdoms.WreathTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The Gatekeeper: his usual trial and his cloak's lash, that he's only faced with incursions there have been, and his gate. */
public final class GatekeeperTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static TheGatekeeper keeper(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final TheGatekeeper g = helper.spawn(StarlightBosses.THE_GATEKEEPER, new BlockPos(2, 1, 2));
		// (to OffRoofs this floor is a roof: it puts him on the room's ceiling)
		final Vec3 at = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
		g.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		return g;
	}

	private static ServerPlayer player(final GameTestHelper helper) {
		return SolmeriTests.visitor(helper, new Vec3(5.5, 1.0, 5.5));
	}

	@GameTest
	public void isntBlamedForNothing(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		g.mobInteract(player, InteractionHand.MAIN_HAND);
		g.answered(player, TheGatekeeper.ACCUSE);
		check(helper, !g.activated() && !g.earnest(), "with no incursion ever, he shouldn't fight over one");
		g.mobInteract(player, InteractionHand.MAIN_HAND);
		g.answered(player, TheGatekeeper.SLAY);
		check(helper, g.isAlive(), "nobody who hasn't beaten him should be able to finish him");
		g.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 600)
	public void lashesInHisUsualTrial(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		g.mobInteract(player, InteractionHand.MAIN_HAND);
		g.answered(player, TheGatekeeper.CHALLENGE);
		check(helper, g.activated() && !g.earnest() && g.getMaxHealth() == (float) TheGatekeeper.HEALTH, "he should fight his usual trial, with %s in him", g.getMaxHealth());
		helper.onEachTick(() -> {
			// (his leaps and dashes take him off this small floor, and from under it he can't see them)
			final Vec3 at = helper.relativeVec(g.position());
			if (!g.isRemoved() && (at.y < 1.0 || at.x < 0.0 || at.z < 0.0 || at.x > 8.0 || at.z > 8.0)) {
				final Vec3 back = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
				g.teleportTo(back.x, back.y, back.z);
			}
		});
		helper.succeedWhen(() -> {
			player.setHealth(player.getMaxHealth());
			check(helper, g.lashes > 0, "his cloak should have lashed out: he's fighting %s, doing %s, after %s, %s blocks off, seen %s, them alive %s, at %s", g.activated(), g.behaviorState(), g.getTarget(),
				g.distanceTo(player), g.hasLineOfSight(player), player.isAlive(), helper.relativeVec(g.position()));
			g.discard();
		});
	}

	/** Fighting {@code player}, with one move begun and the rest of him kept out of it. */
	private static void sets(final TheGatekeeper g, final ServerPlayer player, final int move) {
		// (nobody can be hurt until their game has loaded)
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		g.mobInteract(player, InteractionHand.MAIN_HAND);
		g.answered(player, TheGatekeeper.CHALLENGE);
		// (a move only ever starts with somebody to go for, and he takes his foe a tick after he says yes)
		g.setTarget(player);
		g.behaviors().start(move);
	}

	@GameTest(maxTicks = 80)
	public void seizesAndThrows(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		sets(g, player, TheGatekeeper.SEIZE);
		final boolean[] saw = new boolean[2];
		helper.onEachTick(() -> {
			if (g.seized() == player) {
				saw[0] = true;
				saw[1] |= player.getDeltaMovement().y > 0.1;
			}
		});
		helper.succeedWhen(() -> {
			check(helper, saw[0], "his tendrils should have caught who stood still (doing %s, %s ticks in, them hurt %s)", g.behaviorState(), g.behaviorTicks(), player.getHealth());
			check(helper, saw[1], "and lifted them");
			check(helper, g.seized() == null && player.getDeltaMovement().horizontalDistance() > 0.8, "and thrown them (going %s)", player.getDeltaMovement());
			g.discard();
		});
	}

	@GameTest(maxTicks = 80)
	public void letsGoWhenStruck(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		sets(g, player, TheGatekeeper.SEIZE);
		helper.succeedWhen(() -> {
			check(helper, g.seized() == player, "he should have hold of them");
			g.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 6.0F);
			check(helper, g.seized() == null, "struck by who he holds, he should let go");
			g.discard();
		});
	}

	@GameTest(maxTicks = 160)
	public void climbsAfterThem(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		for (int y = 1; y < 5; y++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(6, y, z), Blocks.STONE);
				helper.setBlock(new BlockPos(7, y, z), Blocks.STONE);
			}
		}
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(7.0, 5.0, 2.5));
		sets(g, player, TheGatekeeper.STALK);
		check(helper, helper.relativeVec(g.position()).y < 1.5, "he should start at the foot of the wall, not at %s", helper.relativeVec(g.position()));
		final double[] top = {0.0};
		helper.onEachTick(() -> {
			player.setHealth(player.getMaxHealth());
			if (g.behaviorState() == TheGatekeeper.STALK) {
				top[0] = Math.max(top[0], helper.relativeVec(g.position()).y);
			}
		});
		helper.succeedWhen(() -> {
			check(helper, top[0] > 5.9, "his tendrils should have carried him up the wall (he got to %s, is at %s, doing %s)", top[0], helper.relativeVec(g.position()), g.behaviorState());
			check(helper, g.behaviorState() != TheGatekeeper.STALK && !g.isNoGravity(), "and let him drop");
			g.discard();
		});
	}

	@GameTest(maxTicks = 60)
	public void burstsAllRound(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		sets(g, player, TheGatekeeper.BURST);
		final float whole = player.getHealth();
		helper.succeedWhen(() -> {
			check(helper, g.behaviorState() == TheGatekeeper.BURST && g.behaviorTicks() > TheGatekeeper.BURST_OUT, "wait for it");
			check(helper, player.getHealth() < whole, "his burst should have hurt them, %s blocks off", g.distanceTo(player));
			g.discard();
		});
	}

	/** Fighting {@code player} in earnest, in a move (between them he parries). */
	private static void means(final TheGatekeeper g, final ServerPlayer player) {
		sets(g, player, TheGatekeeper.BOW);
		g.setEarnest(true);
	}

	/** A blow from {@code player} far harder than all that's in him. */
	private static void fells(final GameTestHelper helper, final LivingEntity foe, final ServerPlayer player) {
		foe.damageCooldownTime = 0;
		foe.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 5000.0F);
	}

	/** Whether {@code player} has earned his finish at Powers' Rig Forge ({@code rig.RigFinish}); a creative player may wear any, so what's earned is asked. */
	@SuppressWarnings("unchecked")
	private static boolean finish(final ServerPlayer player) {
		try {
			final Class<?> finishes = Class.forName("com.jaymospowers.rig.RigFinish");
			final var earned = (net.fabricmc.fabric.api.attachment.v1.AttachmentType<Integer>) finishes.getField("EARNED").get(null);
			return (player.getAttachedOrElse(earned, 0) & 1 << finishes.getField("GATEKEEPER").getInt(null)) != 0;
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** His that have come apart, or those that fight for him. */
	private static List<FalseGatekeeper> machines(final GameTestHelper helper, final TheGatekeeper g, final boolean broken) {
		return helper.getLevel().getEntitiesOfClass(FalseGatekeeper.class, new AABB(helper.absolutePos(new BlockPos(4, 1, 4))).inflate(24.0), m -> m.master == g && m.broken() == broken);
	}

	@GameTest(maxTicks = 200)
	public void wasAMachineAllAlong(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		means(g, player);
		fells(helper, g, player);
		check(helper, g.unmasked && g.activated() && g.behaviorState() == TheGatekeeper.UNMASK, "in earnest the first to fall should be a machine (doing %s)", g.behaviorState());
		check(helper, Math.abs(g.getHealth() - TheGatekeeper.EARNEST_HEALTH * TheGatekeeper.UNMASKS) < 0.5, "and two thirds of him left, not %s", g.getHealth());
		check(helper, machines(helper, g, true).size() == 1, "its hood should have split where it stood");
		final float left = g.getHealth();
		fells(helper, g, player);
		check(helper, g.getHealth() == left, "nothing should reach him while he steps out");
		final int[] most = {0};
		helper.onEachTick(() -> {
			player.setHealth(player.getMaxHealth());
			most[0] = Math.max(most[0], machines(helper, g, false).size());
		});
		helper.succeedWhen(() -> {
			check(helper, most[0] == TheGatekeeper.CALLS, "he should have called %s of them, not %s (doing %s)", TheGatekeeper.CALLS, most[0], g.behaviorState());
			check(helper, machines(helper, g, true).isEmpty(), "and what was left of the first should be gone");
			// (the tests beside this one have players of their own, near enough for a machine to choose)
			check(helper, machines(helper, g, false).stream().allMatch(m -> m.getTarget() instanceof ServerPlayer p && p.distanceTo(g) <= FalseGatekeeper.SEEKS + 8.0),
				"and each should be after somebody near, not %s (and could strike them %s)", machines(helper, g, false).stream().map(m -> String.valueOf(m.getTarget())).toList(),
				machines(helper, g, false).stream().map(m -> m.canAttack(player)).toList());
			g.discard();
		});
	}

	@GameTest
	public void trialIsHimself(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		sets(g, player, TheGatekeeper.BOW);
		fells(helper, g, player);
		check(helper, !g.unmasked && !g.activated() && machines(helper, g, true).isEmpty(), "in the usual trial there should be no machines, and he should be beaten");
		g.discard();
		helper.succeed();
	}

	@GameTest
	public void tradesPlacesTwice(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		means(g, player);
		g.unmasked = true;
		g.setStage(TheGatekeeper.THIRD);
		// (past the halfway stop every great foe has, when nothing can hurt it: BossTurns)
		g.addTag("jaymoskingdoms.turned");
		for (int i = 1; i <= TheGatekeeper.TRADES; i++) {
			final FalseGatekeeper m = g.falseSelf(helper.getLevel(), helper.absoluteVec(new Vec3(6.5, 1.0, 2.5)), true);
			final Vec3 his = g.position(), its = m.position();
			fells(helper, g, player);
			check(helper, g.activated() && g.traded == i && g.getHealth() > 0.0F, "a machine should have stood in for him (%s times so far)", g.traded);
			check(helper, m.broken() && m.position().distanceTo(his) < 0.1 && g.position().distanceTo(its) < 0.1, "and broken where he was, with him where it was");
			g.teleportTo(his.x, his.y, his.z);
			// (a blow that hard puts him on a knee as well, his eyes off them, and then he parries)
			g.setTarget(player);
		}
		g.falseSelf(helper.getLevel(), helper.absoluteVec(new Vec3(6.5, 1.0, 2.5)), true);
		fells(helper, g, player);
		check(helper, g.traded == TheGatekeeper.TRADES && g.behaviorState() == TheGatekeeper.CROWN && machines(helper, g, false).isEmpty(),
			"the third time nothing should stand in for him, and the last of them should come apart (doing %s)", g.behaviorState());
		machines(helper, g, true).forEach(Entity::discard);
		machines(helper, g, false).forEach(Entity::discard);
		g.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 120)
	public void machinesOnlyBreak(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		means(g, player);
		g.unmasked = true;
		final FalseGatekeeper beaten = g.falseSelf(helper.getLevel(), helper.absoluteVec(new Vec3(6.5, 1.0, 2.5)), true);
		final FalseGatekeeper old = g.falseSelf(helper.getLevel(), helper.absoluteVec(new Vec3(2.5, 1.0, 6.5)), true);
		check(helper, !BossBars.boss(beaten) && BossBars.boss(g), "a machine is no boss, and he is");
		fells(helper, beaten, player);
		check(helper, beaten.broken() && !beaten.isRemoved(), "beaten, its hood should split");
		old.age = FalseGatekeeper.LASTS;
		helper.succeedWhen(() -> {
			player.setHealth(player.getMaxHealth());
			check(helper, beaten.isRemoved() && old.isRemoved(), "both should have come apart, one beaten and one with its time up");
			check(helper, helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(beaten.blockPosition()).inflate(4.0)).isEmpty(), "with nothing to pick up");
			check(helper, g.activated() && !TheGatekeeper.permitted(player), "and he shouldn't be beaten by it");
			g.discard();
		});
	}

	@GameTest(maxTicks = 60)
	public void machinesHaveTheirOwnMoves(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		means(g, player);
		g.unmasked = true;
		final FalseGatekeeper m = g.falseSelf(helper.getLevel(), helper.absoluteVec(new Vec3(2.5, 1.0, 5.5)), true);
		// (he keeps out of it)
		g.setNoAi(true);
		m.setTarget(player);
		m.moves().start(FalseGatekeeper.SONIC);
		helper.succeedWhen(() -> {
			check(helper, player.hasEffect(MobEffects.NAUSEA), "its cry should have left them reeling (doing %s, %s in, %s off)", m.behaviorState(), m.behaviorTicks(), m.distanceTo(player));
			m.discard();
			g.discard();
		});
	}

	/** What lies about him that a black wreath is seen in: the one he threw, which nobody can take up, or the one that's been won. */
	private static List<ItemEntity> wreaths(final TheGatekeeper g, final boolean won) {
		return g.level().getEntitiesOfClass(ItemEntity.class, g.getBoundingBox().inflate(16.0),
			e -> e.isAlive() && !e.getItem().isEmpty() && ItemStack.isSameItem(e.getItem(), PowersCompat.eclipseLook()) && e.hasGlowingTag() == won);
	}

	/** (Off by themselves: there's one black wreath in a world.) */
	@GameTest(maxTicks = 400, environment = "jaymoskingdoms-test:kingslayer")
	public void threeStagesAndTheKingslayer(final GameTestHelper helper) {
		final boolean powers = FabricLoader.getInstance().isModLoaded("jaymospowers");
		if (powers) {
			check(helper, !WreathTests.out(helper, "ECLIPSE", true) && WreathTests.gatekeepers(helper), "with nobody wearing it, the black wreath should be his, and no star's");
		}
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		check(helper, g.stage() == TheGatekeeper.FIRST && !g.wreathed(), "waiting at his gate he should be in black, with no wreath");
		means(g, player);
		check(helper, g.stage() == TheGatekeeper.FIRST && g.wreathed(), "and so when it starts, with the wreath on");
		// (past the halfway stop every great foe has: BossTurns)
		g.addTag("jaymoskingdoms.turned");
		fells(helper, g, player);
		check(helper, g.stage() == TheGatekeeper.SECOND && !g.suited(), "stepped out, he should be in white");
		g.behaviors().start(TheGatekeeper.BOW);
		g.setTarget(player);
		fells(helper, g, player);
		check(helper, g.stage() == TheGatekeeper.THIRD && g.suited() && g.behaviorState() == TheGatekeeper.WREATHE, "then he should call the wreath's suit (stage %s, doing %s)", g.stage(), g.behaviorState());
		check(helper, Math.abs(g.getHealth() - TheGatekeeper.EARNEST_HEALTH * TheGatekeeper.WREATHES) < 0.5, "with a third of him left, not %s", g.getHealth());
		final float left = g.getHealth();
		fells(helper, g, player);
		check(helper, g.getHealth() == left, "nothing should reach him while it closes");
		g.traded = TheGatekeeper.TRADES;
		g.behaviors().start(TheGatekeeper.BOW);
		g.setTarget(player);
		fells(helper, g, player);
		check(helper, g.activated() && g.behaviorState() == TheGatekeeper.CROWN && !g.suited(), "the blow that would have beaten him should break the suit (doing %s, %s left)", g.behaviorState(), g.getHealth());
		final boolean[] beaten = new boolean[1];
		helper.onEachTick(() -> player.setHealth(player.getMaxHealth()));
		helper.succeedWhen(() -> {
			if (!beaten[0]) {
				check(helper, g.stage() == TheGatekeeper.KING && g.behaviorState() != TheGatekeeper.CROWN, "wait for it (stage %s, doing %s, %s in)", g.stage(), g.behaviorState(), g.behaviorTicks());
				check(helper, Math.abs(g.getHealth() - TheGatekeeper.EARNEST_HEALTH * TheGatekeeper.KING_HEALTH) < 0.5 && g.barShare() > 0.99F, "he should have got up with his bar full, not %s", g.getHealth());
				check(helper, !g.wreathed() && !g.getDisplayName().equals(g.getType().getDescription()), "with the wreath gone and another name (%s)", g.getDisplayName());
				if (powers) {
					check(helper, g.thrownAt != null && wreaths(g, false).size() == 1 && wreaths(g, false).get(0).hasPickUpDelay(), "the wreath should lie there, and not be theirs yet (%s of them, at %s)",
						wreaths(g, false).size(), g.thrownAt);
				}
				check(helper, !g.behaviors().get(TheGatekeeper.CALL).canStart(g, true) && !g.behaviors().get(TheGatekeeper.ABSORB).canStart(g, true), "and he should need no machines now");
				// what's saved of him mid-fight
				final TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
				g.addAdditionalSaveData(out);
				final TheGatekeeper again = StarlightBosses.THE_GATEKEEPER.create(helper.getLevel(), EntitySpawnReason.LOAD);
				again.readAdditionalSaveData(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), out.buildResult()));
				check(helper, again.stage() == TheGatekeeper.KING && again.earnest() && java.util.Objects.equals(again.thrownAt, g.thrownAt), "loaded again he should be as he was, not at stage %s", again.stage());
				g.behaviors().start(TheGatekeeper.BOW);
				g.setTarget(player);
				check(helper, !powers || !finish(player), "his Rig finish shouldn't be theirs before he's beaten");
				fells(helper, g, player);
				check(helper, !g.activated() && !g.earnest(), "and now he should be beaten (doing %s, %s left)", g.behaviorState(), g.getHealth());
				check(helper, !powers || finish(player), "and his Rig finish theirs");
				beaten[0] = true;
			}
			if (powers) {
				check(helper, wreaths(g, false).isEmpty() && wreaths(g, true).size() == 1 && WreathTests.out(helper, "ECLIPSE", false), "the wreath itself should be there for them, once (%s to take, %s not)",
					wreaths(g, true).size(), wreaths(g, false).size());
				wreaths(g, true).forEach(Entity::discard);
				WreathTests.out(helper, "ECLIPSE", true);
			}
			machines(helper, g, true).forEach(Entity::discard);
			g.discard();
		});
	}

	@GameTest(maxTicks = 160)
	public void onlyWithersWhoStaysInTheDark(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		means(g, player);
		g.unmasked = true;
		check(helper, !g.behaviors().get(TheGatekeeper.LONG_DARK).canStart(g, true), "it's the wreath's: he shouldn't have it without the suit");
		g.setStage(TheGatekeeper.THIRD);
		final BlockPos off = helper.absolutePos(new BlockPos(2, 0, 21));
		helper.getLevel().setBlockAndUpdate(off, Blocks.STONE.defaultBlockState());
		final ServerPlayer far = SolmeriTests.visitor(helper, new Vec3(2.5, 1.0, 21.5));
		g.setTarget(player);
		g.behaviors().start(TheGatekeeper.LONG_DARK);
		helper.onEachTick(() -> player.setHealth(player.getMaxHealth()));
		helper.succeedWhen(() -> {
			check(helper, player.hasEffect(MobEffects.WITHER) && player.hasEffect(MobEffects.DARKNESS), "who's in it should wither (it's at %s, them %s)", g.darkAt, player.position());
			check(helper, !far.hasEffect(MobEffects.WITHER) && !far.hasEffect(MobEffects.DARKNESS), "and nobody %s blocks off", far.distanceTo(g));
			helper.getLevel().setBlockAndUpdate(off, Blocks.AIR.defaultBlockState());
			g.discard();
		});
	}

	/** One of his spells begun in his real fight, and nothing else after it: once it's done he only stands there. */
	private static void casts(final GameTestHelper helper, final TheGatekeeper g, final ServerPlayer player, final int spell) {
		means(g, player);
		g.setOnGround(true);
		g.setTarget(player);
		g.behaviors().start(spell);
		helper.onEachTick(() -> {
			if (!g.isRemoved() && g.behaviorState() != spell && (spell != TheGatekeeper.FIELD || g.behaviorState() != TheGatekeeper.REEL)) {
				g.setBehaviorState(TheGatekeeper.REEL);
				g.setBehaviorTicks(0);
			}
		});
	}

	/** Whether {@code player} has been hurt since last asked; they're whole again after, and can be hurt again at once. */
	private static boolean struck(final ServerPlayer player) {
		final boolean hurt = player.getHealth() < player.getMaxHealth();
		player.setHealth(player.getMaxHealth());
		player.damageCooldownTime = 0;
		return hurt;
	}

	@GameTest
	public void spellsAreForHisRealFight(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(6.2, 1.0, 6.2));
		sets(g, player, TheGatekeeper.BOW);
		g.setOnGround(true);
		final int[] spells = {TheGatekeeper.BLAST, TheGatekeeper.STORM, TheGatekeeper.FIELD, TheGatekeeper.DECREE};
		for (final int spell : spells) {
			check(helper, !g.behaviors().get(spell).canStart(g, true), "he shouldn't have %s in his usual trial", spell);
		}
		g.setEarnest(true);
		for (final int spell : spells) {
			check(helper, g.behaviors().get(spell).canStart(g, true) && !g.behaviors().get(spell).canStart(g, false), "but %s in his real fight, once it's rested (them %s off)", spell, g.distanceTo(player));
		}
		g.unmasked = true;
		g.guardRest = 1;
		check(helper, !g.behaviors().get(TheGatekeeper.FIELD).canStart(g, true) && !g.behaviors().get(TheGatekeeper.ABSORB).canStart(g, true), "nothing keeps him from harm twice running");
		g.guardRest = 0;
		check(helper, g.behaviors().get(TheGatekeeper.ABSORB).canStart(g, true), "till he's been open a while");
		g.setStage(TheGatekeeper.KING);
		check(helper, !g.behaviors().get(TheGatekeeper.FIELD).canStart(g, true), "nor does anything as the Kingslayer");
		g.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 80)
	public void blastGoesWhereItWasAimed(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper), other = SolmeriTests.visitor(helper, new Vec3(1.5, 1.0, 6.5));
		other.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		casts(helper, g, player, TheGatekeeper.BLAST);
		final boolean[] hit = new boolean[2];
		helper.onEachTick(() -> {
			hit[0] |= struck(player);
			hit[1] |= struck(other);
		});
		helper.runAfterDelay(TheGatekeeper.BLAST_OUT + 8, () -> {
			check(helper, hit[0], "it should have hit who stood in its line (%s ticks in, them at %s)", g.behaviorTicks(), helper.relativeVec(player.position()));
			check(helper, !hit[1], "and nobody beside it");
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80)
	public void blastMissesWhoStepsAside(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		casts(helper, g, player, TheGatekeeper.BLAST);
		final boolean[] did = new boolean[2];
		helper.onEachTick(() -> {
			if (g.behaviorState() == TheGatekeeper.BLAST && g.behaviorTicks() == TheGatekeeper.BLAST_AIMED + 4) {
				final Vec3 aside = helper.absoluteVec(new Vec3(3.5, 1.0, 6.8));
				player.teleportTo(aside.x, aside.y, aside.z);
				did[0] = true;
			}
			did[1] |= struck(player);
		});
		helper.runAfterDelay(TheGatekeeper.BLAST_OUT + 8, () -> {
			check(helper, did[0] && !did[1], "stepping out of its line once it's drawn should be enough (stepped %s, hit %s)", did[0], did[1]);
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 160)
	public void volleyClosesOnThem(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final Vec3 at = helper.absoluteVec(new Vec3(0.6, 1.0, 0.6));
		g.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(7.2, 1.0, 7.2));
		casts(helper, g, player, TheGatekeeper.VOLLEY);
		final java.util.Set<Integer> bolts = new java.util.HashSet<>();
		final int[] hits = {0, 0};
		helper.onEachTick(() -> {
			final List<MysticBolt> now = helper.getLevel().getEntitiesOfClass(MysticBolt.class, new AABB(at, at).inflate(40.0), b -> b.getOwner() == g);
			now.forEach(b -> bolts.add(b.getId()));
			hits[1] = now.size();
			hits[0] += struck(player) ? 1 : 0;
		});
		helper.succeedWhen(() -> {
			check(helper, bolts.size() == TheGatekeeper.BOLTS && hits[1] == 0, "%s bolts, and every one gone at the end: %s seen, %s left", TheGatekeeper.BOLTS, bolts.size(), hits[1]);
			check(helper, hits[0] >= 4, "who stands still should be hit by most of them: %s", hits[0]);
			g.discard();
		});
	}

	@GameTest(maxTicks = 240)
	public void stormStrikesOnlyWhereItsMarked(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper), other = SolmeriTests.visitor(helper, new Vec3(0.7, 1.0, 6.5));
		other.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		casts(helper, g, player, TheGatekeeper.STORM);
		final int[] hits = new int[2];
		final boolean[] began = new boolean[1];
		helper.onEachTick(() -> {
			began[0] |= !g.strikes.isEmpty();
			hits[0] += struck(player) ? 1 : 0;
			hits[1] += struck(other) ? 1 : 0;
		});
		helper.succeedWhen(() -> {
			check(helper, began[0] && g.stormLeft == 0 && g.strikes.isEmpty(), "it should come, and end: %s more, %s marked", g.stormLeft, g.strikes.size());
			check(helper, hits[0] >= TheGatekeeper.STRIKES - 1, "each strike should hit who never moves: %s", hits[0]);
			check(helper, hits[1] == 0, "and nobody %s blocks from there: %s", other.distanceTo(player), hits[1]);
			g.discard();
		});
	}

	@GameTest(maxTicks = 120)
	public void fieldBreaksAndLeavesHimReeling(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		casts(helper, g, player, TheGatekeeper.FIELD);
		helper.runAfterDelay(TheGatekeeper.FIELD_UP + 10, () -> {
			check(helper, g.fielded(), "it should be up (%s, %s)", g.behaviorState(), g.behaviorTicks());
			g.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 20.0F);
			check(helper, g.getHealth() == g.getMaxHealth() && g.field < TheGatekeeper.FIELD_STRENGTH && g.fielded(), "a blow should only wear it (%s left in it, %s in him)", g.field, g.getHealth());
			fells(helper, g, player);
			check(helper, g.getHealth() == g.getMaxHealth() && g.behaviorState() == TheGatekeeper.REEL, "the one that breaks it leaves him reeling, and no worse (%s, doing %s)", g.getHealth(), g.behaviorState());
		});
		helper.runAfterDelay(TheGatekeeper.FIELD_UP + 16, () -> {
			g.damageCooldownTime = 0;
			g.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 10.0F);
			check(helper, g.getHealth() < g.getMaxHealth(), "and then he should be hurt by a blow");
			check(helper, g.guardRest > 0, "and not be kept from harm again for a while");
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 220)
	public void fieldBurstsAndIsGone(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		casts(helper, g, player, TheGatekeeper.FIELD);
		final boolean[] hit = new boolean[2];
		helper.onEachTick(() -> {
			final boolean struck = struck(player);
			hit[g.behaviorTicks() < TheGatekeeper.FIELD_UP + TheGatekeeper.FIELD_TICKS ? 0 : 1] |= struck;
		});
		helper.runAfterDelay(TheGatekeeper.FIELD_UP + TheGatekeeper.FIELD_TICKS + 8, () -> {
			check(helper, !hit[0] && hit[1], "nobody %s off should be hurt till it bursts, and then they should (%s, %s)", g.distanceTo(player), hit[0], hit[1]);
			g.damageCooldownTime = 0;
			// (whoever it burst on may be startled still, Surprise: a friend steps in)
			final ServerPlayer friend = SolmeriTests.visitor(helper, new Vec3(6.5, 1.0, 2.5));
			final boolean hurt = g.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(friend), 10.0F);
			check(helper, !g.fielded() && g.getHealth() < g.getMaxHealth(), "and it's gone: a blow should land (%s, %s left, doing %s, %s ticks in, after %s, them %s)", hurt, g.getHealth(),
				g.behaviorState(), g.behaviorTicks(), g.getTarget(), player.entityTags());
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 100)
	public void decreeIsHeardOnlyNear(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		final BlockPos off = helper.absolutePos(new BlockPos(2, 0, 21));
		helper.getLevel().setBlockAndUpdate(off, Blocks.STONE.defaultBlockState());
		final ServerPlayer far = SolmeriTests.visitor(helper, new Vec3(2.5, 1.0, 21.5));
		far.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		final Mob beast = helper.spawn(EntityTypes.COW, new BlockPos(6, 1, 2));
		casts(helper, g, player, TheGatekeeper.DECREE);
		helper.runAfterDelay(TheGatekeeper.DECREE_SAID + 6, () -> {
			check(helper, player.hasEffect(MobEffects.WEAKNESS) && player.hasEffect(MobEffects.SLOWNESS), "who hears it should be weakened (%s ticks in)", g.behaviorTicks());
			check(helper, !far.hasEffect(MobEffects.WEAKNESS), "and nobody %s blocks off", far.distanceTo(g));
			check(helper, g.cowed.contains(beast), "and a beast should run from it (%s off)", beast.distanceTo(g));
			helper.getLevel().setBlockAndUpdate(off, Blocks.AIR.defaultBlockState());
			beast.discard();
			g.discard();
			helper.succeed();
		});
	}

	/** Stepped out, fighting {@code player} in earnest, with his Power Absorber begun. */
	private static void absorbs(final TheGatekeeper g, final ServerPlayer player) {
		means(g, player);
		g.unmasked = true;
		g.setTarget(player);
		g.behaviors().start(TheGatekeeper.ABSORB);
	}

	/** How far into it he is (ticks since it opened); 1000 once he's doing something else. */
	private static int into(final TheGatekeeper g) {
		return g.behaviorState() == TheGatekeeper.ABSORB ? g.behaviorTicks() - TheGatekeeper.ABSORB_OPEN : 1000;
	}

	@GameTest(maxTicks = 300)
	public void takesInBlowsAndLetsThemOut(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		absorbs(g, player);
		final float[] seen = {-1.0F, -1.0F, -1.0F};
		final String[] how = {""};
		helper.onEachTick(() -> {
			final int into = into(g);
			if (into == 20 && seen[0] < 0.0F) {
				fells(helper, g, player);
				seen[0] = g.absorbed;
				check(helper, g.absorbing() && g.getHealth() == g.getMaxHealth(), "nothing should hurt him while it's open (%s left)", g.getHealth());
			} else if (into == TheGatekeeper.ABSORB_TICKS - 2) {
				player.setHealth(player.getMaxHealth());
			} else if (into > TheGatekeeper.ABSORB_TICKS + 2 && into < 1000 && seen[1] < 0.0F) {
				seen[1] = player.getHealth() / player.getMaxHealth();
				final float left = g.getHealth();
				g.damageCooldownTime = 0;
				// (whoever fed him may be startled still, Surprise: a friend steps in)
				final ServerPlayer friend = SolmeriTests.visitor(helper, new Vec3(6.5, 1.0, 2.5));
				final boolean hurt = g.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(friend), 8.0F);
				seen[2] = left - g.getHealth();
				how[0] = hurt + ", after " + g.getTarget() + ", " + left + " left, them " + player.entityTags() + ", " + player.getHealth();
			}
		});
		helper.succeedWhen(() -> {
			check(helper, seen[1] >= 0.0F, "wait for it (%s ticks in, doing %s)", into(g), g.behaviorState());
			check(helper, seen[0] == TheGatekeeper.ABSORB_MOST, "one huge blow should fill him, and no more than that: %s", seen[0]);
			check(helper, seen[1] < 1.0F && seen[1] > 0.0F, "what he lets out should hurt whoever fed him, and not kill them: %s of them left", seen[1]);
			check(helper, seen[2] > 0.0F, "and then, spent, he should be hurt by a blow (%s)", how[0]);
			g.discard();
		});
	}

	@GameTest(maxTicks = 300)
	public void letsNothingOutUnfed(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		absorbs(g, player);
		final boolean[] hurt = new boolean[1];
		helper.onEachTick(() -> {
			final int into = into(g);
			if (into == TheGatekeeper.ABSORB_TICKS - 2) {
				player.setHealth(player.getMaxHealth());
			} else if (into > TheGatekeeper.ABSORB_TICKS - 2 && into < TheGatekeeper.ABSORB_TICKS + 5) {
				hurt[0] |= player.getHealth() < player.getMaxHealth();
			}
		});
		helper.succeedWhen(() -> {
			check(helper, into(g) == 1000, "wait for it");
			check(helper, !hurt[0], "left alone, he should have nothing to let out");
			g.discard();
		});
	}

	/** (Off by themselves: he'd draw on any other test's wreath near.) */
	@GameTest(maxTicks = 300, environment = "jaymoskingdoms-test:absorber")
	public void drainsWreathsNear(final GameTestHelper helper) throws ReflectiveOperationException {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			helper.succeed();
			return;
		}
		final TheGatekeeper g = keeper(helper);
		check(helper, !g.behaviors().get(TheGatekeeper.ABSORB).canStart(g, true), "he shouldn't use it with nobody to fight");
		// (neither is one WreathTests wears: there's one of each in a world, and a second does nothing)
		final ServerPlayer near = WreathTests.wearer(helper, new Vec3(5.5, 1.0, 5.5), "indigo_mercy");
		final BlockPos off = helper.absolutePos(new BlockPos(2, 0, 21));
		helper.getLevel().setBlockAndUpdate(off, Blocks.STONE.defaultBlockState());
		final ServerPlayer far = WreathTests.wearer(helper, new Vec3(2.5, 1.0, 21.5), "ashen_eclipse");
		absorbs(g, near);
		final int[] charge = {WreathTests.charge(near), WreathTests.charge(far)};
		helper.succeedWhen(() -> {
			near.setHealth(near.getMaxHealth());
			check(helper, into(g) >= TheGatekeeper.ABSORB_TICKS, "wait for it");
			final int lost = charge[0] - WreathTests.charge(near), lostFar = charge[1] - WreathTests.charge(far);
			check(helper, lost >= 8 * TheGatekeeper.ABSORB_DRAINS && lost < 9 * TheGatekeeper.ABSORB_DRAINS, "eight seconds should take 64%% of a wreath, not %s of 1000", lost);
			check(helper, lostFar < 20, "and nothing of one %s blocks off, not %s", far.distanceTo(g), lostFar);
			helper.getLevel().setBlockAndUpdate(off, Blocks.AIR.defaultBlockState());
			helper.getLevel().getServer().getPlayerList().remove(near);
			helper.getLevel().getServer().getPlayerList().remove(far);
			g.discard();
		});
	}

	@GameTest
	public void onlyTheRealOneAbsorbs(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer player = player(helper);
		sets(g, player, TheGatekeeper.BOW);
		g.setOnGround(true);
		final Behaviors.Phase<TheGatekeeper> absorb = g.behaviors().get(TheGatekeeper.ABSORB);
		check(helper, !absorb.canStart(g, true), "not in his usual trial");
		g.setEarnest(true);
		check(helper, !absorb.canStart(g, true), "nor while it's a machine they fight");
		g.unmasked = true;
		check(helper, absorb.canStart(g, true) && !absorb.canStart(g, false), "only once he's stepped out himself, and rested");
		check(helper, g.falseSelf(helper.getLevel(), helper.absoluteVec(new Vec3(6.5, 1.0, 2.5)), true).moves().get(TheGatekeeper.ABSORB) == null, "and never a machine");
		machines(helper, g, false).forEach(Entity::discard);
		g.discard();
		helper.succeed();
	}

	@GameTest
	public void goForWearersFirst(final GameTestHelper helper) {
		final TheGatekeeper g = keeper(helper);
		final ServerPlayer his = player(helper), near = SolmeriTests.visitor(helper, new Vec3(3.5, 1.0, 2.5)), wearer = SolmeriTests.visitor(helper, new Vec3(7.5, 1.0, 7.5));
		final List<ServerPlayer> all = List.of(his, near, wearer);
		check(helper, FalseGatekeeper.picks(all, g, p -> false, p -> p == wearer, p -> p == his) == wearer, "a wreath's wearer first, however far");
		check(helper, FalseGatekeeper.picks(all, g, p -> p == wearer, p -> p == wearer, p -> p == his) == near, "one that's taken is left to the other, and his own foe to him");
		check(helper, FalseGatekeeper.picks(List.of(his), g, p -> true, p -> false, p -> true) == his, "and with nobody else there, his foe");
		g.discard();
		helper.succeed();
	}

	@GameTest
	public void hisGateStands(final GameTestHelper helper) {
		final BlockPos ground = helper.absolutePos(new BlockPos(4, 1, 4));
		check(helper, GatekeeperGate.raise(helper.getLevel(), ground), "his gate should go up");
		int spawners = 0;
		for (final BlockPos pos : BlockPos.betweenClosed(ground.offset(-8, 0, -8), ground.offset(8, 9, 8))) {
			if (helper.getLevel().getBlockState(pos).is(StarlightBosses.GATEKEEPER_SPAWNER)) {
				spawners++;
				helper.getLevel().setBlockAndUpdate(pos.immutable(), Blocks.AIR.defaultBlockState());
			}
		}
		check(helper, spawners == 1, "he should wait at it, once, not %s times", spawners);
		helper.succeed();
	}
}
