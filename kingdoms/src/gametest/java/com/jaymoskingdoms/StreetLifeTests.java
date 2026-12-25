package com.jaymoskingdoms;

import java.util.List;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The street-life pass (Andy, 2026-12-22: "an extensive addition to NPC actions, talk, behavior"): what can be checked with
 * no one playing. A scene takes its star off their rounds and gives them back; a loose hen is really there and marked as
 * the scene's; and what's fixed about a person (how they take rain, what they want from life) stays fixed.
 */
public final class StreetLifeTests {
	private static final int SIZE = 8;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Villager townsperson(final GameTestHelper helper, final int x, final int z) {
		for (int i = 0; i < SIZE; i++) {
			for (int j = 0; j < SIZE; j++) {
				helper.setBlock(new BlockPos(i, 0, j), Blocks.STONE);
			}
		}
		final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(x, 1, z));
		final Vec3 feet = helper.absoluteVec(new Vec3(x + 0.5, 1.0, z + 0.5));
		v.snapTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
		return v;
	}

	@GameTest
	public void aBuskerIsOffTheirRoundsWhileTheyPlay(final GameTestHelper helper) {
		final Villager v = townsperson(helper, 3, 3);
		check(helper, !StreetFolk.held(v) && !StreetScenes.in(v), "nothing has hold of them to start with");
		check(helper, StreetScenes.stage(helper.getLevel(), v, StreetScenes.Kind.BUSKER, 0), "the busker starts");
		check(helper, StreetScenes.in(v), "they're the star of a scene");
		check(helper, StreetFolk.held(v) && !Routines.idle(v), "and no errand takes them from it");
		check(helper, !StreetScenes.stage(helper.getLevel(), v, StreetScenes.Kind.DRUNK, 0), "one scene at a time each");
		StreetFolk.release(v);
		check(helper, !StreetFolk.held(v), "let go, they're free again");
		v.discard();
		helper.succeed();
	}

	@GameTest
	public void aLooseHenIsThereAndMarked(final GameTestHelper helper) {
		final Villager v = townsperson(helper, 3, 3);
		check(helper, StreetScenes.stage(helper.getLevel(), v, StreetScenes.Kind.HEN, 0), "the hen gets out");
		final Chicken hen = StreetScenes.henOf(v);
		check(helper, hen != null && hen.isAlive(), "there's a hen");
		check(helper, hen.entityTags().contains(StreetScenes.HEN_TAG), "marked as the scene's own, so nothing else takes it for a stray");
		// (where it stands isn't checked: the test floor hangs in the air, so OffRoofs takes it for a roof and sets the hen down beside it)
		hen.discard();
		v.discard();
		helper.succeed();
	}

	@GameTest
	public void whatIsFixedAboutAPersonStaysFixed(final GameTestHelper helper) {
		final Villager v = townsperson(helper, 3, 3);
		final int taste = InnerLives.rainTaste(v);
		check(helper, taste >= -1 && taste <= 1, "rain is loved, hated or nothing to them, was %s", taste);
		check(helper, InnerLives.rainTaste(v) == taste, "the same every time it's asked");
		final String want = InnerLives.want(v);
		check(helper, List.of(InnerLives.WANTS).contains(want) && want.equals(InnerLives.want(v)), "one want, for life, was %s", want);
		v.discard();
		helper.succeed();
	}
}
