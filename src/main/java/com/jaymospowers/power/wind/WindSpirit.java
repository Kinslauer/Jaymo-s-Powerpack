package com.jaymospowers.power.wind;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.OutOfBody;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Spirit Projection, from GlitchyTurtle's Avatar Addon (GPL-3.0, see {@code licenses/avatar-addon}). Andy's picks
 * (2026-12-09): a Wind user who has mastered every ability and kept it for {@link #DAYS} days may, one quiet minute, find
 * it has come to them: no message says so. From then on Z held {@link #HOLD} ticks sends their spirit out
 * ({@link OutOfBody#project}): the body stands where it was and can be hurt, the spirit flies through walls and touches
 * nothing, and it snaps back past {@link OutOfBody#CHOSEN_LEASH} blocks, when the body is hurt, or on Z again. A Z tap still
 * changes the wind's mode; Sneak + Z is still Turn the Sky.
 */
public final class WindSpirit {
	/** How long Z is held to send the spirit out (ticks). */
	public static final int HOLD = 40;
	/** In-game days at full mastery before it may come, and the chance each minute after that it does. */
	public static final long DAYS = 5;
	public static final float CHANCE = 0.05F;
	/** How long before the spirit can go out again after it comes back (ticks). */
	public static final int COOLDOWN = 100;
	private static final int CHECK_EVERY = 1200;

	/** The in-game day the player was first seen with every ability mastered (-1 not yet). */
	public static final AttachmentType<Long> MASTERED_SINCE = AttachmentRegistry.create(JaymosPowers.id("wind_spirit_since"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());
	/** Whether Spirit Projection has come to this Wind user. */
	public static final AttachmentType<Boolean> UNLOCKED = AttachmentRegistry.create(JaymosPowers.id("wind_spirit"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	/** When each player pressed Z (game time), while they still hold it. */
	private static final Map<UUID, Long> HELD = new HashMap<>();
	/** When each player's spirit may go out again (game time). */
	private static final Map<UUID, Long> READY_AT = new HashMap<>();

	private WindSpirit() {
	}

	static void init() {
		OutOfBody.snapBack = WindSpirit::back;
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			HELD.remove(handler.player.getUUID());
			READY_AT.remove(handler.player.getUUID());
			OutOfBody.endProjection(handler.player);
		});
		// a blow to the body calls the spirit home
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && OutOfBody.projecting(player.getUUID())) {
				back(player);
			}
		});
		// out of the body, the hands touch nothing
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> away(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> away(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> away(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> away(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> away(player) ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	private static boolean away(Player player) {
		return OutOfBody.projecting(player.getUUID());
	}

	public static boolean unlocked(Player player) {
		return Boolean.TRUE.equals(player.getAttached(UNLOCKED));
	}

	/** Every tick, for each Wind user: the quiet unlock, and Z held long enough. */
	static void tick(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (player.tickCount % CHECK_EVERY == 0 && !unlocked(player)) {
			watchMastery(player);
		}
		Long pressed = HELD.get(player.getUUID());
		if (pressed == null) {
			return;
		}
		long held = now - pressed;
		if (held >= HOLD) {
			HELD.remove(player.getUUID());
			go(player);
		} else if (held >= 8 && held % 4 == 0) {
			// the wind gathering the spirit up
			Vec3 at = player.position().add(0.0, 1.0, 0.0);
			float f = held / (float)HOLD;
			MagicFx.ring(level, player.position().add(0.0, 0.05, 0.0), null, 1.4F - 0.8F * f, AirFx.EDGE, 6);
			level.sendParticles(MagicFx.mote(AirFx.AIR, 0.8F), at.x, at.y, at.z, 3, 0.4, 0.6, 0.4, 0.01);
		}
	}

	/** Mastery kept {@link #DAYS} days: now and then, unannounced, the spirit comes. */
	private static void watchMastery(ServerPlayer player) {
		long day = player.level().getServer().overworld().getDefaultClockTime() / 24000L;
		if (Mastery.unlocked(player) < Mastery.ALL) {
			player.removeAttached(MASTERED_SINCE);
			return;
		}
		Long since = player.getAttached(MASTERED_SINCE);
		if (since == null || since < 0) {
			player.setAttached(MASTERED_SINCE, day);
			return;
		}
		if (day - since >= DAYS && player.getRandom().nextFloat() < CHANCE) {
			player.setAttached(UNLOCKED, true);
		}
	}

	/**
	 * Z pressed or let go by a Wind user who has the spirit: true if it's taken here. Pressed, it starts the hold; let go
	 * before {@link #HOLD}, it's the tap that changes the wind's mode.
	 */
	static boolean onMode(ServerPlayer player, boolean down) {
		if (!unlocked(player)) {
			return false;
		}
		UUID id = player.getUUID();
		if (down) {
			HELD.put(id, player.level().getGameTime());
			return true;
		}
		Long pressed = HELD.remove(id);
		if (pressed != null) {
			WindModes.toggle(player);
		}
		return true;
	}

	/** Out of the body. */
	private static void go(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long ready = READY_AT.get(player.getUUID());
		if (ready != null && now < ready || !player.onGround() || !player.isAlive()) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_IDLE_GROUND, SoundSource.PLAYERS, 0.4F, 0.6F);
			return;
		}
		OutOfBody.project(player);
		AirFx.vanish(level, player.position());
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 0.9F, 0.6F);
	}

	/** The spirit comes home (Z again, a blow to the body, or too far). */
	public static void back(ServerPlayer player) {
		if (!OutOfBody.projecting(player.getUUID())) {
			return;
		}
		OutOfBody.endProjection(player);
		ServerLevel level = player.level();
		READY_AT.put(player.getUUID(), level.getGameTime() + COOLDOWN);
		AirFx.blast(level, player.position().add(0.0, 1.0, 0.0), 1.2F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST, SoundSource.PLAYERS, 0.7F, 1.4F);
	}

	/** Dropped on death and losing the power. */
	static void clear(ServerPlayer player) {
		HELD.remove(player.getUUID());
		OutOfBody.endProjection(player);
	}
}
