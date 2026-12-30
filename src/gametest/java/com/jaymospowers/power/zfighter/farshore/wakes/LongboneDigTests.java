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
			for (final String what : new String[] {"first", "after"}) {
				check(helper, words.has(LongboneTalk.KEY + who.key() + "." + what), "%s has no words for %s", who, what);
			}
			for (final java.util.List<String> asks : java.util.List.of(LongboneTalk.BEFORE, LongboneTalk.AFTER)) {
				for (final String what : asks) {
					check(helper, words.has(LongboneTalk.KEY + who.key() + "." + what) && words.has(LongboneTalk.KEY + "opt." + who.key() + "." + what), "%s has no words for %s", who, what);
				}
			}
		}
		helper.succeed();
	}
}
