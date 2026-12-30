package com.jaymospowers.client.power.web;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.ui.FlatButton;
import com.jaymospowers.costume.Costume;
import com.jaymospowers.costume.CostumeNet;
import com.jaymospowers.power.web.WebShooterLooks;
import com.jaymospowers.power.web.WebShooters;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The Costume Table's page for web shooters ({@link WebShooterLooks}): your arms with the look on (drag to turn), the
 * shapes, the dyes (and bare steel), what the change takes, and Fit. The server checks it all again.
 */
public final class WebShooterLookScreen extends Screen {
	private static final int W = 252, H = 186, ACCENT = 0xFFD0609A;
	private static final int PREVIEW_W = 108, PREVIEW_H = 118, SIDE_W = 120;
	/** The preview's size, and how high up you it looks (blocks: the wrists). */
	private static final int PREVIEW_SCALE = 96;
	private static final float PREVIEW_HEIGHT = 0.95F, TURN_PER_PIXEL = 1.6F;
	private static final int BUTTON_H = 14, BUTTON_PITCH = 16;
	private static final int SWATCH_W = 15, SWATCH_H = 9, SWATCHES_PER_ROW = 8;
	private static final int OK = 0xFF7CD67C, SHORT = 0xFFE06060;

	private final Screen back;
	private final BlockPos pos;
	private int look;
	private float yaw = 40.0F;
	private boolean dragging;
	private final Button[] shapes = new Button[WebShooterLooks.Shape.values().length];
	private Button steel, fit;

	public WebShooterLookScreen(Screen back, BlockPos pos, int look) {
		super(Component.translatable("screen.jaymospowers.web_shooter.title"));
		this.back = back;
		this.pos = pos;
		this.look = look;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return Math.max(4, (this.height - H) / 2);
	}

	private int contentY() {
		return top() + UiStyle.HEADER;
	}

	private int previewX() {
		return left() + 8;
	}

	private int sideX() {
		return previewX() + PREVIEW_W + 8;
	}

	private int swatchY() {
		return contentY() + this.shapes.length * BUTTON_PITCH + 2;
	}

	@Override
	protected void init() {
		for (WebShooterLooks.Shape shape : WebShooterLooks.Shape.values()) {
			int i = shape.ordinal();
			this.shapes[i] = addRenderableWidget(FlatButton.builder(shape.label(), b -> this.look = WebShooterLooks.of(shape, WebShooterLooks.dye(this.look)))
				.bounds(sideX(), contentY() + i * BUTTON_PITCH, SIDE_W, BUTTON_H).build());
		}
		this.steel = addRenderableWidget(FlatButton.builder(Component.translatable("item.jaymospowers.web_shooter.steel"),
			b -> this.look = WebShooterLooks.of(WebShooterLooks.shape(this.look), null)).bounds(sideX(), swatchY() + 2 * SWATCH_H + 3, SIDE_W, 12).build());
		int by = top() + H - 20;
		this.fit = addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.web_shooter.fit"),
			b -> ClientPlayNetworking.send(new WebShooterLooks.Fit(this.pos, this.look))).bounds(left() + W - 8 - 56, by, 56, BUTTON_H).build());
		addRenderableWidget(FlatButton.builder(Component.translatable("screen.jaymospowers.suit.done"), b -> onClose())
			.bounds(left() + W - 8 - 56 - 4 - 56, by, 56, BUTTON_H).build());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(this.back);
	}

	@Override
	public void tick() {
		LocalPlayer player = this.minecraft.player;
		if (player == null || player.distanceToSqr(Vec3.atCenterOf(this.pos)) > 64.0 || WebShooterLooks.pair(player) == null) {
			this.minecraft.gui.setScreen(null);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		int mouseX = (int)event.x(), mouseY = (int)event.y();
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return false;
		}
		if (UiStyle.over(mouseX, mouseY, previewX(), contentY(), PREVIEW_W, PREVIEW_H)) {
			this.dragging = true;
			return true;
		}
		DyeColor picked = swatchAt(mouseX, mouseY);
		if (picked != null) {
			this.look = WebShooterLooks.of(WebShooterLooks.shape(this.look), picked);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (this.dragging) {
			this.yaw = (this.yaw + (float)dx * TURN_PER_PIXEL) % 360.0F;
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		this.dragging = false;
		return super.mouseReleased(event);
	}

	private @Nullable DyeColor swatchAt(int mouseX, int mouseY) {
		int x = mouseX - sideX(), y = mouseY - swatchY();
		return x < 0 || y < 0 || x >= SWATCHES_PER_ROW * SWATCH_W || y >= 2 * SWATCH_H ? null
			: DyeColor.byId(y / SWATCH_H * SWATCHES_PER_ROW + x / SWATCH_W);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer player = this.minecraft.player;
		WebShooters.Load pair = player == null ? null : WebShooterLooks.pair(player);
		if (pair == null) {
			return;
		}
		UiStyle.panel(graphics, left(), top(), W, H, ACCENT);
		UiStyle.header(graphics, this.font, left(), top(), W, new ItemStack(WebShooters.SHOOTER), this.title,
			Component.translatable("screen.jaymospowers.web_shooter.sub"), ACCENT, 0);
		preview(graphics, player);
		DyeColor dye = WebShooterLooks.dye(this.look);
		for (DyeColor colour : DyeColor.values()) {
			int i = colour.getId();
			int cx = sideX() + i % SWATCHES_PER_ROW * SWATCH_W, cy = swatchY() + i / SWATCHES_PER_ROW * SWATCH_H;
			graphics.fill(cx, cy, cx + SWATCH_W - 1, cy + SWATCH_H - 1, 0xFF000000 | colour.getTextureDiffuseColor());
			if (colour == dye) {
				graphics.outline(cx - 1, cy - 1, SWATCH_W + 1, SWATCH_H + 1, UiStyle.TEXT);
			}
		}
		for (int i = 0; i < this.shapes.length; i++) {
			this.shapes[i].active = i != WebShooterLooks.shape(this.look).ordinal();
		}
		this.steel.active = dye != null;
		cost(graphics, player, pair.look());
		super.extractRenderState(graphics, mouseX, mouseY, a);
		DyeColor hovered = swatchAt(mouseX, mouseY);
		if (hovered != null) {
			UiStyle.tip(graphics, this.font, Costume.colourName(hovered), mouseX, mouseY);
		}
	}

	/** What the change takes, against what you carry. */
	private void cost(GuiGraphicsExtractor graphics, LocalPlayer player, int now) {
		int y = contentY() + PREVIEW_H + 5;
		int x = previewX();
		boolean enough = now != this.look;
		if (now == this.look) {
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.web_shooter.same"), x, y + 4, W - 16, UiStyle.HINT);
		} else {
			List<CostumeNet.Need> needs = WebShooterLooks.cost(now, this.look);
			if (needs.isEmpty() || player.isCreative()) {
				UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.costume.free"), x, y + 4, W - 16, UiStyle.HINT);
				needs = List.of();
			}
			for (CostumeNet.Need need : needs) {
				int have = need.have(player);
				boolean ok = have >= need.count();
				enough &= ok;
				graphics.item(need.icon(), x, y);
				String text = Math.min(have, 99) + "/" + need.count();
				graphics.text(this.font, text, x + 17, y + 4, ok ? OK : SHORT);
				x += 17 + this.font.width(text) + 6;
			}
		}
		this.fit.active = enough;
	}

	/** Your arms with the look on, turned by dragging. */
	private void preview(GuiGraphicsExtractor graphics, LocalPlayer player) {
		int px = previewX(), py = contentY();
		graphics.fill(px, py, px + PREVIEW_W, py + PREVIEW_H, UiStyle.ROW_ALT);
		EntityRenderer<? super LivingEntity, ?> renderer = this.minecraft.getEntityRenderDispatcher().getRenderer((LivingEntity)player);
		EntityRenderState[] made = new EntityRenderState[1];
		WebShootersClient.withLook(this.look, () -> made[0] = renderer.createRenderState(player, 1.0F));
		EntityRenderState state = made[0];
		state.shadowPieces.clear();
		state.outlineColor = 0;
		if (state instanceof LivingEntityRenderState living) {
			living.bodyRot = 180.0F + this.yaw;
			living.yRot = 0.0F;
			living.xRot = 0.0F;
			living.boundingBoxWidth = living.boundingBoxWidth / living.scale;
			living.boundingBoxHeight = living.boundingBoxHeight / living.scale;
			living.scale = 1.0F;
		}
		Quaternionf rotation = new Quaternionf().rotateZ((float)Math.PI);
		Quaternionf camera = new Quaternionf().rotateX(-8.0F * (float)(Math.PI / 180.0));
		rotation.mul(camera);
		graphics.entity(state, PREVIEW_SCALE, new Vector3f(0.0F, PREVIEW_HEIGHT, 0.0F), rotation, camera, px, py, px + PREVIEW_W, py + PREVIEW_H);
	}
}
