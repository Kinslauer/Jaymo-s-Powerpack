package com.jaymoskingdoms.client;

import com.jaymoskingdoms.DiplomacyNet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import com.jaymoskingdoms.client.ui.FlatButton;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.519) A sovereign's desk ({@link DiplomacyNet.Desk}): the realms in reach on the left; for the one picked, its creed,
 * the treaties in force (renounce with a second click), the four kinds and their odds, and Send an Envoy. (Andy's pick w1)
 * Under them, war and peace with the realm picked: the war's state, time and score, and for a lord Declare war (a second
 * click), Offer peace and Accept peace (what peace now would bring on their hover); on the left, the realm's creed and,
 * while its lords may choose, the others to adopt. Nothing is decided here: the server checks every act again, and the
 * screen comes again with what happened written under it.
 */
final class RulersDeskScreen extends Screen {
	static final int W = 360, H = 252, PAD = 8, LIST_W = 150, ROW_H = 12, ROWS = 12, BUTTON_H = 16;
	/** Where the war and creed part starts (below the list and the treaties). */
	static final int LOWER = 182;
	/** Bronze. */
	static final int ACCENT = 0xFFB89A5E;
	/** A second click on Renounce or Declare war counts within this long (ms). */
	static final long SURE_MS = 3000L;
	private static final String[] KINDS = {"recognition", "passage", "charter", "aid"};

	private final DiplomacyNet.Desk desk;
	private int picked;
	private int scroll;
	private int kind;
	private int armedKind = -1;
	private long armedAt;
	/** The realm Declare war was clicked once for (-1 none), and when. */
	private int armedWar = -1;
	private long armedWarAt;
	/** The creed shown to adopt (an index into the desk's creeds). */
	private int creedPick;
	private final Map<Integer, Button> renounce = new HashMap<>();
	private final Button[] kindButtons = new Button[KINDS.length];
	private @Nullable Button declare;

	RulersDeskScreen(DiplomacyNet.Desk desk, @Nullable RulersDeskScreen was) {
		super(Component.translatable("gui.jaymoskingdoms.desk.title", desk.realm()));
		this.desk = desk;
		this.picked = was != null ? was.picked : desk.rows().isEmpty() ? -1 : desk.rows().get(0).id();
		this.scroll = was != null ? was.scroll : 0;
		this.kind = was != null ? was.kind : 0;
		// the creed shown to adopt stays put while the realm's creed is the same; else it starts on the realm's own
		boolean same = was != null && was.desk.creed().equals(desk.creed()) && was.creedPick < desk.creeds().size();
		this.creedPick = same ? was.creedPick : Math.max(0, desk.creeds().indexOf(desk.creed()));
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(DiplomacyNet.Desk.TYPE, (payload, context) -> {
			RulersDeskScreen was = context.client().gui.screen() instanceof RulersDeskScreen s ? s : null;
			context.client().gui.setScreen(new RulersDeskScreen(payload, was));
		});
	}

	private DiplomacyNet.@Nullable Row row() {
		for (DiplomacyNet.Row r : this.desk.rows()) {
			if (r.id() == this.picked) {
				return r;
			}
		}
		return null;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - H) / 2);
	}

	private int rightX() {
		return left() + PAD + LIST_W + PAD;
	}

	private int rightW() {
		return left() + W - PAD - rightX();
	}

	@Override
	protected void init() {
		this.renounce.clear();
		this.declare = null;
		int x = left(), y = top();
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.desk.close"), b -> onClose())
			.bounds(x + W - PAD - 70, y + H - PAD - BUTTON_H, 70, BUTTON_H).build());
		creedControls(x, y);
		DiplomacyNet.Row r = row();
		if (r == null) {
			return;
		}
		int rx = rightX(), rw = rightW();
		if (this.desk.crown()) {
			for (int i = 0; i < r.kinds().size(); i++) {
				int idx = indexOf(r.kinds().get(i));
				Button b = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.desk.renounce"), btn -> renounce(r, idx))
					.bounds(rx + rw - 62, y + 46 + i * 13, 62, 12).build();
				this.renounce.put(idx, b);
				addRenderableWidget(b);
			}
			int kw = (rw - 4) / 2;
			for (int k = 0; k < KINDS.length; k++) {
				int kk = k;
				Button b = FlatButton.builder(Component.translatable("treaty.jaymoskingdoms." + KINDS[k]), btn -> {
					this.kind = kk;
					rebuildWidgets();
				}).bounds(rx + (k % 2) * (kw + 4), y + 102 + (k / 2) * 16, kw, 14).build();
				int odds = r.odds().get(k);
				b.active = odds != -1;
				b.setTooltip(Ui.tipOf(odds == -1 ? closed(r, k) : Component.translatable("treaty.jaymoskingdoms." + KINDS[k] + ".about")));
				this.kindButtons[k] = b;
				addRenderableWidget(b);
			}
			Button send = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.desk.send", this.desk.cost()), b -> act(DiplomacyNet.SEND, r.id(), this.kind))
				.bounds(rx, y + 148, rw, BUTTON_H).build();
			send.active = r.odds().get(this.kind) != -1 && !r.envoyOut();
			addRenderableWidget(send);
		} else {
			java.util.Arrays.fill(this.kindButtons, null);
		}
		warControls(r, rx, rw, y);
	}

	/** Declare war (a second click to be sure), or Offer peace and Accept peace, for a lord. */
	private void warControls(DiplomacyNet.Row r, int rx, int rw, int y) {
		if (!this.desk.lord()) {
			return;
		}
		int by = y + LOWER + 26;
		if (r.war() == DiplomacyNet.NO_WAR) {
			boolean armed = this.armedWar == r.id() && Util.getMillis() - this.armedWarAt < SURE_MS;
			Button b = FlatButton.builder(Component.translatable(armed ? "gui.jaymoskingdoms.desk.declare_sure" : "gui.jaymoskingdoms.desk.declare", r.name()),
				btn -> declare(r)).bounds(rx, by, rw, BUTTON_H).build();
			b.setTooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.desk.declare.tip", r.name())));
			this.declare = b;
			addRenderableWidget(b);
			return;
		}
		int hw = (rw - 4) / 2;
		Component terms = r.terms();
		Button offer = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.desk.offer_peace"), btn -> act(DiplomacyNet.OFFER_PEACE, r.id(), 0))
			.bounds(rx, by, hw, BUTTON_H).build();
		offer.active = r.offer() != DiplomacyNet.OUR_OFFER;
		offer.setTooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.desk.offer_peace"), terms));
		addRenderableWidget(offer);
		Button accept = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.desk.accept_peace"), btn -> act(DiplomacyNet.ACCEPT_PEACE, r.id(), 0))
			.bounds(rx + hw + 4, by, rw - hw - 4, BUTTON_H).build();
		accept.active = r.offer() == DiplomacyNet.THEIR_OFFER;
		accept.setTooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.desk.accept_peace"), terms));
		addRenderableWidget(accept);
	}

	/** The creed to adopt (each click shows the next) and Adopt, while the realm's lords may choose it. */
	private void creedControls(int x, int y) {
		List<String> creeds = this.desk.creeds();
		if (!this.desk.lord() || !this.desk.creedFree() || creeds.isEmpty()) {
			return;
		}
		int cx = x + PAD, cy = y + LOWER + 16;
		String key = creeds.get(Math.min(this.creedPick, creeds.size() - 1));
		Button pick = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.desk.creed_next", Component.translatable("creed.jaymoskingdoms." + key)), b -> {
			this.creedPick = (this.creedPick + 1) % creeds.size();
			rebuildWidgets();
		}).bounds(cx, cy, LIST_W - 50, 14).build();
		pick.setTooltip(Ui.tipOf(Component.translatable("creed.jaymoskingdoms." + key), Component.translatable("creed.jaymoskingdoms." + key + ".about")));
		addRenderableWidget(pick);
		int ordinal = this.creedPick;
		Button adopt = FlatButton.builder(Component.translatable("gui.jaymoskingdoms.desk.adopt"), b -> act(DiplomacyNet.CREED, -1, ordinal))
			.bounds(cx + LIST_W - 46, cy, 46, 14).build();
		adopt.active = !key.equals(this.desk.creed());
		addRenderableWidget(adopt);
	}

	private Component closed(DiplomacyNet.Row r, int k) {
		if (r.atWar()) {
			return Component.translatable("gui.jaymoskingdoms.desk.at_war");
		}
		if (k != 0 && !r.kinds().contains(KINDS[0])) {
			return Component.translatable("gui.jaymoskingdoms.desk.needs_recognition");
		}
		return Component.translatable("treaty.jaymoskingdoms." + KINDS[k] + ".about");
	}

	private static int indexOf(String key) {
		for (int i = 0; i < KINDS.length; i++) {
			if (KINDS[i].equals(key)) {
				return i;
			}
		}
		return 0;
	}

	private void act(int action, int realm, int kind) {
		ClientPlayNetworking.send(new DiplomacyNet.DeskAct(action, realm, kind));
	}

	private void renounce(DiplomacyNet.Row r, int idx) {
		long now = Util.getMillis();
		if (this.armedKind == idx && now - this.armedAt < SURE_MS) {
			this.armedKind = -1;
			act(DiplomacyNet.RENOUNCE, r.id(), idx);
			return;
		}
		this.armedKind = idx;
		this.armedAt = now;
		Button b = this.renounce.get(idx);
		if (b != null) {
			b.setMessage(Component.translatable("gui.jaymoskingdoms.desk.renounce_sure"));
		}
	}

	private void declare(DiplomacyNet.Row r) {
		long now = Util.getMillis();
		if (this.armedWar == r.id() && now - this.armedWarAt < SURE_MS) {
			this.armedWar = -1;
			act(DiplomacyNet.DECLARE, r.id(), 0);
			return;
		}
		this.armedWar = r.id();
		this.armedWarAt = now;
		if (this.declare != null) {
			this.declare.setMessage(Component.translatable("gui.jaymoskingdoms.desk.declare_sure", r.name()));
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		int lx = left() + PAD, ly = top() + 34;
		List<DiplomacyNet.Row> rows = this.desk.rows();
		for (int i = 0; i < ROWS && this.scroll + i < rows.size(); i++) {
			if (Ui.over((int)event.x(), (int)event.y(), lx, ly + i * ROW_H, LIST_W, ROW_H)) {
				this.picked = rows.get(this.scroll + i).id();
				this.armedKind = -1;
				this.armedWar = -1;
				rebuildWidgets();
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		int max = Math.max(0, this.desk.rows().size() - ROWS);
		int was = this.scroll;
		this.scroll = Math.max(0, Math.min(max, this.scroll - (int)Math.signum(scrollY)));
		return this.scroll != was || super.mouseScrolled(x, y, scrollX, scrollY);
	}

	/** The war line under the treaties: at peace, declared (minutes to the start), or under way (minutes left at most, and the score). */
	private static Component warLine(DiplomacyNet.Row r) {
		return switch (r.war()) {
			case DiplomacyNet.WARMUP -> Component.translatable("gui.jaymoskingdoms.desk.war.warmup", r.minutes());
			case DiplomacyNet.UNDER_WAY -> Component.translatable("gui.jaymoskingdoms.desk.war.under_way", r.minutes(), r.ours(), r.theirs());
			default -> Component.translatable("gui.jaymoskingdoms.desk.war.none", r.name());
		};
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left(), y = top();
		if (this.armedKind >= 0 && Util.getMillis() - this.armedAt >= SURE_MS) {
			Button b = this.renounce.get(this.armedKind);
			if (b != null) {
				b.setMessage(Component.translatable("gui.jaymoskingdoms.desk.renounce"));
			}
			this.armedKind = -1;
		}
		DiplomacyNet.Row r = row();
		if (this.armedWar >= 0 && Util.getMillis() - this.armedWarAt >= SURE_MS) {
			if (this.declare != null && r != null) {
				this.declare.setMessage(Component.translatable("gui.jaymoskingdoms.desk.declare", r.name()));
			}
			this.armedWar = -1;
		}
		Ui.panel(graphics, x, y, W, H, ACCENT);
		Ui.line(graphics, this.font, this.title, x + PAD, y + 8, W - 2 * PAD, ACCENT);
		Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.desk.treasury", this.desk.treasury()), x + PAD, y + 18, W - 2 * PAD, Ui.DIM);
		Ui.rule(graphics, x + 6, x + W - 6, y + 30);
		int lx = x + PAD, ly = y + 34;
		List<DiplomacyNet.Row> rows = this.desk.rows();
		if (rows.isEmpty()) {
			Component none = this.desk.vassal() && !this.desk.lord() ? Component.translatable("gui.jaymoskingdoms.desk.vassal", this.desk.realm())
				: Component.translatable("gui.jaymoskingdoms.desk.none");
			graphics.text(this.font, none, lx, ly + 2, Ui.DIM);
		}
		for (int i = 0; i < ROWS && this.scroll + i < rows.size(); i++) {
			DiplomacyNet.Row row = rows.get(this.scroll + i);
			int ry = ly + i * ROW_H;
			boolean hover = Ui.over(mouseX, mouseY, lx, ry, LIST_W, ROW_H);
			Ui.row(graphics, lx, ry, lx + LIST_W, ry + ROW_H, this.scroll + i, hover);
			if (row.id() == this.picked) {
				graphics.fill(lx, ry, lx + LIST_W, ry + ROW_H, Ui.ROW_PICKED);
			}
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.desk.row", row.name(),
				Component.translatable("relation.jaymoskingdoms." + row.relation()), row.tension()), lx + 2, ry + 2, LIST_W - 4, row.playerRealm() ? ACCENT : Ui.TEXT);
		}
		Ui.scrollbar(graphics, lx + LIST_W - 2, ly, ROWS * ROW_H, ROWS * ROW_H, rows.size() * ROW_H, this.scroll * ROW_H);
		int rx = rightX(), rw = rightW();
		if (r != null) {
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.desk.creed", Component.translatable("creed.jaymoskingdoms." + r.creed())), rx, y + 34, rw,
				Ui.DIM);
			for (int i = 0; i < r.kinds().size(); i++) {
				Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.desk.in_force", Component.translatable("treaty.jaymoskingdoms." + r.kinds().get(i)),
					r.daysLeft().get(i)), rx, y + 48 + i * 13, this.desk.crown() ? rw - 66 : rw, Ui.TEXT);
			}
			if (this.desk.crown()) {
				int odds = r.odds().get(this.kind);
				if (odds != -1) {
					String key = odds == 3 ? "player" : odds == 2 ? "likely" : odds == 1 ? "maybe" : "unlikely";
					Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.desk.odds." + key), rx, y + 136, rw, odds == 2 ? Ui.GOOD : odds == 0 ? Ui.BAD : Ui.TEXT);
				}
				if (r.envoyOut()) {
					Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.desk.envoy_out"), rx, y + 168, rw, Ui.DIM);
				}
			} else {
				// a lord who doesn't wear the crown, or a vassal's: the treaties are shown, not kept, from here
				Component why = this.desk.vassal() ? Component.translatable("gui.jaymoskingdoms.desk.vassal", this.desk.realm())
					: Component.translatable("gui.jaymoskingdoms.desk.crown_only");
				Ui.line(graphics, this.font, why, rx, y + 136, rw, Ui.DIM);
			}
		}
		// war and peace, and the creed
		Ui.rule(graphics, x + 6, x + W - 6, y + LOWER);
		if (!this.desk.creed().isEmpty()) {
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.desk.our_creed", Component.translatable("creed.jaymoskingdoms." + this.desk.creed())),
				lx, y + LOWER + 4, LIST_W, Ui.TEXT);
			if (!this.desk.lord() || !this.desk.creedFree()) {
				Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.desk.creed_fixed"), lx, y + LOWER + 18, LIST_W, Ui.DIM);
			}
		}
		if (r != null) {
			Ui.line(graphics, this.font, warLine(r), rx, y + LOWER + 4, rw, r.war() == DiplomacyNet.NO_WAR ? Ui.DIM : Ui.BAD);
			Component second = r.offer() == DiplomacyNet.THEIR_OFFER ? Component.translatable("gui.jaymoskingdoms.desk.peace.theirs", r.name())
				: r.offer() == DiplomacyNet.OUR_OFFER ? Component.translatable("gui.jaymoskingdoms.desk.peace.ours")
				: r.terms().getString().isEmpty() ? null : r.terms();
			if (second != null) {
				Ui.line(graphics, this.font, second, rx, y + LOWER + 15, rw, r.offer() == DiplomacyNet.THEIR_OFFER ? Ui.GOOD : Ui.DIM);
			}
			if (!this.desk.lord()) {
				Ui.line(graphics, this.font, Component.translatable("message.jaymoskingdoms.war.lords_only"), rx, y + LOWER + 30, rw, Ui.DIM);
			}
		}
		if (!this.desk.status().getString().isEmpty()) {
			Ui.line(graphics, this.font, this.desk.status(), x + PAD, y + H - PAD - 12, W - 2 * PAD - 80, Ui.TEXT);
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
		Button picked = this.desk.crown() && this.kind >= 0 && this.kind < this.kindButtons.length ? this.kindButtons[this.kind] : null;
		if (r != null && picked != null && picked.active) {
			int bx = picked.getX(), by = picked.getY(), bw = picked.getWidth(), bh = picked.getHeight();
			graphics.fill(bx - 1, by - 1, bx + bw + 1, by, ACCENT);
			graphics.fill(bx - 1, by + bh, bx + bw + 1, by + bh + 1, ACCENT);
			graphics.fill(bx - 1, by, bx, by + bh, ACCENT);
			graphics.fill(bx + bw, by, bx + bw + 1, by + bh, ACCENT);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
