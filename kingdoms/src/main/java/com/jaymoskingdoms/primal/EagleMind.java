package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.Armory;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.world.animals.ShyDeer;
import com.jaymoskingdoms.wild.FedPredators;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * An eagle's wits and wings, for any bird of ours or another mod's (Andy's picks {@code ea_snatch}, {@code ea_swoop},
 * {@code ea_nest}, {@code ea_rob}, {@code ea_warn} and {@code ea_rest}, 2026-12-23, after Primal's eagle; the numbers marked
 * so are Primal's). {@link EagleHunt} and {@link EagleDay} are the goals that fly it; this keeps what it knows:
 * <ul>
 * <li>its <b>nest</b> ({@link #NEST}, kept on the bird): it stays about it, goes for anyone who comes up to it, and looks
 * for another if it's gone ({@link EagleNests});</li>
 * <li>a <b>grudge</b> against whoever took an egg;</li>
 * <li>its <b>hunger</b>: fed ({@link FedPredators}) it hunts nothing; hungry, by day, it takes small prey it can see and
 * stoop on, so a roof, a dog or a scarecrow keeps a pen safe;</li>
 * <li>its <b>lookout</b>: it screeches at a monster it sees and wheels over it.</li>
 * </ul>
 * One someone has raised ({@link EagleBond}) keeps to them instead ({@link EagleKeep}) and goes for what they fight.
 * It never goes for people of its own accord (Andy: only near the nest, over an egg, or when hit).
 */
public final class EagleMind {
	/** Primal's paces (blocks a tick): about, after something, climbing, stooping (three times the first). */
	static final double PACE = 0.30, ATTACK_PACE = 0.40, CLIMB_PACE = 0.50, STOOP_PACE = 0.90;
	/** How far it keeps to its nest (blocks), and with eggs or chicks in it. */
	static final double RANGE = 28.0, RANGE_BROODING = 12.0;
	/** Someone this near the nest is screeched at, and this near is attacked (blocks; half as far for one who sneaks). */
	static final double WARN_OFF = 14.0, STRIKE_OFF = 7.0;
	/** It follows someone it's angry with this far from the nest, and robbed, this far from itself (blocks). */
	static final double CHASE = 24.0, CHASE_THIEF = 48.0;
	/** How long it holds a stolen egg against the thief (ticks). */
	static final int GRUDGE = 20 * 60;
	/** Its lookout: how far it sees monsters (blocks), how long it wheels over one and how seldom it cries (ticks; Primal's 100 and 300). */
	static final double LOOKOUT = 24.0;
	static final int WHEEL_TICKS = 100, SCREECH_EVERY = 300;
	/** Its hunt: how far it spots prey (blocks across, up and down), and how long it lets be after a failed one (ticks; Primal's). */
	static final double SPOT = 32.0, SPOT_HIGH = 20.0;
	static final int HUNT_AGAIN = 600;
	/** A dog this near its quarry keeps it off (blocks). */
	static final double DOG = 16.0;
	/** What it can lift: prey up to this size (the mean of its box's sides, for an eagle of the usual size). A grown person is over it, a shrunken one isn't. */
	static final double LIFT = 0.81;
	/** A raised one keeps this near its owner when it flies for itself, and lets what they fought be this far from them (blocks). */
	static final double RANGE_OWNED = 10.0, CHASE_OWNED = 40.0;
	/** It holds to a call, and to an errand, this long after the last word of it (ticks). */
	private static final int CALLED = 20, ERRAND = 45;
	/** It lets go when it has lost this much health since it took hold, and is dazed this long (ticks; Primal's 2 and 60). */
	static final float LET_GO = 2.0F;
	static final int DAZED = 60;
	/** How often it thinks (ticks), and how often about its nest. */
	private static final int THINK = 10, THINK_NEST = 200, THINK_COURTING = 40;
	/** The least time between two searches for a way through the trees (ticks). */
	private static final int PATH_AGAIN = 40;

	/** What it hunts. */
	static final TagKey<EntityType<?>> PREY = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("eagle_prey"));
	/** Its nest. */
	static final AttachmentType<BlockPos> NEST = AttachmentRegistry.create(JaymosKingdoms.id("eagle_nest"), builder -> builder.persistent(BlockPos.CODEC));

	final Mob mob;
	final EagleBody body;
	private long dazedUntil, screechAt, huntAt, grudgeUntil, wheelUntil, nestlessSince = -1L;
	private @Nullable LivingEntity thief;
	private @Nullable Entity wheeled;
	private float letGoAt;
	/** Rising over something in its way until this tick; whether the straight way to where it flies was clear, and when it last looked. */
	private int riseUntil, clearAt = -100, pathAt = -100;
	private boolean clear = true;
	private @Nullable LivingEntity caller;
	private @Nullable Vec3 errand;
	private long calledUntil, errandUntil;

	/** One of our goals on a bird, for {@link EagleGuest} to tell from its own mod's. */
	interface Ours {
	}

	public EagleMind(Mob mob, EagleBody body) {
		this.mob = mob;
		this.body = body;
	}

	private long now() {
		return this.mob.level().getGameTime();
	}

	/** Gives it the goals it lives by. */
	void goals(GoalSelector goals, GoalSelector targets) {
		PathfinderMob bird = (PathfinderMob) this.mob;
		goals.addGoal(0, new Paddle(bird));
		goals.addGoal(1, new EagleHunt(this));
		goals.addGoal(1, new EagleKeep(this));
		goals.addGoal(4, new EagleDay(this));
		goals.addGoal(6, new Toddle(bird, this));
		targets.addGoal(1, new Avenge(bird));
	}

	/** A chick keeps its head over water; a grown one flies up out of it. */
	private static final class Paddle extends FloatGoal implements Ours {
		private final Mob bird;

		Paddle(Mob bird) {
			super(bird);
			this.bird = bird;
		}

		@Override
		public boolean canUse() {
			return this.bird.isBaby() && super.canUse();
		}
	}

	/** A chick without a nest wanders; one with keeps to it. */
	private static final class Toddle extends WaterAvoidingRandomStrollGoal implements Ours {
		private final EagleMind mind;

		Toddle(PathfinderMob bird, EagleMind mind) {
			super(bird, 0.8);
			this.mind = mind;
		}

		@Override
		public boolean canUse() {
			return this.mob.isBaby() && this.mind.nest() == null && super.canUse();
		}
	}

	/** It goes for whoever hit it, and the others with it; not for its owner, nor while it's told to sit. */
	private static final class Avenge extends HurtByTargetGoal implements Ours {
		Avenge(PathfinderMob bird) {
			super(bird);
			this.setAlertOthers();
		}

		@Override
		public boolean canUse() {
			LivingEntity by = this.mob.getLastHurtByMob();
			return !(by != null && EagleBond.tame(this.mob) && (EagleBond.sitting(this.mob) || EagleBond.ownedBy(this.mob, by))) && super.canUse();
		}

		@Override
		protected void alertOther(Mob other, LivingEntity target) {
			// (someone's raised eagle stays out of the wild ones' quarrels)
			if (!EagleBond.tame(other)) {
				super.alertOther(other, target);
			}
		}
	}

	// ---- whose word it goes by -------------------------------------------------------------------------------------------

	/** {@code by} calls it over (the hail wheel), for as long as this is said again and again. */
	public void call(LivingEntity by) {
		this.caller = by;
		this.calledUntil = this.now() + CALLED;
	}

	@Nullable LivingEntity calledBy() {
		return this.now() < this.calledUntil ? this.caller : null;
	}

	/** Sends it to {@code to}, as for {@link #call}: a body to wheel over, a fish, away from someone. */
	public void send(Vec3 to) {
		this.errand = to;
		this.errandUntil = this.now() + ERRAND;
	}

	@Nullable Vec3 errand() {
		return this.now() < this.errandUntil ? this.errand : null;
	}

	/** Whether it has something of its own to see to, so the pack's other rules for birds let it be: a nest near, a quarry, an owner, its rest. */
	public boolean busy() {
		BlockPos nest = this.nest();
		return this.mob.getTarget() != null || EagleBond.tame(this.mob) || this.mob.isVehicle() || this.dazed() || this.roosting()
			|| nest != null && this.mob.blockPosition().closerThan(nest, RANGE * 1.5);
	}

	/** Whether it would go down for a fish: hungry, awake and free. */
	public boolean fishes() {
		return !FedPredators.fed(this.mob) && !this.roosting() && !this.dazed();
	}

	/** Whether it stays on its feet: a raised one whose owner is away, or that's under a roof. */
	boolean grounded() {
		return EagleBond.tame(this.mob) && (EagleBond.owner(this.mob) == null || !this.mob.level().canSeeSky(this.mob.blockPosition()));
	}

	/** What it flies about: its owner, its nest, or where it is. */
	Vec3 centre() {
		LivingEntity owner = EagleBond.owner(this.mob);
		BlockPos nest = this.nest();
		return owner != null && owner.level() == this.mob.level() ? owner.position() : nest != null ? Vec3.atCenterOf(nest) : this.mob.position();
	}

	// ---- what it knows ---------------------------------------------------------------------------------------------------

	public @Nullable BlockPos nest() {
		return this.mob.getAttached(NEST);
	}

	public void nest(@Nullable BlockPos nest) {
		if (nest == null) {
			this.mob.removeAttached(NEST);
		} else {
			this.mob.setAttached(NEST, nest.immutable());
		}
	}

	boolean dazed() {
		return this.now() < this.dazedUntil;
	}

	/** Whether {@code target} is the one who robbed it, and it still remembers. */
	boolean holdsAgainst(LivingEntity target) {
		return target == this.thief && this.now() < this.grudgeUntil;
	}

	/** {@code by} has taken an egg: it goes for them. */
	void robbed(LivingEntity by) {
		if (this.mob.isBaby() || !fair(by)) {
			return;
		}
		this.thief = by;
		this.grudgeUntil = this.now() + GRUDGE;
		this.mob.setTarget(by);
	}

	/** A quarry missed or let go: no hunting for a while. */
	void giveUp() {
		this.huntAt = this.now() + HUNT_AGAIN;
		this.mob.setTarget(null);
	}

	/** What it's wheeling over to show a monster, or null. */
	@Nullable Entity wheeling() {
		if (this.wheeled != null && (this.now() >= this.wheelUntil || !this.wheeled.isAlive() || this.wheeled.level() != this.mob.level())) {
			this.wheeled = null;
		}
		return this.wheeled;
	}

	/** Whether it keeps to the ground just now: night, or rain on its back. */
	boolean roosting() {
		return this.mob.level().isDarkOutside() || this.mob.level().isRainingAt(this.mob.blockPosition().above());
	}

	/** A person it may fight at all. */
	static boolean fair(LivingEntity e) {
		return e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
	}

	/** (Every server tick, from the bird.) */
	public void think(ServerLevel level) {
		int t = this.mob.tickCount + this.mob.getId();
		if (t % (this.mob instanceof Animal a && a.isInLove() ? THINK_COURTING : THINK_NEST) == 0) {
			this.nestlessSince = EagleNests.mind(level, this, this.nestlessSince);
		}
		if (t % THINK != 0 || this.mob.isBaby() || this.mob.isNoAi()) {
			return;
		}
		LivingEntity target = this.mob.getTarget();
		if (target != null) {
			if (this.lost(target)) {
				this.mob.setTarget(null);
			}
			return;
		}
		if (this.dazed() || this.mob.isVehicle() || this.mob.isPassenger() || this.mob.isLeashed()) {
			return;
		}
		if (this.thief != null) {
			if (this.now() < this.grudgeUntil && fair(this.thief) && this.thief.level() == level
				&& this.thief.closerThan(this.mob, CHASE_THIEF)) {
				this.mob.setTarget(this.thief);
				return;
			}
			if (this.now() >= this.grudgeUntil) {
				this.thief = null;
			}
		}
		if (EagleBond.tame(this.mob)) {
			this.serve(level);
			return;
		}
		if (this.guard(level)) {
			return;
		}
		if (!this.roosting()) {
			this.lookOut(level);
			this.hunt(level);
		}
	}

	/** A raised one: at whoever its owner fights, else a lookout. */
	private void serve(ServerLevel level) {
		LivingEntity owner = EagleBond.owner(this.mob);
		if (owner == null || owner.level() != level || EagleBond.sitting(this.mob)) {
			return;
		}
		LivingEntity by = owner.getLastHurtByMob(), on = owner.getLastHurtMob();
		if (by != null && owner.tickCount - owner.getLastHurtByMobTimestamp() < EagleBond.FRESH && this.serves(owner, by)) {
			this.mob.setTarget(by);
		} else if (on != null && owner.tickCount - owner.getLastHurtMobTimestamp() < EagleBond.FRESH && this.serves(owner, on)) {
			this.mob.setTarget(on);
		} else if (!this.roosting()) {
			this.lookOut(level);
		}
	}

	private boolean serves(LivingEntity owner, LivingEntity on) {
		return on.level() == owner.level() && on.closerThan(owner, CHASE_OWNED) && EagleBond.strikes(this.mob, owner, on);
	}

	/** Whether it has done with {@code target}: too far off, or driven far enough from the nest. */
	private boolean lost(LivingEntity target) {
		if (!fair(target)) {
			return true;
		}
		LivingEntity owner = EagleBond.owner(this.mob);
		if (owner != null) {
			return !this.serves(owner, target);
		}
		if (this.holdsAgainst(target)) {
			return !target.closerThan(this.mob, CHASE_THIEF);
		}
		BlockPos nest = this.nest();
		if (target instanceof Player && nest != null && this.mob.getLastHurtByMob() != target) {
			return target.distanceToSqr(Vec3.atCenterOf(nest)) > CHASE * CHASE;
		}
		return !target.closerThan(this.mob, CHASE * 1.5);
	}

	/** Whoever comes up to its nest: a screech, then talons. */
	private boolean guard(ServerLevel level) {
		BlockPos nest = this.nest();
		if (nest == null || !this.mob.blockPosition().closerThan(nest, RANGE * 1.5)) {
			return false;
		}
		Vec3 at = Vec3.atCenterOf(nest);
		Player near = null;
		double best = WARN_OFF * WARN_OFF;
		for (Player p : level.players()) {
			double d = p.position().distanceToSqr(at) * (p.isShiftKeyDown() ? 4.0 : 1.0);
			if (d < best && fair(p)) {
				best = d;
				near = p;
			}
		}
		if (near == null) {
			return false;
		}
		if (best < STRIKE_OFF * STRIKE_OFF) {
			this.screech(level);
			this.mob.setTarget(near);
			return true;
		}
		if (this.screech(level)) {
			this.wheel(near);
		}
		return false;
	}

	/** A monster in sight: it cries out and wheels over it. */
	private void lookOut(ServerLevel level) {
		if (this.now() < this.screechAt) {
			return;
		}
		LivingEntity monster = null;
		double best = LOOKOUT * LOOKOUT;
		for (Mob m : level.getEntitiesOfClass(Mob.class, this.mob.getBoundingBox().inflate(LOOKOUT), m -> m instanceof Enemy && m.isAlive() && !m.isInvisible())) {
			double d = m.distanceToSqr(this.mob);
			if (d < best && this.mob.hasLineOfSight(m)) {
				best = d;
				monster = m;
			}
		}
		if (monster != null && this.screech(level)) {
			this.wheel(monster);
		}
	}

	private void wheel(Entity over) {
		this.wheeled = over;
		this.wheelUntil = this.now() + WHEEL_TICKS;
	}

	/** Cries out, if it hasn't lately. */
	boolean screech(ServerLevel level) {
		if (this.now() < this.screechAt) {
			return false;
		}
		this.screechAt = this.now() + SCREECH_EVERY;
		level.playSound(null, this.mob.getX(), this.mob.getY(), this.mob.getZ(), this.body.screech(), SoundSource.NEUTRAL, 1.5F, this.mob.getVoicePitch());
		return true;
	}

	/** Hungry, it picks the nearest small thing it can come down on. */
	private void hunt(ServerLevel level) {
		if (this.now() < this.huntAt || FedPredators.fed(this.mob) || this.mob.getRandom().nextInt(4) != 0) {
			return;
		}
		LivingEntity best = null;
		double near = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.mob.getBoundingBox().inflate(SPOT, SPOT_HIGH, SPOT),
			e -> e.getType().builtInRegistryHolder().is(PREY) && this.game(e))) {
			double d = e.distanceToSqr(this.mob);
			if (d < near && level.canSeeSky(e.blockPosition().above()) && this.mob.hasLineOfSight(e)) {
				near = d;
				best = e;
			}
		}
		if (best == null) {
			this.huntAt = this.now() + 100L;
		} else if (guarded(level, best)) {
			this.huntAt = this.now() + HUNT_AGAIN;
		} else {
			this.mob.setTarget(best);
		}
	}

	private boolean game(LivingEntity e) {
		return e != this.mob && e.isAlive() && e.getType() != this.mob.getType() && !e.isInWater() && !e.isInvisible() && !e.hasCustomName() && !e.isPassenger()
			&& !(e instanceof TamableAnimal t && t.isTame()) && !(e instanceof Mob m && m.isLeashed());
	}

	/** A dog or a scarecrow watches over {@code prey}. */
	private static boolean guarded(ServerLevel level, LivingEntity prey) {
		return ShyDeer.guarded(level, prey.blockPosition())
			|| !level.getEntitiesOfClass(Wolf.class, prey.getBoundingBox().inflate(DOG), w -> w.isAlive() && w.isTame()).isEmpty();
	}

	// ---- its talons ------------------------------------------------------------------------------------------------------

	/** Whether it can carry {@code prey} off: small enough, loose, and not clad too heavy. */
	boolean canLift(LivingEntity prey) {
		return !this.mob.isVehicle() && prey.isAlive() && !prey.isPassenger() && !prey.isVehicle() && !prey.isSleeping()
			&& prey.getBoundingBox().getSize() < LIFT * this.mob.getScale() && !Downed.isDowned(prey) && !Armory.tooHeavyToLift(prey) && fair(prey);
	}

	boolean grab(LivingEntity prey) {
		// (up over it first, so that it hangs clear of the ground)
		double up = prey.getY() + prey.getBbHeight() + 0.05 - this.mob.getY();
		if (up > 0.0 && this.mob.level().noCollision(this.mob, this.mob.getBoundingBox().move(0.0, up, 0.0))) {
			this.mob.setPos(this.mob.getX(), this.mob.getY() + up, this.mob.getZ());
		}
		if (!prey.startRiding(this.mob, true, true)) {
			return false;
		}
		this.letGoAt = this.mob.getHealth() - LET_GO;
		return true;
	}

	void letGo() {
		for (Entity caught : List.copyOf(this.mob.getPassengers())) {
			caught.stopRiding();
			caught.resetFallDistance();
		}
	}

	/** It has been hurt: carrying something, it drops it once it has lost enough. */
	public void hurt() {
		if (this.mob.isVehicle() && this.mob.getHealth() <= this.letGoAt) {
			this.letGo();
			this.dazedUntil = this.now() + DAZED;
			this.mob.setTarget(null);
		}
	}

	/** Where what it holds hangs: under it in the air, before it on the ground. */
	public static Vec3 hold(Mob eagle, Entity caught) {
		boolean aloft = !eagle.onGround();
		Vec3 ahead = Vec3.directionFromRotation(0.0F, eagle.yBodyRot).scale(aloft ? -0.2 : caught.getBbWidth() * 0.7);
		return new Vec3(eagle.getX() + ahead.x, aloft ? eagle.getY() - caught.getBbHeight() : eagle.getY(), eagle.getZ() + ahead.z);
	}

	// ---- its wings -------------------------------------------------------------------------------------------------------

	boolean aloft() {
		return this.body.way().aloft();
	}

	void takeOff() {
		if (!this.aloft()) {
			this.body.way(EagleBody.Way.FLAPPING);
			this.mob.setNoGravity(true);
			this.mob.setDeltaMovement(this.mob.getDeltaMovement().add(0.0, 0.4, 0.0));
		}
	}

	public void land() {
		if (this.aloft()) {
			this.body.way(EagleBody.Way.STANDING);
			this.mob.setNoGravity(false);
			this.mob.setDeltaMovement(Vec3.ZERO);
			this.mob.setXRot(0.0F);
		}
	}

	/** Lets go of the air where it is: it drops to its feet. */
	void drop() {
		this.mob.setNoGravity(false);
		if (this.mob.onGround()) {
			this.land();
		}
	}

	/** How high over the ground (or the treetops) beneath it is, in blocks. */
	double height() {
		return this.mob.getY() - this.mob.level().getHeight(Heightmap.Types.MOTION_BLOCKING, this.mob.getBlockX(), this.mob.getBlockZ());
	}

	/** Whether nothing solid lies between {@code from} and {@code to}. */
	boolean clear(Vec3 from, Vec3 to) {
		return this.mob.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.mob)).getType() == HitResult.Type.MISS;
	}

	/**
	 * Flies toward {@code to}: straight there when the way is clear, else by the paths it finds through the trees (its
	 * navigation, which steers it by {@link #steer} a stretch at a time). Every tick, while it's going.
	 */
	void fly(Vec3 to, double pace) {
		this.takeOff();
		if (this.mob.tickCount - this.clearAt >= 10) {
			this.clearAt = this.mob.tickCount;
			Vec3 mid = this.mob.getBoundingBox().getCenter();
			Vec3 way = to.subtract(this.mob.position());
			// (as far ahead as it looks: past that it'll have looked again)
			this.clear = this.clear(mid, mid.add(way.length() > 12.0 ? way.normalize().scale(12.0) : way));
			if (!this.clear && this.mob.getNavigation().isDone() && this.mob.tickCount - this.pathAt >= PATH_AGAIN) {
				this.pathAt = this.mob.tickCount;
				this.mob.getNavigation().moveTo(to.x, to.y, to.z, pace / PACE);
			}
		}
		if (this.clear || this.mob.getNavigation().isDone()) {
			this.mob.getNavigation().stop();
			this.steer(to, pace, 0.15);
		}
	}

	/** Eases its flight round toward {@code to} at up to {@code pace}, turned the way it goes; up, when it has flown into something. */
	void steer(Vec3 to, double pace, double ease) {
		if (this.aloft() && !this.mob.isNoGravity()) {
			// (its wits back after a knock)
			this.mob.setNoGravity(true);
		}
		Vec3 off = to.subtract(this.mob.position());
		double length = off.length();
		Vec3 want = length < 1.0E-3 ? Vec3.ZERO : off.scale(Math.min(pace, length) / length);
		if (this.mob.horizontalCollision) {
			this.riseUntil = this.mob.tickCount + 8;
		}
		if (this.mob.tickCount < this.riseUntil) {
			want = new Vec3(want.x * 0.4, pace, want.z * 0.4);
		}
		Vec3 now = this.mob.getDeltaMovement();
		Vec3 next = now.add(want.subtract(now).scale(ease));
		this.mob.setDeltaMovement(next);
		this.point(next, 14.0F);
		if (this.body.way() != EagleBody.Way.STOOPING && this.aloft()) {
			// (wings out on the level and going down, beating to climb or to get up its pace)
			boolean glides = next.y < 0.02 && next.horizontalDistance() > PACE * 0.6;
			this.body.way(glides ? EagleBody.Way.GLIDING : EagleBody.Way.FLAPPING);
		}
	}

	/** Turns it toward {@code dir}, at most {@code turn} degrees. */
	void point(Vec3 dir, float turn) {
		double flat = dir.horizontalDistance();
		if (flat > 0.02) {
			float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90.0F;
			this.mob.setYRot(Mth.approachDegrees(this.mob.getYRot(), yaw, turn));
			this.mob.yBodyRot = this.mob.getYRot();
			this.mob.yHeadRot = this.mob.getYRot();
		}
		if (dir.lengthSqr() > 4.0E-4) {
			this.mob.setXRot(Mth.approachDegrees(this.mob.getXRot(), (float) (-Mth.atan2(dir.y, flat) * Mth.RAD_TO_DEG), turn));
		}
	}

	/** A place on the wing round {@code centre}: a little ahead of where it is, {@code r} out, {@code high} over it. */
	Vec3 round(Vec3 centre, double r, double high) {
		double lead = (this.mob.getId() & 1) == 0 ? 0.7 : -0.7;
		double a = Mth.atan2(this.mob.getZ() - centre.z, this.mob.getX() - centre.x) + lead;
		return new Vec3(centre.x + Math.cos(a) * r, centre.y + high, centre.z + Math.sin(a) * r);
	}

	/** Somewhere to wing to within {@code range} of {@code centre}, {@code low} to {@code high} blocks over the treetops. */
	Vec3 somewhere(Vec3 centre, double range, double low, double high) {
		RandomSource random = this.mob.getRandom();
		double a = random.nextDouble() * Math.PI * 2.0, r = range * (0.35 + 0.65 * random.nextDouble());
		int x = Mth.floor(centre.x + Math.cos(a) * r), z = Mth.floor(centre.z + Math.sin(a) * r);
		int top = this.mob.level().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		return new Vec3(x + 0.5, Math.min(top + low + random.nextDouble() * (high - low), this.mob.level().getMaxY() - 4.0), z + 0.5);
	}
}
