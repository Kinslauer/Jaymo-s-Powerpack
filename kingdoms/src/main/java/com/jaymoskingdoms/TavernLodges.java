package com.jaymoskingdoms;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jspecify.annotations.Nullable;

/**
 * Adventurers' lodges (Andy's taverns pick r3, 2026-12-18): out in the wild, rarer than Dungeons and Taverns' taverns,
 * stands one of the adventurers' guild's bigger taverns, tier 4 or 5 ({@link GuildTaverns}), where the bigger companies
 * gather ({@link Adventurers}: {@link Adventurers#LODGE} of them, where a D&amp;T tavern keeps its few). Nobody's realm
 * built it: the companies keep it between them, a roof on the roads between the kingdoms, and none lifts a hand against
 * another under it.
 * <p>
 * World gen: {@code worldgen/structure/adventurers_lodge.json} (one piece, the pattern book's file), its set
 * ({@code adventurers_lodges}, spaced wider than villages) and the processor {@link Reskin}, which turns the guild's spruce
 * and stone bricks into the wood and stone of the land the lodge stands in, as a town's tavern is.
 */
final class TavernLodges {
	/** The lodges, for {@link Adventurers} to find. */
	static final TagKey<Structure> TAG = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("adventurers_lodges"));

	private TavernLodges() {
	}

	static void register() {
		Registry.register(BuiltInRegistries.STRUCTURE_PROCESSOR, JaymosKingdoms.id("guild_reskin"), Reskin.CODEC);
	}

	/** The guild's blocks in the wood and stone of the land at the piece's corner (all of one piece alike). */
	static final class Reskin implements StructureProcessor {
		static final Reskin INSTANCE = new Reskin();
		static final MapCodec<Reskin> CODEC = MapCodec.unit(() -> INSTANCE);

		@Override
		public StructureTemplate.@Nullable StructureBlockInfo processBlock(LevelReader level, BlockPos origin, BlockPos pivot, BlockPos local,
			StructureTemplate.@Nullable StructureBlockInfo current, StructurePlaceSettings settings) {
			if (current == null) {
				return null;
			}
			Holder<Biome> biome = biomeAt(level, origin);
			Palette land = Palette.of(biome);
			return new StructureTemplate.StructureBlockInfo(current.pos(), GuildTaverns.reskin(current.state(), GuildTaverns.wood(biome, land), land),
				current.nbt());
		}

		/**
		 * The land's biome at the piece's corner. While the world is being made, the corner can lie outside the chunks
		 * the game has handed over for this step, and asking the region there throws (on 2026-12-18 six of a new
		 * world's chunks failed so): there it comes from the world's biome source, as an unmade chunk's would. Inside,
		 * it is read from that one chunk, not blended with its neighbours, which may be outside too.
		 */
		private static Holder<Biome> biomeAt(LevelReader level, BlockPos pos) {
			if (!(level instanceof WorldGenRegion region)) {
				return level.getBiome(pos);
			}
			int qx = QuartPos.fromBlock(pos.getX()), qy = QuartPos.fromBlock(pos.getY()), qz = QuartPos.fromBlock(pos.getZ());
			if (region.hasChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()))) {
				return region.getNoiseBiome(qx, qy, qz);
			}
			return region.getUncachedNoiseBiome(qx, qy, qz);
		}

		@Override
		public MapCodec<? extends StructureProcessor> codec() {
			return CODEC;
		}
	}
}
