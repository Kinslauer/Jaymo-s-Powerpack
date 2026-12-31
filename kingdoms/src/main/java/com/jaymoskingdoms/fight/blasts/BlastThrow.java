package com.jaymoskingdoms.fight.blasts;

import com.jaymoskingdoms.CreeperWard;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A blast throws some of what it breaks as real blocks ({@link ThrownBlock}) that land as blocks where they come down,
 * instead of all of it vanishing or dropping as items (Andy, 2026-12-02, after Incoming: Air Strikes &amp; Nukes). Every
 * vanilla explosion that breaks blocks does it: TNT and its chains, creepers, beds and anchors, a power's blast, a
 * dynamite stick ({@code mixin.BlastThrowMixin}); a cannon's explosive shell throws its own few ({@code Bombardment}).
 * <p>How fast each flies follows Incoming's crater ejecta law ({@code Ejecta}, GNU GPL v3, from Housen, Schmidt and
 * Holsapple's crater ejecta scaling): a block thrown from {@code x} of the way out from the middle leaves at
 * {@code C2 * sqrt(g * radius) * x^(-1/MU)}, at about 45 degrees, away from the middle. So the few nearest the middle are
 * flung far, and most, near the edge, tip over and land close by. Heavy stone flies a little slower than wood and soil.
 * <p>What's thrown: a whole solid block with open air or more of the blast beside it, that holds nothing (no chest, no
 * sign), isn't TNT (that's lit, for the chain) or glass (that shatters), and isn't inside a ward that puts the blast back
 * ({@link WardMend}, a court wizard's creeper ward). A blast picks at most {@link #PER_RADIUS} blocks for each block of its
 * size, never more than {@link #MOST_PER_BLAST}, and the server-wide caps in {@link ThrownBlock} hold over all blasts at
 * once. A blast smaller than {@link #SMALLEST} (a wind charge, a ghast's fireball) throws nothing, and nothing is thrown
 * under water (where a blast breaks nothing anyway).
 */
public final class BlastThrow {
	/** Blasts smaller than this (radius) throw nothing; how many a blast throws for each block of its radius, and the most. */
	static final float SMALLEST = 2.0F;
	static final double PER_RADIUS = 2.5;
	static final int MOST_PER_BLAST = 16;
	/** Each block the blast breaks is looked at with about this many times the share it needs to make its count. */
	static final double PICK_SPREAD = 2.0;
	/** The ejecta law (Incoming's {@code Ejecta}): mu and C2 for dry soil; nothing is thrown as if nearer than this share out. */
	static final double MU = 0.41, C2 = 0.55, FROM = 0.2;
	/** Gravity (blocks a tick, a falling block's). */
	static final double GRAVITY = 0.04;
	/** The throw's angle above level and how far either way it varies (degrees), and how far its heading strays (radians). */
	static final double ANGLE = 45.0, SPREAD = 10.0, HEADING_STRAY = 0.35;
	/** The fastest a block leaves (blocks a tick): this, and this more for each block of the blast's size, up to the most. */
	static final double FASTEST = 0.55, FASTEST_PER_RADIUS = 0.1, FASTEST_MOST = 1.2;
	/** Heavy blocks (at least this blast resistance: stone and cobble are 6, dirt and wood 0.5 to 3) leave this much slower. */
	static final float HEAVY = 3.5F;
	static final double HEAVY_SLOWER = 0.8;
	/** A blast this big or bigger sets this share of the burnable blocks it throws alight (a fiery blast sets them all). */
	static final float HOT_BLAST = 4.0F, HOT_SHARE = 0.12F;
	/** Blasts with more blocks than this skip the "open beside it" check against the blast's own list (too big to index). */
	static final int INDEX_MOST = 6000;

	private BlastThrow() {
	}

	/** One blast's throw: how many it may still throw and the chance each block it breaks is picked. */
	public static final class Throw {
		final ServerExplosion explosion;
		final Vec3 centre;
		final double radius;
		final boolean fiery, creeper;
		final double chance;
		final @Nullable LongOpenHashSet blown;
		int left;

		Throw(ServerExplosion explosion, int count, double chance, @Nullable LongOpenHashSet blown, boolean fiery) {
			this.explosion = explosion;
			this.centre = explosion.center();
			this.radius = explosion.radius();
			this.left = count;
			this.chance = chance;
			this.blown = blown;
			this.fiery = fiery;
			this.creeper = explosion.getDirectSourceEntity() instanceof Creeper;
		}

		/** Whether the block at {@code pos} ({@code state}), about to be broken, is thrown instead. */
		public boolean picks(ServerLevel level, BlockPos pos, BlockState state) {
			if (this.left <= 0 || !ThrownBlock.room() || level.getRandom().nextDouble() >= this.chance || !throwable(level, pos, state)) {
				return false;
			}
			if (!this.open(level, pos)) {
				return false;
			}
			// a ward puts the blast back: what's thrown would come back twice
			return !WardMend.warded(level, pos) && !(this.creeper && CreeperWard.isWarded(level.getServer(), pos));
		}

		/** Open air (or more of this blast) beside it: it has somewhere to fly out through. */
		private boolean open(ServerLevel level, BlockPos pos) {
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (Direction d : Direction.values()) {
				at.setWithOffset(pos, d);
				if (level.getBlockState(at).isAir() || this.blown != null && this.blown.contains(at.asLong())) {
					return true;
				}
			}
			return false;
		}

		/** The blast has broken the block at {@code pos}, which was {@code state}: throw it, whole. */
		public void thrown(ServerLevel level, BlockPos pos, BlockState state) {
			if (level.getBlockState(pos) == state) {
				// it didn't break after all (a block with its own way of taking a blast)
				return;
			}
			RandomSource r = level.getRandom();
			boolean hot = state.ignitedByLava() && (this.fiery || this.radius >= HOT_BLAST && r.nextFloat() < HOT_SHARE);
			if (ThrownBlock.launch(level, pos, state, velocity(this.centre, this.radius, pos, state, r), hot) != null) {
				this.left--;
			}
		}
	}

	/** The throw for {@code explosion}, about to break {@code blown}; null if it throws nothing. */
	public static @Nullable Throw plan(ServerExplosion explosion, List<BlockPos> blown) {
		Explosion.BlockInteraction how = explosion.getBlockInteraction();
		if (blown.isEmpty() || explosion.radius() < SMALLEST || !ThrownBlock.room()
			|| how != Explosion.BlockInteraction.DESTROY && how != Explosion.BlockInteraction.DESTROY_WITH_DECAY
			|| com.jaymoskingdoms.sailing.Bombardment.underwater(explosion.level(), BlockPos.containing(explosion.center()))) {
			return null;
		}
		int count = (int) Math.min(MOST_PER_BLAST, Math.round(explosion.radius() * PER_RADIUS));
		double chance = Math.min(1.0, count * PICK_SPREAD / blown.size());
		LongOpenHashSet index = null;
		if (blown.size() <= INDEX_MOST) {
			index = new LongOpenHashSet(blown.size());
			for (BlockPos pos : blown) {
				index.add(pos.asLong());
			}
		}
		boolean fiery = ((com.jaymoskingdoms.mixin.ServerExplosionFireAccessor) explosion).jaymoskingdoms$fire();
		return new Throw(explosion, count, chance, index, fiery);
	}

	/** Whether a blast may throw {@code state} whole: a full solid block holding nothing, not TNT or glass, not unbreakable. */
	static boolean throwable(ServerLevel level, BlockPos pos, BlockState state) {
		return !state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity() && !(state.getBlock() instanceof TntBlock)
			&& state.getSoundType() != SoundType.GLASS && state.getDestroySpeed(level, pos) >= 0.0F
			&& state.getBlock().getExplosionResistance() < com.jaymoskingdoms.sailing.Bombardment.TOUGHEST
			&& state.isCollisionShapeFullBlock(level, pos);
	}

	/**
	 * How fast (blocks a tick) a block of {@code state} at {@code pos} leaves a blast of {@code radius} at {@code centre}: by
	 * the ejecta law for how far out it was, about 45 degrees up, away from the middle.
	 */
	public static Vec3 velocity(Vec3 centre, double radius, BlockPos pos, BlockState state, RandomSource r) {
		Vec3 from = Vec3.atCenterOf(pos).subtract(centre);
		double out = Math.max(FROM, Math.min(1.0, from.length() / Math.max(1.0, radius)));
		double speed = C2 * Math.sqrt(GRAVITY * radius) * Math.pow(out, -1.0 / MU);
		speed = Math.min(speed, Math.min(FASTEST_MOST, FASTEST + FASTEST_PER_RADIUS * radius));
		if (state.getBlock().getExplosionResistance() >= HEAVY) {
			speed *= HEAVY_SLOWER;
		}
		double flat = Math.hypot(from.x, from.z);
		double heading = flat < 0.5 ? r.nextDouble() * Math.PI * 2.0 : Math.atan2(from.z, from.x) + r.triangle(0.0, HEADING_STRAY);
		double angle = Math.toRadians(ANGLE + r.triangle(0.0, SPREAD));
		double level = Math.cos(angle) * speed;
		return new Vec3(Math.cos(heading) * level, Math.sin(angle) * speed, Math.sin(heading) * level);
	}
}
