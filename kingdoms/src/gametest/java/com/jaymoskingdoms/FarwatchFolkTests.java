package com.jaymoskingdoms;

import java.lang.reflect.Method;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;

/** The Farwatch's people as Jaymo's Powers brings them: each with a look of their own, and the druid and the mage with their wreaths on. */
public final class FarwatchFolkTests {
	private static final String FARWATCH = "com.jaymospowers.power.zfighter.farwatch.Farwatch", WREATHS = "com.jaymospowers.wreaths.";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static AttachmentType<?> attachment(final String cls, final String name) throws ReflectiveOperationException {
		return (AttachmentType<?>) Class.forName(cls).getField(name).get(null);
	}

	@GameTest
	public void theDruidAndTheMageWearTheirWreaths(final GameTestHelper helper) throws ReflectiveOperationException {
		if (!McaCompat.LOADED || !FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			helper.succeed();
			return;
		}
		final ServerLevel level = helper.getLevel(), home = level.getServer().overworld();
		final Class<?> who = Class.forName(FARWATCH + "$Who"), wreath = Class.forName(WREATHS + "SigilWreath");
		final Method come = Class.forName(FARWATCH).getDeclaredMethod("come", ServerLevel.class, who, Vec3.class, float.class),
			has = Class.forName(WREATHS + "WreathKeepers").getMethod("has", MinecraftServer.class, wreath);
		come.setAccessible(true);
		final AttachmentType<?> wears = attachment(WREATHS + "WreathKeepers", "WEARS"), roll = attachment(FARWATCH, "ROLL");
		// (nobody has had either of them in this world yet)
		home.removeAttached(attachment(WREATHS + "SigilWreaths", "OUT"));
		home.removeAttached(attachment(WREATHS + "WreathKeepers", "PARTED"));
		final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		try {
			for (final Object one : who.getEnumConstants()) {
				final Object theirs = who.getMethod("wreath").invoke(one);
				final PathfinderMob mob = (PathfinderMob) come.invoke(null, level, one, at, 0.0F);
				check(helper, mob != null, "%s should come", one);
				try {
					check(helper, FarwatchFolk.of(mob) != null, "%s should have a look of their own", one);
					check(helper, theirs != null == mob.hasAttached(wears), "%s should wear %s", one, theirs);
					if (theirs != null) {
						check(helper, (boolean) has.invoke(null, level.getServer(), theirs), "%s is %s's: no star holds it", theirs, one);
						mob.kill(level);
						check(helper, !(boolean) has.invoke(null, level.getServer(), theirs) && !mob.hasAttached(wears), "%s died, and %s is free", one, theirs);
					}
				} finally {
					mob.discard();
				}
			}
		} finally {
			home.removeAttached(roll);
		}
		helper.succeed();
	}
}
