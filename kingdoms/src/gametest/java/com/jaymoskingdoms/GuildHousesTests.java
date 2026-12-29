package com.jaymoskingdoms;

import java.util.EnumSet;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;

/** The guild's three houses: whose tavern it is, what they make of you, and their banners. */
public final class GuildHousesTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	@GameTest
	public void aTavernKeepsItsHouseAndItsTier(final GameTestHelper helper) {
		final Set<GuildHouses.House> seen = EnumSet.noneOf(GuildHouses.House.class);
		for (int x = 0; x < 40; x++) {
			final BlockPos at = new BlockPos(x * 700, 64, -x * 300);
			final GuildHouses.House h = GuildHouses.at(helper.getLevel(), at);
			check(helper, h == GuildHouses.at(helper.getLevel(), at.above(9)), "the same place, the same house");
			seen.add(h);
		}
		check(helper, seen.size() == 3, "all three houses hold taverns: " + seen);
		for (int tier = 1; tier <= GuildTaverns.TIERS; tier++) {
			for (final GuildHouses.House h : GuildHouses.House.values()) {
				final long v = GuildTaverns.withHouse(GuildTaverns.withHouse(GuildTaverns.variant(tier) | 0x123456789L, GuildHouses.House.WATCH), h);
				check(helper, GuildTaverns.marked(v) && GuildTaverns.tierOf(v) == tier && (v & 0xFFFFFFFFFFL) == 0x123456789L, "the tier and the rest are kept");
				check(helper, GuildTaverns.houseOf(helper.getLevel(), null, v) == h, "and the house: " + h);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void workForOneHouseCostsTheOthersLess(final GameTestHelper helper) {
		final var player = helper.makeMockServerPlayerInLevel();
		final var server = helper.getLevel().getServer();
		try {
			check(helper, GuildHouses.step(player, GuildHouses.House.WATCH) == GuildHouses.STRANGER, "a stranger to begin with");
			check(helper, GuildHouses.price(player, GuildHouses.House.WATCH, 20) == 20 && GuildHouses.price(player, null, 20) == 20, "who pays the usual");
			GuildHouses.worked(player, GuildHouses.House.WATCH, TavernGuild.BOUNTY);
			check(helper, GuildHouses.standing(player, GuildHouses.House.WATCH) == 30, "the Watch is pleased");
			check(helper, GuildHouses.standing(player, GuildHouses.House.COMPASS) == -9 && GuildHouses.standing(player, GuildHouses.House.SYNDICATE) == -9, "the others less so");
			// a party home with its owner away
			GuildHouses.worked(server, player.getUUID(), GuildHouses.House.COMPASS, TavernGuild.TRIP);
			check(helper, GuildHouses.standing(player, GuildHouses.House.COMPASS) == 11, "a trip counts by the owner's id");
			for (int i = 0; i < 200; i++) {
				GuildHouses.worked(player, GuildHouses.House.WATCH, TavernGuild.BOUNTY);
			}
			check(helper, GuildHouses.standing(player, GuildHouses.House.WATCH) == GuildHouses.MOST
				&& GuildHouses.standing(player, GuildHouses.House.SYNDICATE) == GuildHouses.LEAST, "and never past either end");
			check(helper, GuildHouses.price(player, GuildHouses.House.WATCH, 20) == 13 && GuildHouses.price(player, GuildHouses.House.SYNDICATE, 20) == 30, "cheap at one, dear at the other");
			check(helper, GuildHouses.step(-150) == GuildHouses.COLD && GuildHouses.step(-149) == GuildHouses.STRANGER, "where cold begins");
		} finally {
			player.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void bannersAreHungButSomebodysOwnIsLetBe(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final BlockPos standing = new BlockPos(1, 1, 1), wall = new BlockPos(3, 1, 3), named = new BlockPos(5, 1, 1);
		helper.setBlock(standing.below(), Blocks.STONE);
		helper.setBlock(named.below(), Blocks.STONE);
		helper.setBlock(wall.south(), Blocks.STONE);
		helper.setBlock(standing, Blocks.BANNER.pick(DyeColor.RED).defaultBlockState().setValue(BannerBlock.ROTATION, 5));
		helper.setBlock(wall, Blocks.WALL_BANNER.pick(DyeColor.RED).defaultBlockState().setValue(WallBannerBlock.FACING, Direction.NORTH));
		helper.setBlock(named, Blocks.BANNER.pick(DyeColor.RED).defaultBlockState());
		final ItemStack mine = new ItemStack(Items.BANNER.pick(DyeColor.RED));
		mine.set(DataComponents.CUSTOM_NAME, Component.literal("Mine"));
		((BannerBlockEntity)level.getBlockEntity(helper.absolutePos(named))).applyComponentsFromItemStack(mine);
		for (final GuildHouses.House h : GuildHouses.House.values()) {
			for (final BlockPos p : new BlockPos[] {standing, wall, named}) {
				GuildHouses.paint(level, helper.absolutePos(p), h);
			}
			final var design = GuildHouses.design(level.registryAccess(), h);
			check(helper, design.layers().size() >= 2, h + " has its design");
			for (final BlockPos p : new BlockPos[] {standing, wall}) {
				check(helper, level.getBlockEntity(helper.absolutePos(p)) instanceof BannerBlockEntity b && b.getBaseColor() == h.field && b.getPatterns().equals(design),
					h + "'s banner at " + p);
			}
			check(helper, helper.getBlockState(standing).getValue(BannerBlock.ROTATION) == 5 && helper.getBlockState(wall).getValue(WallBannerBlock.FACING) == Direction.NORTH,
				"turned as they were");
			check(helper, level.getBlockEntity(helper.absolutePos(named)) instanceof BannerBlockEntity b && b.getBaseColor() == DyeColor.RED && b.getPatterns().layers().isEmpty(),
				"the named one is let be");
		}
		helper.succeed();
	}

	@GameTest
	public void everyTiersDrawingHasBannersByItsDoor(final GameTestHelper helper) {
		final var server = helper.getLevel().getServer();
		for (int tier = 1; tier <= GuildTaverns.TIERS; tier++) {
			final Library.Book book = Library.book(GuildTaverns.BOOK + tier);
			check(helper, book != null, "tier " + tier + " is in the library");
			final Blueprint bp = CtovHalls.convert(Planner.TAVERN, Library.template(server, book), GuildTaverns.MAX_SIDE, CtovHalls.MAX_HEIGHT, Designs.MAX_BLOCKS, false);
			check(helper, bp != null, "tier " + tier + " can be drawn");
			for (final GuildHouses.House h : GuildHouses.House.values()) {
				final var flown = Library.banners(h.field.getName(), bp).blocks().stream().filter(p -> p.state().is(net.minecraft.tags.BlockTags.BANNERS)).toList();
				check(helper, flown.size() >= 2 && flown.stream().allMatch(p -> p.state().is(Blocks.WALL_BANNER.pick(h.field))), "tier " + tier + " flies " + h);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void missingBannersGoUpOnceOnly(final GameTestHelper helper) {
		final var level = helper.getLevel();
		final BlockPos at = new BlockPos(3, 2, 3), noWall = new BlockPos(6, 2, 3);
		helper.setBlock(at.south(), Blocks.STONE);
		final var state = Blocks.WALL_BANNER.pick(DyeColor.RED).defaultBlockState().setValue(WallBannerBlock.FACING, Direction.NORTH);
		final var banners = java.util.Map.of(helper.absolutePos(at), state.rotate(helper.getTestRotation()), helper.absolutePos(noWall), state.rotate(helper.getTestRotation()));
		final String key = "test" + helper.absolutePos(at).asLong();
		GuildHouses.hang(level, key, GuildHouses.House.WATCH, banners);
		check(helper, helper.getBlockState(at).is(Blocks.WALL_BANNER.pick(DyeColor.GRAY)), "the first time it goes up, in the house's colour");
		check(helper, helper.getBlockState(noWall).isAir(), "but not on thin air");
		helper.setBlock(at, Blocks.AIR);
		GuildHouses.hang(level, key, GuildHouses.House.WATCH, banners);
		check(helper, helper.getBlockState(at).isAir(), "taken down, it stays down");
		helper.succeed();
	}
}
