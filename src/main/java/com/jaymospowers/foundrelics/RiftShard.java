package com.jaymospowers.foundrelics;

import com.jaymospowers.alchemy.bomb.BombStatus;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.arsenal.ArsenalBlinks;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The void-rift shard, from the End's cities: a splinter of the step the endermen take. Used, it carries its holder to the
 * furthest safe place to stand along their look, within {@link #REACH} blocks and in plain sight. It never puts them in a
 * block, over a drop, in a liquid or on anything that burns; with no such place it does nothing and costs nothing. Every
 * step wears it, and it is gone after {@link #STEPS}.
 */
public final class RiftShard extends Item {
	/** How far it steps, the least that counts as a step, and how far under the look it feels for a floor (blocks). */
	static final double REACH = 16.0, LEAST = 2.0;
	static final int FLOOR = 3;
	/** How high over a place looked at its floor may be (blocks): a step. */
	static final double STEP_UP = 0.6;
	/** How close together it tries places along the look (blocks). */
	static final double TRY = 0.5;
	/** Steps before it is worn away, and the wait after each (ticks). */
	static final int STEPS = 24, WAIT = 20 * 20;

	RiftShard(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer holder)) {
			return InteractionResult.SUCCESS;
		}
		if (FoundRelics.left(holder, this) > 0) {
			return InteractionResult.FAIL;
		}
		// (tied up, in something's grip or snuffed: a shard is no way out of that)
		Vec3 to = KingdomsCompat.bound(holder) || KingdomsCompat.grabbed(holder) || BombStatus.snuffed(holder) ? null : place(server, holder);
		if (to == null) {
			FoundRelics.nothing(holder, "shard.nowhere");
			return InteractionResult.FAIL;
		}
		ItemStack stack = holder.getItemInHand(hand);
		Vec3 from = holder.position();
		holder.stopRiding();
		holder.teleportTo(server, to.x, to.y, to.z, Set.of(), holder.getYRot(), holder.getXRot(), false);
		holder.setDeltaMovement(Vec3.ZERO);
		holder.syncVelocity = true;
		holder.resetFallDistance();
		ArsenalBlinks.rifts(server, holder, from, to, true);
		server.playSound(null, from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 0.8F);
		server.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 1.2F);
		FoundRelics.spend(holder, this, WAIT);
		stack.hurtAndBreak(1, holder, hand);
		return InteractionResult.SUCCESS;
	}

	/** The furthest place along {@code holder}'s look where they can safely stand, or null. */
	static @Nullable Vec3 place(ServerLevel level, ServerPlayer holder) {
		Vec3 eye = holder.getEyePosition(), look = holder.getLookAngle();
		HitResult wall = FoundRelics.wall(holder, REACH);
		if (wall.getType() != HitResult.Type.MISS) {
			// what is looked at itself, first: the top of a wall or a ledge just seen over
			Vec3 on = stand(level, holder, wall.getLocation().add(0.0, 0.01, 0.0));
			if (on != null && on.distanceToSqr(holder.position()) >= LEAST * LEAST) {
				return on;
			}
		}
		for (double d = wall.getLocation().distanceTo(eye); d >= LEAST; d -= TRY) {
			Vec3 spot = stand(level, holder, eye.add(look.scale(d)));
			if (spot != null && spot.distanceToSqr(holder.position()) >= LEAST * LEAST) {
				return spot;
			}
		}
		return null;
	}

	/** Where {@code holder} would stand at {@code at}, or on the first floor within {@link #FLOOR} blocks under it; null if that isn't safe or seen. */
	private static @Nullable Vec3 stand(ServerLevel level, ServerPlayer holder, Vec3 at) {
		if (!level.isLoaded(BlockPos.containing(at)) || !level.getWorldBorder().isWithinBounds(at)) {
			return null;
		}
		// (from a step up, so a carpet, a slab or a stair that is itself looked at is the floor)
		BlockHitResult floor = under(level, holder, at.add(0.0, STEP_UP, 0.0), at);
		if (floor.isInside()) {
			// (a low ceiling: from the place itself)
			floor = under(level, holder, at, at);
		}
		if (floor.getType() == HitResult.Type.MISS || floor.isInside()) {
			return null;
		}
		Vec3 spot = floor.getLocation();
		return safe(level, holder, spot) && seen(level, holder, spot) ? spot : null;
	}

	/** What lies under {@code from}, down to {@link #FLOOR} blocks below {@code at}. */
	private static BlockHitResult under(ServerLevel level, ServerPlayer holder, Vec3 from, Vec3 at) {
		return level.clip(new ClipContext(from, at.subtract(0.0, FLOOR, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, holder));
	}

	/** Room to stand up in, a floor right under, and nothing in or under it that hurts, drowns or carries off. */
	static boolean safe(ServerLevel level, ServerPlayer holder, Vec3 spot) {
		AABB box = holder.getDimensions(Pose.STANDING).makeBoundingBox(spot);
		if (!level.noCollision(holder, box) || level.containsAnyLiquid(box)) {
			return false;
		}
		if (level.noCollision(holder, new AABB(spot.x - 0.05, spot.y - 0.1, spot.z - 0.05, spot.x + 0.05, spot.y, spot.z + 0.05))) {
			return false;
		}
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 0.1, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			if (harmful(level.getBlockState(pos))) {
				return false;
			}
		}
		// (nor into a place where nothing teleports)
		return !BombStatus.zone(level, BlockPos.containing(spot));
	}

	private static boolean harmful(BlockState state) {
		return state.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(state) || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS)
			|| state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POWDER_SNOW)
			|| state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY);
	}

	/** Whether {@code holder} sees somebody standing at {@code spot}: their head or their middle. */
	private static boolean seen(ServerLevel level, ServerPlayer holder, Vec3 spot) {
		for (double up : new double[] {1.6, 0.9}) {
			if (level.clip(new ClipContext(holder.getEyePosition(), spot.add(0.0, up, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, holder))
				.getType() == HitResult.Type.MISS) {
				return true;
			}
		}
		return false;
	}

	@Override
	@SuppressWarnings("deprecation")
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymospowers.void_rift_shard").withStyle(ChatFormatting.GRAY));
	}
}
