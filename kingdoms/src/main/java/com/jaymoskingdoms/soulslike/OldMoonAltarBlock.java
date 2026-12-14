package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.JaymosKingdoms;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * The Old Moon Altar at the heart of the Cathedral of Resurrection: Soulslike Weaponry's {@code AltarBlock}, rewritten. Use
 * a Lost Soul on it (anything in {@code #jaymoskingdoms:summons/returning_knight}) and the Returning Knight rises from it;
 * anything in {@code #jaymoskingdoms:summons/old_champion} (the old mod's Draugr greatsword, once Powers has it) raises Old
 * Champion's Remains; and anything in {@code #jaymoskingdoms:summons/fallen_icon} (the old mod's Essence of Eventide, once Powers
 * has it) raises the Fallen Icon. The altar is spent in the calling. A ring and a pentagram of soul fire burn round it.
 */
public class OldMoonAltarBlock extends Block {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final TagKey<Item> SUMMONS_KNIGHT = TagKey.create(Registries.ITEM, JaymosKingdoms.id("summons/returning_knight"));
	public static final TagKey<Item> SUMMONS_CHAMPION = TagKey.create(Registries.ITEM, JaymosKingdoms.id("summons/old_champion"));
	public static final TagKey<Item> SUMMONS_ICON = TagKey.create(Registries.ITEM, JaymosKingdoms.id("summons/fallen_icon"));
	/** How wide the ring and pentagram of soul fire round it are (blocks). */
	static final float RING = 4.0F;

	public OldMoonAltarBlock(BlockBehaviour.Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		boolean knight = stack.is(SUMMONS_KNIGHT), champion = stack.is(SUMMONS_CHAMPION), icon = stack.is(SUMMONS_ICON);
		if (!knight && !champion && !icon) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		SoulsBoss boss = knight ? Souls.RETURNING_KNIGHT.create(server, EntitySpawnReason.MOB_SUMMONED)
			: champion ? Souls.OLD_CHAMPION.create(server, EntitySpawnReason.MOB_SUMMONED)
			: Souls.FALLEN_ICON.create(server, EntitySpawnReason.MOB_SUMMONED);
		if (boss == null) {
			return InteractionResult.FAIL;
		}
		boss.snapTo(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, player.getYRot() + 180.0F, 0.0F);
		if (boss instanceof ReturningKnight k) {
			k.rise();
		} else if (boss instanceof OldChampion c) {
			c.rise();
		} else if (boss instanceof FallenIcon i) {
			i.rise();
		}
		server.removeBlock(pos, false);
		server.playSound(null, pos, Souls.NIGHTFALL_SPAWN, SoundSource.HOSTILE, 1.0F, 1.0F);
		server.addFreshEntity(boss);
		stack.consume(1, player);
		return InteractionResult.SUCCESS_SERVER;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(5) >= 2) {
			return;
		}
		double cx = pos.getX() + 0.5, cz = pos.getZ() + 0.5, top = pos.getY() + 1.175;
		for (int dx = -1; dx <= 1; dx += 2) {
			for (int dz = -1; dz <= 1; dz += 2) {
				level.addParticle(ParticleTypes.FLAME, cx + dx * 0.375, top, cz + dz * 0.375, 0.0, 0.0, 0.0);
			}
		}
		double y = pos.getY() + 0.2;
		for (int theta = 0; theta < 360; theta += 6) {
			double a = Math.toRadians(theta);
			level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, cx + RING * Math.cos(a), y, cz + RING * Math.sin(a), 0.0, 0.0, 0.0);
		}
		double[][] points = new double[5][2];
		for (int i = 0; i < 5; i++) {
			double a = Math.toRadians(72 * i - 90);
			points[i][0] = cx + RING * Math.cos(a);
			points[i][1] = cz + RING * Math.sin(a);
		}
		int[] order = {0, 2, 4, 1, 3, 0};
		for (int i = 0; i < order.length - 1; i++) {
			double[] from = points[order[i]], to = points[order[i + 1]];
			for (int s = 0; s <= 10; s++) {
				double t = s / 10.0;
				level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, from[0] + t * (to[0] - from[0]), y, from[1] + t * (to[1] - from[1]), 0.0, 0.0, 0.0);
			}
		}
	}

	@Override
	public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}
}
