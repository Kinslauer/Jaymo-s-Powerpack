package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.wet.Wet;
import com.jaymospowers.power.zfighter.incursion.Upfall.Pull;
import com.jaymospowers.power.zfighter.incursion.Upfall.Stage;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A globe of water drawn up off a pond, a river or the sea under a falling world ({@link Upfall}; Andy's pick, "water
 * globes"). It wobbles as it goes, runs together with any other it touches ({@link #join}), and bursts on whatever it hits,
 * soaking who is there and putting fires out. The water itself stays where it is, and one in the air is never saved.
 * <p>
 * Its place is its middle, on both sides, which each move it along by its speed.
 */
public class Globe extends Entity {
	// ---- tuning ----
	/** How often one may come up near each player (ticks), how likely, how many spots are looked at, how far off, and how many there can be. */
	private static final int EVERY = 20, TRIES = 6, MOST = 10;
	private static final float CHANCE = 0.5F;
	private static final double NEAREST = 5.0, FURTHEST = 40.0, ROUND = 64.0;
	/** How big one comes up (its radius, blocks), and the biggest they run together to. */
	private static final float SMALL = 0.12F, LARGE = 0.34F, BIGGEST = 1.2F;
	/** How high they hang as each stage begins, and as the worlds touch (blocks). */
	private static final double[] HANGS = {0.0, 1.5, 4.0, 7.0, 10.0, 14.0};
	private static final double RISE = 0.05, SINK = 0.07, TAKES = 0.3, FALLS = 0.05, FASTEST = 1.2;
	private static final int STEER_EVERY = 5, LEAVES_WATER = 30, LASTS = 3600;
	/** How far off they draw each other, and how fast (blocks; blocks a tick). */
	private static final double SEEKS = 14.0, DRAWN = 0.012;
	/** How far past itself it splashes, and how long whoever it lands on is wet for its size (blocks; ticks a block of radius). */
	private static final double SPLASH = 1.2;
	private static final int WETS = 900;

	private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(Globe.class, EntityDataSerializers.FLOAT);
	public static EntityType<Globe> TYPE;
	private static final Set<Globe> UP = new HashSet<>();

	/** (Client) When it last ran together with another ({@link #tickCount}), for how hard it shakes. */
	private int shaken = -1000;

	public Globe(EntityType<? extends Globe> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("upfall_globe"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Globe>of(Globe::new, MobCategory.MISC)
			.sized(0.5F, 0.5F).fireImmune().noSave().noLootTable().clientTrackingRange(6).updateInterval(10).build(key));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Globe globe) {
				UP.add(globe);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Globe globe) {
				UP.remove(globe);
			}
		});
	}

	static void forget() {
		UP.clear();
	}

	// ---------------------------------------------------------------- coming up

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			Pull pull = Upfall.on(level);
			RandomSource random = level.getRandom();
			if (pull == null || !pull.has(Stage.LEAVES) || pull.left() < 1.0F || player.isSpectator() || random.nextFloat() >= CHANCE
				|| UP.stream().filter(g -> g.level() == level && g.distanceToSqr(player) < ROUND * ROUND).count() >= MOST) {
				continue;
			}
			for (int i = 0; i < TRIES; i++) {
				double a = random.nextDouble() * Math.PI * 2.0, far = Mth.lerp(Math.sqrt(random.nextDouble()), NEAREST, FURTHEST);
				int x = Mth.floor(player.getX() + Math.cos(a) * far), z = Mth.floor(player.getZ() + Math.sin(a) * far);
				if (!Loaded.made(level, x, z)) {
					continue;
				}
				BlockPos water = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
				Vec3 at = Vec3.atCenterOf(water);
				if (level.getFluidState(water).is(FluidTags.WATER) && level.getBlockState(water.above()).isAir() && Upfall.reaches(level, at.y) && !Upfall.held(level, at)) {
					of(level, at, Mth.lerp(random.nextFloat() * random.nextFloat(), SMALL, LARGE) * (0.8F + 0.5F * pull.near()));
					level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.AMBIENT, 0.15F, 1.8F);
					break;
				}
			}
		}
	}

	/** One of {@code size} (its radius) with its middle at {@code at}, put into the world. */
	static Globe of(ServerLevel level, Vec3 at, float size) {
		Globe globe = new Globe(TYPE, level);
		globe.size(size);
		globe.setPos(at);
		globe.setDeltaMovement(0.0, RISE * 0.5, 0.0);
		level.addFreshEntity(globe);
		return globe;
	}

	// ---------------------------------------------------------------- its size

	/** Its radius (blocks). */
	public float size() {
		return this.entityData.get(SIZE);
	}

	private void size(float size) {
		this.entityData.set(SIZE, size);
	}

	/** How hard it's shaking, 0 to 1: hardest just after it has run together with another. */
	public float shakes(float partialTicks) {
		return Mth.clamp(1.0F - (this.tickCount + partialTicks - this.shaken) / 40.0F, 0.0F, 1.0F);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (SIZE.equals(accessor)) {
			this.setBoundingBox(this.makeBoundingBox(this.position()));
			this.shaken = this.tickCount;
		}
	}

	@Override
	protected AABB makeBoundingBox(Vec3 position) {
		// (asked for once before it has a size at all)
		float half = this.entityData == null ? SMALL : this.size();
		return new AABB(position.x - half, position.y - half, position.z - half, position.x + half, position.y + half, position.z + half);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(SIZE, LARGE);
	}

	// ---------------------------------------------------------------- moving

	@Override
	public void tick() {
		super.tick();
		Pull pull = Upfall.on(this.level());
		boolean falls = pull == null || !pull.has(Stage.LEAVES);
		if (falls) {
			this.setDeltaMovement(this.getDeltaMovement().multiply(0.98, 1.0, 0.98).add(0.0, -FALLS, 0.0));
			if (this.getDeltaMovement().y < -FASTEST) {
				this.setDeltaMovement(this.getDeltaMovement().multiply(1.0, 0.0, 1.0).add(0.0, -FASTEST, 0.0));
			}
		}
		if (this.level() instanceof ServerLevel level) {
			if (this.hits(level, falls)) {
				this.burst(level);
				return;
			}
			if (!falls && (this.tickCount + this.getId()) % STEER_EVERY == 0) {
				this.steer(level, pull);
			}
		}
		this.setPos(this.position().add(this.getDeltaMovement()));
	}

	/** Whether it has run into something: a block, somebody, torn-up ground, or, coming down, water. */
	private boolean hits(ServerLevel level, boolean falls) {
		if (this.tickCount > LASTS || this.getY() < level.getMinY()) {
			return true;
		}
		if (this.tickCount < LEAVES_WATER) {
			return false;
		}
		AABB box = this.getBoundingBox().deflate(this.size() * 0.2);
		return !level.noCollision(this, box) || falls && level.getFluidState(this.blockPosition()).is(FluidTags.WATER)
			|| this.tickCount % 2 == 0 && !level.getEntities(this, box, e -> e.isAlive() && !e.isSpectator() && (e instanceof LivingEntity || e instanceof Clump)).isEmpty();
	}

	/** On its way to where it hangs, and to the nearest other; run together with one it touches. */
	private void steer(ServerLevel level, Pull pull) {
		Vec3 at = this.position(), v = this.getDeltaMovement();
		double x = v.x * 0.92, z = v.z * 0.92;
		Globe nearest = null;
		double near = SEEKS;
		for (Globe other : List.copyOf(UP)) {
			if (other == this || other.isRemoved() || other.level() != level) {
				continue;
			}
			double far = other.position().distanceTo(at) - this.size() - other.size();
			if (far < 0.0 && (this.size() > other.size() || this.size() == other.size() && this.getId() < other.getId()) && joined(this.size(), other.size()) <= BIGGEST) {
				this.join(other);
			} else if (far < near) {
				near = far;
				nearest = other;
			}
		}
		double to = Upfall.held(level, at) ? -1.0E3 : level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(at.x), Mth.floor(at.z)) + this.size()
			+ Adrift.along(HANGS, pull) * (0.4 + 0.6 * (Math.floorMod(this.getId() * 41, 100) / 100.0)) * pull.left() + 0.3 * Math.sin((level.getGameTime() + this.getId() * 23) * 0.04);
		double up = Mth.clamp((to - at.y) * 0.05, -SINK, RISE);
		if (nearest != null) {
			Vec3 way = nearest.position().subtract(at);
			if (way.horizontalDistanceSqr() > 1.0E-3) {
				Vec3 flat = way.horizontal().normalize().scale(DRAWN);
				x += flat.x;
				z += flat.z;
			}
			if (near < 4.0) {
				up = Mth.clamp(way.y * 0.06, -RISE, RISE);
			}
		}
		this.setDeltaMovement(x, Mth.lerp(TAKES, v.y, up), z);
		this.needsSync = true;
	}

	/** The size two of them make together: all the water of both. */
	static float joined(float a, float b) {
		return (float) Math.cbrt(a * a * a + b * b * b);
	}

	/** {@code other} runs into it. */
	void join(Globe other) {
		float mine = this.size(), share = other.size() * other.size() * other.size() / (mine * mine * mine + other.size() * other.size() * other.size());
		this.setPos(this.position().lerp(other.position(), share));
		this.size(joined(mine, other.size()));
		this.level().playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.AMBIENT_UNDERWATER_ENTER, SoundSource.AMBIENT, 0.4F, 1.6F);
		other.discard();
	}

	/** It bursts: whoever is there is wet, and fires under it go out. */
	void burst(ServerLevel level) {
		float size = this.size();
		double reach = size + SPLASH;
		int drops = (int) (30 + 160 * size);
		level.sendParticles(ParticleTypes.SPLASH, this.getX(), this.getY(), this.getZ(), drops, size * 0.6, size * 0.5, size * 0.6, 0.1);
		level.sendParticles(ParticleTypes.FALLING_WATER, this.getX(), this.getY(), this.getZ(), drops / 3, size * 0.6, size * 0.6, size * 0.6, 0.0);
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.AMBIENT, 0.3F + size * 0.6F, 1.4F - size * 0.4F);
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(this.position(), this.position()).inflate(reach), e -> e.isAlive() && !e.isSpectator())) {
			body.clearFire();
			Wet.soak(body, (int) (WETS * size));
			if (body.isSensitiveToWater()) {
				body.hurtServer(level, level.damageSources().drown(), 1.0F);
			}
		}
		BlockPos here = this.blockPosition();
		int r = Mth.ceil(reach);
		for (BlockPos pos : BlockPos.betweenClosed(here.offset(-r, -r - 1, -r), here.offset(r, r, r))) {
			if (level.getBlockState(pos).is(BlockTags.FIRE)) {
				level.removeBlock(pos, false);
			}
		}
		this.discard();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (!this.isRemoved()) {
			this.burst(level);
		}
		return true;
	}

	@Override
	public boolean isPickable() {
		return !this.isRemoved();
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		return distance < 80.0 * 80.0;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput in) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
	}
}
