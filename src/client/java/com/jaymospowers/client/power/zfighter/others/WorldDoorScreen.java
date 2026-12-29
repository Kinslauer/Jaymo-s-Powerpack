package com.jaymospowers.client.power.zfighter.others;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.power.zfighter.others.DoorThings;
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
 * next). Click one and the door opens; the middle does nothing. It doesn't pause, so it's as quick in a fight.
 */
final class WorldDoorScreen extends Screen {
	private static final int RADIUS = 66, TILE = 26, DEAD_ZONE = 24, PAGE = 10, INFO_W = 230, INFO_H = 30;
	private static final int ACCENT = 0xFFFFD890;

	private final int how;
	private final List<String> worlds;
	private int page, selected = -1;

	private WorldDoorScreen(WorldDoors.Menu menu) {
		super(Component.translatable("screen.jaymospowers.world_door"));
		this.how = menu.how();
		this.worlds = menu.worlds();
	}

	static void open(WorldDoors.Menu menu) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && minecraft.player != null && minecraft.player.isAlive() && !menu.worlds().isEmpty()) {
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
		if (player == null || !player.isAlive() || this.how != WorldDoors.HANDS && !holding(player)) {
			onClose();
		}
	}

	private boolean holding(LocalPlayer player) {
		Item item = this.how == WorldDoors.DIAL ? DoorThings.WAYDIAL : DoorThings.LATCHLIGHT;
		return player.getMainHandItem().is(item) || player.getOffhandItem().is(item);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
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
		if (this.selected >= 0 && this.selected < shown.size() && ClientPlayNetworking.canSend(WorldDoors.Pick.TYPE)) {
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
		double slice = 360.0 / n;
		this.selected = dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE ? -1 : Math.floorMod((int) Math.round((Math.toDegrees(Math.atan2(dy, dx)) + 90.0) / slice), n);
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
		int outer = RADIUS + TILE / 2 + 6, ix = cx - INFO_W / 2, iy = Math.min(cy + outer + 4, this.height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		UiStyle.line(graphics, this.font, this.selected >= 0 ? WorldDoors.name(shown.get(this.selected)) : this.title, ix + 8, iy + 6, INFO_W - 16, ACCENT);
		Component hint = pages() > 1 ? Component.translatable("screen.jaymospowers.world_door.pages", this.page + 1, pages())
			: Component.translatable("screen.jaymospowers.world_door.hint");
		UiStyle.line(graphics, this.font, hint, ix + 8, iy + 17, INFO_W - 16, UiStyle.HINT);
	}
}
