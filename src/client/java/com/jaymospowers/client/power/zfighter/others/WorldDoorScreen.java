package com.jaymospowers.client.power.zfighter.others;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.power.zfighter.others.DoorThings;
import com.jaymospowers.past.PastDays;
import com.jaymospowers.power.zfighter.others.WorldDoors;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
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
 * Which world ({@link WorldDoors}): a wheel of the ones you can open a door to, {@link #PAGE} at a time (the mouse wheel turns to the
 * next). A Waydial the Farwatch have fitted has a second ring round it, of days gone by: further out, the pointer turns that, and the mouse
 * wheel a day at a time. Times outside the days that are kept have a place each in a gap at the top of it. Click one and the door opens; the middle does nothing. It doesn't pause, so it's as quick in a fight.
 */
final class WorldDoorScreen extends Screen {
	private static final int RADIUS = 66, TILE = 26, DEAD_ZONE = 24, PAGE = 10, INFO_W = 230, INFO_H = 30;
	/** The ring of days: how far out, how thick, and the most marks on it. */
	private static final int DAYS = 100, DAYS_WIDE = 7, MARKS = 60, SMALL = 20;
	/** Where the days begin and end round the ring when there are other times on it (parts of a turn, from the top). */
	private static final double FROM = 0.11, TO = 0.86;
	private static final int ACCENT = 0xFFFFD890, DAY_ACCENT = 0xFFFFB45A;

	private final int how;
	private final List<String> worlds;
	private final int first, last, thin;
	/** The times outside the days, and which the pointer's on (-1: none). */
	private final List<String> times;
	private int time = -1;
	private int page, selected = -1;
	/** The day under the pointer (-1: it's on the worlds), and how many the wheel has turned it by since the pointer last moved. */
	private int day = -1, turned, lastX, lastY;

	private WorldDoorScreen(WorldDoors.Menu menu) {
		super(Component.translatable("screen.jaymospowers.world_door"));
		this.how = menu.how();
		this.worlds = menu.worlds();
		this.first = menu.first();
		this.last = menu.last();
		this.thin = menu.thin();
		this.times = menu.times();
	}

	private boolean days() {
		return this.last >= this.first;
	}

	/** Whether there's a second ring at all. */
	private boolean ring() {
		return days() || !this.times.isEmpty();
	}

	private double from() {
		return this.times.isEmpty() ? 0.0 : FROM;
	}

	private double to() {
		return this.times.isEmpty() ? 1.0 : TO;
	}

	/** Where the {@code i}th of the times is on the ring: far ones after the last day, going round past the top to the oldest, just before the first. */
	private double place(int i) {
		double gap = 1.0 - TO + FROM;
		return (TO + gap * (i + 1) / (this.times.size() + 1)) % 1.0;
	}

	static void open(WorldDoors.Menu menu) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && minecraft.player != null && minecraft.player.isAlive() && (!menu.worlds().isEmpty() || menu.last() >= menu.first() || !menu.times().isEmpty())) {
			minecraft.gui.setScreen(new WorldDoorScreen(menu));
		}
	}

	private static Item icon(String world) {
		return switch (world) {
			case "minecraft:overworld" -> Items.GRASS_BLOCK;
			case "minecraft:the_nether" -> Items.NETHERRACK;
			case "minecraft:the_end" -> Items.END_STONE;
			case "jaymospowers:hush" -> Items.MOSS_BLOCK;
			case "jaymospowers:wroth" -> Items.BASALT;
			case "jaymospowers:aether" -> Items.FEATHER;
			case "jaymospowers:candlehall" -> Items.CANDLE;
			case "jaymospowers:farwatch_hold" -> Items.BELL;
			case "time city" -> Items.IRON_BARS;
			case "time tink" -> Items.SPYGLASS;
			case "time long" -> Items.SHIELD;
			case "time back" -> Items.CLOCK;
			default -> Items.ENDER_PEARL;
		};
	}

	private int pages() {
		return (this.worlds.size() + PAGE - 1) / PAGE;
	}

	private List<String> shown() {
		return this.worlds.subList(this.page * PAGE, Math.min(this.worlds.size(), (this.page + 1) * PAGE));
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
		LocalPlayer player = this.minecraft.player;
		if (player == null || !player.isAlive() || this.how != WorldDoors.HANDS && this.how != WorldDoors.GATE && !holding(player)) {
			onClose();
		}
	}

	private boolean holding(LocalPlayer player) {
		Item item = this.how == WorldDoors.DIAL ? DoorThings.WAYDIAL : DoorThings.LATCHLIGHT;
		return player.getMainHandItem().is(item) || player.getOffhandItem().is(item);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (this.day >= 0) {
			this.turned += scrollY < 0.0 ? -1 : 1;
			return true;
		}
		if (pages() > 1) {
			this.page = Math.floorMod(this.page + (scrollY < 0.0 ? 1 : -1), pages());
			this.selected = -1;
			tick(1.2F);
		}
		return true;
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		List<String> shown = shown();
		if (this.time >= 0 && ClientPlayNetworking.canSend(WorldDoors.Pick.TYPE)) {
			ClientPlayNetworking.send(new WorldDoors.Pick(this.how, this.times.get(this.time)));
		} else if (this.day >= 0 && ClientPlayNetworking.canSend(WorldDoors.Pick.TYPE)) {
			ClientPlayNetworking.send(new WorldDoors.Pick(this.how, WorldDoors.DAY + this.day));
		} else if (this.selected >= 0 && this.selected < shown.size() && ClientPlayNetworking.canSend(WorldDoors.Pick.TYPE)) {
			ClientPlayNetworking.send(new WorldDoors.Pick(this.how, shown.get(this.selected)));
		}
		onClose();
		return true;
	}

	private void tick(float pitch) {
		LocalPlayer player = this.minecraft.player;
		if (player != null) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.15F, pitch, false);
		}
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		List<String> shown = shown();
		int n = shown.size(), cx = this.width / 2, cy = this.height / 2, dx = mouseX - cx, dy = mouseY - cy, before = this.selected;
		double slice = 360.0 / Math.max(1, n);
		pointed(mouseX, mouseY, dx, dy);
		this.selected = n == 0 || this.day >= 0 || this.time >= 0 || dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE ? -1 : Math.floorMod((int) Math.round((Math.toDegrees(Math.atan2(dy, dx)) + 90.0) / slice), n);
		if (this.selected != before && this.selected >= 0) {
			tick(1.6F + this.selected * 0.04F);
		}
		UiStyle.wheel(graphics, cx, cy, RADIUS, TILE);
		if (this.selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, RADIUS, TILE, Math.atan2(dy, dx), ACCENT);
		}
		for (int i = 0; i < n; i++) {
			double t = Math.toRadians(i * slice - 90.0);
			int x = cx + (int) Math.round(Math.cos(t) * RADIUS) - TILE / 2, y = cy + (int) Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			UiStyle.wheelTile(graphics, x, y, TILE, i, i == this.selected, i == this.selected ? ACCENT : 0x60FFFFFF);
			graphics.item(new ItemStack(icon(shown.get(i))), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
		}
		if (ring()) {
			ring(graphics, cx, cy);
		}
		int outer = ring() ? DAYS + DAYS_WIDE : RADIUS + TILE / 2 + 6, ix = cx - INFO_W / 2, iy = Math.min(cy + outer + 4, this.height - 4 - INFO_H);
		if (this.time >= 0) {
			String which = this.times.get(this.time);
			UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, DAY_ACCENT);
			UiStyle.line(graphics, this.font, WorldDoors.name(which), ix + 8, iy + 6, INFO_W - 16, DAY_ACCENT);
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.past.time." + which.substring(WorldDoors.TIME.length())), ix + 8, iy + 17, INFO_W - 16, UiStyle.HINT);
			return;
		}
		if (this.day >= 0) {
			int ago = this.last + 1 - this.day;
			UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, DAY_ACCENT);
			UiStyle.line(graphics, this.font, WorldDoors.name(WorldDoors.DAY + this.day), ix + 8, iy + 6, INFO_W - 16, DAY_ACCENT);
			UiStyle.line(graphics, this.font, ago == 1 ? Component.translatable("screen.jaymospowers.past.yesterday") : Component.translatable("screen.jaymospowers.past.ago", ago),
				ix + 8, iy + 17, INFO_W - 16, UiStyle.HINT);
			return;
		}
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		UiStyle.line(graphics, this.font, this.selected >= 0 ? WorldDoors.name(shown.get(this.selected)) : this.title, ix + 8, iy + 6, INFO_W - 16, ACCENT);
		Component hint = pages() > 1 ? Component.translatable("screen.jaymospowers.world_door.pages", this.page + 1, pages())
			: Component.translatable("screen.jaymospowers.world_door.hint");
		UiStyle.line(graphics, this.font, hint, ix + 8, iy + 17, INFO_W - 16, UiStyle.HINT);
	}

	/** Which day the pointer's on, if it's out on their ring, or which of the other times. The first day is just past the top, going round with the clock; yesterday comes last. */
	private void pointed(int mouseX, int mouseY, int dx, int dy) {
		int before = this.day, was = this.time, inner = RADIUS + TILE / 2 + 5, many = this.last - this.first + 1;
		this.time = -1;
		if (!ring() || dx * dx + dy * dy < inner * inner) {
			this.day = -1;
			this.turned = 0;
			return;
		}
		if (mouseX != this.lastX || mouseY != this.lastY) {
			this.turned = 0;
			this.lastX = mouseX;
			this.lastY = mouseY;
		}
		double round = Math.floorMod(Math.round(Math.toDegrees(Math.atan2(dy, dx)) * 10.0 + 900.0), 3600L) / 3600.0;
		if (!days() || round < from() || round >= to()) {
			// (whichever of them is nearest)
			this.day = -1;
			this.turned = 0;
			double least = 1.0;
			for (int i = 0; i < this.times.size(); i++) {
				double off = Math.abs(place(i) - round);
				off = Math.min(off, 1.0 - off);
				if (off < least) {
					least = off;
					this.time = i;
				}
			}
			if (this.time != was) {
				tick(1.1F);
			}
			return;
		}
		int at = (int) ((round - from()) / (to() - from()) * many) + this.turned;
		int now = Math.clamp(at, 0, many - 1);
		this.turned -= at - now;
		this.day = PastDays.near(this.first + now, this.first, this.thin);
		if (this.day != before) {
			tick(1.3F);
		}
	}

	private void ring(GuiGraphicsExtractor graphics, int cx, int cy) {
		int many = Math.max(0, this.last - this.first + 1), marks = Math.min(MARKS, many);
		double from = from(), wide = to() - from;
		for (int i = 0; i < marks; i++) {
			mark(graphics, cx, cy, from + wide * (i + 0.5) / marks, 1, this.day >= 0 ? 0xB0FFD9A0 : 0x70FFD9A0);
		}
		if (this.day >= 0) {
			mark(graphics, cx, cy, from + wide * (this.day - this.first + 0.5) / many, 3, DAY_ACCENT);
		}
		for (int i = 0; i < this.times.size(); i++) {
			double t = place(i) * Math.PI * 2.0 - Math.PI / 2.0;
			int x = cx + (int) Math.round(Math.cos(t) * DAYS) - SMALL / 2, y = cy + (int) Math.round(Math.sin(t) * DAYS) - SMALL / 2;
			UiStyle.wheelTile(graphics, x, y, SMALL, i, i == this.time, i == this.time ? DAY_ACCENT : 0x60FFFFFF);
			graphics.item(new ItemStack(icon(this.times.get(i))), x + (SMALL - 16) / 2, y + (SMALL - 16) / 2);
		}
	}

	private static void mark(GuiGraphicsExtractor graphics, int cx, int cy, double round, int half, int color) {
		double t = round * Math.PI * 2.0 - Math.PI / 2.0;
		int x = cx + (int) Math.round(Math.cos(t) * DAYS), y = cy + (int) Math.round(Math.sin(t) * DAYS);
		graphics.fill(x - half, y - half, x + half + 1, y + half + 1, color);
	}
}
