package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.ShoreCamp;
import com.jaymospowers.power.zfighter.farshore.ShoreLand;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** The dig on Longbone and the eye behind it, as far as they can be asked without that world: the test server has only the Overworld. */
public final class LongboneDigTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theEyeHasItsHillAndAClearViewOfTheCamp(final GameTestHelper helper) {
		for (final long seed : new long[] {3L, 88L, 12345L, 777L}) {
			final ShoreLand land = ShoreLand.of(ShoreWorld.LONGBONE, seed);
			for (int x = LongboneDig.X - 20; x <= LongboneDig.EYE_X - 6; x += 2) {
				for (int z = -3; z <= 3; z++) {
					final int at = land.ground(x, LongboneDig.Z + z);
					check(helper, at == LongboneDig.Y, "from the camp to the eye it should be flat: %s, %s is at %s", x, z, at);
				}
			}
			check(helper, land.ground(LongboneDig.EYE_X, LongboneDig.Z) == LongboneDig.Y, "the eye should have its place");
			check(helper, land.ground(LongboneDig.EYE_X + 5, LongboneDig.Z) >= LongboneDig.Y + 10, "and a hill behind it, not %s", land.ground(LongboneDig.EYE_X + 5, LongboneDig.Z));
			check(helper, land.ground(LongboneDig.EYE_X, LongboneDig.Z + 7) >= LongboneDig.Y + 6 && land.ground(LongboneDig.EYE_X, LongboneDig.Z - 7) >= LongboneDig.Y + 6, "and at either side");
			// (nothing anywhere else has moved)
			for (final int[] far : new int[][] {{0, 0}, {ShoreCamp.LONGBONE.x, ShoreCamp.LONGBONE.z}, {300, -192}, {44, -300}}) {
				check(helper, land.ground(far[0], far[1]) == land.before(far[0], far[1]), "%s, %s should be as it was", far[0], far[1]);
			}
			final BlockPos down = land.landing(LongboneDig.X, LongboneDig.Z);
			check(helper, LongboneDig.off(down.getX(), down.getZ()) > LongboneDig.REACH, "you'd come down at %s, on the dig", down);
		}
		helper.succeed();
	}

	@GameTest
	public void theCampIsThereToBeLaid(final GameTestHelper helper) {
		final StructureTemplate template = helper.getLevel().getServer().getStructureTemplateManager().get(JaymosPowers.id("far_shore/longbone_dig")).orElse(null);
		check(helper, template != null && template.getSize().getX() > 30, "the dig isn't there to be laid");
		final StructurePlaceSettings place = new StructurePlaceSettings();
		// (what's looked for to see whether the dig has been laid is the top of its drill; the corner is 22 back and 4 down from the camp's middle)
		final BlockPos corner = new BlockPos(LongboneDig.X - 22, LongboneDig.Y - 4, LongboneDig.Z - 22), top = LongboneDig.DRILL.above(13);
		for (final Block block : new Block[] {Blocks.COPPER_BLOCK.waxed().unaffected()}) {
			check(helper, template.filterBlocks(corner, place, block).stream().anyMatch(b -> b.pos().equals(top)), "the drill's top should be at %s", top);
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void itOpensOnceTheGroundHasGiven(final GameTestHelper helper) {
		final LongboneEye eye = helper.spawn(LongboneEye.TYPE, new BlockPos(4, 2, 4));
		check(helper, !eye.open() && !eye.waking(), "it should begin asleep");
		eye.wakes(10, null, true);
		helper.runAfterDelay(10 + LongboneEye.OPENS - 5, () -> check(helper, !eye.open(), "it shouldn't be open before the ground has given and been still"));
		helper.runAfterDelay(10 + LongboneEye.OPENS + 5, () -> {
			check(helper, eye.open() && eye.waking(), "it should be open");
			eye.sleeps();
			check(helper, !eye.open() && !eye.waking(), "and shut when it sleeps");
			eye.discard();
			helper.succeed();
		});
	}

	@GameTest
	public void everyoneHasTheirWords(final GameTestHelper helper) {
		final JsonObject words;
		try (InputStream in = LongboneDig.class.getResourceAsStream("/assets/jaymospowers/lang/en_us.json")) {
			check(helper, in != null, "no words at all");
			words = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (final IOException e) {
			throw helper.assertionException("couldn't read the words: %s", e);
		}
		for (final LongboneCrew.Who who : LongboneCrew.Who.values()) {
			for (final String what : new String[] {"first", "after", LongboneTalk.RAN, LongboneTalk.HELD, LongboneTalk.OUT, LongboneTalk.OVER, LongboneTalk.LEFT}) {
				check(helper, words.has(LongboneTalk.KEY + who.key() + "." + what), "%s has no words for %s", who, what);
			}
			for (final java.util.List<String> asks : java.util.List.of(LongboneTalk.BEFORE, LongboneTalk.AFTER, LongboneTalk.SINCE, LongboneTalk.LAST)) {
				for (final String what : asks) {
					check(helper, words.has(LongboneTalk.KEY + who.key() + "." + what) && words.has(LongboneTalk.KEY + "opt." + who.key() + "." + what), "%s has no words for %s", who, what);
				}
			}
		}
		for (final String line : LongboneRun.lines()) {
			check(helper, words.has(LongboneTalk.KEY + "run." + line), "nobody has words for %s", line);
		}
		for (final String line : LongboneShelter.lines()) {
			check(helper, words.has(LongboneTalk.KEY + "hand." + line), "nobody has words for %s", line);
		}
		for (final String line : LongboneSplinter.lines()) {
			check(helper, words.has(LongboneTalk.KEY + "splinter." + line), "nobody has words for %s", line);
		}
		for (final String line : LongboneTurn.lines()) {
			check(helper, words.has(LongboneTalk.KEY + "turn." + line), "nobody has words for %s", line);
		}
		for (final LongboneBook.Deed deed : LongboneBook.Deed.values()) {
			check(helper, words.has("book.jaymospowers.longbone." + deed.key()), "Kerrec wrote nothing of %s", deed);
		}
		for (final String what : new String[] {"begins", "there", "ends"}) {
			check(helper, words.has("book.jaymospowers.longbone." + what), "the book has no %s", what);
		}
		for (final String what : new String[] {"opt.book", "kerrec.book", "kerrec.book.not", "kerrec.book.have", "opt.home", "opt.home.go", "opt.home.stay", "opt.home.no", "wendle.home", "wendle.home.go", "wendle.home.stay",
			"wendle.home.no", "opt.letter", "kerrec.letter", "opt.back", "kerrec.back", "kerrec.wait"}) {
			check(helper, words.has(LongboneTalk.KEY + what), "nobody has words for %s", what);
		}
		for (final String what : new String[] {"opt.turn", "tatter.turn", "opt.turn.again", "tatter.turn.again", "opt.splinter", "opt.splinter.go", "opt.splinter.no", "opt.splinter.again", "wendle.splinter", "wendle.splinter.no", "opt.ask", "opt.ask.go", "opt.ask.no", "opt.hand.again", "tatter.ask", "tatter.ask.no", "tatter.wait"}) {
			check(helper, words.has(LongboneTalk.KEY + what), "nobody has words for %s", what);
		}
		helper.succeed();
	}

	/** The ribs along the run are where they're said to be, with ground to run on between, and room to stand and hold on. */
	@GameTest
	public void theRunHasARibAtTheEndOfIt(final GameTestHelper helper) {
		for (final long seed : new long[] {3L, 88L, 12345L, 777L}) {
			final ShoreLand land = ShoreLand.of(ShoreWorld.LONGBONE, seed);
			for (final int rib : new int[] {-2, -1}) {
				final BlockPos foot = land.foot(rib);
				check(helper, land.bone(rib, foot.getX(), foot.getY() + 1, foot.getZ()), "seed %s: rib %s isn't at its foot, %s", seed, rib, foot);
				check(helper, Math.abs(foot.getX() - LongboneRun.START_X) < 22, "seed %s: rib %s's foot, %s, is out of the swell's way", seed, rib, foot);
			}
			final BlockPos goal = land.foot(-1);
			check(helper, goal.getZ() - LongboneRun.START_Z > 90, "seed %s: it's no run at all to %s", seed, goal);
			int was = land.ground(LongboneRun.START_X, LongboneRun.START_Z);
			for (int z = LongboneRun.START_Z; z <= goal.getZ() + 8; z++) {
				final int now = land.ground(LongboneRun.START_X, z);
				check(helper, Math.abs(now - was) <= 2, "seed %s: a cliff at %s", seed, z);
				check(helper, !land.bone(-2, LongboneRun.START_X, now + 1, z), "seed %s: bone in the middle of the way at %s", seed, z);
				was = now;
			}
			for (final int[] off : LongboneRun.HOLDING.values()) {
				final int x = goal.getX() + off[0], z = goal.getZ() + off[1], y = land.ground(x, z) + 1;
				check(helper, Math.hypot(off[0], off[1]) < LongboneRun.SAFE, "somebody holds on where it isn't safe");
				check(helper, !land.bone(-1, x, y, z) && !land.bone(-1, x, y + 1, z), "seed %s: %s, %s is inside the rib", seed, off[0], off[1]);
			}
		}
		helper.succeed();
	}

	/** Who it catches, and who's safe. */
	@GameTest
	public void boneIsSafeAndTheRestIsNot(final GameTestHelper helper) {
		final java.util.List<BlockPos> feet = java.util.List.of(new BlockPos(78, 80, -144), new BlockPos(78, 80, -48));
		final java.util.function.BiFunction<net.minecraft.world.phys.Vec3, Double, LongboneRun.Fate> fate = (at, crest) -> LongboneRun.fate(at, 81.0, crest, 5.0, feet);
		final net.minecraft.world.phys.Vec3 out = new net.minecraft.world.phys.Vec3(66.0, 81.0, -100.0);
		check(helper, fate.apply(out, -120.0) == LongboneRun.Fate.RUNS, "ahead of it they're still running");
		check(helper, fate.apply(out, -98.0) == LongboneRun.Fate.CAUGHT, "it has gone under them");
		check(helper, fate.apply(out.add(60.0, 0.0, 0.0), -98.0) == LongboneRun.Fate.CAUGHT, "stepping out to the side is no way out");
		check(helper, fate.apply(out.add(0.0, 12.0, 0.0), -98.0) == LongboneRun.Fate.RUNS, "but over the top of it is");
		check(helper, fate.apply(new net.minecraft.world.phys.Vec3(71.0, 81.0, -146.0), -98.0) == LongboneRun.Fate.RUNS, "the rib on the way is safe, but it isn't the end");
		check(helper, fate.apply(new net.minecraft.world.phys.Vec3(72.0, 81.0, -54.0), -40.0) == LongboneRun.Fate.SAFE, "at the big rib they've made it");
		check(helper, fate.apply(new net.minecraft.world.phys.Vec3(62.0, 81.0, -200.0), -180.0) == LongboneRun.Fate.RUNS, "nobody's caught while it's still under the camp");
		helper.succeed();
	}
}
