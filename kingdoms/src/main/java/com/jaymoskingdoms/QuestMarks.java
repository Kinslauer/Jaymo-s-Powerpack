package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.LongStream;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where a player's quests lead, marked on their map (Andy, 2026-12-31: "quests should use the markers, highlighting certain
 * objectives in world, but never anything you havent already found outside of the guided or linear quests like the guided
 * hour"). Each quest in the log has at most one mark, for what its step wants now:
 * <ul>
 * <li>a <b>place</b> (a ruin, a camp, a town, the spot of a hunt), once the player has been within {@link #FOUND_RANGE} blocks
 * of it in this life, whether before or after the quest was taken;</li>
 * <li>a <b>person</b> (someone to find or fight, and the giver once it's ready to hand in), once the player has seen them with
 * their own eyes in this life: the mark sits where they were last seen, and moves only when they're seen again;</li>
 * <li>nothing, for a step with no one place to it (so many of a beast, a load of wheat).</li>
 * </ul>
 * A tale whose file says {@code "guided": true} (the guided first hour) marks its steps found or not ({@link Tales#guided}).
 * <p>
 * What a player has found and who they've seen is kept on them for the life they're on ({@link Recollections#life}): a new
 * life knows nothing. The marks go to the player's game ({@link Marks}) when they change; it draws them on Ember's Atlas (the
 * client's {@code EmbersQuests}), and the journal's own map follows the same rule ({@link Journal}).
 * <p>
 * Cost: once a second for each player, one bit set for the chunk they stand in and a look at the people within
 * {@link #SIGHT_RANGE} blocks (a line of sight for each one before them, at most {@link #LOOKS} a second).
 */
public final class QuestMarks {
	// ---- tuning ----
	/** A place is found from this near (blocks, sideways; reckoned from the middle of the chunk the player stood in). */
	static final double FOUND_RANGE = 64.0;
	/** Someone is seen from this near, in the open and before the player: within this much of where they look (a cosine: 60 degrees). */
	static final double SIGHT_RANGE = 48.0, BEFORE = 0.5;
	/** Lines of sight taken for a player each second at most, and the most people whose last whereabouts are kept. */
	static final int LOOKS = 24, MOST_SEEN = 400;
	/** Someone nobody asked for is looked at again only after this long (ticks); someone a quest wants, every time. */
	static final long AGAIN = 200L;
	/** They've moved when they're this far from where they were last marked (blocks). */
	static final double MOVED = 3.0;
	/** Someone last seen this near a step's own place is there as far as the player knows. */
	static final double THERE = 64.0;

	/** Where someone was last seen: the realm (its dimension's id), the block, and the game time. */
	record Sight(String realm, BlockPos pos, long at) {
		static final Codec<Sight> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("realm").forGetter(Sight::realm),
				BlockPos.CODEC.fieldOf("pos").forGetter(Sight::pos),
				Codec.LONG.fieldOf("at").forGetter(Sight::at))
			.apply(i, Sight::new));
	}

	/**
	 * What a player has found and who they've seen in one life. {@code walked}: realm to the chunks stood in, a bit each, by
	 * regions of 32 by 32 chunks (so a world's worth of walking stays small). {@code seen}: the longest unseen first.
	 */
	static final class Known {
		static final int WORDS = 16;
		/** A realm's regions flat: each region's key, then its {@link #WORDS} words. */
		private static final Codec<Long2ObjectOpenHashMap<long[]>> CHUNKS = Codec.LONG_STREAM.xmap(Known::unpack, Known::pack);
		static final Codec<Known> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.fieldOf("life").forGetter(k -> k.life),
				Codec.unboundedMap(Codec.STRING, CHUNKS).optionalFieldOf("walked", Map.of()).forGetter(k -> k.walked),
				Codec.unboundedMap(UUIDUtil.STRING_CODEC, Sight.CODEC).optionalFieldOf("seen", Map.of()).forGetter(k -> k.seen))
			.apply(i, Known::new));

		final UUID life;
		private final Map<String, Long2ObjectOpenHashMap<long[]>> walked;
		private final LinkedHashMap<UUID, Sight> seen;

		Known(UUID life, Map<String, Long2ObjectOpenHashMap<long[]>> walked, Map<UUID, Sight> seen) {
			this.life = life;
			this.walked = new HashMap<>(walked);
			this.seen = new LinkedHashMap<>(seen);
		}

		private static Long2ObjectOpenHashMap<long[]> unpack(LongStream in) {
			long[] flat = in.toArray();
			Long2ObjectOpenHashMap<long[]> out = new Long2ObjectOpenHashMap<>();
			for (int i = 0; i + WORDS < flat.length; i += WORDS + 1) {
				out.put(flat[i], java.util.Arrays.copyOfRange(flat, i + 1, i + 1 + WORDS));
			}
			return out;
		}

		private static LongStream pack(Long2ObjectOpenHashMap<long[]> regions) {
			return regions.long2ObjectEntrySet().stream().flatMapToLong(e -> LongStream.concat(LongStream.of(e.getLongKey()), LongStream.of(e.getValue())));
		}

		private static long region(int cx, int cz) {
			return (long)(cx >> 5) << 32 | (cz >> 5) & 0xFFFFFFFFL;
		}

		/** The player stands in chunk ({@code cx}, {@code cz}) of {@code realm}. */
		void walk(String realm, int cx, int cz) {
			long[] words = this.walked.computeIfAbsent(realm, r -> new Long2ObjectOpenHashMap<>()).computeIfAbsent(region(cx, cz), r -> new long[WORDS]);
			int bit = (cz & 31) << 5 | cx & 31;
			words[bit >> 6] |= 1L << (bit & 63);
		}

		private static boolean stood(Long2ObjectOpenHashMap<long[]> regions, int cx, int cz) {
			long[] words = regions.get(region(cx, cz));
			int bit = (cz & 31) << 5 | cx & 31;
			return words != null && (words[bit >> 6] & 1L << (bit & 63)) != 0L;
		}

		/** Whether they've been within {@link #FOUND_RANGE} blocks of {@code pos} in {@code realm}. */
		boolean found(String realm, BlockPos pos) {
			Long2ObjectOpenHashMap<long[]> regions = this.walked.get(realm);
			if (regions == null) {
				return false;
			}
			int reach = (int)(FOUND_RANGE / 16.0) + 1, px = pos.getX() >> 4, pz = pos.getZ() >> 4;
			for (int cx = px - reach; cx <= px + reach; cx++) {
				for (int cz = pz - reach; cz <= pz + reach; cz++) {
					double dx = (cx << 4) + 8 - pos.getX(), dz = (cz << 4) + 8 - pos.getZ();
					if (dx * dx + dz * dz <= FOUND_RANGE * FOUND_RANGE && stood(regions, cx, cz)) {
						return true;
					}
				}
			}
			return false;
		}

		@Nullable Sight seen(UUID who) {
			return this.seen.get(who);
		}

		/** {@code who} was seen; the longest unseen is forgotten when there are too many. */
		void see(UUID who, Sight sight) {
			// (to the end: the first is always the longest unseen)
			this.seen.remove(who);
			this.seen.put(who, sight);
			if (this.seen.size() > MOST_SEEN) {
				this.seen.remove(this.seen.keySet().iterator().next());
			}
		}
	}

	/** On a player: what the life they're on has found and seen. Saved, kept through a death that isn't the end of it. */
	static final AttachmentType<Known> KNOWN = AttachmentRegistry.create(JaymosKingdoms.id("quest_marks"),
		builder -> builder.persistent(Known.CODEC).copyOnDeath());

	/** One quest's mark: the quest's id, what it reads, and where, in the level {@code dimension} names. */
	public record Mark(String quest, Component name, BlockPos pos, String dimension) {
	}

	/** Server → player: every mark their quests have now. */
	public record Marks(List<Mark> marks) implements CustomPacketPayload {
		public static final Type<Marks> TYPE = new Type<>(JaymosKingdoms.id("quest_marks"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Marks> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.marks.size());
				for (Mark m : p.marks) {
					buf.writeUtf(m.quest);
					ComponentSerialization.STREAM_CODEC.encode(buf, m.name);
					buf.writeBlockPos(m.pos);
					buf.writeUtf(m.dimension);
				}
			},
			buf -> {
				int n = buf.readVarInt();
				List<Mark> marks = new ArrayList<>();
				for (int i = 0; i < n; i++) {
					marks.add(new Mark(buf.readUtf(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readBlockPos(), buf.readUtf()));
				}
				return new Marks(marks);
			});

		@Override
		public Type<Marks> type() {
			return TYPE;
		}
	}

	/** The marks last sent to each player. */
	private static final Map<UUID, List<Mark>> SENT = new HashMap<>();

	private QuestMarks() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Marks.TYPE, Marks.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(QuestMarks::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENT.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SENT.clear());
	}

	// ---- finding and seeing ----------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isAlive() && !player.isSpectator() && player.tickCount % 20 == 0) {
				look(player);
			}
		}
	}

	/** What {@code player}'s present life knows; a fresh page for a new life. */
	static Known known(ServerPlayer player) {
		UUID life = Recollections.life(player);
		Known known = player.getAttached(KNOWN);
		if (known == null || !known.life.equals(life)) {
			known = new Known(life, Map.of(), Map.of());
			player.setAttached(KNOWN, known);
		}
		return known;
	}

	/** Once a second: the ground {@code player} stands on is found, and those before their eyes are seen. */
	static void look(ServerPlayer player) {
		ServerLevel level = player.level();
		Known known = known(player);
		String realm = id(Stacked.realm(player));
		known.walk(realm, player.getBlockX() >> 4, player.getBlockZ() >> 4);
		if (player.isSleeping()) {
			return;
		}
		Set<UUID> wanted = new HashSet<>();
		for (Quest q : Quests.log(player)) {
			wanted.add(q.giver().uuid());
			q.objective().other().ifPresent(wanted::add);
			if (moving(q) && q.objective().pos().isPresent() && sees(player, Vec3.atBottomCenterOf(q.objective().pos().get()).add(0.0, 1.5, 0.0))) {
				// (a cart on the road, by where it is now)
				note(known, key(q), realm, q.objective().pos().get(), level);
			}
		}
		long now = now(level);
		int looks = 0;
		List<LivingEntity> about = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SIGHT_RANGE),
			e -> e != player && e.isAlive() && (e instanceof Villager || e instanceof Folk || wanted.contains(e.getUUID())));
		// (each time from further along the crowd, so nobody is always left out)
		int from = about.isEmpty() ? 0 : player.tickCount / 20 * LOOKS % about.size();
		for (int i = 0; i < about.size(); i++) {
			LivingEntity e = about.get((from + i) % about.size());
			Sight last = known.seen(e.getUUID());
			if (last != null && now - last.at() < AGAIN && now >= last.at() && !wanted.contains(e.getUUID()) || e.isInvisible() || !before(player, e.getEyePosition())) {
				continue;
			}
			if (looks++ >= LOOKS && !wanted.contains(e.getUUID())) {
				continue;
			}
			if (player.hasLineOfSight(e)) {
				note(known, e.getUUID(), realm, e.blockPosition(), level);
			}
		}
	}

	/** {@code who} was seen at {@code pos}: kept, by where they were last marked unless they've moved from it. */
	private static void note(Known known, UUID who, String realm, BlockPos pos, ServerLevel level) {
		Sight last = known.seen(who);
		boolean still = last != null && last.realm().equals(realm) && last.pos().distSqr(pos) < MOVED * MOVED;
		known.see(who, new Sight(realm, still ? last.pos() : pos.immutable(), now(level)));
	}

	/** Whether {@code at} is before {@code player}, and near enough to make out. */
	private static boolean before(ServerPlayer player, Vec3 at) {
		Vec3 to = at.subtract(player.getEyePosition());
		double far = to.length();
		return far <= SIGHT_RANGE && (far < 2.0 || to.dot(player.getLookAngle()) >= BEFORE * far);
	}

	private static boolean sees(ServerPlayer player, Vec3 at) {
		return before(player, at) && player.level().clip(new ClipContext(player.getEyePosition(), at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player))
			.getType() == HitResult.Type.MISS;
	}

	private static long now(ServerLevel level) {
		return Factions.level(level.getServer()).getGameTime();
	}

	private static String id(ResourceKey<Level> realm) {
		return realm.identifier().toString();
	}

	/** A cart on the road: what it's after moves by itself, so it's marked as people are, by where it was last seen. */
	private static boolean moving(Quest q) {
		return q.kind() == Quest.CART || q.kind() == Quest.ROB;
	}

	/** What a cart's last whereabouts are kept under (it has no one body). */
	private static UUID key(Quest q) {
		return UUID.nameUUIDFromBytes(q.objective().target().getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	// ---- the marks -------------------------------------------------------------------------------------------------------

	/** Sends {@code player} their quests' marks, if they changed or {@code force} (from {@link Quests#sync}). */
	static void sync(ServerPlayer player, boolean force) {
		if (!ServerPlayNetworking.canSend(player, Marks.TYPE)) {
			return;
		}
		List<Mark> marks = new ArrayList<>();
		for (Quest q : Quests.log(player)) {
			Mark mark = mark(player, q);
			if (mark != null) {
				marks.add(mark);
			}
		}
		if (!force && marks.equals(SENT.get(player.getUUID()))) {
			return;
		}
		SENT.put(player.getUUID(), marks);
		ServerPlayNetworking.send(player, new Marks(marks));
	}

	/** Where {@code q} is marked for {@code player} just now, or null: nowhere to go, or nothing they've found. */
	static @Nullable Mark mark(ServerPlayer player, Quest q) {
		MinecraftServer server = player.level().getServer();
		Known known = known(player);
		Quest.Objective o = q.objective();
		ServerLevel home = Factions.level(server);
		if (!Tales.ofTale(q) && Quests.ready(player, q)) {
			// back to whoever gave it; one never seen (a board's work) is looked for in their town
			Sight giver = known.seen(q.giver().uuid());
			if (giver != null) {
				return at(server, q, Component.literal(q.giver().name()), giver);
			}
			Faction f = Factions.get(server, q.giver().faction());
			return f == null ? null : place(server, known, q, Component.literal(f.name()), home, f.seat(), false);
		}
		boolean guided = Tales.guided(q);
		if (moving(q)) {
			Sight cart = known.seen(key(q));
			return cart == null ? null : at(server, q, Quests.title(q), cart);
		}
		Optional<BlockPos> spot = spot(player, q);
		UUID who = person(q);
		if (who != null) {
			String called = named(player, q, who);
			Component name = called == null ? placeName(q) : Component.literal(called);
			if (guided && home.getEntity(who) instanceof LivingEntity e && e.isAlive()) {
				Sight last = known.seen(who);
				// (kept to where they were last marked till they've moved, so it isn't sent at every step they take)
				boolean still = last != null && last.pos().distSqr(e.blockPosition()) < MOVED * MOVED;
				return new Mark(q.id(), name, still ? last.pos() : e.blockPosition().immutable(), id(home.dimension()));
			}
			Sight last = known.seen(who);
			// (seen since the step was given, or where the step sends you; seen elsewhere long ago says nothing of where to go now)
			if (last != null && (spot.isEmpty() || last.at() >= q.givenAt() || last.pos().distSqr(spot.get()) <= THERE * THERE)) {
				return at(server, q, name, last);
			}
		}
		if (spot.isEmpty()) {
			return null;
		}
		ServerLevel in = o.target().startsWith(Quests.NETHER_FORT) ? Stacked.level(server, Level.NETHER) : home;
		return in == null ? null : place(server, known, q, placeName(q), in, spot.get(), guided);
	}

	private static @Nullable Mark at(MinecraftServer server, Quest q, Component name, Sight sight) {
		net.minecraft.resources.Identifier realm = net.minecraft.resources.Identifier.tryParse(sight.realm());
		ServerLevel level = realm == null ? null : Stacked.level(server, ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, realm));
		return level == null ? null : new Mark(q.id(), name, sight.pos(), id(level.dimension()));
	}

	private static @Nullable Mark place(MinecraftServer server, Known known, Quest q, Component name, ServerLevel level, BlockPos pos, boolean guided) {
		return guided || known.found(id(Stacked.realm(level, pos.getY())), pos) ? new Mark(q.id(), name, pos.immutable(), id(level.dimension())) : null;
	}

	/** The one spot {@code q}'s step sends the player to, or empty: it has none, or it's only wherever someone happens to be. */
	private static Optional<BlockPos> spot(ServerPlayer player, Quest q) {
		if (q.kind() == Quest.TALE) {
			return Optional.ofNullable(Tales.spot(player, q));
		}
		return switch (q.kind()) {
			// (a letter to a neighbour is taken to them, wherever they are)
			case Quest.DELIVER -> q.objective().other().isPresent() ? Optional.empty() : q.objective().pos();
			// (their enemy first; then to where the giver lies in wait)
			case Quest.GRUDGE -> q.objective().spawned() ? q.objective().pos() : Optional.empty();
			case Quest.GATHER, Quest.LEAD, Quest.BREAK_IN, Quest.STUD -> Optional.empty();
			default -> q.objective().pos();
		};
	}

	/** Who {@code q}'s step is after, or null: nobody, or one who goes with the player (or stays) while they go to its place. */
	private static @Nullable UUID person(Quest q) {
		Quest.Objective o = q.objective();
		return switch (q.kind()) {
			case Quest.TREK, Quest.DEFEND, Quest.ESCORT -> null;
			// (cut free: to be walked home)
			case Quest.HOSTAGE -> o.progress() > 0 ? null : o.other().orElse(null);
			// (coming along to where the giver waits)
			case Quest.GRUDGE -> o.spawned() && o.pos().isPresent() ? null : o.other().orElse(null);
			default -> o.other().orElse(null);
		};
	}

	/**
	 * What {@code who}, whom {@code q} is after, goes by to {@code player}; null if the quest has no name for them, or a tale
	 * hasn't told it yet (nor have they): the mark mustn't give away who someone is.
	 */
	private static @Nullable String named(ServerPlayer player, Quest q, UUID who) {
		String name = q.objective().otherName().split("\\|", 2)[0];
		if (name.isEmpty()) {
			return null;
		}
		return switch (q.kind()) {
			case Quest.DELIVER, Quest.GRUDGE, Quest.RESCUE, Quest.SILENCE -> name;
			case Quest.TALE, Quest.HOSTAGE, Quest.CAPTURE, Quest.ELITE -> !Tales.ofTale(q)
				|| Introductions.knowsId(player, who)
				|| Tales.goal(player, q).getString().contains(name.split(" ", 2)[0]) ? name : null;
			// (others keep a key there)
			default -> null;
		};
	}

	/** What {@code q}'s place is called: a ruin, a settlement, a tale's place; a spot with no name goes by the quest's. */
	private static Component placeName(Quest q) {
		String place = q.objective().place();
		return switch (q.kind()) {
			case Quest.FETCH, Quest.CHAMPION -> Quests.ruin(q.objective().target());
			case Quest.DELIVER, Quest.CHIEF, Quest.REGICIDE, Quest.WARBAND, Quest.RACE, Quest.ESCORT, Quest.RELIEF, Quest.DEFEND, Quest.TREK, Quest.LAMPS,
				Quest.CURE_SICK, Quest.BURN_DEAD, Quest.TALE -> place.isEmpty() ? Quests.title(q)
					: Component.literal(Character.toUpperCase(place.charAt(0)) + place.substring(1));
			default -> Tales.ofTale(q) && !place.isEmpty() ? Component.literal(Character.toUpperCase(place.charAt(0)) + place.substring(1)) : Quests.title(q);
		};
	}
}
