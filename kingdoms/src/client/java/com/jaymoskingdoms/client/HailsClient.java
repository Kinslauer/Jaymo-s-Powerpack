package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.Hails.Act;
import com.jaymoskingdoms.Hails.Topic;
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
 * hear you, a talk wheel stands to the left of the dot. Andy (2026-12-01): "the sections of the talk wheel should branch
 * based on topic like the gif instead of scrolling tabs": its spokes are the topics (Friendly, Funny, Mean, and Calm once
 * there's something to calm), and right click opens one to its acts, with Back to return; a topic with only one act shows
 * that act itself. The scroll wheel turns the lit spoke round (Powers hands it the wheel then, {@code LockOnClient#softScroll})
 * and right click takes it ({@code mixin.tweaks.HailUseMixin}), from as far off as {@link Hails#RANGE} (Andy: "the point is
 * to be able to engage with villagers from a distance outside of talk range"). Within a plain right click's reach of one
 * of MCA's folk, the last spoke is what right click always did there (talk, bow, introduce yourself). The middle shows who
 * they are, their mood and where you stand, hearts and all ({@link WheelCentre}). The dot turns amber, then red, as they
 * grow tense with you ({@code LockOnClient#dotColour}). Kingdoms also tells Powers who a lock may stay social on
 * ({@code LockOnClient#social}): people, its folk (raiders too, to get the drop on), and anything not a monster.
 */
public final class HailsClient {
	/** Spokes that aren't acts: the plain right click, Back out of a topic, and each topic (this plus its ordinal). */
	static final int TALK = -1, BACK = -2, TOPIC = 100;
	/** Gap (gui pixels) between the dot and the wheel's labels, and the wheel's radius. */
	static final int GAP = 10, RADIUS = 40;
	/** The dot's colour as tension rises (ARGB). */
	static final int CALM = 0xFFFFFFFF, TENSE = 0xFFFFC040, SQUARED = 0xFFFF5A46;
	/** One step round per this much wheel (a notch is 1). */
	static final double SCROLL_STEP = 1.0;

	private static Hails.Offer offer = new Hails.Offer(-1, 0, 0);
	/** The topic open (null: the topics), the lit spoke, and whom they were for. */
	private static @Nullable Topic open;
	private static int lit;
	private static int litFor = -1;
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
			litFor = -1;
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

	/** The acts offered under {@code topic}, in order. */
	private static List<Act> acts(Topic topic) {
		List<Act> out = new ArrayList<>();
		for (Act act : Act.values()) {
			if (act.topic == topic && (offer.acts() & act.bit()) != 0) {
				out.add(act);
			}
		}
		return out;
	}

	/**
	 * The spokes for {@code who} now: the topics (one with a single act shows the act), then, within reach of a plain
	 * right click that talks to them, that click; or, with a topic open, its acts and Back.
	 */
	private static List<Integer> spokes(LivingEntity who) {
		List<Integer> list = new ArrayList<>();
		if (open != null && acts(open).size() < 2) {
			open = null;
		}
		if (open != null) {
			for (Act act : acts(open)) {
				list.add(act.ordinal());
			}
			list.add(BACK);
			return list;
		}
		for (Topic topic : Topic.values()) {
			List<Act> acts = acts(topic);
			if (acts.size() == 1) {
				list.add(acts.getFirst().ordinal());
			} else if (!acts.isEmpty()) {
				list.add(TOPIC + topic.ordinal());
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

	/** The lit spoke's place for {@code who}: a fresh lock starts on the topics, at the top. */
	private static int lit(LivingEntity who, List<Integer> list) {
		if (litFor != who.getId()) {
			litFor = who.getId();
			open = null;
			lit = 0;
			list = spokes(who);
		}
		return list.isEmpty() ? 0 : Math.floorMod(lit, list.size());
	}

	/** The wheel while the social lock holds someone: round the spokes. True when it took the scroll. */
	static boolean scroll(double yOffset) {
		LivingEntity who = current();
		if (who == null) {
			return false;
		}
		List<Integer> list = spokes(who);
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
		// a scroll down (negative) turns clockwise
		lit = Math.floorMod(lit(who, list) - steps, list.size());
		return true;
	}

	/**
	 * Right click (from {@code HailUseMixin}): opens the lit topic, goes Back, or says the lit act (once a press, and back
	 * to the topics, on the topic it came from). False when it isn't ours to take (no social lock, the plain right click
	 * lit, sneaking, a screen open).
	 */
	public static boolean use() {
		Minecraft minecraft = Minecraft.getInstance();
		LivingEntity who = current();
		if (who == null || minecraft.gui.screen() != null || minecraft.player.isShiftKeyDown() || minecraft.player.isSpectator()) {
			return false;
		}
		List<Integer> list = spokes(who);
		if (list.isEmpty()) {
			return false;
		}
		int spoke = list.get(lit(who, list));
		if (spoke == TALK) {
			return false;
		}
		if (said) {
			return true;
		}
		said = true;
		if (spoke == BACK) {
			Topic was = open;
			open = null;
			lit = Math.max(0, spokes(who).indexOf(TOPIC + (was == null ? 0 : was.ordinal())));
		} else if (spoke >= TOPIC) {
			open = Topic.values()[spoke - TOPIC];
			lit = 0;
		} else {
			Act act = Act.values()[spoke];
			ClientPlayNetworking.send(new Hails.Hail(who.getId(), spoke));
			open = null;
			List<Integer> top = spokes(who);
			int at = top.indexOf(TOPIC + act.topic.ordinal());
			lit = at >= 0 ? at : Math.max(0, top.indexOf(spoke));
		}
		return true;
	}

	/** A spoke's label. */
	private static Component label(LivingEntity who, int spoke) {
		if (spoke == TALK) {
			return Component.translatable("hail.jaymoskingdoms.act." + Hails.talk(who));
		}
		if (spoke == BACK) {
			return Component.translatable("gui.jaymoskingdoms.talk.back");
		}
		if (spoke >= TOPIC) {
			return Component.translatable("gui.jaymoskingdoms.talk.topic." + Topic.values()[spoke - TOPIC].key());
		}
		return Component.translatable("hail.jaymoskingdoms.act." + Act.values()[spoke].key());
	}

	/** The wheel, to the left of the dot. */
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
		List<Integer> list = spokes(who);
		if (list.isEmpty()) {
			return;
		}
		int at = lit(who, list);
		String[] labels = new String[list.size()];
		for (int i = 0; i < labels.length; i++) {
			labels[i] = Ui.cut(minecraft.font, label(who, list.get(i)).getString(), TopicWheel.LABEL_MAX);
		}
		int cx = x - GAP - TopicWheel.rightRoom(minecraft.font, labels) - RADIUS;
		int room = RADIUS + TopicWheel.LABEL_HIGH + 2;
		int cy = Math.clamp(y, room, Math.max(room, graphics.guiHeight() - room));
		TopicWheel.draw(graphics, minecraft.font, cx, cy, RADIUS, labels, at, WheelCentre.lines(who, offer.tension()));
	}
}
