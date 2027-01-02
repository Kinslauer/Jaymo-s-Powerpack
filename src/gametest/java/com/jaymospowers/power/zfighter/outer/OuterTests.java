package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;

/** The uncharted worlds: each hangs clear of everything else in its galaxy, and there's somewhere on it to come down. */
public final class OuterTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void eachHangsClearOfTheRest(final GameTestHelper helper) {
		for (final OuterWorld one : OuterWorld.values()) {
			check(helper, Galaxy.at(one.centre()) == one.galaxy && Galaxy.out(one.centre()) + one.radius() < Galaxy.EDGE, "%s should be inside its own galaxy's edge", one);
			check(helper, one.centre().distanceTo(FarShore.sun(one.centre())) > FarShore.sunRadius(one.centre()) + one.radius() + 600.0, "%s should be clear of its sun", one);
			for (final OuterWorld other : OuterWorld.values()) {
				check(helper, one == other || one.centre().distanceTo(other.centre()) > one.radius() + other.radius() + 400.0, "%s should be clear of %s", one, other);
			}
			for (final SpacePlaces.Place place : SpacePlaces.ALL) {
				check(helper, one.centre().distanceTo(place.centre()) > one.radius() + place.r() + 250.0, "%s should be clear of %s", one, place.key());
			}
			for (int world = SpaceFlight.HOME; world < ZFighterSpace.DESTS.length; world++) {
				for (int step = 0; step < 30; step++) {
					final Vec3 at = SpaceFlight.centre(world, step * 91733L);
					check(helper, at == null || at.distanceTo(one.centre()) > one.radius() + SpaceFlight.size(world) + 200.0, "%s should be clear of world %s", one, world);
				}
			}
		}
		helper.succeed();
	}

	@GameTest
	public void eachHasItsOwnGroundToComeDownOn(final GameTestHelper helper) {
		for (final OuterWorld one : OuterWorld.values()) {
			check(helper, OuterWorld.of(one.course()) == one && OuterWorld.at(one.middle() + 4000.0) == one && OuterWorld.at(one.middle() - 4000.0) == one, "%s should have its own stretch", one);
			for (int i = 0; i < 6; i++) {
				final int x = one.middle() + i * 977 - 2500, z = i * 1531 - 3800;
				final OuterLand land = OuterLand.of(one, 90210L);
				final BlockPos at = land.landing(x, z);
				check(helper, Math.hypot(at.getX() - x, at.getZ() - z) < 820.0, "%s: the way down should be near", one);
				check(helper, land.top(at.getX(), at.getZ()) == at.getY() - 1 && land.ground(at.getX(), at.getZ()) == at.getY() - 1, "%s: %s should be dry ground", one, at);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void eachPeopleHasATownAndATrade(final GameTestHelper helper) {
		for (final OuterPeople people : OuterPeople.values()) {
			for (final long seed : new long[] {1L, 90210L, -77L}) {
				final OuterLand land = OuterLand.of(people.home, seed);
				final OuterTowns.Town town = land.towns().near(people.home.middle(), 0);
				check(helper, town != null && Math.hypot(town.x() - people.home.middle(), town.z()) < 900.0, "%s should have a town near where ships come down, not %s", people, town);
				for (int i = 0; i < 8; i++) {
					check(helper, land.ground(town.house(i)[0], town.house(i)[1]) == town.y() && land.top(town.house(i)[0], town.house(i)[1]) == town.y(), "%s: level, dry ground under house %s", people, i);
				}
				check(helper, land.towns().spots(town).size() == 9 && land.towns().in(town.x(), town.z()), "%s should have nine places", people);
			}
			for (int cx = 0; cx < 4; cx++) {
				final java.util.Set<String> names = new java.util.HashSet<>();
				for (int n = 0; n < 9; n++) {
					names.add(people.name(OuterFolks.who(people.home.key + "." + cx + ".-1." + n, n, 0)));
				}
				check(helper, names.size() == 8, "the nine of a town of the %s go by eight names, not %s", people, names);
			}
			for (final OuterFolkTalk.Sold one : OuterFolkTalk.sells(people)) {
				check(helper, !one.stack().isEmpty(), "%s sell %s, which isn't anything", people, one);
			}
			for (final OuterFolkTalk.Sold one : OuterFolkTalk.wants(people)) {
				check(helper, !one.stack().isEmpty(), "%s want %s, which isn't anything", people, one);
			}
			final OuterFolk folk = OuterFolk.TYPE.create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.EVENT);
			folk.be(people, 5, "guard", "", net.minecraft.network.chat.Component.literal(people.name(5)));
			check(helper, folk.people() == people && folk.look() == 2, "%s should be one of theirs, not %s", folk, folk.people());
		}
		helper.succeed();
	}

	@GameTest
	public void eachHasWeatherThatComesAndGoes(final GameTestHelper helper) {
		for (final OuterWorld one : OuterWorld.values()) {
			int clear = 0, full = 0;
			float was = 0.0F;
			for (long time = 0; time < 9000L * 60; time += 100) {
				final OuterWeather.Now now = OuterWeather.at(one, time);
				check(helper, now.strength() >= 0.0F && now.strength() <= 1.0F && (now.spell() != OuterWeather.Spell.CLEAR || now.strength() == 0.0F), "%s: %s at %s", one, now, time);
				check(helper, Math.abs(now.strength() - was) < 0.35F, "%s: it should come on slowly, not go from %s to %s", one, was, now.strength());
				was = now.strength();
				clear += was == 0.0F ? 1 : 0;
				full += was == 1.0F ? 1 : 0;
			}
			check(helper, clear > 1000 && full > 400, "%s should have some of both: %s clear, %s at its worst", one, clear, full);
		}
		helper.succeed();
	}

	@GameTest
	public void upAndBackDownIsTheSamePlace(final GameTestHelper helper) {
		for (final OuterWorld one : OuterWorld.values()) {
			final double x = one.middle() + 1200.0, z = -900.0;
			final Vec3 back = one.spot(one.exit(x, z));
			check(helper, Math.hypot(back.x - x, back.z - z) < 40.0, "%s: up from %s %s and down again came to %s", one, x, z, back);
			check(helper, one.exit(x, z).distanceTo(one.centre()) > one.radius(), "%s: out of its air", one);
		}
		helper.succeed();
	}

	@GameTest
	public void tradersShipsKeepToTheirRoutes(final GameTestHelper helper) {
		for (final OuterShips.Ship ship : OuterShips.ALL) {
			Vec3 was = null;
			int gone = 0, lies = 0;
			for (long time = 0; time < 60000; time += 4) {
				final OuterShips.Where where = OuterShips.at(ship, time, time);
				if (!where.there()) {
					gone++;
					was = null;
					continue;
				}
				lies += where.lying() ? 1 : 0;
				check(helper, was == null || was.distanceTo(where.at()) < 4 * 9.0, "%s should fly, not jump from %s to %s at %s", ship.key(), was, where.at(), time);
				was = where.at();
				for (final OuterWorld world : OuterWorld.values()) {
					check(helper, was.distanceTo(world.centre()) > world.radius() + 40.0, "%s goes through %s at %s", ship.key(), world, time);
				}
				check(helper, was.distanceTo(com.jaymospowers.power.zfighter.SpaceFlight.homeCentre(time)) > com.jaymospowers.power.zfighter.SpaceFlight.HOME_RADIUS + 40.0, "%s goes through home at %s", ship.key(), time);
				check(helper, was.distanceTo(com.jaymospowers.power.zfighter.galaxy.Galaxy.at(was).centre()) > com.jaymospowers.power.zfighter.SpaceFlight.SUN_HEAT, "%s goes through a sun at %s", ship.key(), time);
			}
			check(helper, gone < 60000 / 4 / 5 && lies > 1000, "%s should mostly be out there: gone %s, lying %s", ship.key(), gone, lies);
		}
		final OuterShips.Ship one = OuterShips.ALL.get(0);
		final OuterShips.Timetable times = new OuterShips.Timetable();
		times.since[0] = 5000;
		final Vec3 waits = times.at(one, 5000.0).at();
		check(helper, times.at(one, 9000.0).at().distanceTo(waits) < 1.0E-6 && times.waits(one), "one that waits stays where it is");
		times.late[0] = 4000;
		times.since[0] = -1;
		check(helper, times.at(one, 9000.0).at().distanceTo(waits) < 1.0E-6, "and goes on from there");
		helper.succeed();
	}

	@GameTest
	public void troubleHasACourseWhileItLastsAndAfter(final GameTestHelper helper) {
		final java.util.List<OuterTrouble> was = OuterTrouble.all();
		final Vec3 at = new Vec3(3000.0, 200.0, -1000.0);
		final OuterTrouble one = new OuterTrouble(OuterTrouble.SLOTS - 1, 41, OuterTrouble.What.WRECK, 3, at, OuterTrouble.WAITS);
		OuterTrouble.set(java.util.List.of(one));
		check(helper, OuterTrouble.is(one.course()) && OuterTrouble.of(one.course()) == one && OuterTrouble.in(com.jaymospowers.power.zfighter.galaxy.Galaxy.OURS).contains(one), "it should be there");
		check(helper, at.equals(com.jaymospowers.power.zfighter.pod.SpacePlaces.centre(one.course())) && com.jaymospowers.power.zfighter.pod.SpacePlaces.only(one.course()), "a ship should find it");
		OuterTrouble.set(java.util.List.of());
		check(helper, OuterTrouble.of(one.course()) == null && at.equals(com.jaymospowers.power.zfighter.pod.SpacePlaces.centre(one.course())), "once it's over, a ship bound there still comes to where it was");
		OuterTrouble.set(was);
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void theTenCreaturesLive(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new net.minecraft.core.BlockPos(x, 0, z), net.minecraft.world.level.block.Blocks.STONE);
			}
		}
		final java.util.List<OuterBeast> all = new java.util.ArrayList<>();
		for (final OuterBeast.Kind kind : OuterBeast.Kind.values()) {
			final OuterBeast beast = kind.type().create(helper.getLevel(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
			final Vec3 at = helper.absoluteVec(new Vec3(4.0, 1.0, 4.0));
			beast.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
			beast.setPersistenceRequired();
			beast.setPermanentlyInvulnerable(true);
			helper.getLevel().addFreshEntity(beast);
			check(helper, beast.kind() == kind && Math.abs(beast.getMaxHealth() - kind.health) < 0.01, "%s is %s with %s health", kind, beast.kind(), beast.getMaxHealth());
			check(helper, OuterLife.EGGS.containsKey(kind), "%s has no egg", kind);
			final var loot = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE, com.jaymospowers.JaymosPowers.id("entities/" + kind.key));
			check(helper, helper.getLevel().getServer().reloadableRegistries().getLootTable(loot) != net.minecraft.world.level.storage.loot.LootTable.EMPTY, "%s leaves nothing", kind);
			all.add(beast);
		}
		for (final OuterKind kind : OuterKind.values()) {
			check(helper, !OuterLife.on(kind).isEmpty(), "nothing lives on %s worlds", kind);
		}
		helper.runAfterDelay(60, () -> {
			for (final OuterBeast beast : all) {
				check(helper, beast.isAlive() && Double.isFinite(beast.getY()), "%s didn't last", beast.kind());
				beast.discard();
			}
			helper.succeed();
		});
	}

	@GameTest
	public void ommerTakesWhatItWantsAndRemembers(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		final float health = player.getMaxHealth();
		int brought = 0;
		for (int which = OuterMinds.wanted(player); which >= 0; which = OuterMinds.wanted(player)) {
			OuterMinds.given(player, which);
			check(helper, OuterMinds.seen(player) == brought, "it can't be given what they haven't got");
			player.getInventory().add(new net.minecraft.world.item.ItemStack(OuterMinds.item(which)));
			OuterMinds.given(player, which);
			brought++;
			check(helper, OuterMinds.seen(player) == brought, "it should have seen %s, not %s", brought, OuterMinds.seen(player));
			check(helper, player.getInventory().contains(stack -> stack.is(OuterMinds.CUTTING)) == brought >= 3, "the cutting comes with the third, not at %s", brought);
		}
		check(helper, brought == 8 && player.getMaxHealth() > health + 3.9F, "all eight leave two hearts: %s, %s to %s", brought, health, player.getMaxHealth());
		player.setHealth(3.0F);
		OuterMinds.whole(player);
		check(helper, player.getHealth() == player.getMaxHealth(), "a rest should make them whole, not %s", player.getHealth());
		OuterMinds.hurts(player, 100);
		check(helper, !OuterMinds.cross(player) && OuterMinds.sore(player) == 100, "sore isn't cross: %s", OuterMinds.sore(player));
		OuterMinds.hurts(player, 60);
		check(helper, OuterMinds.cross(player), "that should be more than it'll have");
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	@GameTest
	public void theLawFadesAndRescuesEarnLeave(final GameTestHelper helper) {
		final net.minecraft.server.level.ServerPlayer player = com.jaymospowers.fight.MonsterBlowTests.real(helper);
		check(helper, OuterLaw.done(player, null, OuterLaw.Crime.MURDER) == 0 && !OuterLaw.owes(player), "with nobody by, nothing comes of it");
		OuterLaw.told(player, OuterLaw.Crime.ASSAULT);
		check(helper, OuterLaw.owes(player) && !OuterLaw.wants(player), "one blow is known, and no warrant");
		OuterLaw.told(player, OuterLaw.Crime.MURDER);
		check(helper, OuterLaw.wants(player) && com.jaymospowers.power.zfighter.ZFighterPatrol.wanted(player), "a killing on top of it is a warrant");
		final OuterLaw.Name hot = OuterLaw.name(player);
		check(helper, Math.abs(hot.fade(hot.at() + OuterLaw.FADES * 2).heat() - hot.heat() + 2.0) < 1.0E-6 && hot.fade(hot.at() + OuterLaw.FADES * 20).fine() == 0.0, "it should fade, and the fine with it");
		com.jaymospowers.power.zfighter.PatrolLaw.drops(player);
		player.removeAttached(OuterLaw.NAME);
		player.setAttached(OuterTroubles.RESCUES, 1);
		OuterLaw.told(player, OuterLaw.Crime.MURDER);
		check(helper, !OuterLaw.wants(player) && OuterLaw.name(player).heat() < 1.5 && OuterLaw.name(player).spent() == 1, "a rescue buys leave: %s", OuterLaw.name(player));
		OuterLaw.told(player, OuterLaw.Crime.MURDER);
		check(helper, OuterLaw.wants(player), "but only once");
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}
}
