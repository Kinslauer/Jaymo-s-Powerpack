package com.jaymospowers.client;

import com.jaymospowers.client.power.arsenal.ArsenalPlacesScreen;
import com.jaymospowers.client.power.zfighter.ZFighterScouterModesClient;
import com.jaymospowers.core.Emotes;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Sitting;
import com.jaymospowers.power.arsenal.ArsenalPlaces;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.arsenal.ArsenalSurface;
import com.jaymospowers.power.arsenal.ArsenalTravel;
import com.jaymospowers.power.zfighter.ZFighterScouter;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymospowers.client.compat.ComboClashClient;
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
 * whatever was picked last ({@link #tap}). Tab, mouse wheel, or clicking the headers above the ring switches between
 * Actions (heritage, combat mode, scouter, horse, sit, emotes, expressions) and Powers (power utility menus such as Arsenal's
 * Standing Portals / Places, Mark here, and Surface). It doesn't pause, and the world stays in view.
 */
final class ActionWheelScreen extends Screen {
	/** Jaymo's Kingdoms' share: the player's heritage ability's name (null: no heritage), and what pressing it does. */
	static final String HERITAGE_NAME = "jaymoskingdoms:heritage_wheel_name", HERITAGE_CAST = "jaymoskingdoms:heritage_wheel_cast";
	/** Kingdoms' share: whether the player has a horse that knows them (a {@code Predicate<Player>}), and opening its wheel (a {@code Runnable}). */
	static final String HORSE_KNOWN = "jaymoskingdoms:horse_wheel_known", HORSE_OPEN = "jaymoskingdoms:horse_wheel_open";
	/** Kingdoms' share: whether the player has a dog of theirs near (a {@code Predicate<Player>}), and opening its whistle wheel (a {@code Runnable}). */
	static final String DOG_KNOWN = "jaymoskingdoms:dog_wheel_known", DOG_OPEN = "jaymoskingdoms:dog_wheel_open";
	/** The slots, by the number kept for a tap (so old picks still mean the same). */
	private static final int HERITAGE = 0, SIT = 1, WAVE = 2, TAUNT = 3, CLAP = 4, WHISTLE = 5, HORSE = 6, SNAP = 7, SHUSH = 8, CHEER = 9, BOW = 10,
		LAUGH = 11, BIRD_CALL = 12, STOMP = 13, EXPRESSIONS = 14, SCOUTER = 15,
		ARSENAL_PLACES = 16, ARSENAL_MARK = 17, ARSENAL_SURFACE = 18, COMBAT = 19, GRIP = 20, WEAPON_STRING = 21, DOG = 22;
	private static final String[] IDS = {"heritage", "sit", "wave", "taunt", "clap", "whistle", "horse", "snap", "shush", "cheer", "bow", "laugh",
		"bird_call", "stomp", "expressions", "scouter", "arsenal_places", "arsenal_mark", "arsenal_surface",
		"combat", "grip", "weapon_string", "dog"};
	/** The Actions tab slots round the ring, clockwise from the left (the heritage ability). */
	private static final int[] RING = {HERITAGE, COMBAT, GRIP, WEAPON_STRING, SCOUTER, HORSE, DOG, SIT, WAVE, TAUNT, CLAP, WHISTLE, SNAP, SHUSH, CHEER, BOW, EXPRESSIONS, LAUGH, BIRD_CALL, STOMP};
	/** Where each Actions tab slot sits on the ring (degrees, clockwise from the right), by slot number. */
	private static final double[] AT = new double[IDS.length];

	static {
		for (int i = 0; i < RING.length; i++) {
			AT[RING[i]] = 180.0 + i * 360.0 / RING.length;
		}
	}

	private static final int TAB_ACTIONS = 0;
	private static final int TAB_POWERS = 1;
	private static final int TAB_GAP = 14;
	private static final int RADIUS = 86;
	private static final int POWERS_RADIUS = 62;
	private static final int TILE = 26;
	private static final int DEAD_ZONE = 24;
	private static final int ACCENT = 0xFFD8A040;
	private static final int POWERS_ACCENT = 0xFFB38CFF;
	private static final int INFO_W = 220;
	private static final int INFO_H = 30;

	/**
	 * (Andy: "it should remember what you selected last, then a quick tap would activate it") The last slot picked, which a
	 * tap of ] uses; Sit until anything else is picked. Kept in {@code config/jaymospowers/action_wheel.txt}.
	 */
	private static int last = -1;

	private final KeyMapping key;
	private int tab = TAB_ACTIONS;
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

	/** Whether the player has a dog of theirs near, from Jaymo's Kingdoms (false without it). */
	@SuppressWarnings("unchecked")
	private static boolean dog(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(DOG_KNOWN);
		return shared instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Player>)p).test(player);
	}

	/** Slots shown on the Powers tab for this player. */
	private static List<Integer> powerSlots(Player player) {
		List<Integer> list = new ArrayList<>();
		if (Powers.has(player, ArsenalPower.INSTANCE)) {
			list.add(ARSENAL_PLACES);
			list.add(ARSENAL_MARK);
			list.add(ARSENAL_SURFACE);
		}
		return list;
	}

	private static boolean powerSlotOff(Player player, int slot) {
		return switch (slot) {
			case ARSENAL_PLACES, ARSENAL_MARK -> !ArsenalPlaces.unlocked(player);
			case ARSENAL_SURFACE -> !ArsenalSurface.unlocked(player);
			default -> false;
		};
	}

	private static Item icon(int slot) {
		return switch (slot) {
			case HERITAGE -> Items.BLAZE_POWDER;
			case COMBAT -> Items.IRON_SWORD;
			case GRIP -> Items.IRON_AXE;
			case WEAPON_STRING -> Items.WRITABLE_BOOK;
			case SIT -> Items.OAK_STAIRS;
			case TAUNT -> Items.GOAT_HORN;
			case CLAP -> Items.NOTE_BLOCK;
			case WHISTLE -> Items.BELL;
			case HORSE -> Items.SADDLE;
			case DOG -> Items.BONE;
			case SNAP -> Items.STRING;
			case SHUSH -> Items.FEATHER;
			case CHEER -> Items.FIREWORK_ROCKET;
			case BOW -> Items.GOLDEN_HELMET;
			case LAUGH -> Items.SLIME_BALL;
			case BIRD_CALL -> Items.EGG;
			case STOMP -> Items.LEATHER_BOOTS;
			case EXPRESSIONS -> Items.CARVED_PUMPKIN;
			case SCOUTER -> ZFighterScouter.SCOUTER_EYEPIECE != null ? ZFighterScouter.SCOUTER_EYEPIECE : Items.SPYGLASS;
			case ARSENAL_PLACES -> Items.ENDER_EYE;
			case ARSENAL_MARK -> Items.LODESTONE;
			case ARSENAL_SURFACE -> Items.FEATHER;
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
	public boolean keyPressed(final KeyEvent event) {
		if (event.key() == InputConstants.KEY_TAB) {
			flip(1 - tab);
			return true;
		}
		return super.keyPressed(event);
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
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		flip(1 - tab);
		return true;
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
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
		int radius = tab == TAB_ACTIONS ? RADIUS : POWERS_RADIUS;
		int outer = radius + TILE / 2 + 6;
		int ty = cy - outer - 14;
		if (my < ty - 2 || my > ty + font.lineHeight + 2) {
			return -1;
		}
		Component actions = Component.translatable("screen.jaymospowers.action_wheel.tab.actions");
		Component powers = Component.translatable("screen.jaymospowers.action_wheel.tab.powers");
		int aw = font.width(actions);
		int pw = font.width(powers);
		int tx = cx - (aw + TAB_GAP + pw) / 2;
		if (mx >= tx - 3 && mx <= tx + aw + 3) {
			return TAB_ACTIONS;
		}
		int px = tx + aw + TAB_GAP;
		if (mx >= px - 3 && mx <= px + pw + 3) {
			return TAB_POWERS;
		}
		return -1;
	}

	private void flip(int next) {
		tab = next;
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
			// (Andy, 2026-12-07) combat mode on and off, off Tab
			case COMBAT -> ComboClashClient.toggle();
			// (Andy, 2026-12-08) the other grip: two hands on a one-hander, one on a great weapon (combat.Grip)
			case GRIP -> ClientPlayNetworking.send(new com.jaymospowers.combat.Grip.Switch());
			// (Andy, 2026-12-08) Weapon Forms: pick the blows of the string (combat.StringPicks)
			case WEAPON_STRING -> {
				if (player instanceof net.minecraft.client.player.LocalPlayer local) {
					// (on the next tick: this screen is still closing)
					Minecraft.getInstance().schedule(() -> com.jaymospowers.client.combat.StringPickScreen.open(local));
				}
			}
			case HERITAGE -> {
				if (heritage(player) != null && FabricLoader.getInstance().getObjectShare().get(HERITAGE_CAST) instanceof Runnable cast) {
					cast.run();
				}
			}
			case WAVE -> ClientPlayNetworking.send(new Emotes.Play(Emotes.WAVE));
			case TAUNT -> ClientPlayNetworking.send(new Emotes.Play(Emotes.TAUNT));
			case CLAP -> ClientPlayNetworking.send(new Emotes.Play(Emotes.CLAP));
			case WHISTLE -> ClientPlayNetworking.send(new Emotes.Play(Emotes.WHISTLE));
			case DOG -> {
				if (dog(player) && FabricLoader.getInstance().getObjectShare().get(DOG_OPEN) instanceof Runnable open) {
					// (on the next tick: this screen is still closing)
					Minecraft.getInstance().schedule(open);
				}
			}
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
			case ARSENAL_PLACES -> {
				if (Powers.has(player, ArsenalPower.INSTANCE) && ArsenalPlaces.unlocked(player)) {
					Minecraft.getInstance().schedule(ArsenalPlacesScreen::open);
				}
			}
			case ARSENAL_MARK -> {
				if (Powers.has(player, ArsenalPower.INSTANCE) && ArsenalPlaces.unlocked(player)
					&& ClientPlayNetworking.canSend(ArsenalTravel.Action.TYPE)) {
					ClientPlayNetworking.send(new ArsenalTravel.Action(ArsenalTravel.MARK));
				}
			}
			case ARSENAL_SURFACE -> {
				if (Powers.has(player, ArsenalPower.INSTANCE) && ArsenalSurface.unlocked(player)
					&& ClientPlayNetworking.canSend(ArsenalTravel.Action.TYPE)) {
					ClientPlayNetworking.send(new ArsenalTravel.Action(ArsenalTravel.SURFACE));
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
		if (tab == TAB_POWERS) {
			renderPowersTab(graphics, player, mouseX, mouseY);
		} else {
			renderActionsTab(graphics, player, mouseX, mouseY);
		}
	}

	private void drawTabs(GuiGraphicsExtractor graphics, int cx, int cy, int outer, int accent) {
		Component actions = Component.translatable("screen.jaymospowers.action_wheel.tab.actions");
		Component powers = Component.translatable("screen.jaymospowers.action_wheel.tab.powers");
		int ty = cy - outer - 14;
		int total = font.width(actions) + TAB_GAP + font.width(powers);
		int tx = cx - total / 2;
		graphics.text(font, actions, tx, ty, tab == TAB_ACTIONS ? accent : UiStyle.HINT);
		graphics.text(font, powers, tx + font.width(actions) + TAB_GAP, ty, tab == TAB_POWERS ? accent : UiStyle.HINT);
	}

	private void renderActionsTab(GuiGraphicsExtractor graphics, LocalPlayer player, int mouseX, int mouseY) {
		Component heritage = heritage(player);
		int cx = width / 2;
		int cy = height / 2;
		int dx = mouseX - cx;
		int dy = mouseY - cy;
		int before = selected;
		if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE || tabAt(mouseX, mouseY) >= 0) {
			selected = -1;
		} else {
			double angle = Math.toDegrees(Math.atan2(dy, dx));
			int best = -1;
			double gap = Double.MAX_VALUE;
			for (int i : RING) {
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
		for (int i : RING) {
			double t = Math.toRadians(AT[i]);
			int x = cx + (int)Math.round(Math.cos(t) * RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * RADIUS) - TILE / 2;
			boolean picked = i == selected;
			boolean off = i == HERITAGE && heritage == null || i == HORSE && !horse(player) || i == DOG && !dog(player) || i == SCOUTER && !ZFighterScouter.wearing(player)
				|| i == COMBAT && !ComboClashClient.present();
			boolean on = i == last();
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, picked ? ACCENT : off ? 0x30FFFFFF : on ? 0xA0D8A040 : 0x60FFFFFF);
			graphics.item(new ItemStack(icon(i)), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (on) {
				// a lit strip under what a tap of ] does
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, ACCENT);
			}
		}

		drawTabs(graphics, cx, cy, outer, ACCENT);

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
			: selected == DOG && !dog(player) ? "dog.none"
			: selected == SCOUTER && !ZFighterScouter.wearing(player) ? "scouter.none"
			: selected == COMBAT && !ComboClashClient.present() ? "combat.none"
			: selected == COMBAT && ComboClashClient.active() ? "combat.on"
			: selected == GRIP && com.jaymospowers.combat.Grip.swapped(player) ? "grip.on"
			: selected == WEAPON_STRING && !com.jaymospowers.compat.KingdomsCompat.knowsForms(player) ? "weapon_string.locked" : IDS[selected] + ".desc";
		UiStyle.line(graphics, font, Component.translatable("screen.jaymospowers.action_wheel." + desc), ix + 8, iy + 17, INFO_W - 16, UiStyle.DIM);
	}

	private void renderPowersTab(GuiGraphicsExtractor graphics, LocalPlayer player, int mouseX, int mouseY) {
		List<Integer> slots = powerSlots(player);
		int n = slots.size();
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
			int idx = Math.floorMod((int)Math.round(angle / slice), n);
			selected = slots.get(idx);
		}
		if (selected != before && selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.15F, 1.6F + (selected - ARSENAL_PLACES) * 0.08F, false);
		}

		int outer = POWERS_RADIUS + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, POWERS_RADIUS, TILE);
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, POWERS_RADIUS, TILE, Math.atan2(dy, dx), POWERS_ACCENT);
		}
		for (int i = 0; i < n; i++) {
			int slot = slots.get(i);
			double t = Math.toRadians(i * slice - 90.0);
			int x = cx + (int)Math.round(Math.cos(t) * POWERS_RADIUS) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * POWERS_RADIUS) - TILE / 2;
			boolean picked = slot == selected;
			boolean off = powerSlotOff(player, slot);
			boolean on = slot == last();
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, picked ? POWERS_ACCENT : off ? 0x30FFFFFF : on ? 0xA0B38CFF : 0x60FFFFFF);
			graphics.item(new ItemStack(icon(slot)), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (on) {
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, POWERS_ACCENT);
			}
		}

		drawTabs(graphics, cx, cy, outer, POWERS_ACCENT);

		Component tabTitle = Component.translatable("screen.jaymospowers.action_wheel.tab.powers");
		Component name = selected < 0 ? tabTitle : Component.translatable("screen.jaymospowers.action_wheel." + IDS[selected]);
		if (selected >= 0) {
			UiStyle.lineCentred(graphics, font, name, cx, cy - 4, 2 * DEAD_ZONE + 20, UiStyle.TEXT);
		}
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, POWERS_ACCENT);
		UiStyle.line(graphics, font, name, ix + 8, iy + 6, INFO_W - 16, POWERS_ACCENT);
		String desc = n == 0 ? "powers.empty" : selected < 0 ? "powers.hint"
			: powerSlotOff(player, selected) ? IDS[selected] + ".locked" : IDS[selected] + ".desc";
		UiStyle.line(graphics, font, Component.translatable("screen.jaymospowers.action_wheel." + desc), ix + 8, iy + 17, INFO_W - 16,
			selected < 0 ? UiStyle.HINT : UiStyle.DIM);
	}
}
