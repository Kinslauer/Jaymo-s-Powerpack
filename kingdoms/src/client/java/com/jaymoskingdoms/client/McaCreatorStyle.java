package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.LifeStory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Andy: "Can you match it to our style, with the reason title replacing MCA's?" MCA's start-up creator
 * ({@code DestinyScreen}) and its character editor ({@code VillagerEditorScreen}) drawn in the pack's look: a dark
 * backdrop, gold-framed panels ({@link Ui#panelFramed}), a soft glow behind the figure, flat buttons and sliders, and
 * the pack's REASON title where MCA put its "Minecraft Comes Alive" banner. Only touched when MCA is loaded.
 */
public final class McaCreatorStyle {
	/** The pack's title (bundled in Kingdoms as well as Powers' {@code ReasonLogoMixin}): 1024x320, drawn at 256x80. */
	private static final Identifier REASON_LOGO = JaymosKingdoms.id("textures/gui/title/reason.png");
	private static final int LOGO_W = 256, LOGO_H = 80;
	/** The creator's backdrop is solid, so the world stays hidden as it is behind the life story ({@code StoryCurtain}). */
	private static final int BACK = Ui.GREY ? 0xFF18181C : 0xFF0A0A10;
	/** The editor opened in the world (not the creator) lets a little of the world through. */
	private static final int BACK_IN_WORLD = Ui.GREY ? 0xD018181C : 0xD00A0A10;
	private static final int SLIDER_FILL = (com.jaymoskingdoms.client.Ui.GOLD & 0xFFFFFF | 0x38000000), SLIDER_FILL_OFF = 0x20808080, HANDLE_W = 6;
	/** The frame round MCA's editor: its two 175-wide columns, tabs at {@code height / 2 - 105}, Done at {@code + 98}. */
	private static final int FRAME_HALF_W = 183, FRAME_TOP_OFF = 113, FRAME_H = 239;

	/** The inside bottom of the frame round MCA's editor (what its right column has to stay above). */
	public static int frameInsideBottom(int height) {
		return height / 2 - FRAME_TOP_OFF + FRAME_H - 6;
	}
	/** The card round MCA's name page: its heading at {@code height / 2 - 24}, Accept ending at {@code + 102}. */
	private static final int INTRO_HALF_W = 104, INTRO_TOP_OFF = 42, INTRO_H = 158;

	private McaCreatorStyle() {
	}

	/**
	 * Whether MCA's start-up creator should skip its "Who are you?" page and open on its General tab (which has the name
	 * box too): the life story has already asked who you are, or was skipped into the creator's Life tab ({@link CreatorTab}).
	 */
	public static boolean skipIntro() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return false;
		}
		return CreatorTab.on() || LifeStory.of(player) != null || player.getAttached(LifeStory.GENDER) != null;
	}

	/**
	 * Everything behind MCA's widgets on {@code page}: the backdrop, the frame round the page's layout, the glow behind
	 * the figure and, on the start-up creator ({@code creator}), the REASON title above it.
	 */
	public static void drawBackground(GuiGraphicsExtractor graphics, Font font, int width, int height, String page, boolean creator,
		boolean selectionPage, boolean drawEntity) {
		graphics.fill(0, 0, width, height, creator ? BACK : BACK_IN_WORLD);
		int cx = width / 2, cy = height / 2;
		if (page == null || "loading".equals(page)) {
			return;
		}
		if ("intro".equals(page)) {
			int cardTop = cy - INTRO_TOP_OFF;
			Ui.panelFramed(graphics, cx - INTRO_HALF_W, cardTop, INTRO_HALF_W * 2, INTRO_H, Ui.GOLD);
			titleAbove(graphics, font, cx, cardTop);
			return;
		}
		if ("story".equals(page) || "destiny".equals(page)) {
			// (the start's text and buttons sit round the middle: the title goes over them)
			titleAbove(graphics, font, cx, cy - 60);
			return;
		}
		if (selectionPage) {
			Ui.panelFramed(graphics, 12, 12, Math.max(40, width - 24), Math.max(40, height - 24), Ui.GOLD);
			return;
		}
		int frameX = cx - FRAME_HALF_W, frameY = cy - FRAME_TOP_OFF;
		Ui.panelFramed(graphics, frameX, frameY, FRAME_HALF_W * 2, FRAME_H, Ui.GOLD);
		// (the figure's column on the left, the settings on the right)
		graphics.fill(cx - 4, cy - 81, cx - 3, cy + 120, Ui.ROW);
		if (drawEntity) {
			drawFigureBackdrop(graphics, cx - 88, cy + 11, 74, 146);
		}
		if (creator) {
			titleAbove(graphics, font, cx, frameY);
		}
	}

	/** The REASON title in the room above {@code top}, as big as fits (never past its own size); none if too little room. */
	private static void titleAbove(GuiGraphicsExtractor graphics, Font font, int cx, int top) {
		// (6 clear above the frame: MCA's small model hint sits just over it)
		int room = top - 8;
		if (room < 20) {
			return;
		}
		int h = Math.min(LOGO_H, room);
		drawReasonTitle(graphics, font, cx, Math.max(2, (top - 6 - h) / 2), h);
	}

	/** The REASON title centred on {@code cx}, {@code h} tall (its width kept in proportion). */
	public static void drawReasonTitle(GuiGraphicsExtractor graphics, Font font, int cx, int y, int h) {
		if (Minecraft.getInstance().getResourceManager().getResource(REASON_LOGO).isPresent()) {
			int w = Math.max(1, h * LOGO_W / LOGO_H);
			graphics.blit(RenderPipelines.GUI_TEXTURED, REASON_LOGO, cx - w / 2, y, 0.0F, 0.0F, w, h, w, h);
		} else {
			// (Powers missing: the word, in the pack's gold)
			graphics.centeredText(font, Component.literal("REASON"), cx, y + h / 2 - 4, Ui.GOLD);
		}
	}

	/** A soft gold glow and a floor shadow behind the editor's figure, as the pack's own pickers have. */
	private static void drawFigureBackdrop(GuiGraphicsExtractor graphics, int cx, int cy, int halfW, int h) {
		int r = Math.min(halfW, (int)(h * 0.44F));
		int rgb = Ui.GOLD & 0x00FFFFFF;
		int rings = 6;
		for (int k = 0; k < rings; k++) {
			int rr = r - r * k / rings;
			for (int dy = -rr; dy <= rr; dy++) {
				int half = (int)Math.sqrt((double)rr * rr - (double)dy * dy);
				graphics.fill(cx - half, cy + dy, cx + half, cy + dy + 1, 0x0A000000 | rgb);
			}
		}
		int feet = cy + (int)(h * 0.44F);
		int a = Math.max(10, halfW / 2);
		for (int k = 0; k < 2; k++) {
			int aa = a - k * a / 3, b = 3 - k;
			for (int dy = -b; dy <= b; dy++) {
				int half = (int)(aa * Math.sqrt(1.0 - (double)dy * dy / ((b + 1.0) * (b + 1.0))));
				graphics.fill(cx - half, feet + dy, cx + half, feet + dy + 1, 0x50000000);
			}
		}
	}

	/** A button's plate in the pack's flat look ({@link Ui#button}) with no label: MCA's button draws its own label over it. */
	public static void drawButtonPlate(GuiGraphicsExtractor graphics, int x, int y, int w, int h, boolean hover, boolean active) {
		Ui.button(graphics, Minecraft.getInstance().font, x, y, w, h, Component.empty(), Ui.GOLD, hover, active);
	}

	/** A slider in the pack's look: a sunken well, a gold fill to the value, a gold handle and the label centred over it. */
	public static void drawSlider(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, int h, Component label, double value,
		boolean hover, boolean active) {
		Ui.well(graphics, x, y, w, h);
		int innerW = Math.max(0, w - 2);
		double clamped = Math.clamp(value, 0.0, 1.0);
		int fillW = (int)Math.round(clamped * innerW);
		if (fillW > 0) {
			graphics.fill(x + 1, y + 1, x + 1 + fillW, y + h - 1, active ? SLIDER_FILL : SLIDER_FILL_OFF);
		}
		int rim = !active ? Ui.BUTTON_RIM_OFF : hover ? Ui.TEXT : Ui.FRAME;
		graphics.fill(x, y, x + w, y + 1, rim);
		graphics.fill(x, y + h - 1, x + w, y + h, rim);
		graphics.fill(x, y + 1, x + 1, y + h - 1, rim);
		graphics.fill(x + w - 1, y + 1, x + w, y + h - 1, rim);
		int hx = x + 1 + (int)Math.round(clamped * Math.max(0, innerW - HANDLE_W));
		int handle = !active ? Ui.BUTTON_RIM_OFF : hover ? Ui.TEXT : Ui.GOLD;
		graphics.fill(hx, y + 2, hx + HANDLE_W, y + h - 2, handle);
		Ui.lineCentred(graphics, font, label, x + w / 2, y + (h - 8) / 2, w - 8, active ? Ui.TEXT : Ui.HINT);
	}
}
