package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Ship;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.conczin.mca.entity.VillagerFactory;
import net.conczin.mca.entity.ai.relationship.Gender;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Game tests for the Solmeri come to conquer: a whole course of it over one realm with a player there (the ship, boarding her,
 * coming down, the ruler kneeling, the throne held, beating the one on it), and which realm they choose and what holding one
 * means with nobody there.
 */
public final class SolmereConquestsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Faction realm(final MinecraftServer server, final String name, final BlockPos seat, final PathfinderMob ruler, final long treasury) {
		final Faction f = Faction.create(Factions.nextId(server), FactionType.KINGDOM, name, DyeColor.RED, seat, List.of()).withTreasury(treasury)
			.withLeader(Optional.of(ruler.getUUID()));
		Factions.put(server, f);
		return f;
	}

	private static PathfinderMob villager(final ServerLevel level, final Vec3 at) {
		final var v = VillagerFactory.newVillager(level).withPosition(at).withAge(0).withGender(Gender.FEMALE).build(EntitySpawnReason.EVENT);
		v.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		v.setPersistenceRequired();
		level.addFreshEntity(v);
		return v;
	}

	private static List<PathfinderMob> theirs(final ServerLevel level, final Vec3 at) {
		return level.getEntitiesOfClass(PathfinderMob.class, AABB.ofSize(at, 260.0, 200.0, 260.0), m -> m.isAlive() && SolmereConquests.knows(m));
	}

	private static PathfinderMob lead(final ServerLevel level, final Vec3 at) {
		return theirs(level, at).stream().filter(m -> SolmereConquests.indexOf(m) == 0).findFirst().orElse(null);
	}

	/** Something is waited for this long (ticks) before the test says what never came. */
	private interface Step {
		void run();
	}

	private static void inTurn(final GameTestHelper helper, final List<Step> steps, final int[] at) {
		helper.succeedWhen(() -> {
			while (at[0] < steps.size()) {
				steps.get(at[0]).run();
				JaymosKingdoms.LOGGER.info("The Solmeri's course: step {} done", at[0]);
				at[0]++;
			}
		});
	}

	/** (By itself: another test takes the throne of the Solmeri, and whoever has it calls every raid off.) */
	@GameTest(maxTicks = 7000, environment = "jaymoskingdoms-test:conquest")
	public void aRealmIsTakenAndFreed(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final int up = 24;
		for (int x = -8; x <= 16; x++) {
			for (int z = -8; z <= 16; z++) {
				helper.setBlock(new BlockPos(x, up, z), Blocks.STONE);
			}
		}
		final BlockPos front = helper.absolutePos(new BlockPos(4, up + 1, 4));
		// (a throne behind the spot before it, facing it)
		level.setBlockAndUpdate(front.north(), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
		final Vec3 seat = Vec3.atBottomCenterOf(front);
		SolmeriTests.awake(level, front, 5, true);
		final PathfinderMob ruler = villager(level, seat.add(2.0, 0.0, 2.0));
		// (a stray blow in the fight over the court killed them now and then, and the dead don't kneel)
		ruler.setPermanentlyInvulnerable(true);
		final Faction[] of = {null};
		final ServerPlayer visitor = SolmeriTests.visitor(helper, new Vec3(12.5, up + 1, 12.5));
		visitor.setPermanentlyInvulnerable(true);
		final Ship[] ship = {null};
		final List<Step> steps = new ArrayList<>();
		steps.add(() -> {
			check(helper, Loaded.made(level, front.offset(-64, 0, -64), front.offset(64, 0, 64)), "the land isn't there yet");
			if (of[0] == null) {
				of[0] = realm(server, "Testmark", front, ruler, 500L);
				((Enlisted)ruler).enlist(Folk.KING, of[0].id());
				// (whatever an earlier run left in this world)
				SolmereConquests.state(server).raid = null;
				SolmereConquests.state(server).holds.clear();
				check(helper, SolmereConquests.sends(server, of[0]), "no ship would come");
			}
			final Faction f = of[0];
			check(helper, SolmereConquests.busy(server, f.id()) && !SolmereConquests.held(server, f.id()), "not hanging over it");
			check(helper, SolmereConquests.theirs(server, front), "Powers' raiders don't know of it");
		});
		steps.add(() -> {
			ship[0] = SolmereRaidShip.all(level).stream().filter(s -> SolmereRaidShip.realm(s) == of[0].id()).findFirst().orElse(null);
			check(helper, ship[0] != null, "no ship (%s)", SolmereConquests.state(server).raid == null ? "the raid was called off" : "it is still on");
			check(helper, SolmereRaidShip.there(ship[0]), "she hasn't come: at %s, marked %s", ship[0].position(), SolmereRaidShip.mark(level, front));
			check(helper, ship[0].crew.captained(ship[0]) && !ship[0].crewAboard().isEmpty(), "anyone may steer her");
			check(helper, ship[0].crewAboard().size() == SolmereConquests.PARTY, "%s aboard", ship[0].crewAboard().size());
		});
		steps.add(() -> {
			final Vec3 deck = SolmereRaidShip.seat(ship[0], 0);
			final Vec3 at = ship[0].toWorld(deck.x, deck.y, deck.z);
			visitor.snapTo(at.x, at.y + 0.2, at.z, 0.0F, 0.0F);
			visitor.setDeltaMovement(Vec3.ZERO);
			check(helper, SolmereRaidShip.aboard(ship[0], visitor), "at her wheel isn't aboard");
			check(helper, theirs(level, seat).stream().allMatch(m -> SolmereConquests.foe(m) == visitor), "they let someone aboard");
		});
		steps.add(() -> {
			visitor.snapTo(seat.x + 8.0, seat.y, seat.z + 8.0, 0.0F, 0.0F);
			final SolmereConquests.State s = SolmereConquests.state(server);
			s.raid.until = s.clock;
		});
		steps.add(() -> {
			if (ruler.getY() < seat.y - 2.0) {
				// (off the roof with them, by OffRoofs: this one's court is up here)
				ruler.snapTo(seat.x + 2.0, seat.y, seat.z + 2.0, 0.0F, 0.0F);
			}
			final PathfinderMob lead = lead(level, seat);
			check(helper, SolmereConquests.held(server, of[0].id()), "it hasn't knelt: the ruler at %s (alive %s), their warrior %s", ruler.position().subtract(seat), ruler.isAlive(),
				lead == null ? "nowhere" : lead.position().subtract(seat) + " riding " + lead.getVehicle() + ", making for "
					+ SolmereConquests.goal(lead) + ", moving " + lead.getDeltaMovement());
			check(helper, ruler.isAlive() && ruler.isShiftKeyDown(), "the ruler isn't kneeling (alive %s)", ruler.isAlive());
			check(helper, "message.jaymoskingdoms.war.solmeri".equals(Wars.declare(server, of[0], realm(server, "Farmark", front.offset(900, 0, 0), ruler, 0L), true)), "a held realm went to war");
			final ItemStack left = SolmereConquests.share(level, of[0], new ItemStack(Items.WHEAT, 30));
			final var hold = SolmereConquests.state(server).holds.get(of[0].id());
			check(helper, left.getCount() == 20 && hold.tribute.stream().mapToInt(ItemStack::getCount).sum() == 10, "of 30 wheat %s is left", left.getCount());
		});
		steps.add(() -> {
			final PathfinderMob lead = lead(level, seat);
			// (it may have gone in the fight)
			if (!level.getBlockState(front.north()).is(Blocks.OAK_STAIRS)) {
				JaymosKingdoms.LOGGER.info("The Solmeri's course: the throne was broken, {} there", level.getBlockState(front.north()));
				level.setBlockAndUpdate(front.north(), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH));
			}
			check(helper, lead != null && GroundSeats.sitting(lead), "nobody on the throne: %s, foe %s, goal %s, a seat %s, over it %s", lead == null ? "gone" : lead.position().subtract(seat),
				lead == null ? null : SolmereConquests.foe(lead), lead == null ? null : SolmereConquests.goal(lead), Rooms.sitBefore(level, front), level.getBlockState(front.north().above()));
			check(helper, ship[0].crewAboard().size() == 4, "%s mind the ship, and of the rest: %s", ship[0].crewAboard().size(), level.getEntitiesOfClass(PathfinderMob.class, ship[0].getBoundingBox().inflate(60.0),
				m -> SolmereConquests.goal(m) != null).stream().map(m -> ship[0].toLocal(m.position()) + " making for " + ship[0].toLocal(SolmereConquests.goal(m))).toList());
			check(helper, theirs(level, seat).size() == SolmereConquests.GARRISON, "%s of them hold it", theirs(level, seat).size());
		});
		steps.add(() -> {
			final PathfinderMob lead = lead(level, seat);
			if (lead != null && SolmereConquests.held(server, of[0].id())) {
				lead.damageCooldownTime = 0;
				lead.hurtServer(level, level.damageSources().playerAttack(visitor), 60.0F);
			}
			check(helper, !SolmereConquests.held(server, of[0].id()), "still held: %s of %s health", lead == null ? 0.0F : lead.getHealth(), lead == null ? 0.0F : lead.getMaxHealth());
			final SolmereConquests.State s = SolmereConquests.state(server);
			check(helper, s.spared.containsKey(of[0].id()) && visitor.getUUID().equals(s.freer), "nobody is thanked for it");
		});
		steps.add(() -> {
			final SolmereConquests.State s = SolmereConquests.state(server);
			s.raid = null;
			s.next = -1L;
			check(helper, theirs(level, seat).isEmpty(), "some of them stayed");
			final boolean chart = visitor.getInventory().contains(i -> i.getItem().toString().contains("star_chart"))
				|| !level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, AABB.ofSize(seat, 40.0, 40.0, 40.0), i -> i.getItem().getItem().toString().contains("star_chart")).isEmpty();
			check(helper, chart, "no star chart");
		});
		steps.add(() -> {
			visitor.snapTo(seat.x + 400.0, seat.y, seat.z, 0.0F, 0.0F);
			check(helper, ship[0].isRemoved(), "her ship is still there");
			ruler.discard();
			visitor.discard();
			SolmeriTests.awake(level, front, 5, false);
			// (its roof goes too, and what the realm dug and built up there: the next test has this plot, and one that asks what is over it,
			// as the Blizzard's drifts do, would find it)
			OpenSky.over(helper);
		});
		inTurn(helper, steps, new int[1]);
	}

	/** All in one tick, on a book of its own: whichever realm of two is stronger is chosen, a freed one is let be, and with nobody there it falls. */
	@GameTest(environment = "jaymoskingdoms-test:conquest")
	public void withNobodyThereItFalls(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final var kept = SolmereConquests.state(server);
		final PathfinderMob ruler = villager(level, helper.absoluteVec(new Vec3(1.5, 1.0, 1.5)));
		final BlockPos far = new BlockPos(200000, 80, 200000);
		final Faction poor = realm(server, "Poormark", far, ruler, 10L), rich = realm(server, "Richmark", far.offset(0, 0, 9000), ruler, 90_000_000L);
		try {
			final var s = new SolmereConquests.State(0L, 0L, Optional.empty(), Map.of(), Map.of(), Optional.empty(), false);
			level.setAttached(SolmereConquests.STATE, s);
			check(helper, SolmereConquests.pick(server, level, s).id() == rich.id(), "%s was chosen", SolmereConquests.pick(server, level, s).name());
			s.spared.put(rich.id(), 1000L);
			check(helper, SolmereConquests.pick(server, level, s).id() != rich.id(), "one let be was chosen");
			s.spared.clear();
			SolmereConquests.due(server, level, s);
			check(helper, s.raid != null && s.raid.phase == SolmereConquests.CHOSEN && s.raid.realm == rich.id(), "no realm marked");
			check(helper, !SolmereConquests.busy(server, rich.id()), "marked is not come for");
			SolmereConquests.due(server, level, s);
			check(helper, s.raid.phase == SolmereConquests.HANG && s.raid.until == SolmereConquests.HANGS && s.next == SolmereConquests.EVERY, "hangs until %s, the next at %s", s.raid.until, s.next);
			s.clock = s.raid.until;
			SolmereConquests.due(server, level, s);
			check(helper, s.raid == null && SolmereConquests.held(server, rich.id()), "it stands with nobody to stop them");
			check(helper, Envoys.dispatch(server, poor, rich, Treaties.Kind.values()[0], false, null) == null, "an envoy went in");
			check(helper, SolmereConquests.taxes(server, rich, 90L) == 60L && !s.holds.get(rich.id()).tribute.isEmpty(), "taxed wrongly");
			// (and all of it is written down and read again)
			final var ops = level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
			final var read = SolmereConquests.State.CODEC.parse(ops, SolmereConquests.State.CODEC.encodeStart(ops, s).getOrThrow()).getOrThrow();
			check(helper, read.holds.containsKey(rich.id()) && read.clock == s.clock && read.holds.get(rich.id()).tribute.size() == s.holds.get(rich.id()).tribute.size(), "not kept");
		} finally {
			level.setAttached(SolmereConquests.STATE, kept);
			for (final Faction f : List.of(poor, rich)) {
				Factions.update(server, f.id(), x -> x.withFallen(true));
			}
			ruler.discard();
		}
		helper.succeed();
	}
}
