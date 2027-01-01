package com.jaymospowers.client.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.AttackIndicatorStatus;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

/**
 * (HUD rework) Andy: "rework the hud so nothing is clashing, there are alot of new elements now, so everything needs to
 * feel coherent". Every HUD piece of Powers, Kingdoms and Kitchen that isn't a full-screen wash asks one of these zones
 * where to draw, instead of picking its own spot:
 * <ul>
 * <li>{@link #DOCK_RIGHT}: right of the hotbar, rows stacked up from the bottom (power chips, mounts, the Rig panel).</li>
 * <li>{@link #DOCK_LEFT}: left of the hotbar, rows stacked up, right-aligned to it (stomach, symbiote arm, the body row:
 * stance, wounds doll, body heat).</li>
 * <li>{@link #FOCUS}: centred, above the action-bar line, stacked up (struggle bars, the forms belt, the spirit line).</li>
 * <li>{@link #ABOVE}: centred over the crosshair, stacked up (charge bars).</li>
 * <li>{@link #BELOW}: centred under the crosshair (and under the attack indicator when it shows), stacked down (guard,
 * finisher, roll pips, horse tag, smithing).</li>
 * <li>{@link #INSPECT}: right of the crosshair, past the bars, stacked down (combo count, lens, scouter).</li>
 * <li>{@link #TOP}: centred at the top, under the boss bars and the experience meter, stacked down (the awareness eye).</li>
 * <li>{@link #RAIL}: top-left, stacked down (power badge, kin sense, party), under a minimap in that corner (Ember's
 * Atlas's, {@link #reserveRail}, or Xaero's).</li>
 * <li>{@link #EDGE}: the right edge, a little above the middle, stacked down, right-aligned to the edge (the rings of moves
 * being learnt, kept away from the foe in the middle of the screen).</li>
 * </ul>
 * A piece calls {@link #place} each frame it draws, with its row (lower rows sit nearer the zone's anchor) and size, and
 * gets back its top-left corner; pieces in the same row sit side by side. Positions come from every piece seen in the last
 * {@link #FRESH_NANOS} (longer on a slow game, {@link #fresh}), so the order the mods draw in doesn't matter and nothing has to know when anything else shows.
 * <p>
 * The three mods don't depend on each other, so each has its own copy of this class (Kingdoms {@code client.hud.HudZones},
 * Kitchen {@code client.hud.HudZones}); they share one table through Fabric Loader's object share. Keep the copies the same.
 * <p>
 * While a film plays (an ultimate, a beam or spirit clash, a handshake, a curtain) {@link #hideFor} makes {@link #place}
 * answer {@code null}: the piece doesn't draw.
 * <p>
 * The player can drag any piece off its spot ({@link #offsets}); the zone still keeps its place for the others.
 * <p>
 * HUD-less play (Andy's UI overhaul picks d2 and d3, 2026-12-30): while it's on (Powers' {@code client.hud.Glance} says
 * so through the object share), the pieces in {@link #QUIET} wait out of sight. One shows for {@link #CHANGED_NANOS} after
 * its number changes (it passes the number to {@link #place(String, String, int, int, int, long)}, or calls
 * {@link #poke}), and every one shows while the Glance key is held, sliding in with Glance's fade. Without Powers nothing
 * waits.
 */
public final class HudZones {
	public static final String DOCK_RIGHT = "dock_right", DOCK_LEFT = "dock_left", FOCUS = "focus", ABOVE = "above", BELOW = "below",
		INSPECT = "inspect", RAIL = "rail", TOP = "top", EDGE = "edge";
	/** Gap between rows, and between pieces in a row (gui pixels). */
	public static final int GAP = 2;
	/** The right dock starts this far right of the screen's middle: past the hotbar (91) and the off-hand slot / hotbar attack indicator. */
	public static final int DOCK_RIGHT_X = 91 + 30;
	/** The left dock ends this far left of the middle: past the hotbar and the off-hand slot. */
	public static final int DOCK_LEFT_X = 91 + 31;
	/** A dock narrower than this (gui pixels between the hotbar and the screen edge) moves up over the hotbar instead. */
	public static final int DOCK_MIN_WIDTH = 150;
	/** The focus band's bottom: just over vanilla's action-bar line (drawn at height - 68, text up to height - 72). */
	public static final int FOCUS_BOTTOM = 76;
	/** On a narrow screen the docks sit over the hotbar, their bottom here (from the screen's bottom). */
	public static final int NARROW_DOCK_BOTTOM = 76;
	/** Over the crosshair: the lowest row's bottom is this far above the middle. */
	public static final int ABOVE_BOTTOM = 12;
	/** Under the crosshair: the first row's top this far below the middle, or {@link #BELOW_TOP_INDICATOR} when vanilla's attack indicator shows there. */
	public static final int BELOW_TOP = 10, BELOW_TOP_INDICATOR = 20;
	/** Right of the crosshair: left edge and top, from the middle (clear of the widest bars over and under the crosshair). */
	public static final int INSPECT_X = 48, INSPECT_TOP = -4;
	/** The top-left rail's left edge, and its top: under Xaero's minimap (and its coordinates line) when that's loaded. Ember's Atlas's minimap moves it with {@link #reserveRail}. */
	public static final int RAIL_X = 4, RAIL_TOP = 4, RAIL_TOP_UNDER_MINIMAP = 112;
	/** The right edge zone: its margin from the edge, and how far above the middle its first row's top is. */
	public static final int EDGE_X = 6, EDGE_TOP = 24;
	/** The top zone's first row, while nothing has taken the room above it ({@link #reserveTop}). */
	public static final int TOP_Y = 6;
	/** A {@link #rest resting} piece counts as last seen this long ago (ns): not showing, but the arrange screen still lists it. */
	static final long REST_NANOS = 2_000_000_000L;
	/** A piece not seen this long is gone (ns). */
	static final long FRESH_NANOS = 150_000_000L;
	/** On a slow game a piece is kept this many frames instead, when that's longer, but never as long as this (ns; under {@link #REST_NANOS}). */
	private static final double FRESH_FRAMES = 2.5;
	private static final long FRESH_MOST = 1_500_000_000L;

	/** A quiet piece stays up this long after its number last changed (ns): Andy's pick d3, 3 s. */
	public static final long CHANGED_NANOS = 3_000_000_000L;
	/**
	 * The pieces that wait for Glance or a change while HUD-less play is on: the power's badge, block and controls, the
	 * stomach, the party and the kin sense. HudBars' gauges (the focus band's row 5) wait too ({@link #quiet}). Pieces that
	 * already come and go by themselves (stance, wounds, valor, wind, body heat) and anything you act on (charge bars,
	 * struggles, guard, timings) aren't here.
	 */
	public static final Set<String> QUIET = Set.of("jaymospowers:power_badge", "jaymospowers:swallowed_badge", "jaymospowers:power",
		"jaymospowers:swallowed_power", "jaymospowers:power_controls", "jaymosnanites:control_hints", "jaymoskitchen:stomach",
		"jaymoskingdoms:party", "jaymoskingdoms:kin_sense");
	/** A value that means "no number" for {@link #place(String, String, int, int, int, long)}. */
	public static final long NO_VALUE = Long.MIN_VALUE;
	private static final String SHARE_HUDLESS = "jaymos:hudless", SHARE_GLANCE = "jaymos:glance", SHARE_CHANGED = "jaymos:hud_changed";
	/** piece id -> {its last number, when it last changed (ns)}. */
	private static @Nullable Map<String, long[]> changed;
	private static final String SHARE_TABLE = "jaymos:hud_zones", SHARE_HIDE = "jaymos:hud_hidden_until", SHARE_OFFSETS = "jaymos:hud_offsets",
		SHARE_TOP = "jaymos:hud_top_taken", SHARE_RAIL = "jaymos:hud_rail_taken";
	private static @Nullable Map<String, int[]> offsets;
	/** zone -> piece id -> {row, width, height, last seen (ns)}. */
	private static @Nullable Map<String, Map<String, long[]>> table;
	private static @Nullable AtomicLong hiddenUntil;
	private static @Nullable AtomicLong topTaken;
	private static int railTop = -1;
	/** {how far down the top-left corner is taken (gui px), when that was said (ns), 0 for never}: see {@link #reserveRail}. */
	private static long @Nullable [] railTaken;

	private HudZones() {
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Map<String, long[]>> table() {
		if (table == null) {
			Object shared = FabricLoader.getInstance().getObjectShare().get(SHARE_TABLE);
			if (shared == null) {
				FabricLoader.getInstance().getObjectShare().putIfAbsent(SHARE_TABLE, new ConcurrentHashMap<String, Map<String, long[]>>());
				shared = FabricLoader.getInstance().getObjectShare().get(SHARE_TABLE);
			}
			table = (Map<String, Map<String, long[]>>)shared;
		}
		return table;
	}

	/**
	 * The player's own shifts, by {@code zone + "/" + id}: {dx, dy} added to where the zone puts the piece. Filled by the
	 * arrange screen (Powers' {@code client.hud.HudArrange}, the command {@code /hudmove}); shared like the table.
	 */
	@SuppressWarnings("unchecked")
	public static Map<String, int[]> offsets() {
		if (offsets == null) {
			Object shared = FabricLoader.getInstance().getObjectShare().get(SHARE_OFFSETS);
			if (shared == null) {
				FabricLoader.getInstance().getObjectShare().putIfAbsent(SHARE_OFFSETS, new ConcurrentHashMap<String, int[]>());
				shared = FabricLoader.getInstance().getObjectShare().get(SHARE_OFFSETS);
			}
			offsets = (Map<String, int[]>)shared;
		}
		return offsets;
	}

	private static int @Nullable [] shifted(String zone, String id, int @Nullable [] at) {
		int[] by = at == null ? null : offsets().get(zone + "/" + id);
		return by == null ? at : new int[] {at[0] + by[0], at[1] + by[1]};
	}

	/** Every piece that drew within the last {@code millis}: {zone, id} each. */
	public static List<String[]> seen(long millis) {
		long now = System.nanoTime();
		List<String[]> seen = new ArrayList<>();
		for (Map.Entry<String, Map<String, long[]>> zone : table().entrySet()) {
			for (Map.Entry<String, long[]> piece : zone.getValue().entrySet()) {
				if (now - piece.getValue()[3] <= millis * 1_000_000L) {
					seen.add(new String[] {zone.getKey(), piece.getKey()});
				}
			}
		}
		return seen;
	}

	/**
	 * For the arrange screen: keeps a piece in its zone as if it had just drawn, and answers its box {x, y, width, height}
	 * (shifted), or {@code null} for a piece the table has never seen.
	 */
	public static int @Nullable [] hold(String zone, String id) {
		Map<String, long[]> pieces = table().get(zone);
		long[] piece = pieces == null ? null : pieces.get(id);
		if (piece == null) {
			return null;
		}
		long now = System.nanoTime();
		piece[3] = now;
		Minecraft minecraft = Minecraft.getInstance();
		int[] at = shifted(zone, id, locate(zone, id, minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight(), now));
		return at == null ? null : new int[] {at[0], at[1], (int)piece[1], (int)piece[2]};
	}

	private static AtomicLong hiddenClock() {
		if (hiddenUntil == null) {
			Object shared = FabricLoader.getInstance().getObjectShare().get(SHARE_HIDE);
			if (shared == null) {
				FabricLoader.getInstance().getObjectShare().putIfAbsent(SHARE_HIDE, new AtomicLong());
				shared = FabricLoader.getInstance().getObjectShare().get(SHARE_HIDE);
			}
			hiddenUntil = (AtomicLong)shared;
		}
		return hiddenUntil;
	}

	/** A film is up: the zoned HUD stays hidden for this long, or a couple of frames on a slower game (call it every frame the film draws). */
	public static void hideFor(long millis) {
		long until = System.nanoTime() + Math.max(millis * 1_000_000L, fresh());
		AtomicLong hidden = hiddenClock();
		hidden.accumulateAndGet(until, Math::max);
	}

	/** Whether a film is hiding the zoned HUD. */
	public static boolean hidden() {
		return System.nanoTime() - hiddenClock().get() < 0L;
	}

	/**
	 * Where this piece draws this frame: its top-left corner {x, y} in gui pixels, or {@code null} while a film hides the
	 * HUD. {@code row}: lower rows sit nearer the zone's anchor; the same row puts pieces side by side (ordered by id).
	 */
	public static int @Nullable [] place(String zone, String id, int row, int width, int height) {
		return place(zone, id, row, width, height, NO_VALUE);
	}

	/**
	 * {@link #place(String, String, int, int, int)} for a piece that shows a number ({@code value}: anything that changes
	 * when what it shows does). A {@link #QUIET quiet} piece shows for {@link #CHANGED_NANOS} after it changes.
	 */
	public static int @Nullable [] place(String zone, String id, int row, int width, int height, long value) {
		long now = System.nanoTime();
		if (value != NO_VALUE) {
			noteValue(id, value, now);
		}
		float shown = shown(zone, id, row, now);
		if (shown <= 0.0F) {
			rest(zone, id, row, width, height);
			return null;
		}
		Map<String, long[]> pieces = table().computeIfAbsent(zone, z -> new ConcurrentHashMap<>());
		pieces.put(id, new long[] {row, width, height, now});
		if (hidden()) {
			return null;
		}
		Minecraft minecraft = Minecraft.getInstance();
		int w = minecraft.getWindow().getGuiScaledWidth(), h = minecraft.getWindow().getGuiScaledHeight();
		int[] at = shifted(zone, id, locate(zone, id, w, h, now));
		if (at != null && shown < 1.0F) {
			// (coming in with Glance: it slides the last few pixels into place)
			at[1] += Math.round(SLIDE * (1.0F - shown));
		}
		return at;
	}

	/** How far a piece slides in with Glance (gui px), as the kit's pieces do. */
	static final int SLIDE = 4;

	/** Whether HUD-less play is on: Powers says so through the object share. Off without Powers. */
	public static boolean hudless() {
		return FabricLoader.getInstance().getObjectShare().get(SHARE_HUDLESS) instanceof BooleanSupplier on && on.getAsBoolean();
	}

	/** How far in Glance is, 0 (not held) to 1 (held and faded in). */
	public static float glance() {
		return FabricLoader.getInstance().getObjectShare().get(SHARE_GLANCE) instanceof DoubleSupplier fade ? (float)fade.getAsDouble() : 0.0F;
	}

	/** Whether this piece is one that waits for Glance or a change ({@link #QUIET}, or a gauge in the focus band). */
	public static boolean quiet(String zone, String id, int row) {
		return QUIET.contains(id) || FOCUS.equals(zone) && row == 5;
	}

	/** How much of a piece shows this frame: 1 in full, 0 out of sight, in between while Glance fades it in. */
	private static float shown(String zone, String id, int row, long now) {
		if (!quiet(zone, id, row) || !hudless()) {
			return 1.0F;
		}
		long[] seen = changed().get(id);
		if (seen != null && seen[1] != 0L && now - seen[1] < CHANGED_NANOS) {
			return 1.0F;
		}
		return glance();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, long[]> changed() {
		if (changed == null) {
			Object shared = FabricLoader.getInstance().getObjectShare().get(SHARE_CHANGED);
			if (shared == null) {
				FabricLoader.getInstance().getObjectShare().putIfAbsent(SHARE_CHANGED, new ConcurrentHashMap<String, long[]>());
				shared = FabricLoader.getInstance().getObjectShare().get(SHARE_CHANGED);
			}
			changed = (Map<String, long[]>)shared;
		}
		return changed;
	}

	private static void noteValue(String id, long value, long now) {
		long[] seen = changed().get(id);
		if (seen == null) {
			// (first sight: nothing changed yet)
			changed().put(id, new long[] {value, 0L});
		} else if (seen[0] != value) {
			seen[0] = value;
			seen[1] = now;
		}
	}

	/** A quiet piece's number changed, or something else about it matters now: it shows for {@link #CHANGED_NANOS}. */
	public static void poke(String id) {
		long[] seen = changed().computeIfAbsent(id, i -> new long[] {NO_VALUE, 0L});
		seen[1] = System.nanoTime();
	}

	/**
	 * A piece that has faded out: call it each frame instead of {@link #place}. It takes no room, but the arrange screen
	 * still offers it, so it can be moved without waiting for it to show.
	 */
	public static void rest(String zone, String id, int row, int width, int height) {
		long now = System.nanoTime();
		Map<String, long[]> pieces = table().computeIfAbsent(zone, z -> new ConcurrentHashMap<>());
		long[] piece = pieces.get(id);
		// (still fresh: it only just faded, or the arrange screen is holding it)
		if (piece == null || now - piece[3] > fresh()) {
			pieces.put(id, new long[] {row, width, height, now - REST_NANOS});
		}
	}

	private static AtomicLong topTaken() {
		if (topTaken == null) {
			Object shared = FabricLoader.getInstance().getObjectShare().get(SHARE_TOP);
			if (shared == null) {
				FabricLoader.getInstance().getObjectShare().putIfAbsent(SHARE_TOP, new AtomicLong(TOP_Y));
				shared = FabricLoader.getInstance().getObjectShare().get(SHARE_TOP);
			}
			topTaken = (AtomicLong)shared;
		}
		return topTaken;
	}

	/** How far down the top middle is taken (boss bars, the experience meter): the top zone starts at {@code y}. Set every frame. */
	public static void reserveTop(int y) {
		topTaken().set(y);
	}

	private static long[] railTaken() {
		if (railTaken == null) {
			Object shared = FabricLoader.getInstance().getObjectShare().get(SHARE_RAIL);
			if (shared == null) {
				FabricLoader.getInstance().getObjectShare().putIfAbsent(SHARE_RAIL, new long[] {0, 0});
				shared = FabricLoader.getInstance().getObjectShare().get(SHARE_RAIL);
			}
			railTaken = (long[])shared;
		}
		return railTaken;
	}

	/**
	 * Something drawn outside the zones covers the top-left corner down to {@code y} this frame (Ember's Atlas's minimap
	 * and its lines, set by Powers' {@code client.EmbersAtlasHud}): the rail starts under it. Said every frame it shows;
	 * once it's gone for {@link #fresh} the rail goes back up.
	 */
	public static void reserveRail(int y) {
		long[] taken = railTaken();
		taken[0] = y;
		taken[1] = System.nanoTime();
	}

	/** Forget a piece at once (it stopped drawing and its slot shouldn't linger). Optional: stale pieces go by themselves. */
	public static void clear(String zone, String id) {
		Map<String, long[]> pieces = table().get(zone);
		if (pieces != null) {
			pieces.remove(id);
		}
	}

	/** The rows of a zone: row -> pieces in it (id order), only those seen lately. */
	private static TreeMap<Long, List<Map.Entry<String, long[]>>> rows(String zone, long now) {
		TreeMap<Long, List<Map.Entry<String, long[]>>> rows = new TreeMap<>();
		Map<String, long[]> pieces = table().get(zone);
		if (pieces == null) {
			return rows;
		}
		long fresh = fresh();
		for (Map.Entry<String, long[]> piece : pieces.entrySet()) {
			if (now - piece.getValue()[3] <= fresh) {
				rows.computeIfAbsent(piece.getValue()[0], r -> new ArrayList<>()).add(piece);
			}
		}
		for (List<Map.Entry<String, long[]>> row : rows.values()) {
			row.sort(Map.Entry.comparingByKey());
		}
		return rows;
	}

	/** How tall a zone's stack is now (0: empty). */
	public static int stackHeight(String zone) {
		int total = 0;
		for (List<Map.Entry<String, long[]>> row : rows(zone, System.nanoTime()).values()) {
			total += rowHeight(row) + GAP;
		}
		return Math.max(0, total - GAP);
	}

	private static int rowHeight(List<Map.Entry<String, long[]>> row) {
		int height = 0;
		for (Map.Entry<String, long[]> piece : row) {
			height = Math.max(height, (int)piece.getValue()[2]);
		}
		return height;
	}

	private static int rowWidth(List<Map.Entry<String, long[]>> row) {
		int width = 0;
		for (Map.Entry<String, long[]> piece : row) {
			width += (int)piece.getValue()[1] + GAP;
		}
		return Math.max(0, width - GAP);
	}

	/** Whether the docks sit beside the hotbar (true) or, on a narrow screen, over it. */
	public static boolean docksBeside(int guiWidth) {
		return guiWidth - 4 - (guiWidth / 2 + DOCK_RIGHT_X) >= DOCK_MIN_WIDTH;
	}

	private static int @Nullable [] locate(String zone, String id, int w, int h, long now) {
		int cx = w / 2, cy = h / 2;
		boolean beside = docksBeside(w);
		// the anchor, and which way rows stack (+1 down, -1 up) and pieces in a row run (0 centred, +1 right, -1 left)
		int anchorX, anchorY, stack, run;
		switch (zone) {
			case DOCK_RIGHT -> {
				anchorX = beside ? cx + DOCK_RIGHT_X : cx + 2;
				anchorY = beside ? h - 1 : h - NARROW_DOCK_BOTTOM;
				stack = -1;
				run = 1;
			}
			case DOCK_LEFT -> {
				anchorX = beside ? cx - DOCK_LEFT_X : cx - 2;
				anchorY = beside ? h - 1 : h - NARROW_DOCK_BOTTOM;
				stack = -1;
				run = -1;
			}
			case FOCUS -> {
				anchorX = cx;
				anchorY = h - FOCUS_BOTTOM;
				if (!beside) {
					// (narrow: the docks are over the hotbar, so the band goes over them)
					int docks = Math.max(stackHeight(DOCK_LEFT), stackHeight(DOCK_RIGHT));
					if (docks > 0) {
						anchorY = h - NARROW_DOCK_BOTTOM - docks - GAP;
					}
				}
				stack = -1;
				run = 0;
			}
			case ABOVE -> {
				anchorX = cx;
				anchorY = cy - ABOVE_BOTTOM;
				stack = -1;
				run = 0;
			}
			case BELOW -> {
				anchorX = cx;
				anchorY = cy + (indicatorUnderCrosshair() ? BELOW_TOP_INDICATOR : BELOW_TOP);
				stack = 1;
				run = 0;
			}
			case INSPECT -> {
				anchorX = cx + INSPECT_X;
				anchorY = cy + INSPECT_TOP;
				stack = 1;
				run = 1;
			}
			case TOP -> {
				anchorX = cx;
				anchorY = (int)Math.max(TOP_Y, topTaken().get());
				stack = 1;
				run = 0;
			}
			case RAIL -> {
				anchorX = RAIL_X;
				anchorY = railTop();
				stack = 1;
				run = 1;
			}
			case EDGE -> {
				anchorX = w - EDGE_X;
				anchorY = cy - EDGE_TOP;
				stack = 1;
				run = -1;
			}
			default -> {
				return null;
			}
		}
		int y = anchorY;
		for (List<Map.Entry<String, long[]>> row : rows(zone, now).values()) {
			int rowH = rowHeight(row);
			int top = stack < 0 ? y - rowH : y;
			int x = run == 0 ? anchorX - rowWidth(row) / 2 : anchorX;
			for (Map.Entry<String, long[]> piece : row) {
				int pw = (int)piece.getValue()[1], ph = (int)piece.getValue()[2];
				if (piece.getKey().equals(id)) {
					int px = run < 0 ? x - pw : x;
					// (shorter pieces sit on the row's edge nearest the anchor)
					int py = stack < 0 ? top + rowH - ph : top;
					return new int[] {px, py};
				}
				x += run < 0 ? -(pw + GAP) : pw + GAP;
			}
			y += stack < 0 ? -(rowH + GAP) : rowH + GAP;
		}
		return null;
	}

	/** Whether vanilla's attack indicator is showing under the crosshair this frame. */
	private static boolean indicatorUnderCrosshair() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.player != null && minecraft.options.attackIndicator().get() == AttackIndicatorStatus.CROSSHAIR
			&& minecraft.player.getAttackStrengthScale(0.0F) < 1.0F;
	}

	/** How long something drawn counts as still there (ns): {@link #FRESH_NANOS}, or a couple of frames where the game is slower than that. */
	private static long fresh() {
		return Math.clamp((long)(FRESH_FRAMES * 1.0E9 / Math.max(1, Minecraft.getInstance().getFps())), FRESH_NANOS, FRESH_MOST);
	}

	private static int railTop() {
		if (railTop < 0) {
			railTop = FabricLoader.getInstance().isModLoaded("xaerominimap") ? RAIL_TOP_UNDER_MINIMAP : RAIL_TOP;
		}
		long[] taken = railTaken();
		if (taken[1] != 0 && System.nanoTime() - taken[1] <= fresh()) {
			return Math.max(railTop, (int)taken[0]);
		}
		return railTop;
	}
}
