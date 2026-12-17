package com.jaymospowers.client.combat;

import com.jaymospowers.client.compat.BetterCombatClashClient;
import com.jaymospowers.core.finisher.Finishers;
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
 * one acts out the whole string; each blow's box has its own, held at the moment of the hit until the mouse is on it,
 * then swinging over and over. On the Executions page they act out executions in pairs ({@link #drawPair}). You yourself never swing, so nothing shadowboxes under the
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
	/** A looping execution's rest before it starts again (ticks). */
	static final int EXECUTION_REST = 16;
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
		/** An execution it acts out (null: none), how ({@link Mode}), and ticks into it. */
		private Finishers.@Nullable Kind execution;
		private Mode executes = Mode.STILL;
		private int executed;
		/** As one side of an execution: turned (degrees), lying (1 on its back, -1 face down, 0 not), on a knee. */
		private float turn;
		private int lie;
		private boolean kneeling;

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

		/**
		 * Acts out {@code kind} (null: none): held at its killing blow ({@link Mode#STILL}), over and over, or once (then it
		 * stands: {@link #executing}).
		 */
		void execute(Finishers.@Nullable Kind kind, Mode mode) {
			if (kind == this.execution && mode == this.executes && mode != Mode.ONCE) {
				return;
			}
			this.execution = kind;
			this.executes = mode;
			this.executed = kind != null && mode == Mode.STILL ? kind.kill() : 0;
		}

		/** Whether it's still acting out its execution (one played once is over at its end). */
		boolean executing() {
			return this.execution != null && (this.executes != Mode.ONCE || this.executed < this.execution.length);
		}

		/** Posed as one side of an execution: turned {@code turn} degrees, lying ({@code lie}), or on a knee. */
		void posed(float turn, int lie, boolean kneeling) {
			this.turn = turn;
			this.lie = lie;
			this.kneeling = kneeling;
		}

		boolean kneels() {
			return this.kneeling;
		}

		/** Its pose as one side of an execution, or null: an ordinary figure. */
		WithinFigure.@Nullable Demo demo() {
			return this.turn == 0.0F && this.lie == 0 ? null : new WithinFigure.Demo(this.turn, this.lie);
		}

		/** Its execution as a finisher's state at game time {@code now}: {@code FinisherPose} plays it as anyone's. */
		Finishers.@Nullable Finish finish(long now) {
			if (!executing()) {
				return null;
			}
			return new Finishers.Finish(this.execution.ordinal(), now - this.executed, -1, 0, this.executes == Mode.STILL, false);
		}

		/** One tick of its swing (not the entity's own tick: the copy is never in the world). */
		void advance() {
			if (this.execution != null && this.executes != Mode.STILL) {
				this.executed++;
				if (this.executes == Mode.LOOP && this.executed >= this.execution.length + EXECUTION_REST) {
					this.executed = 0;
				}
			}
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

	/** How the one being finished is shown beside the stand finishing them. */
	enum Victim {
		/** Guard broken: on a knee, facing the stand. */
		KNEELING,
		/** Downed: on their back, the head toward the stand. */
		ON_BACK,
		/** From behind: standing, facing away from the stand. */
		AWAY,
		/** From above: face down, the stand astride their back. */
		FACE_DOWN
	}

	/**
	 * Draws an execution in the box at {@code x, y} ({@code w} by {@code h}, at {@code size} pixels a block): {@code executor}
	 * side on, holding {@code weapon} and facing right, and {@code victim} posed as {@code how} where that execution finds
	 * them. Neither follows the mouse.
	 */
	static void drawPair(GuiGraphicsExtractor graphics, Figure executor, Figure victim, Victim how, ItemStack weapon, int x, int y, int w, int h,
		int size) {
		// (the stand finishing sits a third in; where the other is, and how, goes by the way they're found)
		int ex = x + w / 3, mid = y + h / 2;
		executor.posed(90.0F, 0, false);
		int vx = switch (how) {
			case KNEELING -> ex + Math.round(size * 0.85F);
			case ON_BACK -> ex + Math.round(size * 2.4F);
			case AWAY -> ex + Math.round(size * 0.7F);
			case FACE_DOWN -> ex - Math.round(size * 0.9F);
		};
		// (a body lying lies at its feet' height: raised so it sits in the box)
		int vy = how == Victim.ON_BACK || how == Victim.FACE_DOWN ? mid - Math.round(size * 0.75F) : mid;
		switch (how) {
			case KNEELING -> victim.posed(-90.0F, 0, true);
			case ON_BACK -> victim.posed(90.0F, 1, false);
			case AWAY -> victim.posed(90.0F, 0, false);
			case FACE_DOWN -> victim.posed(90.0F, -1, false);
		}
		graphics.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
		try {
			one(graphics, victim, ItemStack.EMPTY, vx, vy, w, h, size);
			one(graphics, executor, weapon, ex, how == Victim.FACE_DOWN ? mid - Math.round(size * 0.35F) : mid, w, h, size);
		} finally {
			graphics.disableScissor();
		}
	}

	/** One stand centred on {@code cx, cy}, square to the screen before its own turn (the mouse aimed at its middle). */
	private static void one(GuiGraphicsExtractor graphics, Figure figure, ItemStack weapon, int cx, int cy, int w, int h, int size) {
		WithinFigure.begin(figure, weapon, HumanoidArm.RIGHT);
		try {
			InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, cx - w, cy - h / 2, cx + w, cy + h / 2, size, 0.0625F, cx, cy, figure);
		} finally {
			WithinFigure.end();
		}
	}
}
