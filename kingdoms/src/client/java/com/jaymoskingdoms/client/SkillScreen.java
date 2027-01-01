package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Careers;
import com.jaymoskingdoms.Carousing;
import com.jaymoskingdoms.ChalkMarks;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.training.Lessons;
import com.jaymoskingdoms.Lifestyle;
import com.jaymoskingdoms.player.skills.Renown;
import com.jaymoskingdoms.player.skills.SkillRenown;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Sparks;
import com.jaymoskingdoms.StartPerks;
import com.jaymoskingdoms.player.skills.AttributePractice;
import com.jaymoskingdoms.player.skills.Stats;
import com.jaymoskingdoms.Valor;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.forms.Forms;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymoskingdoms.client.ui.FlatButton;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.52) The skill tree ({@link Skills}), on the {@code K} key. (0.7.40) Restyled like the H screen: a header with the
 * pillar's level, its experience bar and the points to spend; a tab per pillar; its perks as a tree of flat tiles (press
 * one to spend points on it); and a box at the bottom that shows the hovered perk in full, or else what the pillar
 * levels on, your class and your alignment ({@link Renown}). The server checks every spend and syncs the result back.
 * (0.7.57) A fourth tab, Attributes ({@link Stats}): your character level (every pillar's level added up), the
 * attribute points it earns, and the six attributes as rows of ten pips (yours, your heritage's, your class's).
 * (0.7.220) A fifth tab, Jobs ({@link Careers}): every job with your rank in it, where you hold it and its orders, and
 * (hovered) what each rank's perk does.
 * (0.7.514) The three pillars' tabs became one web ({@link SkillWeb}): a big circle, Strength on top, Survival lower
 * right, Stealth lower left, every page a branch running outward, and bridge perks on the borders. Drag to move round it,
 * scroll to zoom; pointing at a perk lights the path to it and says what it leads to.
 * The web is spread wide and opens zoomed in, every node carries its own picture ({@link SkillIcons}), a click picks a
 * node and a second one learns it, and framed panels hold the rest: your levels, points and attributes on the left, the
 * picked perk in full on the right, the keys along the foot.
 * The Attributes tab and the Jobs & Standing tab take the same look: the starry sky, the framed bars top and foot, their
 * rows in a framed panel and what the mouse points at in the framed panel on the right; Standing (what used to be its
 * own screen) is the framed panel on the left of the Jobs tab. Valor's and the world tiers' buttons show only once you
 * have them: a Valor awakened, and a world tier past Hearth open to you ({@link WorldTiers#unlocked}).
 * With Jaymo's Powers' H menu, Attributes is a page of its own in its You list ({@link #attributes()}, Andy: "Move the
 * attributes to the You tab"): the same screen held on that tab, with no tabs of its own, and the Skills page keeps the
 * web, Jobs & Standing and the class's tree. Without that menu it stays a tab here.
 *
 * <p>Andy's menu picks (2026-12-03): the page keeps names, levels, points, bars and buttons. What a skill does, costs,
 * needs and leads to, what an attribute's points do and where they came from, a job's perks and orders, and how the
 * keys work are in hover boxes ({@link Ui#hover}): over a node, a row, the header or the foot. The right panel holds
 * only the picked skill, whether it can be learnt and the button that learns it; the Attributes and Jobs rows take the
 * whole width.
 */
final class SkillScreen extends Screen {
	/**
	 * The Attributes and Jobs rows: at most {@link #CONTENT_W} wide in the middle of their framed panel, under a header
	 * {@link #HEADER} tall. Rows that don't fit scroll (the wheel), clipped to their own area. The tabs are at least
	 * {@link #TAB_W} wide; Standing's panel is {@link #STAND_MIN} to {@link #STAND_MAX} wide, its lines {@link #STAND_LINE} apart.
	 */
	static final int CONTENT_W = 340, HEADER = 34, TAB_W = 40, TAB_H = 16, STAT_ROW = 17, STAND_MIN = 110, STAND_MAX = 170, STAND_LINE = 10,
		GIVE_RANGE = 8;
	/** (0.7.540) The attribute bar: ten segments of ten points each. */
	static final int SEG_W = 13, SEG_GAP = 2, SEGMENTS = 10, LOCKED = 0xFF0E0E14;
	/** The bar's share trained in the weights (Might only, {@link Stats#trainMight}). */
	static final int TRAINED = 0xFFC0503A;

	private static KeyMapping key;
	/**
	 * The web's top bar (under the character menu's strip of tabs, when Powers is there) and bottom bar, its zoom range, how
	 * much a scroll notch zooms and a node's half size at zoom 1.
	 */
	static final int WEB_BAR = 22, WEB_HEADER = MenuCompat.STRIP + WEB_BAR, WEB_FOOTER = 22;
	static final double ZOOM_MIN = 0.035, ZOOM_MAX = 2.4, ZOOM_STEP = 1.15, NODE = 9.0;
	/** The zoom the web opens at and goes to for a picked perk; a perk picked below {@link #FOCUS_ZOOM} is brought up to it. */
	static final double OPEN_ZOOM = 1.0, FOCUS_ZOOM = 0.8;
	/** A node shows its picture from this half size up; perks' names and the gates' names show from these zooms up. */
	static final int ICON_FROM = 6;
	static final double NAMES_FROM = 1.0, GATE_NAMES_FROM = 0.6;
	/** How much wider than the least gap between two skills a skill's name may be: most skills have more room than the least. */
	static final double NAME_SPREAD = 1.5;
	/** The zoom a pillar's crest or block in the left panel goes to: its pages and their nearest skills in view. */
	static final double PILLAR_ZOOM = 0.4;
	/** How fast the view glides to where it is headed (a share per second, eased). */
	static final double GLIDE = 10.0;
	/** The left panel's rows and the title's rules. */
	static final int PILLAR_ROW = 26, RAIL_STAT_ROW = 12, ARTS_HEAD = 11, ARTS_ROW = 10, TITLE_RULE = 34;
	/** How far the left panel's rows are scrolled (pixels), when the screen is too short for them all. */
	private static int railScroll;
	static final int COLOR_LOCKED_RIM = 0xFF4A4A56, COLOR_LOCKED_FILL = 0xFF16161C, COLOR_OPEN_FILL = 0xFF24202C, COLOR_PATH = 0xFFFFFFFF,
		COLOR_RING = 0x22FFFFFF, COLOR_BORDER = 0x40FFFFFF, COLOR_BACK = 0xF00A0A12, COLOR_FRAME = 0xF00E0E16, COLOR_FRAME_LINE = 0xFF8C752A,
		COLOR_OVER = 0x30FFFFFF, COLOR_DIMMED = 0xB0101016;
	/** Where the web was left: moved by this much (screen pixels), at this zoom (NaN until first shown). */
	private static double panX, panY, zoom = Double.NaN;
	/** Where the view is headed: it glides there ({@link #glide}). */
	private static double targetX, targetY, targetZoom;
	private long lastFrame;
	/** The perk picked: the right panel shows it, and a second click, Enter or the panel's button learns it. */
	private static Skills.@Nullable Perk selected;
	/** A press on the web: where, and the perk under it (it's picked on release if the mouse hardly moved). */
	private double pressX, pressY;
	private boolean pressed;
	private Skills.@Nullable Perk pressedPerk;
	/** (0.7.57) Whether the Attributes tab is the one shown. */
	private static boolean stats;
	/** The Skills page's own tab (0 the web, 2 Jobs, 3 the class's tree), kept while the Attributes page is open. */
	private static int skillsPage;
	/** This screen is the H menu's Attributes page: held on Attributes, no tabs. */
	private final boolean attributesPage;
	/** (0.7.220) Whether the Jobs tab is the one shown. */
	private static boolean jobs;
	/** (class trees) Whether the class tab is the one shown ({@link ClassTreeTab}). */
	private static boolean classTab;
	/** (0.7.220) The Jobs tab's rows. */
	static final int JOB_ROW = 12, JOB_ACCENT = 0xFFC8A060;
	/** (0.7.540) How far the Attributes or Jobs rows are scrolled (pixels). */
	private static int listScroll;
	/** How far Standing's lines are scrolled (pixels). */
	private static int standScroll;
	/** Where the foot's buttons start (the keys' hint stops short of it), and where the top bar's tabs start. */
	private int footLeft, tabsLeft;
	/** A spark just given away: its buttons go at once, before the server's word comes back. */
	private boolean sparkGiven;
	/** The perk the right panel shows, how far its text is scrolled (pixels) and how far it can be. */
	private static Skills.@Nullable Perk infoShown;
	private static int infoScroll, infoMax;
	/** The gap between the parts of the right panel's text (pixels). */
	static final int INFO_GAP = 3;
	/** Whether this screen has set its first view yet (a resize or a new tab keeps the view). */
	private boolean opened;
	/** A hint aimed the next screen at a perk: it opens there, not on the whole web. */
	private static boolean aimed;

	SkillScreen() {
		this(false);
	}

	private SkillScreen(boolean attributesPage) {
		super(Component.translatable(attributesPage ? "gui.jaymoskingdoms.stats.tab" : "gui.jaymoskingdoms.skills.title"));
		this.attributesPage = attributesPage;
		if (attributesPage) {
			if (!stats) {
				listScroll = 0;
			}
			stats = true;
			jobs = false;
			classTab = false;
		} else if (attributesOwnPage()) {
			// the Skills page back on its own tab (Attributes isn't one of them now)
			if (stats) {
				listScroll = 0;
			}
			stats = false;
			jobs = skillsPage == 2;
			classTab = skillsPage == 3;
		}
	}

	/** The H menu's Attributes page ({@link MenuCompat}). */
	static SkillScreen attributes() {
		return new SkillScreen(true);
	}

	/** Whether this screen is the H menu's Attributes page. */
	boolean attributesPage() {
		return this.attributesPage;
	}

	/** Whether Attributes is a page of its own in the H menu (else it is one of this screen's tabs). */
	private static boolean attributesOwnPage() {
		return MenuCompat.attributesPage;
	}

	static void register() {
		KeyMapping.Category category = KeyMapping.Category.register(JaymosKingdoms.id("skills"));
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.skills", InputConstants.KEY_K, category));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			while (key.consumeClick()) {
				if (minecraft.player != null && minecraft.gui.screen() == null) {
					// Andy: "every new window should start you at the top of the scrolling list": opened from the world,
					// its lists start at their tops (the tab it was on is kept; a hint's aim below scrolls to what it names)
					railScroll = 0;
					listScroll = 0;
					standScroll = 0;
					ClassTreeTab.toTop();
					// (Andy: K after a hint goes to exactly what it named)
					HintLinks.Link link = HintLinks.take(HintLinks.Page.SKILLS);
					if (link != null && link.target() != null) {
						aim(minecraft.player, link.target());
						if (classTab && ClassLevelPage.open(ClassTreeTab.which)) {
							page0();
							continue;
						}
					}
					minecraft.gui.setScreen(new SkillScreen());
				}
			}
		});
	}

	/**
	 * Opens on what a hint named ({@link HintLinks}): a web perk picked and brought to the middle, or a class-tree node on
	 * the class's tab, or {@link HintLinks#PATH_PERK} (your strongest pillar's Path perk). A perk not drawn for you (the
	 * Night page before you're turned) leaves the screen as it was.
	 */
	private static void aim(Player player, String target) {
		Skills.Perk perk = null;
		com.jaymoskingdoms.player.skills.ClassTrees.Node node = null;
		if (target.equals(HintLinks.PATH_PERK)) {
			Skills.Progress shown = Skills.of(player);
			Skills.Pillar best = Skills.Pillar.STRENGTH;
			for (Skills.Pillar p : ORDER) {
				if (shown.level(p) > shown.level(best)) {
					best = p;
				}
			}
			perk = best == Skills.Pillar.SURVIVAL ? Skills.Perk.PATH_SURVIVAL : best == Skills.Pillar.STEALTH ? Skills.Perk.PATH_STEALTH : Skills.Perk.PATH_STRENGTH;
		} else if (target.startsWith("skill.jaymoskingdoms.perk.")) {
			String key = target.substring("skill.jaymoskingdoms.perk.".length());
			for (Skills.Perk p : Skills.Perk.values()) {
				if (p.key().equals(key)) {
					perk = p;
				}
			}
		} else if (target.startsWith("classtree.jaymoskingdoms.")) {
			node = com.jaymoskingdoms.player.skills.ClassTrees.node(target.substring("classtree.jaymoskingdoms.".length()));
		}
		if (perk != null) {
			SkillWeb.Spot spot = com.jaymoskingdoms.player.skills.TreeLocks.webHidden(player, perk) ? null : SkillWeb.SPOTS.get(perk);
			if (spot != null) {
				page0();
				selected = perk;
				look(spot, OPEN_ZOOM);
				aimed = true;
				if (Double.isNaN(zoom)) {
					panX = targetX;
					panY = targetY;
					zoom = targetZoom;
				}
				return;
			}
			// (not on the web: a perk a class's tree holds now)
			node = com.jaymoskingdoms.player.skills.ClassTrees.moved(perk);
		}
		if (node != null && ClassTreeTab.aim(player, node)) {
			page0();
			classTab = true;
			skillsPage = 3;
		}
	}

	/** The web's tab, the lists back at their tops (as {@link #page} does, before the screen is built). */
	private static void page0() {
		listScroll = 0;
		skillsPage = 0;
		stats = false;
		jobs = false;
		classTab = false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private Skills.Progress progress() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.player == null ? Skills.Progress.EMPTY : Skills.of(minecraft.player);
	}

	static int accent(Skills.Pillar pillar) {
		return switch (pillar) {
			case SURVIVAL -> Ui.SURVIVAL;
			case STEALTH -> Ui.STEALTH;
			case STRENGTH -> Ui.STRENGTH;
			case SCHOLAR -> 0xFF000000 | Skills.Pillar.SCHOLAR.color;
		};
	}

	/** The Standing panel's width, on the Jobs tab. */
	private int standW() {
		return Math.clamp(this.width / 4, STAND_MIN, STAND_MAX);
	}

	/** The Attributes or Jobs panel: from the left edge (or Standing's panel) to the right panel. */
	private int mainL() {
		return jobs ? standW() : 0;
	}

	private int mainR() {
		// (the Attributes and Jobs tabs: their side panel's text is in hover boxes now, so the rows take the width)
		return this.width;
	}

	/** The rows' width and left edge, in the middle of their panel. */
	private int contentW() {
		return Math.min(CONTENT_W, mainR() - mainL() - 12);
	}

	private int contentX() {
		return mainL() + (mainR() - mainL() - contentW()) / 2;
	}

	/** The screen's top-left corner, below Jaymo's Powers' character menu strip ({@link MenuCompat}). */
	int[] corner() {
		return new int[] {0, MenuCompat.STRIP};
	}

	/** The rows' area: from under the header to just above the foot. */
	private int listTop() {
		return WEB_HEADER + HEADER;
	}

	private int listBottom() {
		return this.height - WEB_FOOTER - 6 - (stats ? REDISTRIBUTE_H + 4 : 0);
	}

	/** The Redistribute button's height (Attributes tab), under the rows. */
	static final int REDISTRIBUTE_H = 16;
	/** Whether the Redistribute button was pressed once and waits for a second press to confirm. */
	private boolean redistributeArmed;

	/** (Andy 2026-12-09) Holding left click on an attribute keeps investing: the row held, the points per send, the points still to send. */
	private Stats.@Nullable Stat holdStat;
	private int holdStep, holdBudget, holdTicks, holdNext;
	/** Ticks before a held press starts repeating (0.4 s). */
	static final int HOLD_DELAY = 8;

	/** The gap between repeats: every 4 ticks (5 a second) at first, every 2 after a second held, every tick after two. */
	private static int holdGap(int held) {
		return held < HOLD_DELAY + 20 ? 4 : held < HOLD_DELAY + 40 ? 2 : 1;
	}

	@Override
	public void tick() {
		super.tick();
		Stats.Stat stat = holdStat;
		if (stat == null) {
			return;
		}
		if (!stats || this.minecraft.player == null || holdBudget <= 0
			|| !this.minecraft.mouseHandler.isLeftPressed()) {
			holdStat = null;
			return;
		}
		// only while the cursor stays on the row pressed
		double scale = (double)this.minecraft.getWindow().getGuiScaledWidth() / this.minecraft.getWindow().getScreenWidth();
		double mx = this.minecraft.mouseHandler.xpos() * scale, my = this.minecraft.mouseHandler.ypos() * scale;
		if (statAt(mx, my) != stat || Stats.blocked(this.minecraft.player, progress(), stat) != null) {
			holdStat = null;
			return;
		}
		holdTicks++;
		if (holdTicks < holdNext) {
			return;
		}
		holdNext = holdTicks + holdGap(holdTicks);
		int n = Math.min(holdStep, holdBudget);
		holdBudget -= n;
		// the server checks every send against the points and the cap again
		ClientPlayNetworking.send(new Stats.Raise(stat.ordinal(), n));
		float pitch = 1.0F + Math.min(0.5F, holdTicks / 80.0F);
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, 0.5F));
	}

	private int redistributeY() {
		return listBottom() + 4;
	}

	/** (0.7.540) The rows' height, all of them, on the tab shown. */
	private int listContent() {
		return jobs ? Careers.Job.values().length * JOB_ROW : stats ? shownStats().size() * STAT_ROW : 0;
	}

	private int maxScroll() {
		return Math.max(0, listContent() - (listBottom() - listTop()));
	}

	/** (0.7.540) Whether {@code mouseY} is over the rows' area (rows scrolled out of it can't be pointed at). */
	private boolean inList(double mouseY) {
		return mouseY >= listTop() && mouseY < listBottom();
	}

	/** Whether {@code player} has woken a Valor (its page's button shows from then). */
	static boolean valorShown(@Nullable Player player) {
		return player != null && Valor.has(player);
	}

	/** Whether the world tiers' button shows: a tier past Hearth is open to {@code player}. */
	static boolean tierShown(@Nullable Player player) {
		return player != null && WorldTiers.unlocked(player);
	}

	@Override
	protected void init() {
		if (!this.opened) {
			this.opened = true;
			if (aimed && !Double.isNaN(zoom)) {
				aimed = false;
			} else {
				open();
			}
		}
		tabs(WEB_HEADER - WEB_BAR + 3);
		// the buttons along the foot, from the right
		var player = this.minecraft.player;
		int fy = this.height - WEB_FOOTER + 3, x = this.width - 6;
		x = foot(x, fy, 60, Component.translatable("gui.done"), b -> onClose());
		if (classTab) {
			// with a second class, its tree is a button away
			if (player != null && Classes.both(player).size() > 1) {
				com.jaymoskingdoms.player.skills.Classes.PlayerClass other = Classes.both(player).get(ClassTreeTab.which == 0 ? 1 : 0);
				x = foot(x, fy, 110, Component.translatable("gui.jaymoskingdoms.classtree.switch", Component.translatable("class.jaymoskingdoms." + other.key())), b -> {
					ClassTreeTab.flip();
					rebuildWidgets();
				});
			}
		} else if (jobs) {
			// Standing's one deed: give your spark to a friend standing near
			if (player != null && !this.sparkGiven && Sparks.held(player)) {
				for (Player friend : friends()) {
					if (x - 80 < 8) {
						break;
					}
					x = foot(x, fy, 80, Component.translatable("standing.jaymoskingdoms.give", com.jaymoskingdoms.CharacterNames.nameOf(friend)), b -> {
						ClientPlayNetworking.send(new Sparks.Give(friend.getUUID()));
						this.sparkGiven = true;
						rebuildWidgets();
					});
				}
			}
		} else {
			// (0.7.82) the world tiers, once one past Hearth is open to you
			if (tierShown(player)) {
				x = foot(x, fy, 80, Component.translatable("gui.jaymoskingdoms.tier.button"), b -> this.minecraft.gui.setScreen(new TierScreen(this)));
			}
			// a blood that sees in the dark can switch its grey screen off, on the Attributes tab
			if (stats && com.jaymoskingdoms.Darkvision.has(player)) {
				int w = 100;
				DarkvisionSetting.refresh(footButton(x, fy, w, DarkvisionSetting.label(), b -> {
					DarkvisionSetting.flip();
					DarkvisionSetting.refresh(b);
				}));
				x -= w + 4;
			}
			// non-lethal blunt knockout toggle (Jaymo's Powers), beside darkvision on the Attributes tab
			if (stats && net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				x = nonLethalButton(x, fy);
			}
			if (onWeb()) {
				// (0.7.361) Valor's page, once your Valor has woken
				if (valorShown(player)) {
					x = foot(x, fy, 60, Component.translatable("gui.jaymoskingdoms.valor.button"), b -> this.minecraft.gui.setScreen(new ValorScreen(this)));
				}
				x = foot(x, fy, 60, Component.translatable("gui.jaymoskingdoms.skills.web.center"), b -> fit());
			}
		}
		this.footLeft = x;
	}

	/** A button along the foot whose right edge is {@code right}; returns where the next one's right edge goes. */
	private int foot(int right, int y, int w, Component label, Button.OnPress press) {
		footButton(right, y, w, label, press);
		return right - w - 4;
	}

	private Button footButton(int right, int y, int w, Component label, Button.OnPress press) {
		return addRenderableWidget(FlatButton.builder(label, press).bounds(right - w, y, w, 16).build());
	}

	/** Adds Powers' non-lethal knockout toggle button via reflection so Kingdoms never compiles against Powers. */
	private int nonLethalButton(int right, int y) {
		try {
			Class<?> cls = Class.forName("com.jaymospowers.client.wounds.NonLethalSetting");
			var label = cls.getMethod("label");
			var flip = cls.getMethod("flip");
			var tip = cls.getMethod("tip");
			int w = 96;
			Button button = footButton(right, y, w, (Component) label.invoke(null), b -> {
				try {
					flip.invoke(null);
					b.setMessage((Component) label.invoke(null));
				} catch (ReflectiveOperationException ignored) {
				}
			});
			button.setTooltip(Ui.tipOf((Component) tip.invoke(null)));
			return right - w - 4;
		} catch (ReflectiveOperationException | LinkageError e) {
			return right;
		}
	}

	/** The tab shown: 0 the web, 1 Attributes, 2 Jobs & Standing, 3 the class's tree. */
	private static int page() {
		return classTab ? 3 : jobs ? 2 : stats ? 1 : 0;
	}

	private void page(int page) {
		if (page == 3 && ClassLevelPage.open(ClassTreeTab.which)) {
			// (Andy's leveling picks) the class trees are in Powers' leveling window now
			return;
		}
		if (page == 1 && attributesOwnPage() && !this.attributesPage) {
			// Attributes is the H menu's own page now
			this.minecraft.gui.setScreen(attributes());
			return;
		}
		listScroll = 0;
		if (page != 1) {
			skillsPage = page;
		}
		stats = page == 1;
		jobs = page == 2;
		classTab = page == 3;
		rebuildWidgets();
	}

	/**
	 * The tabs at the top bar's right, each as wide as its name: the web, Jobs & Standing and the class's tree (and
	 * Attributes, when the H menu doesn't have it as a page of its own). The Attributes page has none.
	 */
	private void tabs(int y) {
		if (this.attributesPage) {
			this.tabsLeft = this.width - 6;
			return;
		}
		Component[] all = {Component.translatable("gui.jaymoskingdoms.skills.web.tab"), Component.translatable("gui.jaymoskingdoms.stats.tab"),
			Component.translatable("gui.jaymoskingdoms.jobs.tab"), Component.translatable("gui.jaymoskingdoms.classtree.tab")};
		int[] pages = attributesOwnPage() ? new int[] {0, 2, 3} : new int[] {0, 1, 2, 3};
		Component[] names = new Component[pages.length];
		for (int i = 0; i < pages.length; i++) {
			names[i] = all[pages[i]];
		}
		int[] w = new int[names.length];
		int total = 4 * (names.length - 1);
		for (int i = 0; i < names.length; i++) {
			w[i] = Math.max(TAB_W, this.font.width(names[i]) + 14);
			total += w[i];
		}
		int x = this.width - 6 - total;
		this.tabsLeft = x;
		for (int i = 0; i < names.length; i++) {
			int page = pages[i];
			Button tab = FlatButton.builder(names[i], b -> page(page)).bounds(x, y, w[i], TAB_H).build();
			tab.active = page() != page;
			addRenderableWidget(tab);
			x += w[i] + 4;
		}
	}

	// ---- the web ---------------------------------------------------------------------------------------------------

	private static final Skills.Pillar[] ORDER = {Skills.Pillar.STRENGTH, Skills.Pillar.SURVIVAL, Skills.Pillar.STEALTH};

	private boolean onWeb() {
		return !stats && !jobs && !classTab;
	}

	/** The left panel's width (your pillars and attributes). */
	private int railL() {
		return Math.clamp(this.width / 5, 84, 112);
	}

	/** The right panel's width (the skill picked or pointed at). */
	private int railR() {
		return Math.clamp(this.width * 3 / 10, 120, 176);
	}

	/** The middle of the web's own area, between the two panels and the bars. */
	private double areaX() {
		return railL() + (this.width - railL() - railR()) / 2.0;
	}

	private double areaY() {
		return WEB_HEADER + (this.height - WEB_HEADER - WEB_FOOTER) / 2.0;
	}

	/** Heads the view for {@code spot} in the middle, at zoom {@code z}. */
	private static void look(SkillWeb.Spot spot, double z) {
		targetZoom = z;
		targetX = -spot.x() * z;
		targetY = -spot.y() * z;
	}

	/** The first view (Andy's pick): the whole web, every page's hub and name in sight, to scroll in from. */
	private void open() {
		fit();
		panX = targetX;
		panY = targetY;
		zoom = targetZoom;
	}

	/** Heads for the whole web in view, centred, as big as fits (never past {@link #OPEN_ZOOM}). */
	private void fit() {
		double[] b = SkillWeb.bounds();
		double pad = 14.0, w = Math.max(60, this.width - railL() - railR() - 2 * pad), h = Math.max(60, this.height - WEB_HEADER - WEB_FOOTER - 2 * pad);
		targetZoom = Math.max(ZOOM_MIN, Math.min(OPEN_ZOOM, Math.min(w / (b[2] - b[0]), h / (b[3] - b[1]))));
		targetX = -(b[0] + b[2]) / 2.0 * targetZoom;
		targetY = -(b[1] + b[3]) / 2.0 * targetZoom;
	}

	/** Moves the view a share of the way to where it is headed, by the time since the last frame. */
	private void glide() {
		long now = System.nanoTime();
		double dt = this.lastFrame == 0L ? 1.0 : Math.min(0.1, (now - this.lastFrame) / 1.0e9);
		this.lastFrame = now;
		double k = 1.0 - Math.exp(-dt * GLIDE);
		zoom += (targetZoom - zoom) * k;
		panX += (targetX - panX) * k;
		panY += (targetY - panY) * k;
	}

	private double centerX() {
		return areaX() + panX;
	}

	private double centerY() {
		return areaY() + panY;
	}

	private double sx(SkillWeb.Spot spot) {
		return centerX() + spot.x() * zoom;
	}

	private double sy(SkillWeb.Spot spot) {
		return centerY() + spot.y() * zoom;
	}

	/** A perk's half size on screen: capstones (2 points or more) and bridges a little bigger. */
	private int half(Skills.Perk perk) {
		double size = NODE * (perk.cost >= 2 || perk.bridge() ? 1.25 : 1.0) * zoom;
		return (int)Math.max(2, Math.min(20, Math.round(size)));
	}

	private boolean inWebArea(double mouseX, double mouseY) {
		return mouseX >= railL() && mouseX < this.width - railR() && mouseY >= WEB_HEADER && mouseY < this.height - WEB_FOOTER;
	}

	private Skills.@Nullable Perk perkAt(double mouseX, double mouseY) {
		if (!onWeb() || !inWebArea(mouseX, mouseY)) {
			return null;
		}
		Skills.Perk best = null;
		double bestD = Double.MAX_VALUE;
		for (Skills.Perk perk : Skills.Perk.values()) {
			SkillWeb.Spot spot = spot(perk);
			if (spot == null) {
				continue;
			}
			double dx = sx(spot) - mouseX, dy = sy(spot) - mouseY, d = dx * dx + dy * dy, r = half(perk) + 2;
			if (d <= r * r && d < bestD) {
				best = perk;
				bestD = d;
			}
		}
		return best;
	}

	/** The pillar crest under the mouse, if any. */
	private Skills.@Nullable Pillar crestAt(double mouseX, double mouseY) {
		if (!onWeb() || !inWebArea(mouseX, mouseY)) {
			return null;
		}
		for (Skills.Pillar p : Skills.Pillar.values()) {
			SkillWeb.Spot spot = SkillWeb.CRESTS.get(p);
			if (spot == null) {
				continue;
			}
			double r = Math.max(5, 14 * zoom);
			if (Math.abs(sx(spot) - mouseX) <= r && Math.abs(sy(spot) - mouseY) <= r) {
				return p;
			}
		}
		return null;
	}

	/** Where {@code perk} sits on the web, or null if it isn't drawn: the Night page, before you're turned (Andy's skill-tree locks). */
	private SkillWeb.@Nullable Spot spot(Skills.Perk perk) {
		var player = this.minecraft == null ? null : this.minecraft.player;
		return player != null && com.jaymoskingdoms.player.skills.TreeLocks.webHidden(player, perk) ? null : SkillWeb.SPOTS.get(perk);
	}

	/** Whether {@code branch} isn't drawn (its gate and its name): the Night page, before you're turned. */
	private boolean hiddenBranch(SkillWeb.Branch branch) {
		var player = this.minecraft == null ? null : this.minecraft.player;
		return branch == SkillWeb.Branch.NIGHT && player != null && com.jaymoskingdoms.player.skills.TreeLocks.webHidden(player, Skills.Perk.LIFELEECH);
	}

	/** Whether {@code perk} can be learnt (or raised) right now. */
	private boolean canLearn(Skills.Progress shown, Skills.Perk perk) {
		var player = this.minecraft.player;
		return shown.blocked(perk) == null && (player == null || !com.jaymoskingdoms.bosses.Knowledge.lockedPerk(player, perk)
			&& !com.jaymoskingdoms.player.skills.Learnables.classLocked(player, perk));
	}

	/** Whether a renown point buys a rank of {@code perk} now (when the pillar's points won't): the server checks it again. */
	private boolean renownLearn(Skills.Progress shown, Skills.Perk perk) {
		var player = this.minecraft.player;
		return SkillRenown.available(shown) > 0 && !perk.bridge() && shown.blocked(perk) != null && shown.blocked(perk, true) == null
			&& (player == null || !com.jaymoskingdoms.bosses.Knowledge.lockedPerk(player, perk) && !com.jaymoskingdoms.player.skills.Learnables.classLocked(player, perk));
	}

	/** Picks {@code perk} for the right panel, and brings it to the middle if it sits near the edge or is too small to read. */
	private void select(Skills.Perk perk) {
		selected = perk;
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		SkillWeb.Spot spot = spot(perk);
		if (spot == null) {
			return;
		}
		double w = this.width - railL() - railR(), h = this.height - WEB_HEADER - WEB_FOOTER;
		if (zoom < FOCUS_ZOOM || Math.abs(sx(spot) - areaX()) > w * 0.3 || Math.abs(sy(spot) - areaY()) > h * 0.3) {
			look(spot, Math.max(targetZoom, OPEN_ZOOM));
		}
	}

	/** Spends a point on {@code perk} if it can be learnt (the server checks it again). */
	private void learn(Skills.Perk perk) {
		if (canLearn(progress(), perk)) {
			ClientPlayNetworking.send(new Skills.Spend(perk.ordinal()));
			this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		} else if (renownLearn(progress(), perk)) {
			ClientPlayNetworking.send(new SkillRenown.Spend(perk.ordinal()));
			this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		}
	}

	/** A straight line {@code w} pixels thick from one point to another (the pose turned to lie along it). */
	private static void segment(GuiGraphicsExtractor graphics, double x0, double y0, double x1, double y1, int w, int color) {
		double dx = x1 - x0, dy = y1 - y0;
		int len = (int)Math.round(Math.sqrt(dx * dx + dy * dy));
		if (len <= 0) {
			return;
		}
		graphics.pose().pushMatrix();
		graphics.pose().translate((float)x0, (float)y0);
		graphics.pose().rotate((float)Math.atan2(dy, dx));
		graphics.fill(0, -w / 2, len, w - w / 2, color);
		graphics.pose().popMatrix();
	}

	/** A dashed line (a bridge's ties). */
	private static void dashed(GuiGraphicsExtractor graphics, double x0, double y0, double x1, double y1, int w, int color) {
		double dx = x1 - x0, dy = y1 - y0, len = Math.sqrt(dx * dx + dy * dy);
		int dashes = (int)Math.max(1, len / 6.0);
		for (int i = 0; i < dashes; i += 2) {
			double a = i / (double)dashes, b = Math.min(1.0, (i + 1) / (double)dashes);
			segment(graphics, x0 + dx * a, y0 + dy * a, x0 + dx * b, y0 + dy * b, w, color);
		}
	}

	/** A square {@code h} each way from its middle: a black edge, its rim, then its fill. */
	private static void tile(GuiGraphicsExtractor graphics, int x, int y, int h, int rim, int fill) {
		graphics.fill(x - h - 1, y - h - 1, x + h + 1, y + h + 1, 0xFF000000);
		graphics.fill(x - h, y - h, x + h, y + h, rim);
		graphics.fill(x - h + 1, y - h + 1, x + h - 1, y + h - 1, fill);
	}

	/** A diamond (a square turned a quarter): the bridges, and the middle. */
	private static void diamond(GuiGraphicsExtractor graphics, double x, double y, int h, int rim, int fill) {
		graphics.pose().pushMatrix();
		graphics.pose().translate((float)x, (float)y);
		graphics.pose().rotate((float)Math.PI / 4F);
		tile(graphics, 0, 0, Math.max(2, (int)Math.round(h * 0.85)), rim, fill);
		graphics.pose().popMatrix();
	}

	/** A 1 pixel outline. */
	private static void outline(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int color) {
		graphics.fill(x0, y0, x1, y0 + 1, color);
		graphics.fill(x0, y1 - 1, x1, y1, color);
		graphics.fill(x0, y0 + 1, x0 + 1, y1 - 1, color);
		graphics.fill(x1 - 1, y0 + 1, x1, y1 - 1, color);
	}

	/** An item drawn to fill a node {@code h} each way from its middle. */
	private static void icon(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int h) {
		float s = (2 * h - 4) / 16F;
		graphics.pose().pushMatrix();
		graphics.pose().translate(x - 8 * s, y - 8 * s);
		graphics.pose().scale(s, s);
		graphics.item(stack, 0, 0);
		graphics.pose().popMatrix();
	}

	/**
	 * A side panel or bar of the web's screen: dark like the sky behind it in both screen looks, a thin dim-gold line
	 * just inside its edge and a gold stud in each corner.
	 */
	private static void frame(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
		graphics.fill(x, y, x + w, y + h, COLOR_FRAME);
		outline(graphics, x + 2, y + 2, x + w - 2, y + h - 2, COLOR_FRAME_LINE);
		for (int i = 0; i < 4; i++) {
			int cx = i % 2 == 0 ? x + 2 : x + w - 3, cy = i < 2 ? y + 2 : y + h - 3;
			graphics.fill(cx - 2, cy - 2, cx + 3, cy + 3, 0xFF000000);
			graphics.fill(cx - 1, cy - 1, cx + 2, cy + 2, Ui.GOLD);
		}
	}

	private static int darker(int color, float share) {
		int r = Math.round(((color >> 16) & 0xFF) * share), g = Math.round(((color >> 8) & 0xFF) * share), b = Math.round((color & 0xFF) * share);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	/** The perks on the way to {@code perk}: it, and everything it needs (for a bridge, the side you have, or else all). */
	private static java.util.Set<Skills.Perk> pathTo(Skills.Perk perk, Skills.Progress shown) {
		java.util.Set<Skills.Perk> out = java.util.EnumSet.noneOf(Skills.Perk.class);
		java.util.ArrayDeque<Skills.Perk> todo = new java.util.ArrayDeque<>();
		todo.add(perk);
		while (!todo.isEmpty()) {
			Skills.Perk p = todo.poll();
			if (!out.add(p)) {
				continue;
			}
			List<Skills.Perk> needs = p.requires;
			if (p.bridge()) {
				List<Skills.Perk> have = needs.stream().filter(n -> shown.rank(n) > 0).toList();
				if (!have.isEmpty()) {
					needs = have.subList(0, 1);
				}
			}
			todo.addAll(needs);
		}
		return out;
	}

	/** A name on a dark plate, centred on {@code x} with its top at {@code y}, drawn at {@code scale}. */
	private void plate(GuiGraphicsExtractor graphics, Component name, int x, int y, float scale, int color) {
		int tw = this.font.width(name);
		if (scale < 1F && tw * scale + 6 > SkillWeb.NAME_ROOM * NAME_SPREAD * zoom) {
			return;
		}
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale, scale);
		graphics.fill(-tw / 2 - 2, -1, tw - tw / 2 + 2, 9, 0xA0000000);
		graphics.text(this.font, name, -tw / 2, 0, color);
		graphics.pose().popMatrix();
	}

	/** A line between two spots of the web, straight, {@code width} pixels thick; dashed for a bridge's ties. */
	private void link(GuiGraphicsExtractor g, SkillWeb.Spot from, SkillWeb.Spot to, int width, int color, boolean dashed) {
		double x0 = sx(from), y0 = sy(from), x1 = sx(to), y1 = sy(to);
		if (Math.max(x0, x1) < railL() || Math.min(x0, x1) > this.width - railR() || Math.max(y0, y1) < WEB_HEADER
			|| Math.min(y0, y1) > this.height - WEB_FOOTER) {
			return;
		}
		if (dashed) {
			dashed(g, x0, y0, x1, y1, width, color);
		} else {
			segment(g, x0, y0, x1, y1, width, color);
		}
	}

	/** A filled disc {@code r} pixels round, drawn a row at a time. */
	private static void disc(GuiGraphicsExtractor graphics, int x, int y, int r, int color) {
		for (int dy = -r; dy < r; dy++) {
			double yy = dy + 0.5;
			int half = (int)Math.round(Math.sqrt(Math.max(0.0, r * r - yy * yy)));
			graphics.fill(x - half, y + dy, x + half, y + dy + 1, color);
		}
	}

	/** A page's hub's half size on screen: big at every zoom, so the pages read even with the whole web in view. */
	private int hubSize() {
		return (int)Math.max(9, Math.min(30, Math.round(22 * zoom)));
	}

	/** The page whose hub is under the mouse, if any. */
	private SkillWeb.@Nullable Branch hubAt(double mouseX, double mouseY) {
		if (!onWeb() || !inWebArea(mouseX, mouseY)) {
			return null;
		}
		int r = hubSize() + 1;
		for (java.util.Map.Entry<SkillWeb.Branch, SkillWeb.Spot> e : SkillWeb.GATES.entrySet()) {
			if (hiddenBranch(e.getKey())) {
				continue;
			}
			double dx = sx(e.getValue()) - mouseX, dy = sy(e.getValue()) - mouseY;
			if (dx * dx + dy * dy <= r * r) {
				return e.getKey();
			}
		}
		return null;
	}

	/** How many of a page's skills you have learnt, and how many it has. */
	private int[] learnt(Skills.Progress shown, SkillWeb.Branch branch) {
		int have = 0, all = 0;
		for (java.util.Map.Entry<Skills.Perk, SkillWeb.Branch> e : SkillWeb.BRANCHES.entrySet()) {
			if (e.getValue() == branch && spot(e.getKey()) != null) {
				all++;
				if (shown.rank(e.getKey()) > 0) {
					have++;
				}
			}
		}
		return new int[] {have, all};
	}

	/**
	 * Each pillar's third of the web washed faintly in its colour (Andy's pick: "like a region on a map"), a row at a time:
	 * every pillar's wedge is narrower than a half turn, so a row crosses it in one stretch.
	 */
	private void zones(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom) {
		double cx = centerX(), cy = centerY(), r = (SkillWeb.reach + 90.0) * zoom;
		for (Skills.Pillar p : ORDER) {
			double a0 = Math.toRadians(SkillWeb.from(p)), a1 = Math.toRadians(SkillWeb.to(p));
			double fx = Math.cos(a0), fy = Math.sin(a0), tx = Math.cos(a1), ty = Math.sin(a1);
			int color = 0x10000000 | (accent(p) & 0xFFFFFF);
			int y0 = (int)Math.max(top, Math.floor(cy - r)), y1 = (int)Math.min(bottom, Math.ceil(cy + r));
			for (int y = y0; y < y1; y += 2) {
				double dy = y + 1 - cy, w = r * r - dy * dy;
				if (w <= 0) {
					continue;
				}
				double lo = -Math.sqrt(w), hi = -lo;
				// inside the wedge: past its first edge (fx*dy - fy*dx >= 0) and short of its last (dx*ty - dy*tx >= 0)
				double[] edge = {fx * dy, -fy, -dy * tx, ty};
				for (int k = 0; k < 4; k += 2) {
					double c = edge[k], m = edge[k + 1];
					if (Math.abs(m) < 1e-9) {
						if (c < 0) {
							lo = hi + 1;
						}
					} else if (m > 0) {
						lo = Math.max(lo, -c / m);
					} else {
						hi = Math.min(hi, -c / m);
					}
				}
				if (lo < hi) {
					graphics.fill((int)Math.max(left, Math.round(cx + lo)), y, (int)Math.min(right, Math.round(cx + hi)), y + 2, color);
				}
			}
			// the pillar's name across its third, like a region's on a map
			double mid = (a0 + a1) / 2.0, nr = (SkillWeb.reach + 40.0) * zoom;
			float scale = (float)Math.max(1.5, Math.min(4.0, 6.0 * zoom));
			Component name = Component.translatable("skill.jaymoskingdoms." + p.key());
			int tw = this.font.width(name), x = (int)Math.round(cx + nr * Math.cos(mid)), y = (int)Math.round(cy + nr * Math.sin(mid));
			graphics.pose().pushMatrix();
			graphics.pose().translate(x, y);
			graphics.pose().scale(scale, scale);
			graphics.text(this.font, name, -tw / 2, -4, 0x60000000 | (accent(p) & 0xFFFFFF), false);
			graphics.pose().popMatrix();
		}
	}

	/** The web: the pillars' zones, the links, the skills with their pictures and names, the hubs and the crests. */
	private void web(GuiGraphicsExtractor graphics, Skills.Progress shown, int mouseX, int mouseY, Skills.@Nullable Perk hovered) {
		sky(graphics);
		int left = railL(), right = this.width - railR(), top = WEB_HEADER, bottom = this.height - WEB_FOOTER;
		graphics.enableScissor(left, top, right, bottom);
		double cx = centerX(), cy = centerY();
		zones(graphics, left, top, right, bottom);
		// the path lit: to the perk pointed at, or else to the one picked
		Skills.Perk lead = hovered != null ? hovered : selected;
		java.util.Set<Skills.Perk> path = lead == null ? java.util.Set.of() : pathTo(lead, shown);
		int thick = zoom >= 1.2 ? 3 : zoom >= 0.45 ? 2 : 1;
		// the middle to each crest, each crest to its hubs
		for (Skills.Pillar p : Skills.Pillar.values()) {
			SkillWeb.Spot crest = SkillWeb.CRESTS.get(p);
			if (crest != null) {
				link(graphics, SkillWeb.HUB, crest, thick + 1, Ui.GOLD, false);
			}
		}
		for (java.util.Map.Entry<SkillWeb.Branch, SkillWeb.Spot> e : SkillWeb.GATES.entrySet()) {
			if (hiddenBranch(e.getKey())) {
				continue;
			}
			link(graphics, SkillWeb.CRESTS.get(e.getKey().pillar), e.getValue(), thick + 1, accent(e.getKey().pillar), false);
		}
		// the paths off each hub: to its groups' joints, the joints to their skills, the forks' spine and stems
		for (SkillWeb.Path p : SkillWeb.PATHS) {
			if (p.branch() == null || hiddenBranch(p.branch())) {
				continue;
			}
			int accent = accent(p.branch().pillar);
			boolean lit = p.covers().stream().anyMatch(path::contains), have = p.covers().stream().anyMatch(c -> shown.rank(c) > 0);
			int color = lit ? COLOR_PATH : have ? Ui.GOLD : darker(accent, 0.6F);
			link(graphics, p.from(), p.to(), lit || have ? thick : Math.max(1, thick - 1), color, false);
		}
		// the ties: from what a perk needs to it
		for (Skills.Perk perk : Skills.Perk.values()) {
			SkillWeb.Spot to = spot(perk);
			if (to == null) {
				continue;
			}
			int accent = perk.bridge() ? Ui.GOLD : accent(perk.pillar);
			boolean learnt = shown.rank(perk) > 0;
			for (Skills.Perk need : perk.requires) {
				SkillWeb.Spot from = spot(need);
				if (from == null) {
					continue;
				}
				boolean have = shown.rank(need) > 0, lit = path.contains(perk) && path.contains(need);
				int color = lit ? COLOR_PATH : have && learnt ? Ui.GOLD : have ? darker(accent, 0.8F) : darker(accent, 0.45F);
				int w = lit || have ? thick : Math.max(1, thick - 1);
				link(graphics, from, to, w, color, perk.bridge());
			}
		}
		// the paths' joints: small dots
		int jr = (int)Math.max(1, Math.round(3 * zoom));
		for (java.util.Map.Entry<SkillWeb.Branch, SkillWeb.Spot> j : SkillWeb.JOINTS) {
			if (hiddenBranch(j.getKey())) {
				continue;
			}
			int x = (int)Math.round(sx(j.getValue())), y = (int)Math.round(sy(j.getValue()));
			if (x >= left - 4 && x <= right + 4 && y >= top - 4 && y <= bottom + 4) {
				graphics.fill(x - jr, y - jr, x + jr, y + jr, darker(accent(j.getKey().pillar), 0.8F));
			}
		}
		// the perks
		for (Skills.Perk perk : Skills.Perk.values()) {
			SkillWeb.Spot spot = spot(perk);
			if (spot == null) {
				continue;
			}
			int x = (int)Math.round(sx(spot)), y = (int)Math.round(sy(spot)), h = half(perk);
			if (x < left - 80 || x > right + 80 || y < top - 40 || y > bottom + 40) {
				continue;
			}
			int rank = shown.rank(perk), accent = perk.bridge() ? Ui.GOLD : accent(perk.pillar);
			boolean open = canLearn(shown, perk);
			int rim = perk == hovered ? COLOR_PATH : rank > 0 ? Ui.GOLD : open ? accent : COLOR_LOCKED_RIM;
			int fill = rank >= perk.maxRank ? darker(accent, 0.75F) : rank > 0 ? darker(accent, 0.5F) : open ? COLOR_OPEN_FILL : COLOR_LOCKED_FILL;
			if (perk == selected) {
				// the one picked: a gold square standing off it
				outline(graphics, x - h - 4, y - h - 4, x + h + 4, y + h + 4, Ui.GOLD);
			}
			if (perk.bridge()) {
				diamond(graphics, x, y, h + 1, rim, fill);
			} else {
				tile(graphics, x, y, h, rim, fill);
				if (perk.cost >= 2 && h >= 4) {
					// a capstone: a second rim inside
					graphics.fill(x - h + 2, y - h + 2, x + h - 2, y - h + 3, rim);
					graphics.fill(x - h + 2, y + h - 3, x + h - 2, y + h - 2, rim);
				}
			}
			if (h >= ICON_FROM) {
				// its own picture; dimmed while it can't be learnt yet
				icon(graphics, SkillIcons.of(perk), x, y, perk.bridge() ? h - 2 : h);
				if (rank == 0 && !open) {
					int d = perk.bridge() ? h - 4 : h - 1;
					graphics.fill(x - d, y - d, x + d, y + d, COLOR_DIMMED);
				}
			} else if (rank > 0 && h >= 4) {
				// a glint in the corner
				graphics.fill(x - h + 1, y - h + 1, x - h + 3, y - h + 3, 0x90FFFFFF);
			}
			// the ranks: a pip each under it, the learnt ones gold
			boolean pips = perk.maxRank > 1 && zoom >= 0.45;
			if (pips) {
				int pw = zoom >= 1.0 ? 3 : 2, gap = 1, total = perk.maxRank * (pw + gap) - gap, px = x - total / 2, py = y + h + 3;
				for (int i = 0; i < perk.maxRank; i++) {
					graphics.fill(px + i * (pw + gap), py, px + i * (pw + gap) + pw, py + 2, i < rank ? Ui.GOLD : Ui.BAR_BACK);
				}
			}
			// names, once zoomed in far enough to have room for them
			boolean marked = perk == hovered || perk == selected;
			if (marked || zoom >= NAMES_FROM && this.font.width(Component.translatable("skill.jaymoskingdoms.perk." + perk.key())) * 0.75 + 6
				<= SkillWeb.NAME_ROOM * NAME_SPREAD * zoom) {
				plate(graphics, Component.translatable("skill.jaymoskingdoms.perk." + perk.key()), x, y + h + (pips ? 8 : 5), marked ? 1.0F : 0.75F,
					rank > 0 || marked ? Ui.TEXT : open ? Ui.DIM : Ui.HINT);
			}
		}
		// the middle and the crests
		int hub = (int)Math.max(5, Math.round(16 * zoom));
		diamond(graphics, cx, cy, hub, Ui.GOLD, 0xFF2A2210);
		Skills.Pillar crestHover = crestAt(mouseX, mouseY);
		for (Skills.Pillar p : Skills.Pillar.values()) {
			SkillWeb.Spot crest = SkillWeb.CRESTS.get(p);
			if (crest == null) {
				continue;
			}
			int r = (int)Math.max(4, Math.round(13 * zoom)), x = (int)Math.round(sx(crest)), y = (int)Math.round(sy(crest));
			tile(graphics, x, y, r, p == crestHover ? COLOR_PATH : accent(p), darker(accent(p), 0.35F));
			if (r >= ICON_FROM) {
				icon(graphics, SkillIcons.of(p), x, y, r);
			}
			if (zoom >= GATE_NAMES_FROM) {
				plate(graphics, Component.translatable("skill.jaymoskingdoms." + p.key()), x, y + r + 4, 1.0F, accent(p));
			}
		}
		// the pages' hubs: big round badges with the page's picture
		SkillWeb.Branch hubHover = hubAt(mouseX, mouseY);
		int hr = hubSize();
		for (java.util.Map.Entry<SkillWeb.Branch, SkillWeb.Spot> e : SkillWeb.GATES.entrySet()) {
			if (hiddenBranch(e.getKey())) {
				continue;
			}
			int x = (int)Math.round(sx(e.getValue())), y = (int)Math.round(sy(e.getValue())), accent = accent(e.getKey().pillar);
			if (x < left - 120 || x > right + 120 || y < top - 60 || y > bottom + 60) {
				continue;
			}
			int[] count = learnt(shown, e.getKey());
			disc(graphics, x, y, hr + 1, 0xFF000000);
			disc(graphics, x, y, hr, e.getKey() == hubHover ? COLOR_PATH : count[0] > 0 ? Ui.GOLD : accent);
			disc(graphics, x, y, hr - 2, darker(accent, 0.35F));
			if (hr >= ICON_FROM + 2) {
				icon(graphics, SkillIcons.of(e.getKey()), x, y, (int)Math.round(hr * 0.75));
			}
		}
		hubNames(graphics, hr, left, top, right, bottom);
		graphics.disableScissor();
	}

	/**
	 * The hubs' names, over every badge: each under its own, or over it, or to its right or left, whichever first is clear of
	 * the other badges and the names before it (zoomed out, two hubs stand closer than their names are wide).
	 */
	private void hubNames(GuiGraphicsExtractor graphics, int hr, int left, int top, int right, int bottom) {
		List<int[]> taken = new ArrayList<>();
		for (java.util.Map.Entry<SkillWeb.Branch, SkillWeb.Spot> e : SkillWeb.GATES.entrySet()) {
			if (!hiddenBranch(e.getKey())) {
				int x = (int)Math.round(sx(e.getValue())), y = (int)Math.round(sy(e.getValue()));
				taken.add(new int[] {x - hr, y - hr, x + hr, y + hr});
			}
		}
		for (java.util.Map.Entry<SkillWeb.Branch, SkillWeb.Spot> e : SkillWeb.GATES.entrySet()) {
			int x = (int)Math.round(sx(e.getValue())), y = (int)Math.round(sy(e.getValue()));
			if (hiddenBranch(e.getKey()) || x < left - 120 || x > right + 120 || y < top - 60 || y > bottom + 60) {
				continue;
			}
			Component name = Component.translatable("gui.jaymoskingdoms.skills.branch." + e.getKey().key());
			int half = this.font.width(name) / 2 + 3;
			int[][] spots = {{x, y + hr + 4}, {x, y - hr - 12}, {x + hr + 2 + half, y - 4}, {x - hr - 2 - half, y - 4}};
			int[] at = spots[0];
			for (int[] spot : spots) {
				if (taken.stream().noneMatch(b -> spot[0] - half < b[2] && spot[0] + half > b[0] && spot[1] - 1 < b[3] && spot[1] + 9 > b[1])) {
					at = spot;
					break;
				}
			}
			taken.add(new int[] {at[0] - half, at[1] - 1, at[0] + half, at[1] + 9});
			plate(graphics, name, at[0], at[1], 1.0F, accent(e.getKey().pillar));
		}
	}

	/** The dark sky behind every tab, with a few faint stars, the same each time. */
	private void sky(GuiGraphicsExtractor graphics) {
		graphics.fill(0, 0, this.width, this.height, COLOR_BACK);
		java.util.Random stars = new java.util.Random(83L);
		for (int i = 0; i < 160; i++) {
			int x = stars.nextInt(Math.max(1, this.width)), y = stars.nextInt(Math.max(1, this.height));
			graphics.fill(x, y, x + 1, y + 1, (0x20 + stars.nextInt(0x50)) << 24 | 0xC8C8FF);
		}
	}

	/** The bar across the top: {@code name} over the middle of the tab's own area, between two gold rules; the tabs sit at its right. */
	private void topBar(GuiGraphicsExtractor graphics, Component name, int cx) {
		int y = WEB_HEADER - WEB_BAR;
		frame(graphics, 0, y, this.width, WEB_BAR);
		int tw = this.font.width(name);
		// on a narrow screen the name moves left, clear of the tabs
		cx = Math.max(6 + tw / 2, Math.min(cx, this.tabsLeft - 8 - tw / 2 - (tw & 1)));
		graphics.text(this.font, name, cx - tw / 2, y + 7, Ui.GOLD);
		// the rules, where they stay clear of the tabs
		for (int side = -1; side <= 1 && cx + tw / 2 + 10 + TITLE_RULE < this.tabsLeft; side += 2) {
			int x0 = cx + side * (tw / 2 + 8), x1 = cx + side * (tw / 2 + 8 + TITLE_RULE);
			graphics.fill(Math.min(x0, x1), y + 10, Math.max(x0, x1), y + 11, COLOR_FRAME_LINE);
			graphics.fill(x1 - 1, y + 9, x1 + 2, y + 12, Ui.GOLD);
		}
	}

	/** The bar along the foot; the buttons sit at its right. What the mouse and keys do is its hover box ({@link #footHover}). */
	private void bottomBar(GuiGraphicsExtractor graphics) {
		frame(graphics, 0, this.height - WEB_FOOTER, this.width, WEB_FOOTER);
		if (onWeb() || classTab) {
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.skills.web.keys.title"), 8, this.height - WEB_FOOTER + 7,
				this.footLeft - 16, Ui.HINT);
		}
	}

	/** Over the foot's empty stretch on the web or the class tree: how its mouse and keys work. Returns whether it showed. */
	private boolean footHover(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (!(onWeb() || classTab) || !Ui.over(mouseX, mouseY, 0, this.height - WEB_FOOTER, this.footLeft, WEB_FOOTER)) {
			return false;
		}
		List<Component> text = new ArrayList<>();
		text.add(Component.translatable(classTab ? "gui.jaymoskingdoms.classtree.keys" : "gui.jaymoskingdoms.skills.web.keys"));
		if (!classTab) {
			text.add(Component.translatable("gui.jaymoskingdoms.skills.web.help"));
		}
		Ui.hover(graphics, this.font, Component.translatable("gui.jaymoskingdoms.skills.web.keys.title"), text, mouseX, mouseY);
		return true;
	}

	/** Where pillar {@code i}'s block starts in the left panel, and where its attribute rows start. */
	private static int railPillarY(int i) {
		return WEB_HEADER - railScroll + 31 + i * PILLAR_ROW;
	}

	/** Where the weapon arts on your belt start in the left panel (under your class and alignment). */
	private static int railArtsY() {
		return railPillarY(ORDER.length) + 32;
	}

	/** Your forms' book, once you know a form (nobody has a belt before that). */
	private Forms.@Nullable Book arts() {
		Forms.Book book = this.minecraft.player == null ? null : Forms.book(this.minecraft.player);
		return book == null || book.known().isEmpty() ? null : book;
	}

	private int railStatsY() {
		return railArtsY() + (arts() == null ? 0 : ARTS_HEAD + Forms.BELT_SLOTS * ARTS_ROW + 6);
	}

	/** How far the left panel's rows can scroll: what doesn't fit above the foot. */
	private int railMaxScroll() {
		return Math.max(0, railStatsY() + railScroll + shownStats().size() * RAIL_STAT_ROW + 4 - (this.height - WEB_FOOTER));
	}

	/**
	 * The left panel: your character level and attribute points, each pillar's level, experience and points (press one to
	 * go to its part of the web), your class and alignment, the weapon arts on your belt (press them for the belt menu)
	 * and your attributes (press them to open their tab). The wheel scrolls it where the screen is too short.
	 */
	private void leftRail(GuiGraphicsExtractor graphics, Skills.Progress shown, int mouseX, int mouseY) {
		int w = railL(), top = WEB_HEADER, h = this.height - WEB_HEADER - WEB_FOOTER, tx = 8, tw = w - 16;
		frame(graphics, 0, top, w, h);
		graphics.enableScissor(3, top + 3, w - 3, top + h - 3);
		railScroll = Math.clamp(railScroll, 0, railMaxScroll());
		int y = top - railScroll;
		var player = this.minecraft.player;
		int points = player == null ? 0 : Stats.points(player, shown);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.stats.level", Stats.characterLevel(shown)), tx, y + 8, tw, Ui.GOLD);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.stats.points", points), tx, y + 18, tw, points > 0 ? Ui.GOOD : Ui.DIM);
		graphics.fill(6, y + 28, w - 6, y + 29, COLOR_FRAME_LINE);
		for (int i = 0; i < ORDER.length; i++) {
			Skills.Pillar p = ORDER[i];
			int py = railPillarY(i), accent = accent(p), level = shown.level(p), spend = shown.points(p);
			if (Ui.over(mouseX, mouseY, 4, py, w - 8, PILLAR_ROW - 2)) {
				graphics.fill(4, py, w - 4, py + PILLAR_ROW - 2, COLOR_OVER);
			}
			graphics.fill(4, py, 6, py + PILLAR_ROW - 2, accent);
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.skills.level", Component.translatable("skill.jaymoskingdoms." + p.key()), level),
				tx + 2, py + 1, tw - 2, accent);
			Ui.bar(graphics, tx + 2, py + 11, tw - 2, 2,
				level >= p.maxLevel ? 1.0F : (shown.xp(p) - Skills.total(level)) / (float)Math.max(1, Skills.toNext(level)), accent);
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.skills.points", spend), tx + 2, py + 15, tw - 2, spend > 0 ? Ui.GOOD : Ui.DIM);
		}
		int cy = railPillarY(ORDER.length);
		graphics.fill(6, cy + 1, w - 6, cy + 2, COLOR_FRAME_LINE);
		Classes.PlayerClass cls = player == null ? null : Classes.classOf(player);
		Ui.line(graphics, this.font, cls == null ? Component.translatable("gui.jaymoskingdoms.skills.class.none")
			: Component.translatable("gui.jaymoskingdoms.skills.class", Component.translatable("class.jaymoskingdoms." + cls.key())), tx, cy + 6, tw,
			cls == null ? Ui.DIM : Ui.GOLD);
		// (your alignment: the pillar you've made your own, as others see it over your head)
		Skills.Pillar aligned = Renown.alignment(shown);
		Ui.line(graphics, this.font, aligned == null ? Component.translatable("gui.jaymoskingdoms.skills.alignment.none", Renown.ALIGN_LEVEL)
			: Component.translatable("gui.jaymoskingdoms.skills.alignment", Component.translatable("title.jaymoskingdoms." + aligned.key()
				+ (shown.level(aligned) >= aligned.maxLevel ? ".master" : ""))), tx, cy + 16, tw, aligned == null ? Ui.DIM : accent(aligned));
		graphics.fill(6, cy + 28, w - 6, cy + 29, COLOR_FRAME_LINE);
		Forms.Book book = arts();
		if (book != null) {
			// the weapon arts on your belt, the ones that fit what is in your hand bright (those are on the skill bar now)
			int ay = railArtsY();
			boolean overArts = mouseX < w && mouseY >= ay && mouseY < railStatsY() - 4;
			if (overArts) {
				graphics.fill(4, ay - 1, w - 4, railStatsY() - 5, COLOR_OVER);
			}
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.skills.web.arts"), tx, ay, tw, Ui.GOLD);
			List<String> ready = Forms.barForms(player);
			for (int i = 0; i < Forms.BELT_SLOTS; i++) {
				Forms.Form form = Forms.get(book.belt().get(i));
				int ry = ay + ARTS_HEAD + i * ARTS_ROW;
				graphics.text(this.font, "-", tx, ry, form == null ? Ui.HINT : Ui.GOLD);
				Ui.line(graphics, this.font, form == null ? Component.translatable("gui.jaymoskingdoms.skills.web.arts.bare")
					: Component.empty().append(form.name()).append("  " + book.rank(form.id())), tx + 9, ry, tw - 9,
					form == null ? Ui.HINT : ready.contains(form.id()) ? Ui.TEXT : Ui.DIM);
			}
			graphics.fill(6, railStatsY() - 4, w - 6, railStatsY() - 3, COLOR_FRAME_LINE);
		}
		int sy = railStatsY(), cap = player == null ? Stats.TIER_CAP[0] : Stats.cap(player);
		boolean overStats = mouseX < w && mouseY >= sy && mouseY < top + h;
		for (Stats.Stat stat : shownStats()) {
			int value = player == null ? 0 : Stats.value(player, shown, stat);
			Ui.line(graphics, this.font, Component.translatable("stat.jaymoskingdoms." + stat.key()), tx, sy, tw - 22, overStats ? Ui.TEXT : Ui.DIM);
			Ui.lineRight(graphics, this.font, Component.literal(String.valueOf(value)), w - 8, sy, 20, value >= cap ? Ui.GOLD : Ui.TEXT);
			Ui.bar(graphics, tx, sy + 9, tw, 1, value / (float)Stats.MAX, Ui.GOLD);
			sy += RAIL_STAT_ROW;
		}
		graphics.disableScissor();
		Ui.scrollbar(graphics, w - 6, top + 4, h - 8, h - 8, h - 8 + railMaxScroll(), railScroll);
	}

	/** Where the right panel's Learn button sits: x, y, width, height. */
	private int[] learnBox() {
		int w = railR();
		return new int[] {this.width - w + 8, this.height - WEB_FOOTER - 24, w - 16, 16};
	}

	/**
	 * The right panel: the perk pointed at, or else the one picked, in full (Andy, on his skill tree picks: "the T inspect
	 * information should be displayed on the right in the tree"): its picture, name, page and rank, then all it does,
	 * costs, needs and leads to and whether it can be learnt, scrolled with the wheel when it's long. The picked perk's
	 * button that learns it sits at the foot. A crest, a hub and the foot keep their hover boxes.
	 */
	private void rightRail(GuiGraphicsExtractor graphics, Skills.Progress shown, Skills.@Nullable Perk hovered, Skills.@Nullable Pillar crest, int mouseX,
		int mouseY) {
		int w = railR(), x = this.width - w, y = WEB_HEADER, h = this.height - WEB_HEADER - WEB_FOOTER, ty = y + 8;
		frame(graphics, x, y, w, h);
		Skills.Perk perk = hovered != null ? hovered : selected;
		int accent = Ui.GOLD;
		if (perk != null) {
			if (perk != infoShown) {
				infoShown = perk;
				infoScroll = 0;
			}
			int rank = shown.rank(perk);
			accent = perk.bridge() ? Ui.GOLD : accent(perk.pillar);
			graphics.fill(x + 8, ty, x + 30, ty + 22, accent);
			graphics.fill(x + 9, ty + 1, x + 29, ty + 21, COLOR_OPEN_FILL);
			icon(graphics, SkillIcons.of(perk), x + 19, ty + 11, 10);
			Ui.line(graphics, this.font, Component.translatable("skill.jaymoskingdoms.perk." + perk.key()), x + 35, ty + 2, w - 43, accent);
			Ui.line(graphics, this.font, where(perk, rank), x + 35, ty + 12, w - 43, Ui.DIM);
			// the rest of what the Inspect key showed in a box: each part wrapped, a little gap between parts
			List<Component> text = new ArrayList<>();
			describe(text, shown, perk);
			int textW = w - 24, top = ty + 30, bottom = perk == selected ? learnBox()[1] - 6 : y + h - 8;
			List<FormattedCharSequence> rows = new ArrayList<>();
			List<Integer> at = new ArrayList<>();
			int content = 0;
			for (Component part : text) {
				for (FormattedCharSequence row : this.font.split(part, textW)) {
					rows.add(row);
					at.add(content);
					content += Ui.LINE;
				}
				content += INFO_GAP;
			}
			content -= INFO_GAP;
			int view = Math.max(Ui.LINE, bottom - top);
			infoMax = Math.max(0, content - view);
			infoScroll = Math.clamp(infoScroll, 0, infoMax);
			graphics.enableScissor(x + 6, top, x + w - 6, bottom);
			for (int i = 0; i < rows.size(); i++) {
				int ly = top + at.get(i) - infoScroll;
				if (ly > top - Ui.LINE && ly < bottom) {
					graphics.text(this.font, rows.get(i), x + 9, ly, Ui.DIM, false);
				}
			}
			graphics.disableScissor();
			Ui.scrollbar(graphics, x + w - 9, top, view, view, content, infoScroll);
		} else {
			infoShown = null;
			infoMax = 0;
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.skills.web.pick"), x + 9, ty, w - 18, accent);
		}
		// a skill's own box is the panel now; a crest, a hub and the foot keep theirs
		if (hovered == null && crest != null) {
			Ui.hover(graphics, this.font, Component.translatable("skill.jaymoskingdoms." + crest.key()),
				Component.translatable("gui.jaymoskingdoms.skills.hint." + crest.key()), mouseX, mouseY);
		} else if (hovered == null && hubAt(mouseX, mouseY) instanceof SkillWeb.Branch hub) {
			int[] count = learnt(shown, hub);
			Ui.hover(graphics, this.font, Component.translatable("gui.jaymoskingdoms.skills.branch." + hub.key()),
				Component.translatable("gui.jaymoskingdoms.skills.hub.learnt", count[0], count[1]), mouseX, mouseY);
		} else if (hovered == null) {
			footHover(graphics, mouseX, mouseY);
		}
		if (perk != null && perk == selected) {
			int rank = shown.rank(perk);
			int[] box = learnBox();
			Component label = rank >= perk.maxRank ? Component.translatable("gui.jaymoskingdoms.skills.web.learnt")
				: rank > 0 ? Component.translatable("gui.jaymoskingdoms.skills.web.raise", rank + 1, perk.maxRank)
				: Component.translatable("gui.jaymoskingdoms.skills.web.learn");
			boolean renown = !canLearn(shown, perk) && renownLearn(shown, perk);
			if (renown) {
				label = Component.translatable("gui.jaymoskingdoms.renown.web.spend", SkillRenown.available(shown));
			}
			Ui.button(graphics, this.font, box[0], box[1], box[2], box[3], label, accent, Ui.over(mouseX, mouseY, box[0], box[1], box[2], box[3]),
				renown || canLearn(shown, perk));
		}
	}

	/** Where {@code perk} sits (its branch, or its pillar) and its rank: {@code Branch  1/3}. */
	private static Component where(Skills.Perk perk, int rank) {
		SkillWeb.Branch branch = SkillWeb.BRANCHES.get(perk);
		Component where = branch == null ? Component.translatable("skill.jaymoskingdoms." + perk.pillar.key())
			: Component.translatable("gui.jaymoskingdoms.skills.branch." + branch.key());
		return Component.empty().append(where).append("  " + rank + "/" + perk.maxRank);
	}

	/** What {@code perk} does, costs, needs and leads to, and whether it can be learnt (the right panel's text). */
	private void describe(List<Component> text, Skills.Progress shown, Skills.Perk perk) {
		var player = this.minecraft.player;
		int accent = perk.bridge() ? Ui.GOLD : accent(perk.pillar);
		text.add(Component.translatable("skill.jaymoskingdoms.perk." + perk.key() + ".desc").withColor(Ui.TEXT));
		if (perk == Skills.Perk.BLOOD_AWAKENING && player != null) {
			// your own blood's move, and only yours (Andy: the Heritage page shows only your own blood's perk)
			com.jaymoskingdoms.HeritageKits.Kit kit = com.jaymoskingdoms.HeritageKits.kit(player);
			text.add((kit == null || kit.move() == com.jaymoskingdoms.HeritageKits.Move.NONE
				? Component.translatable("gui.jaymoskingdoms.skills.blood.none")
				: Component.translatable("gui.jaymoskingdoms.skills.blood.yours", Component.translatable("kit.jaymoskingdoms.move." + kit.move().key()),
					Component.translatable("kit.jaymoskingdoms.move." + kit.move().key() + ".desc"))).withColor(Ui.GOLD));
			if (com.jaymoskingdoms.Heritage.is(player, com.jaymoskingdoms.Heritage.Kind.VERDANT)) {
				// (Andy, 2026-11-23) and a Verdant's push-button regrowth
				text.add(Component.translatable("gui.jaymoskingdoms.skills.blood.verdant").withColor(Ui.GOLD));
			}
			if (kit != null && kit.move() != com.jaymoskingdoms.HeritageKits.Move.NONE) {
				String upKey = "gui.jaymoskingdoms.skills.blood.upgrade." + kit.move().key();
				if (net.minecraft.locale.Language.getInstance().has(upKey)) {
					text.add(Component.translatable(upKey).withColor(Ui.GOLD));
				}
				if (kit.move() == com.jaymoskingdoms.HeritageKits.Move.TIDAL_BREATH) {
					// each Tideborn look's breath carries its own sea (Andy: "each look needs their own")
					com.jaymoskingdoms.HeritageVariants.Variant look = com.jaymoskingdoms.HeritageVariants.of(player);
					String lookKey = upKey + "." + (look != null && look.heritage == com.jaymoskingdoms.Heritage.Kind.TIDEBORN
						? look.name().toLowerCase(java.util.Locale.ROOT) : "shoalkin");
					if (net.minecraft.locale.Language.getInstance().has(lookKey)) {
						text.add(Component.translatable(lookKey).withColor(Ui.GOLD));
					}
				}
				if (kit.move() == com.jaymoskingdoms.HeritageKits.Move.ENGULF) {
					// the Bio-built and the Rubber-folk share the move but not its awakening
					String bloodKey = upKey + "." + (com.jaymoskingdoms.Heritage.is(player, com.jaymoskingdoms.Heritage.Kind.BIOBUILT) ? "biobuilt" : "rubberfolk");
					text.add(Component.translatable(bloodKey).withColor(Ui.GOLD));
				}
				if (com.jaymoskingdoms.Heritage.is(player, com.jaymoskingdoms.Heritage.Kind.HOLLOW)) {
					// every Hollow look, awakened, passes as human (Andy: "they cant tell you're undead at all")
					text.add(Component.translatable("gui.jaymoskingdoms.skills.blood.upgrade.hollow").withColor(Ui.GOLD));
				}
			}
		}
		Component cost = Component.translatable("gui.jaymoskingdoms.skills.cost", perk.cost);
		if (perk.minLevel > 0) {
			cost = Component.empty().append(cost).append("  ·  ").append(Component.translatable("gui.jaymoskingdoms.skills.needs_level", perk.minLevel));
		}
		text.add(cost.copy().withColor(Ui.DIM));
		if (perk.bridge() && perk.other != null) {
			text.add(Component.translatable("gui.jaymoskingdoms.skills.bridge", Component.translatable("skill.jaymoskingdoms." + perk.pillar.key()),
				Component.translatable("skill.jaymoskingdoms." + perk.other.key())).withColor(Ui.GOLD));
		}
		if (!perk.requires.isEmpty()) {
			text.add(Component.translatable(perk.bridge() ? "gui.jaymoskingdoms.skills.needs_any" : "gui.jaymoskingdoms.skills.needs", names(perk.requires))
				.withColor(Ui.DIM));
		}
		List<Skills.Perk> leads = SkillWeb.leadsTo(perk);
		if (!leads.isEmpty()) {
			text.add(Component.translatable("gui.jaymoskingdoms.skills.leads", names(leads)).withColor(0xFFF0D28C));
		}
		String blocked = shown.blocked(perk);
		// a higher technique wants Knowledge 4
		if (blocked == null && player != null && com.jaymoskingdoms.bosses.Knowledge.lockedPerk(player, perk)) {
			blocked = "gui.jaymoskingdoms.skills.blocked.knowledge";
		}
		// a class skill of another class
		if (blocked == null && player != null && com.jaymoskingdoms.player.skills.Learnables.classLocked(player, perk)) {
			blocked = "gui.jaymoskingdoms.skills.blocked.class";
		}
		java.util.Set<com.jaymoskingdoms.player.skills.Classes.PlayerClass> forClasses = com.jaymoskingdoms.player.skills.Learnables.classesFor(perk);
		if (forClasses != null) {
			text.add(Component.translatable("gui.jaymoskingdoms.skills.for_classes", classNames(forClasses)).withColor(Ui.DIM));
		}
		if (shown.ranks().containsKey(com.jaymoskingdoms.player.skills.Learnables.taughtKey(perk))) {
			text.add(Component.translatable("gui.jaymoskingdoms.skills.taught").withColor(Ui.GOOD));
		}
		if (SkillRenown.earned(shown) > 0 || SkillRenown.available(shown) > 0) {
			text.add(Component.translatable("gui.jaymoskingdoms.renown.have", SkillRenown.available(shown), SkillRenown.earned(shown)).withColor(Ui.GOLD));
		}
		if (blocked != null && renownLearn(shown, perk)) {
			text.add(Component.translatable("gui.jaymoskingdoms.renown.learn").withColor(Ui.GOLD));
			return;
		}
		text.add(blocked == null ? Component.translatable("gui.jaymoskingdoms.skills.learn").withColor(Ui.GOOD)
			: Component.translatable(blocked).withColor(blocked.endsWith(".max") ? accent : Ui.BAD));
	}

	/** (0.7.516) Classes' names, joined with commas. */
	private static Component classNames(java.util.Set<com.jaymoskingdoms.player.skills.Classes.PlayerClass> classes) {
		net.minecraft.network.chat.MutableComponent out = Component.empty();
		boolean first = true;
		for (com.jaymoskingdoms.player.skills.Classes.PlayerClass cls : classes) {
			if (!first) {
				out.append(", ");
			}
			out.append(Component.translatable("class.jaymoskingdoms." + cls.key()));
			first = false;
		}
		return out;
	}

	/** Perks' names, joined with commas. */
	private static Component names(List<Skills.Perk> perks) {
		net.minecraft.network.chat.MutableComponent out = Component.empty();
		for (int i = 0; i < perks.size(); i++) {
			if (i > 0) {
				out.append(", ");
			}
			out.append(Component.translatable("skill.jaymoskingdoms.perk." + perks.get(i).key()));
		}
		return out;
	}

	/**
	 * The Attributes and Jobs tabs' hover box: the row pointed at in full, or over the header what the tab is about (what
	 * used to fill their right panel).
	 */
	private void tabHover(GuiGraphicsExtractor graphics, boolean row, Component name, List<Component> text, int mouseX, int mouseY) {
		if (row || Ui.over(mouseX, mouseY, contentX(), WEB_HEADER, contentW(), HEADER - 4)) {
			Ui.hover(graphics, this.font, name, text, mouseX, mouseY);
		}
	}

	/** The framed panel the Attributes or Jobs rows sit in. */
	private void mainFrame(GuiGraphicsExtractor graphics) {
		frame(graphics, mainL(), WEB_HEADER, mainR() - mainL(), this.height - WEB_HEADER - WEB_FOOTER);
	}

	// ---- (0.7.57) the Attributes tab --------------------------------------------------------------------------------

	/** (0.7.212) The rows shown: all but Arcana, which shows once you're attuned. */
	private List<Stats.Stat> shownStats() {
		List<Stats.Stat> out = new ArrayList<>();
		for (Stats.Stat stat : Stats.Stat.values()) {
			if (this.minecraft.player == null || Stats.shown(this.minecraft.player, stat)) {
				out.add(stat);
			}
		}
		return out;
	}

	private int statY(Stats.Stat stat) {
		return listTop() + Math.max(0, shownStats().indexOf(stat)) * STAT_ROW - listScroll;
	}

	private Stats.@Nullable Stat statAt(double mouseX, double mouseY) {
		if (!stats || !inList(mouseY)) {
			return null;
		}
		for (Stats.Stat stat : shownStats()) {
			if (Ui.over((int)mouseX, (int)mouseY, contentX() + 8, statY(stat), contentW() - 16, STAT_ROW - 2)) {
				return stat;
			}
		}
		return null;
	}

	/** (0.7.540) Where point {@code p} (0 to {@link Stats#MAX}) falls on the segmented bar starting at {@code x}. */
	private static int barX(int x, int p) {
		int per = Stats.MAX / SEGMENTS, seg = Math.min(SEGMENTS - 1, p / per);
		return x + seg * (SEG_W + SEG_GAP) + Math.round((p - seg * per) * SEG_W / (float)per);
	}

	/** (0.7.540) Fills points {@code from} to {@code to} of the segmented bar, segment by segment (the gaps stay empty). */
	private static void barFill(GuiGraphicsExtractor graphics, int x, int y0, int y1, int from, int to, int color) {
		int per = Stats.MAX / SEGMENTS;
		for (int i = 0; i < SEGMENTS; i++) {
			int lo = Math.max(from, i * per), hi = Math.min(to, (i + 1) * per);
			if (lo < hi) {
				graphics.fill(barX(x, lo), y0, i * per + per == hi ? x + i * (SEG_W + SEG_GAP) + SEG_W : barX(x, hi), y1, color);
			}
		}
	}

	/** The header, a row per attribute (a bar of ten segments of ten points, your tier's cap notched) and the detail box. */
	private void attributes(GuiGraphicsExtractor graphics, Skills.Progress shown, int mouseX, int mouseY) {
		int x = contentX(), y = WEB_HEADER, w = contentW();
		int accent = Ui.GOLD;
		mainFrame(graphics);
		var player = this.minecraft.player;
		int level = Stats.characterLevel(shown), points = player == null ? 0 : Stats.points(player, shown);
		int cap = player == null ? Stats.TIER_CAP[0] : Stats.cap(player), tier = player == null ? 0 : Stats.tier(player);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.stats.level", level), x + 9, y + 8, w / 2 - 12, accent);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.stats.points", points), x + 9, y + 19, w / 2 - 12, points > 0 ? Ui.GOOD : Ui.DIM);
		// renown: shown beside the level; with one to spend, a press on it buys attribute points (mouseClicked)
		int renown = SkillRenown.available(shown);
		if (SkillRenown.earned(shown) > 0) {
			Ui.lineRight(graphics, this.font, Component.translatable(renown > 0 ? "gui.jaymoskingdoms.renown.stat" : "gui.jaymoskingdoms.renown.count", renown, SkillRenown.STAT_POINTS),
				x + w / 2 - 6, y + 8, w / 4, renown > 0 ? Ui.GOLD : Ui.DIM);
		}
		Heritage.Kind kind = player == null ? null : Heritage.of(player);
		Classes.PlayerClass cls = player == null ? null : Classes.classOf(player);
		Ui.lineRight(graphics, this.font, kind == null ? Component.translatable("gui.jaymoskingdoms.stats.heritage.none")
			: Component.translatable("gui.jaymoskingdoms.stats.heritage", Component.translatable("heritage.jaymoskingdoms." + kind.key())), x + w - 9, y + 8, w / 2 - 12,
			HeritageScreen.ACCENT);
		Ui.lineRight(graphics, this.font, cls == null ? Component.translatable("gui.jaymoskingdoms.skills.class.none")
			: Component.translatable("gui.jaymoskingdoms.skills.class", Component.translatable("class.jaymoskingdoms." + cls.key())), x + w - 9, y + 19, w / 2 - 12, Ui.GOLD);
		Ui.rule(graphics, x + 6, x + w - 6, y + HEADER - 4);

		listScroll = Math.clamp(listScroll, 0, maxScroll());
		Stats.Stat hovered = statAt(mouseX, mouseY);
		int barX = x + 84, numX = barX + SEGMENTS * (SEG_W + SEG_GAP) + 4, plusX = x + w - 18, rowRight = x + w - (maxScroll() > 0 ? 10 : 8);
		graphics.enableScissor(x + 1, listTop(), x + w - 1, listBottom());
		for (Stats.Stat stat : shownStats()) {
			int ry = statY(stat);
			if (ry + STAT_ROW <= listTop() || ry >= listBottom()) {
				continue;
			}
			Ui.row(graphics, x + 8, ry, rowRight, ry + STAT_ROW - 2, stat.ordinal(), stat == hovered);
			int spent = Stats.spent(shown, stat), fromHeritage = player == null ? 0 : Stats.fromHeritage(player, stat);
			int fromClass = player == null ? 0 : Stats.fromClass(player, stat);
			int fromStory = player == null ? 0 : Stats.fromStory(player, stat);
			int fromTraining = player == null ? 0 : Stats.fromTraining(player, stat);
			int fromPractice = player == null ? 0 : Stats.fromPractice(player, stat);
			int value = Math.min(cap, spent + fromHeritage + fromClass + fromStory + fromTraining + fromPractice);
			String blocked = player == null ? "" : Stats.blocked(player, shown, stat);
			Ui.line(graphics, this.font, Component.translatable("stat.jaymoskingdoms." + stat.key()), x + 13, ry + 3, barX - x - 18, value > 0 ? Ui.TEXT : Ui.DIM);
			// heritage's (teal), then class's (gold), then (0.7.216) your story's (parchment), then trained in the weights (red), then
			// yours (white); empty to the cap, dark past it
			int y0 = ry + 4, y1 = ry + 10, h = Math.min(value, fromHeritage), c = Math.min(value, h + fromClass), st = Math.min(value, c + fromStory);
			int tr = Math.min(value, st + fromTraining + fromPractice);
			barFill(graphics, barX, y0, y1, 0, cap, Ui.BAR_BACK);
			barFill(graphics, barX, y0, y1, cap, Stats.MAX, LOCKED);
			barFill(graphics, barX, y0, y1, 0, h, HeritageScreen.ACCENT);
			barFill(graphics, barX, y0, y1, h, c, Ui.GOLD);
			barFill(graphics, barX, y0, y1, c, st, LifeStoryScreen.ACCENT);
			barFill(graphics, barX, y0, y1, st, tr, TRAINED);
			barFill(graphics, barX, y0, y1, tr, value, Ui.TEXT);
			if (player != null && stat != Stats.Stat.POWER) {
				// the practice bar: how far the next free point has come
				int pw = SEGMENTS * (SEG_W + SEG_GAP) - SEG_GAP;
				graphics.fill(barX, ry + 12, barX + pw, ry + 14, Ui.BAR_BACK);
				graphics.fill(barX, ry + 12, barX + Math.round(pw * AttributePractice.progress(player, stat)), ry + 14, TRAINED);
			}
			if (cap < Stats.MAX) {
				int nx = barX(barX, cap) - (cap % (Stats.MAX / SEGMENTS) == 0 ? SEG_GAP / 2 + 1 : 0);
				graphics.fill(nx, ry + 2, nx + 1, ry + 12, accent);
			}
			Ui.line(graphics, this.font, Component.literal(value + "/" + Stats.MAX), numX, ry + 3, plusX - numX - 2, value >= cap ? accent : Ui.TEXT);
			if (blocked == null) {
				boolean overPlus = Ui.over(mouseX, mouseY, plusX - 2, ry + 1, 12, 12);
				graphics.fill(plusX - 2, ry + 1, plusX + 10, ry + 13, overPlus ? Ui.ROW_HOVER : Ui.ROW);
				graphics.text(this.font, "+", plusX + 2, ry + 3, Ui.GOOD);
			}
		}
		graphics.disableScissor();
		Ui.scrollbar(graphics, x + w - 7, listTop(), listBottom() - listTop(), listBottom() - listTop(), listContent(), listScroll);
		boolean anySpent = Stats.spent(shown) > 0;
		Component fee = com.jaymoskingdoms.money.Money.text(com.jaymoskingdoms.money.Money.worth(Stats.REDISTRIBUTE_FEE));
		Ui.button(graphics, this.font, x + 8, redistributeY(), w - 16, REDISTRIBUTE_H, Component.translatable(this.redistributeArmed
			? "gui.jaymoskingdoms.stats.redistribute.confirm" : "gui.jaymoskingdoms.stats.redistribute", fee), this.redistributeArmed ? Ui.BAD : accent,
			anySpent && Ui.over(mouseX, mouseY, x + 8, redistributeY(), w - 16, REDISTRIBUTE_H), anySpent);

		Component name;
		List<Component> text = new ArrayList<>();
		Component tierName = com.jaymoskingdoms.WorldTiers.Tier.byOrdinal(tier).title();
		if (hovered != null && player != null) {
			int value = Stats.value(player, shown, hovered);
			name = Component.translatable("stat.jaymoskingdoms." + hovered.key()).append("  " + value + "/" + Stats.MAX);
			text.add(Component.translatable("stat.jaymoskingdoms." + hovered.key() + ".desc").withColor(Ui.TEXT));
			text.add(Stats.now(hovered, value).copy().withColor(accent));
			if (hovered == Stats.Stat.GRIT) {
				// the whole toughness: the base, Grit and worn armour's, and what it does
				double toughness = com.jaymoskingdoms.fight.combat.Toughness.of(player);
				text.add(Component.translatable("gui.jaymoskingdoms.stats.toughness", Math.round(toughness), Math.round(com.jaymoskingdoms.fight.combat.Toughness.gear(player)),
					Math.round(com.jaymoskingdoms.fight.combat.Toughness.shrug(toughness) * 100.0),
					String.format(java.util.Locale.ROOT, "%.1f", com.jaymoskingdoms.fight.combat.Toughness.poise(toughness))).withColor(accent));
			}
			if (hovered == Stats.Stat.ARCANA) {
				// (0.7.212) the mana itself: how much now, the most, how fast it comes back
				text.add(Component.translatable("gui.jaymoskingdoms.stats.mana", Math.round(com.jaymoskingdoms.Mana.current(player)),
					Math.round(com.jaymoskingdoms.Mana.max(player)), String.format(java.util.Locale.ROOT, "%.1f", com.jaymoskingdoms.Mana.regen(player)))
					.withColor(0x6FA8FF));
			}
			text.add(Component.translatable("gui.jaymoskingdoms.stats.from", Stats.spent(shown, hovered), Stats.fromHeritage(player, hovered),
				Stats.fromClass(player, hovered), Stats.fromStory(player, hovered)).withColor(Ui.DIM));
			if (hovered == Stats.Stat.MIGHT && Stats.trained(player) > 0.0) {
				// trained in the weights: the points, and how far the next one has come
				double trained = Stats.trained(player);
				text.add(Component.translatable("gui.jaymoskingdoms.stats.trained_might", Stats.fromTraining(player, hovered),
					(int)Math.floor((trained - Math.floor(trained)) * 100.0)).withColor(TRAINED));
			}
			if (hovered != Stats.Stat.POWER) {
				text.add(Component.translatable("gui.jaymoskingdoms.stats.practice", AttributePractice.points(player, hovered), AttributePractice.MAX_POINTS,
					Math.round(AttributePractice.progress(player, hovered) * 100.0F), Component.translatable("stat.jaymoskingdoms." + hovered.key() + ".practice")).withColor(TRAINED));
				if (AttributePractice.waiting(player, hovered) > 0) {
					text.add(Component.translatable("gui.jaymoskingdoms.stats.practice.waiting", AttributePractice.waiting(player, hovered)).withColor(Ui.DIM));
				}
				for (int u = 1; u <= AttributePractice.UNLOCKS; u++) {
					boolean got = AttributePractice.has(player, hovered, u);
					text.add(Component.translatable("gui.jaymoskingdoms.stats.unlock", u * AttributePractice.MILESTONE,
						Component.translatable("stat.jaymoskingdoms." + hovered.key() + ".unlock." + u)).withColor(got ? Ui.GOOD : Ui.DIM));
				}
			}
			String blocked = Stats.blocked(player, shown, hovered);
			if (blocked == null) {
				text.add(Component.translatable("gui.jaymoskingdoms.stats.raise", Stats.SHIFT_STEP).withColor(Ui.GOOD));
			} else if (blocked.endsWith(".tier")) {
				text.add(Component.translatable(blocked, cap, tierName).withColor(accent));
			} else {
				text.add(Component.translatable(blocked).withColor(blocked.endsWith(".max") ? accent : Ui.BAD));
			}
		} else {
			name = Component.translatable("gui.jaymoskingdoms.stats.tab");
			text.add(Component.translatable("gui.jaymoskingdoms.stats.cap", tierName, cap, Stats.MAX).withColor(accent));
			MutableComponent caps = Component.empty();
			for (int i = 0; i < Stats.TIER_CAP.length; i++) {
				com.jaymoskingdoms.WorldTiers.Tier t = com.jaymoskingdoms.WorldTiers.Tier.byOrdinal(i);
				caps.append(i == 0 ? Component.empty() : Component.literal(", ")).append(t.title().copy().withColor(t.color)).append(" " + Stats.TIER_CAP[i]);
			}
			text.add(Component.translatable("gui.jaymoskingdoms.stats.caps", caps).withColor(Ui.DIM));
			text.add(Component.translatable("gui.jaymoskingdoms.stats.hint", Stats.POINTS_PER_LEVEL).withColor(Ui.DIM));
			text.add(Component.translatable("gui.jaymoskingdoms.stats.legend").withColor(Ui.HINT));
			if (player != null) {
				// (defence disciplines) your three, how each came to you, and where to find a teacher for the locked
				text.add(Component.translatable("gui.jaymoskingdoms.disciplines").withColor(accent));
				for (int d = 0; d < com.jaymoskingdoms.fight.combat.Disciplines.KINDS; d++) {
					text.add(com.jaymoskingdoms.fight.combat.Disciplines.describe(player, d));
				}
			}
		}
		tabHover(graphics, hovered != null && player != null, name, text, mouseX, mouseY);
	}

	// ---- (0.7.220) the Jobs tab --------------------------------------------------------------------------------------

	private int jobY(int index) {
		return listTop() + index * JOB_ROW - listScroll;
	}

	private Careers.@Nullable Job jobAt(double mouseX, double mouseY) {
		if (!jobs || !inList(mouseY)) {
			return null;
		}
		Careers.Job[] all = Careers.Job.values();
		for (int i = 0; i < all.length; i++) {
			if (Ui.over((int)mouseX, (int)mouseY, contentX() + 8, jobY(i), contentW() - 16, JOB_ROW)) {
				return all[i];
			}
		}
		return null;
	}

	/** The header (jobs held, your stall), a row per job (rank, where, its experience, orders open) and the detail box. */
	private void jobs(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int x = contentX(), y = WEB_HEADER, w = contentW();
		int accent = JOB_ACCENT;
		mainFrame(graphics);
		Careers.Career c = this.minecraft.player == null ? Careers.Career.EMPTY : Careers.of(this.minecraft.player);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.jobs.title"), x + 9, y + 8, w / 2 - 12, accent);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.jobs.held", c.posts().size()), x + 9, y + 19, w / 2 - 12,
			c.posts().isEmpty() ? Ui.DIM : Ui.TEXT);
		Ui.lineRight(graphics, this.font, c.stall().isEmpty() ? Component.translatable("gui.jaymoskingdoms.jobs.no_stall")
			: Component.translatable("gui.jaymoskingdoms.jobs.stall", c.stall().get().getX(), c.stall().get().getZ()), x + w - 9, y + 8, w / 2 - 12,
			c.stall().isEmpty() ? Ui.DIM : Ui.GOOD);
		Ui.rule(graphics, x + 6, x + w - 6, y + HEADER - 4);

		listScroll = Math.clamp(listScroll, 0, maxScroll());
		Careers.Job hovered = jobAt(mouseX, mouseY);
		Careers.Job[] all = Careers.Job.values();
		int rowRight = x + w - (maxScroll() > 0 ? 10 : 8);
		int barW = 50, townX = x + w * 38 / 100, barX = rowRight - 42 - barW;
		graphics.enableScissor(x + 1, listTop(), x + w - 1, listBottom());
		for (int i = 0; i < all.length; i++) {
			Careers.Job job = all[i];
			int ry = jobY(i), xp = c.xpIn(job.key), rank = c.rank(job.key);
			if (ry + JOB_ROW <= listTop() || ry >= listBottom()) {
				continue;
			}
			Careers.Post post = c.post(job.key);
			Ui.row(graphics, x + 8, ry, rowRight, ry + JOB_ROW - 1, i, job == hovered);
			if (post != null) {
				graphics.fill(x + 8, ry, x + 10, ry + JOB_ROW - 1, accent);
			}
			Component name = xp > 0 || post != null ? Careers.title(job, rank) : job.title();
			Ui.line(graphics, this.font, name, x + 13, ry + 2, townX - x - 18, post != null ? Ui.TEXT : xp > 0 ? Ui.DIM : Ui.HINT);
			if (barX - townX - 6 >= 20) {
				Ui.line(graphics, this.font, post == null ? Component.translatable("gui.jaymoskingdoms.jobs.not_held") : Component.literal(post.town()), townX,
					ry + 2, barX - townX - 6, post == null ? Ui.HINT : Ui.TEXT);
			}
			int next = Careers.nextRankXp(rank), from = rank == Careers.MASTER ? Careers.MASTER_XP : rank == Careers.JOURNEYMAN ? Careers.JOURNEYMAN_XP : 0;
			float share = next < 0 ? 1.0F : (xp - from) / (float)Math.max(1, next - from);
			Ui.bar(graphics, barX, ry + 5, barW, 2, share, rank == Careers.MASTER ? Ui.GOLD : accent);
			if (post != null) {
				Ui.lineRight(graphics, this.font, Component.translatable("gui.jaymoskingdoms.jobs.orders", post.orders().size()), rowRight - 4, ry + 2, 36,
					post.orders().isEmpty() ? Ui.DIM : Ui.GOOD);
			}
		}
		graphics.disableScissor();
		Ui.scrollbar(graphics, x + w - 7, listTop(), listBottom() - listTop(), listBottom() - listTop(), listContent(), listScroll);

		Component title;
		List<Component> text = new ArrayList<>();
		if (hovered != null) {
			int rank = c.rank(hovered.key), xp = c.xpIn(hovered.key), next = Careers.nextRankXp(rank);
			title = Careers.title(hovered, rank).copy().append("  " + (next < 0 ? xp : xp + "/" + next));
			text.add(Component.translatable("job.jaymoskingdoms." + hovered.key + ".desc").withColor(Ui.TEXT));
			for (int r = Careers.JOURNEYMAN; r <= Careers.MASTER; r++) {
				text.add(Component.translatable("gui.jaymoskingdoms.jobs.perk", Component.translatable("job.jaymoskingdoms.rank." + r),
					Component.translatable("job.jaymoskingdoms." + hovered.key + ".perk." + r)).withColor(rank >= r ? Ui.GOOD : Ui.DIM));
			}
			Careers.Post post = c.post(hovered.key);
			if (post != null) {
				for (Careers.Order o : post.orders()) {
					text.add(Component.empty().append(Careers.describe(null, o)).append("  " + o.progress() + "/" + o.count()).withColor(Ui.TEXT));
				}
			}
		} else {
			title = Component.translatable("gui.jaymoskingdoms.jobs.tab");
			text.add(Component.translatable("gui.jaymoskingdoms.jobs.about").withColor(Ui.DIM));
			text.add(Component.translatable("gui.jaymoskingdoms.jobs.ranks", Careers.JOURNEYMAN_XP, Careers.MASTER_XP).withColor(Ui.DIM));
			text.add(Component.translatable("gui.jaymoskingdoms.jobs.hint").withColor(Ui.DIM));
		}
		tabHover(graphics, hovered != null, title, text, mouseX, mouseY);
	}

	// ---- Standing, on the Jobs tab ----------------------------------------------------------------------------------

	/** Friends near enough to be given your spark. */
	private List<Player> friends() {
		List<Player> out = new ArrayList<>();
		if (this.minecraft.player != null && this.minecraft.level != null) {
			for (AbstractClientPlayer p : this.minecraft.level.players()) {
				if (p != this.minecraft.player && p.distanceTo(this.minecraft.player) <= GIVE_RANGE && !p.isSpectator()) {
					out.add(p);
				}
			}
		}
		return out;
	}

	/**
	 * Standing: the social side of a character. Their start's lasting perk, the ideal, bond and flaw they chose and the
	 * spark they hold, how they live, the course they are taking, what the nights out left them (a debt, rivals, a
	 * betrothal) and the chalk marks they read. Headings are the lines whose key has {@code .head.} in it.
	 */
	private static List<Component> standingLines(Player me) {
		List<Component> out = new ArrayList<>();
		StartPerks.Perk perk = StartPerks.of(me);
		out.add(Component.translatable("standing.jaymoskingdoms.head.start"));
		if (perk == null) {
			out.add(Component.translatable("standing.jaymoskingdoms.nostart"));
		} else {
			out.add(Component.translatable("standing.jaymoskingdoms.circle." + perk.circle().name().toLowerCase(java.util.Locale.ROOT)));
			for (StartPerks.Boon b : perk.boons()) {
				out.add(Component.translatable("standing.jaymoskingdoms.boon." + b.name().toLowerCase(java.util.Locale.ROOT)));
			}
		}
		out.add(Component.translatable("standing.jaymoskingdoms.head.sparks"));
		String ideal = Sparks.pick(me, 0), bond = Sparks.pick(me, 1), flaw = Sparks.pick(me, 2);
		if (ideal == null) {
			out.add(Component.translatable("standing.jaymoskingdoms.nopicks"));
		} else {
			out.add(Component.translatable("standing.jaymoskingdoms.ideal", Component.translatable("spark.ideal." + ideal)));
			out.add(Component.translatable("standing.jaymoskingdoms.bond", Component.translatable("spark.bond." + bond)));
			out.add(Component.translatable("standing.jaymoskingdoms.flaw", Component.translatable("spark.flaw." + flaw)));
		}
		out.add(Component.translatable(Sparks.held(me) ? "standing.jaymoskingdoms.spark.held" : "standing.jaymoskingdoms.spark.none"));
		out.add(Component.translatable("standing.jaymoskingdoms.head.life"));
		Lifestyle.Living l = Lifestyle.of(me);
		out.add(Component.translatable("standing.jaymoskingdoms.life." + Lifestyle.tier(me).name().toLowerCase(java.util.Locale.ROOT), l.score()));
		long day = me.level().getGameTime() / 24000L;
		out.add(Component.translatable("standing.jaymoskingdoms.life.clothes." + (l.dressedTo() > day ? "good" : "poor")));
		out.add(Component.translatable("standing.jaymoskingdoms.life.bath." + (l.bathedTo() > day ? "good" : "poor")));
		Lessons.Course course = me.getAttached(Lessons.COURSE);
		if (course != null) {
			out.add(Component.translatable("standing.jaymoskingdoms.head.course"));
			out.add(Component.translatable("standing.jaymoskingdoms.course", course.name(), course.done(), course.needed()));
		}
		Carousing.Debt debt = me.getAttached(Carousing.DEBT);
		String betrothed = me.getAttachedOrElse(Carousing.BETROTHED, "");
		List<String> rivals = me.getAttachedOrElse(Carousing.RIVALS, List.of());
		if (debt != null || !betrothed.isEmpty() || !rivals.isEmpty()) {
			out.add(Component.translatable("standing.jaymoskingdoms.head.nights"));
			if (debt != null) {
				out.add(Component.translatable("standing.jaymoskingdoms.debt", debt.creditor(), Math.max(1, debt.owed() / 1000L)));
			}
			if (!betrothed.isEmpty()) {
				out.add(Component.translatable("standing.jaymoskingdoms.betrothed", betrothed));
			}
			for (String r : rivals) {
				out.add(Component.translatable("standing.jaymoskingdoms.rival", r));
			}
		}
		if (ChalkMarks.reads(me)) {
			out.add(Component.translatable("standing.jaymoskingdoms.head.chalk"));
			for (String n : ChalkMarks.NAMES.subList(0, ChalkMarks.SCRIBBLE)) {
				out.add(Component.translatable("chalk.jaymoskingdoms.meaning." + n));
			}
		}
		return out;
	}

	private static boolean heading(Component line) {
		return line.getContents() instanceof TranslatableContents t && t.getKey().contains(".head.");
	}

	/** The Standing panel, framed on the Jobs tab's left: its lines wrapped, headings in gold; the wheel scrolls it. */
	private void standing(GuiGraphicsExtractor graphics) {
		int w = standW(), top = WEB_HEADER, h = this.height - WEB_HEADER - WEB_FOOTER, tx = 8, tw = w - 18;
		frame(graphics, 0, top, w, h);
		Ui.line(graphics, this.font, Component.translatable("standing.jaymoskingdoms.title"), tx, top + 8, tw, Ui.GOLD);
		graphics.fill(6, top + 19, w - 6, top + 20, COLOR_FRAME_LINE);
		if (this.minecraft.player == null) {
			return;
		}
		List<FormattedCharSequence> rows = new ArrayList<>();
		List<Boolean> heads = new ArrayList<>();
		for (Component line : standingLines(this.minecraft.player)) {
			boolean head = heading(line);
			if (head && !rows.isEmpty()) {
				// a little room above each heading
				rows.add(null);
				heads.add(false);
			}
			for (FormattedCharSequence part : this.font.split(line, tw)) {
				rows.add(part);
				heads.add(head);
			}
		}
		int areaTop = top + 24, areaBottom = top + h - 6, view = areaBottom - areaTop, content = rows.size() * STAND_LINE;
		standScroll = Math.clamp(standScroll, 0, Math.max(0, content - view));
		graphics.enableScissor(3, areaTop, w - 3, areaBottom);
		for (int i = 0; i < rows.size(); i++) {
			int y = areaTop + i * STAND_LINE - standScroll;
			if (rows.get(i) != null && y > areaTop - STAND_LINE && y < areaBottom) {
				graphics.text(this.font, rows.get(i), tx, y, heads.get(i) ? Ui.GOLD : Ui.TEXT);
			}
		}
		graphics.disableScissor();
		Ui.scrollbar(graphics, w - 7, areaTop, view, view, content, standScroll);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (stats && Ui.over((int)event.x(), (int)event.y(), contentX() + 8, redistributeY(), contentW() - 16, REDISTRIBUTE_H)) {
			if (Stats.spent(progress()) > 0) {
				// a second press confirms: the points come back for a fee
				if (this.redistributeArmed) {
					ClientPlayNetworking.send(new Stats.Redistribute());
				}
				this.redistributeArmed = !this.redistributeArmed;
				this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
			}
			return true;
		}
		this.redistributeArmed = false;
		if (stats && SkillRenown.available(progress()) > 0
			&& Ui.over((int)event.x(), (int)event.y(), contentX() + contentW() / 2 - 6 - contentW() / 4, WEB_HEADER + 6, contentW() / 4, 12)) {
			// renown: five attribute points
			ClientPlayNetworking.send(new SkillRenown.Spend(-1));
			this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
			return true;
		}
		Stats.Stat stat = statAt(event.x(), event.y());
		if (stat != null) {
			if (this.minecraft.player != null && Stats.blocked(this.minecraft.player, progress(), stat) == null) {
				// (0.7.540) shift-click: SHIFT_STEP at once
				int step = event.hasShiftDown() ? Stats.SHIFT_STEP : 1;
				ClientPlayNetworking.send(new Stats.Raise(stat.ordinal(), step));
				this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
				if (event.button() == 0) {
					// held down, it keeps investing (tick); budget = what the bar and the points allow as this screen sees them now
					Skills.Progress p = progress();
					int budget = Math.min(Stats.points(this.minecraft.player, p),
						Stats.cap(this.minecraft.player) - Stats.value(this.minecraft.player, p, stat));
					holdStat = stat;
					holdStep = step;
					holdBudget = budget - step;
					holdTicks = 0;
					holdNext = HOLD_DELAY;
				}
			}
			return true;
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (classTab && this.minecraft.player != null) {
			return ClassTreeTab.click(this.minecraft.player, event.x(), event.y(), 0, WEB_HEADER, this.width, this.height - WEB_FOOTER);
		}
		if (onWeb()) {
			int mx = (int)event.x(), my = (int)event.y();
			int[] box = learnBox();
			if (selected != null && Ui.over(mx, my, box[0], box[1], box[2], box[3])) {
				learn(selected);
				return true;
			}
			// the left panel: a pillar's block goes to its part of the web, the attributes open their page (or tab)
			for (int i = 0; i < ORDER.length; i++) {
				if (my >= WEB_HEADER && Ui.over(mx, my, 4, railPillarY(i), railL() - 8, PILLAR_ROW - 2)) {
					look(SkillWeb.focus(ORDER[i]), Math.max(targetZoom, PILLAR_ZOOM));
					this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
					return true;
				}
			}
			if (arts() != null && mx < railL() && my >= Math.max(WEB_HEADER, railArtsY()) && my < Math.min(railStatsY() - 4, this.height - WEB_FOOTER)) {
				// the weapon arts: their belt menu
				this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
				this.minecraft.gui.setScreen(new com.jaymoskingdoms.client.forms.BeltScreen());
				return true;
			}
			if (mx < railL() && my >= Math.max(WEB_HEADER, railStatsY()) && my < this.height - WEB_FOOTER) {
				page(1);
				this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
				return true;
			}
		}
		if (onWeb() && inWebArea(event.x(), event.y())) {
			// a press on the web: a drag moves it, a click (hardly moved) on a perk learns it
			pressed = true;
			pressX = event.x();
			pressY = event.y();
			pressedPerk = perkAt(event.x(), event.y());
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (pressed && onWeb()) {
			panX += dx;
			panY += dy;
			targetX += dx;
			targetY += dy;
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		holdStat = null;
		if (pressed) {
			pressed = false;
			Skills.Perk perk = pressedPerk;
			pressedPerk = null;
			if (Math.abs(event.x() - pressX) + Math.abs(event.y() - pressY) < 4.0) {
				// a click, not a drag: the first on a perk picks it, the second learns it; a crest goes to its pillar
				Skills.Pillar crest = perk == null ? crestAt(event.x(), event.y()) : null;
				SkillWeb.Branch hub = perk == null && crest == null ? hubAt(event.x(), event.y()) : null;
				if (perk != null && perk == perkAt(event.x(), event.y())) {
					if (perk == selected) {
						learn(perk);
					} else {
						select(perk);
					}
				} else if (crest != null) {
					look(SkillWeb.focus(crest), Math.max(targetZoom, PILLAR_ZOOM));
				} else if (hub != null) {
					// a page's hub: closer in on its skills
					look(SkillWeb.GATES.get(hub), Math.max(targetZoom, FOCUS_ZOOM));
					this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
				} else if (perk == null) {
					selected = null;
				}
			}
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		if (classTab && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			ClassTreeTab.learnSelected();
			return true;
		}
		if (onWeb() && selected != null && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
			learn(selected);
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (onWeb() && scrollY != 0.0 && mouseX < railL() && mouseY >= WEB_HEADER && mouseY < this.height - WEB_FOOTER) {
			// the left panel's rows, when they don't all fit
			railScroll = Math.clamp(railScroll - (int)Math.signum(scrollY) * RAIL_STAT_ROW, 0, railMaxScroll());
			return true;
		}
		if (onWeb() && scrollY != 0.0 && mouseX >= this.width - railR() && mouseY >= WEB_HEADER && mouseY < this.height - WEB_FOOTER) {
			// the right panel's text, when it's longer than the panel
			infoScroll = Math.clamp(infoScroll - (int)Math.signum(scrollY) * Ui.LINE, 0, infoMax);
			return true;
		}
		if (onWeb() && scrollY != 0.0) {
			// zoom about the mouse: the point under it stays put
			double before = targetZoom;
			targetZoom = Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, targetZoom * (scrollY > 0 ? ZOOM_STEP : 1.0 / ZOOM_STEP)));
			double ux = (mouseX - areaX() - targetX) / before, uy = (mouseY - areaY() - targetY) / before;
			targetX += ux * (before - targetZoom);
			targetY += uy * (before - targetZoom);
			return true;
		}
		if (classTab && scrollY != 0.0 && this.minecraft.player != null) {
			ClassTreeTab.scroll(this.minecraft.player, scrollY, this.height - WEB_FOOTER - WEB_HEADER);
			return true;
		}
		if (jobs && scrollY != 0.0 && mouseX < standW()) {
			// Standing's lines, a line a notch
			standScroll = Math.max(0, standScroll - (int)Math.signum(scrollY) * STAND_LINE);
			return true;
		}
		if ((stats || jobs) && scrollY != 0.0 && maxScroll() > 0) {
			// the Attributes or Jobs rows, a row a notch
			listScroll = Math.clamp(listScroll - (int)Math.signum(scrollY) * (jobs ? JOB_ROW : STAT_ROW), 0, maxScroll());
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		Skills.Progress shown = progress();
		if (classTab && this.minecraft.player != null) {
			sky(graphics);
			com.jaymoskingdoms.player.skills.Classes.PlayerClass cls = ClassTreeTab.shown(this.minecraft.player);
			topBar(graphics, cls == null ? Component.translatable("gui.jaymoskingdoms.classtree.none")
				: Component.translatable("gui.jaymoskingdoms.classtree.title", Component.translatable("class.jaymoskingdoms." + cls.key())), this.width / 2);
			bottomBar(graphics);
			ClassTreeTab.render(graphics, this.font, this.minecraft.player, 0, WEB_HEADER, this.width, this.height - WEB_FOOTER, mouseX, mouseY);
			footHover(graphics, mouseX, mouseY);
			super.extractRenderState(graphics, mouseX, mouseY, a);
			return;
		}
		if (jobs || stats) {
			sky(graphics);
			topBar(graphics, Component.translatable(jobs ? "gui.jaymoskingdoms.jobs.tab" : "gui.jaymoskingdoms.stats.tab"), (mainL() + mainR()) / 2);
			bottomBar(graphics);
			if (jobs) {
				standing(graphics);
				jobs(graphics, mouseX, mouseY);
			} else {
				attributes(graphics, shown, mouseX, mouseY);
			}
			super.extractRenderState(graphics, mouseX, mouseY, a);
			return;
		}
		glide();
		Skills.Perk hovered = pressed && Math.abs(mouseX - pressX) + Math.abs(mouseY - pressY) >= 4.0 ? null : perkAt(mouseX, mouseY);
		web(graphics, shown, mouseX, mouseY, hovered);
		topBar(graphics, this.title, (int)areaX());
		bottomBar(graphics);
		rightRail(graphics, shown, hovered, hovered == null ? crestAt(mouseX, mouseY) : null, mouseX, mouseY);
		leftRail(graphics, shown, mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

}
