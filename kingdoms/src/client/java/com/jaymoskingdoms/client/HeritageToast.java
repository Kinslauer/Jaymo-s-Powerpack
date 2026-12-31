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
	/** Each name's heading: a blood woken, or (Andy 2026-12-11) a start opened by meeting a people. */
	private final List<Component> titles = new ArrayList<>();
	private Visibility wanted = Visibility.HIDE;
	private boolean chimed;

	private HeritageToast(List<String> keys) {
		for (String key : keys) {
			Heritage.Kind kind = Heritage.Kind.byKey(key);
			if (kind != null) {
				this.icons.add(new ItemStack(kind.icon));
				this.names.add(Component.translatable("heritage.jaymoskingdoms." + kind.key()));
				this.titles.add(Component.translatable("toast.jaymoskingdoms.heritage.unlocked"));
			} else if (key.startsWith(com.jaymoskingdoms.RaisedPeoples.PEOPLE_KEY)) {
				// (Andy 2026-12-11) a people met: their start is open now
				String met = key.substring(com.jaymoskingdoms.RaisedPeoples.PEOPLE_KEY.length());
				this.icons.add(new ItemStack(net.minecraft.world.item.Items.LANTERN));
				this.names.add(Component.translatable("toast.jaymoskingdoms.people_met", Component.translatable("story.jaymoskingdoms.people.met." + met)));
				this.titles.add(Component.translatable("toast.jaymoskingdoms.start.unlocked"));
			} else if (key.startsWith(com.jaymoskingdoms.RaisedPeoples.HAVEN_KEY)) {
				// one of a haven's blood met: born in a haven is open to that blood now
				Heritage.Kind blood = Heritage.Kind.byKey(key.substring(com.jaymoskingdoms.RaisedPeoples.HAVEN_KEY.length()));
				if (blood != null) {
					this.icons.add(new ItemStack(blood.icon));
					this.names.add(Component.translatable("toast.jaymoskingdoms.haven_met", Component.translatable("heritage.jaymoskingdoms." + blood.key())));
					this.titles.add(Component.translatable("toast.jaymoskingdoms.start.unlocked"));
				}
			}
		}
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Heritage.Awoke.TYPE, (payload, context) -> {
			HeritageToast toast = new HeritageToast(payload.keys());
			if (toast.names.isEmpty()) {
				return;
			}
			// (the chime sounds as it first shows: a toast can wait for the player's first steps, FirstSteps)
			context.client().gui.toastManager().addToast(toast);
		});
	}

	@Override
	public Visibility getWantedVisibility() {
		return this.wanted;
	}

	@Override
	public void update(ToastManager manager, long time) {
		if (!this.chimed) {
			this.chimed = true;
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.6F, 1.0F));
		}
		long last = SHOWN + EACH * Math.max(0, this.names.size() - 1);
		this.wanted = time >= last * manager.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long time) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BACKGROUND, 0, 0, this.width(), this.height());
		// every name on one line when they fit and share a heading; else they take turns, each with its own icon and heading
		Component all = ComponentUtils.formatList(this.names, Component.literal(", "));
		int turn = (int) (time / EACH % this.names.size());
		boolean oneHeading = this.titles.stream().distinct().count() <= 1;
		graphics.text(font, this.titles.get(oneHeading ? 0 : turn), TEXT_X, 7, 0xFFFFFF00, false);
		if (oneHeading && font.width(all) <= TEXT_WIDTH) {
			graphics.text(font, all, TEXT_X, 18, 0xFFFFFFFF, false);
		} else {
			graphics.text(font, this.names.get(turn), TEXT_X, 18, 0xFFFFFFFF, false);
		}
		graphics.fakeItem(this.icons.get(turn), 8, 8);
	}
}
