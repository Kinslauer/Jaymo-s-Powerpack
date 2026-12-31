package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.web.reef.ReefLand;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The end of the {@link ReefKing} (Andy's picks, 2026-12-29). Once his cage has been opened, beaten he can't stand for {@link #KNEELS},
 * and whoever lays a hand on him has him: carried, by wing, power or ship, through the shell and into our own sun, or into the star he
 * swallowed at the bottom of the Reef. Either finishes him for good, and whoever did it takes his place ({@link ReefCrown}). He pulls
 * himself loose after {@link #HELD}, or as soon as whoever has him goes down; then, or if nobody takes hold of him, he's back on his
 * throne in his time.
 */
public final class KingSeized {
	// ---- tuning ----
	/** How long he can't stand, and how long anybody can hold him (ticks: three minutes, and twelve). */
	static final int KNEELS = 3600, HELD = 14_400;
	/** This near the middle of our sun, or of the Reef's star, and he's in it (blocks). */
	private static final double SUN = SpaceFlight.SUN_RADIUS + 60.0, STAR = 34.0;
	/** How often he wrenches at whoever has him (ticks), and how hard. */
	private static final int WRENCHES = 300;
	private static final float WRENCH = 2.0F;
	private static final double NEAR = 48.0;
	private static final int BLACK = 0x16121C, GOLD = 0xFFD070;

	/** On his body: he can't stand, until then (the game's time). */
	static final AttachmentType<Long> KNEELING = AttachmentRegistry.create(JaymosPowers.id("reef_king_kneels"), b -> b.persistent(Codec.LONG));
	/** On a player: they have him, until then. */
	static final AttachmentType<Long> SEIZED = AttachmentRegistry.create(JaymosPowers.id("reef_king_seized"), b -> b.persistent(Codec.LONG));

	private static final Set<Mob> DOWN = Collections.newSetFromMap(new WeakHashMap<>());
	private static final Map<UUID, ServerBossEvent> BARS = new HashMap<>();
	/** Whoever has him was under the shell when last looked at. */
	private static final Map<UUID, Boolean> UNDER = new HashMap<>();

	private KingSeized() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && mob.hasAttached(KNEELING)) {
				DOWN.add(mob);
			}
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!entity.hasAttached(KNEELING) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer by && entity instanceof Mob king && level instanceof ServerLevel server) {
				seize(server, king, by);
			}
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (Mob king : new ArrayList<>(DOWN)) {
				if (king.isRemoved() || !(king.level() instanceof ServerLevel level)) {
					DOWN.remove(king);
				} else {
					kneels(level, king);
				}
			}
			if (server.getTickCount() % 5 == 0) {
				for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
					if (player.hasAttached(SEIZED)) {
						carries(server, player);
					} else if (BARS.containsKey(player.getUUID())) {
						unbar(player);
					}
				}
			}
		});
		Downed.WENT_DOWN_LISTENERS.add((player, source) -> loose(player));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DOWN.clear();
			BARS.clear();
			UNDER.clear();
		});
	}

	/** Whether being beaten there leaves him on his knees: only once the cage has been opened, on the Reef or under the shell. */
	static boolean can(ServerLevel level) {
		MinecraftServer server = level.getServer();
		return !BlackShell.finished(server) && (ReefWorld.is(level) ? BlackShell.opened(server) : level == server.overworld() && BlackShell.here(server));
	}

	/** Beaten, and he can't stand. */
	static void kneel(ServerLevel level, Mob king) {
		king.setAttached(ReefKing.WINGED, false);
		if (Downed.isDowned(king)) {
			Downed.undo(level, king);
		}
		king.setAttached(KNEELING, level.getGameTime() + KNEELS);
		king.setHealth(Math.max(1.0F, king.getHealth()));
		king.setNoAi(true);
		king.setTarget(null);
		king.setPermanentlyInvulnerable(true);
		king.setPersistenceRequired();
		king.clearFire();
		king.setDeltaMovement(Vec3.ZERO);
		king.setXRot(50.0F);
		DOWN.add(king);
	}

	private static void kneels(ServerLevel level, Mob king) {
		long left = king.getAttachedOrElse(KNEELING, 0L) - level.getGameTime();
		if (left <= 0L) {
			// (nobody took hold of him: he sinks away)
			DOWN.remove(king);
			MagicFx.pool(level, king.position().add(0.0, 0.05, 0.0), 4.0F, BLACK, 60);
			level.playSound(null, king.getX(), king.getY(), king.getZ(), SoundEvents.WARDEN_DIG, SoundSource.HOSTILE, 2.0F, 0.6F);
			king.discard();
			BlackShell.beaten(level);
			return;
		}
		if (king.tickCount % 10 == 0) {
			level.sendParticles(MagicFx.wisp(BLACK, 1.6F), king.getX(), king.getY() + 0.6, king.getZ(), 8, 0.9, 0.3, 0.9, 0.02);
		}
		if (king.tickCount % 40 == 0) {
			for (ServerPlayer player : level.players()) {
				if (player.isAlive() && !player.isSpectator() && player.distanceTo(king) < 9.0) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.kneels").withStyle(ChatFormatting.GOLD));
				}
			}
		}
	}

	/** {@code by} takes hold of him. */
	static boolean seize(ServerLevel level, Mob king, ServerPlayer by) {
		if (!king.hasAttached(KNEELING) || king.isRemoved() || Downed.isDowned(by) || !by.isAlive()) {
			return false;
		}
		DOWN.remove(king);
		Vec3 from = king.position().add(0.0, 1.5, 0.0), to = by.position().add(0.0, 1.0, 0.0);
		for (int i = 0; i < 6; i++) {
			MagicFx.stroke(level, from, to, new Vec3(level.getRandom().nextDouble() - 0.5, 0.8, level.getRandom().nextDouble() - 0.5).scale(3.0), 0.3F, BLACK, 14);
		}
		king.discard();
		by.setAttached(SEIZED, level.getGameTime() + HELD);
		level.playSound(null, by.getX(), by.getY(), by.getZ(), SoundEvents.WARDEN_HURT, SoundSource.HOSTILE, 2.5F, 0.5F);
		com.jaymospowers.core.Shakes.around(level, by.position(), 24.0, 1.0F);
		by.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.seized").withStyle(ChatFormatting.GOLD));
		return true;
	}

	public static boolean has(ServerPlayer player) {
		return player.hasAttached(SEIZED);
	}

	/** Every few ticks, for whoever has him. */
	private static void carries(MinecraftServer server, ServerPlayer player) {
		ServerLevel level = player.level();
		long left = player.getAttachedOrElse(SEIZED, 0L) - level.getGameTime();
		if (left <= 0L || !player.isAlive() || Downed.isDowned(player) || player.isSpectator()) {
			loose(player);
			return;
		}
		Vec3 at = player.position();
		Vec3 star = burning(level, at);
		if (star != null) {
			finish(server, player, star);
			return;
		}
		ServerBossEvent bar = BARS.computeIfAbsent(player.getUUID(), id -> new ServerBossEvent(id, Component.translatable("boss.jaymospowers.reef_king.held"), BossEvent.BossBarColor.RED,
			BossEvent.BossBarOverlay.PROGRESS));
		bar.setProgress(Mth.clamp(left / (float) HELD, 0.0F, 1.0F));
		if (!bar.getPlayers().contains(player)) {
			bar.addPlayer(player);
		}
		through(server, player);
		double turn = player.tickCount * 0.35;
		for (int i = 0; i < 3; i++) {
			double a = turn + i * Math.PI * 2.0 / 3.0;
			level.sendParticles(MagicFx.wisp(i == 0 ? 0xD91622 : BLACK, 1.3F), at.x + Math.cos(a) * 0.9, at.y + 0.5 + i * 0.5, at.z + Math.sin(a) * 0.9, 2, 0.1, 0.1, 0.1, 0.01);
		}
		if (left % WRENCHES < 5) {
			player.hurtServer(level, level.damageSources().magic(), WRENCH);
			com.jaymospowers.core.Shakes.send(player, 0.7F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_ANGRY, SoundSource.HOSTILE, 1.4F, 0.6F);
			MagicFx.ring(level, at.add(0.0, 1.0, 0.0), 2.6F, BLACK);
		}
	}

	/** The middle of the star he'd burn in at {@code at}, or null: our own sun, or the one in the Reef's belly. */
	static @Nullable Vec3 burning(Level level, Vec3 at) {
		if (ReefWorld.is(level)) {
			return at.distanceTo(ReefLand.STAR) < STAR ? ReefLand.STAR : null;
		}
		return level.dimension() == SpaceFlight.DEEP_SPACE && !FarShore.over(at) && !Hollow.over(at) && at.distanceTo(SpaceFlight.SUN) < SUN ? SpaceFlight.SUN : null;
	}

	/** Out through the shell with him: it tears where they went, and lets the day in. */
	private static void through(MinecraftServer server, ServerPlayer player) {
		boolean under = player.level().dimension() == Level.OVERWORLD && Stacked.in(player, Level.OVERWORLD);
		boolean was = UNDER.getOrDefault(player.getUUID(), false);
		UNDER.put(player.getUUID(), under);
		if (!was || under || !BlackShell.here(server)) {
			return;
		}
		BlackShell.torn(server);
		ServerLevel level = player.level();
		Vec3 at = player.position();
		MagicFx.blast(level, at, 12.0F, BLACK);
		MagicFx.shardBurst(level, at, 24, 14.0F, 1.6F, BLACK, 50);
		MagicFx.ring(level, at, 18.0F, GOLD);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 4.0F, 0.6F);
		com.jaymospowers.core.Shakes.around(level, at, 60.0, 1.6F);
	}

	/** He's out of {@code player}'s hands and away. */
	static void loose(ServerPlayer player) {
		if (player.removeAttached(SEIZED) == null) {
			return;
		}
		unbar(player);
		ServerLevel level = player.level();
		Vec3 at = player.position();
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 5.0F, BLACK);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 3.0F, 0.6F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.loose").withStyle(ChatFormatting.DARK_RED));
		BlackShell.away(level.getServer());
	}

	private static void unbar(ServerPlayer player) {
		ServerBossEvent bar = BARS.remove(player.getUUID());
		if (bar != null) {
			bar.removeAllPlayers();
		}
		UNDER.remove(player.getUUID());
	}

	/** Into the star with him: that's the last of him, and {@code by} has his place. */
	static void finish(MinecraftServer server, ServerPlayer by, Vec3 star) {
		by.removeAttached(SEIZED);
		unbar(by);
		ServerLevel level = by.level();
		Vec3 at = by.position(), way = star.subtract(at);
		way = way.lengthSqr() < 1.0E-3 ? new Vec3(0.0, -1.0, 0.0) : way.normalize();
		Vec3 in = at.add(way.scale(26.0));
		MagicFx.stroke(level, at, in, new Vec3(0.0, 3.0, 0.0), 1.2F, BLACK, 30);
		MagicFx.blast(level, in, 24.0F, GOLD);
		MagicFx.ring(level, in, 40.0F, 0xFFF0C8);
		MagicFx.shardBurst(level, in, 40, 26.0F, 1.6F, BLACK, 70);
		com.jaymospowers.core.Shakes.around(level, at, 200.0, 2.0F);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.level().playSound(null, player.getX(), player.getY() + 10.0, player.getZ(), SoundEvents.WARDEN_DEATH, SoundSource.AMBIENT, 3.0F, 0.4F);
			player.level().playSound(null, player.getX(), player.getY() + 10.0, player.getZ(), SoundEvents.TOTEM_USE, SoundSource.AMBIENT, 1.2F, 0.6F);
		}
		// (and not hurled into it after him)
		by.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 1200, 0, false, false));
		BlackShell.finish(server);
		ReefCrown.give(by);
	}

	/** Whether somebody near {@code body} could be holding him (tests). */
	static boolean kneeling(LivingEntity body) {
		return body.hasAttached(KNEELING);
	}
}
