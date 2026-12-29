package com.jaymoskingdoms.longdefence;

import com.jaymoskingdoms.longdefence.LongDefenceFighter.Kind;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;

/** Who can be hurt at the long defence, and by whom. (The night itself needs its own world, which the test server hasn't got.) */
public final class LongDefenceTests {
	private static LongDefenceFighter one(GameTestHelper helper, Kind kind, int x) {
		LongDefenceFighter one = helper.spawn(LongDefenceFighter.TYPE, new BlockPos(x, 2, 1));
		one.be(kind);
		one.setNoAi(true);
		return one;
	}

	@GameTest
	public void theLineHurtsTheHostAndNobodyHurtsTheirOwn(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		LongDefenceFighter man = one(helper, Kind.SOLDIER, 1), friend = one(helper, Kind.SOLDIER, 2), orc = one(helper, Kind.ORC, 3), old = one(helper, Kind.AMBROSE, 4),
			back = one(helper, Kind.SORCERER, 5);
		helper.assertTrue(!man.foe() && orc.foe() && !old.foe() && back.foe(), "they're on the wrong sides");
		friend.hurtServer(level, level.damageSources().mobAttack(man), 5.0F);
		helper.assertTrue(friend.getHealth() == friend.getMaxHealth(), "a soldier hurt a soldier");
		orc.hurtServer(level, level.damageSources().mobAttack(man), 5.0F);
		helper.assertTrue(orc.getHealth() < orc.getMaxHealth(), "a soldier can't hurt an orc");
		old.hurtServer(level, level.damageSources().mobAttack(orc), 1000.0F);
		helper.assertTrue(old.isAlive() && old.getHealth() >= old.getMaxHealth() / 2.0F, "one of the five fell");
		back.hurtServer(level, level.damageSources().mobAttack(man), 1000.0F);
		helper.assertTrue(back.getHealth() == back.getMaxHealth(), "the one at the back was touched");
		orc.turned = true;
		helper.assertTrue(!orc.foe(), "an orc brought over is still a foe");
		helper.succeed();
	}
}
