package com.jaymospowers.power.nanite.seed;

import io.netty.buffer.ByteBuf;
import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** What the world and a player's game tell each other about seeded blocks and water. */
public final class SeedPayloads {
	private SeedPayloads() {
	}

	private static Identifier id(final String path) {
		return Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, path);
	}

	/** Flags for each seeded spot sent to a player's game. */
	public static final byte MINE = 1;
	public static final byte WATER = 2;
	public static final byte OPEN = 4;

	/** The seeded spots around a player (all of them in reach, theirs marked), sent again when anything changes or they move on. */
	public record Near(long[] positions, byte[] flags) implements CustomPacketPayload {
		public static final Type<Near> TYPE = new Type<>(id("seeds_near"));
		public static final StreamCodec<FriendlyByteBuf, Near> CODEC = StreamCodec.of((buf, near) -> {
			buf.writeVarInt(near.positions.length);
			for (int i = 0; i < near.positions.length; i++) {
				buf.writeLong(near.positions[i]);
				buf.writeByte(near.flags[i]);
			}
		}, buf -> {
			final int count = Math.min(buf.readVarInt(), 1 << 16);
			final long[] positions = new long[count];
			final byte[] flags = new byte[count];
			for (int i = 0; i < count; i++) {
				positions[i] = buf.readLong();
				flags[i] = buf.readByte();
			}
			return new Near(positions, flags);
		});

		@Override
		public Type<Near> type() {
			return TYPE;
		}
	}

	/** Lift what's here (and how much water), set down or pour what you carry, throw it, send it back, nearer, farther. */
	public record Act(int action, BlockPos pos, int amount) implements CustomPacketPayload {
		public static final int LIFT = 0;
		public static final int PLACE = 1;
		public static final int THROW = 2;
		public static final int BACK = 3;
		public static final int NEARER = 4;
		public static final int FARTHER = 5;
		public static final Type<Act> TYPE = new Type<>(id("seed_act"));
		public static final StreamCodec<ByteBuf, Act> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Act::action,
			BlockPos.STREAM_CODEC, Act::pos,
			ByteBufCodecs.VAR_INT, Act::amount,
			Act::new
		);

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	/** Something to see at a seeded spot: nanites going in, a block opening or closing for its owner, a splash. */
	public record Effect(int kind, BlockPos pos, int state) implements CustomPacketPayload {
		public static final int SEEDED = 0;
		public static final int OPENED = 1;
		public static final int CLOSED = 2;
		public static final int SPLASH = 3;
		/** Water poured into a spot (falling in). */
		public static final int POURED = 4;
		/** A Nanite Magnet pulled them out ({@code state}: the player's entity id, the nanites stream into their hand). */
		public static final int PULLED = 5;
		/** A can of Nanite Foam bursting (here; state: how many blocks of foam it made). */
		public static final int FOAMED = 6;
		/** Medical Nanites taking effect (state: the entity id of whoever swallowed them). */
		public static final int HEALED = 7;
		/** Seed Nanites going into a Nanite Digger (state: the entity id of who put them in). */
		public static final int DIG_LOADED = 8;
		/** A Nanite Digger starting (state: the way it faces, Direction.get3DDataValue). */
		public static final int DIG_STARTED = 9;
		/** The digger's wave reaching a block: it turns into nanites (state: the block it was). */
		public static final int DIG_INFECTED = 10;
		/** A block of digging nanites dissolving into the air (state: the block it was). */
		public static final int DIG_DISSOLVED = 11;
		/** A creature tagged by a tracker (state: its entity id). */
		public static final int TRACKED = 12;
		/** A block taking a Nanite Brush's color (state: the dye's color, RGB). */
		public static final int PAINTED = 13;
		/** A recall vial's hub going into a block: nanites streaming out of the player into it (state: the player's entity id). */
		public static final int HUB_SET = 14;
		/** Someone coming apart into nanites as a recall takes them (state: how tall they are, hundredths). */
		public static final int RECALL_OUT = 15;
		/** ...and coming back together where it took them. */
		public static final int RECALL_IN = 16;
		/** A secret hatch parting open like a curtain (state: the hatch's block, shut), and flowing shut. */
		public static final int CURTAIN_OPEN = 17;
		public static final int CURTAIN_SHUT = 18;
		/** An echo stepping out of the air as pouring cubes that fuse into it (state: its entity id). */
		public static final int ECHO_POUR = 19;
		/** A Naniteball bursting where it hit (here; state: 1 if it was in water). */
		public static final int NANITEBALL_HIT = 20;
		/** A Naniteball's nanites crawling over a creature, eating at it (state: its entity id). */
		public static final int NANITEBALL_COATED = 21;
		/** ...or over a block, eating it away (state: how far they've got, percent). */
		public static final int NANITEBALL_EATING = 22;
		/** ...spreading out through the water from where it hit (here; state: how far, tenths of a block). */
		public static final int NANITEBALL_SPREAD = 23;
		/** ...burning off in lava, all at once (here; state: the entity id they were on, or -1 for a ball in lava). */
		public static final int NANITEBALL_FIZZ = 24;
		/** ...or catching fire on a creature: they burn off over about a second (state: its entity id). */
		public static final int NANITEBALL_BURN = 25;
		/** A nanite zombie digging into the ground or out of it: its nanites churning there (state: its entity id). */
		public static final int NANITE_DIG = 26;
		public static final Type<Effect> TYPE = new Type<>(id("seed_effect"));
		public static final StreamCodec<ByteBuf, Effect> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Effect::kind,
			BlockPos.STREAM_CODEC, Effect::pos,
			ByteBufCodecs.VAR_INT, Effect::state,
			Effect::new
		);

		@Override
		public Type<Effect> type() {
			return TYPE;
		}
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Near.TYPE, Near.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Effect.TYPE, Effect.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
	}
}
