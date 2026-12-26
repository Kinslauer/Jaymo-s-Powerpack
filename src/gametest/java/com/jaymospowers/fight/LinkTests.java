package com.jaymospowers.fight;

import static com.jaymospowers.fight.GuardTests.check;
import static com.jaymospowers.fight.GuardTests.done;
import static com.jaymospowers.fight.GuardTests.floor;
import static com.jaymospowers.fight.GuardTests.ready;
import static com.jaymospowers.fight.GuardTests.run;
import static com.jaymospowers.fight.GuardTests.someone;
import static com.jaymospowers.fight.GuardTests.stack;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.phys.Vec3;

/** Timed links ({@link Swing#inTime}): a click as the blow lands starts the next stroke at once; early, late, mashed or on air it doesn't. */
public final class LinkTests {
	private static Zombie post(GameTestHelper helper) {
		Zombie post = helper.spawn(EntityTypes.ZOMBIE, new Vec3(4.5, 1.0, 3.9), EntitySpawnReason.MOB_SUMMONED);
		post.setBaby(false);
		post.setNoAi(true);
		post.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		post.setHealth(1000.0F);
		return post;
	}

	/** When the second stroke began (ticks from the first's start, -1: not within 60), the first stroke it followed, and whether it struck the foe. */
	private record Follow(int tick, Move first, boolean struck) {
	}

	/** Throws a stroke and follows it, clicking whenever {@code click} says. */
	private static Follow second(GameTestHelper helper, Style style, boolean foe, java.util.function.Predicate<Swing> click) {
		ServerPlayer player = ready(helper, someone(helper), new Vec3(4.5, 1.0, 2.5), 0.0F, stack(style));
		Zombie post = foe ? post(helper) : null;
		Swing.press(player);
		Swing swing = Swing.of(player);
		Move first = swing.move; // (a string may open with a stroke other than the style's first)
		int took = -1;
		boolean struck = false;
		for (int tick = 1; tick <= 60 && took < 0; tick++) {
			run(helper, 1, player);
			if (swing.beat == 2) {
				took = tick;
				check(helper, swing.timed == (tick < first.duration()), "%s: gold only when linked (tick %s)", style, tick);
				if (swing.timed) {
					// the linked blow hurts too, however soon after the first
					float before = post.getHealth();
					run(helper, swing.move.liveTo() + 1, player);
					// (a first blow may have felled the foe or taken its head: then there's nobody up to strike)
					struck = swing.struck.contains(post);
					check(helper, !struck || post.getHealth() < before, "%s: the linked stroke hurts: %s of %s", style, post.getHealth(), before);
				}
			} else if (click.test(swing)) {
				Swing.press(player);
			}
		}
		if (post != null) {
			post.discard();
		}
		done(helper, player);
		return new Follow(took, first, struck);
	}

	@GameTest
	public void aClickAsTheBlowLandsLinksEveryWeapon(GameTestHelper helper) {
		floor(helper);
		int struck = 0;
		for (Style style : Style.WEAPONS) {
			Follow linked = second(helper, style, true, s -> s.landedAt >= 0 && s.pressedAt < 0);
			struck += linked.struck ? 1 : 0;
			check(helper, linked.tick > 0 && linked.tick <= linked.first.liveTo() + 2 && linked.tick < linked.first.duration(),
				"%s links by tick %s, not its full %s: %s", style, linked.first.liveTo() + 2, linked.first.duration(), linked.tick);
		}
		check(helper, struck * 2 > Style.WEAPONS.size(), "most linked strokes find their foe: %s", struck);
		helper.succeed();
	}

	@GameTest
	public void earlyMashedAndMissedClicksDoNot(GameTestHelper helper) {
		floor(helper);
		Follow mashed = second(helper, Style.SWORD, true, s -> true);
		check(helper, mashed.tick == mashed.first.duration(), "mashing gives the plain string, %s ticks: %s", mashed.first.duration(), mashed.tick);
		Follow missed = second(helper, Style.SWORD, false, s -> s.elapsed() == s.move.peak());
		check(helper, missed.tick == missed.first.duration(), "a stroke through the air never links, %s ticks: %s", missed.first.duration(), missed.tick);
		helper.succeed();
	}

	@GameTest
	public void theWindowIsRoundTheBlow(GameTestHelper helper) {
		check(helper, !Swing.inTime(-1, 7), "no click, no link");
		check(helper, !Swing.inTime(7 - Swing.LINK_BEFORE - 1, 7) && Swing.inTime(7 - Swing.LINK_BEFORE, 7), "the window opens just before the blow");
		check(helper, Swing.inTime(7 + Swing.LINK_AFTER, 7) && !Swing.inTime(7 + Swing.LINK_AFTER + 1, 7), "and shuts just after it");
		helper.succeed();
	}
}
