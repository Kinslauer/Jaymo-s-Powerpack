package com.jaymospowers.compat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.cryo.CryoFlashFreeze;
import com.jaymospowers.power.cryo.CryoGiant;
import com.jaymospowers.power.cryo.CryoLent;
import com.jaymospowers.power.cryo.CryoPower;
import java.lang.reflect.Method;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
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
 * to ice a body over and freeze it solid, and their balls grow past two blocks ({@link CryoGiant}). It also draws Frostbite as ice on the body, lays Snow mode's snow on people, and
 * throws its barrage. Without Kitchen, or with one too old for it, every call does nothing.
 */
public final class KitchenSnow {
	/** A hand-sized ball, in Kitchen's snowball sizes (blocks). */
	public static final float HAND_BALL = 0.4F;

	/** On a thrown snowball: we lay its snow ourselves, so Kitchen doesn't too (its {@code SnowHooks.OWN_SNOW}). */
	public static final String OWN_SNOW = "jaymoskitchen.own_snow";

	private static @Nullable Method hit, frozen, setIce, conjure, raise, lift, held, swell, hurl, setDown, skate, inside;

	/** The biggest ball anyone without Cryokinesis rolls up (Kitchen's own limit, blocks across). */
	private static final double EVERYDAY = 2.0;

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
			// the giant ball
			hooks.getMethod("setMaxSize", ToDoubleFunction.class).invoke(null, (ToDoubleFunction<Entity>)by -> cryo(by) ? CryoGiant.most((Player)by) : EVERYDAY);
			hooks.getMethod("setSpares", BiPredicate.class).invoke(null, (BiPredicate<LivingEntity, LivingEntity>)CryoGiant::spares);
			hooks.getMethod("onSwallowed", BiConsumer.class).invoke(null, (BiConsumer<LivingEntity, LivingEntity>)CryoGiant::swallowed);
			hooks.getMethod("onStruck", Consumer.class).invoke(null, (Consumer<Object[]>)blow -> {
				if (cryo((Entity)blow[1])) {
					CryoGiant.struck((LivingEntity)blow[0], (LivingEntity)blow[1], (float)blow[2], (boolean)blow[3]);
				}
			});
			lift = hooks.getMethod("lift", ServerPlayer.class, double.class);
			held = hooks.getMethod("held", Player.class);
			swell = hooks.getMethod("swell", ServerPlayer.class, float.class, float.class);
			hurl = hooks.getMethod("hurl", ServerPlayer.class, boolean.class, float.class, double.class);
			setDown = hooks.getMethod("setDown", ServerPlayer.class);
			skate = hooks.getMethod("skate", ServerPlayer.class, Vec3.class);
			inside = hooks.getMethod("inside", LivingEntity.class);
			raise = hooks.getMethod("raise", ServerPlayer.class, float.class, boolean.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosPowers.LOGGER.warn("Jaymo's Kitchen is too old for Cryokinesis' snow: {}", e.toString());
		}
	}

	/** Whether {@code entity} has Cryokinesis, or its moves lent (Rime). */
	public static boolean cryo(@Nullable Entity entity) {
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

	/** Whether Kitchen's giant ball is there to use. */
	public static boolean giant() {
		return raise != null;
	}

	/** A ball {@code size} blocks across, made of cold, rises over {@code player}'s head. */
	public static boolean raise(ServerPlayer player, float size, boolean packed) {
		return Boolean.TRUE.equals(call(raise, player, size, packed));
	}

	/** The loose ball {@code player} looks at within {@code reach} goes up over their head, with whoever is in it. */
	public static boolean lift(ServerPlayer player, double reach) {
		return Boolean.TRUE.equals(call(lift, player, reach));
	}

	/** How big the ball over {@code player}'s head is, 0 for none (either side). */
	public static float held(Player player) {
		return call(held, player) instanceof Float size ? size : 0.0F;
	}

	/** The ball over {@code player}'s head grows by {@code by}, to {@code most} across (friends who help add to both). */
	public static boolean swell(ServerPlayer player, float by, float most) {
		return Boolean.TRUE.equals(call(swell, player, by, most));
	}

	/** {@code player} throws the ball over their head: {@code hard}, for up to {@code damage}, or soft and harmless. */
	public static boolean hurl(ServerPlayer player, boolean hard, float damage, double speed) {
		return Boolean.TRUE.equals(call(hurl, player, hard, damage, speed));
	}

	/** {@code player} sets the ball over their head down. */
	public static boolean setDown(ServerPlayer player) {
		return Boolean.TRUE.equals(call(setDown, player));
	}

	/** {@code skater}, moving {@code way} this tick, drives on a loose ball just ahead of them. */
	public static boolean skate(ServerPlayer skater, Vec3 way) {
		return Boolean.TRUE.equals(call(skate, skater, way));
	}

	/** Whether {@code target} is rolled up in a snowball. */
	public static boolean inside(LivingEntity target) {
		return Boolean.TRUE.equals(call(inside, target));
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
