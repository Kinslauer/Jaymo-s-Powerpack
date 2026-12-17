package com.jaymospowers.client.combat;

import com.jaymospowers.client.compat.BetterCombatClashClient;
import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The moving figures of the Within's editor ({@link WithinEditorScreen}; Andy's picks for the string page, 2026-12-15):
 * wooden armour stands ({@link Figure#getSkin}) in your armour, holding the weapon whose string is open, each playing its
 * own swing. The middle
 * one acts out the whole string; each blow's box (and each footing's move) has its own, held at the moment of the hit
 * until the mouse is on it, then swinging over and over. You yourself never swing, so nothing shadowboxes under the
 * screen in first person.
 * <p>
 * The copies are drawn only in the screen, never added to the world: their animations are ticked here, with the screen's
 * tick. Kept by the screen and dropped with it.
 */
final class WithinFigures {
	/** How a swing is played: its length (ticks), where its peak sits in it, and its ease in from the last pose (ticks). */
	static final float LENGTH = 14.0F, UPSWING = 0.45F;
	static final int FADE = 4;
	/** Ticks into a swing where a still figure holds it: the hit. */
	static final int PEAK = Math.round(LENGTH * UPSWING);
	/** The armour stand every figure is drawn as. */
	static final PlayerSkin STAND = PlayerSkin.insecure(new net.minecraft.core.ClientAsset.ResourceTexture(
		com.jaymospowers.JaymosPowers.id("textures/entity/within_stand.png"), com.jaymospowers.JaymosPowers.id("textures/entity/within_stand.png")),
		null, null, net.minecraft.world.entity.player.PlayerModelType.WIDE);
	/** A looping figure's rest between swings (ticks). */
	static final int REST = 4;
	/** How often the copies take your armour again (ticks). */
	static final int DRESS_EVERY = 20;

	/**
	 * The figures' entity ids, counting down from here. A body made only for a screen has no id until one is set, and
	 * anything that asks for it while it's drawn (Cube Animals' glow check does, for every entity drawn) crashes the game.
	 */
	private static final int FIRST_ID = -8_890_000;

	private final LocalPlayer self;
	private final Map<Integer, Figure> figures = new HashMap<>();
	private int age;

	WithinFigures(LocalPlayer self) {
		this.self = self;
	}

	/** The figure kept as {@code id} (made the first time it's asked for). */
	Figure get(int id) {
		return this.figures.computeIfAbsent(id, key -> new Figure(this.self, FIRST_ID - Math.floorMod(key, 10_000)));
	}

	/** With the screen's tick: every figure's swing moves on. */
	void tick() {
		boolean dress = this.age++ % DRESS_EVERY == 0;
		for (Figure figure : this.figures.values()) {
			if (dress) {
				figure.dress();
			}
			figure.advance();
		}
	}

	/** How a figure plays its clip. */
	enum Mode { STILL, LOOP, ONCE }

	/** One copy of you, playing one clip as {@link Mode} says. */
	static final class Figure extends RemotePlayer {
		private final LocalPlayer self;
		private @Nullable String clip;
		private boolean mirrored;
		private Mode mode = Mode.STILL;
		/** Ticks till a looping clip is played again. */
		private int again;
		/** Whether a clip is playing on it (false: standing, or no clip it could play). */
		private boolean playing;

		Figure(LocalPlayer self, int entityId) {
			super((ClientLevel) self.level(), new GameProfile(UUID.randomUUID(), "within"));
			this.setId(entityId);
			this.self = self;
			this.snapTo(0.0, 0.0, 0.0, 0.0F, 0.0F);
			this.setNoGravity(true);
			dress();
		}

		/**
		 * A wooden armour stand's (Andy's swing picks, 2026-12-17: "can you make it look like an armor stand doing the
		 * swings?"): sticks and planks, the rest of the skin clear, so the swing plays on a stand wearing your armour
		 * (tools/within_stand_skin.py).
		 */
		@Override
		public PlayerSkin getSkin() {
			return STAND;
		}

		@Override
		public boolean shouldShowName() {
			return false;
		}

		@Override
		public boolean isCustomNameVisible() {
			return false;
		}

		/** Your armour, as you wear it now. */
		void dress() {
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack worn = this.self.getItemBySlot(slot);
				if (!ItemStack.matches(worn, this.getItemBySlot(slot))) {
					this.setItemSlot(slot, worn.copy());
				}
			}
		}

		/** Holds {@code clip} at the moment of its hit (null: stands). */
		void still(@Nullable String clip, boolean mirrored) {
			if (this.mode == Mode.STILL && same(clip, mirrored)) {
				return;
			}
			set(clip, mirrored, Mode.STILL);
			if (start()) {
				for (int i = 0; i < PEAK; i++) {
					step();
				}
			}
		}

		/** Plays {@code clip} over and over. */
		void loop(@Nullable String clip, boolean mirrored) {
			if (this.mode == Mode.LOOP && same(clip, mirrored)) {
				return;
			}
			set(clip, mirrored, Mode.LOOP);
			start();
			this.again = (int) LENGTH + REST;
		}

		/** Plays {@code clip} once, and stands after it; whether it could be played. */
		boolean once(@Nullable String clip, boolean mirrored) {
			set(clip, mirrored, Mode.ONCE);
			return start();
		}

		/** Whether it holds still just now (drawn with no part of a tick, so it doesn't creep). */
		boolean held() {
			return this.mode == Mode.STILL || !this.playing;
		}

		/** The hand the weapon is in: the one the swing swings. */
		HumanoidArm hand() {
			return this.mirrored ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
		}

		private boolean same(@Nullable String clip, boolean mirrored) {
			return (clip == null ? this.clip == null : clip.equals(this.clip)) && mirrored == this.mirrored;
		}

		private void set(@Nullable String clip, boolean mirrored, Mode mode) {
			this.clip = clip;
			this.mirrored = mirrored;
			this.mode = mode;
		}

		private boolean start() {
			// the copy is always right-handed: a left-handed you's swing is the copy's mirrored one, which is what you'd see
			boolean flip = this.mirrored != (this.self.getMainArm() == HumanoidArm.LEFT);
			this.playing = this.clip != null && BetterCombatClashClient.preview(this, this.clip, flip, LENGTH, UPSWING, FADE);
			return this.playing;
		}

		private void step() {
			this.tickCount++;
			BetterCombatClashClient.tickFigure(this);
		}

		/** One tick of its swing (not the entity's own tick: the copy is never in the world). */
		void advance() {
			if (this.mode == Mode.STILL || !this.playing) {
				return;
			}
			step();
			if (this.mode == Mode.LOOP && --this.again <= 0) {
				start();
				this.again = (int) LENGTH + REST;
			}
		}
	}

	/**
	 * Draws {@code figure} in the box at {@code x, y} ({@code w} by {@code h}, at {@code size}), holding {@code weapon}
	 * in the hand its swing swings, turned a little to show the swing (or after the mouse, where {@code follow} and the
	 * mouse is on it).
	 */
	static void draw(GuiGraphicsExtractor graphics, Figure figure, ItemStack weapon, int x, int y, int w, int h, int size, boolean follow,
		int mouseX, int mouseY) {
		boolean over = follow && mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
		float lookX = over ? mouseX : x + w / 2.0F - 60.0F, lookY = over ? mouseY : y + h / 3.0F;
		WithinFigure.begin(figure, weapon, figure.hand());
		try {
			InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, x + 1, y + 1, x + w - 1, y + h - 1, size, 0.0625F, lookX, lookY, figure);
		} finally {
			WithinFigure.end();
		}
		BetterCombatClashClient.figureDrawn(figure, figure.held() ? 0.0F
			: Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
	}
}
