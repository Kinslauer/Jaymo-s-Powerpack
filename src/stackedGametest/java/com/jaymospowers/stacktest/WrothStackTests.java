package com.jaymospowers.stacktest;

import codx.customchunks.PortalBands;
import codx.customchunks.Stack;
import codx.customchunks.Stacks;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.wind.aether.WindAether;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterHighSky;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.jaymospowers.power.zfighter.wroth.WrothLand;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.levelgen.Heightmap;

/** The Wroth, our world's double, is stacked as our Overworld is, and its land is burnt and dry without touching the realms round it. */
public final class WrothStackTests {
	/** What a chunk of the Wroth held before it was stacked: its own land's sections, and its light's one over and one under. */
	private static final int OLD_LOW = -4, OLD_HIGH = 19;

	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static Stack stack(final GameTestHelper helper, final ServerLevel level) {
		check(helper, level != null, "there should be such a world");
		return Stacks.of(level).orElseThrow(() -> helper.assertionException(level.dimension().identifier() + " should be stacked"));
	}

	private static ServerLevel wroth(final GameTestHelper helper) {
		ServerLevel wroth = Wroth.level(helper.getLevel().getServer());
		stack(helper, wroth);
		return wroth;
	}

	@GameTest
	public void theWrothIsStackedAsWeAre(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerLevel wroth = wroth(helper);
		Stack ours = stack(helper, server.overworld()), theirs = stack(helper, wroth);
		check(helper, ours.bands().size() == 5 && theirs.bands().size() == 5, "both should have all five bands");
		for (int i = 0; i < 5; i++) {
			ResourceKey<Level> here = ours.bands().get(i).source(), there = theirs.bands().get(i).source();
			check(helper, there == (here == Level.OVERWORLD ? Wroth.LEVEL : here), "band " + i + " is " + there.identifier() + ", ours is " + here.identifier());
			check(helper, ours.bands().get(i).minY() == theirs.bands().get(i).minY() && ours.bands().get(i).maxYExclusive() == theirs.bands().get(i).maxYExclusive(),
				"band " + i + " should lie as high as ours");
		}
		check(helper, wroth.getMinY() == server.overworld().getMinY() && wroth.getMaxY() == server.overworld().getMaxY(), "the two should be as tall");
		check(helper, SpaceFlight.exitY(wroth) == SpaceFlight.gateY(server), "space should be as far up: " + SpaceFlight.exitY(wroth) + ", ours " + SpaceFlight.gateY(server));
		check(helper, Stacked.realm(wroth, 100.0) == Wroth.LEVEL && Stacked.realm(wroth, wroth.getMaxY()) == ZFighterHighSky.HIGH_SKY && Stacked.realm(wroth, wroth.getMinY()) == Level.NETHER,
			"its heights should be its realms'");
		check(helper, Stacked.holds(wroth, WindAether.AETHER) && !Stacked.holds(wroth, Wroth.LEVEL) && !Stacked.holds(wroth, Level.OVERWORLD), "it should hold the Aether, and not our land");
		int ground = Wroth.ground(server);
		check(helper, ground >= 40 && ground < 320, "its ground should be its own land's, not a cloud or an island: " + ground);
		check(helper, Stacked.seaLevel(wroth) == 63, "its sea should be its own: " + Stacked.seaLevel(wroth));
		check(helper, PortalBands.leavingNether(wroth).getFirst() == Wroth.LEVEL, "a portal out of its Nether should come out on it");
		check(helper, PortalBands.leavingNether(server.overworld()).getFirst() == Level.OVERWORLD, "and one out of ours on ours");
		helper.succeed();
	}

	@GameTest(maxTicks = 1200)
	public void itsLandIsBurntAndTheRestIsNot(final GameTestHelper helper) {
		ServerLevel wroth = wroth(helper);
		ChunkPos pos = new ChunkPos(6, 6);
		LevelChunk chunk = wroth.getChunk(pos.x(), pos.z());
		wroth.setChunkForced(pos.x(), pos.z(), true);
		helper.succeedWhen(() -> {
			check(helper, chunk.getAttachedOrElse(WrothLand.BURNT, false), "it should burn once it's seen");
			land(helper, wroth, chunk);
			int nether = 0;
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			for (int x = 0; x < 16; x++) {
				for (int z = 0; z < 16; z++) {
					for (int y = wroth.getMinY(); y <= wroth.getMaxY(); y += 4) {
						at.set(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z);
						ResourceKey<Level> realm = Stacked.realm(wroth, y);
						if (realm == Level.NETHER && !chunk.getBlockState(at).isAir()) {
							nether++;
						}
						if (realm != Wroth.LEVEL) {
							check(helper, !wroth.getNoiseBiome(at.getX() >> 2, y >> 2, at.getZ() >> 2).is(JaymosPowers.id("wroth")), "the realms round it should keep their own air: " + y);
						}
					}
				}
			}
			// (the test server's Nether is flat: a few layers of it)
			check(helper, nether >= 256, "its Nether should lie under it: " + nether);
			wroth.setChunkForced(pos.x(), pos.z(), false);
		});
	}

	/** {@code chunk}'s own land has its own ground, no water over the last there is, no green grass, and the Wroth's air. */
	private static void land(final GameTestHelper helper, final ServerLevel wroth, final LevelChunk chunk) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				int bx = chunk.getPos().getMinBlockX() + x, bz = chunk.getPos().getMinBlockZ() + z;
				int top = wroth.getHeight(Heightmap.Types.WORLD_SURFACE, bx, bz);
				check(helper, top > -60 && top < 320, "the ground should be the land's own: " + top);
				for (int y = 1; y < 320; y++) {
					check(helper, !chunk.getFluidState(at.set(bx, y, bz)).is(FluidTags.WATER), "nothing there should hold water: " + at);
				}
				check(helper, !chunk.getBlockState(at.set(bx, top - 1, bz)).is(Blocks.GRASS_BLOCK), "no grass should be green: " + at);
				check(helper, wroth.getNoiseBiome(bx >> 2, 70 >> 2, bz >> 2).is(JaymosPowers.id("wroth")), "its air should be its own");
			}
		}
	}

	/** Land of the Wroth from before it was stacked: it's the same land after, under open sky. */
	@GameTest(maxTicks = 1200)
	public void oldLandStaysAsItWas(final GameTestHelper helper) {
		ServerLevel wroth = wroth(helper);
		LevelChunk made = wroth.getChunk(-9, 4);
		CompoundTag tag = SerializableChunkData.copyOf(wroth, made).write();
		BlockPos.MutableBlockPos here = new BlockPos.MutableBlockPos(), there = new BlockPos.MutableBlockPos();
		BlockState[] was = new BlockState[16 * 16 * 64];
		for (int i = 0; i < was.length; i++) {
			was[i] = made.getBlockState(here.set(made.getPos().getMinBlockX() + (i & 15), (i >> 8) - 64, made.getPos().getMinBlockZ() + (i >> 4 & 15)));
		}
		ChunkPos to = new ChunkPos(-40, 40);
		tag.putInt("yPos", OLD_LOW);
		ListTag kept = new ListTag();
		for (Tag one : tag.getListOrEmpty("sections")) {
			int y = ((CompoundTag) one).getByteOr("Y", (byte) 0);
			if (y >= OLD_LOW - 1 && y <= OLD_HIGH + 1) {
				CompoundTag section = ((CompoundTag) one).copy();
				if (y < OLD_LOW || y > OLD_HIGH) {
					section.remove("block_states");
					section.remove("biomes");
				}
				kept.add(section);
			}
		}
		tag.put("sections", kept);
		tag.remove("structures");
		tag.remove("block_entities");
		tag.remove("fabric:attachments");
		CompoundTag heights = tag.getCompoundOrEmpty("Heightmaps");
		for (String key : java.util.List.copyOf(heights.keySet())) {
			// (nine bits a column, for a world 384 tall)
			heights.put(key, new LongArrayTag(new long[37]));
		}
		// (old land all round it too: ore of new land made beside it would spill over the edge, as it does anywhere)
		for (int x = to.x() - 1; x <= to.x() + 1; x++) {
			for (int z = to.z() - 1; z <= to.z() + 1; z++) {
				CompoundTag copy = tag.copy();
				copy.putInt("xPos", x);
				copy.putInt("zPos", z);
				wroth.getChunkSource().chunkMap.write(new ChunkPos(x, z), () -> copy).join();
			}
		}
		LevelChunk old = wroth.getChunk(to.x(), to.z());
		wroth.setChunkForced(to.x(), to.z(), true);
		for (int x = 0; x < 16; x++) {
			for (int z = 0; z < 16; z++) {
				for (int y = -64; y < 0; y++) {
					BlockState saved = was[(y + 64) << 8 | z << 4 | x];
					// (under where it burns: what's there is what was saved)
					check(helper, old.getBlockState(there.set(to.getMinBlockX() + x, y, to.getMinBlockZ() + z)).is(saved.getBlock()),
						"the old land should be as it was: " + there + " is " + old.getBlockState(there) + ", was " + saved);
				}
				for (int y = 320; y <= wroth.getMaxY(); y += 8) {
					check(helper, old.getBlockState(there.set(to.getMinBlockX() + x, y, to.getMinBlockZ() + z)).isAir(), "with open sky over it: " + there);
				}
			}
		}
		helper.succeedWhen(() -> {
			check(helper, old.getAttachedOrElse(WrothLand.BURNT, false), "and it should burn as it ever did");
			land(helper, wroth, old);
			int x = to.getMiddleBlockX(), z = to.getMiddleBlockZ(), top = wroth.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
			for (int y : new int[] {top, 330, 600, 1100}) {
				check(helper, wroth.getBrightness(LightLayer.SKY, new BlockPos(x, y, z)) == 15, "the sky should light it at " + y + ": " + wroth.getBrightness(LightLayer.SKY, new BlockPos(x, y, z)));
			}
			wroth.setChunkForced(to.x(), to.z(), false);
		});
	}
}
