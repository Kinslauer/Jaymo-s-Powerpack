package com.jaymospowers.power.arsenal;

import com.jaymospowers.core.LockOn;
import com.jaymospowers.mortal.AirCombo;
import com.jaymospowers.stamina.Dodge;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Arsenal's Footwork stance (stylish combat; Andy, 2026-12-02: "Footwork gives you enhanced dodges, you have no
 * cooldown or recovery frames on dashes, so you can do 3 in any direction in quick succession, you also unlock a teleport
 * in that form only, that resets after you touch the ground, (or an enemy head)"):
 * <ul>
 * <li>Quick feet: three dashes (or flips) back to back on Alt, a flinch no bar to them, each for a quarter of its
 * feathers ({@link Dodge#quickFeet}, {@link Dodge#QUICK_SHARE}).</li>
 * <li>The rift step, the guard key (F, the one stance button, {@link ArsenalLeaning#ownsGuardKey}): through a rift to just over the head of the foe you're locked onto (or the one under the
 * crosshair, within {@link #FOE_RANGE}), or else {@link #RANGE} blocks the way you look. Once, till you touch the ground
 * or step off a foe's head ({@link AirCombo#onStep}); {@link #COOLDOWN} ticks apart even on the ground.</li>
 * <li>The back step, back (S) held with the guard key (Andy, 2026-12-12: "holding back (S+F) should give you a backward
 * teleport in footwork"): through a rift {@link #RANGE} blocks straight back from where you face, level with the
 * ground and short of any wall, still facing the same way. It is the same step, so it spends the same charge and
 * cooldown.</li>
 * </ul>
 */
public final class ArsenalFootwork {
	// ===== the knobs ================================================================================================
	static final double FOE_RANGE = 20.0, RANGE = 8.0;
	static final int COOLDOWN = 10;
	// ================================================================================================================

	/** Who has spent their step since last touching ground or a foe's head. */
	private static final Set<UUID> SPENT = new HashSet<>();
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private ArsenalFootwork() {
	}

	static void init() {
		Dodge.quickFeet = player -> ArsenalLeaning.in(player, ArsenalLeaning.FOOTWORK);
		AirCombo.onStep = (player, foe) -> SPENT.remove(player.getUUID());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!SPENT.isEmpty()) {
				SPENT.removeIf(id -> {
					ServerPlayer player = server.getPlayerList().getPlayer(id);
					return player == null || player.onGround() || player.isInWater();
				});
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SPENT.remove(handler.player.getUUID());
			LAST.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SPENT.clear();
			LAST.clear();
		});
	}

	/** The guard key went down in the Footwork stance ({@link ArsenalLeaning#guardPressed}): the rift step. */
	static void step(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		if (SPENT.contains(player.getUUID()) || last != null && now - last < COOLDOWN) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.step_spent").withStyle(ChatFormatting.DARK_GRAY));
			return;
		}
		Vec3 from = player.position();
		var input = player.getLastClientInput();
		Vec3 to = input.backward() && !input.forward() ? back(level, player) : destination(level, player);
		if (to == null) {
			return;
		}
		player.teleportTo(to.x, to.y, to.z);
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
		player.connection.send(new ClientboundSetEntityMotionPacket(player));
		ArsenalBlinks.rifts(level, player, from, to, ArsenalVoid.isVoid(player));
		level.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.7F, 1.5F);
		LAST.put(player.getUUID(), now);
		SPENT.add(player.getUUID());
	}

	/** Where the step lands: over the foe's head, else ahead along the look, wherever the body fits. */
	private static @Nullable Vec3 destination(ServerLevel level, ServerPlayer player) {
		LivingEntity foe = foe(player);
		if (foe != null) {
			Vec3 top = new Vec3(foe.getX(), foe.getBoundingBox().maxY + 0.1, foe.getZ());
			Vec3 spot = ArsenalBlinks.fit(level, player, top);
			if (spot != null) {
				return spot;
			}
		}
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(RANGE));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 reach = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation().subtract(player.getLookAngle().scale(0.6));
		return ArsenalBlinks.fit(level, player, reach.subtract(0.0, player.getEyeHeight(), 0.0));
	}

	/** Where the back step lands: straight back from the way you face, level, short of any wall, wherever the body fits. */
	private static @Nullable Vec3 back(ServerLevel level, ServerPlayer player) {
		Vec3 away = Vec3.directionFromRotation(0.0F, player.getYRot()).scale(-1.0);
		Vec3 waist = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
		HitResult wall = level.clip(new ClipContext(waist, waist.add(away.scale(RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double reach = wall.getType() == HitResult.Type.MISS ? RANGE : Math.max(0.0, wall.getLocation().distanceTo(waist) - 0.6);
		for (double d = reach; d >= 1.0; d -= 0.5) {
			Vec3 spot = ArsenalBlinks.fit(level, player, player.position().add(away.scale(d)));
			if (spot != null) {
				return spot;
			}
		}
		return null;
	}

	private static @Nullable LivingEntity foe(ServerPlayer player) {
		LivingEntity locked = LockOn.target(player);
		if (locked != null && locked.isAlive() && locked.distanceToSqr(player) <= FOE_RANGE * FOE_RANGE) {
			return locked;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(FOE_RANGE));
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
			e -> e instanceof LivingEntity living && living.isAlive() && !e.isSpectator(), FOE_RANGE * FOE_RANGE);
		return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
	}
}
