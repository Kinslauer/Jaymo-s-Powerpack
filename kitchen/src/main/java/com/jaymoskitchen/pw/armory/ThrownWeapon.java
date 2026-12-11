package com.jaymoskitchen.pw.armory;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.combat.Armed;
import com.jaymoskitchen.pw.combat.Stagger;
import com.jaymoskitchen.pw.combat.Tempo;
import com.jaymoskitchen.pw.core.Fractures;
import com.jaymoskitchen.pw.core.HitReactions;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A melee weapon hurled mid-fight ({@code combat.WeaponThrow}, Q in combat mode): Kitchen's port of Powers' thrown Armory
 * weapon (Andy's Vanilla+ pick, 2026-12-11: "add it"). It strikes the first thing it meets, once, for what it was thrown
 * with, then drops and lies where it fell for its thrower to pick up, as a trident does. A blunt one staggers and dazes
 * whoever it strikes; one that bites (an axe, a dagger) stays in a body it leaves alive ({@link Lodged}).
 * <p>
 * Left out of Powers' (nothing in Vanilla+ throws that way): Armory's throwing weapons and Tinkering's, the harpoon's
 * drag, blades that fly home, spinning and glancing throws, the Pocket Arsenal's rift, and the stealth knock-out (no
 * downed state in Vanilla+).
 */
public class ThrownWeapon extends AbstractArrow implements ItemSupplier {
	public static EntityType<ThrownWeapon> TYPE;

	private static final EntityDataAccessor<ItemStack> DATA_ITEM = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.ITEM_STACK);
	/** A blunt weapon thrown dazes whoever it strikes this long (ticks), as well as staggering them. */
	static final int BONK_DAZE = 30;

	private boolean dealtDamage;
	/** What it deals when it strikes (set by the throw). */
	private float hurled = 4.0F;

	public ThrownWeapon(EntityType<? extends ThrownWeapon> type, Level level) {
		super(type, level);
	}

	public ThrownWeapon(Level level, LivingEntity owner, ItemStack weapon) {
		super(TYPE, owner, level, weapon, null);
		this.entityData.set(DATA_ITEM, weapon.copyWithCount(1));
	}

	public static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("thrown_weapon"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<ThrownWeapon>of(ThrownWeapon::new, MobCategory.MISC)
				.noLootTable()
				.sized(0.5F, 0.5F)
				.eyeHeight(0.13F)
				.clientTrackingRange(4)
				.updateInterval(20)
				.build(key));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(DATA_ITEM, ItemStack.EMPTY);
	}

	@Override
	public ItemStack getItem() {
		return this.entityData.get(DATA_ITEM);
	}

	/** It tumbles end over end (until it lands): every melee weapon but a spear or a polearm, which fly point first. */
	public boolean spins() {
		ItemStack item = this.getItem();
		if (this.isInGround()) {
			return false;
		}
		Armed.Kind kind = Armed.kind(item);
		if (kind != null && kind != Armed.Kind.POLE && !item.is(ItemTags.SPEARS)) {
			return true;
		}
		return item.is(ItemTags.SWORDS) || item.is(ItemTags.AXES);
	}

	/** It deals {@code damage} when it strikes. */
	public void hurled(float damage) {
		this.hurled = damage;
	}

	@Override
	public void tick() {
		if (this.inGroundTime > 4) {
			this.dealtDamage = true;
		}
		super.tick();
	}

	@Override
	protected @Nullable EntityHitResult findHitEntity(Vec3 from, Vec3 to) {
		return this.dealtDamage ? null : super.findHitEntity(from, to);
	}

	@Override
	protected Collection<EntityHitResult> findHitEntities(Vec3 from, Vec3 to) {
		EntityHitResult hit = this.findHitEntity(from, to);
		return hit != null ? List.of(hit) : List.of();
	}

	@Override
	protected void onHitEntity(EntityHitResult hitResult) {
		Entity entity = hitResult.getEntity();
		Entity owner = this.getOwner();
		float damage = this.hurled;
		DamageSource source = this.damageSources().thrown(this, owner == null ? this : owner);
		if (this.level() instanceof ServerLevel serverLevel) {
			damage = EnchantmentHelper.modifyDamage(serverLevel, this.getWeaponItem(), entity, source, damage);
		}
		this.dealtDamage = true;
		boolean hurt = entity.hurtOrSimulate(source, damage);
		if (hurt) {
			if (this.level() instanceof ServerLevel serverLevel) {
				EnchantmentHelper.doPostAttackEffectsWithItemSourceOnBreak(serverLevel, entity, source, this.getWeaponItem(), item -> this.kill(serverLevel));
			}
			if (entity instanceof LivingEntity living) {
				this.doKnockback(living, source);
				this.doPostHurtEffects(living);
			}
		}
		// a blunt weapon thrown bonks: whoever it strikes reels and is dazed
		if (hurt && entity instanceof LivingEntity living && living.isAlive() && this.level() instanceof ServerLevel serverLevel
			&& Fractures.blunt(this.getPickupItemStackOrigin())) {
			Stagger.stagger(serverLevel, living, owner instanceof LivingEntity by ? by : null, this.position(), 1.0F,
				HitReactions.side(living, this.position()));
			Tempo.daze(living, BONK_DAZE);
		}
		// a weapon that bites and leaves what it struck alive stays in it, where it struck (Lodged)
		if (hurt && this.pickup != AbstractArrow.Pickup.DISALLOWED && entity instanceof LivingEntity living
			&& Lodged.thrownIn(living, this.getPickupItemStackOrigin(), hitResult.getLocation(), this.getDeltaMovement())) {
			this.playSound(SoundEvents.TRIDENT_HIT, 0.8F, 0.9F);
			this.discard();
			return;
		}
		if (entity.projectileReceivesSideEffectsOnHit(hurt)) {
			this.playSound(SoundEvents.TRIDENT_HIT, 0.8F, 1.2F);
			this.deflect(ProjectileDeflection.REVERSE, entity, this.owner, false, new Vec3(0.02, 0.2, 0.02));
		}
	}

	/** It has struck a creature (and strikes nothing more). */
	public boolean struck() {
		return this.dealtDamage;
	}

	@Override
	public ItemStack getWeaponItem() {
		return this.getPickupItemStackOrigin();
	}

	@Override
	protected ItemStack getDefaultPickupItem() {
		return new ItemStack(Items.STICK);
	}

	@Override
	protected SoundEvent getDefaultHitGroundSoundEvent() {
		return SoundEvents.TRIDENT_HIT_GROUND;
	}

	@Override
	public void playerTouch(Player player) {
		if (this.ownedBy(player) || this.getOwner() == null) {
			super.playerTouch(player);
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.dealtDamage = input.getBooleanOr("DealtDamage", false);
		this.hurled = input.getFloatOr("Hurled", 4.0F);
		this.entityData.set(DATA_ITEM, this.getPickupItemStackOrigin().copyWithCount(1));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("DealtDamage", this.dealtDamage);
		output.putFloat("Hurled", this.hurled);
	}
}
