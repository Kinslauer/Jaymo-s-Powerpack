package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.rig.RigImplant;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Things webbed shut (Andy's "Silk and fire" picks). A tapped Web Shot that hits a door, a gate, a trapdoor or a chest sticks it as
 * it is: it won't open (or close), by hand, by a villager or by redstone. A lever or a button stays the way it stood. A
 * dropped item it hits is carried off and hangs on the wall behind. Web is web: a blade or anything alight takes it off at
 * once, a few punches do too ({@link WebCut#SEAL}), and it frays by itself after {@link #LASTS}.
 * <p>The marks are on each level, synced to everyone: the client draws the web and knows not to guess a door open. They
 * last only as long as the server runs: a world comes back with nothing webbed.
 */
public final class WebSeals {
	/** How long a web holds (ticks), and the most there may be in one world: the oldest goes first. */
	public static final int LASTS = 6000, MOST = 96;
	/** A webbed item is carried this far at most to a wall (blocks), rising this much a block on the way. */
	static final double CARRY = 12.0, RISE = 0.3;
	/** A pellet this near a dropped item catches it (blocks). */
	static final double ITEM_NEAR = 0.45;
	/** The look for fire comes this often (ticks). */
	private static final int BURN_EVERY = 5;

	/** One web: about the middle of what it holds, which side it came from, whose sort of web, and whether it's an item it holds. */
	public record Mark(Vec3 at, int face, boolean dark, boolean item) {
		public static final StreamCodec<ByteBuf, Mark> STREAM_CODEC = StreamCodec.composite(Vec3.STREAM_CODEC, Mark::at, ByteBufCodecs.VAR_INT, Mark::face,
			ByteBufCodecs.BOOL, Mark::dark, ByteBufCodecs.BOOL, Mark::item, Mark::new);

		public BlockPos pos() {
			return BlockPos.containing(at);
		}
	}

	public static final AttachmentType<List<Mark>> MARKS = AttachmentRegistry.create(JaymosPowers.id("web_seals"),
		builder -> builder.syncWith(Mark.STREAM_CODEC.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));
	/** On an item hanging in web, saved with it: one that comes back without its web (the server was stopped) falls. */
	static final AttachmentType<Boolean> HUNG = AttachmentRegistry.create(JaymosPowers.id("web_hung"), builder -> builder.persistent(Codec.BOOL));

	/** A mark, with what the server keeps of it: the block as it was stuck, or the item. */
	private record Seal(ResourceKey<Level> dimension, Mark mark, @Nullable BlockState state, @Nullable UUID item, long until) {
	}

	private static final List<Seal> SEALS = new ArrayList<>();
	private static long clock;

	private WebSeals() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WebSeals::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Seal seal : List.copyOf(SEALS)) {
				remove(server, seal);
			}
			SEALS.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item && item.hasAttached(HUNG) && SEALS.stream().noneMatch(s -> item.getUUID().equals(s.item()))) {
				drop(item);
			}
		});
		// before anything else gets to say what a click on the block does
		Identifier first = JaymosPowers.id("web_seals");
		UseBlockCallback.EVENT.addPhaseOrdering(first, Event.DEFAULT_PHASE);
		UseBlockCallback.EVENT.register(first, WebSeals::use);
		AttackBlockCallback.EVENT.addPhaseOrdering(first, Event.DEFAULT_PHASE);
		AttackBlockCallback.EVENT.register(first, (player, level, hand, pos, side) ->
			at(level, pos) != null ? InteractionResult.FAIL : InteractionResult.PASS);
	}

	// ---- what may be stuck, and what is -------------------------------------------------------------------------------

	/** Whether a web shot can stick {@code state} the way it is. */
	public static boolean sticks(BlockState state) {
		Block block = state.getBlock();
		return block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock || block instanceof ChestBlock
			|| block instanceof EnderChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock || block instanceof LeverBlock
			|| block instanceof ButtonBlock;
	}

	/** The other block of a pair that opens as one: a door's other half, a double chest's. Null for a single block. */
	public static @Nullable BlockPos other(BlockState state, BlockPos pos) {
		if (state.getBlock() instanceof DoorBlock) {
			return state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
		}
		if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			return pos.relative(ChestBlock.getConnectedDirection(state));
		}
		return null;
	}

	/** The web holding the block at {@code pos} (either half of a door or a double chest), or null. Both sides. */
	public static @Nullable Mark at(Level level, BlockPos pos) {
		List<Mark> marks = level.getAttached(MARKS);
		if (marks == null || marks.isEmpty()) {
			return null;
		}
		BlockPos other = other(level.getBlockState(pos), pos);
		for (Mark mark : marks) {
			if (!mark.item() && (mark.pos().equals(pos) || mark.pos().equals(other))) {
				return mark;
			}
		}
		return null;
	}

	// ---- putting it on ------------------------------------------------------------------------------------------------

	/** A web shot hit the side {@code face} of the block at {@code pos}: it's stuck, if it's a thing that can be. */
	static boolean stick(ServerLevel level, BlockPos pos, Direction face, boolean dark, @Nullable Entity owner) {
		BlockState state = level.getBlockState(pos);
		if (!sticks(state) || at(level, pos) != null || owner instanceof Player player && !level.mayInteract(player, pos)) {
			return false;
		}
		if (state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
			// a door is kept by its lower half
			BlockPos below = pos.below();
			if (!level.getBlockState(below).is(state.getBlock())) {
				return false;
			}
			pos = below;
			state = level.getBlockState(below);
		}
		add(level, new Seal(level.dimension(), new Mark(Vec3.atCenterOf(pos), face.get3DDataValue(), dark, false), state, null, clock + LASTS));
		return true;
	}

	/**
	 * A web shot in flight, from {@code from} along {@code way} this tick: a dropped item in its path goes with it, and hangs on
	 * the first wall behind. Returns whether it took one (the shot is spent then).
	 */
	static boolean snatch(ServerLevel level, AABB shot, Vec3 way, boolean dark) {
		if (way.horizontalDistanceSqr() < 1.0E-4) {
			return false;
		}
		ItemEntity best = null;
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, shot.expandTowards(way).inflate(ITEM_NEAR), e -> e.isAlive() && !e.hasAttached(HUNG))) {
			if (best == null || item.distanceToSqr(shot.getCenter()) < best.distanceToSqr(shot.getCenter())) {
				best = item;
			}
		}
		if (best == null) {
			return false;
		}
		Vec3 along = new Vec3(way.x, 0.0, way.z).normalize().add(0.0, RISE, 0.0);
		Vec3 from = best.position().add(0.0, 0.3, 0.0);
		BlockHitResult hit = level.clip(new ClipContext(from, from.add(along.scale(CARRY)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, best));
		if (hit.getType() != HitResult.Type.BLOCK || hit.isInside()) {
			// no wall behind it: it's only swept along
			best.setDeltaMovement(along.scale(0.5));
			best.syncVelocity = true;
			return true;
		}
		// (an item's own middle is a little over its feet)
		Vec3 at = hit.getLocation().add(hit.getDirection().getUnitVec3().scale(0.16));
		best.setPos(at.x, at.y - 0.2, at.z);
		best.setDeltaMovement(Vec3.ZERO);
		best.syncVelocity = true;
		best.setNoGravity(true);
		best.setAttached(HUNG, true);
		add(level, new Seal(level.dimension(), new Mark(at, hit.getDirection().get3DDataValue(), dark, true), null, best.getUUID(), clock + LASTS));
		return true;
	}

	private static void add(ServerLevel level, Seal seal) {
		int here = 0;
		Seal oldest = null;
		for (Seal s : SEALS) {
			if (s.dimension() == level.dimension()) {
				here++;
				oldest = oldest == null ? s : oldest;
			}
		}
		if (here >= MOST) {
			remove(level.getServer(), oldest);
		}
		SEALS.add(seal);
		sync(level);
		Vec3 at = seal.mark().at();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.COBWEB_PLACE, SoundSource.PLAYERS, 1.0F, 1.1F);
		level.sendParticles(seal.mark().dark() ? WebSymbiote.dust(1.0F) : ParticleTypes.ITEM_COBWEB, at.x, at.y, at.z, 10, 0.3, 0.3, 0.3, 0.03);
	}

	// ---- while it holds -----------------------------------------------------------------------------------------------

	private static InteractionResult use(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		if (player.isSpectator() || at(level, hit.getBlockPos()) == null) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getItemInHand(hand);
		if (held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE) || held.is(Items.TORCH) || held.is(Items.SOUL_TORCH)) {
			// fire put to it: it's gone (and the fire isn't set to the door)
			if (level instanceof ServerLevel server) {
				Mark mark = at(level, hit.getBlockPos());
				if (mark != null) {
					burn(server, mark);
				}
			}
			return InteractionResult.SUCCESS;
		}
		if (player.isSecondaryUseActive() && !held.isEmpty()) {
			// building against it, not opening it
			return InteractionResult.PASS;
		}
		// it gives a little and holds
		if (level.isClientSide() && hand == InteractionHand.MAIN_HAND) {
			level.playLocalSound(player, SoundEvents.LEAD_TIED, SoundSource.BLOCKS, 0.7F, 0.7F);
		}
		return InteractionResult.FAIL;
	}

	private static void tick(MinecraftServer server) {
		clock++;
		if (SEALS.isEmpty()) {
			return;
		}
		for (Seal seal : List.copyOf(SEALS)) {
			ServerLevel level = server.getLevel(seal.dimension());
			if (level == null || clock >= seal.until()) {
				remove(server, seal);
				continue;
			}
			if (!Loaded.made(level, seal.mark().pos())) {
				continue;
			}
			if (seal.item() != null) {
				if (!(level.getEntity(seal.item()) instanceof ItemEntity item) || !item.isAlive()) {
					// taken, or gone
					remove(server, seal);
				} else if (item.position().distanceToSqr(seal.mark().at().add(0.0, -0.2, 0.0)) > 0.01) {
					// something shoved it: the web holds it where it was
					Vec3 at = seal.mark().at();
					item.setPos(at.x, at.y - 0.2, at.z);
					item.setDeltaMovement(Vec3.ZERO);
				}
			} else {
				hold(server, level, seal);
			}
			if (clock % BURN_EVERY == 0 && SEALS.contains(seal) && alight(level, seal.mark())) {
				burn(level, seal.mark());
			}
		}
	}

	/** The block is kept as it was stuck, whatever tried to work it; one that's gone, or is another block now, takes its web with it. */
	private static void hold(MinecraftServer server, ServerLevel level, Seal seal) {
		BlockPos pos = seal.mark().pos();
		BlockState now = level.getBlockState(pos), kept = seal.state();
		if (now == kept) {
			return;
		}
		if (kept == null || !now.is(kept.getBlock())) {
			remove(server, seal);
			return;
		}
		if (kept.getBlock() instanceof ChestBlock || kept.getBlock() instanceof ShulkerBoxBlock || kept.getBlock() instanceof EnderChestBlock) {
			// (only its shape changed, a chest put beside it: nothing to put back)
			return;
		}
		if (kept.getBlock() instanceof LeverBlock || kept.getBlock() instanceof ButtonBlock) {
			// (what it powers hears of it)
			level.setBlock(pos, kept, Block.UPDATE_ALL);
			return;
		}
		// quietly: told its neighbours changed, a powered door would only swing again
		level.setBlock(pos, kept, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		if (kept.getBlock() instanceof DoorBlock) {
			BlockPos above = pos.above();
			if (level.getBlockState(above).is(kept.getBlock())) {
				level.setBlock(above, kept.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			}
		}
	}

	/** Fire at it: a fire or lava beside it, or anything burning that touches it. */
	private static boolean alight(ServerLevel level, Mark mark) {
		BlockPos pos = mark.pos();
		for (Direction side : Direction.values()) {
			BlockState beside = level.getBlockState(pos.relative(side));
			if (beside.getBlock() instanceof BaseFireBlock || beside.getFluidState().is(net.minecraft.tags.FluidTags.LAVA)) {
				return true;
			}
		}
		Vec3 up = new Vec3(0.0, mark.item() ? 0.2 : 0.7, 0.0);
		return WebHeft.burning(level, mark.at().subtract(up), mark.at().add(up), null, null) != null;
	}

	// ---- taking it off ------------------------------------------------------------------------------------------------

	/** What takes a web off in one stroke: any blade or axe, or shears. */
	static boolean cuts(ItemStack held) {
		return RigImplant.cuts(held) || held.is(Items.SHEARS);
	}

	/** The mark punched at, about {@code at}: null if there's none there. */
	static @Nullable Mark near(ServerLevel level, Vec3 at) {
		List<Mark> marks = level.getAttached(MARKS);
		if (marks != null) {
			for (Mark mark : marks) {
				if (mark.at().distanceToSqr(at) < 0.01) {
					return mark;
				}
			}
		}
		return null;
	}

	/** The web about {@code at} comes off. */
	static boolean cut(ServerLevel level, Vec3 at) {
		for (Seal seal : SEALS) {
			if (seal.dimension() == level.dimension() && seal.mark().at().distanceToSqr(at) < 0.01) {
				remove(level.getServer(), seal);
				return true;
			}
		}
		return false;
	}

	private static void burn(ServerLevel level, Mark mark) {
		if (mark.dark()) {
			WebHeft.recoilFx(level, mark.at());
		} else {
			WebHeft.burnFx(level, mark.at());
		}
		cut(level, mark.at());
	}

	private static void remove(MinecraftServer server, Seal seal) {
		for (Iterator<Seal> it = SEALS.iterator(); it.hasNext(); ) {
			if (it.next() == seal) {
				it.remove();
				break;
			}
		}
		ServerLevel level = server.getLevel(seal.dimension());
		if (level == null) {
			return;
		}
		sync(level);
		if (seal.item() != null) {
			if (level.getEntity(seal.item()) instanceof ItemEntity item) {
				drop(item);
			}
			return;
		}
		BlockPos pos = seal.mark().pos();
		if (seal.state() != null && Loaded.made(level, pos)) {
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof ButtonBlock && state.getValue(ButtonBlock.POWERED)) {
				// held down all this time: it springs back out
				level.scheduleTick(pos, state.getBlock(), 2);
			}
		}
	}

	private static void drop(ItemEntity item) {
		item.removeAttached(HUNG);
		item.setNoGravity(false);
	}

	private static void sync(ServerLevel level) {
		List<Mark> marks = new ArrayList<>();
		for (Seal seal : SEALS) {
			if (seal.dimension() == level.dimension()) {
				marks.add(seal.mark());
			}
		}
		if (marks.isEmpty()) {
			level.removeAttached(MARKS);
		} else {
			level.setAttached(MARKS, marks);
		}
	}
}
