package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.disasters.Storms;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.spell.summon.SummonedEntities;
import net.spell_engine.api.spell.summon.SummonedEntityConfig;
import net.spell_power.api.SpellSchools;
import org.jspecify.annotations.Nullable;

/**
 * A storm elemental that no player called (rows N4 and N1), the Storm Elemental's own body and looks
 * ({@link StormElementalEntity}, drawn by its renderer), in one of two ways:
 * <ul>
 * <li><b>Wild</b>: now and then ({@link #SPAWN_CHANCE} each {@link #SPAWN_EVERY} ticks) a thunderstorm of the storm fronts
 * ({@code disasters.Storms}) that someone stands under in the open leaves one drifting under it, {@link #SPAWN_MIN} to
 * {@link #SPAWN_MAX} blocks from them, with a bolt from the sky where it forms; never two within {@link #APART} blocks, and
 * never on Peaceful. It drifts with the wind while it has no foe, goes for anyone (not in creative) it sees within
 * {@link #SIGHT} blocks and whoever strikes it, and casts Lightning Bolt at them. It is a monster, so guards fight it.
 * It holds together only while the storm does: once the thunder over it has passed ({@link #PASSED}) it comes apart.</li>
 * <li><b>Called</b> by a storm mage of the people ({@link StormMages}, their Storm Elemental): it forms beside them and
 * fights their foes for {@link #CALLED_LIFE} ticks, then comes apart; it never outlives its mage, and it isn't kept over
 * a restart.</li>
 * </ul>
 * Spell Engine only, as the Storm Elemental is.
 */
public class WildStormElemental extends StormElementalEntity implements Enemy {
	/** Its health, speed, blow and lightning spell power (a little tougher than a called one, for it fights alone). */
	static final double HEALTH = 36.0, SPEED = 0.25, DAMAGE = 4.0, FOLLOW = 32.0, POWER = 6.0;
	/** How far it sees a foe, how near it keeps to one, and how often it casts (ticks). */
	static final double SIGHT = 16.0, KEEP = 8.0;
	static final int CAST_EVERY = 40;
	/** The thunder over it below which the storm has passed (Storms.thunder, 0..1). */
	static final float PASSED = 0.15F;
	/** The thunder someone must stand under for a wild one to form near them, and how hard the wind drifts it. */
	static final float THUNDER = 0.6F;
	static final double DRIFT = 0.04;
	/** Spawning: how often it's tried (ticks), the chance each try for each player under a thunderstorm, and where. */
	static final int SPAWN_EVERY = 200;
	static final float SPAWN_CHANCE = 0.03F;
	static final double SPAWN_MIN = 16.0, SPAWN_MAX = 32.0, APART = 96.0;
	/** How long a mage's elemental stays (ticks): the spell's 30 seconds. */
	static final int CALLED_LIFE = 600;
	private static final String CALLED_KEY = "StormMageCalled";

	public static EntityType<WildStormElemental> TYPE;

	/** Each mage's elemental now. */
	private static final Map<UUID, WildStormElemental> CALLED = new HashMap<>();

	/** The mage who called it, their foes, and when it goes; null caller: a wild one. */
	private @Nullable PathfinderMob caller;
	private Predicate<LivingEntity> callerFoe = e -> false;
	private long until;
	private boolean called;

	public WildStormElemental(EntityType<? extends WildStormElemental> type, Level level) {
		super(type, level);
		this.xpReward = 10;
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, StormSpells.id("wild_storm_elemental"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<WildStormElemental>of(WildStormElemental::new, MobCategory.MONSTER)
			.sized(0.8F, 1.9F).clientTrackingRange(8).updateInterval(3).build(key));
		SummonedEntities.registerAttributes(StormSpells.id("wild_storm_elemental"), TYPE, id -> config());
		StormMages.elemental = WildStormElemental::call;
		ServerTickEvents.END_SERVER_TICK.register(WildStormElemental::spawnTick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> CALLED.clear());
	}

	private static SummonedEntityConfig.Entry config() {
		SummonedEntityConfig.Entry entry = new SummonedEntityConfig.Entry();
		entry.common = new SummonedEntityConfig.CommonAttributes(HEALTH, SPEED, DAMAGE);
		entry.common.follow_range = FOLLOW;
		if (entry.custom == null) {
			entry.custom = new java.util.ArrayList<>();
		}
		entry.custom.add(new SummonedEntityConfig.CustomAttribute(SpellSchools.LIGHTNING.id.toString(), POWER));
		return entry;
	}

	// ---- forming ----------------------------------------------------------------------------------------------------

	/** Now and then, a wild one under a thunderstorm near someone standing in the open. */
	private static void spawnTick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (level.getGameTime() % SPAWN_EVERY != 0 || level.getDifficulty() == Difficulty.PEACEFUL) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || Storms.thunder(level, player.getX(), player.getZ()) < THUNDER
				|| !level.canSeeSky(player.blockPosition().above()) || level.getRandom().nextFloat() >= SPAWN_CHANCE
				|| !level.getEntitiesOfClass(WildStormElemental.class, player.getBoundingBox().inflate(APART), e -> !e.called).isEmpty()) {
				continue;
			}
			double a = level.getRandom().nextDouble() * Math.PI * 2.0, d = Mth.lerp(level.getRandom().nextDouble(), SPAWN_MIN, SPAWN_MAX);
			BlockPos column = BlockPos.containing(player.getX() + Math.cos(a) * d, player.getY(), player.getZ() + Math.sin(a) * d);
			// (isLoaded is also true of land still being made, and reading that waits on the server thread)
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.canSeeSky(top) || !level.getFluidState(top.below()).isEmpty() && !level.getBlockState(top.below()).isSolid()) {
				continue;
			}
			WildStormElemental e = TYPE.create(level, EntitySpawnReason.EVENT);
			if (e != null) {
				e.snapTo(Vec3.atBottomCenterOf(top), level.getRandom().nextFloat() * 360.0F, 0.0F);
				level.addFreshEntity(e);
				e.form(level);
			}
		}
	}

	/**
	 * A storm mage's Storm Elemental ({@link StormMages}): forms beside {@code mage} to fight {@code foe}; false if the mage
	 * still has one.
	 */
	static boolean call(ServerLevel level, PathfinderMob mage, LivingEntity foe, Predicate<LivingEntity> isFoe) {
		WildStormElemental had = CALLED.get(mage.getUUID());
		if (had != null && had.isAlive()) {
			return false;
		}
		WildStormElemental e = TYPE.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (e == null) {
			return false;
		}
		Vec3 side = mage.getLookAngle().multiply(1.0, 0.0, 1.0).yRot((float)Math.PI / 2.0F);
		side = side.lengthSqr() < 1.0E-4 ? new Vec3(1.5, 0.0, 0.0) : side.normalize().scale(1.5);
		e.snapTo(mage.position().add(side), mage.getYRot(), 0.0F);
		e.caller = mage;
		e.callerFoe = isFoe;
		e.called = true;
		e.until = level.getGameTime() + CALLED_LIFE;
		e.setTarget(foe);
		level.addFreshEntity(e);
		e.form(level);
		CALLED.put(mage.getUUID(), e);
		return true;
	}

	/** It forms: a bolt from the sky where it stands, a flash at its core, a ring on the ground. */
	private void form(ServerLevel level) {
		StormFx.strike(level, position(), 14.0F);
		StormFx.flash(level, corePosition(), 1.2F);
		StormFx.ring(level, position().add(0.0, 0.15, 0.0), 1.8F);
		level.playSound(null, getX(), getY(), getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 0.8F, 1.4F);
	}

	// ---- its life ---------------------------------------------------------------------------------------------------

	@Override
	public void tick() {
		super.tick();
		if (isRemoved() || !(level() instanceof ServerLevel level)) {
			return;
		}
		if (this.called && (this.caller == null || !this.caller.isAlive() || this.caller.level() != level || level.getGameTime() >= this.until)) {
			// its time is up, or its mage is gone
			goApart(level);
			return;
		}
		if (!this.called && this.tickCount % 20 == 0 && Storms.thunder(level, getX(), getZ()) < PASSED) {
			// the storm has passed on: it comes apart
			goApart(level);
			return;
		}
		if (this.tickCount % THINK_EVERY == 0) {
			hunt(level);
		}
		LivingEntity target = getTarget();
		if (target != null && this.tickCount % CAST_EVERY == 0 && distanceTo(target) <= SIGHT && getSensing().hasLineOfSight(target)) {
			getLookControl().setLookAt(target, 30.0F, 30.0F);
			float power = this.called && this.caller != null ? StormMages.power(this.caller) : (float)POWER;
			StormMages.bolt(level, this, target, StormMages.BOLT * power, StormMages.BOLT_SHOCK, StormMages.BOLT_JUMPS, StormMages.BOLT_JUMP, 1.0F,
				this::foe);
			onSpellReleased(0, 10);
		}
	}

	/** Its foe: the one it has while it can still see it, else the nearest it sees, else (wild, idle) it drifts on the wind. */
	private void hunt(ServerLevel level) {
		LivingEntity target = getTarget();
		if (target != null && (!target.isAlive() || !foe(target) || distanceTo(target) > SIGHT * 2.0)) {
			target = null;
			setTarget(null);
		}
		if (target == null) {
			LivingEntity hurtBy = getLastHurtByMob();
			if (hurtBy != null && hurtBy.isAlive() && foe(hurtBy)) {
				target = hurtBy;
			} else {
				target = level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(SIGHT), e -> foe(e) && getSensing().hasLineOfSight(e))
					.stream().min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
			}
			if (target != null) {
				setTarget(target);
			}
		}
		if (target != null) {
			if (distanceTo(target) > KEEP) {
				getNavigation().moveTo(target, 1.0);
			} else {
				getNavigation().stop();
			}
		} else if (this.called && this.caller != null && distanceTo(this.caller) > KEEP) {
			getNavigation().moveTo(this.caller, 1.1);
		} else if (!this.called) {
			float wind = Storms.windAngle();
			setDeltaMovement(getDeltaMovement().add(Math.cos(wind) * DRIFT, 0.0, Math.sin(wind) * DRIFT));
		}
	}

	/** Whom it fights: wild, anyone in sight not in creative and whoever strikes it; called, its mage's foes. */
	private boolean foe(LivingEntity e) {
		if (e == this || !e.isAlive() || e instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return false;
		}
		if (this.called) {
			return e != this.caller && (this.callerFoe.test(e) || e == getLastHurtByMob());
		}
		return e instanceof Player || e == getLastHurtByMob();
	}

	private void goApart(ServerLevel level) {
		vanish(level);
		if (this.caller != null) {
			CALLED.remove(this.caller.getUUID(), this);
		}
		discard();
	}

	/** It can be struck, as any foe can (a summon of Spell Engine's isn't unless its spell says so). */
	@Override
	public boolean isAttackableSummon() {
		return true;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return !this.called;
	}

	@Override
	public void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean(CALLED_KEY, this.called);
	}

	@Override
	public void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		if (input.getBooleanOr(CALLED_KEY, false)) {
			// a mage's elemental isn't kept: its mage's fight is long over
			this.called = true;
			this.caller = null;
		}
	}
}
