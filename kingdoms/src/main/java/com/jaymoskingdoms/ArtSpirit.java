package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.Thralls;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A Sorcerer's summoned spirit (RPG classes patch 8, E19 and E20: each of the seven other elements' fourth art is "a summon";
 * the plan's examples "fire spirit", "frost wraith", "storm hawk"): the Fire Spirit, the Frost Wraith, the Storm Hawk, the Dawn
 * Wisp, the Grave Shade, the Blood Fiend and the Wild Sprite. One entity, its element chosen as it is called ({@link #summon}).
 * <ul>
 * <li><b>One per caster, timed:</b> calling one sends the last away; it lasts {@link #LIFE} ticks, and is held with
 * {@link Concentration} as the earth golem is (another held spell, a hard blow on its caller, or the caller gone, and it
 * fades).</li>
 * <li><b>Never saved with the world</b> and drops nothing.</li>
 * <li><b>Never hostile to its caller or to villagers:</b> it picks its foes only among its caller's foes ({@link ElementArts#foe})
 * that are not players or villagers: what hurt its caller, what its caller struck, or a monster near. Its caller's own blows
 * pass through it, and it is their friend to their healing ({@link OwnableEntity}).</li>
 * <li>It flies like a spirit (through what is in its way) at its caller's shoulder, or keeps its element's distance from its foe,
 * and every so often does its element's work ({@link Kind#act}): each element's art class says what.</li>
 * </ul>
 * Its harm is its caller's magic, so it can wake the Avatar's echo ({@link Avatar}). Drawn by the client's
 * {@code ArtSpiritRenderer}, each with a body of its own ({@code tools/rpg_art/spirits.py}).
 */
public final class ArtSpirit extends PathfinderMob implements OwnableEntity {
	/** Its health, armour and flying pace (blocks a tick at most). */
	static final double HEALTH = 16.0, ARMOR = 2.0, PACE = 0.55;
	/** How long it stays (ticks). */
	static final int LIFE = 20 * 45;
	/** How far round its caller it looks for a foe, how far from them it may chase one, and how often it looks (ticks). */
	static final double GUARD = 14.0, LEASH = 20.0;
	static final int LOOK_EVERY = 10;
	/** Where it hovers by its caller: how far to the side and how high over their feet. */
	static final double SHOULDER = 1.4, HOVER = 2.1;

	/** What a spirit does every so often: true if it did something. */
	interface Act {
		boolean act(ArtSpirit spirit, ServerLevel level, Player caller, @Nullable LivingEntity foe);
	}

	/** Each element's spirit: its colour, how near it keeps to its foe, how often it acts (ticks), and what it does. */
	record Kind(int colour, double keep, int every, Act act) {
	}

	/** The spirits by element, filled in by each element's arts class. */
	static final Map<String, Kind> KINDS = new HashMap<>();
	/** Caller → their spirit now. */
	private static final Map<UUID, UUID> CALLED = new HashMap<>();

	private static final EntityDataAccessor<String> ELEMENT = SynchedEntityData.defineId(ArtSpirit.class, EntityDataSerializers.STRING);

	public static EntityType<ArtSpirit> TYPE;

	private @Nullable UUID owner;
	private @Nullable LivingEntity foe;
	private float power = 1.0F;
	private int age;

	public ArtSpirit(EntityType<? extends ArtSpirit> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("art_spirit"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<ArtSpirit>of(ArtSpirit::new, MobCategory.MISC)
			.noLootTable().sized(0.5F, 0.9F).clientTrackingRange(8).build(key));
		FabricDefaultAttributeRegistry.register(TYPE, attributes());
		// a caller who leaves takes their spirit with them
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID had = CALLED.remove(handler.player.getUUID());
			if (had != null && handler.player.level().getEntity(had) instanceof ArtSpirit old) {
				old.fade();
			}
		});
	}

	static AttributeSupplier.Builder attributes() {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR).add(Attributes.FLYING_SPEED, PACE)
			.add(Attributes.MOVEMENT_SPEED, 0.3);
	}

	static void clear() {
		CALLED.clear();
	}

	/**
	 * {@code caller}'s spirit of {@code element} comes, for the art {@code spell} (held), at {@code power}: their last spirit goes.
	 * False if it couldn't come.
	 */
	static boolean summon(ServerLevel level, Player caller, String element, String spell, float power) {
		Kind kind = KINDS.get(element);
		if (kind == null) {
			return false;
		}
		UUID id = caller.getUUID();
		UUID had = CALLED.remove(id);
		if (had != null && level.getEntity(had) instanceof ArtSpirit old) {
			old.fade();
		}
		ArtSpirit spirit = TYPE.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (spirit == null) {
			return false;
		}
		Vec3 at = caller.position().add(0.0, HOVER, 0.0);
		spirit.snapTo(at.x, at.y, at.z, caller.getYRot(), 0.0F);
		spirit.owner = id;
		spirit.power = power;
		spirit.entityData.set(ELEMENT, element);
		AttributeInstance health = spirit.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(HEALTH * Math.max(0.75F, Math.min(1.5F, power)));
			spirit.setHealth(spirit.getMaxHealth());
		}
		level.addFreshEntity(spirit);
		CALLED.put(id, spirit.getUUID());
		UUID spiritId = spirit.getUUID();
		Concentration.hold(caller, spell, LIFE, () -> {
			if (level.getEntity(spiritId) instanceof ArtSpirit s) {
				s.fade();
			}
			CALLED.remove(id, spiritId);
		});
		Fx.blast(level, at, 1.2F, kind.colour());
		Fx.ring(level, caller.position().add(0.0, 0.05, 0.0), 1.6F, kind.colour());
		level.playSound(null, at.x, at.y, at.z, SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.PLAYERS, 0.9F, 1.4F);
		return true;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(ELEMENT, "fire");
	}

	/** Its element. */
	public String element() {
		return this.entityData.get(ELEMENT);
	}

	/** Its colour, for its motes and the light it comes and goes in. */
	public int colour() {
		Kind kind = KINDS.get(this.element());
		return kind == null ? Absorption.colour(this.element()) : kind.colour();
	}

	/** How hard its work hits (its caller's strength when it came). */
	float power() {
		return this.power;
	}

	/** Whose it is. */
	public @Nullable UUID owner() {
		return this.owner;
	}

	@Override
	public @Nullable EntityReference<LivingEntity> getOwnerReference() {
		return this.owner == null ? null : EntityReference.of(this.owner);
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean fireImmune() {
		return "fire".equals(this.element()) || super.fireImmune();
	}

	@Override
	public boolean canBreatheUnderwater() {
		return true;
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		// its caller's own blows (and their other spirits') pass through it
		if (this.owner != null && source.getEntity() != null && (this.owner.equals(source.getEntity().getUUID())
			|| source.getEntity() instanceof ArtSpirit other && this.owner.equals(other.owner))) {
			return false;
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public void tick() {
		// a spirit passes through what is in its way
		this.noPhysics = true;
		super.tick();
		this.noPhysics = false;
		this.setNoGravity(true);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		Player caller = this.owner == null ? null : level.getPlayerByUUID(this.owner);
		Kind kind = KINDS.get(this.element());
		if (++this.age >= LIFE || caller == null || !caller.isAlive() || caller.level() != level || kind == null) {
			fade();
			return;
		}
		if (this.age % LOOK_EVERY == 0) {
			look(caller);
		}
		if (this.foe != null && (!this.foe.isAlive() || this.foe.level() != level || this.foe.distanceTo(caller) > LEASH || !mayStrike(caller, this.foe))) {
			this.foe = null;
		}
		fly(caller, kind);
		if (this.age % kind.every() == 0 && kind.act().act(this, level, caller, this.foe)) {
			this.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
		}
		this.setAirSupply(this.getMaxAirSupply());
	}

	/** Whom it fights: what hurt its caller, what its caller struck, or the nearest monster near them; never a player or a villager. */
	private void look(Player caller) {
		if (this.foe != null && this.foe.isAlive()) {
			return;
		}
		LivingEntity pick = null;
		for (LivingEntity e : new LivingEntity[] {caller.getLastHurtByMob(), caller.getLastHurtMob()}) {
			if (e != null && e != this && mayStrike(caller, e) && e.distanceTo(caller) < GUARD) {
				pick = e;
				break;
			}
		}
		if (pick == null) {
			double best = GUARD * GUARD;
			for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, caller.getBoundingBox().inflate(GUARD), e -> e instanceof Enemy && e != this && mayStrike(caller, e))) {
				double d = e.distanceToSqr(caller);
				if (d < best && caller.hasLineOfSight(e)) {
					best = d;
					pick = e;
				}
			}
		}
		this.foe = pick;
	}

	/**
	 * Whether a spirit of {@code caller}'s may strike {@code e}: one of their foes, never a player, a villager, a spirit, or one
	 * of the caller's friends (their beasts and summons, their allies: {@link ElementArts#friend}) or thralls.
	 */
	static boolean mayStrike(Player caller, @Nullable LivingEntity e) {
		return e != null && e.isAlive() && !(e instanceof Player) && !(e instanceof AbstractVillager) && !(e instanceof ArtSpirit)
			&& ElementArts.foe(caller, e) && !ElementArts.friend(caller, e) && !Thralls.refuses(caller, e);
	}

	/** Toward its place: at its caller's shoulder, or {@link Kind#keep} from its foe; it turns to face what it is about. */
	private void fly(Player caller, Kind kind) {
		Vec3 want;
		LivingEntity facing;
		if (this.foe != null) {
			Vec3 at = this.foe.getBoundingBox().getCenter();
			Vec3 off = this.position().subtract(at);
			off = new Vec3(off.x, 0.0, off.z);
			off = off.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : off.normalize();
			want = at.add(off.scale(kind.keep())).add(0.0, kind.keep() > 2.0 ? 1.2 : 0.0, 0.0);
			facing = this.foe;
		} else {
			// a slow circle at the caller's shoulder
			double a = this.age * 0.05;
			want = caller.position().add(Math.cos(a) * SHOULDER, HOVER + Math.sin(this.age * 0.1) * 0.2, Math.sin(a) * SHOULDER);
			facing = caller;
		}
		Vec3 to = want.subtract(this.position());
		double far = to.length();
		Vec3 step = far < 0.05 ? Vec3.ZERO : to.scale(Math.min(PACE, far * 0.25) / far);
		this.setDeltaMovement(this.getDeltaMovement().scale(0.5).add(step.scale(0.5)));
		Vec3 look = facing.getEyePosition().subtract(this.getEyePosition());
		float yaw = (float) (Mth.atan2(look.z, look.x) * (180.0 / Math.PI)) - 90.0F;
		this.setYRot(yaw);
		this.yBodyRot = yaw;
		this.yHeadRot = yaw;
	}

	/** It fades into motes: gone, dropping nothing. */
	public void fade() {
		if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
			Fx.blast(level, this.getBoundingBox().getCenter(), 0.9F, this.colour());
			level.sendParticles(Fx.mote(this.colour(), 1.0F), this.getX(), this.getY(0.5), this.getZ(), 20, 0.3, 0.4, 0.3, 0.05);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ALLAY_HURT, SoundSource.NEUTRAL, 0.6F, 0.6F);
		}
		this.discard();
	}

	@Override
	public void die(DamageSource source) {
		// nothing left of it but motes
		fade();
	}
}
