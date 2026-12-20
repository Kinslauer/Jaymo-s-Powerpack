package com.jaymoskingdoms.client;

import com.jaymoskingdoms.MasonNet;
import com.jaymoskingdoms.TownPlanNet;
import com.jaymoskingdoms.client.ui.FlatButton;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

/**
 * A realm's town plan ({@code TownPlan} on the server, {@link TownPlanNet}): its land drawn as a map (the ground as a
 * vanilla map colours it, from the server, a chunk at a time and kept for the session), its border, its seat and
 * storehouse, the buildings it has, what's going up, its plots, the roads and its wall. Scroll to zoom, drag to move it,
 * hover for what's there. A lord (or the sovereign) also marks plots by dragging them out, picks what goes up on a plot
 * or clears it, and claims land next to the realm's from its treasury. On the right, the picked plot, or what the
 * builders are putting up. Answers show at the bottom; opened from a mason's table, shutting it goes back to the table.
 * New kinds of line and marker the server sends are drawn in a plain style until given their own ({@link #lineColour}).
 *
 * <p>Streets ({@code Streets} on the server): each drawn its own width, laid ones solid, waiting ones faint, one with no
 * way red. A lord draws one in street mode, a click a point (a double click, or Finish, ends it; Undo takes back the last),
 * three blocks wide or five for a main street, and picks one in look mode to take it off the plan.
 */
final class TownPlanScreen extends Screen {
	static final int PAD = 8, HEADER = 22, FOOT = 14, SIDE = 156, GAP = 4, BUTTON_H = 16, ROW = 12, ICON = 18;
	/** The plan's accent: map paper. */
	static final int ACCENT = 0xFFD8C8A0;
	/** Screen pixels a block: the least and most, and a scroll notch's step. */
	static final float MIN_ZOOM = 0.25F, MAX_ZOOM = 8.0F, ZOOM_STEP = 1.25F;
	/** How often an open plan asks again (ticks), and the least gap between redrawing its ground (ticks). */
	static final int REFRESH_TICKS = 100, REDRAW_TICKS = 10;
	/** Steps drawn along one line segment, at most. */
	static final int MOST_STEPS = 600;
	/** Colours: ground not yet seen; outside the realm's land; land it may claim (and the one under the mouse). */
	static final int UNKNOWN = 0xFF2B2520, OUTSIDE = 0x80000000, CLAIMABLE = 0x50FFD54A, CLAIMABLE_HOVER = 0xA0FFD54A;
	/** The ground's texture (one at a time: the plan open). */
	static final Identifier GROUND = Identifier.fromNamespaceAndPath("jaymoskingdoms", "town_plan_ground");

	/** What a left click on the map does. */
	enum Mode {
		LOOK, MARK, STREET, CLAIM
	}

	/** The thickest a street is drawn (pixels). */
	static final int STREET_MOST_PX = 16;

	// ---- the session's ground, by realm -------------------------------------------------------------------------------

	/** Each realm's ground tiles this session (chunk → colours), as the server sent them. */
	private static final Map<Integer, Map<Long, byte[]>> TILES = new HashMap<>();
	/** Bumped whenever tiles arrive, so an open plan redraws its ground. */
	private static int tileChanges;
	private static boolean textureMade;

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(TownPlanNet.Open.TYPE, (payload, context) -> {
			Minecraft mc = context.client();
			if (mc.gui.screen() instanceof TownPlanScreen screen && screen.open.realm() == payload.realm()) {
				screen.update(payload);
			} else {
				mc.gui.setScreen(new TownPlanScreen(payload));
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(TownPlanNet.Tiles.TYPE, (payload, context) -> {
			Map<Long, byte[]> tiles = TILES.computeIfAbsent(payload.realm(), k -> new HashMap<>());
			for (int i = 0; i < payload.chunks().size(); i++) {
				tiles.put(payload.chunks().get(i), payload.colours().get(i));
			}
			tileChanges++;
		});
		ClientPlayNetworking.registerGlobalReceiver(TownPlanNet.Choices.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof TownPlanScreen screen && screen.open.realm() == payload.realm()) {
				screen.choices(payload);
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			TILES.clear();
			tileChanges = 0;
			client.execute(TownPlanScreen::forgetGround);
		});
	}

	private static void forgetGround() {
		if (textureMade) {
			Minecraft.getInstance().getTextureManager().release(GROUND);
			textureMade = false;
		}
	}

	// ---- the screen -------------------------------------------------------------------------------------------------

	private TownPlanNet.Open open;
	private Mode mode = Mode.LOOK;
	private Component note;
	/** The block at the map's middle, and screen pixels a block; placed once, then the player's. */
	private double camX, camZ;
	private float zoom = 1.0F;
	private boolean placed;
	/** The ground's texture as drawn: its realm and area, and the tile changes it holds. */
	private int drawnRealm = Integer.MIN_VALUE, drawnChanges = -1, sinceDrawn = REDRAW_TICKS;
	private int[] drawnArea = new int[0];
	private int ticks;
	/** Derived from the plan: its land, the chunks it may claim, its border's edges, the ground outside its land by rows. */
	private Set<Long> claims = new HashSet<>(), claimable = new HashSet<>();
	private List<int[]> border = new ArrayList<>(), outside = new ArrayList<>();
	/** The picked plot (-1: none), the buildings that fit it (null: not asked), their scroll, a clear waiting for its second press. */
	private int picked = -1;
	private @Nullable List<String> choices;
	private int choicesFor = -1, choiceScroll;
	private int clearArmed = -1, armedAt;
	/** A drag on the map: moving it (from where it was pressed), or marking a plot (its corners, blocks). */
	private boolean panning, marking;
	private double pressX, pressY;
	private int markX0, markZ0, markX1, markZ1;
	/** A street being drawn (its points, blocks) and its width; the picked street (-1: none), a remove waiting for its second press. */
	private final List<int[]> draft = new ArrayList<>();
	private int draftWidth = TownPlanNet.STREET_NARROW;
	private int pickedStreet = -1;
	private int removeArmed = -1;

	private TownPlanScreen(TownPlanNet.Open open) {
		super(Component.translatable("gui.jaymoskingdoms.town_plan.title", open.name()));
		this.open = open;
		this.note = open.note();
		derive();
	}

	private void update(TownPlanNet.Open payload) {
		this.open = payload;
		if (!payload.note().getString().isEmpty()) {
			this.note = payload.note();
		}
		if (!payload.editable()) {
			this.mode = Mode.LOOK;
		} else if (this.mode == Mode.CLAIM && !payload.canClaim()) {
			this.mode = Mode.LOOK;
		}
		if (plot(this.picked) == null) {
			this.picked = -1;
			this.choices = null;
		}
		if (street(this.pickedStreet) == null) {
			this.pickedStreet = -1;
			this.removeArmed = -1;
		}
		derive();
		rebuildWidgets();
	}

	private void choices(TownPlanNet.Choices payload) {
		if (payload.plot() == this.picked) {
			this.choices = payload.ids();
			this.choicesFor = payload.plot();
			this.choiceScroll = 0;
			rebuildWidgets();
		}
	}

	/** The plan's land as sets, its border's edges (blocks) and the ground outside it as runs of chunks a row. */
	private void derive() {
		this.claims = new HashSet<>(this.open.claims());
		this.claimable = new HashSet<>(this.open.claimable());
		this.border = new ArrayList<>();
		this.outside = new ArrayList<>();
		for (int cz = this.open.minCz(); cz <= this.open.maxCz(); cz++) {
			int runFrom = Integer.MIN_VALUE;
			for (int cx = this.open.minCx(); cx <= this.open.maxCx() + 1; cx++) {
				boolean in = cx <= this.open.maxCx() && this.claims.contains(new ChunkPos(cx, cz).pack());
				boolean out = cx <= this.open.maxCx() && !in;
				if (out && runFrom == Integer.MIN_VALUE) {
					runFrom = cx;
				} else if (!out && runFrom != Integer.MIN_VALUE) {
					this.outside.add(new int[] {runFrom, cx - 1, cz});
					runFrom = Integer.MIN_VALUE;
				}
				if (in) {
					int x0 = cx << 4, z0 = cz << 4;
					if (!this.claims.contains(new ChunkPos(cx, cz - 1).pack())) {
						this.border.add(new int[] {x0, z0, x0 + 16, z0});
					}
					if (!this.claims.contains(new ChunkPos(cx, cz + 1).pack())) {
						this.border.add(new int[] {x0, z0 + 16, x0 + 16, z0 + 16});
					}
					if (!this.claims.contains(new ChunkPos(cx - 1, cz).pack())) {
						this.border.add(new int[] {x0, z0, x0, z0 + 16});
					}
					if (!this.claims.contains(new ChunkPos(cx + 1, cz).pack())) {
						this.border.add(new int[] {x0 + 16, z0, x0 + 16, z0 + 16});
					}
				}
			}
		}
	}

	private TownPlanNet.@Nullable Plot plot(int id) {
		for (TownPlanNet.Plot p : this.open.plots()) {
			if (p.id() == id) {
				return p;
			}
		}
		return null;
	}

	private TownPlanNet.@Nullable Street street(int id) {
		for (TownPlanNet.Street s : this.open.streets()) {
			if (s.id() == id) {
				return s;
			}
		}
		return null;
	}

	/** The street being drawn goes to the server (two points at least), and the drawing starts afresh. */
	private void finishStreet() {
		if (this.draft.size() >= 2) {
			int[] pts = new int[this.draft.size() * 2];
			for (int i = 0; i < this.draft.size(); i++) {
				pts[i * 2] = this.draft.get(i)[0];
				pts[i * 2 + 1] = this.draft.get(i)[1];
			}
			ClientPlayNetworking.send(new TownPlanNet.DrawStreet(this.open.realm(), this.draftWidth, pts));
		}
		this.draft.clear();
		rebuildWidgets();
	}

	private void send(int action, int a, int b, int c, int d, String name) {
		ClientPlayNetworking.send(new TownPlanNet.Act(this.open.realm(), action, a, b, c, d, name));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void tick() {
		super.tick();
		this.sinceDrawn++;
		if (++this.ticks % REFRESH_TICKS == 0) {
			send(TownPlanNet.REFRESH, 0, 0, 0, 0, "");
		}
		if ((this.clearArmed >= 0 || this.removeArmed >= 0) && this.ticks - this.armedAt > 60) {
			// (the second press has to come soon)
			this.clearArmed = -1;
			this.removeArmed = -1;
			rebuildWidgets();
		}
	}

	@Override
	public void onClose() {
		super.onClose();
		// back to the table it was opened from
		this.open.table().ifPresent(pos -> ClientPlayNetworking.send(new MasonNet.Act(pos, MasonNet.REFRESH, "")));
	}

	@Override
	public void removed() {
		if (ClientPlayNetworking.canSend(TownPlanNet.Act.TYPE)) {
			send(TownPlanNet.CLOSE, 0, 0, 0, 0, "");
		}
		forgetGround();
		this.drawnRealm = Integer.MIN_VALUE;
	}

	// ---- layout ---------------------------------------------------------------------------------------------------

	private int panelW() {
		return Math.min(this.width - 12, 600);
	}

	private int panelH() {
		return Math.min(this.height - 12, 380);
	}

	private int left() {
		return (this.width - panelW()) / 2;
	}

	private int top() {
		return (this.height - panelH()) / 2;
	}

	private int mapX0() {
		return left() + PAD;
	}

	private int mapY0() {
		return top() + HEADER;
	}

	private int mapX1() {
		return left() + panelW() - PAD - SIDE - GAP;
	}

	private int mapY1() {
		return top() + panelH() - PAD - FOOT;
	}

	private int sideX() {
		return mapX1() + GAP;
	}

	/** Where the picked plot's or the works' section starts (under the mode buttons, two rows of them). */
	private int sectionY() {
		return mapY0() + (this.open.editable() ? 2 * BUTTON_H + GAP + 6 : 0);
	}

	/** The choices list's first row, and how many rows fit. */
	private int choicesY() {
		return sectionY() + 3 * 11 + BUTTON_H + GAP + 4;
	}

	private int choiceRows() {
		return Math.max(1, (mapY1() - choicesY()) / ROW);
	}

	private double midX() {
		return (mapX0() + mapX1()) / 2.0;
	}

	private double midY() {
		return (mapY0() + mapY1()) / 2.0;
	}

	private int sx(double bx) {
		return Mth.floor(midX() + (bx - this.camX) * this.zoom);
	}

	private int sy(double bz) {
		return Mth.floor(midY() + (bz - this.camZ) * this.zoom);
	}

	private int blockX(double mx) {
		return Mth.floor(this.camX + (mx - midX()) / this.zoom);
	}

	private int blockZ(double my) {
		return Mth.floor(this.camZ + (my - midY()) / this.zoom);
	}

	private boolean onMap(double mx, double my) {
		return mx >= mapX0() && mx < mapX1() && my >= mapY0() && my < mapY1();
	}

	/** Keeps the middle of the view over the plan. */
	private void clampCamera() {
		this.camX = Mth.clamp(this.camX, this.open.minCx() * 16.0, (this.open.maxCx() + 1) * 16.0);
		this.camZ = Mth.clamp(this.camZ, this.open.minCz() * 16.0, (this.open.maxCz() + 1) * 16.0);
	}

	@Override
	protected void init() {
		if (!this.placed) {
			// the whole plan in view, its middle in the middle
			double w = (this.open.maxCx() - this.open.minCx() + 1) * 16.0, h = (this.open.maxCz() - this.open.minCz() + 1) * 16.0;
			this.zoom = Mth.clamp((float)Math.min((mapX1() - mapX0()) / w, (mapY1() - mapY0()) / h), MIN_ZOOM, MAX_ZOOM);
			this.camX = this.open.minCx() * 16.0 + w / 2.0;
			this.camZ = this.open.minCz() * 16.0 + h / 2.0;
			this.placed = true;
		}
		int x = sideX(), w = SIDE;
		if (this.open.editable()) {
			// what a left click on the map does (two to a row)
			List<Mode> modes = this.open.canClaim() ? List.of(Mode.LOOK, Mode.MARK, Mode.STREET, Mode.CLAIM) : List.of(Mode.LOOK, Mode.MARK, Mode.STREET);
			int bw = (w - GAP) / 2;
			for (int i = 0; i < modes.size(); i++) {
				Mode m = modes.get(i);
				String key = m.name().toLowerCase(java.util.Locale.ROOT);
				Button b = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.town_plan.mode." + key), btn -> {
					this.mode = m;
					this.marking = false;
					rebuildWidgets();
				}).bounds(x + (i % 2) * (bw + GAP), mapY0() + (i / 2) * (BUTTON_H + GAP), bw, BUTTON_H).build();
				b.active = this.mode != m;
				Ui.tip(b, Ui.tipOf(b.getMessage(), Component.translatable("gui.jaymoskingdoms.town_plan.mode." + key + ".tip")));
				addRenderableWidget(b);
			}
		}
		if (this.open.editable() && this.mode == Mode.STREET) {
			streetButtons(x, w);
			return;
		}
		TownPlanNet.Street picked = street(this.pickedStreet);
		if (picked != null && this.open.editable() && plot(this.picked) == null) {
			boolean armed = this.removeArmed == picked.id();
			Button remove = FlatButton.builder(Component.translatable(armed ? "gui.jaymoskingdoms.town_plan.clear_sure" : "gui.jaymoskingdoms.town_plan.street.remove"),
				b -> {
					if (this.removeArmed == picked.id()) {
						this.removeArmed = -1;
						send(TownPlanNet.REMOVE_STREET, picked.id(), 0, 0, 0, "");
					} else {
						this.removeArmed = picked.id();
						this.armedAt = this.ticks;
						rebuildWidgets();
					}
				}).bounds(x, sectionY() + 3 * 11 + 2, w, BUTTON_H).build();
			Ui.tip(remove, Ui.tipOf(remove.getMessage(), Component.translatable("gui.jaymoskingdoms.town_plan.street.remove.tip")));
			addRenderableWidget(remove);
		}
		TownPlanNet.Plot plot = plot(this.picked);
		if (plot != null && this.open.editable()) {
			int by = sectionY() + 3 * 11 + 2;
			int bw = (w - GAP) / 2;
			Button choose = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.town_plan.choose"),
				b -> send(TownPlanNet.CHOICES, plot.id(), 0, 0, 0, "")).bounds(x, by, bw, BUTTON_H).build();
			choose.active = plot.state() == TownPlanNet.WAITING;
			Ui.tip(choose, choose.active ? Ui.tipOf(choose.getMessage(), Component.translatable("gui.jaymoskingdoms.town_plan.choose.tip"))
				: Ui.tipOf(choose.getMessage(), Component.translatable("gui.jaymoskingdoms.town_plan.choose.why").withColor(Ui.LOCKED_WHY)));
			addRenderableWidget(choose);
			boolean armed = this.clearArmed == plot.id();
			Button clear = FlatButton.builder(Component.translatable(armed ? "gui.jaymoskingdoms.town_plan.clear_sure" : "gui.jaymoskingdoms.town_plan.clear"),
				b -> {
					if (this.clearArmed == plot.id()) {
						this.clearArmed = -1;
						send(TownPlanNet.CLEAR, plot.id(), 0, 0, 0, "");
					} else {
						this.clearArmed = plot.id();
						this.armedAt = this.ticks;
						rebuildWidgets();
					}
				}).bounds(x + bw + GAP, by, bw, BUTTON_H).build();
			Ui.tip(clear, Ui.tipOf(clear.getMessage(), Component.translatable("gui.jaymoskingdoms.town_plan.clear.tip")));
			addRenderableWidget(clear);
		}
	}

	/** Street mode's buttons: its width, finish it, take back its last point, start again. */
	private void streetButtons(int x, int w) {
		int by = sectionY() + 3 * 11 + 2, bw = (w - GAP) / 2;
		boolean wide = this.draftWidth >= TownPlanNet.STREET_WIDE;
		Button sized = FlatButton.builder(Component.translatable(wide ? "gui.jaymoskingdoms.town_plan.street.wide" : "gui.jaymoskingdoms.town_plan.street.narrow"),
			b -> {
				this.draftWidth = this.draftWidth >= TownPlanNet.STREET_WIDE ? TownPlanNet.STREET_NARROW : TownPlanNet.STREET_WIDE;
				rebuildWidgets();
			}).bounds(x, by, w, BUTTON_H).build();
		Ui.tip(sized, Ui.tipOf(sized.getMessage(), Component.translatable("gui.jaymoskingdoms.town_plan.street.width.tip")));
		addRenderableWidget(sized);
		by += BUTTON_H + GAP;
		Button finish = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.town_plan.street.finish"), b -> finishStreet())
			.bounds(x, by, w, BUTTON_H).build();
		finish.active = this.draft.size() >= 2;
		Ui.tip(finish, Ui.tipOf(finish.getMessage(), Component.translatable("gui.jaymoskingdoms.town_plan.street.finish.tip")));
		addRenderableWidget(finish);
		by += BUTTON_H + GAP;
		Button undo = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.town_plan.street.undo"), b -> {
			if (!this.draft.isEmpty()) {
				this.draft.removeLast();
			}
			rebuildWidgets();
		}).bounds(x, by, bw, BUTTON_H).build();
		undo.active = !this.draft.isEmpty();
		addRenderableWidget(undo);
		Button cancel = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.town_plan.street.cancel"), b -> {
			this.draft.clear();
			rebuildWidgets();
		}).bounds(x + bw + GAP, by, bw, BUTTON_H).build();
		cancel.active = !this.draft.isEmpty();
		addRenderableWidget(cancel);
	}

	// ---- the mouse ------------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x(), my = event.y();
		if (onMap(mx, my)) {
			this.pressX = mx;
			this.pressY = my;
			if (event.button() == 1 || this.mode == Mode.LOOK) {
				this.panning = true;
				return true;
			}
			if (event.button() == 0 && this.mode == Mode.MARK) {
				this.marking = true;
				this.markX0 = this.markX1 = blockX(mx);
				this.markZ0 = this.markZ1 = blockZ(my);
				return true;
			}
			if (event.button() == 0 && this.mode == Mode.STREET) {
				if (doubleClick) {
					// (its first click put the point down)
					finishStreet();
					return true;
				}
				int bx = blockX(mx), bz = blockZ(my);
				int[] last = this.draft.isEmpty() ? null : this.draft.getLast();
				if (this.draft.size() < TownPlanNet.STREET_POINTS && (last == null || last[0] != bx || last[1] != bz)) {
					this.draft.add(new int[] {bx, bz});
					rebuildWidgets();
				}
				return true;
			}
			if (event.button() == 0 && this.mode == Mode.CLAIM) {
				int cx = blockX(mx) >> 4, cz = blockZ(my) >> 4;
				if (this.claimable.contains(new ChunkPos(cx, cz).pack())) {
					send(TownPlanNet.CLAIM, cx, cz, 0, 0, "");
				}
				return true;
			}
			return true;
		}
		int row = choiceAt(mx, my);
		if (row >= 0 && this.choices != null) {
			if (row == 0) {
				send(TownPlanNet.ANY, this.picked, 0, 0, 0, "");
			} else {
				send(TownPlanNet.CHOOSE, this.picked, 0, 0, 0, this.choices.get(row - 1));
			}
			this.choices = null;
			rebuildWidgets();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (this.panning) {
			this.camX -= dx / this.zoom;
			this.camZ -= dy / this.zoom;
			clampCamera();
			return true;
		}
		if (this.marking) {
			this.markX1 = blockX(Mth.clamp(event.x(), mapX0(), mapX1() - 1));
			this.markZ1 = blockZ(Mth.clamp(event.y(), mapY0(), mapY1() - 1));
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (this.marking) {
			this.marking = false;
			send(TownPlanNet.MARK, this.markX0, this.markZ0, this.markX1, this.markZ1, "");
			return true;
		}
		if (this.panning) {
			this.panning = false;
			if (this.mode == Mode.LOOK && event.button() == 0 && Math.abs(event.x() - this.pressX) < 3 && Math.abs(event.y() - this.pressY) < 3) {
				// a click, not a drag: pick the plot there, else the street (or none)
				TownPlanNet.Plot at = plotAt(blockX(event.x()), blockZ(event.y()));
				pick(at);
				pickStreet(at == null ? streetAt(blockX(event.x()) + 0.5, blockZ(event.y()) + 0.5) : null);
			}
			return true;
		}
		return super.mouseReleased(event);
	}

	private void pick(TownPlanNet.@Nullable Plot plot) {
		int id = plot == null ? -1 : plot.id();
		if (id != this.picked) {
			this.picked = id;
			this.choices = null;
			this.clearArmed = -1;
			rebuildWidgets();
		}
	}

	private void pickStreet(TownPlanNet.@Nullable Street s) {
		int id = s == null ? -1 : s.id();
		if (id != this.pickedStreet) {
			this.pickedStreet = id;
			this.removeArmed = -1;
			rebuildWidgets();
		}
	}

	/** The street under block ({@code x}, {@code z}), within its own width (or a few pixels, zoomed out), or null. */
	private TownPlanNet.@Nullable Street streetAt(double x, double z) {
		for (TownPlanNet.Street s : this.open.streets()) {
			if (nearLine(new TownPlanNet.Line("street", false, s.points()), x, z, Math.max(s.width() / 2.0 + 0.5, 3.0 / this.zoom))) {
				return s;
			}
		}
		return null;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		if (onMap(mx, my)) {
			// zoom about the block under the mouse
			double bx = this.camX + (mx - midX()) / this.zoom, bz = this.camZ + (my - midY()) / this.zoom;
			this.zoom = Mth.clamp(this.zoom * (float)Math.pow(ZOOM_STEP, scrollY), MIN_ZOOM, MAX_ZOOM);
			this.camX = bx - (mx - midX()) / this.zoom;
			this.camZ = bz - (my - midY()) / this.zoom;
			clampCamera();
			return true;
		}
		if (this.choices != null && mx >= sideX()) {
			this.choiceScroll = Mth.clamp(this.choiceScroll - (int)Math.signum(scrollY), 0, Math.max(0, this.choices.size() + 1 - choiceRows()));
			return true;
		}
		return super.mouseScrolled(mx, my, scrollX, scrollY);
	}

	/** The choices row under the mouse (0: the builders decide; then each building), or -1. */
	private int choiceAt(double mx, double my) {
		if (this.choices == null || mx < sideX() || mx >= sideX() + SIDE || my < choicesY()) {
			return -1;
		}
		int row = (int)((my - choicesY()) / ROW);
		int i = this.choiceScroll + row;
		return row < choiceRows() && i <= this.choices.size() ? i : -1;
	}

	private TownPlanNet.@Nullable Plot plotAt(int x, int z) {
		for (TownPlanNet.Plot p : this.open.plots()) {
			if (x >= p.x0() && x <= p.x1() && z >= p.z0() && z <= p.z1()) {
				return p;
			}
		}
		return null;
	}

	// ---- the ground's texture -------------------------------------------------------------------------------------

	/** Redraws the ground's texture when the plan's area changed or tiles came in (not more often than every {@link #REDRAW_TICKS}). */
	private void ground() {
		int[] area = {this.open.minCx(), this.open.minCz(), this.open.maxCx(), this.open.maxCz()};
		boolean areaChanged = this.drawnRealm != this.open.realm() || !java.util.Arrays.equals(area, this.drawnArea);
		if (!areaChanged && (this.drawnChanges == tileChanges || this.sinceDrawn < REDRAW_TICKS)) {
			return;
		}
		int cells = TownPlanNet.CELLS, cw = area[2] - area[0] + 1, ch = area[3] - area[1] + 1;
		NativeImage image = new NativeImage(cw * cells, ch * cells, true);
		Map<Long, byte[]> tiles = TILES.getOrDefault(this.open.realm(), Map.of());
		for (int cz = 0; cz < ch; cz++) {
			for (int cx = 0; cx < cw; cx++) {
				byte[] tile = tiles.get(new ChunkPos(area[0] + cx, area[1] + cz).pack());
				for (int i = 0; i < cells * cells; i++) {
					int packed = tile == null ? 0 : tile[i] & 0xFF;
					int colour = packed >> 2 == 0 ? UNKNOWN : MapColor.getColorFromPackedId(packed);
					image.setPixel(cx * cells + i % cells, cz * cells + i / cells, colour == 0 ? UNKNOWN : 0xFF000000 | colour);
				}
			}
		}
		forgetGround();
		Minecraft.getInstance().getTextureManager().register(GROUND, new DynamicTexture(GROUND::toString, image));
		textureMade = true;
		this.drawnRealm = this.open.realm();
		this.drawnArea = area;
		this.drawnChanges = tileChanges;
		this.sinceDrawn = 0;
	}

	// ---- drawing --------------------------------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x0 = left(), y0 = top(), w = panelW(), h = panelH();
		Ui.panel(graphics, x0, y0, w, h, ACCENT);
		// the realm's colour beside its name
		graphics.fill(x0 + PAD, y0 + 7, x0 + PAD + 8, y0 + 15, 0xFF000000);
		graphics.fill(x0 + PAD + 1, y0 + 8, x0 + PAD + 7, y0 + 14, this.open.colour());
		Ui.line(graphics, this.font, this.title, x0 + PAD + 12, y0 + 7, w / 2, ACCENT);
		if (this.open.canClaim()) {
			Ui.lineRight(graphics, this.font, Component.translatable("gui.jaymoskingdoms.town_plan.treasury", this.open.treasury()), x0 + w - PAD, y0 + 7,
				w / 3, Ui.GOLD);
		}
		ground();
		int mx0 = mapX0(), my0 = mapY0(), mx1 = mapX1(), my1 = mapY1();
		Ui.well(graphics, mx0 - 1, my0 - 1, mx1 - mx0 + 2, my1 - my0 + 2);
		graphics.enableScissor(mx0, my0, mx1, my1);
		graphics.fill(mx0, my0, mx1, my1, UNKNOWN);
		drawMap(graphics, mouseX, mouseY);
		graphics.disableScissor();
		Hover hover = onMap(mouseX, mouseY) && !this.panning ? hoverAt(mouseX, mouseY) : null;
		ItemStack tip = side(graphics, mouseX, mouseY);
		// the last answer, else how to use the mode
		Component foot = !this.note.getString().isEmpty() ? this.note
			: Component.translatable(this.open.editable() ? "gui.jaymoskingdoms.town_plan.how." + this.mode.name().toLowerCase(java.util.Locale.ROOT)
				: "gui.jaymoskingdoms.town_plan.how.member");
		Ui.line(graphics, this.font, foot, x0 + PAD, y0 + h - PAD - 9, w - 2 * PAD, this.note.getString().isEmpty() ? Ui.HINT : Ui.TEXT);
		super.extractRenderState(graphics, mouseX, mouseY, a);
		if (!tip.isEmpty()) {
			graphics.setTooltipForNextFrame(this.font, tip, mouseX, mouseY);
		} else if (hover != null) {
			Ui.hover(graphics, this.font, hover.title(), hover.lines(), mouseX, mouseY);
		}
	}

	private void drawMap(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		TownPlanNet.Open o = this.open;
		// the ground
		if (textureMade && this.drawnRealm == o.realm()) {
			int cells = TownPlanNet.CELLS;
			int tw = (o.maxCx() - o.minCx() + 1) * cells, th = (o.maxCz() - o.minCz() + 1) * cells;
			graphics.pose().pushMatrix();
			graphics.pose().translate((float)(midX() + (o.minCx() * 16.0 - this.camX) * this.zoom), (float)(midY() + (o.minCz() * 16.0 - this.camZ) * this.zoom));
			graphics.pose().scale(this.zoom * TownPlanNet.STEP, this.zoom * TownPlanNet.STEP);
			graphics.blit(RenderPipelines.GUI_TEXTURED, GROUND, 0, 0, 0.0F, 0.0F, tw, th, tw, th);
			graphics.pose().popMatrix();
		}
		// outside the realm's land, darker; the land it may claim, gold
		for (int[] run : this.outside) {
			graphics.fill(sx(run[0] * 16), sy(run[2] * 16), sx((run[1] + 1) * 16), sy((run[2] + 1) * 16), OUTSIDE);
		}
		if (this.mode == Mode.CLAIM) {
			long under = onMap(mouseX, mouseY) ? new ChunkPos(blockX(mouseX) >> 4, blockZ(mouseY) >> 4).pack() : Long.MIN_VALUE;
			for (long c : this.claimable) {
				int cx = ChunkPos.getX(c), cz = ChunkPos.getZ(c);
				graphics.fill(sx(cx * 16), sy(cz * 16), sx(cx * 16 + 16), sy(cz * 16 + 16), c == under ? CLAIMABLE_HOVER : CLAIMABLE);
			}
		}
		// the land's border, in the realm's colour
		int thick = this.zoom >= 2.0F ? 2 : 1;
		for (int[] e : this.border) {
			int ax = sx(e[0]), ay = sy(e[1]), bx = sx(e[2]), by = sy(e[3]);
			graphics.fill(Math.min(ax, bx), Math.min(ay, by), Math.max(ax, bx) + thick, Math.max(ay, by) + thick, o.colour());
		}
		// roads, walls and whatever else is drawn as lines
		for (TownPlanNet.Line line : o.lines()) {
			int[] p = line.points();
			int colour = lineColour(line.kind());
			int t = Math.max(1, Math.round(this.zoom * ("road".equals(line.kind()) ? 3.0F : 1.5F)));
			t = Math.min(t, 6);
			for (int i = 0; i + 3 < p.length; i += 2) {
				segment(graphics, sx(p[i] + 0.5), sy(p[i + 1] + 0.5), sx(p[i + 2] + 0.5), sy(p[i + 3] + 0.5), t, colour);
			}
			if (line.closed() && p.length >= 4) {
				segment(graphics, sx(p[p.length - 2] + 0.5), sy(p[p.length - 1] + 0.5), sx(p[0] + 0.5), sy(p[1] + 0.5), t, colour);
			}
		}
		// streets, each its own width: laid solid, waiting faint, with no way red; the picked one edged in white
		for (TownPlanNet.Street st : o.streets()) {
			int t = Mth.clamp(Math.round(this.zoom * st.width()), 1, STREET_MOST_PX);
			int colour = streetColour(st);
			int[] p = st.points();
			if (st.id() == this.pickedStreet) {
				for (int i = 0; i + 3 < p.length; i += 2) {
					segment(graphics, sx(p[i] + 0.5), sy(p[i + 1] + 0.5), sx(p[i + 2] + 0.5), sy(p[i + 3] + 0.5), t + 2, 0xFFFFFFFF);
				}
			}
			for (int i = 0; i + 3 < p.length; i += 2) {
				segment(graphics, sx(p[i] + 0.5), sy(p[i + 1] + 0.5), sx(p[i + 2] + 0.5), sy(p[i + 3] + 0.5), t, colour);
			}
		}
		// a street being drawn: its points, and the next leg to the mouse
		if (this.mode == Mode.STREET && !this.draft.isEmpty()) {
			int t = Mth.clamp(Math.round(this.zoom * this.draftWidth), 1, STREET_MOST_PX);
			for (int i = 0; i + 1 < this.draft.size(); i++) {
				int[] a = this.draft.get(i), b = this.draft.get(i + 1);
				segment(graphics, sx(a[0] + 0.5), sy(a[1] + 0.5), sx(b[0] + 0.5), sy(b[1] + 0.5), t, Ui.GOOD & 0x00FFFFFF | 0xB0000000);
			}
			int[] last = this.draft.getLast();
			if (onMap(mouseX, mouseY) && this.draft.size() < TownPlanNet.STREET_POINTS) {
				segment(graphics, sx(last[0] + 0.5), sy(last[1] + 0.5), mouseX, mouseY, Math.max(1, t / 2), Ui.GOOD & 0x00FFFFFF | 0x70000000);
			}
			for (int[] pt : this.draft) {
				mark(graphics, pt[0], pt[1], 2, Ui.GOOD, 0xFF000000);
			}
		}
		// buildings, what's going up
		for (TownPlanNet.Box b : o.boxes()) {
			int[] style = boxStyle(b.kind());
			box(graphics, b.x0(), b.z0(), b.x1(), b.z1(), style[0], style[1]);
		}
		// plots, the picked one in white
		for (TownPlanNet.Plot p : o.plots()) {
			int edge = p.state() == TownPlanNet.BUILT ? 0xFF9AB89A : p.state() == TownPlanNet.BUILDING ? Ui.GOLD : Ui.GOOD;
			box(graphics, p.x0(), p.z0(), p.x1(), p.z1(), edge & 0x00FFFFFF | 0x30000000, p.id() == this.picked ? 0xFFFFFFFF : edge);
			if (this.zoom >= 1.5F) {
				String label = Integer.toString(p.id());
				graphics.text(this.font, label, (sx(p.x0()) + sx(p.x1() + 1)) / 2 - this.font.width(label) / 2, (sy(p.z0()) + sy(p.z1() + 1)) / 2 - 4,
					0xFFFFFFFF);
			}
		}
		// the seat and the storehouse
		mark(graphics, o.seatX(), o.seatZ(), 4, o.colour(), 0xFFFFFFFF);
		o.store().ifPresent(s -> mark(graphics, s.getX(), s.getZ(), 3, 0xFF8A6A3A, 0xFF3A2A16));
		for (TownPlanNet.Marker m : o.markers()) {
			if (m.kind().startsWith("scout_")) {
				// (ScoutReports) word from a patrol: a diamond in the colour of what was seen
				diamond(graphics, m.x(), m.z(), this.zoom >= 2.0F ? 4 : 3, lineColour(m.kind()), 0xFF1A1A1A);
			} else {
				mark(graphics, m.x(), m.z(), 2, lineColour(m.kind()), 0xFF000000);
			}
		}
		// a plot being dragged out
		if (this.marking) {
			int ax = Math.min(this.markX0, this.markX1), bx = Math.max(this.markX0, this.markX1);
			int az = Math.min(this.markZ0, this.markZ1), bz = Math.max(this.markZ0, this.markZ1);
			int pw = bx - ax + 1, pd = bz - az + 1;
			boolean fits = pw >= TownPlanNet.PLOT_MIN && pd >= TownPlanNet.PLOT_MIN && pw <= TownPlanNet.PLOT_MAX && pd <= TownPlanNet.PLOT_MAX;
			int edge = fits ? Ui.GOOD : Ui.BAD;
			box(graphics, ax, az, bx, bz, edge & 0x00FFFFFF | 0x40000000, edge);
			String size = pw + " x " + pd;
			graphics.text(this.font, size, Math.min(sx(bx + 1) + 3, mapX1() - this.font.width(size) - 2), Math.max(sy(az) - 10, mapY0() + 2), edge);
		}
	}

	/** A footprint, filled and outlined. */
	private void box(GuiGraphicsExtractor graphics, int x0, int z0, int x1, int z1, int fill, int edge) {
		int ax = sx(x0), ay = sy(z0), bx = Math.max(ax + 1, sx(x1 + 1)), by = Math.max(ay + 1, sy(z1 + 1));
		if (bx < mapX0() || ax > mapX1() || by < mapY0() || ay > mapY1()) {
			return;
		}
		graphics.fill(ax, ay, bx, by, fill);
		graphics.outline(ax, ay, bx - ax, by - ay, edge);
	}

	/** A point's mark: a square {@code r} either side of it. */
	private void mark(GuiGraphicsExtractor graphics, int x, int z, int r, int fill, int edge) {
		int cx = sx(x + 0.5), cy = sy(z + 0.5);
		graphics.fill(cx - r - 1, cy - r - 1, cx + r + 1, cy + r + 1, edge);
		graphics.fill(cx - r, cy - r, cx + r, cy + r, fill);
	}

	/** A sighting's mark: a diamond {@code r} either side of the point, edged. */
	private void diamond(GuiGraphicsExtractor graphics, int x, int z, int r, int fill, int edge) {
		int cx = sx(x + 0.5), cy = sy(z + 0.5);
		if (cx + r < mapX0() || cx - r > mapX1() || cy + r < mapY0() || cy - r > mapY1()) {
			return;
		}
		for (int dy = -r - 1; dy <= r + 1; dy++) {
			int half = r + 1 - Math.abs(dy);
			graphics.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, edge);
		}
		for (int dy = -r; dy <= r; dy++) {
			int half = r - Math.abs(dy);
			graphics.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, fill);
		}
	}

	/** A line {@code t} pixels thick from (ax, ay) to (bx, by), on screen. */
	private void segment(GuiGraphicsExtractor graphics, int ax, int ay, int bx, int by, int t, int colour) {
		if (Math.max(ax, bx) < mapX0() - t || Math.min(ax, bx) > mapX1() + t || Math.max(ay, by) < mapY0() - t || Math.min(ay, by) > mapY1() + t) {
			return;
		}
		int h = t / 2;
		if (ax == bx || ay == by) {
			graphics.fill(Math.min(ax, bx) - h, Math.min(ay, by) - h, Math.max(ax, bx) - h + t, Math.max(ay, by) - h + t, colour);
			return;
		}
		int dx = bx - ax, dy = by - ay;
		int steps = Math.min(MOST_STEPS, Math.max(Math.abs(dx), Math.abs(dy)) / Math.max(1, t / 2));
		for (int i = 0; i <= steps; i++) {
			int x = ax + dx * i / Math.max(1, steps), y = ay + dy * i / Math.max(1, steps);
			graphics.fill(x - h, y - h, x - h + t, y - h + t, colour);
		}
	}

	/** A line's or marker's colour by its kind; a kind with none of its own is drawn white. */
	static int lineColour(String kind) {
		return switch (kind) {
			case "road" -> 0xFFC8A870;
			case "wall" -> 0xFFB8B8B8;
			case "street" -> 0xFFE0D0B0;
			// (ScoutReports) what a patrol saw: camps red-brown, raids and war parties red, the dead green-grey, great foes purple
			case "scout_raid", "scout_war_party" -> 0xFFE04040;
			case "scout_soldiers" -> 0xFFE08040;
			case "scout_horde" -> 0xFF8AA070;
			case "scout_boss" -> 0xFFB060E0;
			default -> kind.startsWith("scout_camp") ? 0xFFC0703A : 0xFFFFFFFF;
		};
	}

	/** A street's colour by its state: laid, being laid, waiting (faint), being planned (fainter), or with no way (red). */
	private static int streetColour(TownPlanNet.Street s) {
		int base = lineColour("street") & 0x00FFFFFF;
		return switch (s.state()) {
			case TownPlanNet.STREET_LAID -> 0xFF000000 | base;
			case TownPlanNet.STREET_LAYING -> 0xC0000000 | Ui.GOLD & 0x00FFFFFF;
			case TownPlanNet.STREET_WAITING -> 0x90000000 | base;
			case TownPlanNet.STREET_FAILED -> 0xC0000000 | Ui.BAD & 0x00FFFFFF;
			default -> 0x60000000 | base;
		};
	}

	/** A street's colour by its state: laid, being laid, waiting (faint), being planned (fainter), or with no way (red). */
	private static int streetColour(TownPlanNet.Street s) {
		int base = lineColour("street") & 0x00FFFFFF;
		return switch (s.state()) {
			case TownPlanNet.STREET_LAID -> 0xFF000000 | base;
			case TownPlanNet.STREET_LAYING -> 0xC0000000 | Ui.GOLD & 0x00FFFFFF;
			case TownPlanNet.STREET_WAITING -> 0x90000000 | base;
			case TownPlanNet.STREET_FAILED -> 0xC0000000 | Ui.BAD & 0x00FFFFFF;
			default -> 0x60000000 | base;
		};
	}

	/** A footprint's fill and edge by its kind. */
	private static int[] boxStyle(String kind) {
		return switch (kind) {
			case "built" -> new int[] {0x66D8C8A0, 0xFFE8D8B0};
			case "ruin" -> new int[] {0x447A5A40, 0xFF8A6A50};
			case "project" -> new int[] {0x55FFD54A, Ui.GOLD};
			case "wall", "gate" -> new int[] {0xAA8A8A8A, 0xFFC0C0C0};
			default -> new int[] {0x40FFFFFF, 0xFFFFFFFF};
		};
	}

	// ---- the side ---------------------------------------------------------------------------------------------------

	/** The picked plot (and what may go on it), or what the builders are putting up. Returns the item under the mouse, if any. */
	private ItemStack side(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int x = sideX(), w = SIDE, y = sectionY();
		ItemStack tip = ItemStack.EMPTY;
		if (this.open.editable() && this.mode == Mode.STREET) {
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.town_plan.street.new"), x, y, w, ACCENT);
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.town_plan.street.points", this.draft.size(), TownPlanNet.STREET_POINTS), x,
				y + 11, w, Ui.TEXT);
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.town_plan.street.length", (int)Math.round(draftLength())), x, y + 22, w,
				Ui.DIM);
			return tip;
		}
		TownPlanNet.Street picked = street(this.pickedStreet);
		if (picked != null && plot(this.picked) == null) {
			Ui.line(graphics, this.font, streetName(picked), x, y, w, ACCENT);
			Ui.line(graphics, this.font, streetState(picked), x, y + 11, w, Ui.TEXT);
			Ui.line(graphics, this.font, Component.translatable(picked.drawn() ? "gui.jaymoskingdoms.town_plan.street.by_lords"
				: "gui.jaymoskingdoms.town_plan.street.by_town"), x, y + 22, w, Ui.DIM);
			return tip;
		}
		TownPlanNet.Plot plot = plot(this.picked);
		if (plot != null) {
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.town_plan.plot", plot.id(), plot.width(), plot.depth()), x, y, w, ACCENT);
			Component what = plot.building().isEmpty() ? Component.translatable("message.jaymoskingdoms.plot.anything") : buildingName(plot.building());
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.town_plan.going_up", what), x, y + 11, w, Ui.TEXT);
			Ui.line(graphics, this.font, plotState(plot), x, y + 22, w, Ui.DIM);
			if (this.choices != null && this.choicesFor == plot.id()) {
				int top = choicesY(), rows = choiceRows();
				Ui.well(graphics, x - 1, top - 1, w + 2, rows * ROW + 2);
				int hover = choiceAt(mouseX, mouseY);
				for (int i = this.choiceScroll; i <= this.choices.size() && i < this.choiceScroll + rows; i++) {
					int ry = top + (i - this.choiceScroll) * ROW;
					graphics.fill(x, ry, x + w, ry + ROW - 1, i == hover ? Ui.ROW_HOVER : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
					Component label = i == 0 ? Component.translatable("gui.jaymoskingdoms.town_plan.builders_decide") : buildingName(this.choices.get(i - 1));
					Ui.line(graphics, this.font, label, x + 3, ry + 2, w - 8, i == 0 ? Ui.DIM : Ui.TEXT);
				}
				if (this.choices.isEmpty()) {
					Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.town_plan.none_fit"), x + 3, top + ROW + 2, w - 6, Ui.HINT);
				}
				Ui.scrollbar(graphics, x + w - 2, top, rows * ROW, rows, this.choices.size() + 1, this.choiceScroll);
			}
			return tip;
		}
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.town_plan.at_work"), x, y, w, ACCENT);
		y += 12;
		if (this.open.works().isEmpty()) {
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.town_plan.idle"), x, y, w, Ui.DIM);
			if (!this.open.next().isEmpty()) {
				Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.town_plan.next", buildingName(this.open.next())), x, y + 11, w, Ui.DIM);
			}
			return tip;
		}
		for (TownPlanNet.Work work : this.open.works()) {
			if (y + 11 + 6 + 11 + ICON > mapY1()) {
				break;
			}
			Ui.line(graphics, this.font, buildingName(work.entry()), x, y, w - 30, Ui.TEXT);
			Ui.lineRight(graphics, this.font, Component.literal(work.percent() + "%"), x + w, y, 28, Ui.DIM);
			Ui.bar(graphics, x, y + 10, w, 3, work.percent() / 100.0F, work.state() == TownPlanNet.GOING ? Ui.GOOD : work.state() == TownPlanNet.SHORT ? Ui.GOLD
				: Ui.BAD);
			Component state = Component.translatable("message.jaymoskingdoms.project.stage." + work.stage()).copy().append(", ")
				.append(Component.translatable(work.state() == TownPlanNet.GOING ? "gui.jaymoskingdoms.town_plan.work.going"
					: work.state() == TownPlanNet.SHORT ? "gui.jaymoskingdoms.town_plan.work.short" : "gui.jaymoskingdoms.town_plan.work.paused"));
			Ui.line(graphics, this.font, state, x, y + 16, w, Ui.DIM);
			int ix = x, iy = y + 27;
			for (TownPlanNet.Need n : work.needs()) {
				if (ix + ICON > x + w) {
					break;
				}
				Ui.well(graphics, ix - 1, iy - 1, ICON, ICON);
				graphics.item(n.item(), ix, iy);
				String count = n.count() > 999 ? (n.count() / 1000) + "k" : Integer.toString(n.count());
				graphics.text(this.font, Component.literal(count), ix + 17 - this.font.width(count), iy + 9, Ui.TEXT);
				if (Ui.over(mouseX, mouseY, ix, iy, 16, 16)) {
					tip = n.item();
				}
				ix += ICON + 4;
			}
			y += 27 + ICON + 6;
		}
		return tip;
	}

	private static Component buildingName(String id) {
		return Component.translatableWithFallback("building.jaymoskingdoms." + id, id);
	}

	/** The street being drawn's length along its points (blocks). */
	private double draftLength() {
		double len = 0;
		for (int i = 1; i < this.draft.size(); i++) {
			len += Math.hypot(this.draft.get(i)[0] - this.draft.get(i - 1)[0], this.draft.get(i)[1] - this.draft.get(i - 1)[1]);
		}
		return len;
	}

	/** "Street" or "Main street", and its width. */
	private static Component streetName(TownPlanNet.Street s) {
		return Component.translatable(s.width() >= TownPlanNet.STREET_WIDE ? "gui.jaymoskingdoms.town_plan.street.main" : "gui.jaymoskingdoms.town_plan.street.plain",
			s.width());
	}

	/** Where a street stands, in words: its way being found, waiting, being laid (how far), laid, or why it has no way. */
	private static Component streetState(TownPlanNet.Street s) {
		return switch (s.state()) {
			case TownPlanNet.STREET_WAITING -> Component.translatable("gui.jaymoskingdoms.town_plan.street.waiting", s.percent());
			case TownPlanNet.STREET_LAYING -> Component.translatable("gui.jaymoskingdoms.town_plan.street.laying", s.percent());
			case TownPlanNet.STREET_LAID -> Component.translatable("gui.jaymoskingdoms.town_plan.street.laid");
			case TownPlanNet.STREET_FAILED -> Component.translatable("gui.jaymoskingdoms.town_plan.street.failed." + Mth.clamp(s.problem(), 1, 4));
			default -> Component.translatable("gui.jaymoskingdoms.town_plan.street.routing");
		};
	}

	private static Component plotState(TownPlanNet.Plot plot) {
		return Component.translatable(plot.state() == TownPlanNet.BUILT ? "message.jaymoskingdoms.plot.built"
			: plot.state() == TownPlanNet.BUILDING ? "message.jaymoskingdoms.plot.building" : "message.jaymoskingdoms.plot.waiting");
	}

	// ---- what's under the mouse -------------------------------------------------------------------------------------

	private record Hover(Component title, List<Component> lines) {
	}

	private @Nullable Hover hoverAt(int mouseX, int mouseY) {
		TownPlanNet.Open o = this.open;
		int x = blockX(mouseX), z = blockZ(mouseY);
		List<Component> lines = new ArrayList<>();
		long chunk = new ChunkPos(x >> 4, z >> 4).pack();
		Component land = this.claims.contains(chunk) ? Component.translatable("gui.jaymoskingdoms.town_plan.land", o.name())
			: this.claimable.contains(chunk) ? Component.translatable("gui.jaymoskingdoms.town_plan.claimable", o.claimCost())
			: Component.translatable("gui.jaymoskingdoms.town_plan.outside");
		Component where = Component.literal(x + ", " + z).withColor(Ui.HINT);
		// the seat, the storehouse and marks first: they're small
		double near = Math.max(1.5, 5.0 / this.zoom);
		if (Math.abs(x - o.seatX()) <= near && Math.abs(z - o.seatZ()) <= near) {
			return new Hover(Component.translatable("gui.jaymoskingdoms.town_plan.seat"), List.of(land, where));
		}
		if (o.store().isPresent() && Math.abs(x - o.store().get().getX()) <= near && Math.abs(z - o.store().get().getZ()) <= near) {
			return new Hover(Component.translatable("gui.jaymoskingdoms.town_plan.store"), List.of(land, where));
		}
		for (TownPlanNet.Marker m : o.markers()) {
			if (Math.abs(x - m.x()) <= near && Math.abs(z - m.z()) <= near) {
				if (m.kind().startsWith("scout_") && this.minecraft.level != null) {
					// (ScoutReports) when the patrol saw it
					lines.add(Component.translatable("gui.jaymoskingdoms.town_plan.scout_seen",
						CompanionsScreen.wordAgo(this.minecraft.level.getGameTime() - m.time())).withColor(Ui.DIM));
				}
				lines.add(where);
				return new Hover(Component.translatableWithFallback("gui.jaymoskingdoms.town_plan.marker." + m.kind(), m.kind()), lines);
			}
		}
		TownPlanNet.Plot plot = plotAt(x, z);
		if (plot != null) {
			Component what = plot.building().isEmpty() ? Component.translatable("message.jaymoskingdoms.plot.anything") : buildingName(plot.building());
			lines.add(Component.translatable("gui.jaymoskingdoms.town_plan.going_up", what));
			lines.add(plotState(plot));
			lines.add(where);
			return new Hover(Component.translatable("gui.jaymoskingdoms.town_plan.plot", plot.id(), plot.width(), plot.depth()), lines);
		}
		for (TownPlanNet.Box b : o.boxes()) {
			if (x >= b.x0() && x <= b.x1() && z >= b.z0() && z <= b.z1()) {
				switch (b.kind()) {
					case "project" -> {
						for (TownPlanNet.Work wk : o.works()) {
							if (wk.x0() == b.x0() && wk.z0() == b.z0()) {
								lines.add(Component.translatable("gui.jaymoskingdoms.town_plan.going_up_done", wk.percent()));
							}
						}
						if (lines.isEmpty()) {
							lines.add(Component.translatable("gui.jaymoskingdoms.town_plan.box.project"));
						}
					}
					case "ruin" -> lines.add(Component.translatable("gui.jaymoskingdoms.town_plan.box.ruin"));
					case "wall", "gate" -> lines.add(Component.translatable("gui.jaymoskingdoms.town_plan.box.wall"));
					default -> {
					}
				}
				lines.add(where);
				return new Hover(buildingName(b.label()), lines);
			}
		}
		TownPlanNet.Street street = streetAt(x + 0.5, z + 0.5);
		if (street != null) {
			lines.add(streetState(street));
			lines.add(Component.translatable(street.drawn() ? "gui.jaymoskingdoms.town_plan.street.by_lords" : "gui.jaymoskingdoms.town_plan.street.by_town")
				.withColor(Ui.HINT));
			lines.add(where);
			return new Hover(streetName(street), lines);
		}
		for (TownPlanNet.Line line : o.lines()) {
			if (nearLine(line, x + 0.5, z + 0.5, Math.max(1.5, 3.0 / this.zoom))) {
				lines.add(land);
				lines.add(where);
				return new Hover(Component.translatableWithFallback("gui.jaymoskingdoms.town_plan.line." + line.kind(), line.kind()), lines);
			}
		}
		lines.add(where);
		return new Hover(land, lines);
	}

	/** Point (x, z) is within {@code reach} blocks of {@code line}. */
	private static boolean nearLine(TownPlanNet.Line line, double x, double z, double reach) {
		int[] p = line.points();
		int n = p.length / 2;
		int segments = line.closed() ? n : n - 1;
		for (int i = 0; i < segments; i++) {
			int j = (i + 1) % n;
			double ax = p[i * 2] + 0.5, az = p[i * 2 + 1] + 0.5, bx = p[j * 2] + 0.5, bz = p[j * 2 + 1] + 0.5;
			double dx = bx - ax, dz = bz - az, len = dx * dx + dz * dz;
			double t = len == 0 ? 0 : Mth.clamp(((x - ax) * dx + (z - az) * dz) / len, 0.0, 1.0);
			double ex = ax + t * dx - x, ez = az + t * dz - z;
			if (ex * ex + ez * ez <= reach * reach) {
				return true;
			}
		}
		return false;
	}
}
