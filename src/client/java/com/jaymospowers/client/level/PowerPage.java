package com.jaymospowers.client.level;

import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.client.KeyGuide;
import com.jaymospowers.client.PowerControls;
import com.jaymospowers.client.PowerScreen;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.costume.CostumeScreen;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Training;
import com.jaymospowers.net.PowerPayloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * Your power's tab of the leveling window ({@link LevelScreen}), after Andy's picks (2026-12-26): a small hub map, your
 * power in the middle, a hub for each key it has round that (R, G, V, B, Z, X, C) and that key's moves fanned out round
 * its hub. What you don't have yet is a question mark; only what comes next shows itself. When your mastery is full and the next
 * ability is yours to choose ({@link Mastery#choosing}), all that you may take show, and the one you pick here opens.
 *
 * <p>The keys, names and words are the power guide's ({@link KeyGuide}), the moves the controls readout's
 * ({@link PowerControls#moves}), so the map says what they say, rebound keys and your fate included.
 */
final class PowerPage {
	/** The keys in the order their hubs go round. */
	private static final List<String> SLOTS = List.of("ability_1", "ability_2", "ability_3", "ability_4", "mode", "special", "ultimate");
	private static final int HIDDEN_EDGE = 0xFF5E5E6A, TILE = 0xFF1A1A20;
	/** The rank marks under the map: how far apart, and half their size. */
	private static final int RANK_STEP = 13, RANK_HALF = 5;

	/** {@code KNOWN} yours; {@code NEXT} what comes next by itself; {@code CHOICE} one you may choose now; {@code HIDDEN} neither. */
	private enum State {
		KNOWN, NEXT, CHOICE, HIDDEN
	}

	/** One key: its line in the guide, its moves ({keys, name}), and (a starter) the ability it grows into. */
	private record Hub(String slot, KeyGuide.Line line, State state, List<String[]> moves, KeyGuide.@Nullable Line grows) {
		String name() {
			return this.state == State.HIDDEN ? "?" : this.line.name() != null ? this.line.name().getString() : this.line.text().getString();
		}
	}

	private static List<Hub> hubs = List.of();
	private static int builtTick = -1;
	private static @Nullable Power builtFor;
	private static @Nullable HubLayout layout;
	private static int[] laidFor = {};
	/** What's picked: a key's slot ("": the power itself), and which of its moves (-1: the key). */
	private static String picked = "";
	private static int pickedMove = -1;
	/** How far a map bigger than its room has been dragged, and whether it's being dragged. */
	private static int panX, panY;
	private static boolean dragging;
	/** Where the Learn button was last drawn ({x, y, w, h}), or null. */
	private static int @Nullable [] learnAt;

	private PowerPage() {
	}

	static void register() {
		LevelPages.register(LevelPages.POWER, 0, PowerScreen::menuIcon,
			() -> power() == null ? Component.translatable("screen.jaymospowers.level.power") : power().name(),
			() -> power() == null ? 0x8A8A98 : power().color(), () -> power() != null,
			() -> PowerScreen.dormant(Minecraft.getInstance().player), PowerPage::map, PowerPage::details, PowerPage::foot, PowerPage::mouse,
			(at, by) -> false, PowerPage::learn, () -> Component.translatable("screen.jaymospowers.level.customize"),
			() -> Minecraft.getInstance().gui.setScreen(CostumeScreen.plan(Minecraft.getInstance().gui.screen())));
	}

	private static @Nullable LocalPlayer player() {
		return Minecraft.getInstance().player;
	}

	private static @Nullable Power power() {
		LocalPlayer player = player();
		return player == null ? null : Powers.of(player);
	}

	// ---- what's on the map --------------------------------------------------------------------------------------------

	/** The keys as they stand, worked out once a tick. */
	private static List<Hub> hubs(LocalPlayer player, Power power) {
		if (builtTick != player.tickCount || builtFor != power) {
			if (builtFor != power) {
				pick("", -1);
				panX = panY = 0;
			}
			builtTick = player.tickCount;
			builtFor = power;
			hubs = build(player, power);
		}
		return hubs;
	}

	private static List<Hub> build(LocalPlayer player, Power power) {
		// (what each key will be once it's open)
		Map<String, KeyGuide.Line> open = new HashMap<>();
		for (KeyGuide.Line line : KeyGuide.lines(power, null, Fate.state(player))) {
			open.putIfAbsent(line.slot(), line);
		}
		PowerKey[] order = Mastery.order(player);
		int unlocked = Mastery.unlocked(player);
		boolean growing = !player.isCreative() && unlocked < Mastery.ALL, choosing = growing && Mastery.choosing(player);
		String next = growing && !Mastery.nextIsChosen(player) && unlocked < order.length ? order[unlocked].id() : "";
		Map<String, Hub> bySlot = new HashMap<>();
		List<Hub> out = new ArrayList<>();
		for (KeyGuide.Line line : KeyGuide.lines(power, player)) {
			String slot = line.slot();
			boolean starter = line.lang().endsWith(".key.starter");
			if (starter && !SLOTS.contains(slot)) {
				// (a starter that's always on has no key)
				out.add(new Hub("starter", line, State.KNOWN, moves(line), open.get(next)));
				continue;
			}
			if (!SLOTS.contains(slot) || bySlot.containsKey(slot)) {
				continue;
			}
			KeyGuide.Line full = open.get(slot);
			if (starter) {
				bySlot.put(slot, new Hub(slot, line, State.KNOWN, moves(line), slot.equals(next) ? full : null));
				continue;
			}
			boolean missing = line.locked() || growing && slot.startsWith("ability_") && !known(player, slot);
			State state = !missing ? State.KNOWN : full == null ? State.HIDDEN : slot.equals(next) ? State.NEXT
				: choosing && slot.startsWith("ability_") ? State.CHOICE : line.locked() ? State.HIDDEN : State.KNOWN;
			KeyGuide.Line shown = state == State.NEXT || state == State.CHOICE ? full : line;
			bySlot.put(slot, new Hub(slot, shown, state, state == State.HIDDEN ? List.of() : moves(shown), null));
		}
		for (String slot : SLOTS) {
			if (bySlot.containsKey(slot)) {
				out.add(bySlot.get(slot));
			}
		}
		return out;
	}

	private static boolean known(LocalPlayer player, String slot) {
		for (PowerKey key : PowerKey.values()) {
			if (key.id().equals(slot)) {
				return Mastery.isUnlocked(player, key);
			}
		}
		return true;
	}

	/** A key's moves; a key that does one thing is its own only move, so it has none round it. */
	private static List<String[]> moves(KeyGuide.Line line) {
		List<String[]> moves = PowerControls.moves(line);
		return moves.size() < 2 ? List.of() : moves;
	}

	private static HubLayout layout(List<Hub> hubs, int w, int h) {
		int[] wanted = new int[hubs.size() + 2];
		wanted[0] = w;
		wanted[1] = h;
		int[] counts = new int[hubs.size()];
		for (int i = 0; i < counts.length; i++) {
			wanted[i + 2] = counts[i] = hubs.get(i).moves().size();
		}
		if (layout == null || !java.util.Arrays.equals(wanted, laidFor)) {
			layout = new HubLayout(w, h, counts);
			laidFor = wanted;
		}
		return layout;
	}

	private static void pick(String slot, int move) {
		picked = slot;
		pickedMove = move;
	}

	private static @Nullable Hub pickedHub(List<Hub> hubs) {
		for (Hub hub : hubs) {
			if (hub.slot().equals(picked)) {
				return hub;
			}
		}
		return null;
	}

	/** The map's top left on screen, with the drag kept inside its edges. */
	private static int[] origin(HubLayout map, int[] at) {
		int w = at[2] - at[0], h = at[3] - at[1];
		int overX = Math.max(0, map.width - w) / 2, overY = Math.max(0, map.height - h) / 2;
		panX = Mth.clamp(panX, -overX, overX);
		panY = Mth.clamp(panY, -overY, overY);
		return new int[] {at[0] - overX + panX, at[1] - overY + panY};
	}

	private static boolean near(int mouseX, int mouseY, int x, int y, int half) {
		return Math.abs(mouseX - x) <= half && Math.abs(mouseY - y) <= half;
	}

	/** What's under the mouse: {hub, move} (move -1: the hub itself), {-1, -1} the middle, or null. */
	private static int @Nullable [] under(List<Hub> hubs, HubLayout map, int[] o, int[] at, int mouseX, int mouseY) {
		if (mouseX < at[0] || mouseX >= at[2] || mouseY < at[1] || mouseY >= at[3]) {
			return null;
		}
		if (near(mouseX, mouseY, o[0] + map.rootX, o[1] + map.rootY, HubLayout.ROOT)) {
			return new int[] {-1, -1};
		}
		for (int i = 0; i < hubs.size(); i++) {
			if (near(mouseX, mouseY, o[0] + map.hubs[i][0], o[1] + map.hubs[i][1], HubLayout.HUB)) {
				return new int[] {i, -1};
			}
			for (int k = 0; k < map.moves[i].length; k++) {
				if (near(mouseX, mouseY, o[0] + map.moves[i][k][0], o[1] + map.moves[i][k][1], HubLayout.MOVE)) {
					return new int[] {i, k};
				}
			}
		}
		return null;
	}

	// ---- input --------------------------------------------------------------------------------------------------------

	private static boolean mouse(int[] e) {
		LocalPlayer player = player();
		Power power = power();
		if (player == null || power == null) {
			return false;
		}
		if (e[7] == LevelPages.RELEASE) {
			dragging = false;
			return false;
		}
		if (e[7] == LevelPages.DRAG) {
			if (dragging) {
				panX += e[8];
				panY += e[9];
			}
			return dragging;
		}
		if (learnAt != null && UiStyle.over(e[4], e[5], learnAt[0], learnAt[1], learnAt[2], learnAt[3])) {
			learn();
			return true;
		}
		List<Hub> hubs = hubs(player, power);
		int[] at = {e[0], e[1], e[2], e[3]};
		HubLayout map = layout(hubs, e[2] - e[0], e[3] - e[1]);
		int[] hit = under(hubs, map, origin(map, at), at, e[4], e[5]);
		if (hit == null) {
			dragging = e[4] >= e[0] && e[4] < e[2] && e[5] >= e[1] && e[5] < e[3];
			return dragging;
		}
		pick(hit[0] < 0 ? "" : hubs.get(hit[0]).slot(), hit[1]);
		LevelScreen.sound(1.1F);
		return true;
	}

	/** Learns the picked ability, if it's one to choose now (its button, or Enter). */
	private static void learn() {
		LocalPlayer player = player();
		Power power = power();
		Hub hub = player == null || power == null ? null : pickedHub(hubs(player, power));
		if (hub != null && hub.state() == State.CHOICE) {
			ClientPlayNetworking.send(new PowerPayloads.LearnAbility(hub.slot()));
			LevelScreen.sound(1.4F);
		}
	}

	// ---- drawing ------------------------------------------------------------------------------------------------------

	private static void map(GuiGraphicsExtractor graphics, int[] at) {
		LocalPlayer player = player();
		Power power = power();
		if (player == null || power == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		List<Hub> hubs = hubs(player, power);
		HubLayout map = layout(hubs, at[2] - at[0], at[3] - at[1]);
		int[] o = origin(map, at);
		int[] hit = under(hubs, map, o, at, at[4], at[5]);
		int colour = 0xFF000000 | power.color(), dim = UiStyle.mix(colour, 0xFF000000, 0.45F);
		float beat = 0.5F + 0.5F * Mth.sin((Util.getMillis() % 100000L) / 260.0F);
		int calling = UiStyle.mix(UiStyle.GOLD, 0xFFFFFFFF, beat * 0.6F);
		int rx = o[0] + map.rootX, ry = o[1] + map.rootY;
		graphics.enableScissor(at[0], at[1], at[2], at[3]);
		for (int i = 0; i < hubs.size(); i++) {
			State state = hubs.get(i).state();
			int hx = o[0] + map.hubs[i][0], hy = o[1] + map.hubs[i][1];
			int edge = state == State.KNOWN ? colour : state == State.CHOICE ? calling : HIDDEN_EDGE;
			link(graphics, rx, ry, hx, hy, edge);
			for (int[] move : map.moves[i]) {
				link(graphics, hx, hy, o[0] + move[0], o[1] + move[1], state == State.KNOWN ? dim : HIDDEN_EDGE);
			}
		}
		tile(graphics, rx, ry, HubLayout.ROOT, colour, picked.isEmpty(), hit != null && hit[0] < 0);
		graphics.item(power.icon(), rx - 8, ry - 8);
		for (int i = 0; i < hubs.size(); i++) {
			Hub hub = hubs.get(i);
			State state = hub.state();
			boolean mine = hub.slot().equals(picked);
			int hx = o[0] + map.hubs[i][0], hy = o[1] + map.hubs[i][1];
			int edge = state == State.KNOWN ? colour : state == State.CHOICE ? calling : state == State.NEXT ? UiStyle.GOLD : HIDDEN_EDGE;
			for (int k = 0; k < map.moves[i].length; k++) {
				int mx = o[0] + map.moves[i][k][0], my = o[1] + map.moves[i][k][1];
				tile(graphics, mx, my, HubLayout.MOVE, state == State.KNOWN ? dim : HIDDEN_EDGE, mine && pickedMove == k, hit != null && hit[0] == i && hit[1] == k);
				graphics.item(MoveIcons.of(hub.moves().get(k)[1]), mx - 8, my - 8);
				veil(graphics, mx, my, state);
			}
			boolean over = hit != null && hit[0] == i && hit[1] < 0;
			tile(graphics, hx, hy, HubLayout.HUB, edge, mine && pickedMove < 0, over);
			if (state == State.HIDDEN) {
				graphics.centeredText(font, "?", hx, hy - 4, UiStyle.HINT);
			} else {
				graphics.item(MoveIcons.of(hub.name()), hx - 8, hy - 8);
				veil(graphics, hx, hy, state);
			}
			// its key, in the corner where a stack's count would be
			String key = UiStyle.cut(font, hub.line().key().getString(), 24);
			if (!hub.slot().equals("starter")) {
				graphics.text(font, key, hx + HubLayout.HUB - font.width(key), hy + HubLayout.HUB - 8, state == State.HIDDEN ? UiStyle.HINT : UiStyle.TEXT, true);
			}
			int ny = hy + HubLayout.HUB + 2, wide = HubLayout.NAME * 2;
			int ink = state == State.KNOWN ? UiStyle.TEXT : state == State.HIDDEN ? UiStyle.HINT : UiStyle.GOLD;
			if (state != State.HIDDEN) {
				if (over || mine) {
					UiStyle.lineCentred(graphics, font, Component.literal(hub.name()), hx, ny, wide, ink);
				} else {
					graphics.centeredText(font, UiStyle.cut(font, hub.name(), wide), hx, ny, ink);
				}
			}
		}
		graphics.disableScissor();
		if (hit != null && hit[0] >= 0) {
			Hub hub = hubs.get(hit[0]);
			if (hub.state() == State.HIDDEN) {
				UiStyle.hoverLocked(graphics, font, Component.literal("?"), null, why(player, hub), at[4], at[5]);
			} else if (hit[1] >= 0) {
				String[] move = hub.moves().get(hit[1]);
				UiStyle.hover(graphics, font, Component.literal(move[1]), Component.literal(move[0]), at[4], at[5]);
			} else {
				UiStyle.tip(graphics, font, Component.literal(hub.name()), at[4], at[5]);
			}
		}
	}

	/** A thin straight line from one tile's middle to another's. */
	private static void link(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int colour) {
		float dx = x1 - x0, dy = y1 - y0;
		graphics.pose().pushMatrix();
		graphics.pose().translate(x0, y0);
		graphics.pose().rotate((float)Math.atan2(dy, dx));
		graphics.fill(0, 0, Math.round((float)Math.sqrt(dx * dx + dy * dy)), 1, colour);
		graphics.pose().popMatrix();
	}

	private static void tile(GuiGraphicsExtractor graphics, int x, int y, int half, int edge, boolean picked, boolean over) {
		if (picked || over) {
			graphics.fill(x - half - 1, y - half - 1, x + half + 1, y + half + 1, picked ? 0xFFFFFFFF : 0x90FFFFFF);
		}
		graphics.fill(x - half, y - half, x + half, y + half, edge);
		graphics.fill(x - half + 1, y - half + 1, x + half - 1, y + half - 1, TILE);
	}

	/** Darkens an icon that isn't yours yet. */
	private static void veil(GuiGraphicsExtractor graphics, int x, int y, State state) {
		if (state == State.NEXT || state == State.CHOICE) {
			graphics.fill(x - 8, y - 8, x + 8, y + 8, state == State.CHOICE ? 0x50101014 : 0x98101014);
		}
	}

	/** Why a key is still a question mark. */
	private static Component why(LocalPlayer player, Hub hub) {
		if (!hub.slot().startsWith("ability_")) {
			return Component.translatable("message.jaymospowers.locked");
		}
		return Component.translatable(Mastery.nextIsChosen(player) ? "screen.jaymospowers.level.hidden_choice" : "screen.jaymospowers.level.hidden");
	}

	private static void details(GuiGraphicsExtractor graphics, int[] at) {
		learnAt = null;
		LocalPlayer player = player();
		Power power = power();
		if (player == null || power == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int x = at[0] + 1, y = at[1], w = at[2] - at[0] - 6, bottom = at[3];
		int colour = 0xFF000000 | power.color();
		Hub hub = pickedHub(hubs(player, power));
		if (hub == null) {
			UiStyle.line(graphics, font, power.name(), x, y, w, colour);
			text(graphics, font, power.description(), x, y + 11, w, bottom);
			return;
		}
		if (hub.state() == State.HIDDEN) {
			UiStyle.line(graphics, font, Component.literal("[" + hub.line().key().getString() + "] ?"), x, y, w, UiStyle.DIM);
			text(graphics, font, why(player, hub), x, y + 11, w, bottom);
			return;
		}
		String[] move = pickedMove >= 0 && pickedMove < hub.moves().size() ? hub.moves().get(pickedMove) : null;
		UiStyle.line(graphics, font, Component.literal(move == null ? hub.name() : move[1]), x, y, w, hub.state() == State.KNOWN ? colour : UiStyle.GOLD);
		UiStyle.line(graphics, font, move == null ? hub.line().key() : Component.literal(move[0]), x, y + 10, w, UiStyle.HINT);
		y += 21;
		if (hub.state() == State.CHOICE) {
			int by = bottom - UiStyle.BUTTON_H;
			learnAt = new int[] {at[0], by, at[2] - at[0], UiStyle.BUTTON_H};
			UiStyle.button(graphics, font, learnAt[0], learnAt[1], learnAt[2], learnAt[3], Component.translatable("screen.jaymospowers.level.learn"),
				UiStyle.GOLD, UiStyle.over(at[4], at[5], learnAt[0], learnAt[1], learnAt[2], learnAt[3]), true);
			bottom = by - 3;
		}
		Component note = null;
		int at4 = Mastery.UNLOCK_AT[Math.min(Mastery.ALL, Mastery.unlocked(player) + 1)];
		if (hub.grows() != null) {
			Component into = hub.grows().name() != null ? hub.grows().name() : hub.grows().key();
			note = Component.translatable("screen.jaymospowers.level.grows", into, Mastery.points(player), at4);
		} else if (hub.state() == State.NEXT) {
			note = Component.translatable("screen.jaymospowers.level.next", Mastery.points(player), at4);
		}
		if (note != null && bottom - y >= 40) {
			UiStyle.wrapped(graphics, font, note, x, bottom - 19, w, 2, 10, UiStyle.GOLD, true);
			bottom -= 22;
		}
		text(graphics, font, hub.line().text(), x, y, w, bottom);
	}

	private static void text(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int w, int bottom) {
		int lines = (bottom - y) / 10;
		if (lines > 0) {
			UiStyle.wrapped(graphics, font, text, x, y, w, lines, 10, UiStyle.DIM, true);
		}
	}

	private static void foot(GuiGraphicsExtractor graphics, int[] at) {
		LocalPlayer player = player();
		Power power = power();
		if (player == null || power == null) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		int colour = 0xFF000000 | power.color(), x = at[0], y = at[1];
		int marks = at[2] - Training.RANKS * RANK_STEP, w = marks - 6 - x;
		if (player.isCreative()) {
			UiStyle.line(graphics, font, Component.translatable("screen.jaymospowers.mastery.creative"), x, y + 6, at[2] - x, UiStyle.DIM);
			return;
		}
		boolean choosing = Mastery.choosing(player);
		float progress = Mastery.progress(player);
		Component line = choosing ? Component.translatable("screen.jaymospowers.level.choose") : progress >= 0.0F
			? Component.translatable("screen.jaymospowers.mastery_bar", Math.round(progress * 100.0F)) : PowerScreen.rankLabel(player);
		UiStyle.line(graphics, font, line, x, y + 1, w, choosing ? UiStyle.GOLD : UiStyle.TEXT);
		UiStyle.bar(graphics, x, y + 13, w, 4, progress >= 0.0F ? progress : PowerScreen.rankBar(player), choosing ? UiStyle.GOLD : colour);
		int rank = Mastery.rank(player);
		for (int i = 1; i <= Training.RANKS; i++) {
			int cx = marks + (i - 1) * RANK_STEP + RANK_HALF + 1, cy = y + 10;
			diamond(graphics, cx, cy, RANK_HALF, i <= rank ? colour : HIDDEN_EDGE);
			diamond(graphics, cx, cy, RANK_HALF - 1, i <= rank ? UiStyle.mix(colour, 0xFFFFFFFF, 0.35F) : TILE);
			if (near(at[4], at[5], cx, cy, RANK_HALF + 1)) {
				Component gives = Training.describePerks(power, i);
				if (i <= rank) {
					UiStyle.hover(graphics, font, Training.rankName(i), gives, at[4], at[5]);
				} else {
					UiStyle.hoverLocked(graphics, font, Training.rankName(i), gives, Component.translatable("screen.jaymospowers.level.rank_locked"), at[4], at[5]);
				}
			}
		}
		if (UiStyle.over(at[4], at[5], x, y, w, 18)) {
			UiStyle.hover(graphics, font, Component.translatable("screen.jaymospowers.tab.mastery"), Component.translatable("screen.jaymospowers.mastery.tip"), at[4], at[5]);
		}
	}

	private static void diamond(GuiGraphicsExtractor graphics, int cx, int cy, int half, int colour) {
		for (int dy = -half; dy <= half; dy++) {
			int wide = half - Math.abs(dy);
			graphics.fill(cx - wide, cy + dy, cx + wide + 1, cy + dy + 1, colour);
		}
	}
}
