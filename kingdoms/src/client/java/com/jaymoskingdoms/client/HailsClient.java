package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.Hails.Act;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Temperaments;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoublePredicate;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The client half of {@link Hails}: while Powers' social lock (out of combat mode, a dot) holds someone the server says can
 * hear you, what you can say is listed to the left of the dot, the pick in white. The scroll wheel moves the pick (Powers hands
 * it the wheel then, {@code LockOnClient#softScroll}) and right click says it ({@code mixin.tweaks.HailUseMixin}), from as
 * far off as {@link Hails#RANGE} (Andy: "the point is to be able to engage with villagers from a distance outside of talk
 * range"). Greet is the first pick; last on the list, only within a plain right click's reach of one of MCA's folk, is what
 * right click always did there (talk, bow, introduce yourself). The dot turns amber, then red, as they grow tense with you ({@code LockOnClient#dotColour}). Kingdoms
 * also tells Powers who a lock may stay social on ({@code LockOnClient#social}): people, its folk (raiders too, to get the
 * drop on), and anything not a monster.
 */
public final class HailsClient {
	/** The list's stand-in for the plain right click. */
	static final int TALK = -1;
	/** Gap (gui pixels) between the dot and the list's right edge, and each line's height. */
	static final int GAP = 8, LINE = 10;
	/** The pick's colour, the rest's, and the dot's as tension rises (ARGB). */
	static final int PICKED = 0xFFFFFFFF, OTHER = 0xFFA8A8A8;
	static final int CALM = 0xFFFFFFFF, TENSE = 0xFFFFC040, SQUARED = 0xFFFF5A46;
	/** One step of the pick per this much wheel (a notch is 1). */
	static final double SCROLL_STEP = 1.0;

	private static Hails.Offer offer = new Hails.Offer(-1, 0, 0);
	/** The pick ({@link Act} ordinal, or {@link #TALK}) and whom it was made for. */
	private static int picked = TALK;
	private static int pickedFor = -1;
	private static double wheel;
	/** Said something this press of use (holding it repeats the click). */
	private static boolean said;
	private static java.lang.reflect.@Nullable Field dotX, dotY;

	private HailsClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Hails.Offer.TYPE, (payload, context) -> offer = payload);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			offer = new Hails.Offer(-1, 0, 0);
			pickedFor = -1;
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.options.keyUse.isDown()) {
				said = false;
			}
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosKingdoms.id("hails"), HailsClient::draw);
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> lock = Class.forName("com.jaymospowers.client.LockOnClient");
				lock.getField("social").set(null, (Predicate<LivingEntity>)HailsClient::social);
				lock.getField("dotColour").set(null, (ToIntFunction<LivingEntity>)HailsClient::dot);
				lock.getField("softScroll").set(null, (DoublePredicate)HailsClient::scroll);
				dotX = lock.getField("dotX");
				dotY = lock.getField("dotY");
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no social lock (older Powers?)", e);
			}
		}
	}

	/** A lock on {@code e} may stay the social one: people, humanoids (raiders too), and anything not a monster. */
	static boolean social(LivingEntity e) {
		return e instanceof Player || Temperaments.humanoid(e) || !(e instanceof Enemy);
	}

	/** The dot's colour on {@code e}: white, amber once they're tense with you, red once they square up. */
	static int dot(LivingEntity e) {
		if (offer.id() != e.getId()) {
			return CALM;
		}
		return offer.tension() >= Hails.SQUARE ? SQUARED : offer.tension() >= Hails.TENSE ? TENSE : CALM;
	}

	/** Whom the social lock holds, if the server says they can hear you, else null. */
	private static @Nullable LivingEntity current() {
		Minecraft minecraft = Minecraft.getInstance();
		int id = PowersCompat.softLockId();
		if (id < 0 || offer.id() != id || offer.acts() == 0 || minecraft.level == null || minecraft.player == null) {
			return null;
		}
		Entity e = minecraft.level.getEntity(id);
		return e instanceof LivingEntity living && living.isAlive() ? living : null;
	}

	/**
	 * The list for {@code who}: what the server offers, greeting first; then, only if they're within reach of a plain right
	 * click that talks to them, that click (talk, bow, introduce yourself), last.
	 */
	private static List<Integer> options(LivingEntity who) {
		List<Integer> list = new ArrayList<>();
		for (Act act : Act.values()) {
			if ((offer.acts() & act.bit()) != 0) {
				list.add(act.ordinal());
			}
		}
		if (Hails.talk(who) != null && inReach(who)) {
			list.add(TALK);
		}
		return list;
	}

	/** {@code who} is near enough for a plain right click to reach them. */
	private static boolean inReach(LivingEntity who) {
		var player = Minecraft.getInstance().player;
		double reach = player.entityInteractionRange();
		return who.getBoundingBox().distanceToSqr(player.getEyePosition()) <= reach * reach;
	}

	/** The pick for {@code who}: the top of the list on a fresh lock, or when what was picked is gone. */
	private static int pick(LivingEntity who, List<Integer> list) {
		if (pickedFor != who.getId() || !list.contains(picked)) {
			pickedFor = who.getId();
			picked = list.isEmpty() ? TALK : list.getFirst();
		}
		return picked;
	}

	/** The wheel while the social lock holds someone: up and down the list. True when it took the scroll. */
	static boolean scroll(double yOffset) {
		LivingEntity who = current();
		if (who == null) {
			return false;
		}
		List<Integer> list = options(who);
		if (list.size() < 2) {
			return false;
		}
		if (wheel != 0.0 && Math.signum(wheel) != Math.signum(yOffset)) {
			wheel = 0.0;
		}
		wheel += yOffset;
		int steps = (int)(wheel / SCROLL_STEP);
		if (steps == 0) {
			return true;
		}
		wheel -= steps * SCROLL_STEP;
		int at = list.indexOf(pick(who, list));
		// a scroll down (negative) moves down the list
		picked = list.get(Math.clamp(at - steps, 0, list.size() - 1));
		return true;
	}

	/**
	 * Right click (from {@code HailUseMixin}): says the pick, once a press. False when it isn't ours to take (no social lock,
	 * the plain right click picked, sneaking, a screen open).
	 */
	public static boolean use() {
		Minecraft minecraft = Minecraft.getInstance();
		LivingEntity who = current();
		if (who == null || minecraft.gui.screen() != null || minecraft.player.isShiftKeyDown() || minecraft.player.isSpectator()) {
			return false;
		}
		int pick = pick(who, options(who));
		if (pick == TALK) {
			return false;
		}
		if (!said) {
			said = true;
			ClientPlayNetworking.send(new Hails.Hail(who.getId(), pick));
		}
		return true;
	}

	/** The list, to the left of the dot. */
	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LivingEntity who = current();
		if (who == null || dotX == null || dotY == null) {
			return;
		}
		int x, y;
		try {
			x = dotX.getInt(null);
			y = dotY.getInt(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return;
		}
		if (x < 0) {
			return;
		}
		List<Integer> list = options(who);
		if (list.isEmpty()) {
			return;
		}
		int pick = pick(who, list);
		int top = y - list.size() * LINE / 2;
		for (int i = 0; i < list.size(); i++) {
			int o = list.get(i);
			String key = o == TALK ? "hail.jaymoskingdoms.act." + Hails.talk(who) : "hail.jaymoskingdoms.act." + Act.values()[o].key();
			boolean on = o == pick;
			Component label = on ? Component.translatable("hail.jaymoskingdoms.picked", Component.translatable(key)) : Component.translatable(key);
			int w = minecraft.font.width(label);
			graphics.text(minecraft.font, label, x - GAP - w, top + i * LINE, on ? PICKED : OTHER);
		}
	}
}
