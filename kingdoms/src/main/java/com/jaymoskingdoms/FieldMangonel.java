package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Bombardment;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * (siege-mangonel) A mangonel a player builds: the same stone thrower the war parties push to a siege ({@link Mangonel}),
 * timber on four wheels with an arm in a twisted skein of rope. Lighter and shorter reaching than the {@link Trebuchet},
 * but it rolls. Loading: winch the arm down with an empty hand, {@link #WINCHES} turns, then put a stone (cobblestone and
 * the like) or a {@link SiegeEngines#FIRE_POT fire pot} in its cup. Sitting at it, its release is set by your pitch.
 * An abandoned war party's mangonel can be taken over as one of these ({@link SiegeTakeover}).
 */
public final class FieldMangonel extends SiegeEngine {
	/** Turns of the winch to bring the arm down, then the load: the steps. */
	public static final int WINCHES = 2, STEPS = WINCHES + 1;
	/** How fast the stone leaves the cup (blocks per tick): as fast as a war party's mangonel throws. */
	static final double SPEED = SiegeStone.SPEED;
	/** Its stone's blow and breach, and a fire pot's. */
	static final float DAMAGE = SiegeStone.DAMAGE, FIRE_DAMAGE = 8.0F;
	static final Bombardment.Crater BREACH = SiegeStone.BREACH;
	static final Bombardment.Crater FIRE_BREACH = new Bombardment.Crater(2.6, 1, 2, 1.0F, Bombardment.Strip.FIRE, 30, false);
	/** Where the stone leaves the cup: this high, this far forward of its middle (as the war parties' mangonel). */
	static final double CUP_HEIGHT = Mangonel.CUP_HEIGHT, CUP_FORWARD = Mangonel.CUP_FORWARD;

	/** What's in its sling: nothing, a stone, a fire pot. */
	private static final EntityDataAccessor<Integer> LOAD = SynchedEntityData.defineId(FieldMangonel.class, EntityDataSerializers.INT);
	public static final int EMPTY = 0, STONE = 1, FIRE = 2;

	/** Its frame, its wheels, its uprights and stop beam, the skein of rope, the arm and cup, the iron on its axles. */
	static final List<Part> PARTS = List.of(new Part(SiegeEngines.LOGS), new Part(SiegeEngines.PLANKS), new Part(SiegeEngines.LOGS),
		new Part(SiegeEngines.ROPE), new Part(SiegeEngines.LOGS), new Part(SiegeEngines.IRON));
	/** How many parts the model shows, one group each. */
	public static final int PARTS_DRAWN = PARTS.size();

	public static EntityType<FieldMangonel> TYPE;

	public FieldMangonel(EntityType<? extends FieldMangonel> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("field_mangonel"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<FieldMangonel>of(FieldMangonel::new, MobCategory.MISC)
			.noLootTable()
			.sized(2.0F, 2.0F)
			.clientTrackingRange(10)
			.updateInterval(2)
			.build(key));
	}

	/** What's in the sling ({@link #EMPTY}, {@link #STONE} or {@link #FIRE}). */
	public int load() {
		return this.entityData.get(LOAD);
	}

	@Override
	public boolean mobile() {
		return true;
	}

	@Override
	public List<Part> parts() {
		return PARTS;
	}

	@Override
	public float health() {
		return 70.0F;
	}

	@Override
	public Item plans() {
		return SiegeEngines.MANGONEL_PLANS;
	}

	@Override
	protected Vec3 seat() {
		// on the back of the frame, at the winch
		return new Vec3(0.0, 0.3, -1.4);
	}

	@Override
	protected float traverse() {
		return 3.0F;
	}

	@Override
	public float minLay() {
		return 30.0F;
	}

	@Override
	public float maxLay() {
		return 75.0F;
	}

	@Override
	public double shotSpeed() {
		return SPEED;
	}

	@Override
	public double shotGravity() {
		return SiegeStone.GRAVITY;
	}

	@Override
	public Vec3 muzzle(float yaw, float lay) {
		return this.position().add(new Vec3(0.0, CUP_HEIGHT, CUP_FORWARD).yRot(-yaw * Mth.DEG_TO_RAD));
	}

	@Override
	public double burst() {
		return this.load() == FIRE ? FIRE_BREACH.radius() : BREACH.radius();
	}

	@Override
	public int steps() {
		return STEPS;
	}

	@Override
	protected boolean work(ServerLevel level, LivingEntity by, ItemStack held) {
		if (this.step() < WINCHES) {
			if (!held.isEmpty()) {
				return false;
			}
			this.setStep(this.step() + 1);
			level.playSound(null, this.getX(), this.getY() + 0.8, this.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.NEUTRAL, 1.0F,
				0.5F + this.step() * 0.08F);
			return true;
		}
		boolean fire = held.is(SiegeEngines.FIRE_POT);
		if (!fire && !SiegeEngines.stone(held)) {
			return false;
		}
		held.consume(1, by);
		this.entityData.set(LOAD, fire ? FIRE : STONE);
		this.setStep(STEPS);
		level.playSound(null, this.getX(), this.getY() + 0.5, this.getZ(), SoundEvents.STONE_PLACE, SoundSource.NEUTRAL, 1.0F, 0.8F);
		return true;
	}

	@Override
	protected Component loadingHint() {
		return Component.translatable(this.step() < WINCHES ? "hud.jaymoskingdoms.engine.field_mangonel.winch"
			: this.step() < STEPS ? "hud.jaymoskingdoms.engine.field_mangonel.load" : "hud.jaymoskingdoms.engine.ready", this.step(), WINCHES);
	}

	@Override
	protected void loose(ServerLevel level, LivingEntity by, float lay) {
		boolean fire = this.load() == FIRE;
		this.entityData.set(LOAD, EMPTY);
		Vec3 from = this.muzzle(this.getYRot(), lay);
		Vec3 forward = Vec3.directionFromRotation(0.0F, this.getYRot());
		double cos = Math.cos(lay * Mth.DEG_TO_RAD), sin = Math.sin(lay * Mth.DEG_TO_RAD);
		Vec3 velocity = new Vec3(forward.x * cos, sin, forward.z * cos).scale(SPEED);
		SiegeStone.thrown(level, by, from, velocity, fire ? FIRE_DAMAGE : DAMAGE, fire ? FIRE_BREACH : BREACH, fire);
		// the arm's whip against the stop beam
		level.playSound(null, this.getX(), this.getY() + 2.0, this.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.NEUTRAL, 2.0F, 0.4F);
		level.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.NEUTRAL, 1.2F, 0.5F);
		level.sendParticles(ParticleTypes.POOF, this.getX(), this.getY() + 0.3, this.getZ(), 10, 1.2, 0.1, 1.2, 0.02);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(LOAD, EMPTY);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(LOAD, input.getIntOr("load", EMPTY));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("load", this.load());
	}
}
