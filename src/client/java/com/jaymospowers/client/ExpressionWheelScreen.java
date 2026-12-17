package com.jaymospowers.client;

import com.jaymospowers.core.Expressions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The ] wheel's Expressions (Andy's picks E1 and E2; {@link Expressions}): the twenty round a ring, five to a topic, each
 * topic in its own colour (Scary red, Flirty pink, Funny gold, Calm blue). Ones you haven't learned are dimmed and can't
 * be picked. Press and hold the mouse on one to build it (the ring by the crosshair, {@link ExpressionBuild}) and let go
 * to make it; the screen gets out of the way at the press. The one picked last is what a tap of ] builds again.
 */
final class ExpressionWheelScreen extends Screen {
	private static final int RADIUS = 104;
	private static final int TILE = 24;
	private static final int DEAD_ZONE = 26;
	private static final int INFO_W = 240;
	private static final int INFO_H = 30;
	/** Each topic's colour (ARGB), by {@link Expressions#TOPICS}. */
	private static final int[] TOPIC_COLOUR = {0xFFD04838, 0xFFE070A8, 0xFFE0B040, 0xFF60A8E0};
	/** Where each sits on the ring (degrees, clockwise from the right), the first of Scary at the left. */
	private static final double[] AT = new double[Expressions.NAMES.length];

	static {
		for (int i = 0; i < AT.length; i++) {
			AT[i] = 180.0 + i * 360.0 / AT.length;
		}
	}

	/** The one picked last, which a tap of ] builds again; the bow until another is picked. Kept in {@code config/jaymospowers/expression.txt}. */
	private static int last = -1;

	private int selected = -1;

	private ExpressionWheelScreen() {
		super(Component.translatable("screen.jaymospowers.expressions"));
	}

	static void open() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && minecraft.player != null) {
			minecraft.gui.setScreen(new ExpressionWheelScreen());
		}
	}

	private static Item icon(int i) {
		return switch (Expressions.NAMES[i]) {
			case "growl" -> Items.BONE;
			case "threaten" -> Items.IRON_SWORD;
			case "knuckles" -> Items.LEATHER;
			case "throat" -> Items.REDSTONE;
			case "roar" -> Items.GOAT_HORN;
			case "kiss" -> Items.POPPY;
			case "wink" -> Items.ENDER_EYE;
			case "pose" -> Items.ARMOR_STAND;
			case "follow_me" -> Items.LEAD;
			case "beckon" -> Items.FEATHER;
			case "dance" -> Items.JUKEBOX;
			case "flex" -> Items.IRON_INGOT;
			case "chicken" -> Items.EGG;
			case "belch" -> Items.HONEY_BOTTLE;
			case "fart" -> Items.BROWN_MUSHROOM;
			case "bow" -> Items.GOLDEN_HELMET;
			case "curtsy" -> Items.PINK_TULIP;
			case "salute" -> Items.SHIELD;
			case "kneel" -> Items.CANDLE;
			default -> Items.BOOK;
		};
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		// no blur: the world stays in view
	}

	@Override
	public void tick() {
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive()) {
			onClose();
		}
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && com.jaymospowers.client.ActionWheelScreen.stepBack("expressions")) {
			// (Andy, 2026-12-11) opened from the ] wheel: a right click steps back out to it
			onClose();
			return true;
		}
		LocalPlayer player = minecraft.player;
		int pick = selected;
		if (player == null || pick < 0 || !Expressions.knows(player, pick)) {
			if (pick < 0) {
				onClose();
			}
			return true;
		}
		if (pick != last()) {
			last = pick;
			save();
		}
		// (Andy, 2026-12-17: "When selecting anything from the ] wheel, it should tell you what is selected, then your next
		// press of ] or control activates it") readied, not built: the next tap of ] or press of the Wheel pick key builds it
		// (ActionWheelScreen.tap) and the one after lets it go
		boolean readied = WheelRepeat.arm("expressions", Component.translatable("screen.jaymospowers.expressions." + Expressions.NAMES[pick]),
			() -> {
				if (Minecraft.getInstance().player != null) {
					ExpressionBuild.start(Minecraft.getInstance().player, last(), false);
				}
			}, true);
		onClose();
		if (!readied) {
			// held: building; let go of the mouse to make it
			ExpressionBuild.start(player, pick, true);
		}
		return true;
	}

	/** The one picked last (the bow at first). */
	static int last() {
		if (last < 0) {
			last = Expressions.BOW;
			try {
				java.nio.file.Path file = file();
				if (java.nio.file.Files.exists(file)) {
					int read = Integer.parseInt(java.nio.file.Files.readString(file).trim());
					if (read >= 0 && read < Expressions.NAMES.length) {
						last = read;
					}
				}
			} catch (Exception e) {
				// (unreadable: the bow)
			}
		}
		return last;
	}

	private static void save() {
		try {
			java.nio.file.Path file = file();
			java.nio.file.Files.createDirectories(file.getParent());
			java.nio.file.Files.writeString(file, Integer.toString(last));
		} catch (Exception e) {
			// (not kept past this session)
		}
	}

	private static java.nio.file.Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("expression.txt");
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		int cx = width / 2;
		int cy = height / 2;
		int dx = mouseX - cx;
		int dy = mouseY - cy;
		int before = selected;
		if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) {
			selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx));
			int best = -1;
			double gap = Double.MAX_VALUE;
			for (int i = 0; i < AT.length; i++) {
				double d = Math.abs(Math.IEEEremainder(angle - AT[i], 360.0));
				if (d < gap) {
					gap = d;
					best = i;
				}
			}
			selected = best;
		}
		if (selected != before && selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.15F, 1.5F + selected * 0.03F, false);
		}

		int outer = RADIUS + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, RADIUS, TILE);
		int accent = selected >= 0 ? TOPIC_COLOUR[selected / Expressions.PER_TOPIC] : 0xFFD8A040;
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, RADIUS, TILE, Math.atan2(dy, dx), accent);
		}
		for (int i = 0; i < AT.length; i++) {
			double t = Math.toRadians(AT[i]);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean known = Expressions.knows(player, i);
			int colour = TOPIC_COLOUR[i / Expressions.PER_TOPIC];
			boolean picked = i == selected;
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, picked ? colour : known ? colour & 0x00FFFFFF | 0x90000000 : 0x28FFFFFF);
			if (known) {
				graphics.item(new ItemStack(icon(i)), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			} else {
				graphics.fill(x + TILE / 2 - 2, y + TILE / 2 - 1, x + TILE / 2 + 2, y + TILE / 2 + 1, 0x60FFFFFF);
			}
			if (i == last()) {
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, colour);
			}
		}
		// the topics' names, just outside the ring at the middle of each quarter
		for (int topic = 0; topic < Expressions.TOPICS.length; topic++) {
			double t = Math.toRadians(180.0 + (topic * Expressions.PER_TOPIC + 2) * 360.0 / AT.length);
			int tx = cx + (int)Math.round(Math.cos(t) * (outer + 14));
			int ty = cy + (int)Math.round(Math.sin(t) * (outer + 8)) - 4;
			UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.expressions.topic." + Expressions.TOPICS[topic]), tx, ty, 80,
				TOPIC_COLOUR[topic]);
		}
		Component name = selected < 0 ? title : Component.translatable("screen.jaymospowers.expressions." + Expressions.NAMES[selected]);
		if (selected >= 0) {
			UiStyle.lineCentred(graphics, font, name, cx, cy - 4, 2 * DEAD_ZONE + 20, UiStyle.TEXT);
		}
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 16, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, accent);
		UiStyle.line(graphics, font, name, ix + 8, iy + 6, INFO_W - 16, accent);
		String desc = selected < 0 ? "screen.jaymospowers.expressions.hint"
			: !Expressions.knows(player, selected) ? "screen.jaymospowers.expressions.unknown"
			: "screen.jaymospowers.expressions." + Expressions.NAMES[selected] + ".desc";
		UiStyle.line(graphics, font, Component.translatable(desc), ix + 8, iy + 17, INFO_W - 16, UiStyle.DIM);
	}
}
