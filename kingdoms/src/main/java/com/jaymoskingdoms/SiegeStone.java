package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Bombardment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A {@link Mangonel}'s stone: lobbed high, it comes down on whatever is under it, hurting the thrower's foes within
 * {@link #BURST_RADIUS} ({@link SiegeTrain#harms}) and knocking them back. Andy: "nothing should be safe": where it lands
 * it smashes a {@link #BREACH} out of whatever is there, the besieged's walls, roofs and players' builds included (cobble
 * and stone brick give at its middle); only its own realm's land is spared, and what no shot breaks
 * ({@link Bombardment}: chests, obsidian; nothing while mob griefing is off). Drawn as a cobblestone. Never saved.
 * A player's siege engine throws it too ({@link #thrown}, {@link Trebuchet}): harder, and as a fire pot that sets fires where
 * it lands and sets alight those it hurts.
 */
public final class SiegeStone extends Projectile implements ItemSupplier {
	/** How fast it leaves the cup and how fast it falls (blocks per tick, per tick). */
	static final double SPEED = 1.45, GRAVITY = 0.04;
	static final int MAX_LIFE = 200;
	/** For its first ticks it clears its own engine's frame (blocks don't stop it). */
	static final int GRACE_TICKS = 4;
	/** Its blow on a direct hit; the burst falls off to {@link #BURST_SHARE} of it at this radius. */
	static final float DAMAGE = 12.0F, BURST_SHARE = 0.3F;
	static final double BURST_RADIUS = 2.5, KNOCKBACK = 0.8;
	/** What it does where it lands: a hole a little smaller than a field gun's ball makes, through stone at its middle. */
	static final Bombardment.Crater BREACH = new Bombardment.Crater(2.2, 1, 2, 7.0F, Bombardment.Strip.STRUCTURES, 16, false);

	public static EntityType<SiegeStone> TYPE;
	/** Drawn as a fire pot ({@link SiegeEngines#FIRE_POT}) rather than a cobblestone. */
	private static final EntityDataAccessor<Boolean> FIRE = SynchedEntityData.defineId(SiegeStone.class, EntityDataSerializers.BOOLEAN);

	private int life;
	/** Its blow and the breach it leaves: a mangonel's unless a player's engine threw it ({@link #thrown}). */
	private float damage = DAMAGE;
	private Bombardment.Crater breach = BREACH;

	public SiegeStone(EntityType<? extends SiegeStone> type, Level level) {
		super(type, level);
		this.noPhysics = true;
		this.setNoGravity(true);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("siege_stone"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<SiegeStone>of(SiegeStone::new, MobCategory.MISC)
			.noLootTable()
			.sized(0.5F, 0.5F)
			.clientTrackingRange(8)
			.updateInterval(1)
			.build(key));
	}

	/** A stone thrown by {@code thrower} from {@code cup} at {@code velocity}. */
	static void loose(ServerLevel level, PathfinderMob thrower, Vec3 cup, Vec3 velocity) {
		SiegeStone stone = new SiegeStone(TYPE, level);
		stone.setOwner(thrower);
		stone.setPos(cup);
		stone.setDeltaMovement(velocity);
		level.addFreshEntity(stone);
	}

	/**
	 * A stone (or a fire pot, {@code fire}) thrown by a player's siege engine ({@link SiegeEngine}) or a crew working one:
	 * {@code damage} to what it lands on and the burst round it, and {@code breach} where it strikes.
	 */
	static void thrown(ServerLevel level, LivingEntity thrower, Vec3 cup, Vec3 velocity, float damage, Bombardment.Crater breach, boolean fire) {
		SiegeStone stone = new SiegeStone(TYPE, level);
		stone.setOwner(thrower);
		stone.damage = damage;
		stone.breach = breach;
		stone.entityData.set(FIRE, fire);
		stone.setPos(cup);
		stone.setDeltaMovement(velocity);
		level.addFreshEntity(stone);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(FIRE, false);
	}

	@Override
	public ItemStack getItem() {
		return new ItemStack(this.entityData.get(FIRE) && SiegeEngines.FIRE_POT != null ? SiegeEngines.FIRE_POT : Items.COBBLESTONE);
	}

	/** Whom a stone hurts: a crew's spares their own side ({@link SiegeTrain#harms}); a player's spares the player and their company. */
	private static boolean harms(LivingEntity thrower, LivingEntity victim) {
		return thrower instanceof PathfinderMob mob ? SiegeTrain.harms(mob, victim) : victim != thrower && !victim.isPassengerOfSameVehicle(thrower)
			&& !((thrower instanceof net.minecraft.world.entity.player.Player p) && Company.ownedBy(victim, p));
	}

	@Override
	public void tick() {
		super.tick();
		Vec3 pos = this.position();
		Vec3 move = this.getDeltaMovement();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (!(this.getOwner() instanceof LivingEntity thrower) || !(thrower instanceof Worker || thrower instanceof com.jaymoskingdoms.reaped.Reaped
			|| thrower instanceof net.minecraft.world.entity.player.Player) || ++this.life > MAX_LIFE) {
			this.discard();
			return;
		}
		Vec3 next = pos.add(move);
		HitResult hit = this.life <= GRACE_TICKS ? BlockHitResult.miss(next, Direction.UP, BlockPos.containing(next))
			: level.clip(new ClipContext(pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
		if (hit.getType() != HitResult.Type.MISS) {
			next = hit.getLocation();
		}
		EntityHitResult entityHit = this.life <= GRACE_TICKS ? null : ProjectileUtil.getEntityHitResult(level, this, pos, next, new AABB(pos, next).inflate(0.6),
			e -> e instanceof LivingEntity living && e.isAlive() && !e.isSpectator() && harms(thrower, living), 0.3F);
		if (entityHit != null) {
			this.burst(level, thrower, entityHit.getLocation(), entityHit.getEntity(), null);
			return;
		}
		if (hit.getType() != HitResult.Type.MISS) {
			BlockPos struck = ((BlockHitResult) hit).getBlockPos();
			if (!(thrower instanceof Worker own) || !Cannonball.ownLand(level, own, struck)) {
				Bombardment.crater(level, Vec3.atCenterOf(struck), this.breach, thrower, false, this.getId());
			}
			this.burst(level, thrower, hit.getLocation(), null, struck);
			return;
		}
		if (!this.isInWater() && level.getFluidState(BlockPos.containing(next)).is(net.minecraft.tags.FluidTags.WATER)) {
			// it comes down on water: a splash column and a ring, drawn by each client
			this.burst(level, thrower, com.jaymoskingdoms.sailing.ImpactFx.surface(level, next), null, null);
			return;
		}
		this.setPos(next);
		this.setDeltaMovement(move.add(0.0, -GRAVITY, 0.0));
	}

	private void burst(ServerLevel level, LivingEntity thrower, Vec3 at, @Nullable Entity direct, @Nullable BlockPos struck) {
		boolean fire = this.entityData.get(FIRE);
		DamageSource source = this.damageSources().thrown(this, thrower);
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(BURST_RADIUS),
			e -> e.isAlive() && !e.isSpectator())) {
			double d = victim == direct ? 0.0 : victim.getBoundingBox().getCenter().distanceTo(at);
			if (d > BURST_RADIUS || !harms(thrower, victim)) {
				continue;
			}
			float share = (float) (1.0 - d / BURST_RADIUS);
			victim.hurtServer(level, source, this.damage * (BURST_SHARE + (1.0F - BURST_SHARE) * share));
			if (fire) {
				victim.igniteForSeconds(com.jaymoskingdoms.sailing.ShipShot.FIRE_SECONDS);
			}
			double resist = 1.0 - victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
			Vec3 away = victim.position().subtract(at);
			if (resist > 0.0 && away.lengthSqr() > 1.0E-4) {
				Vec3 push = away.normalize().scale(KNOCKBACK * share * resist);
				victim.push(push.x, 0.3 * share * resist, push.z);
				victim.syncVelocity = true;
			}
		}
		// it shatters (rubble, stone dust, the ground thrown up: drawn by each client) and is felt round about
		com.jaymoskingdoms.sailing.ImpactFx.hit(level, at, fire ? com.jaymoskingdoms.sailing.ImpactFx.Look.FIRE : com.jaymoskingdoms.sailing.ImpactFx.Look.STONE,
			BURST_RADIUS, struck);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.STONE_BREAK, SoundSource.HOSTILE, 3.0F, 0.5F);
		// and a deep thud under the crack
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.HOSTILE, 2.0F, 0.6F);
		this.discard();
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
		return distance < 128.0 * 128.0;
	}
}
