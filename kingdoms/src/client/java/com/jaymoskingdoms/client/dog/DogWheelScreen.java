package com.jaymoskingdoms.client.dog;

import com.jaymoskingdoms.world.animals.DogTricks;
import com.jaymoskingdoms.client.Ui;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The whistle wheel (Andy's pick E12): the ] wheel's Dog slot. Six tricks round a small ring, the dog's name in the middle,
 * and under it whether it knows the one pointed at or how many lessons it has had. Point and click; it doesn't pause.
 */
final class DogWheelScreen extends Screen {
	private static final int RADIUS = 52, TILE = 26, DEAD_ZONE = 20, INFO_W = 200, INFO_H = 30, ACCENT = Ui.GOLD;
	private static final Item[] ICONS = {Items.OAK_SLAB, Items.BONE, Items.SLIME_BALL, Items.SKELETON_SKULL, Items.FEATHER, Items.STICK};

	private final @Nullable Wolf dog;
	private int selected = -1;
	private boolean chosen;

	DogWheelScreen(@Nullable Wolf dog) {
		super(Component.translatable("screen.jaymoskingdoms.dog_wheel"));
		this.dog = dog;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// no blur: the world stays in view
	}

	@Override
	public void tick() {
		LocalPlayer player = this.minecraft.player;
		if (player == null || !player.isAlive()) {
			onClose();
		}
	}

	@SuppressWarnings("unchecked")
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && true
			&& net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get("jaymospowers:wheel_back") instanceof java.util.function.Predicate<?> back
			&& ((java.util.function.Predicate<String>) back).test("dog")) {
			// opened from Jaymo's Powers' ] wheel: a right click steps back out to it
			onClose();
			return true;
		}
		if (!this.chosen) {
			this.chosen = true;
			if (this.selected >= 0 && this.dog != null) {
				// (Andy, 2026-12-10) a tap of ] whistles this again while the ] wheel's last pick is the dog; (Andy, 2026-12-17)
				// opened from the ] wheel (its only way in), the whistle is only readied, for the next press of ] or its Wheel pick key
				int trick = this.selected;
				boolean readied = com.jaymoskingdoms.client.WheelRepeatShare.arm("dog",
					Component.translatable("dog.jaymoskingdoms.trick." + DogTricks.Trick.values()[trick].key()), () -> {
						LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
						if (player != null && DogTricksClient.nearest(player) != null) {
							ClientPlayNetworking.send(new DogTricks.Call(trick));
						}
					}, true);
				if (!readied) {
					ClientPlayNetworking.send(new DogTricks.Call(trick));
				}
			}
			onClose();
		}
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		DogTricks.Trick[] tricks = DogTricks.Trick.values();
		int slice = 360 / tricks.length;
		int cx = this.width / 2, cy = this.height / 2, dx = mouseX - cx, dy = mouseY - cy;
		int before = this.selected;
		if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE) {
			this.selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
			this.selected = Math.floorMod((int)Math.round(angle / slice), tricks.length);
		}
		if (this.selected != before && this.selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.15F, 1.6F + this.selected * 0.05F, false);
		}
		int outer = RADIUS + TILE / 2 + 6;
		Ui.wheel(graphics, cx, cy, RADIUS, TILE);
		if (this.selected >= 0) {
			Ui.wheelPointer(graphics, cx, cy, RADIUS, TILE, Math.atan2(dy, dx), ACCENT);
		}
		for (int i = 0; i < tricks.length; i++) {
			double t = Math.toRadians(i * slice - 90.0);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean picked = i == this.selected;
			boolean known = this.dog != null && DogTricks.knows(this.dog, tricks[i]);
			Ui.wheelTile(graphics, x, y, TILE, i, picked, picked ? ACCENT : known ? 0xA0000000 | Ui.GOLD & 0xFFFFFF : 0x60FFFFFF);
			graphics.item(new ItemStack(ICONS[i]), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
		}
		Component who = this.dog != null ? this.dog.getName() : Component.translatable("screen.jaymoskingdoms.dog_wheel.no_dog");
		int whoWidth = Math.min(this.font.width(who), 2 * DEAD_ZONE + 20);
		Ui.line(graphics, this.font, who, cx - whoWidth / 2, cy - 4, 2 * DEAD_ZONE + 20, this.dog != null ? Ui.TEXT : Ui.HINT);
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, this.height - 4 - INFO_H);
		Ui.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		DogTricks.Trick trick = this.selected >= 0 ? tricks[this.selected] : null;
		Ui.line(graphics, this.font, trick == null ? this.title : Component.translatable("dog.jaymoskingdoms.trick." + trick.key()), ix + 8, iy + 6,
			INFO_W - 16, ACCENT);
		Component status;
		if (trick == null) {
			status = Component.translatable("screen.jaymoskingdoms.dog_wheel.hint");
		} else if (this.dog == null) {
			status = Component.translatable("screen.jaymoskingdoms.dog_wheel.no_dog");
		} else if (DogTricks.knows(this.dog, trick)) {
			status = Component.translatable("screen.jaymoskingdoms.dog_wheel.knows");
		} else {
			status = Component.translatable("screen.jaymoskingdoms.dog_wheel.lessons", DogTricks.lessons(this.dog, trick), DogTricks.LESSONS);
		}
		Ui.line(graphics, this.font, status, ix + 8, iy + 17, INFO_W - 16, trick != null ? Ui.DIM : Ui.HINT);
	}
}
