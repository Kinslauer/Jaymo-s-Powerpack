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
 * A trebuchet (our own; the idea from Siegeworks): a counterweight stone thrower on a broad timber base, bigger and
 * longer reaching than the war parties' {@link Mangonel}, and too heavy to move once it's up. Ten parts go into it
 * ({@link #PARTS}). Loading: winch the arm down with an empty hand, {@link #WINCHES} turns, then put a stone (cobblestone
 * and the like) or a {@link SiegeEngines#FIRE_POT fire pot} in the sling. Sitting at it, its release is set by your
 * pitch: up to 45 degrees throws furthest (about {@link #SPEED}² / {@link SiegeStone#GRAVITY} blocks), higher drops it
 * nearer. A stone does {@link #DAMAGE} and smashes a {@link #BREACH}; a fire pot sets fires where it lands.
 */
public final class Trebuchet extends SiegeEngine {
	/** Turns of the winch to bring the arm down, then the load: the steps. */
	public static final int WINCHES = 4, STEPS = WINCHES + 1;
	/** How fast the stone leaves the sling (blocks per tick); it falls as a mangonel's stone does. */
	static final double SPEED = 2.0;
	/** Its stone's blow and breach, and a fire pot's. */
	static final float DAMAGE = 24.0F, FIRE_DAMAGE = 10.0F;
	static final Bombardment.Crater BREACH = new Bombardment.Crater(3.0, 2, 3, 9.0F, Bombardment.Strip.STRUCTURES, 16, false);
	static final Bombardment.Crater FIRE_BREACH = new Bombardment.Crater(3.2, 1, 2, 1.0F, Bombardment.Strip.FIRE, 30, false);
	/** How high over its foot the arm's pivot is, and where the sling lets go: this far ahead of and above the pivot. */
	static final double PIVOT = 4.0, RELEASE_UP = 3.6, RELEASE_AHEAD = 1.6;
	/** The arm's swing on the client: thrown in this long, then it swings back and settles. */
	public static final int THROW_TICKS = 10, SETTLE_TICKS = 30;

	/** What's in its sling: nothing, a stone, a fire pot. */
	private static final EntityDataAccessor<Integer> LOAD = SynchedEntityData.defineId(Trebuchet.class, EntityDataSerializers.INT);
	public static final int EMPTY = 0, STONE = 1, FIRE = 2;

	/** Base rails, cross beams, uprights, braces, the axle's iron, the arm, the counterweight box, its stones, the sling, the winch. */
	static final List<Part> PARTS = List.of(new Part(SiegeEngines.LOGS), new Part(SiegeEngines.PLANKS), new Part(SiegeEngines.LOGS),
		new Part(SiegeEngines.PLANKS), new Part(SiegeEngines.IRON), new Part(SiegeEngines.LOGS), new Part(SiegeEngines.PLANKS),
		new Part(SiegeEngines.STONES), new Part(SiegeEngines.ROPE), new Part(SiegeEngines.PLANKS));
	/** How many parts the model shows, one group each. */
	public static final int PARTS_DRAWN = PARTS.size();

	public static EntityType<Trebuchet> TYPE;

	public Trebuchet(EntityType<? extends Trebuchet> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("trebuchet"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Trebuchet>of(Trebuchet::new, MobCategory.MISC)
			.noLootTable()
			.sized(3.0F, 4.5F)
			.clientTrackingRange(10)
			.updateInterval(3)
			.build(key));
	}

	/** What's in the sling ({@link #EMPTY}, {@link #STONE} or {@link #FIRE}). */
	public int load() {
		return this.entityData.get(LOAD);
	}

	@Override
	public List<Part> parts() {
		return PARTS;
	}

	@Override
	public float health() {
		return 120.0F;
	}

	@Override
	public Item plans() {
		return SiegeEngines.TREBUCHET_PLANS;
	}

	@Override
	protected Vec3 seat() {
		// on the back beam, behind the winch
		return new Vec3(0.0, 0.35, -2.3);
	}

	@Override
	protected float traverse() {
		return 1.5F;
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
		return this.position().add(new Vec3(0.0, PIVOT + RELEASE_UP, RELEASE_AHEAD).yRot(-yaw * Mth.DEG_TO_RAD));
	}

	@Override
	public double burst() {
		return this.load() == FIRE ? FIRE_BREACH.radius() : BREACH.radius();
	}

	@Override
	public int steps() {
		return STEPS;
	}

	/** (siege-war-trains) A war party's crew brings its own stones. */
	@Override
	protected ItemStack warLoad() {
		return new ItemStack(net.minecraft.world.item.Items.COBBLESTONE);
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
		return Component.translatable(this.step() < WINCHES ? "hud.jaymoskingdoms.engine.trebuchet.winch"
			: this.step() < STEPS ? "hud.jaymoskingdoms.engine.trebuchet.load" : "hud.jaymoskingdoms.engine.ready", this.step(), WINCHES);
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
		// the arm's whip and the frame's groan as the counterweight drops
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
