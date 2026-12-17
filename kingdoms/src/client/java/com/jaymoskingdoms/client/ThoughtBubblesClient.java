package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.ThoughtBubbles;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Client renderer for {@link ThoughtBubbles}: draws a compact billboard thought bubble with an icon above a villager's
 * head, using screen-space projection (like {@link HeartPopsClient}) and completely separate from {@code SpeechBubbles}.
 */
public final class ThoughtBubblesClient {
	private static final class Entry {
		final byte icon;
		final long born;
		final int life;

		Entry(byte icon, long born, int life) {
			this.icon = icon;
			this.born = born;
			this.life = life;
		}
	}

	private static final Map<Integer, Entry> ACTIVE = new HashMap<>();

	private ThoughtBubblesClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ThoughtBubbles.Bubble.TYPE, (payload, context) -> {
			Minecraft mc = Minecraft.getInstance();
			long now = mc.level == null ? 0L : mc.level.getGameTime();
			Entry was = ACTIVE.get(payload.entityId());
			if (was != null && was.icon == payload.icon() && now - was.born < was.life) {
				// (held up while you attend to them: the same bubble runs on rather than popping in again)
				ACTIVE.put(payload.entityId(), new Entry(was.icon, was.born, (int)(now - was.born) + payload.ticks()));
			} else {
				ACTIVE.put(payload.entityId(), new Entry(payload.icon(), now, payload.ticks()));
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ACTIVE.clear());
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosKingdoms.id("thought_bubbles"), ThoughtBubblesClient::draw);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (ACTIVE.isEmpty() || mc.level == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		long now = mc.level.getGameTime();

		for (Iterator<Map.Entry<Integer, Entry>> it = ACTIVE.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Integer, Entry> mapEntry = it.next();
			Entry entry = mapEntry.getValue();
			float age = now - entry.born + partial;
			if (age >= entry.life) {
				it.remove();
				continue;
			}
			Entity entity = mc.level.getEntity(mapEntry.getKey());
			if (entity == null || !entity.isAlive() || DialogueCinematic.hidesPlayer(entity)) {
				continue;
			}
			if (mc.player != null && entity.distanceToSqr(mc.player) > 24.0 * 24.0) {
				continue;
			}
			float bob = Mth.sin(age * 0.16F) * 0.05F;
			Vec3 worldPos = entity.getPosition(partial).add(0.0, entity.getBbHeight() + 0.72 + bob, 0.0);
			int[] xy = HeartPopsClient.toScreen(mc, graphics, worldPos);
			if (xy == null) {
				continue;
			}
			// (in over a few ticks and out over the last few, however long it's held up)
			float fade = Math.min(1.0F, Math.min(age / 6.0F, (entry.life - age) / 8.0F));
			int alpha = Mth.clamp((int) (220 * fade), 24, 220);

			int cx = xy[0];
			int cy = xy[1];
			int half = 11;
			int bg = ARGB.color(alpha, 0xF5F1E6);
			int rim = ARGB.color(alpha, rimColour(entry.icon));

			// Rounded thought bubble pill + two trailing thought dots
			graphics.fill(cx - half + 2, cy - half, cx + half - 2, cy + half, bg);
			graphics.fill(cx - half, cy - half + 2, cx + half, cy + half - 2, bg);
			graphics.fill(cx - half + 2, cy - half - 1, cx + half - 2, cy - half, rim);
			graphics.fill(cx - half + 2, cy + half, cx + half - 2, cy + half + 1, rim);
			graphics.fill(cx - half - 1, cy - half + 2, cx - half, cy + half - 2, rim);
			graphics.fill(cx + half, cy - half + 2, cx + half + 1, cy + half - 2, rim);
			// Small thought trail dots below the pill
			graphics.fill(cx - 2, cy + half + 2, cx + 1, cy + half + 5, bg);
			graphics.fill(cx - 4, cy + half + 6, cx - 2, cy + half + 8, bg);

			if (entry.icon == ThoughtBubbles.PONDERING) {
				// (Pondering) a small "...": three dots, one after another
				int dot = ARGB.color(alpha, 0x5A5348);
				int lit = (int) (age / 6.0F) % 4;
				for (int i = 0; i < 3; i++) {
					if (i < lit || lit == 3) {
						graphics.fill(cx - 6 + i * 5, cy - 1, cx - 4 + i * 5, cy + 1, dot);
					}
				}
				continue;
			}
			Item iconItem = iconItem(entry.icon);
			graphics.item(com.jaymoskingdoms.Crude.stack(iconItem), cx - 8, cy - 8);
		}
	}

	private static Item iconItem(byte icon) {
		Item errand = ThoughtBubbles.errandItem(icon);
		if (errand != null) {
			return errand;
		}
		return switch (icon) {
			case ThoughtBubbles.HUNGRY -> Items.BREAD;
			case ThoughtBubbles.MISSING_TOOL -> Items.IRON_PICKAXE;
			case ThoughtBubbles.CHATTING -> Items.WRITABLE_BOOK;
			case ThoughtBubbles.SLEEPY -> Items.CLOCK;
			case ThoughtBubbles.FRIGHTENED -> Items.SHIELD;
			case ThoughtBubbles.HAPPY -> Items.EMERALD;
			default -> Items.PAPER;
		};
	}

	private static int rimColour(byte icon) {
		return switch (icon) {
			case ThoughtBubbles.HUNGRY -> 0xC47B2B;
			case ThoughtBubbles.MISSING_TOOL -> 0x7A7F8A;
			case ThoughtBubbles.CHATTING -> 0x4A7CA5;
			case ThoughtBubbles.SLEEPY -> 0x6F5BA8;
			case ThoughtBubbles.FRIGHTENED -> 0xC73838;
			case ThoughtBubbles.HAPPY -> 0x46A858;
			default -> 0x8B8376;
		};
	}
}
