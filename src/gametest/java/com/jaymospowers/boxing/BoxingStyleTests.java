package com.jaymospowers.boxing;

import com.jaymospowers.core.Rested;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;

/** The boxing styles: one at a time, learnt from a teacher's task, raised by practice up to the next task. */
public final class BoxingStyleTests {
	private static ServerPlayer someone(GameTestHelper helper) {
		UUID id = UUID.randomUUID();
		ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "box" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		return player;
	}

	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(String.format(what, args));
		}
	}

	@GameTest
	public void anotherStyleOnlyOnceTheFirstIsMastered(GameTestHelper helper) {
		ServerPlayer player = someone(helper);
		check(helper, Boxing.style(player) == null && !Boxing.use(player, Boxing.Style.BASTION), "no style to begin with, nor one unlearnt to take up");
		check(helper, Boxing.learn(player, Boxing.Style.BASTION) && Boxing.style(player) == Boxing.Style.BASTION && Boxing.level(player, Boxing.Style.BASTION) == 1,
			"the first is learnt and taken up");
		check(helper, !Boxing.learn(player, Boxing.Style.LONG_GUARD), "no second while it isn't mastered");
		Boxing.setLevel(player, Boxing.Style.BASTION, Boxing.MAX_LEVEL);
		check(helper, Boxing.learn(player, Boxing.Style.LONG_GUARD) && Boxing.level(player, Boxing.Style.BASTION) == Boxing.MAX_LEVEL, "then the next, the first kept");
		Boxing.setLevel(player, Boxing.Style.LONG_GUARD, 0);
		check(helper, Boxing.style(player) == null, "one forgotten is boxed in no more");
		check(helper, Boxing.grantAll(player) == 3 && Boxing.style(player) == Boxing.Style.ARROW_SLIT, "a monk has them all");
		helper.succeed();
	}

	@GameTest
	public void aTeachersTaskIsFifteenKillsWithTheFists(GameTestHelper helper) {
		ServerPlayer player = someone(helper);
		check(helper, "begin".equals(BoxingTraining.lesson(player, "arrow_slit")) && BoxingTraining.lessonCount(player) == BoxingTraining.LEARN_KILLS, "the task is set");
		for (int i = 0; i < BoxingTraining.LEARN_KILLS; i++) {
			check(helper, "learning".equals(BoxingTraining.lesson(player, "arrow_slit")), "not done after %s", i);
			Mob foe = EntityTypes.ZOMBIE.create(helper.getLevel(), EntitySpawnReason.MOB_SUMMONED);
			BoxingTraining.fistKill(player, foe, BoxingTraining.HOSTILE);
			BoxingTraining.fistKill(player, foe, BoxingTraining.HOSTILE);
			check(helper, BoxingTraining.lessonCount(player) == BoxingTraining.LEARN_KILLS - i - 1, "one death counts once: %s left", BoxingTraining.lessonCount(player));
		}
		String answer = BoxingTraining.lesson(player, "arrow_slit");
		// (with the skill tree's locks on, the Boxer perk is asked for first)
		check(helper, "learned".equals(answer) && Boxing.style(player) == Boxing.Style.ARROW_SLIT || "untaught".equals(answer), "and then it's taught: %s", answer);
		helper.succeed();
	}

	@GameTest
	public void practiceRaisesAStyleToTheNextTask(GameTestHelper helper) {
		ServerPlayer player = someone(helper);
		Boxing.learn(player, Boxing.Style.LONG_GUARD);
		BoxingTraining.trained(player, BoxingTraining.XP_PER_LEVEL);
		check(helper, Boxing.level(player, Boxing.Style.LONG_GUARD) == 1, "practice waits for the night");
		Rested.slept(player, 1.0F);
		check(helper, Boxing.level(player, Boxing.Style.LONG_GUARD) == 2, "a level's points are a level");
		for (int night = 0; night < 4; night++) {
			BoxingTraining.trained(player, 900);
			Rested.slept(player, 1.0F);
		}
		check(helper, Boxing.level(player, Boxing.Style.LONG_GUARD) == 3, "held at 3 for the teacher's task: %s", Boxing.level(player, Boxing.Style.LONG_GUARD));
		check(helper, "task_0".equals(BoxingTraining.lesson(player, "long_guard")) && BoxingTraining.lessonCount(player) == 5, "five armoured zombies");
		for (int i = 0; i < 5; i++) {
			BoxingTraining.fistKill(player, EntityTypes.ZOMBIE.create(helper.getLevel(), EntitySpawnReason.MOB_SUMMONED), BoxingTraining.ARMOURED_ZOMBIE);
		}
		check(helper, Boxing.level(player, Boxing.Style.LONG_GUARD) == 4, "done, it goes on up at once: %s", Boxing.level(player, Boxing.Style.LONG_GUARD));
		helper.succeed();
	}
}
