package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.nanite.Txt;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.block.NanoBlocks;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * What a Nanite Digger holds and does: the Seed Nanites in it (each one digs a tunnel three wide and three tall three
 * blocks further), and the wave once it's started: block by block, nearest first, each block ahead turns into nanites
 * (DiggingNanitesBlock), which a moment later dissolve into the air and drop what the block was made of, as if dug with
 * iron tools. It never digs water or lava, bedrock or anything harder than iron tools can dig (obsidian, say), or
 * anything that holds things (chests, furnaces, spawners and the like).
 */
public class NaniteDiggerBlockEntity extends BlockEntity {
	/** The most Seed Nanites it holds. */
	public static final int MOST = 16;
	/** How far each Seed Nanite digs (blocks). */
	public static final int PER_SEED = 3;
	/** How fast the wave moves: ticks for each block further from the digger. */
	static final int STEP = 4;

	private int seeds;
	private @Nullable UUID owner;
	private boolean running;
	private long started;
	private int length;
	private int next;

	public NaniteDiggerBlockEntity(final BlockPos pos, final BlockState state) {
		super(Gadgets.NANITE_DIGGER_ENTITY, pos, state);
	}

	public int seeds() {
		return this.seeds;
	}

	public boolean running() {
		return this.running;
	}

	/** Test-only: holds this many Seed Nanites. */
	public void fillForTest(final int seeds) {
		this.seeds = Math.min(MOST, seeds);
		this.setChanged();
	}

	void setOwner(final UUID owner) {
		this.owner = owner;
		this.setChanged();
	}

	private static Component tunnel(final int seeds) {
		return Txt.t("digger.tunnel", "a tunnel 3 wide, 3 tall and %s long", seeds * PER_SEED);
	}

	/** Seed Nanites going in: one, or (crouching) as many as fit. */
	public void fill(final ServerLevel level, final Player player, final ItemStack stack, final InteractionHand hand) {
		if (this.running) {
			player.sendOverlayMessage(Txt.t("nanite_digger_block_entity.its_digging", "It's digging"));
			return;
		}
		if (this.seeds >= MOST) {
			player.sendOverlayMessage(Txt.t("digger.full", "It's full: %s Seed Nanites, %s", MOST, tunnel(MOST)));
			return;
		}
		final int add = player.isShiftKeyDown() ? Math.min(MOST - this.seeds, stack.getCount()) : 1;
		this.seeds += add;
		this.owner = player.getUUID();
		if (!player.getAbilities().instabuild) {
			stack.shrink(add);
		}
		this.setChanged();
		level.playSound(null, this.worldPosition, NanoSounds.ABSORB, SoundSource.BLOCKS, 0.5F, 1.5F);
		SeedServer.effect(level, this.worldPosition, SeedPayloads.Effect.DIG_LOADED, player.getId());
		player.sendOverlayMessage(Txt.t("digger.filled", "Nanite Digger: %s Seed Nanites, %s. Right-click it with an empty hand to start", this.seeds, tunnel(this.seeds)));
	}

	/** Started by a player (an empty hand) or by redstone (null). */
	void start(final ServerLevel level, final @Nullable Player player) {
		if (player instanceof ServerPlayer starter) {
			com.jaymospowers.power.nanite.server.NaniteDeeds.award(starter, "let_it_dig");
		}
		if (this.running) {
			if (player != null) {
				player.sendOverlayMessage(Txt.t("nanite_digger_block_entity.its_already_digging", "It's already digging"));
			}
			return;
		}
		if (this.seeds <= 0) {
			if (player != null) {
				player.sendOverlayMessage(Txt.t("nanite_digger_block_entity.fill_it_with_seed_nanites", "Fill it with Seed Nanites first: each one digs a 3 by 3 tunnel 3 blocks further"));
			}
			return;
		}
		if (player != null) {
			this.owner = player.getUUID();
		}
		this.running = true;
		this.length = this.seeds * PER_SEED;
		this.seeds = 0;
		this.started = level.getGameTime();
		this.next = 0;
		level.setBlock(this.worldPosition, this.getBlockState().setValue(NaniteDiggerBlock.RUNNING, true), Block.UPDATE_ALL);
		this.setChanged();
		level.playSound(null, this.worldPosition, NanoSounds.SCATTER, SoundSource.BLOCKS, 0.9F, 0.8F);
		level.playSound(null, this.worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.4F, 1.6F);
		SeedServer.effect(level, this.worldPosition, SeedPayloads.Effect.DIG_STARTED, this.getBlockState().getValue(NaniteDiggerBlock.FACING).get3DDataValue());
	}

	/** One block of the tunnel: how far along, how far off to each side, and when the wave reaches it (ticks). */
	private record Spot(int along, int u, int v, int delay) {
	}

	private static final Map<Integer, List<Spot>> ORDERS = new HashMap<>();

	/** The tunnel's blocks, nearest the digger's face first. */
	private static List<Spot> order(final int length) {
		return ORDERS.computeIfAbsent(length, l -> {
			final List<Spot> spots = new ArrayList<>();
			for (int along = 1; along <= l; along++) {
				for (int u = -1; u <= 1; u++) {
					for (int v = -1; v <= 1; v++) {
						final double distance = Math.sqrt((along - 0.5) * (along - 0.5) + u * u + v * v);
						spots.add(new Spot(along, u, v, (int) Math.round(distance * STEP)));
					}
				}
			}
			spots.sort(Comparator.comparingInt(Spot::delay));
			return List.copyOf(spots);
		});
	}

	/** Where a tunnel block is, for a digger here facing this way. */
	private static BlockPos spot(final BlockPos digger, final Direction facing, final Spot spot) {
		final Direction.Axis axis = facing.getAxis();
		final int ux = axis == Direction.Axis.X ? 0 : 1;
		final int uy = axis == Direction.Axis.X ? 1 : 0;
		final int vy = axis == Direction.Axis.Z ? 1 : 0;
		final int vz = axis == Direction.Axis.Z ? 0 : 1;
		return digger.relative(facing, spot.along).offset(ux * spot.u, uy * spot.u + vy * spot.v, vz * spot.v);
	}

	static void serverTick(final Level level, final BlockPos pos, final BlockState state, final NaniteDiggerBlockEntity digger) {
		if (!digger.running || !(level instanceof ServerLevel server)) {
			return;
		}
		final List<Spot> order = order(digger.length);
		final Direction facing = state.getValue(NaniteDiggerBlock.FACING);
		final long now = level.getGameTime();
		int sounds = 0;
		while (digger.next < order.size() && now >= digger.started + order.get(digger.next).delay) {
			final Spot spot = order.get(digger.next++);
			if (infect(server, spot(pos, facing, spot), digger.owner) && spot.u == 0 && spot.v == 0 && sounds++ == 0) {
				level.playSound(null, spot(pos, facing, spot), NanoSounds.SHIFT, SoundSource.BLOCKS, 0.45F, 1.3F + level.getRandom().nextFloat() * 0.3F);
			}
		}
		if (digger.next >= order.size()) {
			digger.running = false;
			level.setBlock(pos, state.setValue(NaniteDiggerBlock.RUNNING, false), Block.UPDATE_ALL);
			level.playSound(null, pos, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 0.35F, 1.7F);
		}
		digger.setChanged();
	}

	/** The iron tool that would dig this block (nothing for blocks dug by hand). */
	static ItemStack toolFor(final BlockState state) {
		if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
			return new ItemStack(Items.IRON_PICKAXE);
		}
		if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
			return new ItemStack(Items.IRON_SHOVEL);
		}
		if (state.is(BlockTags.MINEABLE_WITH_AXE)) {
			return new ItemStack(Items.IRON_AXE);
		}
		if (state.is(BlockTags.MINEABLE_WITH_HOE)) {
			return new ItemStack(Items.IRON_HOE);
		}
		return ItemStack.EMPTY;
	}

	/** Can the nanites take this block apart? */
	static boolean diggable(final ServerLevel level, final BlockPos pos, final BlockState state) {
		if (state.isAir() || state.getBlock() instanceof LiquidBlock || state.hasBlockEntity()) {
			return false;
		}
		if (state.is(Gadgets.DIGGING_NANITES_BLOCK) || state.is(Gadgets.NANITE_DIGGER_BLOCK) || state.is(NanoBlocks.NANITE)) {
			return false;
		}
		if (state.getDestroySpeed(level, pos) < 0.0F) {
			return false;
		}
		return !state.requiresCorrectToolForDrops() || toolFor(state).isCorrectToolForDrops(state);
	}

	/** The wave reaches a block: it turns into nanites (true if it did). */
	static boolean infect(final ServerLevel level, final BlockPos pos, final @Nullable UUID owner) {
		if (!Loaded.made(level, pos) || level.isOutsideBuildHeight(pos)) {
			return false;
		}
		final BlockState state = level.getBlockState(pos);
		if (!diggable(level, pos, state)) {
			return false;
		}
		final ServerPlayer player = owner != null ? level.getServer().getPlayerList().getPlayer(owner) : null;
		if (player != null && !level.mayInteract(player, pos)) {
			return false;
		}
		// a seeded block's own nanites come out with it
		final com.jaymospowers.power.nanite.seed.SeedData seeds = com.jaymospowers.power.nanite.seed.SeedData.of(level);
		final boolean seeded = seeds.get(pos.asLong()) != null;
		if (seeded) {
			seeds.remove(level, pos.asLong());
		}
		level.setBlock(pos, Gadgets.DIGGING_NANITES_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
		if (level.getBlockEntity(pos) instanceof DiggingNanitesBlockEntity nanites) {
			nanites.set(state, owner, seeded);
		}
		SeedServer.effect(level, pos, SeedPayloads.Effect.DIG_INFECTED, Block.getId(state));
		return true;
	}

	/** Taken away while it still holds Seed Nanites: they drop out. */
	@Override
	public void preRemoveSideEffects(final BlockPos pos, final BlockState state) {
		if (this.level != null && !this.level.isClientSide() && this.seeds > 0) {
			Block.popResource(this.level, pos, new ItemStack(NanoItems.SEED_NANITES, this.seeds));
		}
	}

	@Override
	protected void saveAdditional(final ValueOutput output) {
		super.saveAdditional(output);
		output.putInt("seeds", this.seeds);
		if (this.owner != null) {
			output.store("owner", UUIDUtil.CODEC, this.owner);
		}
		output.putBoolean("running", this.running);
		output.putLong("started", this.started);
		output.putInt("length", this.length);
		output.putInt("next", this.next);
	}

	@Override
	protected void loadAdditional(final ValueInput input) {
		super.loadAdditional(input);
		this.seeds = input.getIntOr("seeds", 0);
		this.owner = input.read("owner", UUIDUtil.CODEC).orElse(null);
		this.running = input.getBooleanOr("running", false);
		this.started = input.getLongOr("started", 0L);
		this.length = input.getIntOr("length", 0);
		this.next = input.getIntOr("next", 0);
	}
}
