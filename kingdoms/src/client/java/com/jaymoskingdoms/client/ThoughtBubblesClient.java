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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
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
		final String item;

		Entry(byte icon, long born, int life, String item) {
			this.icon = icon;
			this.born = born;
			this.life = life;
			this.item = item;
		}
	}

	private static final Map<Integer, Entry> ACTIVE = new HashMap<>();
	/**
	 * Andy's picks a1, a2 (2026-12-17): a heart bubble (down or up) over someone whose hearts for you just changed. It goes
	 * over whatever their bubble showed for its few seconds, and it's yours alone (the change is sent only to you).
	 */
	private static final Map<Integer, Entry> FELT = new HashMap<>();
	/**
	 * (Andy's picks h2, h3, 2026-12-18) The ids of those this player is fighting ({@link com.jaymoskingdoms.FightFoes}): no
	 * bubble of any kind over them, so nothing sits over your target.
	 */
	private static java.util.Set<Integer> foes = java.util.Set.of();
	/** (Andy's pick h1) A heart bubble shows only this near (blocks), and only if you can see them. */
	static final double HEART_RANGE = 8.0;

	/** Pixel art for the drawn icons (Andy's pick a4): each letter a colour ({@link #paint}), '.' nothing. */
	private static final String[] HEART_DOWN = {
		".RR.RR..A.",
		"RRRRRRR.A.",
		"RRRRRRR.A.",
		".RRRRR.AAA",
		"..RRR...A.",
		"...R......"};
	private static final String[] HEART_UP = {
		"........A.",
		".GG.GG.AAA",
		"GGGGGGG.A.",
		"GGGGGGG.A.",
		".GGGGG..A.",
		"..GGG.....",
		"...G......"};
	private static final String[] BANG = {
		"KK",
		"KK",
		"KK",
		"KK",
		"KK",
		"..",
		"KK"};
	private static final String[] SNORE = {
		".....KKK",
		"......K.",
		".....KKK",
		"KKKK....",
		"..K.....",
		".K......",
		"KKKK...."};
	private static final String[] QUOTES = {
		"KK..KK",
		"KK..KK",
		".K...K",
		"K...K."};
	private static final String[] SMILE = {
		".K..K.",
		".K..K.",
		"......",
		"K....K",
		".KKKK."};
	private static final String[] FLAME = {
		"...O....",
		"..OO....",
		"..OOO.O.",
		".OOYOOO.",
		".OYYYOO.",
		"OOYYYYOO",
		"OOYYYYOO",
		".OOYYOO.",
		"..OOOO.."};

	private ThoughtBubblesClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ThoughtBubbles.Bubble.TYPE, (payload, context) -> {
			if (payload.icon() == ThoughtBubbles.HEARTS_DOWN || payload.icon() == ThoughtBubbles.HEARTS_UP) {
				felt(payload.entityId(), payload.icon() == ThoughtBubbles.HEARTS_DOWN);
				return;
			}
			long now = now();
			Entry was = ACTIVE.get(payload.entityId());
			if (was != null && was.icon == payload.icon() && was.item.equals(payload.item()) && now - was.born < was.life) {
				// (held up while you attend to them: the same bubble runs on rather than popping in again)
				ACTIVE.put(payload.entityId(), new Entry(was.icon, was.born, (int)(now - was.born) + payload.ticks(), was.item));
			} else {
				ACTIVE.put(payload.entityId(), new Entry(payload.icon(), now, payload.ticks(), payload.item()));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(com.jaymoskingdoms.FightFoes.Foes.TYPE,
			(payload, context) -> foes = java.util.Set.copyOf(payload.ids()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ACTIVE.clear();
			FELT.clear();
			foes = java.util.Set.of();
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosKingdoms.id("thought_bubbles"), ThoughtBubblesClient::draw);
	}

	private static long now() {
		Minecraft mc = Minecraft.getInstance();
		return mc.level == null ? 0L : mc.level.getGameTime();
	}

	/**
	 * Andy's picks a1, a2: {@code entityId}'s hearts for you just went down (or up): a heart bubble over them for
	 * {@link ThoughtBubbles#FELT_TICKS}. A second change the same way while it's up keeps it up.
	 */
	public static void felt(int entityId, boolean down) {
		long now = now();
		byte icon = down ? ThoughtBubbles.HEARTS_DOWN : ThoughtBubbles.HEARTS_UP;
		Entry was = FELT.get(entityId);
		if (was != null && was.icon == icon && now - was.born < was.life) {
			FELT.put(entityId, new Entry(icon, was.born, (int)(now - was.born) + ThoughtBubbles.FELT_TICKS, ""));
		} else {
			FELT.put(entityId, new Entry(icon, now, ThoughtBubbles.FELT_TICKS, ""));
		}
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (ACTIVE.isEmpty() && FELT.isEmpty() || mc.level == null) {
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		long now = mc.level.getGameTime();
		FELT.values().removeIf(e -> now - e.born >= e.life || now < e.born);
		// (a heart bubble stands over whatever the bubble showed: those under it wait)
		java.util.Set<Integer> hearts = new java.util.HashSet<>();
		for (Map.Entry<Integer, Entry> felt : FELT.entrySet()) {
			if (heartSeen(mc, felt.getKey()) && draw(graphics, mc, felt.getKey(), felt.getValue(), now, partial)) {
				hearts.add(felt.getKey());
			}
		}

		for (Iterator<Map.Entry<Integer, Entry>> it = ACTIVE.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Integer, Entry> mapEntry = it.next();
			Entry entry = mapEntry.getValue();
			float age = now - entry.born + partial;
			if (age >= entry.life) {
				it.remove();
				continue;
			}
			if (!hearts.contains(mapEntry.getKey())) {
				draw(graphics, mc, mapEntry.getKey(), entry, now, partial);
			}
		}
	}

	/** (Andy's pick h1) A heart bubble over {@code entityId} shows: they're within {@link #HEART_RANGE} and in sight. */
	private static boolean heartSeen(Minecraft mc, int entityId) {
		Entity entity = mc.level.getEntity(entityId);
		return entity != null && mc.player != null && entity.distanceToSqr(mc.player) <= HEART_RANGE * HEART_RANGE
			&& mc.player.hasLineOfSight(entity);
	}

	/** Draws {@code entry} over {@code entityId}; false if it isn't drawn (gone, too far, someone you're fighting...). */
	private static boolean draw(GuiGraphicsExtractor graphics, Minecraft mc, int entityId, Entry entry, long now, float partial) {
		float age = now - entry.born + partial;
		if (age >= entry.life || foes.contains(entityId)) {
			return false;
		}
		Entity entity = mc.level.getEntity(entityId);
		if (entity == null || !entity.isAlive() || DialogueCinematic.hidesPlayer(entity) || com.jaymoskingdoms.client.films.LoreFilmClient.hides(entity)) {
			return false;
		}
		if (mc.player != null && entity.distanceToSqr(mc.player) > 24.0 * 24.0) {
			return false;
		}
		float bob = Mth.sin(age * 0.16F) * 0.05F;
		Vec3 worldPos = entity.getPosition(partial).add(0.0, entity.getBbHeight() + 0.72 + bob, 0.0);
		int[] xy = HeartPopsClient.toScreen(mc, graphics, worldPos);
		if (xy == null) {
			return false;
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
			return true;
		}
		String[] art = art(entry.icon);
		if (art != null) {
			// (Andy's pick a4) feelings drawn, not stood for by an item
			paint(graphics, art, cx, cy, alpha, rimColour(entry.icon));
			return true;
		}
		Item iconItem = iconItem(entry.icon, entry.item);
		graphics.item(com.jaymoskingdoms.Crude.stack(iconItem), cx - 8, cy - 8);
		return true;
	}

	/** The drawn icon for {@code icon}, or null where it shows an item. */
	private static String @org.jspecify.annotations.Nullable [] art(byte icon) {
		return switch (icon) {
			case ThoughtBubbles.HEARTS_DOWN -> HEART_DOWN;
			case ThoughtBubbles.HEARTS_UP -> HEART_UP;
			case ThoughtBubbles.FRIGHTENED -> BANG;
			case ThoughtBubbles.SLEEPY -> SNORE;
			case ThoughtBubbles.CHATTING -> QUOTES;
			case ThoughtBubbles.HAPPY -> SMILE;
			case ThoughtBubbles.FIRE -> FLAME;
			default -> null;
		};
	}

	/** {@code art} drawn two pixels a dot, centred on {@code cx, cy}; 'K' is {@code ink}, the other letters their own colours. */
	private static void paint(GuiGraphicsExtractor graphics, String[] art, int cx, int cy, int alpha, int ink) {
		int width = 0;
		for (String row : art) {
			width = Math.max(width, row.length());
		}
		int left = cx - width;
		int top = cy - art.length;
		for (int y = 0; y < art.length; y++) {
			String row = art[y];
			for (int x = 0; x < row.length(); x++) {
				int rgb = switch (row.charAt(x)) {
					case 'K' -> ink;
					case 'R' -> 0xD8323C;
					case 'G' -> 0x3FAE4F;
					case 'O' -> 0xE0601E;
					case 'Y' -> 0xF6C445;
					case 'A' -> 0x3A3430;
					default -> -1;
				};
				if (rgb >= 0) {
					graphics.fill(left + x * 2, top + y * 2, left + x * 2 + 2, top + y * 2 + 2, ARGB.color(alpha, rgb));
				}
			}
		}
	}

	private static Item iconItem(byte icon, String item) {
		Item errand = ThoughtBubbles.errandItem(icon);
		if (errand != null) {
			return errand;
		}
		if (!item.isEmpty()) {
			// (a fighter's own weapon, a shooed beast's egg)
			Identifier id = Identifier.tryParse(item);
			Item named = id == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
			if (named != Items.AIR) {
				return named;
			}
		}
		return switch (icon) {
			case ThoughtBubbles.HUNGRY -> Items.BREAD;
			case ThoughtBubbles.MISSING_TOOL -> Items.IRON_PICKAXE;
			case ThoughtBubbles.FIGHTING -> Items.IRON_SWORD;
			case ThoughtBubbles.WATCHING -> Items.SPYGLASS;
			case ThoughtBubbles.TENDING -> BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", "linen_bandage"))
				.orElse(Items.PAPER);
			case ThoughtBubbles.DEAD -> Items.IRON_SHOVEL;
			case ThoughtBubbles.PRISONER -> Items.LEAD;
			case ThoughtBubbles.LOOTING -> Items.BUNDLE;
			case ThoughtBubbles.LATE -> Items.CLOCK;
			case ThoughtBubbles.SHOOING -> Items.WHEAT;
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
			case ThoughtBubbles.HAPPY, ThoughtBubbles.HEARTS_UP -> 0x46A858;
			case ThoughtBubbles.HEARTS_DOWN -> 0xC73838;
			case ThoughtBubbles.FIGHTING -> 0xA33B2B;
			case ThoughtBubbles.WATCHING -> 0xB08A3A;
			case ThoughtBubbles.TENDING -> 0x9A6A5A;
			case ThoughtBubbles.DEAD -> 0x4A4A4A;
			case ThoughtBubbles.PRISONER, ThoughtBubbles.LOOTING -> 0x7A5A3A;
			case ThoughtBubbles.LATE -> 0x6F5BA8;
			case ThoughtBubbles.SHOOING -> 0x8B6B3E;
			case ThoughtBubbles.FIRE -> 0xE0601E;
			default -> 0x8B8376;
		};
	}
}
