package com.jaymospowers.client;

import com.jaymospowers.client.power.zfighter.ZFighterScouterModesClient;
import com.jaymospowers.core.Emotes;
import com.jaymospowers.core.Sitting;
import com.jaymospowers.power.zfighter.ZFighterScouter;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.Function;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The ] wheel (Andy, 2026-12-01: "] should give you a wheel, for now it can have two sides, the heritage ability, and
 * emotes, for sitting and a wave"). Hold ] to open it, point the mouse at a slot and let go (or click); a tap of ] does
 * whatever was picked last ({@link #tap}). Round the ring from the left: the heritage ability (Jaymo's Kingdoms' heritage
 * key, shared as {@link #HERITAGE_NAME} and {@link #HERITAGE_CAST}); your horse's orders (Kingdoms' horse wheel, shared as
 * {@link #HORSE_KNOWN} and {@link #HORSE_OPEN}: it took the old horse whistle key's place, Andy 2026-12-03, "freeing that
 * bind"); then sit ({@link Sitting}) and the emotes: wave, taunt, clap, whistle, snap, shush, cheer, bow, laugh, bird call
 * and stomp ({@link Emotes}; the taunt is {@code combat.Taunt}); and Expressions (Andy's picks E1 and E2,
 * {@link ExpressionWheelScreen}: "they should go to where the emotes are on ]"). It doesn't pause, and the world stays in
 * view. With Clap (or Snap, or Stomp) picked, each tap of ] does it again, so mashing it claps. With an expression picked, a
 * tap of ] starts building it again and the next tap lets it go ({@link ExpressionBuild}).
 */
final class ActionWheelScreen extends Screen {
	/** Jaymo's Kingdoms' share: the player's heritage ability's name (null: no heritage), and what pressing it does. */
	static final String HERITAGE_NAME = "jaymoskingdoms:heritage_wheel_name", HERITAGE_CAST = "jaymoskingdoms:heritage_wheel_cast";
	/** Kingdoms' share: whether the player has a horse that knows them (a {@code Predicate<Player>}), and opening its wheel (a {@code Runnable}). */
	static final String HORSE_KNOWN = "jaymoskingdoms:horse_wheel_known", HORSE_OPEN = "jaymoskingdoms:horse_wheel_open";
	/** The slots, by the number kept for a tap (so old picks still mean the same). */
	private static final int HERITAGE = 0, SIT = 1, WAVE = 2, TAUNT = 3, CLAP = 4, WHISTLE = 5, HORSE = 6, SNAP = 7, SHUSH = 8, CHEER = 9, BOW = 10,
		LAUGH = 11, BIRD_CALL = 12, STOMP = 13, EXPRESSIONS = 14, SCOUTER = 15;
	private static final String[] IDS = {"heritage", "sit", "wave", "taunt", "clap", "whistle", "horse", "snap", "shush", "cheer", "bow", "laugh",
		"bird_call", "stomp", "expressions", "scouter"};
	/** The slots round the ring, clockwise from the left (the heritage ability). */
	private static final int[] RING = {HERITAGE, SCOUTER, HORSE, SIT, WAVE, TAUNT, CLAP, WHISTLE, SNAP, SHUSH, CHEER, BOW, EXPRESSIONS, LAUGH, BIRD_CALL, STOMP};
	/** Where each slot sits on the ring (degrees, clockwise from the right), by slot number. */
	private static final double[] AT = new double[IDS.length];

	static {
		for (int i = 0; i < RING.length; i++) {
			AT[RING[i]] = 180.0 + i * 360.0 / RING.length;
		}
	}

	private static final int RADIUS = 86;
	private static final int TILE = 26;
	private static final int DEAD_ZONE = 24;
	private static final int ACCENT = 0xFFD8A040;
	private static final int INFO_W = 220;
	private static final int INFO_H = 30;

	/**
	 * (Andy: "it should remember what you selected last, then a quick tap would activate it") The last slot picked, which a
	 * tap of ] uses; Sit until anything else is picked. Kept in {@code config/jaymospowers/action_wheel.txt}.
	 */
	private static int last = -1;

	private final KeyMapping key;
	private int selected = -1;
	private boolean chosen;

	private ActionWheelScreen(KeyMapping key) {
		super(Component.translatable("screen.jaymospowers.action_wheel"));
		this.key = key;
	}

	static void open(KeyMapping key) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.gui.screen() == null && minecraft.player != null) {
			minecraft.gui.setScreen(new ActionWheelScreen(key));
		}
	}

	/** The player's heritage ability's name, from Jaymo's Kingdoms; null without one (or without Kingdoms). */
	@SuppressWarnings("unchecked")
	private static @Nullable Component heritage(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(HERITAGE_NAME);
		return shared instanceof Function<?, ?> f ? ((Function<Player, Component>)f).apply(player) : null;
	}

	/** Whether the player has a horse that knows them, from Jaymo's Kingdoms (false without it). */
	@SuppressWarnings("unchecked")
	private static boolean horse(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(HORSE_KNOWN);
		return shared instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Player>)p).test(player);
	}

	private static Item icon(int slot) {
		return switch (slot) {
			case HERITAGE -> Items.BLAZE_POWDER;
			case SIT -> Items.OAK_STAIRS;
			case TAUNT -> Items.GOAT_HORN;
			case CLAP -> Items.NOTE_BLOCK;
			case WHISTLE -> Items.BELL;
			case HORSE -> Items.SADDLE;
			case SNAP -> Items.STRING;
			case SHUSH -> Items.FEATHER;
			case CHEER -> Items.FIREWORK_ROCKET;
			case BOW -> Items.GOLDEN_HELMET;
			case LAUGH -> Items.SLIME_BALL;
			case BIRD_CALL -> Items.EGG;
			case STOMP -> Items.LEATHER_BOOTS;
			case EXPRESSIONS -> Items.CARVED_PUMPKIN;
			case SCOUTER -> ZFighterScouter.SCOUTER_EYEPIECE != null ? ZFighterScouter.SCOUTER_EYEPIECE : Items.SPYGLASS;
			default -> Items.OAK_STAIRS;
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
		// let go of ]: take what's picked (polled, in case the release went elsewhere)
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(key);
		if (bound.getType() == InputConstants.Type.KEYBOARD && !InputConstants.isKeyDown(bound.getValue())) {
			choose();
		}
		LocalPlayer player = minecraft.player;
		if (player == null || !player.isAlive()) {
			onClose();
		}
	}

	@Override
	public boolean keyReleased(final KeyEvent event) {
		if (key.matches(event)) {
			choose();
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		choose();
		return true;
	}

	private void choose() {
		if (chosen) {
			return;
		}
		chosen = true;
		int slot = selected;
		onClose();
		LocalPlayer player = minecraft.player;
		if (player == null || slot < 0) {
			return;
		}
		if (slot != last()) {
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
		if (last() == SCOUTER) {
			ZFighterScouterModesClient.toggleLast(player);
			return;
		}
		use(player, last());
	}

	private static void use(Player player, int slot) {
		switch (slot) {
			case HERITAGE -> {
				if (heritage(player) != null && FabricLoader.getInstance().getObjectShare().get(HERITAGE_CAST) instanceof Runnable cast) {
					cast.run();
				}
			}
			case WAVE -> ClientPlayNetworking.send(new Emotes.Play(Emotes.WAVE));
			case TAUNT -> ClientPlayNetworking.send(new Emotes.Play(Emotes.TAUNT));
			case CLAP -> ClientPlayNetworking.send(new Emotes.Play(Emotes.CLAP));
			case WHISTLE -> ClientPlayNetworking.send(new Emotes.Play(Emotes.WHISTLE));
			case HORSE -> {
				if (horse(player) && FabricLoader.getInstance().getObjectShare().get(HORSE_OPEN) instanceof Runnable open) {
					// (on the next tick: this screen is still closing)
					Minecraft.getInstance().schedule(open);
				}
			}
			case SNAP -> ClientPlayNetworking.send(new Emotes.Play(Emotes.SNAP));
			case SHUSH -> ClientPlayNetworking.send(new Emotes.Play(Emotes.SHUSH));
			case CHEER -> ClientPlayNetworking.send(new Emotes.Play(Emotes.CHEER));
			case BOW -> ClientPlayNetworking.send(new Emotes.Play(Emotes.BOW));
			case LAUGH -> ClientPlayNetworking.send(new Emotes.Play(Emotes.LAUGH));
			case BIRD_CALL -> ClientPlayNetworking.send(new Emotes.Play(Emotes.BIRD_CALL));
			case STOMP -> ClientPlayNetworking.send(new Emotes.Play(Emotes.STOMP));
			// (on the next tick: this screen is still closing)
			case EXPRESSIONS -> Minecraft.getInstance().schedule(ExpressionWheelScreen::open);
			case SCOUTER -> {
				if (ZFighterScouter.wearing(player)) {
					Minecraft.getInstance().schedule(ScouterModeWheelScreen::open);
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
		try {
			java.nio.file.Path file = file();
			java.nio.file.Files.createDirectories(file.getParent());
			java.nio.file.Files.writeString(file, Integer.toString(last));
		} catch (Exception e) {
			// (not kept past this session)
		}
	}

	private static java.nio.file.Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("action_wheel.txt");
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		Component heritage = heritage(player);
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
				0.15F, 1.6F + selected * 0.04F, false);
		}

		int outer = RADIUS + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, RADIUS, TILE);
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, RADIUS, TILE, Math.atan2(dy, dx), ACCENT);
		}
		for (int i = 0; i < AT.length; i++) {
			double t = Math.toRadians(AT[i]);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean picked = i == selected;
			boolean off = i == HERITAGE && heritage == null || i == HORSE && !horse(player) || i == SCOUTER && !ZFighterScouter.wearing(player);
			boolean on = i == last();
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, picked ? ACCENT : off ? 0x30FFFFFF : on ? 0xA0D8A040 : 0x60FFFFFF);
			graphics.item(new ItemStack(icon(i)), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (on) {
				// a lit strip under what a tap of ] does
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, ACCENT);
			}
		}

		// the middle: the pick's name; under the ring, what it does
		Component name = selected < 0 ? title
			: selected == HERITAGE && heritage != null ? heritage : Component.translatable("screen.jaymospowers.action_wheel." + IDS[selected]);
		if (selected >= 0) {
			UiStyle.lineCentred(graphics, font, name, cx, cy - 4, 2 * DEAD_ZONE + 20, UiStyle.TEXT);
		}
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, ACCENT);
		UiStyle.line(graphics, font, name, ix + 8, iy + 6, INFO_W - 16, ACCENT);
		String desc = selected < 0 ? "hint" : selected == HERITAGE && heritage == null ? "heritage.none"
			: selected == HORSE && !horse(player) ? "horse.none"
			: selected == SCOUTER && !ZFighterScouter.wearing(player) ? "scouter.none" : IDS[selected] + ".desc";
		UiStyle.line(graphics, font, Component.translatable("screen.jaymospowers.action_wheel." + desc), ix + 8, iy + 17, INFO_W - 16, UiStyle.DIM);
	}
}
