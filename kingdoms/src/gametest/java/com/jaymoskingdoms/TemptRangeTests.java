package com.jaymoskingdoms;

import com.jaymoskingdoms.inhabitants.Inhabitants;
import com.jaymoskingdoms.mixin.MobAccessor;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.ai.goal.TemptGoal;

/**
 * Every mob of ours that follows held food ({@link TemptGoal}) has the {@code TEMPT_RANGE} the goal reads: without it the
 * server stops on the mob's first look round (beavers did).
 */
public final class TemptRangeTests {
	@GameTest
	public void everyTemptedMobHasATemptRange(final GameTestHelper helper) {
		final List<String> without = new ArrayList<>();
		boolean beaver = false;
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			final String from = BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace();
			// (a missile isn't a mob, and some can't be made without what fired them)
			if (!from.equals("jaymoskingdoms") && !from.equals("jaymospowers") || !DefaultAttributes.hasSupplier(type)
				|| !(type.create(helper.getLevel(), EntitySpawnReason.COMMAND) instanceof Mob mob)) {
				continue;
			}
			if (((MobAccessor)mob).jaymoskingdoms$goals().getAvailableGoals().stream().noneMatch(g -> g.getGoal() instanceof TemptGoal)) {
				continue;
			}
			beaver |= type == Inhabitants.BEAVER;
			if (!mob.getAttributes().hasAttribute(Attributes.TEMPT_RANGE)) {
				without.add(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
			}
		}
		if (!beaver) {
			throw helper.assertionException("the beaver should be among the mobs that follow held food");
		}
		if (!without.isEmpty()) {
			throw helper.assertionException("mobs that follow held food with no tempt range: %s", without);
		}
		helper.succeed();
	}
}
