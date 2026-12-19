package com.jaymoskingdoms.client;

import com.jaymoskingdoms.FieldHeralds;
import com.jaymoskingdoms.client.ui.FlatButton;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * (Andy's field-battle pick p3) The orders screen while you lead a host in the field ({@link FieldHeralds}): opened by
 * the Orders key in place of your followers'. One row a part (the whole host, foot, archers, horse, engines), one button
 * an order (hold, advance, loose, charge, fall back, or the captain's call); each part's order now beside it. Your own
 * people's orders are a button away, as ever.
 */
public final class HostOrdersScreen extends Screen {
	private static final int LABEL_W = 84, BUTTON_W = 62, ROW = 22, NOW_W = 86, PAD = 14, HEAD = 30;
	private static final int[] PARTS = {FieldHeralds.ALL, FieldHeralds.FOOT, FieldHeralds.ARCHERS, FieldHeralds.HORSES, FieldHeralds.ENGINES};
	private static final int[] ORDERS = {FieldHeralds.HOLD, FieldHeralds.ADVANCE, FieldHeralds.LOOSE, FieldHeralds.CHARGE, FieldHeralds.FALL_BACK,
		FieldHeralds.CAPTAIN};

	private HostOrdersScreen() {
		super(Component.translatable("gui.jaymoskingdoms.field.title"));
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(FieldHeralds.Leading.TYPE, (payload, context) -> FieldHeralds.clientLeading = payload.orders());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> FieldHeralds.clientLeading = -1);
	}

	/** Whether the Orders key opens this (you lead a host in the field). */
	static boolean leading() {
		return FieldHeralds.clientLeading >= 0 && ClientPlayNetworking.canSend(FieldHeralds.Order.TYPE);
	}

	static void open() {
		Minecraft.getInstance().gui.setScreen(new HostOrdersScreen());
	}

	private int width0() {
		return PAD * 2 + LABEL_W + ORDERS.length * (BUTTON_W + 2) + NOW_W;
	}

	private int height0() {
		return HEAD + PARTS.length * ROW + ROW + 16;
	}

	private int left0() {
		return (this.width - width0()) / 2;
	}

	private int top0() {
		return Math.max(4, (this.height - height0()) / 2);
	}

	@Override
	protected void init() {
		int x = left0() + PAD + LABEL_W, y = top0() + HEAD;
		for (int r = 0; r < PARTS.length; r++) {
			int part = PARTS[r];
			for (int c = 0; c < ORDERS.length; c++) {
				int order = ORDERS[c];
				addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.field.order." + order), b -> {
					ClientPlayNetworking.send(new FieldHeralds.Order(part, order));
					onClose();
				}).bounds(x + c * (BUTTON_W + 2), y + r * ROW, BUTTON_W, 18).build());
			}
		}
		// your own people, as ever
		addRenderableWidget(FlatButton.builder(Component.translatable("gui.jaymoskingdoms.field.company_orders"), b -> FollowersScreen.openAll())
			.bounds(x, y + PARTS.length * ROW + 4, BUTTON_W * 3, 18)
			.tooltip(Ui.tipOf(Component.translatable("gui.jaymoskingdoms.field.company_orders.desc"))).build());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		int x = left0(), y = top0(), w = width0();
		RosterLayout.frame(graphics, this.font, x, y, w, height0(), this.title, null);
		int now = FieldHeralds.clientLeading;
		FieldHeralds.Leading told = new FieldHeralds.Leading(now);
		for (int r = 0; r < PARTS.length; r++) {
			int part = PARTS[r], ry = y + HEAD + r * ROW + 5;
			Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.field.part." + part), x + PAD, ry, LABEL_W - 4, Ui.GOLD);
			if (part >= 0 && now >= 0) {
				Ui.line(graphics, this.font, Component.translatable("gui.jaymoskingdoms.field.now",
					Component.translatable("gui.jaymoskingdoms.field.order." + told.of(part))), x + PAD + LABEL_W + ORDERS.length * (BUTTON_W + 2) + 4, ry,
					NOW_W - 6, Ui.DIM);
			}
		}
		super.extractRenderState(graphics, mouseX, mouseY, a);
	}
}
