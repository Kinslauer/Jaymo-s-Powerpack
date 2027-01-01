package com.jaymoskitchen.pw.client;

import com.jaymoskitchen.client.hud.HudStyle;
import com.jaymoskitchen.pw.client.combat.CombatModeClient;
import com.jaymoskitchen.pw.combat.StringPicks;
import com.jaymoskitchen.pw.core.Emotes;
import com.jaymoskitchen.pw.core.Powers;
import com.jaymoskitchen.pw.core.Sitting;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The ] wheel, brought over from Jaymo's Powers for Vanilla+ (Andy's picks u2 and u3: "the ] wheel gets gestures and
 * lie-down, plus the combat entries (combat mode, grip, string); the rest is left out", "same key and look as Powers").
 * Hold ] to open it, point the mouse and let go (or click); a tap of ] does whatever was picked last ({@link #tap}). It
 * doesn't pause, and the world stays in view.
 *
 * <p>The first ring is two slices: Skills (combat mode, grip, string) and Gestures (sit, lie down, the emotes,
 * expressions). A click, or letting go of ] over one, opens its own ring in its place; right click or Backspace goes back.
 * Powers' heritage, class, horse, dog, Darkvision, scouter, draughts and Powers ring are left out: Vanilla+ has none of them.
 *
 * <p>The look follows the texture look ({@link UiStyle#GREY}): vanilla grey on the vanilla look (charcoal with white words
 * on the dark UI, {@link UiStyle#NIGHT}), the dark wheel on the Reason look. All pop open with a staggered spring, lift what's pointed at, pull the pointer onto it, and answer a pick
 * with a short hitstop and a ripple; the Reason look adds the light: glow, gradient rims, a lit slice.
 */
final class ActionWheelScreen extends Screen implements WheelMode.Wheel {
	/** The slots, by the number kept for a tap. */
	private static final int SIT = 0, WAVE = 1, TAUNT = 2, CLAP = 3, WHISTLE = 4, SNAP = 5, SHUSH = 6, CHEER = 7, BOW = 8, LAUGH = 9,
		BIRD_CALL = 10, STOMP = 11, EXPRESSIONS = 12, COMBAT = 13, GRIP = 14, WEAPON_STRING = 15, LIE_DOWN = 16,
		SHADOWBOX = 17, STANCE_VIEW = 18, CLIMB_VIEW = 19, RUN_FOV = 20, EXEC_VIEW = 21, GORE_VIEW = 22,
		// (Andy, 2026-12-12: "there should be a gesture to tie your hair up like this villager did")
		TIE_HAIR = 23,
		// (Andy, 2026-12-12: "a new stance skill on the wheel that you save strings to... in the ] menu allows for it to swap
		// mid fight") saved strings, worn and swapped from a small wheel of their own (client.combat.StanceWheelScreen)
		STANCES = 24,
		// (Andy's pick, 2026-12-18) a blade stuck in you out, shown only while one is (armory.Lodged)
		PULL_OUT = 25;
	private static final String[] IDS = {"sit", "wave", "taunt", "clap", "whistle", "snap", "shush", "cheer", "bow", "laugh",
		"bird_call", "stomp", "expressions", "combat", "grip", "weapon_string", "lie_down", "shadowbox", "stance_view",
		"climb_view", "run_fov", "exec_camera", "gore", "tie_hair", "stances", "pull_out"};

	/** The two slices, clockwise from the top. */
	private static final int SKILLS = 0, GESTURES = 1;
	private static final String[] SECTION_IDS = {"skills", "gestures"};
	/** The slices' colours: gold and green. */
	private static final int[] ACCENT = {0xFFD8A040, 0xFF7CC46A};
	/**
	 * Kitchen's UI looks have no dark grey of their own (Powers' dark UI): the light grey on the vanilla look ({@link UiStyle#GREY}),
	 * the dark wheel otherwise.
	 */
	private static final boolean NIGHT = false, LIGHT = UiStyle.GREY;
	/** The pointer's dots without the light effects: vanilla's label grey on the light grey, near-white on the dark UI. */
	private static final int POINTER = NIGHT ? 0xFFE0E0E0 : 0xFF404040;
	/** Every slot of a slice, clockwise from the top, before what the player can't use is left out. */
	private static final int[][] SECTION_SLOTS = {
		{COMBAT, GRIP, WEAPON_STRING, STANCES, PULL_OUT, STANCE_VIEW, CLIMB_VIEW, RUN_FOV, EXEC_VIEW, GORE_VIEW},
		{SIT, LIE_DOWN, SHADOWBOX, WAVE, TAUNT, CLAP, WHISTLE, SNAP, SHUSH, CHEER, BOW, LAUGH, BIRD_CALL, STOMP, TIE_HAIR, EXPRESSIONS}};

	/** The first ring's radius; a ring of slots' radius for many slots and for few ({@link #FEW} or less). */
	private static final int MAIN_RADIUS = 80, RADIUS = 86, SMALL_RADIUS = 62, FEW = 8;
	private static final int TILE = 26;
	private static final int DEAD_ZONE = 24;
	private static final int INFO_W = 240;
	/** How long a ring takes to spring open, the stagger between its tiles, and a pick's hitstop and ripple (ms). */
	private static final long OPEN_MS = 220L, STAGGER_MS = 18L, HITSTOP_MS = 45L, PICK_MS = 120L, REVEAL_MS = 150L;
	/** The first ring (-1), or a slice's ring ({@link #SKILLS}, {@link #GESTURES}). */
	private static final int MAIN = -1;

	/**
	 * (Andy: "it should remember what you selected last, then a quick tap would activate it") The last slot picked, which a
	 * tap of ] uses; Sit until anything else is picked. Kept in {@code config/jaymoskitchen/action_wheel.txt}.
	 */
	private static int last = -1;
	private final KeyMapping key;
	/** {@link #MAIN} or a slice. */
	private int view;
	/** When the current ring started opening (ms). */
	private long openedAt;
	/** The slot (or slice, on the first ring) under the pointer, -1 for none, and since when. */
	private int selected = -1;
	private long selectedAt;
	/** The slot picked, and when: the hitstop and ripple play out before the wheel closes and it's used. */
	private int picked = -1;
	private long pickedAt;
	/** ] let go: from then on a click picks. */
	private boolean released;
	private boolean done;
	/** The pointer's angle as drawn (radians): it slides onto the slot pointed at (a magnetic pointer). */
	private double pointer = Double.NaN;
	/** Each slice's light on the first ring (0 to 1), eased toward lit while pointed at. */
	private final float[] lit = new float[ACCENT.length];

	private ActionWheelScreen(KeyMapping key) {
		super(Component.translatable("screen.jaymoskitchen.action_wheel"));
		this.key = key;
		view = MAIN;
		openedAt = Util.getMillis();
	}

	static void open(KeyMapping key) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && minecraft.player != null) {
			minecraft.gui.setScreen(new ActionWheelScreen(key));
		}
	}

	/** Whether the player can use this slot now (Andy, 2026-12-08: what can't be used is hidden, not greyed out). */
	private static boolean usable(Player player, int slot) {
		return switch (slot) {
			case WEAPON_STRING, STANCES -> StringPicks.canPick(player);
			case PULL_OUT -> !com.jaymoskitchen.pw.armory.Lodged.stuck(player).isEmpty();
			default -> true;
		};
	}

	/** A ring's slots the player can use now, clockwise from the top. */
	private static List<Integer> slots(Player player, int ring) {
		List<Integer> list = new ArrayList<>();
		for (int slot : SECTION_SLOTS[ring]) {
			if (usable(player, slot)) {
				list.add(slot);
			}
		}
		return list;
	}

	/** The first ring's slices with anything in them, clockwise from the top (Gestures always has). */
	private static List<Integer> sections(Player player) {
		List<Integer> list = new ArrayList<>();
		for (int s = 0; s < SECTION_SLOTS.length; s++) {
			if (s == GESTURES || !slots(player, s).isEmpty()) {
				list.add(s);
			}
		}
		return list;
	}

	private Component slotName(Player player, int slot) {
		// (Andy, 2026-12-13: "While your hair is tied, the option should say untie, and vice versa")
		return Component.translatable("screen.jaymoskitchen.action_wheel." + (slot == TIE_HAIR && Emotes.hairTied(player) ? "untie_hair" : IDS[slot]));
	}

	private Component slotText(Player player, int slot) {
		String desc = slot == COMBAT && CombatModeClient.active() ? "combat.on"
			: slot == GRIP && com.jaymoskitchen.pw.combat.Grip.swapped(player) ? "grip.on"
			: slot == STANCE_VIEW && !ViewToggles.stance() ? "stance_view.off"
			: slot == CLIMB_VIEW && !ViewToggles.climb() ? "climb_view.off"
			: slot == RUN_FOV && ViewToggles.runFov() ? "run_fov.on"
			: slot == EXEC_VIEW && !ViewToggles.execCamera() ? "exec_camera.off"
			: slot == GORE_VIEW && !ViewToggles.gore() ? "gore.off"
			: slot == TIE_HAIR && Emotes.hairTied(player) ? "untie_hair.desc" : IDS[slot] + ".desc";
		return Component.translatable("screen.jaymoskitchen.action_wheel." + desc);
	}

	private static Item icon(int slot) {
		return switch (slot) {
			case COMBAT -> Items.IRON_SWORD;
			case GRIP -> Items.IRON_AXE;
			case PULL_OUT -> Items.ARROW;
			case WEAPON_STRING -> Items.WRITABLE_BOOK;
			case STANCES -> Items.ARMOR_STAND;
			case SIT -> Items.OAK_STAIRS;
			case LIE_DOWN -> Items.CAMPFIRE;
			case SHADOWBOX -> Items.TARGET;
			case STANCE_VIEW -> Items.SHIELD;
			case CLIMB_VIEW -> Items.LADDER;
			case RUN_FOV -> Items.SPYGLASS;
			case EXEC_VIEW -> Items.PAINTING;
			case GORE_VIEW -> Items.BONE;
			case TAUNT -> Items.GOAT_HORN;
			case CLAP -> Items.NOTE_BLOCK;
			case WHISTLE -> Items.BELL;
			case SNAP -> Items.STRING;
			case SHUSH -> Items.FEATHER;
			case CHEER -> Items.FIREWORK_ROCKET;
			case BOW -> Items.GOLDEN_HELMET;
			case LAUGH -> Items.SLIME_BALL;
			case BIRD_CALL -> Items.EGG;
			case STOMP -> Items.LEATHER_BOOTS;
			case TIE_HAIR -> Items.LEAD;
			case EXPRESSIONS -> Items.CARVED_PUMPKIN;
			default -> Items.OAK_STAIRS;
		};
	}

	/** What a slot shows. */
	private static ItemStack stack(Player player, int slot) {
		return new ItemStack(icon(slot));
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
	public InputConstants.@org.jspecify.annotations.Nullable Key wheelKey() {
		return released ? null : KeyMappingHelper.getBoundKeyOf(key);
	}

	@Override
	public void tick() {
		// let go of ]: open what's pointed at, or take it (polled, in case the release went elsewhere)
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(key);
		if (!released && WheelMode.letGo(bound)) {
			letGo();
		}
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive()) {
			onClose();
		} else if (picked >= 0 && Util.getMillis() - pickedAt >= PICK_MS) {
			finish();
		}
	}

	private void letGo() {
		released = true;
		// (Andy, 2026-12-09: letting go of ] over a slice still opens it, like a click)
		if (view == MAIN && selected >= 0) {
			enter(selected);
		} else if (view != MAIN && selected >= 0) {
			pick(selected);
		} else if (picked < 0) {
			onClose();
		}
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (event.key() == InputConstants.KEY_BACKSPACE) {
			back();
			return true;
		}
		if (key.matches(event)) {
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(final KeyEvent event) {
		if (key.matches(event) && !released) {
			letGo();
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			back();
		} else if (view == MAIN && selected >= 0) {
			enter(selected);
		} else if (view != MAIN && selected >= 0) {
			pick(selected);
		}
		return true;
	}

	/** Right click or Backspace: a ring goes back to the first ring; the first ring closes. */
	private void back() {
		if (picked >= 0) {
			return;
		}
		if (view == MAIN) {
			onClose();
		} else {
			enter(MAIN);
		}
	}

	/** Opens a ring (a slice's, or the first ring again), springing in. */
	private void enter(int ring) {
		view = ring;
		openedAt = Util.getMillis();
		selected = -1;
		pointer = Double.NaN;
		LocalPlayer player = minecraft.player;
		if (player != null) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.2F, ring == MAIN ? 1.0F : 1.3F, false);
		}
	}

	/** A slot is picked: the hitstop and ripple play, then the wheel closes and it's used ({@link #finish}). */
	private void pick(int slot) {
		if (picked >= 0 || done) {
			return;
		}
		picked = slot;
		pickedAt = Util.getMillis();
		LocalPlayer player = minecraft.player;
		if (player != null) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.3F, 0.85F, false);
		}
	}

	private void finish() {
		if (done) {
			return;
		}
		done = true;
		int slot = picked;
		onClose();
		LocalPlayer player = minecraft.player;
		if (player == null || slot < 0) {
			return;
		}
		// (the view switches aren't a tap's repeat: a tap of ] flipping your view back would only confuse)
		if (slot != last() && slot != STANCE_VIEW && slot != CLIMB_VIEW && slot != RUN_FOV && slot != EXEC_VIEW && slot != GORE_VIEW) {
			last = slot;
			save();
		}
		use(player, slot);
	}

	/** A tap of ]: whatever was picked last on the wheel (Sit at first); with an expression being built, lets it go. */
	static void tap(Player player) {
		if (ExpressionBuild.building()) {
			ExpressionBuild.letGo();
			return;
		}
		if (last() == EXPRESSIONS) {
			// (the expression picked last, built again: the next tap lets it go)
			ExpressionBuild.start(player, ExpressionWheelScreen.last(), false);
			return;
		}
		if (last() == STANCES) {
			// (mid fight) the next saved stance, without the wheel
			if (StringPicks.canPick(player)) {
				com.jaymoskitchen.pw.client.combat.StanceWheelScreen.next(player);
			}
			return;
		}
		use(player, last());
	}

	private static void use(Player player, int slot) {
		switch (slot) {
			// combat mode on and off (CombatModeClient; the grave key does it too)
			case COMBAT -> CombatModeClient.toggle();
			// the other grip: two hands on a one-hander, one on a great weapon (combat.Grip)
			case GRIP -> ClientPlayNetworking.send(new com.jaymoskitchen.pw.combat.Grip.Switch());
			// the last blade stuck in you out: it hurts, but ends what it was doing to you (armory.Lodged)
			case PULL_OUT -> ClientPlayNetworking.send(new com.jaymoskitchen.pw.armory.Lodged.PullOwn());
			// the Strings screen: pick the blows of every string (combat.StringPicks)
			case WEAPON_STRING -> {
				if (player instanceof LocalPlayer local && StringPicks.canPick(local)) {
					// (on the next tick: this screen is still closing)
					Minecraft.getInstance().schedule(() -> com.jaymoskitchen.pw.client.combat.StringsScreen.open(local));
				}
			}
			// lie down on the floor where you stand: asleep at night, resting by day (rest.LieDown)
			case LIE_DOWN -> com.jaymoskitchen.client.rest.CuddleClient.lieDown();
			// throw combos at nothing, only for the look, until you move or Sneak (core.Meditate; the I key held does it too)
			case SHADOWBOX -> ClientPlayNetworking.send(new com.jaymoskitchen.pw.core.Meditate.Shadow(com.jaymoskitchen.pw.core.Meditate.Shadow.TOGGLE));
			// the first-person view switches (Andy: "a toggle for the first person view", both of them; ViewToggles)
			case STANCE_VIEW -> player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.view.stance."
				+ (ViewToggles.toggleStance() ? "on" : "off")));
			case CLIMB_VIEW -> player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.view.climb."
				+ (ViewToggles.toggleClimb() ? "on" : "off")));
			// super sprint's widening of the view (Jamuu didn't like it: off till switched on; FastRunFovMixin)
			case RUN_FOV -> player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.view.run_fov."
				+ (ViewToggles.toggleRunFov() ? "on" : "off")));
			// the execution camera's cuts round your execution (finisher.ExecutionCamera): on till switched off
			case EXEC_VIEW -> player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.view.exec_camera."
				+ (ViewToggles.toggleExecCamera() ? "on" : "off")));
			// gore and blood (Andy, Vanilla+: an Off switch in the Kitchen itself; ViewToggles#gore): on till switched off
			case GORE_VIEW -> player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.view.gore."
				+ (ViewToggles.toggleGore() ? "on" : "off")));
			case WAVE -> ClientPlayNetworking.send(new Emotes.Play(Emotes.WAVE));
			case TAUNT -> ClientPlayNetworking.send(new Emotes.Play(Emotes.TAUNT));
			case CLAP -> ClientPlayNetworking.send(new Emotes.Play(Emotes.CLAP));
			case WHISTLE -> ClientPlayNetworking.send(new Emotes.Play(Emotes.WHISTLE));
			case SNAP -> ClientPlayNetworking.send(new Emotes.Play(Emotes.SNAP));
			case SHUSH -> ClientPlayNetworking.send(new Emotes.Play(Emotes.SHUSH));
			case CHEER -> ClientPlayNetworking.send(new Emotes.Play(Emotes.CHEER));
			case BOW -> ClientPlayNetworking.send(new Emotes.Play(Emotes.BOW));
			case LAUGH -> ClientPlayNetworking.send(new Emotes.Play(Emotes.LAUGH));
			case BIRD_CALL -> ClientPlayNetworking.send(new Emotes.Play(Emotes.BIRD_CALL));
			case STOMP -> ClientPlayNetworking.send(new Emotes.Play(Emotes.STOMP));
			case TIE_HAIR -> ClientPlayNetworking.send(new Emotes.Play(Emotes.hairTied(player) ? Emotes.UNTIE_HAIR : Emotes.TIE_HAIR));
			// (on the next tick: this screen is still closing)
			case EXPRESSIONS -> Minecraft.getInstance().schedule(ExpressionWheelScreen::open);
			case STANCES -> {
				if (StringPicks.canPick(player)) {
					Minecraft.getInstance().schedule(com.jaymoskitchen.pw.client.combat.StanceWheelScreen::open);
				}
			}
			default -> ClientPlayNetworking.send(new Sitting.Key());
		}
	}

	private static int last() {
		if (last < 0) {
			last = SIT;
			try {
				java.nio.file.Path file = file();
				if (java.nio.file.Files.exists(file)) {
					int read = Integer.parseInt(java.nio.file.Files.readString(file).trim());
					if (read >= 0 && read < IDS.length) {
						last = read;
					}
				}
			} catch (Exception e) {
				// (unreadable: Sit)
			}
		}
		return last;
	}

	private static void save() {
		write(file(), last);
	}

	private static void write(java.nio.file.Path file, int value) {
		try {
			java.nio.file.Files.createDirectories(file.getParent());
			java.nio.file.Files.writeString(file, Integer.toString(value));
		} catch (Exception e) {
			// (not kept past this session)
		}
	}

	private static java.nio.file.Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymoskitchen").resolve("action_wheel.txt");
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		if (picked >= 0 && Util.getMillis() - pickedAt >= PICK_MS) {
			finish();
			return;
		}
		if (view == MAIN) {
			renderMain(graphics, player, mouseX, mouseY);
			return;
		}
		List<Integer> slots = slots(player, view);
		if (slots.isEmpty()) {
			// (what was in this ring can't be used any more)
			enter(MAIN);
			renderMain(graphics, player, mouseX, mouseY);
			return;
		}
		renderRing(graphics, player, slots, mouseX, mouseY);
	}

	/** Text on the wheel itself: light on the dark wheels; on the light grey one, vanilla's label grey (or a darkened accent). */
	private static int ink(int color) {
		return LIGHT ? color == UiStyle.TEXT ? 0xFF404040 : UiStyle.mix(color, 0xFF000000, 0.45F) : color;
	}

	/** The wheel's disc, springing open: a soft shadow under it, the fill, and on the vanilla look a bevelled edge. */
	private void disc(GuiGraphicsExtractor graphics, int cx, int cy, int radius, float open) {
		int r = Math.round(radius * (0.86F + 0.14F * UiStyle.spring(open)));
		UiStyle.shadowDisc(graphics, cx, cy, r, open);
		if (UiStyle.GREY) {
			// (on the dark UI, the window's charcoal inside vanilla's black rim)
			UiStyle.disc(graphics, cx, cy, r + 1, UiStyle.fade(NIGHT ? 0xFF000000 : 0xFF373737, open));
			UiStyle.disc(graphics, cx, cy, r, UiStyle.fade(NIGHT ? 0xE82C2C2C : 0xE8C6C6C6, open));
		} else {
			UiStyle.disc(graphics, cx, cy, r, UiStyle.fade(UiStyle.WHEEL_DISC, open));
		}
	}

	/** The pointer's drawn angle eased toward {@code target} (radians), along the short way round: it's pulled onto the pick. */
	private double magnet(double target, double mouse) {
		double want = Double.isNaN(target) ? mouse : target + Math.IEEEremainder(mouse - target, Math.PI * 2.0) * 0.25;
		if (Double.isNaN(pointer)) {
			pointer = want;
		} else {
			pointer += Math.IEEEremainder(want - pointer, Math.PI * 2.0) * 0.35;
		}
		return pointer;
	}

	private void select(LocalPlayer player, int now, int index) {
		if (now != selected) {
			selected = now;
			selectedAt = Util.getMillis();
			if (now >= 0) {
				player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
					0.12F, 1.6F + index * 0.04F, false);
			}
		}
	}

	/** The first ring: the slices, a slice lit and lifted while pointed at. */
	private void renderMain(GuiGraphicsExtractor graphics, LocalPlayer player, int mouseX, int mouseY) {
		List<Integer> sections = sections(player);
		int n = sections.size();
		double slice = Math.PI * 2.0 / n;
		int cx = width / 2, cy = height / 2, dx = mouseX - cx, dy = mouseY - cy;
		double dist = Math.sqrt(dx * dx + dy * dy), angle = Math.atan2(dy, dx);
		int index = -1;
		if (picked < 0 && dist >= DEAD_ZONE) {
			index = Math.floorMod((int)Math.round((angle + Math.PI / 2.0) / slice), n);
		}
		select(player, index < 0 ? -1 : sections.get(index), Math.max(0, index));

		float open = UiStyle.progress(openedAt, 0L, OPEN_MS);
		int r = Math.round(MAIN_RADIUS * (0.86F + 0.14F * UiStyle.spring(open)));
		disc(graphics, cx, cy, MAIN_RADIUS, open);
		// each slice's light eases in and out
		for (int i = 0; i < n; i++) {
			int s = sections.get(i);
			lit[s] += ((s == selected ? 1.0F : 0.0F) - lit[s]) * 0.3F;
			if (lit[s] > 0.02F) {
				int fill = UiStyle.lit() ? UiStyle.fade(ACCENT[s], 0.32F * lit[s]) : UiStyle.fade(0xFFFFFFFF, (NIGHT ? 0.2F : 0.45F) * lit[s]);
				wedge(graphics, cx, cy, DEAD_ZONE, r, -Math.PI / 2.0 + i * slice, slice, fill);
				if (UiStyle.lit()) {
					// a gradient rim along the lit slice's edge
					arc(graphics, cx, cy, r - 1, -Math.PI / 2.0 + i * slice, slice, UiStyle.fade(ACCENT[s], lit[s]));
					arc(graphics, cx, cy, r - 2, -Math.PI / 2.0 + i * slice, slice, UiStyle.fade(ACCENT[s], 0.45F * lit[s]));
				}
			}
		}
		// the dividers, down the middle like Andy's sketch
		if (n > 1) {
			int line = LIGHT ? UiStyle.fade(0xFF555555, open) : UiStyle.fade(0x70FFFFFF, open);
			for (int i = 0; i < n; i++) {
				double t = -Math.PI / 2.0 + (i + 0.5) * slice;
				for (int d = DEAD_ZONE + 2; d < r - 2; d += 2) {
					int x = cx + (int)Math.round(Math.cos(t) * d), y = cy + (int)Math.round(Math.sin(t) * d);
					graphics.fill(x, y, x + 1, y + 1, line);
				}
			}
		}
		ring(graphics, cx, cy, DEAD_ZONE, LIGHT ? 0x80555555 : 0x30FFFFFF);
		if (selected >= 0) {
			double target = -Math.PI / 2.0 + index * slice;
			UiStyle.wheelPointer(graphics, cx, cy, r - 8, TILE, magnet(target, angle), UiStyle.lit() ? ACCENT[selected] : POINTER);
		}
		// each slice's name, lifted outward while lit
		for (int i = 0; i < n; i++) {
			int s = sections.get(i);
			float pop = UiStyle.spring(UiStyle.progress(openedAt, i * STAGGER_MS * 2, OPEN_MS));
			double t = -Math.PI / 2.0 + i * slice;
			double d = r * 0.55 + 3.0 * lit[s];
			int lx = cx + (int)Math.round(Math.cos(t) * d), ly = cy + (int)Math.round(Math.sin(t) * d);
			graphics.pose().pushMatrix();
			graphics.pose().translate(lx, ly);
			graphics.pose().scale(Math.max(0.01F, pop * (1.0F + 0.1F * lit[s])));
			Component name = Component.translatable("screen.jaymoskitchen.action_wheel.section." + SECTION_IDS[s]);
			int color = ink(UiStyle.lit() ? UiStyle.mix(ACCENT[s], 0xFFFFFFFF, 0.3F * lit[s]) : ACCENT[s]);
			graphics.text(font, name, -font.width(name) / 2, -4, color, !LIGHT);
			graphics.pose().popMatrix();
		}
		int outer = r + 6;
		Component name = selected < 0 ? Component.translatable("screen.jaymoskitchen.action_wheel.main")
			: Component.translatable("screen.jaymoskitchen.action_wheel.section." + SECTION_IDS[selected]);
		Component text = selected < 0
			? Component.translatable("screen.jaymoskitchen.action_wheel.main.hint")
			: Component.translatable("screen.jaymoskitchen.action_wheel.section." + SECTION_IDS[selected] + ".desc");
		info(graphics, cx, cy + outer + 4, name, text, selected < 0 ? UiStyle.GOLD : ACCENT[selected]);
	}

	/** A ring of a slice's slots, springing open tile by tile. */
	private void renderRing(GuiGraphicsExtractor graphics, LocalPlayer player, List<Integer> slots, int mouseX, int mouseY) {
		int n = slots.size();
		int accent = ACCENT[view];
		int radius = n > FEW ? RADIUS : SMALL_RADIUS;
		double slice = Math.PI * 2.0 / n;
		int cx = width / 2, cy = height / 2, dx = mouseX - cx, dy = mouseY - cy;
		double angle = Math.atan2(dy, dx);
		int index = -1;
		if (picked < 0 && dx * dx + dy * dy >= DEAD_ZONE * DEAD_ZONE && !overHeader(mouseX, mouseY, cy - radius - TILE / 2 - 20)) {
			index = Math.floorMod((int)Math.round((angle + Math.PI / 2.0) / slice), n);
		}
		if (picked < 0) {
			select(player, index < 0 ? -1 : slots.get(index), Math.max(0, index));
		}
		long now = Util.getMillis();
		float open = UiStyle.progress(openedAt, 0L, OPEN_MS);
		int outer = radius + TILE / 2 + 6;
		disc(graphics, cx, cy, outer, open);
		ring(graphics, cx, cy, UiStyle.wheelInner(radius, TILE), LIGHT ? 0x80555555 : 0x30FFFFFF);
		int at = picked >= 0 ? slots.indexOf(picked) : slots.indexOf(selected);
		if (at >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, radius, TILE, magnet(-Math.PI / 2.0 + at * slice, angle), UiStyle.lit() ? accent : POINTER);
		}
		int marked = last();
		for (int i = 0; i < n; i++) {
			int slot = slots.get(i);
			float t = UiStyle.progress(openedAt, i * STAGGER_MS, OPEN_MS);
			float pop = UiStyle.spring(t);
			boolean over = slot == selected || slot == picked;
			float lift = over ? UiStyle.spring(UiStyle.progress(slot == picked ? pickedAt : selectedAt, 0L, 140L)) : 0.0F;
			double a = -Math.PI / 2.0 + i * slice;
			double d = radius * (0.55F + 0.45F * UiStyle.easeOut(t)) + 3.0 * lift;
			int tx = cx + (int)Math.round(Math.cos(a) * d), ty = cy + (int)Math.round(Math.sin(a) * d);
			float scale = pop * (1.0F + 0.12F * lift);
			boolean hitstop = slot == picked && now - pickedAt < HITSTOP_MS;
			if (hitstop) {
				scale = 1.22F;
			}
			graphics.pose().pushMatrix();
			graphics.pose().translate(tx, ty);
			graphics.pose().scale(Math.max(0.01F, scale));
			int x = -TILE / 2, y = -TILE / 2;
			if (over) {
				UiStyle.shadow(graphics, x, y, TILE, TILE, 0.9F);
				UiStyle.glow(graphics, x, y, TILE, TILE, accent, lift);
			}
			if (UiStyle.GREY) {
				graphics.fill(x, y, x + TILE, y + TILE, NIGHT ? over ? 0xFF505050 : 0xFF3C3C3C : over ? 0xFFA0A0A0 : 0xFF8B8B8B);
			} else {
				graphics.fill(x, y, x + TILE, y + TILE, 0xA0000000);
				graphics.fill(x, y, x + TILE, y + TILE, over ? 0x50FFFFFF : i % 2 == 0 ? 0x30FFFFFF : 0x18FFFFFF);
			}
			UiStyle.innerShadow(graphics, x, y, TILE, TILE);
			UiStyle.gradientRim(graphics, x, y, TILE, TILE, over ? accent : slot == marked ? UiStyle.fade(accent, 0.65F) : 0x70FFFFFF, over);
			graphics.item(stack(player, slot), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (slot == marked) {
				// a lit strip under what a tap of ] does
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, accent);
			}
			if (hitstop) {
				graphics.fill(x, y, x + TILE, y + TILE, 0x90FFFFFF);
			}
			graphics.pose().popMatrix();
			if (slot == picked && !hitstop) {
				UiStyle.ripple(graphics, tx, ty, TILE + 6, (now - pickedAt - HITSTOP_MS) / (float)(PICK_MS - HITSTOP_MS), UiStyle.lit() ? accent : 0xFFFFFFFF);
			}
		}
		// the ring's name above it and the way back beside it, on one line: a small screen has room for no more over the ring
		Component head = Component.translatable("screen.jaymoskitchen.action_wheel.section." + SECTION_IDS[view]);
		Component back = Component.translatable("screen.jaymoskitchen.action_wheel.back");
		int hy = cy - outer - 12;
		int headW = font.width(head) + 10 + font.width(back), hx = cx - headW / 2;
		// (over the world, not the wheel: a plate, and light with a shadow, on either look)
		HudStyle.plate(graphics, hx - 4, hy - 2, headW + 8, 11, HudStyle.alpha(HudStyle.PLATE_SOFT, open), 0);
		graphics.text(font, head, hx, hy, accent, true);
		graphics.text(font, back, hx + headW - font.width(back), hy, UiStyle.DIM, true);

		int shown = picked >= 0 ? picked : selected;
		if (shown >= 0) {
			UiStyle.lineCentred(graphics, font, slotName(player, shown), cx, cy - 4, 2 * DEAD_ZONE + 20, ink(UiStyle.TEXT));
		}
		Component name = shown < 0 ? head : slotName(player, shown);
		Component text = shown < 0 ? Component.translatable("screen.jaymoskitchen.action_wheel.hint") : slotText(player, shown);
		info(graphics, cx, cy + outer + 4, name, text, accent);
	}

	private boolean overHeader(int mouseX, int mouseY, int top) {
		return mouseY >= top - 2 && mouseY <= top + 20 && Math.abs(mouseX - width / 2) < 80;
	}

	/** The box under the wheel: the name (uncovered left to right) and all of what it does, as tall as it needs. */
	private void info(GuiGraphicsExtractor graphics, int cx, int top, Component name, Component text, int accent) {
		float t = UiStyle.progress(selectedAt, 0L, REVEAL_MS);
		int lines = font.split(text, INFO_W - 16).size();
		int room = Math.max(1, (height - 8 - top - 20) / UiStyle.LINE);
		int shown = Math.min(lines, room);
		int h = 20 + shown * UiStyle.LINE + 4;
		int ix = cx - INFO_W / 2, iy = Math.min(top, height - 4 - h);
		UiStyle.shadow(graphics, ix, iy, INFO_W, h, 0.8F);
		UiStyle.panel(graphics, ix, iy, INFO_W, h, accent);
		UiStyle.reveal(graphics, font, name, ix + 8, iy + 7, INFO_W - 16, t, accent);
		UiStyle.wrapped(graphics, font, text, ix + 8 + Math.round(4 * (1.0F - UiStyle.easeOut(t))), iy + 19, INFO_W - 16, shown, UiStyle.LINE,
			UiStyle.fade(UiStyle.DIM, 0.3F + 0.7F * UiStyle.easeOut(t)), false);
	}

	/** A thin dotted circle. */
	private static void ring(GuiGraphicsExtractor graphics, int cx, int cy, int radius, int color) {
		for (int k = 0; k < 120; k++) {
			double t = k * Math.PI * 2.0 / 120.0;
			int x = cx + (int)Math.round(Math.cos(t) * radius), y = cy + (int)Math.round(Math.sin(t) * radius);
			graphics.fill(x, y, x + 1, y + 1, color);
		}
	}

	/** An arc of a circle, centred on {@code mid} and {@code span} wide (radians). */
	private static void arc(GuiGraphicsExtractor graphics, int cx, int cy, int radius, double mid, double span, int color) {
		int steps = Math.max(8, (int)(radius * span * 1.5));
		for (int k = 0; k <= steps; k++) {
			double t = mid - span / 2.0 + span * k / steps;
			int x = cx + (int)Math.round(Math.cos(t) * radius), y = cy + (int)Math.round(Math.sin(t) * radius);
			graphics.fill(x, y, x + 1, y + 1, color);
		}
	}

	/** A slice of a ring (between radii {@code inner} and {@code outer}), centred on {@code mid}, {@code span} wide: row by row. */
	private static void wedge(GuiGraphicsExtractor graphics, int cx, int cy, int inner, int outer, double mid, double span, int color) {
		for (int y = -outer; y <= outer; y++) {
			int start = Integer.MIN_VALUE;
			for (int x = -outer; x <= outer + 1; x++) {
				int d2 = x * x + y * y;
				boolean in = x <= outer && d2 <= outer * outer && d2 >= inner * inner
					&& Math.abs(Math.IEEEremainder(Math.atan2(y, x) - mid, Math.PI * 2.0)) <= span / 2.0;
				if (in && start == Integer.MIN_VALUE) {
					start = x;
				} else if (!in && start != Integer.MIN_VALUE) {
					graphics.fill(cx + start, cy + y, cx + x, cy + y + 1, color);
					start = Integer.MIN_VALUE;
				}
			}
		}
	}
}
