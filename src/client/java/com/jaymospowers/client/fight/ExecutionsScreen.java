package com.jaymospowers.client.fight;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.finisher.FinisherPose;
import com.jaymospowers.client.finisher.ScenePose;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.within.WithinEditor;
import com.jaymospowers.core.within.WithinExecutions;
import com.jaymospowers.fight.Style;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The rack's Executions page ({@link WithinExecutions}): a tab for each way you can find a foe, the moves you could finish
 * them with, and you acting out the one under the mouse (or picked). A click picks that move alone; a right click puts it
 * in a mix, or takes it out. Each click is kept at once: the server answers with the page as it now stands.
 */
public final class ExecutionsScreen extends Screen {
	private static final int HEIGHT = 214, FIGURE_W = 112, ROW_H = 18, ROWS = 6;
	/** The figure's rest between two showings of a move (ticks). */
	private static final int REST = 14;
	/** A two-body move's figures: small enough for a leap and a throw to stay in the frame. */
	private static final float SCENE_SCALE = 24.0F;
	private static final int HUSK_ID = -61_284;
	private static final float FIGURE_SCALE = 44.0F, FIGURE_YAW = 40.0F;
	private static int tab = 1;

	private final WithinExecutions.Page page;
	private int scroll;
	/** The move the figure shows, and when it began (ms). */
	private Finishers.Kind showing;
	private long began;
	/** Whoever a two-body move is shown on (made once the page first shows one). */
	private @org.jspecify.annotations.Nullable LivingEntity husk;

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(WithinExecutions.Page.TYPE, (page, ctx) -> {
			if (page.style() >= 0 && page.style() < Style.values().length) {
				ExecutionsScreen now = new ExecutionsScreen(page);
				if (ctx.client().gui.screen() instanceof ExecutionsScreen old && old.page.style() == page.style()) {
					now.scroll = old.scroll;
					now.showing = old.showing;
					now.began = old.began;
					now.husk = old.husk;
				}
				ctx.client().gui.setScreen(now);
			}
		});
	}

	/** Asks the server for the page of {@code style}. */
	static void open(Style style) {
		ClientPlayNetworking.send(new WithinExecutions.Ask(style.ordinal(), -1, 0, List.of()));
	}

	private ExecutionsScreen(WithinExecutions.Page page) {
		super(Component.translatable("screen.jaymospowers.within.executions_with",
			Component.translatable("screen.jaymospowers.string." + Style.values()[page.style()].name().toLowerCase(Locale.ROOT))));
		this.page = page;
	}

	private static Component text(String id) {
		return Component.translatable("screen.jaymospowers.within." + id);
	}

	private static String way(int i) {
		String what = ExecutionPicks.WHATS.get(i);
		return "way." + what.substring(0, what.length() - 1);
	}

	private static Component name(int kind) {
		return text("execution." + Finishers.Kind.values()[kind].name().toLowerCase(Locale.ROOT));
	}

	private List<WithinExecutions.Row> rows() {
		return this.page.rows().stream().filter(row -> row.what() == tab).toList();
	}

	/** The web slinger's own page: theirs are switched on and off, all on to begin with. */
	private static boolean web() {
		return ExecutionPicks.WHATS.get(tab).equals(ExecutionPicks.WEB);
	}

	private boolean random() {
		return (this.page.random() & 1 << tab) != 0;
	}

	private int panelWidth() {
		return Math.min(372, this.width - 8);
	}

	private int left() {
		return (this.width - panelWidth()) / 2;
	}

	private int top() {
		return (this.height - HEIGHT) / 2;
	}

	private int listWidth() {
		return panelWidth() - FIGURE_W - 22;
	}

	@Override
	protected void init() {
		int x = left(), y = top(), w = panelWidth(), ways = ExecutionPicks.WHATS.size();
		// (each tab as wide as its word, and the room left over shared out)
		int words = 0;
		for (int i = 0; i < ways; i++) {
			words += this.font.width(text(way(i)));
		}
		float spare = (w - 14 - (ways - 1) * 3 - words) / (float) ways, tabX = x + 7;
		for (int i = 0; i < ways; i++) {
			int at = i, from = Math.round(tabX);
			tabX += this.font.width(text(way(i))) + spare;
			int each = Math.round(tabX) - from;
			tabX += 3;
			addRenderableWidget(FlatButton.builder(text(way(i)), b -> {
				tab = at;
				this.scroll = 0;
				rebuildWidgets();
			}).tooltip(Tooltip.create(text(way(i) + ".tip"))).bounds(from, y + 38, each, 16).build()).active = tab != i;
		}
		List<WithinExecutions.Row> rows = rows();
		this.scroll = Math.clamp(this.scroll, 0, Math.max(0, rows.size() - ROWS));
		for (int i = 0; i < Math.min(ROWS, rows.size()); i++) {
			WithinExecutions.Row row = rows.get(this.scroll + i);
			boolean open = row.lock().isEmpty();
			Component label = Component.literal(row.picked() ? "\u2714 " : random() && open ? "~ " : "").append(name(row.kind()))
				.append(row.usual() && open ? Component.literal(" ").append(text("execution_usual")) : Component.empty());
			// (the web slinger's are each switched on and off; the rest are picked one over another)
			var button = FlatButton.builder(label, b -> pick(row, web())).bounds(x + 7, y + 60 + i * ROW_H, listWidth(), ROW_H - 2);
			if (!open) {
				button.tooltip(Tooltip.create(List.of(ExecutionPicks.WEB_LOCK, ExecutionPicks.BOND_LOCK, ExecutionPicks.RIG_LOCK).contains(row.lock()) ? text("execution_" + row.lock())
					: Component.translatable("screen.jaymospowers.within.execution_needs", Component.translatable("skill.jaymoskingdoms.perk." + row.lock()))));
			}
			addRenderableWidget(button.build()).active = open;
		}
		int third = (w - 22) / 3, foot = y + HEIGHT - 24;
		addRenderableWidget(FlatButton.builder(text("execution_reset"), b -> ask(ExecutionPicks.USUAL, List.of())).bounds(x + 7, foot, third, 18).build())
			.active = !rows.isEmpty() && (web() ? rows.stream().anyMatch(r -> r.lock().isEmpty() && !r.picked())
				: random() || rows.stream().anyMatch(WithinExecutions.Row::picked));
		addRenderableWidget(FlatButton.builder(text("execution_random"), b -> ask(ExecutionPicks.ANY, List.of())).bounds(x + 11 + third, foot, third, 18).build())
			.active = !web() && !rows.isEmpty() && !random();
		addRenderableWidget(FlatButton.builder(text("page.string"), b -> ClientPlayNetworking.send(new WithinEditor.Ask(this.page.style())))
			.bounds(x + 15 + 2 * third, foot, third, 18).build());
	}

	private void ask(int ask, List<Integer> kinds) {
		ClientPlayNetworking.send(new WithinExecutions.Ask(this.page.style(), tab, ask, kinds));
	}

	/** That move alone, or ({@code mix}) put in with the rest or taken out; none left is the usual again. */
	private void pick(WithinExecutions.Row row, boolean mix) {
		List<Integer> kinds = new ArrayList<>();
		if (mix) {
			rows().stream().filter(r -> r.picked() && r.kind() != row.kind()).forEach(r -> kinds.add(r.kind()));
		}
		if (!mix || !row.picked()) {
			kinds.add(row.kind());
		}
		ask(kinds.isEmpty() && !web() ? ExecutionPicks.USUAL : ExecutionPicks.THESE, kinds);
	}

	/** The row under the mouse, or null. */
	private WithinExecutions.Row under(double mouseX, double mouseY) {
		int i = (int) Math.floor((mouseY - top() - 60) / ROW_H);
		List<WithinExecutions.Row> rows = rows();
		return mouseX >= left() + 7 && mouseX < left() + 7 + listWidth() && i >= 0 && i < ROWS && this.scroll + i < rows.size()
			? rows.get(this.scroll + i) : null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		WithinExecutions.Row row = event.button() == 1 ? under(event.x(), event.y()) : null;
		if (row != null && row.lock().isEmpty()) {
			pick(row, true);
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int most = Math.max(0, rows().size() - ROWS), to = Math.clamp(this.scroll - (int) Math.signum(scrollY), 0, most);
		if (to != this.scroll) {
			this.scroll = to;
			rebuildWidgets();
		}
		return true;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
		int x = left(), y = top(), w = panelWidth();
		UiStyle.panel(graphics, x, y, w, HEIGHT, UiStyle.ACCENT);
		UiStyle.header(graphics, this.font, x, y, w, null, this.title, text(web() ? "hint.executions_web" : "hint.executions_short"), UiStyle.ACCENT, 0);
		List<WithinExecutions.Row> rows = rows();
		if (rows.isEmpty()) {
			UiStyle.line(graphics, this.font, text("execution_none"), x + 10, y + 66, listWidth() - 4, UiStyle.HINT);
		} else if (rows.size() > ROWS) {
			UiStyle.scrollbar(graphics, x + 9 + listWidth(), y + 60, ROWS * ROW_H - 2, ROWS, rows.size(), this.scroll);
		}
		WithinExecutions.Row hover = under(mouseX, mouseY);
		if (hover == null) {
			hover = rows.stream().filter(WithinExecutions.Row::picked).findFirst()
				.orElse(rows.stream().filter(WithinExecutions.Row::usual).findFirst().orElse(rows.isEmpty() ? null : rows.getFirst()));
		}
		if (hover != null) {
			figure(graphics, Finishers.Kind.values()[hover.kind()], x + w - FIGURE_W - 7, y + 60);
		}
		super.extractRenderState(graphics, mouseX, mouseY, partial);
	}

	/** You, the weapon in hand, acting out {@code kind} again and again at the speed of a fight's last kill. */
	private void figure(GuiGraphicsExtractor graphics, Finishers.Kind kind, int x, int y) {
		int h = ROWS * ROW_H - 2;
		UiStyle.recess(graphics, x, y, FIGURE_W, h);
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		long now = Util.getMillis();
		if (kind != this.showing) {
			this.showing = kind;
			this.began = now;
		}
		float t = (now - this.began) / 50.0F * Finishers.pace(kind, true) % (kind.length + REST);
		if (kind.scene()) {
			scene(graphics, player, kind, t, x, y, h);
			return;
		}
		EntityRenderer<? super LivingEntity, ?> renderer = this.minecraft.getEntityRenderDispatcher().getRenderer((LivingEntity) player);
		EntityRenderState state;
		FinisherPose.Demo.shown = new FinisherPose.Demo(kind, Math.min(t, kind.length - 0.01F), !this.page.weapon().isEmpty());
		try {
			state = renderer.createRenderState(player, 1.0F);
		} finally {
			FinisherPose.Demo.shown = null;
		}
		drawFigure(graphics, player, state, this.page.weapon(), x, y, FIGURE_W, h);
	}

	/** You and a husk, acting a two-body move out side on. */
	private void scene(GuiGraphicsExtractor graphics, LocalPlayer player, Finishers.Kind kind, float t, int x, int y, int h) {
		if (this.husk == null) {
			this.husk = net.minecraft.world.entity.EntityTypes.HUSK.create(player.level(), net.minecraft.world.entity.EntitySpawnReason.LOAD);
		}
		if (this.husk == null) {
			return;
		}
		// (never in the world, so it has no id till it's given one, and the renderers ask for it)
		this.husk.setId(HUSK_ID);
		float at = Math.min(t, kind.length - 0.01F);
		sceneFigure(graphics, this.husk, kind, at, true, x, y, h);
		sceneFigure(graphics, player, kind, at, false, x, y, h);
	}

	private void sceneFigure(GuiGraphicsExtractor graphics, LivingEntity entity, Finishers.Kind kind, float t, boolean foe, int x, int y, int h) {
		EntityRenderer<? super LivingEntity, ?> renderer = this.minecraft.getEntityRenderDispatcher().getRenderer(entity);
		EntityRenderState state;
		ScenePose.Demo.shown = new ScenePose.Demo(com.jaymospowers.core.finisher.scene.Stage.scene(kind), t, foe);
		try {
			state = renderer.createRenderState(entity, 1.0F);
		} finally {
			ScenePose.Demo.shown = null;
		}
		state.shadowPieces.clear();
		state.outlineColor = 0;
		if (state instanceof LivingEntityRenderState living) {
			living.boundingBoxWidth /= living.scale;
			living.boundingBoxHeight /= living.scale;
			living.scale = 1.0F;
		}
		Quaternionf camera = new Quaternionf().rotateX(-8.0F * (float) (Math.PI / 180.0));
		Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(camera);
		graphics.entity(state, SCENE_SCALE, new Vector3f(0.0F, 1.35F, 0.0F), rotation, camera, x + 1, y + 1, x + FIGURE_W - 1, y + h - 1);
	}

	static void drawFigure(GuiGraphicsExtractor graphics, LocalPlayer player, EntityRenderState state, net.minecraft.world.item.ItemStack weapon,
			int x, int y, int width, int h) {
		var minecraft = net.minecraft.client.Minecraft.getInstance();
		state.shadowPieces.clear();
		state.outlineColor = 0;
		if (state instanceof LivingEntityRenderState living) {
			living.bodyRot = 180.0F - FIGURE_YAW;
			living.yRot = 0.0F;
			living.xRot = 0.0F;
			living.boundingBoxWidth = living.boundingBoxWidth / living.scale;
			living.boundingBoxHeight = living.boundingBoxHeight / living.scale;
			living.scale = 1.0F;
		}
		if (state instanceof ArmedEntityRenderState armed) {
			boolean right = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
			armed.rightHandItemStack = right ? weapon : net.minecraft.world.item.ItemStack.EMPTY;
			minecraft.getItemModelResolver().updateForLiving(armed.rightHandItemState, armed.rightHandItemStack, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, player);
			armed.leftHandItemStack = right ? net.minecraft.world.item.ItemStack.EMPTY : weapon;
			minecraft.getItemModelResolver().updateForLiving(armed.leftHandItemState, armed.leftHandItemStack, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, player);
		}
		Quaternionf camera = new Quaternionf().rotateX(-8.0F * (float) (Math.PI / 180.0));
		Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(camera);
		graphics.entity(state, Math.min(FIGURE_SCALE, width * 0.42F), new Vector3f(0.0F, 1.0F, 0.0F), rotation, camera, x + 1, y + 1, x + width - 1, y + h - 1);
	}
}
