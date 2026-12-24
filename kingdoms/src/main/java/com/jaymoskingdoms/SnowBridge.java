package com.jaymoskingdoms;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Jaymo's Kitchen's snow (its {@code SnowHooks}, reached only by reflection) for townsfolk at play: the balls they toss
 * ({@link SnowFights}), the snowmen and angels their children make ({@link SnowYards}) and the Midwinter games
 * ({@link MidwinterGames}). Without Kitchen, or with one too old for it, every call does nothing and {@link #present} is false.
 */
public final class SnowBridge {
	/** One snowman standing about: its foot, how tall it is, its balls, its pieces of dressing and how many kinds of them, and whose work it is. */
	record Standing(Entity foot, float height, int balls, int pieces, int kinds, @Nullable UUID builder) {
	}

	private static @Nullable Method toss, coat, frozen, brush, meetBall, lifting, startSnowman, rollSnowman, stackSnowman, dressSnowman, standing, wake, angel,
		snowUnder, snowLies, lieInSnow;
	private static boolean present;

	private SnowBridge() {
	}

	/** Called by {@link KitchenCompat} once Kitchen is known to be there. */
	static void init(Class<?> snow) throws ReflectiveOperationException {
		snow.getMethod("onTossLanded", BiConsumer.class).invoke(null, (BiConsumer<LivingEntity, LivingEntity>)SnowFights::landed);
		snow.getMethod("setPlaying", BiPredicate.class).invoke(null, (BiPredicate<LivingEntity, LivingEntity>)SnowFights::together);
		snow.getMethod("setClashPace", Function.class).invoke(null, (Function<LivingEntity, float[]>)SnowFights::pace);
		toss = snow.getMethod("toss", LivingEntity.class, Vec3.class, float.class);
		coat = snow.getMethod("coat", LivingEntity.class);
		frozen = snow.getMethod("frozen", LivingEntity.class);
		brush = snow.getMethod("brush", LivingEntity.class);
		meetBall = snow.getMethod("meetBall", LivingEntity.class, LivingEntity.class, double.class);
		lifting = snow.getMethod("lifting", Player.class);
		startSnowman = snow.getMethod("startSnowman", ServerLevel.class, Vec3.class, float.class, LivingEntity.class);
		rollSnowman = snow.getMethod("rollSnowman", Entity.class, float.class);
		stackSnowman = snow.getMethod("stackSnowman", Entity.class, float.class, LivingEntity.class);
		dressSnowman = snow.getMethod("dressSnowman", Entity.class, String.class, Direction.class, float.class, float.class);
		standing = snow.getMethod("standingSnowmen", ServerLevel.class, Vec3.class, double.class);
		wake = snow.getMethod("wakeSnowman", Entity.class, LivingEntity.class);
		angel = snow.getMethod("pressAngel", ServerLevel.class, BlockPos.class, Direction.class, long.class, float.class, float.class, int.class, float.class);
		snowUnder = snow.getMethod("snowUnder", ServerLevel.class, BlockPos.class);
		snowLies = snow.getMethod("snowLies", ServerLevel.class, BlockPos.class);
		lieInSnow = snow.getMethod("lieInSnow", ServerPlayer.class);
		present = true;
	}

	static boolean present() {
		return present;
	}

	private static @Nullable Object call(@Nullable Method method, Object... args) {
		if (!present || method == null) {
			return null;
		}
		try {
			return method.invoke(null, args);
		} catch (ReflectiveOperationException e) {
			JaymosKingdoms.LOGGER.debug("Kitchen's snow didn't answer", e);
			return null;
		}
	}

	/** {@code by} lobs a ball {@code size} across at {@code at} in play: it coats, never hurts. */
	static void toss(LivingEntity by, Vec3 at, float size) {
		call(toss, by, at, size);
	}

	/** How deep the snow lies on {@code who}: 0 to 6. */
	static float coat(LivingEntity who) {
		return call(coat, who) instanceof Float f ? f : 0.0F;
	}

	static boolean frozen(LivingEntity who) {
		return Boolean.TRUE.equals(call(frozen, who));
	}

	static void brush(LivingEntity who) {
		call(brush, who);
	}

	/** {@code who} heaves a ball to meet the big one {@code by} threw at them; false if there's none coming. */
	static boolean meetBall(LivingEntity who, LivingEntity by, double range) {
		return Boolean.TRUE.equals(call(meetBall, who, by, range));
	}

	/** Whether {@code player} has a ball up that takes two hands. */
	static boolean lifting(Player player) {
		return Boolean.TRUE.equals(call(lifting, player));
	}

	static @Nullable Entity startSnowman(ServerLevel level, Vec3 at, float size, LivingEntity by) {
		return call(startSnowman, level, at, size, by) instanceof Entity e ? e : null;
	}

	static void rollSnowman(Entity foot, float size) {
		call(rollSnowman, foot, size);
	}

	static @Nullable Entity stackSnowman(Entity under, float size, LivingEntity by) {
		return call(stackSnowman, under, size, by) instanceof Entity e ? e : null;
	}

	/** {@code item} on the side of {@code part} that faces {@code way}, {@code across} and {@code up} from its middle. */
	static void dressSnowman(Entity part, String item, Direction way, float across, float up) {
		call(dressSnowman, part, item, way, across, up);
	}

	static List<Standing> standing(ServerLevel level, Vec3 at, double range) {
		return call(standing, level, at, range) instanceof List<?> all ? all.stream().map(o -> {
			Object[] s = (Object[])o;
			return new Standing((Entity)s[0], (float)s[1], (int)s[2], (int)s[3], (int)s[4], (UUID)s[5]);
		}).toList() : List.of();
	}

	/** The snowman on {@code foot} wakes, {@code by}'s cold in it. */
	static boolean wake(Entity foot, LivingEntity by) {
		return Boolean.TRUE.equals(call(wake, foot, by));
	}

	static boolean angel(ServerLevel level, BlockPos feet, Direction facing, long seed, float arms, float legs, int sweeps, float size) {
		return Boolean.TRUE.equals(call(angel, level, feet, facing, seed, arms, legs, sweeps, size));
	}

	/** Whether there's snow at {@code feet} to lie in. */
	static boolean snowUnder(ServerLevel level, BlockPos feet) {
		return Boolean.TRUE.equals(call(snowUnder, level, feet));
	}

	/** Whether snow lies and stays at {@code at}, by the land and the season. */
	static boolean snowLies(ServerLevel level, BlockPos at) {
		return Boolean.TRUE.equals(call(snowLies, level, at));
	}

	/** {@code player}, lying down by day on snow, makes an angel of it; false if they lie down as usual. */
	static boolean lieInSnow(ServerPlayer player) {
		return Boolean.TRUE.equals(call(lieInSnow, player));
	}
}
