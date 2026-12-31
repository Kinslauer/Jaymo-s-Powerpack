package com.jaymospowers.armory;

import com.jaymospowers.alchemy.oil.OilKind;
import com.jaymospowers.alchemy.oil.Oils;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.gear.arrow.mixin.ArrowPierceInvoker;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.SkeletonHorse;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A crossbow bolt in flight ({@link Bolts}), after the bolt projectiles of The Conjunction of the Spheres (MIT, by Tenebris Mors).
 * One entity for every kind, each drawn with its own in-flight texture ({@link #look}, synced) and spent the way its kind says:
 * <ul>
 * <li>blunt: shoves what it hits ({@link Bolts#BLUNT_SHOVE}) and does {@link Bolts#BLUNT_BONE_EXTRA} more to bone, with a spray of
 * bone chips;</li>
 * <li>piercing: goes through {@link Bolts#PIERCING_BODIES} bodies more than the crossbow's Piercing level gives it;</li>
 * <li>exploding: a blast of {@link Bolts#BLAST_POWER} where it strikes a body or a block, and it is gone;</li>
 * <li>broadhead: opens a cut on what it wounds ({@link Bleeding}; the bloodless don't bleed).</li>
 * </ul>
 * An oiled bolt carries its oil into the first body it wounds: a blade oil's bonus on one of its kind, an effect oil's harm
 * ({@link Oils#bite}); after that it is a plain bolt again, and the one picked up is plain.
 */
public class BoltProjectile extends AbstractArrow {
	/** Which kind (low three bits) and whether it is oiled (bit 3), for the client's texture. */
	private static final EntityDataAccessor<Byte> LOOK = SynchedEntityData.defineId(BoltProjectile.class, EntityDataSerializers.BYTE);

	private Bolts.Kind kind = Bolts.Kind.PLAIN;
	private Oils.@Nullable Oiled oil;
	private double damage = Bolts.PLAIN_DAMAGE;

	public BoltProjectile(EntityType<? extends BoltProjectile> type, Level level) {
		super(type, level);
	}

	public BoltProjectile(Level level, LivingEntity owner, ItemStack ammo, @Nullable ItemStack weapon, Bolts.Kind kind) {
		super(ArmoryEntities.BOLT, owner, level, ammo, weapon);
		this.become(kind, ammo);
	}

	public BoltProjectile(Level level, double x, double y, double z, ItemStack ammo, Bolts.Kind kind) {
		super(ArmoryEntities.BOLT, x, y, z, level, ammo, null);
		this.become(kind, ammo);
	}

	private void become(Bolts.Kind of, ItemStack ammo) {
		this.kind = of;
		this.oil = ammo.get(Oils.OILED);
		this.damage = of.damage;
		this.setBaseDamage(this.damage);
		if (of == Bolts.Kind.PIERCING) {
			((ArrowPierceInvoker) this).jaymospowers$setPierceLevel((byte) Math.min(Byte.MAX_VALUE, this.getPierceLevel() + Bolts.PIERCING_BODIES));
		}
		this.syncLook();
	}

	private void syncLook() {
		this.entityData.set(LOOK, (byte) (this.kind.ordinal() | (this.oil != null ? 8 : 0)));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(LOOK, (byte) 0);
	}

	/** The in-flight texture: {@code textures/entity/projectiles/<bolt>[_oiled].png}. */
	public Identifier look() {
		byte look = this.entityData.get(LOOK);
		Bolts.Kind[] kinds = Bolts.Kind.values();
		Bolts.Kind shown = kinds[Math.floorMod(look & 7, kinds.length)];
		return Identifier.fromNamespaceAndPath("jaymospowers", "textures/entity/projectiles/" + shown.id + ((look & 8) != 0 ? "_oiled" : "") + ".png");
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(this.kind.plain);
	}

	// ---- on a body ----------------------------------------------------------------------------------------------------

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (!(this.level() instanceof ServerLevel level)) {
			super.onHitEntity(hit);
			return;
		}
		Entity struck = hit.getEntity();
		double extra = 0.0;
		OilKind oiled = this.oil == null ? null : this.oil.oil();
		if (this.kind == Bolts.Kind.BLUNT && bone(struck)) {
			extra += Bolts.BLUNT_BONE_EXTRA;
		}
		boolean bladeOil = false;
		if (oiled != null && oiled.group == OilKind.Group.BLADE && struck instanceof LivingEntity victim && Oils.bites(victim, oiled)) {
			extra += Oils.BONUS[this.oil.tier() - 1];
			bladeOil = true;
		}
		// a shot's harm is its base damage times its speed: an extra of a flat amount is that over the speed
		double speed = Math.max(1.0, this.getDeltaMovement().length());
		this.setBaseDamage(this.damage + extra / speed);
		super.onHitEntity(hit);
		this.setBaseDamage(this.damage);
		if (struck instanceof LivingEntity victim) {
			if (bone(victim) && this.kind == Bolts.Kind.BLUNT) {
				this.chips(level, victim);
			}
			if (bladeOil && this.oil != null && this.getOwner() instanceof ServerPlayer by) {
				level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, victim.getX(), victim.getY(0.6), victim.getZ(), 3, 0.2, 0.2, 0.2, 0.1);
				KingdomsCompat.call("world.hunters.Bestiary", "learnFear", new Class<?>[] {ServerPlayer.class, EntityType.class}, null, by, victim.getType());
			}
			this.dry();
		}
		if (this.kind == Bolts.Kind.EXPLODING && !this.isRemoved()) {
			this.detonate(level);
		}
	}

	@Override
	protected void doPostHurtEffects(LivingEntity target) {
		super.doPostHurtEffects(target);
		if (this.kind == Bolts.Kind.BROADHEAD) {
			Bleeding.open(target, BodyPart.BODY, false);
		}
		if (this.oil != null) {
			OilKind oiled = this.oil.oil();
			if (oiled != null && oiled.group == OilKind.Group.EFFECT) {
				Oils.bite(target, oiled, this.oil.tier(), this.getOwner() instanceof ServerPlayer by ? by : null);
			}
		}
	}

	@Override
	protected void doKnockback(LivingEntity target, DamageSource source) {
		super.doKnockback(target, source);
		if (this.kind != Bolts.Kind.BLUNT) {
			return;
		}
		Vec3 way = this.getDeltaMovement().multiply(1.0, 0.0, 1.0);
		if (way.lengthSqr() < 1.0E-6) {
			return;
		}
		double resist = 1.0 - Math.max(0.0, Math.min(1.0, target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
		Vec3 push = way.normalize().scale(Bolts.BLUNT_SHOVE * resist);
		target.setDeltaMovement(target.getDeltaMovement().add(push.x, 0.2 * resist, push.z));
		target.needsSync = true;
		target.syncVelocity = true;
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		if (this.kind == Bolts.Kind.EXPLODING && this.level() instanceof ServerLevel level) {
			this.detonate(level);
			return;
		}
		super.onHitBlock(hit);
	}

	/** A small blast where the bolt is, and the bolt is spent. */
	private void detonate(ServerLevel level) {
		this.discard();
		level.explode(this, this.getX(), this.getY(), this.getZ(), Bolts.BLAST_POWER, Level.ExplosionInteraction.TNT);
	}

	/** Bones: a skeleton of any kind, or a skeleton horse. */
	private static boolean bone(Entity body) {
		return body.getType().builtInRegistryHolder().is(EntityTypeTags.SKELETONS) || body instanceof SkeletonHorse;
	}

	/** Chips of bone off a body struck by something blunt. */
	private void chips(ServerLevel level, LivingEntity body) {
		Vec3 at = body.getBoundingBox().getCenter();
		double w = body.getBbWidth() * 0.3;
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), at.x, at.y, at.z, 10, w,
			body.getBbHeight() * 0.2, w, 0.12);
		level.playSound(null, body.getX(), body.getY(0.5), body.getZ(), SoundEvents.BONE_BLOCK_BREAK, SoundSource.HOSTILE, 0.9F, 0.8F);
	}

	/** The oil is spent in the first wound: it is a plain bolt from here, and the one picked up is too. */
	private void dry() {
		if (this.oil == null) {
			return;
		}
		this.oil = null;
		this.setPickupItemStack(Bolts.dried(this.getPickupItemStackOrigin()));
		this.syncLook();
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putString("BoltKind", this.kind.id);
		if (this.oil != null) {
			output.store("BoltOil", Oils.Oiled.CODEC, this.oil);
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		String id = input.getStringOr("BoltKind", Bolts.Kind.PLAIN.id);
		for (Bolts.Kind k : Bolts.Kind.values()) {
			if (k.id.equals(id)) {
				this.kind = k;
			}
		}
		this.oil = input.read("BoltOil", Oils.Oiled.CODEC).orElse(null);
		this.damage = this.kind.damage;
		this.syncLook();
	}
}
