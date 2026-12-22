package com.jaymoskingdoms.client;

import com.jaymoskingdoms.RoomMarks;
import com.jaymoskingdoms.Rooms;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The Room Marker's wheel ({@link RoomMarks}): point at what the room is and click; the middle (or Esc) leaves it as it is.
 * The last slice takes the room's mark off. The panel under it says what the room is read as now, and whether that's a mark.
 */
final class RoomMarkerScreen extends Screen {
	private static final int RADIUS = 92, TILE = 24, DEAD_ZONE = 26, INFO_W = 250, INFO_H = 30;
	private static final int ACCENT = 0xFFE0B860, CLEAR = 0xFFE05050;

	/** The kinds a room can be marked as, then "" (take the mark off). */
	private static final List<String> SLICES;

	static {
		List<String> s = new ArrayList<>();
		for (Rooms.Kind k : Rooms.Kind.values()) {
			if (k != Rooms.Kind.ROOM) {
				s.add(k.id());
			}
		}
		s.add("");
		SLICES = List.copyOf(s);
	}

	private final BlockPos cell;
	private final String now;
	private final boolean marked;
	private int selected = -1;

	RoomMarkerScreen(BlockPos cell, String now, boolean marked) {
		super(Component.translatable("screen.jaymoskingdoms.room_marker"));
		this.cell = cell;
		this.now = now;
		this.marked = marked;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// no blur: the room stays in view
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && this.selected >= 0) {
			ClientPlayNetworking.send(new RoomMarks.Mark(this.cell, SLICES.get(this.selected)));
		}
		onClose();
		return true;
	}

	static Component name(String kind) {
		return kind.isEmpty() ? Component.translatable("screen.jaymoskingdoms.room_marker.clear") : Component.translatable("room.jaymoskingdoms." + kind);
	}

	private static ItemStack icon(String kind) {
		Item item = switch (kind) {
			case "throne_room" -> Items.GOLDEN_HELMET;
			case "great_hall" -> Items.BANNER.pick(net.minecraft.world.item.DyeColor.RED);
			case "kitchen" -> Items.SMOKER;
			case "royal_bedchamber" -> Items.BED.pick(net.minecraft.world.item.DyeColor.PURPLE);
			case "bedroom" -> Items.BED.pick(net.minecraft.world.item.DyeColor.WHITE);
			case "barracks" -> Items.IRON_SWORD;
			case "guard_room" -> Items.SHIELD;
			case "chapel" -> Items.CANDLE;
			case "library" -> Items.BOOKSHELF;
			case "storeroom" -> Items.BARREL;
			case "treasury" -> Items.GOLD_INGOT;
			case "armoury" -> Items.IRON_CHESTPLATE;
			case "workshop" -> Items.ANVIL;
			case "stable" -> Items.SADDLE;
			case "cells" -> Items.IRON_BARS;
			case "corridor" -> Items.RAIL;
			default -> Items.BARRIER;
		};
		return new ItemStack(item);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		int n = SLICES.size();
		double step = 360.0 / n;
		int cx = this.width / 2, cy = this.height / 2, dx = mouseX - cx, dy = mouseY - cy;
		int before = this.selected;
		if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) {
			this.selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
			this.selected = Math.floorMod((int)Math.round(angle / step), n);
		}
		if (this.selected != before && this.selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.15F, 1.4F + this.selected * 0.03F, false);
		}
		Ui.wheel(graphics, cx, cy, RADIUS, TILE);
		if (this.selected >= 0) {
			Ui.wheelPointer(graphics, cx, cy, RADIUS, TILE, Math.atan2(dy, dx), SLICES.get(this.selected).isEmpty() ? CLEAR : ACCENT);
		}
		for (int i = 0; i < n; i++) {
			String kind = SLICES.get(i);
			double t = Math.toRadians(i * step - 90.0);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean picked = i == this.selected;
			boolean current = kind.equals(this.now);
			Ui.wheelTile(graphics, x, y, TILE, i, picked, picked ? (kind.isEmpty() ? CLEAR : ACCENT) : current ? Ui.GOLD : 0x60FFFFFF);
			graphics.item(icon(kind), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
		}
		Ui.lineCentred(graphics, this.font, this.title, cx, cy - 4, 2 * DEAD_ZONE + 20, Ui.DIM);
		int outer = RADIUS + TILE / 2 + 6;
		int ix = cx - INFO_W / 2, iy = Math.min(cy + outer + 4, this.height - 4 - INFO_H);
		Ui.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		@Nullable String slice = this.selected >= 0 ? SLICES.get(this.selected) : null;
		Ui.line(graphics, this.font, slice == null ? this.title : name(slice), ix + 8, iy + 6, INFO_W - 16, slice != null && slice.isEmpty() ? CLEAR : ACCENT);
		Component status = this.now.isEmpty() ? Component.translatable("screen.jaymoskingdoms.room_marker.unread")
			: Component.translatable(this.marked ? "screen.jaymoskingdoms.room_marker.marked" : "screen.jaymoskingdoms.room_marker.read", name(this.now));
		Ui.line(graphics, this.font, status, ix + 8, iy + 17, INFO_W - 16, Ui.DIM);
	}
}
