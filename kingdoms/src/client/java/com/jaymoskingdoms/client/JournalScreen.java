package com.jaymoskingdoms.client;

import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Casebook;
import com.jaymoskingdoms.Crumbs;
import com.jaymoskingdoms.Journal;
import com.jaymoskingdoms.QuestPast;
import com.jaymoskingdoms.Tales;
import com.jaymoskingdoms.RealmMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.jaymoskingdoms.client.ui.FlatButton;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/**
 * (0.5.49) The traveller's journal ({@link Journal}): three pages. <b>Quests</b>: each quest you carry, who gave it, its
 * story, what's left and which way it lies. <b>Map</b>: the land about you as a map draws it (only what your eyes have
 * loaded; the rest is blank parchment), with you, your quests' places and the settlements on it, and zoom. <b>Reputation</b>:
 * what each settlement you know thinks of you. (0.7.40) Restyled like the H screen: a header, striped rows that light up
 * under the mouse, and on the quests page a box at the bottom with the hovered (or pressed) quest in full. The illustrated
 * tabs show the current page and light up under the mouse. Two more pages: <b>Stories</b>, each tale you're in or have
 * seen the end of, with what's open now and the notes written so far; <b>Past</b>, the quests you finished, failed or gave
 * up. On the quests page a quest's pin tracks that quest alone on screen ({@link QuestClient}). (Andy's pick B7) Three more:
 * <b>People</b>, <b>Places</b> and <b>Secrets</b>, holding only what you've learned ({@link Crumbs}).
 */
final class JournalScreen extends Screen {
	static final int PANEL_W = 400, PANEL_H = 280, HEADER = 34, TAB_H = 20, BODY_Y = 60, FOOTER = 24, QUEST_ROW = 18,
		REP_ROW = 24, DETAIL_LINES = 7;
	/** The map's largest size on screen, one drawn cell's size, and room kept for its legend (px; blocks per cell for zoom). */
	static final int MAX_MAP_SIZE = 176, CELL = 2, MAP_SIDEBAR = 150;
	private static final Identifier TAB_ICONS = JaymosKingdoms.id("textures/gui/journal/tabs.png");
	static final int[] ZOOMS = {1, 2, 4, 8, 16, 32};
	static final int DEFAULT_ZOOM = 2;
	static final int COLOR_TEXT = Ui.TEXT, COLOR_DIM = Ui.DIM, COLOR_ROYAL = 0xFFFF6A50, COLOR_GOLD = Ui.GOLD, COLOR_DONE = 0xFF66EE66,
		COLOR_PARCHMENT = Ui.PAPER, COLOR_HATED = 0xFFE04040;
	static final int QUESTS = 0, MAP = 1, REPUTATION = 2, STORIES = 3, PAST = 4, CASEBOOK = 5, PEOPLE = 6, PLACES = 7, SECRETS = 8, BESTIARY = 9,
		POWERS = 10;
	/**
	 * The pages' tabs, in order; the first three have their icons in {@link #TAB_ICONS}, the rest show an item. (Andy's power
	 * guide picks) With Jaymo's Powers, a last page: the power guide ({@link PowersGuide}).
	 */
	private static final String[] TABS = PowersGuide.PRESENT
		? new String[] {"quests", "map", "reputation", "stories", "past", "casebook", "people", "places", "secrets", "bestiary", "powers"}
		: new String[] {"quests", "map", "reputation", "stories", "past", "casebook", "people", "places", "secrets", "bestiary"};
	/** A tab shown by its icon alone (when the names don't all fit, every tab but the open one): its width (px). */
	static final int TAB_ICON_W = 24;
	/** A tab's width beside its name (icon and edges), the gap between two tabs, and the size of a quest's pin (px). */
	static final int TAB_PAD = 31, TAB_GAP = 4, PIN = 9;
	/** Stories: the list's widest, a row's height, and where the picked tale's text starts under its name. Past: an entry's head, and the gap to the next. */
	static final int STORY_LIST_W = 130, STORY_ROW = 18, STORY_HEAD = 31, PAST_HEAD = 14, PAST_GAP = 2;
	static final int COLOR_ENDED = COLOR_DONE, COLOR_ENDED_BADLY = COLOR_HATED;

	private static int lastPage = QUESTS, lastZoom = DEFAULT_ZOOM;
	/** Xaero's Minimap is installed: the map page shows it ({@link XaeroJournalMinimap}), our own map is the fallback. */
	static final boolean XAERO_MINIMAP = FabricLoader.getInstance().isModLoaded("xaerominimap");
	/** Xaero's World Map is installed: the map page has a button that opens it ({@link XaeroJournalMap}). */
	static final boolean XAERO_WORLD_MAP = FabricLoader.getInstance().isModLoaded("xaeroworldmap");
	/** Ember's Atlas is installed: the map page shows its minimap and its "World map" button opens its world map ({@link EmbersJournalMap}), before Xaero's. */
	static final boolean EMBERS_ATLAS = FabricLoader.getInstance().isModLoaded("embersatlas");
	/** The zoom step of Ember's Atlas's map on the page, kept between openings; -1 until set (starts at the player's own). */
	private static int atlasZoom = -1;

	private final Journal.Book book;
	private final KeyMapping key;
	private int page = lastPage, zoom = lastZoom, scroll;
	/** The quest last pressed, shown in the box when none is pointed at. */
	private int selected;
	/** Each tab's width, for this panel. */
	private int[] tabWidths = new int[TABS.length];
	/** Stories: the tale picked, the one its text was last wrapped for, that text, and how far it's scrolled (lines). */
	private int story, storyWrapped = -1, textScroll;
	/** (Andy's pick e1) The picked tale's page shows its map instead of its notes; the map's first row shown. */
	private boolean storyMap;
	private int mapScroll;
	private List<MapRow> mapRows = List.of();
	private int mapBuilt = -1;
	private List<StoryLine> storyText = List.of();
	/** Past: each entry's text, wrapped. */
	private List<List<FormattedCharSequence>> pastText = List.of();
	/** People, Places, Secrets: the note picked, the page and note its text was last wrapped for, that text. */
	private int crumb, crumbWrappedPage = -1, crumbWrapped = -1;
	private List<FormattedCharSequence> crumbText = List.of();

	/** One line of a tale's page: a note's first line has a mark before it. */
	/** A row of a tale's map: a part done, a fork (with how many ways), what you chose there, where it stands now, a part to come, the end. */
	private record MapRow(int kind, Component text, int ways) {
		static final int PART = 0, FORK = 1, CHOSE = 2, NOW = 3, NEXT = 4, END = 5;

		boolean node() {
			return kind != CHOSE;
		}
	}

	private record StoryLine(FormattedCharSequence text, int color, boolean note, boolean first) {
	}
	/** The drawn map (ARGB per cell, row by row), its centre when drawn and the zoom and cell count it was drawn at. */
	private int[] cells;
	private int drawnX, drawnZ, drawnZoom = -1, drawnSize = -1;
	/** The realms' borders over {@link #cells} (a holder's colour, or 0), the cells they were made for and the realms' version. */
	private int[] borders;
	private int[] bordersOf;
	private int bordersFor = -1;

	JournalScreen(Journal.Book book, KeyMapping key) {
		super(Component.translatable("item.jaymoskingdoms.journal"));
		this.book = book;
		this.key = key;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int panelW() {
		return Math.min(PANEL_W, this.width - 12 - MenuCompat.SIDE);
	}

	private int panelH() {
		return Math.min(PANEL_H, this.height - 8 - MenuCompat.STRIP);
	}

	private int left() {
		return MenuCompat.centre(this.width, panelW());
	}

	private int top() {
		return Math.max(4 + MenuCompat.STRIP, (this.height - panelH()) / 2);
	}

	/** Whether the map page shows Ember's Atlas's map now ({@link EmbersJournalMap#ready}). */
	private static boolean atlas() {
		return EMBERS_ATLAS && EmbersJournalMap.ready();
	}

	/** The width of a map mod's map when the map page shows one (Ember's Atlas's in our own map's box, or Xaero's minimap), else -1 (our own map). */
	private int xaeroWidth() {
		if (atlas()) {
			return mapSize();
		}
		return XAERO_MINIMAP ? XaeroJournalMinimap.width() : -1;
	}

	/** The map box's width on the map page: a map mod's, or our own map's. */
	private int shownMapSize() {
		int xaero = xaeroWidth();
		return xaero > 0 ? xaero : mapSize();
	}

	private int mapSize() {
		int fit = Math.min(MAX_MAP_SIZE, Math.min(panelW() - MAP_SIDEBAR, panelH() - BODY_Y - FOOTER - 12));
		return Math.max(96, fit / CELL * CELL);
	}

	private int tabW(int which) {
		return tabWidths[which];
	}

	private int tabX(int which) {
		int x = left() + 10;
		for (int i = 0; i < which; i++) {
			x += tabWidths[i] + TAB_GAP;
		}
		return x;
	}

	/**
	 * The tabs share the panel's width by what each one's name needs. When the names don't all fit, every tab but the open
	 * one shows its icon alone (its name under the mouse), and the open one has the rest (a name still too long slides).
	 */
	private void layTabs() {
		int room = panelW() - 20 - (TABS.length - 1) * TAB_GAP, need = 0;
		for (int i = 0; i < TABS.length; i++) {
			tabWidths[i] = TAB_PAD + this.font.width(Component.translatable("journal.jaymoskingdoms.tab." + TABS[i]));
			need += tabWidths[i];
		}
		if (need <= room) {
			return;
		}
		for (int i = 0; i < TABS.length; i++) {
			tabWidths[i] = i == page ? Math.max(TAB_ICON_W, room - (TABS.length - 1) * TAB_ICON_W) : TAB_ICON_W;
		}
	}

	/** Whether tab {@code i} has room for its name. */
	private boolean named(int i) {
		return tabWidths[i] - TAB_PAD >= 12;
	}

	/** (0.7.649) The panel's top-left corner, where Jaymo's Powers' character menu hangs its tabs ({@link MenuCompat}). */
	int[] corner() {
		return new int[] {left(), top()};
	}

	private int detailY() {
		return top() + panelH() - FOOTER - (10 + DETAIL_LINES * Ui.LINE + 2);
	}

	private int questRows() {
		return Math.max(1, (detailY() - 4 - top() - BODY_Y) / QUEST_ROW);
	}

	private int repRows() {
		return Math.max(1, (panelH() - FOOTER - 4 - BODY_Y) / REP_ROW);
	}

	private int storyRows() {
		return Math.max(1, (panelH() - FOOTER - 4 - BODY_Y) / STORY_ROW);
	}

	private int storyListW() {
		return Math.min(STORY_LIST_W, panelW() / 3);
	}

	/** Where the picked tale's page starts, right of the list. */
	private int storyTextX() {
		return left() + 6 + storyListW() + 7;
	}

	private int storyTextRows() {
		return Math.max(1, (storyRows() * STORY_ROW - STORY_HEAD - 2) / Ui.LINE);
	}

	private int pastView() {
		return panelH() - FOOTER - 4 - BODY_Y;
	}

	private int pastHeight(int index) {
		int lines = pastText.get(index).size();
		return PAST_HEAD + lines * Ui.LINE + (lines > 0 ? 2 : 0);
	}

	/** The furthest the past page scrolls: the first entry from which all the rest fit. */
	private int pastMaxScroll() {
		int room = pastView(), i = pastText.size();
		while (i > 0 && room >= pastHeight(i - 1)) {
			room -= pastHeight(--i) + PAST_GAP;
		}
		return Math.min(i, Math.max(0, pastText.size() - 1));
	}

	@Override
	protected void init() {
		layTabs();
		storyWrapped = -1;
		mapBuilt = -1;
		pastText = new ArrayList<>();
		for (QuestPast.Entry e : book.past()) {
			pastText.add(e.text().getString().isEmpty() ? List.of() : this.font.split(e.text(), panelW() - 26));
		}
		int fy = top() + panelH() - FOOTER + 4;
		if (page == MAP) {
			int bx = left() + 12 + shownMapSize() + 12;
			boolean atlas = atlas();
			boolean ours = atlas || xaeroWidth() <= 0;
			if (ours) {
				// (Ember's Atlas's map zooms by its own steps)
				int step = atlas ? atlasZoom() : zoom, steps = atlas ? EmbersJournalMap.ZOOMS : ZOOMS.length;
				Button in = FlatButton.builder(Component.literal("+"), b -> zoom(-1)).bounds(bx, top() + BODY_Y, 20, 16).build();
				Button out = FlatButton.builder(Component.literal("-"), b -> zoom(1)).bounds(bx + 24, top() + BODY_Y, 20, 16).build();
				in.active = step > 0;
				out.active = step < steps - 1;
				addRenderableWidget(in);
				addRenderableWidget(out);
			}
			if (atlas) {
				int wx = bx + 48;
				addRenderableWidget(FlatButton.builder(Component.translatable("journal.jaymoskingdoms.world_map"), b -> EmbersJournalMap.openWorldMap())
					.bounds(wx, top() + BODY_Y, Math.min(90, left() + panelW() - 9 - wx), 16).build());
			} else if (XAERO_WORLD_MAP) {
				int wx = ours ? bx + 48 : bx;
				addRenderableWidget(FlatButton.builder(Component.translatable("journal.jaymoskingdoms.world_map"), b -> XaeroJournalMap.open(this))
					.bounds(wx, top() + BODY_Y, Math.min(90, left() + panelW() - 9 - wx), 16).build());
			}
		}
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.done"), b -> onClose()).bounds(left() + panelW() - 66, fy, 60, 16).build());
		// ((0.7.618, Rivals patch 3) the ladders of captains you know of)
		addRenderableWidget(FlatButton.builder(Component.translatable("ladder.jaymoskingdoms.button"), b -> LadderScreen.ask()).bounds(left() + 6, fy, 70, 16).build());
	}

	private void show(int which) {
		page = lastPage = which;
		scroll = 0;
		textScroll = 0;
		crumb = 0;
		crumbWrapped = -1;
		rebuildWidgets();
	}

	private void zoom(int by) {
		if (atlas()) {
			atlasZoom = Mth.clamp(atlasZoom() + by, 0, EmbersJournalMap.ZOOMS - 1);
		} else {
			zoom = lastZoom = Mth.clamp(zoom + by, 0, ZOOMS.length - 1);
		}
		rebuildWidgets();
	}

	/** Ember's Atlas's zoom step on the page: the last one picked here, at first the player's own. */
	private static int atlasZoom() {
		if (atlasZoom < 0) {
			atlasZoom = EmbersJournalMap.playerZoom();
		}
		return atlasZoom;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (key.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (page == POWERS) {
			return PowersGuide.scroll((int)x, (int)y, scrollY);
		}
		if (page == MAP) {
			if (scrollY != 0 && (atlas() || xaeroWidth() <= 0)) {
				zoom(scrollY > 0 ? -1 : 1);
			}
			return true;
		}
		if (page == STORIES && x >= storyTextX() && storyMap) {
			mapScroll = Mth.clamp(mapScroll - (int)Math.signum(scrollY), 0, Math.max(0, mapRows.size() - storyTextRows()));
			return true;
		}
		if (page == STORIES && x >= storyTextX()) {
			textScroll = Mth.clamp(textScroll - (int)Math.signum(scrollY), 0, Math.max(0, storyText.size() - storyTextRows()));
			return true;
		}
		if (crumbsPage() && x >= storyTextX()) {
			textScroll = Mth.clamp(textScroll - (int)Math.signum(scrollY), 0, Math.max(0, crumbText.size() - storyTextRows()));
			return true;
		}
		int rows = switch (page) {
			case QUESTS -> book.entries().size() - questRows();
			case STORIES -> book.stories().size() - storyRows();
			case PAST -> pastMaxScroll();
			case CASEBOOK -> Math.max(JournalClient.casebook.clues().size(), JournalClient.casebook.faces().size()) - casebookRows();
			case PEOPLE, PLACES, SECRETS, BESTIARY -> notes().size() - storyRows();
			default -> (int)book.places().stream().filter(Journal.Place::rated).count() - repRows();
		};
		scroll = Mth.clamp(scroll - (int)Math.signum(scrollY), 0, Math.max(0, rows));
		return true;
	}

	private int tabAt(int mouseX, int mouseY) {
		int y = top() + HEADER + 2;
		for (int i = 0; i < TABS.length; i++) {
			if (Ui.over(mouseX, mouseY, tabX(i), y, tabW(i), TAB_H)) {
				return i;
			}
		}
		return -1;
	}

	private void click() {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int mouseX = (int)event.x(), mouseY = (int)event.y();
		int tab = tabAt(mouseX, mouseY);
		if (tab >= 0) {
			if (tab != page) {
				show(tab);
				click();
			}
			return true;
		}
		if (page == QUESTS) {
			int index = questAt(mouseX, mouseY);
			if (index >= 0) {
				String quest = book.entries().get(index).quest();
				if (!quest.isEmpty() && overPin(mouseX, mouseY, index)) {
					// (the same pin again lets go of it)
					QuestClient.pin(quest.equals(QuestClient.pinned()) ? "" : quest);
				} else {
					selected = index;
				}
				click();
				return true;
			}
		}
		if (page == POWERS && PowersGuide.click(mouseX, mouseY)) {
			return true;
		}
		if (page == CASEBOOK && casebookClick(mouseX, mouseY)) {
			click();
			return true;
		}
		if (page == STORIES) {
			int index = storyAt(mouseX, mouseY);
			if (index >= 0) {
				story = index;
				click();
				return true;
			}
			int toggle = storyToggleAt(mouseX, mouseY);
			if (toggle >= 0 && (toggle == 1) != storyMap) {
				storyMap = toggle == 1;
				mapScroll = 0;
				click();
				return true;
			}
		}
		if (crumbsPage()) {
			int index = crumbAt(mouseX, mouseY);
			if (index >= 0) {
				crumb = index;
				click();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top(), w = panelW();
		Ui.panel(graphics, x, y, w, panelH(), COLOR_GOLD);
		// the header: the journal, and what this page holds
		graphics.item(new ItemStack(Journal.JOURNAL), x + 8, y + 8);
		Ui.line(graphics, this.font, this.title, x + 28, y + 8, w - 36, COLOR_GOLD);
		long rated = book.places().stream().filter(Journal.Place::rated).count();
		Component sub = switch (page) {
			case MAP -> xaeroWidth() > 0 ? Component.translatable("journal.jaymoskingdoms.sub.map_xaero")
				: Component.translatable("journal.jaymoskingdoms.sub.map", mapSize() * ZOOMS[zoom] / CELL);
			case REPUTATION -> Component.translatable("journal.jaymoskingdoms.sub.reputation", rated);
			case STORIES -> {
				long open = book.stories().stream().filter(s -> s.state() == 0).count();
				yield Component.translatable("journal.jaymoskingdoms.sub.stories", open, book.stories().size() - open);
			}
			case PAST -> Component.translatable("journal.jaymoskingdoms.sub.past", book.past().size());
			case POWERS -> Component.translatable("journal.jaymoskingdoms.sub.powers");
			case CASEBOOK -> Component.translatable("journal.jaymoskingdoms.sub.casebook", JournalClient.casebook.clues().size(), JournalClient.casebook.faces().size());
			case PEOPLE, PLACES, SECRETS, BESTIARY -> Component.translatable("journal.jaymoskingdoms.sub." + TABS[page], notes().size());
			default -> Component.translatable("journal.jaymoskingdoms.sub.quests", book.entries().size());
		};
		Ui.line(graphics, this.font, sub, x + 28, y + 18, w - 36, COLOR_DIM);
		Ui.rule(graphics, x + 6, x + w - 6, y + HEADER - 4);
		tabs(graphics, mouseX, mouseY);
		int bodyTop = y + BODY_Y;
		switch (page) {
			case MAP -> map(graphics, x + 12, bodyTop, mouseX, mouseY, a);
			case REPUTATION -> reputation(graphics, x, bodyTop, mouseX, mouseY);
			case STORIES -> stories(graphics, x, bodyTop, mouseX, mouseY);
			case PAST -> past(graphics, x, bodyTop, mouseX, mouseY);
			case CASEBOOK -> casebook(graphics, x, bodyTop, mouseX, mouseY);
			case PEOPLE, PLACES, SECRETS, BESTIARY -> crumbs(graphics, x, bodyTop, mouseX, mouseY);
			case POWERS -> PowersGuide.draw(graphics, x + 6, bodyTop - 1, w - 12, panelH() - FOOTER - BODY_Y - 2, mouseX, mouseY);
			default -> quests(graphics, x, bodyTop, mouseX, mouseY);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	/** Original journal icons and labels, with the same hover and picked fills as the newer screens' chips. */
	private void tabs(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int y = top() + HEADER + 2;
		for (int i = 0; i < TABS.length; i++) {
			int x = tabX(i), w = tabW(i);
			boolean picked = page == i, hover = Ui.over(mouseX, mouseY, x, y, w, TAB_H);
			graphics.fill(x, y, x + w, y + TAB_H, picked ? Ui.ROW_PICKED : hover ? Ui.ROW_HOVER : Ui.CHIP);
			graphics.fill(x, y + TAB_H - 2, x + w, y + TAB_H, picked ? COLOR_GOLD : hover ? Ui.ROW_HOVER : Ui.ROW);
			int ix = named(i) ? x + 5 : x + (w - 16) / 2;
			if (i < 3) {
				graphics.blit(RenderPipelines.GUI_TEXTURED, TAB_ICONS, ix, y + 2, i * 16.0F, 0.0F, 16, 16, 16, 16, 48, 16);
			} else {
				graphics.item(tabIcon(i), ix, y + 2);
			}
			Component name = Component.translatable("journal.jaymoskingdoms.tab." + TABS[i]);
			if (named(i)) {
				Ui.line(graphics, this.font, name, x + 26, y + 6, w - 31, picked ? COLOR_GOLD : hover ? COLOR_TEXT : COLOR_DIM);
			} else if (hover) {
				Ui.tip(graphics, this.font, name, mouseX, mouseY);
			}
		}
	}

	/** The item a tab past the first three shows. */
	private static ItemStack tabIcon(int i) {
		return new ItemStack(switch (i) {
			case STORIES -> Items.WRITABLE_BOOK;
			case CASEBOOK -> Items.SPYGLASS;
			case PEOPLE -> Items.NAME_TAG;
			case PLACES -> Items.COMPASS;
			case SECRETS -> Items.PAPER;
			case BESTIARY -> Items.FISHING_ROD;
			case POWERS -> Items.NETHER_STAR;
			default -> Items.CLOCK;
		});
	}

	// ---- people, places, secrets, bestiary -------------------------------------------------------------------------------

	private boolean crumbsPage() {
		return page == PEOPLE || page == PLACES || page == SECRETS || page == BESTIARY;
	}

	/** The notes on this page ({@link Crumbs}): {@link #PEOPLE} is page 0 of theirs. */
	private List<Crumbs.Note> notes() {
		int tab = page - PEOPLE;
		List<Crumbs.Note> out = new ArrayList<>();
		for (Crumbs.Note n : JournalClient.crumbs.notes()) {
			if (n.tab() == tab) {
				out.add(n);
			}
		}
		return out;
	}

	private int crumbAt(int mouseX, int mouseY) {
		int x = left(), top = top() + BODY_Y;
		int end = Math.min(notes().size(), scroll + storyRows());
		for (int i = scroll; i < end; i++) {
			int ry = top + (i - scroll) * STORY_ROW;
			if (Ui.over(mouseX, mouseY, x + 6, ry, storyListW(), STORY_ROW - 1)) {
				return i;
			}
		}
		return -1;
	}

	/** The picked note's lines wrapped to {@code width}, each line's first row marked. */
	private List<FormattedCharSequence> wrap(Crumbs.Note n, int width) {
		List<FormattedCharSequence> out = new ArrayList<>();
		for (Component line : n.lines()) {
			out.addAll(this.font.split(line, width));
		}
		return out;
	}

	/**
	 * A row per subject down the left (the last learned of first, then those only met or walked into), and the pressed
	 * one beside them: its name, where it is if that's known, and everything learned of it, which the wheel scrolls.
	 */
	private void crumbs(GuiGraphicsExtractor graphics, int x, int top, int mouseX, int mouseY) {
		int w = panelW(), rows = storyRows(), h = rows * STORY_ROW + 2;
		List<Crumbs.Note> notes = notes();
		if (notes.isEmpty()) {
			Ui.well(graphics, x + 5, top - 1, w - 10, h);
			graphics.centeredText(this.font, Component.translatable("journal.jaymoskingdoms.crumbs.none." + TABS[page]), x + w / 2, top + 20, COLOR_DIM);
			return;
		}
		int listW = storyListW();
		Ui.well(graphics, x + 5, top - 1, listW + 2, h);
		scroll = Mth.clamp(scroll, 0, Math.max(0, notes.size() - rows));
		crumb = Mth.clamp(crumb, 0, notes.size() - 1);
		int hovered = crumbAt(mouseX, mouseY);
		int end = Math.min(notes.size(), scroll + rows);
		for (int i = scroll; i < end; i++) {
			Crumbs.Note n = notes.get(i);
			int ry = top + (i - scroll) * STORY_ROW;
			boolean learned = n.day() > 0L;
			graphics.fill(x + 6, ry, x + 6 + listW, ry + STORY_ROW - 1, i == hovered ? Ui.ROW_HOVER : i == crumb ? Ui.ROW_PICKED : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
			graphics.fill(x + 6, ry, x + 8, ry + STORY_ROW - 1, learned ? COLOR_GOLD : COLOR_DIM);
			Ui.line(graphics, this.font, n.name(), x + 12, ry + 4, listW - 9, learned ? COLOR_TEXT : COLOR_DIM);
		}
		Ui.scrollbar(graphics, x + 6 + listW + 2, top, rows * STORY_ROW, rows, notes.size(), scroll);
		Crumbs.Note shown = notes.get(crumb);
		int px = storyTextX(), pw = x + w - 6 - px;
		Ui.well(graphics, px - 1, top - 1, pw + 2, h);
		Ui.line(graphics, this.font, shown.name(), px + 5, top + 4, pw - 10, COLOR_TEXT);
		// (the Bestiary's pages are written fresh, so no day: a fish's best catch carries its own)
		Component sub = shown.pos().map(p -> (Component)Component.translatable("journal.jaymoskingdoms.crumbs.at", p.getX(), p.getZ()))
			.orElse(shown.day() > 0L && page != BESTIARY ? Component.translatable("journal.jaymoskingdoms.crumbs.day", shown.day()) : Component.empty());
		Ui.line(graphics, this.font, sub, px + 5, top + 14, pw - 10, COLOR_DIM);
		Ui.rule(graphics, px + 4, px + pw - 4, top + STORY_HEAD - 5);
		if (crumbWrapped != crumb || crumbWrappedPage != page) {
			crumbText = wrap(shown, pw - 10);
			crumbWrapped = crumb;
			crumbWrappedPage = page;
			textScroll = 0;
		}
		int view = storyTextRows();
		textScroll = Mth.clamp(textScroll, 0, Math.max(0, crumbText.size() - view));
		for (int i = textScroll; i < Math.min(crumbText.size(), textScroll + view); i++) {
			graphics.text(this.font, crumbText.get(i), px + 5, top + STORY_HEAD + (i - textScroll) * Ui.LINE, COLOR_TEXT);
		}
		Ui.scrollbar(graphics, x + w - 4, top + STORY_HEAD, view * Ui.LINE, view, crumbText.size(), textScroll);
	}

	// ---- casebook --------------------------------------------------------------------------------------------------------

	private int casebookRows() {
		return Math.max(1, (panelH() - BODY_Y - FOOTER - 8) / QUEST_ROW);
	}

	/** Each half of the page's width. */
	private int casebookHalf() {
		return (panelW() - 36) / 2;
	}

	private static Component markName(int mark) {
		return Component.translatable("casebook.jaymoskingdoms.mark." + mark);
	}

	private static int markColor(int mark) {
		return switch (mark) {
			case Casebook.SUSPECT -> COLOR_HATED;
			case Casebook.GONE -> COLOR_GOLD;
			case Casebook.DEAD -> COLOR_DIM;
			default -> COLOR_TEXT;
		};
	}

	/** A press on a clue pins or unpins it; on a face, goes on to its next mark. */
	private boolean casebookClick(int mouseX, int mouseY) {
		int rows = casebookRows(), top = top() + BODY_Y, half = casebookHalf();
		Casebook.Page cb = JournalClient.casebook;
		for (int r = 0; r < rows; r++) {
			int y = top + r * QUEST_ROW;
			int ci = scroll + r;
			if (ci < cb.clues().size() && Ui.over(mouseX, mouseY, left() + 12, y, half, QUEST_ROW - 2)) {
				ClientPlayNetworking.send(new Casebook.Act(false, cb.clues().get(ci).id(), 0));
				return true;
			}
			if (ci < cb.faces().size() && Ui.over(mouseX, mouseY, left() + 24 + half, y, half, QUEST_ROW - 2)) {
				Casebook.Face f = cb.faces().get(ci);
				ClientPlayNetworking.send(new Casebook.Act(true, f.uuid(), (f.mark() + 1) % 4));
				return true;
			}
		}
		return false;
	}

	/** Left: what you've noticed (press to pin). Right: the faces you know, each marked as you see fit (press to change the mark). */
	private void casebook(GuiGraphicsExtractor graphics, int x, int y, int mouseX, int mouseY) {
		Casebook.Page cb = JournalClient.casebook;
		int half = casebookHalf(), rows = casebookRows();
		if (cb.clues().isEmpty() && cb.faces().isEmpty()) {
			Component none = Component.translatable("casebook.jaymoskingdoms.empty.short");
			Ui.line(graphics, this.font, none, x + 14, y + 4, panelW() - 28, COLOR_DIM);
			// (what the casebook keeps and how to use it: the empty line's hover box)
			if (Ui.over(mouseX, mouseY, x + 14, y + 2, panelW() - 28, 12)) {
				Ui.hover(graphics, this.font, none, Component.translatable("casebook.jaymoskingdoms.empty"), mouseX, mouseY);
			}
			return;
		}
		for (int r = 0; r < rows; r++) {
			int ry = y + r * QUEST_ROW, i = scroll + r;
			if (i < cb.clues().size()) {
				Casebook.Clue c = cb.clues().get(i);
				boolean hover = Ui.over(mouseX, mouseY, x + 12, ry, half, QUEST_ROW - 2);
				graphics.fill(x + 12, ry, x + 12 + half, ry + QUEST_ROW - 2, c.pinned() ? Ui.ROW_PICKED : hover ? Ui.ROW_HOVER : Ui.ROW);
				Component text = Component.translatable("casebook.jaymoskingdoms.clue." + c.kind(), c.arg());
				Ui.line(graphics, this.font, Component.translatable(c.pinned() ? "casebook.jaymoskingdoms.pinned" : "casebook.jaymoskingdoms.unpinned", text),
					x + 16, ry + 5, half - 8, c.pinned() ? COLOR_GOLD : COLOR_TEXT);
				if (hover) {
					// (Andy's menu picks: what a press does is in the hover box)
					Ui.hover(graphics, this.font, text, Component.translatable(c.pinned() ? "casebook.jaymoskingdoms.unpin.tip" : "casebook.jaymoskingdoms.pin.tip"),
						mouseX, mouseY);
				}
			}
			if (i < cb.faces().size()) {
				Casebook.Face f = cb.faces().get(i);
				int fx = x + 24 + half;
				boolean hover = Ui.over(mouseX, mouseY, fx, ry, half, QUEST_ROW - 2);
				graphics.fill(fx, ry, fx + half, ry + QUEST_ROW - 2, hover ? Ui.ROW_HOVER : Ui.ROW);
				Component who = f.trade().isEmpty() || f.trade().equals("none") ? Component.literal(f.name())
					: Component.translatable("casebook.jaymoskingdoms.face", f.name(), Component.translatable("entity.minecraft.villager." + f.trade()));
				Ui.line(graphics, this.font, who, fx + 4, ry + 5, half - 70, markColor(f.mark()));
				Ui.line(graphics, this.font, Component.translatable("casebook.jaymoskingdoms.seen", f.seen(), markName(f.mark())), fx + half - 66, ry + 5, 62, markColor(f.mark()));
				if (hover) {
					int next = (f.mark() + 1) % 4;
					Ui.hover(graphics, this.font, who, f.mark() == 0 ? Component.translatable("casebook.jaymoskingdoms.mark.tip.none", markName(next))
						: next == 0 ? Component.translatable("casebook.jaymoskingdoms.mark.tip.clear", markName(f.mark()))
						: Component.translatable("casebook.jaymoskingdoms.mark.tip", markName(f.mark()), markName(next)), mouseX, mouseY);
				}
			}
		}
	}

	// ---- quests ----------------------------------------------------------------------------------------------------------

	private int questAt(int mouseX, int mouseY) {
		int x = left(), top = top() + BODY_Y;
		int end = Math.min(book.entries().size(), scroll + questRows());
		for (int i = scroll; i < end; i++) {
			if (Ui.over(mouseX, mouseY, x + 6, top + (i - scroll) * QUEST_ROW, panelW() - 12, QUEST_ROW - 1)) {
				return i;
			}
		}
		return -1;
	}

	private static int questColor(Journal.Entry e) {
		return e.ready() ? COLOR_DONE : e.royal() ? COLOR_ROYAL : COLOR_GOLD;
	}

	/** Whether the mouse is on the pin of the quest in row {@code index} (a little more than the pin itself). */
	private boolean overPin(int mouseX, int mouseY, int index) {
		return Ui.over(mouseX, mouseY, left() + panelW() - 10 - PIN - 2, top() + BODY_Y + (index - scroll) * QUEST_ROW + 2, PIN + 4, PIN + 4);
	}

	/** A quest's pin: a small box, filled while that quest is the one tracked on screen. */
	private void pin(GuiGraphicsExtractor graphics, int x, int y, boolean on, boolean hover) {
		int rim = hover ? COLOR_TEXT : on ? COLOR_GOLD : COLOR_DIM;
		graphics.fill(x, y, x + PIN, y + PIN, Ui.CHIP);
		graphics.fill(x, y, x + PIN, y + 1, rim);
		graphics.fill(x, y + PIN - 1, x + PIN, y + PIN, rim);
		graphics.fill(x, y + 1, x + 1, y + PIN - 1, rim);
		graphics.fill(x + PIN - 1, y + 1, x + PIN, y + PIN - 1, rim);
		if (on) {
			graphics.fill(x + 3, y + 3, x + PIN - 3, y + PIN - 3, COLOR_GOLD);
		}
	}

	/** A row per quest (its name, what's left, which way it lies), and the hovered or pressed one in full under them. */
	private void quests(GuiGraphicsExtractor graphics, int x, int top, int mouseX, int mouseY) {
		int w = panelW();
		List<Journal.Entry> entries = book.entries();
		Ui.well(graphics, x + 5, top - 1, w - 10, questRows() * QUEST_ROW + 2);
		if (entries.isEmpty()) {
			graphics.centeredText(this.font, Component.translatable("journal.jaymoskingdoms.no_quests"), x + w / 2, top + 20, COLOR_DIM);
			return;
		}
		scroll = Mth.clamp(scroll, 0, Math.max(0, entries.size() - questRows()));
		selected = Mth.clamp(selected, 0, entries.size() - 1);
		LocalPlayer player = this.minecraft.player;
		int hovered = questAt(mouseX, mouseY);
		int end = Math.min(entries.size(), scroll + questRows());
		int nameW = Math.min(150, (w - 24) / 2);
		for (int i = scroll; i < end; i++) {
			Journal.Entry e = entries.get(i);
			int ry = top + (i - scroll) * QUEST_ROW;
			int color = questColor(e);
			graphics.fill(x + 6, ry, x + w - 6, ry + QUEST_ROW - 1, i == hovered ? Ui.ROW_HOVER : i == selected ? Ui.ROW_PICKED : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
			graphics.fill(x + 6, ry, x + 8, ry + QUEST_ROW - 1, color);
			Ui.line(graphics, this.font, e.title(), x + 12, ry + 4, nameW, color);
			int right = x + w - 10;
			// (the pin, on the quests that can be tracked; its room is kept on every row so the columns line up)
			if (!e.quest().isEmpty()) {
				boolean on = e.quest().equals(QuestClient.pinned()), over = i == hovered && overPin(mouseX, mouseY, i);
				pin(graphics, right - PIN, ry + 4, on, over);
				if (over) {
					Ui.tip(graphics, this.font, Component.translatable(on ? "journal.jaymoskingdoms.pin.off" : "journal.jaymoskingdoms.pin.on"), mouseX, mouseY);
				}
			}
			right -= PIN + 6;
			if (e.target().isPresent() && player != null && book.here()) {
				Component where = where(player, e.target().get());
				int ww = this.font.width(where);
				graphics.text(this.font, where, right - ww, ry + 4, COLOR_DIM);
				right -= ww + 8;
			}
			int textX = x + 12 + nameW + 8;
			Ui.line(graphics, this.font, e.objective(), textX, ry + 4, right - textX, e.ready() ? COLOR_DONE : COLOR_DIM);
		}
		Ui.scrollbar(graphics, x + w - 4, top, questRows() * QUEST_ROW, questRows(), entries.size(), scroll);
		Journal.Entry shown = entries.get(hovered >= 0 ? hovered : selected);
		List<Component> text = new ArrayList<>();
		text.add(shown.giver().copy().withColor(COLOR_DIM));
		text.add(shown.text());
		text.add(shown.objective().copy().withColor(shown.ready() ? COLOR_DONE : COLOR_GOLD));
		Ui.detail(graphics, this.font, x, detailY(), w, DETAIL_LINES, shown.title(), questColor(shown), text);
	}

	/** How far and which way {@code pos} lies from the player. */
	static Component where(LocalPlayer player, BlockPos pos) {
		double dx = pos.getX() + 0.5 - player.getX(), dz = pos.getZ() + 0.5 - player.getZ();
		int distance = (int)Math.round(Math.sqrt(dx * dx + dz * dz));
		double angle = Math.toDegrees(Math.atan2(dx, dz));
		String[] points = {"s", "se", "e", "ne", "n", "nw", "w", "sw"};
		int i = (int)Math.floorMod(Math.round(angle / 45.0), 8L);
		return Component.translatable("quest.jaymoskingdoms.tracker.where", distance, Component.translatable("quest.jaymoskingdoms.tracker." + points[i]));
	}

	// ---- stories ---------------------------------------------------------------------------------------------------------

	private int storyAt(int mouseX, int mouseY) {
		int x = left(), top = top() + BODY_Y;
		int end = Math.min(book.stories().size(), scroll + storyRows());
		for (int i = scroll; i < end; i++) {
			if (Ui.over(mouseX, mouseY, x + 6, top + (i - scroll) * STORY_ROW, storyListW(), STORY_ROW - 1)) {
				return i;
			}
		}
		return -1;
	}

	private static int storyColor(Tales.Story s) {
		return s.state() == 0 ? COLOR_GOLD : s.state() == 1 ? COLOR_ENDED : COLOR_ENDED_BADLY;
	}

	/** The picked tale's page wrapped to {@code width}: what's open now (or how it ended), then its notes, oldest first. */
	private List<StoryLine> wrap(Tales.Story s, int width) {
		List<StoryLine> out = new ArrayList<>();
		for (FormattedCharSequence line : this.font.split(s.now(), width)) {
			out.add(new StoryLine(line, COLOR_TEXT, false, false));
		}
		if (!out.isEmpty() && !s.lines().isEmpty()) {
			out.add(new StoryLine(FormattedCharSequence.EMPTY, COLOR_TEXT, false, false));
		}
		for (Component note : s.lines()) {
			boolean first = true;
			for (FormattedCharSequence line : this.font.split(note, width - 6)) {
				out.add(new StoryLine(line, COLOR_DIM, true, first));
				first = false;
			}
		}
		return out;
	}

	/**
	 * A row per tale down the left (the ones under way first, then the ones told), and the pressed one's page beside
	 * them: its name, how it stands, what's open now and the notes written so far, which the wheel scrolls.
	 */
	private void stories(GuiGraphicsExtractor graphics, int x, int top, int mouseX, int mouseY) {
		int w = panelW(), rows = storyRows(), h = rows * STORY_ROW + 2;
		List<Tales.Story> stories = book.stories();
		if (stories.isEmpty()) {
			Ui.well(graphics, x + 5, top - 1, w - 10, h);
			graphics.centeredText(this.font, Component.translatable("journal.jaymoskingdoms.no_stories"), x + w / 2, top + 20, COLOR_DIM);
			return;
		}
		int listW = storyListW();
		Ui.well(graphics, x + 5, top - 1, listW + 2, h);
		scroll = Mth.clamp(scroll, 0, Math.max(0, stories.size() - rows));
		story = Mth.clamp(story, 0, stories.size() - 1);
		int hovered = storyAt(mouseX, mouseY);
		int end = Math.min(stories.size(), scroll + rows);
		for (int i = scroll; i < end; i++) {
			Tales.Story s = stories.get(i);
			int ry = top + (i - scroll) * STORY_ROW;
			graphics.fill(x + 6, ry, x + 6 + listW, ry + STORY_ROW - 1, i == hovered ? Ui.ROW_HOVER : i == story ? Ui.ROW_PICKED : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
			graphics.fill(x + 6, ry, x + 8, ry + STORY_ROW - 1, storyColor(s));
			Ui.line(graphics, this.font, s.title(), x + 12, ry + 4, listW - 9, s.state() == 0 ? COLOR_TEXT : COLOR_DIM);
		}
		Ui.scrollbar(graphics, x + 6 + listW + 2, top, rows * STORY_ROW, rows, stories.size(), scroll);
		// the pressed tale's page
		Tales.Story shown = stories.get(story);
		int px = storyTextX(), pw = x + w - 6 - px;
		Ui.well(graphics, px - 1, top - 1, pw + 2, h);
		Ui.line(graphics, this.font, shown.title(), px + 5, top + 4, pw - 10, COLOR_TEXT);
		Ui.line(graphics, this.font, Component.translatable("journal.jaymoskingdoms.story.state." + Mth.clamp(shown.state(), 0, 2)), px + 5, top + 14, pw - 10,
			storyColor(shown));
		Ui.rule(graphics, px + 4, px + pw - 4, top + STORY_HEAD - 5);
		storyToggles(graphics, mouseX, mouseY);
		if (storyMap) {
			storyMap(graphics, shown, px, top, pw);
			Ui.scrollbar(graphics, x + w - 4, top + STORY_HEAD, storyTextRows() * Ui.LINE, storyTextRows(), mapRows.size(), mapScroll);
			return;
		}
		if (storyWrapped != story) {
			storyText = wrap(shown, pw - 10);
			storyWrapped = story;
			textScroll = 0;
		}
		int view = storyTextRows();
		textScroll = Mth.clamp(textScroll, 0, Math.max(0, storyText.size() - view));
		for (int i = textScroll; i < Math.min(storyText.size(), textScroll + view); i++) {
			StoryLine line = storyText.get(i);
			int ly = top + STORY_HEAD + (i - textScroll) * Ui.LINE;
			if (line.first()) {
				graphics.fill(px + 5, ly + 3, px + 7, ly + 5, storyColor(shown));
			}
			graphics.text(this.font, line.text(), px + (line.note() ? 11 : 5), ly, line.color());
		}
		Ui.scrollbar(graphics, x + w - 4, top + STORY_HEAD, view * Ui.LINE, view, storyText.size(), textScroll);
	}

	// ---- a tale's map (Andy's pick e1) -------------------------------------------------------------------------------------

	static final int MAP_SPINE = 14, MAP_TEXT = 24;
	static final int COLOR_SPINE = 0xFF7A6A48, COLOR_STUB = 0x667A6A48, COLOR_FORK = 0xFFFFD54A;

	/** The Notes and Map chips at the page's top right: their boxes, {x, y, w, h} each. */
	private int[][] storyToggleBoxes() {
		int x = left(), w = panelW(), top = top() + BODY_Y;
		int right = x + w - 10;
		int mapW = this.font.width(Component.translatable("journal.jaymoskingdoms.map.tab")) + 8;
		int notesW = this.font.width(Component.translatable("journal.jaymoskingdoms.map.notes")) + 8;
		return new int[][] {{right - mapW - 2 - notesW, top + 3, notesW, 11}, {right - mapW, top + 3, mapW, 11}};
	}

	private int storyToggleAt(int mouseX, int mouseY) {
		if (book.stories().isEmpty()) {
			return -1;
		}
		int[][] boxes = storyToggleBoxes();
		for (int i = 0; i < boxes.length; i++) {
			if (Ui.over(mouseX, mouseY, boxes[i][0], boxes[i][1], boxes[i][2], boxes[i][3])) {
				return i;
			}
		}
		return -1;
	}

	private void storyToggles(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int[][] boxes = storyToggleBoxes();
		String[] keys = {"journal.jaymoskingdoms.map.notes", "journal.jaymoskingdoms.map.tab"};
		for (int i = 0; i < boxes.length; i++) {
			int[] b = boxes[i];
			boolean on = (i == 1) == storyMap, hover = Ui.over(mouseX, mouseY, b[0], b[1], b[2], b[3]);
			graphics.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], on ? Ui.ROW_PICKED : hover ? Ui.ROW_HOVER : Ui.CHIP);
			graphics.text(this.font, Component.translatable(keys[i]), b[0] + 4, b[1] + 2, on ? COLOR_GOLD : COLOR_DIM);
		}
	}

	/** {@code s}'s map as rows: each part played, the choice made at each fork, then where it stands and a "?" (or how it ended). */
	private static List<MapRow> mapRows(Tales.Story s) {
		List<MapRow> rows = new ArrayList<>();
		for (Tales.MapPart part : s.map()) {
			boolean fork = part.ways() >= 2;
			Component label = part.label().getString().isEmpty() ? Component.translatable("journal.jaymoskingdoms.map.talk") : part.label();
			rows.add(new MapRow(fork ? MapRow.FORK : MapRow.PART, label, part.ways()));
			if (!part.chose().getString().isEmpty()) {
				rows.add(new MapRow(MapRow.CHOSE, Component.translatable("journal.jaymoskingdoms.map.you_chose", part.chose()), 0));
			}
		}
		if (s.state() == 0) {
			rows.add(new MapRow(MapRow.NOW, s.now(), 0));
			rows.add(new MapRow(MapRow.NEXT, Component.translatable("journal.jaymoskingdoms.map.next"), 0));
		} else {
			rows.add(new MapRow(MapRow.END, Component.translatable("journal.jaymoskingdoms.map.end." + Mth.clamp(s.state(), 1, 2)), 0));
		}
		return rows;
	}

	/**
	 * The picked tale as a branching line: a dot for each part played, a brighter knot where it forked with the way you
	 * took written under it and short unnamed spurs for the ways you didn't, a ring where it stands now, then a "?" for
	 * what's still to come, or its end. Roads not taken are never named.
	 */
	private void storyMap(GuiGraphicsExtractor graphics, Tales.Story shown, int px, int top, int pw) {
		if (mapBuilt != story) {
			mapRows = mapRows(shown);
			mapBuilt = story;
			mapScroll = 0;
		}
		int view = storyTextRows();
		mapScroll = Mth.clamp(mapScroll, 0, Math.max(0, mapRows.size() - view));
		int spine = px + MAP_SPINE, textX = px + MAP_TEXT, textW = pw - MAP_TEXT - 8;
		int y0 = top + STORY_HEAD;
		// the line itself, from the first node shown to the last, dotted where it runs on into what's to come
		int first = -1, last = -1;
		for (int i = mapScroll; i < Math.min(mapRows.size(), mapScroll + view); i++) {
			if (mapRows.get(i).node()) {
				first = first < 0 ? i : first;
				last = i;
			}
		}
		if (first >= 0) {
			int from = mapScroll > 0 ? y0 : y0 + (first - mapScroll) * Ui.LINE + 4;
			int to = y0 + (last - mapScroll) * Ui.LINE + 4;
			if (last + 1 < mapRows.size() && mapScroll + view < mapRows.size()) {
				to = y0 + view * Ui.LINE;
			}
			for (int y = from; y < to; y++) {
				boolean ahead = mapRows.get(Math.min(mapRows.size() - 1, mapScroll + (y - y0) / Ui.LINE)).kind() == MapRow.NEXT;
				if (!ahead || y % 3 != 0) {
					graphics.fill(spine, y, spine + 1, y + 1, ahead ? COLOR_STUB : COLOR_SPINE);
				}
			}
		}
		for (int i = mapScroll; i < Math.min(mapRows.size(), mapScroll + view); i++) {
			MapRow row = mapRows.get(i);
			int ly = y0 + (i - mapScroll) * Ui.LINE;
			int colour = COLOR_TEXT;
			switch (row.kind()) {
				case MapRow.PART -> graphics.fill(spine - 2, ly + 2, spine + 3, ly + 7, COLOR_GOLD);
				case MapRow.FORK -> {
					// the knot, and a short spur for each way not taken, unnamed
					graphics.fill(spine - 3, ly + 1, spine + 4, ly + 8, COLOR_FORK);
					graphics.fill(spine - 2, ly + 2, spine + 3, ly + 7, COLOR_SPINE);
					graphics.fill(spine - 1, ly + 3, spine + 2, ly + 6, COLOR_FORK);
					for (int k = 0; k < Math.min(3, row.ways() - 1); k++) {
						int sy = ly + 3 + k * 2;
						graphics.fill(spine - 10, sy, spine - 4, sy + 1, COLOR_STUB);
					}
				}
				case MapRow.CHOSE -> colour = COLOR_DIM;
				case MapRow.NOW -> {
					graphics.fill(spine - 3, ly + 1, spine + 4, ly + 8, COLOR_TEXT);
					graphics.fill(spine - 2, ly + 2, spine + 3, ly + 7, Ui.PANEL);
					colour = COLOR_GOLD;
				}
				case MapRow.NEXT -> {
					graphics.text(this.font, "?", spine - 2, ly, COLOR_DIM);
					colour = COLOR_DIM;
				}
				case MapRow.END -> {
					int c = storyColor(shown);
					graphics.fill(spine - 3, ly + 1, spine + 4, ly + 8, c);
					colour = c;
				}
				default -> {
				}
			}
			Ui.line(graphics, this.font, row.text(), row.kind() == MapRow.CHOSE ? textX + 6 : textX, ly, textW - (row.kind() == MapRow.CHOSE ? 6 : 0), colour);
		}
	}

	// ---- past ------------------------------------------------------------------------------------------------------------

	private static int pastColor(int how) {
		return how == QuestPast.DONE ? COLOR_DONE : how == QuestPast.FAILED ? COLOR_HATED : COLOR_DIM;
	}

	/** The quests you're done with, newest first: each one's name, how it went, the day, and under them how it ended. */
	private void past(GuiGraphicsExtractor graphics, int x, int top, int mouseX, int mouseY) {
		int w = panelW(), view = pastView();
		List<QuestPast.Entry> past = book.past();
		Ui.well(graphics, x + 5, top - 1, w - 10, view + 2);
		if (past.isEmpty()) {
			graphics.centeredText(this.font, Component.translatable("journal.jaymoskingdoms.no_past"), x + w / 2, top + 20, COLOR_DIM);
			return;
		}
		int most = pastMaxScroll();
		scroll = Mth.clamp(scroll, 0, most);
		int y = top;
		for (int i = scroll; i < past.size(); i++) {
			int h = pastHeight(i);
			// (one that doesn't fit waits for the wheel; the first is drawn whatever its length, cut at the page's foot)
			if (i > scroll && y + h > top + view) {
				break;
			}
			QuestPast.Entry e = past.get(i);
			int bottom = Math.min(y + h, top + view), color = pastColor(e.how());
			Ui.row(graphics, x + 6, y, x + w - 6, bottom, i, Ui.over(mouseX, mouseY, x + 6, y, w - 12, bottom - y));
			graphics.fill(x + 6, y, x + 8, bottom, color);
			int right = x + w - 10;
			Component day = Component.translatable("journal.jaymoskingdoms.past.day", e.day());
			graphics.text(this.font, day, right - this.font.width(day), y + 3, COLOR_DIM);
			right -= this.font.width(day) + 8;
			Component how = Component.translatable("journal.jaymoskingdoms.past.how." + Mth.clamp(e.how(), 0, 2));
			graphics.text(this.font, how, right - this.font.width(how), y + 3, color);
			right -= this.font.width(how) + 8;
			Ui.line(graphics, this.font, e.title(), x + 12, y + 3, right - x - 12, COLOR_TEXT);
			int ly = y + PAST_HEAD;
			for (FormattedCharSequence line : pastText.get(i)) {
				if (ly + Ui.LINE > top + view) {
					break;
				}
				graphics.text(this.font, line, x + 12, ly, COLOR_DIM);
				ly += Ui.LINE;
			}
			y += h + PAST_GAP;
		}
		Ui.scrollbar(graphics, x + w - 4, top, view, past.size() - most, past.size(), scroll);
	}

	// ---- map -------------------------------------------------------------------------------------------------------------

	private void map(GuiGraphicsExtractor graphics, int x, int y, int mouseX, int mouseY, float partial) {
		LocalPlayer player = this.minecraft.player;
		ClientLevel level = this.minecraft.level;
		if (player == null || level == null) {
			return;
		}
		if (atlas()) {
			int size = mapSize();
			Ui.well(graphics, x - 1, y - 1, size + 2, size + 2);
			if (EmbersJournalMap.draw(graphics, x, y, size, atlasZoom())) {
				// (Ember's Atlas's map draws you, the land, its markers and what's about; beside it, where you stand)
				graphics.text(this.font, Component.translatable("journal.jaymoskingdoms.at", player.getBlockX(), player.getBlockZ()), x + size + 12, y + 24, COLOR_DIM);
				return;
			}
		}
		int xaero = xaeroWidth();
		if (xaero > 0 && XAERO_MINIMAP && XaeroJournalMinimap.draw(graphics, x, y, partial)) {
			// (Xaero's minimap draws you, the land and its waypoints; beside it, where you stand)
			int lx = x + xaero + 12, ly = y + 24;
			graphics.text(this.font, Component.translatable("journal.jaymoskingdoms.at", player.getBlockX(), player.getBlockZ()), lx, ly, COLOR_DIM);
			return;
		}
		int size = mapSize();
		int n = size / CELL;
		if (CastOutMap.empty()) {
			// (the Cast Out road: you don't know these lands yet, so the page is bare, with no marks and no you)
			Ui.well(graphics, x - 1, y - 1, size + 2, size + 2);
			graphics.fill(x, y, x + size, y + size, COLOR_PARCHMENT);
			int lx = x + size + 12, ly = y + 24;
			for (FormattedCharSequence line : this.font.split(Component.translatable("message.jaymoskingdoms.hard.cast.no_map"), left() + panelW() - 9 - lx)) {
				graphics.text(this.font, line, lx, ly, COLOR_DIM);
				ly += 10;
			}
			return;
		}
		int scale = ZOOMS[zoom];
		if (cells == null || drawnZoom != zoom || drawnSize != size) {
			cells = draw(level, MapBand.at(level, player.getY()), player.getBlockX(), player.getBlockZ(), scale, n);
			drawnX = player.getBlockX();
			drawnZ = player.getBlockZ();
			drawnZoom = zoom;
			drawnSize = size;
		}
		Ui.well(graphics, x - 1, y - 1, size + 2, size + 2);
		for (int row = 0; row < n; row++) {
			int run = 0;
			// (a row's cells of one colour are filled as one)
			for (int col = 1; col <= n; col++) {
				if (col == n || cells[row * n + col] != cells[row * n + run]) {
					graphics.fill(x + run * CELL, y + row * CELL, x + col * CELL, y + (row + 1) * CELL, cells[row * n + run]);
					run = col;
				}
			}
		}
		List<Component> hover = new ArrayList<>();
		double half = size / 2.0;
		double perPixel = scale / (double)CELL;
		// the realms (Andy, 2026-12-14, with Xaero's gone: "add both"): each one's border in its holder's colour, and its seat
		List<RealmMap.Realm> realms = level.dimension() == Level.OVERWORLD ? XaeroRealms.realms() : List.of();
		if (!realms.isEmpty()) {
			if (bordersOf != cells || bordersFor != XaeroRealms.version()) {
				borders = borders(realms, drawnX, drawnZ, scale, n);
				bordersOf = cells;
				bordersFor = XaeroRealms.version();
			}
			for (int i = 0; i < n * n; i++) {
				if (borders[i] != 0) {
					int col = i % n, row = i / n;
					graphics.fill(x + col * CELL, y + row * CELL, x + (col + 1) * CELL, y + (row + 1) * CELL, borders[i]);
				}
			}
			for (RealmMap.Realm r : realms) {
				int[] at = marker(x, y, BlockPos.of(r.seat()), perPixel, half);
				graphics.fill(at[0] - 3, at[1] - 3, at[0] + 3, at[1] + 3, 0xFF000000);
				graphics.fill(at[0] - 2, at[1] - 2, at[0] + 2, at[1] + 2, realmColor(r));
				if (Math.abs(mouseX - at[0]) <= 3 && Math.abs(mouseY - at[1]) <= 3) {
					hover.add(Component.literal(r.name()).withColor(realmColor(r)));
					hover.add(Component.translatable("journal.jaymoskingdoms.realm_held", r.holder()).withColor(COLOR_DIM));
				}
			}
		}
		if (book.here()) {
			for (Journal.Place p : book.places()) {
				int color = 0xFF000000 | p.color();
				int[] at = marker(x, y, p.seat(), perPixel, half);
				boolean camp = p.type() == FactionType.BARBARIAN.ordinal();
				int markerSize = p.realm() ? 4 : 3;
				graphics.fill(at[0] - markerSize - 1, at[1] - markerSize - 1, at[0] + markerSize + 1, at[1] + markerSize + 1, camp ? 0xFF8A1010 : 0xFF000000);
				graphics.fill(at[0] - markerSize, at[1] - markerSize, at[0] + markerSize, at[1] + markerSize, color);
				if (Math.abs(mouseX - at[0]) <= markerSize + 1 && Math.abs(mouseY - at[1]) <= markerSize + 1) {
					hover.add(Component.literal(p.name()));
					hover.add(Component.translatable(p.kind()).withColor(COLOR_DIM));
					if (p.rated()) {
						hover.add(Component.translatable("journal.jaymoskingdoms.rep", Component.translatable("journal.jaymoskingdoms.word." + p.word()), p.reputation())
							.withColor(repColor(p.reputation())));
					}
				}
			}
			int number = 0;
			for (Journal.Entry e : book.entries()) {
				number++;
				if (e.target().isEmpty()) {
					continue;
				}
				int[] at = marker(x, y, e.target().get(), perPixel, half);
				int color = e.ready() ? COLOR_DONE : e.royal() ? COLOR_ROYAL : COLOR_GOLD;
				graphics.fill(at[0] - 4, at[1] - 5, at[0] + 4, at[1] + 5, 0xFF000000);
				String label = Integer.toString(number);
				graphics.centeredText(this.font, label, at[0], at[1] - 4, color);
				if (Math.abs(mouseX - at[0]) <= 4 && Math.abs(mouseY - at[1]) <= 5) {
					hover.add(e.title().copy().withColor(color));
					hover.add(e.objective().copy().withColor(COLOR_DIM));
				}
			}
		}
		// you: a white arrowhead, pointing the way you face
		int[] me = marker(x, y, player.blockPosition(), perPixel, half);
		double yaw = Math.toRadians(player.getYRot());
		double fx = -Math.sin(yaw), fz = Math.cos(yaw);
		for (int i = -1; i <= 3; i++) {
			int px = me[0] + (int)Math.round(fx * i), pz = me[1] + (int)Math.round(fz * i);
			graphics.fill(px - 2, pz - 2, px + 2, pz + 2, 0xFF000000);
		}
		for (int i = -1; i <= 3; i++) {
			int px = me[0] + (int)Math.round(fx * i), pz = me[1] + (int)Math.round(fz * i);
			graphics.fill(px - 1, pz - 1, px + 1, pz + 1, 0xFFFFFFFF);
		}
		// beside it: the legend, where you stand
		int lx = x + size + 12, ly = y + 24;
		legend(graphics, lx, ly, 0xFFFFFFFF, "you");
		legend(graphics, lx, ly += 12, COLOR_GOLD, "quest");
		legend(graphics, lx, ly += 12, COLOR_ROYAL, "decree");
		legend(graphics, lx, ly += 12, COLOR_DONE, "ready");
		legend(graphics, lx, ly += 12, 0xFF808080, "settlement");
		if (!realms.isEmpty()) {
			legend(graphics, lx, ly += 12, 0xFFB08A3C, "realm");
		}
		ly += 18;
		graphics.text(this.font, Component.translatable("journal.jaymoskingdoms.at", player.getBlockX(), player.getBlockZ()), lx, ly, COLOR_DIM);
		if (!book.here()) {
			for (FormattedCharSequence line : this.font.split(Component.translatable("journal.jaymoskingdoms.elsewhere"), left() + panelW() - 9 - lx)) {
				graphics.text(this.font, line, lx, ly += 10, COLOR_DIM);
			}
		}
		if (!hover.isEmpty()) {
			Ui.tip(graphics, this.font, hover, mouseX, mouseY);
		}
	}

	private void legend(GuiGraphicsExtractor graphics, int x, int y, int color, String what) {
		graphics.fill(x, y, x + 7, y + 7, 0xFF000000);
		graphics.fill(x + 1, y + 1, x + 6, y + 6, color);
		Ui.line(graphics, this.font, Component.translatable("journal.jaymoskingdoms.legend." + what), x + 11, y, left() + panelW() - 9 - x - 11, COLOR_TEXT);
	}

	/** A realm's colour on the map: its holder's dye. */
	private static int realmColor(RealmMap.Realm r) {
		return 0xFF000000 | DyeColor.byId(r.dye()).getTextureDiffuseColor();
	}

	/**
	 * The realms' borders over a map drawn about ({@code cx}, {@code cz}): a cell on a realm's land with a neighbour off it
	 * takes its holder's colour (a little see-through), every other cell 0.
	 */
	private static int[] borders(List<RealmMap.Realm> realms, int cx, int cz, int scale, int n) {
		Map<Long, Integer> owner = new HashMap<>();
		Map<Integer, Integer> colors = new HashMap<>();
		for (RealmMap.Realm r : realms) {
			colors.put(r.id(), (realmColor(r) & 0xFFFFFF) | 0xC0000000);
			for (long claim : r.claims()) {
				owner.put(claim, r.id());
			}
		}
		int[] who = new int[n * n];
		for (int row = 0; row < n; row++) {
			int z = cz + (row - n / 2) * scale;
			for (int col = 0; col < n; col++) {
				int x = cx + (col - n / 2) * scale;
				who[row * n + col] = owner.getOrDefault(ChunkPos.pack(x >> 4, z >> 4), -1);
			}
		}
		int[] out = new int[n * n];
		for (int row = 0; row < n; row++) {
			for (int col = 0; col < n; col++) {
				int id = who[row * n + col];
				if (id < 0) {
					continue;
				}
				// (the map's own edge isn't a border)
				boolean edge = row > 0 && who[(row - 1) * n + col] != id || row < n - 1 && who[(row + 1) * n + col] != id
					|| col > 0 && who[row * n + col - 1] != id || col < n - 1 && who[row * n + col + 1] != id;
				if (edge) {
					out[row * n + col] = colors.get(id);
				}
			}
		}
		return out;
	}

	/** Where {@code pos} goes on the map (screen px), held to its edge when it's off it. */
	private int[] marker(int x, int y, BlockPos pos, double perPixel, double half) {
		double px = (pos.getX() - drawnX) / perPixel + half, pz = (pos.getZ() - drawnZ) / perPixel + half;
		int size = mapSize();
		return new int[] {x + (int)Mth.clamp(px, 3, size - 3), y + (int)Mth.clamp(pz, 4, size - 4)};
	}

	/**
	 * The land about ({@code cx}, {@code cz}) as a map draws it: one sample per cell, shaded by the slope from the north. Only
	 * the ground of {@code band} (in a stacked world, the realm you stand in, not the Aether's islands over it).
	 */
	private static int[] draw(ClientLevel level, MapBand.Band band, int cx, int cz, int scale, int n) {
		int[] out = new int[n * n];
		int[] heights = new int[n];
		for (int row = -1; row < n; row++) {
			int z = cz + (row - n / 2) * scale;
			for (int col = 0; col < n; col++) {
				int x = cx + (col - n / 2) * scale;
				if (!level.hasChunk(x >> 4, z >> 4)) {
					if (row >= 0) {
						out[row * n + col] = COLOR_PARCHMENT;
					}
					heights[col] = Integer.MIN_VALUE;
					continue;
				}
				int top = MapBand.surface(level, band, x, z);
				BlockPos pos = new BlockPos(x, top, z);
				BlockState state = level.getBlockState(pos);
				MapColor color = state.getMapColor(level, pos);
				int above = heights[col];
				heights[col] = top;
				if (row < 0) {
					continue;
				}
				if (color == MapColor.NONE || top <= band.bottom()) {
					out[row * n + col] = COLOR_PARCHMENT;
					continue;
				}
				MapColor.Brightness light = above == Integer.MIN_VALUE || color == MapColor.WATER ? MapColor.Brightness.NORMAL
					: top > above ? MapColor.Brightness.HIGH : top < above ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
				out[row * n + col] = 0xFF000000 | color.calculateARGBColor(light);
			}
		}
		return out;
	}

	// ---- reputation ------------------------------------------------------------------------------------------------------

	/** A row per settlement that rates you: its colour, name, kind and way, and what it thinks of you on a bar. */
	private void reputation(GuiGraphicsExtractor graphics, int x, int top, int mouseX, int mouseY) {
		List<Journal.Place> rated = book.places().stream().filter(Journal.Place::rated).toList();
		int w = panelW();
		Ui.well(graphics, x + 5, top - 1, w - 10, repRows() * REP_ROW + 2);
		if (rated.isEmpty()) {
			graphics.centeredText(this.font, Component.translatable("journal.jaymoskingdoms.no_places"), x + w / 2, top + 20, COLOR_DIM);
			return;
		}
		scroll = Mth.clamp(scroll, 0, Math.max(0, rated.size() - repRows()));
		LocalPlayer player = this.minecraft.player;
		int end = Math.min(rated.size(), scroll + repRows());
		for (int i = scroll; i < end; i++) {
			Journal.Place p = rated.get(i);
			int ty = top + (i - scroll) * REP_ROW;
			boolean hover = Ui.over(mouseX, mouseY, x + 6, ty, w - 12, REP_ROW - 2);
			Ui.row(graphics, x + 6, ty, x + w - 6, ty + REP_ROW - 2, i, hover);
			graphics.fill(x + 6, ty, x + 8, ty + REP_ROW - 2, 0xFF000000 | p.color());
			int bw = 90, bx = x + w - bw - 12;
			Ui.line(graphics, this.font, Component.literal(p.name()), x + 12, ty + 2, bx - x - 20, COLOR_TEXT);
			Component kind = Component.translatable(p.kind());
			if (player != null && book.here()) {
				kind = Component.translatable("journal.jaymoskingdoms.kind_where", kind, where(player, p.seat()));
			}
			Ui.line(graphics, this.font, kind, x + 12, ty + 11, bx - x - 20, COLOR_DIM);
			// the bar: -1000 at its left, 1000 at its right, the middle marked
			int by = ty + 13;
			graphics.fill(bx, by, bx + bw, by + 3, Ui.BAR_BACK);
			int mid = bx + bw / 2;
			int at = bx + (int)((Mth.clamp(p.reputation(), -1000, 1000) + 1000) / 2000.0 * bw);
			graphics.fill(Math.min(mid, at), by, Math.max(mid, at) + 1, by + 3, repColor(p.reputation()));
			graphics.fill(mid, by - 1, mid + 1, by + 4, COLOR_DIM);
			Component word = Component.translatable("journal.jaymoskingdoms.rep", Component.translatable("journal.jaymoskingdoms.word." + p.word()), p.reputation());
			graphics.text(this.font, word, bx + bw - this.font.width(word), ty + 2, repColor(p.reputation()));
		}
		Ui.scrollbar(graphics, x + w - 4, top, repRows() * REP_ROW, repRows(), rated.size(), scroll);
	}

	static int repColor(int rep) {
		return rep <= -100 ? COLOR_HATED : rep < 100 ? COLOR_DIM : rep < 400 ? 0xFFB0E070 : COLOR_DONE;
	}
}
