package com.jaymospowers.core;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Who is too strong to grab ({@link Wrestle#need}). */
public final class WrestleTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Mob sized(final GameTestHelper helper, final EntityType<? extends Mob> type, final Identifier why, final double by) {
		final Mob mob = helper.spawn(type, 2, 1, 2);
		mob.getAttribute(Attributes.SCALE).addOrUpdateTransientModifier(new AttributeModifier(why, by, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		mob.refreshDimensions();
		return mob;
	}

	/** Kingdoms draws the strong up to a quarter taller: a man-sized foe of theirs is still one anybody can grab, a giant isn't. */
	@GameTest
	public void mightMakesNobodyTooStrongToGrab(final GameTestHelper helper) {
		final Identifier might = Identifier.fromNamespaceAndPath("jaymoskingdoms", "might_height"), giant = Identifier.fromNamespaceAndPath("jaymospowers-test", "giant");
		for (final EntityType<? extends Mob> type : java.util.List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.PILLAGER)) {
			final Mob strong = sized(helper, type, might, 0.25);
			check(helper, Wrestle.need(strong) == Wrestle.BASE_BRAWN, "a strong %s wants %s", type, Wrestle.need(strong));
			check(helper, Wrestle.own(strong) > Wrestle.BASE_BRAWN, "but wrestles as one: %s", Wrestle.own(strong));
			strong.discard();
			final Mob big = sized(helper, type, giant, 0.5);
			check(helper, Wrestle.need(big) > Wrestle.BASE_BRAWN, "a giant %s wants more, not %s", type, Wrestle.need(big));
			big.discard();
		}
		helper.succeed();
	}
}
