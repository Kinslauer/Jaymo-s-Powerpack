package com.jaymoskingdoms.client.bosses;

import com.jaymoskingdoms.bosses.BossPosture;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.bosses.BossStages;
import com.jaymoskingdoms.bosses.StagedBoss;
import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.client.mixin.tweaks.BossHealthOverlayAccessor;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * A staged boss's bar ({@link StagedBoss}, told by {@link BossStages}), in place of vanilla's for that boss and in our HUD's
 * look ({@link HudStyle}): its name in its colour over a flat bar, notches where its stages begin, a pale trail of the health
 * it has just lost, three stage gems lit as it goes, and the stage's name beside them; its posture bar (BossPosture) stays
 * right under it, and every other boss bar is drawn as vanilla draws it. When it changes stage the bar flashes and a banner
 * slides in naming the new stage (no change to the view). Ported from Celestial Ascent's {@code BossBarOverlay} by lonitys
 * (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}), drawn our own way.
 */
public final class StagedBossBars {
	/** Vanilla's bars: the first one's top, each one's height, and their width. */
	static final int TOP = 12, EACH = 19, BAR_W = 182;
	/** A staged bar: its bar's height, and the whole piece's height (bar, gems row, gap). */
	static final int BAR_H = 5, STAGED_EACH = 31;
	/** The stage gems: size and gap. */
	static final int GEM = 7, GEM_GAP = 3;
	/** Milliseconds: the bar's flash at a new stage; the banner's way in, stay and way out. */
	static final long FLASH_MS = 900, BANNER_IN = 450, BANNER_STAY = 3500, BANNER_OUT = 900;
	/** How fast the trail of lost health catches up (share of the gap a second). */
	static final float TRAIL_SPEED = 1.6F;

	private record Info(String boss, int stage, int color, long changedAt, int shape) {
	}

	private static final Map<UUID, Info> BARS = new HashMap<>();
	private static final Map<UUID, Float> TRAIL = new HashMap<>();
	private static long lastFrame;
	/** How much taller the bars stood last frame than vanilla's would (for the experience meter under them). */
	private static int extra;

	private static @Nullable Component bannerBoss, bannerStage;
	private static int bannerNumber, bannerColor;
	private static long bannerStart = Long.MIN_VALUE / 2;

	private StagedBossBars() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(BossStages.Stage.TYPE, (payload, context) -> accept(context.client(), payload));
		HudElementRegistry.replaceElement(VanillaHudElements.BOSS_BAR, old -> (graphics, delta) -> {
			if (!draw(graphics)) {
				extra = 0;
				old.extractRenderState(graphics, delta);
			}
		});
		HudElementRegistry.addLast(JaymosKingdoms.id("boss_stage_banner"), (HudElement)StagedBossBars::banner);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			BARS.clear();
			TRAIL.clear();
			bannerStage = null;
			extra = 0;
		});
	}

	/** How much further down the boss bars reach than vanilla's would, for pieces placed under them. */
	public static int extraHeight() {
		return extra;
	}

	private static void accept(Minecraft minecraft, BossStages.Stage m) {
		long now = Util.getMillis();
		Info old = BARS.get(m.bar());
		boolean changed = m.announce() || old != null && old.stage() != m.stage();
		BARS.put(m.bar(), new Info(m.boss(), m.stage(), m.color(), changed ? now : old == null ? Long.MIN_VALUE / 2 : old.changedAt(), m.shape()));
		if (m.announce()) {
			bannerBoss = Component.translatable(entityKey(m.boss()));
			bannerStage = Component.translatable(stageKey(m.boss(), m.stage()));
			bannerNumber = m.stage() + 1;
			bannerColor = m.color();
			bannerStart = now;
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ELDER_GUARDIAN_CURSE, 0.5F, 0.8F));
		}
	}

	static String entityKey(String boss) {
		return "entity." + boss.replace(':', '.');
	}

	static String stageKey(String boss, int stage) {
		return "boss." + boss.replace(':', '.') + ".stage" + (stage + 1);
	}

	// ---- the bars ---------------------------------------------------------------------------------------------------

	/** Draws every boss bar if a staged one is among them (true); otherwise leaves them to vanilla (false). */
	private static boolean draw(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		BossHealthOverlayAccessor overlay = (BossHealthOverlayAccessor)minecraft.gui.hud.getBossOverlay();
		Map<UUID, LerpingBossEvent> events = overlay.jaymoskingdoms$events();
		boolean any = false;
		for (UUID id : events.keySet()) {
			if (BARS.containsKey(id)) {
				any = true;
				break;
			}
		}
		if (!any) {
			return false;
		}
		graphics.nextStratum();
		long now = Util.getMillis();
		float dt = Math.min(0.25F, (now - lastFrame) / 1000.0F);
		lastFrame = now;
		Font font = minecraft.font;
		int x = graphics.guiWidth() / 2 - BAR_W / 2;
		int y = TOP;
		int drawn = 0;
		Set<UUID> postures = new HashSet<>();
		for (UUID id : events.keySet()) {
			if (BARS.containsKey(id)) {
				postures.add(BossPosture.barId(id));
			}
		}
		for (LerpingBossEvent event : events.values()) {
			if (postures.contains(event.getId())) {
				continue;
			}
			Info info = BARS.get(event.getId());
			if (info == null) {
				vanilla(graphics, overlay, font, x, y, event);
				y += EACH;
			} else {
				staged(graphics, font, x, y, event, info, now, dt);
				y += STAGED_EACH;
				LerpingBossEvent posture = events.get(BossPosture.barId(event.getId()));
				if (posture != null) {
					vanilla(graphics, overlay, font, x, y, posture);
					y += EACH;
					drawn++;
				}
			}
			drawn++;
			if (y >= graphics.guiHeight() / 3) {
				break;
			}
		}
		extra = Math.max(0, y - TOP - EACH * drawn);
		return true;
	}

	/** A bar as vanilla draws it: its name over it, centred. */
	private static void vanilla(GuiGraphicsExtractor graphics, BossHealthOverlayAccessor overlay, Font font, int x, int y, LerpingBossEvent event) {
		overlay.jaymoskingdoms$extractBar(graphics, x, y, event);
		Component name = event.getName();
		graphics.text(font, name, graphics.guiWidth() / 2 - font.width(name) / 2, y - 9, -1);
	}

	private static void staged(GuiGraphicsExtractor graphics, Font font, int x, int y, LerpingBossEvent event, Info info, long now, float dt) {
		int color = HudStyle.opaque(info.color());
		float flash = Math.max(0.0F, 1.0F - (now - info.changedAt()) / (float)FLASH_MS);
		float progress = event.getProgress();
		float trail = TRAIL.getOrDefault(event.getId(), progress);
		trail = trail > progress ? Math.max(progress, trail - Math.max(0.02F * dt, (trail - progress) * TRAIL_SPEED * dt)) : progress;
		TRAIL.put(event.getId(), trail);

		Component name = Component.translatable(entityKey(info.boss())).withStyle(ChatFormatting.BOLD);
		graphics.text(font, name, graphics.guiWidth() / 2 - font.width(name) / 2, y - 10, color, true);

		// the bar: frame, track, the trail of what was just lost, the fill, the notches where the stages begin
		graphics.fill(x - 1, y - 1, x + BAR_W + 1, y + BAR_H + 1, HudStyle.PLATE);
		graphics.fill(x, y, x + BAR_W, y + BAR_H, HudStyle.TRACK);
		int filled = Math.round(BAR_W * progress), trailTo = Math.round(BAR_W * trail);
		if (trailTo > filled) {
			graphics.fill(x + filled, y, x + trailTo, y + BAR_H, 0xC0FFFFFF);
		}
		if (filled > 0) {
			graphics.fill(x, y, x + filled, y + BAR_H, color);
			graphics.fill(x, y, x + filled, y + 1, 0x50FFFFFF);
		}
		int parts = BossStages.parts(info.shape());
		if (parts <= 0) {
			for (float t : StagedBoss.STAGES) {
				notch(graphics, x + Math.round(BAR_W * t), y);
			}
		} else {
			for (int k = 1; k < parts; k++) {
				notch(graphics, x + Math.round(BAR_W * k / (float)parts), y);
			}
		}
		if (flash > 0.0F) {
			graphics.fill(x, y, x + BAR_W, y + BAR_H, (int)(flash * 220) << 24 | 0xFFFFFF);
		}

		// the stage gems (three for a staged boss) and the stage's name
		int gems = BossStages.gems(info.shape());
		Component stageName = info.stage() == 0 ? null : Component.translatable(stageKey(info.boss(), info.stage()));
		int textW = stageName == null ? 0 : font.width(stageName) + 6;
		int rowW = gems * GEM + (gems - 1) * GEM_GAP + textW;
		int rx = graphics.guiWidth() / 2 - rowW / 2, ry = y + BAR_H + 4;
		for (int i = 0; i < gems; i++) {
			int gx = rx + i * (GEM + GEM_GAP);
			if (i > info.stage()) {
				HudStyle.plate(graphics, gx, ry, GEM, GEM, HudStyle.LOCKED, HudStyle.LOCKED_RIM);
				continue;
			}
			int grow = i == info.stage() && flash > 0.0F ? Math.round(2 * flash) : 0;
			HudStyle.plate(graphics, gx - grow, ry - grow, GEM + 2 * grow, GEM + 2 * grow, color, 0xFFFFFFFF);
			graphics.fill(gx + 1, ry + 1, gx + 3, ry + 3, 0xA0FFFFFF);
		}
		if (stageName != null) {
			graphics.text(font, stageName, rx + gems * GEM + (gems - 1) * GEM_GAP + 6, ry - 1, HudStyle.DIM, true);
		}
	}

	/** A gold notch across the bar at {@code nx}. */
	private static void notch(GuiGraphicsExtractor graphics, int nx, int y) {
		graphics.fill(nx - 1, y - 2, nx + 1, y + BAR_H + 2, 0xFF000000);
		graphics.fill(nx, y - 2, nx + 1, y + BAR_H + 2, HudStyle.GOLD);
	}

	// ---- the stage banner -------------------------------------------------------------------------------------------

	private static String roman(int n) {
		String[] all = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII"};
		return all[Math.clamp(n - 1, 0, all.length - 1)];
	}

	private static void banner(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		if (bannerStage == null || HudZones.hidden()) {
			return;
		}
		long age = Util.getMillis() - bannerStart;
		if (age < 0 || age > BANNER_STAY + BANNER_OUT) {
			return;
		}
		float in = Math.min(1.0F, age / (float)BANNER_IN);
		float out = age > BANNER_STAY ? Math.max(0.0F, 1.0F - (age - BANNER_STAY) / (float)BANNER_OUT) : 1.0F;
		float a = Math.min(in, out);
		if (a <= 0.02F) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int w = graphics.guiWidth(), h = graphics.guiHeight(), c = bannerColor & 0xFFFFFF;
		float ease = 1.0F - (1.0F - in) * (1.0F - in);
		// it slides in from the side
		int cx = w / 2 + (int)((1.0F - ease) * 60);
		int cy = (int)(h * 0.26F);

		// a plate that fades out toward the sides, rimmed above and below in the boss's colour
		int half = Math.min(w / 2, 190);
		for (int i = 0; i < half; i += 2) {
			float side = 1.0F - (float)i / half;
			int plate = (int)(a * 150 * side) << 24;
			int rim = (int)(a * 230 * side) << 24 | c;
			graphics.fill(cx - i - 2, cy - 26, cx - i, cy + 34, plate);
			graphics.fill(cx + i, cy - 26, cx + i + 2, cy + 34, plate);
			graphics.fill(cx - i - 2, cy - 27, cx - i, cy - 26, rim);
			graphics.fill(cx + i, cy - 27, cx + i + 2, cy - 26, rim);
			graphics.fill(cx - i - 2, cy + 34, cx - i, cy + 35, rim);
			graphics.fill(cx + i, cy + 34, cx + i + 2, cy + 35, rim);
		}

		int ta = Math.max(8, (int)(a * 255)) << 24;
		if (bannerBoss != null) {
			graphics.text(font, bannerBoss, cx - font.width(bannerBoss) / 2, cy - 22, ta | 0xA8A8B8, true);
		}
		Component stage = Component.translatable("boss.jaymoskingdoms.banner", roman(bannerNumber)).withStyle(ChatFormatting.BOLD);
		graphics.pose().pushMatrix();
		graphics.pose().translate(cx, cy - 11);
		graphics.pose().scale(2.0F, 2.0F);
		graphics.text(font, stage, -font.width(stage) / 2, 0, ta | c, true);
		graphics.pose().popMatrix();
		graphics.pose().pushMatrix();
		graphics.pose().translate(cx, cy + 12);
		graphics.pose().scale(2.0F, 2.0F);
		graphics.text(font, bannerStage, -font.width(bannerStage) / 2, 0, ta | 0xF4F4F4, true);
		graphics.pose().popMatrix();
	}
}
