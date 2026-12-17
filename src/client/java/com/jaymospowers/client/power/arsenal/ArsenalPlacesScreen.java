package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.arsenal.ArsenalPlaces;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.arsenal.ArsenalStanding;
import com.jaymospowers.power.arsenal.ArsenalTravel;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Arsenal's places menu (opened from the ] wheel's Powers tab or the Hold Z Travel wheel): one slice for each
 * remembered place, clockwise from the top, each showing its biome and coordinates, its dimension and how far away it
 * is. The mouse wheel, Tab, or clicking the headers flips between Marks and Recent arrivals. Click a place to open a
 * pair of standing portals there ({@code ArsenalStanding}); on Marks, a "Mark here" slice marks where you stand; "Close
 * my portals" shows while any are open; the middle cancels. It doesn't pause.
 */
public final class ArsenalPlacesScreen extends Screen {
	private static final int RADIUS = 66;
	private static final int TILE = 26;
	private static final int DEAD_ZONE = 24;
	private static final int ACCENT = 0xFFB38CFF;
	private static final int INFO_W = 230;
	private static final int INFO_H = 40;
	private static final int TAB_GAP = 12;

	/** 0: Marks, 1: Recent. */
	private int tab = lastTab;
	/** The page last shown: the menu opens on it again (Andy, 2026-12-12: reopening "should take you to the deepest menu you were at"). */
	private static int lastTab;
	private int selected = -1;
	private boolean chosen;

	private ArsenalPlacesScreen() {
		super(Component.translatable("screen.jaymospowers.arsenal_places"));
	}

	public static void open() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (minecraft.gui.screen() == null && player != null && player.isAlive() && !player.isSpectator()
			&& Powers.has(player, ArsenalPower.INSTANCE) && ArsenalPlaces.unlocked(player)) {
			minecraft.gui.setScreen(new ArsenalPlacesScreen());
		}
	}

	private List<ArsenalPlaces.Place> places(LocalPlayer player) {
		return tab == 0 ? ArsenalPlaces.marks(player) : ArsenalPlaces.recent(player);
	}

	private static boolean anyOpen(LocalPlayer player) {
		return player.getAttachedOrElse(ArsenalStanding.OPEN, 0) > 0;
	}

	private boolean hasMarkSlice() {
		return tab == 0;
	}

	/** The slices: the places, then "Mark here" on Marks, then "Close my portals" while any are open. */
	private int slices(LocalPlayer player) {
		return places(player).size() + (hasMarkSlice() ? 1 : 0) + (anyOpen(player) ? 1 : 0);
	}

	private int markIndex(int placeCount) {
		return hasMarkSlice() ? placeCount : -1;
	}

	private int closeIndex(LocalPlayer player, int placeCount) {
		return anyOpen(player) ? placeCount + (hasMarkSlice() ? 1 : 0) : -1;
	}

	private static Item icon(String dimension) {
		return switch (dimension) {
			case "minecraft:overworld" -> Items.GRASS_BLOCK;
			case "minecraft:the_nether" -> Items.NETHERRACK;
			case "minecraft:the_end" -> Items.END_STONE;
			case "jaymospowers:aether" -> Items.FEATHER;
			default -> Items.ENDER_PEARL;
		};
	}

	private static Component dimensionName(String dimension) {
		return switch (dimension) {
			case "minecraft:overworld" -> Component.translatable("gui.jaymospowers.arsenal_places.dim.overworld");
			case "minecraft:the_nether" -> Component.translatable("gui.jaymospowers.arsenal_places.dim.nether");
			case "minecraft:the_end" -> Component.translatable("gui.jaymospowers.arsenal_places.dim.end");
			case "jaymospowers:aether" -> Component.translatable("gui.jaymospowers.arsenal_places.dim.aether");
			default -> Component.translatable("gui.jaymospowers.arsenal_places.dim.other");
		};
	}

	/** "The Overworld, 123 blocks away" (or just the dimension, from another one). */
	private static Component where(LocalPlayer player, ArsenalPlaces.Place place) {
		Component dimension = dimensionName(place.dimension());
		if (!player.level().dimension().identifier().toString().equals(place.dimension())) {
			return dimension;
		}
		double dx = place.x() - player.getX();
		double dy = place.y() - player.getY();
		double dz = place.z() - player.getZ();
		return Component.translatable("gui.jaymospowers.arsenal_places.away", dimension, Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz)));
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
		if (player == null || !player.isAlive() || !Powers.has(player, ArsenalPower.INSTANCE) || !ArsenalPlaces.unlocked(player)) {
			onClose();
		}
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (event.key() == InputConstants.KEY_TAB) {
			flip(1 - tab);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		flip(1 - tab);
		return true;
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && com.jaymospowers.client.ActionWheelScreen.stepBack("arsenal_places")) {
			// (Andy, 2026-12-11) opened from the ] wheel: a right click steps back out to it
			onClose();
			return true;
		}
		int clickedTab = tabAt((int)event.x(), (int)event.y());
		if (clickedTab >= 0) {
			if (clickedTab != tab) {
				flip(clickedTab);
			}
			return true;
		}
		choose();
		return true;
	}

	private int tabAt(int mx, int my) {
		int cx = width / 2;
		int cy = height / 2;
		int outer = RADIUS + TILE / 2 + 6;
		int ty = cy - outer - 14;
		if (my < ty - 2 || my > ty + font.lineHeight + 2) {
			return -1;
		}
		Component marks = Component.translatable("gui.jaymospowers.arsenal_places.marks");
		Component recent = Component.translatable("gui.jaymospowers.arsenal_places.recent");
		int mw = font.width(marks);
		int rw = font.width(recent);
		int tx = cx - (mw + TAB_GAP + rw) / 2;
		if (mx >= tx - 3 && mx <= tx + mw + 3) {
			return 0;
		}
		int rx = tx + mw + TAB_GAP;
		if (mx >= rx - 3 && mx <= rx + rw + 3) {
			return 1;
		}
		return -1;
	}

	private void flip(int next) {
		tab = next;
		lastTab = next;
		selected = -1;
		LocalPlayer player = minecraft.player;
		if (player != null) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.2F, 1.2F, false);
		}
	}

	private void choose() {
		if (chosen) {
			return;
		}
		chosen = true;
		LocalPlayer player = minecraft.player;
		if (selected >= 0 && player != null) {
			// (Andy, 2026-12-10) a tap of ] makes the same pick again while the ] wheel's last pick is Places; (Andy, 2026-12-17)
			// opened from the ] wheel, the pick is only readied, for the next press of ] or the Wheel pick key
			int page = tab, pick = selected;
			if (!com.jaymospowers.client.WheelRepeat.arm("arsenal_places", pickName(player, pick), () -> again(page, pick), false)) {
				use(player, selected);
			}
		}
		onClose();
	}

	/** Slice {@code pick}'s name on this page: the place's own, Mark here, or Close portals. */
	private Component pickName(LocalPlayer player, int pick) {
		List<ArsenalPlaces.Place> places = places(player);
		if (pick < places.size()) {
			return places.get(pick).label();
		}
		return Component.translatable(pick == markIndex(places.size()) ? "gui.jaymospowers.arsenal_places.mark" : "gui.jaymospowers.arsenal_places.close");
	}

	/** Slice {@code pick} of this page used: a portal pair to the place, a mark here, or the portals closed. */
	private void use(LocalPlayer player, int pick) {
		int n = places(player).size();
		if (pick < n) {
			if (ClientPlayNetworking.canSend(ArsenalStanding.Pick.TYPE)) {
				ClientPlayNetworking.send(new ArsenalStanding.Pick(tab, pick));
			}
		} else if (pick == markIndex(n)) {
			if (ClientPlayNetworking.canSend(ArsenalTravel.Action.TYPE)) {
				ClientPlayNetworking.send(new ArsenalTravel.Action(ArsenalTravel.MARK));
			}
		} else if (pick == closeIndex(player, n)) {
			if (ClientPlayNetworking.canSend(ArsenalStanding.Pick.TYPE)) {
				ClientPlayNetworking.send(new ArsenalStanding.Pick(tab, -1));
			}
		}
	}

	/** Slice {@code pick} on page {@code page} used again by a tap of ], as the places are now (the menu isn't opened). */
	private static void again(int page, int pick) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || !player.isAlive() || player.isSpectator() || !Powers.has(player, ArsenalPower.INSTANCE) || !ArsenalPlaces.unlocked(player)) {
			return;
		}
		ArsenalPlacesScreen menu = new ArsenalPlacesScreen();
		menu.tab = page;
		menu.use(player, pick);
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		List<ArsenalPlaces.Place> places = places(player);
		int placeCount = places.size();
		int markIdx = markIndex(placeCount);
		int closeIdx = closeIndex(player, placeCount);
		int n = slices(player);
		double slice = n == 0 ? 360.0 : 360.0 / n;
		int cx = width / 2;
		int cy = height / 2;
		int dx = mouseX - cx;
		int dy = mouseY - cy;
		int before = selected;
		if (n == 0 || dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE || tabAt(mouseX, mouseY) >= 0) {
			selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
			selected = Math.floorMod((int)Math.round(angle / slice), n);
		}
		if (selected != before && selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.15F, 1.6F + selected * 0.04F, false);
		}

		// a dark disc behind the ring, a thin ring, and the pointer
		int outer = RADIUS + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, RADIUS, TILE);
		if (selected >= 0) {
			double t = Math.atan2(dy, dx);
			UiStyle.wheelPointer(graphics, cx, cy, RADIUS, TILE, t, ACCENT);
		}

		for (int i = 0; i < n; i++) {
			double t = Math.toRadians(i * slice - 90.0);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean picked = i == selected;
			boolean mark = i == markIdx;
			boolean close = i == closeIdx;
			int border = picked ? ACCENT : close ? 0x80FF7070 : mark ? 0xA0B38CFF : 0x60FFFFFF;
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, border);
			Item item = close ? Items.BARRIER : mark ? Items.LODESTONE : icon(places.get(i).dimension());
			graphics.item(new ItemStack(item), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (!close && !mark) {
				graphics.text(font, Integer.toString(i + 1), x + 2, y + 2, 0xFFFFFFFF);
			}
		}

		// above the ring: Marks | Recent (wheel, Tab, or click flips them)
		Component marks = Component.translatable("gui.jaymospowers.arsenal_places.marks");
		Component recent = Component.translatable("gui.jaymospowers.arsenal_places.recent");
		int ty = cy - outer - 14;
		int total = font.width(marks) + TAB_GAP + font.width(recent);
		int tx = cx - total / 2;
		graphics.text(font, marks, tx, ty, tab == 0 ? ACCENT : UiStyle.HINT);
		graphics.text(font, recent, tx + font.width(marks) + TAB_GAP, ty, tab == 1 ? ACCENT : UiStyle.HINT);

		// the middle: the pick's number; under the ring, its name, where it is, and what it does
		Component name = null;
		Component detail;
		boolean showOpenHint = false;
		if (n == 0) {
			detail = Component.translatable(tab == 0 ? "gui.jaymospowers.arsenal_places.empty_marks" : "gui.jaymospowers.arsenal_places.empty_recent");
		} else if (selected < 0) {
			detail = Component.translatable("gui.jaymospowers.arsenal_places.hint");
		} else if (selected == markIdx) {
			name = Component.translatable("gui.jaymospowers.arsenal_places.mark");
			detail = Component.translatable("gui.jaymospowers.arsenal_places.mark_hint");
		} else if (selected == closeIdx) {
			name = Component.translatable("gui.jaymospowers.arsenal_places.close");
			detail = Component.translatable("gui.jaymospowers.arsenal_places.close_hint", player.getAttachedOrElse(ArsenalStanding.OPEN, 0));
		} else {
			ArsenalPlaces.Place place = places.get(selected);
			name = place.label();
			detail = where(player, place);
			showOpenHint = true;
		}
		if (selected >= 0 && selected < placeCount) {
			UiStyle.lineCentred(graphics, font, Component.literal(Integer.toString(selected + 1)), cx, cy - 4, 2 * DEAD_ZONE, UiStyle.TEXT);
		}
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		UiStyle.line(graphics, font, name != null ? name : title, ix + 8, iy + 6, INFO_W - 16, ACCENT);
		UiStyle.line(graphics, font, detail, ix + 8, iy + 17, INFO_W - 16, name != null ? UiStyle.DIM : UiStyle.HINT);
		if (showOpenHint) {
			UiStyle.line(graphics, font, Component.translatable("gui.jaymospowers.arsenal_places.open_hint",
				ArsenalStanding.MAX_PAIRS), ix + 8, iy + 28, INFO_W - 16, UiStyle.HINT);
		}
	}
}
