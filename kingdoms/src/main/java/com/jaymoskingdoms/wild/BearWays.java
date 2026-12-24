package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Primal's bear ways (Andy's picks {@code ot_honey} and {@code ot_worn}), on the pack's bears:
 * <ul>
 * <li><b>Honey and berries.</b> A hungry bear goes for a beehive or a nest that's full of honey ({@link #HIVE_LOOK}): it
 * tears it down, the bees come out after it, and it's fed as by a kill. Between meals it strips ripe berry bushes. A lit
 * campfire by either ({@link #guarded}) keeps it off. Polar bears don't bother.</li>
 * <li><b>Worn out.</b> A bear slows as it's hurt, and under {@link #WORN} of its health it goes down on its side and sleeps
 * till it's mended ({@link #MENDED}). Struck when it's part mended, it gets up again. Not our grizzly, which only gets worse.</li>
 * </ul>
 */
public final class BearWays {
	static final int STEP_EVERY = 20, LOOK_EVERY = 100;
	/** How far it finds a hive and a bush (blocks), its pace there, how long it tries (ticks). */
	static final int HIVE_LOOK = 24, BUSH_LOOK = 10, TRIP = 400;
	static final double PACE = 1.0, REACH = 2.2;
	/** After a bush it leaves the rest be this long (ticks), and mends this much. */
	static final long SNACK = 20L * 90;
	static final float BERRY_MENDS = 2.0F;
	/** A lit campfire this near a hive or a bush (blocks across, up and down) guards it. */
	static final int FIRE_NEAR = 5, FIRE_UP = 3;
	/** Shares of its health: it slows, it goes down, a blow gets it back up, it's mended. */
	static final float SLOWS = 0.5F, WORN = 0.2F, ROUSED = 0.35F, MENDED = 0.6F;
	/** It sleeps back this share of its health every {@link #STEP_EVERY} ticks. */
	static final float SLEEP_MENDS = 0.005F;
	static final double SLOWEST = -0.45;

	private static final Identifier SLOWED = JaymosKingdoms.id("bear_worn");
	private static final Map<Mob, Long> SNACKED = new WeakHashMap<>();

	private BearWays() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BearWays::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Mob bear && Postures.held(bear) && Nature.is(bear, Nature.BEARS) && Postures.kind(bear) == Postures.Kind.DOWN
				&& bear.getHealth() >= bear.getMaxHealth() * ROUSED && source.getEntity() instanceof LivingEntity by) {
				Postures.release(bear);
				if (!(by instanceof Player p && (p.isCreative() || p.isSpectator()))) {
					ROUSED_BY.put(bear, by);
				}
			}
		});
	}

	/** Who struck a sleeping one: it goes for them once it's up. */
	private static final Map<Mob, LivingEntity> ROUSED_BY = new WeakHashMap<>();

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % STEP_EVERY != 0) {
			return;
		}
		for (Mob bear : Nature.of(Nature.BEARS)) {
			if (bear.level() instanceof ServerLevel level) {
				worn(level, bear);
			}
		}
		if (t % LOOK_EVERY == 0) {
			for (Mob bear : Nature.of(Nature.HONEY_EATERS)) {
				if (bear.level() instanceof ServerLevel level) {
					forage(level, bear);
				}
			}
		}
	}

	// ---- honey and berries -------------------------------------------------------------------------------------------

	static void forage(ServerLevel level, Mob bear) {
		if (!Nature.free(bear) || Trips.on(bear) || bear.hasAttached(WildYear.DEN) || bear.isSleeping() || FedPredators.fed(bear)
			|| !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}
		BlockPos hive = level.getPoiManager().findClosest(type -> type.is(PoiTypeTags.BEE_HOME), p -> full(level, p) && !guarded(level, p),
			bear.blockPosition(), HIVE_LOOK, PoiManager.Occupancy.ANY).orElse(null);
		if (hive != null) {
			// (a nest may hang well over its head: it rears up to it)
			BlockPos under = hive;
			for (int i = 0; i < 4 && level.getBlockState(under.below()).getCollisionShape(level, under.below()).isEmpty(); i++) {
				under = under.below();
			}
			Trips.go(bear, Vec3.atBottomCenterOf(under), REACH, PACE, TRIP, () -> raid(level, bear, hive));
			return;
		}
		if (level.getGameTime() - SNACKED.getOrDefault(bear, Long.MIN_VALUE / 2) < SNACK) {
			return;
		}
		BlockPos bush = Trips.nearest(bear.blockPosition(), BUSH_LOOK, 3, p -> ripe(level, p));
		if (bush != null && !guarded(level, bush)) {
			Trips.go(bear, Vec3.atBottomCenterOf(bush), REACH, PACE, TRIP, () -> strip(level, bear, bush));
		}
	}

	private static boolean full(ServerLevel level, BlockPos pos) {
		if (!Loaded.made(level, pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		return state.is(BlockTags.BEEHIVES) && level.getBlockEntity(pos) instanceof BeehiveBlockEntity && BeehiveBlockEntity.getHoneyLevel(state) >= 5;
	}

	private static boolean ripe(ServerLevel level, BlockPos pos) {
		if (!Loaded.made(level, pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		return state.is(Blocks.SWEET_BERRY_BUSH) && state.getValue(SweetBerryBushBlock.AGE) >= 2;
	}

	/** Whether a lit campfire keeps bears off {@code pos}. */
	public static boolean guarded(LevelReader level, BlockPos pos) {
		return Trips.nearest(pos, FIRE_NEAR, FIRE_UP, p -> Loaded.made(level, p) && CampfireBlock.isLitCampfire(level.getBlockState(p))) != null;
	}

	private static void raid(ServerLevel level, Mob bear, BlockPos hive) {
		if (!full(level, hive) || guarded(level, hive) || !(level.getBlockEntity(hive) instanceof BeehiveBlockEntity bees)) {
			return;
		}
		bees.emptyAllLivingFromHive(null, level.getBlockState(hive), BeehiveBlockEntity.BeeReleaseStatus.EMERGENCY);
		// (a hive someone made falls down as itself; a wild nest is torn apart)
		level.destroyBlock(hive, true, bear);
		level.sendParticles(ParticleTypes.FALLING_HONEY, hive.getX() + 0.5, hive.getY() + 0.5, hive.getZ() + 0.5, 20, 0.4, 0.4, 0.4, 0.0);
		level.playSound(null, bear.getX(), bear.getY(), bear.getZ(), SoundEvents.HONEY_DRINK.value(), SoundSource.NEUTRAL, 1.0F, 0.6F);
		for (Bee bee : level.getEntitiesOfClass(Bee.class, new AABB(hive).inflate(8.0), Bee::isAlive)) {
			bee.setTarget(bear);
			bee.setStayOutOfHiveCountdown(400);
		}
		FedPredators.feed(bear);
	}

	private static void strip(ServerLevel level, Mob bear, BlockPos bush) {
		if (!ripe(level, bush)) {
			return;
		}
		level.playSound(null, bush, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F, 0.7F);
		level.setBlock(bush, level.getBlockState(bush).setValue(SweetBerryBushBlock.AGE, 1), 2);
		SNACKED.put(bear, level.getGameTime());
		bear.heal(BERRY_MENDS);
		WildYear.ate(bear, bush);
	}

	// ---- worn out ----------------------------------------------------------------------------------------------------

	static void worn(ServerLevel level, Mob bear) {
		if (bear instanceof Grizzly || !bear.isAlive() || bear.hasAttached(WildYear.DEN)) {
			return;
		}
		float share = bear.getHealth() / bear.getMaxHealth();
		slow(bear, share);
		Postures.Kind kind = Postures.kind(bear);
		if (kind == Postures.Kind.DOWN) {
			bear.heal(bear.getMaxHealth() * SLEEP_MENDS);
			if (share >= MENDED || bear.isInWater() || !bear.onGround()) {
				Postures.release(bear);
				return;
			}
			Postures.hold(bear, Postures.Kind.DOWN, STEP_EVERY * 2);
			if (level.getRandom().nextInt(4) == 0) {
				level.playSound(null, bear.getX(), bear.getY(), bear.getZ(), SoundEvents.FOX_SLEEP, SoundSource.NEUTRAL, 1.0F, 0.4F);
			}
			return;
		}
		LivingEntity by = kind == null ? ROUSED_BY.remove(bear) : null;
		if (by != null && by.isAlive() && by.level() == level && by.distanceTo(bear) < 24.0F) {
			bear.setTarget(by);
		}
		if (kind == null && share < WORN && bear.onGround() && !bear.isInWater() && !bear.isPassenger() && !bear.isVehicle() && !bear.isNoAi()
			&& !DeathRoll.held(bear)) {
			Postures.hold(bear, Postures.Kind.DOWN, STEP_EVERY * 2);
			level.playSound(null, bear.getX(), bear.getY(), bear.getZ(), SoundEvents.POLAR_BEAR_AMBIENT, SoundSource.NEUTRAL, 1.0F, 0.5F);
		}
	}

	private static void slow(Mob bear, float share) {
		AttributeInstance speed = bear.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (share >= SLOWS) {
			speed.removeModifier(SLOWED);
			return;
		}
		double by = SLOWEST * (1.0 - Math.max(0.0, share - WORN) / (SLOWS - WORN));
		@Nullable AttributeModifier had = speed.getModifier(SLOWED);
		if (had == null || Math.abs(had.amount() - by) > 0.02) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(SLOWED, by, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
