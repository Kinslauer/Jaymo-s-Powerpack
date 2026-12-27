package com.jaymospowers.client;

import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.boxing.Boxing.Style;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** The ] wheel's Boxing style ring: the styles you know, clockwise from the top, and plain fists after them. The one you box in has a lit strip. */
final class BoxingStyleScreen extends Screen {
	private static final String SLOT = "boxing_style";
	private static final int RADIUS = 62, TILE = 28, DEAD_ZONE = 20, INFO_W = 240, INFO_H = 30, ACCENT = 0xFFD8A040;

	private int selected = -1;

	private BoxingStyleScreen() {
		super(Component.translatable("screen.jaymospowers.boxing_style"));
	}

	/** Whether {@code player} has a style to pick. */
	static boolean available(Player player) {
		for (Style style : Style.values()) {
			if (Boxing.known(player, style)) {
				return true;
			}
		}
		return false;
	}

	static void open() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && minecraft.player != null && available(minecraft.player)) {
			minecraft.gui.setScreen(new BoxingStyleScreen());
		}
	}

	/** The styles on the ring, null for plain fists. */
	private static List<@Nullable Style> choices(Player player) {
		List<@Nullable Style> all = new ArrayList<>();
		for (Style style : Style.values()) {
			if (Boxing.known(player, style)) {
				all.add(style);
			}
		}
		all.add(null);
		return all;
	}

	private static String key(@Nullable Style style) {
		return style == null ? "screen.jaymospowers.boxing_style.none" : "boxing.jaymospowers.style." + style.id;
	}

	private static Item icon(@Nullable Style style) {
		return style == null ? Items.BARRIER : switch (style) {
			case ARROW_SLIT -> Items.SHIELD;
			case LONG_GUARD -> Items.SPYGLASS;
			case BASTION -> Items.STONE_BRICK_WALL;
			case BRANCHING -> Items.LEATHER_BOOTS;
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
		if (player == null || !player.isAlive() || !available(player)) {
			onClose();
		}
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && ActionWheelScreen.stepBack(SLOT)) {
			onClose();
			return true;
		}
		LocalPlayer player = minecraft.player;
		List<@Nullable Style> choices = player == null ? List.of() : choices(player);
		boolean picked = selected >= 0 && selected < choices.size();
		Style style = picked ? choices.get(selected) : null;
		// (as every pick off the ] wheel: readied, and the next press of ] or the Wheel pick key takes it up)
		boolean readied = picked && WheelRepeat.arm(SLOT, Component.translatable(key(style)), () -> use(style), true);
		onClose();
		if (picked && !readied) {
			use(style);
		}
		return true;
	}

	private static void use(@Nullable Style style) {
		if (ClientPlayNetworking.canSend(Boxing.Use.TYPE)) {
			ClientPlayNetworking.send(new Boxing.Use(style == null ? 0 : style.ordinal() + 1));
		}
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		List<@Nullable Style> choices = choices(player);
		Style now = Boxing.style(player);
		int count = choices.size(), cx = width / 2, cy = height / 2, dx = mouseX - cx, dy = mouseY - cy, before = selected;
		selected = dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE ? -1
			: Math.floorMod((int) Math.round((Math.toDegrees(Math.atan2(dy, dx)) + 90.0) * count / 360.0), count);
		if (selected != before && selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), com.jaymospowers.core.RetroSounds.WHEEL_TICK, SoundSource.PLAYERS,
				0.15F, 1.0F + selected * 0.08F, false);
		}
		UiStyle.wheel(graphics, cx, cy, RADIUS, TILE);
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, RADIUS, TILE, Math.atan2(dy, dx), ACCENT);
		}
		for (int i = 0; i < count; i++) {
			double t = Math.toRadians(i * 360.0 / count - 90.0);
			int x = cx + (int) Math.round(Math.cos(t) * RADIUS) - TILE / 2, y = cy + (int) Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean on = choices.get(i) == now;
			UiStyle.wheelTile(graphics, x, y, TILE, i, i == selected, i == selected ? ACCENT : on ? 0xB0D8A040 : 0x60FFFFFF);
			graphics.item(new ItemStack(icon(choices.get(i))), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (on) {
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, ACCENT);
			}
		}
		Style style = selected < 0 ? null : choices.get(selected);
		Component name = selected < 0 ? title : Component.translatable(key(style));
		if (selected >= 0) {
			UiStyle.lineCentred(graphics, font, name, cx, cy - 4, 2 * DEAD_ZONE + 28, UiStyle.TEXT);
		}
		int ix = cx - INFO_W / 2, iy = Math.min(cy + RADIUS + TILE / 2 + 12, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		int level = style == null ? 0 : Boxing.level(player, style);
		UiStyle.line(graphics, font, level <= 0 ? name : Component.translatable("screen.jaymospowers.boxing_style.level", name, level), ix + 8, iy + 6, INFO_W - 16, ACCENT);
		UiStyle.line(graphics, font, Component.translatable("screen.jaymospowers.boxing_style." + (selected < 0 ? "hint" : style == null ? "none.desc" : style.id + ".desc")),
			ix + 8, iy + 17, INFO_W - 16, UiStyle.DIM);
	}
}
