package com.jaymoskingdoms.starlight.boss;

import static com.jaymoskingdoms.starlight.boss.GatekeeperSpellTests.casts;
import static com.jaymoskingdoms.starlight.boss.GatekeeperSpellTests.check;
import static com.jaymoskingdoms.starlight.boss.GatekeeperSpellTests.keeper;
import static com.jaymoskingdoms.starlight.boss.GatekeeperSpellTests.struck;
import static com.jaymoskingdoms.starlight.boss.GatekeeperSpellTests.visitor;

import com.jaymoskingdoms.SolmeriTests;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The seven spells the Gatekeeper keeps for last ({@link GatekeeperLastSpells}). The far-reaching ones each run by themselves, so they can't reach another test's players, and none is in the batches everything else shares. */
public final class GatekeeperLastSpellTests {
	private static TheGatekeeper late(final GameTestHelper helper, final ServerPlayer player, final double x, final double z, final int stage) {
		final TheGatekeeper g = keeper(helper, player, x, z);
		// (past the halfway stop every great foe has: BossTurns)
		g.addTag("jaymoskingdoms.turned");
		g.setStage(stage);
		g.setHealth(g.getMaxHealth() * 0.25F);
		return g;
	}

	@GameTest(environment = "jaymoskingdoms-test:gatekeeper_last")
	public void hasOneThatStopsThem(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 6.2, 6.2);
		final TheGatekeeper g = late(helper, player, 2.5, 2.5, TheGatekeeper.THIRD);
		int seen = 0;
		for (int i = 0; i < 40; i++) {
			g.spells.draws(RandomSource.create(i));
			final long stops = GatekeeperSpells.STOPS.stream().filter(g.spells::has).count();
			check(helper, stops == 1, "one of the three that stop somebody, not %s", stops);
			check(helper, GatekeeperSpells.LASTS.stream().allMatch(g.spells::has), "and both of the others");
			check(helper, GatekeeperSpells.KINGS.stream().noneMatch(g.spells::has), "but not yet the Kingslayer's");
			for (final int spell : GatekeeperSpells.STOPS) {
				seen |= g.spells.has(spell) ? GatekeeperSpells.bit(spell) : 0;
			}
		}
		check(helper, Integer.bitCount(seen) == 3, "and each of the three in some fight");
		// a fight begun before he had any of these
		g.spells.drawn = 3;
		check(helper, g.spells.has(TheGatekeeper.RAY) && (g.spells.drawn & 3) == 3, "one saved from before should be given them, and keep what he had");
		g.spells.drawn = -1;
		check(helper, g.behaviors().get(TheGatekeeper.RAY).canStart(g, true), "he should have the ray");
		g.behaviors().start(TheGatekeeper.RAY);
		check(helper, !g.behaviors().get(TheGatekeeper.EDICT).canStart(g, true), "but no other of the seven straight after it");
		g.spells.lastRest = 0;
		check(helper, g.behaviors().get(TheGatekeeper.EDICT).canStart(g, true), "only once that's a while ago");
		g.spells.holdRest = 1;
		for (final int spell : GatekeeperSpells.STOPS) {
			check(helper, !g.behaviors().get(spell).canStart(g, true), "and not %s so soon after another that holds", spell);
		}
		g.setStage(TheGatekeeper.KING);
		check(helper, GatekeeperSpells.KINGS.stream().allMatch(g.spells::has), "the Kingslayer has his own two");
		g.setStage(TheGatekeeper.SECOND);
		check(helper, !g.spells.has(TheGatekeeper.RAY), "and in white he has none of them");
		g.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 280, environment = "jaymoskingdoms-test:gatekeeper_ray")
	public void aWallStopsTheRay(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 6.5, 6.5);
		final TheGatekeeper g = late(helper, player, 1.5, 1.5, TheGatekeeper.THIRD);
		SolmeriTests.hearth(player, false);
		casts(helper, g, TheGatekeeper.RAY);
		final float[] took = new float[1];
		helper.onEachTick(() -> {
			took[0] = Math.max(took[0], player.getMaxHealth() - player.getHealth());
			struck(player);
		});
		// up only once its line has stopped following them
		helper.runAfterDelay(GatekeeperLastSpells.RAY_AIMED + 6, () -> wall(helper, true));
		helper.runAfterDelay(GatekeeperLastSpells.RAY_OUT + 10, () -> {
			check(helper, took[0] == 0.0F, "behind a wall nothing should reach them, not %s", took[0]);
			wall(helper, false);
			g.behaviors().start(TheGatekeeper.RAY);
		});
		helper.runAfterDelay(GatekeeperLastSpells.RAY_OUT * 2 + 24, () -> {
			// (what they've earned of Toughness takes a little off it)
			final float share = took[0] / player.getMaxHealth();
			check(helper, share > 0.27F && share < 0.34F, "with nothing in its way it should take a third of them, not %s of %s", took[0], player.getMaxHealth());
			SolmeriTests.hearth(player, true);
			took[0] = 0.0F;
			g.behaviors().start(TheGatekeeper.RAY);
		});
		helper.runAfterDelay(GatekeeperLastSpells.RAY_OUT * 3 + 38, () -> {
			final float share = took[0] / player.getMaxHealth();
			check(helper, share > 0.1F && share <= 0.201F, "in Hearth no one hit takes more than a fifth of them, and this took %s of %s", took[0], player.getMaxHealth());
			g.discard();
			helper.succeed();
		});
	}

	private static void wall(final GameTestHelper helper, final boolean up) {
		for (int y = 1; y <= 3; y++) {
			for (int i = 2; i <= 5; i++) {
				helper.setBlock(new BlockPos(i, y, 7 - i), up ? Blocks.STONE : Blocks.AIR);
				helper.setBlock(new BlockPos(i, y, 8 - i), up ? Blocks.STONE : Blocks.AIR);
			}
		}
	}

	@GameTest(maxTicks = 140, environment = "jaymoskingdoms-test:gatekeeper_last")
	public void stasisHolds(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = late(helper, player, 2.5, 2.5, TheGatekeeper.THIRD);
		casts(helper, g, TheGatekeeper.STASIS);
		final int[] held = new int[1];
		final boolean[] hurt = new boolean[2];
		helper.onEachTick(() -> {
			final boolean pinned = GatekeeperSpells.pinned(player);
			held[0] += pinned ? 1 : 0;
			final boolean now = struck(player);
			hurt[0] |= now && pinned;
			hurt[1] |= now;
		});
		helper.runAfterDelay(100, () -> {
			check(helper, held[0] > 20 && held[0] <= GatekeeperSpells.HELD + 1, "it should stop who stood there about a second and a half: %s ticks", held[0]);
			check(helper, hurt[1] && !hurt[0], "and hurt them as time comes back, not before (hurt %s, before %s)", hurt[1], hurt[0]);
			check(helper, !GatekeeperSpells.pinned(player) && g.spells.held.isEmpty() && g.spells.grounds.isEmpty(), "and be over");
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 140, environment = "jaymoskingdoms-test:gatekeeper_edict")
	public void edictStopsWhoMoves(final GameTestHelper helper) {
		final ServerPlayer still = visitor(helper, 5.5, 5.5), walks = visitor(helper, 1.0, 6.5);
		final TheGatekeeper g = late(helper, still, 2.5, 2.5, TheGatekeeper.THIRD);
		casts(helper, g, TheGatekeeper.EDICT);
		final int[] t = new int[1], held = new int[2];
		final AbstractArrow[] arrow = new AbstractArrow[1];
		helper.onEachTick(() -> {
			if (t[0]++ < GatekeeperLastSpells.EDICT_SEES + 4 && !GatekeeperSpells.pinned(walks)) {
				final Vec3 to = helper.absoluteVec(new Vec3(1.0 + t[0] * 0.08, 1.0, 6.5));
				walks.teleportTo(to.x, to.y, to.z);
			}
			if (t[0] == GatekeeperLastSpells.EDICT_SAID - 6) {
				arrow[0] = EntityTypes.ARROW.create(helper.getLevel(), EntitySpawnReason.EVENT);
				final Vec3 from = helper.absoluteVec(new Vec3(0.5, 7.0, 0.5));
				arrow[0].snapTo(from.x, from.y, from.z, 0.0F, 0.0F);
				arrow[0].setDeltaMovement(0.4, 0.2, 0.4);
				helper.getLevel().addFreshEntity(arrow[0]);
			}
			held[0] += GatekeeperSpells.pinned(still) ? 1 : 0;
			held[1] += GatekeeperSpells.pinned(walks) ? 1 : 0;
		});
		helper.runAfterDelay(GatekeeperLastSpells.EDICT_SEES + 1, () ->
			check(helper, arrow[0].isRemoved() || arrow[0].getDeltaMovement().horizontalDistance() < 0.1, "an arrow in the air should have stopped: %s", arrow[0].getDeltaMovement()));
		helper.runAfterDelay(110, () -> {
			check(helper, held[0] == 0, "who stood still shouldn't be stopped (%s ticks)", held[0]);
			check(helper, held[1] > 20 && held[1] <= GatekeeperSpells.HELD + 1, "who walked should, and not for long (%s ticks)", held[1]);
			arrow[0].discard();
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 140, environment = "jaymoskingdoms-test:gatekeeper_petrify")
	public void petrifyTakesWhosBeforeHim(final GameTestHelper helper) {
		final ServerPlayer before = visitor(helper, 6.0, 6.0), behind = visitor(helper, 0.8, 0.8), beside = visitor(helper, 6.5, 0.8);
		final TheGatekeeper g = late(helper, before, 2.8, 2.8, TheGatekeeper.THIRD);
		casts(helper, g, TheGatekeeper.PETRIFY);
		final int[] held = new int[3];
		helper.onEachTick(() -> {
			held[0] += GatekeeperSpells.pinned(before) ? 1 : 0;
			held[1] += GatekeeperSpells.pinned(behind) ? 1 : 0;
			held[2] += GatekeeperSpells.pinned(beside) ? 1 : 0;
		});
		helper.runAfterDelay(100, () -> {
			check(helper, held[0] > 20 && held[0] <= GatekeeperSpells.HELD + 1, "who's before him should be stone a moment (%s ticks)", held[0]);
			check(helper, held[1] == 0 && held[2] == 0, "and nobody behind or beside him (%s, %s)", held[1], held[2]);
			check(helper, before.getHealth() < before.getMaxHealth(), "and it should hurt as it breaks");
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 120, environment = "jaymoskingdoms-test:gatekeeper_unmake")
	public void unmakesOnlyWildMonsters(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = late(helper, player, 2.5, 2.5, TheGatekeeper.THIRD);
		// (what a test spawns is there to stay: this one isn't)
		final Mob wild = EntityTypes.HUSK.create(helper.getLevel(), EntitySpawnReason.NATURAL);
		final Vec3 at = helper.absoluteVec(new Vec3(6.5, 1.0, 4.5));
		wild.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		helper.getLevel().addFreshEntity(wild);
		// (and again: a floor with a gap under it is a roof to OffRoofs, which puts whoever comes to it down somewhere near)
		wild.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		final Mob named = EntityTypes.HUSK.create(helper.getLevel(), EntitySpawnReason.NATURAL);
		named.setCustomName(net.minecraft.network.chat.Component.literal("Harl"));
		named.snapTo(at.x, at.y, at.z + 2.0, 0.0F, 0.0F);
		helper.getLevel().addFreshEntity(named);
		named.snapTo(at.x, at.y, at.z + 2.0, 0.0F, 0.0F);
		// (one of MCA's own: it puts one in a plain villager's place, and that one isn't there to look at)
		final Villager villager = net.conczin.mca.entity.VillagerFactory.newVillager(helper.getLevel()).withPosition(at).withAge(0).build(EntitySpawnReason.EVENT);
		villager.setPersistenceRequired();
		helper.getLevel().addFreshEntity(villager);
		final List<Mob> safe = List.of(named, helper.spawn(EntityTypes.HUSK, new BlockPos(1, 1, 6)), helper.spawn(EntityTypes.WOLF, new BlockPos(3, 1, 6)),
			villager, helper.spawn(EntityTypes.HORSE, new BlockPos(1, 1, 4)), helper.spawn(EntityTypes.IRON_GOLEM, new BlockPos(4, 1, 1)));
		for (final Mob m : safe) {
			check(helper, !GatekeeperLastSpells.unmakes(g, m), "never %s", m);
		}
		check(helper, GatekeeperLastSpells.unmakes(g, wild), "a wild monster, yes");
		// (or the golem would have it first)
		safe.forEach(m -> m.setNoAi(true));
		// (all where he could have them, wherever they were put as they came in)
		final Vec3[] spots = {new Vec3(6.5, 1.0, 6.5), new Vec3(6.5, 1.0, 2.5), new Vec3(1.5, 1.0, 6.5), new Vec3(3.5, 1.0, 6.5), new Vec3(1.5, 1.0, 4.5), new Vec3(4.5, 1.0, 1.5)};
		for (int i = 0; i < spots.length; i++) {
			final Vec3 to = helper.absoluteVec(spots[i]);
			safe.get(i).snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
		}
		final float had = g.getHealth();
		casts(helper, g, TheGatekeeper.UNMAKE);
		final boolean[] hurt = new boolean[1];
		final String[] left = {""};
		helper.onEachTick(() -> {
			if (!wild.isRemoved() && g.behaviorState() != TheGatekeeper.UNMAKE && left[0].isEmpty()) {
				left[0] = "it at " + helper.relativeVec(wild.position()) + ", " + wild.getHealth() + " in it, no AI " + wild.isNoAi() + ", rides " + wild.getVehicle() + ", under " + wild.getPassengers()
					+ ", stays " + wild.isPersistenceRequired();
			}
			if (wild.isRemoved()) {
				hurt[0] |= player.getHealth() < player.getMaxHealth();
			} else {
				struck(player);
			}
		});
		helper.runAfterDelay(60, () -> {
			check(helper, wild.isRemoved(), "it should be gone (he left off with %s)", left[0]);
			check(helper, g.getHealth() > had, "and what it was in him (%s, from %s)", g.getHealth(), had);
			check(helper, hurt[0], "and whoever stood near it hurt (%s off it)", player.position().distanceTo(wild.position()));
			for (final Mob m : safe) {
				check(helper, !m.isRemoved(), "and still never %s (%s)", m, m.getRemovalReason());
			}
			safe.forEach(Entity::discard);
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 260, environment = "jaymoskingdoms-test:gatekeeper_godsun")
	public void godsunLeavesTheShade(final GameTestHelper helper) {
		final ServerPlayer open = visitor(helper, 5.5, 5.5), shade = visitor(helper, 1.5, 6.5);
		final TheGatekeeper g = late(helper, open, 2.5, 2.5, TheGatekeeper.KING);
		for (int x = 0; x <= 2; x++) {
			for (int z = 4; z <= 7; z++) {
				helper.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
			}
		}
		casts(helper, g, TheGatekeeper.GODSUN);
		final int[] hits = new int[2];
		helper.onEachTick(() -> {
			hits[0] += struck(open) ? 1 : 0;
			hits[1] += struck(shade) ? 1 : 0;
		});
		helper.runAfterDelay(GatekeeperLastSpells.GODSUN_OUT + 30, () -> check(helper, !g.spells.grounds.isEmpty(), "it should have risen"));
		helper.runAfterDelay(GatekeeperLastSpells.GODSUN_OUT + GatekeeperLastSpells.GODSUN_TICKS + 12, () -> {
			check(helper, hits[0] >= 5, "who's in the open should burn again and again, not %s times", hits[0]);
			check(helper, hits[1] == 0, "and nobody in the shade (%s times)", hits[1]);
			check(helper, g.spells.grounds.isEmpty(), "and it should set");
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 120, environment = "jaymoskingdoms-test:gatekeeper_last")
	public void ascendsAndCantParry(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = late(helper, player, 2.5, 2.5, TheGatekeeper.KING);
		final BlockPos low = new BlockPos(2, 3, 2);
		helper.setBlock(low, Blocks.STONE);
		check(helper, !GatekeeperLastSpells.room(g), "under a low roof he can't");
		helper.setBlock(low, Blocks.AIR);
		check(helper, GatekeeperLastSpells.room(g), "in the open he can");
		casts(helper, g, TheGatekeeper.ASCEND);
		helper.runAfterDelay(GatekeeperLastSpells.ASCEND_OUT + GatekeeperLastSpells.GROWS + 12, () -> {
			check(helper, Math.abs(g.getScale() - (1.0 + GatekeeperLastSpells.TALLER)) < 0.01, "he should be half as tall again and more, not %s", g.getScale());
			g.setBehaviorState(0);
			g.setTarget(player);
			check(helper, !g.parries(helper.getLevel().damageSources().playerAttack(player)), "and no blow turned aside, even between moves");
			g.spells.calms(helper.getLevel());
			check(helper, g.getScale() == 1.0F && g.parries(helper.getLevel().damageSources().playerAttack(player)), "till it's over (%s)", g.getScale());
			g.discard();
			helper.succeed();
		});
	}
}
