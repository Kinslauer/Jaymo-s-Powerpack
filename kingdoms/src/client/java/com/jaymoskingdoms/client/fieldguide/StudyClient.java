package com.jaymoskingdoms.client.fieldguide;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.fieldguide.FieldGuide;
import com.jaymoskingdoms.fieldguide.Studying;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * The client half of {@link Studying}: with a beast held by the lock-on, a line at the right edge of the screen (among the
 * other key hints) says what the Inspect key does to it, "hold T: Study" with a bar that fills while it's held, or "T: Show
 * info" once it's known, which opens its page; for those who can track, a second line says Sneak with the key follows its trail. While the key is held the camera keeps the beast in view
 * ({@code LockOnClient#softFollow}); turning the mouse takes it back, and let go of, it's yours again.
 */
public final class StudyClient {
	/** Under Powers' own key hints, which are row 40 of the same zone. */
	private static final int ROW = 41;
	private static final int LINE = 10, PAD = 3, BAR = 3;
	/** The bar goes this share of the way to where the server says it is each tick, and ticks to fade in or out. */
	private static final float CATCH_UP = 0.35F, FADE_TICKS = 6.0F;
	private static final String KEY = "key.jaymospowers.inspect", QUIET = "jaymos:fight_quiet_until";

	private static Studying.State state = Studying.State.NONE;
	/** What was last on the line, kept while it fades out. */
	private static Studying.State shown = Studying.State.NONE;
	/** The key is down on this entity as far as the server knows (-1: it isn't), and it was down last tick. */
	private static int holding = -1;
	/** Whom this press of the key began studying (-1: nobody), so one lost from sight a moment is taken up again without a new press. */
	private static int pressedOn = -1;
	private static boolean wasDown;
	private static float fade, lastFade, bar, lastBar;
	private static @Nullable Method hints;

	private StudyClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Studying.State.TYPE, (payload, context) -> state = payload);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			state = shown = Studying.State.NONE;
			holding = pressedOn = -1;
			fade = lastFade = bar = lastBar = 0.0F;
		});
		ClientTickEvents.END_CLIENT_TICK.register(StudyClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosKingdoms.id("study"), StudyClient::draw);
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class.forName("com.jaymospowers.client.LockOnClient").getField("softFollow").set(null, (BooleanSupplier) () -> holding >= 0);
				hints = Class.forName("com.jaymospowers.client.hud.TipCard").getMethod("enabled");
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosKingdoms.LOGGER.debug("Jaymo's Powers' camera won't follow what you study (older Powers?)", e);
			}
		}
	}

	private static void tick(Minecraft minecraft) {
		lastFade = fade;
		lastBar = bar;
		KeyMapping key = KeyMapping.get(KEY);
		boolean on = key != null && minecraft.player != null && minecraft.gui.screen() == null && state.does() != Studying.NOTHING && locked() == state.id();
		boolean down = on && key.isDown();
		boolean works = state.does() == Studying.PAGE || state.does() == Studying.ABILITY;
		if (holding >= 0 && (!down || !works || holding != state.id())) {
			if (minecraft.getConnection() != null) {
				ClientPlayNetworking.send(new Studying.Hold(holding, false));
			}
			holding = -1;
		}
		if (key == null || !key.isDown()) {
			pressedOn = -1;
		}
		if (down && holding < 0 && works && (!wasDown || pressedOn == state.id())) {
			holding = pressedOn = state.id();
			ClientPlayNetworking.send(new Studying.Hold(holding, true));
		} else if (down && !wasDown && state.track() != Studying.UNTRACKED && minecraft.options.keyShift.isDown()) {
			ClientPlayNetworking.send(new Studying.Track(state.id()));
		} else if (down && !wasDown && !works) {
			// (never a book over your eyes in the middle of a fight)
			if (FieldGuide.ON && minecraft.level != null && !fighting()) {
				Entity beast = minecraft.level.getEntity(state.id());
				if (beast != null) {
					FieldGuideClientTies.open(beast.getType());
				}
			}
		}
		wasDown = key != null && key.isDown();
		boolean show = on && (holding >= 0 || !fighting() && hintsOn());
		if (show) {
			if (shown.id() != state.id() || shown.does() != state.does()) {
				bar = lastBar = 0.0F;
			}
			shown = state;
		}
		bar += (shown.percent() / 100.0F - bar) * CATCH_UP;
		fade = Mth.clamp(fade + (show ? 1.0F : -1.0F) / FADE_TICKS, 0.0F, 1.0F);
	}

	/** Whom the lock holds, the social one (while you're turned toward them) or a fight's, or -1. */
	private static int locked() {
		int soft = PowersCompat.softLockId();
		return soft < 0 ? PowersCompat.lockedId() : PowersCompat.attendingHail() ? soft : -1;
	}

	/** The fight's quiet (Powers' {@code MessageLine}): no hints from your first blow until a few seconds after the last. */
	private static boolean fighting() {
		return FabricLoader.getInstance().getObjectShare().get(QUIET) instanceof AtomicLong until && System.nanoTime() - until.get() < 0L;
	}

	/** Whether Powers shows hints at all (/hints). */
	private static boolean hintsOn() {
		try {
			return hints == null || (boolean) hints.invoke(null);
		} catch (ReflectiveOperationException e) {
			return true;
		}
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float partial = delta.getGameTimeDeltaPartialTick(false), visible = Mth.lerp(partial, lastFade, fade);
		if (visible <= 0.02F || shown.does() == Studying.NOTHING) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		boolean works = shown.does() != Studying.KNOWN;
		int gold = HudStyle.GOLD & 0xFFFFFF, dim = HudStyle.DIM & 0xFFFFFF;
		Component text = (works ? Component.translatable("gui.jaymoskingdoms.study.hold").withColor(dim).append(" ") : Component.empty())
			.append(Component.keybind(KEY).withColor(gold)).append(Component.literal(": ").withColor(dim))
			.append(Component.translatable("gui.jaymoskingdoms.study." + switch (shown.does()) {
				case Studying.PAGE -> "page";
				case Studying.ABILITY -> "ability";
				default -> "known";
			}).withColor(HudStyle.TEXT & 0xFFFFFF));
		Component track = shown.track() == Studying.UNTRACKED ? null : Component.empty().append(Component.keybind("key.sneak").withColor(gold))
			.append(Component.literal(" + ").withColor(dim)).append(Component.keybind(KEY).withColor(gold)).append(Component.literal(": ").withColor(dim))
			.append(Component.translatable("gui.jaymoskingdoms.study." + (shown.track() == Studying.TRACKING ? "untrack" : "track")).withColor(HudStyle.TEXT & 0xFFFFFF));
		int inside = Math.max(minecraft.font.width(text), track == null ? 0 : minecraft.font.width(track));
		int w = inside + PAD * 2, h = LINE + PAD * 2 - 1 + (works ? BAR + 1 : 0) + (track == null ? 0 : LINE);
		int[] at = HudZones.place(HudZones.EDGE, "jaymoskingdoms:study", ROW, w, h);
		if (at == null) {
			return;
		}
		graphics.fill(at[0], at[1], at[0] + w, at[1] + h, HudStyle.alpha(HudStyle.PLATE_SOFT, visible));
		// (right-aligned, as the hints above it)
		graphics.text(minecraft.font, text, at[0] + w - PAD - minecraft.font.width(text), at[1] + PAD, HudStyle.alpha(0xFFFFFFFF, visible), true);
		if (track != null) {
			graphics.text(minecraft.font, track, at[0] + w - PAD - minecraft.font.width(track), at[1] + PAD + LINE, HudStyle.alpha(0xFFFFFFFF, visible), true);
		}
		if (works) {
			int y = at[1] + PAD + LINE;
			graphics.fill(at[0] + PAD, y, at[0] + PAD + inside, y + BAR, HudStyle.alpha(HudStyle.TRACK, visible));
			graphics.fill(at[0] + PAD, y, at[0] + PAD + Math.round(inside * Mth.clamp(Mth.lerp(partial, lastBar, bar), 0.0F, 1.0F)), y + BAR,
				HudStyle.alpha(HudStyle.GOLD, visible));
		}
	}
}
