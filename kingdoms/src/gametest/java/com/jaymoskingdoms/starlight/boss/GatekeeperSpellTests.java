package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.SolmeriTests;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The ten spells the Gatekeeper has once it's himself ({@link GatekeeperSpells}): each does what it shows, and ends, and nobody's held for long or twice running. */
public final class GatekeeperSpellTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Him at {@code x}, {@code z} on a floor of his own, in his second stage against {@code player}, with every spell. */
	private static TheGatekeeper keeper(final GameTestHelper helper, final ServerPlayer player, final double x, final double z) {
		for (int bx = 0; bx < 8; bx++) {
			for (int bz = 0; bz < 8; bz++) {
				helper.setBlock(new BlockPos(bx, 0, bz), Blocks.STONE);
			}
		}
		final TheGatekeeper g = helper.spawn(StarlightBosses.THE_GATEKEEPER, new BlockPos(2, 1, 2));
		final Vec3 at = helper.absoluteVec(new Vec3(x, 1.0, z));
		g.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		loaded(player);
		g.mobInteract(player, InteractionHand.MAIN_HAND);
		g.answered(player, TheGatekeeper.CHALLENGE);
		g.setTarget(player);
		g.setEarnest(true);
		g.unmasked = true;
		g.setStage(TheGatekeeper.SECOND);
		g.spells.drawn = -1;
		g.setOnGround(true);
		return g;
	}

	private static ServerPlayer visitor(final GameTestHelper helper, final double x, final double z) {
		final ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(x, 1.0, z));
		loaded(player);
		return player;
	}

	private static void loaded(final ServerPlayer player) {
		// (nobody can be hurt until their game has loaded)
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
	}

	/** One spell begun; once it's done he only stands there. */
	private static void casts(final GameTestHelper helper, final TheGatekeeper g, final int spell) {
		g.behaviors().start(spell);
		helper.onEachTick(() -> {
			if (!g.isRemoved() && g.behaviorState() != spell) {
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
	public void hasFiveOfTheTen(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 6.2, 6.2);
		final TheGatekeeper g = keeper(helper, player, 2.5, 2.5);
		final Set<Integer> fights = new HashSet<>();
		for (int i = 0; i < 40; i++) {
			g.spells.draws(RandomSource.create(i));
			final long holds = GatekeeperSpells.HOLDS.stream().filter(g.spells::has).count(), others = GatekeeperSpells.OTHERS.stream().filter(g.spells::has).count();
			check(helper, holds == 2 && others == 3, "two that hold and three others: %s, %s", holds, others);
			fights.add(g.spells.drawn);
		}
		check(helper, fights.size() > 10, "and not the same ones each fight: %s", fights.size());
		g.spells.drawn = -1;
		for (final int spell : new int[] {TheGatekeeper.KNEEL, TheGatekeeper.SHACKLES, TheGatekeeper.CAGE, TheGatekeeper.LEVITATE, TheGatekeeper.SEIZE}) {
			g.spells.holdRest = 0;
			check(helper, g.behaviors().get(spell).canStart(g, true), "he should have %s (them %s off)", spell, g.distanceTo(player));
			g.spells.holdRest = 1;
			check(helper, !g.behaviors().get(spell).canStart(g, true), "but not %s so soon after another that holds", spell);
		}
		g.setStage(TheGatekeeper.FIRST);
		g.unmasked = false;
		for (final int spell : GatekeeperSpells.OTHERS) {
			check(helper, !g.behaviors().get(spell).canStart(g, true), "nor %s while it's a machine they fight", spell);
		}
		g.discard();
		helper.succeed();
	}

	/** {@code spell} catches who stays, holds them no longer than it should, and lets them go. */
	private static void holds(final GameTestHelper helper, final int spell) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = keeper(helper, player, 2.5, 2.5);
		casts(helper, g, spell);
		final int[] held = new int[1];
		final boolean[] hurt = new boolean[1];
		helper.onEachTick(() -> {
			held[0] += GatekeeperSpells.pinned(player) ? 1 : 0;
			hurt[0] |= struck(player);
			if (GatekeeperSpells.pinned(player)) {
				check(helper, !g.spells.mayHold(), "nothing else may hold them meanwhile");
			}
		});
		helper.runAfterDelay(90, () -> {
			check(helper, held[0] > 20 && held[0] <= GatekeeperSpells.HELD + 1, "%s should have held who stood there about a second and a half: %s ticks", spell, held[0]);
			check(helper, !GatekeeperSpells.pinned(player) && g.spells.held.isEmpty() && g.spells.marks.isEmpty(), "and let them go");
			check(helper, hurt[0], "and hurt them");
			check(helper, !g.spells.mayHold(), "and nothing should hold them again so soon (%s to go)", g.spells.holdRest);
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 120)
	public void kneelHolds(final GameTestHelper helper) {
		holds(helper, TheGatekeeper.KNEEL);
	}

	@GameTest(maxTicks = 120)
	public void shacklesHold(final GameTestHelper helper) {
		holds(helper, TheGatekeeper.SHACKLES);
	}

	@GameTest(maxTicks = 120)
	public void cageHolds(final GameTestHelper helper) {
		holds(helper, TheGatekeeper.CAGE);
	}

	@GameTest(maxTicks = 120)
	public void levitationHolds(final GameTestHelper helper) {
		holds(helper, TheGatekeeper.LEVITATE);
	}

	@GameTest(maxTicks = 80)
	public void shacklesMissWhoSteppedOff(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = keeper(helper, player, 2.5, 2.5);
		casts(helper, g, TheGatekeeper.SHACKLES);
		final boolean[] did = new boolean[2];
		helper.onEachTick(() -> {
			if (!g.spells.marks.isEmpty() && !did[0]) {
				final Vec3 off = helper.absoluteVec(new Vec3(2.5, 1.0, 6.5));
				player.teleportTo(off.x, off.y, off.z);
				did[0] = true;
			}
			did[1] |= GatekeeperSpells.pinned(player) || struck(player);
		});
		helper.runAfterDelay(50, () -> {
			check(helper, did[0] && !did[1], "off the mark is out of them (stepped %s, caught %s)", did[0], did[1]);
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80)
	public void goesAndTheyGoFree(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = keeper(helper, player, 2.5, 2.5);
		casts(helper, g, TheGatekeeper.KNEEL);
		helper.succeedWhen(() -> {
			check(helper, GatekeeperSpells.pinned(player), "wait for it");
			g.discard();
			check(helper, !GatekeeperSpells.pinned(player), "with him gone nothing should hold them");
		});
	}

	@GameTest(maxTicks = 80)
	public void imagesBreakAndHeDoesnt(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 4.0, 4.0);
		final TheGatekeeper g = keeper(helper, player, 1.2, 1.2);
		casts(helper, g, TheGatekeeper.IMAGES);
		helper.runAfterDelay(26, () -> {
			final List<GatekeeperImage> images = List.copyOf(g.spells.images);
			check(helper, images.size() == 3, "three of them: %s", images.size());
			for (final GatekeeperImage i : images) {
				check(helper, i.stage() == g.stage() && i.wreathed() && i.distanceTo(g) > 2.0F, "each like him, and somewhere else (%s off)", i.distanceTo(g));
			}
			images.getFirst().hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1.0F);
			check(helper, images.getFirst().isRemoved() && !images.getLast().isRemoved() && g.isAlive(), "struck, that one breaks and no other");
		});
		helper.runAfterDelay(30, () -> {
			check(helper, player.getHealth() == player.getMaxHealth(), "and they hurt nobody");
			final List<GatekeeperImage> left = List.copyOf(g.spells.images);
			g.discard();
			check(helper, left.size() == 2 && left.stream().allMatch(Entity::isRemoved), "and with him gone they're gone (%s)", left.size());
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 140)
	public void vortexDrawsThemInAndBursts(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5), other = visitor(helper, 1.0, 6.5);
		final TheGatekeeper g = keeper(helper, player, 2.5, 2.5);
		casts(helper, g, TheGatekeeper.VORTEX);
		final boolean[] saw = new boolean[3];
		helper.onEachTick(() -> {
			saw[0] |= !g.spells.grounds.isEmpty() && other.getDeltaMovement().x > 0.1;
			saw[1] |= struck(player);
			saw[2] |= struck(other);
		});
		helper.succeedWhen(() -> {
			check(helper, saw[1] && g.spells.grounds.isEmpty(), "who stays in the middle of it should be hurt, and it should end (%s)", g.spells.grounds.size());
			check(helper, saw[0], "who's at its edge should be drawn in");
			check(helper, !saw[2], "but not hurt %s off", other.distanceTo(player));
			g.discard();
		});
	}

	@GameTest(maxTicks = 100)
	public void siphonMendsHimTillHesStruck(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = keeper(helper, player, 2.5, 2.5);
		// (their eyes on him: hurt from behind while at ease, they'd be too startled to strike back, Surprise)
		player.setYRot(135.0F);
		player.setYHeadRot(135.0F);
		// (past the halfway stop every great foe has: BossTurns)
		g.addTag("jaymoskingdoms.turned");
		g.setHealth(200.0F);
		casts(helper, g, TheGatekeeper.SIPHON);
		helper.runAfterDelay(36, () -> {
			check(helper, g.behaviorState() == TheGatekeeper.SIPHON && g.getHealth() > 200.0F && player.getHealth() < player.getMaxHealth(), "it should go from them to him (doing %s, %s in him, %s in them)",
				g.behaviorState(), g.getHealth(), player.getHealth());
			g.damageCooldownTime = 0;
			final float had = g.getHealth();
			final boolean hurt = g.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 6.0F);
			check(helper, hurt && g.getHealth() < had && g.spells.struck, "a blow should reach him (%s, %s of %s left, after %s, them %s)", hurt, g.getHealth(), had, g.getTarget(), player.entityTags());
		});
		// (it ends as he next thinks)
		helper.runAfterDelay(50, () -> {
			check(helper, g.behaviorState() != TheGatekeeper.SIPHON, "and end it (%s in)", g.behaviorTicks());
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 200)
	public void hellfireBurnsWhereItFell(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 6.5, 6.5), other = visitor(helper, 1.0, 6.5);
		final TheGatekeeper g = keeper(helper, player, 1.5, 1.5);
		casts(helper, g, TheGatekeeper.HELLFIRE);
		final int[] hits = new int[2];
		final boolean[] burnt = new boolean[1];
		helper.onEachTick(() -> {
			burnt[0] |= !g.spells.grounds.isEmpty();
			hits[0] += struck(player) ? 1 : 0;
			hits[1] += struck(other) ? 1 : 0;
		});
		helper.succeedWhen(() -> {
			check(helper, burnt[0] && g.spells.grounds.isEmpty() && g.spells.marks.isEmpty(), "it should burn, and go out");
			check(helper, hits[0] >= 4 && hits[1] == 0, "who stays in it should be hurt again and again, and nobody beside it: %s, %s", hits[0], hits[1]);
			check(helper, helper.getBlockState(new BlockPos(6, 1, 6)).isAir(), "and nothing set alight");
			g.discard();
		});
	}

	@GameTest(maxTicks = 220, environment = "jaymoskingdoms-test:gatekeeper_storm")
	public void hisStormEnds(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = keeper(helper, player, 2.5, 2.5);
		casts(helper, g, TheGatekeeper.TEMPEST);
		final boolean[] began = new boolean[1];
		helper.onEachTick(() -> {
			began[0] |= g.spells.tempestLeft > 0;
			struck(player);
		});
		helper.runAfterDelay(170, () -> {
			check(helper, began[0] && g.spells.tempestLeft == 0 && g.strikes.isEmpty(), "it should come, and end (came %s, %s more, %s marked)", began[0], g.spells.tempestLeft, g.strikes.size());
			for (int i = 0; i < 300; i++) {
				// (most of its ring is off this floor)
				g.spells.rains(helper.getLevel());
			}
			check(helper, !g.strikes.isEmpty(), "it should find ground to strike");
			for (final TheGatekeeper.Strike s : g.strikes) {
				final double far = s.at().subtract(g.position()).horizontalDistance();
				check(helper, far >= 2.4 && far <= 14.1, "and never on him or past its ring: %s", far);
			}
			g.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80, environment = "jaymoskingdoms-test:domination")
	public void turnsOnlyWildMonsters(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, 5.5, 5.5);
		final TheGatekeeper g = keeper(helper, player, 2.5, 2.5);
		final Mob wild = helper.spawn(EntityTypes.HUSK, new BlockPos(6, 1, 2)), named = helper.spawn(EntityTypes.HUSK, new BlockPos(1, 1, 6)), wolf = helper.spawn(EntityTypes.WOLF, new BlockPos(3, 1, 6)),
			villager = helper.spawn(EntityTypes.VILLAGER, new BlockPos(6, 1, 4));
		named.setCustomName(net.minecraft.network.chat.Component.literal("Harl"));
		casts(helper, g, TheGatekeeper.DOMINATE);
		helper.runAfterDelay(24, () -> {
			check(helper, g.spells.turned.contains(wild), "a wild monster should be turned (%s of them)", g.spells.turned.size());
			for (final Mob m : List.of(named, wolf, villager)) {
				check(helper, !g.spells.turned.contains(m), "but never %s", m);
			}
			check(helper, wild.getTarget() == player, "and go for his foe (after %s)", wild.getTarget());
			g.discard();
			check(helper, wild.getTarget() == null, "till he's gone");
			List.of(wild, named, wolf, villager).forEach(Entity::discard);
			helper.succeed();
		});
	}
}
