package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Talk between people made readable (Andy, 2026-12-03: "chats to each other should have the overhead box colored in the
 * same matching random color, so that interactions are also readable literally. they should emote, (rubbing head,
 * gesturing while speaking casually, pointing, clap, laugh, etc."):
 * <ul>
 * <li>{@link #colour}: a talk's own colour, drawn once when it starts; every line in it goes out through
 * {@link Speech#chat} in that colour, so both (or all) sides' boxes match;</li>
 * <li>{@link #emote}: a body's arms (and head) act out what's said for {@link Emote#ticks} (the client's {@code TalkPose}
 * poses them, as {@code CastPose} poses a caster's);</li>
 * <li>{@link #later}: a line (and its emote) said a few ticks on, for an answer that should come after a beat;</li>
 * <li>{@link #sorrow}: sadness with a reason (Andy, the same day: "I used to hear sad villagers crying all the time, now
 * they are either never sad or it is much rarer. which is fine as long as it works with... reason"). Something that hurts
 * (a fight lost, a snub, a plea refused) lowers an MCA villager's mood, and one brought low enough by it weeps there and
 * then: face in the hands ({@link Emote#CRY}), MCA's own crying, tears. One who stays that low weeps now and then while
 * a player is near ({@link #WEEP_EVERY}), so a sad face is never without a cause you could have seen.</li>
 * </ul>
 */
public final class Chats {
	/** What a body does while it talks. */
	public enum Emote {
		/** Hands moving with the words, as anyone talking easily. */
		GESTURE(40),
		/** An arm out at something (or someone). */
		POINT(30),
		/** Hands clapped, a few times. */
		CLAP(30),
		/** Head back, shoulders shaking. */
		LAUGH(40),
		/** A hand rubbing the back of the head: unsure, sheepish, or put out. */
		RUB_HEAD(45),
		/** Both hands open, held out: asking for something. */
		PLEAD(50),
		/** The head shaken, a hand waved off: no. */
		SHAKE(30),
		/** Face in the hands, shoulders shaking: weeping. */
		CRY(80),
		/** A nod. */
		NOD(20),
		/** (Pondering) the head turned slowly about, as one making up their mind; the body still. */
		LOOK_AROUND(80),
		/** (Pondering) a kick at a stone or the dirt. */
		KICK(50),
		/** (Pondering) hands on hips, weight on one leg. */
		HIPS(70),
		/** (Pondering) a hand to the chin, the head tipped. */
		CHIN(60),
		/** (Pondering) arms folded, a foot tapping. */
		FOLD(75),
		/** (Pondering) patting the belt and pockets for something. */
		POCKETS(45),
		/** (Pondering) a hand shading the eyes, a look at the sky. */
		SKY(50),
		/** (Pondering) arms up in a stretch (a yawn), the shoulders rolled. */
		STRETCH(55),
		/** (Pondering) humming, the head swaying. */
		HUM(70),
		/** (Z Fighter beat sheet Y6) a hand flown to the mouth, the head drawn back: shock. */
		GASP(60),
		/** (Y6) both arms round someone in front of them, held, the head bowed on their shoulder. */
		EMBRACE(100),
		/** (Andy's pick d3) the head lifted, asking. */
		LIFT(35),
		/** (d3) the eyes dropped, the head down, on a "...". */
		LOOK_DOWN(45),
		/** (d3) breathing while they wait on you: the shoulders rising and falling, the head easing with them. */
		BREATHE(60);

		public final int ticks;

		Emote(int ticks) {
			this.ticks = ticks;
		}
	}

	/** Server → watching players: {@code entity} acts out {@code emote}. */
	public record Act(int entity, int emote) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosKingdoms.id("talk_emote"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.entity);
				buf.writeVarInt(p.emote);
			},
			buf -> new Act(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	/** Lines heard this far. */
	public static final double RANGE = 14.0;
	/** An MCA mood this low (of -15..15) weeps; one that low weeps again no sooner than this (ticks), now and then. */
	static final int WEEP_AT = -6;
	static final long WEEP_GAP = 900L;
	/** How often the low-spirited near players are looked at (ticks), how near, and the chance each look that one weeps. */
	static final int WEEP_EVERY = 100;
	static final double WEEP_NEAR = 32.0;
	static final float WEEP_CHANCE = 0.12F;

	private record Later(ServerLevel level, Entity speaker, Component words, int colour, long at, Emote emote) {
	}

	private static final List<Later> LATER = new ArrayList<>();
	/** When each last wept (game time). */
	private static final java.util.Map<java.util.UUID, Long> WEPT = new java.util.HashMap<>();

	private Chats() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Act.TYPE, Act.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Chats::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LATER.clear();
			WEPT.clear();
		});
	}

	/**
	 * A talk's colour (RGB): a bright, clear hue drawn at random (never so pale it reads as plain white words, nor so dark
	 * the box's shade goes black).
	 */
	public static int colour(RandomSource random) {
		return Mth.hsvToRgb(random.nextFloat(), 0.55F + random.nextFloat() * 0.3F, 0.85F + random.nextFloat() * 0.15F) & 0xFFFFFF;
	}

	/** {@code speaker} says {@code words} in a talk of {@code colour}, acting it out with {@code emote} (null: none). */
	public static void say(ServerLevel level, Entity speaker, Component words, int colour, @org.jspecify.annotations.Nullable Emote emote) {
		Speech.chat(level, speaker, words, colour, RANGE);
		if (emote != null) {
			emote(level, speaker, emote);
		}
	}

	/** {@code speaker} says {@code words} {@code ticks} from now, in {@code colour}, with {@code emote} (null: none). */
	public static void later(ServerLevel level, Entity speaker, Component words, int colour, int ticks, @org.jspecify.annotations.Nullable Emote emote) {
		LATER.add(new Later(level, speaker, words, colour, level.getGameTime() + Math.max(1, ticks), emote));
	}

	/** {@code who}'s arms act out {@code emote}, for everyone watching. */
	public static void emote(ServerLevel level, Entity who, Emote emote) {
		if (!(who instanceof LivingEntity)) {
			return;
		}
		Act act = new Act(who.getId(), emote.ordinal());
		for (ServerPlayer p : PlayerLookup.tracking(who)) {
			if (ServerPlayNetworking.canSend(p, Act.TYPE)) {
				ServerPlayNetworking.send(p, act);
			}
		}
	}

	/**
	 * Something hurt {@code v} ({@code depth} off its MCA mood): low enough, it weeps now. True if it did (so a line it was
	 * about to say can wait).
	 */
	static boolean sorrow(ServerLevel level, net.minecraft.world.entity.npc.villager.Villager v, int depth) {
		McaCompat.cheer(v, -Math.max(0, depth));
		if (McaCompat.mood(v) > WEEP_AT) {
			return false;
		}
		return weep(level, v);
	}

	/** {@code v} weeps: face in its hands, MCA's crying, a few tears. Not twice within {@link #WEEP_GAP}. */
	static boolean weep(ServerLevel level, LivingEntity v) {
		long now = level.getGameTime();
		Long last = WEPT.get(v.getUUID());
		if (last != null && now - last < WEEP_GAP) {
			return false;
		}
		WEPT.put(v.getUUID(), now);
		emote(level, v, Emote.CRY);
		if (v instanceof net.minecraft.world.entity.Mob m) {
			m.getNavigation().stop();
		}
		net.minecraft.sounds.SoundEvent cry = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT
			.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("mca", McaCompat.female(v) ? "villager.female.cry" : "villager.male.cry"));
		if (cry != null) {
			level.playSound(null, v.getX(), v.getY(), v.getZ(), cry, net.minecraft.sounds.SoundSource.NEUTRAL, 0.8F, 1.0F);
		}
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, v.getX(), v.getEyeY(), v.getZ(), 6, 0.15, 0.05, 0.15, 0.0);
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % WEEP_EVERY == 0) {
			lowSpirits(server);
		}
		if (LATER.isEmpty()) {
			return;
		}
		for (Iterator<Later> it = LATER.iterator(); it.hasNext();) {
			Later l = it.next();
			if (l.level.getGameTime() < l.at) {
				continue;
			}
			it.remove();
			if (l.speaker.isAlive() && !l.speaker.isRemoved()) {
				say(l.level, l.speaker, l.words, l.colour, l.emote);
			}
		}
	}

	/** The low-spirited about players weep now and then, where they stand (and not while busy with anything). */
	private static void lowSpirits(MinecraftServer server) {
		if (!McaCompat.LOADED) {
			return;
		}
		if (WEPT.size() > 2048) {
			long now = server.overworld().getGameTime();
			WEPT.values().removeIf(at -> now - at > WEEP_GAP);
		}
		for (ServerLevel level : server.getAllLevels()) {
			java.util.Set<java.util.UUID> seen = new java.util.HashSet<>();
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				for (net.minecraft.world.entity.npc.villager.Villager v : level.getEntitiesOfClass(net.minecraft.world.entity.npc.villager.Villager.class,
					player.getBoundingBox().inflate(WEEP_NEAR), x -> x.isAlive() && !x.isBaby() && !x.isSleeping())) {
					if (seen.add(v.getUUID()) && McaCompat.mood(v) <= WEEP_AT && Routines.idle(v) && level.getRandom().nextFloat() < WEEP_CHANCE) {
						weep(level, v);
					}
				}
			}
		}
	}
}
