package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.UiStyle;
import com.jaymoskitchen.pw.combat.CombatMode;
import com.jaymoskitchen.pw.combat.GuardSets;
import com.jaymoskitchen.pw.combat.GuardStances;
import com.jaymoskitchen.pw.combat.Manners;
import com.jaymoskitchen.pw.combat.StringPicks;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The Strings screen (Andy's Vanilla+ Strings picks, 2026-12-11: Reason's Strings tab, opened from the ] wheel's Strings
 * slot). Down the left, a page for fists and for each kind of weapon ({@link StringPicks#KINDS}); a kind not held this
 * life is greyed and says to hold one. On a page, each blow of that kind's string is a button showing the swing it
 * throws, by name: left click steps on through the family's swings ({@link CombatMode.Family#moves}: its string's own,
 * its lunge, the greatsword's overhead slam) and back to "default", right click steps back. Every weapon of a kind shares
 * its string. The server keeps every pick; this shows them as it last said. No styles pages: Vanilla+ has none.
 * Last on the list, the Guards page ({@link GuardSets}, Andy 2026-12-21: "players can input their own stances from what we
 * have now"): which of the five guards each group of weapons steps through with F held and the wheel.
 */
public final class StringsScreen extends Screen {
	static final int W = 330, H = 200, PAD = 6, TOP = 24, LIST_W = 112, ENTRY_H = 18;
	/** A string's rows: the place's label, then its button. */
	static final int ROW = 20, LABEL = 70, BUTTON_H = 16;
	/** The Guards page's key, listed after the kinds. */
	private static final String GUARDS = "guards";

	/** A button drawn and clicked this frame: where, and what a left (or right) click does. */
	private record Hit(int x, int y, int w, int h, Runnable left, @Nullable Runnable right) {
	}

	/** The page open (by kind, kept between openings). */
	private static @Nullable String openKind;
	private int scroll;
	private final List<Hit> hits = new ArrayList<>();

	private StringsScreen() {
		super(Component.translatable("screen.jaymoskitchen.strings.title"));
	}

	/** Opens it on the string of what's in hand, or says why not. */
	public static void open(LocalPlayer player) {
		if (!StringPicks.canPick(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.strings.locked"));
			return;
		}
		openKind = StringPicks.kind(player);
		Minecraft.getInstance().gui.setScreen(new StringsScreen());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return Math.max(2, (this.height - H) / 2);
	}

	/** A kind's name on the list ("Fists", "Axes"). */
	static Component kindName(String kind) {
		if (kind.equals(GUARDS)) {
			return Component.translatable("screen.jaymoskitchen.strings.guards");
		}
		return Component.translatable("screen.jaymoskitchen.strings.kind." + kind);
	}

	/** A swing's name, by its clip ("Overhead chop"). */
	static Component moveName(CombatMode.Family family, int move) {
		return Component.translatable("move.jaymoskitchen." + family.clip(move));
	}

	// ---- input ----------------------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int button = event.button();
		if (button == InputConstants.MOUSE_BUTTON_LEFT || button == InputConstants.MOUSE_BUTTON_RIGHT) {
			for (Hit hit : List.copyOf(this.hits)) {
				if (UiStyle.over((int) event.x(), (int) event.y(), hit.x(), hit.y(), hit.w(), hit.h())) {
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
			this.scroll -= (int) Math.signum(scrollY) * ENTRY_H;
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
		UiStyle.line(graphics, this.font, this.title, x + 8, y + 8, W - 16, UiStyle.ACCENT);
		UiStyle.rule(graphics, x + PAD, x + W - PAD, y + 20);
		if (player == null) {
			return;
		}
		List<String> kinds = new ArrayList<>(StringPicks.KINDS);
		kinds.add(GUARDS);
		if (openKind == null || !kinds.contains(openKind)) {
			openKind = StringPicks.FISTS;
		}
		// the list of pages
		int lx = x + PAD, ly = y + TOP, lh = H - TOP - PAD;
		UiStyle.recess(graphics, lx, ly, LIST_W, lh);
		int total = kinds.size() * ENTRY_H;
		this.scroll = Mth.clamp(this.scroll, 0, Math.max(0, total - (lh - 4)));
		graphics.enableScissor(lx + 1, ly + 1, lx + LIST_W - 1, ly + lh - 1);
		int ey = ly + 2 - this.scroll;
		for (int i = 0; i < kinds.size(); i++, ey += ENTRY_H) {
			String kind = kinds.get(i);
			boolean picked = kind.equals(openKind), guards = kind.equals(GUARDS), open = guards || StringPicks.open(player, kind);
			boolean hover = UiStyle.over(mouseX, mouseY, lx + 2, ey, LIST_W - 6, ENTRY_H - 1) && mouseY >= ly && mouseY < ly + lh;
			graphics.fill(lx + 2, ey, lx + LIST_W - 4, ey + ENTRY_H - 1, picked ? UiStyle.ROW_PICKED : hover ? UiStyle.ROW_HOVER : i % 2 == 0 ? UiStyle.ROW : UiStyle.ROW_ALT);
			graphics.item(guards ? new ItemStack(Items.SHIELD) : StringPicks.sample(player, kind), lx + 3, ey);
			UiStyle.line(graphics, this.font, kindName(kind), lx + 22, ey + 5, LIST_W - 28, !open ? UiStyle.HINT : picked ? UiStyle.ACCENT : UiStyle.TEXT);
			if (ey + ENTRY_H > ly && ey < ly + lh) {
				int top = Math.max(ey, ly), bottom = Math.min(ey + ENTRY_H - 1, ly + lh);
				this.hits.add(new Hit(lx + 2, top, LIST_W - 6, bottom - top, () -> openKind = kind, null));
			}
		}
		graphics.disableScissor();
		UiStyle.scrollbar(graphics, lx + LIST_W - 3, ly + 2, lh - 4, lh - 4, total, this.scroll);
		// the page
		int px = lx + LIST_W + PAD, pw = x + W - PAD - px;
		UiStyle.recess(graphics, px, ly, pw, lh);
		if (openKind.equals(GUARDS)) {
			guards(graphics, player, px + 6, ly + 6, pw - 12, mouseX, mouseY);
		} else {
			string(graphics, player, openKind, px + 6, ly + 6, pw - 12, mouseX, mouseY);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	/** One string's page: its places, each a button stepping through what its family can throw. */
	private void string(GuiGraphicsExtractor graphics, LocalPlayer player, String kind, int x, int y, int w, int mouseX, int mouseY) {
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymoskitchen.strings.page", kindName(kind)), x, y, w, UiStyle.ACCENT);
		y += 14;
		if (!StringPicks.open(player, kind)) {
			UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymoskitchen.strings.locked"), x, y, w, 6, UiStyle.LINE, UiStyle.DIM, false);
			return;
		}
		CombatMode.Family family = StringPicks.family(kind);
		// (its family's own swings, then the extra ones that fit the kind: StringMoves)
		List<Integer> options = StringPicks.options(kind);
		List<Integer> picks = StringPicks.picks(player, kind);
		for (int place = 0; place < family.blows(); place++) {
			int at = place, ry = y + place * ROW;
			String key = place == family.blows() - 1 ? "screen.jaymoskitchen.strings.finisher" : "screen.jaymoskitchen.strings.blow";
			graphics.text(this.font, Component.translatable(key, place + 1), x, ry + 4, UiStyle.TEXT, false);
			int pick = picks.get(place);
			boolean set = options.contains(pick);
			Component label = set ? moveName(family, pick) : Component.translatable("screen.jaymoskitchen.strings.default_as", moveName(family, place));
			int bx = x + LABEL, bw = w - LABEL;
			UiStyle.button(graphics, this.font, bx, ry, bw, BUTTON_H, label, UiStyle.ACCENT, UiStyle.over(mouseX, mouseY, bx, ry, bw, BUTTON_H), true);
			// left click steps on through the options (past the last, back to default), right click back
			int now = set ? options.indexOf(pick) : -1, count = options.size();
			this.hits.add(new Hit(bx, ry, bw, BUTTON_H, () -> step(player, kind, at, now + 1 >= count ? StringPicks.DEFAULT : options.get(now + 1)),
				() -> step(player, kind, at, now == -1 ? options.get(count - 1) : now == 0 ? StringPicks.DEFAULT : options.get(now - 1))));
		}
		int below = y + family.blows() * ROW;
		// (Hellish Quart picks) the manner the string is fought in, kept with it (Manners)
		List<Manners.Manner> manners = Manners.fitting(kind);
		if (Manners.open(player, kind) && manners.size() > 1) {
			Manners.Manner chosen = Manners.chosen(player, kind);
			int at = Math.max(0, manners.indexOf(chosen)), count = manners.size();
			graphics.text(this.font, Component.translatable("screen.jaymoskitchen.strings.manner"), x, below + 4, UiStyle.TEXT, false);
			int bx = x + LABEL, bw = w - LABEL;
			boolean over = UiStyle.over(mouseX, mouseY, bx, below, bw, BUTTON_H);
			UiStyle.button(graphics, this.font, bx, below, bw, BUTTON_H, chosen.displayName(), UiStyle.ACCENT, over, true);
			if (over) {
				UiStyle.tip(graphics, this.font, Component.translatable("manner.jaymoskitchen." + chosen.key() + ".tip"), mouseX, mouseY);
			}
			this.hits.add(new Hit(bx, below, bw, BUTTON_H, () -> manner(player, kind, manners.get((at + 1) % count)),
				() -> manner(player, kind, manners.get(Math.floorMod(at - 1, count)))));
			below += ROW;
		}
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymoskitchen.strings.hint"), x, below + 4, w, 5,
			UiStyle.LINE, UiStyle.DIM, false);
	}

	/** Each group of weapons' guards: its name (and Default, once changed), then a toggle for each of the five guards. */
	private void guards(GuiGraphicsExtractor graphics, LocalPlayer player, int x, int y, int w, int mouseX, int mouseY) {
		UiStyle.line(graphics, this.font, kindName(GUARDS), x, y, w, UiStyle.ACCENT);
		y += 14;
		GuardSets.Group inHand = GuardSets.of(player);
		int count = GuardSets.GUARDS.length, gap = 2, resetW = 44;
		// (each button as wide as its own name wants, the room left over shared out: five even ones cut "Hanging" short)
		Component[] names = new Component[count];
		int room = w - gap * (count - 1);
		for (int i = 0; i < count; i++) {
			names[i] = Component.translatable("screen.jaymoskitchen.strings.guards.guard." + guardKey(GuardSets.GUARDS[i]));
			room -= this.font.width(names[i]);
		}
		int spare = room / count;
		Component tip = null;
		for (GuardSets.Group group : GuardSets.Group.values()) {
			Component name = Component.translatable("screen.jaymoskitchen.strings.guards.group." + group.id);
			if (group == inHand) {
				name = Component.translatable("screen.jaymoskitchen.strings.guards.in_hand", name);
			}
			boolean changed = GuardSets.changed(player, group);
			UiStyle.line(graphics, this.font, name, x, y + 2, changed ? w - resetW - 4 : w, group == inHand ? UiStyle.GOOD : UiStyle.TEXT);
			int mask = GuardSets.mask(player, group);
			if (changed) {
				int rx = x + w - resetW;
				UiStyle.button(graphics, this.font, rx, y - 2, resetW, BUTTON_H - 4, Component.translatable("screen.jaymoskitchen.strings.guards.reset"),
					UiStyle.ACCENT, UiStyle.over(mouseX, mouseY, rx, y - 2, resetW, BUTTON_H - 4), true);
				this.hits.add(new Hit(rx, y - 2, resetW, BUTTON_H - 4, () -> guardSet(player, group, group.defaultMask()), null));
			}
			y += 12;
			for (int i = 0, bx = x; i < count; i++) {
				int guard = GuardSets.GUARDS[i], bit = GuardSets.bit(guard), bw = this.font.width(names[i]) + spare;
				boolean on = (mask & bit) != 0, last = on && mask == bit, hover = UiStyle.over(mouseX, mouseY, bx, y, bw, BUTTON_H);
				UiStyle.button(graphics, this.font, bx, y, bw, BUTTON_H, names[i],
					on ? UiStyle.GOOD : UiStyle.ACCENT, hover && !last, true);
				if (hover) {
					Component what = Component.translatable("screen.jaymoskitchen.strings.guards.tip." + guardKey(guard));
					tip = last ? Component.translatable("screen.jaymoskitchen.strings.guards.last", what) : what;
				}
				if (!last) {
					this.hits.add(new Hit(bx, y, bw, BUTTON_H, () -> guardSet(player, group, mask ^ bit), null));
				}
				bx += bw + gap;
			}
			y += BUTTON_H + 6;
		}
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymoskitchen.strings.guards.hint"), x, y, w, 5, UiStyle.LINE,
			UiStyle.DIM, false);
		if (tip != null) {
			// (drawn last, over the buttons)
			UiStyle.tip(graphics, this.font, tip, mouseX, mouseY);
		}
	}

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

	/** Fights {@code kind}'s string in {@code manner}: shown at once, the server's word follows. */
	private static void manner(LocalPlayer player, String kind, Manners.Manner manner) {
		if (!ClientPlayNetworking.canSend(Manners.Pick.TYPE)) {
			return;
		}
		ClientPlayNetworking.send(new Manners.Pick(kind, manner.ordinal()));
		Map<String, List<Integer>> all = new HashMap<>(player.getAttachedOrElse(StringPicks.PICKS, Map.of()));
		if (manner == Manners.Manner.PLAIN) {
			all.remove(Manners.KEY + kind);
		} else {
			all.put(Manners.KEY + kind, List.of(manner.ordinal()));
		}
		player.setAttached(StringPicks.PICKS, Map.copyOf(all));
	}

	/** Puts {@code attack} at {@code place} of {@code kind}'s string: shown at once, the server's word follows. */
	private static void step(LocalPlayer player, String kind, int place, int attack) {
		if (!ClientPlayNetworking.canSend(StringPicks.Pick.TYPE)) {
			return;
		}
		ClientPlayNetworking.send(new StringPicks.Pick(kind, place, attack));
		// (shown now, as the server will have it: the synced copy comes a moment later and says the same)
		Map<String, List<Integer>> all = new HashMap<>(player.getAttachedOrElse(StringPicks.PICKS, Map.of()));
		List<Integer> mine = new ArrayList<>(StringPicks.picks(player, kind));
		mine.set(place, attack);
		all.put(kind, List.copyOf(mine));
		player.setAttached(StringPicks.PICKS, Map.copyOf(all));
	}
}
