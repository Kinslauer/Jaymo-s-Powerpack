package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.compat.ComboClashCompat;
import com.jaymoskitchen.pw.stamina.Feathers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Chambering: matching an incoming melee blow's line with your own swing wind-up deflects it off your blade into a
 * counter exchange.
 * <ul>
 * <li>While winding up a melee weapon swing (Combo Clash's wind-up, or the start of a vanilla/Better Combat swing), if a
 * frontal melee blow arrives on the same line as your {@link GuardStances} stance (High, Mid or Low), the blades clash
 * instead of hitting you.</li>
 * <li>Unparryable (red) and unblockable (yellow) blows can't be chambered.</li>
 * <li>A chamber deflects the blow, shoves and staggers the attacker, showers sparks from the meeting point, and grants a
 * riposte window through {@link Guard#parried} and {@link Tempo}.</li>
 * </ul>
 */
public final class Chamber {
	/** Share of a vanilla/Better Combat swing from start that counts as a chamber wind-up when Combo Clash isn't winding up. */
	static final float SWING_WINDUP_SHARE = 0.45F;
	/** Minimum ticks between chambers for one player, so swinging can't deflect a whole crowd at once. */
	static final int COOLDOWN = 12;
	/** Feathers (half-feathers) required to attempt a chamber (refunded through the parry cue). */
	static final int FEATHER_COST = 2;
	/** Cosine of the maximum frontal angle (degrees) for a chamber, matching {@link Guard#PARRY_ANGLE}. */
	private static final double FRONT_COS = Math.cos(Math.toRadians(Guard.PARRY_ANGLE));

	private static final Map<UUID, Long> LAST = new HashMap<>();

	private Chamber() {
	}

	public static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof ServerPlayer player && chambered(player, source, amount)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LAST.clear());
	}

	private static boolean chambered(ServerPlayer player, DamageSource source, float amount) {
		if (amount <= 0.0F || Guard.raised(player) || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		if (source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_FALL)
			|| source.is(DamageTypeTags.BYPASSES_ARMOR) || source.is(DamageTypeTags.IS_PROJECTILE)) {
			return false;
		}
		if (!(source.getDirectEntity() instanceof LivingEntity attacker) || attacker == player || source.getEntity() != attacker) {
			return false;
		}
		if (attacker.entityTags().contains(Guard.UNPARRYABLE_TAG) || attacker.entityTags().contains(Guard.UNBLOCKABLE_TAG)) {
			return false;
		}
		ItemStack main = player.getMainHandItem();
		if (!Guard.weaponGuard(main)) {
			return false;
		}
		boolean winding = ComboClashCompat.windingUp(player) || (player.isSwinging() && player.getSwingAnimation(0.0F) <= SWING_WINDUP_SHARE);
		if (!winding) {
			return false;
		}
		long now = level.getGameTime();
		Long prev = LAST.get(player.getUUID());
		if (prev != null && now - prev < COOLDOWN) {
			return false;
		}
		if (!inFront(player, attacker)) {
			return false;
		}
		int incoming = GuardStances.line(player, source);
		if (GuardStances.stance(player) != incoming) {
			return false;
		}
		if (!Feathers.spend(player, FEATHER_COST)) {
			return false;
		}
		LAST.put(player.getUUID(), now);
		Vec3 from = attacker.getEyePosition();
		Guard.parried(player, attacker, from, false);
		Vec3 eye = player.getEyePosition();
		Vec3 toward = from.subtract(eye);
		toward = toward.lengthSqr() > 1.0E-4 ? toward.normalize() : player.getLookAngle();
		BladeSounds.clash(level, eye.add(toward.scale(0.7)).add(0.0, -0.25, 0.0), 0.9F, 1.35F);
		return true;
	}

	private static boolean inFront(ServerPlayer defender, LivingEntity attacker) {
		Vec3 look = defender.getLookAngle().multiply(1.0, 0.0, 1.0);
		Vec3 to = attacker.position().subtract(defender.position()).multiply(1.0, 0.0, 1.0);
		if (look.lengthSqr() < 1.0E-6 || to.lengthSqr() < 1.0E-6) {
			return true;
		}
		return look.normalize().dot(to.normalize()) >= FRONT_COS;
	}
}
