package com.jaymoskingdoms;

import com.jaymoskingdoms.blossomland.BlossomBlocks;
import com.jaymoskingdoms.night.werewolves.Lycans;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The blossom folk's full moon festival ({@link MoonFestival}), on a full moon's night, past the hours of any other feast. */
public final class MoonFestivalTests {
	private static final String NIGHT = "jaymoskingdoms-test:moon_festival", WIDE = "jaymoskingdoms-test:wide";
	private static final int POOL_FROM = 14, POOL_TO = 22;
	private static int nextId = 940000;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A floor with a pool at one end of it, and a clan's realm seated at the other. */
	private static Faction town(final GameTestHelper helper, final String name) {
		for (int x = 0; x < 24; x++) {
			for (int z = 0; z < 24; z++) {
				final boolean wet = x > 2 && x < 21 && z >= POOL_FROM && z <= POOL_TO;
				// (solid a good way down: a floor with a gap under it is a roof, and folk are taken down off it, OffRoofs)
				for (int y = -8; y < 0; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.STONE);
				}
				helper.setBlock(new BlockPos(x, 0, z), wet ? Blocks.WATER : Blocks.STONE);
			}
		}
		final Faction f = Faction.create(nextId++, FactionType.KINGDOM, name, DyeColor.RED, helper.absolutePos(new BlockPos(12, 1, 3)), List.of());
		Factions.put(helper.getLevel().getServer(), f);
		BlossomClans.REALMS.put(f.id(), BlossomClans.Clan.AKANE);
		return f;
	}

	private static BlockPos rel(final GameTestHelper helper, final BlockPos at) {
		return at.subtract(helper.absolutePos(BlockPos.ZERO));
	}

	private static void forget(final GameTestHelper helper, final Faction f) {
		final MinecraftServer server = helper.getLevel().getServer();
		MoonFestival.over(helper.getLevel(), f.id());
		BlossomClans.REALMS.remove(f.id());
		Factions.update(server, f.id(), x -> x.withFallen(true));
	}

	private static List<Display.BlockDisplay> lanterns(final GameTestHelper helper) {
		return helper.getLevel().getEntitiesOfClass(Display.BlockDisplay.class, new AABB(helper.absolutePos(new BlockPos(12, 2, 12))).inflate(14.0),
			d -> d.isAlive() && d.entityTags().contains(MoonFestival.AFLOAT_TAG));
	}

	@GameTest(skyAccess = true, environment = NIGHT, structure = WIDE)
	public void itsHeldByTheWater(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction f = town(helper, "Moon Water Test");
		try {
			check(helper, MoonFestival.tonight(level), "the moon is full (time of day %s)", Royals.timeOfDay(level));
			check(helper, MoonFestival.keeps(level, f), "a clan's realm keeps it");
			// (a roof over the ground back from the shore: the ring is still found under it, not pushed to the water's edge)
			for (int x = 4; x < 20; x++) {
				for (int z = 5; z < POOL_FROM - 1; z++) {
					helper.setBlock(new BlockPos(x, 4, z), Blocks.OAK_PLANKS);
				}
			}
			final MoonFestival.Ground ground = MoonFestival.ground(level, f.seat());
			final BlockPos edge = rel(helper, ground.edge()), ring = rel(helper, ground.ring());
			check(helper, ground.water() != null && rel(helper, ground.water()).getZ() == POOL_FROM, "a lantern is set down at the near side of the pool");
			check(helper, edge.getZ() == POOL_FROM - 1 && edge.getY() == 1, "from the bank, not %s", edge);
			check(helper, ring.getY() == 1 && edge.getZ() - ring.getZ() >= MoonFestival.RING + 1, "the ring (%s) doesn't wade", ring);
			final Faction other = Faction.create(nextId++, FactionType.KINGDOM, "Moon Elsewhere Test", DyeColor.RED, f.seat(), List.of());
			check(helper, !MoonFestival.keeps(level, other), "nobody else keeps it");
		} finally {
			forget(helper, f);
		}
		helper.succeed();
	}

	// (long enough for whoever is slow to come: each has a small chance at every look, and it ends as soon as all are there)
	@GameTest(skyAccess = true, environment = NIGHT, structure = WIDE, maxTicks = 1800)
	public void theTownStaysUpAndDances(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction f = town(helper, "Moon Dance Test");
		final List<Villager> folk = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			final Villager v = (Villager)helper.spawn(i % 2 == 0 ? EntitiesMCA.MALE_VILLAGER : EntitiesMCA.FEMALE_VILLAGER, new BlockPos(6 + i * 2, 1, 5));
			v.setAge(0);
			// (of plain blood: one born of a warrior line can turn giant ape under this moon and break the party up, and a cursed one wolf)
			VillagerHeritage.born(v, Heritage.Kind.HEARTLANDER, null);
			Lycans.cure(v);
			folk.add(v);
		}
		// (one of them already abed)
		final BlockPos foot = new BlockPos(3, 1, 2);
		helper.setBlock(foot, Blocks.BED.pick(DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING, Direction.WEST).setValue(BedBlock.PART, BedPart.FOOT));
		helper.setBlock(foot.west(), Blocks.BED.pick(DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING, Direction.WEST).setValue(BedBlock.PART, BedPart.HEAD));
		final Villager abed = folk.getFirst();
		abed.startSleeping(helper.absolutePos(foot.west()));
		check(helper, abed.isSleeping(), "one is asleep to begin with");
		// (and one of them a miner, gone to bed after the day's work: the town's workers come too)
		((Enlisted)abed).enlist(Folk.MINER, f.id());
		check(helper, abed instanceof Worker w && w.role() == Folk.MINER, "the sleeper is a miner");
		// (and two on their way in out of the night, as anyone under the open sky is: they come too, and aren't sent in again)
		final long now = level.getGameTime();
		for (final Villager v : folk.subList(1, 3)) {
			Frights.cover(level, v, helper.absolutePos(new BlockPos(20, 1, 3)), now + 2000L, false);
		}
		final String[] sentIn = {null};
		final boolean[] over = {false};
		helper.onEachTick(() -> {
			for (final Villager v : folk) {
				if (!over[0] && MoonFestival.going(v) && Frights.covering(v.getUUID()) != null) {
					sentIn[0] = rel(helper, v.blockPosition()).toShortString();
				}
			}
			if (helper.getTick() < 1790 || over[0]) {
				return;
			}
			final StringBuilder all = new StringBuilder();
			for (final Villager v : folk) {
				all.append(rel(helper, v.blockPosition()).toShortString()).append(" at it ").append(MoonFestival.going(v)).append(" asleep ").append(v.isSleeping())
					.append(" free ").append(Routines.freeOf(v, Routines.NIGHT)).append(" role ").append(v instanceof Worker w ? w.role() : -1)
					.append(v instanceof Worker w ? " of " + (w.factionId() == f.id() ? "this town" : "faction " + w.factionId()) + " carrying " + w.isCarrying() + " idle " + Routines.idle(v) + " bedtime " + Homes.bedtime(level) : "").append("; ");
			}
			throw helper.assertionException("by tick %s: %s lanterns, %s", helper.getTick(), MoonFestival.afloat(f), all);
		});
		helper.succeedWhen(() -> {
			check(helper, folk.stream().allMatch(MoonFestival::going), "all six have come, the sleeper too");
			check(helper, folk.stream().noneMatch(v -> v.getBrain().isActive(Activity.REST)), "nobody's hours send them to bed");
			check(helper, MoonFestival.afloat(f) >= 3, "lanterns are afloat, not %s", MoonFestival.afloat(f));
			check(helper, lanterns(helper).size() == MoonFestival.afloat(f), "and seen to be");
			for (final Display.BlockDisplay d : lanterns(helper)) {
				check(helper, level.getFluidState(BlockPos.containing(d.getX(), d.getY() - 0.2, d.getZ())).is(net.minecraft.tags.FluidTags.WATER), "each on the water, not at %s",
					rel(helper, d.blockPosition()));
			}
			check(helper, sentIn[0] == null, "nobody at it is sent in for the night, as the one at %s was", sentIn[0]);
			over[0] = true;
			final Villager one = folk.getLast();
			forget(helper, f);
			check(helper, lanterns(helper).isEmpty(), "they go out when it's over");
			check(helper, !MoonFestival.going(one) && !MoonFestival.keepsUp(one), "and everyone keeps their own hours again");
			check(helper, folk.stream().noneMatch(v -> WorkScenes.isMarked(v.getMainHandItem())), "with no rice cake left in a hand");
			folk.forEach(Villager::discard);
		});
	}

	@GameTest(skyAccess = true, environment = NIGHT, structure = WIDE)
	public void aPlayerSetsALanternAfloat(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final Faction f = town(helper, "Moon Lantern Test");
		final UUID id = UUID.randomUUID();
		final ServerPlayer p = FakePlayer.get(level, new GameProfile(id, "moon" + id.toString().substring(0, 8)));
		p.snapTo(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(12, 1, POOL_FROM - 1))));
		final ItemStack held = new ItemStack(BlossomBlocks.PAPER_LANTERN, 3);
		final Vec3 on = helper.absoluteVec(new Vec3(12.5, 0.89, POOL_FROM + 1.5));
		try {
			check(helper, MoonFestival.launch(p, held, on) == InteractionResult.PASS, "on no festival's night it's only a lantern");
			MoonFestival.look(level, f);
			check(helper, MoonFestival.keeping(f), "the festival is on");
			check(helper, MoonFestival.launch(p, held, on).consumesAction(), "it's set on the water");
			check(helper, held.getCount() == 2 && MoonFestival.afloat(f) == 1, "one of three, afloat: %s left, %s afloat", held.getCount(), MoonFestival.afloat(f));
			check(helper, MoonFestival.launch(p, held, on) == InteractionResult.FAIL, "not two at a click");
			check(helper, MoonFestival.launch(p, held, helper.absoluteVec(new Vec3(12.5, 1.0, 5.5))) == InteractionResult.PASS, "on dry land it's set down as ever");
		} finally {
			forget(helper, f);
		}
		helper.succeed();
	}
}
