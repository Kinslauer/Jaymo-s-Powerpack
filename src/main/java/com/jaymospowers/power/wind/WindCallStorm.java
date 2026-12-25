package com.jaymospowers.power.wind;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Call the Storm (Andy's pick from Integrated Superheroes' weather control, our own code): in the Tempest mode, Sneak + B
 * pulls a real thunderstorm (Jaymo's Kingdoms' storm cells, {@code Storms#over}) over the spot you aim at, up to
 * {@link #RANGE} blocks off. It comes in half gathered, sits there for {@link #LIFE} ticks without drifting, and rains,
 * snows (in a cold land) and strikes as any storm does; while it lasts, Call Lightning has its storm. It wants open sky
 * over the spot, a world with storms (the Overworld or Solmere) and room in the sky (a few cells at once). Without
 * Jaymo's Kingdoms it does nothing and costs nothing.
 */
final class WindCallStorm {
	/** How far you can aim it, how wide the storm is (blocks), how long it stays (ticks), and the cooldown. */
	static final double RANGE = 64.0;
	static final float RADIUS = 55.0F;
	static final int LIFE = 2400, COOLDOWN = 3600;
	/** The hunger it costs. */
	static final float EXHAUSTION = 10.0F;

	private static final @Nullable MethodHandle OVER = find("over", MethodType.methodType(Object.class, ServerLevel.class, double.class,
		double.class, float.class, int.class));
	private static final @Nullable MethodHandle STORMY = find("stormy", MethodType.methodType(boolean.class, Level.class));

	private WindCallStorm() {
	}

	private static @Nullable MethodHandle find(String name, MethodType want) {
		try {
			Class<?> storms = Class.forName("com.jaymoskingdoms.disasters.Storms");
			Class<?> back = name.equals("over") ? Class.forName("com.jaymoskingdoms.disasters.Storm") : want.returnType();
			MethodHandle h = MethodHandles.publicLookup().findStatic(storms, name, want.changeReturnType(back));
			return h.asType(want);
		} catch (ReflectiveOperationException | LinkageError e) {
			return null;
		}
	}

	/** Whether Sneak + B calls the storm now (rather than Zephyr's Breath): Tempest mode, sneaking, with Kingdoms there. */
	static boolean wanted(ServerPlayer player) {
		return OVER != null && player.isShiftKeyDown() && WindModes.tempest(player);
	}

	/** Calls the storm where {@code player} aims; false (nothing spent) if it can't come. */
	static boolean call(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(RANGE));
		HitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 at = hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.containing(at));
		if (!stormy(level) || !level.canSeeSky(top)) {
			refuse(player, "message.jaymospowers.wind.call_storm.no_sky");
			return false;
		}
		Object storm;
		try {
			storm = OVER.invoke(level, at.x, at.z, RADIUS, LIFE);
		} catch (Throwable t) {
			storm = null;
		}
		if (storm == null) {
			refuse(player, "message.jaymospowers.wind.call_storm.full");
			return false;
		}
		player.causeFoodExhaustion(EXHAUSTION);
		// the air rushes up from the spot into the gathering cloud, and the thunder answers from far off
		for (int i = 0; i < 40; i++) {
			double a = i * Math.PI * 2.0 / 40.0;
			level.sendParticles(ParticleTypes.CLOUD, at.x + Math.cos(a) * 3.0, at.y + 0.3, at.z + Math.sin(a) * 3.0, 0, -Math.cos(a) * 0.2, 0.6, -Math.sin(a) * 0.2, 1.0);
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 3.0F, 0.6F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST, SoundSource.PLAYERS, 1.0F, 0.6F);
		com.jaymospowers.core.Shakes.around(level, at, 48.0, 0.8F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.wind.call_storm.called").withStyle(ChatFormatting.AQUA));
		return true;
	}

	private static boolean stormy(Level level) {
		if (STORMY == null) {
			return level.dimension() == Level.OVERWORLD;
		}
		try {
			return (boolean)STORMY.invokeExact(level);
		} catch (Throwable t) {
			return false;
		}
	}

	private static void refuse(ServerPlayer player, String key) {
		player.sendOverlayMessage(Component.translatable(key).withStyle(ChatFormatting.GRAY));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_IDLE_GROUND, SoundSource.PLAYERS, 0.6F, 0.6F);
	}
}
