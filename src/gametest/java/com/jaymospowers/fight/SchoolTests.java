package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.*;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fight.School.Arm;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** The eastern schools ({@link School}): their clips, where their strokes land, and how a string runs on. */
public final class SchoolTests {
	private static Mob swordsman(GameTestHelper helper, Vec3 at, float yaw) {
		Mob mob = helper.spawn(EntityTypes.VILLAGER, at, EntitySpawnReason.MOB_SUMMONED);
		mob.setNoAi(false);
		mob.setBaby(false);
		mob.setLeftHanded(false);
		stand(helper, mob, at, yaw, new ItemStack(Items.IRON_SWORD));
		mob.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		return mob;
	}

	@GameTest
	public void everySchoolIsWhole(GameTestHelper helper) {
		int strokes = 0;
		for (School school : School.values()) {
			check(helper, school.strings.size() >= 4, "%s has its strings: %s", school, school.strings.size());
			for (var string : school.strings) {
				for (int i = 0; i < string.size(); i++) {
					Move move = string.get(i);
					strokes++;
					check(helper, School.move(move.index()) == move && move.index() <= Byte.MAX_VALUE, "%s's stroke %s is found by its index", school, move.index());
					for (Style style : Style.values()) {
						check(helper, style.move(move.index()) == null, "%s has a stroke of its own at %s", style, move.index());
					}
					check(helper, School.place(move) == i && School.after(move) == (i + 1 < string.size() ? string.get(i + 1) : null), "%s: what follows %s", school, i);
					float clip = School.clip(Style.SWORD, move, false).duration(), back = School.clip(Style.SWORD, move, true).duration();
					check(helper, Math.abs(clip - move.duration()) < 0.01F && Math.abs(back - move.recovery()) < 0.01F, "%s %s: clips of %s and %s ticks for %s and %s", school,
						move.index(), clip, back, move.duration(), move.recovery());
					check(helper, move.liveFrom() >= 3 && move.liveTo() < move.duration(), "%s %s: a wind-up to read, and a follow-through", school, move.index());
				}
			}
		}
		check(helper, School.move(School.FIRST + strokes) == null && School.move(0) == null, "and none past the last");
		helper.succeed();
	}

	/** Each stroke of each school, thrown at a man standing where its blade should reach. */
	@GameTest(maxTicks = 200)
	public void everyStrokeLandsBeforeIt(GameTestHelper helper) {
		floor(helper);
		StringBuilder missed = new StringBuilder();
		try {
			for (School school : School.values()) {
				School.testArm = school == School.SPEAR ? Arm.NAGINATA : school == School.ODACHI ? Arm.ODACHI : Arm.SWORD;
				for (var string : school.strings) {
					for (Move move : string) {
						for (double off : new double[] {1.4, 2.0}) {
							Mob mob = swordsman(helper, new Vec3(4.5, 1, 2.5), 0);
							var foe = dummy(helper);
							stand(helper, foe, new Vec3(4.5, 1, 2.5 + off), 180, ItemStack.EMPTY);
							Swing.mobStroke(mob, null);
							Swing swing = Swing.of(mob);
							swing.begin(move);
							run(helper, move.duration() - 1, mob);
							if (swing.struck.isEmpty()) {
								missed.append(school).append(' ').append(move.index() - School.FIRST).append(" at ").append(off).append("; ");
							}
							swing.stop();
							mob.discard();
							foe.discard();
						}
					}
				}
			}
		} finally {
			School.testArm = null;
		}
		JaymosPowers.LOGGER.info("school strokes missed: {}", missed);
		check(helper, missed.isEmpty(), "strokes that missed: %s", missed);
		helper.succeed();
	}

	/** A string runs on at a foe in reach as far as its fighter's skill takes it, on the core though the people's switch is off. */
	@GameTest(maxTicks = 200)
	public void aStringRunsOnWithSkill(GameTestHelper helper) {
		floor(helper);
		ServerPlayer viewer = watch(helper);
		Mob mob = swordsman(helper, new Vec3(4.5, 1, 2.5), 0);
		var foe = dummy(helper);
		stand(helper, foe, new Vec3(4.5, 1, 4.2), 180, ItemStack.EMPTY);
		foe.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
		foe.setHealth(1000);
		try {
			School.testArm = Arm.SWORD;
			ArmedHumanoids.testPeople = false;
			Fencer.testLuck = false;
			mob.setTarget(foe);
			check(helper, !ArmedHumanoids.person(mob, foe, true, (a, b) -> true), "switch off: not on the core");
			mob.addTag(ArmedHumanoids.ALWAYS);
			int[] longest = new int[4];
			for (int step = 0; step < 4; step++) {
				Fencer.testStep = step;
				for (int bout = 0; bout < 14; bout++) {
					mob.tickCount += 200;
					stand(helper, mob, new Vec3(4.5, 1, 2.5), 0, mob.getMainHandItem());
					stand(helper, foe, new Vec3(4.5, 1, 4.2), 180, ItemStack.EMPTY);
					ArmedHumanoids.person(mob, foe, true, (a, b) -> true);
					int strokes = 0;
					Move last = null;
					for (int t = 0; t < 90 && Swing.busy(mob); t++) {
						Swing swing = Swing.of(mob);
						if (swing.state == Swing.State.ATTACK && swing.move != last) {
							check(helper, School.place(swing.move) == strokes, "a school's strokes, in order: %s", School.place(swing.move));
							strokes++;
							last = swing.move;
						}
						foe.setPos(helper.absoluteVec(new Vec3(4.5, 1, 4.2)));
						ArmedHumanoids.person(mob, foe, false, (a, b) -> true);
						run(helper, 1, mob);
					}
					longest[step] = Math.max(longest[step], strokes);
				}
			}
			check(helper, longest[0] == 1 && longest[1] == 2 && longest[2] == 3 && longest[3] == 3, "green, trained, veteran, master throw 1, 2, 3 and 3 of the samurai's: %s %s %s %s",
				longest[0], longest[1], longest[2], longest[3]);
			Fencer.testStep = 3;
			ArmedHumanoids.person(mob, foe, true, (a, b) -> true);
			foe.setPos(helper.absoluteVec(new Vec3(4.5, 1, 30)));
			Move first = Swing.of(mob) == null ? null : Swing.of(mob).move;
			run(helper, first == null ? 1 : first.duration() + 2, mob);
			check(helper, first == null || Swing.of(mob) == null || Swing.of(mob).state != Swing.State.ATTACK, "nobody to run on at: it ends there");
		} finally {
			School.testArm = null;
			ArmedHumanoids.testPeople = null;
			Fencer.testLuck = null;
			Fencer.testStep = null;
			done(helper, mob);
			mob.discard();
			foe.discard();
			unwatch(helper, viewer);
		}
		helper.succeed();
	}
}
