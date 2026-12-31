package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.skills.Rangers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * A Hunter's reflexes (RPG classes, patch 1, row W5; the idea after the Witcher add-on, nothing of it copied). With a
 * hunter's sword in hand ({@link HunterBlades#hunters}: silver, steel, or one of Hunter's Road 8's named and forged
 * blades) and Jaymo's Powers' guard raised on it (the F guard):
 * <ul>
 * <li>An arrow from the front is turned aside whole: it glances off the blade and drops, a real arrow to pick up.</li>
 * <li>Within the parry's window ({@link #PARRY_TICKS} of the raise) it is struck back instead: the same arrow flies at
 * whoever loosed it, at {@link #BACK_SHARE} of the speed it came with, and is the Hunter's now.</li>
 * <li>The first blow within {@link #RIPOSTE_TICKS} of any block or parry (an arrow, or a melee blow met by the guard)
 * hits {@link #RIPOSTE} harder.</li>
 * </ul>
 * The arrow is met before Powers' own guard sees it (an event phase of our own), so a Hunter's parry is always this one.
 */
public final class HunterReflexes {
	/** A guard raised no longer than this (ticks) strikes an arrow back; later, it only turns it aside. */
	static final int PARRY_TICKS = 10;
	/** Arrows are met from this far round the front (cosine of the half-angle: about 75 degrees). */
	static final double FRONT_COS = 0.26;
	/** A struck-back arrow: its share of the speed it came with, the least speed (blocks a tick), and its lift. */
	static final double BACK_SHARE = 0.6, BACK_MIN = 0.8, BACK_LIFT = 0.06;
	/** The first blow this soon after a block or parry (ticks) is this share harder. */
	static final int RIPOSTE_TICKS = 20;
	static final float RIPOSTE = 0.30F;
	/** The event phase that runs before everyone else's damage checks, so the arrow is the Hunter's to meet. */
	static final Identifier PHASE = JaymosKingdoms.id("hunter_reflexes");

	/** An arrow struck back, sent on its way the tick after (the arrow's own bounce is set as the blow is refused). */
	private record Back(AbstractArrow arrow, ServerPlayer by, Vec3 velocity) {
	}

	private static final List<Back> BACK = new ArrayList<>();
	/** When each Hunter's guard last met something (game time). */
	private static final Map<UUID, Long> GUARDED = new HashMap<>();

	private HunterReflexes() {
	}

	static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(PHASE, (entity, source, amount) -> !(entity instanceof ServerPlayer player && turned(player, source)));
		ServerLivingEntityEvents.ALLOW_DAMAGE.addPhaseOrdering(PHASE, Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (blocked && entity instanceof ServerPlayer player && Rangers.hunter(player)) {
				GUARDED.put(player.getUUID(), player.level().getGameTime());
			}
		});
		PowersCompat.onParry((player, attacker) -> {
			if (Rangers.hunter(player)) {
				GUARDED.put(player.getUUID(), player.level().getGameTime());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (BACK.isEmpty()) {
				return;
			}
			for (Back b : BACK) {
				if (!b.arrow().isRemoved()) {
					b.arrow().setOwner(b.by());
					b.arrow().setDeltaMovement(b.velocity());
					b.arrow().needsSync = true;
				}
			}
			BACK.clear();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> GUARDED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BACK.clear();
			GUARDED.clear();
		});
	}

	/** Whether {@code player}'s guard is up on a hunter's sword, and they are a Hunter. */
	static boolean guarding(ServerPlayer player) {
		ItemStack held = player.getMainHandItem();
		return player.isUsingItem() && player.getUsedItemHand() == InteractionHand.MAIN_HAND && held.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS)
			&& HunterBlades.hunters(held) && Rangers.hunter(player);
	}

	/** An arrow on its way to {@code player}: true when the guard turned it (aside, or back at its shooter), so none of it lands. */
	private static boolean turned(ServerPlayer player, DamageSource source) {
		if (!(source.getDirectEntity() instanceof AbstractArrow arrow) || !guarding(player)) {
			return false;
		}
		Vec3 from = arrow.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		if (from.lengthSqr() > 1.0E-4 && from.normalize().dot(facing) < FRONT_COS) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		GUARDED.put(player.getUUID(), now);
		Vec3 at = player.getEyePosition().add(facing.scale(0.6)).add(0.0, -0.3, 0.0);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.15, 0.15, 0.15, 0.3);
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		if (player.getTicksUsingItem() <= PARRY_TICKS) {
			Entity shooter = arrow.getOwner();
			Vec3 incoming = arrow.getDeltaMovement();
			Vec3 dir = shooter != null && shooter != player && shooter.isAlive()
				? shooter.position().add(0.0, shooter.getBbHeight() * 0.6, 0.0).subtract(arrow.position()).normalize()
				: incoming.lengthSqr() > 1.0E-6 ? incoming.normalize().reverse() : player.getLookAngle();
			double speed = Math.max(BACK_MIN, incoming.length() * BACK_SHARE);
			BACK.add(new Back(arrow, player, dir.scale(speed).add(0.0, BACK_LIFT, 0.0)));
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 6, 0.1, 0.1, 0.1, 0.2);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.9F, 1.5F);
		} else {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.6F, 1.6F);
		}
		return true;
	}

	/** {@code hunter}'s blow: the first one just after a block or parry bites harder. */
	static float dealt(ServerPlayer hunter, float amount) {
		Long at = GUARDED.get(hunter.getUUID());
		if (at == null || hunter.level().getGameTime() - at > RIPOSTE_TICKS) {
			return amount;
		}
		GUARDED.remove(hunter.getUUID());
		return amount * (1.0F + RIPOSTE);
	}
}
