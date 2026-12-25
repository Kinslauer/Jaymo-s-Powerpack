package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.NanoInput;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * The lava shell, on screen (see server.LavaShellServer): the cubes of anyone whose shell is up glow a hot orange and smoke,
 * suit plates and all, and in first person your screen's edges glow hot.
 */
public final class LavaShellLook {
	private LavaShellLook() {
	}

	/** A shell lasts two seconds at most: past this with no word, it's gone anyway (ms). */
	private static final long LONGEST = 3000L;
	/** The light between the cubes of a shell. */
	public static final int MOLTEN = 0xFF6A1A;
	private static final int FULL_BRIGHT = 15728880;

	/** Shells up: entity id to when they came up (ms). */
	private static final Map<Integer, Long> SHELLS = new HashMap<>();

	public static void register() {
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "lava_shell"),
			(graphics, delta) -> edges(graphics));
	}

	public static void receive(final NanoPayloads.LavaShell shell) {
		final Minecraft minecraft = Minecraft.getInstance();
		final boolean mine = minecraft.player != null && minecraft.player.getId() == shell.entityId();
		if (shell.state() == NanoPayloads.LavaShell.UP) {
			SHELLS.put(shell.entityId(), System.currentTimeMillis());
			if (mine) {
				NanoInput.told(Txt.t("lava_shell.took_the_heat", "Your nanites took the heat").withColor(0xFFB060));
			}
			return;
		}
		SHELLS.remove(shell.entityId());
		if (mine && shell.state() == NanoPayloads.LavaShell.CRACKED) {
			NanoInput.told(Txt.t("lava_shell.cracked", "Your shell cracked: out of energy").withColor(0xFF6A4A));
		}
	}

	public static void clear() {
		SHELLS.clear();
	}

	/** Is this entity's shell up? */
	public static boolean up(final int entityId) {
		return SHELLS.containsKey(entityId);
	}

	/** How hot this body glows (0: no shell up), coming up over a few ticks and then breathing slowly. */
	public static float heat(final int entityId) {
		final Long since = SHELLS.isEmpty() ? null : SHELLS.get(entityId);
		if (since == null) {
			return 0.0F;
		}
		final float ms = System.currentTimeMillis() - since;
		return Mth.clamp(ms / 150.0F, 0.0F, 1.0F) * (0.85F + 0.15F * Mth.sin(ms / 160.0F));
	}

	/** A cube's color (ARGB, multiplied with its picture) this hot: toward orange. */
	public static int hot(final int argb, final float heat) {
		if (heat <= 0.0F) {
			return argb;
		}
		return (argb & 0xFFFF0000) | Math.round(((argb >> 8) & 0xFF) * (1.0F - 0.28F * heat)) << 8 | Math.round((argb & 0xFF) * (1.0F - 0.6F * heat));
	}

	/** Hot cubes light themselves. */
	public static int light(final int light, final float heat) {
		return heat > 0.0F ? FULL_BRIGHT : light;
	}

	public static void tick(final Minecraft minecraft) {
		if (minecraft.level == null || SHELLS.isEmpty() || minecraft.isPaused()) {
			return;
		}
		final long now = System.currentTimeMillis();
		final Iterator<Map.Entry<Integer, Long>> it = SHELLS.entrySet().iterator();
		while (it.hasNext()) {
			final Map.Entry<Integer, Long> shell = it.next();
			final Entity entity = minecraft.level.getEntity(shell.getKey());
			if (entity == null || now - shell.getValue() > LONGEST) {
				it.remove();
				continue;
			}
			// (not your own in first person: it would be in your eyes)
			final boolean mine = entity == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
			if (!mine && minecraft.level.getRandom().nextInt(2) == 0) {
				minecraft.level.addParticle(ParticleTypes.LARGE_SMOKE, entity.getRandomX(0.5), entity.getBoundingBox().maxY + 0.1, entity.getRandomZ(0.5), 0.0, 0.06, 0.0);
			}
		}
	}

	/** Your own shell, in first person: the screen's edges glow hot. */
	private static void edges(final GuiGraphicsExtractor graphics) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || !minecraft.options.getCameraType().isFirstPerson()) {
			return;
		}
		final float heat = heat(minecraft.player.getId());
		if (heat <= 0.0F) {
			return;
		}
		final int w = graphics.guiWidth();
		final int h = graphics.guiHeight();
		final int band = Math.max(24, h / 5);
		final int full = ARGB.multiplyAlpha(0xCCFF6A10, heat);
		final int clear = 0x00FF6A10;
		graphics.fillGradient(0, 0, w, band, full, clear);
		graphics.fillGradient(0, h - band, w, h, clear, full);
		for (int i = 0; i < band; i += 2) {
			final int color = ARGB.multiplyAlpha(full, 1.0F - (float) i / band);
			graphics.fill(i, 0, i + 2, h, color);
			graphics.fill(w - i - 2, 0, w - i, h, color);
		}
	}
}
