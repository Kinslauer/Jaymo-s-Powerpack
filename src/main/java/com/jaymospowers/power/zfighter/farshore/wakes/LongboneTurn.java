package com.jaymospowers.power.zfighter.farshore.wakes;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Longbone turns over (docs/Longbone-Wakes-Plan.md, step 6). With the bit out it wants to, and won't while anybody's standing on it. Once
 * they've all gone, whoever is out in the dark near by hears its heart behind them; and when one of them looks back, it goes: its ribs come up
 * off it, the whole world rolls onto its other side, and an eye as wide as a country opens, looks at them, and goes back to sleep. Nothing on
 * its ground is changed but which way its sun is. What's seen of it is all worked out from when it began, by whoever's looking ({@link #seen}).
 */
public final class LongboneTurn {
	/**
	 * How many times it has turned over, where on it the eye is (unit, in its own body's directions), and when the last time began (the game's
	 * time).
	 */
	public record State(int turns, Vec3 eye, long start) implements CustomPacketPayload {
		public static final State NEVER = new State(0, Vec3.ZERO, 0L);
		public static final Type<State> TYPE = new Type<>(JaymosPowers.id("longbone_turn"));
		static final Codec<State> SAVED = RecordCodecBuilder.create(i -> i.group(Codec.INT.fieldOf("turns").forGetter(State::turns), Vec3.CODEC.fieldOf("eye").forGetter(State::eye),
			Codec.LONG.fieldOf("start").forGetter(State::start)).apply(i, State::new));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = CustomPacketPayload.codec((s, buf) -> {
			buf.writeVarInt(s.turns);
			buf.writeDouble(s.eye.x);
			buf.writeDouble(s.eye.y);
			buf.writeDouble(s.eye.z);
			buf.writeLong(s.start);
		}, buf -> new State(buf.readVarInt(), new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readLong()));

		@Override
		public Type<State> type() {
			return TYPE;
		}

		/** How long ago it began to turn, at {@code time} (ticks); past {@link #OVER} when it has never, or is done. */
		public double age(double time) {
			return this.turns == 0 ? OVER : Mth.clamp(time - this.start, 0.0, OVER);
		}

		/** How far over it is (radians): half a turn for each time. */
		public double roll(double time) {
			return this.turns == 0 ? 0.0 : Math.PI * (this.turns - 1 + ease((this.age(time) - ROLLS) / (ROLLED - ROLLS)));
		}

		/** How far its ribs stand up off it (0 to 1). */
		public double ribs(double time) {
			double age = this.age(time);
			return ease((age - STIRS) / (ROLLS + 40 - STIRS)) * (1.0 - ease((age - ROLLED + 30) / (OPENS - ROLLED + 30)));
		}

		/** How wide the eye is open (0 to 1); it blinks once, slowly. */
		public double open(double time) {
			double age = this.age(time);
			return ease((age - OPENS) / 45.0) * (1.0 - ease((age - SHUTS) / 50.0)) * (1.0 - 0.95 * Math.max(0.0, 1.0 - Math.abs(age - BLINKS) / 9.0));
		}

		/** How much bigger than itself it is, breathing in before it goes and out after. */
		public double breath(double time) {
			double age = this.age(time);
			return 1.0 + 0.035 * (ease((age - 10) / (ROLLS - 10)) * (1.0 - ease((age - ROLLED) / 60.0)));
		}
	}

	/** On its own clock (ticks): its ribs come up; it goes over; it's over; the eye opens, blinks and shuts; and it's done. */
	public static final int STIRS = 40, ROLLS = 95, ROLLED = 405, OPENS = 460, BLINKS = 570, SHUTS = 650, OVER = 730;
	/** How far it turns in a tick by itself, as the rest of the Far Shore's worlds do (radians): once in about a day and a half. */
	public static final double SPINS = Math.PI * 2.0 / 36000.0;
	/** Who sees it: those this far off its face (blocks). Nearer, there's too much of it to see it turn. */
	static final double NEAREST = 220.0, FARTHEST = 1900.0;
	/** Looking back at it is looking this near the middle of it (degrees), for this many looks one after another; how often that's asked, its heart beats for them, and they're told (ticks). */
	private static final double LOOKING = 35.0;
	private static final int LOOKS = 2, ASKS = 10, BEATS = 60, TELLS = 240;
	/** (an operator's) How far off its face you're put. */
	private static final double SHOWN = 420.0;

	/** On the Overworld. */
	public static final AttachmentType<State> TURN = AttachmentRegistry.create(JaymosPowers.id("longbone_turn"), b -> b.persistent(State.SAVED));

	/** The client's, as last told. */
	private static volatile State seen = State.NEVER;
	/** Whether it's been asked to do it again; how long it has been waiting for somebody to look, and how many looks they've had. */
	private static boolean again;
	private static int waited, looked;
	/** (game tests) What stands for deep space on a server that has none. */
	static @Nullable ServerLevel dark;

	private LongboneTurn() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> tell(handler.player, state(server)));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			again = false;
			dark = null;
			waited = looked = 0;
		});
	}

	static double ease(double t) {
		double u = Math.clamp(t, 0.0, 1.0);
		return u * u * u * (u * (6.0 * u - 15.0) + 10.0);
	}

	// ---------------------------------------------------------------- which way it lies

	/** The way {@code out} of its middle in deep space, as a way out of its own body (its back up, head to tail along z), at {@code time}. */
	public static Vec3 body(Vec3 out, double time, double roll) {
		double turn = turn(time), c = Math.cos(turn), s = Math.sin(turn), x = out.x * c - out.z * s, z = out.x * s + out.z * c, cr = Math.cos(roll), sr = Math.sin(roll);
		return new Vec3(x * cr + out.y * sr, out.y * cr - x * sr, z);
	}

	/** And back: a way out of its own body, as it points in deep space. */
	public static Vec3 space(Vec3 own, double time, double roll) {
		double turn = turn(time), c = Math.cos(turn), s = Math.sin(turn), cr = Math.cos(roll), sr = Math.sin(roll), x = own.x * cr - own.y * sr;
		return new Vec3(x * c + own.z * s, own.x * sr + own.y * cr, own.z * c - x * s);
	}

	private static double turn(double time) {
		return time * SPINS + ShoreWorld.LONGBONE.ordinal();
	}

	/** (Client) As last told. */
	public static State seen() {
		return seen;
	}

	public static void seen(State now) {
		seen = now;
	}

	// ---------------------------------------------------------------- when

	static State state(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(TURN, State.NEVER);
	}

	/** Whether it has turned over (or is). */
	static boolean turned(MinecraftServer server) {
		return state(server).turns > 0;
	}

	/** It'll do it once more, the next time it can. */
	static void again() {
		again = true;
	}

	static boolean waitsAgain() {
		return again;
	}

	static void forget(MinecraftServer server) {
		again = false;
		set(server, State.NEVER);
	}

	private static void set(MinecraftServer server, State state) {
		if (state.turns == 0) {
			server.overworld().removeAttached(TURN);
		} else {
			server.overworld().setAttached(TURN, state);
		}
		server.getPlayerList().getPlayers().forEach(player -> tell(player, state));
	}

	private static void tell(ServerPlayer player, State state) {
		if (ServerPlayNetworking.canSend(player, State.TYPE)) {
			ServerPlayNetworking.send(player, state);
		}
	}

	private static List<ServerPlayer> watching(MinecraftServer server, double nearest) {
		ServerLevel space = dark != null ? dark : server.getLevel(SpaceFlight.DEEP_SPACE);
		Vec3 middle = ShoreWorld.LONGBONE.centre();
		return space == null ? List.of() : space.players().stream().filter(p -> {
			double off = p.position().distanceTo(middle) - ShoreWorld.LONGBONE.radius();
			return p.isAlive() && !p.isSpectator() && off >= nearest && off <= FARTHEST;
		}).toList();
	}

	static void tick(MinecraftServer server) {
		State state = state(server);
		long now = server.overworld().getGameTime();
		if (state.turns > 0 && now - state.start >= 0 && now - state.start <= OVER) {
			goes(server, (int) (now - state.start));
			return;
		}
		if (now % ASKS != 0) {
			return;
		}
		ServerLevel ground = server.getLevel(ShoreWorld.LONGBONE.level());
		if (!again && (state.turns > 0 || !LongboneSplinter.out(server)) || LostWorlds.is(server, ShoreWorld.LONGBONE.dest())
			|| ground != null && ground.players().stream().anyMatch(p -> !p.isSpectator())) {
			waited = looked = 0;
			return;
		}
		List<ServerPlayer> watching = watching(server, NEAREST);
		if (watching.isEmpty()) {
			waited = looked = 0;
			return;
		}
		if (waited % BEATS == 0) {
			sounds(watching, SoundEvents.WARDEN_HEARTBEAT, 1.0F, 0.5F);
		}
		if (waited % TELLS == ASKS) {
			says(watching, LongboneCrew.Who.TATTER, "look");
		}
		waited += ASKS;
		ServerPlayer looks = watching.stream().filter(LongboneTurn::looks).findFirst().orElse(null);
		looked = looks == null ? 0 : looked + 1;
		if (looked >= LOOKS) {
			begins(server, looks.getEyePosition());
		}
	}

	/** Whether {@code player} is looking at it. */
	static boolean looks(ServerPlayer player) {
		Vec3 to = ShoreWorld.LONGBONE.centre().subtract(player.getEyePosition()).normalize();
		return player.getLookAngle().dot(to) > Math.cos(Math.toRadians(LOOKING));
	}

	/** It turns over now; the eye will be on the side toward {@code watcher} when it's done. */
	static void begins(MinecraftServer server, Vec3 watcher) {
		again = false;
		waited = looked = 0;
		int turns = state(server).turns + 1;
		long now = server.overworld().getGameTime();
		Vec3 out = watcher.subtract(ShoreWorld.LONGBONE.centre()).normalize();
		set(server, new State(turns, body(out, now + (OPENS + SHUTS) / 2.0, Math.PI * turns), now));
	}

	/** (an operator's) {@code player} is put out in the dark to see it, and it turns, whoever's standing on it. */
	public static boolean shows(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null) {
			return false;
		}
		Vec3 out = new Vec3(-0.8, 0.25, 0.55).normalize(), at = ShoreWorld.LONGBONE.centre().add(out.scale(ShoreWorld.LONGBONE.radius() + SHOWN));
		player.stopRiding();
		player.teleportTo(space, at.x, at.y, at.z, java.util.Set.of(), (float) Math.toDegrees(Math.atan2(out.x, -out.z)), (float) Math.toDegrees(Math.asin(out.y)), true);
		player.setDeltaMovement(Vec3.ZERO);
		begins(server, player.getEyePosition());
		return true;
	}

	// ---------------------------------------------------------------- what's heard and felt of it

	private static void goes(MinecraftServer server, int age) {
		boolean rolling = age > ROLLS && age < ROLLED;
		if (age != 1 && age != STIRS && age != ROLLS && age != ROLLED && age != OPENS && age != SHUTS && age != OVER - 40 && !(rolling && age % 25 == 0) && !SAID.contains(age)) {
			return;
		}
		// (whoever's come nearer since still hears it)
		List<ServerPlayer> watching = watching(server, 0.0);
		if (age == 1) {
			sounds(watching, SoundEvents.WARDEN_HEARTBEAT, 1.0F, 0.42F);
			if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
				SoundEvent music = SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("jaymoskingdoms", "scene_music.longbone_wakes"));
				watching.forEach(p -> p.connection.send(new ClientboundSoundEntityPacket(Holder.direct(music), SoundSource.MUSIC, p, 1.0F, 1.0F, 0L)));
			}
		} else if (age == STIRS) {
			sounds(watching, LongboneSounds.BREATH, 1.0F, 0.5F);
			sounds(watching, LongboneSounds.CREAK, 1.0F, 0.5F);
		} else if (age == ROLLS) {
			sounds(watching, LongboneSounds.CLICK, 1.0F, 0.6F);
			sounds(watching, LongboneSounds.RUBBLE, 1.0F, 0.5F);
			watching.forEach(p -> Shakes.send(p, 1.2F));
		} else if (age == ROLLED) {
			sounds(watching, LongboneSounds.THUMP, 1.0F, 0.5F);
			watching.forEach(p -> Shakes.send(p, 1.6F));
		} else if (age == OPENS) {
			sounds(watching, LongboneSounds.WAKE, 1.0F, 0.6F);
			// (each time: it really does turn over again)
			LongboneBook.marks(server, watching, LongboneBook.Deed.SAW);
		} else if (age == SHUTS) {
			sounds(watching, LongboneSounds.BREATH, 1.0F, 0.42F);
		} else if (age == OVER - 40) {
			sounds(watching, SoundEvents.WARDEN_HEARTBEAT, 1.0F, 0.42F);
		} else if (rolling && age % 25 == 0) {
			sounds(watching, age % 50 == 0 ? LongboneSounds.CREAK : LongboneSounds.RUBBLE, 0.8F, 0.5F);
			watching.forEach(p -> Shakes.send(p, 0.3F));
		}
		switch (SAID.indexOf(age)) {
			case 0 -> says(watching, LongboneCrew.Who.WENDLE, "goes");
			case 1 -> says(watching, LongboneCrew.Who.KERREC, "all");
			case 2 -> says(watching, LongboneCrew.Who.LATHE, "sees");
			case 3 -> says(watching, LongboneCrew.Who.TATTER, "sleeps");
			default -> {
			}
		}
	}

	/** When each of the four says their line. */
	private static final List<Integer> SAID = List.of(ROLLS + 38, ROLLS + 187, OPENS + 63, SHUTS + 57);

	static List<String> lines() {
		return List.of("tatter.look", "wendle.goes", "kerrec.all", "lathe.sees", "tatter.sleeps");
	}

	private static void says(List<ServerPlayer> to, LongboneCrew.Who who, String what) {
		Component line = Component.translatable("chat.type.text", Component.literal(who.name), Component.translatable(LongboneTalk.KEY + "turn." + who.key() + "." + what));
		to.forEach(player -> player.sendSystemMessage(line));
	}

	/** Heard by each of them as if it were all round them: it's too big to be anywhere. */
	private static void sounds(List<ServerPlayer> to, SoundEvent sound, float loud, float pitch) {
		to.forEach(p -> p.connection.send(new ClientboundSoundEntityPacket(Holder.direct(sound), SoundSource.AMBIENT, p, loud, pitch, p.getRandom().nextLong())));
	}
}
