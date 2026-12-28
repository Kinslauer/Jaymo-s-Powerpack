package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Emotes from the ] wheel (Andy, 2026-12-01: "] should give you a wheel, for now it can have two sides, the heritage
 * ability, and emotes, for sitting and a wave"). Sitting is the Sit key's own ({@link Sitting}); the wave is here: the
 * main hand up and side to side for {@link #WAVE_TICKS}, seen by everyone ({@link #WAVING}, drawn by the client's
 * {@code EmotePose}). The taunt (stylish combat patch 2, Andy 2026-12-02: "a taunt emote accessed through ], that works
 * the way [the game's] do. Increasing meter and drawing attention. It should play a different quip every time") is
 * {@code combat.Taunt}'s: here only its beckon, {@link #TAUNT_TICKS} long, seen by everyone ({@link #TAUNTING}).
 * <p>
 * Andy (2026-12-03): "can we get more emotes? this clap has an actual sound effect. can be used and spammed like actual
 * clapping, and maybe add a whistle, that would also have gameplay usage in attracting npcs to your location". The
 * <b>clap</b>: hands up in front and brought together with a real clap ({@link #CLAP_SOUND}, CC0 recordings, see
 * {@code sounds/emote/CREDITS.txt}); a tap of ] repeats the last pick, so mashing ] claps as fast as you like, down to
 * {@link #CLAP_GAP} ticks apart. The hands stay up {@link #CLAP_HOLD} ticks after the last clap ({@link #CLAPPED}). The
 * <b>whistle</b>: fingers to the lips and a loud call ({@link #WHISTLE_SOUND}), at most every {@link #WHISTLE_GAP} ticks
 * ({@link #WHISTLING}). Both are heard by Jaymo's Kingdoms' ears when it's there ({@code KingdomsCompat#emoteHeard}):
 * a whistle brings villagers over to you, and monsters, outlaws and guards to look; a clap turns heads. The whistle
 * also calls your horse, as the old horse whistle key did (Andy, 2026-12-03: "this should also operate for horse
 * whistles. freeing that bind").
 * <p>
 * Andy's picks the same day (each with a CC0 sound, {@code sounds/emote/CREDITS.txt}; one at a time, {@link #GESTURE}):
 * <ul>
 * <li><b>Snap</b>: a quiet snap of the fingers that calls your pets without anything else hearing much.</li>
 * <li><b>Shush</b>: a finger to the lips. Your companions crouch and keep quiet a while; a witness running for the guards
 * may be cowed into stopping (Kingdoms).</li>
 * <li><b>Cheer</b>: arms up and a shout. You and your allies near get a little Flourish meter ({@link #CHEER_METER});
 * townsfolk at a festival warm to you (Kingdoms).</li>
 * <li><b>Bow</b>: a polite bow to whoever you face. A ruler thinks better of you, once a day (Kingdoms).</li>
 * <li><b>Laugh</b>: at a downed foe it fills the meter ({@link #LAUGH_METER}); hotheads near may take it badly and pick a
 * fight (Kingdoms, which also puts it on the Hails talk wheel).</li>
 * <li><b>Bird call</b>: an owl's hoot through cupped hands. Nothing hostile minds it; your party sees where you are for a
 * few seconds (Kingdoms).</li>
 * <li><b>Stomp</b>: a stamp of the foot ({@link Stomp}): small critters scatter, and a spider, silverfish or any small bug
 * underfoot is squashed.</li>
 * </ul>
 * And three slights only Jaymo's Kingdoms' Hails talk wheel makes (its Rude gesture, Andy 2026-12-12: "can you make talk/
 * hail options that make you emote actually do the emote?"), not on the ] wheel, shown as the gestures above but heard
 * by nobody's ears ({@link #slight}): <b>Rude</b>, a thumb to the nose with the fingers waggled; <b>Spit</b>, the head
 * snapped forward and a gob at their feet; <b>Wave off</b>, the chin up and a backhand flick away.
 * <p>
 * <b>Tie hair</b> (Andy, 2026-12-12: "there should be a gesture to tie your hair up like this villager did"): both hands
 * up behind the head, the hair gathered, a tie looped round it and pulled tight, the head dipped for it. On the ] wheel,
 * shown as the gestures above with a rustle, and nothing hears it. Its slot follows the hair (Andy, 2026-12-13: "While your
 * hair is tied, the option should say untie, and vice versa"; {@link #hairTied}): <b>Untie hair</b> while it's tied, the
 * same motion run back and quicker, the tie worked loose and pulled out. With Kingdoms keeping your hair ({@code HairGrowth})
 * the gesture really does it once the tie is pulled snug or out ({@link #HAIR_AT}): a hair tie from your pack is used (a bun
 * if you sneak), and an untie gives it back. Otherwise it only remembers which way you left it ({@link #HAIR_UP}).
 */
public final class Emotes {
	/** The emotes, as sent from the wheel. */
	public static final int WAVE = 0, TAUNT = 1, CLAP = 2, WHISTLE = 3, SNAP = 4, SHUSH = 5, CHEER = 6, BOW = 7, LAUGH = 8, BIRD_CALL = 9,
		STOMP = 10;
	/** The Hails wheel's slights (Kingdoms, by {@link #perform}; not on the ] wheel): a thumb to the nose, a spit, a wave off. */
	public static final int RUDE = 11, SPIT = 12, WAVE_OFF = 13;
	/** The ] wheel's hair tie: the hands up behind the head, tying the hair back. */
	public static final int TIE_HAIR = 14;
	/** The ] wheel's hair tie taken out again, while the hair is tied ({@link #hairTied}). */
	public static final int UNTIE_HAIR = 15;
	/** The ] wheel's knock (Andy, 2026-12-27: "knocking should be enabled with a gesture"): on the door before you, where Kingdoms' {@code Knocking} hears it. */
	public static final int KNOCK = 16;
	/** The last of the gestures (snap to knock). */
	public static final int LAST = KNOCK;
	/** Snap to tie hair, by {@code kind - SNAP}: their names (sounds {@code emote.<name>} for snap to stomp, Kingdoms' {@code Hearing#emote}). */
	public static final String[] NAMES = {"snap", "shush", "cheer", "bow", "laugh", "bird_call", "stomp", "rude", "spit", "wave_off", "tie_hair", "untie_hair", "knock"};
	/** Snap to tie hair: how long each shows (ticks), and the least time between two of it (ticks). */
	public static final int[] TICKS = {12, 30, 30, 34, 32, 32, 12, 34, 20, 24, 56, 40, 20};
	static final int[] GAPS = {8, 40, 60, 40, 40, 60, 8, 20, 20, 20, 40, 40, 20};
	/** Snap to tie hair: how loud (16 blocks a unit over 1). The bow, the slights and the hair tie are only a rustle of clothes (a spit its own sound). */
	static final float[] VOLUMES = {0.6F, 0.5F, 1.6F, 0.4F, 1.1F, 1.8F, 1.0F, 0.4F, 0.6F, 0.4F, 0.35F, 0.35F, 0.3F};
	/** Flourish meter for a cheer (you and each ally within {@link #CHEER_RANGE}) and a laugh at a downed foe (within {@link #LAUGH_RANGE}), at most every {@link #METER_GAP} ticks. */
	static final int CHEER_METER = 15, LAUGH_METER = 20, METER_GAP = 200;
	static final double CHEER_RANGE = 16.0, LAUGH_RANGE = 10.0;
	/** How long a wave and a taunt's beckon last (ticks). */
	public static final int WAVE_TICKS = 40, TAUNT_TICKS = 30;
	/** Claps no closer than this (ticks); the hands stay up this long after the last one; a hand comes back out over this (ticks). */
	public static final int CLAP_GAP = 3, CLAP_HOLD = 16, CLAP_OPEN = 4;
	/** A whistle's pose (ticks), and the least time between whistles (ticks). */
	public static final int WHISTLE_TICKS = 26, WHISTLE_GAP = 30;
	/** How loud a clap and a whistle are (a volume over 1 carries further: 16 blocks a unit). */
	static final float CLAP_VOLUME = 1.0F, WHISTLE_VOLUME = 2.5F;
	static final SoundEvent CLAP_SOUND = SoundEvent.createVariableRangeEvent(JaymosPowers.id("emote.clap"));
	static final SoundEvent WHISTLE_SOUND = SoundEvent.createVariableRangeEvent(JaymosPowers.id("emote.whistle"));
	/** Snap to stomp's own sounds ({@code sounds/emote/}); the slights have none of their own. */
	private static final SoundEvent[] SOUNDS = new SoundEvent[STOMP - SNAP + 1];

	static {
		for (int i = 0; i < SOUNDS.length; i++) {
			SOUNDS[i] = SoundEvent.createVariableRangeEvent(JaymosPowers.id("emote." + NAMES[i]));
		}
	}

	/**
	 * The gesture (snap to tie hair) this player is making, packed: when it began (game time) shifted up four bits, and
	 * {@code kind - SNAP} in the low four. Synced to everyone; taken off once it's done.
	 */
	public static final AttachmentType<Long> GESTURE = AttachmentRegistry.create(JaymosPowers.id("gesture"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** When this player last clapped (game time). Synced to everyone; taken off once the hands are down. */
	public static final AttachmentType<Long> CLAPPED = AttachmentRegistry.create(JaymosPowers.id("clapped"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** When this player began whistling (game time). Synced to everyone; taken off once it's done. */
	public static final AttachmentType<Long> WHISTLING = AttachmentRegistry.create(JaymosPowers.id("whistling"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** When this player began a taunt's beckon (game time). Synced to everyone; taken off once it's done. */
	public static final AttachmentType<Long> TAUNTING = AttachmentRegistry.create(JaymosPowers.id("taunting"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** When this player began waving (game time). Synced to everyone, so all see it; taken off once the wave is done. */
	public static final AttachmentType<Long> WAVING = AttachmentRegistry.create(JaymosPowers.id("waving"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/**
	 * Whether this player left their hair tied up by the ] wheel's gesture, while Kingdoms keeps no hair for them (without it,
	 * or no MCA look): what the slot goes by then ({@link #hairTied}). Saved, and synced to that player alone.
	 */
	public static final AttachmentType<Boolean> HAIR_UP = AttachmentRegistry.create(JaymosPowers.id("hair_up"),
		builder -> builder.persistent(com.mojang.serialization.Codec.BOOL).copyOnDeath()
			.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** How far into the tie (ticks) it is pulled snug, and into the untie the tie comes out: when the hair changes. */
	static final int TIED_AT = 46, UNTIED_AT = 27;

	/** Client → server: play emote {@code kind}. */
	public record Play(int kind) implements CustomPacketPayload {
		public static final Type<Play> TYPE = new Type<>(JaymosPowers.id("emote"));
		public static final StreamCodec<ByteBuf, Play> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Play::kind, Play::new);

		@Override
		public Type<Play> type() {
			return TYPE;
		}
	}

	/** Server → client: an ally's bird call, heard from {@code (x, y, z)}: the client marks it on screen a few seconds. */
	public record BirdCalled(double x, double y, double z, String name) implements CustomPacketPayload {
		public static final Type<BirdCalled> TYPE = new Type<>(JaymosPowers.id("bird_called"));
		public static final StreamCodec<ByteBuf, BirdCalled> CODEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, BirdCalled::x,
			ByteBufCodecs.DOUBLE, BirdCalled::y, ByteBufCodecs.DOUBLE, BirdCalled::z, ByteBufCodecs.STRING_UTF8, BirdCalled::name, BirdCalled::new);

		@Override
		public Type<BirdCalled> type() {
			return TYPE;
		}
	}

	/** How far (blocks) an ally may be and still have a bird call marked for them. */
	static final double BIRD_CALL_REACH = 192.0;

	/** Who has an emote showing, and when each kind ends (game time, by {@link #WAVE} .. {@link #LAST}; 0: none). */
	private static final Map<UUID, long[]> ENDS = new HashMap<>();
	/**
	 * Who is tying or untying their hair: {@code {kind, when the hair changes (game time), the gesture as packed}}. A gesture
	 * cut short (another one, downed, dead) leaves the hair as it was.
	 */
	private static final Map<UUID, long[]> HAIR_AT = new HashMap<>();

	private Emotes() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Play.TYPE, Play.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BirdCalled.TYPE, BirdCalled.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Play.TYPE, (payload, ctx) -> play(ctx.player(), payload.kind()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_METER.clear());
		ServerTickEvents.END_SERVER_TICK.register(Emotes::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ENDS.remove(handler.player.getUUID());
			HAIR_AT.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ENDS.clear();
			HAIR_AT.clear();
		});
	}

	/**
	 * (For Jaymo's Kingdoms, by reflection: the Hails talk wheel's Wave, Laugh at and Rude gesture, and the Bow to a ruler)
	 * {@code player} makes emote {@code kind}, as from the wheel; the slights ({@link #RUDE} to {@link #WAVE_OFF}) only from here.
	 */
	public static void perform(ServerPlayer player, int kind) {
		if (kind > STOMP && kind <= WAVE_OFF) {
			slight(player, kind);
			return;
		}
		play(player, kind);
	}

	/** A slight from the Hails wheel ({@link #RUDE}, {@link #SPIT}, {@link #WAVE_OFF}): the pose and a rustle (a spit's own sound and gob); Kingdoms answers the hail itself. */
	private static void slight(ServerPlayer player, int kind) {
		if (!player.isAlive() || player.isSpectator() || com.jaymospowers.core.wounds.Downed.isDowned(player)) {
			return;
		}
		long now = player.level().getGameTime();
		if (!pose(player, kind, now)) {
			return;
		}
		int i = kind - SNAP;
		if (kind == SPIT) {
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), net.minecraft.sounds.SoundEvents.LLAMA_SPIT,
				SoundSource.PLAYERS, VOLUMES[i], 1.5F + (player.getRandom().nextFloat() - 0.5F) * 0.12F);
			if (player.level() instanceof net.minecraft.server.level.ServerLevel level) {
				// (a gob from the lips down to the ground a step and a half ahead, at the feet of whoever's in front, as the
				// taunt's spit is drawn: a short line of spit)
				net.minecraft.world.phys.Vec3 look = player.getLookAngle();
				double dx = look.x, dz = look.z, flat = Math.sqrt(dx * dx + dz * dz);
				dx = flat > 1.0E-4 ? dx / flat : 0.0;
				dz = flat > 1.0E-4 ? dz / flat : 0.0;
				double lx = player.getX() + dx * 0.3, ly = player.getEyeY() - 0.15, lz = player.getZ() + dz * 0.3;
				double hx = player.getX() + dx * 1.5, hy = player.getY() + 0.1, hz = player.getZ() + dz * 1.5;
				for (int n = 0; n < 6; n++) {
					double t = n / 5.0;
					level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPIT, lx + (hx - lx) * t, ly + (hy - ly) * t, lz + (hz - lz) * t,
						1, 0.02, 0.02, 0.02, 0.0);
				}
			}
		} else {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER.value(),
				SoundSource.PLAYERS, VOLUMES[i], 1.1F);
		}
	}

	/** Player → when a cheer or a laugh last filled their meter. */
	private static final Map<UUID, Long> LAST_METER = new HashMap<>();

	private static void play(ServerPlayer player, int kind) {
		long now = player.level().getGameTime();
		if (kind == TAUNT) {
			if (player.isAlive() && !player.isSpectator()) {
				player.setAttached(TAUNTING, now);
				end(player, TAUNT, now + TAUNT_TICKS);
			}
			return;
		}
		if (kind < WAVE || kind > STOMP && kind != TIE_HAIR && kind != UNTIE_HAIR && kind != KNOCK || !player.isAlive() || player.isSpectator() || com.jaymospowers.core.wounds.Downed.isDowned(player)) {
			return;
		}
		switch (kind) {
			case CLAP -> {
				Long last = player.getAttached(CLAPPED);
				if (last != null && now - last < CLAP_GAP && now >= last) {
					return;
				}
				player.setAttached(CLAPPED, now);
				end(player, CLAP, now + CLAP_HOLD);
				sound(player, CLAP_SOUND, CLAP_VOLUME, 1.0F);
				com.jaymospowers.compat.KingdomsCompat.emoteHeard(player, "clap");
			}
			case WHISTLE -> {
				Long last = player.getAttached(WHISTLING);
				if (last != null && now - last < WHISTLE_GAP && now >= last) {
					return;
				}
				player.setAttached(WHISTLING, now);
				end(player, WHISTLE, now + WHISTLE_TICKS);
				sound(player, WHISTLE_SOUND, WHISTLE_VOLUME, 1.0F);
				com.jaymospowers.compat.KingdomsCompat.emoteHeard(player, "whistle");
			}
			case WAVE -> {
				player.setAttached(WAVING, now);
				end(player, WAVE, now + WAVE_TICKS);
				// (a captive's wave is a silent call for help to someone passing: Kingdoms' CallForHelp)
				com.jaymospowers.compat.KingdomsCompat.emoteHeard(player, "wave");
			}
			default -> gesture(player, kind, now);
		}
	}

	/** Snap to tie hair: gesture {@code kind}'s pose, one at a time; false (nothing shown) when the same one is still too fresh. */
	private static boolean pose(ServerPlayer player, int kind, long now) {
		int i = kind - SNAP;
		Long packed = player.getAttached(GESTURE);
		if (packed != null && (packed & 15L) == i && now - (packed >> 4) < GAPS[i] && now >= packed >> 4) {
			return false;
		}
		player.setAttached(GESTURE, now << 4 | i);
		long[] ends = ENDS.computeIfAbsent(player.getUUID(), id -> new long[LAST + 1]);
		for (int k = SNAP; k <= LAST; k++) {
			// (one gesture at a time: the one before it is over)
			ends[k] = 0L;
		}
		ends[kind] = now + TICKS[i];
		return true;
	}

	/** Snap to stomp and the hair tie (and untie): the pose (one at a time), the sound, and what it does. */
	private static void gesture(ServerPlayer player, int kind, long now) {
		int i = kind - SNAP;
		if (!pose(player, kind, now)) {
			return;
		}
		if (kind == BOW || kind == TIE_HAIR || kind == UNTIE_HAIR || kind == KNOCK) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER.value(),
				SoundSource.PLAYERS, VOLUMES[i], kind == BOW ? 0.9F : kind == TIE_HAIR ? 1.3F : 1.1F);
			if (kind == TIE_HAIR || kind == UNTIE_HAIR) {
				HAIR_AT.put(player.getUUID(), new long[] {kind, now + (kind == TIE_HAIR ? TIED_AT : UNTIED_AT), now << 4 | i});
			}
		} else {
			sound(player, SOUNDS[i], VOLUMES[i], 1.0F);
		}
		switch (kind) {
			case CHEER -> {
				if (metered(player, now)) {
					for (ServerPlayer other : player.level().getEntitiesOfClass(ServerPlayer.class, player.getBoundingBox().inflate(CHEER_RANGE),
						p -> p.isAlive() && !p.isSpectator() && p.distanceToSqr(player) <= CHEER_RANGE * CHEER_RANGE && TeamTime.allied(player, p))) {
					}
				}
			}
			case LAUGH -> {
				boolean downedFoe = !player.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
					player.getBoundingBox().inflate(LAUGH_RANGE), e -> e != player && e.isAlive() && com.jaymospowers.core.wounds.Downed.isDowned(e)
						&& !(e instanceof ServerPlayer p && TeamTime.allied(player, p))).isEmpty();
				if (downedFoe && metered(player, now)) {
				}
			}
			case STOMP -> Stomp.stomp(player);
			default -> {
			}
		}
		com.jaymospowers.compat.KingdomsCompat.emoteHeard(player, NAMES[i]);
	}

	/** A cheer or a laugh may fill the meter now (not again for {@link #METER_GAP} ticks). */
	private static boolean metered(ServerPlayer player, long now) {
		Long last = LAST_METER.get(player.getUUID());
		if (last != null && now - last < METER_GAP && now >= last) {
			return false;
		}
		LAST_METER.put(player.getUUID(), now);
		return true;
	}

	/** {@code player}'s emote {@code kind} shows until {@code until} (game time). */
	private static void end(ServerPlayer player, int kind, long until) {
		ENDS.computeIfAbsent(player.getUUID(), id -> new long[LAST + 1])[kind] = until;
	}

	/** A sound from {@code player}'s head, heard by everyone near (themselves too), its pitch a little different each time. */
	private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
		float p = pitch + (player.getRandom().nextFloat() - 0.5F) * 0.12F;
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), sound, SoundSource.PLAYERS, volume, p);
	}

	/** The attachment that shows emote {@code kind}. */
	private static AttachmentType<Long> shown(int kind) {
		return switch (kind) {
			case TAUNT -> TAUNTING;
			case CLAP -> CLAPPED;
			case WHISTLE -> WHISTLING;
			case WAVE -> WAVING;
			default -> GESTURE;
		};
	}

	/**
	 * Whether {@code player}'s hair is tied, for the ] wheel's slot (Tie hair or Untie hair): as Kingdoms keeps it when it
	 * keeps their hair ({@code HairGrowth#tiedNow}, synced to them), otherwise as the gesture last left it ({@link #HAIR_UP}).
	 */
	public static boolean hairTied(Player player) {
		Boolean kept = com.jaymospowers.compat.KingdomsCompat.hairTied(player);
		return kept != null ? kept : Boolean.TRUE.equals(player.getAttached(HAIR_UP));
	}

	/** The tie pulled snug or the tie out ({@link #HAIR_AT}): Kingdoms' hair changed, or (none kept) {@link #HAIR_UP}. */
	private static void hairDone(ServerPlayer player, int kind) {
		if (kind == TIE_HAIR) {
			if (!com.jaymospowers.compat.KingdomsCompat.tieHair(player)) {
				player.setAttached(HAIR_UP, true);
			}
		} else if (com.jaymospowers.compat.KingdomsCompat.hairTied(player) != null) {
			com.jaymospowers.compat.KingdomsCompat.untieHair(player);
		} else {
			player.removeAttached(HAIR_UP);
		}
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, long[]>> it = HAIR_AT.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, long[]> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			long[] h = e.getValue();
			if (player == null || !Long.valueOf(h[2]).equals(player.getAttached(GESTURE)) || !player.isAlive()
				|| com.jaymospowers.core.wounds.Downed.isDowned(player)) {
				it.remove();
			} else if (player.level().getGameTime() >= h[1]) {
				it.remove();
				hairDone(player, (int)h[0]);
			}
		}
		for (Iterator<Map.Entry<UUID, long[]>> it = ENDS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, long[]> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null) {
				it.remove();
				continue;
			}
			long now = player.level().getGameTime();
			long[] ends = e.getValue();
			boolean any = false;
			for (int kind = 0; kind < ends.length; kind++) {
				if (ends[kind] == 0L) {
					continue;
				}
				if (now >= ends[kind] || !player.isAlive()) {
					player.removeAttached(shown(kind));
					ends[kind] = 0L;
				} else {
					any = true;
				}
			}
			if (!any) {
				it.remove();
			}
		}
	}

	/** How far into a taunt's beckon {@code player} is (ticks), or -1 when they aren't taunting. */
	public static float taunting(Player player, float partialTicks) {
		Long since = player.getAttached(TAUNTING);
		if (since == null) {
			return -1.0F;
		}
		float t = player.level().getGameTime() - since + partialTicks;
		return t >= 0.0F && t < TAUNT_TICKS ? t : -1.0F;
	}

	/** Which of snap to tie hair {@code player} is making, or -1. */
	public static int gesture(Player player) {
		Long packed = player.getAttached(GESTURE);
		return packed == null ? -1 : SNAP + (int)(packed & 15L);
	}

	/** How far into their gesture (snap to tie hair) {@code player} is (ticks), or -1 when they aren't making one. */
	public static float gestureTime(Player player, float partialTicks) {
		Long packed = player.getAttached(GESTURE);
		if (packed == null) {
			return -1.0F;
		}
		int i = (int)(packed & 15L);
		float t = player.level().getGameTime() - (packed >> 4) + partialTicks;
		return i < TICKS.length && t >= 0.0F && t < TICKS[i] ? t : -1.0F;
	}

	/** How long since {@code player}'s last clap (ticks), or -1 when their hands aren't up to clap. */
	public static float clapping(Player player, float partialTicks) {
		Long since = player.getAttached(CLAPPED);
		if (since == null) {
			return -1.0F;
		}
		float t = player.level().getGameTime() - since + partialTicks;
		return t >= 0.0F && t < CLAP_HOLD ? t : -1.0F;
	}

	/** How far into a whistle {@code player} is (ticks), or -1 when they aren't whistling. */
	public static float whistling(Player player, float partialTicks) {
		Long since = player.getAttached(WHISTLING);
		if (since == null) {
			return -1.0F;
		}
		float t = player.level().getGameTime() - since + partialTicks;
		return t >= 0.0F && t < WHISTLE_TICKS ? t : -1.0F;
	}

	/** How far into their wave {@code player} is (ticks), or -1 when they aren't waving. */
	public static float waving(Player player, float partialTicks) {
		Long since = player.getAttached(WAVING);
		if (since == null) {
			return -1.0F;
		}
		float t = player.level().getGameTime() - since + partialTicks;
		return t >= 0.0F && t < WAVE_TICKS ? t : -1.0F;
	}
}
