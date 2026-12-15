package com.jaymospowers.power.darktide;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Darktide's packets. */
public final class DarktideNet {
	private DarktideNet() {
	}

	/** Client → server: the guard (right click held with guarding hands) went up or down. */
	public record Guard(boolean up) implements CustomPacketPayload {
		public static final Type<Guard> TYPE = new Type<>(JaymosPowers.id("darktide_guard"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Guard> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.up), buf -> new Guard(buf.readBoolean()));

		@Override
		public Type<Guard> type() {
			return TYPE;
		}
	}

	/** Client → server: the Power Skill key (X) went down or up (Gedan: Stillwater). */
	public record Skill(boolean down) implements CustomPacketPayload {
		public static final Type<Skill> TYPE = new Type<>(JaymosPowers.id("darktide_skill"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Skill> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.down), buf -> new Skill(buf.readBoolean()));

		@Override
		public Type<Skill> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server: C for a Darktide that's corrupted in its own way but neither ascended nor Fate-corrupted (Drown).
	 * The core only forwards C for ascended (or Fate-corrupted) powers, and Darktide's own corruption isn't Fate's.
	 */
	public record NightKey(boolean down) implements CustomPacketPayload {
		public static final Type<NightKey> TYPE = new Type<>(JaymosPowers.id("darktide_night_key"));
		public static final StreamCodec<RegistryFriendlyByteBuf, NightKey> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.down), buf -> new NightKey(buf.readBoolean()));

		@Override
		public Type<NightKey> type() {
			return TYPE;
		}
	}

	/**
	 * Server → client: a flash (and, for a riposte, a freeze frame) between {@code entity} and {@code target}. {@code kind}:
	 * {@link #RIPOSTE}, {@link #HIT} (a Riptide flurry's hit), {@link #PARRY}.
	 */
	public record Fx(int kind, int entity, int target) implements CustomPacketPayload {
		public static final int RIPOSTE = 0, HIT = 1, PARRY = 2;
		public static final Type<Fx> TYPE = new Type<>(JaymosPowers.id("darktide_fx"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Fx> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.kind);
				buf.writeVarInt(p.entity);
				buf.writeVarInt(p.target);
			}, buf -> new Fx(buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Fx> type() {
			return TYPE;
		}
	}

	/**
	 * One shadow in the soul menu: its kind (entity type id), the name it was given, its kills and rank, its order and temper,
	 * and whether it is a villager's (which can't be given up into another).
	 */
	public record Soul(String type, String name, int kills, int rank, int order, int temper, boolean villager) {
		static void write(RegistryFriendlyByteBuf buf, Soul soul) {
			buf.writeUtf(soul.type);
			buf.writeUtf(soul.name, 64);
			buf.writeVarInt(soul.kills);
			buf.writeVarInt(soul.rank);
			buf.writeVarInt(soul.order);
			buf.writeVarInt(soul.temper);
			buf.writeBoolean(soul.villager);
		}

		static Soul read(RegistryFriendlyByteBuf buf) {
			return new Soul(buf.readUtf(), buf.readUtf(64), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean());
		}
	}

	/**
	 * Server → client: the soul menu opens. {@code souls}: the shadows held; {@code waves}: for each saved wave, which of them
	 * it holds (their places in {@code souls}); {@code up}: for each wave, how many of it are up already (they keep their
	 * room); {@code active}: the wave C raises; {@code max}: the most a wave holds.
	 */
	public record Souls(java.util.List<Soul> souls, java.util.List<java.util.List<Integer>> waves, java.util.List<Integer> up, int active, int max)
		implements CustomPacketPayload {
		public static final Type<Souls> TYPE = new Type<>(JaymosPowers.id("darktide_souls"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Souls> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.souls.size());
				for (Soul soul : p.souls) {
					Soul.write(buf, soul);
				}
				writeWaves(buf, p.waves);
				writeInts(buf, p.up);
				buf.writeVarInt(p.active);
				buf.writeVarInt(p.max);
			}, buf -> {
				java.util.List<Soul> souls = new java.util.ArrayList<>();
				for (int n = Math.min(buf.readVarInt(), 64); n > 0; n--) {
					souls.add(Soul.read(buf));
				}
				java.util.List<java.util.List<Integer>> waves = readWaves(buf);
				return new Souls(souls, waves, readInts(buf), buf.readVarInt(), buf.readVarInt());
			});

		@Override
		public Type<Souls> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server: the soul menu closed. For each shadow it listed (by place), the name, order and temper set there;
	 * {@code fusions}: pairs of places, the first given up into the second; the waves as picked and the one C raises.
	 */
	public record SoulsDone(java.util.List<String> names, java.util.List<Integer> orders, java.util.List<Integer> tempers,
		java.util.List<Integer> fusions, java.util.List<java.util.List<Integer>> waves, int active) implements CustomPacketPayload {
		public static final Type<SoulsDone> TYPE = new Type<>(JaymosPowers.id("darktide_souls_done"));
		public static final StreamCodec<RegistryFriendlyByteBuf, SoulsDone> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.names.size());
				for (String name : p.names) {
					buf.writeUtf(name, 64);
				}
				writeInts(buf, p.orders);
				writeInts(buf, p.tempers);
				writeInts(buf, p.fusions);
				writeWaves(buf, p.waves);
				buf.writeVarInt(p.active);
			}, buf -> {
				java.util.List<String> names = new java.util.ArrayList<>();
				for (int n = Math.min(buf.readVarInt(), 64); n > 0; n--) {
					names.add(buf.readUtf(64));
				}
				return new SoulsDone(names, readInts(buf), readInts(buf), readInts(buf), readWaves(buf), buf.readVarInt());
			});

		@Override
		public Type<SoulsDone> type() {
			return TYPE;
		}
	}

	private static void writeWaves(RegistryFriendlyByteBuf buf, java.util.List<java.util.List<Integer>> waves) {
		buf.writeVarInt(waves.size());
		for (java.util.List<Integer> wave : waves) {
			writeInts(buf, wave);
		}
	}

	private static java.util.List<java.util.List<Integer>> readWaves(RegistryFriendlyByteBuf buf) {
		java.util.List<java.util.List<Integer>> waves = new java.util.ArrayList<>();
		for (int n = Math.min(buf.readVarInt(), 8); n > 0; n--) {
			waves.add(readInts(buf));
		}
		return waves;
	}

	private static void writeInts(RegistryFriendlyByteBuf buf, java.util.List<Integer> ints) {
		buf.writeVarInt(ints.size());
		for (int i : ints) {
			buf.writeVarInt(i);
		}
	}

	private static java.util.List<Integer> readInts(RegistryFriendlyByteBuf buf) {
		java.util.List<Integer> ints = new java.util.ArrayList<>();
		for (int n = Math.min(buf.readVarInt(), 64); n > 0; n--) {
			ints.add(buf.readVarInt());
		}
		return ints;
	}

	/** Client → server: pick a Tide Weapon form on the Tab wheel ({@link DarktideState#ARMS_BARE}..{@link DarktideState#ARMS_FISTS}, or {@code -1} to quick-swap). */
	public record Form(int form) implements CustomPacketPayload {
		public static final Type<Form> TYPE = new Type<>(JaymosPowers.id("darktide_form"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Form> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.form), buf -> new Form(buf.readVarInt()));

		@Override
		public Type<Form> type() {
			return TYPE;
		}
	}

	/** Client → server: Darktide strong attack (hold LMB): Dark Strike (katana), Pounce (knives), or Water Beam (fists). */
	public record Strong(boolean down) implements CustomPacketPayload {
		public static final Type<Strong> TYPE = new Type<>(JaymosPowers.id("darktide_strong"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Strong> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.down), buf -> new Strong(buf.readBoolean()));

		@Override
		public Type<Strong> type() {
			return TYPE;
		}
	}

	/** Client → server: F + LMB while guarding detonates Ink Marks on nearby foes. */
	public record Detonate() implements CustomPacketPayload {
		public static final Type<Detonate> TYPE = new Type<>(JaymosPowers.id("darktide_detonate"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Detonate> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {}, buf -> new Detonate());

		@Override
		public Type<Detonate> type() {
			return TYPE;
		}
	}

	/** Client → server: open the soul menu, as Sneak + Z does (Andy, 2026-12-12: "put the soul menu in utility too", the ] wheel). */
	public record OpenSouls() implements CustomPacketPayload {
		public static final Type<OpenSouls> TYPE = new Type<>(JaymosPowers.id("darktide_open_souls"));
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenSouls> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {}, buf -> new OpenSouls());

		@Override
		public Type<OpenSouls> type() {
			return TYPE;
		}
	}

	/** Client → server: Sprint + hold Space starts or ends Darktide Surf. */
	public record Surf(boolean on) implements CustomPacketPayload {
		public static final Type<Surf> TYPE = new Type<>(JaymosPowers.id("darktide_surf"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Surf> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.on), buf -> new Surf(buf.readBoolean()));

		@Override
		public Type<Surf> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Souls.TYPE, Souls.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SoulsDone.TYPE, SoulsDone.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Guard.TYPE, Guard.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Skill.TYPE, Skill.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(NightKey.TYPE, NightKey.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Form.TYPE, Form.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Strong.TYPE, Strong.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Detonate.TYPE, Detonate.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Surf.TYPE, Surf.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(OpenSouls.TYPE, OpenSouls.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Fx.TYPE, Fx.CODEC);
	}

	/** Sends an effect to everyone close enough to see {@code at}. */
	static void fx(ServerPlayer source, Entity at, Fx fx) {
		for (ServerPlayer viewer : source.level().players()) {
			if (viewer.distanceToSqr(at) < 64.0 * 64.0 && ServerPlayNetworking.canSend(viewer, Fx.TYPE)) {
				ServerPlayNetworking.send(viewer, fx);
			}
		}
	}
}
