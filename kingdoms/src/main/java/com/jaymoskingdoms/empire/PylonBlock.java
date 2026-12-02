package com.jaymoskingdoms.empire;

import com.jaymoskingdoms.Fx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * One of the Ruined Capital's three Imperial Pylons, dark since the Lost Ender Empire fell. While dark it calls a
 * {@link SentinelConstruct} out to guard it whenever a player comes near (one at a time, three minutes apart), and it can't be
 * lit while one stands by it. Lit with four Imperial Plating (the sentinels' own, held in the hand) and sixteen purpur blocks
 * from the pack, it shines again; once all three pylons round the capital are lit, the barrier sealing the throne hall
 * melts away and the Empty Throne can be reached ({@link ThroneBlock}). Ported from Celestial Ascent's {@code PylonBlock} by
 * lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}): the source asked coins too and gave each pylon its own
 * reward (an armour forge, a merchant, the hall); here all three together open the hall, and no coin is asked.
 */
public class PylonBlock extends BaseEntityBlock {
	public static final BooleanProperty LIT = BooleanProperty.create("lit");
	/** What lights a pylon. */
	public static final int PLATING = 4, PURPUR = 16;
	/** How many pylons a capital has, and how far from one to look for the others and for the barrier. */
	public static final int PYLONS = 3, CAPITAL_REACH = 48;
	/** A dark pylon calls a sentinel when a player comes this near, if none stands within {@link #GUARD_RANGE}; then rests. */
	static final double CALL_RANGE = 14.0, GUARD_RANGE = 32.0, GUARDED = 24.0;
	static final long CALL_REST = 3600L;
	private static final VoxelShape SHAPE = Shapes.or(Shapes.box(0.125, 0, 0.125, 0.875, 0.25, 0.875), Shapes.box(0.25, 0.25, 0.25, 0.75, 1, 0.75));

	public PylonBlock(Block.Properties properties) {
		super(properties);
		this.registerDefaultState(this.defaultBlockState().setValue(LIT, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LIT);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Pylon(pos, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide() || state.getValue(LIT) ? null
			: createTickerHelper(type, Empire.PYLON_ENTITY, (l, p, s, pylon) -> pylon.serverTick((ServerLevel)l, p));
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (state.getValue(LIT)) {
			for (int i = 0; i < 3; i++) {
				level.addParticle(ParticleTypes.END_ROD, pos.getX() + 0.5 + random.nextGaussian() * 0.1, pos.getY() + 1 + random.nextFloat() * 6,
					pos.getZ() + 0.5 + random.nextGaussian() * 0.1, 0, 0.15, 0);
			}
		} else if (random.nextInt(3) == 0) {
			level.addParticle(ParticleTypes.REVERSE_PORTAL, pos.getX() + random.nextFloat(), pos.getY() + 1.1, pos.getZ() + random.nextFloat(), 0, 0.02, 0);
		}
	}

	private static int count(Player player, Item item) {
		return player.getInventory().countItem(item);
	}

	private static void take(Player player, Item item, int n) {
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(item)) {
				int t = Math.min(n, s.getCount());
				s.shrink(t);
				n -= t;
			}
		}
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		if (state.getValue(LIT)) {
			player.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.imperial_pylon.lit", litNear(server, pos), PYLONS)
				.withColor(SentinelConstruct.COLOR));
			return InteractionResult.CONSUME;
		}
		if (!server.getEntitiesOfClass(SentinelConstruct.class, new AABB(pos).inflate(GUARDED), e -> e.isAlive()).isEmpty()) {
			player.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.imperial_pylon.guarded").withColor(0xE05050));
			return InteractionResult.CONSUME;
		}
		boolean free = player.hasInfiniteMaterials();
		if (!free && (!stack.is(Empire.IMPERIAL_PLATING) || stack.getCount() < PLATING || count(player, Items.PURPUR_BLOCK) < PURPUR)) {
			player.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.imperial_pylon.needs", PLATING, PURPUR).withColor(SentinelConstruct.COLOR));
			return InteractionResult.CONSUME;
		}
		if (!free) {
			stack.shrink(PLATING);
			take(player, Items.PURPUR_BLOCK, PURPUR);
		}
		light(server, pos, state);
		int lit = litNear(server, pos);
		player.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.imperial_pylon.lit", lit, PYLONS).withColor(SentinelConstruct.COLOR));
		if (lit >= PYLONS) {
			openHall(server, pos);
		}
		return InteractionResult.CONSUME;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		return this.useItemOn(ItemStack.EMPTY, state, level, pos, player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
	}

	/** Lights the pylon at {@code pos}. */
	public static void light(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlockAndUpdate(pos, state.setValue(LIT, true));
		level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 3.0F, 0.8F);
		level.playSound(null, pos, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 1.0F, 1.4F);
		Vec3 c = Vec3.atCenterOf(pos);
		Fx.beam(level, c, c.add(0, 12, 0), 0.35F, SentinelConstruct.COLOR, 40);
		Fx.burst(level, c.x, c.y + 1, c.z, SentinelConstruct.COLOR, 1.2F, 40, 0.4, 2.0, 0.4);
	}

	/** How many pylons are lit within {@link #CAPITAL_REACH} of {@code pos} (the capital's own three). */
	public static int litNear(ServerLevel level, BlockPos pos) {
		int lit = 0;
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int x = -CAPITAL_REACH; x <= CAPITAL_REACH; x++) {
			for (int z = -CAPITAL_REACH; z <= CAPITAL_REACH; z++) {
				for (int y = -8; y <= 8; y++) {
					m.set(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
					BlockState s = level.getBlockState(m);
					if (s.getBlock() instanceof PylonBlock && s.getValue(LIT)) {
						lit++;
					}
				}
			}
		}
		return lit;
	}

	/** All three lit: the barrier sealing the throne hall melts away. */
	static void openHall(ServerLevel level, BlockPos pos) {
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		int removed = 0;
		for (int x = -CAPITAL_REACH; x <= CAPITAL_REACH; x++) {
			for (int y = -16; y <= 24; y++) {
				for (int z = -CAPITAL_REACH; z <= CAPITAL_REACH; z++) {
					m.set(pos.getX() + x, pos.getY() + y, pos.getZ() + z);
					if (level.getBlockState(m).is(Empire.IMPERIAL_BARRIER)) {
						level.setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
						if (++removed % 4 == 0) {
							level.sendParticles(ParticleTypes.REVERSE_PORTAL, m.getX() + 0.5, m.getY() + 0.5, m.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.05);
						}
					}
				}
			}
		}
		if (removed > 0) {
			level.playSound(null, pos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 3.0F, 0.5F);
		}
	}

	/** A dark pylon's memory: when it last called a sentinel. */
	public static final class Pylon extends BlockEntity {
		long lastCall = -100000L;

		public Pylon(BlockPos pos, BlockState state) {
			super(Empire.PYLON_ENTITY, pos, state);
		}

		void serverTick(ServerLevel level, BlockPos pos) {
			if (level.getGameTime() % 40 != 0 || level.getGameTime() - this.lastCall < CALL_REST) {
				return;
			}
			AABB near = new AABB(pos).inflate(CALL_RANGE);
			if (level.getEntitiesOfClass(Player.class, near, p -> !p.isSpectator() && !p.isCreative()).isEmpty()) {
				return;
			}
			if (!level.getEntitiesOfClass(SentinelConstruct.class, new AABB(pos).inflate(GUARD_RANGE), e -> e.isAlive()).isEmpty()) {
				return;
			}
			SentinelConstruct s = Empire.SENTINEL.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (s == null) {
				return;
			}
			s.snapTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 3.5, 180, 0);
			s.setHome(pos);
			level.addFreshEntity(s);
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, s.getX(), s.getY() + 1.5, s.getZ(), 60, 0.6, 1.2, 0.6, 0.1);
			level.playSound(null, pos, SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 2.0F, 0.5F);
			this.lastCall = level.getGameTime();
			this.setChanged();
		}

		@Override
		protected void loadAdditional(ValueInput input) {
			super.loadAdditional(input);
			this.lastCall = input.getLongOr("last_call", -100000L);
		}

		@Override
		protected void saveAdditional(ValueOutput output) {
			super.saveAdditional(output);
			output.putLong("last_call", this.lastCall);
		}
	}
}
