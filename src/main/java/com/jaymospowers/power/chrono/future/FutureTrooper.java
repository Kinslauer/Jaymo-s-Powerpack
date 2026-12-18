package com.jaymospowers.power.chrono.future;

import com.jaymospowers.rig.Rig;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A Frostborn trooper of the future (Andy: "There should also be frostborn troopers in rigs that fight in the future,
 * causing a three pronged battle between them the androids and zombie warrior born"). A Frostborn in a whole Rig, in
 * squads ({@link FutureMachines#check}), at war with the androids, the mechs and the Warrior-born dead; the androids
 * and the dead fight them back and fight each other. They keep their distance and fire the Rig's palm blast, and fall
 * slowly on their thrusters. They shoot players on sight too (Andy: hostile to everyone), and whoever hurts one draws
 * the whole squad. They fight the Omens (the city's own last pilots) as well, and the Omens fight them back.
 * <p>The Rig they wear stays on them (it doesn't drop); a beaten trooper leaves some Rig Salvage, the same as the
 * Dead Rigs in the ruins, which are troopers who fell.
 * <p>This is the trooper's old body, made only without MCA (or Jaymo's Kingdoms): with them every trooper is one of MCA's
 * people of the Frostborn blood, driven the same way by {@link FutureTroopers}.
 */
public class FutureTrooper extends PathfinderMob implements RangedAttackMob {
	static final double HEALTH = 34.0, DAMAGE = 4.0, SPEED = 0.3, FOLLOW = 40.0;
	/** The palm blast: how far, how hard, how often (ticks, slowest and fastest), and the knockback. */
	static final float BLAST_RANGE = 18.0F, BLAST_DAMAGE = 5.0F, BLAST_KNOCKBACK = 0.6F;
	static final int BLAST_MIN = 30, BLAST_MAX = 50;
	/** The thrusters catch a fall faster than this (blocks a tick). */
	static final double FALL_CAP = -0.28;
	/** The share of troopers in Hail plate. */
	static final float HAIL_SHARE = 0.8F;
	/** What a beaten trooper leaves: Rig Salvage, this many at most, this often. */
	static final float SALVAGE_CHANCE = 0.35F;
	static final int SALVAGE_MAX = 2;
	/** How often it looks for a target. */
	static final int SCAN_EVERY = 10;

	public FutureTrooper(EntityType<? extends FutureTrooper> type, Level level) {
		super(type, level);
		this.xpReward = 12;
	}

	public static AttributeSupplier.Builder createAttributes() {
		// the Rig's own pieces give its armour, as on a player
		return PathfinderMob.createMobAttributes()
			.add(Attributes.MAX_HEALTH, HEALTH)
			.add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.FOLLOW_RANGE, FOLLOW)
			.add(Attributes.KNOCKBACK_RESISTANCE, 0.2);
	}

	/** Who a trooper fights on sight (players besides): the androids and their mechs, the Omens, and the dead. */
	static boolean hostileTo(LivingEntity entity) {
		return entity.isAlive() && (FutureAndroids.is(entity) || entity instanceof FutureMech && !(entity instanceof FutureRig) || entity instanceof FutureOmen
			|| entity instanceof Zombie || FutureSurvivors.tagged(entity) || com.jaymospowers.compat.ButterfingersCompat.combatMachine(entity));
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new RangedAttackGoal(this, 1.0, BLAST_MIN, BLAST_MAX, BLAST_RANGE));
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.7));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 16.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		// whoever hurts one draws its squad; a trooper's stray blast doesn't turn another on it
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this, FutureTrooper.class).setAlertOthers(FutureTrooper.class));
		// (players on sight, but not one strapped down in their lab or one of their own recruits: FutureWakeups)
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
			(target, level) -> !(target instanceof Player p) || !FutureWakeups.strapped(p) && !FutureWakeups.recruit(p)));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, SCAN_EVERY, true, false,
			(target, level) -> hostileTo(target)));
	}

	/**
	 * Sent out by {@link FutureMachines}: the whole Rig, worn and kept. Most wear the Frostborn's own white Hail plate
	 * (Andy: "the future frostborn should primarily use Hail Rigs"); the rest the standard suit.
	 */
	public void outfit() {
		FutureTroopers.outfit(this, getRandom());
	}

	/** The palm blast, the Rig's own: an instant beam from the right palm. */
	@Override
	public void performRangedAttack(LivingEntity target, float power) {
		if (level() instanceof ServerLevel level) {
			FutureTroopers.blast(level, this, target);
		}
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 motion = getDeltaMovement();
		if (!onGround() && !isInWater() && motion.y < FALL_CAP) {
			// the thrusters catch the fall: a flame under each boot
			setDeltaMovement(motion.x, FALL_CAP, motion.z);
			resetFallDistance();
			if (this.tickCount % 2 == 0) {
				level.sendParticles(ParticleTypes.FLAME, getX(), getY() - 0.1, getZ(), 2, 0.15, 0.0, 0.15, 0.01);
			}
		}
	}

	@Override
	protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
		super.dropCustomDeathLoot(level, source, killedByPlayer);
		if (getRandom().nextFloat() < SALVAGE_CHANCE) {
			spawnAtLocation(level, new ItemStack(Rig.SALVAGE, 1 + getRandom().nextInt(SALVAGE_MAX)));
		}
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1.0, getZ(), 16, 0.3, 0.6, 0.3, 0.2);
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return distance > 128.0 * 128.0;
	}
}
