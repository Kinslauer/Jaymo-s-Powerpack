package com.jaymoskingdoms;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BannerBlockEntity;

/** The crests of the houses under Mohknee's two clans ({@link HouseCrests}). */
public final class HouseCrestsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void housesShareACrestOnlyOnceAllAreBorne(final GameTestHelper helper) {
		final int[] borne = new int[HouseCrests.NAMES.size()];
		for (int id = 1; id <= borne.length * 2; id++) {
			borne[HouseCrests.pick(id, borne)]++;
			if (id == borne.length) {
				for (final int n : borne) {
					check(helper, n == 1, "each crest once among the first twelve houses, not %s times", n);
				}
			}
		}
		for (final int n : borne) {
			check(helper, n == 2, "then each twice, not %s times", n);
		}
		helper.succeed();
	}

	@GameTest
	public void everyCrestIsAPattern(final GameTestHelper helper) {
		final var patterns = helper.getLevel().registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
		for (int i = 0; i < HouseCrests.NAMES.size(); i++) {
			check(helper, patterns.get(HouseCrests.pattern(HouseCrests.DEVICE + i)).isPresent(), "%s has its banner pattern", HouseCrests.NAMES.get(i));
		}
		check(helper, HouseCrests.pattern(2) == null && HouseCrests.pattern(-1) == null, "no other device is a crest");
		helper.succeed();
	}

	/** Two villages sworn to one lord: a crest each, on their arms, by the torii and on their people. */
	@GameTest(skyAccess = true)
	public void aHouseBearsItsCrest(final GameTestHelper helper) {
		OpenSky.over(helper);
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final ServerLevel over = Factions.level(server);
		final var hadFactions = over.getAttached(Factions.ALL);
		final var hadCrests = over.getAttached(HouseCrests.CRESTS);
		final var hadGates = over.getAttached(HouseCrests.GATES);
		final BlossomClans.Clan clan = BlossomClans.Clan.AKANE;
		try {
			for (int x = 0; x < 8; x++) {
				for (int z = 0; z < 8; z++) {
					helper.setBlock(new BlockPos(x, 0, z), Blocks.GRASS_BLOCK);
				}
			}
			// (the torii on the plot, its village's bell as far off as one is)
			final BlockPos torii = helper.absolutePos(new BlockPos(4, 1, 4));
			final Direction front = Direction.NORTH;
			final int out = BlossomVillages.TORII_OUT[0];
			final BlockPos bell = torii.relative(front.getOpposite(), out);
			final Faction lord = put(server, "Crest Test Lord", bell.east(8000));
			BlossomClans.REALMS.put(lord.id(), clan);
			final Faction house = sworn(server, put(server, "Crest Test One", bell), lord), other = sworn(server, put(server, "Crest Test Two", bell.east(4000)), lord);
			check(helper, BlossomClans.of(server, house) == clan, "the house is of the clan");
			CampBuildings.place(level, Blossom.torii(), new CampBuildings.Placer(torii.below(), front, 7));

			final int crest = HouseCrests.give(server, house, clan);
			check(helper, crest >= 0 && crest == HouseCrests.give(server, house, clan) && crest == HouseCrests.of(server, house), "it keeps the crest it was given");
			check(helper, HouseCrests.of(server, other) == -1, "the other has none yet");
			check(helper, HouseCrests.give(server, other, clan) != crest, "and is given another");
			check(helper, HouseCrests.give(server, lord, clan) == -1, "the clan's own realm keeps the clan's arms");
			final Outfits.Heraldry arms = Outfits.heraldry(house, server);
			check(helper, arms.device() == HouseCrests.DEVICE + crest && arms.field() == clan.color, "its crest on its clan's colour, not %s on %s", arms.device(), arms.field());

			check(helper, HouseCrests.raise(level, house, front, out), "the torii is found");
			check(helper, !HouseCrests.raise(level, house, front.getOpposite(), out), "and there is none the other way");
			// (the plot is eight wide, and its wall stands where the second would go: that is left alone)
			final BlockPos open = torii.relative(front.getClockWise(), -HouseCrests.FLAG_OFF), walled = torii.relative(front.getClockWise(), HouseCrests.FLAG_OFF);
			check(helper, level.getBlockEntity(open) instanceof BannerBlockEntity b && HouseCrests.crested(b), "a banner with its crest beside the torii, not %s", level.getBlockState(open));
			check(helper, level.getBlockState(walled).is(Blocks.BARRIER), "what stood on the other side still does, not %s", level.getBlockState(walled));

			final Villager v = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(4, 1, 6));
			check(helper, HouseCrests.worn(v) == null, "no mark on a stranger");
			HouseCrests.tend(level, Factions.get(server, house.id()), clan);
			check(helper, HouseCrests.NAMES.get(crest).equals(HouseCrests.worn(v)), "the village's crest on its people, not %s", HouseCrests.worn(v));
			check(helper, HouseCrests.colour(v) == (clan.charge.getTextureDiffuseColor() & 0xFFFFFF), "in the clan's second colour");
			v.discard();
		} finally {
			Factions.all(server).stream().filter(f -> f.name().equals("Crest Test Lord")).forEach(f -> BlossomClans.REALMS.remove(f.id()));
			for (final BlockPos p : BlockPos.betweenClosed(helper.absolutePos(new BlockPos(0, 1, 0)), helper.absolutePos(new BlockPos(7, 8, 7)))) {
				level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
			}
			if (hadFactions == null) over.removeAttached(Factions.ALL); else over.setAttached(Factions.ALL, hadFactions);
			if (hadCrests == null) over.removeAttached(HouseCrests.CRESTS); else over.setAttached(HouseCrests.CRESTS, hadCrests);
			if (hadGates == null) over.removeAttached(HouseCrests.GATES); else over.setAttached(HouseCrests.GATES, hadGates);
		}
		helper.succeed();
	}

	/** A house's arms: its crest alone on the field, bordered as a sworn house's are. */
	@GameTest
	public void aCrestStandsAloneOnTheField(final GameTestHelper helper) {
		final Set<String> seen = new HashSet<>();
		for (int i = 0; i < HouseCrests.NAMES.size(); i++) {
			final Outfits.Heraldry plain = Outfits.Heraldry.of(3, DyeColor.BLACK, true);
			final var layers = Outfits.layers(helper.getLevel().registryAccess(), new Outfits.Heraldry(DyeColor.BLACK, DyeColor.RED, 10, true, plain.pattern(),
				plain.material(), 0, false, HouseCrests.DEVICE + i)).layers();
			check(helper, layers.size() == 2, "a crest and a border, not %s layers", layers.size());
			seen.add(layers.getFirst().pattern().getRegisteredName());
		}
		check(helper, seen.size() == HouseCrests.NAMES.size(), "twelve different banners, not %s", seen.size());
		helper.succeed();
	}

	private static Faction sworn(final MinecraftServer server, final Faction house, final Faction lord) {
		return Factions.update(server, house.id(), f -> f.withOverlord(lord.id()));
	}

	/** Ids of this test's own: what other tests leave on the next free one (a haven's arms) isn't theirs. */
	private static int nextId = 910000;

	private static Faction put(final MinecraftServer server, final String name, final BlockPos bell) {
		final Faction village = Faction.create(nextId++, FactionType.VILLAGE, name, DyeColor.RED, bell, List.of());
		Factions.put(server, village);
		// (no haven: one is drawn by where it stands, and the plot is somewhere else every run; a haven flies its blood's arms, not a crest)
		Havens.make(Factions.level(server), village, "");
		return village;
	}
}
