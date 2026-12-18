package com.jaymospowers.armory;

import com.jaymospowers.tinkering.ranged.Ranged;
import java.util.Collection;
import java.util.List;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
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
 * A thrown Armory weapon (see {@link ThrowingWeaponItem}): it strikes the first thing it meets, once, for the weapon's
 * thrown damage, then drops and lies where it fell for its thrower to pick up, as a trident does. A harpoon flies
 * through water as easily as air and drags what it strikes back toward the thrower.
 */
public class ThrownWeapon extends AbstractArrow implements ItemSupplier {
	private static final EntityDataAccessor<ItemStack> DATA_ITEM = SynchedEntityData.defineId(ThrownWeapon.class, EntityDataSerializers.ITEM_STACK);
	/** A blunt weapon thrown dazes whoever it strikes this long (ticks), as well as staggering them. */
	static final int BONK_DAZE = 30;
	/** Harpoon: how hard it drags its catch back toward the thrower. */
	static final double HARPOON_PULL = 0.9;

	/** A hurled blade that comes back: the ticks it flies out before turning, how hard it is pulled home (blocks/tick each tick), and how near the hand it is caught (blocks). */
	static final int RETURN_AFTER = 14;
	static final double RETURN_PULL = 0.3, RETURN_CATCH = 1.6;

	private boolean dealtDamage;
	/** A blade hurled by {@code BladeThrow}: what it deals (negative: this weapon's own thrown damage), whether it flies back to the hand, and how long it has flown. */
	private float hurled = -1.0F;
	private boolean comesBack;
	/** It comes back through a rift rather than flying the whole way (an Arsenal's relic or pinned weapon, {@code ArsenalClose}), and whether it has. */
	private boolean riftHome, rifted;
	/** How hard it was thrown ({@link ThrowPower}): times its own thrown damage (a hurled blade's damage has it already). */
	private float power = 1.0F;
	private int flown;
	/** A weapon that lies where it fell for good: no despawn timer (a storm hammer a Wind user will call back). */
	private boolean lasting;
	/** A glancing throw (a twin baton, {@link TwinBatons}): how many more foes it goes on to, how far it looks for the next, and who it has struck. */
	private int ricochets;
	private double ricochetRange;
	private final java.util.Set<Integer> struckIds = new java.util.HashSet<>();
	/**
	 * A spinning throw ({@link #grind}): how long it grinds on the foe it strikes, how far into that it is (-1: not yet),
	 * and the foe. Its thrower holding Sneak keeps it there longer, up to {@link #GRIND_MOST}.
	 */
	private int grindTicks, grinding = -1, grindFoe = -1;
	/** A spinning throw cuts every this many ticks, for this share of its blow, and grinds at most this long (ticks). */
	static final int GRIND_EVERY = 5, GRIND_MOST = 60;
	static final float GRIND_SHARE = 0.4F;

	public ThrownWeapon(EntityType<? extends ThrownWeapon> type, Level level) {
		super(type, level);
	}

	public ThrownWeapon(Level level, LivingEntity owner, ItemStack weapon) {
		super(ArmoryEntities.THROWN_WEAPON, owner, level, weapon, null);
		this.entityData.set(DATA_ITEM, weapon.copyWithCount(1));
		this.comesBack = returning(weapon);
	}

	/** Whether {@code weapon} carries a Tinkerer's returning infusion (Jaymo's Kingdoms marks it; read by name, no Kingdoms needed). */
	private static boolean returning(ItemStack weapon) {
		net.minecraft.world.item.component.CustomData data = weapon.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
		return data != null && "returning".equals(data.copyTag().getStringOr("jaymoskingdoms_infusion", ""));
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

	/** It tumbles end over end (until it lands). Melee weapons spin except spears/polearms, which fly point-first. */
	public boolean spins() {
		ItemStack item = this.getItem();
		if (this.isInGround()) {
			return false;
		}
		if (item.getItem() instanceof ThrowingWeaponItem weapon) {
			return weapon.spins();
		}
		com.jaymospowers.combat.Armed.Kind kind = com.jaymospowers.combat.Armed.kind(item);
		if (kind != null && kind != com.jaymospowers.combat.Armed.Kind.POLE && !item.is(net.minecraft.tags.ItemTags.SPEARS)) {
			return true;
		}
		return Ranged.spins(item) || item.is(net.minecraft.tags.ItemTags.SWORDS) || item.is(net.minecraft.tags.ItemTags.AXES)
			|| com.jaymospowers.power.arsenal.ArsenalAxeThrow.throwable(item);
	}

	/** It was thrown this hard: times its own thrown damage. */
	public void power(float power) {
		this.power = power;
	}

	/** This is a hurled blade ({@code BladeThrow}): it deals {@code damage}, and {@code comesBack} to its thrower's hand. */
	public void hurled(float damage, boolean comesBack) {
		this.hurled = damage;
		this.comesBack = comesBack || returning(this.getItem());
	}

	/** It comes back to its thrower, and through a rift: once it has struck, stuck or flown its length it is at the hand at once. */
	public void riftHome() {
		this.comesBack = true;
		this.riftHome = true;
	}

	/** Whether it comes back to its thrower's hand. */
	public boolean comesBack() {
		return this.comesBack;
	}

	/**
	 * It is called home now, wherever it is (an Arsenal's relic or pinned weapon summoned back, {@code ArsenalClose}): a rift
	 * opens where it is and one at {@code owner}'s hand, and it is in that hand (or their pack) at once.
	 */
	public void summonHome(Player owner) {
		if (!(this.level() instanceof ServerLevel level) || owner.level() != level) {
			return;
		}
		Vec3 hand = owner.getEyePosition().add(0.0, -0.3, 0.0);
		com.jaymospowers.power.arsenal.ArsenalBlinks.rifts(level, owner, this.position(), hand, com.jaymospowers.power.arsenal.ArsenalVoid.isVoid(owner));
		this.grinding = -1;
		this.comesBack = true;
		this.rifted = true;
		this.dealtDamage = true;
		this.setNoPhysics(true);
		this.setPos(hand.x, hand.y, hand.z);
		this.flyHome();
	}

	/**
	 * A spinning throw (Sunfang's, {@code RelicWeapons}): the first foe it strikes it hangs on, spinning and cutting, for
	 * {@code ticks}, then it comes back to the hand through a rift.
	 */
	public void grind(int ticks) {
		this.grindTicks = ticks;
		this.comesBack = true;
	}

	/** Grinding on its foe (server): true while it is, so nothing else moves it. */
	private boolean grindOn() {
		if (this.grinding < 0 || !(this.level() instanceof ServerLevel level)) {
			return false;
		}
		Entity owner = this.getOwner();
		boolean held = owner instanceof Player player && player.isShiftKeyDown() && this.grinding < GRIND_MOST;
		if (!(level.getEntity(this.grindFoe) instanceof LivingEntity foe) || !foe.isAlive() || this.grinding >= this.grindTicks && !held) {
			this.grinding = -1;
			this.setNoPhysics(true);
			// home through a rift: one opens where it hangs, one at the hand
			if (owner instanceof LivingEntity thrower && thrower.level() == level) {
				Vec3 from = this.position();
				Vec3 hand = thrower.getEyePosition().add(0.0, -0.3, 0.0);
				com.jaymospowers.power.arsenal.ArsenalBlinks.rifts(level, thrower, from, hand, com.jaymospowers.power.arsenal.ArsenalVoid.isVoid(thrower));
				this.setPos(hand.x, hand.y, hand.z);
			}
			return false;
		}
		Vec3 at = foe.getBoundingBox().getCenter();
		this.setPos(at.x, at.y, at.z);
		this.setDeltaMovement(Vec3.ZERO);
		this.needsSync = true;
		if (this.grinding % GRIND_EVERY == 0) {
			float damage = (this.hurled >= 0.0F ? this.hurled : 4.0F) * GRIND_SHARE;
			foe.setInvulnerableTime(0);
			if (foe.hurtServer(level, this.damageSources().thrown(this, owner == null ? this : owner), damage)) {
				EnchantmentHelper.doPostAttackEffectsWithItemSourceOnBreak(level, foe, this.damageSources().thrown(this, owner == null ? this : owner),
					this.getWeaponItem(), item -> { });
			}
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, at.x, at.y, at.z, 4, 0.25, 0.25, 0.25, 0.2);
			this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.5F, 1.6F + this.random.nextFloat() * 0.2F);
		}
		this.grinding++;
		return true;
	}

	/** After each foe it strikes, it glances on to the next one its thrower is fighting, {@code hits} more times, looking {@code range} blocks for them. */
	public void ricochet(int hits, double range) {
		this.ricochets = hits;
		this.ricochetRange = range;
	}

	/** The pair's second baton, thrown ({@link TwinBatons#throwOne}): a copy nobody picks up, that goes home to the free hand. */
	private boolean baton() {
		return this.pickup == AbstractArrow.Pickup.DISALLOWED && TwinBatons.is(this.getPickupItemStackOrigin());
	}

	/** A blade that comes back: once it has struck, stuck or flown its length it turns and flies home through anything. True when it was caught (and is gone). */
	private boolean flyHome() {
		this.flown++;
		if (!this.dealtDamage && !this.isInGround() && !this.isNoPhysics() && this.flown <= RETURN_AFTER) {
			return false;
		}
		if (!(this.getOwner() instanceof Player owner) || !owner.isAlive() || owner.isSpectator() || owner.level() != this.level()) {
			if (this.baton()) {
				// (a baton's copy has nothing to lie for: the pair is whole again in its owner's hand)
				TwinBatons.home(this.getOwner() instanceof Player gone ? gone : null);
				this.discard();
				return true;
			}
			// nobody to fly to: it falls and lies like any other
			this.comesBack = false;
			this.setNoPhysics(false);
			return false;
		}
		this.dealtDamage = true;
		this.setNoPhysics(true);
		if (this.riftHome && !this.rifted && this.level() instanceof ServerLevel level) {
			// home through a rift: one opens where it is, one at the hand
			this.rifted = true;
			Vec3 hand = owner.getEyePosition().add(0.0, -0.3, 0.0);
			com.jaymospowers.power.arsenal.ArsenalBlinks.rifts(level, owner, this.position(), hand, com.jaymospowers.power.arsenal.ArsenalVoid.isVoid(owner));
			this.setPos(hand.x, hand.y, hand.z);
		}
		Vec3 to = owner.getEyePosition().add(0.0, -0.3, 0.0).subtract(this.position());
		if (to.length() < RETURN_CATCH) {
			ItemStack blade = this.getPickupItemStackOrigin().copy();
			if (this.pickup == AbstractArrow.Pickup.ALLOWED) {
				if (owner.getMainHandItem().isEmpty()) {
					owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, blade);
				} else if (!owner.getInventory().add(blade)) {
					this.spawnAtLocation((net.minecraft.server.level.ServerLevel)this.level(), blade);
				}
			}
			this.playSound(SoundEvents.TRIDENT_RETURN, 0.8F, 1.3F);
			if (this.baton()) {
				TwinBatons.home(owner);
			}
			this.discard();
			return true;
		}
		this.setDeltaMovement(this.getDeltaMovement().scale(0.8).add(to.normalize().scale(RETURN_PULL)));
		this.needsSync = true;
		return false;
	}

	/** A weapon pulled out of the Pocket Arsenal's rift goes back there when its time is up, thrown or not (true: it went). */
	private boolean backToTheRift() {
		if (this.tickCount % 20 != 0 || !com.jaymospowers.power.arsenal.Summoned.expired(this.getPickupItemStackOrigin(), this.level().getGameTime())) {
			return false;
		}
		com.jaymospowers.power.arsenal.ArsenalRelics.reclaim(((ServerLevel)this.level()).getServer(), this.getPickupItemStackOrigin());
		com.jaymospowers.power.arsenal.Summoned.dissolveEffects((ServerLevel)this.level(), this.position());
		this.discard();
		return true;
	}

	private boolean harpoon() {
		return this.getItem().is(Armory.ITEMS.get("harpoon"));
	}

	@Override
	public void tick() {
		if (this.inGroundTime > 4) {
			this.dealtDamage = true;
		}
		if (!this.level().isClientSide() && this.backToTheRift()) {
			return;
		}
		if (this.grindOn()) {
			return;
		}
		if (this.comesBack && !this.level().isClientSide() && this.flyHome()) {
			return;
		}
		if (!this.level().isClientSide() && !this.comesBack) {
			com.jaymospowers.gear.SeekingChip.steer(this);
		}
		super.tick();
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		// (a glancing throw doesn't strike the same one twice)
		return super.canHitEntity(entity) && !this.struckIds.contains(entity.getId());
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
		// (0.15.x) Tinkering's javelin, throwing axes and shuriken are thrown as this too, with their materials' damage
		float damage = this.hurled >= 0.0F ? this.hurled
			: this.power * (this.getItem().getItem() instanceof ThrowingWeaponItem weapon ? weapon.thrownDamage() : Ranged.thrownDamage(this.getItem()));
		DamageSource source = this.damageSources().thrown(this, owner == null ? this : owner);
		if (this.level() instanceof ServerLevel serverLevel) {
			damage = EnchantmentHelper.modifyDamage(serverLevel, this.getWeaponItem(), entity, source, damage);
		}
		this.dealtDamage = true;
		boolean hurt = entity.hurtOrSimulate(source, damage);
		if (hurt && this.grindTicks > 0 && this.grinding < 0 && entity instanceof LivingEntity && !this.level().isClientSide()) {
			// a spinning throw hangs on what it struck
			this.grinding = 0;
			this.grindFoe = entity.getId();
			this.setNoPhysics(true);
			return;
		}
		if (hurt) {
			if (this.level() instanceof ServerLevel serverLevel) {
				EnchantmentHelper.doPostAttackEffectsWithItemSourceOnBreak(serverLevel, entity, source, this.getWeaponItem(), item -> this.kill(serverLevel));
			}
			if (entity instanceof LivingEntity living) {
				this.doKnockback(living, source);
				this.doPostHurtEffects(living);
				if (this.harpoon() && owner != null) {
					Vec3 pull = owner.position().subtract(living.position());
					if (pull.lengthSqr() > 1.0E-4) {
						pull = pull.normalize().scale(HARPOON_PULL);
						living.push(pull.x, Math.max(0.2, pull.y), pull.z);
						living.syncVelocity = true;
					}
				}
			}
		}
		if (hurt && Ranged.breaksOnHit(this.getPickupItemStackOrigin(), this.random)) {
			this.playSound(SoundEvents.ITEM_BREAK.value(), 0.8F, 1.0F);
		}
		// a blunt weapon thrown bonks: whoever it strikes reels and is dazed (Stagger), and a stealth headshot can knock them out
		if (hurt && entity instanceof LivingEntity living && living.isAlive() && this.level() instanceof ServerLevel serverLevel
			&& com.jaymospowers.core.wounds.Knockout.isBlunt(this.getPickupItemStackOrigin())) {
			com.jaymospowers.combat.Stagger.stagger(serverLevel, living, owner instanceof LivingEntity by ? by : null, this.position(), 1.0F,
				com.jaymospowers.core.HitReactions.side(living, this.position()));
			com.jaymospowers.combat.Tempo.daze(living, BONK_DAZE);
			boolean head = this.getY() >= living.getEyeY() - 0.35;
			if (head && owner instanceof LivingEntity by && by.isCrouching()
				&& com.jaymospowers.ground.ThrownRocks.unsuspecting(living, by)
				&& !com.jaymospowers.core.wounds.Downed.passedOut(living)
				&& serverLevel.getRandom().nextFloat() < 0.85F * com.jaymospowers.core.wounds.Downed.headKnock(living)) {
				int ticks = living instanceof Player ? 300 + serverLevel.getRandom().nextInt(601)
					: com.jaymospowers.core.wounds.Knockout.npcTicks(serverLevel.getRandom());
				if (com.jaymospowers.core.wounds.Downed.knockOut(serverLevel, living, ticks, true, "message.jaymospowers.downed.knocked_rock",
					true, this.position())) {
					serverLevel.playSound(null, living.getX(), living.getEyeY(), living.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK,
						net.minecraft.sounds.SoundSource.NEUTRAL, 0.9F, 0.7F);
				}
			}
		}
		// a weapon that bites and leaves what it struck alive stays in it, where it struck, or hard armour turns it to their
		// feet (Lodged): not one that comes back to the hand, a copy nobody may take up (a twin baton), or one out of the
		// Pocket Arsenal's rift. The combat-mode throw always has the charge to stick.
		if (hurt && !this.comesBack && this.pickup != AbstractArrow.Pickup.DISALLOWED && !com.jaymospowers.power.arsenal.Summoned.is(this.getPickupItemStackOrigin())
			&& entity instanceof LivingEntity living && Lodged.stickThrown(this, living, this.getPickupItemStackOrigin(), hitResult.getLocation(),
			this.getDeltaMovement())) {
			return;
		}
		if (hurt && this.glance(entity)) {
			return;
		}
		if (entity.projectileReceivesSideEffectsOnHit(hurt)) {
			this.playSound(SoundEvents.TRIDENT_HIT, 0.8F, 1.2F);
			this.deflect(ProjectileDeflection.REVERSE, entity, this.owner, false, new Vec3(0.02, 0.2, 0.02));
		}
	}

	/** A glancing throw goes on from {@code struck} to the next foe: true if it did. */
	private boolean glance(Entity struck) {
		this.struckIds.add(struck.getId());
		if (this.ricochets <= 0 || !(this.getOwner() instanceof Player owner) || this.level().isClientSide()) {
			return false;
		}
		LivingEntity next = TwinBatons.nextFoe(this, owner, this.struckIds, this.ricochetRange);
		if (next == null) {
			return false;
		}
		this.ricochets--;
		this.dealtDamage = false;
		this.flown = 0;
		double speed = Math.max(this.getDeltaMovement().length(), 1.2);
		this.setDeltaMovement(next.getBoundingBox().getCenter().subtract(this.position()).normalize().scale(speed));
		this.needsSync = true;
		this.playSound(SoundEvents.SHIELD_BLOCK.value(), 0.7F, 1.6F);
		return true;
	}

	/** It never despawns: it lies where it fell until someone picks it up or calls it home. */
	public void lasting() {
		this.lasting = true;
	}

	/** It is stuck in the ground or a block. */
	public boolean lying() {
		return this.isInGround();
	}

	/** It has struck a creature (and strikes nothing more). */
	public boolean struck() {
		return this.dealtDamage;
	}

	@Override
	protected void tickDespawn() {
		if (!this.lasting) {
			super.tickDespawn();
		}
	}

	/** (0.18.118) It strikes nothing more: a blade left standing in a body (Lodged), a spear that glanced off (SpellThrows). */
	public void spent() {
		this.dealtDamage = true;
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
		if (player.getVehicle() == this) {
			// a rider (the Ride throw) does not pick up the weapon carrying them
			return;
		}
		if (this.ownedBy(player) || this.getOwner() == null) {
			super.playerTouch(player);
		}
	}

	@Override
	protected float getWaterInertia() {
		return this.harpoon() ? 0.99F : super.getWaterInertia();
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.dealtDamage = input.getBooleanOr("DealtDamage", false);
		this.hurled = input.getFloatOr("Hurled", -1.0F);
		this.comesBack = input.getBooleanOr("ComesBack", false);
		this.riftHome = input.getBooleanOr("RiftHome", false);
		this.power = input.getFloatOr("ThrowPower", 1.0F);
		this.lasting = input.getBooleanOr("Lasting", false);
		this.entityData.set(DATA_ITEM, this.getPickupItemStackOrigin().copyWithCount(1));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("DealtDamage", this.dealtDamage);
		output.putFloat("Hurled", this.hurled);
		output.putBoolean("ComesBack", this.comesBack);
		output.putBoolean("RiftHome", this.riftHome);
		output.putFloat("ThrowPower", this.power);
		output.putBoolean("Lasting", this.lasting);
	}
}
