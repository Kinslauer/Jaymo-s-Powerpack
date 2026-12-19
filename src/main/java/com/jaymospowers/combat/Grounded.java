package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/** Fiery Combat by fieryabyss: committed swing movement, ported with permission (licenses/fiery-combat).
 * Never changes ordinary walking. Power travel, Time Flow, dodges and air combos retain their own motion. */
public final class Grounded {
	public static final AttachmentType<Long> UNTIL = AttachmentRegistry.create(JaymosPowers.id("grounded_swing"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	private static final Identifier SPEED = JaymosPowers.id("grounded_swing_speed");

	private Grounded() {
	}

	public static boolean exempt(LivingEntity body) {
		if (!body.onGround() || body.isInWater() || body.isPassenger() || body.isFallFlying()) {
			return true;
		}
		if (body instanceof Player player) {
			return player.getAbilities().flying || com.jaymospowers.core.FlightRoll.powerFlying(player)
				|| com.jaymospowers.power.chrono.ChronoFlow.on(player)
				|| player.hasAttached(com.jaymospowers.stamina.Dodge.ROLLING)
				|| player instanceof ServerPlayer server && com.jaymospowers.mortal.AirCombo.inCombo(server);
		}
		return false;
	}

	public static boolean active(LivingEntity body) {
		return body.level().getGameTime() < body.getAttachedOrElse(UNTIL, 0L) && !exempt(body);
	}

	/** True while a blow's own clock is running, even when a movement exemption keeps its speed unchanged. */
	public static boolean underway(LivingEntity body) {
		return body.level().getGameTime() < body.getAttachedOrElse(UNTIL, 0L);
	}

	public static void begin(LivingEntity body, int ticks) {
		begin(body, ticks, true);
	}

	/**
	 * As {@link #begin(LivingEntity, int)}; {@code whoosh} false leaves the swing's whoosh to the caller (the string's held
	 * blows whoosh as they're let go, not as they start: {@code Fighting#swingArm}).
	 */
	public static void begin(LivingEntity body, int ticks, boolean whoosh) {
		if (body.level().isClientSide()) {
			return;
		}
		long end = body.level().getGameTime() + Math.clamp(ticks, 1, 200);
		body.setAttached(UNTIL, Math.max(body.getAttachedOrElse(UNTIL, 0L), end));
		Clash.swing(body);
		tick(body);
		if (whoosh) {
			FieryCombat.feedback(body, "swing", 1.0F);
		}
	}

	/** Recovery lengthens the same blow without another whoosh or another clash intent. */
	public static void extend(LivingEntity body, int ticks) {
		if (!body.level().isClientSide()) {
			long end = body.level().getGameTime() + Math.clamp(ticks, 1, 200);
			body.setAttached(UNTIL, Math.max(body.getAttachedOrElse(UNTIL, 0L), end));
			tick(body);
		}
	}

	/**
	 * The share of its pace {@code body} has taken off just now by a blow under way (the swing's slow-down: -0.6 for fists,
	 * as {@code ADD_MULTIPLIED_TOTAL}), or 0. Both sides: the attribute's modifiers are sent to the client.
	 */
	public static double swingSlow(LivingEntity body) {
		AttributeInstance attribute = body.getAttribute(Attributes.MOVEMENT_SPEED);
		AttributeModifier modifier = attribute == null ? null : attribute.getModifier(SPEED);
		return modifier == null ? 0.0 : modifier.amount();
	}

	public static void end(LivingEntity body) {
		body.removeAttached(UNTIL);
		AttributeInstance attribute = body.getAttribute(Attributes.MOVEMENT_SPEED);
		if (attribute != null) {
			attribute.removeModifier(SPEED);
		}
	}

	public static float share(LivingEntity body) {
		WeaponKind kind = WeaponKind.of(body.getMainHandItem());
		if (Grip.twoHanded(body) && kind != WeaponKind.SPEAR) {
			return 0.1F;
		}
		if (kind == null || kind == WeaponKind.FIST || kind == WeaponKind.CLAW) {
			return 0.4F;
		}
		return switch (kind) {
			case DAGGER, RAPIER, SPEAR -> 0.3F;
			case GREATSWORD, HAMMER, POLEARM, POLEHAMMER -> Grip.kind(body) == Armed.Kind.ONE_HAND ? 0.2F : 0.1F;
			default -> 0.2F;
		};
	}

	public static void tick(LivingEntity body) {
		AttributeInstance attribute = body.getAttribute(Attributes.MOVEMENT_SPEED);
		if (attribute == null) {
			return;
		}
		double amount = active(body) ? share(body) - 1.0 : 0.0;
		AttributeModifier old = attribute.getModifier(SPEED);
		boolean expired = body.level().getGameTime() >= body.getAttachedOrElse(UNTIL, 0L);
		if (old == null && amount == 0.0) {
			if (expired) {
				body.removeAttached(UNTIL);
			}
			return;
		}
		if (old != null && Math.abs(old.amount() - amount) < 0.0001) {
			return;
		}
		attribute.removeModifier(SPEED);
		if (amount != 0.0) {
			attribute.addOrUpdateTransientModifier(new AttributeModifier(SPEED, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		if (body.level().getGameTime() >= body.getAttachedOrElse(UNTIL, 0L)) {
			body.removeAttached(UNTIL);
		}
	}
}
