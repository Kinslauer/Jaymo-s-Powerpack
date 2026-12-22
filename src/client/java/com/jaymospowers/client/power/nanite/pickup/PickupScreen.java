package com.jaymospowers.client.power.nanite.pickup;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.client.power.nanite.NanoInput;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.jaymospowers.power.nanite.pickup.PickupFilter;
import com.jaymospowers.power.nanite.server.JunkServer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * What your nanites pick up, laid out like the creative inventory: every kind of
 * thing in the game, in the creative menu's own groups along the top, and the screen's own down the side (all of them,
 * with the search; valuables; junk; mob drops; what you're carrying; what's not picked up). Pick a brush (Pick up,
 * Leave or Eat) and click things to paint them with it, or drag across them; shift-click paints everything between that
 * and the last one clicked; right-click flips one between picked up and left alone; alt-click (or middle-click) takes
 * the brush a thing has. "Paint all" paints everything shown (searched or not); "Flip all" swaps picked up and left
 * alone for everything shown. Below: whether walking over what's left alone picks it up (it does, to begin with), Eat
 * junk's own switch, and putting everything back as it was. Sent to the world as you go.
 */
public final class PickupScreen extends Screen {
	private static final int W = 276;
	private static final int H = 198;
	private static final int COLS = 9;
	private static final int ROWS = 6;
	private static final int SLOT = 18;
	private static final int GRID_X = 8;
	private static final int GRID_Y = 20;
	private static final int SCROLL_X = 174;
	private static final int SCROLL_H = ROWS * SLOT;
	private static final int BRUSH_X = 190;
	private static final int BRUSH_W = 80;
	private static final int BRUSH_Y = 20;
	private static final int BRUSH_H = 20;
	private static final int TOP_TABS = 10;
	private static final int SIDE_TABS = 7;

	private static final int BLACK = 0xFF000000;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GREY = 0xFFC6C6C6;
	private static final int DARK = 0xFF555555;
	private static final int SLOT_DARK = 0xFF373737;
	private static final int SLOT_FILL = 0xFF8B8B8B;
	private static final int TEXT = 0xFF404040;
	private static final int GLOW = 0xFFC98CFF;
	private static final Identifier SCROLLER = Identifier.withDefaultNamespace("container/creative_inventory/scroller");
	private static final Identifier SCROLLER_DISABLED = Identifier.withDefaultNamespace("container/creative_inventory/scroller_disabled");

	/** What your nanites have eaten today, by kind (as the world last said). */
	private static final Map<Item, Integer> TODAY = new LinkedHashMap<>();
	/** The screen's last group and brush, kept while the game runs. */
	private static int lastGroup = -1;
	private static int lastBrush = PickupFilter.LEAVE;

	private record Group(Component name, ItemStack icon, Supplier<List<Item>> items) {
	}

	private final @Nullable Screen last;
	private final List<Group> top = new ArrayList<>();
	private final List<Group> side = new ArrayList<>();
	/** How each kind is shown (the first of it in the creative menu: a water bottle, not an "uncraftable potion"). */
	private final Map<Item, ItemStack> looks = new HashMap<>();
	private int group;
	private PickupFilter filter;
	private boolean dirty;
	private int sinceSend;
	private int brush = lastBrush;
	private List<Item> shown = List.of();
	private int scroll;
	private int anchor = -1;
	/** Painting by dragging: with what (-1: not), and the last one painted. */
	private int dragMode = -1;
	private int dragLast = -1;
	private boolean scrolling;
	private long resetArmed = -1L;
	private boolean eating;
	private int left;
	private int topY;
	private EditBox search;
	private Button walkButton;
	private Button eatButton;
	private Button resetButton;

	public PickupScreen(final @Nullable Screen last) {
		super(Txt.t("pickup.title", "What your nanites pick up"));
		this.last = last;
		final LocalPlayer player = Minecraft.getInstance().player;
		this.filter = player != null ? PickupFilter.of(player) : PickupFilter.DEFAULT;
		this.eating = player != null && NanoAttachments.get(player).switchedOn(NanoFeatures.JUNK);
	}

	public static void ate(final NanoPayloads.JunkAte message) {
		TODAY.put(message.item(), message.today());
	}

	public static void clear() {
		TODAY.clear();
	}

	// ---------------------------------------------------------------- the groups

	private void groups() {
		this.top.clear();
		this.side.clear();
		final LocalPlayer player = this.minecraft.player;
		if (player != null) {
			CreativeModeTabs.tryRebuildTabContents(player.connection.enabledFeatures(), false, player.level().registryAccess());
		}
		// the screen's own (down the side)
		this.side.add(new Group(Txt.t("pickup.group.all", "Everything"), new ItemStack(Items.COMPASS),
			() -> this.kinds(CreativeModeTabs.searchTab().getDisplayItems())));
		this.side.add(new Group(Txt.t("pickup.group.valuables", "Valuables"), new ItemStack(Items.DIAMOND), PickupGroups::valuables));
		this.side.add(new Group(Txt.t("pickup.group.junk", "Junk"), new ItemStack(Items.COBBLESTONE), PickupGroups::junk));
		this.side.add(new Group(Txt.t("pickup.group.mob_drops", "Mob drops"), new ItemStack(Items.BONE), PickupGroups::mobDrops));
		this.side.add(new Group(Txt.t("pickup.group.carried", "What you're carrying"), new ItemStack(Items.CHEST), this::carried));
		this.side.add(new Group(Txt.t("pickup.group.not_picked", "Not picked up"), new ItemStack(Items.BARRIER), this::notPicked));
		// the creative menu's (along the top; any past ten go down the side)
		for (CreativeModeTab tab : CreativeModeTabs.tabs()) {
			if (tab.getType() != CreativeModeTab.Type.CATEGORY || tab == BuiltInRegistries.CREATIVE_MODE_TAB.getValue(CreativeModeTabs.OP_BLOCKS)
				|| tab.getDisplayItems().isEmpty()) {
				continue;
			}
			final Group made = new Group(tab.getDisplayName(), tab.getIconItem(), () -> this.kinds(tab.getDisplayItems()));
			if (this.top.size() < TOP_TABS) {
				this.top.add(made);
			} else if (this.side.size() < SIDE_TABS) {
				this.side.add(made);
			}
		}
		// (how each kind looks: the first of it in the creative menu)
		for (ItemStack stack : CreativeModeTabs.searchTab().getDisplayItems()) {
			this.looks.putIfAbsent(stack.getItem(), stack);
		}
	}

	/** The kinds among these (each once, in order). */
	private List<Item> kinds(final Collection<ItemStack> stacks) {
		final Set<Item> out = new LinkedHashSet<>();
		for (ItemStack stack : stacks) {
			if (!stack.isEmpty()) {
				out.add(stack.getItem());
				this.looks.putIfAbsent(stack.getItem(), stack);
			}
		}
		return new ArrayList<>(out);
	}

	private List<Item> carried() {
		final Set<Item> out = new LinkedHashSet<>();
		final LocalPlayer player = this.minecraft.player;
		if (player != null) {
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				final ItemStack stack = player.getInventory().getItem(i);
				if (!stack.isEmpty()) {
					out.add(stack.getItem());
				}
			}
		}
		return new ArrayList<>(out);
	}

	private List<Item> notPicked() {
		final List<Item> out = new ArrayList<>(this.filter.leaveList());
		out.addAll(this.filter.eatList());
		return out;
	}

	/** Every group, side ones first (as the group numbers go: 0 to side-1 the side's, then the top's). */
	private Group groupAt(final int index) {
		return index < this.side.size() ? this.side.get(index) : this.top.get(index - this.side.size());
	}

	private int groups2() {
		return this.side.size() + this.top.size();
	}

	private ItemStack look(final Item item) {
		return this.looks.computeIfAbsent(item, ItemStack::new);
	}

	// ---------------------------------------------------------------- setting up

	@Override
	protected void init() {
		this.groups();
		this.left = (this.width - W) / 2 + 11;
		this.topY = Math.max(24, (this.height - H) / 2 + 10);
		if (lastGroup < 0 || lastGroup >= this.groups2()) {
			lastGroup = 0;
		}
		this.group = lastGroup;
		final String searched = this.search != null ? this.search.getValue() : "";
		this.search = new EditBox(this.font, this.left + 152, this.topY + 6, 98, 9, Txt.t("pickup.search", "Search"));
		this.search.setBordered(false);
		this.search.setMaxLength(50);
		this.search.setTextColor(WHITE);
		this.search.setValue(searched);
		this.search.setResponder(text -> this.refresh(true));
		this.addRenderableWidget(this.search);
		this.setInitialFocus(this.search);
		// "paint all" and "flip all", under the brushes
		this.addRenderableWidget(Button.builder(Txt.t("pickup.paint_all", "Paint all"), button -> this.paintAll())
			.bounds(this.left + BRUSH_X, this.topY + 88, BRUSH_W, 18)
			.tooltip(Tooltip.create(Txt.t("pickup.paint_all.does", "Paints everything shown here (as searched) with the brush you've picked.")))
			.build());
		this.addRenderableWidget(Button.builder(Txt.t("pickup.flip_all", "Flip all"), button -> this.flipAll())
			.bounds(this.left + BRUSH_X, this.topY + 108, BRUSH_W, 18)
			.tooltip(Tooltip.create(Txt.t("pickup.flip_all.does", "Everything shown here: what's picked up is left alone, and what's left alone is picked up.")))
			.build());
		// below: walking over what's left alone, eating, putting it all back, done
		this.walkButton = this.addRenderableWidget(Button.builder(this.walkText(), button -> {
			this.filter = this.filter.withWalkLeaves(!this.filter.walkLeaves());
			this.dirty = true;
			button.setMessage(this.walkText());
		}).bounds(this.left + 8, this.topY + 146, W - 16, 20).tooltip(Tooltip.create(Txt.t("pickup.walk.does",
			"Your nanites never draw in what you've told them to leave. Walking right over it still picks it up, unless you switch that off here.")))
			.build());
		final int third = (W - 16 - 8) / 3;
		this.eatButton = this.addRenderableWidget(Button.builder(this.eatText(), button -> {
			this.eating = !this.eating;
			NanoInput.send(new NanoPayloads.Toggle(NanoFeatures.JUNK, this.eating));
			button.setMessage(this.eatText());
		}).bounds(this.left + 8, this.topY + 170, third, 20).tooltip(Tooltip.create(Txt.t("pickup.eat.does",
			"Eat junk: you keep one stack of each kind painted Eat, and what you pick up past that, your nanites eat. Off: Eat is the same as Pick up.")))
			.build());
		this.resetButton = this.addRenderableWidget(Button.builder(Txt.t("pickup.reset", "Reset all"), button -> this.reset())
			.bounds(this.left + 12 + third, this.topY + 170, third, 20).tooltip(Tooltip.create(Txt.t("pickup.reset.does",
				"Everything picked up again, and the usual junk (cobblestone, dirt, gravel and such) eaten. Click twice.")))
			.build());
		this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose())
			.bounds(this.left + 16 + third * 2, this.topY + 170, W - 16 - 8 - third * 2, 20).build());
		this.refresh(false);
	}

	private Component walkText() {
		return this.filter.walkLeaves()
			? Txt.t("pickup.walk.leaves", "Walking over what's left alone: leaves it")
			: Txt.t("pickup.walk.picks", "Walking over what's left alone: picks it up");
	}

	private Component eatText() {
		return this.eating ? Txt.t("pickup.eating.on", "Eating: On") : Txt.t("pickup.eating.off", "Eating: Off");
	}

	/** What's shown, from the group and the search (keeping where you'd scrolled to, unless asked to go back up). */
	private void refresh(final boolean toTop) {
		final List<Item> all = this.groupAt(this.group).items().get();
		final String query = this.search == null ? "" : this.search.getValue().trim().toLowerCase(Locale.ROOT);
		if (query.isEmpty()) {
			this.shown = all;
		} else {
			final List<Item> found = new ArrayList<>();
			for (Item item : all) {
				if (this.look(item).getHoverName().getString().toLowerCase(Locale.ROOT).contains(query)
					|| BuiltInRegistries.ITEM.getKey(item).getPath().contains(query.replace(' ', '_'))) {
					found.add(item);
				}
			}
			this.shown = found;
		}
		if (toTop) {
			this.scroll = 0;
		}
		this.scroll = Math.clamp(this.scroll, 0, this.maxScroll());
		this.anchor = -1;
	}

	private int maxScroll() {
		return Math.max(0, (this.shown.size() + COLS - 1) / COLS - ROWS);
	}

	// ---------------------------------------------------------------- changing things

	private void paint(final int index, final int mode) {
		if (index < 0 || index >= this.shown.size()) {
			return;
		}
		final Item item = this.shown.get(index);
		if (this.filter.mode(item) != mode) {
			this.filter = this.filter.with(item, mode);
			this.dirty = true;
		}
	}

	private void paintAll() {
		this.filter = this.filter.with(this.shown, this.brush);
		this.dirty = true;
		this.click(this.brush);
	}

	private void flipAll() {
		this.filter = this.filter.inverted(this.shown);
		this.dirty = true;
		this.click(PickupFilter.LEAVE);
	}

	private void reset() {
		final long now = System.currentTimeMillis();
		if (this.resetArmed > 0L && now - this.resetArmed < 3000L) {
			this.filter = PickupFilter.DEFAULT;
			this.dirty = true;
			this.resetArmed = -1L;
			this.walkButton.setMessage(this.walkText());
			this.resetButton.setMessage(Txt.t("pickup.reset", "Reset all"));
			this.refresh(false);
			this.click(PickupFilter.PICK_UP);
		} else {
			this.resetArmed = now;
			this.resetButton.setMessage(Txt.t("pickup.reset.sure", "Sure? Click again").withStyle(ChatFormatting.RED));
		}
	}

	private void click(final int mode) {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(),
			mode == PickupFilter.PICK_UP ? 1.3F : mode == PickupFilter.LEAVE ? 0.9F : 1.1F, 0.35F));
	}

	private void send() {
		if (this.dirty) {
			this.dirty = false;
			this.sinceSend = 0;
			NanoInput.send(new NanoPayloads.PickupSet(this.filter));
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.dirty && ++this.sinceSend >= 6) {
			this.send();
		}
		if (this.resetArmed > 0L && System.currentTimeMillis() - this.resetArmed > 3000L) {
			this.resetArmed = -1L;
			this.resetButton.setMessage(Txt.t("pickup.reset", "Reset all"));
		}
		final LocalPlayer player = this.minecraft.player;
		if (player != null) {
			final boolean on = NanoAttachments.get(player).switchedOn(NanoFeatures.JUNK);
			if (on != this.eating && this.sinceToggle++ > 20) {
				this.eating = on;
				this.eatButton.setMessage(this.eatText());
			}
			if (on == this.eating) {
				this.sinceToggle = 0;
			}
		}
	}

	private int sinceToggle;

	@Override
	public void removed() {
		this.send();
		lastGroup = this.group;
		lastBrush = this.brush;
		super.removed();
	}

	@Override
	public void onClose() {
		this.send();
		this.minecraft.gui.setScreen(this.last);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---------------------------------------------------------------- where things are

	/** Which thing (its place in what's shown) is at this point (-1: none). */
	private int slotAt(final double x, final double y) {
		final double gx = x - (this.left + GRID_X);
		final double gy = y - (this.topY + GRID_Y);
		if (gx < 0 || gy < 0 || gx >= COLS * SLOT || gy >= ROWS * SLOT) {
			return -1;
		}
		final int index = ((int) gy / SLOT + this.scroll) * COLS + (int) gx / SLOT;
		return index < this.shown.size() ? index : -1;
	}

	private int brushAt(final double x, final double y) {
		for (int i = 0; i < 3; i++) {
			final int bx = this.left + BRUSH_X;
			final int by = this.topY + BRUSH_Y + i * (BRUSH_H + 2);
			if (x >= bx && x < bx + BRUSH_W && y >= by && y < by + BRUSH_H) {
				return i;
			}
		}
		return -1;
	}

	/** Which group's tab is at this point (-1: none). */
	private int tabAt(final double x, final double y) {
		for (int i = 0; i < this.top.size(); i++) {
			final int tx = this.left + 6 + i * 24;
			if (x >= tx && x < tx + 22 && y >= this.topY - 22 && y < this.topY) {
				return this.side.size() + i;
			}
		}
		for (int i = 0; i < this.side.size(); i++) {
			final int ty = this.topY + 8 + i * 25;
			if (x >= this.left - 22 && x < this.left && y >= ty && y < ty + 22) {
				return i;
			}
		}
		return -1;
	}

	private boolean onScrollbar(final double x, final double y) {
		return x >= this.left + SCROLL_X && x < this.left + SCROLL_X + 12 && y >= this.topY + GRID_Y && y < this.topY + GRID_Y + SCROLL_H;
	}

	private void scrollTo(final double y) {
		final int most = this.maxScroll();
		if (most > 0) {
			final double k = (y - (this.topY + GRID_Y) - 7.5) / (SCROLL_H - 15.0);
			this.scroll = (int) Math.round(Math.clamp(k, 0.0, 1.0) * most);
		}
	}

	// ---------------------------------------------------------------- the mouse

	@Override
	public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		final double x = event.x();
		final double y = event.y();
		final int tab = this.tabAt(x, y);
		if (tab >= 0) {
			if (tab != this.group) {
				this.group = tab;
				this.refresh(true);
				this.click(PickupFilter.PICK_UP);
			}
			return true;
		}
		final int brushHere = this.brushAt(x, y);
		if (brushHere >= 0) {
			this.brush = brushHere;
			this.click(brushHere);
			return true;
		}
		if (this.onScrollbar(x, y)) {
			this.scrolling = true;
			this.scrollTo(y);
			return true;
		}
		final int index = this.slotAt(x, y);
		if (index < 0) {
			return false;
		}
		final Item item = this.shown.get(index);
		if (event.button() == 2 || event.button() == 0 && (event.hasAltDown() || held(com.mojang.blaze3d.platform.InputConstants.KEY_LALT))) {
			// take the brush it has
			this.brush = this.filter.mode(item);
			this.click(this.brush);
			return true;
		}
		final int mode;
		if (event.button() == 1) {
			mode = this.filter.mode(item) == PickupFilter.PICK_UP ? PickupFilter.LEAVE : PickupFilter.PICK_UP;
		} else if (event.button() == 0) {
			mode = this.brush;
		} else {
			return false;
		}
		final boolean shift = event.hasShiftDown() || held(com.mojang.blaze3d.platform.InputConstants.KEY_LSHIFT)
			|| held(com.mojang.blaze3d.platform.InputConstants.KEY_RSHIFT);
		if (event.button() == 0 && shift && this.anchor >= 0 && this.anchor < this.shown.size()) {
			final int from = Math.min(this.anchor, index);
			final int to = Math.max(this.anchor, index);
			this.filter = this.filter.with(this.shown.subList(from, to + 1), mode);
			this.dirty = true;
		} else {
			this.paint(index, mode);
		}
		this.anchor = index;
		this.dragMode = mode;
		this.dragLast = index;
		this.click(mode);
		return true;
	}

	@Override
	public boolean mouseDragged(final MouseButtonEvent event, final double dx, final double dy) {
		if (this.scrolling) {
			this.scrollTo(event.y());
			return true;
		}
		if (this.dragMode >= 0) {
			final int index = this.slotAt(event.x(), event.y());
			if (index >= 0 && index != this.dragLast) {
				this.paint(index, this.dragMode);
				this.dragLast = index;
				this.anchor = index;
			}
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(final MouseButtonEvent event) {
		final boolean wasPainting = this.dragMode >= 0;
		this.scrolling = false;
		this.dragMode = -1;
		this.dragLast = -1;
		if (wasPainting && this.groupAt(this.group).name().equals(this.side.get(5).name())) {
			// (in "Not picked up", what's picked up again leaves the list once you let go)
			this.refresh(false);
		}
		return super.mouseReleased(event) || wasPainting;
	}

	@Override
	public boolean mouseScrolled(final double x, final double y, final double scrollX, final double scrollY) {
		if (scrollY != 0.0 && this.maxScroll() > 0) {
			this.scroll = Math.clamp(this.scroll - (int) Math.signum(scrollY), 0, this.maxScroll());
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	private static boolean held(final int key) {
		return com.mojang.blaze3d.platform.InputConstants.isKeyDown(key);
	}

	// ---------------------------------------------------------------- for tests

	/** The middle of the shown thing at `index` (GUI coordinates; null: scrolled out of sight). */
	public int @Nullable [] slotCenter(final int index) {
		final int row = index / COLS - this.scroll;
		if (index < 0 || index >= this.shown.size() || row < 0 || row >= ROWS) {
			return null;
		}
		return new int[] {this.left + GRID_X + index % COLS * SLOT + 9, this.topY + GRID_Y + row * SLOT + 9};
	}

	public int[] brushCenter(final int brush) {
		return new int[] {this.left + BRUSH_X + BRUSH_W / 2, this.topY + BRUSH_Y + brush * (BRUSH_H + 2) + BRUSH_H / 2};
	}

	/** Shows a group: 0 everything, 1 valuables, 2 junk, 3 mob drops, 4 what you carry, 5 not picked up, then the creative menu's. */
	public void showGroup(final int index) {
		this.group = Math.clamp(index, 0, this.groups2() - 1);
		this.refresh(true);
	}

	public void searchFor(final String text) {
		this.search.setValue(text);
	}

	public List<Item> shownForTest() {
		return List.copyOf(this.shown);
	}

	public PickupFilter filterForTest() {
		return this.filter;
	}

	// ---------------------------------------------------------------- drawing

	@Override
	public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partial) {
		super.extractBackground(graphics, mouseX, mouseY, partial);
		final int x = this.left;
		final int y = this.topY;
		// the tabs behind the panel
		for (int i = 0; i < this.top.size(); i++) {
			if (this.side.size() + i != this.group) {
				topTab(graphics, x + 6 + i * 24, y, false);
			}
		}
		for (int i = 0; i < this.side.size(); i++) {
			if (i != this.group) {
				sideTab(graphics, x, y + 8 + i * 25, false);
			}
		}
		panel(graphics, x, y, W, H);
		// the picked tab, part of the panel
		if (this.group >= this.side.size()) {
			topTab(graphics, x + 6 + (this.group - this.side.size()) * 24, y, true);
		} else {
			sideTab(graphics, x, y + 8 + this.group * 25, true);
		}
		// the search field
		graphics.fill(x + 149, y + 4, x + W - 6, y + 16, BLACK);
		graphics.fill(x + 150, y + 5, x + W - 7, y + 15, 0xFF271C33);
		if (this.search != null && this.search.getValue().isEmpty()) {
			graphics.text(this.font, Txt.t("pickup.search.hint", "Search..."), x + 159, y + 6, 0xFF85748F, false);
		}
		// the grid's slots
		for (int r = 0; r < ROWS; r++) {
			for (int c = 0; c < COLS; c++) {
				slot(graphics, x + GRID_X + c * SLOT, y + GRID_Y + r * SLOT);
			}
		}
		// the scrollbar's track
		graphics.fill(x + SCROLL_X, y + GRID_Y, x + SCROLL_X + 12, y + GRID_Y + SCROLL_H, 0xFF8B8B8B);
		graphics.fill(x + SCROLL_X, y + GRID_Y, x + SCROLL_X + 11, y + GRID_Y + 1, SLOT_DARK);
		graphics.fill(x + SCROLL_X, y + GRID_Y, x + SCROLL_X + 1, y + GRID_Y + SCROLL_H - 1, SLOT_DARK);
		graphics.fill(x + SCROLL_X + 1, y + GRID_Y + SCROLL_H - 1, x + SCROLL_X + 12, y + GRID_Y + SCROLL_H, WHITE);
		graphics.fill(x + SCROLL_X + 11, y + GRID_Y + 1, x + SCROLL_X + 12, y + GRID_Y + SCROLL_H, WHITE);
		// the brushes
		final Component[] names = {Txt.t("pickup.brush.pick", "Pick up"), Txt.t("pickup.brush.leave", "Leave"), Txt.t("pickup.brush.eat", "Eat")};
		final ItemStack[] icons = {new ItemStack(Items.HOPPER), new ItemStack(Items.BARRIER), new ItemStack(Items.GRINDSTONE)};
		for (int i = 0; i < 3; i++) {
			final int bx = x + BRUSH_X;
			final int by = y + BRUSH_Y + i * (BRUSH_H + 2);
			final boolean picked = i == this.brush;
			if (picked) {
				graphics.fill(bx - 1, by - 1, bx + BRUSH_W + 1, by + BRUSH_H + 1, GLOW);
				bevel(graphics, bx, by, bx + BRUSH_W, by + BRUSH_H, 0xFF41295C, 0xFF8A5CB8, 0xFF21152F);
			} else {
				bevel(graphics, bx, by, bx + BRUSH_W, by + BRUSH_H, 0xFF9A9A9A, 0xFFDADADA, DARK);
			}
			graphics.item(icons[i], bx + 2, by + 2);
			graphics.text(this.font, names[i], bx + 20, by + 6, picked ? 0xFFF6EBFF : TEXT, false);
		}
		// the group's name and how many things are shown
		final Group shownGroup = this.groupAt(this.group);
		graphics.text(this.font, shownGroup.name(), x + 8, y + 6, TEXT, false);
		final int nameWidth = this.font.width(shownGroup.name());
		if (nameWidth < 124) {
			graphics.text(this.font, Component.literal(" (" + this.shown.size() + ")"), x + 8 + nameWidth, y + 6, 0xFF707070, false);
		}
		// how it stands
		graphics.text(this.font, this.status(), x + 8, y + 132, TEXT, false);
	}

	/** How it stands, in one line that fits the panel (the note that eating's off goes first: its button says so too). */
	private Component status() {
		final Component line = Txt.t("pickup.status", "%s left alone · %s eaten", this.filter.leaving(), this.filter.eating());
		if (this.eating || this.filter.eating() == 0) {
			return line;
		}
		final Component more = line.copy().append(Txt.t("pickup.status.eating_off", " (Eating's off)").withStyle(ChatFormatting.DARK_GRAY));
		return this.font.width(more) <= W - 16 ? more : line;
	}

	@Override
	public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float partial) {
		super.extractRenderState(graphics, mouseX, mouseY, partial);
		final int x = this.left;
		final int y = this.topY;
		// the tabs' icons
		for (int i = 0; i < this.top.size(); i++) {
			final boolean picked = this.side.size() + i == this.group;
			graphics.item(this.top.get(i).icon(), x + 9 + i * 24, y - (picked ? 18 : 16));
		}
		for (int i = 0; i < this.side.size(); i++) {
			final boolean picked = i == this.group;
			graphics.item(this.side.get(i).icon(), x - (picked ? 19 : 17), y + 11 + i * 25);
		}
		// the things, and how each is set
		final int hover = this.slotAt(mouseX, mouseY);
		for (int r = 0; r < ROWS; r++) {
			for (int c = 0; c < COLS; c++) {
				final int index = (r + this.scroll) * COLS + c;
				if (index >= this.shown.size()) {
					break;
				}
				final int sx = x + GRID_X + c * SLOT;
				final int sy = y + GRID_Y + r * SLOT;
				final Item item = this.shown.get(index);
				graphics.item(this.look(item), sx + 1, sy + 1);
				final int mode = this.filter.mode(item);
				if (mode == PickupFilter.LEAVE) {
					graphics.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xA0343E47);
					badge(graphics, sx + 11, sy + 11, 0xFF6E2626, 0xFFE05A5A, true);
				} else if (mode == PickupFilter.EAT) {
					graphics.fill(sx + 1, sy + 1, sx + 17, sy + 17, this.eating ? 0x50FFC857 : 0x30FFC857);
					badge(graphics, sx + 11, sy + 11, 0xFF7A5410, this.eating ? 0xFFFFC857 : 0xFFB8A070, false);
				}
				if (index == this.anchor) {
					graphics.outline(sx, sy, 18, 18, GLOW);
				}
				if (index == hover) {
					graphics.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x80FFFFFF);
				}
			}
		}
		// the scroller
		final int most = this.maxScroll();
		final int knob = y + GRID_Y + (most > 0 ? (int) ((SCROLL_H - 15) * (this.scroll / (double) most)) : 0);
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, most > 0 ? SCROLLER : SCROLLER_DISABLED, x + SCROLL_X, knob, 12, 15);
		if (this.shown.isEmpty()) {
			graphics.centeredText(this.font, Txt.t("pickup.empty", "Nothing here"), x + GRID_X + COLS * SLOT / 2, y + GRID_Y + SCROLL_H / 2 - 4, 0xFF505050);
		}
		// what's under the mouse
		if (hover >= 0) {
			graphics.setTooltipForNextFrame(this.thingTooltip(this.shown.get(hover)), mouseX, mouseY);
		} else {
			final int tab = this.tabAt(mouseX, mouseY);
			if (tab >= 0) {
				graphics.setTooltipForNextFrame(this.groupAt(tab).name(), mouseX, mouseY);
			}
			final int brushHere = this.brushAt(mouseX, mouseY);
			if (brushHere >= 0) {
				graphics.setTooltipForNextFrame(this.font.split(brushText(brushHere), 200), mouseX, mouseY);
			}
		}
	}

	private static Component brushText(final int brush) {
		return switch (brush) {
			case PickupFilter.PICK_UP -> Txt.t("pickup.brush.pick.does", "Pick up: your nanites draw it in to you (as everything is, to begin with).");
			case PickupFilter.LEAVE -> Txt.t("pickup.brush.leave.does", "Leave: your nanites leave it where it is.");
			default -> Txt.t("pickup.brush.eat.does", "Eat: you keep one stack, and your nanites eat what you pick up past that (with Eating on).");
		};
	}

	private List<FormattedCharSequence> thingTooltip(final Item item) {
		final List<FormattedCharSequence> lines = new ArrayList<>();
		lines.add(this.look(item).getHoverName().copy().withStyle(this.look(item).getRarity().color()).getVisualOrderText());
		final int mode = this.filter.mode(item);
		final Component how = switch (mode) {
			case PickupFilter.LEAVE -> Txt.t("pickup.thing.leave", "Left alone").withStyle(ChatFormatting.RED);
			case PickupFilter.EAT -> this.eating ? Txt.t("pickup.thing.eat", "Eaten past one stack").withStyle(ChatFormatting.GOLD)
				: Txt.t("pickup.thing.eat_off", "Eaten past one stack (when Eating's on)").withStyle(ChatFormatting.GOLD);
			default -> Txt.t("pickup.thing.pick", "Picked up").withStyle(ChatFormatting.AQUA);
		};
		lines.add(how.getVisualOrderText());
		final Integer today = TODAY.get(item);
		if (today != null && today > 0) {
			lines.add(Txt.t("pickup.thing.today", "Eaten today: %s", today).withStyle(ChatFormatting.GRAY).getVisualOrderText());
		}
		lines.addAll(this.font.split(Txt.t("pickup.thing.how",
			"Click: paint it · right-click: flip it · shift-click: everything between · alt-click: take its brush").withStyle(ChatFormatting.DARK_GRAY), 210));
		return lines;
	}

	private static void panel(final GuiGraphicsExtractor graphics, final int x, final int y, final int w, final int h) {
		final int x1 = x + w;
		final int y1 = y + h;
		graphics.fill(x + 2, y, x1 - 2, y + 1, BLACK);
		graphics.fill(x + 2, y1 - 1, x1 - 2, y1, BLACK);
		graphics.fill(x, y + 2, x + 1, y1 - 2, BLACK);
		graphics.fill(x1 - 1, y + 2, x1, y1 - 2, BLACK);
		graphics.fill(x + 1, y + 1, x + 2, y + 2, BLACK);
		graphics.fill(x1 - 2, y + 1, x1 - 1, y + 2, BLACK);
		graphics.fill(x + 1, y1 - 2, x + 2, y1 - 1, BLACK);
		graphics.fill(x1 - 2, y1 - 2, x1 - 1, y1 - 1, BLACK);
		graphics.fill(x + 1, y + 2, x1 - 1, y1 - 2, GREY);
		graphics.fill(x + 2, y + 1, x1 - 2, y1 - 1, GREY);
		graphics.fill(x + 2, y + 1, x1 - 3, y + 3, WHITE);
		graphics.fill(x + 1, y + 2, x + 3, y1 - 3, WHITE);
		graphics.fill(x + 3, y1 - 3, x1 - 2, y1 - 1, DARK);
		graphics.fill(x1 - 3, y + 3, x1 - 1, y1 - 2, DARK);
	}

	/** A tab along the top (x: its left edge; y: the panel's top). */
	private static void topTab(final GuiGraphicsExtractor graphics, final int x, final int y, final boolean picked) {
		final int top = y - (picked ? 22 : 20);
		final int bottom = picked ? y + 3 : y;
		graphics.fill(x + 1, top, x + 21, top + 1, BLACK);
		graphics.fill(x, top + 1, x + 1, bottom, BLACK);
		graphics.fill(x + 21, top + 1, x + 22, bottom, BLACK);
		graphics.fill(x + 1, top + 1, x + 21, bottom, picked ? GREY : 0xFFA9A9A9);
		graphics.fill(x + 1, top + 1, x + 20, top + 3, picked ? WHITE : 0xFFD2D2D2);
		graphics.fill(x + 1, top + 1, x + 3, bottom, picked ? WHITE : 0xFFD2D2D2);
		graphics.fill(x + 19, top + 3, x + 21, bottom, picked ? DARK : 0xFF6A6A6A);
	}

	/** A tab down the left (x: the panel's left; y: the tab's top). */
	private static void sideTab(final GuiGraphicsExtractor graphics, final int x, final int y, final boolean picked) {
		final int left = x - (picked ? 22 : 20);
		final int right = picked ? x + 3 : x;
		graphics.fill(left, y + 1, left + 1, y + 21, BLACK);
		graphics.fill(left + 1, y, right, y + 1, BLACK);
		graphics.fill(left + 1, y + 21, right, y + 22, BLACK);
		graphics.fill(left + 1, y + 1, right, y + 21, picked ? GREY : 0xFFA9A9A9);
		graphics.fill(left + 1, y + 1, right, y + 3, picked ? WHITE : 0xFFD2D2D2);
		graphics.fill(left + 1, y + 1, left + 3, y + 20, picked ? WHITE : 0xFFD2D2D2);
		graphics.fill(left + 3, y + 19, right, y + 21, picked ? DARK : 0xFF6A6A6A);
	}

	private static void slot(final GuiGraphicsExtractor graphics, final int x, final int y) {
		graphics.fill(x, y, x + 18, y + 18, SLOT_FILL);
		graphics.fill(x, y, x + 17, y + 1, SLOT_DARK);
		graphics.fill(x, y, x + 1, y + 17, SLOT_DARK);
		graphics.fill(x + 1, y + 17, x + 18, y + 18, WHITE);
		graphics.fill(x + 17, y + 1, x + 18, y + 18, WHITE);
	}

	private static void bevel(final GuiGraphicsExtractor graphics, final int x0, final int y0, final int x1, final int y1, final int fill,
		final int light, final int dark) {
		graphics.fill(x0, y0, x1, y1, fill);
		graphics.fill(x0, y0, x1 - 1, y0 + 1, light);
		graphics.fill(x0, y0, x0 + 1, y1 - 1, light);
		graphics.fill(x0 + 1, y1 - 1, x1, y1, dark);
		graphics.fill(x1 - 1, y0 + 1, x1, y1, dark);
	}

	/** A little mark in a slot's corner: a dash (left alone) or a dot (eaten). */
	private static void badge(final GuiGraphicsExtractor graphics, final int x, final int y, final int edge, final int fill, final boolean dash) {
		graphics.fill(x, y, x + 6, y + 6, edge);
		graphics.fill(x + 1, y + 1, x + 5, y + 5, fill);
		if (dash) {
			graphics.fill(x + 1, y + 2, x + 5, y + 4, 0xFFFFFFFF);
		} else {
			graphics.fill(x + 2, y + 2, x + 4, y + 4, 0xFF5A3A08);
		}
	}
}
