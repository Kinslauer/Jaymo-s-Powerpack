package com.jaymoskingdoms;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.conczin.mca.entity.VillagerFactory;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Andy's storefronts (2026-12-27): how they're built, opened and shut, and what's on their shelves. */
public final class StorefrontTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Villager keeper(final GameTestHelper helper, final StoreKind kind) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final Vec3 to = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));
		final var v = VillagerFactory.newVillager(helper.getLevel()).withPosition(to).withAge(0).build(EntitySpawnReason.EVENT);
		v.setNoAi(true);
		v.setVillagerData(v.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(Storefronts.trade(kind))));
		helper.getLevel().addFreshEntity(v);
		v.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
		return v;
	}

	private static Faction town(final MinecraftServer server, final BlockPos at, final FactionType type) {
		final Faction f = Faction.create(Factions.nextId(server), type, "Shopham", DyeColor.GREEN, at, List.of());
		Factions.put(server, f);
		return f;
	}

	private static void lay(final ServerLevel level, final Blueprint plan, final BlockPos corner, final Rotation rotation) {
		for (final Blueprint.Placement p : plan.blocks()) {
			level.setBlock(corner.offset(Planner.turn(plan, p.offset(), rotation)), p.state().rotate(rotation), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
	}

	@GameTest
	public void everyStorefrontHasItsFrontWhereItsKeeperLooksForIt(final GameTestHelper helper) {
		for (final Palette land : new Palette[] {Palette.PLAINS, Palette.DESERT, Palette.SNOWY, Palette.JUNGLE, Palette.CHERRY}) {
			for (final StoreKind kind : StoreKind.values()) {
				final Blueprint plan = Storefronts.design(kind, Buildings.Kit.wild(land, 41L + kind.ordinal()));
				check(helper, plan.width() == Storefronts.W && plan.depth() == Storefronts.D, "%s is 7 by 7", kind);
				for (final Rotation r : Rotation.values()) {
					final BlockPos corner = new BlockPos(100, 60, 200);
					final Storefronts.Front at = Storefronts.front(new Works.Built(kind.id, corner, corner.offset(6, 8, 6), Optional.of(r), 0L, 0L));
					int doors = 0, shutters = 0, boards = 0, chains = 0, counters = 0;
					for (final Blueprint.Placement p : plan.blocks()) {
						final BlockPos pos = corner.offset(Planner.turn(plan, p.offset(), r));
						final BlockState s = p.state();
						doors += pos.equals(at.door()) && s.getBlock() instanceof DoorBlock ? 1 : 0;
						shutters += at.shutters().contains(pos) && s.getBlock() instanceof TrapDoorBlock && s.getValue(TrapDoorBlock.OPEN) ? 1 : 0;
						boards += pos.equals(at.board()) && s.getBlock() instanceof WallSignBlock ? 1 : 0;
						chains += pos.equals(at.lantern()) && s.is(Blocks.IRON_CHAIN) ? 1 : 0;
						counters += at.counter().contains(pos) && !s.isAir() ? 1 : 0;
						check(helper, !pos.equals(at.in()) && !pos.equals(at.out()), "%s leaves its keeper room to stand", kind);
					}
					check(helper, doors == 1 && shutters == 3 && boards == 1 && chains == 1 && counters == 3, "%s turned %s: door %s, shutters %s, board %s, chain %s, counter %s", kind, r,
						doors, shutters, boards, chains, counters);
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	public void aStorefrontOpensAndShutsAndLocks(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final BlockPos corner = helper.absolutePos(new BlockPos(0, 0, 0));
		final Faction f = town(server, corner, FactionType.KINGDOM);
		try {
			final Blueprint plan = Storefronts.design(StoreKind.BAKER, Buildings.Kit.wild(Palette.PLAINS, 7L));
			lay(level, plan, corner, Rotation.NONE);
			final Storefronts.Front at = Storefronts.front(new Works.Built(StoreKind.BAKER.id, corner, corner.offset(6, 8, 6), Optional.of(Rotation.NONE), 0L, 0L));
			check(helper, !Storefronts.open(level, at), "it's built shut");
			Storefronts.set(level, f, Storefronts.Terms.of(StoreKind.BAKER), at, false);
			check(helper, Locks.entry(level, at.door()) != null, "shut, its door is locked");
			Storefronts.set(level, f, Storefronts.Terms.of(StoreKind.BAKER), at, true);
			check(helper, Storefronts.open(level, at) && Locks.entry(level, at.door()) == null, "open, the shutters are up and the door's unlocked");
			check(helper, level.getBlockState(at.lantern()).is(Blocks.LANTERN), "and the lantern's lit");
			Storefronts.set(level, f, Storefronts.Terms.of(StoreKind.BAKER), at, false);
			check(helper, !Storefronts.open(level, at) && level.getBlockState(at.lantern()).is(Blocks.IRON_CHAIN), "shut again, shutters down and the lantern in");
			Locks.remove(level, at.door());
		} finally {
			Factions.update(server, f.id(), x -> x.withFallen(true));
		}
		helper.succeed();
	}

	@GameTest
	public void aPlaceKeepsAsManyKindsAsItsSizeAllows(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final BlockPos at = helper.absolutePos(BlockPos.ZERO);
		final Faction village = Faction.create(Factions.nextId(server), FactionType.VILLAGE, "Smallham", DyeColor.GREEN, at, List.of());
		final Faction fief = Faction.create(village.id() + 1, FactionType.FIEFDOM, "Midham", DyeColor.GREEN, at, List.of());
		check(helper, new HashSet<>(StoreKind.of(village)).size() == 2 && StoreKind.of(village).equals(StoreKind.of(village)), "a village keeps the same two");
		check(helper, new HashSet<>(StoreKind.of(fief)).size() == 3 && !StoreKind.of(fief).contains(StoreKind.JEWELS), "a fiefdom keeps three, never a jeweller");
		check(helper, StoreKind.BAKER.hours(0L) && !StoreKind.BAKER.hours(7000L) && !StoreKind.BOOKS.hours(2999L) && StoreKind.BOOKS.hours(3000L), "each keeps its own hours");
		helper.succeed();
	}

	@GameTest
	public void everyWareIsAThingAndAnEmptyTownSellsNoneOfWhatItMakes(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Villager v = keeper(helper, StoreKind.GENERAL);
		final Faction f = town(server, v.blockPosition(), FactionType.KINGDOM);
		try {
			for (final StoreKind kind : StoreKind.values()) {
				for (final StoreKind.Ware w : kind.wares()) {
					// (another mod's thing may not be in this run; the game's own must be)
					check(helper, w.item().contains(":") || StoreKind.item(w.item()) != null, "%s sells %s", kind, w.item());
					check(helper, w.from() == null || StoreKind.item(w.from()) != null, "%s makes %s of %s", kind, w.item(), w.from());
				}
				for (final StoreKind.Want w : kind.wants()) {
					check(helper, w.item().contains(":") || StoreKind.item(w.item()) != null, "%s buys %s", kind, w.item());
				}
			}
			StoreStock.fill(level, f, StoreKind.GENERAL, v);
			final Set<String> bare = new HashSet<>();
			for (final MerchantOffer o : v.getOffers()) {
				if (o.getResult().is(Items.TORCH) || o.getResult().is(Items.IRON_PICKAXE)) {
					check(helper, o.isOutOfStock(), "with nothing in its stores the town has no %s", o.getResult());
					bare.add(o.getResult().getItem().toString());
				}
			}
			check(helper, bare.size() == 2, "what's sold out still shows");
			check(helper, StoreStock.onShow(v, 3).stream().noneMatch(s -> s.is(Items.TORCH)), "and isn't on the counter");
		} finally {
			Factions.update(server, f.id(), x -> x.withFallen(true));
		}
		helper.succeed();
	}

	@GameTest
	public void thePawnbrokerBuysOutOfThePackAndSellsItOn(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Villager v = keeper(helper, StoreKind.PAWN);
		final Faction f = town(server, v.blockPosition(), FactionType.KINGDOM);
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		try {
			player.setGameMode(GameType.SURVIVAL);
			player.getInventory().clearContent();
			final ItemStack worn = new ItemStack(Items.DIAMOND_CHESTPLATE);
			worn.setDamageValue(worn.getMaxDamage() / 2);
			player.getInventory().setItem(0, worn);
			player.getInventory().setItem(1, new ItemStack(Items.DIRT, 64));
			StoreStock.fill(level, f, StoreKind.PAWN, v);
			StoreStock.offers(v, player);
			MerchantOffer pays = null;
			for (final MerchantOffer o : v.getOffers()) {
				check(helper, !o.getItemCostA().itemStack().is(Items.DIRT), "nobody pawns dirt");
				pays = o.getItemCostA().itemStack().is(Items.DIAMOND_CHESTPLATE) ? o : pays;
			}
			check(helper, pays != null && pays.getResult().is(Items.EMERALD), "they'll give something for a diamond breastplate");
			check(helper, pays.getItemCostA().test(worn) && !pays.getItemCostA().test(new ItemStack(Items.DIAMOND_CHESTPLATE)), "for that very one");
			check(helper, pays.getResult().getCount() * 1000L < StoreStock.worth(server, worn), "and less than it's worth");
			StoreStock.traded(v, player, pays);
			v.setOffers(new net.minecraft.world.item.trading.MerchantOffers());
			StoreStock.fill(level, f, StoreKind.PAWN, v);
			check(helper, v.getOffers().stream().anyMatch(o -> ItemStack.isSameItemSameComponents(o.getResult(), worn)), "and it's on their shelf after");
		} finally {
			player.discard();
			Factions.update(server, f.id(), x -> x.withFallen(true));
		}
		helper.succeed();
	}

	@GameTest
	public void anOldWorkplaceGetsAHatchBesideItsDoorOrShuttersOverItsCounter(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos corner = helper.absolutePos(new BlockPos(0, 0, 1));
		final Blueprint mason = Buildings.mason(Buildings.Kit.wild(Palette.PLAINS, 3L));
		lay(level, mason, corner, Rotation.NONE);
		final Storefronts.Front cut = Workfronts.find(level, new Works.Built("mason", corner, corner.offset(6, 6, 6), Optional.of(Rotation.NONE), 0L, 0L));
		check(helper, cut != null && cut.shutters().size() == 2, "a hatch two wide beside the mason's door, not %s", cut);
		check(helper, cut.door().equals(corner.offset(3, 1, 0)) && cut.shutters().stream().allMatch(p -> p.getY() == corner.getY() + 2 && p.getZ() == corner.getZ()), "in the front wall");
		for (int x = 0; x < 8; x++) {
			for (int y = 0; y < 8; y++) {
				for (int z = 0; z < 8; z++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
				}
			}
		}
		lay(level, JobHalls.butcherShop(Buildings.Kit.wild(Palette.PLAINS, 5L)), corner, Rotation.NONE);
		final Storefronts.Front over = Workfronts.find(level, new Works.Built("butcher", corner, corner.offset(6, 7, 6), Optional.of(Rotation.NONE), 0L, 0L));
		check(helper, over != null && over.shutters().size() == 4, "shutters over the butcher's counter, and none over its gate: %s", over);
		helper.succeed();
	}

	@GameTest
	public void aRentedStallAsksItsPriceInCoinAndBits(final GameTestHelper helper) {
		final long price = Currency.SILVER.base * 3L + Currency.BIT.base * 2L;
		final MerchantOffer o = CityStalls.offer(Currency.SILVER, price, new ItemStack(Items.BREAD, 4), 5);
		check(helper, o != null && o.getMaxUses() == 5 && o.getResult().getCount() == 4, "four bread at a time, five times");
		long asked = o.getItemCostA().count() * (long)Currency.byItem(o.getItemCostA().item().value()).base;
		asked += o.getItemCostB().map(b -> b.count() * (long)Currency.byItem(b.item().value()).base).orElse(0L);
		check(helper, asked == price, "asks %s, not %s", price, asked);
		check(helper, CityStalls.offer(Currency.SILVER, Currency.SILVER.base * 100L, new ItemStack(Items.BREAD), 1) == null, "over a stack of coin goes on the old card");
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void theCaravanHallPitchesAndPacksUpLeavingTheGroundAsItWas(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		// (high over the test, on a floor of its own, clear of the others)
		final BlockPos at = helper.absolutePos(new BlockPos(0, 60, 0));
		for (final Rotation turn : new Rotation[] {Rotation.NONE, Rotation.CLOCKWISE_90}) {
			final CaravanHall.Visit visit = CaravanHall.pitch(level, -1, at, turn, 0L);
			check(helper, visit.blocks().size() > 400, "%s blocks of it", visit.blocks().size());
			final BlockPos door = at.offset(new BlockPos(14, 3, 4).rotate(turn));
			check(helper, level.getBlockState(door).getBlock() instanceof DoorBlock, "its door is %s", level.getBlockState(door));
			final var traders = level.getEntitiesOfClass(Villager.class, new net.minecraft.world.phys.AABB(visit.middle()).inflate(24.0), CaravanHall::is);
			check(helper, traders.size() == 4, "%s traders", traders.size());
			check(helper, traders.stream().noneMatch(v -> v.getOffers().isEmpty()), "each with something to sell");
			CaravanHall.strike(level, visit);
			check(helper, visit.blocks().stream().allMatch(p -> level.getBlockState(BlockPos.of(p)).isAir()), "nothing of it left");
			check(helper, traders.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "nor of its traders");
		}
		helper.succeed();
	}
}
