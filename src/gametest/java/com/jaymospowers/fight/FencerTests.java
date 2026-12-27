package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.*;

import com.jaymospowers.JaymosPowers;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/** Fighters who choose ({@link Fencer}): guards read, strokes thrown round a guard, feints and quick answers, by skill. */
public final class FencerTests {
	private static void reset() {
		Fencer.test = null;
		Fencer.testStep = null;
		Fencer.testLuck = null;
		Wield.testHalf = null;
	}

	/** {@link GuardTests#ready} without the clock going back (a parry's lock is told by it). */
	private static void again(GameTestHelper helper, ServerPlayer player, Vec3 at, float yaw, net.minecraft.world.item.ItemStack weapon) {
		int now = player.tickCount;
		ready(helper, player, at, yaw, weapon);
		player.tickCount = now + 200;
	}

	/** Every stroke of every style at a swordsman of {@code step}: how many it stops. */
	private static int[] stopped(GameTestHelper helper, ServerPlayer foe, int step, boolean luck, StringBuilder table) {
		Fencer.testStep = step;
		Fencer.testLuck = luck;
		int stopped = 0, all = 0;
		for (Style theirs : Style.WEAPONS) {
			table.append(' ').append(theirs).append(' ');
			for (Move move : theirs.moves) {
				Mob mob = armed(helper, EntityTypes.ZOMBIE, new Vec3(4.5, 1, 4.1), 180, Style.SWORD);
				again(helper, foe, new Vec3(4.5, 1, 2.5), 0, stack(theirs));
				mob.setTarget(foe);
				mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
				mob.setHealth(1000);
				for (int t = 0; t < 14; t++) {
					ArmedHumanoids.fight(mob, false);
					run(helper, 1, foe, mob);
				}
				Swing.press(foe);
				Swing swing = Swing.of(foe);
				swing.begin(move);
				for (int t = 0; t < move.duration(); t++) {
					ArmedHumanoids.fight(mob, false);
					run(helper, 1, foe, mob);
				}
				all++;
				stopped += swing.recoil ? 1 : 0;
				table.append(swing.recoil ? Guard.riposte(mob) > 1 ? 'P' : '#' : mob.getHealth() < 1000 ? 'x' : '.');
				done(helper, foe, mob);
				mob.discard();
			}
		}
		return new int[] {stopped, all};
	}

	@GameTest(maxTicks = 200)
	public void betterFightersReadTheLine(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper), foe = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		helper.getLevel().addNewPlayer(foe);
		try {
			StringBuilder table = new StringBuilder();
			Wield.testHalf = false; // (one hand on the sword throughout: it's their eye that's judged)
			Fencer.test = false;
			int[] off = stopped(helper, foe, 0, false, table.append("\n[fencer] off   "));
			Fencer.test = true;
			int[] green = stopped(helper, foe, 0, false, table.append("\n[fencer] green "));
			int[] master = stopped(helper, foe, 3, true, table.append("\n[fencer] master"));
			JaymosPowers.LOGGER.info("strokes stopped by skill: off {}, green {}, master {} of {}{}", off[0], green[0], master[0], master[1], table);
			check(helper, green[0] == off[0], "a green one holds the middle as before: %s, %s%s", green[0], off[0], table);
			check(helper, master[0] >= green[0] && master[0] >= master[1] * 0.9, "a master who reads every stroke stops nearly all: %s of %s, green %s%s", master[0], master[1],
				green[0], table);
			check(helper, table.substring(table.lastIndexOf("master")).contains("P"), "and snaps parries%s", table);
		} finally {
			reset();
			helper.getLevel().removePlayerImmediately(foe, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	@GameTest
	public void strokesGrowWithSkillAndGoRoundAGuard(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		Mob mob = armed(helper, EntityTypes.ZOMBIE, new Vec3(4.5, 1, 2.5), 0, Style.SWORD);
		LivingEntity foe = dummy(helper);
		stand(helper, foe, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		mob.setTarget(foe);
		try {
			check(helper, Fencer.stroke(mob, Style.SWORD) == Style.SWORD.moves[0], "off: the first stroke, always");
			Fencer.test = true;
			Fencer.testLuck = true;
			Set<Move> green = new HashSet<>(), master = new HashSet<>();
			for (int i = 0; i < 80; i++) {
				Fencer.testStep = 0;
				green.add(Fencer.stroke(mob, Style.SWORD));
				Fencer.testStep = 3;
				master.add(Fencer.stroke(mob, Style.SWORD));
			}
			check(helper, green.size() == 2 && master.size() == Style.SWORD.moves.length, "green knows two strokes, a master all: %s, %s", green.size(), master.size());
			int round = 0;
			StringBuilder how = new StringBuilder();
			for (GuardStance stance : new GuardStance[] {GuardStance.LOW, GuardStance.HIGH}) {
				for (int i = 0; i < 6; i++) {
					foe.setHealth(foe.getMaxHealth());
					foe.damageCooldownTime = 0;
					stand(helper, foe, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
					stand(helper, mob, new Vec3(4.5, 1, 2.5), 0, mob.getMainHandItem());
					Guard.hold(foe, true, stance);
					run(helper, 20, foe, mob);
					Swing.mobStroke(mob, null);
					Swing swing = Swing.of(mob);
					Move move = swing == null ? null : swing.move;
					run(helper, 20, foe, mob);
					how.append(String.format(" %s:%s:%.1f:%.1f:%s%s", stance, swing == null ? 0 : swing.struck.size(), foe.getHealth(), mob.distanceTo(foe), move == null ? "none" : move.index(), swing != null && swing.recoil ? "#" : foe.getHealth() < foe.getMaxHealth() ? "x" : "."));
					round += foe.getHealth() < foe.getMaxHealth() ? 1 : 0;
					done(helper, foe, mob);
				}
			}
			check(helper, round >= 9, "a master strikes round a guard it has read: %s of 12%s", round, how);
		} finally {
			reset();
			mob.discard();
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	@GameTest
	public void aFeintIsDrawnBackAndTheRealOneLands(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper), foe = fighter(helper, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
		helper.getLevel().addNewPlayer(foe);
		try {
			Fencer.test = true;
			Fencer.testLuck = true;
			Fencer.testStep = 3;
			for (Style style : Style.WEAPONS) {
				Mob mob = armed(helper, EntityTypes.ZOMBIE, new Vec3(4.5, 1, 2.5), 0, style);
				again(helper, foe, new Vec3(4.5, 1, 4.1), 180, stack(Style.SWORD));
				mob.setTarget(foe);
				boolean struck = false;
				Swing.mobStroke(mob, null);
				Swing swing = Swing.of(mob);
				Move first = swing.move;
				int start = swing.start, turns = 0;
				for (int t = 0; t < 60 && Swing.busy(mob); t++) {
					run(helper, 1, mob, foe);
					struck |= swing.struck.contains(foe);
					if (swing.state == Swing.State.ATTACK && swing.move != first && turns == 0) {
						turns++;
						check(helper, mob.tickCount - start <= first.liveFrom(), "%s: drawn back before its blade is live", style);
					}
				}
				check(helper, turns == (swing.style.drag >= 0.9F ? 0 : 1), "%s: one feint, and none with a heavy: %s", style, turns);
				check(helper, struck, "%s: the real stroke lands (%s)", style, swing.move);
				if (turns > 0) {
					Fencer.stroke(mob, style);
					check(helper, !Fencer.feint(mob, swing, 100), "%s: no second feint so soon", style);
				}
				done(helper, mob, foe);
				mob.discard();
			}
		} finally {
			reset();
			helper.getLevel().removePlayerImmediately(foe, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
			unwatch(helper, viewer);
		}
		helper.succeed();
	}

	@GameTest
	public void aTrainedFighterAnswersAParryAtOnce(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper), foe = fighter(helper, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
		helper.getLevel().addNewPlayer(foe);
		try {
			Fencer.test = true;
			Fencer.testLuck = true;
			for (int step = 0; step <= 1; step++) {
				Fencer.testStep = step;
				Mob mob = armed(helper, EntityTypes.ZOMBIE, new Vec3(4.5, 1, 4.1), 180, Style.SWORD);
				again(helper, foe, new Vec3(4.5, 1, 2.5), 0, stack(Style.SWORD));
				mob.setTarget(foe);
				for (int t = 0; t < 14; t++) {
					ArmedHumanoids.fight(mob, false);
					run(helper, 1, foe, mob);
				}
				Swing.press(foe);
				Swing swing = Swing.of(foe);
				for (int t = 0; t < 14 && !swing.recoil; t++) {
					ArmedHumanoids.fight(mob, false);
					run(helper, 1, foe, mob);
				}
				check(helper, swing.recoil && Guard.opening(mob), "step %s: it parries", step);
				ArmedHumanoids.recovered(mob);
				ArmedHumanoids.fight(mob, true);
				check(helper, Swing.busy(mob) == (step >= Fencer.TRAINED), "step %s: answers at once only if trained", step);
				done(helper, foe, mob);
				mob.discard();
			}
		} finally {
			reset();
			helper.getLevel().removePlayerImmediately(foe, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
			unwatch(helper, viewer);
		}
		helper.succeed();
	}
}
