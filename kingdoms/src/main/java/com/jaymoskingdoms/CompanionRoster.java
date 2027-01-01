package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Formations;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Your companions, remembered wherever they are (Andy's picks e2, e3 and e4, after Mebahel's companion roster; ideas only):
 * everyone who follows you, takes your standing orders, is hired by you or lent to you or serves in your company. Each is
 * kept on you ({@link #ROSTER}, saved): their name, health, the order they're under, what they were doing and where, and
 * when that was. Loaded ones are looked at every {@link #EVERY} ticks; one far away in chunks nobody has loaded stays as last
 * seen, and one left holding a post keeps it ({@link Followers}' order is on them). The H menu's Companions page shows it
 * (client {@code CompanionsScreen}), with no frames on the HUD.
 * <p>
 * Gear (e4): MCA already lets family and its hired help be handed gear through their own pack, which they arm and dress
 * from themselves. A companion who is neither gets the same pack opened from the roster ({@link Gear}), and nothing more.
 */
public final class CompanionRoster {
	/** Looked at this often (ticks); companions this near you (blocks) are found by looking about. */
	static final int EVERY = 40;
	static final double NEAR = 96.0;
	/** At most this many kept. */
	static final int MOST = 24;

	/** What's kept of one companion. */
	public record Entry(UUID id, String name, String dim, int x, int y, int z, float health, float max, int order, String doing, long seen) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(Entry::id),
			Codec.STRING.fieldOf("name").forGetter(Entry::name),
			Codec.STRING.fieldOf("dim").forGetter(Entry::dim),
			Codec.INT.fieldOf("x").forGetter(Entry::x),
			Codec.INT.fieldOf("y").forGetter(Entry::y),
			Codec.INT.fieldOf("z").forGetter(Entry::z),
			Codec.FLOAT.fieldOf("health").forGetter(Entry::health),
			Codec.FLOAT.fieldOf("max").forGetter(Entry::max),
			Codec.INT.fieldOf("order").forGetter(Entry::order),
			Codec.STRING.fieldOf("doing").forGetter(Entry::doing),
			Codec.LONG.fieldOf("seen").forGetter(Entry::seen)).apply(i, Entry::new));
		static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM = StreamCodec.of((buf, e) -> {
			buf.writeUUID(e.id);
			buf.writeUtf(e.name);
			buf.writeUtf(e.dim);
			buf.writeVarInt(e.x);
			buf.writeVarInt(e.y);
			buf.writeVarInt(e.z);
			buf.writeFloat(e.health);
			buf.writeFloat(e.max);
			buf.writeVarInt(e.order);
			buf.writeUtf(e.doing);
			buf.writeLong(e.seen);
		}, buf -> new Entry(buf.readUUID(), buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat(),
			buf.readVarInt(), buf.readUtf(), buf.readLong()));
	}

	/** On a player: their companions by id. Saved, kept through death. */
	public static final AttachmentType<Map<String, Entry>> ROSTER = AttachmentRegistry.create(JaymosKingdoms.id("companion_roster"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Entry.CODEC)).copyOnDeath());

	/** Client → server: send me my roster. */
	public record Ask() implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosKingdoms.id("companion_roster_ask"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.unit(new Ask());

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Server → client: the roster, and the game time now (for "last seen"). */
	public record Now(List<Entry> entries, long time, List<UUID> gear) implements CustomPacketPayload {
		public static final Type<Now> TYPE = new Type<>(JaymosKingdoms.id("companion_roster"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Now> CODEC = StreamCodec.composite(
			Entry.STREAM.apply(ByteBufCodecs.list()), Now::entries, ByteBufCodecs.VAR_LONG, Now::time,
			UUIDUtil.STREAM_CODEC.apply(ByteBufCodecs.list()), Now::gear, Now::new);

		@Override
		public Type<Now> type() {
			return TYPE;
		}
	}

	/** Client → server: open {@code id}'s pack to hand them gear (e4). */
	public record Gear(UUID id) implements CustomPacketPayload {
		public static final Type<Gear> TYPE = new Type<>(JaymosKingdoms.id("companion_gear"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Gear> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Gear::id, Gear::new);

		@Override
		public Type<Gear> type() {
			return TYPE;
		}
	}

	/** The pack opens only this near (blocks). */
	static final double GEAR_REACH = 6.0;

	private CompanionRoster() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Gear.TYPE, Gear.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Now.TYPE, Now.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, context) -> send(context.player()));
		ServerPlayNetworking.registerGlobalReceiver(Gear.TYPE, (payload, context) -> gear(context.player(), payload.id()));
		ServerTickEvents.END_SERVER_TICK.register(CompanionRoster::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager v && entity.level().getServer() != null) {
				for (ServerPlayer p : entity.level().getServer().getPlayerList().getPlayers()) {
					forget(p, v.getUUID());
				}
			}
		});
	}

	/** Whether {@code v} is one of {@code player}'s companions. */
	static boolean companion(Villager v, ServerPlayer player) {
		if (!v.isAlive() || v.isBaby()) {
			return false;
		}
		Followers.Order order = v.getAttached(Followers.ORDER);
		return player.getUUID().equals(McaCompat.following(v)) || order != null && order.by().equals(player.getUUID()) && order.kind() != Followers.FREE
			|| Company.ownedBy(v, player) || RivalParties.hiredBy(v, player) || Loans.borrowedBy(v, player);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Map<String, Entry> was = player.getAttachedOrElse(ROSTER, Map.of());
			Map<String, Entry> now = new HashMap<>(was);
			boolean changed = false;
			// those about you, and anyone of yours loaded elsewhere under an order
			List<Villager> seen = new ArrayList<>(player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NEAR), v -> companion(v, player)));
			for (ServerLevel level : server.getAllLevels()) {
				for (String key : was.keySet()) {
					UUID id = UUID.fromString(key);
					if (level.getEntity(id) instanceof Villager v && !seen.contains(v)) {
						if (companion(v, player)) {
							seen.add(v);
						} else {
							// (let go, gone home, no longer yours)
							now.remove(key);
							changed = true;
						}
					}
				}
			}
			for (Villager v : seen) {
				if (now.size() >= MOST && !now.containsKey(v.getUUID().toString())) {
					continue;
				}
				now.put(v.getUUID().toString(), entry(v));
				changed = true;
			}
			if (changed) {
				player.setAttached(ROSTER, Map.copyOf(now));
			}
		}
	}

	private static Entry entry(Villager v) {
		Followers.Order order = v.getAttached(Followers.ORDER);
		return new Entry(v.getUUID(), v.getDisplayName().getString(), v.level().dimension().identifier().toString(), v.getBlockX(), v.getBlockY(), v.getBlockZ(),
			v.getHealth(), v.getMaxHealth(), order == null ? -1 : order.kind(), doing(v, order), v.level().getGameTime());
	}

	/** What {@code v} is doing, as a word for the roster ({@code menu.jaymoskingdoms.companions.doing.<word>}). */
	private static String doing(Villager v, Followers.@Nullable Order order) {
		if (Downed.isDowned(v)) {
			return "downed";
		}
		if (v.isSleeping()) {
			return "asleep";
		}
		LivingEntity foe = Rulers.target(v);
		if (foe != null && foe.isAlive()) {
			return "fighting";
		}
		if (Formations.inRanks(v)) {
			// (in a formation, or a band the marshal's staff sent off)
			return "in_ranks";
		}
		if (order != null) {
			return switch (order.kind()) {
				case Followers.HOLD -> "holding";
				case Followers.STAND -> "standing";
				case Followers.PATROL -> "patrolling";
				case Followers.CLEAR -> "clearing";
				case Followers.FIGHT -> "following";
				default -> "following";
			};
		}
		if (McaCompat.following(v) != null) {
			return "following";
		}
		return v.getNavigation().isDone() ? "resting" : "walking";
	}

	private static void forget(ServerPlayer player, UUID id) {
		Map<String, Entry> was = player.getAttachedOrElse(ROSTER, Map.of());
		if (was.containsKey(id.toString())) {
			Map<String, Entry> now = new HashMap<>(was);
			now.remove(id.toString());
			player.setAttached(ROSTER, Map.copyOf(now));
		}
	}

	/**
	 * The roster to {@code player}'s screen, with which of them they can hand gear to from it (near, and not family or MCA's
	 * hired help), and their company's groups ({@link CompanyGroups}).
	 */
	static void send(ServerPlayer player) {
		List<Entry> entries = new ArrayList<>(player.getAttachedOrElse(ROSTER, Map.of()).values());
		entries.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
		List<UUID> gear = new ArrayList<>();
		for (Entry e : entries) {
			if (player.level().getEntity(e.id()) instanceof Villager v && gearable(player, v)) {
				gear.add(e.id());
			}
		}
		ServerPlayNetworking.send(player, new Now(entries, player.level().getGameTime(), gear));
		CompanyGroups.send(player);
		ScoutReports.send(player);
	}

	/** Whether the roster opens {@code v}'s pack for {@code player}: theirs, near, and not one MCA's own menu already does it for. */
	private static boolean gearable(ServerPlayer player, Villager v) {
		return McaCompat.LOADED && v instanceof MenuProvider && companion(v, player) && v.distanceTo(player) <= GEAR_REACH
			&& !McaBridge.family(v, player) && !McaBridge.mercenary(v);
	}

	private static void gear(ServerPlayer player, UUID id) {
		if (player.level().getEntity(id) instanceof Villager v && gearable(player, v)) {
			player.openMenu((MenuProvider) v);
		}
	}
}
