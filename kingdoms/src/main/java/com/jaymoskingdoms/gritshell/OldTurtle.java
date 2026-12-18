package com.jaymoskingdoms.gritshell;

import com.jaymoskingdoms.beasts.ActingMonster;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;

/**
 * The old turtle (the mod's TurtleLegacy, which it never let spawn): the gritshell's older, smaller-hearted kind, slow on
 * its feet, that bites whoever comes near. Andy's pick: it lives only on the Verdant World, rarely
 * ({@link Gritshells#OLD_TURTLE_WEIGHT}), never two close together.
 */
public class OldTurtle extends ActingMonster {
	static final double HEALTH = 40.0, BITE = 2.0, SPEED = 0.2, FOLLOW = 48.0, BITE_RANGE = 5.0;
	static final int BITE_TICKS = 17, BITE_HIT = 15, BITE_COOLDOWN = 30, APART = 48;
	static final String ATTACK = "attack";
	private static final String[] ACTIONS = {ATTACK};

	private int cooldown;

	public OldTurtle(EntityType<? extends OldTurtle> type, net.minecraft.world.level.Level level) {
		super(type, level);
		this.xpReward = 10;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, BITE)
			.add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.ATTACK_KNOCKBACK, 0.0)
			.add(Attributes.STEP_HEIGHT, 1.0);
	}

	@Override
	protected String[] actions() {
		return ACTIONS;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Gritshell.Chase(this, () -> true, this::acting));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(2, new HurtByTargetGoal(this).setAlertOthers(OldTurtle.class, Gritshell.class));
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		this.cooldown--;
		LivingEntity target = this.getTarget();
		if (this.acting(ATTACK) && this.actionRun() == BITE_HIT && target != null && this.distanceTo(target) <= BITE_RANGE) {
			this.doHurtTarget(level, target);
			level.playSound(null, this.blockPosition(), SoundEvents.PHANTOM_BITE, SoundSource.HOSTILE, 1.0F, 0.8F + this.random.nextFloat() * 0.3F);
		}
		if (!this.acting() && this.cooldown <= 0 && target != null
			&& this.distanceTo(target) <= this.getBbWidth() * 0.5 + target.getBbWidth() * 0.5 + 1.5) {
			this.cooldown = BITE_COOLDOWN;
			this.act(ATTACK, BITE_TICKS);
		}
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(SoundEvents.IRON_GOLEM_STEP, 1.0F, 0.7F);
	}

	@Override
	protected float loadingHint() {
		return this.moveDist + 2.0F;
	}

	@Override
	public int getMaxHeadYRot() {
		return 25;
	}

	@Override
	public int getMaxHeadXRot() {
		return 20;
	}

	/** Natural spawns: on the ground, in the light or not, and never within {@link #APART} of another. */
	public static boolean checkSpawn(EntityType<OldTurtle> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos,
		RandomSource random) {
		return level.getBlockState(pos.below()).isValidSpawn(level, pos.below(), type)
			&& level.getEntitiesOfClass(OldTurtle.class, new AABB(pos).inflate(APART)).isEmpty();
	}
}
