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
 * whatever was picked last ({@link #tap}). Tab, the mouse wheel, or clicking the headers above the ring steps through the
 * tabs (Andy, 2026-12-07: "divided, into 3 main categories, Skills/Gestures/utility ... so the main wheel isnt so
 * cluttered"): Skills (heritage, class ability, combat mode, grip, string), Gestures (sit, the emotes, expressions),
 * Utility (horse, scouter, Darkvision) and Powers (power utility menus such as Arsenal's Places, Mark here and Surface).
 * Only what the player can use right now is shown; a tab with nothing on it is left out. It opens on the tab used last.
 * It doesn't pause, and the world stays in view.
 */
final class ActionWheelScreen extends Screen {
	/** Jaymo's Kingdoms' share: the player's heritage ability's name (null: no heritage), and what pressing it does. */
	static final String HERITAGE_NAME = "jaymoskingdoms:heritage_wheel_name", HERITAGE_CAST = "jaymoskingdoms:heritage_wheel_cast";
	/** Kingdoms' share: whether the player has a horse that knows them (a {@code Predicate<Player>}), and opening its wheel (a {@code Runnable}). */
	static final String HORSE_KNOWN = "jaymoskingdoms:horse_wheel_known", HORSE_OPEN = "jaymoskingdoms:horse_wheel_open";
	/** Kingdoms' share: whether the player has a class (a {@code Predicate<Player>}), and a tap of its ability key, J (a {@code Runnable}). */
	static final String CLASS_HAS = "jaymoskingdoms:class_wheel_has", CLASS_USE = "jaymoskingdoms:class_wheel_use";
	/**
	 * Kingdoms' share: whether the player's blood sees in the dark (a {@code Predicate<Player>}), switching its grey screen on
	 * or off (a {@code Runnable}), and what the switch says now (a {@code Supplier<Component>}).
	 */
	static final String DARKVISION_HAS = "jaymoskingdoms:darkvision_wheel_has", DARKVISION_FLIP = "jaymoskingdoms:darkvision_wheel_flip",
		DARKVISION_LABEL = "jaymoskingdoms:darkvision_wheel_label";
	/** The slots, by the number kept for a tap (so old picks still mean the same). */
	private static final int HERITAGE = 0, SIT = 1, WAVE = 2, TAUNT = 3, CLAP = 4, WHISTLE = 5, HORSE = 6, SNAP = 7, SHUSH = 8, CHEER = 9, BOW = 10,
		LAUGH = 11, BIRD_CALL = 12, STOMP = 13, EXPRESSIONS = 14, SCOUTER = 15,
		ARSENAL_PLACES = 16, ARSENAL_MARK = 17, ARSENAL_SURFACE = 18, COMBAT = 19, GRIP = 20, WEAPON_STRING = 21, CLASS_ABILITY = 22,
		DARKVISION = 23;
	private static final String[] IDS = {"heritage", "sit", "wave", "taunt", "clap", "whistle", "horse", "snap", "shush", "cheer", "bow", "laugh",
		"bird_call", "stomp", "expressions", "scouter", "arsenal_places", "arsenal_mark", "arsenal_surface",
		"combat", "grip", "weapon_string", "class_ability", "darkvision"};

	/** The tabs, left to right (Andy, 2026-12-08). */
	private static final int TAB_SKILLS = 0, TAB_GESTURES = 1, TAB_UTILITY = 2, TAB_POWERS = 3;
	private static final String[] TAB_IDS = {"skills", "gestures", "utility", "powers"};
	/** Each tab's colour: gold, green, sky blue, purple (Andy, 2026-12-08). */
	private static final int[] TAB_ACCENT = {0xFFD8A040, 0xFF7CC46A, 0xFF6CB8E8, 0xFFB38CFF};
	/** Every slot of a tab, clockwise from the top, before what the player can't use is left out. */
	private static final int[][] TAB_SLOTS = {
		{HERITAGE, CLASS_ABILITY, COMBAT, GRIP, WEAPON_STRING},
		{SIT, WAVE, TAUNT, CLAP, WHISTLE, SNAP, SHUSH, CHEER, BOW, LAUGH, BIRD_CALL, STOMP, EXPRESSIONS},
		{HORSE, SCOUTER, DARKVISION},
		{ARSENAL_PLACES, ARSENAL_MARK, ARSENAL_SURFACE}};

	private static final int TAB_GAP = 14;
	/** The ring's radius for a tab with many slots, and for one with few ({@link #FEW} or less). */
	private static final int RADIUS = 86, SMALL_RADIUS = 62, FEW = 8;
	private static final int TILE = 26;
	private static final int DEAD_ZONE = 24;
	private static final int INFO_W = 220;
	private static final int INFO_H = 30;

	/** The tab the wheel was on when it last closed, where it opens next; kept in {@code config/jaymospowers/action_wheel_tab.txt}. */
	private static int lastTab = -1;

	/**
	 * (Andy: "it should remember what you selected last, then a quick tap would activate it") The last slot picked, which a
	 * tap of ] uses; Sit until anything else is picked. Kept in {@code config/jaymospowers/action_wheel.txt}.
	 */
	private static int last = -1;

	private final KeyMapping key;
	private int tab;
	private int selected = -1;
	private boolean chosen;

	private ActionWheelScreen(KeyMapping key) {
		super(Component.translatable("screen.jaymospowers.action_wheel"));
		this.key = key;
		Player player = Minecraft.getInstance().player;
		List<Integer> shown = player == null ? List.of(TAB_GESTURES) : tabs(player);
		tab = shown.contains(lastTab()) ? lastTab() : shown.getFirst();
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

	/** Whether the player has a class, from Jaymo's Kingdoms (false without it). */
	@SuppressWarnings("unchecked")
	private static boolean hasClass(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(CLASS_HAS);
		return shared instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Player>)p).test(player);
	}

	/** Whether the player's blood sees in the dark, from Jaymo's Kingdoms (false without it). */
	@SuppressWarnings("unchecked")
	private static boolean darkvision(Player player) {
		Object shared = FabricLoader.getInstance().getObjectShare().get(DARKVISION_HAS);
		return shared instanceof java.util.function.Predicate<?> p && ((java.util.function.Predicate<Player>)p).test(player);
	}

	/** What the Darkvision switch says now ("Darkvision: On"), from Jaymo's Kingdoms. */
	@SuppressWarnings("unchecked")
	private static Component darkvisionLabel() {
		Object shared = FabricLoader.getInstance().getObjectShare().get(DARKVISION_LABEL);
		return shared instanceof java.util.function.Supplier<?> s ? ((java.util.function.Supplier<Component>)s).get()
			: Component.translatable("screen.jaymospowers.action_wheel.darkvision");
	}

	/** Whether the player can use this slot now (Andy, 2026-12-08: what can't be used is hidden, not greyed out). */
	private static boolean usable(Player player, int slot) {
		return switch (slot) {
			case HERITAGE -> heritage(player) != null;
			case CLASS_ABILITY -> hasClass(player);
			case COMBAT -> ComboClashClient.present();
			case WEAPON_STRING -> com.jaymospowers.compat.KingdomsCompat.knowsForms(player);
			case HORSE -> horse(player);
			case SCOUTER -> ZFighterScouter.wearing(player);
			case DARKVISION -> darkvision(player);
			case ARSENAL_PLACES, ARSENAL_MARK -> Powers.has(player, ArsenalPower.INSTANCE) && ArsenalPlaces.unlocked(player);
			case ARSENAL_SURFACE -> Powers.has(player, ArsenalPower.INSTANCE) && ArsenalSurface.unlocked(player);
			default -> true;
		};
	}

	/** The slots of a tab the player can use now, clockwise from the top. */
	private static List<Integer> slots(Player player, int tab) {
		List<Integer> list = new ArrayList<>();
		for (int slot : TAB_SLOTS[tab]) {
			if (usable(player, slot)) {
				list.add(slot);
			}
		}
		return list;
	}

	/** The tabs with anything on them for this player, left to right (Gestures always has). */
	private static List<Integer> tabs(Player player) {
		List<Integer> list = new ArrayList<>();
		for (int t = 0; t < TAB_SLOTS.length; t++) {
			if (t == TAB_GESTURES || !slots(player, t).isEmpty()) {
				list.add(t);
			}
		}
		return list;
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
			case CLASS_ABILITY -> Items.BOOK;
			case DARKVISION -> Items.ENDER_EYE;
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
			step(minecraft.hasShiftDown() ? -1 : 1);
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
		step(scrollY > 0 ? -1 : 1);
		return true;
	}

	/** The next tab to the right (1) or left (-1) that has anything on it, round the end. */
	private void step(int by) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		List<Integer> shown = tabs(player);
		int at = shown.indexOf(tab);
		flip(shown.get(Math.floorMod(at + by, shown.size())));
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

	/** The ring's radius for a tab with this many slots. */
	private static int radius(int n) {
		return n > FEW ? RADIUS : SMALL_RADIUS;
	}

	private static Component tabName(int t) {
		return Component.translatable("screen.jaymospowers.action_wheel.tab." + TAB_IDS[t]);
	}

	/** The header row's top, above the ring as this tab draws it. */
	private int tabsY(LocalPlayer player) {
		return height / 2 - radius(slots(player, tab).size()) - TILE / 2 - 6 - 14;
	}

	/** The tab whose header is under the mouse, or -1. */
	private int tabAt(int mx, int my) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return -1;
		}
		int ty = tabsY(player);
		if (my < ty - 2 || my > ty + font.lineHeight + 2) {
			return -1;
		}
		List<Integer> shown = tabs(player);
		int x = tabsX(shown);
		for (int t : shown) {
			int w = font.width(tabName(t));
			if (mx >= x - 3 && mx <= x + w + 3) {
				return t;
			}
			x += w + TAB_GAP;
		}
		return -1;
	}

	private int tabsX(List<Integer> shown) {
		int total = -TAB_GAP;
		for (int t : shown) {
			total += font.width(tabName(t)) + TAB_GAP;
		}
		return width / 2 - total / 2;
	}

	private void flip(int next) {
		tab = next;
		selected = -1;
		if (next != lastTab()) {
			lastTab = next;
			write(tabFile(), next);
		}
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
			// (Andy, 2026-12-07: "remove the class ability button and put it on the wheel") a tap of J
			case CLASS_ABILITY -> {
				if (hasClass(player) && FabricLoader.getInstance().getObjectShare().get(CLASS_USE) instanceof Runnable press) {
					press.run();
				}
			}
			// (Andy, 2026-12-07: "same with the vision") the grey screen on or off, as the Character page's button does
			case DARKVISION -> {
				if (darkvision(player) && FabricLoader.getInstance().getObjectShare().get(DARKVISION_FLIP) instanceof Runnable flip) {
					flip.run();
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
		write(file(), last);
	}

	private static int lastTab() {
		if (lastTab < 0) {
			lastTab = TAB_GESTURES;
			try {
				java.nio.file.Path file = tabFile();
				if (java.nio.file.Files.exists(file)) {
					int read = Integer.parseInt(java.nio.file.Files.readString(file).trim());
					if (read >= 0 && read < TAB_IDS.length) {
						lastTab = read;
					}
				}
			} catch (Exception e) {
				// (unreadable: Gestures)
			}
		}
		return lastTab;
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
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("action_wheel.txt");
	}

	private static java.nio.file.Path tabFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("jaymospowers").resolve("action_wheel_tab.txt");
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		List<Integer> shown = tabs(player);
		if (!shown.contains(tab)) {
			// (what was on this tab can't be used any more)
			flip(shown.getFirst());
		}
		List<Integer> slots = slots(player, tab);
		int n = slots.size();
		int accent = TAB_ACCENT[tab];
		int radius = radius(n);
		double slice = n == 0 ? 360.0 : 360.0 / n;
		int cx = width / 2;
		int cy = height / 2;
		int dx = mouseX - cx;
		int dy = mouseY - cy;
		int before = selected;
		if (n == 0 || dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE || tabAt(mouseX, mouseY) >= 0) {
			selected = -1;
		} else {
			// (clockwise from the top)
			double angle = Math.toDegrees(Math.atan2(dy, dx)) + 90.0;
			selected = slots.get(Math.floorMod((int)Math.round(angle / slice), n));
		}
		if (selected != before && selected >= 0) {
			player.level().playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS,
				0.15F, 1.6F + slots.indexOf(selected) * 0.04F, false);
		}

		int outer = radius + TILE / 2 + 6;
		UiStyle.wheel(graphics, cx, cy, radius, TILE);
		if (selected >= 0) {
			UiStyle.wheelPointer(graphics, cx, cy, radius, TILE, Math.atan2(dy, dx), accent);
		}
		for (int i = 0; i < n; i++) {
			int slot = slots.get(i);
			double t = Math.toRadians(i * slice - 90.0);
			int x = cx + (int)Math.round(Math.cos(t) * radius) - TILE / 2;
			int y = cy + (int)Math.round(Math.sin(t) * radius) - TILE / 2;
			boolean picked = slot == selected;
			boolean on = slot == last();
			UiStyle.wheelTile(graphics, x, y, TILE, i, picked, picked ? accent : on ? 0xA0000000 | accent & 0xFFFFFF : 0x60FFFFFF);
			graphics.item(new ItemStack(icon(slot)), x + (TILE - 16) / 2, y + (TILE - 16) / 2);
			if (on) {
				// a lit strip under what a tap of ] does
				graphics.fill(x + 2, y + TILE - 3, x + TILE - 2, y + TILE - 1, accent);
			}
		}

		// the tab headers above the ring
		int tx = tabsX(shown);
		int ty = tabsY(player);
		for (int t : shown) {
			Component label = tabName(t);
			graphics.text(font, label, tx, ty, t == tab ? accent : UiStyle.HINT);
			tx += font.width(label) + TAB_GAP;
		}

		// the middle: the pick's name; under the ring, what it does
		Component heritage = selected == HERITAGE ? heritage(player) : null;
		Component name = selected < 0 ? tabName(tab)
			: heritage != null ? heritage
			: selected == DARKVISION ? darkvisionLabel()
			: Component.translatable("screen.jaymospowers.action_wheel." + IDS[selected]);
		if (selected >= 0) {
			UiStyle.lineCentred(graphics, font, name, cx, cy - 4, 2 * DEAD_ZONE + 20, UiStyle.TEXT);
		}
		int ix = cx - INFO_W / 2;
		int iy = Math.min(cy + outer + 4, height - 4 - INFO_H);
		UiStyle.panel(graphics, ix, iy, INFO_W, INFO_H, accent);
		UiStyle.line(graphics, font, name, ix + 8, iy + 6, INFO_W - 16, accent);
		String desc = selected < 0 ? "hint"
			: selected == COMBAT && ComboClashClient.active() ? "combat.on"
			: selected == GRIP && com.jaymospowers.combat.Grip.swapped(player) ? "grip.on" : IDS[selected] + ".desc";
		UiStyle.line(graphics, font, Component.translatable("screen.jaymospowers.action_wheel." + desc), ix + 8, iy + 17, INFO_W - 16,
			selected < 0 ? UiStyle.HINT : UiStyle.DIM);
	}
}
