package com.jaymospowers.combat.moves;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jspecify.annotations.Nullable;

/**
 * The Within's move data (Andy's settings for every move and ability, 2026-12-14): for each move, how fast it is, the
 * footing it leaves the fighter in, its properties and the effects it lands with. One file per group of moves in
 * {@code data/jaymospowers/within_moves/} (written by {@code tools/within_moves.py} from Andy's survey): a weapon's Better
 * Combat attacks ({@code bc_*}, in the weapon's own order), a set's own string ({@code boxing_*}, {@code zfighter_bare},
 * {@code katana_*}, {@code power_strings}...), or a power's abilities ({@code ab_<power>}, in the power's own order).
 *
 * <p>The move sets of the string say which move they threw as they throw it ({@link #thrown}); its effects land
 * with the blow ({@link MoveEffects}). Abilities are only stored here for now ({@link #ability}): the string engine that
 * replaces Combo Clash's takes them up (docs/Within-Strings-Plan.md).
 */
public final class MoveData {
	/** How fast a move is: quick, medium or heavy. */
	public static final String QUICK = "quick", MEDIUM = "medium", HEAVY = "heavy";

	/**
	 * One move. {@code speed}: {@link #QUICK}, {@link #MEDIUM} or {@link #HEAVY}. {@code footing}: the footing it leaves
	 * (same, switch, turn or both). {@code props}: armoured, stopping, double, ducking, hopping, sidestep. {@code hits}: its
	 * on-hit effects ({@link MoveEffects}). {@code id}: what the game (or the survey) calls it. {@code own}: the effects of
	 * {@code hits} its own code already lands, so they aren't landed twice. {@code place}: an ability's place in a string.
	 * {@code target}: where on the body its blow lands (head, body, arms, legs; "" for no part of its own, the body).
	 * Andy (2026-12-20): "i want to remove scroll targeting of limbs, and replace it with each move having a target in
	 * it's properties. so your string could go body body head, or leg sweep head arm swipe wrist cut, or whatever
	 * variation" ({@code core.LockOnRegions#aimedRegion} reads it from the move under way, {@link #current}).
	 */
	public record Move(String name, String speed, String footing, List<String> props, List<String> hits, String id, String source,
		List<String> own, String place, String note, String target) {
		/** Where the move's code is: one file, or a list of them. */
		private static final Codec<String> SOURCE = Codec.withAlternative(Codec.STRING, Codec.STRING.listOf(), files -> String.join(", ", files));

		public static final Codec<Move> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("name").forGetter(Move::name),
			Codec.STRING.optionalFieldOf("speed", MEDIUM).forGetter(Move::speed),
			Codec.STRING.optionalFieldOf("footing", "same").forGetter(Move::footing),
			Codec.STRING.listOf().optionalFieldOf("props", List.of()).forGetter(Move::props),
			Codec.STRING.listOf().optionalFieldOf("hits", List.of()).forGetter(Move::hits),
			Codec.STRING.optionalFieldOf("id", "").forGetter(Move::id),
			SOURCE.optionalFieldOf("source", "").forGetter(Move::source),
			Codec.STRING.listOf().optionalFieldOf("own", List.of()).forGetter(Move::own),
			Codec.STRING.optionalFieldOf("place", "").forGetter(Move::place),
			Codec.STRING.optionalFieldOf("note", "").forGetter(Move::note),
			Codec.STRING.optionalFieldOf("target", "").forGetter(Move::target)).apply(i, Move::new));

		public boolean has(String prop) {
			return this.props.contains(prop);
		}

		/** Whether it lands {@code effect} that its own code doesn't already. */
		public boolean lands(String effect) {
			return this.hits.contains(effect) && !this.own.contains(effect);
		}

		public boolean quick() {
			return QUICK.equals(this.speed);
		}

		public boolean heavy() {
			return HEAVY.equals(this.speed);
		}
	}

	/**
	 * A group of moves. {@code kind}: melee or ability. {@code power}: an ability group's power id. {@code animations}: a
	 * weapon's Better Combat attacks in order, the group's fingerprint ({@link #betterCombat}).
	 */
	public record Group(String title, String kind, String about, String power, List<String> animations, List<Move> moves) {
		public static final Codec<Group> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("title", "").forGetter(Group::title),
			Codec.STRING.optionalFieldOf("kind", "melee").forGetter(Group::kind),
			Codec.STRING.optionalFieldOf("about", "").forGetter(Group::about),
			Codec.STRING.optionalFieldOf("power", "").forGetter(Group::power),
			Codec.STRING.listOf().optionalFieldOf("animations", List.of()).forGetter(Group::animations),
			Move.CODEC.listOf().fieldOf("moves").forGetter(Group::moves)).apply(i, Group::new));

		public @Nullable Move move(int index) {
			return index >= 0 && index < this.moves.size() ? this.moves.get(index) : null;
		}

		/** Its move the game calls {@code id} (or the survey, which may add a note in brackets after it); -1 if none. */
		public int index(String id) {
			for (int i = 0; i < this.moves.size(); i++) {
				String own = this.moves.get(i).id();
				if (own.equals(id) || own.startsWith(id + " ")) {
					return i;
				}
			}
			return -1;
		}
	}

	/** A move a player threw, and when ({@link #thrown}); {@code landed} once a blow of it has. */
	public static final class Thrown {
		public final String group;
		public final int index;
		public final Move move;
		public final long at;
		boolean landed;

		Thrown(String group, int index, Move move, long at) {
			this.group = group;
			this.index = index;
			this.move = move;
			this.at = at;
		}

		public boolean landed() {
			return this.landed;
		}
	}

	/** A move thrown this long ago (ticks) with no blow landed is over: its swing missed or was cut short. */
	static final int THROWN_TICKS = 40;

	private static Map<String, Group> groups = Map.of();
	private static Map<List<String>, String> fingerprints = Map.of();
	private static final Map<UUID, Thrown> THROWN = new HashMap<>();

	private MoveData() {
	}

	public static void init() {
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(JaymosPowers.id("within_moves"),
			new SimpleJsonResourceReloadListener<>(Group.CODEC, FileToIdConverter.json("within_moves")) {
				@Override
				protected void apply(Map<Identifier, Group> loaded, ResourceManager manager, ProfilerFiller profiler) {
					Map<String, Group> byName = new HashMap<>();
					Map<List<String>, String> prints = new HashMap<>();
					loaded.forEach((id, group) -> {
						byName.put(id.getPath(), group);
						if (!group.animations().isEmpty() && prints.putIfAbsent(group.animations(), id.getPath()) != null) {
							JaymosPowers.LOGGER.warn("Two Within move groups have the same Better Combat attacks; {} is left out", id);
						}
					});
					groups = Map.copyOf(byName);
					fingerprints = Map.copyOf(prints);
				}
			});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> THROWN.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> THROWN.clear());
	}

	// ---- lookups ------------------------------------------------------------------------------------------------------

	/** The group named {@code name} (its file's name), or null. */
	public static @Nullable Group group(String name) {
		return groups.get(name);
	}

	/** Every group, by name. */
	public static Map<String, Group> groups() {
		return groups;
	}

	public static @Nullable Move move(String group, int index) {
		Group g = groups.get(group);
		return g == null ? null : g.move(index);
	}

	/**
	 * The group whose attacks are exactly {@code animations} (a weapon's Better Combat attacks, in order), or null: a
	 * weapon whose attacks have changed since Andy set them gets none, so no move is mistaken for another.
	 */
	public static @Nullable String betterCombat(List<String> animations) {
		return animations.isEmpty() ? null : fingerprints.get(animations);
	}

	/** {@code power}'s abilities (its id as Powers knows it, e.g. {@code zfighter} or {@code xenoform:asterion}), in its own order. */
	public static List<Move> abilities(String power) {
		Group g = groups.get(abilityGroup(power));
		return g == null ? List.of() : g.moves();
	}

	/** {@code power}'s ability {@code index} (Andy's key {@code ab:<power>/<index>}), or null. */
	public static @Nullable Move ability(String power, int index) {
		return move(abilityGroup(power), index);
	}

	/** {@code power}'s ability the game calls {@code id}, or null. */
	public static @Nullable Move ability(String power, String id) {
		Group g = groups.get(abilityGroup(power));
		return g == null ? null : g.move(g.index(id));
	}

	static String abilityGroup(String power) {
		return "ab_" + power.replace(':', '_');
	}

	// ---- the move under way -------------------------------------------------------------------------------------------

	/** From a move set of the string: {@code player} threw {@code group}'s move {@code index}. Nothing if it has none. */
	public static void thrown(ServerPlayer player, String group, int index) {
		Move move = move(group, index);
		if (move == null) {
			THROWN.remove(player.getUUID());
			return;
		}
		THROWN.put(player.getUUID(), new Thrown(group, index, move, player.level().getGameTime()));
	}

	/**
	 * A swing that is no move of the data (a weapon's stock swing, steered by a movement key) aimed at {@code target}
	 * ({@link Move#target}): it has no effects of its own, only where it lands.
	 */
	public static void thrownStock(ServerPlayer player, String target) {
		Move move = new Move("stock", MEDIUM, "same", List.of(), List.of(), "", "", List.of(), "", "", target);
		THROWN.put(player.getUUID(), new Thrown("", -1, move, player.level().getGameTime()));
	}

	/** {@link #thrown(ServerPlayer, String, int)}, by the move's id in the group. */
	public static void thrownId(ServerPlayer player, String group, String id) {
		Group g = groups.get(group);
		thrown(player, group, g == null ? -1 : g.index(id));
	}

	/** {@link #thrown(ServerPlayer, String, int)} for a weapon's Better Combat attack: {@code animations} its attacks, in order. */
	public static void thrownBetterCombat(ServerPlayer player, List<String> animations, int index) {
		String group = betterCombat(animations);
		if (group == null) {
			THROWN.remove(player.getUUID());
			return;
		}
		thrown(player, group, index);
	}

	/** From {@code Fighting}: a new blow of the string starts, whatever throws it. */
	public static void clear(ServerPlayer player) {
		THROWN.remove(player.getUUID());
	}

	/** The move {@code player} threw last, while it's still under way, or null. */
	public static @Nullable Thrown current(ServerPlayer player) {
		Thrown thrown = THROWN.get(player.getUUID());
		if (thrown == null) {
			return null;
		}
		if (player.level().getGameTime() - thrown.at > THROWN_TICKS) {
			THROWN.remove(player.getUUID());
			return null;
		}
		return thrown;
	}

	/**
	 * Where on the body the move {@code player} is throwing lands ({@link Move#target}: head, body, arms or legs), while it's
	 * under way; null with no move, or one with no target of its own.
	 */
	public static @Nullable String target(ServerPlayer player) {
		Thrown thrown = current(player);
		return thrown == null || thrown.move.target().isEmpty() ? null : thrown.move.target();
	}

	/** Whether {@code player} is swinging an armoured move that hasn't landed yet: a blow taken doesn't stop it. */
	public static boolean armoured(ServerPlayer player) {
		Thrown thrown = current(player);
		return thrown != null && !thrown.landed && thrown.move.has("armoured");
	}
}
