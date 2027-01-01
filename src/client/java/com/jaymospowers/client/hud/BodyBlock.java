package com.jaymospowers.client.hud;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.stamina.Feathers;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import org.jspecify.annotations.Nullable;

/**
 * Your body, in our HUD style (Andy's UI overhaul pick l3, 2026-12-30): out of sight until something on it changes or
 * the Glance key is held, then one block in the bottom-left corner with bars for health, armour, food, thirst and wind,
 * and your warmth as a word. Under them, the effects that change how you play (pick e2: burning, poisoned, slowed,
 * soaked, thirsty from bad water); while one of those lasts, or health, food, thirst or air runs low, the block stays up.
 * <p>
 * It takes over from vanilla's heart, armour, food and air rows, and from the rows other mods hang on them (our heart
 * crystals, Kitchen's thirst drops, bites and thermometer, Kingdoms' blood vials), only while it's on ({@link #on}): the
 * HUD style is ours and HUD-less play is on. In the vanilla HUD style those rows stay, Auto HUD hides them, and Glance
 * peeks them up (pick n1). Kitchen tells it the thirst, warmth and wetness ({@code jaymos:body_readout}); Kingdoms tells it
 * a vampire's blood in place of food ({@code jaymos:body_food}). Both read {@code jaymos:body_block} to step aside.
 * The chat's lines stand in the same corner, so while the block is up they move up over it.
 */
public final class BodyBlock {
	/** It stays up this long after a number on it changes (ms): pick d3. */
	static final long CHANGED_MS = 3000L;
	/** Its corner's margin, the width of a bar, a row's height, the label column's width, its padding, and the gap to the chat over it (gui px). */
	static final int MARGIN = 4, BAR_W = 62, ROW = 10, LABEL_W = 40, PAD = 4, GAP = 2;
	/** Low enough to keep it up: this share of health, food or thirst. */
	static final float LOW = 0.3F;
	/** Warmth's bands, as Kitchen's body heat has them (BodyHeat: frostbite, freezing, chilly, warm, overheating, heatstroke). */
	static final float[] WARMTH_BANDS = {-85.0F, -60.0F, -35.0F, 35.0F, 60.0F, 85.0F};
	static final String[] WARMTH_WORDS = {"frostbite", "freezing", "chilly", "comfortable", "warm", "overheating", "heatstroke"};

	private static boolean on;
	private static long changedAt;
	private static long shownAt, hiddenAt = -CHANGED_MS;
	private static boolean showing;
	private static long[] last = new long[0];
	/** The chat's lowest line ends this far off the bottom of the screen (gui px: vanilla's ChatComponent). */
	private static final int CHAT_BOTTOM = 40;
	/** How far the chat is moved up over the block this frame (gui px). */
	private static float chatLift;

	private BodyBlock() {
	}

	public static void init() {
		FabricLoader.getInstance().getObjectShare().put("jaymos:body_block", (BooleanSupplier)BodyBlock::on);
		for (Identifier row : new Identifier[] {VanillaHudElements.HEALTH_BAR, VanillaHudElements.ARMOR_BAR, VanillaHudElements.FOOD_BAR,
			VanillaHudElements.AIR_BAR}) {
			HudElementRegistry.replaceElement(row, old -> (graphics, delta) -> {
				if (!on) {
					old.extractRenderState(graphics, delta);
				}
			});
		}
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, JaymosPowers.id("body_block"), BodyBlock::draw);
		// (with the chat open to type in, its screen draws the lines itself: this is only the HUD's)
		HudElementRegistry.replaceElement(VanillaHudElements.CHAT, old -> (graphics, delta) -> {
			if (chatLift <= 0.0F) {
				old.extractRenderState(graphics, delta);
				return;
			}
			graphics.pose().pushMatrix();
			graphics.pose().translate(0.0F, -chatLift);
			old.extractRenderState(graphics, delta);
			graphics.pose().popMatrix();
		});
		ClientTickEvents.END_CLIENT_TICK.register(BodyBlock::tick);
	}

	/** Whether the body block stands in for vanilla's rows now: our HUD style, HUD-less play on, a body that can be hurt. */
	public static boolean on() {
		return on;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		on = player != null && !HudStyle.VANILLA && Glance.hudless() && minecraft.gameMode != null && minecraft.gameMode.canHurtPlayer();
		if (!on) {
			return;
		}
		long[] now = numbers(player);
		if (now.length != last.length || !java.util.Arrays.equals(now, last)) {
			if (last.length > 0) {
				changedAt = System.currentTimeMillis();
			}
			last = now;
		}
		boolean want = Glance.held() || System.currentTimeMillis() - changedAt < CHANGED_MS || urgent(player);
		if (want != showing) {
			showing = want;
			if (want) {
				shownAt = System.currentTimeMillis();
			} else {
				hiddenAt = System.currentTimeMillis();
			}
		}
	}

	/** What it shows, rounded so a flicker doesn't count as a change: health, absorption, armour, food, thirst, wind, warmth. */
	private static long[] numbers(LocalPlayer player) {
		Readout r = readout(player);
		return new long[] {Math.round(player.getHealth() * 2.0F), Math.round(player.getAbsorptionAmount() * 2.0F), player.getArmorValue(),
			Math.round(food(player) * 20.0F), r.thirst < 0.0F ? -1 : Math.round(r.thirst * 20.0F), Math.round(wind(player) * 20.0F),
			band(r.warmth), player.getAirSupply() * 10L / Math.max(1, player.getMaxAirSupply())};
	}

	/** Whatever must be seen now: low health, food, thirst or air, or an effect that changes how you play. */
	private static boolean urgent(LocalPlayer player) {
		Readout r = readout(player);
		return player.getHealth() <= player.getMaxHealth() * LOW || food(player) <= LOW || r.thirst >= 0.0F && r.thirst <= LOW
			|| player.getAirSupply() < player.getMaxAirSupply() || !effects(player, r).isEmpty() || band(r.warmth) != 3;
	}

	private static float food(LocalPlayer player) {
		float[] blood = blood();
		return blood != null ? blood[0] : player.getFoodData().getFoodLevel() / 20.0F;
	}

	/** A vampire's blood bar's colour (Kingdoms' vials' blood). */
	static final int BLOOD = 0xFF8A0303;

	/** A vampire's blood {share 0-1} in place of food, from Kingdoms; null for anyone else. */
	private static float @Nullable [] blood() {
		Object shared = FabricLoader.getInstance().getObjectShare().get("jaymos:body_food");
		return shared instanceof Supplier<?> supplier && supplier.get() instanceof float[] blood ? blood : null;
	}

	private static float wind(LocalPlayer player) {
		Feathers.View view = Feathers.view(player);
		return view.max() <= 0 ? 1.0F : Mth.clamp(view.feathers() / (float)view.max(), 0.0F, 1.0F);
	}

	/** The thirst bar's colour while bad water is drying you out (Kitchen's drops turn murky then). */
	static final int MURKY = 0xFF8E9A4C;

	/** Kitchen's thirst (0-1, or -1 without it), body heat (Kitchen's -100 to 100, 0 without it), whether you're soaked and whether bad water has made you thirsty. */
	private record Readout(float thirst, float warmth, boolean soaked, boolean thirsty, boolean known) {
	}

	private static Readout readout(LocalPlayer player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get("jaymos:body_readout");
		if (shared instanceof Supplier<?> supplier && supplier.get() instanceof float[] r && r.length >= 3) {
			return new Readout(r[0], r[1], r[2] > 0.0F, r.length > 3 && r[3] > 0.0F, true);
		}
		return new Readout(-1.0F, 0.0F, false, false, false);
	}

	/** Which warmth band body heat is in: 0 frostbite to 6 heatstroke, 3 comfortable. */
	static int band(float warmth) {
		int band = 0;
		while (band < WARMTH_BANDS.length && warmth > WARMTH_BANDS[band]) {
			band++;
		}
		return band;
	}

	/** The effects that change how you play, as words. */
	private static List<Component> effects(LocalPlayer player, Readout r) {
		List<Component> words = new ArrayList<>();
		if (player.isOnFire()) {
			words.add(Component.translatable("hud.jaymospowers.body.burning"));
		}
		if (player.hasEffect(MobEffects.POISON) || player.hasEffect(MobEffects.WITHER)) {
			words.add(Component.translatable("hud.jaymospowers.body.poisoned"));
		}
		if (player.hasEffect(MobEffects.SLOWNESS)) {
			words.add(Component.translatable("hud.jaymospowers.body.slowed"));
		}
		if (r.soaked) {
			words.add(Component.translatable("hud.jaymospowers.body.soaked"));
		}
		if (r.thirsty) {
			words.add(Component.translatable("hud.jaymospowers.body.thirsty"));
		}
		return words;
	}

	private static float fade() {
		long now = System.currentTimeMillis();
		return showing ? HudStyle.fade(now - shownAt, true) : HudStyle.fade(now - hiddenAt, false);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		chatLift = 0.0F;
		if (!on || player == null || HudZones.hidden()) {
			return;
		}
		float fade = fade();
		if (fade <= 0.0F) {
			return;
		}
		// (held up by Glance alone it's a little dimmed, pick n2)
		float alpha = fade * (Glance.held() && System.currentTimeMillis() - changedAt >= CHANGED_MS && !urgent(player) ? Glance.DIM : 1.0F);
		Font font = minecraft.font;
		Readout r = readout(player);
		List<Object[]> rows = new ArrayList<>();
		float max = Math.max(1.0F, player.getMaxHealth());
		rows.add(new Object[] {"health", player.getHealth() / max, HudStyle.WARN, player.getAbsorptionAmount() / max});
		if (player.getArmorValue() > 0) {
			rows.add(new Object[] {"armour", player.getArmorValue() / 20.0F, HudStyle.DIM, 0.0F});
		}
		float[] blood = blood();
		rows.add(blood != null ? new Object[] {"blood", blood[0], BLOOD, 0.0F} : new Object[] {"food", food(player), HudStyle.GOLD, 0.0F});
		if (r.thirst >= 0.0F) {
			rows.add(new Object[] {"thirst", r.thirst, r.thirsty ? MURKY : HudStyle.TEAL, 0.0F});
		}
		rows.add(new Object[] {"wind", wind(player), HudStyle.TEXT, 0.0F});
		if (player.getAirSupply() < player.getMaxAirSupply()) {
			rows.add(new Object[] {"air", Math.max(0, player.getAirSupply()) / (float)player.getMaxAirSupply(), HudStyle.TEAL, 0.0F});
		}
		int band = band(r.warmth);
		Component warmth = Component.translatable("hud.jaymospowers.body.warmth." + WARMTH_WORDS[band]);
		List<Component> effects = effects(player, r);
		int w = PAD + LABEL_W + BAR_W + PAD;
		int h = PAD + rows.size() * ROW + (r.known ? 10 : 0) + (effects.isEmpty() ? 0 : 10) + PAD - 2;
		int x = MARGIN, y = graphics.guiHeight() - MARGIN - h + HudStyle.slide(fade);
		chatLift = Math.max(0, MARGIN + h + GAP - CHAT_BOTTOM) * fade;
		int plate = HudStyle.alpha(HudStyle.PLATE, alpha);
		HudStyle.plate(graphics, x, y, w, h, plate, 0);
		HudStyle.frame(graphics, x, y, w, h, alpha);
		int ty = y + PAD;
		for (Object[] row : rows) {
			HudStyle.text(graphics, font, Component.translatable("hud.jaymospowers.body." + row[0]), x + PAD, ty, HudStyle.alpha(HudStyle.DIM, alpha));
			int bx = x + PAD + LABEL_W, by = ty + 3;
			graphics.fill(bx, by, bx + BAR_W, by + HudStyle.BAR_H, HudStyle.alpha(HudStyle.TRACK, alpha));
			int filled = (int)Math.ceil(BAR_W * Mth.clamp((float)row[1], 0.0F, 1.0F));
			graphics.fill(bx, by, bx + filled, by + HudStyle.BAR_H, HudStyle.alpha(HudStyle.opaque((int)row[2]), alpha));
			float extra = (float)row[3];
			if (extra > 0.0F) {
				// absorption: a gold line over the health bar
				graphics.fill(bx, by - 1, bx + (int)Math.ceil(BAR_W * Mth.clamp(extra, 0.0F, 1.0F)), by, HudStyle.alpha(HudStyle.opaque(HudStyle.GOLD), alpha));
			}
			ty += ROW;
		}
		if (r.known) {
			int warmthColour = band < 3 ? HudStyle.TEAL : band > 3 ? HudStyle.WARN : HudStyle.TEXT;
			HudStyle.text(graphics, font, Component.translatable("hud.jaymospowers.body.warmth"), x + PAD, ty, HudStyle.alpha(HudStyle.DIM, alpha));
			HudStyle.text(graphics, font, warmth, x + PAD + LABEL_W, ty, HudStyle.alpha(warmthColour, alpha));
			ty += 10;
		}
		if (!effects.isEmpty()) {
			Component line = Component.empty();
			for (int i = 0; i < effects.size(); i++) {
				line = i == 0 ? effects.get(i) : Component.translatable("hud.jaymospowers.body.and", line, effects.get(i));
			}
			HudStyle.text(graphics, font, line, x + PAD, ty, HudStyle.alpha(HudStyle.WARN, alpha));
		}
	}
}
