package com.jaymoskingdoms;

import com.jaymoskingdoms.world.animals.Vipers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-15): "using the reply wheel to have a branching conversation all of it's own, fed by the npc's wants,
 * events in world, temperanment, recent happenings, etc." A conversation someone means to have with you: what's on their
 * mind. His picks (b1 to b12):
 * <ul>
 * <li>It lives on the reply wheel (b1): each step is a line of theirs and 2 to 4 answers of yours ({@link Step}), put to
 * you as a question ({@link Menus#ask}): a hail over their head you answer with right click, the hail wheel, or the talk
 * wheel's Reply ring, where its answers come first (b2, b10). The talk box never opens by itself; once you're in it, a
 * next step carries on there (client {@code AskHails}).</li>
 * <li>Each answer leads to their next line and new answers, usually 2 to 4 exchanges, always ending in something real
 * (b3); answers move how they feel about you ({@link Bearings}, hearts) and some open more (b7). Every outcome is said or
 * shown, never done to you silently (b11).</li>
 * <li>One on their mind at a time with you; the freshest and most about you goes first ({@link Thread#weight}, b5), and
 * remarks on your looks wait until it's done ({@link #holdsRemarks}, f4).</li>
 * <li>Walked away from, it's kept (b8): they bring it up again later, a little colder for some, and it can be taken up from
 * its own slice on the talk and hail wheels, "Matter" (b1, client {@code TalkThreadsClient}). A finished one is over for
 * good. One cut short from outside comes back as cut talks do ({@link CutTalks}).</li>
 * <li>What each conversation says, and where its answers lead, is its {@link Script}'s: the rescue ({@link RescueTalk}),
 * small talk when nothing else is on their mind ({@link SmallTalk}, f5), and the more to come.</li>
 * </ul>
 */
public final class TalkThreads {
	/** Near enough for them to hail you with it (blocks), and look at you while they wait. */
	static final double HAIL_RANGE = 8.0;
	/** You've walked off on a step they put to you this far away (blocks): one who chases calls after you here. */
	static final double WALKING = 10.0;
	/** A chaser gives up past this (blocks). */
	static final double CHASE_MOST = 28.0;
	/** How often threads are looked at (ticks). */
	static final int EVERY = 10;
	/** A thread is let go this long after it began (ticks): a day. */
	static final long KEEP_TICKS = 24000L;
	/** Walked off on, it isn't brought up again for this long (ticks); and at most this many times unasked. */
	static final long COOL_TICKS = 20L * 60 * 2;
	static final int BRING_UP_MOST = 1;

	/** One line and your answers to it. */
	public record Step(Component words, List<Component> more, List<Answer> answers) {
		public static Step of(Component words, Answer... answers) {
			return new Step(words, List.of(), List.of(answers));
		}

		public static Step of(Component words, List<Component> more, Answer... answers) {
			return new Step(words, more, List.of(answers));
		}
	}

	/**
	 * An answer: the words on it ({@code label}; its lang key's {@code .i_say} line is what you say, {@link SaidLines}), and
	 * what it leads to.
	 */
	public record Answer(Component label, Consumer<Thread> then) {
		public static Answer of(String key, Consumer<Thread> then, Object... args) {
			return new Answer(Component.translatable(key, args), then);
		}
	}

	/** What a kind of conversation says at each step. */
	public interface Script {
		/** The step {@code t} is on, for {@code player}; null ends it with nothing more said. */
		@Nullable Step step(Thread t, ServerPlayer player);

		/** {@code player} walked off on {@code t} without answering: what comes of it (it's kept either way). */
		default void walked(Thread t, ServerPlayer player) {
		}

		/** Whether they call after you and come after you once when you walk off mid-step. */
		default boolean chases(Thread t) {
			return false;
		}

		/** Whether walking off on it costs you a heart when they bring it up again. */
		default boolean coldWhenWalked(Thread t) {
			return true;
		}

		/**
		 * Whether {@code t} can be put to {@code player} now; false holds it back (the one you got up won't thank you with
		 * danger in sight, {@link RescueTalk}). Asked only when it would otherwise be put.
		 */
		default boolean ready(Thread t, ServerPlayer player) {
			return true;
		}
	}

	/** A conversation {@link #who} means to have with {@link #player}. */
	public static final class Thread {
		public final String kind;
		public final LivingEntity who;
		public final UUID player;
		/** How much it matters: the higher goes first. */
		public final int weight;
		final long born;
		/** The step it's on. */
		public String step = "start";
		/** What its script keeps between steps. */
		public final Map<String, Object> data = new HashMap<>();
		/** When it was first put to the player (game time), or -1; and the step that was last put. */
		long firstPutAt = -1L;
		@Nullable String putStep;
		/** Put to the player and waiting on an answer; walked off on (and when); times brought up again; chased once. */
		boolean asked, walked, chased, chasing, penalised;
		long walkedAt;
		int broughtUp;
		/** Run when it's over (a moment's traveller walks on). */
		@Nullable Runnable after;
		/** Set while it waits on something out in the world (robbers to be dealt with): it isn't put to you till this is true. */
		java.util.function.@Nullable BooleanSupplier until;
		boolean over;

		Thread(String kind, LivingEntity who, UUID player, int weight) {
			this.kind = kind;
			this.who = who;
			this.player = player;
			this.weight = weight;
			this.born = who.level().getGameTime();
		}

		@SuppressWarnings("unchecked")
		public <T> @Nullable T get(String key) {
			return (T)this.data.get(key);
		}

		public boolean is(String key) {
			return Boolean.TRUE.equals(this.data.get(key));
		}

		/** On to {@code step}, put to the player at once. */
		public void go(String step) {
			this.step = step;
			ServerPlayer p = player();
			if (p != null) {
				put(this, p);
			}
		}

		/** {@code line} said, and on to {@code step}: said before the step's own line, in the same breath. */
		public void go(String step, Component line) {
			this.data.put("lead", line);
			go(step);
		}

		/**
		 * {@code line} said (if any), and on to {@code step} once {@code until} is true (what they asked of you, done out in the
		 * world): brought up when you're next near.
		 */
		public void await(String step, @Nullable Component line, java.util.function.BooleanSupplier until) {
			ServerPlayer p = player();
			if (line != null && p != null) {
				say(this.who, p, line);
			}
			this.step = step;
			this.asked = false;
			this.until = until;
		}

		/** It's over, with {@code last} said (if any); one that asks something of you waits on your answer first ({@link TalkAsk}). */
		public void end(@Nullable Component last) {
			ServerPlayer p = player();
			if (p != null && !this.over && TalkAsk.asks(last)) {
				// (what was to come after this comes after that instead)
				Runnable then = this.after;
				this.after = null;
				finish(this);
				if (!TalkAsk.put(this.who, p, last, null, then)) {
					say(this.who, p, last);
					if (then != null) {
						then.run();
					}
				}
				return;
			}
			if (last != null && p != null) {
				say(this.who, p, last);
			}
			finish(this);
		}

		public @Nullable ServerPlayer player() {
			return this.who.level().getServer() == null ? null : this.who.level().getServer().getPlayerList().getPlayer(this.player);
		}

		/** Run {@code then} once it's over. */
		public void after(Runnable then) {
			Runnable was = this.after;
			this.after = was == null ? then : () -> {
				was.run();
				then.run();
			};
		}
	}

	/** Server to client: {@code entityId} has something unfinished with you (the wheels' "Matter" slice), or no longer. */
	public record Pending(int entityId, boolean on) implements CustomPacketPayload {
		public static final Type<Pending> TYPE = new Type<>(JaymosKingdoms.id("talk_thread_pending"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Pending> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entityId);
				buf.writeBoolean(p.on);
			},
			buf -> new Pending(buf.readVarInt(), buf.readBoolean()));

		@Override
		public Type<Pending> type() {
			return TYPE;
		}
	}

	/** Client to server: take up what's unfinished with {@code entityId} (the "Matter" slice). */
	public record Resume(int entityId) implements CustomPacketPayload {
		public static final Type<Resume> TYPE = new Type<>(JaymosKingdoms.id("talk_thread_resume"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Resume> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.entityId), buf -> new Resume(buf.readVarInt()));

		@Override
		public Type<Resume> type() {
			return TYPE;
		}
	}

	private static final Map<String, Script> SCRIPTS = new HashMap<>();
	/** "who/player" → what's on their mind with that player. */
	private static final Map<String, Thread> OPEN = new HashMap<>();

	private TalkThreads() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Pending.TYPE, Pending.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Resume.TYPE, Resume.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Resume.TYPE, (payload, context) -> resume(context.player(), payload.entityId()));
		ServerTickEvents.END_SERVER_TICK.register(TalkThreads::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OPEN.clear());
		RescueTalk.register();
		SmallTalk.register();
		TableGames.register();
		TaleDone.register();
		Hits.register();
		LifeTalks.register();
		TalkOn.register();
		TalkAsk.register();
		GoOn.register();
		StockTalk.register();
		Vipers.register();
	}

	/** {@code kind}'s conversations are said by {@code script}. */
	static void script(String kind, Script script) {
		SCRIPTS.put(kind, script);
	}

	private static String key(LivingEntity who, UUID player) {
		return who.getUUID() + "/" + player;
	}

	// ---- starting ------------------------------------------------------------------------------------------------------

	/**
	 * {@code who} has {@code kind} on their mind with {@code player}, mattering {@code weight}: it's theirs to bring up, unless
	 * something that matters more is already (then null). Put to the player now if they're near ({@link #tick}).
	 */
	public static @Nullable Thread start(String kind, LivingEntity who, ServerPlayer player, int weight) {
		if (!SCRIPTS.containsKey(kind) || who == player) {
			return null;
		}
		String k = key(who, player.getUUID());
		Thread was = OPEN.get(k);
		if (was != null && was.weight > weight && !was.over) {
			return null;
		}
		if (was != null) {
			drop(was, player);
		}
		Thread t = new Thread(kind, who, player.getUUID(), weight);
		OPEN.put(k, t);
		return t;
	}

	/** What {@code who} has on their mind with {@code player}, or null. */
	public static @Nullable Thread of(LivingEntity who, ServerPlayer player) {
		Thread t = OPEN.get(key(who, player.getUUID()));
		return t == null || t.over ? null : t;
	}

	/** {@code who} has a conversation of {@code kind} open with {@code player}. */
	public static boolean has(LivingEntity who, ServerPlayer player, String kind) {
		Thread t = of(who, player);
		return t != null && t.kind.equals(kind);
	}

	/** {@code who} has anything on their mind with anyone (a moment's actor isn't sent on while it is). */
	public static boolean busy(LivingEntity who) {
		for (Thread t : OPEN.values()) {
			if (t.who == who && !t.over) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (Andy's pick f4) {@code who} has something that matters on their mind with {@code player}, so a remark on how they
	 * look (blood, dirt, smell) waits till it's said.
	 */
	public static boolean holdsRemarks(LivingEntity who, ServerPlayer player) {
		Thread t = of(who, player);
		return t != null && t.weight >= SmallTalk.WEIGHT + 1 || Menus.askedBy(player, who);
	}

	// ---- putting it to you ---------------------------------------------------------------------------------------------

	/** {@code t}'s step, put to {@code player} as a question: a hail, or the talk's Reply ring while you're in a talk. */
	static void put(Thread t, ServerPlayer player) {
		put(t, player, null);
	}

	/** {@link #put}, with {@code first} told the line it opens with before it's put (MCA's talk box takes it as its question). */
	static void put(Thread t, ServerPlayer player, @Nullable Consumer<Component> first) {
		Script script = SCRIPTS.get(t.kind);
		if (script == null || t.over || !t.who.isAlive()) {
			finish(t);
			return;
		}
		Step step = script.step(t, player);
		if (step == null) {
			finish(t);
			return;
		}
		List<Component> more = new ArrayList<>();
		Component words = step.words();
		Component lead = (Component)t.data.remove("lead");
		if (lead != null) {
			more.add(words);
			words = lead;
		}
		if (t.walked) {
			// (b8) brought up again: what was left hanging, in their words, then where it had got to
			more.addFirst(words);
			words = again(t, player, script);
		}
		more.addAll(step.more());
		if (first != null && !t.walked && t.step.equals(t.putStep) && !more.isEmpty()) {
			// (Andy's pick f3, 2026-12-17) the talk box opens on a step they've already said to you as a hail: it carries on from
			// the line after, not saying the first again ("On my feet again..." twice)
			words = more.removeFirst();
		}
		List<Menus.Choice> choices = new ArrayList<>();
		for (Answer a : step.answers()) {
			choices.add(Menus.Choice.of(a.label(), p -> {
				t.asked = false;
				a.then().accept(t);
			}));
		}
		t.walked = false;
		t.chasing = false;
		t.asked = true;
		t.putStep = t.step;
		if (t.firstPutAt < 0) {
			t.firstPutAt = t.who.level().getGameTime();
		}
		pending(t, player, false);
		face(t.who, player);
		if (first != null) {
			first.accept(words);
		}
		Menus.ask(player, t.who, Introductions.called(player, t.who), words, more, choices);
	}

	/** (b8) What they open with, bringing up what you walked off on: colder for some, once. */
	private static Component again(Thread t, ServerPlayer player, Script script) {
		boolean cold = script.coldWhenWalked(t);
		if (cold && !t.penalised) {
			t.penalised = true;
			McaCompat.hearts(t.who, player, -1);
		}
		String set = cold && "cold".equals(Replies.tone(player, t.who)) ? "cold" : tone(SharedHistory.toneNoGreed(t.who).key());
		return Component.translatable("talk_thread.jaymoskingdoms.again." + set + "." + t.who.getRandom().nextInt(3), Recollections.nameTo(player, t.who));
	}

	private static String tone(String tone) {
		return switch (tone) {
			case "soft", "gentle", "timid" -> "soft";
			case "hard", "sharp", "cold" -> "hard";
			default -> "plain";
		};
	}

	/** Put {@code who}'s thread with {@code player} to them now, if there's one; whether there was. */
	public static boolean bringUp(LivingEntity who, ServerPlayer player, @Nullable Consumer<Component> first) {
		Thread t = of(who, player);
		if (t == null) {
			return false;
		}
		// (asked already as a hail: put again, so the talk opens on it)
		put(t, player, first);
		return true;
	}

	/** (The wheels' "Matter" slice) {@code player} takes up what's unfinished with {@code entityId}. */
	private static void resume(ServerPlayer player, int entityId) {
		if (!(player.level().getEntity(entityId) instanceof LivingEntity who) || who.distanceTo(player) > Menus.REACH) {
			return;
		}
		Thread t = of(who, player);
		if (t == null) {
			pending(entityId, player, false);
			return;
		}
		put(t, player);
	}

	/** {@code who} says {@code line} to {@code player}: in the talk box while MCA's talk with them is up, else to them over their head. */
	public static void say(LivingEntity who, ServerPlayer player, Component line) {
		if (McaCompat.interactingWith(who, player)) {
			McaCompat.talkSay(who, player, line);
		} else if (who.level() instanceof ServerLevel level) {
			Speech.sayTo(level, who, player, line, Speech.WHITE);
		}
	}

	private static void face(LivingEntity who, ServerPlayer player) {
		if (who instanceof Mob mob) {
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
	}

	// ---- ending --------------------------------------------------------------------------------------------------------

	private static void finish(Thread t) {
		if (t.over) {
			return;
		}
		t.over = true;
		OPEN.remove(key(t.who, t.player), t);
		ServerPlayer p = t.player();
		if (p != null) {
			pending(t, p, false);
		}
		if (t.after != null) {
			t.after.run();
		}
	}

	/** {@code t} gives way to another (no end said; its after still runs). */
	private static void drop(Thread t, ServerPlayer player) {
		finish(t);
	}

	private static void pending(Thread t, ServerPlayer player, boolean on) {
		pending(t.who.getId(), player, on);
	}

	private static void pending(int entityId, ServerPlayer player, boolean on) {
		if (ServerPlayNetworking.canSend(player, Pending.TYPE)) {
			ServerPlayNetworking.send(player, new Pending(entityId, on));
		}
	}

	// ---- watching ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (OPEN.isEmpty() || server.getTickCount() % EVERY != 0) {
			return;
		}
		List<Thread> now = new ArrayList<>(OPEN.values());
		for (Thread t : now) {
			if (t.over) {
				continue;
			}
			long time = t.who.level().getGameTime();
			if (!t.who.isAlive() || t.who.isRemoved() || time - t.born > KEEP_TICKS) {
				finish(t);
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(t.player);
			if (player == null || player.level() != t.who.level()) {
				continue;
			}
			Script script = SCRIPTS.get(t.kind);
			double far = t.who.distanceTo(player);
			if (t.asked) {
				if (!Menus.askedBy(player, t.who)) {
					// left unanswered (it lapsed, the box shut, you walked off): kept, and theirs to bring up later
					t.asked = false;
					walkedOff(t, player, script, time);
				} else if (far > WALKING && !t.chased && script != null && script.chases(t)) {
					// (Andy's pick r3) "Wait!" and they come after you, once
					t.chased = true;
					t.chasing = true;
					say(t.who, player, Component.translatable("talk_thread.jaymoskingdoms.wait." + tone(SharedHistory.toneNoGreed(t.who).key())
						+ "." + t.who.getRandom().nextInt(3), Recollections.nameTo(player, t.who)));
				}
				if (t.chasing && t.who instanceof Mob mob) {
					if (far > CHASE_MOST || Downed.isDowned(t.who)) {
						t.chasing = false;
					} else if (far > 3.0) {
						mob.getNavigation().moveTo(player, 0.8);
					}
				}
				continue;
			}
			if (t.until != null) {
				if (!t.until.getAsBoolean()) {
					continue;
				}
				t.until = null;
			}
			if (Downed.isDowned(t.who) || Conversations.busy(t.who) && !Conversations.talking(player, t.who)) {
				continue;
			}
			boolean near = far <= HAIL_RANGE && t.who.hasLineOfSight(player);
			if (!near || Menus.asking(player) || Conversations.busy(player) && !Conversations.talking(player, t.who)) {
				continue;
			}
			if (script != null && !script.ready(t, player)) {
				continue;
			}
			if (t.walked) {
				// (b8) brought up again later, once, when you come by
				if (t.broughtUp < BRING_UP_MOST && time - t.walkedAt >= COOL_TICKS) {
					t.broughtUp++;
					put(t, player);
				}
				continue;
			}
			// (b10) near and free: they hail you with it
			put(t, player);
		}
	}

	private static void walkedOff(Thread t, ServerPlayer player, @Nullable Script script, long time) {
		t.walked = true;
		t.chasing = false;
		t.walkedAt = time;
		if (script != null) {
			script.walked(t, player);
		}
		if (!t.over) {
			pending(t, player, true);
		}
	}

	/** Everything {@code player} has open with anyone is let go (they were reborn, say). */
	static void forget(ServerPlayer player) {
		for (Iterator<Map.Entry<String, Thread>> it = OPEN.entrySet().iterator(); it.hasNext();) {
			Thread t = it.next().getValue();
			if (t.player.equals(player.getUUID())) {
				t.over = true;
				it.remove();
			}
		}
	}
}
