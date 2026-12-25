package com.jaymoskingdoms;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.entity.Visibility;

/** Game test for a chunk waking with someone in it who is taken away as they are heard of. */
public final class ChunkWakesTests {
	private static final String LEFT = "jaymoskingdoms-test.leftover";

	static {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(LEFT)) {
				entity.discard();
			}
		});
	}

	@GameTest(environment = "jaymoskingdoms-test:castles")
	public void aLeftoverGoesAsItsChunkWakes(final GameTestHelper helper) throws ReflectiveOperationException {
		final List<Entity> all = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			all.add(helper.spawn(EntityTypes.ARMOR_STAND, new BlockPos(3, 1, 3)));
		}
		all.get(1).addTag(LEFT);
		all.get(2).addTag(LEFT);
		final Field f = helper.getLevel().getClass().getDeclaredField("entityManager");
		f.setAccessible(true);
		final PersistentEntitySectionManager<?> manager = (PersistentEntitySectionManager<?>)f.get(helper.getLevel());
		final ChunkPos chunk = all.getFirst().chunkPosition();
		manager.updateChunkStatus(chunk, Visibility.HIDDEN);
		manager.updateChunkStatus(chunk, Visibility.TICKING);
		for (int i = 0; i < 4; i++) {
			if (all.get(i).isRemoved() != (i == 1 || i == 2)) {
				throw helper.assertionException("the %s of them %s", i, all.get(i).isRemoved() ? "went too" : "stayed");
			}
		}
		all.forEach(Entity::discard);
		helper.succeed();
	}
}
