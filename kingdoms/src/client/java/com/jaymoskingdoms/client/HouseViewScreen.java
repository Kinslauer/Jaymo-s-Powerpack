package com.jaymoskingdoms.client;

import com.jaymoskingdoms.HousePlanner;
import com.jaymoskingdoms.HouseView;
import com.jaymoskingdoms.client.ui.FlatButton;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * Seeing a building before you pay for it ({@link HouseView}). Two ways in:
 * <ul>
 * <li>The builders' hire screen: what the crew can put up for you on the left, each with its size, and under the list the
 * one picked, its blocks and price; on the right it stands as a model. Hire it with the buttons below, bringing the wood
 * and stone yourself or having the town's stores supply them (a promised house: the town pays, one button).</li>
 * <li>The mason's table's Look: one design or pattern book, the same view, Back to the table.</li>
 * </ul>
 * Drag the model to turn it and tilt it, scroll on it to come closer; the arrows under it cut it open a floor at a time
 * (a layer at a time when no floors are found), down to the ground floor's rooms and back up to the whole house.
 *
 * <p>Plan your own ({@link HousePlanner}): where the town's builders know styles of their own, the list gives way to the
 * planner: a style, a size and a number of floors, the rooms wanted, a garden, or Surprise me for one the crew rolls. Each
 * change is drawn and priced by the builders and stands in the view; it is hired with the same buttons.
 */
final class HouseViewScreen extends Screen {
	static final int PAD = 8, HEADER = 30, ROW = 12, GAP = 4, BUTTON_H = 16, LIST_W = 150, DETAIL_H = 44, MIN_VIEW = 80;
	/** The builders' accent: fresh-sawn oak. */
	static final int ACCENT = 0xFFC8A06A;
	/** How the model first stands: turned to a corner, looked down on. */
	static final float YAW = 225.0F, PITCH = 30.0F, MIN_PITCH = -10.0F, MAX_PITCH = 89.0F;
	/** Degrees turned per pixel dragged; how much a scroll brings it closer; the closest and furthest. */
	static final float TURN = 0.8F, ZOOM_STEP = 1.12F, MIN_ZOOM = 0.5F, MAX_ZOOM = 3.0F;
	/** The model fills this share of the view at zoom 1. */
	static final float FILL = 0.9F;
	/** The furthest a point of the model may sit from the middle, in the picture's pixels (its depth range is 1000 each way). */
	static final float DEPTH_ROOM = 950.0F;

	/** The hire offer shown (null: the mason's table's Look). */
	private final HouseView.@Nullable Hire hire;
	private final @Nullable Screen parent;
	private final @Nullable HouseModel[] models;
	private final boolean[] asked;
	private @Nullable HouseModel look;
	private int picked, scroll, cutIndex = -1;
	private float yaw = YAW, pitch = PITCH, zoom = 1.0F;
	private boolean dragging;
	/** Planning your own house instead of picking from the list. */
	private boolean planning;
	private final List<HousePlanner.Style> styles = new ArrayList<>();
	private int style, size = HousePlanner.Size.MEDIUM.ordinal(), floors = 2;
	private final EnumSet<HousePlanner.Room> rooms = EnumSet.of(HousePlanner.Room.KITCHEN);
	private boolean garden = true, cellar, mine;
	/** The builders' last price for a planned house, and its model. */
	private HouseView.@Nullable Quote quote;
	private @Nullable HouseModel planned;
	/** Plans sent and not yet priced; how many of them come before the Surprise me asked for (its answer sets the controls). */
	private int unanswered, beforeSurprise;
	private boolean surprising;

	private HouseViewScreen(HouseView.Hire hire) {
		super(hire.title());
		this.hire = hire;
		this.parent = null;
		this.models = new HouseModel[hire.rows().size()];
		this.asked = new boolean[hire.rows().size()];
		for (String key : hire.styles()) {
			HousePlanner.Style st = HousePlanner.Style.of(key);
			if (st != null) {
				this.styles.add(st);
			}
		}
		// nothing on the list: straight to the planner
		this.planning = hire.rows().isEmpty() && !this.styles.isEmpty();
	}

	private HouseViewScreen(HouseModel look, @Nullable Screen parent) {
		super(look.title);
		this.hire = null;
		this.parent = parent;
		this.models = new HouseModel[0];
		this.asked = new boolean[0];
		this.look = look;
	}

	static void register() {
		HouseViewRenderer.register();
		ClientPlayNetworking.registerGlobalReceiver(HouseView.Hire.TYPE, (payload, context) -> context.client().gui.setScreen(new HouseViewScreen(payload)));
		ClientPlayNetworking.registerGlobalReceiver(HouseView.Model.TYPE, (payload, context) -> {
			Minecraft mc = context.client();
			HouseModel model = HouseModel.of(payload);
			Screen now = mc.gui.screen();
			if (payload.token() == HouseView.LOOK) {
				mc.gui.setScreen(new HouseViewScreen(model, now instanceof HouseViewScreen v ? v.parent : now));
			} else if (now instanceof HouseViewScreen v && v.hire != null && v.hire.token() == payload.token()) {
				v.got(payload.index(), model);
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(HouseView.Quote.TYPE, (payload, context) -> {
			if (context.client().gui.screen() instanceof HouseViewScreen v && v.hire != null && v.hire.token() == payload.token()) {
				v.quoted(payload);
			}
		});
	}

	private void got(int index, HouseModel model) {
		if (index == HouseView.PLANNED) {
			this.planned = model;
			this.cutIndex = -1;
		} else if (index >= 0 && index < this.models.length) {
			this.models[index] = model;
			if (index == this.picked) {
				this.cutIndex = -1;
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		if (this.parent != null) {
			this.minecraft.gui.setScreen(this.parent);
		} else {
			super.onClose();
		}
	}

	private void send(int action, int index) {
		if (this.hire != null) {
			ClientPlayNetworking.send(new HouseView.Act(this.hire.token(), action, index));
		}
	}

	private @Nullable HouseModel model() {
		if (this.hire == null) {
			return this.look;
		}
		if (this.planning) {
			return this.planned;
		}
		return this.picked < this.models.length ? this.models[this.picked] : null;
	}

	private HouseView.@Nullable Row row() {
		if (this.planning) {
			// only the price of the plan as it stands now can be hired
			HousePlanner.Spec spec = spec();
			return this.quote != null && spec != null && this.quote.spec().equals(spec.id()) && !this.surprising ? this.quote.row() : null;
		}
		return this.hire != null && this.picked < this.hire.rows().size() ? this.hire.rows().get(this.picked) : null;
	}

	/** Pick row {@code i}: its model asked for if it hasn't been, and shown whole from the corner. */
	private void pick(int i) {
		this.picked = i;
		this.cutIndex = -1;
		this.yaw = YAW;
		this.pitch = PITCH;
		this.zoom = 1.0F;
		if (i < this.asked.length && !this.asked[i]) {
			this.asked[i] = true;
			send(HouseView.SHOW, i);
		}
	}

	// ---- the planner ----------------------------------------------------------------------------------------------

	/** The house the planner's controls ask for, or null when the builders know no styles. */
	private HousePlanner.@Nullable Spec spec() {
		if (this.styles.isEmpty()) {
			return null;
		}
		return new HousePlanner.Spec(this.styles.get(Mth.clamp(this.style, 0, this.styles.size() - 1)), HousePlanner.Size.values()[this.size], this.floors,
			this.rooms, this.garden, this.cellar, this.mine && this.hire != null && this.hire.miners());
	}

	/** The most floors the style picked can have (a longhouse two, a burrow one). */
	private int mostFloors() {
		HousePlanner.Spec spec = spec();
		return spec == null ? 1 : HousePlanner.floors(new HousePlanner.Spec(spec.style(), spec.size(), HousePlanner.MOST_FLOORS, spec.rooms(), spec.garden()));
	}

	/** Asks the builders to draw and price the plan as it stands (or, {@code surprise}, one of their own choosing). */
	private void plan(boolean surprise) {
		HousePlanner.Spec spec = spec();
		if (this.hire == null || spec == null) {
			return;
		}
		if (surprise) {
			this.beforeSurprise = this.unanswered;
			this.surprising = true;
		}
		this.unanswered++;
		ClientPlayNetworking.send(new HouseView.Plan(this.hire.token(), spec.id(), surprise));
	}

	/** A change to the plan: drawn again, the buttons rebuilt with its labels. */
	private void changed() {
		this.floors = Mth.clamp(this.floors, 1, mostFloors());
		plan(false);
		rebuildWidgets();
	}

	/** The builders' price for a plan; a Surprise me's answer sets the controls to the house they rolled. */
	private void quoted(HouseView.Quote q) {
		this.unanswered = Math.max(0, this.unanswered - 1);
		if (this.surprising) {
			if (this.beforeSurprise > 0) {
				this.beforeSurprise--;
				return;
			}
			this.surprising = false;
			HousePlanner.Spec spec = HousePlanner.Spec.parse(q.spec());
			if (spec != null && this.styles.contains(spec.style())) {
				this.style = this.styles.indexOf(spec.style());
				this.size = spec.size().ordinal();
				this.floors = spec.floors();
				this.rooms.clear();
				this.rooms.addAll(spec.rooms());
				this.garden = spec.garden();
				this.cellar = spec.cellar();
				this.mine = spec.mine();
			}
		}
		this.quote = q;
		rebuildWidgets();
	}

	private void planning(boolean on) {
		this.planning = on;
		this.cutIndex = -1;
		this.yaw = YAW;
		this.pitch = PITCH;
		this.zoom = 1.0F;
		if (on && this.quote == null) {
			plan(false);
		}
		rebuildWidgets();
	}

	private static Component plannerText(String key, Object... args) {
		return Component.translatable("gui.jaymoskingdoms.house_planner." + key, args);
	}

	/** One of the planner's steppers: back, its value, on; {@code step} turns it. */
	private void stepper(int x, int y, Component value, Component tip, java.util.function.IntConsumer step) {
		addRenderableWidget(FlatButton.builder(Component.literal("◀"), b -> step.accept(-1)).bounds(x, y, 16, BUTTON_H).build());
		addRenderableWidget(FlatButton.builder(Component.literal("▶"), b -> step.accept(1)).bounds(x + LIST_W - 16, y, 16, BUTTON_H).build());
		Button label = FlatButton.builder(value, b -> step.accept(1)).bounds(x + 16 + 2, y, LIST_W - 2 * 16 - 4, BUTTON_H).build();
		Ui.tip(label, Ui.tipOf(value, tip));
		addRenderableWidget(label);
	}

	/** The planner's controls down the left, where the list stands otherwise. */
	private void planner() {
		HousePlanner.Spec spec = spec();
		if (spec == null) {
			return;
		}
		int x = left() + PAD, y = listTop(), step = BUTTON_H + 2, half = (LIST_W - GAP) / 2;
		String styleKey = spec.style().key();
		stepper(x, y, Component.translatable("house_planner.jaymoskingdoms.style." + styleKey), Component.translatable("house_planner.jaymoskingdoms.style."
			+ styleKey + ".tip"), d -> {
				this.style = Math.floorMod(this.style + d, this.styles.size());
				changed();
			});
		int[] foot = HousePlanner.footprint(spec);
		String sizeKey = spec.size().name().toLowerCase(java.util.Locale.ROOT);
		stepper(x, y + step, plannerText("size", Component.translatable("house_planner.jaymoskingdoms.size." + sizeKey), foot[0], foot[1]), plannerText("size.tip"),
			d -> {
				this.size = Math.floorMod(this.size + d, HousePlanner.Size.values().length);
				changed();
			});
		int most = mostFloors();
		stepper(x, y + 2 * step, plannerText(most == 1 ? "floor" : "floors", Math.min(this.floors, most)), plannerText(most < HousePlanner.MOST_FLOORS
			? "floors.most" : "floors.tip", most), d -> {
				this.floors = Math.floorMod(this.floors - 1 + d, most) + 1;
				changed();
			});
		// the rooms that can be asked for (a hall and a bedroom come in every house), two to a row
		int i = 0;
		for (HousePlanner.Room room : HousePlanner.Room.values()) {
			if (room.always()) {
				continue;
			}
			boolean on = this.rooms.contains(room);
			Component name = Component.translatable("house_planner.jaymoskingdoms.room." + room.key());
			Component label = on ? Component.literal("✔ ").append(name) : name;
			FlatButton b = FlatButton.builder(label, btn -> {
				if (!this.rooms.remove(room)) {
					this.rooms.add(room);
				}
				changed();
			}).bounds(x + (i % 2) * (half + GAP), y + (3 + i / 2) * step, half, BUTTON_H).build();
			if (on) {
				b.accent(ACCENT);
			}
			Ui.tip(b, Ui.tipOf(name, Component.translatable("house_planner.jaymoskingdoms.room." + room.key() + ".tip")));
			addRenderableWidget(b);
			i++;
		}
		int gy = y + (3 + (i + 1) / 2) * step;
		Component gardenLabel = plannerText(this.garden ? "garden.on" : "garden.off");
		Button g = FlatButton.builder(gardenLabel, b -> {
			this.garden = !this.garden;
			changed();
		}).bounds(x, gy, half, BUTTON_H).build();
		Ui.tip(g, Ui.tipOf(gardenLabel, plannerText("garden.tip")));
		addRenderableWidget(g);
		// a cellar under it (not on stilts), and the town's miners' mine down from that (where the town has miners)
		boolean cellarOk = HousePlanner.Spec.cellarFor(spec.style()), mineOk = cellarOk && this.hire.miners();
		Component cellarLabel = plannerText(spec.cellar() ? "cellar.on" : "cellar.off");
		FlatButton c = FlatButton.builder(cellarLabel, b -> {
			this.cellar = !spec.cellar();
			if (!this.cellar) {
				this.mine = false;
			}
			changed();
		}).bounds(x + half + GAP, gy, half, BUTTON_H).build();
		c.active = cellarOk;
		if (spec.cellar()) {
			c.accent(ACCENT);
		}
		Ui.tip(c, Ui.tipOf(cellarLabel, plannerText(cellarOk ? "cellar.tip" : "cellar.stilts")));
		addRenderableWidget(c);
		Component mineLabel = plannerText(spec.mine() ? "mine.on" : "mine.off");
		FlatButton mineButton = FlatButton.builder(mineLabel, b -> {
			this.mine = !spec.mine();
			if (this.mine) {
				this.cellar = true;
			}
			changed();
		}).bounds(x, gy + step, half, BUTTON_H).build();
		mineButton.active = mineOk;
		if (spec.mine()) {
			mineButton.accent(ACCENT);
		}
		Ui.tip(mineButton, Ui.tipOf(mineLabel, plannerText(!cellarOk ? "cellar.stilts" : mineOk ? "mine.tip" : "mine.no_miners")));
		addRenderableWidget(mineButton);
		Component surprise = plannerText("surprise");
		Button roll = FlatButton.builder(surprise, b -> plan(true)).bounds(x + half + GAP, gy + step, half, BUTTON_H).build();
		Ui.tip(roll, Ui.tipOf(surprise, plannerText("surprise.tip")));
		addRenderableWidget(roll);
	}

	/** Where the planner's price and notes start (under its controls). */
	private int plannerDetailsY() {
		int controls = 3 + (int)java.util.Arrays.stream(HousePlanner.Room.values()).filter(r -> !r.always()).count() / 2 + 2;
		return listTop() + controls * (BUTTON_H + 2) + 2;
	}

	// ---- layout ---------------------------------------------------------------------------------------------------

	private int panelW() {
		return Math.min(this.hire != null ? 440 : 300, this.width - 8);
	}

	private int panelH() {
		return Math.min(this.hire != null ? 280 : 240, this.height - 8);
	}

	private int left() {
		return (this.width - panelW()) / 2;
	}

	private int top() {
		return (this.height - panelH()) / 2;
	}

	/** The bottom button row. */
	private int buttonsY() {
		return top() + panelH() - PAD - BUTTON_H;
	}

	/** The view's box: x, y, w, h. */
	private int[] view() {
		int x = this.hire != null ? left() + PAD + LIST_W + GAP : left() + PAD;
		int y = top() + HEADER;
		int w = left() + panelW() - PAD - x;
		int h = Math.max(MIN_VIEW, buttonsY() - GAP - BUTTON_H - GAP - y);
		return new int[] {x, y, w, h};
	}

	private int listTop() {
		return top() + HEADER;
	}

	private int rows() {
		return Math.max(2, (buttonsY() - GAP - DETAIL_H - GAP - listTop()) / ROW);
	}

	@Override
	protected void init() {
		if (this.hire != null && !this.planning && !this.hire.rows().isEmpty() && !this.asked[Math.min(this.picked, this.asked.length - 1)]) {
			pick(Math.min(this.picked, this.hire.rows().size() - 1));
		}
		int[] v = view();
		int fy = v[1] + v[3] + GAP;
		// the cut: down a floor, up a floor
		addRenderableWidget(FlatButton.builder(Component.literal("▼"), b -> cut(-1)).bounds(v[0], fy, 20, BUTTON_H).build());
		addRenderableWidget(FlatButton.builder(Component.literal("▲"), b -> cut(1)).bounds(v[0] + v[2] - 20, fy, 20, BUTTON_H).build());
		int by = buttonsY(), x = left() + PAD, w = panelW() - 2 * PAD;
		if (this.hire == null) {
			addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.house_view.back"), b -> onClose()).bounds(x + w - 80, by, 80,
				BUTTON_H).build());
			return;
		}
		if (this.planning) {
			planner();
		}
		HouseView.Row row = row();
		// Plan your own / From the list, beside Back, where the builders know styles of their own
		int back = 60, own = this.styles.isEmpty() ? 0 : 84;
		int room = w - back - GAP - (own > 0 ? own + GAP : 0), bw = this.hire.gift() ? room : (room - GAP) / 2;
		if (own > 0) {
			Component label = Component.translatable(this.planning ? "gui.jaymoskingdoms.house_planner.list" : "gui.jaymoskingdoms.house_planner.own");
			Button b = FlatButton.builder(label, btn -> planning(!this.planning)).bounds(x + w - back - GAP - own, by, own, BUTTON_H).build();
			b.active = !this.planning || !this.hire.rows().isEmpty();
			Ui.tip(b, Ui.tipOf(label, Component.translatable(this.planning ? "gui.jaymoskingdoms.house_planner.list.tip" : "gui.jaymoskingdoms.house_planner.own.tip")));
			addRenderableWidget(b);
		}
		if (this.hire.gift()) {
			Button take = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.house_view.take"), b -> hire(HouseView.BUY)).bounds(x, by, bw, BUTTON_H)
				.build();
			take.active = row != null;
			tip(take, "take");
			addRenderableWidget(take);
		} else {
			Button bring = FlatButton.builder(row == null ? Component.translatable("gui.jaymoskingdoms.house_view.bring_none")
				: Component.translatable("gui.jaymoskingdoms.house_view.bring", row.wood(), row.stone()), b -> hire(HouseView.BRING)).bounds(x, by, bw, BUTTON_H)
				.build();
			bring.active = row != null;
			tip(bring, "bring");
			addRenderableWidget(bring);
			Button buy = FlatButton.builder(row == null ? Component.translatable("gui.jaymoskingdoms.house_view.buy_none")
				: Component.translatable("gui.jaymoskingdoms.house_view.buy", row.bought()), b -> hire(HouseView.BUY)).bounds(x + bw + GAP, by, bw, BUTTON_H)
				.build();
			buy.active = row != null;
			tip(buy, "buy");
			addRenderableWidget(buy);
		}
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.house_view.back"), b -> {
			send(HouseView.BACK, 0);
			super.onClose();
		}).bounds(x + w - back, by, back, BUTTON_H).build());
	}

	private static void tip(Button button, String key) {
		Ui.tip(button, Ui.tipOf(button.getMessage(), Component.translatable("gui.jaymoskingdoms.house_view." + key + ".tip")));
	}

	private void hire(int action) {
		if (row() != null) {
			send(action, this.planning ? HouseView.PLANNED : this.picked);
			super.onClose();
		}
	}

	/** The cut shown (an index into the model's cuts; the last is the whole building). */
	private int cutIndex(HouseModel m) {
		return this.cutIndex < 0 || this.cutIndex >= m.cuts.length ? m.cuts.length - 1 : this.cutIndex;
	}

	private void cut(int step) {
		HouseModel m = model();
		if (m != null && m.cuts.length > 0) {
			this.cutIndex = Mth.clamp(cutIndex(m) + step, 0, m.cuts.length - 1);
		}
	}

	// ---- input ----------------------------------------------------------------------------------------------------

	private boolean inView(double mx, double my) {
		int[] v = view();
		return mx >= v[0] && mx < v[0] + v[2] && my >= v[1] && my < v[1] + v[3];
	}

	/** The list row under the mouse, or -1. */
	private int rowAt(double mx, double my) {
		if (this.hire == null || this.planning) {
			return -1;
		}
		int x = left() + PAD, top = listTop();
		if (mx < x || mx >= x + LIST_W || my < top || my >= top + rows() * ROW) {
			return -1;
		}
		int i = this.scroll + (int)((my - top) / ROW);
		return i < this.hire.rows().size() ? i : -1;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int i = rowAt(event.x(), event.y());
		if (i >= 0) {
			if (i != this.picked) {
				pick(i);
				rebuildWidgets();
			}
			return true;
		}
		if (event.button() == 0 && inView(event.x(), event.y())) {
			this.dragging = true;
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		this.dragging = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (this.dragging) {
			this.yaw = (this.yaw + (float)dx * TURN) % 360.0F;
			this.pitch = Mth.clamp(this.pitch + (float)dy * TURN, MIN_PITCH, MAX_PITCH);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		if (inView(mx, my)) {
			this.zoom = Mth.clamp(this.zoom * (float)Math.pow(ZOOM_STEP, scrollY), MIN_ZOOM, MAX_ZOOM);
			return true;
		}
		if (this.hire != null && !this.planning && mx < left() + PAD + LIST_W) {
			this.scroll = Mth.clamp(this.scroll - (int)Math.signum(scrollY), 0, Math.max(0, this.hire.rows().size() - rows()));
			return true;
		}
		return super.mouseScrolled(mx, my, scrollX, scrollY);
	}

	// ---- drawing --------------------------------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x0 = left(), y0 = top(), w = panelW();
		Ui.panel(graphics, x0, y0, w, panelH(), ACCENT);
		Component how = Component.translatable("gui.jaymoskingdoms.house_view.how");
		int hw = Math.min(this.font.width(how), w / 2);
		Ui.lineRight(graphics, this.font, how, x0 + w - PAD, y0 + 7, hw, Ui.HINT);
		Ui.line(graphics, this.font, this.title, x0 + PAD, y0 + 7, w - 3 * PAD - hw, ACCENT);
		if (this.hire != null) {
			Ui.line(graphics, this.font, this.planning ? plannerText("words") : this.hire.words(), x0 + PAD, y0 + 18, w - 2 * PAD, Ui.DIM);
			if (this.planning) {
				plannerDetails(graphics);
			} else {
				list(graphics, mouseX, mouseY);
			}
		}
		view(graphics, mouseX, mouseY);
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}

	private void list(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		List<HouseView.Row> rows = this.hire.rows();
		int x = left() + PAD, top = listTop(), n = rows();
		Ui.well(graphics, x - 1, top - 1, LIST_W + 2, n * ROW + 2);
		if (rows.isEmpty()) {
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.house_view.none"), x + 3, top + 2, LIST_W - 6, Ui.HINT);
		}
		int hover = rowAt(mouseX, mouseY);
		for (int i = this.scroll; i < Math.min(rows.size(), this.scroll + n); i++) {
			int ry = top + (i - this.scroll) * ROW;
			HouseView.Row r = rows.get(i);
			boolean on = i == this.picked;
			graphics.fill(x, ry, x + LIST_W, ry + ROW - 1, on ? Ui.ROW_PICKED : i == hover ? Ui.ROW_HOVER : i % 2 == 0 ? Ui.ROW : Ui.ROW_ALT);
			Component size = Component.literal(r.w() + "x" + r.d());
			int sw = this.font.width(size);
			graphics.text(this.font, size, x + LIST_W - 3 - sw, ry + 2, Ui.DIM);
			Ui.line(graphics, this.font, r.name(), x + 3, ry + 2, LIST_W - 10 - sw, on ? ACCENT : Ui.TEXT);
		}
		Ui.scrollbar(graphics, x + LIST_W - 2, top, n * ROW, n, rows.size(), this.scroll);
		// the one picked: its size, blocks and price
		HouseView.Row r = row();
		int dy = top + n * ROW + GAP + 2;
		if (r != null) {
			Ui.line(graphics, this.font, r.name(), x, dy, LIST_W, ACCENT);
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.house_view.size", r.w(), r.d(), r.h()), x, dy + 11, LIST_W, Ui.DIM);
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.house_view.blocks", r.blocks()), x, dy + 21, LIST_W, Ui.DIM);
			Ui.line(graphics, this.font, this.hire.gift() ? Component.translatable("gui.jaymoskingdoms.house_view.gift")
				: Component.translatable("gui.jaymoskingdoms.house_view.fee", r.fee()), x, dy + 31, LIST_W, this.hire.gift() ? Ui.GOOD : Ui.TEXT);
		}
	}

	/** Under the planner's controls: the house as priced, and any room there was no place for. */
	private void plannerDetails(GuiGraphicsExtractor graphics) {
		int x = left() + PAD, y = plannerDetailsY();
		HouseView.Row r = row();
		if (r == null) {
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.house_view.drawing"), x, y, LIST_W, Ui.HINT);
			return;
		}
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.house_view.size", r.w(), r.d(), r.h()), x, y, LIST_W, Ui.DIM);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.house_view.blocks", r.blocks()), x, y + 10, LIST_W, Ui.DIM);
		Ui.line(graphics, this.font, this.hire.gift() ? Component.translatable("gui.jaymoskingdoms.house_view.gift")
			: Component.translatable("gui.jaymoskingdoms.house_view.fee", r.fee()), x, y + 20, LIST_W, this.hire.gift() ? Ui.GOOD : Ui.TEXT);
		if (this.quote != null && !this.quote.note().getString().isEmpty()) {
			Ui.line(graphics, this.font, this.quote.note(), x, y + 30, LIST_W, Ui.BAD);
		}
	}

	private void view(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		int[] v = view();
		Ui.well(graphics, v[0] - 1, v[1] - 1, v[2] + 2, v[3] + 2);
		HouseModel m = model();
		int fy = v[1] + v[3] + GAP;
		Component label;
		if (m == null) {
			label = Component.empty();
			if (row() != null) {
				Ui.lineCentred(graphics, this.font, Component.translatable("gui.jaymoskingdoms.house_view.drawing"), v[0] + v[2] / 2, v[1] + v[3] / 2 - 4, v[2] - 8,
					Ui.HINT);
			}
		} else if (m.empty()) {
			label = Component.empty();
			Ui.lineCentred(graphics, this.font, Component.translatable(m.tooBig ? "gui.jaymoskingdoms.house_view.too_big" : "gui.jaymoskingdoms.house_view.nothing"),
				v[0] + v[2] / 2, v[1] + v[3] / 2 - 4, v[2] - 8, Ui.HINT);
		} else {
			int ci = cutIndex(m);
			label = ci == m.cuts.length - 1 ? Component.translatable("gui.jaymoskingdoms.house_view.whole")
				: m.floors ? Component.translatable("gui.jaymoskingdoms.house_view.floor", ci + 1, m.cuts.length - 1)
				: Component.translatable("gui.jaymoskingdoms.house_view.layer", ci + 1, m.h);
			float diag = (float)Math.sqrt((double)m.w * m.w + (double)m.h * m.h + (double)m.d * m.d);
			int guiScale = Math.max(1, this.minecraft.getWindow().getGuiScale());
			float scale = Math.min(Math.min(v[2], v[3]) * FILL / diag * this.zoom, 2.0F * DEPTH_ROOM / (guiScale * diag));
			graphics.guiRenderState.addPicturesInPictureState(new HouseViewState(m, this.yaw, this.pitch, m.cuts[ci], v[0], v[1], v[0] + v[2], v[1] + v[3], scale,
				graphics.scissorStack.peek()));
		}
		Ui.lineCentred(graphics, this.font, label, v[0] + v[2] / 2, fy + 4, v[2] - 48, Ui.TEXT);
	}
}
