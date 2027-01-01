package com.jaymospowers.client.wet;

import com.jaymospowers.client.blood.BloodPuddle;
import com.jaymospowers.core.wet.ArmourGrime;
import com.jaymospowers.core.wet.WetParticles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.19.63) Wet weather on the client (Andy: "pooling water on the ground near trees, during rain, and under wet characters
 * like the blood trail", and "subsurface scattering rays underwater"). All of it is only for show, so each client works
 * it out for itself:
 * <ul>
 * <li><b>Drips:</b> anyone who's been in water or rain stays wet for a while after; out of it they drip, and the drops
 * gather into little puddles under them that dry up, leaving a trail of wet spots behind whoever walks off.</li>
 * <li><b>Rain puddles</b> are {@link PuddlesClient}'s: real water lying on the ground, in the open and under the leaves.</li>
 * <li><b>Light shafts:</b> under water by day, beams of sunlight hang down from the surface overhead
 * ({@link LightShaft}).</li>
 * </ul>
 * Also the tooltip of dirty armour ({@link ArmourGrime}).
 */
public final class WetClient {
	/** How long a body stays wet after leaving water, and after leaving the rain (ticks). */
	static final int WET_FROM_WATER = 600, WET_FROM_RAIN = 300;
	/** How far from the camera bodies drip (blocks). */
	static final double DRIP_RANGE = 32.0;
	/** The chance a soaked body drips each tick (falling off as it dries), and a drip's puddle: how big, how long it lies. */
	static final float DRIP_CHANCE = 0.25F, DRIP_SCALE = 0.22F, DRIP_GROW = 0.04F, DRIP_MAX = 0.6F;
	static final int DRIP_LIFE = 500;
	/** Drops falling this close (blocks across) to a drip puddle join it. */
	static final double DRIP_MERGE = 0.45;
	/** A water puddle made by its particle alone: how big it starts and how long it lies. */
	static final int RAIN_LIFE = 1600;
	static final float RAIN_SCALE = 0.45F;
	/** Light shafts: how often one is tried (ticks), how far out (blocks), how many at once, how long they last (ticks). */
	static final int SHAFT_EVERY = 3, SHAFT_RANGE = 14, MAX_SHAFTS = 36, SHAFT_LIFE = 90, SHAFT_LIFE_SPREAD = 80;
	/** How deep (blocks) the surface may be above the camera, and how bright a shaft is at noon. */
	static final int SHAFT_DEPTH = 28;
	static final float SHAFT_BRIGHTNESS = 0.32F;

	private static @Nullable SpriteSet puddleSprites, shaftSprites;
	/** How long each body near the camera stays wet. */
	private static final Map<LivingEntity, Integer> WET = new WeakHashMap<>();
	/** The drip puddles lying now. */
	private static final List<BloodPuddle> DRIPS = new ArrayList<>();
	private static final List<LightShaft> SHAFTS = new ArrayList<>();
	private static @Nullable ClientLevel puddlesIn;

	private WetClient() {
	}

	public static void init() {
		ParticleProviderRegistry registry = ParticleProviderRegistry.getInstance();
		registry.register(WetParticles.PUDDLE, sprites -> {
			puddleSprites = sprites;
			return (options, level, x, y, z, xd, yd, zd, random) -> BloodPuddle.water(level, x, y, z, sprites, RAIN_SCALE, RAIN_LIFE);
		});
		registry.register(WetParticles.LIGHT_SHAFT, sprites -> {
			shaftSprites = sprites;
			return (options, level, x, y, z, xd, yd, zd, random) -> new LightShaft(level, x, y, z, sprites, 8.0, 1.0F, 0.0F, 0.0F,
				SHAFT_BRIGHTNESS, SHAFT_LIFE);
		});
		ClientTickEvents.END_CLIENT_TICK.register(WetClient::tick);
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			ArmourGrime.Grime grime = ArmourGrime.grime(stack);
			if (grime != null && grime.amount() > 0) {
				String how = grime.level() > 0.66F ? "filthy" : grime.level() > 0.33F ? "dirty" : "grubby";
				String what = grime.muddiness() > 0.5F ? "mud" : "dust";
				lines.add(Component.translatable("tooltip.jaymospowers.grime." + how + "." + what).withStyle(ChatFormatting.GOLD));
			}
			int charred = com.jaymospowers.core.wet.Charred.of(stack);
			if (charred > 0) {
				lines.add(Component.translatable("tooltip.jaymospowers.charred." + com.jaymospowers.core.wet.Charred.STAGES[com.jaymospowers.core.wet.Charred.stage(charred)]).withStyle(ChatFormatting.DARK_GRAY));
			}
			int rust = com.jaymospowers.core.wet.Rust.rust(stack);
			if (rust >= com.jaymospowers.core.wet.Rust.SPOTTED) {
				String how = rust >= com.jaymospowers.core.wet.Rust.CORRODED ? "corroded" : rust >= com.jaymospowers.core.wet.Rust.RUSTY ? "rusty" : "spotted";
				lines.add(Component.translatable("tooltip.jaymospowers.rust." + how).withStyle(ChatFormatting.RED));
			}
			net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
			if (level != null && com.jaymospowers.core.wet.Rust.oiled(stack, level.getGameTime())) {
				lines.add(Component.translatable("tooltip.jaymospowers.oiled").withStyle(ChatFormatting.YELLOW));
			}
		});
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		if (level != puddlesIn) {
			DRIPS.clear();
			SHAFTS.clear();
			WET.clear();
			puddlesIn = level;
		}
		Camera camera = minecraft.gameRenderer.mainCamera();
		Vec3 eye = camera.position();
		DRIPS.removeIf(puddle -> !puddle.isAlive());
		SHAFTS.removeIf(shaft -> !shaft.isAlive());
		if (puddleSprites != null) {
			drips(minecraft, level, eye);
		}
		if (shaftSprites != null && level.getGameTime() % SHAFT_EVERY == 0 && camera.getFluidInCamera() == FogType.WATER) {
			shafts(minecraft, level, eye);
		}
	}

	// ---- drips ------------------------------------------------------------------------------------------------------------

	private static void drips(Minecraft minecraft, ClientLevel level, Vec3 eye) {
		RandomSource random = level.getRandom();
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, eye).inflate(DRIP_RANGE), LivingEntity::isAlive)) {
			if (body.isInWater()) {
				WET.put(body, WET_FROM_WATER);
				continue;
			}
			int wet = WET.getOrDefault(body, 0);
			if (body.isInWaterOrRain()) {
				// in the rain: soaking, and the rain itself makes the puddles
				WET.put(body, Math.max(wet, WET_FROM_RAIN));
				continue;
			}
			if (wet <= 0) {
				continue;
			}
			WET.put(body, wet - 1);
			if (wet == 1) {
				WET.remove(body);
			}
			if (random.nextFloat() >= DRIP_CHANCE * wet / (float) WET_FROM_WATER) {
				continue;
			}
			AABB box = body.getBoundingBox();
			double x = Mth.lerp(random.nextDouble(), box.minX, box.maxX);
			double z = Mth.lerp(random.nextDouble(), box.minZ, box.maxZ);
			double y = Mth.lerp(0.2 + random.nextDouble() * 0.6, box.minY, box.maxY);
			level.addParticle(ParticleTypes.FALLING_WATER, x, y, z, 0.0, 0.0, 0.0);
			if (body.onGround()) {
				drip(minecraft, level, x, box.minY + 0.05, z);
			}
		}
	}

	/** A drop off a wet body landing at (x, y, z): into the drip puddle there, or a new one. */
	private static void drip(Minecraft minecraft, ClientLevel level, double x, double y, double z) {
		if (!level.getFluidState(BlockPos.containing(x, y, z)).isEmpty()) {
			return;
		}
		for (BloodPuddle puddle : DRIPS) {
			Vec3 at = puddle.position();
			if (Math.abs(at.x - x) < DRIP_MERGE && Math.abs(at.z - z) < DRIP_MERGE && Math.abs(at.y - y) < 1.0) {
				if (puddle.size() < DRIP_MAX * 1.5F) {
					puddle.feed(DRIP_LIFE, DRIP_GROW);
				}
				return;
			}
		}
		float scale = DRIP_SCALE * (0.8F + level.getRandom().nextFloat() * 0.4F);
		BloodPuddle puddle = BloodPuddle.water(level, x, y, z, puddleSprites, scale, DRIP_LIFE);
		DRIPS.add(puddle);
		minecraft.particleEngine.add(puddle);
	}

	// ---- light shafts -----------------------------------------------------------------------------------------------------

	private static void shafts(Minecraft minecraft, ClientLevel level, Vec3 eye) {
		if (SHAFTS.size() >= MAX_SHAFTS || !level.dimensionType().hasSkyLight()) {
			return;
		}
		float daylight = 1.0F - level.getSkyDarken() / 11.0F;
		if (daylight < 0.2F) {
			return;
		}
		RandomSource random = level.getRandom();
		double x = eye.x + (random.nextDouble() * 2.0 - 1.0) * SHAFT_RANGE;
		double z = eye.z + (random.nextDouble() * 2.0 - 1.0) * SHAFT_RANGE;
		BlockPos.MutableBlockPos pos = BlockPos.containing(x, eye.y, z).mutable();
		if (!level.getFluidState(pos).is(FluidTags.WATER)) {
			return;
		}
		int up = 0;
		while (up < SHAFT_DEPTH && level.getFluidState(pos.move(Direction.UP)).is(FluidTags.WATER)) {
			up++;
		}
		if (up >= SHAFT_DEPTH || !level.canSeeSky(pos)) {
			return;
		}
		double surface = pos.getY() - 0.1;
		// down to somewhere below the camera, not through the sea floor
		int down = 0;
		BlockPos.MutableBlockPos floor = BlockPos.containing(x, eye.y, z).mutable();
		while (down < 12 && level.getFluidState(floor.move(Direction.DOWN)).is(FluidTags.WATER)) {
			down++;
		}
		double length = Math.min(surface - floor.getY() - 1.0, (surface - eye.y) + 4.0 + random.nextDouble() * 8.0);
		if (length < 2.0) {
			return;
		}
		// the beams lean away from the sun: east in the morning, west in the evening
		float day = com.jaymospowers.core.Solar.dayTime(level) / (float) com.jaymospowers.core.Solar.HOME_DAY;
		float lean = Mth.sin(day * Mth.TWO_PI) * 0.35F;
		float width = 0.5F + random.nextFloat() * 1.2F;
		int life = SHAFT_LIFE + random.nextInt(SHAFT_LIFE_SPREAD);
		LightShaft shaft = new LightShaft(level, x, surface, z, shaftSprites, length, width, (float) (-lean * length), 0.0F,
			SHAFT_BRIGHTNESS * daylight * (0.6F + random.nextFloat() * 0.4F), life);
		SHAFTS.add(shaft);
		minecraft.particleEngine.add(shaft);
	}
}
