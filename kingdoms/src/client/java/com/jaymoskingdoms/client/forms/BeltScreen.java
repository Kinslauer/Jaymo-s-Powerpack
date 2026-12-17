package com.jaymoskingdoms.client.forms;

import com.jaymoskingdoms.client.Ui;
import com.jaymoskingdoms.client.ui.FlatButton;
import com.jaymoskingdoms.client.ArtKeysClient;
import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.forms.BarLoadout;
import com.jaymoskingdoms.forms.Forms;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The belt menu (Andy: "stances should be set through a menu, and the icons are too numerous now, so maybe a tab along
 * the top of the screen or a scroll wheel"). It is the character menu's Forms tab ({@code MenuCompat}), and still opens
 * at a training post or a dummy; the belt can be changed anywhere now.
 * <ul>
 * <li>Along the top, a tab for each weapon family you know a form of.</li>
 * <li>On the left, the forms you know of the tab's family, {@link #LIST_ROWS} at a time; the wheel scrolls them. Each has an
 * ADD chip (it goes in the picked slot, and the pick moves on to the next) or, once on the belt, a REMOVE chip.</li>
 * <li>In the middle, the belt's {@value Forms#BELT_SLOTS} slots, each with the form's cooldown and hunger as pills. Click one
 * to pick it; click the picked one again to empty it.</li>
 * <li>A last tab, Spells, once Spell Engine gives you any: the spells of your spell book, weapon and gear, to read (point at
 * one for what it does); they are bound at the Spell Binding Table as before.</li>
 * </ul>
 * The first tab, Skill Bar (with Spell Engine), is the whole bar: every skill on it in order, whatever gives it, to move,
 * hide and put on another key, and the art keys under them ({@link SkillBar}). Of the forms, only those on the belt are there
 * ({@link Forms#barForms}).
 */
public final class BeltScreen extends Screen {
	static final int WIDTH = 340, HEIGHT = 214, PAD = 8, HEAD = 22, TAB_H = 16, TAB_GAP = 3, ROW = 20, BUTTON_H = 17, LIST_ROWS = 6;
	/** The forms list on the left, the belt's slots in the middle (a slot is {@link #SLOT_ROW} tall: its button, then its pills). */
	static final int LIST_W = 158, SLOT_ROW = 28;
	/** The ADD / REMOVE chip at the end of a form's row. */
	static final int CHIP_W = 48;
	/** How the pills read a form: its cooldown in seconds (20 ticks), and the hunger it costs. */
	static final float TICKS_PER_SECOND = 20.0F;
	static final int PILL_COOLDOWN = 0xFF6AA8FF, PILL_HUNGER = 0xFFC8872A;

	private Forms.@Nullable Family tab;
	private int picked, scroll;
	/** Whether the Spells tab is the one open (the spells Spell Engine gives you now, to read, {@link SpellList}). */
	private boolean spells;

	/** Whether the Skill Bar tab is the one open: where the page starts, with Spell Engine. */
	private boolean bar = SpellList.LOADED;
	/** The key being rebound (its next press is its new key), or null. */
	private @Nullable KeyMapping capturing;
	/** Whether the skill being rebound is on right click now. */
	private boolean capturingUse;
	private boolean keysHooked;
	/** What the Skill Bar's rows were last built from, so they are rebuilt only when that changes. */
	private String barShown = "";
	/** The Skill Bar's columns: the key, then the arrows and the hide button at the right. */
	static final int KEY_W = 64, ARROW_W = 16, USE_W = 92;
	/**
	 * (Andy, 2026-12-17: the skill bar "in boxes beside one another now like the hotbar") Over the Skill Bar's rows, its first
	 * nine places as the hotbar's boxes, numbered as they fire in combat mode: click one, then another, to swap them. The
	 * strip is this tall, and the rows under it one fewer.
	 */
	static final int STRIP_H = 26;
	/** The box picked to swap (counted from 0), or -1. */
	private int boxPicked = -1;

	public BeltScreen() {
		super(Component.translatable("gui.jaymoskingdoms.belt.title"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int left() {
		return com.jaymoskingdoms.client.MenuCompat.centre(this.width, WIDTH);
	}

	private int top() {
		return Math.max(4 + com.jaymoskingdoms.client.MenuCompat.STRIP, (this.height - HEIGHT) / 2);
	}

	/** Where the character menu hangs its tabs. */
	public int[] corner() {
		return new int[] {left(), top()};
	}

	private Forms.@Nullable Book book() {
		return this.minecraft == null || this.minecraft.player == null ? null : Forms.book(this.minecraft.player);
	}

	/** The families you know a form of, in their own order. */
	private List<Forms.Family> families(Forms.Book book) {
		List<Forms.Family> out = new ArrayList<>();
		for (String id : book.known()) {
			Forms.Form form = Forms.get(id);
			if (form != null && !out.contains(form.family())) {
				out.add(form.family());
			}
		}
		out.sort(java.util.Comparator.naturalOrder());
		return out;
	}

	/** The forms you know of the open tab's family. */
	private List<Forms.Form> listed(Forms.Book book) {
		List<Forms.Form> out = new ArrayList<>();
		for (String id : book.known()) {
			Forms.Form form = Forms.get(id);
			if (form != null && form.family() == this.tab) {
				out.add(form);
			}
		}
		return out;
	}

	private int listX() {
		return left() + PAD;
	}

	/** The forms list's width: all of the page for the spells, which have no belt beside them. */
	private int listW() {
		return this.spells || this.bar ? WIDTH - 2 * PAD - 8 : LIST_W;
	}

	private int slotX() {
		return listX() + LIST_W + PAD + 4;
	}

	private int slotW() {
		return WIDTH - PAD - (slotX() - left()) - 8;
	}

	private int bodyY() {
		return top() + HEAD + TAB_H + 8;
	}

	/** The Skill Bar's rows: under the boxes. */
	private int barY() {
		return bodyY() + STRIP_H;
	}

	private static int barRows() {
		return LIST_ROWS - 1;
	}

	/** Where the Skill Bar's boxes start. */
	private int stripX() {
		return listX() + (listW() - SkillBoxes.HOTBAR_W) / 2;
	}

	@Override
	protected void init() {
		Forms.Book book = book();
		if (book == null) {
			return;
		}
		List<Forms.Family> families = families(book);
		List<SpellList.Row> spellRows = SpellList.of(this.minecraft.player);
		// (E closes the menu before a page's keyPressed: a key being rebound is taken ahead of it)
		if (!this.keysHooked) {
			this.keysHooked = true;
			ScreenKeyboardEvents.allowKeyPress(this).register((screen, event) -> !capture(event));
		}
		// with spells but no forms, the Spells tab is the page
		this.spells = !this.bar && !spellRows.isEmpty() && (this.spells || families.isEmpty());
		if (this.tab == null || !families.contains(this.tab)) {
			// the family of what is in your hand, else the first you know
			this.tab = families.isEmpty() ? null : families.getFirst();
			for (Forms.Family family : families) {
				if (!this.minecraft.player.getMainHandItem().isEmpty() && family.holds(this.minecraft.player.getMainHandItem())) {
					this.tab = family;
				}
			}
		}
		int x = left() + PAD, y = top() + HEAD;
		int first = SpellList.LOADED ? 1 : 0;
		int tabs = first + families.size() + (spellRows.isEmpty() ? 0 : 1);
		int tabW = tabs == 0 ? 0 : Math.min(72, (WIDTH - 2 * PAD - (tabs - 1) * TAB_GAP) / tabs);
		if (first > 0) {
			addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.belt.bar"), b -> {
				this.bar = true;
				this.spells = false;
				turned();
			}).bounds(x, y, tabW, TAB_H).build()).accent(this.bar ? Ui.GOLD : Ui.DIM);
		}
		for (int i = 0; i < families.size(); i++) {
			Forms.Family family = families.get(i);
			addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.belt.family." + family.key()), b -> {
				this.tab = family;
				this.spells = false;
				this.bar = false;
				turned();
			}).bounds(x + (first + i) * (tabW + TAB_GAP), y, tabW, TAB_H).build()).accent(family == this.tab && !this.spells && !this.bar ? Ui.GOLD : Ui.DIM);
		}
		if (!spellRows.isEmpty()) {
			addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.belt.spells"), b -> {
				this.spells = true;
				this.bar = false;
				turned();
			}).bounds(x + (first + families.size()) * (tabW + TAB_GAP), y, tabW, TAB_H).build()).accent(this.spells ? Ui.GOLD : Ui.DIM);
		}
		if (this.bar) {
			barWidgets();
			return;
		}
		for (int i = 0; i < (this.spells ? 0 : Forms.BELT_SLOTS); i++) {
			int slot = i;
			Forms.Form form = Forms.get(book.belt().get(i));
			Component label = form == null ? Component.translatable("gui.jaymoskingdoms.belt.bare", i + 1)
				: Component.translatable("gui.jaymoskingdoms.belt.slot", i + 1, form.name(), book.rank(form.id()));
			addRenderableWidget(FlatButton.builder(label, b -> {
				if (this.picked == slot && form != null) {
					assign(slot, "");
				}
				this.picked = slot;
				rebuildWidgets();
			}).bounds(slotX(), bodyY() + i * SLOT_ROW, slotW(), BUTTON_H).build()).accent(i == this.picked ? Ui.GOLD : Ui.DIM);
		}
		List<Forms.Form> listed = this.spells ? List.of() : listed(book);
		this.scroll = Math.max(0, Math.min(this.scroll, (this.spells ? spellRows.size() : listed.size()) - LIST_ROWS));
		for (int i = 0; i < LIST_ROWS && this.scroll + i < listed.size(); i++) {
			Forms.Form form = listed.get(this.scroll + i);
			int on = book.belt().indexOf(form.id());
			addRenderableWidget(FlatButton.builder(Component.translatable(on >= 0 ? "gui.jaymoskingdoms.belt.remove" : "gui.jaymoskingdoms.belt.add"), b -> {
				if (on >= 0) {
					assign(on, "");
				} else {
					assign(this.picked, form.id());
					this.picked = (this.picked + 1) % Forms.BELT_SLOTS;
				}
				rebuildWidgets();
			}).bounds(listX() + listW() - CHIP_W - 1, bodyY() + i * ROW, CHIP_W, BUTTON_H).build()).accent(on >= 0 ? Ui.GOLD : Ui.DIM);
		}
		doneButton();
	}

	private void doneButton() {
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.belt.done"), b -> onClose())
			.bounds(left() + WIDTH - PAD - 60, top() + HEIGHT - 22, 60, 16).build());
	}

	/** Another tab: from its top, and no key half rebound. */
	private void turned() {
		this.scroll = 0;
		this.capturing = null;
		rebuildWidgets();
	}

	// ---- the Skill Bar tab ---------------------------------------------------------------------------------------------

	/** The bar's lines: its skills, the art keys' heading, the art keys. */
	private int barLines(List<SkillBar.Row> rows) {
		return rows.size() + 1 + ArtKeysClient.keys().size();
	}

	private void barWidgets() {
		List<SkillBar.Row> rows = SkillBar.rows(this.minecraft.player);
		this.scroll = Math.max(0, Math.min(this.scroll, barLines(rows) - barRows()));
		this.barShown = barState(rows);
		int right = listX() + listW();
		for (int i = 0; i < barRows() && this.scroll + i < barLines(rows); i++) {
			int at = this.scroll + i, y = barY() + i * ROW;
			if (at >= rows.size()) {
				int art = at - rows.size() - 1;
				if (art >= 0) {
					KeyMapping key = ArtKeysClient.keys().get(art);
					keyButton(key, key, y, false, -1);
				}
				continue;
			}
			SkillBar.Row row = rows.get(at);
			KeyMapping slot = SkillBar.slotKey(row.slot());
			if (slot != null) {
				keyButton(row.key(), slot, y, row.use(), row.slot());
			}
			FlatButton up = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.belt.bar.up"), b -> move(rows, at, -1))
				.bounds(right - CHIP_W - 2 * ARROW_W - 4, y, ARROW_W, BUTTON_H).build());
			up.active = at > 0;
			FlatButton down = addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.belt.bar.down"), b -> move(rows, at, 1))
				.bounds(right - CHIP_W - ARROW_W - 3, y, ARROW_W, BUTTON_H).build());
			down.active = at < rows.size() - 1;
			addRenderableWidget(FlatButton.builder(Component.translatable(row.hidden() ? "gui.jaymoskingdoms.belt.bar.show" : "gui.jaymoskingdoms.belt.bar.hide"),
				b -> hide(row)).bounds(right - CHIP_W - 1, y, CHIP_W, BUTTON_H).build()).accent(row.hidden() ? Ui.GOLD : Ui.DIM);
		}
		addRenderableWidget(FlatButton.builder(Component.translatable(SkillBar.useKeyChosen() ? "gui.jaymoskingdoms.belt.bar.use.on" : "gui.jaymoskingdoms.belt.bar.use.off"),
			b -> {
				SkillBar.useKey(!SkillBar.useKeyChosen());
				rebuildWidgets();
			}).bounds(left() + WIDTH - PAD - 60 - 4 - USE_W, top() + HEIGHT - 22, USE_W, 16)
			.tooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.belt.bar.use.tip"))).build());
		doneButton();
	}

	/**
	 * A row's key: {@code shown} is what fires it now, {@code binds} what a click rebinds. Red when another mod's key is there
	 * too. With no key of its own, one of the first nine places ({@code place}) says its number in combat mode.
	 */
	private void keyButton(@Nullable KeyMapping shown, KeyMapping binds, int y, boolean use, int place) {
		Component clash = shown == null ? null : clash(shown, binds);
		Component label = this.capturing == binds ? Component.translatable("gui.jaymoskingdoms.belt.bar.press")
			: shown != null ? shown.getTranslatedKeyMessage() : place >= 0 && place < 9
			? Component.translatable("gui.jaymoskingdoms.belt.bar.number", place + 1) : Component.translatable("gui.jaymoskingdoms.belt.bar.nokey");
		var builder = FlatButton.builder(label, b -> {
			this.capturing = binds;
			this.capturingUse = use;
			rebuildWidgets();
		}).bounds(listX(), y, KEY_W, BUTTON_H);
		if (clash != null) {
			builder.tooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.belt.bar.clash", clash)));
		}
		addRenderableWidget(builder.build()).accent(this.capturing == binds ? Ui.GOLD : clash != null ? HudStyle.WARN : Ui.DIM);
	}

	/** The other keys bound where {@code shown} is (the hotbar's and the use key apart: the bar takes turns with those), or null. */
	private @Nullable Component clash(KeyMapping shown, KeyMapping binds) {
		if (shown.isUnbound()) {
			return null;
		}
		List<Component> names = new ArrayList<>();
		for (KeyMapping other : this.minecraft.options.keyMappings) {
			if (other != shown && other != binds && other != this.minecraft.options.keyUse
				&& !java.util.Arrays.asList(this.minecraft.options.keyHotbarSlots).contains(other)
				&& shown != this.minecraft.options.keyUse && other.saveString().equals(shown.saveString())) {
				names.add(Component.translatable(other.getName()));
			}
		}
		return names.isEmpty() ? null : net.minecraft.network.chat.ComponentUtils.formatList(names, Component.literal(", "));
	}

	private void move(List<SkillBar.Row> rows, int at, int by) {
		List<String> order = new ArrayList<>(rows.stream().map(SkillBar.Row::id).toList());
		java.util.Collections.swap(order, at, at + by);
		save(new BarLoadout(BarLoadout.clean(order), loadout().hidden(), loadout().auto()));
	}

	private void hide(SkillBar.Row row) {
		List<String> hidden = new ArrayList<>(loadout().hidden());
		if (!hidden.remove(row.id())) {
			hidden.add(row.id());
		}
		save(new BarLoadout(loadout().order(), BarLoadout.clean(hidden), loadout().auto()));
	}

	/** A click on box {@code place}: picks it, or swaps it with the one picked (a click on the picked one lets it go). */
	private void box(int place) {
		List<SkillBar.Row> rows = SkillBar.rows(this.minecraft.player);
		int at = placeRow(rows, place);
		if (this.boxPicked < 0 || this.boxPicked == place) {
			this.boxPicked = this.boxPicked == place || at < 0 ? -1 : place;
			return;
		}
		int from = placeRow(rows, this.boxPicked);
		this.boxPicked = -1;
		if (from < 0 || at < 0) {
			return;
		}
		List<String> order = new ArrayList<>(rows.stream().map(SkillBar.Row::id).toList());
		java.util.Collections.swap(order, from, at);
		save(new BarLoadout(BarLoadout.clean(order), loadout().hidden(), loadout().auto()));
		this.minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
			net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.2F));
	}

	/** The row on the bar's place {@code place}, or -1. */
	private static int placeRow(List<SkillBar.Row> rows, int place) {
		for (int i = 0; i < rows.size(); i++) {
			if (rows.get(i).slot() == place) {
				return i;
			}
		}
		return -1;
	}

	/** The nine boxes over the rows, numbered; what the pointer is on is read out (returned), or null. */
	private @Nullable List<Component> strip(GuiGraphicsExtractor graphics, List<SkillBar.Row> rows, int mouseX, int mouseY) {
		int sx = stripX(), sy = bodyY();
		SkillBoxes.row(graphics, sx, sy, 9);
		List<Component> tip = null;
		for (int place = 0; place < 9; place++) {
			int at = placeRow(rows, place);
			SkillBar.Row row = at < 0 ? null : rows.get(at);
			if (row != null) {
				SkillBoxes.icon(graphics, SkillBar.icon(row.id()), sx + 3 + place * SkillBoxes.BOX, sy + 3);
			}
			SkillBoxes.label(graphics, this.font, sx + 2 + place * SkillBoxes.BOX, sy + 2, String.valueOf(place + 1), row == null ? Ui.DIM : 0xFFFFFFFF);
			if (row != null && Ui.over(mouseX, mouseY, sx + 1 + place * SkillBoxes.BOX, sy, SkillBoxes.BOX, SkillBoxes.HEIGHT)) {
				tip = SkillBar.describe(row, this.minecraft.player);
			}
		}
		if (this.boxPicked >= 0) {
			SkillBoxes.picked(graphics, sx, sy, this.boxPicked);
		}
		return tip;
	}

	private BarLoadout loadout() {
		return BarLoadout.of(this.minecraft.player);
	}

	/** To the server; it comes back a moment later ({@link #tick} redraws then). */
	private void save(BarLoadout loadout) {
		if (ClientPlayNetworking.canSend(BarLoadout.Save.TYPE)) {
			ClientPlayNetworking.send(new BarLoadout.Save(loadout));
		}
	}

	private static String barState(List<SkillBar.Row> rows) {
		StringBuilder out = new StringBuilder();
		for (SkillBar.Row row : rows) {
			out.append(row.id()).append(row.hidden()).append(row.slot()).append(row.key() == null ? "" : row.key().saveString()).append(';');
		}
		return out.toString();
	}

	private boolean capture(KeyEvent event) {
		if (this.capturing == null) {
			return false;
		}
		if (event.key() == InputConstants.KEY_ESCAPE) {
			this.capturing = null;
			rebuildWidgets();
		} else {
			bind(event.key() == InputConstants.KEY_BACKSPACE ? InputConstants.UNKNOWN : InputConstants.getKey(event));
		}
		return true;
	}

	private void bind(InputConstants.Key key) {
		if (this.capturingUse && !key.equals(InputConstants.UNKNOWN)) {
			// a key of its own, so no longer right click
			SkillBar.useKey(false);
		}
		this.capturing.setKey(key);
		this.capturing = null;
		KeyMapping.resetMapping();
		this.minecraft.options.save();
		rebuildWidgets();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		return capture(event) || super.keyPressed(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (this.capturing != null) {
			bind(InputConstants.Type.MOUSE.getOrCreate(event.button()));
			return true;
		}
		if (this.bar && book() != null && event.button() == 0 && event.y() >= bodyY() && event.y() < bodyY() + SkillBoxes.HEIGHT
			&& event.x() >= stripX() + 1 && event.x() < stripX() + 1 + 9 * SkillBoxes.BOX) {
			box((int)((event.x() - stripX() - 1) / SkillBoxes.BOX));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void assign(int slot, String form) {
		if (ClientPlayNetworking.canSend(Forms.Assign.TYPE)) {
			ClientPlayNetworking.send(new Forms.Assign(slot, form));
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		Forms.Book book = book();
		if (book != null && scrollY != 0.0) {
			int max = this.bar ? Math.max(0, barLines(SkillBar.rows(this.minecraft.player)) - barRows())
				: Math.max(0, (this.spells ? SpellList.of(this.minecraft.player).size() : listed(book).size()) - LIST_ROWS);
			int next = Math.max(0, Math.min(max, this.scroll + (scrollY > 0.0 ? -1 : 1)));
			if (next != this.scroll) {
				this.scroll = next;
				rebuildWidgets();
			}
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	private List<String> shown = List.of();

	@Override
	public void tick() {
		// the belt comes back from the server a moment after a click: keep the buttons in step
		Forms.Book book = book();
		if (this.bar && book != null) {
			if (!barState(SkillBar.rows(this.minecraft.player)).equals(this.barShown)) {
				rebuildWidgets();
			}
			return;
		}
		if (book != null && !book.belt().equals(this.shown)) {
			this.shown = book.belt();
			rebuildWidgets();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top();
		Ui.panelFramed(graphics, x, y, WIDTH, HEIGHT, Ui.GOLD);
		Ui.line(graphics, this.font, this.title, x + 14, y + 8, WIDTH - 28, Ui.GOLD);
		Forms.Book book = book();
		List<Component> tip = null;
		if (book != null && this.bar) {
			List<SkillBar.Row> rows = SkillBar.rows(this.minecraft.player);
			tip = strip(graphics, rows, mouseX, mouseY);
			int tx = listX() + KEY_W + 3, tr = listX() + listW();
			for (int i = 0; i < barRows() && this.scroll + i < barLines(rows); i++) {
				int at = this.scroll + i, ry = barY() + i * ROW;
				if (at == rows.size()) {
					Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.belt.bar.arts"), listX() + 2, ry + 5, listW(), Ui.GOLD);
					continue;
				}
				SkillBar.Row row = at < rows.size() ? rows.get(at) : null;
				int end = row == null ? tr : tr - CHIP_W - 2 * ARROW_W - 7;
				boolean over = Ui.over(mouseX, mouseY, tx, ry, end - tx, BUTTON_H);
				Ui.row(graphics, tx, ry, end, ry + BUTTON_H, at, over);
				Component name = row == null ? Component.translatable(ArtKeysClient.keys().get(at - rows.size() - 1).getName()) : row.name();
				Ui.line(graphics, this.font, name, tx + 4, ry + 5, end - tx - 8, row == null || row.slot() >= 0 ? Ui.TEXT : Ui.DIM);
				if (over && row != null) {
					tip = SkillBar.describe(row, this.minecraft.player);
				}
			}
			if (barLines(rows) > barRows()) {
				Ui.scrollbar(graphics, x + WIDTH - PAD - 4, barY(), barRows() * ROW - 3, barRows(), barLines(rows), this.scroll);
			}
		} else if (book != null && this.spells) {
			// the spells you have now, the passive ones dim; pointing at one reads it out
			List<SpellList.Row> rows = SpellList.of(this.minecraft.player);
			for (int i = 0; i < LIST_ROWS && this.scroll + i < rows.size(); i++) {
				SpellList.Row row = rows.get(this.scroll + i);
				int ry = bodyY() + i * ROW;
				boolean over = Ui.over(mouseX, mouseY, listX(), ry, listW(), BUTTON_H);
				Ui.row(graphics, listX(), ry, listX() + listW(), ry + BUTTON_H, this.scroll + i, over);
				Ui.line(graphics, this.font, row.passive() ? Component.translatable("gui.jaymoskingdoms.belt.spells.passive", row.name()) : row.name(),
					listX() + 5, ry + 5, listW() - 10, row.passive() ? Ui.DIM : Ui.TEXT);
				if (over) {
					tip = SpellList.describe(row, this.minecraft.player);
				}
			}
			if (rows.size() > LIST_ROWS) {
				Ui.scrollbar(graphics, x + WIDTH - PAD - 4, bodyY(), LIST_ROWS * ROW - 3, LIST_ROWS, rows.size(), this.scroll);
			}
		} else if (book != null) {
			List<Forms.Form> listed = listed(book);
			int size = listed.size();
			for (int i = 0; i < LIST_ROWS && this.scroll + i < size; i++) {
				Forms.Form form = listed.get(this.scroll + i);
				int ry = bodyY() + i * ROW;
				boolean over = Ui.over(mouseX, mouseY, listX(), ry, LIST_W - CHIP_W - 2, BUTTON_H);
				Ui.row(graphics, listX(), ry, listX() + LIST_W - CHIP_W - 2, ry + BUTTON_H, this.scroll + i, over);
				Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.belt.form", form.name(), book.rank(form.id())), listX() + 4, ry + 5,
					LIST_W - CHIP_W - 10, book.belt().contains(form.id()) ? Ui.GOLD : Ui.TEXT);
			}
			// each slot's form, its cooldown and hunger as pills, or what the empty slot is for
			for (int i = 0; i < Forms.BELT_SLOTS; i++) {
				Forms.Form form = Forms.get(book.belt().get(i));
				int py = bodyY() + i * SLOT_ROW + BUTTON_H + 1;
				if (form == null) {
					Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.belt.empty_slot"), slotX() + 2, py + 2, slotW() - 4, Ui.DIM);
					continue;
				}
				int px = slotX() + 2;
				px += Ui.pill(graphics, this.font, px, py, Component.translatable("gui.jaymoskingdoms.belt.cooldown").getString(),
					String.format("%.1fs", form.cooldown() / TICKS_PER_SECOND), PILL_COOLDOWN) + 3;
				Ui.pill(graphics, this.font, px, py, Component.translatable("gui.jaymoskingdoms.belt.hunger").getString(), String.format("%.1f", form.hunger()), PILL_HUNGER);
			}
			if (book.known().isEmpty()) {
				Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.belt.none"), x + PAD, bodyY() + 4, WIDTH - 2 * PAD, Ui.DIM);
			} else if (size > LIST_ROWS) {
				Ui.scrollbar(graphics, listX() + LIST_W + 2, bodyY(), LIST_ROWS * ROW - 3, LIST_ROWS, size, this.scroll);
			}
		}
		Ui.line(graphics, this.font, Component.translatable(this.bar ? this.capturing != null ? "gui.jaymoskingdoms.belt.bar.hint.press"
			: "gui.jaymoskingdoms.belt.bar.hint" : this.spells ? "gui.jaymoskingdoms.belt.spells.hint" : "gui.jaymoskingdoms.belt.hint"), x + PAD, y + HEIGHT - 18,
			WIDTH - 2 * PAD - 68 - (this.bar ? USE_W + 4 : 0), Ui.DIM);
		super.extractRenderState(graphics, mouseX, mouseY, a);
		if (tip != null) {
			Ui.tip(graphics, this.font, tip, mouseX, mouseY);
		}
	}

	/** Whether the menu's tab is there for someone who knows no form: for the Skill Bar page and its art keys, with Spell Engine. */
	public static boolean hasSpells(net.minecraft.world.entity.player.Player player) {
		return SpellList.LOADED || !SpellList.of(player).isEmpty();
	}
}
