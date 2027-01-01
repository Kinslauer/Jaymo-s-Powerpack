package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.gear.ItemCurses;
import com.jaymoskingdoms.player.gear.RelicCurses;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Where Jaymo's Powers' rings of power meet Kingdoms: who leaves them, and the curses they come with. */
public final class PowerRingTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static List<ItemEntity> lying(final ServerLevel level, final Vec3 at) {
		return level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(at, 6.0, 6.0, 6.0), e -> "PowerRingItem".equals(e.getItem().getItem().getClass().getSimpleName()));
	}

	@GameTest
	@SuppressWarnings("unchecked")
	public void theDeadLeaveThemCursed(final GameTestHelper helper) throws ReflectiveOperationException {
		final ServerLevel level = helper.getLevel(), home = level.getServer().overworld();
		final Vec3 at = helper.absoluteVec(new Vec3(4.0, 2.0, 4.0));
		final AttachmentType<Map<String, UUID>> count = (AttachmentType<Map<String, UUID>>) Class.forName("com.jaymospowers.baubles.rings.PowerRings").getField("OUT").get(null);
		// (put back in one go with no waiting, so no other test sees it)
		final Map<String, UUID> was = home.getAttached(count);
		home.removeAttached(count);
		try {
			check(helper, PowersCompat.ringFalls(level, at, "necromancer"), "the great necromancer should leave the Unseen Band");
			check(helper, !PowersCompat.ringFalls(level, at, Patron.TRUTH.key), "The Truth's champion has none to leave");
			for (final Patron patron : Patron.values()) {
				boolean fell = !patron.seven;
				for (int i = 0; i < 200 && !fell; i++) {
					fell = PowersCompat.ringFalls(level, at, patron.key);
				}
				check(helper, fell, "a champion of %s should leave a ring in the end", patron);
			}
			int kings = 0;
			for (int i = 0; i < 1000; i++) {
				kings += PowersCompat.ringFalls(level, at, "barrow") ? 1 : 0;
			}
			check(helper, kings == 9, "the barrow lords should leave nine, not %s", kings);
			int cursed = 0;
			for (final ItemEntity item : lying(level, at)) {
				final String id = BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).getPath(), curse = ItemCurses.tag(item.getItem());
				if (id.equals("unseen_band")) {
					check(helper, "clinging".equals(curse), "the Unseen Band should cling, not %s", curse);
				} else if (id.startsWith("ring_of_the_")) {
					check(helper, RelicCurses.KINDS.contains(curse), "%s should be cursed, not %s", id, curse);
				} else {
					check(helper, curse == null, "%s shouldn't be cursed: %s", id, curse);
				}
				cursed += curse == null ? 0 : 1;
				item.discard();
			}
			check(helper, cursed == 10, "ten cursed rings, not %s", cursed);
		} finally {
			if (was == null) {
				home.removeAttached(count);
			} else {
				home.setAttached(count, was);
			}
		}
		helper.succeed();
	}
}
