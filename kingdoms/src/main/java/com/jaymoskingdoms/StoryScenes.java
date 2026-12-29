package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Story scenes. Andy (2026-11-26), on Endless Lantern Corps (All Rights Reserved: the idea only, none of its code or words):
 * "the lantern ring acquisition is a great way that i'd like our story missions and quests to flow." A story scene is a
 * talk staged as a film, played where the story happens: the letterbox comes in, the HUD clears and the camera cuts
 * between shots (a wide one of the place, over your shoulder on whoever speaks, on your face for a hard question, round
 * the two of you for a rite). Whoever you meet speaks in the box on the left, and you answer from the right:
 * <ul>
 * <li><b>Replies</b>: a few things to say, each leading on (ask about what you want to know, or get on with it).</li>
 * <li><b>A question</b> with a yes or a no that decides the story ({@code ask}): said aloud into the microphone, clicked, or
 * Y / N.</li>
 * <li><b>A rite</b> ({@code rite}): the words are given a line at a time and said back, aloud or by holding the right
 * mouse button over each line, before the time runs out; you kneel for it.</li>
 * <li><b>What you were given</b> ({@code outcome}): a scene's own code runs as a node opens and may hand back what it
 * gave, shown as a list over the last line.</li>
 * </ul>
 * Scenes are data, {@code data/<ns>/story_scenes/<id>.json} (see {@link #read}), so a mission's talk is written there and
 * only its hooks ({@link #outcome}) are code. Nothing can hurt you while one plays, and it ends if you're moved away,
 * die, log out or leave it with Esc (a scene left unfinished can be met again). The first is the Warlock's midnight
 * bargain ({@link MidnightBargain}).
 * <p>
 * A node may also be acted out ({@code play}: {@link Staging}, the cutscene engine; docs/Cutscenes.md): the people in it and
 * the player's own body do what's written, on the server's clock, before its words or its choice come. Such a scene can't be
 * left halfway, only hurried: skipping a piece ends it where it would have ended. Two players may watch one scene, and a
 * choice marked {@code both} is only made once they agree.
 */
public final class StoryScenes {
	/** Moved this far from where it began, the scene is over (blocks). */
	static final double LEAVE_REACH = 6.0;
	/** No answer from the player in this long and the scene is over (ticks). */
	static final int QUIET_TICKS = 20 * 60 * 4;
	/** A plain line of an acted scene goes on by itself after this long (ticks). */
	static final int LINE_QUIET = 20 * 30;
	/** What the player's answer is (Answer#choice) when it isn't a reply's number. */
	public static final int GO_ON = -1, LEAVE = -2, SKIP = -3, YES = 0, NO = 1, SAID = 0, LATE = 1;
	/** How long an acted piece waits before it begins while the answer just given is still on screen (ticks). */
	static final int ANSWER_LEAD = 32;

	/**
	 * One thing to say back, the node it leads to, which way it weighs ({@link Weighs}: 1 kind, -1 cruel, 0 neither), and the
	 * whole coins they need on them to be offered it (its words get the sum).
	 */
	record Reply(String text, String to, int weighs, int coins) {
	}

	/** A yes-or-no question and where each answer leads. */
	record Ask(String question, String yes, String no, int yesWeighs, int noWeighs) {
	}

	/** Words said back a line at a time within {@code seconds}, then {@code to}; too slow, {@code fail}. */
	record Rite(List<String> words, int seconds, String to, String fail) {
	}

	/**
	 * One beat of a scene. {@code say} is a lang key (empty: nothing said); {@code next} for a line that just goes on.
	 * {@code play}: what's acted out first ({@link Staging}); {@code by}: which of the cast says it; {@code names}: the roles
	 * its words name; {@code both}: two players must choose the same, else {@code torn} is where it goes; {@code result}: how
	 * the scene came out, for whoever began it.
	 */
	record Node(String id, String shot, String say, List<Reply> replies, @Nullable Ask ask, @Nullable Rite rite, String next, String outcome, boolean end,
		List<JsonObject> play, String by, List<String> names, boolean both, String torn, String result) {
		/** Whether there's anything to it besides what's acted out. */
		boolean talks() {
			return !this.say.isEmpty() || !this.replies.isEmpty() || this.ask != null || this.rite != null;
		}
	}

	/** A whole scene: who speaks (a lang key), in what colour, where it starts; for an acted one, its cast and its marks. */
	record Scene(String id, String speaker, int color, String start, Map<String, Node> nodes, Map<String, Staging.Part> cast, Map<String, Staging.Mark> marks) {
		/** Whether any of it is acted out: then it's staged, and can't be left halfway. */
		boolean acted() {
			return !this.cast.isEmpty() || this.nodes.values().stream().anyMatch(n -> !n.play().isEmpty());
		}
	}

	/** Told once an acted scene is over: how it came out ({@code result}, empty if no node said), and whether it was played to its end. */
	public interface Ended {
		void over(ServerPlayer player, String result, boolean finished);
	}

	/** A scene's own code, named by a node's {@code outcome}; what it returns is shown as what the player received. */
	public interface Outcome {
		List<Component> run(ServerPlayer player, Playing playing);
	}

	/** A scene being played for one player: where, which node, since when nothing has been heard from them. */
	public static final class Playing {
		final Scene scene;
		final Vec3 anchor, began;
		String node;
		long heardAt;
		/** Everyone watching, whoever it's for first. */
		final List<UUID> watching = new ArrayList<>();
		/** The stage, for a scene that's acted out; what to do once its piece is over; how it came out. */
		@Nullable Staging stage;
		String result = "";
		@Nullable Ended ended;
		/** What each has chosen, where both must agree. */
		final Map<UUID, Integer> chosen = new HashMap<>();

		Playing(Scene scene, Vec3 anchor, Vec3 began, long now) {
			this.scene = scene;
			this.anchor = anchor;
			this.began = began;
			this.node = scene.start();
			this.heardAt = now;
		}

		public String id() {
			return scene.id();
		}

		public Vec3 anchor() {
			return anchor;
		}

		/** Who plays {@code role} in an acted scene, or null. */
		public net.minecraft.world.entity.@Nullable LivingEntity body(String role) {
			return stage == null ? null : stage.body(role);
		}

		/** How an acted scene came out, as far as whoever began it is told: a hook may say so itself. */
		public void result(String how) {
			result = how;
		}

		boolean leads(ServerPlayer player) {
			return watching.isEmpty() || watching.get(0).equals(player.getUUID());
		}
	}

	/**
	 * Server → client: the scene's next beat. {@code kind}: {@link #LINE} (a line, then on), {@link #REPLIES}, {@link #ASK},
	 * {@link #RITE}, {@link #LAST} (a last line, then it's over), {@link #STAGE} (a piece acted out: its reel, {@link Staging.Reel}, came just before) or
	 * {@link #END} (over now). {@code anchor} is what the
	 * camera frames besides you.
	 */
	public record Shot(String scene, String node, int kind, String shot, Component speaker, int color, Component line, List<Component> replies,
		Component question, List<Component> words, int seconds, List<Component> gifts, Vec3 anchor) implements CustomPacketPayload {
		public static final int LINE = 0, REPLIES = 1, ASK = 2, RITE = 3, LAST = 4, END = 5, STAGE = 6;
		public static final Type<Shot> TYPE = new Type<>(JaymosKingdoms.id("story_scene_shot"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Shot> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeUtf(p.scene);
				buf.writeUtf(p.node);
				buf.writeVarInt(p.kind);
				buf.writeUtf(p.shot);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.speaker);
				buf.writeInt(p.color);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.line);
				writeAll(buf, p.replies);
				ComponentSerialization.STREAM_CODEC.encode(buf, p.question);
				writeAll(buf, p.words);
				buf.writeVarInt(p.seconds);
				writeAll(buf, p.gifts);
				Vec3.STREAM_CODEC.encode(buf, p.anchor);
			},
			buf -> new Shot(buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readUtf(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readInt(),
				ComponentSerialization.STREAM_CODEC.decode(buf), readAll(buf), ComponentSerialization.STREAM_CODEC.decode(buf), readAll(buf), buf.readVarInt(),
				readAll(buf), Vec3.STREAM_CODEC.decode(buf)));

		static Shot end(String scene) {
			return new Shot(scene, "", END, "", Component.empty(), 0, Component.empty(), List.of(), Component.empty(), List.of(), 0, List.of(), Vec3.ZERO);
		}

		@Override
		public Type<Shot> type() {
			return TYPE;
		}
	}

	/** Client → server: the player's answer to {@code node}: a reply's number, or {@link #GO_ON}, {@link #LEAVE}, {@link #YES} / {@link #NO}, {@link #SAID} / {@link #LATE}. */
	public record Answer(String scene, String node, int choice) implements CustomPacketPayload {
		public static final Type<Answer> TYPE = new Type<>(JaymosKingdoms.id("story_scene_answer"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Answer> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeUtf(p.scene);
				buf.writeUtf(p.node);
				buf.writeVarInt(p.choice);
			},
			buf -> new Answer(buf.readUtf(), buf.readUtf(), buf.readVarInt()));

		@Override
		public Type<Answer> type() {
			return TYPE;
		}
	}

	private static Map<String, Scene> all = Map.of();

	/** Every scene there is, by its id (for the game tests). */
	static Map<String, Scene> scenes() {
		return all;
	}
	private static final Map<String, Outcome> OUTCOMES = new HashMap<>();
	private static final Map<UUID, Playing> PLAYING = new HashMap<>();

	private StoryScenes() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Shot.TYPE, Shot.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Answer.TYPE, Answer.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Answer.TYPE, (payload, context) -> answer(context.player(), payload));
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(JaymosKingdoms.id("story_scenes"),
			new SimpleJsonResourceReloadListener<>(ExtraCodecs.JSON, FileToIdConverter.json("story_scenes")) {
				@Override
				protected void apply(Map<Identifier, JsonElement> loaded, ResourceManager manager, ProfilerFiller profiler) {
					Map<String, Scene> read = new LinkedHashMap<>();
					loaded.forEach((file, json) -> {
						Scene scene = read(file, json);
						if (scene != null) {
							read.put(scene.id(), scene);
						}
					});
					all = read;
				}
			});
		// nothing hurts you while a scene plays (Andy's rule for our films)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer p && PLAYING.containsKey(p.getUUID())));
		ServerTickEvents.END_SERVER_TICK.register(StoryScenes::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> gone(handler.player));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID id : List.copyOf(PLAYING.keySet())) {
				Playing playing = PLAYING.remove(id);
				if (playing != null && playing.stage != null) {
					playing.stage.strike();
				}
			}
		});
		Staging.register();
	}

	/** Names {@code name} as a scene hook a node's {@code outcome} may call. */
	public static void outcome(String name, Outcome outcome) {
		OUTCOMES.put(name, outcome);
	}

	/** (from {@link Staging}) A hook named by a cue of {@code player}'s scene. */
	static void hook(ServerPlayer player, String name) {
		Playing playing = PLAYING.get(player.getUUID());
		Outcome outcome = OUTCOMES.get(name);
		if (outcome == null) {
			JaymosKingdoms.LOGGER.warn("A cutscene calls {}, which nothing answers", name);
		} else if (playing != null) {
			outcome.run(player, playing);
		}
	}

	/** Whether {@code player} is in a scene now. */
	public static boolean playing(Player player) {
		return PLAYING.containsKey(player.getUUID());
	}

	/** Whether the scene {@code id} exists (its file was read). */
	public static boolean exists(String id) {
		return all.containsKey(id);
	}

	/** Starts the scene {@code id} for {@code player}, framed on {@code anchor}; false if there's no such scene, they're in one, or their game can't show it. */
	public static boolean play(ServerPlayer player, String id, Vec3 anchor) {
		Scene scene = all.get(id);
		if (scene == null || playing(player) || !ServerPlayNetworking.canSend(player, Shot.TYPE)) {
			return false;
		}
		if (scene.acted()) {
			return play(List.of(player), id, anchor, player.getYRot(), Map.of(), null);
		}
		Playing playing = new Playing(scene, anchor, player.position(), player.level().getGameTime());
		playing.watching.add(player.getUUID());
		PLAYING.put(player.getUUID(), playing);
		enter(player, playing, scene.start());
		return true;
	}

	/**
	 * Starts an acted scene ({@link Staging}) for {@code watching}, whoever it's for first: the stage's middle at {@code middle},
	 * {@code ahead} the way it faces (a yaw), {@code cast} who plays which role (one left out, or gone, is played by a
	 * stand-in). {@code ended} is told when it's over. False, with nothing begun, if it can't be played now.
	 */
	public static boolean play(List<ServerPlayer> watching, String id, Vec3 middle, float ahead, Map<String, net.minecraft.world.entity.LivingEntity> cast, @Nullable Ended ended) {
		Scene scene = all.get(id);
		List<ServerPlayer> fit = watching.stream().filter(p -> fit(p) && p.level() == watching.get(0).level()).toList();
		if (scene == null || fit.isEmpty() || fit.get(0) != watching.get(0)) {
			return false;
		}
		return begin(scene, fit, middle, ahead, cast, ended);
	}

	/** The same for Jaymo's Powers, which asks by name: {@code ended} is told how it came out, and whether it was played to its end. */
	public static boolean playFor(List<ServerPlayer> watching, String id, Vec3 middle, float ahead, Map<String, net.minecraft.world.entity.LivingEntity> cast,
		java.util.function.BiConsumer<String, Boolean> ended) {
		return play(watching, id, middle, ahead, cast, (player, result, finished) -> ended.accept(result, finished));
	}

	/** Whether {@code p} can be put in an acted scene now: up, on their own feet, and with a game that can show it. */
	static boolean fit(ServerPlayer p) {
		return p.isAlive() && !p.isRemoved() && !p.isSpectator() && !p.isSleeping() && !p.isFallFlying() && !playing(p) && !Downed.isDowned(p)
			&& !StoryStasis.owed(p) && ServerPlayNetworking.canSend(p, Shot.TYPE);
	}

	/** (and for the game tests, whose players have no game of their own to show it on) */
	static boolean begin(Scene scene, List<ServerPlayer> watching, Vec3 middle, float ahead, Map<String, net.minecraft.world.entity.LivingEntity> cast, @Nullable Ended ended) {
		Staging stage = Staging.set(scene, new ArrayList<>(watching), middle, ahead, cast);
		if (stage == null) {
			return false;
		}
		ServerPlayer lead = watching.get(0);
		Playing playing = new Playing(scene, middle.add(0.0, 1.5, 0.0), lead.position(), lead.level().getGameTime());
		playing.stage = stage;
		playing.ended = ended;
		for (ServerPlayer p : watching) {
			playing.watching.add(p.getUUID());
			PLAYING.put(p.getUUID(), playing);
		}
		enter(lead, playing, scene.start());
		return true;
	}

	/** Ends {@code player}'s scene now (their game is told). */
	public static void stop(ServerPlayer player) {
		Playing playing = PLAYING.get(player.getUUID());
		if (playing != null) {
			over(player, playing, false, true, null);
		}
	}

	/** {@code player} is gone from the game: the scene goes on for the other one watching, or is over. */
	private static void gone(ServerPlayer player) {
		Playing playing = PLAYING.get(player.getUUID());
		if (playing != null) {
			over(player, playing, false, true, player);
		}
	}

	/** {@code playing} is over for everyone watching: {@code finished}, or broken off; {@code tell} their games to let go now (but {@code not} this one's). */
	private static void over(ServerPlayer player, Playing playing, boolean finished, boolean tell, @Nullable ServerPlayer not) {
		for (UUID id : playing.watching) {
			PLAYING.remove(id, playing);
			ServerPlayer p = player.getUUID().equals(id) ? player : player.level().getServer().getPlayerList().getPlayer(id);
			if (p != null && tell && p != not && ServerPlayNetworking.canSend(p, Shot.TYPE)) {
				ServerPlayNetworking.send(p, Shot.end(playing.id()));
			}
		}
		if (playing.stage != null) {
			playing.stage.strike();
		}
		if (playing.ended != null) {
			Ended ended = playing.ended;
			playing.ended = null;
			ended.over(player, playing.result, finished);
		}
	}

	/** Everyone watching {@code playing} who's here. */
	private static List<ServerPlayer> watching(ServerPlayer player, Playing playing) {
		if (playing.watching.size() < 2) {
			return List.of(player);
		}
		List<ServerPlayer> out = new ArrayList<>();
		for (UUID id : playing.watching) {
			ServerPlayer p = player.getUUID().equals(id) ? player : player.level().getServer().getPlayerList().getPlayer(id);
			if (p != null) {
				out.add(p);
			}
		}
		return out;
	}

	private static void enter(ServerPlayer player, Playing playing, String id) {
		Node node = playing.scene.nodes().get(id);
		if (node == null) {
			JaymosKingdoms.LOGGER.warn("Story scene {} has no node {}; ended", playing.id(), id);
			stop(player);
			return;
		}
		boolean answered = !playing.node.equals(id) && playing.scene.nodes().get(playing.node) instanceof Node last && !last.replies().isEmpty();
		playing.node = id;
		playing.heardAt = player.level().getGameTime();
		playing.chosen.clear();
		if (!node.result().isEmpty()) {
			playing.result = node.result();
		}
		if (playing.stage != null && playing.stage.open(node, answered ? ANSWER_LEAD : 0)) {
			// acted out first: the words, or the choice, come once it's done (#tick)
			for (ServerPlayer p : watching(player, playing)) {
				if (ServerPlayNetworking.canSend(p, Shot.TYPE)) {
					ServerPlayNetworking.send(p, new Shot(playing.id(), id, Shot.STAGE, "", Component.empty(), playing.scene.color(), Component.empty(), List.of(),
						Component.empty(), List.of(), 0, List.of(), playing.anchor));
				}
			}
			return;
		}
		speak(player, playing, node);
	}

	/** {@code node}'s own words, choice or end, once anything acted out in it is done. */
	private static void speak(ServerPlayer player, Playing playing, Node node) {
		String id = node.id();
		playing.heardAt = player.level().getGameTime();
		List<Component> gifts = List.of();
		if (!node.outcome().isEmpty()) {
			Outcome outcome = OUTCOMES.get(node.outcome());
			if (outcome == null) {
				JaymosKingdoms.LOGGER.warn("Story scene {} calls {}, which nothing answers", playing.id(), node.outcome());
			} else {
				gifts = outcome.run(player, playing);
			}
			if (!PLAYING.containsKey(player.getUUID())) {
				return; // the hook ended it
			}
		}
		if (playing.stage != null && !node.talks()) {
			// (nothing to say: straight on, or that was the end of it)
			if (node.end() || node.next().isEmpty()) {
				over(player, playing, true, true, null);
			} else {
				enter(player, playing, node.next());
			}
			return;
		}
		int kind = node.rite() != null ? Shot.RITE : node.ask() != null ? Shot.ASK : !node.replies().isEmpty() ? Shot.REPLIES
			// (an acted scene's last line waits for its click like any other, so nobody on the stage is gone while it's up)
			: playing.stage == null && (node.end() || node.next().isEmpty()) ? Shot.LAST : Shot.LINE;
		List<Component> replies = new ArrayList<>();
		for (Reply r : offered(player, node)) {
			replies.add(Weighs.by(r.weighs(), Component.translatable(r.text(), Money.text(player, Money.worth(r.coins())))));
		}
		if (node.ask() != null) {
			// (a question's yes and no, tinted for which way each weighs)
			replies.add(Weighs.by(node.ask().yesWeighs(), Component.translatable("story.jaymoskingdoms.scene.yes")));
			replies.add(Weighs.by(node.ask().noWeighs(), Component.translatable("story.jaymoskingdoms.scene.no")));
		}
		List<Component> words = new ArrayList<>();
		if (node.rite() != null) {
			for (String w : node.rite().words()) {
				words.add(Component.translatable(w));
			}
		}
		Scene scene = playing.scene;
		Staging stage = playing.stage;
		net.minecraft.world.entity.LivingEntity by = stage == null || node.by().isEmpty() ? null : stage.body(node.by());
		Shot shot = new Shot(scene.id(), id, kind, node.shot(), by != null ? stage.name(node.by()) : Component.translatable(scene.speaker()), scene.color(),
			node.say().isEmpty() ? Component.empty() : stage != null ? stage.words(node.say(), node.names()) : Component.translatable(node.say()), replies,
			node.ask() != null ? Component.translatable(node.ask().question()) : Component.empty(), words,
			node.rite() != null ? node.rite().seconds() : 0, gifts, by != null ? by.getEyePosition() : playing.anchor);
		for (ServerPlayer p : watching(player, playing)) {
			if (stage == null || ServerPlayNetworking.canSend(p, Shot.TYPE)) {
				ServerPlayNetworking.send(p, shot);
			}
		}
		if (kind == Shot.LAST) {
			// over on the server now; the client plays the last line out and lets go
			over(player, playing, true, false, null);
		}
	}

	/** {@code node}'s replies, but for those {@code player} hasn't the coin for. */
	private static List<Reply> offered(ServerPlayer player, Node node) {
		return node.replies().stream().filter(r -> r.coins() <= 0 || Money.canPay(player, Money.worth(r.coins()))).toList();
	}

	/** The scene {@code player} is in now, or null. */
	static @Nullable Playing now(ServerPlayer player) {
		return PLAYING.get(player.getUUID());
	}

	static void answer(ServerPlayer player, Answer answer) {
		Playing playing = PLAYING.get(player.getUUID());
		if (playing == null || !playing.id().equals(answer.scene()) || !playing.node.equals(answer.node())) {
			return;
		}
		if (playing.stage != null) {
			if (playing.stage.playing()) {
				// (only a piece under way can be skipped, and only by whoever the scene is for)
				if (answer.choice() == SKIP && playing.leads(player)) {
					playing.stage.settle();
					played(player, playing);
				}
				return;
			}
			if (answer.choice() == LEAVE || answer.choice() == SKIP) {
				return;
			}
		} else if (answer.choice() == LEAVE) {
			PLAYING.remove(player.getUUID());
			return;
		}
		Node node = playing.scene.nodes().get(playing.node);
		if (playing.watching.size() > 1) {
			if (!node.both() || node.ask() == null && node.replies().isEmpty()) {
				if (!playing.leads(player)) {
					return;
				}
			} else {
				playing.chosen.put(player.getUUID(), answer.choice());
				List<ServerPlayer> watching = watching(player, playing);
				if (watching.stream().anyMatch(p -> !playing.chosen.containsKey(p.getUUID()))) {
					return;
				}
				if (playing.chosen.values().stream().distinct().count() > 1) {
					// they don't agree: whoever asked says what they think of that, and asks again
					enter(watching.get(0), playing, node.torn().isEmpty() ? node.id() : node.torn());
					return;
				}
			}
		}
		String to;
		if (node.rite() != null) {
			to = answer.choice() == SAID ? node.rite().to() : node.rite().fail();
		} else if (node.ask() != null) {
			to = answer.choice() == YES ? node.ask().yes() : answer.choice() == NO ? node.ask().no() : "";
		} else if (!node.replies().isEmpty()) {
			List<Reply> offered = offered(player, node);
			to = answer.choice() >= 0 && answer.choice() < offered.size() ? offered.get(answer.choice()).to() : "";
		} else {
			to = answer.choice() == GO_ON ? node.next() : "";
		}
		if (!to.isEmpty()) {
			enter(playing.stage == null ? player : watching(player, playing).get(0), playing, to);
		} else if (playing.stage != null && answer.choice() == GO_ON && node.replies().isEmpty() && node.ask() == null && node.rite() == null) {
			over(player, playing, true, true, null);
		}
	}

	/** The piece acted out in this node is done: its words or its choice now, or on. */
	private static void played(ServerPlayer player, Playing playing) {
		Node node = playing.scene.nodes().get(playing.node);
		if (node != null && PLAYING.get(player.getUUID()) == playing) {
			speak(player, playing, node);
		}
	}

	/** The acted scenes' clock: every one of them moves on a tick. */
	private static void act(MinecraftServer server) {
		for (Playing playing : List.copyOf(new java.util.LinkedHashSet<>(PLAYING.values()))) {
			if (playing.stage == null) {
				continue;
			}
			ServerPlayer lead = null;
			for (UUID id : playing.watching) {
				ServerPlayer p = server.getPlayerList().getPlayer(id);
				lead = lead == null && PLAYING.get(id) == playing ? p : lead;
			}
			if (lead != null && playing.stage.tick()) {
				played(lead, playing);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (PLAYING.isEmpty()) {
			return;
		}
		act(server);
		if (server.getTickCount() % 10 != 0) {
			return;
		}
		for (UUID id : List.copyOf(PLAYING.keySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			Playing playing = PLAYING.get(id);
			if (player == null) {
				PLAYING.remove(id);
			} else if (playing.stage != null) {
				// (an acted one moves them itself; it's broken off only if they're gone from it, or say nothing for minutes)
				long quiet = playing.stage.playing() ? 0L : player.level().getGameTime() - playing.heardAt;
				Node node = playing.scene.nodes().get(playing.node);
				if (!player.isAlive() || quiet > QUIET_TICKS) {
					stop(player);
				} else if (quiet > LINE_QUIET && playing.leads(player) && node != null && node.replies().isEmpty() && node.ask() == null && node.rite() == null) {
					// (a line nobody clicked away goes on by itself)
					answer(player, new Answer(playing.id(), playing.node, GO_ON));
				}
			} else if (!player.isAlive() || player.position().distanceTo(playing.began) > LEAVE_REACH
				|| player.level().getGameTime() - playing.heardAt > QUIET_TICKS) {
				stop(player);
			}
		}
	}

	// ---- reading ------------------------------------------------------------------------------------------------------

	/**
	 * A scene file: {@code speaker} (lang key), {@code color} (hex RGB), {@code start} (a node id) and {@code nodes}, each
	 * with a {@code shot} (wide, shoulder, face, orbit, low, high), {@code say} (lang key), and one of {@code replies}
	 * ([{text, to, weighs, coins}]), {@code ask} ({question, yes, no, yes_weighs, no_weighs}; a weight is "kind" or "cruel"), {@code rite} ({words: [keys], seconds, to, fail}), {@code next},
	 * or {@code end}; {@code outcome} names a hook ({@link #outcome}) run as the node opens. For an acted one, {@code cast},
	 * {@code marks} and a node's {@code play}, {@code by}, {@code names}, {@code both}, {@code torn} and {@code result}: docs/Cutscenes.md.
	 */
	static @Nullable Scene read(Identifier file, JsonElement json) {
		String id = file.getNamespace().equals(JaymosKingdoms.MOD_ID) ? file.getPath() : file.toString();
		if (!json.isJsonObject()) {
			JaymosKingdoms.LOGGER.warn("Story scene {} is not a JSON object; left out", id);
			return null;
		}
		JsonObject o = json.getAsJsonObject();
		Map<String, Node> nodes = new LinkedHashMap<>();
		JsonObject in = GsonHelper.getAsJsonObject(o, "nodes", new JsonObject());
		for (Map.Entry<String, JsonElement> e : in.entrySet()) {
			if (!e.getValue().isJsonObject()) {
				continue;
			}
			JsonObject n = e.getValue().getAsJsonObject();
			List<Reply> replies = new ArrayList<>();
			for (JsonElement r : GsonHelper.getAsJsonArray(n, "replies", new JsonArray())) {
				if (r.isJsonObject()) {
					replies.add(new Reply(GsonHelper.getAsString(r.getAsJsonObject(), "text", ""), GsonHelper.getAsString(r.getAsJsonObject(), "to", ""), way(r.getAsJsonObject(), "weighs"),
						GsonHelper.getAsInt(r.getAsJsonObject(), "coins", 0)));
				}
			}
			Ask ask = null;
			if (n.has("ask") && n.get("ask").isJsonObject()) {
				JsonObject a = n.getAsJsonObject("ask");
				ask = new Ask(GsonHelper.getAsString(a, "question", ""), GsonHelper.getAsString(a, "yes", ""), GsonHelper.getAsString(a, "no", ""), way(a, "yes_weighs"), way(a, "no_weighs"));
			}
			Rite rite = null;
			if (n.has("rite") && n.get("rite").isJsonObject()) {
				JsonObject r = n.getAsJsonObject("rite");
				List<String> words = new ArrayList<>();
				for (JsonElement w : GsonHelper.getAsJsonArray(r, "words", new JsonArray())) {
					words.add(w.getAsString());
				}
				rite = new Rite(List.copyOf(words), GsonHelper.getAsInt(r, "seconds", 60), GsonHelper.getAsString(r, "to", ""), GsonHelper.getAsString(r, "fail", ""));
			}
			nodes.put(e.getKey(), new Node(e.getKey(), GsonHelper.getAsString(n, "shot", "shoulder"), GsonHelper.getAsString(n, "say", ""), List.copyOf(replies),
				ask, rite, GsonHelper.getAsString(n, "next", ""), GsonHelper.getAsString(n, "outcome", ""), GsonHelper.getAsBoolean(n, "end", false),
				Staging.readPlay(n), GsonHelper.getAsString(n, "by", ""), List.copyOf(Tale.strings(n.get("names"))), GsonHelper.getAsBoolean(n, "both", false),
				GsonHelper.getAsString(n, "torn", ""), GsonHelper.getAsString(n, "result", "")));
		}
		String start = GsonHelper.getAsString(o, "start", "");
		if (!nodes.containsKey(start)) {
			JaymosKingdoms.LOGGER.warn("Story scene {} starts at {}, which isn't one of its nodes; left out", id, start);
			return null;
		}
		int color;
		try {
			color = Integer.parseInt(GsonHelper.getAsString(o, "color", "FFD27A"), 16);
		} catch (NumberFormatException ex) {
			color = 0xFFD27A;
		}
		return new Scene(id, GsonHelper.getAsString(o, "speaker", ""), color, start, Map.copyOf(nodes), Staging.readCast(o), Staging.readMarks(o));
	}

	/** {@code "kind"} or {@code "cruel"} at {@code key}: 1 or -1; 0 with neither. */
	private static int way(JsonObject o, String key) {
		return switch (GsonHelper.getAsString(o, key, "")) {
			case "kind" -> 1;
			case "cruel" -> -1;
			default -> 0;
		};
	}

	private static void writeAll(RegistryFriendlyByteBuf buf, List<Component> list) {
		buf.writeVarInt(list.size());
		for (Component c : list) {
			ComponentSerialization.STREAM_CODEC.encode(buf, c);
		}
	}

	private static List<Component> readAll(RegistryFriendlyByteBuf buf) {
		int n = buf.readVarInt();
		List<Component> out = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			out.add(ComponentSerialization.STREAM_CODEC.decode(buf));
		}
		return out;
	}
}
