package com.jaymoskingdoms.client.hair;

import com.jaymoskingdoms.HairSalon;
import com.jaymoskingdoms.client.McaCreatorStyle;
import com.jaymoskingdoms.client.Ui;
import com.jaymoskingdoms.client.ui.FlatButton;
import de.immersivehairgrowth.client.ClientAppearanceSync;
import de.immersivehairgrowth.data.HairAppearance;
import de.immersivehairgrowth.data.HairState;
import de.immersivehairgrowth.network.HairNetwork;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import net.conczin.mca.client.gui.DestinyScreen;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The 3D hair editor (Immersive Hair Growth's hair, {@link IhgHair}), laid out and drawn as MCA's own hair page (Andy,
 * 2026-12-10: "can we give the 3D salon the same vanilla UI?, the color picker hangs off the menu, so we need a scroll too";
 * his pick: "Match MCA's hair page"). MCA's frame, your figure on the left (drag it to turn it), and on the right MCA's
 * rows of {@code <} a choice {@code >}: hair type, length, ties, how they're tied and where, bangs or a comb's style, and
 * the natural hair colours. The rows scroll inside the frame when they don't fit, colours and all. Done at the bottom.
 * <ul>
 * <li>In MCA's creator ({@link #creator}), from the "3D hair" button on its Hair page: everything is open, and Done makes
 * the 3D hair yours (Andy's pick: "pressing Done puts you back on 3D hair, from the length your hair has"). Back, or
 * Escape, returns to MCA's Hair page changing nothing. A man picks his beard here too ({@link CreatorBeard}).</li>
 * <li>In a tailor's chair ({@link #salon}): the tailor cuts (never longer), ties and combs; type and colour are the chair's
 * dyes', down the left as on MCA's chair page with the fee over it. "Classic hair" goes over to MCA's own styles in the same
 * chair ({@link SalonScreen}). What Done picks the tailor does once the screen closes; Escape costs nothing.</li>
 * </ul>
 */
public final class HairEditorScreen extends Screen {
	/** Immersive Hair Growth's natural hair shades (its swatches, without the fashion colours: Andy's pick). */
	private static final int[] NATURAL = {1906452, 3875862, 6964009, 9322270, 11883550, 13212213, 15126666, 11053216};
	/** MCA's right column (175 wide, from the middle), its rows ({@code <} 25, the choice 125, {@code >} 25) and their step. */
	private static final int COLUMN_W = 175, ARROW_W = 25, ROW_H = 20, STEP = 22, SWATCH = 19, SWATCH_GAP = 3, HEADING_H = 12;
	/** The scrolling rows' top and bottom (from the middle), between the switch row and Done. */
	private static final int ROWS_TOP = 83, ROWS_BOTTOM = 94, SWITCH_Y = 105, DONE_Y = 98;
	/** The figure's box in the left column (MCA's figure sits round {@code cx - 88, cy + 11}). */
	private static final int FIGURE_CX = 88, FIGURE_HALF_W = 74, FIGURE_TOP = 62, FIGURE_BOTTOM = 84;
	/** The chair's own work, down the left as on {@link SalonScreen}. */
	private static final int CHAIR_W = 96, CHAIR_H = 14, CHAIR_GAP = 2;
	private static final String[] DYES = {"walnut", "soot", "henna", "fair"};
	/** The tied shapes it has models for (a ponytail, a bun; its braids have none yet). */
	private static final int TIE_TYPES = 2;
	/** The longest hair a comb's style shows on (as {@code HairLooks.appearance} has it). */
	private static final int LONGEST_STYLED = 5;

	/** The editor open now (for {@link #previewing} and {@link #figureId}), if any. */
	private static @Nullable HairEditorScreen open;

	private final @Nullable DestinyScreen creator;
	private final boolean man;
	private final int fee, dyeFee;
	private final List<String> structures = new ArrayList<>();
	private String structure = "straight";
	private int length = HairState.DEFAULT_LENGTH, maxLength = HairState.maxLength(), tie, tiePose = HairState.POSE_MID,
		tieType = HairState.TYPE_PONYTAIL, style, bangs, color = HairState.DEFAULT_COLOR, baseColor = HairState.DEFAULT_COLOR;
	/** Whether the length was changed here (untouched, the server keeps the hair's own, finer length). */
	private boolean lengthTouched;
	/** How far the rows are scrolled (pixels), and the figure's turn (degrees). */
	private int scroll;
	private float yaw = -25.0F;
	private boolean dragging;
	/** Going over to MCA's own styles in the chair: the sitting goes on there, so the tailor doesn't set to work yet. */
	private boolean switching;

	private HairEditorScreen(@Nullable DestinyScreen creator, boolean man, int fee, int dyeFee) {
		super(Component.translatable("gui.jaymoskingdoms.hair3d.title"));
		this.creator = creator;
		this.man = man;
		this.fee = fee;
		this.dyeFee = dyeFee;
		for (String s : HairState.STRUCTURES) {
			if (!HairState.isStructureLocked(s)) {
				this.structures.add(s);
			}
		}
		Minecraft mc = Minecraft.getInstance();
		HairAppearance a = mc.player == null ? null : ClientAppearanceSync.stored(mc.player);
		if (a != null) {
			this.structure = this.structures.contains(a.structure()) ? a.structure() : this.structure;
			this.length = a.length();
			this.tie = a.tie();
			this.tiePose = a.tiePose();
			this.tieType = Math.clamp(a.tieType(), 0, TIE_TYPES - 1);
			this.style = a.style();
			this.bangs = a.bangs();
			this.color = a.color();
			this.baseColor = a.baseColor();
		}
		if (creator == null) {
			// the tailor cuts; nothing here adds length
			this.maxLength = this.length;
		}
	}

	/** The editor in MCA's creator, back to {@code creator} after; {@code man} picks his beard here too. */
	static HairEditorScreen creator(DestinyScreen creator, boolean man) {
		return new HairEditorScreen(creator, man, 0, 0);
	}

	/** The editor in a tailor's chair, for {@code fee} (and {@code dyeFee} for a dye). */
	static HairEditorScreen salon(int fee, int dyeFee) {
		return new HairEditorScreen(null, false, fee, dyeFee);
	}

	/** Whether {@code e} is the figure being tried on in the editor (you): the hair being picked shows on it. */
	static boolean previewing(Entity e) {
		Minecraft mc = Minecraft.getInstance();
		return open != null && mc.gui.screen() == open && mc.player != null && e.getUUID().equals(mc.player.getUUID());
	}

	/** The id of the figure the creator's editor draws (MCA's own copy of you), or {@link Integer#MIN_VALUE}. */
	static int figureId() {
		HairEditorScreen e = open;
		return e != null && e.creator != null && e.creator.getVillager() != null ? e.creator.getVillager().getId() : Integer.MIN_VALUE;
	}

	@Override
	protected void init() {
		open = this;
		int cx = this.width / 2, cy = this.height / 2;
		boolean inCreator = this.creator != null;
		addRenderableWidget(FlatButton.builder(Component.translatable(inCreator ? "gui.jaymoskingdoms.hair3d.back" : "gui.jaymoskingdoms.hair3d.classic"),
			b -> {
				if (inCreator) {
					onClose();
				} else {
					this.switching = true;
					HairClient.openClassicSalon(this.fee, this.dyeFee);
				}
			}).bounds(cx, cy - SWITCH_Y, COLUMN_W, ROW_H).accent(Ui.GOLD)
			.tooltip(Tooltip.create(Component.translatable(inCreator ? "gui.jaymoskingdoms.hair3d.back.tip" : "gui.jaymoskingdoms.hair3d.classic.tip")))
			.build());
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.done"), b -> done()).bounds(cx, cy + DONE_Y, COLUMN_W, ROW_H)
			.accent(Ui.GOLD).build());
		if (inCreator && this.man) {
			addRenderableWidget(CreatorBeard.button(cx - FIGURE_CX - FIGURE_HALF_W, cy + DONE_Y, FIGURE_HALF_W * 2, ROW_H));
		}
		if (!inCreator) {
			int x = 8, y = cy - 80;
			y = chairButton(x, y, "trim", HairSalon.TRIM);
			y = chairButton(x, y, "crop", HairSalon.CROP);
			y += 5;
			for (int i = 0; i < DYES.length; i++) {
				y = chairButton(x, y, "dye." + DYES[i], HairSalon.DYE_FIRST + i);
			}
			y = chairButton(x, y, "wash", HairSalon.WASH);
			y += 5;
			y = chairButton(x, y, "shave", HairSalon.SHAVE);
			y = chairButton(x, y, "beard_trim", HairSalon.BEARD_TRIM);
			y += 5;
			y = chairButton(x, y, "burn", HairSalon.BURN);
			chairButton(x, y, "wig", HairSalon.WIG);
		}
		preview();
	}

	private int chairButton(int x, int y, String key, int act) {
		addRenderableWidget(FlatButton.builder(Component.translatable("salon.jaymoskingdoms." + key), b -> {
			ClientPlayNetworking.send(new HairSalon.Act(act));
			if (act == HairSalon.TRIM || act == HairSalon.CROP) {
				this.onClose();
			}
		}).bounds(x, y, CHAIR_W, CHAIR_H).build());
		return y + CHAIR_H + CHAIR_GAP;
	}

	// ---- what is picked ------------------------------------------------------------------------------------------------

	private boolean canTie() {
		return this.length >= HairState.MIN_TIE_LENGTH;
	}

	private int shownTie() {
		return canTie() ? this.tie : 0;
	}

	private boolean canStyle() {
		return shownTie() == 0 && this.length >= HairState.MIN_STYLE_LENGTH && this.length <= LONGEST_STYLED;
	}

	/** The hair as picked, as it's drawn (the server draws the same: {@code HairLooks.appearance}). */
	private HairAppearance picked() {
		int t = shownTie();
		int l = t > 0 ? Math.clamp(this.length, HairState.MIN_TIE_LENGTH, HairState.PLAYABLE_LENGTH) : this.length;
		return new HairAppearance(this.structure, l, t, this.tiePose, this.tieType, canStyle() ? this.style : 0, t > 0 ? this.bangs : 0,
			this.color, this.baseColor, true, false);
	}

	private void preview() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			ClientAppearanceSync.setPreview(mc.player.getUUID(), picked());
		}
	}

	private void done() {
		int t = shownTie();
		HairNetwork.sendApply(new HairState.Request(this.structure, this.lengthTouched ? this.length : -1, t, this.tiePose, this.tieType,
			canStyle() ? this.style : 0, t > 0 ? this.bangs : 0, this.color, false));
		onClose();
	}

	@Override
	public void onClose() {
		if (this.creator != null && this.minecraft != null) {
			this.minecraft.gui.setScreen(this.creator);
		} else {
			super.onClose();
		}
	}

	@Override
	public void removed() {
		super.removed();
		if (open == this) {
			open = null;
		}
		ClientAppearanceSync.setPreview(null, null);
		if (this.creator == null && !this.switching) {
			// what Done picked went first; now the tailor sets to work (or, with nothing picked, it costs nothing)
			ClientPlayNetworking.send(new HairSalon.Act(HairSalon.DONE));
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---- the rows ------------------------------------------------------------------------------------------------------

	/** One of MCA's {@code <} choice {@code >} rows: {@code step} moves the choice by -1 or +1. */
	private record Row(String label, Component value, IntConsumer step) {
	}

	private List<Row> rows() {
		List<Row> rows = new ArrayList<>();
		if (this.creator != null && this.structures.size() > 1) {
			rows.add(new Row("type", Component.translatable("screen.immersivehairgrowth.structure." + this.structure), d -> {
				int i = this.structures.indexOf(this.structure);
				this.structure = this.structures.get(Math.floorMod(i + d, this.structures.size()));
			}));
		}
		rows.add(new Row("length", Component.translatable("screen.immersivehairgrowth.length." + this.length), d -> {
			this.length = Math.floorMod(this.length + d, this.maxLength + 1);
			this.lengthTouched = true;
		}));
		if (canTie()) {
			rows.add(new Row("tie", Component.translatable("screen.immersivehairgrowth.tie." + this.tie),
				d -> this.tie = Math.floorMod(this.tie + d, HairState.MAX_TIES + 1)));
		}
		if (shownTie() > 0) {
			rows.add(new Row("tie_type", Component.translatable("screen.immersivehairgrowth.type." + this.tieType),
				d -> this.tieType = Math.floorMod(this.tieType + d, TIE_TYPES)));
			rows.add(new Row("pose", Component.translatable("screen.immersivehairgrowth.pose." + this.tiePose),
				d -> this.tiePose = Math.floorMod(this.tiePose + d, 3)));
			rows.add(new Row("bangs", Component.translatable("screen.immersivehairgrowth.bangs." + this.bangs),
				d -> this.bangs = Math.floorMod(this.bangs + d, HairState.MAX_BANGS + 1)));
		}
		if (canStyle()) {
			rows.add(new Row("style", Component.translatable("screen.immersivehairgrowth.style." + this.style),
				d -> this.style = Math.floorMod(this.style + d, HairState.MAX_STYLE + 1)));
		}
		return rows;
	}

	private boolean colours() {
		return this.creator != null;
	}

	private int perSwatchRow() {
		return Math.max(1, (COLUMN_W + SWATCH_GAP) / (SWATCH + SWATCH_GAP));
	}

	/** How tall the rows are, colours and all. */
	private int contentHeight(int rows) {
		int h = rows * STEP;
		if (colours()) {
			int lines = (NATURAL.length + perSwatchRow() - 1) / perSwatchRow();
			h += HEADING_H + lines * (SWATCH + SWATCH_GAP);
		}
		return h;
	}

	private int rowsTop() {
		return Math.max(this.height / 2 - ROWS_TOP, 4);
	}

	private int rowsBottom() {
		return Math.max(rowsTop() + STEP, Math.min(this.height / 2 + ROWS_BOTTOM, this.height - ROW_H - 8));
	}

	private int maxScroll() {
		return Math.max(0, contentHeight(rows().size()) - (rowsBottom() - rowsTop()));
	}

	// ---- drawing -------------------------------------------------------------------------------------------------------

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		McaCreatorStyle.drawBackground(graphics, this.font, this.width, this.height, "hair_style", this.creator != null, false, true);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		int cx = this.width / 2, cy = this.height / 2;
		drawFigure(graphics, cx - FIGURE_CX - FIGURE_HALF_W, cy - FIGURE_TOP, cx - FIGURE_CX + FIGURE_HALF_W, cy + FIGURE_BOTTOM);
		drawRows(graphics, cx, mouseX, mouseY);
		if (this.creator == null) {
			graphics.centeredText(this.font, Component.translatable("salon.jaymoskingdoms.screen_fee", this.fee, this.dyeFee), cx, cy - 114, Ui.GOLD);
			graphics.text(this.font, Component.translatable("salon.jaymoskingdoms.screen_note"), 8, cy - 94, Ui.DIM);
		}
	}

	private void drawRows(GuiGraphicsExtractor graphics, int x, int mouseX, int mouseY) {
		List<Row> rows = rows();
		this.scroll = Mth.clamp(this.scroll, 0, maxScroll());
		int top = rowsTop(), bottom = rowsBottom();
		boolean inside = mouseX >= x && mouseX < x + COLUMN_W && mouseY >= top && mouseY < bottom;
		graphics.enableScissor(x, top, x + COLUMN_W, bottom);
		int y = top - this.scroll;
		for (Row row : rows) {
			Component text = Component.translatable("gui.jaymoskingdoms.hair3d.row", Component.translatable("gui.jaymoskingdoms.hair3d.row." + row.label()),
				row.value());
			boolean onRow = inside && mouseY >= y && mouseY < y + ROW_H;
			Ui.button(graphics, this.font, x, y, ARROW_W, ROW_H, Component.literal("<"), Ui.GOLD, onRow && mouseX < x + ARROW_W, true);
			Ui.button(graphics, this.font, x + ARROW_W, y, COLUMN_W - 2 * ARROW_W, ROW_H, text, Ui.GOLD,
				onRow && mouseX >= x + ARROW_W && mouseX < x + COLUMN_W - ARROW_W, true);
			Ui.button(graphics, this.font, x + COLUMN_W - ARROW_W, y, ARROW_W, ROW_H, Component.literal(">"), Ui.GOLD,
				onRow && mouseX >= x + COLUMN_W - ARROW_W, true);
			y += STEP;
		}
		if (colours()) {
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.hair3d.row.colour"), x + 1, y + 2, COLUMN_W, Ui.DIM);
			y += HEADING_H;
			for (int i = 0; i < NATURAL.length; i++) {
				int sx = x + i % perSwatchRow() * (SWATCH + SWATCH_GAP), sy = y + i / perSwatchRow() * (SWATCH + SWATCH_GAP);
				boolean hover = inside && mouseX >= sx && mouseX < sx + SWATCH && mouseY >= sy && mouseY < sy + SWATCH;
				boolean picked = (this.color & 0xFFFFFF) == NATURAL[i];
				int rim = picked ? Ui.GOLD : hover ? Ui.TEXT : Ui.WELL_EDGE;
				graphics.fill(sx, sy, sx + SWATCH, sy + SWATCH, rim);
				graphics.fill(sx + (picked ? 2 : 1), sy + (picked ? 2 : 1), sx + SWATCH - (picked ? 2 : 1), sy + SWATCH - (picked ? 2 : 1),
					0xFF000000 | NATURAL[i]);
			}
		}
		graphics.disableScissor();
		int max = maxScroll();
		if (max > 0) {
			// a thin bar just outside the column: where in the rows you are
			int track = bottom - top, bar = Math.max(12, track * track / (track + max));
			int by = top + (track - bar) * this.scroll / max;
			graphics.fill(x + COLUMN_W + 2, top, x + COLUMN_W + 4, bottom, Ui.ROW);
			graphics.fill(x + COLUMN_W + 2, by, x + COLUMN_W + 4, by + bar, Ui.GOLD);
		}
	}

	/** You, turned {@link #yaw} round, in the box {@code x0, y0} to {@code x1, y1}, with the hair being picked on. */
	private void drawFigure(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
		Minecraft mc = Minecraft.getInstance();
		LivingEntity e = this.creator != null && this.creator.getVillager() != null ? this.creator.getVillager() : mc.player;
		if (e == null) {
			return;
		}
		float bodyRot = e.yBodyRot, bodyRotO = e.yBodyRotO, yRot = e.getYRot(), yRotO = e.yRotO, xRot = e.getXRot(), xRotO = e.xRotO,
			headRot = e.yHeadRot, headRotO = e.yHeadRotO;
		float turn = 180.0F + this.yaw;
		e.yBodyRot = turn;
		e.yBodyRotO = turn;
		e.setYRot(turn);
		e.yRotO = turn;
		e.setXRot(0.0F);
		e.xRotO = 0.0F;
		e.yHeadRot = turn;
		e.yHeadRotO = turn;
		EntityRenderState state;
		try {
			state = mc.getEntityRenderDispatcher().extractEntity(e, 1.0F);
		} finally {
			e.yBodyRot = bodyRot;
			e.yBodyRotO = bodyRotO;
			e.setYRot(yRot);
			e.yRotO = yRotO;
			e.setXRot(xRot);
			e.xRotO = xRotO;
			e.yHeadRot = headRot;
			e.yHeadRotO = headRotO;
		}
		// whatever hides you in the world (the life story's unborn body, invisibility, the first-person body) is off here
		state.isInvisible = false;
		state.lightCoords = 15728880;
		state.outlineColor = EntityRenderState.NO_OUTLINE;
		if (state instanceof AvatarRenderState avatar) {
			avatar.isSpectator = false;
		}
		IhgHair.notCameraBody(state);
		float h = e.getBbHeight();
		float scale = (y1 - y0) / (h * 1.2F);
		graphics.entity(state, scale, new Vector3f(0.0F, h / 2.0F, 0.0F), new Quaternionf().rotateZ((float)Math.PI), null, x0, y0, x1, y1);
	}

	// ---- input ---------------------------------------------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		double mx = event.x(), my = event.y();
		int cx = this.width / 2, cy = this.height / 2;
		if (mx >= cx - FIGURE_CX - FIGURE_HALF_W && mx < cx - FIGURE_CX + FIGURE_HALF_W && my >= cy - FIGURE_TOP && my < cy + FIGURE_BOTTOM) {
			this.dragging = true;
			return true;
		}
		int x = cx, top = rowsTop();
		if (mx < x || mx >= x + COLUMN_W || my < top || my >= rowsBottom()) {
			return false;
		}
		List<Row> rows = rows();
		int at = (int)my - top + this.scroll;
		int index = at / STEP;
		if (index < rows.size()) {
			if (at % STEP >= ROW_H) {
				return true;
			}
			rows.get(index).step().accept(mx < x + ARROW_W ? -1 : 1);
			changed();
			return true;
		}
		if (colours()) {
			int sy = at - rows.size() * STEP - HEADING_H;
			if (sy >= 0) {
				int line = sy / (SWATCH + SWATCH_GAP), col = (int)(mx - x) / (SWATCH + SWATCH_GAP);
				int i = line * perSwatchRow() + col;
				if (sy % (SWATCH + SWATCH_GAP) < SWATCH && (int)(mx - x) % (SWATCH + SWATCH_GAP) < SWATCH && col < perSwatchRow() && i < NATURAL.length) {
					this.color = NATURAL[i];
					changed();
				}
			}
		}
		return true;
	}

	private void changed() {
		this.scroll = Mth.clamp(this.scroll, 0, maxScroll());
		preview();
		Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
			net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (this.dragging) {
			this.yaw = Mth.wrapDegrees(this.yaw - (float)dx * 2.0F);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		this.dragging = false;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (maxScroll() > 0) {
			this.scroll = Mth.clamp(this.scroll - (int)Math.round(scrollY * STEP), 0, maxScroll());
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}
}
