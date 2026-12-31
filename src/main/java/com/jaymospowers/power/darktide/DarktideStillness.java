package com.jaymospowers.power.darktide;

import com.jaymospowers.JaymosPowers;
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
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;

/**
 * Darktide's Stillness (Concentration): walking calmly instead of sprinting, landing clean blows, and parrying
 * builds up to 3 steps of stillness. Each step widens blade reach (capped together with {@link DarktideFlow#tideReach})
 * and deepens ink marks; taking damage or sprinting drops stillness. Shown as 3 small marks on the Flow bar.
 */
public final class DarktideStillness {
	public static final int MAX_LEVEL = 3;
	private static final int STEP = 100, MAX_POINTS = STEP * MAX_LEVEL;
	/** Combined cap for tide reach * stillness reach. */
	static final double REACH_CAP = 1.65;

	/** Synced stillness step (0..3) drawn as 3 small marks on Darktide's Flow bar. */
	public static final AttachmentType<Integer> LEVEL = AttachmentRegistry.create(JaymosPowers.id("darktide_stillness"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	private static final Map<UUID, Float> POINTS = new HashMap<>();

	private DarktideStillness() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken <= 0.0F) {
				return;
			}
			if (source.getEntity() instanceof ServerPlayer attacker && entity != attacker && DarktidePower.has(attacker)
				&& source.is(DamageTypes.PLAYER_ATTACK)) {
				add(attacker, 10.0F);
			}
			if (entity instanceof ServerPlayer hurt && taken >= 1.0F && source.getEntity() != hurt && DarktidePower.has(hurt)) {
				add(hurt, -STEP);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(DarktideStillness::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> POINTS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> POINTS.clear());
	}

	/** Current stillness step (0..3), readable on both sides. */
	public static int level(Player player) {
		Integer lv = player.getAttached(LEVEL);
		return lv == null ? 0 : Math.clamp(lv, 0, MAX_LEVEL);
	}

	/** Called on a clean parry for a burst of stillness. */
	public static void onParry(ServerPlayer player) {
		if (DarktidePower.has(player)) {
			add(player, 35.0F);
		}
	}

	/** Reach multiplier combining tide reach and stillness, capped at {@link #REACH_CAP}. */
	static double reachFactor(ServerPlayer player) {
		double tide = DarktideFlow.tideReach(player.level());
		double still = 1.0 + 0.12 * level(player);
		return Math.min(REACH_CAP, tide * still);
	}

	/** Ink mark depth multiplier from stillness (+15% per step). */
	static float markFactor(ServerPlayer player) {
		return 1.0F + 0.15F * level(player);
	}

	static void add(ServerPlayer player, float delta) {
		float was = POINTS.getOrDefault(player.getUUID(), 0.0F);
		float now = Math.clamp(was + delta, 0.0F, MAX_POINTS);
		if (now <= 0.0F) {
			POINTS.remove(player.getUUID());
		} else {
			POINTS.put(player.getUUID(), now);
		}
		int newLevel = (int) (now / STEP);
		if (newLevel != level(player)) {
			if (newLevel == 0) {
				player.removeAttached(LEVEL);
			} else {
				player.setAttached(LEVEL, newLevel);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!DarktidePower.has(player) || !player.isAlive()) {
				if (player.hasAttached(LEVEL)) {
					player.removeAttached(LEVEL);
				}
				POINTS.remove(player.getUUID());
				continue;
			}
			if (player.isSprinting()) {
				// Sprinting erodes stillness
				add(player, -8.0F);
			} else {
				// Calm walking or standing ready builds stillness gently
				double horiz = player.getDeltaMovement().horizontalDistanceSqr();
				if (horiz > 1.0E-4 || DarktideGuard.guarding(player)) {
					add(player, 2.0F);
				}
			}
		}
	}
}
