package com.jaymospowers.fight;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Someone training a player on the core (Andy, 2026-12-28: "yes, build ripostes, coaching, lessons and blade binds"): what
 * they've been told to do, so their strokes and their guard are the lesson's and not a fight's. Whoever has orders fights on
 * the core whatever the people's switch says ({@link ArmedHumanoids#ALWAYS} without the lasting tag). Kingdoms gives them
 * ({@code TrainingPartners}, by reflection), and still says each tick whom to strike ({@link ArmedHumanoids#person}).
 *
 * <p>Costs one map lookup per stroke or guard step of a fighting mob, none at all while nobody trains. Orders go with the
 * mob, or with {@link #end}.
 */
public final class Drill {
	/** What a partner does. */
	public enum Way {
		/** Fights as they would, guard and all. */
		SPAR,
		/** The same plain blow on one line, over and over, no guard between. */
		LINE,
		/** Any of their strokes, none of them red or a feint, no guard between. */
		ANY,
		/** Every stroke red, no guard between. */
		RED,
		/** A guard that gives: your blow rings on it and carries on, so a string runs to its end. */
		GIVE,
		/** A guard held firm on one line, for you to strike round. */
		FIRM
	}

	/** {@code line}: 1 high, 0 the middle, -1 low. {@code slow}: how many times as long each stroke takes. */
	private record Orders(Way way, int line, float slow, boolean ripostes, UUID student) {
	}

	/** An answer on its way: to whose parry, how deep in the exchange, and when it's thrown (the partner's ticks). */
	private record Reply(java.lang.ref.WeakReference<LivingEntity> to, int depth, int at) {
	}

	/** Ticks from your parry till the answer is begun (it's {@link Ripostes}' short stroke, eight more till it's live). */
	static final int REPLY_BEAT = 6;
	/** The most of the world's ticks a slowed stroke may take: it goes over the wire in a byte. */
	private static final int LONGEST = 120;
	private static final Map<Mob, Orders> ORDERS = new com.google.common.collect.MapMaker().weakKeys().makeMap();
	private static final Map<Mob, Reply> REPLIES = new com.google.common.collect.MapMaker().weakKeys().makeMap();

	/** Server to a trained player: how far their lesson is, for the lesson box; no words take it down. */
	public record Card(Component title, Component text, int count, int need) implements CustomPacketPayload {
		public static final Type<Card> TYPE = new Type<>(com.jaymospowers.JaymosPowers.id("drill_card"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Card> CODEC = StreamCodec.composite(ComponentSerialization.STREAM_CODEC, Card::title,
			ComponentSerialization.STREAM_CODEC, Card::text, ByteBufCodecs.VAR_INT, Card::count, ByteBufCodecs.VAR_INT, Card::need, Card::new);

		@Override
		public Type<Card> type() {
			return TYPE;
		}
	}

	private Drill() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Card.TYPE, Card.CODEC);
	}

	// ---------------------------------------------------------------- what Kingdoms says

	/** {@code partner} trains {@code student} the way named ({@link Way}); {@code line} and {@code slow} as {@link Orders}. */
	public static void order(Mob partner, ServerPlayer student, String way, int line, float slow, boolean ripostes) {
		if (!FightModules.SWINGS) {
			return;
		}
		Orders before = ORDERS.put(partner, new Orders(Way.valueOf(way), Integer.signum(line), Math.max(1.0F, slow), ripostes && FightModules.RIPOSTE_CHAINS, student.getUUID()));
		if (before == null || before.way != Way.valueOf(way)) {
			REPLIES.remove(partner);
			ArmedHumanoids.release(partner);
		}
		if (FightModules.COMBAT_MODE && !FightMode.on(student) && ServerPlayNetworking.canSend(student, FightMode.Ready.TYPE)) {
			// (nobody trains with their hands down: Andy sparred out of combat mode once without knowing)
			ServerPlayNetworking.send(student, new FightMode.Ready());
		}
	}

	/** {@code partner} is done training: they fight, or don't, as they did before. */
	public static void end(Mob partner) {
		REPLIES.remove(partner);
		if (ORDERS.remove(partner) != null) {
			Swing.cut(partner);
			ArmedHumanoids.release(partner);
		}
	}

	/**
	 * A line {@code partner} can really come on with what's in their hand, that {@code student}'s guard for it stops; another
	 * than {@code not} if there is one. 1 high, 0 the middle, -1 low.
	 */
	public static int line(Mob partner, ServerPlayer student, int not) {
		int[] lines = {1, 0, -1};
		int from = partner.getRandom().nextInt(3), found = 0;
		for (int i = 0; i < 3; i++) {
			int line = lines[(from + i) % 3];
			if (Fencer.along(partner, student, stance(line)) != null) {
				if (line != not) {
					return line;
				}
				found = line;
			}
		}
		return found;
	}

	/** Whether a lesson in {@code what} (one of {@link Coaching#EVENTS}' names) can be done with the switches as they are. */
	public static boolean teaches(String what) {
		if (!FightModules.DRILL_LESSONS || !FightModules.SWINGS || !FightModules.GUARD) {
			return false;
		}
		int dot = what.indexOf('.');
		return switch (dot < 0 ? what : what.substring(0, dot)) {
			case "steer" -> FightModules.STRINGS && FightModules.STEERING;
			case "finisher" -> FightModules.STRINGS;
			case "link" -> FightModules.TIMED_LINKS;
			case "held" -> FightModules.CHARGE;
			case "riposte" -> FightModules.PARRY;
			case "open_line" -> FightModules.BLADE_HITS;
			case "red_missed" -> FightModules.HEAVIES;
			case "met" -> what.equals("met.parry") ? FightModules.PARRY : !what.equals("met.dodge") || FightModules.DODGE;
			default -> true;
		};
	}

	/** Whether a partner can be asked to answer your parries. */
	public static boolean ripostes() {
		return FightModules.SWINGS && FightModules.PARRY && FightModules.RIPOSTE_CHAINS;
	}

	/** Shows {@code player} how far their lesson is; empty words take it down. */
	public static void card(ServerPlayer player, Component title, Component text, int count, int need) {
		if (ServerPlayNetworking.canSend(player, Card.TYPE)) {
			ServerPlayNetworking.send(player, new Card(title, text, count, need));
		}
	}

	// ---------------------------------------------------------------- what the core asks

	private static @Nullable Orders of(LivingEntity body) {
		return ORDERS.isEmpty() || !(body instanceof Mob mob) ? null : ORDERS.get(mob);
	}

	/** Whether {@code body} trains someone just now. */
	static boolean on(LivingEntity body) {
		return of(body) != null;
	}

	/** Whether one of these two is training the other: their blades cut no limb off, however long the lesson. */
	static boolean between(LivingEntity a, LivingEntity b) {
		Orders ofA = of(a), ofB = of(b);
		return ofA != null && ofA.student.equals(b.getUUID()) || ofB != null && ofB.student.equals(a.getUUID());
	}

	/** Whether one of these two teaches the other by orders, not in a spar: neither blow knocks a weapon from a hand. */
	public static boolean lesson(LivingEntity a, LivingEntity b) {
		return between(a, b) && (scripted(a) || scripted(b));
	}

	/** Whether {@code body} has a lesson's orders, not a spar's: it throws and holds only what it's told. */
	static boolean scripted(LivingEntity body) {
		Orders o = of(body);
		return o != null && o.way != Way.SPAR;
	}

	/** Whether {@code body} only stands and guards: it never strikes, answers or parries, and its stance doesn't wear. */
	static boolean passive(LivingEntity body) {
		Orders o = of(body);
		return o != null && (o.way == Way.GIVE || o.way == Way.FIRM);
	}

	/** Whether {@code body}'s guard gives with the blow it meets, which carries on. */
	static boolean gives(LivingEntity body) {
		Orders o = of(body);
		return o != null && o.way == Way.GIVE;
	}

	/** Whether {@code body} leaves its guard down between its blows, so your answer lands. */
	static boolean unguarded(LivingEntity body) {
		Orders o = of(body);
		return o != null && (o.way == Way.LINE || o.way == Way.ANY || o.way == Way.RED);
	}

	/** Whether every stroke of {@code body}'s is a red one. */
	static boolean red(LivingEntity body) {
		Orders o = of(body);
		return o != null && o.way == Way.RED;
	}

	/** The stance {@code body} is told to hold, or null if it's its own to choose. */
	static @Nullable GuardStance held(LivingEntity body) {
		Orders o = of(body);
		return o == null ? null : o.way == Way.FIRM ? stance(o.line) : o.way == Way.GIVE ? GuardStance.MIDDLE : null;
	}

	/** The guard {@code body}'s blows are thrown for, or null when they come on any line. */
	static @Nullable GuardStance called(LivingEntity body) {
		Orders o = of(body);
		return o != null && o.way == Way.LINE ? stance(o.line) : null;
	}

	static GuardStance stance(int line) {
		return line > 0 ? GuardStance.HIGH : line < 0 ? GuardStance.LOW : GuardStance.MIDDLE;
	}

	/** The stroke {@code mob} is told to throw, or null if it's its own to choose. */
	static @Nullable Move stroke(Mob mob, LivingEntity foe) {
		GuardStance called = called(mob);
		return called == null ? null : Fencer.along(mob, foe, called);
	}

	/** The world's ticks a stroke of {@code body}'s takes, that would take {@code paced} (0: its clip's own). */
	static int slowed(LivingEntity body, int paced, Move move) {
		Orders o = of(body);
		return o == null || o.slow <= 1.0F ? paced : Math.min(LONGEST, Math.round((paced > 0 ? paced : move.duration()) * o.slow));
	}

	/** {@code defender} parried {@code stroke}: a partner asked to answer parries does, after a beat. */
	static void parried(LivingEntity defender, Swing stroke) {
		Orders o = of(stroke.owner);
		if (o != null && o.ripostes && o.student.equals(defender.getUUID())) {
			Mob mob = (Mob) stroke.owner;
			REPLIES.put(mob, new Reply(new java.lang.ref.WeakReference<>(defender), stroke.riposteDepth + 1, mob.tickCount + REPLY_BEAT));
		}
	}

	/** Whether {@code mob}'s answer is still to come: nothing else of its own is thrown meanwhile. */
	static boolean replying(Mob mob) {
		return !REPLIES.isEmpty() && REPLIES.containsKey(mob);
	}

	static void tickAll() {
		if (REPLIES.isEmpty()) {
			return;
		}
		for (Map.Entry<Mob, Reply> entry : List.copyOf(REPLIES.entrySet())) {
			Mob mob = entry.getKey();
			Reply reply = entry.getValue();
			LivingEntity to = reply.to.get();
			if (to == null || !mob.isAlive() || mob.isRemoved() || !on(mob) || Stagger.reeling(mob) || !ArmedHumanoids.permitted(mob, to)) {
				// (struck before it could: your answer was the quicker)
				REPLIES.remove(mob);
			} else if (mob.tickCount >= reply.at) {
				REPLIES.remove(mob);
				answer(mob, to, reply.depth);
			}
		}
	}

	private static void answer(Mob mob, LivingEntity to, int depth) {
		ArmedHumanoids.release(mob);
		Swing.cut(mob);
		mob.removeEffect(MobEffects.SLOWNESS); // (the parry's own reel)
		Ripostes.ready(mob, to, depth);
		Swing.mobStroke(mob, null);
		// (the parry shoved them off: a step back in, as far as the blade needs)
		double sure = ArmedHumanoids.sure(mob);
		Vec3 way = to.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
		double off = way.length() - sure;
		if (off > 0.0 && mob.onGround()) {
			Vec3 step = way.normalize().scale(Math.min(0.6, off * 0.5));
			mob.setDeltaMovement(step.x, mob.getDeltaMovement().y, step.z);
			mob.needsSync = true;
		}
	}

	static void clear() {
		ORDERS.clear();
		REPLIES.clear();
	}
}
