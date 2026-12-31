package com.jaymoskingdoms.client.hud;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.jaymoskingdoms.client.forms.CombatBar;
import com.jaymoskingdoms.client.forms.SkillBoxes;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ItemStack;

/**
 * (0.7.550) Andy: "more UI overlap with the rpg skills". Spell Engine (the RPG Series' skill bar: class skills and, since
 * 0.7.550, Weapon Forms) drew its bar at a fixed spot left of the hotbar, where our left dock stacks the body row (stance,
 * wounds doll, body heat), so the two drew over each other. The bar is the left dock's lowest row ({@link #ROW}):
 * {@link HudZones} gives it its place each frame, and the body row and the rest stack above it. During a film it goes off
 * screen with the rest.
 * <p>
 * Andy (2026-12-17): "the skill bar should show it in boxes beside one another now like the hotbar instead of its current
 * UI", and in combat mode "the hotbar's row becomes the skill row: nine boxes numbered 1-9 with each skill's icon and
 * cooldown, and one box at its left for what's in your hands. The hotbar comes back when you leave". So we draw the bar
 * ourselves ({@link SkillBoxes}) and send Spell Engine's own off screen:
 * <ul>
 * <li>Out of combat mode, the bar's boxes in the left dock, each with the key that fires it.</li>
 * <li>In combat mode ({@code CombatBar}), the bar's first nine in the hotbar's own place, numbered, and the hands' box where
 * the off hand's slot is (the main hand's thing, the off hand's small in its corner). The hotbar slides down out of sight as
 * the row slides up ({@link #SLIDE_NANOS}), with a blade drawn; leaving, the other way, with it sheathed.</li>
 * </ul>
 * Cost: a few dozen sprite and item draws a frame, as the hotbar's own; nothing a tick.
 */
public final class SkillBarDock {
	/** The left dock's row: under the stomach (10), valor (15), symbiote arm (20) and body row (30). */
	static final int ROW = 5;
	static final String ID = "spell_engine:skill_bar";
	/** How long the change over takes, and how far down the row out of sight goes. */
	static final long SLIDE_NANOS = 250_000_000L;
	static final int SLIDE_DROP = 28;
	/** The hotbar's half width and height, and the hands' box (the off hand's slot sprite, 29 by 24, and its item's place). */
	static final int HALF = 91, BAR_H = 22, HANDS_W = 29, HANDS_H = 24;
	static final Identifier HANDS = Identifier.withDefaultNamespace("hud/hotbar_offhand_left");
	/** The off hand's thing in the hands' box: this small, in its bottom-left corner. */
	static final float OFF_SCALE = 0.55F;
	static final float SOUND_VOLUME = 0.5F;

	/** How far over to the skill row (0 the hotbar, 1 the skill row), and when it was last eased. */
	private static float over;
	private static long easedAt;
	private static boolean shownCombat, seen;

	private SkillBarDock() {
	}

	public static void register() {
		if (FabricLoader.getInstance().isModLoaded("spell_engine")) {
			HudElementRegistry.attachElementBefore(VanillaHudElements.HOTBAR, JaymosKingdoms.id("skill_bar_dock"), Hooks::place);
			HudElementRegistry.replaceElement(VanillaHudElements.HOTBAR, old -> (graphics, delta) -> {
				// the hotbar slides down out of sight while the skill row has its place
				if (over <= 0.0F) {
					old.extractRenderState(graphics, delta);
				} else if (over < 1.0F) {
					graphics.pose().pushMatrix();
					graphics.pose().translate(0.0F, over * SLIDE_DROP);
					old.extractRenderState(graphics, delta);
					graphics.pose().popMatrix();
				}
			});
		}
	}

	/** Kept apart so Spell Engine's classes load only when it's there. */
	private static final class Hooks {
		/** Spell Engine's {@code hudConfig} (a tiny_config ConfigManager, read by reflection: that library is nested in its jar) and its {@code value}. */
		private static java.lang.reflect.@org.jspecify.annotations.Nullable Field managerField, valueField;
		private static boolean broken;

		static void place(GuiGraphicsExtractor graphics, DeltaTracker delta) {
			Minecraft minecraft = Minecraft.getInstance();
			LocalPlayer player = minecraft.player;
			net.spell_engine.config.HudConfig config = config();
			if (config != null) {
				// Spell Engine's own bar: off screen (ours is drawn here)
				config.hotbar = new net.spell_engine.client.gui.HudElement(net.spell_engine.client.gui.HudElement.Origin.BOTTOM,
					new net.minecraft.world.phys.Vec2(-graphics.guiWidth() * 2.0F, 0.0F));
			}
			if (player == null) {
				return;
			}
			boolean combat = CombatBar.applied() && !player.isSpectator();
			ease(combat, player);
			float a = delta.getGameTimeDeltaPartialTick(false);
			if (over > 0.0F) {
				HudZones.clear(HudZones.DOCK_LEFT, ID);
				if (!HudZones.hidden()) {
					combatRow(graphics, minecraft, player, a);
				}
				return;
			}
			List<SkillBoxes.Place> places = SkillBoxes.places(player, a, false, Integer.MAX_VALUE);
			if (places.isEmpty()) {
				HudZones.clear(HudZones.DOCK_LEFT, ID);
				return;
			}
			int w = (places.size() - 1) / 9 * 9 * SkillBoxes.BOX + SkillBoxes.width(Math.min(9, places.size() - (places.size() - 1) / 9 * 9));
			int[] at = HudZones.place(HudZones.DOCK_LEFT, ID, ROW, w, BAR_H);
			if (at == null) {
				return;
			}
			SkillBoxes.hudLongRow(graphics, at[0], at[1], places.size());
			for (int i = 0; i < places.size(); i++) {
				SkillBoxes.place(graphics, minecraft.font, at[0], at[1], i, places.get(i));
			}
		}

		/** The skill row in the hotbar's place: the hands' box at its left, nine numbered boxes; risen as far as {@link #over}. */
		private static void combatRow(GuiGraphicsExtractor graphics, Minecraft minecraft, LocalPlayer player, float a) {
			int x = graphics.guiWidth() / 2 - HALF;
			int y = graphics.guiHeight() - BAR_H + Math.round((1.0F - over) * SLIDE_DROP);
			if (HudStyle.VANILLA) {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HANDS, x - HANDS_W, y - 1, HANDS_W, HANDS_H);
			} else {
				// (our HUD style: the hands' box is a plate of its own, like the skill boxes beside it)
				HudStyle.plate(graphics, x - HANDS_W, y, SkillBoxes.HEIGHT, SkillBoxes.HEIGHT, HudStyle.PLATE, HudStyle.LINE);
			}
			ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
			int hx = x - HANDS_W + 3, hy = y + 3;
			if (!main.isEmpty()) {
				graphics.item(player, main, hx, hy, 1);
				graphics.itemDecorations(minecraft.font, main, hx, hy);
			}
			if (!off.isEmpty()) {
				graphics.pose().pushMatrix();
				graphics.pose().translate(hx - 2, hy + 16 - 16 * OFF_SCALE + 2);
				graphics.pose().scale(OFF_SCALE, OFF_SCALE);
				graphics.item(player, off, 0, 0, 2);
				graphics.pose().popMatrix();
			}
			SkillBoxes.hudRow(graphics, x, y, 9);
			List<SkillBoxes.Place> places = SkillBoxes.places(player, a, true, 9);
			for (int i = 0; i < 9; i++) {
				if (i < places.size()) {
					SkillBoxes.place(graphics, minecraft.font, x, y, i, places.get(i));
				} else {
					// an empty place keeps its number, dim
					SkillBoxes.emptyNumber(graphics, minecraft.font, x, y, i);
				}
			}
		}

		/** Eases {@link #over} toward the row combat mode wants, with a blade drawn or sheathed as it turns. */
		private static void ease(boolean combat, LocalPlayer player) {
			long now = System.nanoTime();
			long since = easedAt == 0L ? 0L : Math.min(now - easedAt, SLIDE_NANOS);
			easedAt = now;
			if (!seen) {
				// (joining: as things stand, no slide, no sound)
				seen = true;
				shownCombat = combat;
				over = combat ? 1.0F : 0.0F;
				return;
			}
			if (combat != shownCombat) {
				shownCombat = combat;
				sound(combat);
			}
			float step = (float)since / SLIDE_NANOS;
			over = combat ? Math.min(1.0F, over + step) : Math.max(0.0F, over - step);
		}

		private static void sound(boolean drawn) {
			// the blade drawn or sheathed that Vanilla+'s combat mode plays (Jaymo's Kitchen); Jaymo's Powers' draw without it
			boolean kitchen = FabricLoader.getInstance().isModLoaded("jaymoskitchen");
			Identifier id = kitchen ? Identifier.fromNamespaceAndPath("jaymoskitchen", drawn ? "armed.draw" : "armed.sheathe")
				: Identifier.fromNamespaceAndPath("jaymospowers", "armed.draw");
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(id),
				drawn ? 1.0F : 0.95F, SOUND_VOLUME));
		}

		private static net.spell_engine.config.@org.jspecify.annotations.Nullable HudConfig config() {
			if (broken) {
				return null;
			}
			try {
				if (managerField == null) {
					managerField = net.spell_engine.client.SpellEngineClient.class.getField("hudConfig");
				}
				Object manager = managerField.get(null);
				if (manager == null) {
					return null;
				}
				if (valueField == null) {
					valueField = manager.getClass().getField("value");
				}
				return valueField.get(manager) instanceof net.spell_engine.config.HudConfig config ? config : null;
			} catch (ReflectiveOperationException | RuntimeException e) {
				broken = true;
				JaymosKingdoms.LOGGER.warn("Spell Engine's HUD setting couldn't be read; its skill bar stays where it is", e);
				return null;
			}
		}
	}
}
