package com.jaymoskingdoms.stars;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.bosses.BossConstellations;
import com.jaymoskingdoms.bosses.BossRites;
import com.jaymoskingdoms.bosses.StagedBoss;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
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
 * A sanctum's altar (the Astral Seraph's, the Nebula Leviathan's, the Sun Herald's; {@code worldgen/structure/<boss>_sanctum}):
 * sixteen stardust offered on it begins a short rite, a ring of motes in its colour drawing in and rising, and its boss
 * wakes a few blocks off, facing whoever made the offering. One at a time near the altar, and the altar rests ten minutes
 * between summonings. Some ask more of whoever offers: other bosses slain first ({@link BossConstellations#has}), or a
 * world tier played at ({@link WorldTiers#of}). It can't be broken. Ported from Celestial Ascent's {@code SummonAltarBlock}
 * by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}); its model is the source's whole altar, held still.
 */
public class SanctumAltarBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	/** Stardust offered, ticks between summonings at one altar, and the rite's length. */
	public static final int OFFERING = 16, COOLDOWN_TICKS = 12000, RITE_TICKS = 60;
	/** No second boss while one lives within this many blocks; it wakes this far off. */
	static final double PRESENT_RANGE = 64.0, WAKE_DISTANCE = 8.0;
	private static final VoxelShape SHAPE = Shapes.or(Shapes.box(0, 0, 0, 1, 0.25, 1), Shapes.box(0.1875, 0.25, 0.1875, 0.8125, 0.75, 0.8125),
		Shapes.box(0.0625, 0.75, 0.0625, 0.9375, 0.9375, 0.9375));

	private final Supplier<EntityType<? extends StagedBoss>> boss;
	private final List<String> requires;
	private final WorldTiers.@Nullable Tier minTier;
	private final int color;

	public SanctumAltarBlock(Block.Properties properties, Supplier<EntityType<? extends StagedBoss>> boss, List<String> requires,
		WorldTiers.@Nullable Tier minTier, int color) {
		super(properties);
		this.boss = boss;
		this.requires = List.copyOf(requires);
		this.minTier = minTier;
		this.color = color;
		this.registerDefaultState(this.defaultBlockState().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new Altar(pos, state);
	}

	private void tell(Player player, Component line) {
		player.sendOverlayMessage(line.copy().withColor(this.color));
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp) || !(level.getBlockEntity(pos) instanceof Altar altar)) {
			return InteractionResult.SUCCESS;
		}
		if (this.minTier != null && WorldTiers.of(sp).ordinal() < this.minTier.ordinal() && !sp.isCreative()) {
			this.tell(sp, Component.translatable("block.jaymoskingdoms.sanctum_altar.tier", this.minTier.title()));
			return InteractionResult.CONSUME;
		}
		for (String type : this.requires) {
			if (!BossConstellations.has(sp, type) && !sp.isCreative()) {
				this.tell(sp, Component.translatable("block.jaymoskingdoms.sanctum_altar.requires",
					Component.translatable("entity." + type.replace(':', '.'))));
				return InteractionResult.CONSUME;
			}
		}
		if (!stack.is(Stars.STARDUST) || stack.getCount() < OFFERING) {
			this.tell(sp, Component.translatable("block.jaymoskingdoms.sanctum_altar.offer", OFFERING, new ItemStack(Stars.STARDUST).getHoverName()));
			return InteractionResult.CONSUME;
		}
		boolean present = !server.getEntities(this.boss.get(), new AABB(pos).inflate(PRESENT_RANGE), e -> e.isAlive()).isEmpty();
		if (present || altar.rite) {
			this.tell(sp, Component.translatable("block.jaymoskingdoms.storm_altar.present"));
			return InteractionResult.CONSUME;
		}
		long wait = altar.lastSummon + COOLDOWN_TICKS - level.getGameTime();
		if (altar.lastSummon > 0 && wait > 0) {
			sp.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.storm_altar.resting", wait / 1200 + 1).withColor(0xA8A8B8));
			return InteractionResult.CONSUME;
		}
		if (!sp.hasInfiniteMaterials()) {
			stack.shrink(OFFERING);
		}
		altar.lastSummon = level.getGameTime();
		altar.rite = true;
		altar.setChanged();
		Vec3 c = Vec3.atCenterOf(pos).add(0, 1, 0);
		Vec3 away = c.subtract(sp.position()).multiply(1, 0, 1);
		Vec3 dir = away.lengthSqr() < 0.01 ? new Vec3(0, 0, -1) : away.normalize();
		rite(server, pos, c, this.color, RITE_TICKS);
		BossRites.later(server, RITE_TICKS, () -> {
			altar.rite = false;
			StagedBoss b = this.boss.get().create(server, EntitySpawnReason.MOB_SUMMONED);
			if (b == null) {
				return;
			}
			Vec3 at = c.add(dir.scale(WAKE_DISTANCE)).add(0, 1, 0);
			b.snapTo(at.x, at.y, at.z, (float)Math.toDegrees(Math.atan2(-dir.z, -dir.x)) - 90.0F, 0.0F);
			b.setHome(pos);
			server.addFreshEntity(b);
			Fx.blast(server, at.add(0, 1, 0), 3.0F, this.color);
			server.playSound(null, pos, SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 3.0F, 0.8F);
		});
		return InteractionResult.CONSUME;
	}

	/** A summoning rite over {@code c}: a ring of sparks in {@code color} drawing in and rising, with a beacon's hum. */
	public static void rite(ServerLevel level, BlockPos pos, Vec3 c, int color, int ticks) {
		level.playSound(null, pos, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.BLOCKS, 2.0F, 0.6F);
		var spark = Fx.spark(color, 1.4F);
		for (int t = 0; t < ticks; t += 3) {
			int tick = t;
			BossRites.later(level, t + 1, () -> {
				double r = 6 - tick / 12.0;
				for (int k = 0; k < 8; k++) {
					double a = tick * 0.25 + k * Math.PI / 4;
					level.sendParticles(spark, c.x + Math.cos(a) * r, c.y + tick / 20.0, c.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
				}
				if (tick % 15 == 0) {
					level.playSound(null, pos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 2.0F, 0.5F + tick / 60.0F);
				}
			});
		}
	}

	/** The altar's memory: when it last summoned, and whether a rite is under way. */
	public static final class Altar extends BlockEntity {
		long lastSummon;
		boolean rite;

		public Altar(BlockPos pos, BlockState state) {
			super(Stars.SANCTUM_ALTAR_ENTITY, pos, state);
		}

		@Override
		protected void loadAdditional(ValueInput input) {
			super.loadAdditional(input);
			this.lastSummon = input.getLongOr("last_summon", 0L);
		}

		@Override
		protected void saveAdditional(ValueOutput output) {
			super.saveAdditional(output);
			output.putLong("last_summon", this.lastSummon);
		}
	}
}
