package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BlockCluster.Piece;
import com.jaymospowers.core.Debris;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.incursion.Upfall.Pull;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/**
 * Ground torn loose under a falling world ({@link Upheaval}), and what it gathers into: a flower, a lump of earth, or by the
 * end a mass as big as a house (Andy's pick, "clump boulder"). It hangs over the land, drawn to others of its kind and
 * grown by each one it meets, up to {@link #MOST} blocks.
 * <ul>
 * <li>When the pull lets go it comes down, hurts whoever is under it, and its blocks lie where they fell.</li>
 * <li>Over a town, or with mob griefing off, they break up instead of being left there.</li>
 * <li>Hitting it knocks blocks off. It's saved with the land it hangs over, so none of that is lost.</li>
 * </ul>
 * Its place is the middle of its middle block, on both sides, which each move it along by its speed.
 */
public class Clump extends Entity {
	// ---- tuning ----
	/** The most blocks one can be (a small house's worth). */
	public static final int MOST = 160;
	/** How high the smallest and the biggest hang as each stage begins, and as the worlds touch (blocks). */
	private static final double[] HANGS = {0.0, 1.2, 3.5, 7.0, 11.0, 15.0}, HANGS_BIG = {0.0, 3.0, 10.0, 18.0, 28.0, 38.0};
	private static final double LEAST_SHARE = 0.55;
	/** How fast it rises and sinks (blocks a tick), how quickly it takes that up, and how often that's worked out (ticks). */
	private static final double RISE = 0.09, SINK = 0.1, TAKES = 0.25;
	private static final int STEER_EVERY = 5;
	/** For this long after it tears out nothing stops it, so it gets clear of its hole (ticks). */
	private static final int CLEARS = 50;
	/** How far off they draw each other, how fast, and how near they join (blocks; blocks a tick). */
	private static final double SEEKS = 40.0, DRAWN = 0.09, JOINS = 0.4;
	/** Let go of: how it gathers speed, and how fast it may fall. */
	private static final double FALLS = 0.045, FASTEST = 1.8;
	/** Landing this fast or slower hurts nobody; past it, this much for each block a tick and for its size, up to the last. */
	private static final double SOFT = 0.35;
	private static final float HURTS = 5.0F, HURTS_MOST = 40.0F;
	/** Blocks knocked off for each point of damage, and how often one of them drops. */
	private static final float BREAKS = 0.6F, DROPS = 0.35F;

	/** Its blocks, by where they sit from its middle one. Kept with it, and everyone near sees them. */
	public static final AttachmentType<List<Piece>> PIECES = AttachmentRegistry.create(JaymosPowers.id("upfall_clump"), builder -> builder
		.persistent(RecordCodecBuilder.<Piece>create(i -> i.group(
			BlockState.CODEC.xmap(Block::getId, Block::stateById).fieldOf("state").forGetter(Piece::state),
			Codec.INT.fieldOf("x").forGetter(Piece::x),
			Codec.INT.fieldOf("y").forGetter(Piece::y),
			Codec.INT.fieldOf("z").forGetter(Piece::z)).apply(i, Piece::new)).listOf())
		.syncWith(Piece.STREAM_CODEC.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));

	/** The blocks its box was last made for, and half that box (blocks). */
	private @Nullable List<Piece> boxed;
	private double half;
	/** (Client) What its renderer keeps of it between frames. */
	public @Nullable Object look;

	public Clump(EntityType<? extends Clump> type, Level level) {
		super(type, level);
	}

	/** One with its middle at {@code at}, put into the world. */
	static Clump of(ServerLevel level, List<Piece> pieces, Vec3 at) {
		Clump clump = new Clump(Upheaval.CLUMP, level);
		clump.setAttached(PIECES, List.copyOf(pieces));
		clump.setPos(at);
		clump.box();
		level.addFreshEntity(clump);
		return clump;
	}

	public List<Piece> pieces() {
		List<Piece> pieces = this.getAttached(PIECES);
		return pieces == null ? List.of() : pieces;
	}

	/** Half as wide as it is (blocks). */
	public double half() {
		return Math.max(0.45, this.half);
	}

	/** Its box fits its blocks. */
	private void box() {
		List<Piece> pieces = this.pieces();
		if (pieces == this.boxed) {
			return;
		}
		this.boxed = pieces;
		double far = 0.0;
		for (Piece p : pieces) {
			far += Math.sqrt(p.x() * p.x() + p.y() * p.y() + p.z() * p.z());
		}
		// (a ball's blocks are three quarters of its radius from the middle, taken together)
		this.half = pieces.size() <= 1 ? 0.45 : 0.5 + far / pieces.size() * 1.1;
		this.setBoundingBox(this.makeBoundingBox(this.position()));
	}

	@Override
	protected AABB makeBoundingBox(Vec3 position) {
		double half = this.half();
		return new AABB(position.x - half, position.y - half, position.z - half, position.x + half, position.y + half, position.z + half);
	}

	// ---------------------------------------------------------------- moving

	@Override
	public void tick() {
		super.tick();
		this.box();
		Level level = this.level();
		boolean held = GravityPower.lifted(this);
		Pull pull = Upfall.on(level);
		boolean falls = !held && (pull == null || !pull.has(Upfall.Stage.LEAVES));
		if (falls) {
			Vec3 v = this.getDeltaMovement();
			this.setDeltaMovement(v.x * 0.98, Math.max(-FASTEST, v.y - FALLS), v.z * 0.98);
		} else if (!held && level instanceof ServerLevel here && (this.tickCount + this.getId()) % STEER_EVERY == 0) {
			this.steer(here, pull);
			if (this.isRemoved()) {
				return;
			}
		}
		double speed = -this.getDeltaMovement().y;
		this.noPhysics = !falls && this.tickCount < CLEARS;
		this.move(MoverType.SELF, this.getDeltaMovement());
		if (falls && level instanceof ServerLevel here) {
			if (this.verticalCollisionBelow) {
				this.land(here, speed);
			} else if (this.getY() < level.getMinY() - 16) {
				this.discard();
			}
		}
	}

	/** On its way to where it hangs, and to the nearest it could join; joined to one it has met. */
	private void steer(ServerLevel level, Pull pull) {
		int size = this.pieces().size();
		if (size == 0) {
			this.discard();
			return;
		}
		Vec3 at = this.position(), v = this.getDeltaMovement();
		double x = v.x * 0.85, z = v.z * 0.85;
		Clump nearest = null;
		double near = SEEKS;
		for (Clump other : List.copyOf(Upheaval.UP)) {
			if (other == this || other.level() != level || other.isRemoved() || !pull.has(Upfall.Stage.GATHERING) || pull.left() < 1.0F) {
				continue;
			}
			double far = other.position().distanceTo(at) - this.half() - other.half();
			int both = size + other.pieces().size();
			if (both > MOST) {
				// too big to join: they keep clear of each other
				if (far < 1.5) {
					Vec3 away = at.subtract(other.position()).horizontal();
					if (away.lengthSqr() > 1.0E-4) {
						away = away.normalize().scale(DRAWN * 0.5);
						x += away.x;
						z += away.z;
					}
				}
				continue;
			}
			if (far < JOINS && (size > other.pieces().size() || size == other.pieces().size() && this.getId() < other.getId())) {
				this.join(level, other);
				size = this.pieces().size();
			} else if (far < near) {
				near = far;
				nearest = other;
			}
		}
		double lift = 0.0;
		if (nearest != null) {
			// (up or down to it as well, once they're close, or they'd pass over and under each other)
			Vec3 to = nearest.position().subtract(at);
			Vec3 way = to.horizontal();
			double pace = DRAWN * 0.35 / Math.cbrt(size);
			if (way.lengthSqr() > 0.01) {
				way = way.normalize().scale(pace);
				x += way.x;
				z += way.z;
			}
			lift = near < 8.0 ? Mth.clamp(to.y * 0.05, -RISE, RISE) : 0.0;
		}
		// it won't be drawn in over a town
		Vec3 ahead = new Vec3(x, 0.0, z);
		if (ahead.lengthSqr() > 1.0E-4 && (this.tickCount / STEER_EVERY) % 4 == 0
			&& ZFighterKingdoms.protectedLand(level, BlockPos.containing(at.add(ahead.normalize().scale(this.half() + 6.0))), 0.0)) {
			x = -x;
			z = -z;
		}
		double to = Upfall.held(level, at) ? -1.0E3 : level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(at.x), Mth.floor(at.z)) + this.half() + this.hangs(pull, size)
			+ 0.3 * Math.sin((level.getGameTime() + this.getId() * 17) * 0.03);
		double up = lift != 0.0 ? lift : Mth.clamp((to - at.y) * 0.05, -SINK, RISE);
		this.setDeltaMovement(x, Mth.lerp(TAKES, v.y, up), z);
		this.needsSync = true;
	}

	/** How high over the ground one of {@code size} blocks hangs. */
	private double hangs(Pull pull, int size) {
		double share = LEAST_SHARE + (1.0 - LEAST_SHARE) * (Math.floorMod(this.getUUID().hashCode(), 100) / 100.0);
		return Mth.lerp(Math.min(1.0, size / (double) MOST * 1.5), Adrift.along(HANGS, pull), Adrift.along(HANGS_BIG, pull)) * share * pull.left();
	}

	// ---------------------------------------------------------------- growing

	/** {@code other} runs into it: its blocks stick on where they met. */
	void join(ServerLevel level, Clump other) {
		List<Piece> added = other.pieces();
		this.setAttached(PIECES, stuck(this.pieces(), added, other.position().subtract(this.position())));
		this.box();
		if (added.size() > 2) {
			Vec3 met = this.position().lerp(other.position(), 0.5);
			Debris.puff(level, BlockPos.containing(met), added.get(0).blockState(), 0.8F);
			level.playSound(null, met.x, met.y, met.z, added.get(0).blockState().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.5F, 0.5F);
		}
		other.discard();
	}

	/** {@code pieces} with each of {@code added} (off by {@code off}) moved in along its way to the middle until it touches. */
	static List<Piece> stuck(List<Piece> pieces, List<Piece> added, Vec3 off) {
		List<Piece> out = new ArrayList<>(pieces);
		Set<BlockPos> taken = new HashSet<>();
		int widest = 1;
		for (Piece p : pieces) {
			taken.add(new BlockPos(p.x(), p.y(), p.z()));
			widest = Math.max(widest, Math.max(Math.abs(p.x()), Math.max(Math.abs(p.y()), Math.abs(p.z()))));
		}
		// (the nearest first, so the rest pile up on them)
		List<Piece> order = new ArrayList<>(added);
		order.sort(Comparator.comparingDouble(p -> off.add(p.x(), p.y(), p.z()).lengthSqr()));
		for (Piece p : order) {
			Vec3 way = off.add(p.x(), p.y(), p.z());
			way = way.lengthSqr() < 1.0E-3 ? new Vec3(0.0, 1.0, 0.0) : way.normalize();
			BlockPos free = null;
			for (double t = (widest + 2) * 1.8; t >= 0.0; t -= 0.5) {
				BlockPos cell = new BlockPos((int) Math.round(way.x * t), (int) Math.round(way.y * t), (int) Math.round(way.z * t));
				if (taken.contains(cell)) {
					break;
				}
				free = cell;
			}
			if (free != null) {
				taken.add(free);
				widest = Math.max(widest, Math.max(Math.abs(free.getX()), Math.max(Math.abs(free.getY()), Math.abs(free.getZ()))));
				out.add(new Piece(p.state(), free.getX(), free.getY(), free.getZ()));
			}
		}
		return List.copyOf(out);
	}

	// ---------------------------------------------------------------- coming down, and breaking

	/** Down, at {@code speed} (blocks a tick): whoever is under it is hurt, and it lies where it fell. */
	void land(ServerLevel level, double speed) {
		List<Piece> pieces = new ArrayList<>(this.pieces());
		int size = pieces.size();
		if (speed > SOFT) {
			float hurts = (float) Math.min(HURTS_MOST, (speed - SOFT) * HURTS * Math.sqrt(size));
			for (LivingEntity under : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.3, 1.0, 0.3), LivingEntity::isAlive)) {
				under.hurtServer(level, level.damageSources().fallingBlock(this), hurts);
			}
		}
		boolean lies = Upheaval.allowed(level) && !ZFighterKingdoms.protectedLand(level, this.blockPosition(), 0.0);
		BlockPos middle = BlockPos.containing(this.position());
		// (its lowest blocks first, for the rest to come down on)
		pieces.sort(Comparator.comparingInt(Piece::y));
		int puffs = 0;
		for (Piece p : pieces) {
			BlockPos to = middle.offset(p.x(), p.y(), p.z());
			BlockState state = p.blockState();
			if (puffs++ % Math.max(1, size / 10) == 0) {
				Debris.puff(level, to, state, 1.0F);
			}
			if (!lies || !lay(level, to, state)) {
				this.drop(level, state);
			}
		}
		Vec3 at = this.position();
		level.playSound(null, at.x, at.y, at.z, pieces.isEmpty() ? SoundEvents.GRAVEL_BREAK : pieces.get(0).blockState().getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.5F, 0.6F);
		if (size > 20 && speed > SOFT) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 2.0F, 0.5F);
			Shakes.around(level, at, 16.0 + size * 0.2, 1.0F);
		}
		this.discard();
	}

	/** {@code state} laid at {@code at}, or as far under it as there's nothing in the way. False where it can't lie. */
	private static boolean lay(ServerLevel level, BlockPos at, BlockState state) {
		if (!level.isInWorldBounds(at) || !open(level, at)) {
			return false;
		}
		for (int i = 0; i < 48 && level.isInWorldBounds(at.below()) && open(level, at.below()); i++) {
			at = at.below();
		}
		return state.canSurvive(level, at) && level.isUnobstructed(state, at, CollisionContext.empty()) && level.setBlock(at, state, Block.UPDATE_ALL);
	}

	private static boolean open(ServerLevel level, BlockPos pos) {
		BlockState there = level.getBlockState(pos);
		return there.isAir() || there.canBeReplaced();
	}

	private void drop(ServerLevel level, BlockState state) {
		if (level.getRandom().nextFloat() < DROPS) {
			ItemStack stack = new ItemStack(state.getBlock());
			if (!stack.isEmpty()) {
				Block.popResource(level, this.blockPosition(), stack);
			}
		}
	}

	/** Struck: its outermost blocks come off. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (this.isRemoved() || amount <= 0.0F || source.is(DamageTypeTags.IS_FIRE)) {
			return false;
		}
		List<Piece> pieces = new ArrayList<>(this.pieces());
		pieces.sort(Comparator.comparingInt(p -> p.x() * p.x() + p.y() * p.y() + p.z() * p.z()));
		int off = Math.min(pieces.size(), Math.max(1, Math.round(amount * BREAKS)));
		for (int i = 0; i < off; i++) {
			Piece p = pieces.remove(pieces.size() - 1);
			if (i < 6) {
				Debris.puff(level, BlockPos.containing(this.position().add(p.x(), p.y(), p.z())), p.blockState(), 1.0F);
			}
			this.drop(level, p.blockState());
			if (i == 0) {
				level.playSound(null, this.getX(), this.getY(), this.getZ(), p.blockState().getSoundType().getBreakSound(), SoundSource.BLOCKS, 1.2F, 0.8F);
			}
		}
		if (pieces.isEmpty()) {
			this.discard();
		} else {
			this.setAttached(PIECES, List.copyOf(pieces));
			this.box();
		}
		return true;
	}

	@Override
	public boolean isPickable() {
		return !this.isRemoved();
	}

	@Override
	public boolean shouldRenderAtSqrDistance(double distance) {
		double seen = 56.0 + this.half() * 32.0;
		return distance < seen * seen;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
	}

	// (its blocks are an attachment, saved with it)
	@Override
	protected void readAdditionalSaveData(ValueInput in) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput out) {
	}
}
