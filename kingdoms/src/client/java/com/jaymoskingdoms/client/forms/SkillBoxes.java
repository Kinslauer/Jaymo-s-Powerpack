package com.jaymoskingdoms.client.forms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.client.input.SpellHotbar;
import net.spell_engine.client.util.SpellRender;
import net.spell_engine.internals.casting.SpellCaster;
import org.jspecify.annotations.Nullable;

/**
 * The skill bar drawn as the hotbar is (Andy, 2026-12-17: "the skill bar should show it in boxes beside one another now
 * like the hotbar instead of its current UI"; on screen and on the Skill Bar page): the hotbar's own boxes, each skill's
 * icon in one, its cooldown laid over it as an item's is, and the key that fires it in its corner. Only touched when
 * {@link SpellList#LOADED}.
 * <p>
 * Andy's UI overhaul pick f2 (2026-12-30): "Numbered 1 to 9, cooldown as a dark fill that drains, in the HUD style's
 * slots (ours: plate and bronze; vanilla: hotbar slots)". On the HUD the boxes come from {@link #hudRow}: in our HUD style
 * the kit's plate with its bronze line between the boxes, in the vanilla one the hotbar's own boxes. A cooldown is a dark
 * fill over the icon whose level falls as it runs out. The Skill Bar page keeps the hotbar's boxes ({@link #row}).
 */
public final class SkillBoxes {
	/** The hotbar's sprite (182 by 22: a 1-pixel edge, nine 20-pixel boxes, a 1-pixel edge) and the picked box's frame. */
	static final Identifier HOTBAR = Identifier.withDefaultNamespace("hud/hotbar"),
		SELECTION = Identifier.withDefaultNamespace("hud/hotbar_selection");
	public static final int BOX = 20, HEIGHT = 22, HOTBAR_W = 182, TEXTURE_W = 182;
	/** The key's label: this much of the font's size, in the box's top-left corner. */
	static final float LABEL_SCALE = 0.6F;
	/** A label longer than this is cut to it ("Mouse 5" reads "M5"-ish: the first letters). */
	static final int LABEL_CHARS = 3;
	/** A cooldown's dark fill (pick f2): its level falls as the cooldown runs out. */
	static final int COOLDOWN = 0xB0000000;
	static final int LABEL_COLOUR = 0xFFFFFFFF, LABEL_DIM = 0xFFB0B0B0;

	/** One place on the bar: a skill's icon or the held item it stands for, its cooldown (0 to 1), and its key's label. */
	public record Place(@Nullable Identifier icon, @Nullable ItemStack item, float cooldown, String label) {
	}

	private SkillBoxes() {
	}

	/** The width of a row of {@code boxes} boxes. */
	public static int width(int boxes) {
		return boxes * BOX + 2;
	}

	/** The places on Spell Engine's bar now; {@code skillsOnly}: without the held item's own use (only the skills, for 1-9). */
	public static List<Place> places(LocalPlayer player, float delta, boolean skillsOnly, int most) {
		SpellHotbar hotbar = SpellHotbar.INSTANCE;
		List<Place> out = new ArrayList<>();
		if (hotbar == null || hotbar.slots == null) {
			return out;
		}
		Minecraft minecraft = Minecraft.getInstance();
		for (SpellHotbar.Slot slot : hotbar.slots) {
			if (out.size() >= most) {
				break;
			}
			ItemStack item = slot.itemStack();
			if (item != null && skillsOnly) {
				continue;
			}
			Holder<Spell> spell = slot.spell();
			float cooldown = 0.0F;
			Identifier icon = null;
			if (item != null) {
				cooldown = player.getCooldowns().getCooldownPercent(item, delta);
			} else if (spell != null) {
				icon = spell.unwrapKey().map(key -> SpellRender.iconTexture(key.identifier())).orElse(null);
				if (player instanceof SpellCaster.Client caster) {
					cooldown = caster.getCooldownManager().getCooldownProgress(spell, delta);
				}
			}
			out.add(new Place(icon, item, cooldown, label(slot.getKeyBinding(minecraft.options))));
		}
		return out;
	}

	/** A key's label for a box: a number key's number, else the first letters of its name; nothing for none. */
	public static String label(@Nullable KeyMapping key) {
		if (key == null || key.isUnbound()) {
			return "";
		}
		int number = Arrays.asList(Minecraft.getInstance().options.keyHotbarSlots).indexOf(key);
		if (number >= 0) {
			return String.valueOf(number + 1);
		}
		String name = key.getTranslatedKeyMessage().getString().replace(" ", "");
		return name.length() > LABEL_CHARS ? name.substring(0, LABEL_CHARS) : name;
	}

	/** {@code boxes} of the hotbar's boxes from {@code x, y} (at most nine). */
	public static void row(GuiGraphicsExtractor graphics, int x, int y, int boxes) {
		int n = Mth.clamp(boxes, 0, 9);
		if (n == 0) {
			return;
		}
		int body = 1 + n * BOX;
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR, TEXTURE_W, HEIGHT, 0, 0, x, y, body, HEIGHT);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HOTBAR, TEXTURE_W, HEIGHT, TEXTURE_W - 1, 0, x + body, y, 1, HEIGHT);
	}

	/** {@code boxes} boxes on the HUD (at most nine), in the HUD style: the kit's plate and bronze line, or the hotbar's boxes. */
	public static void hudRow(GuiGraphicsExtractor graphics, int x, int y, int boxes) {
		if (com.jaymoskingdoms.client.hud.HudStyle.VANILLA) {
			row(graphics, x, y, boxes);
			return;
		}
		int n = Mth.clamp(boxes, 0, 9);
		if (n == 0) {
			return;
		}
		com.jaymoskingdoms.client.hud.HudStyle.plate(graphics, x, y, width(n), HEIGHT, com.jaymoskingdoms.client.hud.HudStyle.PLATE,
			com.jaymoskingdoms.client.hud.HudStyle.LINE);
		for (int i = 1; i < n; i++) {
			int dx = x + 1 + i * BOX;
			graphics.fill(dx, y + 3, dx + 1, y + HEIGHT - 3, com.jaymoskingdoms.client.hud.HudStyle.LINE);
		}
	}

	/** A long row on the HUD: nine boxes at a time, side by side, in the HUD style. */
	public static void hudLongRow(GuiGraphicsExtractor graphics, int x, int y, int boxes) {
		for (int done = 0; done < boxes; done += 9) {
			hudRow(graphics, x + done * BOX, y, Math.min(9, boxes - done));
		}
	}

	/** An empty box's number on the HUD, dim. */
	public static void emptyNumber(GuiGraphicsExtractor graphics, Font font, int x, int y, int index) {
		label(graphics, font, x + 2 + index * BOX, y + 2, String.valueOf(index + 1),
			com.jaymoskingdoms.client.hud.HudStyle.VANILLA ? 0x80B0B0B0 : com.jaymoskingdoms.client.hud.HudStyle.HINT);
	}

	/** A long row: nine boxes at a time, side by side. */
	public static void longRow(GuiGraphicsExtractor graphics, int x, int y, int boxes) {
		for (int done = 0; done < boxes; done += 9) {
			row(graphics, x + done * BOX, y, Math.min(9, boxes - done));
		}
	}

	/** The picked box's frame round box {@code index} of a row at {@code x, y}. */
	public static void picked(GuiGraphicsExtractor graphics, int x, int y, int index) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SELECTION, x - 1 + index * BOX, y - 1, 24, 23);
	}

	/** Place {@code place} in box {@code index} of a row at {@code x, y}. */
	public static void place(GuiGraphicsExtractor graphics, Font font, int x, int y, int index, Place place) {
		int ix = x + 3 + index * BOX, iy = y + 3;
		if (place.item() != null) {
			graphics.item(place.item(), ix, iy);
		} else {
			icon(graphics, place.icon(), ix, iy);
		}
		if (place.cooldown() > 0.0F) {
			// (a dark fill from the bottom, its level falling as the cooldown runs out)
			int top = iy + Mth.floor(16.0F * (1.0F - place.cooldown()));
			graphics.fill(ix, top, ix + 16, iy + 16, COOLDOWN);
		}
		label(graphics, font, x + 2 + index * BOX, y + 2, place.label(),
			com.jaymoskingdoms.client.hud.HudStyle.VANILLA ? LABEL_COLOUR : com.jaymoskingdoms.client.hud.HudStyle.TEXT);
	}

	/** A skill's 16-pixel icon at {@code x, y}. */
	public static void icon(GuiGraphicsExtractor graphics, @Nullable Identifier icon, int x, int y) {
		if (icon != null) {
			graphics.blit(RenderPipelines.GUI_TEXTURED, icon, x, y, 0.0F, 0.0F, 16, 16, 16, 16);
		}
	}

	/** A small label with its top-left at {@code x, y}. */
	public static void label(GuiGraphicsExtractor graphics, Font font, int x, int y, String text, int colour) {
		if (text.isEmpty()) {
			return;
		}
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(LABEL_SCALE, LABEL_SCALE);
		graphics.text(font, text, 0, 0, colour, true);
		graphics.pose().popMatrix();
	}
}
