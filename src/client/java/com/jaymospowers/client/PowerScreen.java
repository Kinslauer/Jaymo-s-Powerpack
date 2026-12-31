package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.mortal.gravitas.GravitasKit;
import com.jaymospowers.mortal.gravitas.GravitasMove;
import com.jaymospowers.mortal.gravitas.LodeMove;
import com.jaymospowers.mortal.gravitas.Lodestones;
import com.jaymospowers.mortal.gravitas.WholeGold;
import com.jaymospowers.power.web.StarHost;
import com.jaymospowers.net.PowerPayloads;
import com.jaymospowers.power.chrono.ChronoDirectives;
import com.jaymospowers.power.chrono.ChronoPower;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymospowers.client.menu.MenuTabs;
import com.jaymospowers.client.ui.FlatButton;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.locale.Language;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The powers screen (H). (0.15.147) A vanilla container window in dark tones, with tabs down its left edge:
 * <ul>
 * <li><b>Overview:</b> the power, its fate and mastery, and slots that press Z, C and the costume mask for you.</li>
 * <li><b>Abilities:</b> the power guide ({@link com.jaymospowers.client.guide.GuidePanel}), the whole screen: each ability
 * with a picture, a paragraph and its keys in red; Use presses the picked one for you.</li>
 * <li><b>Chrono:</b> (Chrono only) the echo's orders and the three loop slots ({@link ChronoDirectives}).</li>
 * <li><b>Mastery:</b> opens the leveling window ({@link com.jaymospowers.client.level.LevelScreen}).</li>
 * <li><b>Powers:</b> (creative only) every power, to look through and choose.</li>
 * </ul>
 * It is the H menu's Powers page.
 *
 * <p>Andy's menu picks (2026-12-03): names, keys, bars and buttons stay on the page; what a power, a key, an order or a
 * slot does is in the hover box over it ({@link UiStyle#hover}), and a locked one says why and how to open it there.
 */
public class PowerScreen extends Screen {
	/** The window's least and most size: it grows with the screen so a long description has room and needs no scrolling. */
	static final int MIN_W = 176, MIN_H = 186, MAX_W = 340, MAX_H = 250;
	/**
	 * The tabs along the top edge (0.21.60: the character menu's tabs have the left edge now): a tab's width, how far it
	 * sticks up, the step between tabs, and where the first one starts from the left.
	 */
	static final int TAB_W = 26, TAB_H = 28, TAB_STEP = 28, TAB_LEFT = 8, TAB_OUT = 26;
	static final int SLOT = 18;
	// the vanilla window, dark
	public static final int COLOR_EDGE = UiStyle.WINDOW_EDGE;
	public static final int COLOR_LIGHT = UiStyle.WINDOW_LIGHT;
	public static final int COLOR_SHADE = UiStyle.WINDOW_SHADE;
	public static final int COLOR_BODY = UiStyle.WINDOW_BODY;
	public static final int COLOR_CANVAS = UiStyle.WINDOW_CANVAS;
	// (on the Reason look the HUD kit's warm ink, dim ink and gold, Andy's UI overhaul pick k3; the vanilla looks keep their own)
	public static final int COLOR_WELL = UiStyle.GREY ? 0xFF242429 : UiStyle.WELL;
	public static final int COLOR_WELL_LIGHT = UiStyle.WINDOW_WELL_LIGHT;
	public static final int COLOR_TAB = UiStyle.GREY ? 0xFF222226 : 0xFF1C1610;
	public static final int COLOR_TEXT = UiStyle.GREY ? 0xFFE0E0E8 : UiStyle.TEXT;
	public static final int COLOR_DIM = UiStyle.GREY ? 0xFF8A8A98 : UiStyle.DIM;
	public static final int COLOR_GOLD = UiStyle.GOLD;
	/** A lodestone's moves on the Gravitas page: the dark red of their bands. */
	private static final int LODE_COLOR = 0xFFD8504A;
	public static final int COLOR_BAR_BACK = UiStyle.GREY ? 0xFF141418 : UiStyle.BAR_BACK;
	/** The inner canvas: inset from the window's edges, below the title. */
	private static final int CANVAS_X = 7, CANVAS_Y = 18;
	private static final int ROW = 18;
	/** A Gravitas drop-down's row, and its least width: a move's name and "Sneak + R" side by side. */
	private static final int DROP_ROW = 14, DROP_W = 144;

	enum Tab {
		OVERVIEW, ABILITIES, CHRONO, MASTERY, POWERS, GRAVITAS;

		String id() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	private final List<Power> powers = new ArrayList<>(Powers.all());
	/** The power being shown (creative can look through any of them). */
	private @Nullable Power selected;
	private Tab tab = Tab.OVERVIEW;
	/** How many rows of the creative list are scrolled past. */
	private int scroll;
	private @Nullable Button useButton, chooseButton, clearButton, defaultsButton, starButton;
	/** The Gravitas slot whose drop-down is open (-1: none), and how many of its rows are scrolled past. */
	private int openSlot = -1, dropScroll;
	/** The Abilities tab: the power guide (Andy's picks, 2026-12-12), a picture and a paragraph for each ability. */
	private final com.jaymospowers.client.guide.GuidePanel guide = new com.jaymospowers.client.guide.GuidePanel(() -> this);

	public PowerScreen() {
		super(Component.translatable("screen.jaymospowers.title"));
		// outside creative, the screen is about your own power only
		net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
		Power own = player == null ? null : Powers.of(player);
		if (player != null && picking(player)) {
			// (/unlockall's pick of any power: every one, the band's Xenoform too)
		} else if (player != null && !player.isCreative()) {
			this.powers.clear();
			if (own != null) {
				this.powers.add(own);
			}
		} else {
			// a power fate can't give (Xenoform: the band only) isn't offered to pick, unless it's already yours
			this.powers.removeIf(power -> !power.fated() && power != own);
		}
		this.selected = own != null && this.powers.contains(own) ? own : this.powers.isEmpty() ? null : this.powers.getFirst();
		if (own == null && player != null && (player.isCreative() || picking(player))) {
			this.tab = Tab.POWERS;
		} else if (own == null && player != null && gravitas(player)) {
			this.tab = Tab.GRAVITAS;
		}
	}

	/** The character menu's tab icon: your power's, or a star without one. */
	public static ItemStack menuIcon() {
		net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
		Power power = player == null ? null : Powers.of(player);
		return power == null ? new ItemStack(Items.NETHER_STAR) : power.icon();
	}

	/** The window's top-left corner, where the character menu's tabs hang ({@link com.jaymospowers.client.menu.MenuTabs}). */
	public int[] corner() {
		return new int[] {left(), top()};
	}

	private boolean creative() {
		return this.minecraft.player != null && this.minecraft.player.isCreative();
	}

	/** Whether {@code player} is owed a pick of any power by {@code /unlockall} (TestUnlocks.PICK). */
	private static boolean picking(Player player) {
		return player.getAttachedOrElse(com.jaymospowers.core.TestUnlocks.PICK, false);
	}

	private boolean picking() {
		return this.minecraft.player != null && picking(this.minecraft.player);
	}

	private @Nullable Power current() {
		return this.minecraft.player == null ? null : Powers.of(this.minecraft.player);
	}

	/** The player, for their own power (its lines follow their state); null for the others. */
	private @Nullable Player owner(Power power) {
		return this.minecraft.player != null && power == current() ? this.minecraft.player : null;
	}

	/** Whether {@code player} has the Gravitas moves (one born to the Solmeri blood, with no power on them). */
	private static boolean gravitas(Player player) {
		return GravitasKit.page(player);
	}

	/** The tabs there are for the power shown. */
	private List<Tab> tabs() {
		List<Tab> tabs = new ArrayList<>();
		if (this.minecraft != null && this.minecraft.player != null && (current() == null || StarHost.lent(this.minecraft.player)) && gravitas(this.minecraft.player)) {
			tabs.add(Tab.GRAVITAS);
		}
		if (this.selected != null) {
			tabs.add(Tab.OVERVIEW);
			tabs.add(Tab.ABILITIES);
			if (this.selected == ChronoPower.INSTANCE) {
				tabs.add(Tab.CHRONO);
			}
			// (your own mastery: the leveling window)
			if (owner(this.selected) != null) {
				tabs.add(Tab.MASTERY);
			}
		}
		if (creative() || picking()) {
			tabs.add(Tab.POWERS);
		}
		return tabs;
	}

	/** The window's width: as wide as the screen allows, clear of the menu's side list, between the least and most. */
	private int w() {
		int room = this.width - com.jaymospowers.client.menu.MenuTabs.SIDE - 24;
		// (the Abilities tab's guide takes the whole screen: Andy's pick)
		return this.tab == Tab.ABILITIES ? Math.max(MIN_W, room) : Mth.clamp(room, MIN_W, MAX_W);
	}

	/** The window's height: as tall as fits under its tabs and the menu strip, between the least and most. */
	private int h() {
		int room = this.height - TAB_OUT - com.jaymospowers.client.menu.MenuTabs.ROOM - 8;
		return this.tab == Tab.ABILITIES ? Math.max(MIN_H, room) : Mth.clamp(room, MIN_H, MAX_H);
	}

	private int canvasW() {
		return w() - 14;
	}

	private int canvasH() {
		return h() - 25;
	}

	private int left() {
		return com.jaymospowers.client.menu.MenuTabs.centreX(this.width, w());
	}

	private int top() {
		// room above for the tabs, and for the character menu's strip above them
		return Math.max(TAB_OUT + com.jaymospowers.client.menu.MenuTabs.ROOM, (this.height - h() + TAB_OUT) / 2);
	}

	private int cx() {
		return left() + CANVAS_X;
	}

	private int cy() {
		return top() + CANVAS_Y;
	}

	private List<KeyGuide.Line> lines() {
		return this.selected == null ? List.of() : KeyGuide.lines(this.selected, owner(this.selected));
	}

	@Override
	protected void init() {
		if (this.minecraft.player != null) {
			com.jaymospowers.client.hud.LessonBox.step(this.minecraft.player, com.jaymospowers.client.hud.LessonBox.Lesson.POWER, "menu");
		}
		if (!tabs().contains(this.tab)) {
			this.tab = tabs().isEmpty() ? Tab.OVERVIEW : tabs().getFirst();
		}
		this.useButton = null;
		this.chooseButton = null;
		this.clearButton = null;
		this.defaultsButton = null;
		this.starButton = null;
		this.openSlot = -1;
		int bottom = cy() + canvasH() - 20;
		if (this.tab == Tab.ABILITIES) {
			this.useButton = addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.use"), b -> use())
				.bounds(cx() + canvasW() - 64, bottom, 60, 16).build());
		} else if (this.tab == Tab.GRAVITAS) {
			// (beside the title: the page's rows fill the window at its least size)
			Component label = Component.translatable("screen.jaymospowers.gravitas.defaults");
			int bw = this.font.width(label) + 12;
			this.defaultsButton = addRenderableWidget(FlatButton.builder(label, b -> {
				this.openSlot = -1;
				ClientPlayNetworking.send(new GravitasKit.DefaultSlots());
			}).bounds(left() + w() - 7 - bw, top() + 3, bw, 13).tooltip(UiStyle.tipOf(Component.translatable("screen.jaymospowers.gravitas.defaults.tip"))).build());
			if (current() != null && StarHost.lent(this.minecraft.player)) {
				// (the Reef's star is in someone with a power of their own: which of the two their keys work)
				int sw = Math.max(this.font.width(Component.translatable("screen.jaymospowers.star_host.own")), this.font.width(Component.translatable("screen.jaymospowers.star_host.star"))) + 12;
				this.starButton = addRenderableWidget(FlatButton.builder(starLabel(), b -> {
					if (this.minecraft.player != null) {
						ClientPlayNetworking.send(new StarHost.PutKeys(!StarHost.keys(this.minecraft.player)));
					}
				}).bounds(left() + w() - 11 - bw - sw, top() + 3, sw, 13).tooltip(UiStyle.tipOf(Component.translatable("screen.jaymospowers.star_host.tip"))).build());
			}
		} else if (this.tab == Tab.POWERS) {
			this.chooseButton = addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.choose"), b -> {
				if (this.selected != null) {
					choose(this.selected.id().toString());
				}
			}).bounds(cx() + canvasW() - 64, bottom, 60, 16).build());
			if (picking()) {
				// the Z Fighter's legendary line, as one more way to take it (a Legendary Warrior-born)
				if (this.selected == com.jaymospowers.power.zfighter.ZFighterPower.INSTANCE) {
					addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.choose_legendary"),
						b -> choose(this.selected.id() + com.jaymospowers.core.TestUnlocks.LEGENDARY)).bounds(cx() + canvasW() - 168, bottom, 100, 16).build());
				}
			} else {
				this.clearButton = addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.clear"), b -> choose(""))
					.bounds(cx() + 4, bottom, 90, 16).build());
			}
		}
	}

	private void select(Tab tab) {
		if (tab == Tab.MASTERY) {
			com.jaymospowers.client.level.LevelPages.open(com.jaymospowers.client.level.LevelPages.POWER);
			return;
		}
		if (this.tab != tab) {
			this.tab = tab;
			rebuildWidgets();
		}
	}

	private void choose(String id) {
		ClientPlayNetworking.send(new PowerPayloads.ChoosePower(id));
		onClose();
	}

	/** Presses a key for you (the screen closes so it lands in the world): {@link JaymosPowersClient#tap}. */
	private void press(int key) {
		onClose();
		JaymosPowersClient.tap(key);
	}

	/** The Abilities tab's Use: the picked ability's key, if it's one that can be pressed. */
	private void use() {
		int key = tapKey();
		if (key >= 0) {
			press(key);
		}
	}

	/** The key {@link JaymosPowersClient#tap} takes for the guide's picked ability, or -1 if it can't be pressed from here. */
	private int tapKey() {
		com.jaymospowers.client.guide.GuideBook.Entry picked = this.guide.picked();
		Player player = this.minecraft.player;
		if (picked == null || player == null || this.selected != current() || picked.locked()) {
			return -1;
		}
		String slot = picked.slot();
		for (PowerKey key : PowerKey.values()) {
			if (key.id().equals(slot)) {
				return Mastery.isUsable(player, key) ? key.ordinal() : -1;
			}
		}
		return switch (slot) {
			case "mode" -> JaymosPowersClient.TAP_MODE;
			case "ultimate" -> this.selected.ultimateAnswers(player) ? JaymosPowersClient.TAP_ULTIMATE : -1;
			default -> -1;
		};
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---------------------------------------------------------------- clicks

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int mx = (int)event.x(), my = (int)event.y();
		Drop drop = drop();
		if (drop != null) {
			if (over(mx, my, drop.x(), drop.y(), drop.w(), drop.h())) {
				int row = Math.floorDiv(my - drop.y() - 2, DROP_ROW);
				if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && row >= 0 && row < drop.rows()) {
					setGravitas(this.openSlot, drop.moves().get(row + this.dropScroll));
					this.openSlot = -1;
				}
				return true;
			}
			// a click anywhere else closes it (one on another key goes on to that key)
			int was = this.openSlot, at = gravitasAt(mx, my);
			this.openSlot = -1;
			if (at < 0 || at == was && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
				return true;
			}
		}
		List<Tab> tabs = tabs();
		for (int i = 0; i < tabs.size(); i++) {
			if (over(mx, my, left() + TAB_LEFT + i * TAB_STEP, top() - TAB_OUT, TAB_W, TAB_OUT)) {
				select(tabs.get(i));
				return true;
			}
		}
		switch (this.tab) {
			case OVERVIEW -> {
				for (int i = 0; i < toggleCount(); i++) {
					if (over(mx, my, toggleX(i), toggleY(), SLOT, SLOT) && toggleOpen(i)) {
						toggle(i);
						return true;
					}
				}
			}
			case ABILITIES -> {
				if (this.guide.click(mx, my)) {
					return true;
				}
			}
			case CHRONO -> {
				for (int b = 0; b <= ChronoDirectives.CLEAR_LOOP; b++) {
					if (over(mx, my, orderX(b), orderY(b), SLOT, SLOT) && orderOpen(b)) {
						ClientPlayNetworking.send(new ChronoDirectives.Order(b));
						return true;
					}
				}
			}
			case GRAVITAS -> {
				int slot = gravitasAt(mx, my);
				if (slot >= 0 && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
					clickSound();
					this.openSlot = slot;
					this.dropScroll = 0;
					return true;
				}
				if (slot >= 0 && event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
					setGravitas(slot, "");
					return true;
				}
			}
			case POWERS -> {
				for (int i = 0; i < listRows(); i++) {
					int n = i + this.scroll;
					if (n < this.powers.size() && over(mx, my, cx() + 2, cy() + 2 + i * ROW, canvasW() - 4, ROW)) {
						this.selected = this.powers.get(n);
						if (picking()) {
							// (the legendary line's button is the Z Fighter's alone)
							rebuildWidgets();
						}
						return true;
					}
				}
			}
			default -> {
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (this.openSlot >= 0 && event.isEscape()) {
			this.openSlot = -1;
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (drop() != null) {
			this.dropScroll -= (int)Math.signum(scrollY);
			return true;
		}
		if (this.tab == Tab.ABILITIES) {
			return this.guide.scroll((int)x, (int)y, scrollY);
		}
		if (this.tab == Tab.POWERS) {
			this.scroll = Mth.clamp(this.scroll - (int)Math.signum(scrollY), 0, Math.max(0, this.powers.size() - listRows()));
		}
		return true;
	}

	public static boolean over(int mouseX, int mouseY, int x, int y, int w, int h) {
		return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
	}

	// ---------------------------------------------------------------- drawing

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		Drop drop = drop();
		if (drop != null && over(mouseX, mouseY, drop.x(), drop.y(), drop.w(), drop.h())) {
			// (the page under an open drop-down doesn't feel the mouse)
			page(graphics, -1, -1, a);
		} else {
			page(graphics, mouseX, mouseY, a);
		}
		if (drop != null) {
			drop(graphics, drop, mouseX, mouseY);
		}
	}

	private void page(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top();
		List<Tab> tabs = tabs();
		// the tabs not picked sit behind the window
		for (int i = 0; i < tabs.size(); i++) {
			if (tabs.get(i) != this.tab) {
				tab(graphics, tabs.get(i), i, false, mouseX, mouseY);
			}
		}
		frame(graphics, x, y, w(), h());
		recess(graphics, cx(), cy(), canvasW(), canvasH());
		int picked = tabs.indexOf(this.tab);
		if (picked >= 0) {
			tab(graphics, this.tab, picked, true, mouseX, mouseY);
		}
		graphics.text(this.font, Component.translatable("screen.jaymospowers.tab." + this.tab.id()), x + 8, y + 6, COLOR_TEXT, false);
		Power power = this.selected;
		if (this.tab == Tab.GRAVITAS) {
			gravitas(graphics, mouseX, mouseY);
		} else if (power == null && this.tab != Tab.POWERS) {
			wrapped(graphics, dormant(this.minecraft == null ? null : this.minecraft.player), cx() + 4, cy() + 4, canvasW() - 8, 6, COLOR_DIM);
		} else {
			switch (this.tab) {
				case OVERVIEW -> overview(graphics, power, mouseX, mouseY);
				case ABILITIES -> abilities(graphics, power, mouseX, mouseY);
				case CHRONO -> chrono(graphics, mouseX, mouseY);
				case POWERS -> list(graphics, mouseX, mouseY);
				case MASTERY, GRAVITAS -> {
				}
			}
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	/**
	 * What the screen says with no power: it is still dormant, or (one born to the Solmeri blood, {@code core.HeavyBlood}) none
	 * will ever come, and Gravitas, as far up the arms as it goes, is theirs in its place.
	 */
	public static Component dormant(@Nullable Player player) {
		if (player == null || !com.jaymospowers.core.HeavyBlood.is(player)) {
			return Component.translatable("screen.jaymospowers.dormant");
		}
		int reach = com.jaymospowers.power.zfighter.solmere.SolmereArms.reach(player);
		return Component.translatable("screen.jaymospowers.heavy_blood",
			Component.translatable("screen.jaymospowers.heavy_blood.reach." + net.minecraft.util.Mth.clamp(reach, 0, 4)));
	}

	/** Vanilla's raised window: a dark edge, a light bevel on top and left, a shadow on bottom and right. */
	static void frame(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
		UiStyle.window(graphics, x, y, w, h);
	}

	/** A sunken area: shadow on top and left, light on bottom and right. */
	static void recess(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
		UiStyle.recess(graphics, x, y, w, h);
	}

	/** An 18x18 item slot well. */
	static void well(GuiGraphicsExtractor graphics, int x, int y) {
		graphics.fill(x, y, x + SLOT, y + SLOT, COLOR_WELL_LIGHT);
		graphics.fill(x, y, x + SLOT - 1, y + SLOT - 1, COLOR_SHADE);
		graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, COLOR_WELL);
	}

	/** A tab on the top edge; the picked one runs into the window. */
	private void tab(GuiGraphicsExtractor graphics, Tab tab, int i, boolean picked, int mouseX, int mouseY) {
		int x = left() + TAB_LEFT + i * TAB_STEP, y = top() - TAB_OUT;
		graphics.fill(x, y, x + TAB_W, y + TAB_H, COLOR_EDGE);
		graphics.fill(x + 1, y + 1, x + TAB_W - 1, y + TAB_H, picked ? COLOR_LIGHT : COLOR_SHADE);
		graphics.fill(x + 3, y + 3, x + TAB_W - 3, y + TAB_H, picked ? COLOR_BODY : COLOR_TAB);
		if (picked) {
			// merge into the window: over its top edge
			graphics.fill(x + 1, y + TAB_H - 2, x + TAB_W - 1, top() + 3, COLOR_BODY);
		}
		int ix = x + 5, iy = y + 6;
		if (tab == Tab.OVERVIEW && this.selected != null) {
			graphics.item(this.selected.icon(), ix, iy);
		} else {
			icon(graphics, tab.id(), ix, iy);
		}
		if (over(mouseX, mouseY, x, y, TAB_W, TAB_OUT)) {
			UiStyle.tip(graphics, this.font, Component.translatable("screen.jaymospowers.tab." + tab.id()), mouseX, mouseY);
		}
	}

	/** One of our 16x16 GUI icons ({@code textures/gui/power_screen/<name>.png}). */
	static void icon(GuiGraphicsExtractor graphics, String name, int x, int y) {
		Identifier id = JaymosPowers.id("textures/gui/power_screen/" + name + ".png");
		graphics.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0.0F, 0.0F, 16, 16, 16, 16);
	}

	/** One line of text; one too long for {@code width} slides back and forth inside it ({@link UiStyle#slide}). */
	private void line(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int color) {
		line(graphics, text, x, y, width, color, false);
	}

	private void line(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int color, boolean shadow) {
		String s = text.getString();
		int over = this.font.width(s) - width;
		if (over <= 0) {
			graphics.text(this.font, s, x, y, color, shadow);
			return;
		}
		graphics.enableScissor(x, y - 1, x + Math.max(0, width), y + 10);
		graphics.text(this.font, s, x - UiStyle.slide(over, UiStyle.SLIDE_MS_PER_PX, UiStyle.SLIDE_PAUSE_MS), y, color, shadow);
		graphics.disableScissor();
	}

	/** The same, centred on {@code centre}, with a shadow (as {@code centeredText}). */
	private void lineCentred(GuiGraphicsExtractor graphics, Component text, int centre, int y, int width, int color) {
		int textW = this.font.width(text.getString());
		line(graphics, text, textW <= width ? centre - textW / 2 : centre - width / 2, y, width, color, true);
	}

	/** Text wrapped to {@code width} in {@code lines} lines, scrolling through any more ({@link UiStyle#wrapped}). Returns the lines used. */
	private int wrapped(GuiGraphicsExtractor graphics, Component text, int x, int y, int width, int lines, int color) {
		return UiStyle.wrapped(graphics, this.font, text, x, y, width, lines, 9, color, false);
	}

	private void bar(GuiGraphicsExtractor graphics, int x, int y, int w, float progress, int color) {
		graphics.fill(x, y, x + w, y + 3, COLOR_BAR_BACK);
		graphics.fill(x, y, x + Math.round(w * Mth.clamp(progress, 0.0F, 1.0F)), y + 3, color);
	}

	private static int accent(Power power) {
		return 0xFF000000 | power.color();
	}

	// ---------------------------------------------------------------- overview

	private void overview(GuiGraphicsExtractor graphics, Power power, int mouseX, int mouseY) {
		int x = cx() + 4, y = cy() + 4, w = canvasW() - 8;
		Player player = owner(power);
		well(graphics, x, y);
		graphics.item(power.icon(), x + 1, y + 1);
		Component name = player != null ? PowerHud.title(power, Fate.state(player), player) : power.name();
		line(graphics, name, x + 22, y + 1, w - 22, accent(power));
		// the fate badge
		Component badge;
		int badgeColor;
		if (player == null) {
			badge = Component.translatable(creative() ? "screen.jaymospowers.creative_hint" : "screen.jaymospowers.yours");
			badgeColor = COLOR_DIM;
		} else if (Fate.isAscended(player)) {
			badge = Component.translatable(Fate.isCorrupted(player) ? "screen.jaymospowers.badge.ascended_corrupted" : "screen.jaymospowers.badge.ascended");
			badgeColor = COLOR_GOLD;
		} else if (Fate.isCorrupted(player)) {
			badge = Component.translatable("screen.jaymospowers.badge.corrupted");
			badgeColor = UiStyle.BAD;
		} else {
			badge = Component.translatable("screen.jaymospowers.badge.mortal");
			badgeColor = COLOR_DIM;
		}
		line(graphics, badge, x + 22, y + 10, w - 22, badgeColor);
		Component hover = null, hoverTitle = null;
		boolean hoverLocked = false;
		if (over(mouseX, mouseY, x, y, w, SLOT + 2)) {
			hoverTitle = name;
			hover = power.description();
		}
		y += 24;
		float progress = player != null && !player.isCreative() ? Mastery.progress(player) : -2.0F;
		if (progress > -2.0F) {
			Component label = progress < 0.0F ? rankLabel(player)
				: Component.translatable("screen.jaymospowers.mastery_bar", Math.round(progress * 100.0F));
			line(graphics, label, x, y, w, progress < 0.0F ? accent(power) : COLOR_TEXT);
			bar(graphics, x, y + 10, w, progress < 0.0F ? rankBar(player) : progress, accent(power));
			if (over(mouseX, mouseY, x, y - 1, w, 15)) {
				hoverTitle = Component.translatable("screen.jaymospowers.tab.mastery");
				hover = Component.translatable("screen.jaymospowers.mastery.tip");
			}
			y += 18;
		}
		// the slots that press keys for you
		if (player == null) {
			if (hover != null) {
				UiStyle.hover(graphics, this.font, hoverTitle, hover, mouseX, mouseY);
			}
			return;
		}
		for (int i = 0; i < toggleCount(); i++) {
			int tx = toggleX(i), ty = toggleY();
			well(graphics, tx, ty);
			ItemStack stack = new ItemStack(i == 0 ? Items.ENDER_EYE : i == 1 ? Items.NETHER_STAR : i == 2 ? Items.CARVED_PUMPKIN : Items.GOLDEN_CARROT);
			graphics.item(stack, tx + 1, ty + 1);
			boolean open = toggleOpen(i);
			if (!open) {
				graphics.fill(tx + 1, ty + 1, tx + SLOT - 1, ty + SLOT - 1, 0xA0141418);
			} else if (over(mouseX, mouseY, tx, ty, SLOT, SLOT)) {
				graphics.fill(tx + 1, ty + 1, tx + SLOT - 1, ty + SLOT - 1, 0x60FFFFFF);
			}
			String id = i == 0 ? "mode" : i == 1 ? "ultimate" : "mask";
			PowerClient extra = i == 3 ? extraClient() : null;
			Component label = i == 3 && extra != null ? extra.extraToggleName(this.minecraft.player) : i == 0 ? modeLabel() : Component.translatable("screen.jaymospowers.toggle." + id);
			// (0.16.6) a power's Mode is named for what it does, so cut a long name to the slot's room
			int room = (canvasW() - 3 * SLOT) / 4 + SLOT - 2;
			lineCentred(graphics, label, tx + SLOT / 2, ty + SLOT + 2, room, open ? COLOR_TEXT : COLOR_DIM);
			if (over(mouseX, mouseY, tx, ty, SLOT, SLOT)) {
				hoverTitle = label;
				hoverLocked = !open;
				hover = i == 3 && extra != null ? extra.extraToggleDesc(this.minecraft.player) : i == 0 ? modeHover(open)
					: Component.translatable("screen.jaymospowers.toggle." + id + (open ? ".desc" : ".locked"));
			}
		}
		if (hover != null && hoverLocked) {
			UiStyle.hoverLocked(graphics, this.font, hoverTitle, null, hover, mouseX, mouseY);
		} else if (hover != null) {
			UiStyle.hover(graphics, this.font, hoverTitle, hover, mouseX, mouseY);
		}
	}

	/** The power's own extra toggle (a fourth slot), or null: see {@link PowerClient#extraToggleName}. */
	private @Nullable PowerClient extraClient() {
		PowerClient client = this.selected == null ? null : PowerClients.get(this.selected.id());
		return client != null && this.minecraft.player != null && client.extraToggleName(this.minecraft.player) != null ? client : null;
	}

	private int toggleCount() {
		return extraClient() == null ? 3 : 4;
	}

	private int toggleX(int i) {
		int gap = (canvasW() - toggleCount() * SLOT) / (toggleCount() + 1);
		return cx() + gap + i * (SLOT + gap);
	}

	private int toggleY() {
		return cy() + canvasH() - SLOT - 14;
	}

	/** (0.16.6) The power's own name for the screen's Mode slot (lang {@code power.<id>.toggle.mode}), or null. */
	private @Nullable String ownModeKey() {
		if (this.selected == null) {
			return null;
		}
		String key = "power." + this.selected.id().getNamespace() + "." + this.selected.id().getPath() + ".toggle.mode";
		return Language.getInstance().has(key) ? key : null;
	}

	/** (0.16.6) The Mode key's line in the key guide (its name and what it does), or null when this power has no mode. */
	private KeyGuide.@Nullable Line modeLine() {
		for (KeyGuide.Line line : lines()) {
			if ("mode".equals(line.slot())) {
				return line;
			}
		}
		return null;
	}

	/**
	 * (0.16.6) Andy: "the mode button should change depending on the power, because not all of them have a mode". Named
	 * for what the power's Mode does (Web Zip, Pocket Dimension...), or the power's own slot (Z Fighter: Fusion Dance).
	 */
	private Component modeLabel() {
		String own = ownModeKey();
		if (own != null) {
			return Component.translatable(own);
		}
		KeyGuide.Line line = modeLine();
		if (line == null) {
			return Component.translatable("screen.jaymospowers.toggle.mode.none");
		}
		return line.name() != null ? line.name() : Component.translatable("screen.jaymospowers.toggle.mode");
	}

	private Component modeHover(boolean open) {
		if (this.selected != current()) {
			return Component.translatable("screen.jaymospowers.toggle.mode.locked");
		}
		String own = ownModeKey();
		if (own != null) {
			return Component.translatable(own + ".desc");
		}
		KeyGuide.Line line = modeLine();
		if (line == null) {
			return Component.translatable("screen.jaymospowers.toggle.mode.none.desc");
		}
		return open ? line.text() : Component.translatable("screen.jaymospowers.toggle.mode.unlearned");
	}

	/** Whether toggle {@code i} does anything: Z for your power, C once it answers, the mask while a costume has one. */
	private boolean toggleOpen(int i) {
		Player player = this.minecraft.player;
		if (player == null || this.selected == null || this.selected != current()) {
			return false;
		}
		return switch (i) {
			case 0 -> {
				KeyGuide.Line line = modeLine();
				yield ownModeKey() != null || line != null && !line.locked();
			}
			case 1 -> this.selected.ultimateAnswers(player);
			case 3 -> true;
			default -> {
				com.jaymospowers.costume.CostumeDesign worn = com.jaymospowers.costume.Costume.worn(player);
				yield worn != null && worn.mask() != com.jaymospowers.costume.CostumeDesign.Mask.NONE;
			}
		};
	}

	private void toggle(int i) {
		switch (i) {
			case 0 -> {
				PowerClient client = this.selected == null ? null : PowerClients.get(this.selected.id());
				if (client != null && this.minecraft.player != null && ownModeKey() != null) {
					onClose();
					client.screenMode(this.minecraft.player);
				} else {
					press(JaymosPowersClient.TAP_MODE);
				}
			}
			case 1 -> press(JaymosPowersClient.TAP_ULTIMATE);
			case 3 -> {
				PowerClient extra = extraClient();
				if (extra != null && this.minecraft.player != null) {
					extra.extraToggle(this.minecraft.player);
				}
			}
			default -> com.jaymospowers.client.costume.CostumeClient.toggleMask();
		}
	}

	// ---------------------------------------------------------------- abilities

	private void abilities(GuiGraphicsExtractor graphics, Power power, int mouseX, int mouseY) {
		this.guide.show(power, owner(power));
		// the guide over the canvas, the Use button's row under it
		this.guide.draw(graphics, cx() + 4, cy() + 4, canvasW() - 8, canvasH() - 30, mouseX, mouseY);
		if (this.useButton != null) {
			this.useButton.active = tapKey() >= 0;
		}
	}

	// ---------------------------------------------------------------- chrono

	/** The order slots: the directives and Record on the first row, the loop slots and Clear on the second. */
	private int orderX(int button) {
		int col = button <= ChronoDirectives.RECORD_BUTTON ? button : button - ChronoDirectives.SLOT_0;
		return cx() + 8 + col * (SLOT + 12);
	}

	private int orderY(int button) {
		return cy() + (button <= ChronoDirectives.RECORD_BUTTON ? 16 : 56);
	}

	private int shownOrders() {
		Integer shown = this.minecraft.player == null ? null : this.minecraft.player.getAttached(ChronoDirectives.SHOWN);
		return shown == null ? 0 : shown;
	}

	private boolean commanding() {
		Player player = this.minecraft.player;
		return player != null && !player.isCreative() && current() == ChronoPower.INSTANCE && ChronoDirectives.commandable(player);
	}

	private int orderTier(int button) {
		return button >= ChronoDirectives.RECORD_BUTTON ? ChronoDirectives.RECORD_TIER : ChronoDirectives.Directive.values()[button].tier();
	}

	/** Whether order button {@code b} can be pressed now: earned, and not the order already standing. */
	private boolean orderOpen(int b) {
		if (!commanding()) {
			return false;
		}
		int value = shownOrders();
		int unlocked = (value >> ChronoDirectives.UNLOCKED_SHIFT) & 0x7;
		if (orderTier(b) > unlocked) {
			return false;
		}
		boolean recording = (value & ChronoDirectives.RECORDING_FLAG) != 0;
		if (b < ChronoDirectives.RECORD_BUTTON) {
			return recording || b != (value & 0xFF);
		}
		return true;
	}

	private void chrono(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int x = cx() + 4, w = canvasW() - 8;
		if (!commanding()) {
			Player player = this.minecraft.player;
			String why = current() != ChronoPower.INSTANCE || player == null || player.isCreative() ? "screen.jaymospowers.chrono.not_yours"
				: "screen.jaymospowers.chrono.not_timeless";
			wrapped(graphics, Component.translatable(why), x, cy() + 4, w, 10, COLOR_DIM);
			return;
		}
		int value = shownOrders();
		boolean recording = (value & ChronoDirectives.RECORDING_FLAG) != 0;
		int directive = value & 0xFF;
		int unlocked = (value >> ChronoDirectives.UNLOCKED_SHIFT) & 0x7;
		int slot = (value >> ChronoDirectives.SLOT_SHIFT) & 0x3;
		int filled = (value >> ChronoDirectives.FILLED_SHIFT) & 0x7;
		graphics.text(this.font, Component.translatable("screen.jaymospowers.chrono.orders"), x, cy() + 4, COLOR_DIM, false);
		graphics.text(this.font, Component.translatable("screen.jaymospowers.chrono.loops"), x, cy() + 44, COLOR_DIM, false);
		Component hover = null, hoverTitle = null, hoverWhy = null;
		for (int b = 0; b <= ChronoDirectives.CLEAR_LOOP; b++) {
			int bx = orderX(b), by = orderY(b);
			well(graphics, bx, by);
			boolean earned = orderTier(b) <= unlocked;
			String name;
			Component desc;
			if (b < ChronoDirectives.RECORD_BUTTON) {
				name = ChronoDirectives.Directive.values()[b].name().toLowerCase(Locale.ROOT);
				icon(graphics, name, bx + 1, by + 1);
				desc = Component.translatable("screen.jaymospowers.order." + name + ".desc");
				if (b == directive && !recording) {
					graphics.outline(bx - 1, by - 1, SLOT + 2, SLOT + 2, 0xFF000000 | ChronoPower.INSTANCE.color());
				}
			} else if (b == ChronoDirectives.RECORD_BUTTON) {
				name = recording ? "stop" : "record";
				icon(graphics, "record", bx + 1, by + 1);
				desc = Component.translatable("screen.jaymospowers.order.record.desc");
				if (recording && (this.minecraft.level == null || this.minecraft.level.getGameTime() / 10 % 2 == 0)) {
					graphics.outline(bx - 1, by - 1, SLOT + 2, SLOT + 2, 0xFFE04040);
				}
			} else if (b < ChronoDirectives.CLEAR_LOOP) {
				int n = b - ChronoDirectives.SLOT_0;
				boolean has = (filled & 1 << n) != 0;
				name = "slot";
				if (has) {
					icon(graphics, "loop", bx + 1, by + 1);
				}
				graphics.text(this.font, String.valueOf(n + 1), bx + SLOT - 6, by + SLOT - 8, COLOR_TEXT, true);
				desc = has ? Component.translatable("screen.jaymospowers.order.slot.filled", n + 1)
					: Component.translatable("screen.jaymospowers.order.slot.empty", n + 1);
				if (n == slot) {
					graphics.outline(bx - 1, by - 1, SLOT + 2, SLOT + 2, 0xFF000000 | ChronoPower.INSTANCE.color());
				}
			} else {
				name = "clear";
				graphics.item(new ItemStack(Items.BARRIER), bx + 1, by + 1);
				desc = Component.translatable("screen.jaymospowers.order.clear.desc");
			}
			Component why = null;
			if (!earned) {
				graphics.fill(bx + 1, by + 1, bx + SLOT - 1, by + SLOT - 1, 0xA0141418);
				why = Component.translatable("screen.jaymospowers.order.locked", orderTier(b));
			} else if (over(mouseX, mouseY, bx, by, SLOT, SLOT) && orderOpen(b)) {
				graphics.fill(bx + 1, by + 1, bx + SLOT - 1, by + SLOT - 1, 0x40FFFFFF);
			}
			if (b <= ChronoDirectives.RECORD_BUTTON) {
				lineCentred(graphics, Component.translatable("screen.jaymospowers.order." + name), bx + SLOT / 2, by + SLOT + 2, SLOT + 10,
					earned ? COLOR_TEXT : COLOR_DIM);
			}
			if (over(mouseX, mouseY, bx, by, SLOT, SLOT)) {
				hoverTitle = "slot".equals(name) ? Component.translatable("screen.jaymospowers.order.slot.title", b - ChronoDirectives.SLOT_0 + 1)
					: Component.translatable("screen.jaymospowers.order." + name);
				hover = desc;
				hoverWhy = why;
			}
		}
		// what's going on now (each order says what it does in its hover box)
		int y = cy() + 84;
		graphics.fill(x, y - 3, x + w, y - 2, COLOR_WELL_LIGHT);
		Component now = recording ? Component.translatable("screen.jaymospowers.chrono.recording", slot + 1)
			: Component.translatable("screen.jaymospowers.chrono.now",
				Component.translatable("screen.jaymospowers.order." + ChronoDirectives.Directive.values()[Math.min(directive, 3)].name().toLowerCase(Locale.ROOT)));
		wrapped(graphics, now, x, y, w, (cy() + canvasH() - 4 - y) / 9, COLOR_DIM);
		if (hover != null && hoverWhy != null) {
			// what it would do, then why it's shut
			UiStyle.hoverLocked(graphics, this.font, hoverTitle, hover, hoverWhy, mouseX, mouseY);
		} else if (hover != null) {
			UiStyle.hover(graphics, this.font, hoverTitle, hover, mouseX, mouseY);
		}
	}

	// ---------------------------------------------------------------- mastery

	/** (0.19.29) Past the four abilities: the Mastery rank and the way to the next. */
	public static Component rankLabel(Player player) {
		float next = Mastery.rankProgress(player);
		Component rank = com.jaymospowers.core.Training.rankName(Mastery.rank(player));
		if (Mastery.rank(player) == 0) {
			rank = Component.translatable("screen.jaymospowers.mastered");
		}
		return next < 0.0F ? Component.translatable("training.jaymospowers.rank_max", rank)
			: Component.translatable("training.jaymospowers.rank_bar", rank, Math.round(next * 100.0F));
	}

	public static float rankBar(Player player) {
		float next = Mastery.rankProgress(player);
		return next < 0.0F ? 1.0F : next;
	}

	// ---------------------------------------------------------------- Gravitas (the Solmeri blood)

	/** Where the Gravitas page's rows start: under the words, the learning bar and the column heads. */
	private int gravitasTop() {
		return cy() + 4 + 22 + 22 + 11;
	}

	private int gravitasW() {
		return (canvasW() - 12) / 2;
	}

	/** Slot {@code slot}'s row: R, G, V, B down the left, Sneak with each down the right. */
	private int gravitasX(int slot) {
		return cx() + 4 + (slot < 4 ? 0 : gravitasW() + 4);
	}

	private int gravitasY(int slot) {
		return gravitasTop() + slot % 4 * (SLOT + 4);
	}

	/** The Gravitas slot under the mouse, or -1. */
	private int gravitasAt(int mx, int my) {
		for (int slot = 0; slot < GravitasKit.SLOTS; slot++) {
			if (over(mx, my, gravitasX(slot), gravitasY(slot), gravitasW(), SLOT)) {
				return slot;
			}
		}
		return -1;
	}

	/** What the button beside the title would put on the keys: their own power, or the star's moves. */
	private Component starLabel() {
		return Component.translatable(this.minecraft.player != null && StarHost.keys(this.minecraft.player) ? "screen.jaymospowers.star_host.own" : "screen.jaymospowers.star_host.star");
	}

	/** Puts {@code move} ("" for nothing) on Gravitas slot {@code slot}. */
	private void setGravitas(int slot, String move) {
		clickSound();
		ClientPlayNetworking.send(new GravitasKit.SetSlot(slot, move));
	}

	private void clickSound() {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	/** A Gravitas slot's open drop-down: where it is, how many rows show, and every move it lists. */
	private record Drop(int x, int y, int w, int h, int rows, List<String> moves) {
	}

	/** The open drop-down, under its slot (over it where there's more room), or null: every move learned, then a lodestone's. */
	private @Nullable Drop drop() {
		Player player = this.minecraft.player;
		if (this.tab != Tab.GRAVITAS || this.openSlot < 0 || player == null) {
			return null;
		}
		GravitasKit.Kit kit = GravitasKit.of(player);
		List<String> moves = new ArrayList<>();
		for (GravitasMove move : GravitasMove.all()) {
			if (kit.knows(move)) {
				moves.add(move.id());
			}
		}
		if (Lodestones.is(player)) {
			for (LodeMove move : LodeMove.all()) {
				moves.add(move.id());
			}
		}
		if (moves.isEmpty()) {
			return null;
		}
		int slotY = gravitasY(this.openSlot), under = slotY + SLOT + 1;
		int roomUnder = this.height - 2 - under, roomOver = slotY - 1 - MenuTabs.ROOM - 2;
		boolean up = moves.size() * DROP_ROW + 4 > roomUnder && roomOver > roomUnder;
		int rows = Mth.clamp(((up ? roomOver : roomUnder) - 4) / DROP_ROW, 1, moves.size());
		int h = rows * DROP_ROW + 4, w = Math.max(DROP_W, gravitasW());
		int x = Math.max(MenuTabs.SIDE + 2, Math.min(gravitasX(this.openSlot), this.width - w - 2));
		this.dropScroll = Mth.clamp(this.dropScroll, 0, moves.size() - rows);
		return new Drop(x, up ? slotY - 1 - h : under, w, h, rows, moves);
	}

	/** The key slot {@code slot} is on, as it is bound now. */
	private static Component gravitasKey(int slot) {
		Component key = JaymosPowersClient.keyMapping(PowerKey.byIndex(slot % 4)).getTranslatedKeyMessage();
		return slot < 4 ? key : Component.translatable("screen.jaymospowers.gravitas.sneak_key", key);
	}

	/** The open drop-down: each move, and the key it sits on now (picking it there swaps the two). */
	private void drop(GuiGraphicsExtractor graphics, Drop d, int mouseX, int mouseY) {
		Player player = this.minecraft.player;
		if (player == null) {
			return;
		}
		GravitasKit.Kit kit = GravitasKit.of(player);
		int reach = GravitasKit.reach(player);
		graphics.nextStratum();
		graphics.fill(d.x(), d.y(), d.x() + d.w(), d.y() + d.h(), COLOR_GOLD);
		graphics.fill(d.x() + 1, d.y() + 1, d.x() + d.w() - 1, d.y() + d.h() - 1, COLOR_WELL);
		boolean bar = d.moves().size() > d.rows();
		int inner = d.w() - 4 - (bar ? 4 : 0);
		for (int i = 0; i < d.rows(); i++) {
			String id = d.moves().get(i + this.dropScroll);
			GravitasMove move = GravitasMove.byId(id);
			LodeMove lode = LodeMove.byId(id);
			int on = kit.slots().indexOf(id), ry = d.y() + 2 + i * DROP_ROW;
			boolean open = move == null || move.reach <= reach, hot = over(mouseX, mouseY, d.x() + 2, ry, inner, DROP_ROW);
			if (hot || on == this.openSlot) {
				graphics.fill(d.x() + 2, ry, d.x() + 2 + inner, ry + DROP_ROW, hot ? 0x40FFFFFF : 0x20FFFFFF);
			}
			Component name = lode != null ? Lodestones.name(player, lode) : GravitasKit.name(move);
			int nameW = inner - 6;
			if (on >= 0) {
				Component key = gravitasKey(on);
				int keyW = this.font.width(key);
				graphics.text(this.font, key, d.x() + inner - 1 - keyW, ry + 3, on == this.openSlot ? COLOR_GOLD : COLOR_DIM, false);
				nameW -= keyW + 4;
			}
			line(graphics, name, d.x() + 5, ry + 3, nameW, on == this.openSlot ? COLOR_GOLD : lode != null ? LODE_COLOR : open ? COLOR_TEXT : COLOR_DIM);
			if (hot) {
				List<Component> detail = new ArrayList<>();
				boolean star = lode != null && Lodestones.grown(player) && !lode.staysPolestar();
				detail.add(Component.translatable("gravitas.jaymospowers." + id + (star ? ".grown" : "") + ".desc"));
				if (!open) {
					detail.add(Component.translatable("screen.jaymospowers.gravitas.needs", Component.translatable("screen.jaymospowers.heavy_blood.reach." + move.reach)));
				}
				if (on >= 0 && on != this.openSlot) {
					detail.add(Component.translatable("screen.jaymospowers.gravitas.swap", gravitasKey(on)));
				}
				UiStyle.hover(graphics, this.font, name, detail, mouseX, mouseY);
			}
		}
		if (bar) {
			UiStyle.scrollbar(graphics, d.x() + d.w() - 4, d.y() + 2, d.h() - 4, d.rows(), d.moves().size(), this.dropScroll);
		}
	}

	/**
	 * The Gravitas page (Andy's picks, 2026-12-24): what sits on each of the eight keys (R, G, V, B, and Sneak with each), how strong
	 * each move has grown, and what comes next. A click on one opens a drop-down of every move unlocked ({@link #drop()}), a right
	 * click empties it, and the Defaults button puts them all back.
	 */
	private void gravitas(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		Player player = this.minecraft.player;
		if (player == null) {
			return;
		}
		var kit = GravitasKit.of(player);
		if (this.starButton != null) {
			this.starButton.setMessage(starLabel());
		}
		int x = cx() + 4, y = cy() + 4, w = canvasW() - 8;
		int reach = GravitasKit.reach(player);
		wrapped(graphics, Component.translatable("screen.jaymospowers.gravitas.intro",
			Component.translatable("screen.jaymospowers.heavy_blood.reach." + Mth.clamp(reach, 0, 4))), x, y, w, 2, COLOR_DIM);
		y += 22;
		Component hoverTitle = null;
		List<Component> hover = new ArrayList<>();
		// what comes next, and how near it is
		var next = GravitasKit.next(player);
		var waiting = GravitasKit.nextAny(player);
		int learned = kit.learned();
		int[] at = GravitasKit.LEARN_AT;
		if (waiting == null) {
			// (one thing is left then, and it comes the way they did)
			boolean asleep = !WholeGold.has(player);
			line(graphics, !asleep ? Component.translatable("screen.jaymospowers.gravitas.all")
				: WholeGold.waking(player) ? Component.translatable("screen.jaymospowers.gravitas.waking", WholeGold.name(), Component.translatable("gravitas.jaymospowers.whole_gold.wakes"))
				: Component.translatable("screen.jaymospowers.gravitas.wait", WholeGold.name(), Component.translatable("screen.jaymospowers.heavy_blood.reach.4")), x, y, w,
				asleep && !WholeGold.waking(player) ? COLOR_DIM : COLOR_GOLD);
			bar(graphics, x, y + 10, w, 1.0F, COLOR_GOLD);
		} else if (learned < at.length) {
			float from = learned == 0 ? 0 : at[learned - 1], to = at[learned];
			float progress = Mth.clamp((kit.points() - from) / Math.max(1.0F, to - from), 0.0F, 1.0F);
			Component text = next != null
				? Component.translatable("screen.jaymospowers.gravitas.next", GravitasKit.name(next), Math.round(progress * 100.0F))
				: Component.translatable("screen.jaymospowers.gravitas.wait", GravitasKit.name(waiting),
					Component.translatable("screen.jaymospowers.heavy_blood.reach." + waiting.reach));
			var waking = GravitasKit.waking(player);
			if (waking != null) {
				text = Component.translatable("screen.jaymospowers.gravitas.waking", GravitasKit.name(waking), Component.translatable("gravitas.jaymospowers." + waking.id() + ".wakes"));
			}
			line(graphics, text, x, y, w, waking != null ? COLOR_GOLD : next != null ? COLOR_TEXT : COLOR_DIM);
			bar(graphics, x, y + 10, w, progress, COLOR_GOLD);
			if (over(mouseX, mouseY, x, y - 1, w, 16)) {
				hoverTitle = Component.translatable("screen.jaymospowers.tab.gravitas");
				hover.add(Component.translatable("screen.jaymospowers.gravitas.learn_tip"));
			}
		}
		y += 22;
		line(graphics, Component.translatable("screen.jaymospowers.gravitas.keys"), gravitasX(0), y, gravitasW(), COLOR_DIM);
		line(graphics, Component.translatable("screen.jaymospowers.gravitas.sneak_keys"), gravitasX(4), y, gravitasW(), COLOR_DIM);
		boolean lodestone = Lodestones.is(player);
		if (this.defaultsButton != null) {
			this.defaultsButton.active = !kit.slots().equals(GravitasKit.defaults(kit, lodestone));
		}
		boolean grown = Lodestones.grown(player);
		for (int slot = 0; slot < GravitasKit.SLOTS; slot++) {
			int sx = gravitasX(slot), sy = gravitasY(slot);
			// a small arrow: there's a list to open
			for (int i = 0; i < 3; i++) {
				graphics.fill(sx + gravitasW() - 7 + i, sy + 8 + i, sx + gravitasW() - 2 - i, sy + 9 + i, slot == this.openSlot ? COLOR_GOLD : COLOR_DIM);
			}
			var lode = lodestone ? kit.lode(slot) : null;
			if (lode != null) {
				// a lodestone's: Polestar's kit, as strong as the alien's (Lodestar's over the shoulder)
				if (over(mouseX, mouseY, sx, sy, gravitasW(), SLOT)) {
					graphics.fill(sx, sy, sx + gravitasW(), sy + SLOT, 0x20FFFFFF);
				}
				well(graphics, sx, sy);
				graphics.centeredText(this.font, JaymosPowersClient.keyMapping(PowerKey.byIndex(slot % 4)).getTranslatedKeyMessage(), sx + SLOT / 2, sy + 5,
					LODE_COLOR);
				int tx = sx + SLOT + 3, tw = gravitasW() - SLOT - 12;
				boolean star = grown && !lode.staysPolestar();
				line(graphics, Lodestones.name(player, lode), tx, sy + 1, tw, COLOR_TEXT);
				line(graphics, Component.translatable(star ? "screen.jaymospowers.gravitas.lodestar" : "screen.jaymospowers.gravitas.polestar"), tx, sy + 10, tw,
					LODE_COLOR);
				if (over(mouseX, mouseY, sx, sy, gravitasW(), SLOT)) {
					hover.clear();
					hoverTitle = Lodestones.name(player, lode);
					hover.add(Component.translatable("gravitas.jaymospowers." + lode.id() + (star ? ".grown" : "") + ".desc"));
					if (!star && !lode.staysPolestar()) {
						hover.add(Component.translatable("screen.jaymospowers.gravitas.grows", Component.translatable("gravitas.jaymospowers." + lode.id() + ".grown")));
					}
					hover.add(Component.translatable("screen.jaymospowers.gravitas.click"));
				}
				continue;
			}
			var move = kit.slot(slot);
			boolean open = move != null && move.reach <= reach;
			if (over(mouseX, mouseY, sx, sy, gravitasW(), SLOT)) {
				graphics.fill(sx, sy, sx + gravitasW(), sy + SLOT, 0x20FFFFFF);
			}
			well(graphics, sx, sy);
			PowerKey key = PowerKey.byIndex(slot % 4);
			graphics.centeredText(this.font, JaymosPowersClient.keyMapping(key).getTranslatedKeyMessage(), sx + SLOT / 2, sy + 5,
				move == null ? COLOR_DIM : open ? COLOR_GOLD : COLOR_DIM);
			int tx = sx + SLOT + 3, tw = gravitasW() - SLOT - 12;
			if (move == null) {
				line(graphics, Component.translatable("screen.jaymospowers.gravitas.empty"), tx, sy + 5, tw, COLOR_DIM);
			} else {
				int strength = Math.round(kit.strength(move) * 100.0F);
				line(graphics, GravitasKit.name(move), tx, sy + 1, tw, open ? COLOR_TEXT : COLOR_DIM);
				int slept = Math.round(com.jaymospowers.core.Rested.waiting(player, GravitasKit.WAITS_MOVE + "/" + move.id()) * 90.0F / GravitasKit.FULL);
				line(graphics, slept > 0 ? Component.translatable("screen.jaymospowers.gravitas.strength_waiting", strength, slept)
					: Component.translatable("screen.jaymospowers.gravitas.strength", strength), tx, sy + 10, tw, open ? COLOR_GOLD : COLOR_DIM);
			}
			if (over(mouseX, mouseY, sx, sy, gravitasW(), SLOT)) {
				hover.clear();
				if (move == null) {
					hoverTitle = Component.translatable("screen.jaymospowers.gravitas.empty");
				} else {
					hoverTitle = GravitasKit.name(move);
					hover.add(Component.translatable("gravitas.jaymospowers." + move.id() + ".desc"));
					boolean perfected = GravitasKit.perfected(player, move);
					hover.add(Component.translatable(perfected ? "screen.jaymospowers.gravitas.full" : "screen.jaymospowers.gravitas.full_later",
						Component.translatable("gravitas.jaymospowers." + move.id() + ".full")).withStyle(perfected ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.DARK_GRAY));
					if (!open) {
						hover.add(Component.translatable("screen.jaymospowers.gravitas.needs", Component.translatable("screen.jaymospowers.heavy_blood.reach." + move.reach)));
					}
				}
				hover.add(Component.translatable("screen.jaymospowers.gravitas.click"));
			}
		}
		int py = gravitasY(3) + SLOT + 6;
		if (WholeGold.has(player) && py + 9 <= cy() + canvasH()) {
			// C: All of It (a lodestone holds it)
			line(graphics, Component.translatable(lodestone ? "screen.jaymospowers.gravitas.whole_held" : "screen.jaymospowers.gravitas.whole",
				JaymosPowersClient.ultimateKey().getTranslatedKeyMessage(), WholeGold.name()), x, py, w, COLOR_GOLD);
			if (over(mouseX, mouseY, x, py - 1, w, 11)) {
				hoverTitle = WholeGold.name();
				hover.add(Component.translatable("gravitas.jaymospowers.whole_gold.desc"));
			}
			py += 11;
		}
		if (lodestone) {
			// C: Lodestar's pole, once the gold is over the shoulder
			if (py + 9 <= cy() + canvasH()) {
				line(graphics, Component.translatable(grown ? "screen.jaymospowers.gravitas.pole" : "screen.jaymospowers.gravitas.pole_waits",
					JaymosPowersClient.ultimateKey().getTranslatedKeyMessage()), x, py, w, grown ? LODE_COLOR : COLOR_DIM);
			}
		}
		if (hoverTitle != null) {
			UiStyle.hover(graphics, this.font, hoverTitle, hover, mouseX, mouseY);
		}
	}

	// ---------------------------------------------------------------- powers (creative)

	private int listRows() {
		return (canvasH() - 26) / ROW;
	}

	private void list(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		Power current = current();
		int rows = listRows();
		this.scroll = Mth.clamp(this.scroll, 0, Math.max(0, this.powers.size() - rows));
		for (int i = 0; i < rows && i + this.scroll < this.powers.size(); i++) {
			Power power = this.powers.get(i + this.scroll);
			int x = cx() + 2, y = cy() + 2 + i * ROW;
			boolean shown = power == this.selected;
			if (shown || over(mouseX, mouseY, x, y, canvasW() - 4, ROW)) {
				graphics.fill(x, y, x + canvasW() - 4, y + ROW, shown ? 0x40FFFFFF : 0x20FFFFFF);
			}
			if (shown) {
				graphics.fill(x, y, x + 2, y + ROW, accent(power));
			}
			graphics.item(power.icon(), x + 3, y + 1);
			line(graphics, power.name(), x + 22, y + 5, canvasW() - 30, power == current ? accent(power) : shown ? COLOR_TEXT : COLOR_DIM);
			if (over(mouseX, mouseY, x, y, canvasW() - 4, ROW)) {
				UiStyle.hover(graphics, this.font, power.name(), power.description(), mouseX, mouseY);
			}
		}
		if (this.chooseButton != null) {
			boolean active = this.selected == current;
			this.chooseButton.setMessage(Component.translatable(active ? "screen.jaymospowers.current" : "screen.jaymospowers.choose"));
			this.chooseButton.active = this.selected != null && !active;
		}
		if (this.clearButton != null) {
			this.clearButton.active = current != null;
		}
	}
}
