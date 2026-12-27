package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fight.Unparryable;
import java.util.function.BiConsumer;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The lead out of an old gun: a musket's ball, a pistol's, or one pellet of a blunderbuss's scatter. Andy (2026-12-27):
 * "I'd also like all the medieval firearms to fire real projectiles like the balkons musket, the blunderbuss should still
 * shoot a projectile scatter, and you should still be able to see the shots embedded or rip though character models".
 * <p>
 * It flies at about the pace of WeaponMod's musket ball, dropping as it goes, and can be seen. TaCZ still works out the
 * shot (the aim, the spread, the falloff over distance, what's fitted to the gun): its bullet is swapped for this as it
 * leaves the barrel ({@code TaczLeadShotMixin}, {@link TaczLead}). In a body it stays where it struck or tears through and
 * flies on ({@link LeadWounds}); in a block it stays stuck a while.
 * <p>Both sides fly it, as with an arrow; only the server hits things. Never saved.
 */
public final class LeadShot extends Projectile {
	/** What it is, smallest first: how it drops (blocks a tick, each tick) and how wide of its line it still strikes (blocks). */
	public enum Kind {
		PELLET(0.03, 0.1F), PISTOL(0.02, 0.15F), BALL(0.015, 0.15F);

		final double drop;
		final float reach;

		Kind(double drop, float reach) {
			this.drop = drop;
			this.reach = reach;
		}
	}

	/** On a ball that has torn through somebody and flies on: it was heard when it was fired, not again (Kingdoms' {@code Hearing}). */
	public static final String THROUGH_TAG = "jaymospowers.shot_through";
	/** Kitchen's own tag for a shot no guard stops, beside ours ({@link Unparryable#TAG}). */
	private static final String KITCHEN_TAG = "jaymoskitchen.unparryable";
	/** The longest it flies, and how long it stays stuck in a block (ticks); how often a stuck one looks whether its block is there. */
	static final int MOST_FLIGHT = 60, STUCK_LIFE = 600, STUCK_LOOK = 10;
	/** What it keeps of its speed each tick, in air and in water. */
	static final double AIR = 0.99, WATER = 0.6;
	/** A hit this near the height of the eyes is on the head (blocks), as TaCZ has it. */
	static final double HEAD_REACH = 0.25;
	/** The shove a hit already gives of itself; a gun that shoves harder adds the rest. */
	static final float PLAIN_SHOVE = 0.4F;

	private static final EntityDataAccessor<Byte> KIND = SynchedEntityData.defineId(LeadShot.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Boolean> STUCK = SynchedEntityData.defineId(LeadShot.class, EntityDataSerializers.BOOLEAN);

	public static EntityType<LeadShot> TYPE;

	private int life;
	private @Nullable BlockPos stuckIn;
	private @Nullable BlockState stuckState;
	/** What it hits for at a place (it weakens over distance). */
	private ToDoubleFunction<Vec3> damage = at -> 0.0;
	private float headshot = 1.0F, armourIgnored, shove;
	/** The last blow it struck, before armour ({@link LeadWounds}). */
	private float struckFor;
	/** Whose body it has just come out of (never hit again), and how many it has been through. */
	private int cameOutOf = -1, throughs;
	/** Told where it ends: who it hit (or null) and where. */
	private @Nullable BiConsumer<@Nullable LivingEntity, Vec3> landed;

	public LeadShot(EntityType<? extends LeadShot> type, Level level) {
		super(type, level);
	}

	public static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("lead_shot"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<LeadShot>of(LeadShot::new, MobCategory.MISC)
			.noLootTable()
			.noSummon()
			.sized(0.1F, 0.1F)
			.clientTrackingRange(8)
			.updateInterval(10)
			.build(key));
	}

	/** One out of {@code shooter}'s gun at {@code from}, flying at {@code velocity} (blocks a tick), hitting for {@code damage} at where it lands. Not yet in the world. */
	public static LeadShot of(ServerLevel level, LivingEntity shooter, Kind kind, Vec3 from, Vec3 velocity, ToDoubleFunction<Vec3> damage) {
		LeadShot shot = new LeadShot(TYPE, level);
		shot.setOwner(shooter);
		shot.entityData.set(KIND, (byte) kind.ordinal());
		shot.damage = damage;
		shot.setPos(from);
		shot.setDeltaMovement(velocity);
		shot.addTag(Unparryable.TAG);
		shot.addTag(KITCHEN_TAG);
		return shot;
	}

	/** How much harder it hits a head, the share of its blow that armour doesn't slow, and how hard it shoves. */
	public LeadShot biting(float headshot, float armourIgnored, float shove) {
		this.headshot = headshot;
		this.armourIgnored = armourIgnored;
		this.shove = shove;
		return this;
	}

	/** Tells {@code landed} where it ends. */
	public LeadShot landing(BiConsumer<@Nullable LivingEntity, Vec3> landed) {
		this.landed = landed;
		return this;
	}

	/** Whether somebody is told where it ends ({@link #landing}). */
	public boolean tells() {
		return this.landed != null;
	}

	/** This one flying on out of {@code body}, after {@code throughs} bodies. */
	public LeadShot outOf(LivingEntity body, int throughs) {
		this.cameOutOf = body.getId();
		this.throughs = throughs;
		this.addTag(THROUGH_TAG);
		return this;
	}

	public Kind kind() {
		Kind[] all = Kind.values();
		return all[Math.min(all.length - 1, Math.max(0, this.entityData.get(KIND)))];
	}

	public boolean stuck() {
		return this.entityData.get(STUCK);
	}

	/** The last blow it struck, before armour. */
	public float struckFor() {
		return this.struckFor;
	}

	public int throughs() {
		return this.throughs;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(KIND, (byte) Kind.BALL.ordinal());
		builder.define(STUCK, false);
	}

	@Override
	public void tick() {
		super.tick();
		this.life++;
		if (this.stuck()) {
			if (this.level() instanceof ServerLevel level && (this.life > STUCK_LIFE
				|| this.life % STUCK_LOOK == 0 && this.stuckIn != null && level.getBlockState(this.stuckIn) != this.stuckState)) {
				this.discard();
			}
			return;
		}
		if (this.life > MOST_FLIGHT && !this.level().isClientSide()) {
			this.end(null, this.position());
			this.discard();
			return;
		}
		if (this.life == 1) {
			// (its line may have been bent as it left the barrel, a Marksman's: everyone sees the line it really took)
			this.needsSync = true;
		}
		Vec3 pos = this.position();
		Vec3 move = this.getDeltaMovement();
		Vec3 next = pos.add(move);
		HitResult hit = this.level().clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		boolean block = hit.getType() != HitResult.Type.MISS;
		if (block) {
			next = hit.getLocation();
		}
		if (this.level() instanceof ServerLevel level) {
			EntityHitResult struck = ProjectileUtil.getEntityHitResult(level, this, pos, next, new AABB(pos, next).inflate(1.0), this::canHitEntity,
				this.kind().reach);
			if (struck != null) {
				this.hitTargetOrDeflectSelf(struck);
				return;
			}
			if (block) {
				this.hitTargetOrDeflectSelf(hit);
				return;
			}
		} else {
			this.trail(pos, next);
			if (block) {
				// (where it will be stuck, once the server says so)
				this.setPos(next);
				this.setDeltaMovement(Vec3.ZERO);
				return;
			}
		}
		this.setPos(next);
		this.setDeltaMovement(move.scale(this.isInWater() ? WATER : AIR).add(0.0, -this.kind().drop, 0.0));
	}

	/** Powder smoke strung out behind it (each client's own): a thread of it behind a ball, a wisp behind a pellet. */
	private void trail(Vec3 from, Vec3 to) {
		boolean wet = this.isInWater();
		int puffs = this.kind() == Kind.PELLET ? 1 : 3;
		for (int i = 0; i < puffs; i++) {
			Vec3 at = from.lerp(to, (i + 0.5) / puffs);
			this.level().addParticle(wet ? ParticleTypes.BUBBLE : ParticleTypes.SMOKE, at.x, at.y, at.z, 0.0, 0.0, 0.0);
		}
	}

	/**
	 * A player's spares nobody but those in creative. One that has already been through somebody, from anyone else, only
	 * hits who its shooter is fighting (or a monster, unless a monster fired it): a guard's ball tears through a raider
	 * without killing the neighbour behind.
	 */
	@Override
	protected boolean canHitEntity(Entity entity) {
		if (!super.canHitEntity(entity) || !(entity instanceof LivingEntity victim) || entity.getId() == this.cameOutOf
			|| entity instanceof Player p && p.isCreative()) {
			return false;
		}
		Entity owner = this.getOwner();
		if (entity == owner || owner != null && entity == owner.getVehicle()) {
			return false;
		}
		if (this.throughs == 0 || owner == null || owner instanceof Player) {
			return true;
		}
		return owner instanceof Mob mob && victim == mob.getTarget() || victim instanceof Mob foe && foe.getTarget() == owner
			|| victim instanceof Enemy && !(owner instanceof Enemy);
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		super.onHitEntity(hit);
		if (!(this.level() instanceof ServerLevel level) || !(hit.getEntity() instanceof LivingEntity victim)) {
			return;
		}
		Vec3 from = this.position();
		Vec3 way = this.getDeltaMovement();
		// where it struck the body: the wound is looked for from here (HitRouting, LeadWounds)
		AABB box = victim.getBoundingBox();
		Vec3 at = box.contains(from) ? from : box.inflate(this.kind().reach).clip(from, from.add(way)).orElse(hit.getLocation());
		this.setPos(at);
		float blow = (float) this.damage.applyAsDouble(at);
		if (Math.abs(at.y - victim.getEyeY()) <= HEAD_REACH * victim.getScale()) {
			blow *= this.headshot;
		}
		this.struckFor = blow;
		Entity owner = this.getOwner();
		DamageSource source = this.damageSources().mobProjectile(this, owner instanceof LivingEntity shooter ? shooter : null);
		// (each pellet's blow counts, however many land together)
		victim.damageCooldownTime = 0;
		boolean hurt = blow > 0.0F && victim.hurtServer(level, source, blow * this.pastArmour(victim, source, blow));
		if (hurt && this.shove > PLAIN_SHOVE && this.kind() != Kind.PELLET) {
			victim.knockback(this.shove - PLAIN_SHOVE, -way.x, -way.z, source, blow, false);
		}
		this.end(victim, at);
		this.discard();
	}

	/** How much more the blow must be so that {@link #armourIgnored} of it gets past {@code victim}'s armour whole. */
	private float pastArmour(LivingEntity victim, DamageSource source, float blow) {
		if (this.armourIgnored <= 0.0F || blow <= 0.0F) {
			return 1.0F;
		}
		float kept = CombatRules.getDamageAfterAbsorb(victim, blow, source, victim.getArmorValue(), (float) victim.getAttributeValue(Attributes.ARMOR_TOUGHNESS)) / blow;
		return kept <= 0.0F ? 1.0F : ((1.0F - this.armourIgnored) * kept + this.armourIgnored) / kept;
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		super.onHitBlock(hit);
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 at = hit.getLocation();
		BlockState state = level.getBlockState(hit.getBlockPos());
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y, at.z, this.kind() == Kind.PELLET ? 3 : 8, 0.05, 0.05, 0.05, 0.05);
		level.playSound(null, at.x, at.y, at.z, state.getSoundType().getHitSound(), SoundSource.NEUTRAL, this.kind() == Kind.PELLET ? 0.3F : 0.8F, 1.4F);
		this.end(null, at);
		if (state.isAir()) {
			this.discard();
			return;
		}
		this.stuckIn = hit.getBlockPos().immutable();
		this.stuckState = state;
		this.life = 0;
		this.setPos(at);
		this.setDeltaMovement(Vec3.ZERO);
		this.entityData.set(STUCK, true);
		this.needsSync = true;
	}

	private void end(@Nullable LivingEntity hit, Vec3 at) {
		BiConsumer<@Nullable LivingEntity, Vec3> told = this.landed;
		this.landed = null;
		if (told != null) {
			told.accept(hit, at);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		double most = this.stuck() ? 32.0 : 128.0;
		return distance < most * most;
	}
}
