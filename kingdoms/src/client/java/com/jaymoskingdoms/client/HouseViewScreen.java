package com.jaymoskingdoms.client;

import com.jaymoskingdoms.HouseView;
import com.jaymoskingdoms.client.ui.FlatButton;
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

	private HouseViewScreen(HouseView.Hire hire) {
		super(hire.title());
		this.hire = hire;
		this.parent = null;
		this.models = new HouseModel[hire.rows().size()];
		this.asked = new boolean[hire.rows().size()];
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
	}

	private void got(int index, HouseModel model) {
		if (index >= 0 && index < this.models.length) {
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
		return this.picked < this.models.length ? this.models[this.picked] : null;
	}

	private HouseView.@Nullable Row row() {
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

	// ---- layout ---------------------------------------------------------------------------------------------------

	private int panelW() {
		return Math.min(this.hire != null ? 440 : 300, this.width - 8);
	}

	private int panelH() {
		return Math.min(this.hire != null ? 260 : 240, this.height - 8);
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
		if (this.hire != null && !this.hire.rows().isEmpty() && !this.asked[Math.min(this.picked, this.asked.length - 1)]) {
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
		HouseView.Row row = row();
		int back = 60, bw = this.hire.gift() ? w - back - GAP : (w - back - 2 * GAP) / 2;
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
			send(action, this.picked);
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
		if (this.hire == null) {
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
		if (this.hire != null && mx < left() + PAD + LIST_W) {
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
			Ui.line(graphics, this.font, this.hire.words(), x0 + PAD, y0 + 18, w - 2 * PAD, Ui.DIM);
			list(graphics, mouseX, mouseY);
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
