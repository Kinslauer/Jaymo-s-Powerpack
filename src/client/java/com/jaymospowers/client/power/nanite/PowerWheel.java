package com.jaymospowers.client.power.nanite;

import com.jaymospowers.power.nanite.Txt;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import com.jaymospowers.client.power.nanite.look.ScanPulse;
import com.jaymospowers.power.nanite.form.DecoyRules;
import com.jaymospowers.power.nanite.form.FormRules;
import com.jaymospowers.power.nanite.form.Gestures;
import com.jaymospowers.power.nanite.form.KineticRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SizeRules;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.server.NanoServer;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * The power wheel: hold its key (Left Alt unless you change it) and everything you can do in the form you're in sits
 * in a ring around the crosshair. Point at one and let go of the key to use it, or click it. A quick tap leaves the
 * wheel open until you pick one, press the key again or press Esc. What won't work right now is greyed out, and
 * pointing at it says why. You can keep moving while it's open; only the camera holds still.
 *
 * With enchantments soaked into your suit, the wheel has more pages (scroll, Tab or the arrow keys, or click their names
 * along the top): one for each part of you they work on (armor, hands, landing, blast). Picking one there switches it on
 * or off; switching one on switches off anything on the same part it can't go with (Sharpness and Smite, say).
 */
public final class PowerWheel extends Screen implements com.jaymospowers.client.WheelMode.Wheel {
	/**
	 * One thing on the wheel: what it's called, what it does, why it won't work right now (or null), its picture, and using
	 * it; for a suit enchantment, whether it's on ({@code lit}, null for everything else) and what picking it does.
	 */
	record Slot(String name, String does, @Nullable String whyNot, ItemStack icon, Runnable use, @Nullable String shortcut,
		@Nullable Boolean lit, @Nullable String note) {
		Slot(final String name, final String does, final @Nullable String whyNot, final ItemStack icon, final Runnable use) {
			this(name, does, whyNot, icon, use, null, null, null);
		}

		Slot(final String name, final String does, final @Nullable String whyNot, final ItemStack icon, final Runnable use, final @Nullable String shortcut) {
			this(name, does, whyNot, icon, use, shortcut, null, null);
		}

		/** The same, with how to do it without the wheel (shown under what it does, so the wheel teaches the quick way). */
		Slot quick(final @Nullable String how) {
			return new Slot(this.name, this.does, this.whyNot, this.icon, this.use, how, this.lit, this.note);
		}

		/** The same, greyed out, with why. */
		Slot blocked(final String why) {
			return new Slot(this.name, this.does, why, this.icon, this.use, this.shortcut, this.lit, this.note);
		}
	}

	/** One page of the wheel: your powers, or the suit enchantments on one part of you. */
	record Tab(String title, List<Slot> slots, SuitEnchants.@Nullable Part part) {
	}

	/** How far from the middle the pointer has to be before it points at anything (GUI pixels). */
	private static final int DEAD_ZONE = 16;
	/** A tap shorter than this (ticks) leaves the wheel open; held longer and let go pointing at nothing, it closes. */
	private static final int TAP = 8;
	private static final int SLOT = 22;
	private static final int AQUA = 0xFFD27FFF;

	private List<Tab> tabs;
	private int tab;
	/**
	 * The page last shown, by its title (Andy, 2026-12-12: "reopening a ] wheel should take you to the deepest menu you were
	 * at"): opened from the ] wheel, it opens on that page again while the page is still there.
	 */
	private static @Nullable String lastTab;
	private List<Slot> slots;
	private int hovered = -1;
	private int ticks;
	/** Still holding the key that opened it (letting go uses what you point at). */
	private boolean held = true;
	/** The key that opened it when that's not the wheel's own: the ] wheel's (its hint names it, and it closes it). */
	private @Nullable KeyMapping opener;

	private PowerWheel(final List<Tab> tabs) {
		super(Txt.t("wheel.title", "Power wheel"));
		this.tabs = tabs;
		this.tab = 0;
		this.slots = tabs.get(0).slots();
	}

	/** Opens the wheel with what you can do right now (and pages for your suit's enchantments, if it has any). */
	/** The ] key that opened this is still held down from opening it (its presses don't count till it's let go). */
	private boolean openerHeld;

	public static void open(final Minecraft minecraft, final LocalPlayer player) {
		open(minecraft, player, null);
	}

	/**
	 * The same, opened from another menu by {@code opener} (the ] wheel's Nanites slot): it stays open until a pick, a press
	 * of {@code opener} or Esc, and says so by that key's name, as the wheel's own key may be unbound (Andy's clip showed
	 * "press Not Bound again"). What's picked is what a tap of ] repeats ({@code WheelRepeat}).
	 */
	public static void open(final Minecraft minecraft, final LocalPlayer player, final @Nullable KeyMapping opener) {
		final List<Tab> tabs = tabsFor(player);
		if (tabs.isEmpty()) {
			NanoInput.label(Txt.s("wheel.all_off", "Every power is switched off (press %s)", NanoInput.MENU_KEY.getTranslatedKeyMessage().getString()));
			return;
		}
		final PowerWheel wheel = new PowerWheel(tabs);
		if (opener != null && lastTab != null) {
			for (int i = 0; i < tabs.size(); i++) {
				if (tabs.get(i).title().equals(lastTab)) {
					wheel.tab = i;
					wheel.slots = tabs.get(i).slots();
				}
			}
		}
		if (opener != null) {
			wheel.opener = opener;
			wheel.held = false;
			// (opened straight from holding ], the menu you were last in: that hold, and its key repeats, don't pick or close)
			final InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(opener);
			wheel.openerHeld = com.jaymospowers.client.HeldKeys.down(bound);
		}
		minecraft.gui.setScreen(wheel);
		if (!NanoSettings.wheelUsed) {
			NanoSettings.wheelUsed = true;
			NanoSettings.save();
		}
	}

	/** Turns to the page with this title, if there is one (for the tests' pictures). */
	public void show(final String title) {
		for (int i = 0; i < this.tabs.size(); i++) {
			if (this.tabs.get(i).title().equals(title)) {
				this.showTab(i);
				return;
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInGameUi() {
		return true;
	}

	@Override
	protected void init() {
		// opening a screen lets go of every key: the ones you're still holding down to move keep working, and a crouch or
		// sprint you toggled on stays on
		KeyMapping.restoreToggleStatesOnScreenClosed();
		for (KeyMapping key : moveKeys(this.minecraft)) {
			if (key == this.minecraft.options.keyShift && this.minecraft.options.toggleCrouch().get()
				|| key == this.minecraft.options.keySprint && this.minecraft.options.toggleSprint().get()) {
				continue;
			}
			final InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(key);
			if (com.jaymospowers.client.HeldKeys.readable(bound)) {
				key.setDown(com.jaymospowers.client.HeldKeys.down(bound));
			}
		}
	}

	private static KeyMapping[] moveKeys(final Minecraft minecraft) {
		return new KeyMapping[] {minecraft.options.keyUp, minecraft.options.keyDown, minecraft.options.keyLeft, minecraft.options.keyRight,
			minecraft.options.keyJump, minecraft.options.keyShift, minecraft.options.keySprint};
	}

	@Override
	public InputConstants.@org.jspecify.annotations.Nullable Key wheelKey() {
		return this.held ? KeyMappingHelper.getBoundKeyOf(NanoInput.WHEEL_KEY) : null;
	}

	@Override
	public void tick() {
		this.ticks++;
		if (this.openerHeld && this.opener != null) {
			final InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(this.opener);
			this.openerHeld = com.jaymospowers.client.HeldKeys.down(bound);
		}
		final LocalPlayer player = this.minecraft.player;
		if (player == null || !player.isAlive()) {
			this.onClose();
			return;
		}
		// what you can do changes as you go (you land, you're charged up, the decoy comes back, an enchantment goes on)
		final String showing = this.tabs.get(this.tab).title();
		this.tabs = tabsFor(player);
		if (this.tabs.isEmpty()) {
			this.onClose();
			return;
		}
		this.tab = 0;
		for (int i = 0; i < this.tabs.size(); i++) {
			if (this.tabs.get(i).title().equals(showing)) {
				this.tab = i;
			}
		}
		this.slots = this.tabs.get(this.tab).slots();
		if (this.held) {
			final InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(NanoInput.WHEEL_KEY);
			if (com.jaymospowers.client.WheelMode.letGo(bound)) {
				this.letGo();
			}
		}
	}

	/** You let go of the wheel's key: use what you point at. A quick tap pointing at nothing leaves the wheel open. */
	private void letGo() {
		this.held = false;
		if (this.hovered >= 0 && this.hovered < this.slots.size()) {
			this.choose(this.hovered);
		} else if (this.ticks > TAP) {
			this.onClose();
		}
	}

	private void choose(final int index) {
		if (index < 0 || index >= this.slots.size()) {
			this.onClose();
			return;
		}
		final Slot slot = this.slots.get(index);
		if (slot.whyNot() != null) {
			this.onClose();
			NanoInput.label(slot.whyNot());
			return;
		}
		// (Andy, 2026-12-10) a tap of ] does this again while the ] wheel's last pick is Nanites; (Andy, 2026-12-17) opened
		// from the ] wheel, it's only readied, for the next press of ] or the Wheel pick key (asked while this is still open)
		final String name = slot.name();
		final boolean readied = com.jaymospowers.client.WheelRepeat.arm("nanites", Component.literal(name), () -> repeat(name), this.opener != null);
		this.onClose();
		if (!readied) {
			slot.use().run();
		}
	}

	/** A pick named {@code name}, made again by a tap of ]: as it is now (it may not work right now, and says why). */
	private static void repeat(final String name) {
		final LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		for (Tab page : tabsFor(player)) {
			for (Slot slot : page.slots()) {
				if (slot.name().equals(name)) {
					if (slot.whyNot() != null) {
						NanoInput.label(slot.whyNot());
					} else {
						slot.use().run();
					}
					return;
				}
			}
		}
	}

	@Override
	public boolean keyPressed(final KeyEvent event) {
		if (NanoInput.WHEEL_KEY.matches(event) || this.opener != null && this.opener.matches(event)) {
			if (this.openerHeld && this.opener != null && this.opener.matches(event)) {
				return true;
			}
			if (!this.held) {
				this.choose(this.hovered); // opened with a tap: the key again uses what you point at (or just closes)
			}
			return true;
		}
		// the pages: Tab (Shift+Tab back), or the arrow keys
		if (event.key() == InputConstants.KEY_TAB || event.isRight() || event.isLeft()) {
			this.turn(event.isLeft() || event.key() == InputConstants.KEY_TAB && event.hasShiftDown() ? -1 : 1);
			return true;
		}
		for (KeyMapping key : moveKeys(this.minecraft)) {
			if (key.matches(event)) {
				key.setDown(true);
				return true;
			}
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(final KeyEvent event) {
		if (this.held && NanoInput.WHEEL_KEY.matches(event)) {
			this.letGo();
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT && com.jaymospowers.client.ActionWheelScreen.stepBack("nanites")) {
			// (Andy, 2026-12-11) opened from the ] wheel: a right click steps back out to it
			this.onClose();
			return true;
		}
		if (this.held && NanoInput.WHEEL_KEY.matchesMouse(event)) {
			return true;
		}
		final int page = this.tabAt(event.x(), event.y());
		if (page >= 0) {
			this.showTab(page);
			return true;
		}
		final int index = this.pointedAt(event.x(), event.y());
		if (index >= 0 && index < this.slots.size() && this.slots.get(index).lit() != null) {
			this.slots.get(index).use().run(); // an enchantment: switch it and stay open, to switch another
			return true;
		}
		this.choose(index);
		return true;
	}

	@Override
	public boolean mouseScrolled(final double mouseX, final double mouseY, final double scrollX, final double scrollY) {
		if (scrollY != 0.0) {
			this.turn(scrollY < 0.0 ? 1 : -1);
		}
		return true;
	}

	/** To the next page (or back a page), round and round. */
	private void turn(final int by) {
		if (this.tabs.size() > 1) {
			this.showTab(Math.floorMod(this.tab + by, this.tabs.size()));
		}
	}

	private void showTab(final int page) {
		if (page != this.tab && page >= 0 && page < this.tabs.size()) {
			this.tab = page;
			this.slots = this.tabs.get(page).slots();
			lastTab = this.tabs.get(page).title();
			this.hovered = -1;
			if (this.minecraft != null && this.minecraft.player != null) {
				this.minecraft.player.playSound(com.jaymospowers.core.RetroSounds.WHEEL_TICK, 0.25F, 1.0F);
			}
		}
	}

	/** The pages' names along the top: where each one is (x, y, width), for drawing and clicking. */
	private int[][] tabBoxes() {
		final int[][] boxes = new int[this.tabs.size()][];
		if (this.tabs.size() < 2) {
			return boxes;
		}
		int total = 0;
		for (Tab one : this.tabs) {
			total += this.font.width(one.title()) + 10;
		}
		total += 3 * (this.tabs.size() - 1);
		int x = this.width / 2 - total / 2;
		final int y = Math.max(2, this.height / 2 - this.radius() - SLOT / 2 - 18);
		for (int i = 0; i < this.tabs.size(); i++) {
			final int wide = this.font.width(this.tabs.get(i).title()) + 10;
			boxes[i] = new int[] {x, y, wide};
			x += wide + 3;
		}
		return boxes;
	}

	private int tabAt(final double mouseX, final double mouseY) {
		final int[][] boxes = this.tabBoxes();
		for (int i = 0; i < boxes.length; i++) {
			if (boxes[i] != null && mouseX >= boxes[i][0] && mouseX < boxes[i][0] + boxes[i][2] && mouseY >= boxes[i][1] && mouseY < boxes[i][1] + 13) {
				return i;
			}
		}
		return -1;
	}

	@Override
	public boolean mouseReleased(final MouseButtonEvent event) {
		if (this.held && NanoInput.WHEEL_KEY.matchesMouse(event)) {
			this.letGo();
			return true;
		}
		return super.mouseReleased(event);
	}

	/** The names on the wheel right now, clockwise from the top (for tests). */
	public List<String> names() {
		return this.slots.stream().map(Slot::name).toList();
	}

	/** The pages' names (for tests). */
	public List<String> tabNames() {
		return this.tabs.stream().map(Tab::title).toList();
	}

	/** Shows the page with this name (for tests). */
	public boolean showTab(final String title) {
		for (int i = 0; i < this.tabs.size(); i++) {
			if (this.tabs.get(i).title().equals(title)) {
				this.showTab(i);
				return true;
			}
		}
		return false;
	}

	/** Picks the slot with this name the way a click does (for tests). */
	public boolean click(final String name) {
		for (int i = 0; i < this.slots.size(); i++) {
			if (this.slots.get(i).name().equals(name)) {
				if (this.slots.get(i).lit() != null) {
					this.slots.get(i).use().run();
				} else {
					this.choose(i);
				}
				return true;
			}
		}
		return false;
	}

	/** What the slot with this name says it does, and why it can't be picked if it can't (for tests). */
	public @Nullable String describe(final String name) {
		for (Slot slot : this.slots) {
			if (slot.name().equals(name)) {
				return slot.does() + (slot.note() != null ? " " + slot.note() : "") + (slot.whyNot() != null ? " [" + slot.whyNot() + "]" : "");
			}
		}
		return null;
	}

	/** Where the slot with this name sits on screen (GUI pixels), or null if it isn't on the wheel (for tests). */
	public int @Nullable [] slotCenter(final String name) {
		for (int i = 0; i < this.slots.size(); i++) {
			if (this.slots.get(i).name().equals(name)) {
				final double angle = -Math.PI / 2.0 + Math.PI * 2.0 * i / this.slots.size();
				return new int[] {this.width / 2 + (int) Math.round(Math.cos(angle) * this.radius()),
					this.height / 2 + (int) Math.round(Math.sin(angle) * this.radius())};
			}
		}
		return null;
	}

	/** The slot the pointer is toward (by its direction from the middle), or -1 if it's still in the middle. */
	private int pointedAt(final double mouseX, final double mouseY) {
		final double dx = mouseX - this.width / 2.0;
		final double dy = mouseY - this.height / 2.0;
		if (dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE || this.slots.isEmpty()) {
			return -1;
		}
		double angle = Math.atan2(dy, dx) + Math.PI / 2.0; // 0 straight up, going clockwise
		if (angle < 0.0) {
			angle += Math.PI * 2.0;
		}
		return (int) Math.round(angle / (Math.PI * 2.0) * this.slots.size()) % this.slots.size();
	}

	private int radius() {
		return Math.max(48, Math.min(80, this.height / 2 - 52));
	}

	@Override
	public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		graphics.fill(0, 0, this.width, this.height, 0x28000000);
		this.minecraft.gui.hud.extractDeferredSubtitles();
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
		this.hovered = this.pointedAt(mouseX, mouseY);
		final int cx = this.width / 2;
		final int cy = this.height / 2;
		final int radius = this.radius();
		final int count = this.slots.size();
		final int[][] at = new int[count][];
		for (int i = 0; i < count; i++) {
			final double angle = -Math.PI / 2.0 + Math.PI * 2.0 * i / count;
			at[i] = new int[] {cx + (int) Math.round(Math.cos(angle) * radius), cy + (int) Math.round(Math.sin(angle) * radius)};
		}
		// the pages along the top (when there's more than one)
		final int[][] boxes = this.tabBoxes();
		for (int i = 0; i < boxes.length; i++) {
			if (boxes[i] == null) {
				continue;
			}
			final boolean showing = i == this.tab;
			graphics.fill(boxes[i][0], boxes[i][1], boxes[i][0] + boxes[i][2], boxes[i][1] + 13, showing ? 0xF05D2070 : 0xC0182024);
			graphics.outline(boxes[i][0], boxes[i][1], boxes[i][2], 13, showing ? AQUA : 0xFF3A4A52);
			graphics.centeredText(this.font, this.tabs.get(i).title(), boxes[i][0] + boxes[i][2] / 2, boxes[i][1] + 3, showing ? AQUA : 0xFFA0A8B0);
		}
		// the boxes, then the pictures in them, then a veil over the ones that won't work right now (or are switched off)
		for (int i = 0; i < count; i++) {
			final Slot slot = this.slots.get(i);
			final boolean on = i == this.hovered;
			final boolean lit = Boolean.TRUE.equals(slot.lit());
			final int x = at[i][0] - SLOT / 2;
			final int y = at[i][1] - SLOT / 2;
			graphics.fill(x, y, x + SLOT, y + SLOT, on ? (slot.whyNot() == null ? 0xF05D2070 : 0xF0503030) : lit ? 0xE83D1648 : 0xE8182024);
			graphics.outline(x, y, SLOT, SLOT, on ? (slot.whyNot() == null ? AQUA : 0xFFD08080) : lit ? 0xFF923FBF : 0xFF3A4A52);
		}
		for (int i = 0; i < count; i++) {
			graphics.item(this.slots.get(i).icon(), at[i][0] - 8, at[i][1] - 8);
		}
		graphics.nextStratum();
		for (int i = 0; i < count; i++) {
			final Slot slot = this.slots.get(i);
			if (slot.whyNot() != null || Boolean.FALSE.equals(slot.lit())) {
				final int x = at[i][0] - SLOT / 2 + 1;
				final int y = at[i][1] - SLOT / 2 + 1;
				graphics.fill(x, y, x + SLOT - 2, y + SLOT - 2, slot.whyNot() != null ? 0xA0182024 : 0x90182024);
			}
			if (Boolean.TRUE.equals(slot.lit())) {
				// on: a little light in the corner
				final int x = at[i][0] + SLOT / 2 - 5;
				final int y = at[i][1] - SLOT / 2 + 2;
				graphics.fill(x, y, x + 3, y + 3, AQUA);
			}
		}
		// the name of the one you point at, by its box, and what it does (or why not) in the middle
		final String key = (this.opener != null ? this.opener : NanoInput.WHEEL_KEY).getTranslatedKeyMessage().getString();
		final List<FormattedCharSequence> lines = new ArrayList<>();
		final int wide = Math.min(radius * 2 - SLOT * 2 - 8, 140);
		final String title;
		final int titleColor;
		final Tab page = this.tabs.get(this.tab);
		// an enchantment page: the name (and on or off) in the middle, what it does in a panel beside the ring when there's
		// room for one (there's more to say than fits in the middle)
		final int panelLeft = cx + radius + SLOT / 2 + 10;
		final int panelWide = Math.min(170, this.width - panelLeft - 8);
		final boolean panel = page.part() != null && panelWide >= 90;
		final List<FormattedCharSequence> side = new ArrayList<>();
		if (this.hovered >= 0 && this.hovered < count) {
			final Slot slot = this.slots.get(this.hovered);
			title = slot.name();
			titleColor = slot.whyNot() == null && !Boolean.FALSE.equals(slot.lit()) ? AQUA : 0xFFD0D0D0;
			if (panel) {
				lines.addAll(this.font.split((Boolean.TRUE.equals(slot.lit()) ? Txt.t("wheel.on", "On") : Txt.t("wheel.off", "Off"))
					.withColor(Boolean.TRUE.equals(slot.lit()) ? 0xD27FFF : 0xA0A0A0), wide));
				side.addAll(this.font.split(Component.literal(slot.does()), panelWide));
				if (slot.note() != null) {
					side.add(FormattedCharSequence.EMPTY);
					side.addAll(this.font.split(Component.literal(slot.note()).withColor(Boolean.TRUE.equals(slot.lit()) ? 0xD27FFF : 0xC8B0FF), panelWide));
				}
			} else {
				lines.addAll(this.font.split(Component.literal(slot.does()), wide));
				if (slot.note() != null) {
					lines.addAll(this.font.split(Component.literal(slot.note()).withColor(Boolean.TRUE.equals(slot.lit()) ? 0xD27FFF : 0xC8B0FF), wide));
				}
			}
			if (slot.whyNot() != null) {
				lines.addAll(this.font.split(Component.literal(slot.whyNot()).withColor(0xFFB0B0), wide));
			}
			if (slot.shortcut() != null) {
				lines.addAll(this.font.split(Txt.t("wheel.quick_way", "Quick way: %s", slot.shortcut()).withColor(0x9AA8B0), wide));
			}
		} else if (page.part() != null) {
			title = page.title();
			titleColor = 0xFFC8A0FF;
			final String how = this.held ? Txt.s("wheel.how_switch_held", "Point at one and let go of %s to switch it on or off", key)
				: Txt.s("wheel.how_switch_click", "Click one to switch it on or off");
			if (panel) {
				lines.addAll(this.font.split(Txt.t("wheel.suit_enchantments", "Suit enchantments"), wide));
				side.addAll(this.font.split(Component.literal(partWhere(page.part())), panelWide));
				side.add(FormattedCharSequence.EMPTY);
				side.addAll(this.font.split(Component.literal(how).withColor(0x9AA8B0), panelWide));
				side.addAll(this.font.split(Component.literal(nextPage()).withColor(0x9AA8B0), panelWide));
			} else {
				lines.addAll(this.font.split(Component.literal(partWhere(page.part())), wide));
				lines.addAll(this.font.split(Component.literal(how).withColor(0x9AA8B0), wide));
				lines.addAll(this.font.split(Component.literal(nextPage()).withColor(0x9AA8B0), wide));
			}
		} else {
			title = Txt.s("wheel.title", "Power wheel");
			titleColor = AQUA;
			lines.addAll(this.font.split((this.held ? Txt.t("wheel.how_use_held", "Point at one and let go of %s to use it", key)
				: Txt.t("wheel.how_use_click", "Click one, or press %s again to close", key)), wide));
			if (this.tabs.size() > 1) {
				lines.addAll(this.font.split(Txt.t("wheel.scroll_for_enchantments", "Scroll for your suit's enchantments").withColor(0xC8A0FF), wide));
			}
		}
		final int lineHeight = this.font.lineHeight + 1;
		int y = cy - (lineHeight * (lines.size() + 1)) / 2;
		int textWide = this.font.width(title);
		for (FormattedCharSequence line : lines) {
			textWide = Math.max(textWide, this.font.width(line));
		}
		graphics.fill(cx - textWide / 2 - 4, y - 3, cx + textWide / 2 + 4, y + lineHeight * (lines.size() + 1) + 1, 0x90000000);
		graphics.centeredText(this.font, title, cx, y, titleColor);
		y += lineHeight;
		for (FormattedCharSequence line : lines) {
			graphics.centeredText(this.font, line, cx, y, 0xFFFFFFFF);
			y += lineHeight;
		}
		if (!side.isEmpty()) {
			int sideWide = 0;
			for (FormattedCharSequence line : side) {
				sideWide = Math.max(sideWide, this.font.width(line));
			}
			int sy = cy - lineHeight * side.size() / 2;
			graphics.fill(panelLeft - 5, sy - 5, panelLeft + sideWide + 5, sy + lineHeight * side.size() + 3, 0xE8101418);
			graphics.outline(panelLeft - 5, sy - 5, sideWide + 10, lineHeight * side.size() + 8, 0xFF3A4A52);
			for (FormattedCharSequence line : side) {
				graphics.text(this.font, line, panelLeft, sy, 0xFFFFFFFF);
				sy += lineHeight;
			}
		}
	}

	private static String nextPage() {
		return Txt.s("wheel.next_page", "Scroll (or press Tab) for the next page.");
	}

	/** Where a page's enchantments work, in a line. */
	private static String partWhere(final SuitEnchants.Part part) {
		return switch (part) {
			case ARMOR -> Txt.s("wheel.part_where.armor", "On the suit's armor pieces, while the suit is on.");
			case HANDS -> Txt.s("wheel.part_where.hands", "On your empty hand: its tools when you dig, its blade when you hit.");
			case LANDING -> Txt.s("wheel.part_where.landing", "On the superhero landing (hold crouch as you land a big fall).");
			case BLAST -> Txt.s("wheel.part_where.blast", "On the kinetic blast (and the charge it builds up).");
		};
	}

	/** The wheel's pages: your powers, then the suit's enchantments, a page for each part of you that has some. */
	static List<Tab> tabsFor(final LocalPlayer player) {
		final List<Tab> tabs = new ArrayList<>();
		final List<Slot> pod = podSlots(player);
		if (!pod.isEmpty()) {
			tabs.add(new Tab(Txt.s("wheel.tab.pod", "Pod"), pod, null));
		}
		if (!NanoAttachments.get(player).absorbed()) {
			return tabs; // (the swarm resting out of you: the pod page alone)
		}
		final List<Slot> powers = slotsFor(player);
		if (!powers.isEmpty()) {
			tabs.add(new Tab(Txt.s("wheel.tab.powers", "Powers"), powers, null));
		}
		final List<Slot> pieces = pieceSlots(player);
		if (!pieces.isEmpty()) {
			tabs.add(new Tab(Txt.s("wheel.tab.suit", "Suit"), pieces, null));
		}
		final List<Slot> inside = insideSlots(player);
		if (!inside.isEmpty()) {
			tabs.add(new Tab(Txt.s("wheel.tab.inside", "Inside"), inside, null));
		}
		final List<Slot> takeOut = takeOutSlots(player);
		if (!takeOut.isEmpty()) {
			tabs.add(new Tab(Txt.s("wheel.tab.take_out", "Take out"), takeOut, null));
		}
		if (NanoAttachments.get(player).absorbed()) {
			tabs.add(new Tab(Txt.s("wheel.tab.gathering", "Gathering"), gatherSlots(player), null));
			tabs.add(new Tab(Txt.s("wheel.tab.growth", "Growth"), growthSlots(player), null));
			for (SuitEnchants.Part part : SuitEnchants.Part.values()) {
				final List<Slot> enchantments = enchantSlots(player, part);
				if (!enchantments.isEmpty()) {
					tabs.add(new Tab(part.title(), enchantments, part));
				}
			}
		}
		return tabs;
	}

	/**
	 * The pod page, while your swarm rests out of you (Andy's nanite suit picks a1, f9): call it from its chamber to you, send it to
	 * the friend you're aiming at (it pours a sealed helmet and chest on them), or call it back off them.
	 */
	static List<Slot> podSlots(final LocalPlayer player) {
		final List<Slot> slots = new ArrayList<>();
		if (NanoAttachments.get(player).absorbed()) {
			return slots;
		}
		final int where = com.jaymospowers.power.nanite.chamber.NaniteChamber.status(player);
		final ItemStack pod = icon(com.jaymospowers.power.nanite.chamber.Chambers.POD);
		switch (where) {
			case com.jaymospowers.power.nanite.chamber.NaniteChamber.HOME -> {
				slots.add(new Slot(Txt.s("wheel.pod_call", "Call the pod"),
					Txt.s("wheel.pod_call.does", "Your swarm launches from its chamber in a pod, flies to you and docks on your back."), null, pod,
					() -> act(NanoPayloads.Action.POD_CALL)));
				slots.add(new Slot(Txt.s("wheel.pod_send", "Send it to them"),
					Txt.s("wheel.pod_send.does", "Aim at a friend (a player, or a villager who trusts you): the pod pours a sealed helmet and chest on them that catch their falls, until you call it back."),
					null, icon(Items.IRON_HELMET), () -> act(NanoPayloads.Action.POD_SEND)));
			}
			case com.jaymospowers.power.nanite.chamber.NaniteChamber.LENT -> slots.add(new Slot(Txt.s("wheel.pod_recall", "Call it back"),
				Txt.s("wheel.pod_recall.does", "The suit pours off your friend and flies back to you."), null, pod,
				() -> act(NanoPayloads.Action.POD_RECALL)));
			case com.jaymospowers.power.nanite.chamber.NaniteChamber.FLYING -> slots.add(new Slot(Txt.s("wheel.pod_flying", "The pod is flying"),
				Txt.s("wheel.pod_flying.does", "Your swarm is in the air."), Txt.s("wheel.pod_flying.why", "It's on its way"), pod, () -> {
				}));
			default -> {
			}
		}
		return slots;
	}

	/** The suit page: each piece called on or off by itself (SuitCall), standing, moving or falling. */
	static List<Slot> pieceSlots(final LocalPlayer player) {
		final List<Slot> slots = new ArrayList<>();
		final com.jaymospowers.power.nanite.form.NanoState state = NanoAttachments.get(player);
		if (!state.suited() && !state.feature(NanoFeatures.SUIT)) {
			return slots;
		}
		final int on = state.suited() ? NanoAttachments.suitPieces(player) : 0;
		final Item[] icons = {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS, Items.LEATHER, Items.FIREWORK_ROCKET};
		final int[] bits = {1, 2, 4, 8, NanoAttachments.SUIT_GLOVES, NanoAttachments.SUIT_FLIGHT};
		final String[] does = {
			Txt.s("wheel.suit_helmet.does", "The helmet by itself: its display, night vision and air."),
			Txt.s("wheel.suit_chest.does", "The chest plates by themselves, poured out from your chest."),
			Txt.s("wheel.suit_legs.does", "The leg plates by themselves."),
			Txt.s("wheel.suit_boots.does", "The boots by themselves. Called in a fall, their jets catch you."),
			Txt.s("wheel.suit_gloves.does", "The gloves by themselves, over the hands and forearms."),
			Txt.s("wheel.suit_flight.does", "Just the boots and gloves, for flying and thrusting. Called in the air, the jets light at once.")};
		for (int i = 0; i < bits.length; i++) {
			final int bit = bits[i];
			final int action = NanoPayloads.Action.SUIT_HELMET + i;
			final String name = com.jaymospowers.power.nanite.server.SuitCall.name(bit).getString();
			final boolean worn = (on & bit) == bit;
			slots.add(new Slot(worn ? Txt.s("wheel.piece_off", "%s off", name) : Txt.s("wheel.piece_on", "%s on", name), does[i], null,
				icon(icons[i]), () -> act(action), null, worn, null).quick(press(NanoInput.PIECE_KEYS[i])));
		}
		return slots;
	}

	/**
	 * What's inside you (see Inside): take in what you're holding, form each thing in your hand (or put it away again), and
	 * open the pocket. Taking things out for good has its own page.
	 */
	static List<Slot> insideSlots(final LocalPlayer player) {
		final List<Slot> slots = new ArrayList<>();
		final com.jaymospowers.power.nanite.form.NanoState state = NanoAttachments.get(player);
		final com.jaymospowers.power.nanite.form.Inside inside = com.jaymospowers.power.nanite.form.Inside.of(player);
		if (inside.isEmpty() && !state.feature(NanoFeatures.TOOLS)) {
			return slots;
		}
		final com.jaymospowers.power.nanite.form.InsideLook look = com.jaymospowers.power.nanite.form.InsideLook.of(player);
		final ItemStack held = player.getMainHandItem().isEmpty() ? player.getOffhandItem() : player.getMainHandItem();
		final String crouched = NanoInput.SUIT_KEY.isUnbound() ? null : Txt.s("wheel.inside.gesture", "crouch + %s", key(NanoInput.SUIT_KEY));
		if (com.jaymospowers.power.nanite.server.InsideHand.is(held)) {
			slots.add(new Slot(Txt.s("wheel.inside.put_away", "Put it away"),
				Txt.s("wheel.inside.put_away.does", "%s goes back inside you.", held.getHoverName().getString()), null, held.copy(),
				() -> inside(NanoPayloads.InsideAct.KEY, 0)).quick(crouched));
		} else {
			final com.jaymospowers.power.nanite.form.InsideKind kind = com.jaymospowers.power.nanite.form.InsideKind.of(held);
			final ItemStack had = kind == null ? ItemStack.EMPTY : inside.get(kind);
			slots.add(new Slot(Txt.s("wheel.inside.take_in", "Take it in"),
				kind == null ? Txt.s("wheel.inside.take_in.does", "The tool, weapon, shield, bow, shulker box, elytra or lightning rod you're holding breaks into cubes and goes into you.")
					: had.isEmpty() ? Txt.s("wheel.inside.take_in.held", "%s breaks into cubes and goes into you.", held.getHoverName().getString())
					: Txt.s("wheel.inside.take_in.swap", "%s goes into you, and %s comes out.", held.getHoverName().getString(), had.getHoverName().getString()),
				kind != null ? null : held.isEmpty() ? Txt.s("wheel.inside.take_in.empty", "Hold something for them to take in")
					: Txt.s("wheel.inside.take_in.wont", "Your nanites can't take that in"),
				kind != null ? held.copy() : icon(com.jaymospowers.power.nanite.item.NanoItems.NANITES),
				() -> inside(NanoPayloads.InsideAct.TAKE_IN, 0)).quick(crouched));
		}
		for (com.jaymospowers.power.nanite.form.InsideKind kind : com.jaymospowers.power.nanite.form.InsideKind.values()) {
			final ItemStack stack = inside.get(kind);
			if (stack.isEmpty()) {
				continue;
			}
			final String name = stack.getHoverName().getString();
			if (kind == com.jaymospowers.power.nanite.form.InsideKind.ELYTRA) {
				final boolean worn = FormRules.elytraInside(player).isEmpty();
				slots.add(new Slot(name, Txt.s("wheel.inside.elytra.does", "Your glider flies as it does, and %s in the air boosts it.",
					key(Minecraft.getInstance().options.keySprint)), worn ? Txt.s("wheel.inside.elytra.worn", "Worn out: mend it to fly on it again")
					: Txt.s("wheel.inside.elytra.why_not", "It works from inside you: jump in the air to open it"), stack.copy(), () -> { }, null, null,
					stack.isDamageableItem() ? Txt.s("wheel.inside.uses", "%s of %s uses left.", stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()) : null));
				continue;
			}
			if (kind == com.jaymospowers.power.nanite.form.InsideKind.LIGHTNING_ROD) {
				final boolean drawing = state.switchedOn(NanoFeatures.LIGHTNING);
				slots.add(new Slot(Txt.s("wheel.inside.lightning", "Draw lightning"), Txt.s("wheel.inside.lightning.does",
					"In a thunderstorm, out under the sky, lightning near you strikes you instead: the rod grounds it, and it overcharges you."
						+ " Off: the rod only grounds what happens to hit you."), null, stack.copy(),
					() -> NanoInput.send(new NanoPayloads.Toggle(NanoFeatures.LIGHTNING, !drawing)), null, drawing,
					drawing ? Txt.s("wheel.enchant_on", "On: pick it to switch it off.") : Txt.s("wheel.enchant_off", "Off: pick it to switch it on.")));
				continue;
			}
			if (!kind.forms()) {
				slots.add(new Slot(Txt.s("wheel.inside.pocket", "Open %s", name),
					Txt.s("wheel.inside.pocket.does", "The box inside you, opened wherever you are."), null, stack.copy(),
					() -> inside(NanoPayloads.InsideAct.POCKET, 0)));
				continue;
			}
			final boolean out = look.out(kind);
			slots.add(new Slot(name, kind == com.jaymospowers.power.nanite.form.InsideKind.SHIELD
				? Txt.s("wheel.inside.shield.does", "Your nanites print it on your free arm, and it's as strong as the real one.")
				: Txt.s("wheel.inside.form.does", "Your nanites print it in your hand, and it's as strong as the real one."), null, stack.copy(),
				() -> inside(NanoPayloads.InsideAct.FORM, kind.ordinal()), null, out ? Boolean.TRUE : null,
				out ? Txt.s("wheel.inside.is_out", "Out now: pick it to put it away.")
					: stack.isDamageableItem() ? Txt.s("wheel.inside.uses", "%s of %s uses left.", stack.getMaxDamage() - stack.getDamageValue(), stack.getMaxDamage()) : null));
		}
		return slots;
	}

	/** Taking things out for good, each on its own, and whether they stay with the nanites when those come out. */
	static List<Slot> takeOutSlots(final LocalPlayer player) {
		final List<Slot> slots = new ArrayList<>();
		final com.jaymospowers.power.nanite.form.Inside inside = com.jaymospowers.power.nanite.form.Inside.of(player);
		for (com.jaymospowers.power.nanite.form.InsideKind kind : com.jaymospowers.power.nanite.form.InsideKind.values()) {
			final ItemStack stack = inside.get(kind);
			if (!stack.isEmpty()) {
				slots.add(new Slot(Txt.s("wheel.inside.take_out", "Take out %s", stack.getHoverName().getString()),
					Txt.s("wheel.inside.take_out.does", "The real thing, back in your hand or your inventory."), null, stack.copy(),
					() -> inside(NanoPayloads.InsideAct.TAKE_OUT, kind.ordinal())));
			}
		}
		if (!slots.isEmpty()) {
			final boolean keep = inside.keep();
			slots.add(new Slot(Txt.s("wheel.inside.keep", "Keep things with nanites"),
				Txt.s("wheel.inside.keep.does", "On: when your nanites come out as an item, what's inside them stays on that item. Off: it all comes out into your inventory."),
				null, icon(com.jaymospowers.power.nanite.item.NanoItems.NANITES), () -> inside(NanoPayloads.InsideAct.KEEP, keep ? 0 : 1), null, keep, null));
		}
		return slots;
	}

	/** What your nanites do with things lying around: draw them in, leave them, eat them; and how far your arm stretches. */
	static List<Slot> gatherSlots(final LocalPlayer player) {
		final List<Slot> slots = new ArrayList<>();
		slots.add(new Slot(Txt.s("wheel.gather.pickup", "What they pick up"), Txt.s("wheel.gather.pickup.does",
			"Every kind of thing there is: what your nanites draw in to you, what they leave alone, and what they eat."), null, icon(Items.HOPPER),
			() -> Minecraft.getInstance().gui.setScreen(new com.jaymospowers.client.power.nanite.pickup.PickupScreen(null))));
		slots.add(gatherSwitch(player, NanoFeatures.PULL, Txt.s("wheel.gather.pull", "Drops come to you"),
			Txt.s("wheel.gather.pull.does", "What's lying within 3 blocks comes to you along a thread of cubes. Never what a person dropped or owns."), Items.STRING));
		slots.add(gatherSwitch(player, NanoFeatures.JUNK, Txt.s("wheel.gather.junk", "Eat junk"),
			Txt.s("wheel.gather.junk.does", "You keep one stack of each kind of junk. What you pick up past that, your nanites eat (cobblestone, dirt, gravel and such)."),
			Items.COBBLESTONE));
		slots.add(gatherSwitch(player, NanoFeatures.REACH, Txt.s("wheel.gather.reach", "Long reach"),
			Txt.s("wheel.gather.reach.does", "You reach blocks 2 farther off, to dig, build and use them. Not for hitting."), Items.SPYGLASS));
		return slots;
	}

	private static Slot gatherSwitch(final LocalPlayer player, final long bit, final String name, final String does, final net.minecraft.world.item.Item icon) {
		final boolean open = com.jaymospowers.power.nanite.form.NanoOpening.open(player, bit);
		final boolean on = open && NanoAttachments.get(player).switchedOn(bit);
		return new Slot(name, does, open ? null : Txt.s("wheel.gather.not_open", "Not open to you yet"), icon(icon),
			() -> NanoInput.send(new NanoPayloads.Toggle(bit, !on)), null, on,
			on ? Txt.s("wheel.enchant_on", "On: pick it to switch it off.") : Txt.s("wheel.enchant_off", "Off: pick it to switch it on."));
	}

	private static void inside(final int act, final int value) {
		NanoInput.send(new NanoPayloads.InsideAct(act, value));
	}

	/**
	 * The growth page: the five things your nanites grow by eating (Upgrades), what each does now and would do next, and what
	 * that takes. Picking one feeds it from anywhere in your inventory.
	 */
	static List<Slot> growthSlots(final LocalPlayer player) {
		final List<Slot> slots = new ArrayList<>();
		final int packed = com.jaymospowers.power.nanite.form.Upgrades.of(player);
		for (com.jaymospowers.power.nanite.form.Upgrades.Track track : com.jaymospowers.power.nanite.form.Upgrades.Track.values()) {
			final int level = com.jaymospowers.power.nanite.form.Upgrades.level(packed, track);
			final String plain = com.jaymospowers.power.nanite.server.UpgradeServer.name(track).getString();
			final String name = level > 0 ? plain + " " + com.jaymospowers.power.nanite.server.UpgradeServer.roman(level) : plain;
			final String now = com.jaymospowers.power.nanite.server.UpgradeServer.effect(track, level).getString();
			final Item food = track.nextFood(level);
			final ItemStack picture = icon(food != null ? food : track.food);
			picture.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, level > 0);
			if (food == null) {
				slots.add(new Slot(name, Txt.s("wheel.growth.now", "Now: %s.", now), null, picture, () -> { }, null, null,
					Txt.s("wheel.growth.best", "As good as it gets.")));
				continue;
			}
			final int cost = track.nextCost(level);
			final int have = player.getInventory().countItem(food);
			final String fed = new ItemStack(food).getHoverName().getString();
			final String next = com.jaymospowers.power.nanite.server.UpgradeServer.effect(track, level + 1).getString();
			slots.add(new Slot(name, Txt.s("wheel.growth.does", "Now: %s. Next: %s.", now, next),
				have >= cost || player.isCreative() ? null : Txt.s("wheel.growth.why_not", "Needs %s %s (you have %s)", cost, fed, have), picture,
				() -> act(NanoPayloads.Action.GROW + track.ordinal()),
				Txt.s("wheel.growth.gesture", "crouch + %s holding it", key(NanoInput.SUIT_KEY)), null,
				Txt.s("wheel.growth.feed", "Pick it to feed them %s %s (you have %s).", cost, fed, have)));
		}
		return slots;
	}

	/** The suit's enchantments that work on this part of you, in the game's order (ones that clash sit side by side). */
	static List<Slot> enchantSlots(final LocalPlayer player, final SuitEnchants.Part part) {
		final ItemEnchantments all = SuitEnchants.of(player);
		final List<Holder<Enchantment>> mine = new ArrayList<>();
		for (Holder<Enchantment> enchantment : all.keySet()) {
			if (SuitEnchants.part(enchantment) == part) {
				mine.add(enchantment);
			}
		}
		mine.sort(java.util.Comparator.comparingInt(SuitEnchants::order).thenComparing(one -> one.value().description().getString()));
		final List<Slot> slots = new ArrayList<>();
		for (Holder<Enchantment> enchantment : mine) {
			final boolean on = SuitEnchants.isOn(player, enchantment);
			final String name = Enchantment.getFullname(enchantment, all.getLevel(enchantment)).getString();
			String note;
			if (on) {
				note = Txt.s("wheel.enchant_on", "On: pick it to switch it off.");
			} else {
				final List<String> clashing = new ArrayList<>();
				for (Holder<Enchantment> other : mine) {
					if (SuitEnchants.clash(other, enchantment) && SuitEnchants.isOn(player, other)) {
						clashing.add(other.value().description().getString());
					}
				}
				note = clashing.isEmpty() ? Txt.s("wheel.enchant_off", "Off: pick it to switch it on.")
					: Txt.s("wheel.enchant_off_clash", "Off: pick it to switch it on, and %s goes off (they can't both be on).",
						String.join(Txt.s("list.and", " and "), clashing));
			}
			if (part == SuitEnchants.Part.ARMOR && !NanoAttachments.get(player).suited()) {
				note += Txt.s("wheel.enchant_suit_on", " It works while the suit is on.");
			}
			slots.add(new Slot(name, SuitEnchants.does(enchantment), null, enchantIcon(enchantment, on),
				() -> NanoInput.send(new NanoPayloads.SuitEnchant(enchantment, !on)), null, on, note));
		}
		return slots;
	}

	/** A picture for each enchantment, glinting while it's on (an enchanted book for ones the wheel doesn't know). */
	private static ItemStack enchantIcon(final Holder<Enchantment> enchantment, final boolean on) {
		final Item item = enchantment.unwrapKey().map(ICONS::get).orElse(Items.ENCHANTED_BOOK);
		final ItemStack icon = new ItemStack(item);
		icon.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, on);
		return icon;
	}

	private static final java.util.Map<net.minecraft.resources.ResourceKey<Enchantment>, Item> ICONS = java.util.Map.<net.minecraft.resources.ResourceKey<Enchantment>, Item>ofEntries(
		java.util.Map.entry(Enchantments.PROTECTION, Items.IRON_CHESTPLATE),
		java.util.Map.entry(Enchantments.FIRE_PROTECTION, Items.BLAZE_POWDER),
		java.util.Map.entry(Enchantments.BLAST_PROTECTION, Items.TNT),
		java.util.Map.entry(Enchantments.PROJECTILE_PROTECTION, Items.ARROW),
		java.util.Map.entry(Enchantments.THORNS, Items.CACTUS),
		java.util.Map.entry(Enchantments.RESPIRATION, Items.TURTLE_HELMET),
		java.util.Map.entry(Enchantments.AQUA_AFFINITY, Items.PRISMARINE_SHARD),
		java.util.Map.entry(Enchantments.SWIFT_SNEAK, Items.ECHO_SHARD),
		java.util.Map.entry(Enchantments.FEATHER_FALLING, Items.FEATHER),
		java.util.Map.entry(Enchantments.DEPTH_STRIDER, Items.NAUTILUS_SHELL),
		java.util.Map.entry(Enchantments.FROST_WALKER, Items.ICE),
		java.util.Map.entry(Enchantments.SOUL_SPEED, Items.SOUL_SAND),
		java.util.Map.entry(Enchantments.EFFICIENCY, Items.GOLDEN_PICKAXE),
		java.util.Map.entry(Enchantments.FORTUNE, Items.DIAMOND),
		java.util.Map.entry(Enchantments.SILK_TOUCH, Items.GLASS),
		java.util.Map.entry(Enchantments.SHARPNESS, Items.IRON_SWORD),
		java.util.Map.entry(Enchantments.SMITE, Items.BONE),
		java.util.Map.entry(Enchantments.BANE_OF_ARTHROPODS, Items.SPIDER_EYE),
		java.util.Map.entry(Enchantments.IMPALING, Items.TROPICAL_FISH),
		java.util.Map.entry(Enchantments.FIRE_ASPECT, Items.BLAZE_ROD),
		java.util.Map.entry(Enchantments.KNOCKBACK, Items.PISTON),
		java.util.Map.entry(Enchantments.LOOTING, Items.EMERALD),
		java.util.Map.entry(Enchantments.SWEEPING_EDGE, Items.GOLDEN_SWORD),
		java.util.Map.entry(Enchantments.UNBREAKING, Items.ANVIL),
		java.util.Map.entry(Enchantments.MENDING, Items.EXPERIENCE_BOTTLE),
		java.util.Map.entry(Enchantments.DENSITY, Items.HEAVY_CORE),
		java.util.Map.entry(Enchantments.BREACH, Items.CHAINMAIL_CHESTPLATE),
		java.util.Map.entry(Enchantments.WIND_BURST, Items.BREEZE_ROD),
		java.util.Map.entry(Enchantments.POWER, Items.BOW),
		java.util.Map.entry(Enchantments.PUNCH, Items.SLIME_BALL),
		java.util.Map.entry(Enchantments.FLAME, Items.FIRE_CHARGE),
		java.util.Map.entry(Enchantments.CHANNELING, Items.TRIDENT),
		java.util.Map.entry(Enchantments.QUICK_CHARGE, Items.CROSSBOW),
		java.util.Map.entry(Enchantments.MULTISHOT, Items.FIREWORK_STAR),
		java.util.Map.entry(Enchantments.PIERCING, Items.SPECTRAL_ARROW)
	);

	/**
	 * What's on the wheel in the form you're in: getting back to your own body first, then forms, then powers. Chilled
	 * (see ChillRules), the powers the cold stops still show, greyed out, so you can see what's waiting for you.
	 */
	static List<Slot> slotsFor(final LocalPlayer player) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.chilled()) {
			return slotsFor(player, state);
		}
		final java.util.Map<String, Slot> working = new java.util.LinkedHashMap<>();
		for (Slot slot : slotsFor(player, state)) {
			working.putIfAbsent(slot.name(), slot);
		}
		final String cold = Txt.s("wheel.busy.chilled", "Too cold: your nanites are chilled");
		final List<Slot> all = new ArrayList<>();
		for (Slot slot : slotsFor(player, state.withChill(0L))) {
			final Slot still = working.remove(slot.name());
			all.add(still != null ? still : slot.blocked(cold));
		}
		all.addAll(working.values());
		return all;
	}

	private static List<Slot> slotsFor(final LocalPlayer player, final NanoState state) {
		final NanoForm form = state.form();
		final List<Slot> slots = new ArrayList<>();
		final boolean grounded = player.onGround();
		final boolean wet = player.isInWater();
		final boolean riding = player.isPassenger();
		final String busy = riding ? Txt.s("wheel.busy.riding", "Not while riding something") : wet ? Txt.s("wheel.busy.water", "Not in water") : null;
		final String crouch = key(Minecraft.getInstance().options.keyShift);
		final String jump = key(Minecraft.getInstance().options.keyJump);

		// back to your own body
		switch (form) {
			case LEGS, RISEN -> slots.add(new Slot(Txt.s("wheel.own_legs", "Your own legs"), Txt.s("wheel.own_legs.does", "The nanites pour back into your own two legs."),
				null, icon(Items.LEATHER_BOOTS), () -> act(NanoPayloads.Action.LEGS)).quick(press(NanoInput.LEGS_KEY)));
			case SWARM -> slots.add(new Slot(Txt.s("wheel.pull_together", "Pull together"), Txt.s("wheel.back_into_body", "Back into your body."), null, icon(Items.AMETHYST_SHARD),
				() -> act(NanoPayloads.Action.UNSWARM)).quick(crouch + " + " + jump));
			case THRUST -> slots.add(new Slot(Txt.s("wheel.thrusters_off", "Thrusters off"), Txt.s("wheel.thrusters_off.does", "Cut the jets (the glider or a soft landing catches you)."), null,
				icon(Items.FIREWORK_ROCKET), () -> act(NanoPayloads.Action.UNTHRUST)).quick(Txt.s("wheel.twice", "%s twice", jump)));
			case MOB -> slots.add(new Slot(Txt.s("wheel.change_back", "Change back"), Txt.s("wheel.back_into_own_body", "Back into your own body."), null, icon(Items.PLAYER_HEAD),
				() -> act(NanoPayloads.Action.UNMOB)).quick(Txt.s("wheel.double_tap_away", "double-tap %s looking away", crouch)));
			case BLOCK -> slots.add(new Slot(Txt.s("wheel.change_back", "Change back"), Txt.s("wheel.back_into_own_body", "Back into your own body."), null, icon(Items.PLAYER_HEAD),
				() -> act(NanoPayloads.Action.UNDISGUISE)).quick(Txt.s("wheel.double_tap", "double-tap %s", crouch)));
			case GRAPPLE -> slots.add(new Slot(Txt.s("wheel.let_go", "Let go"), Txt.s("wheel.let_go_grapple", "Let go of the grapple arm's hold."), null, icon(Items.LEAD),
				() -> NanoInput.grappleLetGo(player)).quick(Txt.s("wheel.let_go_of", "let go of %s", key(Minecraft.getInstance().options.keyUse))));
			case PLATFORM -> slots.add(new Slot(Txt.s("wheel.platform_in", "Take the platform in"), Txt.s("wheel.platform_in.does",
				"Back onto your own legs (in the air, a soft landing catches you)."), null, icon(Items.SCAFFOLDING),
				() -> act(NanoPayloads.Action.UNPLATFORM)).quick(Txt.s("wheel.twice", "%s twice", jump)));
			default -> {
			}
		}

		// forms: from your own body, and straight from the one you're in to any it can turn into (see FormSwitch)
		if (form != NanoForm.SWARM && NanoInput.startsFrom(player, state, NanoForm.SWARM)) {
			// the scout swarm first: the first form a new host has (Andy 2026-12-10); picked again ("Pull together", first too) it reforms
			if (state.feature(NanoFeatures.SWARM)) {
				slots.add(priced(player, new Slot(Txt.s("wheel.swarm", "Scout swarm"), Txt.s("wheel.swarm.does", "Come apart into a cloud of cubes and fly through tiny gaps."), riding ? busy : null,
					icon(Items.AMETHYST_SHARD), () -> act(NanoPayloads.Action.SWARM)).quick(quick(Gestures.SWARM, crouch + " + " + jump, NanoInput.SWARM_KEY)),
					com.jaymospowers.power.nanite.form.EnergyRules.SWARM_START, com.jaymospowers.power.nanite.form.EnergyRules.SWARM * 20.0F));
			}
		}
		if (!com.jaymospowers.power.nanite.form.NanoArms.legsForm(form) && NanoInput.startsFrom(player, state, NanoForm.LEGS)) {
			// (Andy's picks l1-l4) the legs form: free to stay in, and from it the six legs rise
			if (state.feature(NanoFeatures.LEGS)) {
				slots.add(new Slot(Txt.s("wheel.legs", "Nanite legs"), Txt.s("wheel.legs.does",
					"Your lower half pours into nanites: quiet steps and no fall damage. From there, your other legs come out."), riding ? busy : null,
					icon(Items.AMETHYST_CLUSTER), () -> act(NanoPayloads.Action.LEGS)).quick(press(NanoInput.LEGS_KEY)));
			}
		}
		final boolean jets = form != NanoForm.THRUST && NanoInput.startsFrom(player, state, NanoForm.THRUST);
		if (jets && !state.feature(NanoFeatures.THRUST)
			&& com.jaymospowers.power.nanite.form.ThrustRules.usable(player, state)) {
			// (Andy 2026-12-13) the limb thrusters: a new host's hands and feet as streams of cubes, until the real thrusters open
			slots.add(priced(player, new Slot(Txt.s("wheel.limb_thrusters", "Limb thrusters"), Txt.s("wheel.limb_thrusters.does",
				"Your hands and feet pour into streams of cubes and push you along, as fast as the swarm. Easier to hit than the swarm: hits land harder and a big one drops you."),
				busy != null ? busy : FormRules.hasRealGlider(player) ? Txt.s("wheel.busy.elytra", "Not while wearing an elytra") : null,
				icon(Items.AMETHYST_SHARD), () -> NanoInput.thrustKey(player, NanoAttachments.get(player)))
				.quick(quick(Gestures.THRUST, Txt.s("wheel.thrusters.gesture", "%s twice in the air, holding the second", jump), NanoInput.THRUST_KEY)),
				Txt.s("wheel.thrusters.cost", "Costs %s (%s on the boosters).",
					PowerGuide.energy(com.jaymospowers.power.nanite.form.EnergyRules.THRUST_START, com.jaymospowers.power.nanite.form.EnergyRules.LIMBS * 20.0F),
					amount(com.jaymospowers.power.nanite.form.EnergyRules.LIMBS_BOOST * 20.0F * com.jaymospowers.power.nanite.form.EnergyRules.boostShare(player))), com.jaymospowers.power.nanite.form.EnergyRules.THRUST_START));
		}
		if (jets && state.feature(NanoFeatures.THRUST)) {
			slots.add(priced(player, new Slot(Txt.s("wheel.thrusters", "Thrusters"), Txt.s("wheel.thrusters.does", "Fly where you look (from the ground you hop up first)."),
				busy != null ? busy : FormRules.hasRealGlider(player) ? Txt.s("wheel.busy.elytra", "Not while wearing an elytra") : null,
				icon(Items.FIREWORK_ROCKET), () -> NanoInput.thrustKey(player, NanoAttachments.get(player)))
				.quick(quick(Gestures.THRUST, Txt.s("wheel.thrusters.gesture", "%s twice in the air, holding the second", jump), NanoInput.THRUST_KEY)),
				Txt.s("wheel.thrusters.cost", "Costs %s (%s on the boosters).",
					PowerGuide.energy(com.jaymospowers.power.nanite.form.EnergyRules.THRUST_START, com.jaymospowers.power.nanite.form.EnergyRules.THRUST * 20.0F),
					amount(com.jaymospowers.power.nanite.form.EnergyRules.THRUST_BOOST * 20.0F * com.jaymospowers.power.nanite.form.EnergyRules.boostShare(player))), com.jaymospowers.power.nanite.form.EnergyRules.THRUST_START));
		}
		if (form != NanoForm.GLIDER && NanoInput.startsFrom(player, state, NanoForm.GLIDER)) {
			if (state.feature(NanoFeatures.GLIDER)) {
				slots.add(new Slot(Txt.s("wheel.glider", "Glider"), Txt.s("wheel.glider.does", "Spread out into wings and glide where you look."),
					busy != null ? busy : grounded ? Txt.s("wheel.glider.why_not", "Jump first: it opens in the air") : null, icon(Items.FEATHER), () -> act(NanoPayloads.Action.GLIDE))
					.quick(quick(Gestures.GLIDE, Txt.s("wheel.glider.gesture", "%s while falling", jump), NanoInput.GLIDE_KEY)));
			}
		}
		if (form != NanoForm.BRIDGE && NanoInput.startsFrom(player, state, NanoForm.BRIDGE)) {
			if (state.feature(NanoFeatures.BRIDGE)) {
				final float perBlock = com.jaymospowers.power.nanite.form.EnergyRules.BRIDGE_PER_BLOCK;
				slots.add(priced(player, new Slot(Txt.s("wheel.bridge", "Bridge"), Txt.s("wheel.bridge.does", "Stretch out a bridge the way you look, up to %s"
					+ " blocks: across a gap or water, or up or down to the spot you look at.", com.jaymospowers.power.nanite.server.NanoServer.BRIDGE_SPAN),
					riding ? busy : grounded ? null : Txt.s("wheel.bridge.why_not", "Stand on something first"), icon(Items.SCAFFOLDING), () -> act(NanoPayloads.Action.BRIDGE))
					.quick(quick(Gestures.BRIDGE, Txt.s("wheel.bridge.gesture", "%s at an edge and keep pushing forward", crouch), NanoInput.BRIDGE_KEY)),
					perBlock >= 1.0F ? Txt.s("wheel.cost_a_block", "Costs %s energy a block.", amount(perBlock))
						: Txt.s("wheel.cost_every_blocks", "Costs 1 energy for every %s blocks.", amount(1.0F / perBlock)),
					perBlock));
			}
		}
		if (form != NanoForm.PLATFORM && state.feature(NanoFeatures.PLATFORM) && NanoInput.startsFrom(player, state, NanoForm.PLATFORM)) {
			slots.add(priced(player, new Slot(Txt.s("wheel.platform", "Building platform"), Txt.s("wheel.platform.does",
				"Your legs spread into a 3 by 3 pad that stays put in the air: build from it. Hold %s to raise it or %s to lower it, tap a direction twice to slide it.",
				jump, crouch), riding ? busy : null, icon(Items.SCAFFOLDING), () -> act(NanoPayloads.Action.PLATFORM)),
				com.jaymospowers.power.nanite.form.EnergyRules.PLATFORM_START, com.jaymospowers.power.nanite.form.EnergyRules.PLATFORM * 20.0F));
		}
		if (form == NanoForm.MOB || !com.jaymospowers.power.nanite.unbound.Unbound.on(player) && com.jaymospowers.power.nanite.form.FormSwitch.copyKey(form)) {
			final Slot copy = copySlot(player, state);
			if (copy != null) {
				final Slot quickCopy = copy.quick(quick(Gestures.TAPS, Txt.s("wheel.double_tap", "double-tap %s", crouch), NanoInput.COPY_KEY));
				// a mob copy costs energy (a skin copy and a block disguise are free)
				slots.add(NanoInput.copyTarget(player) instanceof Avatar || NanoInput.copyTarget(player) == null ? quickCopy
					: priced(player, quickCopy, com.jaymospowers.power.nanite.form.EnergyRules.MOB_START, com.jaymospowers.power.nanite.form.EnergyRules.MOB * 20.0F));
			}
		}
		if (form == NanoForm.HUMAN && state.feature(NanoFeatures.WALL)) {
			var guard = com.jaymospowers.client.combat.GuardKeyClient.key();
			slots.add(new Slot(Txt.s("wheel.wall", "Arm shield"), Txt.s("wheel.wall.does", "Suit up and hold guard with both hands empty. Each block costs 2 energy."),
				busy, icon(Items.SHIELD), () -> { if (!state.suited()) act(NanoPayloads.Action.SUIT); })
				.quick(Txt.s("wheel.hold", "hold %s", guard == null ? "F" : key(guard))));
		}
		// (Andy's nanite suit picks x1, c1) the four legs out of your back, a step of the legs form; from your own body too
		final boolean fourOpen = state.feature(NanoFeatures.FOUR_LEGS) && com.jaymospowers.power.nanite.form.NanoOpening.open(player, NanoFeatures.FOUR_LEGS);
		if (fourOpen && (form == NanoForm.HUMAN || form == NanoForm.LEGS)) {
			final boolean fourOut = com.jaymospowers.power.nanite.form.BackLegs.four(player);
			final boolean scattered = com.jaymospowers.power.nanite.form.BackLegs.scattered(player);
			slots.add(new Slot(fourOut ? Txt.s("wheel.back_legs_in", "Four legs in") : Txt.s("wheel.back_legs", "Four legs out"),
				fourOut ? Txt.s("wheel.back_legs_in.does", "The four legs run back into your back.")
					: Txt.s("wheel.back_legs.does", "Four pointed legs pour out of your back: they brace you, fight beside you, catch you and hold you on walls."),
				scattered ? Txt.s("wheel.back_legs.scattered", "Still crawling back to you") : riding ? busy : null,
				icon(Items.POINTED_DRIPSTONE), () -> act(NanoPayloads.Action.BACK_LEGS)).quick(press(NanoInput.BACK_LEGS_KEY)));
		}
		// (pick x5) the all-out switch, with the legs out (the four, or up on the six)
		if (com.jaymospowers.power.nanite.form.BackLegs.out(player)) {
			final boolean on = com.jaymospowers.power.nanite.form.BackLegs.allOut(player);
			slots.add(new Slot(on ? Txt.s("wheel.all_out_off", "Legs: stand down") : Txt.s("wheel.all_out", "Legs: all out"),
				on ? Txt.s("wheel.all_out_off.does", "The legs stop picking their own foes.")
					: Txt.s("wheel.all_out.does", "Each leg picks its own hostile in reach and strikes it twice a second. Drains energy fast."),
				null, icon(Items.NETHERITE_SWORD), () -> act(NanoPayloads.Action.ALL_OUT)).quick(Txt.s("wheel.all_out.tock", "or tell Tock \"all out\"")));
		}
		// (Andy's picks r1, r2) in the legs form: rise up onto the six legs (two blocks up, walls and ceilings), or settle back down;
		// (nanite suit pick f1) once a second crisis has opened them
		if (form == NanoForm.LEGS && state.feature(NanoFeatures.LEGS) && state.feature(NanoFeatures.SIX_LEGS)
			&& com.jaymospowers.power.nanite.form.NanoOpening.open(player, NanoFeatures.SIX_LEGS)) {
			slots.add(priced(player, new Slot(Txt.s("wheel.rise", "Rise up"), Txt.s("wheel.rise.does",
				"Six legs lift you two blocks up and walk you anywhere: up walls, along ceilings, over gaps. Sneak to get lower."), riding ? busy : null,
				icon(Items.AMETHYST_CLUSTER), () -> act(NanoPayloads.Action.RISE))
				.quick(quick(Gestures.CLIMB, Txt.s("wheel.rise.gesture", "walk into a tall wall"), NanoInput.RISE_KEY)),
				com.jaymospowers.power.nanite.form.EnergyRules.ARMS * 2.0F, com.jaymospowers.power.nanite.form.EnergyRules.ARMS * 20.0F));
		} else if (form == NanoForm.RISEN) {
			slots.add(new Slot(Txt.s("wheel.settle", "Settle down"), Txt.s("wheel.settle.does", "The six legs set you down on two again."), null,
				icon(Items.AMETHYST_SHARD), () -> act(NanoPayloads.Action.RISE)).quick(press(NanoInput.RISE_KEY)));
		}
		if (form != NanoForm.GRAPPLE && NanoInput.startsFrom(player, state, NanoForm.GRAPPLE) && state.feature(NanoFeatures.GRAPPLE)) {
			final boolean aimed = NanoInput.grappleMobAim(player) != null || NanoInput.grappleAim(player) != null;
			slots.add(priced(player, new Slot(Txt.s("wheel.grapple", "Grapple arm"),
				Txt.s("wheel.grapple.does2", "Shoot an arm at the block or mob you're looking at. It holds on until you right-click: swing from it, or hold jump to pull yourself in."),
				busy != null ? busy : aimed ? null : Txt.s("wheel.grapple.why_not2", "Look at a block or a mob up to %s blocks away",
					(int) com.jaymospowers.power.nanite.form.GrappleRules.range()), icon(Items.LEAD),
				() -> NanoInput.grappleFromWheel(NanoInput.grappleMobAim(player), NanoInput.grappleAim(player)))
				.quick(Txt.s("wheel.grapple.gesture2", "hold right-click far away with an empty hand")), com.jaymospowers.power.nanite.form.EnergyRules.GRAPPLE, 0.0F));
		}

		// powers on top of the form
		final boolean decoyOut = DecoyRules.out(player);
		if (decoyOut || state.feature(NanoFeatures.DECOY) && DecoyRules.sendsFrom(form)) {
			final Slot decoy = new Slot(decoyOut ? Txt.s("wheel.decoy_back", "Call the decoy back") : Txt.s("wheel.decoy", "Decoy"),
				decoyOut ? Txt.s("wheel.decoy_back.does", "Your decoy comes back to you.")
					: Txt.s("wheel.decoy.does", "Send out a copy of you that runs off and draws mobs away. You go see-through."), null, icon(Items.ARMOR_STAND),
				() -> act(NanoPayloads.Action.DECOY)).quick(press(NanoInput.DECOY_KEY));
			slots.add(decoyOut ? decoy : priced(player, decoy, com.jaymospowers.power.nanite.form.EnergyRules.DECOY, 0.0F));
		}
		final int size = SizeRules.size(player);
		if (size != SizeRules.NORMAL) {
			slots.add(new Slot(Txt.s("wheel.own_size", "Your own size"), Txt.s("wheel.own_size.does", "Back to your own size."), null, icon(Items.IRON_INGOT), () -> act(NanoPayloads.Action.SIZE))
				.quick(press(NanoInput.SIZE_KEY)));
		} else if (state.feature(NanoFeatures.SIZE) && SizeRules.keepsSize(form)) {
			final String noRoom = form == NanoForm.RISEN ? Txt.s("wheel.size.why_not", "Not up on the six legs: settle down first") : null;
			slots.add(priced(player, new Slot(Txt.s("wheel.tiny", "Tiny"), Txt.s("wheel.tiny.does", "Shrink small enough to walk through a hole a block high."), noRoom, icon(Items.IRON_NUGGET),
				() -> act(NanoPayloads.Action.SIZE_TINY)).quick(press(NanoInput.SIZE_KEY)),
				com.jaymospowers.power.nanite.form.EnergyRules.TINY_START, 0.0F));
		}
		if (state.feature(NanoFeatures.KINETIC) && KineticRules.releasesFrom(form)) {
			final boolean charged = NanoAttachments.charge(player) >= KineticRules.MIN_RELEASE;
			slots.add(new Slot(Txt.s("wheel.blast", "Kinetic blast"), Txt.s("wheel.blast.does", "Let out the hits you've soaked up in a blast in front of you."),
				charged ? null : Txt.s("wheel.blast.why_not", "Take some hits first to charge up"), icon(Items.WIND_CHARGE), () -> act(NanoPayloads.Action.KINETIC_KEY))
				.quick(quick(Gestures.BLAST, Txt.s("wheel.blast.gesture", "%s + punch", crouch), NanoInput.BLAST_KEY)));
		}
		if (state.feature(NanoFeatures.SWARM_SHOT) && com.jaymospowers.power.nanite.form.SwarmShotRules.throwsFrom(form)) {
			final int most = com.jaymospowers.power.nanite.form.SwarmShotRules.MAX_OUT;
			slots.add(priced(player, new Slot(Txt.s("wheel.swarm_shot", "Swarm shot"), Txt.s("wheel.swarm_shot.does",
				"Throw a ball of nanites at what you're looking at: it stings a mob for a second and brings back anything lying there."),
				com.jaymospowers.client.power.nanite.look.SwarmShotLook.out(player.getId()) >= most ? Txt.s("swarm_shot.all_out", "All %s swarms are out", most) : null,
				icon(Items.SNOWBALL), () -> NanoInput.swarmShot(player)), com.jaymospowers.power.nanite.form.EnergyRules.SWARM_SHOT, 0.0F));
		}
		if (state.feature(NanoFeatures.SCAN)) {
			slots.add(priced(player, new Slot(Txt.s("wheel.scan", "Scan pulse"), Txt.s("wheel.scan.does", "Light up ores and creatures nearby, through walls."),
				ScanPulse.ready() ? null : Txt.s("wheel.scan.why_not", "Still recharging"),
				icon(Items.SPYGLASS), () -> {
					if (ScanPulse.ready()) {
						ScanPulse.start(Minecraft.getInstance());
					}
				}).quick(press(NanoInput.SCAN_KEY)), com.jaymospowers.power.nanite.form.EnergyRules.SCAN, 0.0F));
		}
		if (state.suited() || state.feature(NanoFeatures.SUIT)) {
			slots.add(new Slot(state.suited() ? Txt.s("wheel.suit_off", "Suit off") : Txt.s("wheel.suit_up", "Suit up"),
				state.suited() ? Txt.s("wheel.suit_off.does", "Take the nanite armor off.")
				: Txt.s("wheel.suit_up.does", "Nanite armor, a helmet display, night vision and more."), null, icon(Items.IRON_CHESTPLATE), () -> act(NanoPayloads.Action.SUIT))
				.quick(press(NanoInput.SUIT_KEY)));
		}
		if (state.absorbed() && com.jaymospowers.power.nanite.form.NanoOpening.mastered(player)
			&& net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			// (Andy's nanite pick Q9) every power open: upload your stack, for a new life as one of the Swarm
			slots.add(new Slot(Txt.s("wheel.upload", "Upload stack"), Txt.s("wheel.upload.does", "Keep a copy of yourself as you are now. A new life of the Swarm wakes from the newest copy."),
				null, icon(Items.AMETHYST_CLUSTER), () -> act(NanoPayloads.Action.UPLOAD)));
		}
		if (state.mimic().isPresent()) {
			slots.add(new Slot(Txt.s("wheel.own_skin", "Your own skin"), Txt.s("wheel.own_skin.does", "Stop copying their skin."), null, icon(Items.NAME_TAG), () -> act(NanoPayloads.Action.UNMIMIC)));
		}
		// (Andy's nanite mob picks u1, u2) the scout swarm's ultimate, last: shown to every host, with what it's waiting for
		if (com.jaymospowers.power.nanite.unbound.Unbound.on(player)) {
			final boolean split = com.jaymospowers.power.nanite.unbound.Unbound.live(player).split();
			slots.add(new Slot(split ? Txt.s("wheel.unbound.join", "Join up") : Txt.s("wheel.unbound.split", "Split in three"),
				split ? Txt.s("wheel.unbound.join.does", "All three back into one.") : Txt.s("wheel.unbound.split.does", "You steer one; the other two dart in and bite."),
				null, icon(Items.HEAVY_CORE), () -> act(NanoPayloads.Action.UNBOUND_SPLIT)).quick(key(com.jaymospowers.client.JaymosPowersClient.ultimateKey())));
		} else if (state.absorbed() && (form == NanoForm.HUMAN || form == NanoForm.SWARM)) {
			final long rest = com.jaymospowers.power.nanite.unbound.Unbound.rest(player);
			final String waits = !com.jaymospowers.power.nanite.unbound.Unbound.opened(player) ? Txt.s("unbound.locked", "The Unbound opens once every nanite power has")
				: rest > 0L ? Txt.s("unbound.resting", "The Unbound is resting: %s", com.jaymospowers.power.nanite.unbound.Unbound.clock(rest))
				: !com.jaymospowers.power.nanite.form.EnergyRules.affords(player, com.jaymospowers.power.nanite.unbound.Unbound.LEAST_ENERGY)
				? Txt.s("unbound.energy", "The Unbound needs at least half your energy, and takes it all") : riding || form == NanoForm.HUMAN ? busy : null;
			slots.add(new Slot(Txt.s("wheel.unbound", "The Unbound"), Txt.s("wheel.unbound.does", "Every cube you have, loose at once: 30 seconds as a huge cloud, for all your energy."),
				waits, icon(Items.HEAVY_CORE), () -> act(NanoPayloads.Action.UNBOUND)).quick(Txt.s("wheel.unbound.quick", "%s + %s as the scout swarm",
				key(Minecraft.getInstance().options.keyDown), key(com.jaymospowers.client.JaymosPowersClient.ultimateKey()))));
		}
		return slots;
	}

	/**
	 * Where powers cost energy: what a power costs, added after what it does, and "Not enough energy" as the reason it
	 * can't be picked when there isn't enough to start it (a reason it already had wins).
	 */
	private static Slot priced(final LocalPlayer player, final Slot slot, final float start, final float perSecond) {
		if (!com.jaymospowers.power.nanite.form.EnergyRules.fair(player)) {
			return slot;
		}
		final String cost = perSecond <= 0.0F ? Txt.s("wheel.cost", "Costs %s energy.", amount(start))
			: perSecond >= 1.0F ? Txt.s("wheel.cost_per_second", "Costs %s energy, then %s a second.", amount(start), amount(perSecond))
			: Txt.s("wheel.cost_every", "Costs %s energy, then 1 every %s seconds.", amount(start), amount(1.0F / perSecond));
		return priced(player, slot, cost, start);
	}

	private static Slot priced(final LocalPlayer player, final Slot slot, final String cost, final float start) {
		if (!com.jaymospowers.power.nanite.form.EnergyRules.fair(player)) {
			return slot;
		}
		final String why = slot.whyNot() != null ? slot.whyNot() : com.jaymospowers.power.nanite.form.EnergyRules.affords(player, start) ? null
			: Txt.s("energy.not_enough", "Not enough energy (needs %s, you have %s)", amount(start), (int) com.jaymospowers.power.nanite.form.NanoAttachments.energy(player));
		return new Slot(slot.name(), slot.does() + " " + cost, why, slot.icon(), slot.use(), slot.shortcut());
	}

	private static String amount(final float value) {
		return value == Math.rint(value) ? Integer.toString((int) value) : String.format(java.util.Locale.ROOT, "%.1f", value);
	}

	/** Copy or disguise as what you're looking at (null if that power is off for whatever it is, or there's nothing to copy as a mob copy). */
	private static @Nullable Slot copySlot(final LocalPlayer player, final NanoState state) {
		final Entity target = NanoInput.copyTarget(player);
		final Runnable use = () -> NanoInput.doubleTap(player, NanoAttachments.get(player));
		if (target instanceof Avatar) {
			return state.feature(NanoFeatures.MIMIC) && state.form() == NanoForm.HUMAN
				? new Slot(Txt.s("wheel.copy_player", "Copy %s", com.jaymospowers.core.Names.of(target).getString()), Txt.s("wheel.copy_player.does", "Take on their skin."), null, icon(Items.PLAYER_HEAD), use) : null;
		}
		if (target != null) {
			if (!state.feature(NanoFeatures.MOB_COPY) || state.form() == NanoForm.SQUEEZE) {
				return null;
			}
			final ItemStack egg = SpawnEggItem.byId(target.getType()).map(holder -> new ItemStack(holder.value())).orElse(icon(Items.ARMOR_STAND));
			return new Slot(Txt.s("wheel.copy_mob", "Copy the %s", target.getName().getString().toLowerCase(java.util.Locale.ROOT)),
				Txt.s("wheel.copy_mob.does", "Become a nanite copy of it."), null, egg, use);
		}
		if (state.form() == NanoForm.MOB || !state.feature(NanoFeatures.BLOCK)) {
			return null;
		}
		final HitResult hit = player.pick(NanoServer.DISGUISE_RANGE, 1.0F, false);
		if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult blockHit) {
			final BlockState block = player.level().getBlockState(blockHit.getBlockPos());
			final Item item = block.getBlock().asItem();
			return new Slot(Txt.s("wheel.disguise", "Disguise as %s", block.getBlock().getName().getString().toLowerCase(java.util.Locale.ROOT)),
				Txt.s("wheel.disguise.does", "Turn into that block. Tap crouch to lock onto the grid."), null, item == Items.AIR ? icon(Items.GRASS_BLOCK) : new ItemStack(item), use);
		}
		return new Slot(Txt.s("wheel.copy", "Copy"), Txt.s("wheel.copy.does", "Look at a mob, a player or a block to copy it."),
			Txt.s("wheel.copy.why_not", "Look at a mob, a player or a block"), icon(Items.PLAYER_HEAD), use);
	}

	private static String key(final KeyMapping mapping) {
		return mapping.getTranslatedKeyMessage().getString();
	}

	/** The quick way for a power with a gesture: the gesture if it's switched on, else its own key if set (null: neither). */
	private static @Nullable String quick(final int gesture, final String gestureText, final KeyMapping own) {
		return NanoSettings.gesture(gesture) ? gestureText : press(own);
	}

	/** "press H", or null if the key isn't set. */
	private static @Nullable String press(final KeyMapping own) {
		return own.isUnbound() ? null : Txt.s("guide.press", "press %s", key(own));
	}

	private static ItemStack icon(final Item item) {
		return new ItemStack(item);
	}

	private static void act(final int action) {
		NanoInput.send(new NanoPayloads.Action(action));
	}
}
