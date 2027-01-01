package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.seas.Mohknee;
import com.mojang.authlib.GameProfile;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The great houses' named swords ({@link HouseBlades}) and the family blade a start gives ({@link StoryKit#heirloom}). */
public final class HouseBladesTests {
	private static int nextId = 930000;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Faction put(final MinecraftServer server, final FactionType type, final String name, final BlockPos seat) {
		final Faction f = Faction.create(nextId++, type, name, DyeColor.RED, seat, List.of());
		Factions.put(server, f);
		return f;
	}

	/** A clan realm whose lord sits in the middle of the plot, a wall two blocks behind him. */
	private static Faction hall(final GameTestHelper helper, final String name) {
		final MinecraftServer server = helper.getLevel().getServer();
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
			for (int y = 1; y < 5; y++) {
				helper.setBlock(new BlockPos(x, y, 6), Blocks.STONE);
			}
		}
		final BlockPos throne = helper.absolutePos(new BlockPos(4, 1, 4));
		final Faction f = put(server, FactionType.KINGDOM, name, throne);
		BlossomClans.REALMS.put(f.id(), BlossomClans.Clan.SUMI);
		Factions.putKeep(server, f.id(), new Castle.Keep(throne, throne, throne, throne, List.of()));
		return f;
	}

	private static void forget(final MinecraftServer server, final Faction... all) {
		for (final Faction f : all) {
			BlossomClans.REALMS.remove(f.id());
			HouseBlades.ALL.remove(f.id());
			Factions.update(server, f.id(), x -> x.withFallen(true));
		}
	}

	private static List<ItemFrame> swords(final GameTestHelper helper, final Faction f) {
		return helper.getLevel().getEntitiesOfClass(ItemFrame.class, new AABB(f.seat()).inflate(9.0), e -> e.isAlive() && HouseBlades.house(e.getItem()) == f.id());
	}

	private static ServerPlayer player(final GameTestHelper helper) {
		// (the helper's own mock players are always creative, and nothing is theft to them)
		final UUID id = UUID.randomUUID();
		final ServerPlayer p = FakePlayer.get(helper.getLevel(), new GameProfile(id, "sword" + id.toString().substring(0, 8)));
		p.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 1, 3))));
		return p;
	}

	private static int carried(final ServerPlayer p, final Faction f) {
		int n = 0;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			n += HouseBlades.house(p.getInventory().getItem(i)) == f.id() ? 1 : 0;
		}
		return n;
	}

	@GameTest
	public void everyGreatHouseHasASwordOfItsOwn(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final BlockPos far = helper.absolutePos(BlockPos.ZERO);
		final Faction[] houses = new Faction[6];
		for (int i = 0; i < houses.length; i++) {
			houses[i] = put(server, FactionType.KINGDOM, "Sword Test " + i, far.east(9000 + i * 500));
			BlossomClans.REALMS.put(houses[i].id(), BlossomClans.Clan.AKANE);
		}
		final Faction village = put(server, FactionType.VILLAGE, "Sword Test Village", far.east(20000));
		Relations.vassalize(server, village.id(), houses[0].id());
		try {
			final Set<Integer> names = new HashSet<>();
			for (final Faction f : houses) {
				check(helper, HouseBlades.house(server, f), "%s is a great house", f.name());
				names.add(HouseBlades.named(server, f).name());
				check(helper, HouseBlades.named(server, f).equals(HouseBlades.named(server, f)), "its sword keeps its name");
			}
			check(helper, names.size() == houses.length, "no two share a name: %s of %s", names.size(), houses.length);
			check(helper, !HouseBlades.house(server, Factions.get(server, village.id())), "a sworn village is no great house");
			final Map<String, HouseBlades.Blade> saved = Factions.level(server).getAttachedOrElse(HouseBlades.BLADES, Map.of());
			final HouseBlades.Blade blade = HouseBlades.named(server, houses[0]).stolen(new UUID(1, 2), 5L, 6L);
			check(helper, saved.containsKey(Integer.toString(houses[0].id())), "the swords are saved");
			check(helper, HouseBlades.Blade.CODEC.parse(NbtOps.INSTANCE, HouseBlades.Blade.CODEC.encodeStart(NbtOps.INSTANCE, blade).getOrThrow())
				.getOrThrow().equals(blade), "a sword is read back as it was saved");
		} finally {
			forget(server, houses);
			forget(server, village);
		}
		helper.succeed();
	}

	/** On the wall, lifted down, hunted for, brought home; the copy left out in the world is then only a katana. */
	@GameTest
	public void aStolenSwordIsHuntedUntilItIsHome(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Faction f = hall(helper, "Stolen Sword Test");
		final ServerPlayer thief = player(helper);
		try {
			HouseBlades.tend(level, f);
			HouseBlades.tend(level, f);
			check(helper, swords(helper, f).size() == 1, "one sword on the wall, not %s", swords(helper, f).size());
			final ItemFrame frame = swords(helper, f).getFirst();
			check(helper, HouseBlades.hungIn(frame) != null && PaintingTheft.owner(level, frame, thief) != null, "taking it is theft");
			HouseBlades.lifted(level, thief, frame, f);
			HouseBlades.tend(level, f);
			check(helper, HouseBlades.of(f.id()).state() == HouseBlades.State.STOLEN && carried(thief, f) == 1 && swords(helper, f).isEmpty(), "it's stolen and off the wall");
			check(helper, HouseBlades.robbed(server, thief) == null, "nobody saw: they don't know who yet");
			final HouseBlades.Blade out = HouseBlades.of(f.id());
			HouseBlades.ALL.put(f.id(), out.stolen(thief.getUUID(), out.seen(), 0L));
			final Faction robbed = HouseBlades.robbed(server, thief);
			check(helper, robbed != null && robbed.id() == f.id(), "once they know, they hunt the thief");
			ItemStack sword = ItemStack.EMPTY;
			for (int i = 0; i < thief.getInventory().getContainerSize(); i++) {
				if (HouseBlades.house(thief.getInventory().getItem(i)) == f.id()) {
					sword = thief.getInventory().getItem(i);
				}
			}
			check(helper, StolenGoods.known(sword, f.id()) && !StolenGoods.stolenFrom(sword, -1), "its people know it, and a fence can't clean it");

			check(helper, StolenGoods.confiscate(level, thief, f) == 1 && carried(thief, f) == 0, "a guard's search takes it back");
			check(helper, HouseBlades.of(f.id()).home() && HouseBlades.robbed(server, thief) == null, "it's home and the hunt is over");
			HouseBlades.tend(level, f);
			check(helper, swords(helper, f).size() == 1, "and on the wall again");

			final ItemStack copy = sword.isEmpty() ? HouseBlades.make(level, f, out) : sword.copy();
			thief.getInventory().add(copy);
			HouseBlades.look(server, thief);
			check(helper, carried(thief, f) == 0 && HouseBlades.of(f.id()).home(), "an old making of it is only a katana");
		} finally {
			swords(helper, f).forEach(net.minecraft.world.entity.Entity::discard);
			forget(server, f);
		}
		helper.succeed();
	}

	/** Won in a duel (and not in a lost one), it's theirs till they die; left to someone, they may take it off the wall. */
	@GameTest
	public void aSwordIsEarnedOrLeft(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final Faction f = hall(helper, "Earned Sword Test");
		final ServerPlayer p = player(helper);
		try {
			HouseBlades.tend(level, f);
			HouseBlades.fought(p, f.id(), Duels.Outcome.LOST);
			check(helper, carried(p, f) == 0 && HouseBlades.of(f.id()).home(), "nothing for losing");
			HouseBlades.fought(p, f.id(), Duels.Outcome.WON);
			HouseBlades.tend(level, f);
			check(helper, carried(p, f) == 1 && HouseBlades.of(f.id()).state() == HouseBlades.State.GIVEN && swords(helper, f).isEmpty(), "won, it's theirs and off the wall");
			HouseBlades.look(server, p);
			check(helper, carried(p, f) == 1 && HouseBlades.robbed(server, p) == null, "and nobody hunts them for it");
			HouseBlades.fought(p, f.id(), Duels.Outcome.WON);
			check(helper, carried(p, f) == 1, "there is only one");

			HouseBlades.home(server, f);
			p.getInventory().clearContent();
			HouseBlades.tend(level, f);
			HouseBlades.ALL.put(f.id(), HouseBlades.of(f.id()).now(HouseBlades.State.LEFT, p.getUUID(), 0L, 0L));
			HouseBlades.lifted(level, p, swords(helper, f).getFirst(), f);
			check(helper, carried(p, f) == 1 && HouseBlades.of(f.id()).state() == HouseBlades.State.GIVEN, "left to them, it's no theft");
		} finally {
			swords(helper, f).forEach(net.minecraft.world.entity.Entity::discard);
			forget(server, f);
		}
		helper.succeed();
	}

	/** The Family Blade start's own: a katana, named, and known as theirs (the assassin and the life's aim go by that). */
	@GameTest
	public void theFamilyBladeIsAKatana(final GameTestHelper helper) {
		final ServerPlayer p = player(helper);
		StoryKit.heirloom(p);
		check(helper, StoryKit.holdsHeirloom(p), "it's known as theirs");
		check(helper, p.getInventory().contains(s -> StoryKit.isHeirloom(s, p.getStringUUID()) && s.is(EasternArms.stack("iron_katana").getItem())
			&& s.has(DataComponents.CUSTOM_NAME) && s.isEnchanted()), "a named, enchanted katana");
		check(helper, LifeStory.Question.ROAD.answers().stream().anyMatch(a -> a.icon() == EasternArms.stack("iron_katana").getItem()), "the start is shown by one");
		check(helper, p.hasAttached(StoryKit.HEIRLOOM_DUE), "and someone is coming for it");
		helper.succeed();
	}

	/** The start's search ({@link LifeStory#mohkneeWild}) has land to find: most of Mohknee, as the Overworld's own generator makes it, is dry. */
	@GameTest
	public void mohkneeHasDryGroundForTheStart(final GameTestHelper helper) {
		final var registries = helper.getLevel().registryAccess();
		check(helper, !LifeStory.hasMohknee(helper.getLevel()), "the test world has no Mohknee, and the start knows it");
		final var generator = (NoiseBasedChunkGenerator) WorldPresets.getNormalOverworld(registries).generator();
		check(helper, Mohknee.overworld(generator), "the ordinary Overworld has it");
		final LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
		for (final long seed : new long[] {1L, 20270101L}) {
			final RandomState random = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed, generator.generatorSettings().value());
			int dry = 0, looks = 0;
			final int reach = Mohknee.LAND - Mohknee.WOBBLE;
			for (int x = -reach; x <= reach; x += 500) {
				for (int z = -reach; z <= reach; z += 500) {
					if (x * x + z * z <= reach * reach) {
						looks++;
						dry += generator.getBaseHeight(Mohknee.CENTRE_X + x, Mohknee.CENTRE_Z + z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random)
							> generator.getSeaLevel() ? 1 : 0;
					}
				}
			}
			check(helper, dry * 2 > looks, "seed %s: %s of %s spots on Mohknee are dry", seed, dry, looks);
		}
		helper.succeed();
	}
}
