package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.test.SwingShots;
import com.jaymospowers.test.nanite.FixedCamera;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;

/**
 * Test-only photo shoot of how the Solmeri carry and throw their javelins and rocks, a husk standing in for one of them (they are
 * MCA's): the sheaf on the back, then each throw a tick at a time. Runs only with SOLMERI_SHOTS set. Screenshots land in
 * build/clientgametest/screenshots.
 */
@SuppressWarnings("UnstableApiUsage")
public class SolmeriShots implements FabricClientGameTest {
	private static PathfinderMob mob;
	private static LivingEntity mark;

	@Override
	public void runTest(final ClientGameTestContext context) {
		if (System.getenv("SOLMERI_SHOTS") == null) {
			return;
		}
		context.getInput().resizeWindow(640, 480);
		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			singleplayer.getConnection().waitForChunksRender();
			final TestServerContext server = singleplayer.getServer();
			server.runCommand("time set noon");
			server.runCommand("gamemode creative @a");
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				client.options.fov().set(75);
				client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			});
			server.runOnServer(s -> {
				final var player = s.getPlayerList().getPlayers().getFirst();
				final ServerLevel level = player.level();
				mob = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
				mob.snapTo(player.getX() + 6.0, player.getY(), player.getZ(), 0.0F, 0.0F);
				mob.setNoAi(true);
				mob.addTag(Solmeri.TAG);
				mob.setAttached(Solmeri.STANDING, Solmeri.WARRIOR);
				for (final EquipmentSlot slot : EquipmentSlot.values()) {
					mob.setItemSlot(slot, ItemStack.EMPTY);
				}
				level.addFreshEntity(mob);
				SolmereGear.keep(level, mob);
				mark = EntityTypes.HUSK.create(level, EntitySpawnReason.COMMAND);
				mark.snapTo(mob.getX(), mob.getY(), mob.getZ() + 12.0, 180.0F, 0.0F);
				((PathfinderMob)mark).setNoAi(true);
				level.addFreshEntity(mark);
			});
			for (final String view : new String[] {"back", "side"}) {
				context.runOnClient(client -> {
					final double x = client.player.getX() + 6.0, z = client.player.getZ();
					final double dx = "back".equals(view) ? 1.2 : -3.4, dz = "back".equals(view) ? -3.2 : 0.6;
					FixedCamera.set(x + dx, client.player.getY() + 1.6, z + dz, (float)Math.toDegrees(Math.atan2(dx, -dz)),
						(float)Math.toDegrees(Math.atan2(0.5, Math.sqrt(dx * dx + dz * dz))));
				});
				context.waitTicks(30);
				SwingShots.clear(context);
				context.takeScreenshot("solmeri-" + view + "-rest");
				for (final boolean javelin : new boolean[] {true, false}) {
					server.runOnServer(s -> SolmereThrows.wind((ServerLevel)mob.level(), mob, mark, javelin));
					for (int tick = 0; tick < 12; tick++) {
						context.waitTicks(1);
						SwingShots.clear(context);
						context.takeScreenshot("solmeri-" + view + "-" + (javelin ? "javelin" : "rock") + "-" + String.format(Locale.ROOT, "%02d", tick));
					}
					context.waitTicks(20);
				}
			}
			FixedCamera.active = false;
			System.out.println("[solmeri-shots] done");
		}
	}
}
