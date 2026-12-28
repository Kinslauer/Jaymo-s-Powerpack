package com.jaymospowers.client.power.nanite.look;

import java.util.HashMap;
import java.util.Map;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Nanite mobs give themselves away a little more (designs 4 and 6), without glowing or showing through walls: a
 * hit scatters a few amethyst cubes off them, a faint clicking runs under their sounds now and then, and a nanite villager's
 * or wandering trader's trade screen has a small nanite cube by its name. (The scan outlines them: ScanPulse.)
 */
public final class NaniteMobTells {
	private NaniteMobTells() {
	}

	private static final DustParticleOptions CUBE = new DustParticleOptions(com.jaymospowers.power.nanite.mob.NaniteMobs.AMETHYST, 0.7F);
	/** Hurt last tick (entity id -> its hurt time then), to see a new hit. */
	private static final Map<Integer, Integer> HURT = new HashMap<>();
	/** The mob last right-clicked, and when (a trade screen opening right after is its). */
	private static int lastUsed = -1;
	/** Jaymo's Kingdoms' shop window, which takes the trade screen's place at a real shop, and its size (ShopScreen). */
	private static final String SHOP_SCREEN = "com.jaymoskingdoms.client.ShopScreen";
	private static final int SHOP_WIDTH = 330, SHOP_HEIGHT = 212;
	private static long lastUsedAt;

	public static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide()) {
				lastUsed = entity.getId();
				lastUsedAt = System.currentTimeMillis();
			}
			return InteractionResult.PASS;
		});
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			final boolean shop = SHOP_SCREEN.equals(screen.getClass().getName());
			if ((shop || screen instanceof MerchantScreen) && System.currentTimeMillis() - lastUsedAt < 3000L && client.level != null) {
				final Entity trader = client.level.getEntity(lastUsed);
				if (trader != null && NaniteMobs.is(trader)) {
					ScreenEvents.afterExtract(screen).register((shown, graphics, mouseX, mouseY, delta) -> {
						if (shop) {
							// (just off the shop window's top left corner)
							cube(graphics, Math.max(8, shown.width - Math.min(SHOP_WIDTH, shown.width - 16) - 12) - 8, (shown.height - Math.min(SHOP_HEIGHT, shown.height - 16)) / 2);
						} else {
							badge((MerchantScreen)shown, graphics);
						}
					});
				}
			}
		});
	}

	/** A little nanite cube just before the trade screen's title (the window is 276 by 166, its title centred right of the list). */
	private static void badge(final MerchantScreen screen, final net.minecraft.client.gui.GuiGraphicsExtractor graphics) {
		final Minecraft minecraft = Minecraft.getInstance();
		final int left = (screen.width - 276) / 2;
		final int top = (screen.height - 166) / 2;
		final int titleX = left + 49 + 276 / 2 - minecraft.font.width(screen.getTitle()) / 2;
		final int x = titleX - 10;
		cube(graphics, x, top + 6);
	}

	private static void cube(final net.minecraft.client.gui.GuiGraphicsExtractor graphics, final int x, final int y) {
		graphics.fill(x, y, x + 7, y + 7, 0xFF10181C);
		graphics.fill(x + 1, y + 1, x + 6, y + 6, 0xFF3FE6FF);
		graphics.fill(x + 1, y + 1, x + 6, y + 2, 0xFFFFFFFF);
	}

	/** Every tick: new hits on nanite mobs near you scatter cubes; now and then one clicks. */
	public static void tick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		final ClientLevel level = minecraft.level;
		if (player == null || level == null || minecraft.isPaused()) {
			return;
		}
		final AABB near = player.getBoundingBox().inflate(24.0);
		final Map<Integer, Integer> seen = new HashMap<>();
		for (LivingEntity mob : level.getEntitiesOfClass(LivingEntity.class, near, e -> !(e instanceof Player) && NaniteMobs.is(e))) {
			final int was = HURT.getOrDefault(mob.getId(), 0);
			if (mob.hurtTime > was) {
				// a hit: a few cubes scatter off it
				for (int i = 0; i < 6; i++) {
					level.addParticle(CUBE, mob.getX() + (level.getRandom().nextDouble() - 0.5) * mob.getBbWidth(),
						mob.getY() + level.getRandom().nextDouble() * mob.getBbHeight(), mob.getZ() + (level.getRandom().nextDouble() - 0.5) * mob.getBbWidth(),
						(level.getRandom().nextDouble() - 0.5) * 0.3, 0.15, (level.getRandom().nextDouble() - 0.5) * 0.3);
				}
			}
			seen.put(mob.getId(), mob.hurtTime);
			// a faint click, every few seconds (each mob its own rhythm), only close by
			if ((mob.tickCount + mob.getId() * 37) % 90 == 0 && mob.distanceToSqr(player) < 8.0 * 8.0) {
				level.playLocalSound(mob.getX(), mob.getY() + mob.getBbHeight() * 0.6, mob.getZ(), SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.NEUTRAL,
					0.06F, 1.9F + level.getRandom().nextFloat() * 0.2F, false);
			}
		}
		HURT.clear();
		HURT.putAll(seen);
	}
}
