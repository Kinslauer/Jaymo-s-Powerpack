package com.jaymoskingdoms.client.hair;

import com.jaymoskingdoms.HairGrowth;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Andy: "where is the hair customization?" The Beard button on the Hair page of MCA's start-up creator
 * ({@code McaCreatorBeardMixin}), for a man: clean-shaven, stubble, a short beard or a full one, sent to the server
 * ({@link HairGrowth.StartBeard}) as it is picked. It sits beside MCA's Advanced Hair button, which gives it half its width.
 */
public final class CreatorBeard {
	/** MCA's Advanced Hair button's label key, and the half width the two buttons share (MCA's own half buttons are 87). */
	private static final String ADVANCED = "gui.villager_editor.advancedHair";
	private static final int HALF = 87;
	private static final String[] KEYS = {"none", "stubble", "short", "full"};
	/** The beard picked in this creator (-1: none picked yet, so it shows the beard the server last told us of). */
	private static int picked = -1;

	private CreatorBeard() {
	}

	/** MCA's Hair page has just been built ({@code widgets}, its widgets): halve Advanced Hair and put the Beard button beside it. */
	public static void build(List<? extends GuiEventListener> widgets, Consumer<AbstractWidget> add) {
		if (!ClientPlayNetworking.canSend(HairGrowth.StartBeard.TYPE)) {
			return;
		}
		AbstractWidget advanced = null;
		for (GuiEventListener w : widgets) {
			if (w instanceof AbstractWidget a && a.getMessage().getContents() instanceof TranslatableContents t && ADVANCED.equals(t.getKey())) {
				advanced = a;
				break;
			}
		}
		if (advanced == null) {
			return;
		}
		advanced.setWidth(HALF);
		add.accept(button(advanced.getX() + advanced.getWidth() + 1, advanced.getY(), HALF, advanced.getHeight()));
	}

	/**
	 * The Beard button at {@code x, y} ({@code w} by {@code h}): each press picks the next beard. Also on Immersive Hair
	 * Growth's editor when it is the creator's Hair page ({@code CreatorHairScreen}).
	 */
	public static Button button(int x, int y, int w, int h) {
		if (picked < 0 && HairClient.info == null && ClientPlayNetworking.canSend(HairGrowth.Ask.TYPE)) {
			// ask what beard you have (a body made again keeps its old one); the label shows it from the next visit
			ClientPlayNetworking.send(new HairGrowth.Ask());
		}
		return Button.builder(label(), b -> {
			picked = (shown() + 1) % KEYS.length;
			ClientPlayNetworking.send(new HairGrowth.StartBeard(picked));
			b.setMessage(label());
		}).bounds(x, y, w, h).tooltip(Tooltip.create(Component.translatable("gui.jaymoskingdoms.creator_beard.tip"))).build();
	}

	/** The creator is done (or left): the next one starts from the beard you have. */
	public static void reset() {
		picked = -1;
	}

	private static int shown() {
		if (picked >= 0) {
			return picked;
		}
		return HairClient.info != null && HairClient.info.beard() >= 0 ? Math.min(HairClient.info.beard(), KEYS.length - 1) : 0;
	}

	private static Component label() {
		return Component.translatable("gui.jaymoskingdoms.creator_beard", Component.translatable("gui.jaymoskingdoms.creator_beard." + KEYS[shown()]));
	}
}
