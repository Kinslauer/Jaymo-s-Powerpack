package com.jaymospowers.client.combat;

import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.client.PowerScreen;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.menu.MenuTabs;
import com.jaymospowers.combat.GuardSets;
import com.jaymospowers.combat.GuardStances;
import com.jaymospowers.combat.Manners;
import com.jaymospowers.combat.StringPicks;
import com.jaymospowers.combat.StringStances;
import com.jaymospowers.compat.BetterCombatClash;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.zfighter.ZFighterCombo;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The character menu's Strings and Styles tab (Andy, 2026-12-10: "there doesnt seem to be a way to acess fist strigns or
 * styles"; his picks: only as a tab in the H menu, fists and every weapon kind held this life, greyed pages say how to
 * unlock them). Down the left, its pages:
 * <ul>
 * <li>A string for each boxing style ({@link StringPicks#fistKind}): each blow steps through the punches that style
 * throws, and back to default (the style's own punch there). Greyed until the style is learnt.</li>
 * <li>A Z Fighter's bare hands ({@link StringPicks#ZFIGHTER}): each blow steps through the moves his tier has brought in.</li>
 * <li>A string for each kind of weapon held this life ({@link StringPicks#HELD}), as the ] wheel's String slot was: each
 * blow steps through the weapon's own Better Combat attacks. Greyed until Weapon Forms is learnt.</li>
 * <li>Fighting styles (Kingdoms' {@code forms.Styles}, by reflection with plain types): pick the kind of weapon, then the
 * style you fight in with it, or plain; each with four bars, better or worse than plain, and how to learn it if you
 * haven't.</li>
 * <li>Boxing styles ({@link Boxing.Style}): your level in each, and the one you box in. F held and the wheel still step
 * between them in a fight.</li>
 * <li>Stances ({@link StringStances}, Andy 2026-12-12): every string as it is, saved to one of four places, worn again in
 * place of what's picked; the ] wheel's Stances slot swaps between them in a fight ({@link StanceWheelScreen}).</li>
 * <li>Guards ({@link GuardSets}, Andy 2026-12-21: "players can input their own stances from what we have now"): which of
 * the five guards each kind of weapon steps through with F held and the wheel; open to everyone.</li>
 * </ul>
 * The strings are shown only: they are changed in the Within, at its weapon rack ({@code core.within.WithinEditor}, Andy's
 * picks, 2026-12-14). The server keeps every pick; this shows them as it last said.
 */
public final class StringsStylesScreen extends Screen {
	static final int W = 388, H = 220, PAD = 6, TOP = 24, LIST_W = 120, ENTRY_H = 18;
	/** A string's rows: the place's label, then its button. */
	static final int ROW = 20, LABEL = 74, BUTTON_H = 16;
	/** The fighting styles' rows and their four trade bars. */
	static final int STYLE_ROW = 30, NAME_W = 92, TRADE_W = 32, TRADE_GAP = 4;
	/** Whether Kingdoms (the fighting styles, Weapon Forms) is loaded. */
	static final boolean KINGDOMS = FabricLoader.getInstance().isModLoaded("jaymoskingdoms");

	/** A page on the left: what it is, the string's key or the page's, its name, and why it's greyed (null: open). */
	record Entry(Kind kind, String key, Component name, ItemStack icon, @Nullable Component locked) {
	}

	enum Kind { FISTS, ZFIGHTER, TAIL, WEAPON, FIGHTING, BOXING, STANCES, GUARDS }

	/** A button drawn and clicked this frame: where, and what a left (or right) click does. */
	private record Hit(int x, int y, int w, int h, Runnable left, @Nullable Runnable right) {
	}

	/** The page open (by kind and key, so it stays put as the list changes), the list's scroll, and the weapon kind the Fighting page shows. */
	private static @Nullable Kind openKind;
	private static String openKey = "";
	private int scroll;
	private static @Nullable String family;
	private final List<Hit> hits = new ArrayList<>();

	public StringsStylesScreen() {
		super(Component.translatable("menu.jaymospowers.tab.strings"));
	}

	/** Whether the tab is open to {@code player}: Weapon Forms, a boxing style, a fighting style, or a Z Fighter's hands. */
	public static boolean available(@Nullable Player player) {
		if (player == null) {
			return false;
		}
		if (KINGDOMS && KingdomsCompat.knowsForms(player) || Powers.has(player, ZFighterPower.INSTANCE)) {
			return true;
		}
		for (Boxing.Style style : Boxing.Style.values()) {
			if (Boxing.known(player, style)) {
				return true;
			}
		}
		return !fightingLearnt(player).isEmpty();
	}

	/** Whether the character menu shows the tab: always, for its Guards page ({@link GuardSets}), whatever else is learnt. */
	public static boolean menuAvailable(@Nullable Player player) {
		return player != null;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int left() {
		return MenuTabs.centreX(this.width, W);
	}

	private int top() {
		return Math.max(MenuTabs.ROOM, (this.height - H) / 2);
	}

	public int[] corner() {
		return new int[] {left(), top()};
	}

	// ---- the pages ------------------------------------------------------------------------------------------------------

	private static List<Entry> entries(LocalPlayer player) {
		List<Entry> out = new ArrayList<>();
		for (Boxing.Style style : Boxing.Style.values()) {
			out.add(new Entry(Kind.FISTS, StringPicks.fistKind(style),
				Component.translatable("screen.jaymospowers.strings.fists", Component.translatable("boxing.jaymospowers.style." + style.id)),
				new ItemStack(Items.LEATHER), Boxing.known(player, style) ? null : Component.translatable("screen.jaymospowers.strings.locked.fists")));
		}
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			out.add(new Entry(Kind.ZFIGHTER, StringPicks.ZFIGHTER, Component.translatable("screen.jaymospowers.strings.zfighter"),
				new ItemStack(Items.BLAZE_POWDER), null));
		}
		// (Andy's tail fighting picks, 2026-12-14) a tailed fighter's bare hands, when no style or Z Fighter's art has them
		if (com.jaymospowers.combat.tail.TailFighters.has(player)) {
			out.add(new Entry(Kind.TAIL, StringPicks.TAIL, Component.translatable("screen.jaymospowers.strings.tail"), new ItemStack(Items.LEAD), null));
		}
		List<Entry> weapons = new ArrayList<>();
		// (Andy, 2026-12-15: no Weapon Forms needed to set a weapon's string in the Within)
		Component formsLocked = null;
		for (String kind : player.getAttachedOrElse(StringPicks.HELD, Map.of()).keySet()) {
			ItemStack sample = StringPicks.sample(player, kind);
			if (!sample.isEmpty() && !BetterCombatClash.attacks(sample).isEmpty()) {
				weapons.add(new Entry(Kind.WEAPON, kind, sample.getHoverName(), sample, formsLocked));
			}
		}
		// (a weapon in hand not yet seen by the server's look round counts too)
		ItemStack main = player.getMainHandItem();
		if (!main.isEmpty() && !BetterCombatClash.attacks(main).isEmpty() && weapons.stream().noneMatch(e -> e.key().equals(StringPicks.kind(main)))) {
			weapons.add(new Entry(Kind.WEAPON, StringPicks.kind(main), main.getHoverName(), main.copyWithCount(1), formsLocked));
		}
		weapons.sort(Comparator.comparing(e -> e.name().getString().toLowerCase(Locale.ROOT)));
		out.addAll(weapons);
		if (KINGDOMS) {
			out.add(new Entry(Kind.FIGHTING, "fighting", Component.translatable("screen.jaymospowers.strings.fighting"), new ItemStack(Items.IRON_SWORD), null));
		}
		out.add(new Entry(Kind.BOXING, "boxing", Component.translatable("screen.jaymospowers.strings.boxing"), new ItemStack(Items.LEATHER_CHESTPLATE), null));
		out.add(new Entry(Kind.STANCES, "stances", Component.translatable("screen.jaymospowers.strings.stances"), new ItemStack(Items.ARMOR_STAND), null));
		out.add(new Entry(Kind.GUARDS, "guards", Component.translatable("screen.jaymospowers.strings.guards"), new ItemStack(Items.SHIELD), null));
		return out;
	}

	private static Entry open(List<Entry> entries, LocalPlayer player) {
		for (Entry entry : entries) {
			if (entry.kind() == openKind && entry.key().equals(openKey)) {
				return entry;
			}
		}
		// first time: the string of what's in hand (a weapon's, the style you box in's, a Z Fighter's hands), else the first open page
		Entry pick = null;
		ItemStack main = player.getMainHandItem();
		Boxing.Style boxing = Boxing.style(player);
		for (Entry entry : entries) {
			boolean fits = entry.kind() == Kind.WEAPON && !main.isEmpty() && entry.key().equals(StringPicks.kind(main))
				|| main.isEmpty() && entry.kind() == Kind.ZFIGHTER
				|| main.isEmpty() && boxing != null && entry.kind() == Kind.FISTS && entry.key().equals(StringPicks.fistKind(boxing))
				|| main.isEmpty() && entry.kind() == Kind.TAIL && StringPicks.TAIL.equals(StringPicks.activeKind(player));
			if (fits) {
				pick = entry;
				break;
			}
		}
		if (pick == null) {
			pick = entries.stream().filter(e -> e.locked() == null).findFirst().orElse(entries.get(0));
		}
		openKind = pick.kind();
		openKey = pick.key();
		return pick;
	}

	// ---- input ----------------------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int button = event.button();
		if (button == InputConstants.MOUSE_BUTTON_LEFT || button == InputConstants.MOUSE_BUTTON_RIGHT) {
			for (Hit hit : List.copyOf(this.hits)) {
				if (UiStyle.over((int)event.x(), (int)event.y(), hit.x(), hit.y(), hit.w(), hit.h())) {
					Runnable run = button == InputConstants.MOUSE_BUTTON_RIGHT ? hit.right() : hit.left();
					if (run != null) {
						run.run();
						Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
						return true;
					}
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (x < left() + PAD + LIST_W) {
			this.scroll -= (int)Math.signum(scrollY) * ENTRY_H;
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	// ---- drawing --------------------------------------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		this.hits.clear();
		LocalPlayer player = Minecraft.getInstance().player;
		int x = left(), y = top();
		UiStyle.window(graphics, x, y, W, H);
		UiStyle.line(graphics, this.font, this.title, x + 8, y + 8, W - 16, PowerScreen.COLOR_GOLD);
		UiStyle.rule(graphics, x + PAD, x + W - PAD, y + 20);
		if (player == null) {
			return;
		}
		List<Entry> entries = entries(player);
		Entry open = open(entries, player);
		// the list of pages
		int lx = x + PAD, ly = y + TOP, lh = H - TOP - PAD;
		UiStyle.recess(graphics, lx, ly, LIST_W, lh);
		int total = entries.size() * ENTRY_H;
		this.scroll = Mth.clamp(this.scroll, 0, Math.max(0, total - (lh - 4)));
		graphics.enableScissor(lx + 1, ly + 1, lx + LIST_W - 1, ly + lh - 1);
		int ey = ly + 2 - this.scroll;
		for (int i = 0; i < entries.size(); i++, ey += ENTRY_H) {
			Entry entry = entries.get(i);
			boolean picked = entry == open, hover = UiStyle.over(mouseX, mouseY, lx + 2, ey, LIST_W - 6, ENTRY_H - 1) && mouseY >= ly && mouseY < ly + lh;
			graphics.fill(lx + 2, ey, lx + LIST_W - 4, ey + ENTRY_H - 1, picked ? UiStyle.ROW_PICKED : hover ? UiStyle.ROW_HOVER : i % 2 == 0 ? UiStyle.ROW : UiStyle.ROW_ALT);
			graphics.item(entry.icon(), lx + 3, ey);
			UiStyle.line(graphics, this.font, entry.name(), lx + 22, ey + 5, LIST_W - 28,
				entry.locked() != null ? PowerScreen.COLOR_DIM : picked ? PowerScreen.COLOR_GOLD : PowerScreen.COLOR_TEXT);
			if (ey + ENTRY_H > ly && ey < ly + lh) {
				int top = Math.max(ey, ly), bottom = Math.min(ey + ENTRY_H - 1, ly + lh);
				this.hits.add(new Hit(lx + 2, top, LIST_W - 6, bottom - top, () -> {
					openKind = entry.kind();
					openKey = entry.key();
				}, null));
			}
		}
		graphics.disableScissor();
		UiStyle.scrollbar(graphics, lx + LIST_W - 3, ly + 2, lh - 4, lh - 4, total, this.scroll);
		// the page
		int px = lx + LIST_W + PAD, pw = x + W - PAD - px, py = ly;
		UiStyle.recess(graphics, px, py, pw, lh);
		px += 6;
		pw -= 12;
		py += 6;
		switch (open.kind()) {
			case FISTS, ZFIGHTER, TAIL, WEAPON -> string(graphics, player, open, px, py, pw, mouseX, mouseY);
			case FIGHTING -> fighting(graphics, player, px, py, pw, mouseX, mouseY);
			case BOXING -> boxing(graphics, player, px, py, pw, mouseX, mouseY);
			case STANCES -> stances(graphics, player, px, py, pw, mouseX, mouseY);
			case GUARDS -> guards(graphics, player, px, py, pw, mouseX, mouseY);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	/** One string's page: its four places, each a button stepping through what it can throw. */
	private void string(GuiGraphicsExtractor graphics, LocalPlayer player, Entry entry, int x, int y, int w, int mouseX, int mouseY) {
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.string_pick.title", entry.name()), x, y, w, PowerScreen.COLOR_GOLD);
		y += 14;
		if (entry.locked() != null) {
			UiStyle.wrapped(graphics, this.font, entry.locked(), x, y, w, 6, UiStyle.LINE, PowerScreen.COLOR_DIM, false);
			return;
		}
		// what each place can be: the attacks' ids in order, and how each is named
		List<Integer> pool = new ArrayList<>();
		List<Component> names = new ArrayList<>();
		Boxing.Style style = null;
		Component hint;
		switch (entry.kind()) {
			case FISTS -> {
				style = Boxing.Style.byId(entry.key().substring(entry.key().indexOf('/') + 1));
				if (style == null) {
					return;
				}
				for (Boxing.Punch punch : Boxing.pickable(player, style)) {
					pool.add(punch.ordinal());
					names.add(punchName(punch));
				}
				hint = Component.translatable("screen.jaymospowers.strings.hint.fists");
			}
			case ZFIGHTER -> {
				for (int move : ZFighterCombo.pickableMoves(player)) {
					pool.add(move);
					names.add(Component.translatable("screen.jaymospowers.strings.move." + move));
				}
				hint = Component.translatable("screen.jaymospowers.strings.hint.zfighter");
			}
			case TAIL -> hint = Component.translatable("screen.jaymospowers.strings.hint.tail");
			default -> {
				ItemStack sample = StringPicks.sample(player, entry.key());
				if (sample.isEmpty()) {
					sample = entry.icon();
				}
				List<String> attacks = BetterCombatClash.attacks(sample);
				for (int i = 0; i < attacks.size(); i++) {
					pool.add(i);
					names.add(attackName(attacks.get(i), i));
				}
				hint = Component.translatable("screen.jaymospowers.string_pick.hint");
			}
		}
		// (Andy's tail fighting picks, 2026-12-14) the tail moves a tailed fighter knows go in any of their strings too
		for (com.jaymospowers.combat.tail.TailMove move : com.jaymospowers.combat.tail.TailMoves.pickable(player)) {
			pool.add(move.pick());
			names.add(Component.translatable("screen.jaymospowers.strings.tail_move", Component.translatable("tail.jaymospowers.move." + move.key())));
		}
		if (pool.isEmpty()) {
			if (entry.kind() == Kind.TAIL) {
				UiStyle.wrapped(graphics, this.font, hint, x, y, w, 5, UiStyle.LINE, PowerScreen.COLOR_DIM, false);
			}
			return;
		}
		List<Integer> picks = StringPicks.picks(player, entry.key());
		for (int place = 0; place < StringPicks.BLOWS; place++) {
			int ry = y + place * ROW;
			// (the places are the movement keys that throw them, then the finisher: combat.strings.Steer)
			graphics.text(this.font, WithinEditorScreen.placeTitle(place), x, ry + 4, PowerScreen.COLOR_TEXT);
			int pick = picks.get(place), index = pool.indexOf(pick);
			Component label;
			if (index < 0 && com.jaymospowers.combat.strings.AbilityPlaces.isAbility(pick)) {
				// (abilities in strings) set at the Within's rack, named there
				label = Component.translatable("screen.jaymospowers.strings.ability_place");
			} else if (index < 0) {
				label = style != null ? Component.translatable("screen.jaymospowers.strings.default_as", punchName(style.own(place)))
					: Component.translatable("screen.jaymospowers.string_pick.default");
			} else {
				label = names.get(index);
			}
			// (the Within) shown only: strings are changed at the realm's weapon rack (core.within.WithinEditor)
			int bx = x + LABEL, bw = w - LABEL;
			graphics.fill(bx, ry, bx + bw, ry + BUTTON_H, UiStyle.ROW);
			UiStyle.lineCentred(graphics, this.font, label, bx + bw / 2, ry + (BUTTON_H - 8) / 2, bw - 6, UiStyle.TEXT);
		}
		int below = y + StringPicks.BLOWS * ROW;
		// (Hellish Quart picks) the manner the string is fought in, kept with it (combat.Manners)
		String mannerKind = entry.kind() == Kind.FISTS ? "fist" : entry.kind() == Kind.WEAPON ? mannerKind(player, entry) : null;
		if (mannerKind != null && Manners.open(player, mannerKind) && Manners.fitting(mannerKind).size() > 1) {
			List<Manners.Manner> manners = Manners.fitting(mannerKind);
			Manners.Manner now = Manners.chosen(player, mannerKind);
			int at = Math.max(0, manners.indexOf(now)), count = manners.size();
			graphics.text(this.font, Component.translatable("screen.jaymospowers.string_pick.manner"), x, below + 4, PowerScreen.COLOR_TEXT);
			int bx = x + LABEL, bw = w - LABEL;
			boolean over = UiStyle.over(mouseX, mouseY, bx, below, bw, BUTTON_H);
			UiStyle.button(graphics, this.font, bx, below, bw, BUTTON_H, now.displayName(), now == Manners.Manner.PLAIN ? UiStyle.ACCENT : UiStyle.GOOD, over, true);
			if (over) {
				UiStyle.tip(graphics, this.font, Component.translatable("manner.jaymospowers." + now.key() + ".tip"), mouseX, mouseY);
			}
			String chosenKind = mannerKind;
			this.hits.add(new Hit(bx, below, bw, BUTTON_H, () -> manner(player, chosenKind, manners.get((at + 1) % count)),
				() -> manner(player, chosenKind, manners.get(Math.floorMod(at - 1, count)))));
			below += ROW;
		}
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.strings.view_only"), x, below + 4, w, 5, UiStyle.LINE,
			PowerScreen.COLOR_DIM, false);
	}

	/** The kind a weapon string's manner is kept for ({@code Manners#kindKey}), from a weapon of its kind held this life. */
	private static @Nullable String mannerKind(LocalPlayer player, Entry entry) {
		ItemStack sample = StringPicks.sample(player, entry.key());
		String key = Manners.kindKey(sample.isEmpty() ? entry.icon() : sample);
		return key == null || key.equals("fist") ? null : key;
	}

	/** Fights the string kept as {@code kind} in {@code manner}: shown at once, the server's word follows. */
	private static void manner(LocalPlayer player, String kind, Manners.Manner manner) {
		if (!ClientPlayNetworking.canSend(Manners.Pick.TYPE)) {
			return;
		}
		ClientPlayNetworking.send(new Manners.Pick(kind, manner.ordinal()));
		java.util.Map<String, List<Integer>> all = new java.util.HashMap<>(player.getAttachedOrElse(StringPicks.PICKS, Map.of()));
		if (manner == Manners.Manner.PLAIN) {
			all.remove(Manners.KEY + kind);
		} else {
			all.put(Manners.KEY + kind, List.of(manner.ordinal()));
		}
		player.setAttached(StringPicks.PICKS, Map.copyOf(all));
	}

	/** A punch's name. */
	static Component punchName(Boxing.Punch punch) {
		return Component.translatable("screen.jaymospowers.strings.punch." + punch.name().toLowerCase(Locale.ROOT));
	}

	/** A Better Combat attack's name: its place and its animation as words ("bettercombat:one_handed_slash_horizontal_right" is "slash horizontal right"). */
	static Component attackName(String animation, int at) {
		String path = animation.substring(animation.indexOf(':') + 1);
		path = path.substring(path.lastIndexOf('/') + 1).replace("one_handed_", "").replace("two_handed_", "").replace("dual_handed_", "")
			.replace("_attack_", "_");
		String words = path.replace('_', ' ').trim();
		return Component.literal((at + 1) + ". " + (words.isEmpty() ? "?" : words.toLowerCase(Locale.ROOT)));
	}

	// ---- the fighting styles (Kingdoms) ---------------------------------------------------------------------------------

	@SuppressWarnings("unchecked")
	private static List<Object[]> kingdomsList(String method, Class<?>[] types, Object... args) {
		Object out = KingdomsCompat.call("forms.Styles", method, types, null, args);
		return out instanceof List<?> list ? (List<Object[]>)list : List.of();
	}

	/** The fighting styles {@code player} has learnt (keys). */
	static List<String> fightingLearnt(Player player) {
		if (!KINGDOMS) {
			return List.of();
		}
		Object out = KingdomsCompat.call("forms.Styles", "learned", new Class<?>[] {Player.class}, null, player);
		List<String> keys = new ArrayList<>();
		if (out instanceof List<?> list) {
			for (Object style : list) {
				if (style instanceof Enum<?> e) {
					keys.add(e.name());
				}
			}
		}
		return keys;
	}

	private void fighting(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int mouseX, int mouseY) {
		List<Object[]> families = kingdomsList("menuFamilies", new Class<?>[0]);
		if (families.isEmpty()) {
			return;
		}
		List<String> keys = new ArrayList<>();
		for (Object[] f : families) {
			keys.add((String)f[0]);
		}
		if (family == null || !keys.contains(family)) {
			Object held = KingdomsCompat.call("forms.Styles", "familyOf", new Class<?>[] {ItemStack.class}, null, player.getMainHandItem());
			family = held instanceof String key && keys.contains(key) ? key : keys.get(0);
		}
		int at = keys.indexOf(family);
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.strings.fighting"), x, y, w, PowerScreen.COLOR_GOLD);
		y += 13;
		// the kind of weapon: left click on, right click back
		Component with = Component.translatable("screen.jaymospowers.strings.with", (Component)families.get(at)[1]);
		UiStyle.button(graphics, this.font, x, y, w, BUTTON_H, with, UiStyle.ACCENT, UiStyle.over(mouseX, mouseY, x, y, w, BUTTON_H), true);
		this.hits.add(new Hit(x, y, w, BUTTON_H, () -> family = keys.get((at + 1) % keys.size()), () -> family = keys.get(Math.floorMod(at - 1, keys.size()))));
		y += BUTTON_H + 4;
		List<Object[]> rows = kingdomsList("menuRows", new Class<?>[] {Player.class, String.class}, player, family);
		boolean plain = rows.stream().noneMatch(r -> (Boolean)r[3]);
		String chosenFamily = family;
		Component plainLabel = Component.translatable("screen.jaymospowers.strings.plain");
		UiStyle.button(graphics, this.font, x, y, NAME_W, BUTTON_H, plainLabel, plain ? UiStyle.GOOD : UiStyle.ACCENT, UiStyle.over(mouseX, mouseY, x, y, NAME_W, BUTTON_H), true);
		this.hits.add(new Hit(x, y, NAME_W, BUTTON_H, () -> pickFighting(chosenFamily, ""), null));
		// the trades' heads, over their bars
		String[] heads = {"swing", "block", "speed", "regen"};
		for (int i = 0; i < heads.length; i++) {
			int bx = x + NAME_W + 6 + i * (TRADE_W + TRADE_GAP);
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.strings.trade." + heads[i]), bx, y + 4, TRADE_W, PowerScreen.COLOR_DIM);
			if (UiStyle.over(mouseX, mouseY, bx, y, TRADE_W, BUTTON_H)) {
				UiStyle.tip(graphics, this.font, Component.translatable("screen.jaymospowers.strings.trade." + heads[i] + ".tip"), mouseX, mouseY);
			}
		}
		y += BUTTON_H + 4;
		for (Object[] row : rows) {
			String key = (String)row[0];
			Component name = (Component)row[1];
			boolean learnt = (Boolean)row[2], chosen = (Boolean)row[3];
			Component how = (Component)row[4];
			float[] trades = (float[])row[5];
			boolean hover = UiStyle.over(mouseX, mouseY, x, y, NAME_W, BUTTON_H);
			UiStyle.button(graphics, this.font, x, y, NAME_W, BUTTON_H, name, chosen ? UiStyle.GOOD : UiStyle.ACCENT, hover && learnt, learnt);
			if (learnt) {
				this.hits.add(new Hit(x, y, NAME_W, BUTTON_H, () -> pickFighting(chosenFamily, chosen ? "" : key), null));
			}
			for (int i = 0; i < trades.length && i < 4; i++) {
				trade(graphics, x + NAME_W + 6 + i * (TRADE_W + TRADE_GAP), y + 6, trades[i]);
			}
			Component under = !learnt ? how : chosen ? Component.translatable("screen.jaymospowers.strings.fighting_in") : Component.translatable("screen.jaymospowers.strings.learnt");
			UiStyle.line(graphics, this.font, under, x + 2, y + BUTTON_H + 2, w - 4, chosen ? UiStyle.GOOD : PowerScreen.COLOR_DIM);
			if (!learnt && UiStyle.over(mouseX, mouseY, x, y + BUTTON_H, w, UiStyle.LINE + 2)) {
				UiStyle.tip(graphics, this.font, how, mouseX, mouseY);
			}
			y += STYLE_ROW;
		}
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.strings.hint.fighting"), x, y + 2, w, 3, UiStyle.LINE,
			PowerScreen.COLOR_DIM, false);
	}

	/** One trade's bar: from its middle, green to the right as far as it's better than plain, red to the left as far as it's worse. */
	private static void trade(GuiGraphicsExtractor graphics, int x, int y, float value) {
		int mid = x + TRADE_W / 2, reach = Math.round(Mth.clamp(Math.abs(value), 0.0F, 1.0F) * (TRADE_W / 2));
		graphics.fill(x, y, x + TRADE_W, y + 4, UiStyle.BAR_BACK);
		if (value > 0.0F) {
			graphics.fill(mid, y, mid + reach, y + 4, UiStyle.GOOD);
		} else if (value < 0.0F) {
			graphics.fill(mid - reach, y, mid, y + 4, UiStyle.BAD);
		}
		graphics.fill(mid, y - 1, mid + 1, y + 5, PowerScreen.COLOR_TEXT);
	}

	private static void pickFighting(String family, String style) {
		KingdomsCompat.call("client.forms.StylesClient", "pick", new Class<?>[] {String.class, String.class}, null, family, style);
	}

	// ---- the stances ------------------------------------------------------------------------------------------------------

	/** Each stance's row: its name and what it holds, then Save, Fight in it and Clear. */
	private void stances(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int mouseX, int mouseY) {
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.strings.stances"), x, y, w, PowerScreen.COLOR_GOLD);
		y += 14;
		int worn = StringStances.worn(player);
		int bw = (w - NAME_W - 8 - 2 * 4) / 3;
		for (int place = 0; place < StringStances.MAX; place++) {
			int at = place;
			boolean saved = StringStances.stance(player, place) != null, in = place == worn;
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.stance_wheel.slot", place + 1), x, y + 4, NAME_W,
				in ? UiStyle.GOOD : PowerScreen.COLOR_TEXT);
			String[] labels = {"save", in ? "worn" : "wear", "clear"};
			int[] actions = {StringStances.SAVE, StringStances.WEAR, StringStances.CLEAR};
			for (int b = 0; b < 3; b++) {
				int bx = x + NAME_W + 8 + b * (bw + 4), action = actions[b];
				boolean open = b == 0 || saved && !(b == 1 && in);
				UiStyle.button(graphics, this.font, bx, y, bw, BUTTON_H, Component.translatable("screen.jaymospowers.strings.stances." + labels[b]),
					b == 1 && in ? UiStyle.GOOD : UiStyle.ACCENT, open && UiStyle.over(mouseX, mouseY, bx, y, bw, BUTTON_H), open);
				if (open) {
					this.hits.add(new Hit(bx, y, bw, BUTTON_H, () -> {
						if (ClientPlayNetworking.canSend(StringStances.Use.TYPE)) {
							ClientPlayNetworking.send(new StringStances.Use(action, at));
						}
					}, null));
				}
			}
			Component under = saved ? Component.translatable("screen.jaymospowers.strings.stances.holds", StringStances.strings(player, place))
				: Component.translatable("screen.jaymospowers.strings.stances.empty");
			UiStyle.line(graphics, this.font, under, x + 2, y + BUTTON_H + 2, w - 4, in ? UiStyle.GOOD : PowerScreen.COLOR_DIM);
			y += STYLE_ROW;
		}
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.strings.hint.stances"), x, y + 2, w, 4, UiStyle.LINE,
			PowerScreen.COLOR_DIM, false);
	}

	// ---- the guards ---------------------------------------------------------------------------------------------------------

	/** Each kind of weapon's guards: its name (and Default, once changed), then a toggle for each of the five guards. */
	private void guards(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int mouseX, int mouseY) {
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.strings.guards"), x, y, w, PowerScreen.COLOR_GOLD);
		y += 14;
		GuardSets.Group inHand = GuardSets.of(player);
		int count = GuardSets.GUARDS.length, gap = 3, bw = (w - gap * (count - 1)) / count, resetW = 46;
		Component tip = null;
		for (GuardSets.Group group : GuardSets.Group.values()) {
			Component name = Component.translatable("screen.jaymospowers.strings.guards.group." + group.id);
			if (group == inHand) {
				name = Component.translatable("screen.jaymospowers.strings.guards.in_hand", name);
			}
			UiStyle.line(graphics, this.font, name, x, y + 2, w - resetW - 4, group == inHand ? UiStyle.GOOD : PowerScreen.COLOR_TEXT);
			int mask = GuardSets.mask(player, group);
			if (GuardSets.changed(player, group)) {
				int rx = x + w - resetW;
				UiStyle.button(graphics, this.font, rx, y - 2, resetW, BUTTON_H - 4, Component.translatable("screen.jaymospowers.strings.guards.reset"),
					UiStyle.ACCENT, UiStyle.over(mouseX, mouseY, rx, y - 2, resetW, BUTTON_H - 4), true);
				this.hits.add(new Hit(rx, y - 2, resetW, BUTTON_H - 4, () -> guardSet(player, group, group.defaultMask()), null));
			}
			y += 12;
			for (int i = 0; i < count; i++) {
				int guard = GuardSets.GUARDS[i], bit = GuardSets.bit(guard), bx = x + i * (bw + gap);
				boolean on = (mask & bit) != 0, last = on && mask == bit, hover = UiStyle.over(mouseX, mouseY, bx, y, bw, BUTTON_H);
				UiStyle.button(graphics, this.font, bx, y, bw, BUTTON_H, Component.translatable("screen.jaymospowers.strings.guards.guard." + guardKey(guard)),
					on ? UiStyle.GOOD : UiStyle.ACCENT, hover && !last, true);
				if (hover) {
					Component what = Component.translatable("screen.jaymospowers.strings.guards.tip." + guardKey(guard));
					tip = last ? Component.translatable("screen.jaymospowers.strings.guards.last", what) : what;
				}
				if (!last) {
					this.hits.add(new Hit(bx, y, bw, BUTTON_H, () -> guardSet(player, group, mask ^ bit), null));
				}
			}
			y += BUTTON_H + 8;
		}
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.strings.hint.guards"), x, y, w, 6, UiStyle.LINE,
			PowerScreen.COLOR_DIM, false);
		if (tip != null) {
			// (drawn last, over the buttons)
			UiStyle.tip(graphics, this.font, tip, mouseX, mouseY);
		}
	}

	/** A guard's name in the lang keys. */
	private static String guardKey(int guard) {
		return switch (guard) {
			case GuardStances.HIGH -> "high";
			case GuardStances.LOW -> "low";
			case GuardStances.HANGING -> "hanging";
			case GuardStances.LONG -> "long";
			default -> "middle";
		};
	}

	/** Sets {@code group}'s guards to {@code mask}: shown at once, the server's word follows. */
	private static void guardSet(LocalPlayer player, GuardSets.Group group, int mask) {
		if (mask == 0 || !ClientPlayNetworking.canSend(GuardSets.Edit.TYPE)) {
			return;
		}
		ClientPlayNetworking.send(new GuardSets.Edit(group.id, mask));
		GuardSets.edit(player, group, mask);
	}

	// ---- the boxing styles ----------------------------------------------------------------------------------------------

	private void boxing(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int mouseX, int mouseY) {
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.strings.boxing"), x, y, w, PowerScreen.COLOR_GOLD);
		y += 14;
		Boxing.Style now = Boxing.style(player);
		for (Boxing.Style style : Boxing.Style.values()) {
			int level = Boxing.level(player, style);
			// (in creative every style is open as if learnt, its level untouched)
			boolean learnt = Boxing.known(player, style), in = style == now;
			Component name = Component.translatable("boxing.jaymospowers.style." + style.id);
			boolean hover = UiStyle.over(mouseX, mouseY, x, y, NAME_W, BUTTON_H);
			UiStyle.button(graphics, this.font, x, y, NAME_W, BUTTON_H, name, in ? UiStyle.GOOD : UiStyle.ACCENT, hover && learnt, learnt);
			if (learnt) {
				int at = style.ordinal();
				this.hits.add(new Hit(x, y, NAME_W, BUTTON_H, () -> {
					if (ClientPlayNetworking.canSend(Boxing.UseStyle.TYPE)) {
						ClientPlayNetworking.send(new Boxing.UseStyle(in ? -1 : at));
					}
				}, null));
			}
			Component side = level > 0 ? Component.translatable("screen.jaymospowers.strings.level", level, Boxing.MAX_LEVEL)
				: learnt ? Component.translatable("screen.jaymospowers.strings.creative_open")
				: Component.translatable("screen.jaymospowers.strings.not_learnt");
			UiStyle.line(graphics, this.font, side, x + NAME_W + 8, y + 4, w - NAME_W - 8, learnt ? PowerScreen.COLOR_TEXT : PowerScreen.COLOR_DIM);
			Component under = in ? Component.translatable("screen.jaymospowers.strings.boxing_in")
				: Component.translatable("screen.jaymospowers.strings.style_string." + style.id);
			UiStyle.line(graphics, this.font, under, x + 2, y + BUTTON_H + 2, w - 4, in ? UiStyle.GOOD : PowerScreen.COLOR_DIM);
			y += STYLE_ROW;
		}
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.strings.hint.boxing"), x, y + 2, w, 6, UiStyle.LINE,
			PowerScreen.COLOR_DIM, false);
	}
}
