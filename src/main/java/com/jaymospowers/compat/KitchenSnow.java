package com.jaymospowers.compat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.cryo.CryoFlashFreeze;
import com.jaymospowers.power.cryo.CryoLent;
import com.jaymospowers.power.cryo.CryoPower;
import java.lang.reflect.Method;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Kitchen's snow play (optional), reached only by reflection through its {@code SnowHooks}. Everyone scoops, throws
 * and rolls snow there; this turns on what Andy kept for Cryokinesis (and Rime, which borrows its moves): their snow goes on
 * to ice a body over and freeze it solid. It also draws Frostbite as ice on the body, lays Snow mode's snow on people, and
 * throws its barrage. Without Kitchen, or with one too old for it, every call does nothing.
 */
public final class KitchenSnow {
	/** A hand-sized ball, in Kitchen's snowball sizes (blocks). */
	public static final float HAND_BALL = 0.4F;

	/** On a thrown snowball: we lay its snow ourselves, so Kitchen doesn't too (its {@code SnowHooks.OWN_SNOW}). */
	public static final String OWN_SNOW = "jaymoskitchen.own_snow";

	private static @Nullable Method hit, frozen, setIce, conjure;

	private KitchenSnow() {
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
			return;
		}
		try {
			Class<?> hooks = Class.forName("com.jaymoskitchen.snow.SnowHooks");
			hooks.getMethod("setFreezesSolid", Predicate.class).invoke(null, (Predicate<Entity>)KitchenSnow::cryo);
			hooks.getMethod("onImpact", BiConsumer.class).invoke(null, (BiConsumer<ServerLevel, Vec3>)CryoFlashFreeze::packNear);
			hit = hooks.getMethod("hit", ServerLevel.class, LivingEntity.class, float.class, boolean.class, Entity.class);
			frozen = hooks.getMethod("frozen", LivingEntity.class);
			setIce = hooks.getMethod("setIce", LivingEntity.class, int.class);
			conjure = hooks.getMethod("conjureThrow", ServerPlayer.class, boolean.class, float.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Jaymo's Kitchen is too old for Cryokinesis' snow: {}", e.toString());
		}
	}

	/** Whether {@code entity} has Cryokinesis, or its moves lent (Rime). */
	private static boolean cryo(@Nullable Entity entity) {
		return entity instanceof Player player && (Powers.has(player, CryoPower.INSTANCE) || CryoLent.lent(player));
	}

	/** Whether Kitchen's snow is there to use. */
	public static boolean present() {
		return conjure != null;
	}

	/** Snow of {@code size} (blocks across, as a ball) lands on {@code target} from {@code by}, {@code face} first or not. */
	public static void hit(ServerLevel level, LivingEntity target, float size, boolean face, @Nullable Entity by) {
		call(hit, level, target, size, face, by);
	}

	/** Whether {@code target} is frozen solid in Kitchen's snow-packed ice (Cryo's Snow mode built up). */
	public static boolean frozen(LivingEntity target) {
		return Boolean.TRUE.equals(call(frozen, target));
	}

	/** Draws {@code stacks} of Frostbite as ice on {@code target}. */
	public static void ice(LivingEntity target, int stacks) {
		call(setIce, target, stacks);
	}

	/** {@code player} throws a harmless hand-sized snowball made from the cold, from that arm. */
	public static void barrage(ServerPlayer player, boolean left) {
		call(conjure, player, left, HAND_BALL);
	}

	private static @Nullable Object call(@Nullable Method method, @Nullable Object... args) {
		if (method == null) {
			return null;
		}
		try {
			return method.invoke(null, args);
		} catch (ReflectiveOperationException e) {
			JaymosPowers.LOGGER.warn("Kitchen's snow didn't answer {}: {}", method.getName(), e.toString());
			return null;
		}
	}
}
