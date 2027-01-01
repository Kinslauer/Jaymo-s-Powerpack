package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Rangers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * A Hunter's adrenaline (RPG classes, patch 1, row W4; the idea after the Witcher add-on, nothing of it copied): a gauge
 * of up to {@link #MOST} points, drawn as three small pips by the hotbar ({@code HunterWaysClient}). Not Jaymo's Powers'
 * own adrenaline (the rush that carries a badly hurt body), which is a different thing and goes on as it was.
 * <ul>
 * <li>A clean melee blow, landed while the Hunter hasn't been hit for {@link #CLEAN_TICKS}, gives a point (no more than
 * one in {@link #GAIN_EVERY}); every hit the Hunter takes from a foe costs one.</li>
 * <li>Each point is {@link #BLOW_PER_POINT} more on a blow, and {@link #SIGN_PER_POINT} more to a sign's strength.</li>
 * <li>The battle trance ({@link #TRANCE}, a tree perk on the skill bar) spends every point for a burst of
 * {@link #TRANCE_PER_POINT} a point, to blows and signs, for {@link #TRANCE_TICKS}.</li>
 * <li>Out of the fight the points ebb, one every {@link #FADE_TICKS}.</li>
 * </ul>
 */
public final class HunterAdrenaline {
	/** The most points the gauge holds. */
	public static final int MOST = 3;
	/** A blow is clean when the Hunter hasn't been hit for this long (ticks). */
	static final int CLEAN_TICKS = 60;
	/** At most one point gained in this long (ticks), so one sweep across a crowd isn't the whole gauge. */
	static final int GAIN_EVERY = 10;
	/** Each point: this share more on a blow, and on a sign's strength. */
	static final float BLOW_PER_POINT = 0.05F, SIGN_PER_POINT = 0.05F;
	/** The battle trance: this share more per point spent, for this long (ticks). */
	static final float TRANCE_PER_POINT = 0.15F;
	public static final int TRANCE_TICKS = 160;
	/** With no blow given or taken for this long (ticks), a point ebbs away. */
	static final int FADE_TICKS = 20 * 15;
	/** The battle trance's tree perk (and its spell on the bar). */
	public static final String TRANCE = "hunter_trance";
	/** The trance's colour: a hot amber. */
	static final int COLOUR = 0xF0A030;

	/** The points held (0 to {@link #MOST}), synced to their own player for the pips. Not kept. */
	public static final AttachmentType<Integer> POINTS = AttachmentRegistry.create(JaymosKingdoms.id("hunter_adrenaline"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
	/** Until when (game time) a battle trance burns, synced to their own player. Not kept. */
	public static final AttachmentType<Long> TRANCE_UNTIL = AttachmentRegistry.create(JaymosKingdoms.id("hunter_trance"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));

	/** When each Hunter was last hit, last gained a point and last fought (game time); the points a trance burns on. */
	private static final Map<UUID, Long> HURT = new HashMap<>(), GAINED = new HashMap<>(), FOUGHT = new HashMap<>();
	private static final Map<UUID, Integer> SPENT = new HashMap<>();

	private HunterAdrenaline() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(HunterAdrenaline::damaged);
		ServerTickEvents.END_SERVER_TICK.register(HunterAdrenaline::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HURT.clear();
			GAINED.clear();
			FOUGHT.clear();
			SPENT.clear();
		});
	}

	private static void forget(UUID id) {
		HURT.remove(id);
		GAINED.remove(id);
		FOUGHT.remove(id);
		SPENT.remove(id);
	}

	/** The points {@code player} holds (both sides). */
	public static int points(Player player) {
		Integer p = player.getAttached(POINTS);
		return p == null ? 0 : p;
	}

	/** Whether a battle trance burns in {@code player} now (both sides). */
	public static boolean tranced(Player player) {
		Long until = player.getAttached(TRANCE_UNTIL);
		return until != null && until > player.level().getGameTime();
	}

	private static void set(ServerPlayer player, int points) {
		points = Math.clamp(points, 0, MOST);
		if (points == 0) {
			player.removeAttached(POINTS);
		} else {
			player.setAttached(POINTS, points);
		}
	}

	private static void damaged(LivingEntity entity, DamageSource source, float base, float taken, boolean blocked) {
		if (taken <= 0.0F) {
			return;
		}
		long now = entity.level().getGameTime();
		if (entity instanceof ServerPlayer hunter && source.getEntity() instanceof LivingEntity foe && foe != hunter && Rangers.hunter(hunter)) {
			HURT.put(hunter.getUUID(), now);
			FOUGHT.put(hunter.getUUID(), now);
			if (points(hunter) > 0) {
				set(hunter, points(hunter) - 1);
			}
		}
		if (source.getEntity() instanceof ServerPlayer hunter && source.getDirectEntity() == hunter && entity != hunter && !blocked && Rangers.hunter(hunter)) {
			UUID id = hunter.getUUID();
			FOUGHT.put(id, now);
			if (now - HURT.getOrDefault(id, Long.MIN_VALUE / 2) > CLEAN_TICKS && now - GAINED.getOrDefault(id, Long.MIN_VALUE / 2) >= GAIN_EVERY
				&& points(hunter) < MOST) {
				GAINED.put(id, now);
				set(hunter, points(hunter) + 1);
				hunter.level().playSound(null, hunter.getX(), hunter.getY(), hunter.getZ(), SoundEvents.AMETHYST_BLOCK_STEP, SoundSource.PLAYERS, 0.4F,
					1.2F + 0.15F * points(hunter));
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (points(player) == 0) {
				continue;
			}
			long now = player.level().getGameTime();
			if (!Rangers.hunter(player)) {
				player.removeAttached(POINTS);
			} else if (now - FOUGHT.getOrDefault(player.getUUID(), now) >= FADE_TICKS) {
				set(player, points(player) - 1);
				FOUGHT.put(player.getUUID(), now);
			} else {
				FOUGHT.putIfAbsent(player.getUUID(), now);
			}
		}
	}

	/** {@code hunter}'s blow, with what their points and a trance add. */
	static float dealt(ServerPlayer hunter, float amount) {
		return amount * (1.0F + BLOW_PER_POINT * points(hunter) + trance(hunter));
	}

	/** The share a Hunter's adrenaline adds to a sign's strength. */
	static float signShare(Player player) {
		return SIGN_PER_POINT * points(player) + trance(player);
	}

	/** The share a burning trance adds (0 for none). */
	private static float trance(Player player) {
		return tranced(player) ? TRANCE_PER_POINT * SPENT.getOrDefault(player.getUUID(), 0) : 0.0F;
	}

	/**
	 * The battle trance (the bar's spell): every point is spent on a burst. False, and nothing spent (so the bar's wait doesn't
	 * start), when there's no point to spend or a trance already burns.
	 */
	public static boolean trance(ServerPlayer player, ServerLevel level) {
		int points = points(player);
		if (points == 0 || tranced(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hunter.no_adrenaline"));
			return false;
		}
		set(player, 0);
		SPENT.put(player.getUUID(), points);
		player.setAttached(TRANCE_UNTIL, level.getGameTime() + TRANCE_TICKS);
		Vec3 feet = player.position();
		Fx.ring(level, feet.add(0.0, 0.1, 0.0), 1.2F + 0.4F * points, COLOUR);
		level.sendParticles(Fx.mote(COLOUR, 0.8F), player.getX(), player.getY(1.0), player.getZ(), 6 * points, 0.4, 0.5, 0.4, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 0.9F, 1.3F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7F, 0.6F);
		return true;
	}
}
