package com.jaymospowers.power.web;

import com.jaymospowers.fight.PowerFightTests;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** The web coming in over low ground ({@link WebGroundClear}), and a Zip on the danger sense's tingle ({@link WebSenseCue}). */
public final class WebSwingHelpsTests {
	@GameTest
	public void theRopeComesInOverLowGround(GameTestHelper helper) {
		Vec3 anchor = new Vec3(0.0, 20.0, 0.0);
		double clear = WebGroundClear.rope(anchor, 10.0, 1.2, 0.0, 0.0, 0.0, 3.0);
		helper.assertTrue(clear == 10.0, "high over the ground nothing changes: " + clear);
		double in = WebGroundClear.rope(anchor, 19.5, 1.2, 0.0, 0.0, 0.0, 3.0);
		helper.assertTrue(Math.abs(20.0 - in - 1.2 - WebGroundClear.CLEAR) < 1.0E-6, "just enough to clear it: " + in);
		double side = WebGroundClear.rope(anchor, 19.5, 1.2, 8.0, 0.0, 0.0, 3.0);
		helper.assertTrue(side > in && side <= 19.5, "less off to the side, where the arc is higher: " + side);
		double low = WebGroundClear.rope(new Vec3(0.0, 1.5, 0.0), 6.0, 1.2, 0.0, 0.0, 0.0, 3.0);
		helper.assertTrue(low == 6.0, "an anchor too low to help is left alone: " + low);
		helper.succeed();
	}

	@GameTest
	public void aZipOnTheTingleMakesTheBlowMiss(GameTestHelper helper) {
		PowerFightTests.ground(helper);
		ServerPlayer player = PowerFightTests.holder(helper, "web", ItemStack.EMPTY);
		Mob foe = PowerFightTests.target(helper, 1.6);
		long now = helper.getLevel().getGameTime();
		player.setAttached(WebSenseCue.CUE, now - WebSenseCue.WINDOW - 5);
		WebSenseCue.take(player);
		helper.assertTrue(!WebSenseCue.slipping(player), "long after the tingle a zip is only a zip");
		player.setAttached(WebSenseCue.CUE, now);
		helper.assertTrue(!WebSenseCue.slipping(player), "the tingle alone dodges nothing");
		WebSenseCue.take(player);
		helper.assertTrue(WebSenseCue.slipping(player), "a zip right on it does");
		helper.assertTrue(WebAscension.slip(player, helper.getLevel().damageSources().mobAttack(foe), false), "and the blow misses");
		PowerFightTests.gone(helper, player);
		helper.succeed();
	}

	/** A pillar one block thick, for a line to be swept into. */
	private static void pillar(GameTestHelper helper, net.minecraft.world.level.block.Block block) {
		for (int y = 1; y <= 5; y++) {
			helper.setBlock(3, y, 3, block);
		}
	}

	private static final Vec3 STUCK = new Vec3(1.5, 3.0, 1.5);

	@GameTest
	public void aWebBendsRoundACornerAndComesOffAgain(GameTestHelper helper) {
		pillar(helper, net.minecraft.world.level.block.Blocks.STONE);
		Vec3 anchor = helper.absoluteVec(STUCK);
		Vec3 corner = helper.absoluteVec(new Vec3(4.0, 3.0, 3.0));
		WebBends web = new WebBends();
		web.tick(helper.getLevel(), anchor, helper.absoluteVec(new Vec3(6.5, 3.0, 2.5)));
		helper.assertTrue(web.points().isEmpty() && web.used() == 0.0, "nothing in its way: straight");
		boolean changed = web.tick(helper.getLevel(), anchor, helper.absoluteVec(new Vec3(5.5, 3.0, 6.0)));
		helper.assertTrue(changed && web.points().size() == 1, "swept into the pillar it bends once: " + web.points().size());
		helper.assertTrue(web.hold(anchor).distanceTo(corner) < 0.15, "at the edge it met: " + web.hold(anchor) + ", not " + corner);
		helper.assertTrue(Math.abs(web.used() - anchor.distanceTo(corner)) < 0.15, "and that much of it is spent: " + web.used());
		web.tick(helper.getLevel(), anchor, helper.absoluteVec(new Vec3(6.5, 3.0, 2.5)));
		helper.assertTrue(web.points().isEmpty() && web.used() == 0.0, "swung back it comes off");
		web.tick(helper.getLevel(), anchor, helper.absoluteVec(new Vec3(5.5, 3.0, 6.0)));
		pillar(helper, net.minecraft.world.level.block.Blocks.AIR);
		for (int i = 0; i < 6; i++) {
			web.tick(helper.getLevel(), anchor, helper.absoluteVec(new Vec3(5.5, 3.0, 6.0)));
		}
		helper.assertTrue(web.points().isEmpty(), "with the pillar gone there's nothing to hang on");
		helper.succeed();
	}

	@GameTest
	public void aWebWindsRoundAPillar(GameTestHelper helper) {
		pillar(helper, net.minecraft.world.level.block.Blocks.STONE);
		Vec3 anchor = helper.absoluteVec(STUCK);
		WebBends web = new WebBends();
		double spent = 0.0;
		for (int turn = -20; turn <= 330; turn += 10) {
			Vec3 body = helper.absoluteVec(new Vec3(3.5 + 2.9 * Math.cos(Math.toRadians(turn)), 3.0, 3.5 + 2.9 * Math.sin(Math.toRadians(turn))));
			web.tick(helper.getLevel(), anchor, body);
			helper.assertTrue(web.used() >= spent - 1.0E-6, "going on round only ever takes more line in, at " + turn);
			spent = web.used();
			net.minecraft.world.phys.BlockHitResult through = helper.getLevel().clip(new net.minecraft.world.level.ClipContext(web.hold(anchor), body,
				net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,
				net.minecraft.world.phys.shapes.CollisionContext.empty()));
			helper.assertTrue(through.getType() == net.minecraft.world.phys.HitResult.Type.MISS, "never through the pillar, at " + turn);
		}
		helper.assertTrue(web.points().size() >= 3 && web.points().size() <= WebBends.MAX, "round its corners: " + web.points().size());
		WebBends hidden = new WebBends();
		hidden.tick(helper.getLevel(), anchor, helper.absoluteVec(new Vec3(5.5, 3.0, 5.5)));
		helper.assertTrue(hidden.points().isEmpty(), "one that was never in the open stays straight");
		helper.succeed();
	}
}
