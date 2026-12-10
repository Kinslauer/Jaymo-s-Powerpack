package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Heritage;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/**
 * Andy (2026-12-10): "the old stir message needs to be removed, players should see the heritage unlock next time they spawn
 * like an achievement toast". Back from a death, the earned heritages woken since come up as one toast in the advancement
 * frame ({@link Heritage.Awoke}): "New heritage unlocked" over their names, each heritage's own icon from the heritage
 * screen, and the low amethyst chime the old chat line had.
 */
final class HeritageToast implements Toast {
	private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("toast/advancement");
	private static final int TEXT_X = 30, TEXT_WIDTH = 125;
	/** How long it stays, and how long each name shows when they take turns (milliseconds, before the game's own toast-time setting). */
	private static final long SHOWN = 5000L, EACH = 2000L;

	private final List<ItemStack> icons = new ArrayList<>();
	private final List<Component> names = new ArrayList<>();
	private Visibility wanted = Visibility.HIDE;

	private HeritageToast(List<String> keys) {
		for (String key : keys) {
			Heritage.Kind kind = Heritage.Kind.byKey(key);
			if (kind != null) {
				this.icons.add(new ItemStack(kind.icon));
				this.names.add(Component.translatable("heritage.jaymoskingdoms." + kind.key()));
			}
		}
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Heritage.Awoke.TYPE, (payload, context) -> {
			HeritageToast toast = new HeritageToast(payload.keys());
			if (toast.names.isEmpty()) {
				return;
			}
			Minecraft minecraft = context.client();
			minecraft.gui.toastManager().addToast(toast);
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6F, 1.0F));
		});
	}

	@Override
	public Visibility getWantedVisibility() {
		return this.wanted;
	}

	@Override
	public void update(ToastManager manager, long time) {
		long last = SHOWN + EACH * Math.max(0, this.names.size() - 1);
		this.wanted = time >= last * manager.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long time) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND, 0, 0, this.width(), this.height());
		graphics.text(font, Component.translatable("toast.jaymoskingdoms.heritage.unlocked"), TEXT_X, 7, 0xFFFFFF00, false);
		// every name on one line when they fit; else they take turns, each with its own icon
		Component all = ComponentUtils.formatList(this.names, Component.literal(", "));
		int turn = (int) (time / EACH % this.names.size());
		if (font.width(all) <= TEXT_WIDTH) {
			graphics.text(font, all, TEXT_X, 18, 0xFFFFFFFF, false);
		} else {
			graphics.text(font, this.names.get(turn), TEXT_X, 18, 0xFFFFFFFF, false);
		}
		graphics.fakeItem(this.icons.get(turn), 8, 8);
	}
}
