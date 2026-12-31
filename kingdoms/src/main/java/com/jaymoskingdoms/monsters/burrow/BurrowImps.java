package com.jaymoskingdoms.monsters.burrow;

import com.jaymoskingdoms.monsters.ImpWarrens;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The burrow-imps of Hunter's Road 5 ({@link BurrowImp}): the imp and the imp warrior, where they are met in the wild (the
 * dry open ground and hill-sides of {@code has_burrow_imp}, in packs of a few, a warrior with them now and then) and the warrens
 * they come out of ({@link ImpWarrens}). The pack's leader rule, the warrior's rally and the rout when it falls, is
 * {@link com.jaymoskingdoms.LeaderRule}.
 */
public final class BurrowImps {
	public static EntityType<BurrowImp> BURROW_IMP;
	public static EntityType<BurrowImp> BURROW_IMP_WARRIOR;

	/** Where they are met: spawn weight and pack size; the warrior is met only with a pack ({@link BurrowImp#finalizeSpawn}). */
	static final int IMP_WEIGHT = 8, PACK_LEAST = 2, PACK_MOST = 4;
	static final TagKey<Biome> HAS_BURROW_IMP = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_burrow_imp"));

	private BurrowImps() {
	}

	public static void register() {
		BURROW_IMP = Beasts.type("burrow_imp", EntityType.Builder.of(BurrowImp::new, MobCategory.MONSTER).sized(0.6F, 0.9F).clientTrackingRange(8),
			BurrowImp.createAttributes(false));
		BURROW_IMP_WARRIOR = Beasts.type("burrow_imp_warrior", EntityType.Builder.of(BurrowImp::new, MobCategory.MONSTER).sized(1.0F, 1.7F).clientTrackingRange(10),
			BurrowImp.createAttributes(true));
		SpawnPlacements.register(BURROW_IMP, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BurrowImp::checkSpawn);
		SpawnPlacements.register(BURROW_IMP_WARRIOR, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BurrowImp::checkSpawn);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_BURROW_IMP), MobCategory.MONSTER, BURROW_IMP, IMP_WEIGHT, PACK_LEAST, PACK_MOST);
		ImpWarrens.register();
	}

	/** Open footing at or a few blocks above or below {@code pos}: air (or a plant) over solid ground, with headroom. */
	public static @Nullable BlockPos groundNear(ServerLevel level, BlockPos pos) {
		if (!com.jaymoskingdoms.Loaded.made(level, pos)) {
			return null;
		}
		BlockPos.MutableBlockPos p = pos.mutable().move(0, 6, 0);
		for (int i = 0; i < 14; i++, p.move(0, -1, 0)) {
			BlockState here = level.getBlockState(p), below = level.getBlockState(p.below());
			if (here.canBeReplaced() && here.getFluidState().isEmpty() && level.getBlockState(p.above()).canBeReplaced() && below.isFaceSturdy(level, p.below(), Direction.UP)) {
				return p.immutable();
			}
		}
		return null;
	}

	/** One imp of {@code type} set down at {@code at} as an event spawn; {@code emerge} has it come up out of the ground. Null if there is no room. */
	public static @Nullable Mob spawn(ServerLevel level, EntityType<BurrowImp> type, BlockPos at, RandomSource random, boolean emerge) {
		BlockPos ground = groundNear(level, at);
		if (ground == null) {
			return null;
		}
		BurrowImp imp = type.create(level, EntitySpawnReason.EVENT);
		if (imp == null) {
			return null;
		}
		imp.snapTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		if (!level.noCollision(imp)) {
			imp.discard();
			return null;
		}
		if (emerge) {
			imp.emerging();
		}
		level.addFreshEntity(imp);
		return imp;
	}
}
