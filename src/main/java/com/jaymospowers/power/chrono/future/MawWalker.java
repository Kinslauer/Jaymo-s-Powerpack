package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PlayerRideableJumping;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The prototype walker of the Maw's holdouts (Z Fighter's beat sheet, Y4; Andy, 2026-12-02: "maybe one prototype walker"; his
 * picks, 2026-12-09): an unfinished frame from before the Omens, built for a parade that never happened, kept running on
 * salvage in the base nearest the pad ({@link MawHoldouts}). It stands at its scaffold, bare grey plate patched with Maw scrap
 * and the parade's bunting still on its shoulders (our android mech model, in its own build, a frame's size).
 * <p>
 * When the dead or the androids come at its base, their best pilot (a holdout named by MCA, {@link MawHoldouts#PILOT_TAG})
 * climbs in and it fights: the dead, the androids and their mechs, never the living unless they hit it. With nothing left to
 * fight for {@link #CALM_TICKS} it walks back to its scaffold and the pilot climbs down. A player the holdouts trust with their
 * lives ({@link FutureSurvivorMachines#ARMS}) may climb in and pilot it themselves; a jump turns its guns on the foe they look
 * at. Beaten, it is a wreck; they have a new one standing in {@link MawHoldouts#REBUILD} ticks.
 */
public class MawWalker extends FutureRig implements PlayerRideableJumping {
	/** Its own build of the android mech's skins (AndroidMechModel's "prototype"). */
	static final int BUILD = 6;
	/** It is weaker than the giant rigs: a prototype. */
	static final double HEALTH = 300.0;
	/** It keeps this near its scaffold unless a player pilots it; a pilot comes aboard from this near. */
	static final double LEASH = 40.0, BOARD_NEAR = 16.0;
	/** With nothing to fight this long (ticks), its pilot climbs down at the scaffold. */
	static final int CALM_TICKS = 600;
	/** Where its pilot sits (a share of its height), and how far a player pilot's jump looks for a foe. */
	static final double SEAT = 0.82, PILOT_REACH = 40.0;
	/** Its walk home and in a fight. */
	static final double HOME_SPEED = 0.8;

	/** On the walker: its scaffold (where it stands and comes back to). */
	public static final AttachmentType<BlockPos> DOCK = AttachmentRegistry.create(JaymosPowers.id("maw_walker_dock"),
		builder -> builder.persistent(BlockPos.CODEC));

	private int calm;
	private @Nullable LivingEntity chosen, wanted;

	public MawWalker(EntityType<? extends MawWalker> type, Level level) {
		super(type, level);
		this.xpReward = 0;
	}

	public static AttributeSupplier.Builder createWalkerAttributes() {
		return FutureRig.createRigAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.STEP_HEIGHT, 1.5);
	}

	@Override
	public int build() {
		return BUILD;
	}

	@Override
	protected boolean barShown() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	/** What it fights: the dead, the androids, and their mechs (not the rigs, not another walker). */
	static boolean foe(LivingEntity e) {
		return e.isAlive() && (e instanceof Zombie || FutureAndroids.is(e) || e instanceof FutureMech && !(e instanceof FutureRig));
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 24.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<Mob>(this, Mob.class, 10, true, false, (e, level) -> foe(e)));
	}

	private @Nullable BlockPos dock() {
		return this.getAttached(DOCK);
	}

	/** With nobody at its controls it fights nothing: the foe it would have is held until its pilot is aboard. */
	@Override
	public void setTarget(@Nullable LivingEntity target) {
		if (target != null && this.getPassengers().isEmpty()) {
			this.wanted = target;
			super.setTarget(null);
			return;
		}
		super.setTarget(target);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.getControllingPassenger() instanceof Player) {
			// a player at the controls: it fights only what they turned it on
			this.setTarget(this.chosen != null && this.chosen.isAlive() && foe(this.chosen) ? this.chosen : null);
			this.calm = 0;
			return;
		}
		this.chosen = null;
		BlockPos dock = dock();
		Vec3 home = dock == null ? this.position() : Vec3.atBottomCenterOf(dock);
		LivingEntity target = this.getTarget();
		if (target == null && this.wanted != null) {
			LivingEntity foe = this.wanted;
			if (!foe.isAlive() || foe.level() != level || foe.distanceToSqr(home) > LEASH * LEASH) {
				this.wanted = null;
				return;
			}
			// something to fight and nobody aboard: its pilot comes running and climbs in
			Mob pilot = pilot(level);
			if (pilot == null) {
				this.wanted = null;
				return;
			}
			this.calm = 0;
			if (pilot.distanceTo(this) > 3.0) {
				pilot.getNavigation().moveTo(this, 1.2);
				return;
			}
			pilot.startRiding(this, true, true);
			this.playSound(SoundEvents.IRON_DOOR_CLOSE, 2.0F, 0.5F);
			this.wanted = null;
			this.setTarget(foe);
			return;
		}
		if (target != null && (!target.isAlive() || target.distanceToSqr(home) > LEASH * LEASH)) {
			this.setTarget(null);
			target = null;
		}
		if (target != null) {
			this.calm = 0;
			return;
		}
		this.calm++;
		if (this.distanceToSqr(home) > 4.0) {
			if (this.getNavigation().isDone() && !this.getPassengers().isEmpty()) {
				this.getNavigation().moveTo(home.x, home.y, home.z, HOME_SPEED);
			}
		} else if (this.calm > CALM_TICKS && !this.getPassengers().isEmpty()) {
			// back at the scaffold: the pilot climbs down
			this.ejectPassengers();
			this.playSound(SoundEvents.IRON_DOOR_OPEN, 1.5F, 0.6F);
		}
	}

	/** The holdout who flies it: the named pilot if near, else any of its base's people near. */
	private @Nullable Mob pilot(ServerLevel level) {
		Mob best = null;
		double bestD = BOARD_NEAR * BOARD_NEAR;
		for (Mob m : level.getEntitiesOfClass(Mob.class, this.getBoundingBox().inflate(BOARD_NEAR), FutureSurvivors::tagged)) {
			if (!m.isAlive() || m.isPassenger()) {
				continue;
			}
			double d = m.distanceToSqr(this) * (m.entityTags().contains(MawHoldouts.PILOT_TAG) ? 0.1 : 1.0);
			if (d < bestD) {
				bestD = d;
				best = m;
			}
		}
		if (best != null) {
			best.addTag(MawHoldouts.PILOT_TAG);
		}
		return best;
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (this.isVehicle() || player.isSecondaryUseActive() || hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (!(player instanceof ServerPlayer sp)) {
			return InteractionResult.SUCCESS;
		}
		if (FutureSurvivors.trust(sp) < FutureSurvivorMachines.ARMS || FutureSurvivors.marked(sp)) {
			sp.sendOverlayMessage(Component.translatable("message.jaymospowers.maw.walker_not_yours").withStyle(ChatFormatting.GRAY));
			return InteractionResult.FAIL;
		}
		sp.stopRiding();
		sp.startRiding(this);
		this.playSound(SoundEvents.IRON_DOOR_CLOSE, 2.0F, 0.5F);
		return InteractionResult.SUCCESS;
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		return this.getFirstPassenger() instanceof Player player ? player : null;
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction moveFunction) {
		moveFunction.accept(passenger, this.getX(), this.getY() + this.getBbHeight() * SEAT, this.getZ());
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		Vec3 side = Vec3.directionFromRotation(0.0F, this.getYRot() + 90.0F).scale(this.getBbWidth() * 0.5 + 1.2);
		return this.position().add(side);
	}

	@Override
	public void travel(Vec3 input) {
		if (this.getControllingPassenger() instanceof Player pilot && this.isAlive()) {
			this.setYRot(pilot.getYRot());
			this.yRotO = this.getYRot();
			this.setXRot(pilot.getXRot() * 0.5F);
			this.yBodyRot = this.getYRot();
			this.yHeadRot = this.getYRot();
			this.setSpeed((float) this.getAttributeValue(Attributes.MOVEMENT_SPEED));
			float forward = pilot.zza < 0.0F ? pilot.zza * 0.5F : pilot.zza;
			super.travel(new Vec3(pilot.xxa * 0.5F, input.y, forward));
			return;
		}
		// nobody aboard: it stands where it is
		super.travel(this.getPassengers().isEmpty() ? new Vec3(0.0, input.y, 0.0) : input);
	}

	/** Its pilot's jump: its guns on the foe they look at (or the nearest ahead). */
	@Override
	public void onPlayerJump(int jumpAmount) {
		if (!(this.level() instanceof ServerLevel level) || !(this.getControllingPassenger() instanceof Player pilot)) {
			return;
		}
		Vec3 eye = pilot.getEyePosition(), look = pilot.getLookAngle();
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(PILOT_REACH), MawWalker::foe)) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double along = to.dot(look);
			if (along <= 0.0) {
				continue;
			}
			double score = to.subtract(look.scale(along)).length() * 3.0 + along * 0.2;
			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}
		this.chosen = best;
		if (best != null) {
			this.playSound(SoundEvents.ANVIL_LAND, 0.6F, 1.6F);
		}
	}

	@Override
	public boolean canJump() {
		return true;
	}

	@Override
	public void handleStartJump(int jumpScale) {
	}

	@Override
	public void handleStopJump() {
	}

	/** Its pilot climbs out of the wreck (they're already down from it); the base starts on a new one. */
	@Override
	protected void climbOut(ServerLevel level) {
		BlockPos dock = dock();
		if (dock != null) {
			MawHoldouts.walkerLost(level, dock);
		}
	}
}
