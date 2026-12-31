package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.BodySizes;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.VillagerHeritage;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;

/**
 * Dege (2026-12-13): skeletons are the frames of the people who died, so "the skeleton mobs that spawn normally can take
 * after their new size/ heritage pool, for now just seeing larger and smaller skeletons". The first time a skeleton (a
 * stray, a bogged, any {@link AbstractSkeleton} but the wither skeleton, which is its own size) comes into the world, it is
 * given the body of someone born where it stands: a heritage rolled as a villager's is ({@link VillagerHeritage#roll}),
 * and a height in that heritage's range ({@link BodySizes}: a Sylvan's frame small, a Stoneborn's or Verdant's tall), drawn
 * as MCA draws a body that height (0.75x to 1.25x). Only the height for now: the skeleton is scaled whole
 * ({@link Attributes#SCALE}), its box and reach with it. The roll is kept on the skeleton (a lasting modifier), and a
 * skeleton already sized isn't rolled again; it keeps no heritage of its own.
 */
public final class SkeletonBodies {
	public static final Identifier SIZE_ID = JaymosKingdoms.id("skeleton_body_size");
	/** On a skeleton that has been given its body (whatever it came to, even the plain size). */
	static final String SIZED_TAG = "jaymoskingdoms.skeleton_sized";

	private SkeletonBodies() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register(SkeletonBodies::loaded);
	}

	/** Whose frame is sized from the heritage pool: every skeleton but the wither skeleton. */
	static boolean sized(Entity entity) {
		return entity instanceof AbstractSkeleton && !(entity instanceof WitherSkeleton);
	}

	private static void loaded(Entity entity, ServerLevel level) {
		if (!sized(entity) || entity.entityTags().contains(SIZED_TAG) || !(entity instanceof AbstractSkeleton skeleton)) {
			return;
		}
		skeleton.addTag(SIZED_TAG);
		AttributeInstance scale = skeleton.getAttribute(Attributes.SCALE);
		if (scale == null || scale.getModifier(SIZE_ID) != null) {
			return;
		}
		RandomSource random = skeleton.getRandom();
		BodySizes.Body body = BodySizes.of(VillagerHeritage.roll(level, skeleton.blockPosition(), random));
		float gene = BodySizes.spread(random.nextFloat(), body.minSize(), body.maxSize());
		// MCA's Size gene draws 0.75x at 0 and 1.25x at 1 (BodySizes#lengthFor)
		double grow = BodySizes.lengthFor(gene, 1.0F) - 1.0;
		if (Math.abs(grow) < 0.005) {
			return;
		}
		scale.addPermanentModifier(new AttributeModifier(SIZE_ID, grow, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
	}
}
