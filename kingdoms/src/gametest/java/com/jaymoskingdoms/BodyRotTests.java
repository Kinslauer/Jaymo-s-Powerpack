package com.jaymoskingdoms;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.Blocks;

/**
 * Game test for a body's rot from end to end on its one clock (Andy, 2026-12-31): Jaymo's Kitchen's corpse of a pig swells
 * before any sore opens, has gone flat and opened by the middle, is dry near the end, and leaves bones whose scraps are dried,
 * not raw. Kitchen is reached by name, as Kingdoms never compiles against it.
 */
public final class BodyRotTests {
	/** How long an animal's body lies before it's bones (ticks: Kitchen's {@code ROT_TICKS}). */
	private static final int ROT_TICKS = 12000;
	/** {@code Wear}'s fields: dark, bare, and the flags of bones left lying and of dried scraps. */
	private static final int DARK = 3, BARE = 6, FRAME_BIT = 27, DRY_BIT = 31;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static List<Entity> bodies(final GameTestHelper helper, final Entity by) {
		return helper.getLevel().getEntities((Entity) null, by.getBoundingBox().inflate(3.0), e -> e.getClass().getSimpleName().equals("CorpseEntity"));
	}

	private static Object call(final Object on, final String name) {
		try {
			final Method method = on.getClass().getMethod(name);
			return method.invoke(on);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(name, e);
		}
	}

	private static float wear(final String name, final float rot) {
		try {
			return (float) Class.forName("com.jaymoskitchen.corpse.Wear").getMethod(name, float.class).invoke(null, rot);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(name, e);
		}
	}

	private static void age(final Entity body, final float share) {
		try {
			final Field age = body.getClass().getDeclaredField("age");
			age.setAccessible(true);
			age.setInt(body, Math.round(ROT_TICKS * share));
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException("age", e);
		}
	}

	private static int level(final Entity body, final int field) {
		return (int) call(body, "wear") >> field & 7;
	}

	@GameTest(maxTicks = 200)
	public void aBodyRotsInOrder(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final Pig pig = helper.spawn(EntityTypes.PIG, new BlockPos(3, 1, 3));
		// (nobody spawns on a roof, which this floor is: it is put back)
		pig.snapTo(helper.absoluteVec(net.minecraft.world.phys.Vec3.atBottomCenterOf(new BlockPos(3, 1, 3))));
		pig.kill(helper.getLevel());
		final Entity[] found = {null};
		helper.startSequence().thenWaitUntil(() -> {
			check(helper, !bodies(helper, pig).isEmpty(), "the pig left no body");
			found[0] = bodies(helper, pig).getFirst();
		}).thenExecute(() -> age(found[0], 0.36F)).thenIdle(12).thenExecute(() -> {
				final Entity body = found[0];
				check(helper, !body.isRemoved(), "the body is gone: %s", body.getRemovalReason());
				final float rot = (float) call(body, "rotShare");
				check(helper, rot > 0.34F && rot < 0.39F, "a third rotted, it says %s", rot);
				check(helper, wear("swelling", rot) > 0.9F && level(body, DARK) == 0, "it should be swollen, no sore open yet");
				age(body, 0.55F);
			}).thenIdle(12).thenExecute(() -> {
				final Entity body = found[0];
				check(helper, !body.isRemoved(), "the body is gone: %s", body.getRemovalReason());
				check(helper, wear("swelling", (float) call(body, "rotShare")) == 0.0F && level(body, DARK) > 0 && level(body, BARE) == 0,
					"it should have burst: flat, sores open, no bone yet");
				age(body, 0.96F);
			}).thenIdle(12).thenExecute(() -> {
				final Entity body = found[0];
				check(helper, !body.isRemoved(), "the body is gone: %s", body.getRemovalReason());
				check(helper, wear("drying", (float) call(body, "rotShare")) == 1.0F && level(body, BARE) >= 3, "it should be hide on bones");
				age(body, 1.0F);
			}).thenIdle(5).thenExecute(() -> {
				check(helper, found[0].isRemoved(), "the body should have gone, and left its skeleton");
				final List<Entity> bones = bodies(helper, found[0]);
				check(helper, bones.size() == 1, "one skeleton should be left, not %s; the test is at %s", bones.stream().map(e -> e.position() + " " + e.entityTags()).toList(),
					helper.absolutePos(BlockPos.ZERO));
				final int wear = (int) call(bones.getFirst(), "wear");
				check(helper, (wear >> FRAME_BIT & 1) == 1 && (wear >>> DRY_BIT) == 1, "bones with dried scraps on them should be left, not wear %s", wear);
			}).thenSucceed();
	}
}
