package com.jaymoskitchen.client.ragdoll;

import com.jaymoskitchen.archery.LegShots;
import com.jaymoskitchen.pw.core.MobHurtStances;
import com.jaymoskitchen.pw.core.wounds.BodyPart;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ShieldItem;
import org.jspecify.annotations.Nullable;

/**
 * What a body's own state says of how it should stand ({@link BalanceClient}): a hurt leg, a raised shield. Read from what
 * the game already tells every client, with Jaymo's Powers from its word on both. Asking changes nothing.
 */
final class BodySigns {
	/** How badly a leg is hurt, as far as a client is told: only that it's under half. */
	private static final float HURT = 0.5F;
	private static final boolean POWERS = FabricLoader.getInstance().isModLoaded("jaymospowers");
	/** Entity Model Features would have to be held off a body the whole time it stands there, its breathing and all. */
	private static final boolean EMF = FabricLoader.getInstance().isModLoaded("entity_model_features");
	private static final @Nullable MethodHandle HURT_PARTS = powers("com.jaymospowers.core.MobHurtStances", "hurt", int.class),
		SHIELD_UP = powers("com.jaymospowers.client.fight.SwingAnim", "shieldUp", boolean.class);
	private static final int RIGHT = POWERS ? powersBits("RIGHT_LEG", "RIGHT_FOOT")
		: MobHurtStances.bit(BodyPart.RIGHT_LEG) | MobHurtStances.bit(BodyPart.RIGHT_FOOT);
	private static final int LEFT = POWERS ? powersBits("LEFT_LEG", "LEFT_FOOT")
		: MobHurtStances.bit(BodyPart.LEFT_LEG) | MobHurtStances.bit(BodyPart.LEFT_FOOT);

	private BodySigns() {
	}

	private static @Nullable MethodHandle powers(String owner, String name, Class<?> gives) {
		if (!POWERS) {
			return null;
		}
		try {
			return MethodHandles.publicLookup().findStatic(Class.forName(owner), name, MethodType.methodType(gives, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			// (a Powers without it: no such sign)
			return null;
		}
	}

	/** The bits of Powers' mask for these of its body parts. */
	private static int powersBits(String... parts) {
		try {
			Class<?> part = Class.forName("com.jaymospowers.core.wounds.BodyPart");
			int bits = 0;
			for (Object one : part.getEnumConstants()) {
				for (String name : parts) {
					if (((Enum<?>) one).name().equals(name)) {
						bits |= 1 << ((Enum<?>) one).ordinal();
					}
				}
			}
			return bits;
		} catch (ReflectiveOperationException | LinkageError e) {
			return 0;
		}
	}

	/** How badly a leg is hurt (0 to 1). Not a player's: theirs have a pose of their own (Powers' WoundNursePose). */
	static float hurtLeg(LivingEntity body, boolean right) {
		return (hurtParts(body) & (right ? RIGHT : LEFT)) != 0 ? HURT : 0.0F;
	}

	private static int hurtParts(LivingEntity body) {
		if (body instanceof Player) {
			return 0;
		}
		if (!POWERS) {
			return MobHurtStances.hurt(body);
		}
		if (HURT_PARTS == null) {
			return 0;
		}
		try {
			return (int) HURT_PARTS.invokeExact(body);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** Whether it's holding a shield up: the game's own block, or Powers' guard. */
	static boolean shieldUp(LivingEntity body) {
		if (body.isUsingItem() && body.getUseItem().getItem() instanceof ShieldItem) {
			return true;
		}
		if (SHIELD_UP == null) {
			return false;
		}
		try {
			return (boolean) SHIELD_UP.invokeExact(body);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether it has either sign. */
	static boolean any(LivingEntity body) {
		return shieldUp(body) || hurt(body);
	}

	/** Whether a leg of it is hurt. */
	static boolean hurt(LivingEntity body) {
		return (hurtParts(body) & (RIGHT | LEFT)) != 0;
	}

	/** Whether its legs may be set for it as it merely stands: not one crawling, nor one of the game's own that Fresh Animations may be animating. */
	static boolean mayStand(LivingEntity body) {
		return LegShots.crawlAmount(body, 1.0F) <= 0.0F
			&& !(EMF && BuiltInRegistries.ENTITY_TYPE.getKey(body.getType()).getNamespace().equals("minecraft"));
	}
}
