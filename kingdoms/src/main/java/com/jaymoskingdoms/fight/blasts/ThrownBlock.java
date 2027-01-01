package com.jaymoskingdoms.fight.blasts;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayDeque;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.phys.Vec3;

/**
 * A real block thrown out of a blast, tumbling as it flies, that lands as a block where it comes down. Ported from the
 * debris of Incoming: Air Strikes &amp; Nukes by ZentixUA (GNU GPL v3, see licenses/incoming): its blast debris
 * ({@code DebrisEntity}, {@code DebrisSpawner}) and the crater ejecta law of its smoke ({@code Ejecta}), rewritten for
 * Fabric and Minecraft 26.3.
 * <p>It is a falling block underneath, so it lands the way one does: as a block where there's room and footing, as its
 * item where there isn't, with the material's thud ({@link FallSounds}), and everything that already knows falling
 * blocks (frightened animals, tornadoes, gravity powers, tendrils) knows these too. On top of that it hurts whoever it
 * flies into, once each (Incoming's rule: as a falling block does, about 2 a block fallen and more the faster it goes,
 * here at most {@link #HIT_MOST}), trails dust (and smoke, if it was thrown burning) and is drawn tumbling
 * ({@code client.ThrownBlockRenderer}).
 * <p>How many fly is capped, for the sake of TNT chains: {@link #MOST_PER_TICK} thrown a tick over the whole server and
 * at most {@link #LIVE_MOST} in the air at once; past either, a blast's blocks break the old way.
 */
public class ThrownBlock extends FallingBlockEntity {
	public static EntityType<ThrownBlock> TYPE;

	/** Thrown at most this many a tick over the whole server, and at most this many in the air at once. */
	static final int MOST_PER_TICK = 48, LIVE_MOST = 320;
	/** It hurts only while faster than this (blocks a tick); the most one hit does. */
	static final double HIT_SPEED = 0.3;
	static final float HIT_MOST = 10.0F;
	/** It trails dust every this many ticks (client), and smoke as well if it's burning. */
	static final int TRAIL_EVERY = 2;

	private static final ArrayDeque<ThrownBlock> LIVE = new ArrayDeque<>();
	private static int thrownThisTick;

	/** Those it has hit (server): each only once. */
	private final IntSet hit = new IntOpenHashSet();
	/** One lifted and thrown by hand ({@link #lifted}): who by, how hard it strikes, and the ticks left of its lift (-1: let go). */
	private @org.jspecify.annotations.Nullable LivingEntity thrower;
	private float weight;
	private int lift = -1;

	public ThrownBlock(EntityType<? extends ThrownBlock> type, Level level) {
		super(type, level);
	}

	/** Its tumble (client): degrees a tick about the x axis, then the z, up to 20 either way, fixed by its id. */
	public float spinX() {
		return ((Mth.murmurHash3Mixer(this.getId()) & 0xFFFF) / 65535.0F - 0.5F) * 40.0F;
	}

	public float spinZ() {
		return ((Mth.murmurHash3Mixer(this.getId() * 31 + 7) & 0xFFFF) / 65535.0F - 0.5F) * 40.0F;
	}

	public static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("thrown_block"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<ThrownBlock>of(ThrownBlock::new, MobCategory.MISC)
			.noLootTable()
			.sized(0.98F, 0.98F)
			.clientTrackingRange(10)
			.updateInterval(20)
			.build(key));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			thrownThisTick = 0;
			LIVE.removeIf(Entity::isRemoved);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LIVE.clear();
			thrownThisTick = 0;
		});
	}

	/** Whether another block may be thrown now (the caps above). */
	public static boolean room() {
		return thrownThisTick < MOST_PER_TICK && LIVE.size() < LIVE_MOST;
	}

	/**
	 * Throws {@code state} from {@code pos} (where it stood, already gone) at {@code velocity} (blocks a tick); {@code burning}:
	 * it flies alight. Null if the caps are reached.
	 */
	public static @org.jspecify.annotations.Nullable ThrownBlock launch(ServerLevel level, BlockPos pos, BlockState state, Vec3 velocity, boolean burning) {
		if (!room() || state.isAir()) {
			return null;
		}
		ThrownBlock block = new ThrownBlock(TYPE, level);
		((com.jaymoskingdoms.mixin.FallingBlockStateAccessor) block).jaymoskingdoms$setBlockState(state);
		block.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
		block.xo = block.getX();
		block.yo = block.getY();
		block.zo = block.getZ();
		block.setStartPos(pos);
		block.setDeltaMovement(velocity);
		if (burning) {
			block.igniteForSeconds(6.0F);
		}
		level.addFreshEntity(block);
		LIVE.add(block);
		thrownThisTick++;
		return block;
	}

	/**
	 * A block torn out of the ground at {@code pos} by {@code by}, who lifts it over their head in {@code ticks} and holds it
	 * there till {@link #hurl}. It strikes for {@code weight}, as their blow, and passes them by.
	 */
	public static @org.jspecify.annotations.Nullable ThrownBlock lifted(ServerLevel level, BlockPos pos, BlockState state, LivingEntity by, float weight, int ticks) {
		ThrownBlock block = launch(level, pos, state, Vec3.ZERO, false);
		if (block != null) {
			block.thrower = by;
			block.weight = weight;
			block.lift = Math.max(1, ticks);
			block.setNoGravity(true);
		}
		return block;
	}

	/** Let go at {@code velocity} (blocks a tick). */
	public void hurl(Vec3 velocity) {
		this.lift = -1;
		this.setNoGravity(false);
		this.setDeltaMovement(velocity);
		this.syncVelocity = true;
		this.needsSync = true;
	}

	/** In its lifter's hands: up over their head, and there till they let go; it drops if they can't hold it any more. */
	private void inHand() {
		if (this.thrower == null || !this.thrower.isAlive() || this.thrower.isRemoved() || this.thrower.level() != this.level()) {
			this.hurl(Vec3.ZERO);
			return;
		}
		Vec3 over = this.thrower.position().add(0.0, this.thrower.getBbHeight() + 0.1, 0.0);
		Vec3 step = over.subtract(this.position()).scale(1.0 / Math.max(1, this.lift));
		this.lift = Math.max(1, this.lift - 1);
		this.setDeltaMovement(step);
		this.setPos(this.position().add(step));
		this.syncVelocity = true;
		this.needsSync = true;
	}

	@Override
	public void tick() {
		if (this.lift > 0 && !this.level().isClientSide()) {
			this.inHand();
			return;
		}
		Vec3 before = this.getDeltaMovement();
		boolean flying = !this.isRemoved();
		super.tick();
		if (this.isRemoved()) {
			if (flying && this.isOnFire() && this.onGround() && this.level() instanceof ServerLevel level) {
				this.lightWhereItLands(level);
			}
			return;
		}
		if (this.level() instanceof ServerLevel level) {
			if (before.lengthSqr() > HIT_SPEED * HIT_SPEED) {
				this.hitWhoItMeets(level, before);
			}
		} else if (this.tickCount % TRAIL_EVERY == 0 && !this.onGround()) {
			this.trail();
		}
	}

	/** Hurts whoever it flies into this tick, once each, by how far it has fallen and how fast it goes. */
	private void hitWhoItMeets(ServerLevel level, Vec3 v) {
		for (Entity e : level.getEntities(this, this.getBoundingBox().expandTowards(v).inflate(0.2), e -> e instanceof LivingEntity && e.isAlive() && e != this.thrower
			&& !(this.thrower instanceof com.jaymoskingdoms.monsters.Ogre && e instanceof com.jaymoskingdoms.monsters.Ogre))) {
			if (!this.hit.add(e.getId())) {
				continue;
			}
			if (this.thrower != null) {
				e.hurtServer(level, level.damageSources().mobProjectile(this, this.thrower), this.weight);
				continue;
			}
			float damage = (float) Mth.clamp(this.fallDistance * 2.0 + v.length() * 3.0, 2.0, HIT_MOST);
			e.hurtServer(level, level.damageSources().fallingBlock(this), damage);
		}
	}

	/**
	 * Landing alight (Incoming's hot debris), it sets fire to what it came down on, on top of itself if it landed as a
	 * block, only where a flint and steel could and the game lets fire spread.
	 */
	private void lightWhereItLands(ServerLevel level) {
		BlockPos at = this.blockPosition();
		BlockPos fire = level.getBlockState(at).is(this.getBlockState().getBlock()) ? at.above() : at;
		if (Loaded.made(level, fire) && level.canSpreadFireAround(fire) && BaseFireBlock.canBePlacedAt(level, fire, Direction.UP)) {
			level.setBlock(fire, BaseFireBlock.getState(level, fire), Block.UPDATE_ALL);
		}
	}

	/** A little of its own dust behind it as it flies (and smoke, if it's alight). */
	private void trail() {
		BlockState state = this.getBlockState();
		this.level().addParticle(new BlockParticleOption(ParticleTypes.FALLING_DUST, state), this.getX(), this.getY() + 0.5, this.getZ(), 0.0, 0.0, 0.0);
		if (this.isOnFire()) {
			this.level().addParticle(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY() + 0.6, this.getZ(), 0.0, 0.02, 0.0);
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		// (one saved in someone's hands falls)
		this.setNoGravity(false);
		if (this.level() instanceof ServerLevel) {
			LIVE.add(this);
		}
	}
}
