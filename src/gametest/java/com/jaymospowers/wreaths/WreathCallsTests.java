package com.jaymospowers.wreaths;

import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.wreaths.WreathDeeds.Deed;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * How a wreath finds somebody ({@link WreathCalls}): its deeds draw it and no villain's comes, it's taken out of the air or walked away from,
 * it's handed over whole, and it leaves whoever stays away. A batch of its own by day, a wreath to each test, so none sees another's.
 */
public final class WreathCallsTests {
	private static final String DAY = "jaymospowers-test:wreath_calls";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Somebody really here (in the server's list, as the wreaths look for them), on a floor of stone. */
	private static ServerPlayer visitor(final GameTestHelper helper, final Vec3 at) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final ServerLevel level = helper.getLevel();
		final UUID id = UUID.randomUUID();
		final CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "called" + id.toString().substring(0, 6)), false);
		final ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		final Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		final Vec3 to = helper.absoluteVec(at);
		player.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
		return player;
	}

	private static void leave(final ServerPlayer player) {
		player.level().getServer().getPlayerList().remove(player);
	}

	private static List<CallingWreath> near(final GameTestHelper helper, final SigilWreath wreath) {
		return helper.getLevel().getEntitiesOfClass(CallingWreath.class, new AABB(helper.absolutePos(new BlockPos(4, 0, 4))).inflate(20.0, 60.0, 20.0),
			it -> it.wreath() == wreath);
	}

	/** {@code player} has as much of {@code wreath}'s in them as it asks. */
	private static void ready(final ServerPlayer player, final SigilWreath wreath) {
		player.setAttached(WreathDeeds.COUNT, Map.of(wreath.id, WreathDeeds.ENOUGH));
	}

	@GameTest(environment = DAY)
	public void deedsDrawTheirOwnAndNoVillains(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 4.0));
		try {
			for (final Deed deed : Deed.values()) {
				check(helper, WreathCalls.CALLERS.containsAll(deed.wreaths), "%s counts for a wreath that calls nobody", deed);
			}
			for (final SigilWreath wreath : List.of(SigilWreath.WRATH, SigilWreath.DREAD, SigilWreath.AVARICE, SigilWreath.ECLIPSE)) {
				ready(player, wreath);
				check(helper, WreathCalls.calls(player) == null, "%s shouldn't call anybody", wreath);
			}
			player.removeAttached(WreathDeeds.COUNT);
			for (int i = 0; i < 20; i++) {
				WreathDeeds.did(player, Deed.TAMED);
			}
			check(helper, WreathDeeds.count(player, SigilWreath.DEVOTION) == WreathDeeds.A_DAY, "one deed over and over adds %s in a day, not %s",
				WreathDeeds.A_DAY, WreathDeeds.count(player, SigilWreath.DEVOTION));
			WreathDeeds.did(player, Deed.CURED);
			check(helper, WreathDeeds.count(player, SigilWreath.HOPE) == 40 && WreathDeeds.count(player, SigilWreath.DAWN) == 40, "a cure is Hope's and Dawn's");
			check(helper, WreathCalls.calls(player) == null, "that's not enough to be called by");
			ready(player, SigilWreath.DAWN);
			check(helper, WreathCalls.calls(player) == null, "Dawn shouldn't call somebody who couldn't wear it");
			ready(player, SigilWreath.DEVOTION);
			player.setGameMode(GameType.CREATIVE);
			check(helper, WreathCalls.calls(player) == null, "nor any call somebody in creative");
		} finally {
			leave(player);
		}
		helper.succeed();
	}

	/** What the game itself says somebody did counts: its own triggers, and its own counts. */
	@GameTest(environment = DAY)
	public void theGamesOwnEventsCount(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 4.0));
		try {
			CriteriaTriggers.SUMMONED_ENTITY.trigger(player, helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(2, 1, 2)));
			check(helper, WreathDeeds.count(player, SigilWreath.RESOLVE) == Deed.GOLEM.worth, "an iron golem built should count, not %s", WreathDeeds.count(player, SigilWreath.RESOLVE));
			CriteriaTriggers.CURED_ZOMBIE_VILLAGER.trigger(player, helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE_VILLAGER, new BlockPos(6, 1, 2)),
				helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(6, 1, 6)));
			check(helper, WreathDeeds.count(player, SigilWreath.HOPE) == Deed.CURED.worth, "somebody cured should count, not %s", WreathDeeds.count(player, SigilWreath.HOPE));
			final Bee one = helper.spawnWithNoFreeWill(EntityTypes.BEE, new BlockPos(2, 2, 6)), two = helper.spawnWithNoFreeWill(EntityTypes.BEE, new BlockPos(3, 2, 6));
			CriteriaTriggers.BRED_ANIMALS.trigger(player, one, two, null);
			check(helper, WreathDeeds.count(player, SigilWreath.MERCY) == Deed.BEES.worth, "bees bred should count, not %s", WreathDeeds.count(player, SigilWreath.MERCY));
			WreathDeeds.read(player);
			final int before = WreathDeeds.count(player, SigilWreath.HOPE);
			player.awardStat(Stats.FISH_CAUGHT, 3);
			WreathDeeds.read(player);
			WreathDeeds.read(player);
			check(helper, WreathDeeds.count(player, SigilWreath.HOPE) == before + 3 * Deed.FISHED.worth, "three fish should count once each, not %s", WreathDeeds.count(player, SigilWreath.HOPE) - before);
		} finally {
			leave(player);
		}
		helper.succeed();
	}

	/** Somebody ready for it, sound asleep, dreams of it; and once only. */
	@GameTest(environment = DAY)
	public void itComesInTheirSleep(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 4.0));
		ready(player, SigilWreath.RESOLVE);
		helper.runAfterDelay(3, () -> {
			try {
				check(helper, !player.hasAttached(WreathCalls.DREAMT), "nobody dreams awake");
				player.setSleepingPos(player.blockPosition());
				final Field slept = Player.class.getDeclaredField("sleepCounter");
				slept.setAccessible(true);
				slept.setInt(player, 100);
				// (looked at in this same tick, before anything can wake them)
				WreathCalls.tick(helper.getLevel().getServer());
				check(helper, SigilWreath.RESOLVE.id.equals(player.getAttached(WreathCalls.DREAMT)), "they should have dreamt of Resolve, not %s (asleep %s, long enough %s, it calls %s)",
					player.getAttached(WreathCalls.DREAMT), player.isSleeping(), player.isSleepingLongEnough(), WreathCalls.calls(player));
				check(helper, WreathCalls.calls(player) == null, "and not be called twice");
			} catch (final ReflectiveOperationException e) {
				throw helper.assertionException(e.toString());
			}
		});
		helper.runAfterDelay(5, () -> {
			leave(player);
			helper.succeed();
		});
	}

	@GameTest(environment = DAY, skyAccess = true, maxTicks = 700)
	public void dreamtOfItComesAndIsTaken(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 2.0));
		ready(player, SigilWreath.HOPE);
		check(helper, WreathCalls.calls(player) == SigilWreath.HOPE, "Hope should call them");
		player.setAttached(WreathCalls.DREAMT, SigilWreath.HOPE.id);
		// while it's on its way no star holds it
		final Map<String, UUID> was = server.overworld().getAttached(SigilWreaths.OUT);
		for (final SigilWreath other : SigilWreath.values()) {
			SigilWreaths.remember(server, other, other == SigilWreath.HOPE ? null : UUID.randomUUID());
		}
		boolean held = false;
		for (int i = 0; i < 100; i++) {
			held |= SigilWreaths.fromStar(level, helper.absolutePos(new BlockPos(4, 2, 4)), level.getRandom());
		}
		if (was == null) {
			server.overworld().removeAttached(SigilWreaths.OUT);
		} else {
			server.overworld().setAttached(SigilWreaths.OUT, was);
		}
		check(helper, !held, "a star held the one on its way");
		helper.succeedWhen(() -> {
			final List<CallingWreath> come = near(helper, SigilWreath.HOPE);
			check(helper, !come.isEmpty() && come.get(0).waiting(), "it hangs before them");
			check(helper, SigilWreaths.available(server, SigilWreath.HOPE), "it isn't out in the world till it's taken");
			final CallingWreath it = come.get(0);
			check(helper, it.distanceTo(player) < 4.0F, "%s blocks off is out of reach", it.distanceTo(player));
			final ServerPlayer other = visitor(helper, new Vec3(6.0, 1.0, 4.0));
			final boolean theirs = it.interact(other, InteractionHand.MAIN_HAND, Vec3.ZERO) == InteractionResult.SUCCESS;
			leave(other);
			check(helper, !theirs && !it.isRemoved(), "nobody else can take it");
			check(helper, it.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO) == InteractionResult.SUCCESS && it.isRemoved(), "they can");
			final ItemStack stack = player.getMainHandItem();
			check(helper, stack.is(SigilWreaths.item(SigilWreath.HOPE)) && SigilWreaths.idOf(stack).equals(SigilWreaths.one(server, SigilWreath.HOPE)), "and have the one there is");
			check(helper, !player.hasAttached(WreathCalls.DREAMT) && WreathDeeds.count(player, SigilWreath.HOPE) == 0, "and its call is done");
			leave(player);
			SigilWreaths.remember(server, SigilWreath.HOPE, null);
		});
	}

	@GameTest(environment = DAY, skyAccess = true, maxTicks = 700)
	public void walkedAwayFromItGoes(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 2.0));
		ready(player, SigilWreath.MERCY);
		player.setAttached(WreathCalls.DREAMT, SigilWreath.MERCY.id);
		final boolean[] walked = {false};
		helper.succeedWhen(() -> {
			if (!walked[0]) {
				final List<CallingWreath> come = near(helper, SigilWreath.MERCY);
				check(helper, !come.isEmpty() && come.get(0).waiting(), "it hangs before them");
				player.snapTo(player.getX(), player.getY() + CallingWreath.LEFT + 3.0, player.getZ(), 0.0F, 0.0F);
				player.setNoGravity(true);
				walked[0] = true;
			}
			check(helper, near(helper, SigilWreath.MERCY).isEmpty(), "it should go");
			check(helper, !player.hasAttached(WreathCalls.DREAMT) && WreathDeeds.count(player, SigilWreath.MERCY) == 0, "and start afresh with them");
			check(helper, SigilWreaths.available(helper.getLevel().getServer(), SigilWreath.MERCY), "and be nobody's");
			leave(player);
		});
	}

	@GameTest(environment = DAY)
	public void handedOverItMoves(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer giver = visitor(helper, new Vec3(3.0, 1.0, 4.0)), taker = visitor(helper, new Vec3(5.0, 1.0, 4.0));
		try {
			final ItemStack wreath = SigilWreaths.bring(server, SigilWreath.RESOLVE);
			final UUID id = SigilWreaths.idOf(wreath);
			giver.setItemInHand(InteractionHand.MAIN_HAND, wreath);
			for (int i = 0; i < 36; i++) {
				taker.getInventory().setItem(i, new ItemStack(Items.STICK, 64));
			}
			check(helper, !WreathCalls.handOver(giver, taker) && giver.getMainHandItem().is(SigilWreaths.item(SigilWreath.RESOLVE)), "with no room for it, it stays");
			taker.getInventory().clearContent();
			check(helper, WreathCalls.handOver(giver, taker), "it should go over");
			check(helper, giver.getInventory().isEmpty() && Bonds.bonds(giver).isEmpty(), "the giver should have nothing of it left");
			check(helper, taker.getMainHandItem().is(SigilWreaths.item(SigilWreath.RESOLVE)) && id.equals(SigilWreaths.idOf(taker.getMainHandItem())), "the taker should have the same one");
			check(helper, server.overworld().getAttached(WreathCalls.HOLDERS).get(SigilWreath.RESOLVE.id).who().equals(taker.getUUID()), "and be its holder");
			// the white one won't go to somebody who couldn't wear it
			giver.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SigilWreaths.item(SigilWreath.DAWN)));
			check(helper, !WreathCalls.handOver(giver, taker), "Dawn shouldn't go to one it refuses");
		} finally {
			leave(giver);
			leave(taker);
			SigilWreaths.remember(server, SigilWreath.RESOLVE, null);
		}
		helper.succeed();
	}

	@GameTest(environment = DAY)
	public void itLeavesWhoeverStaysAway(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 4.0));
		try {
			final String id = SigilWreath.DEVOTION.id;
			final ItemStack wreath = SigilWreaths.bring(server, SigilWreath.DEVOTION);
			player.getInventory().setItem(5, wreath);
			WreathCalls.carried(player);
			final WreathCalls.Holder holder = server.overworld().getAttached(WreathCalls.HOLDERS).get(id);
			check(helper, holder != null && holder.who().equals(player.getUUID()) && holder.away() == 0, "whoever carries it holds it");
			WreathCalls.away(server, id, holder, 14 * WreathCalls.DAY - 1, 14);
			check(helper, !SigilWreaths.available(server, SigilWreath.DEVOTION), "a minute short of it, it's theirs yet");
			WreathCalls.away(server, id, holder, 100 * WreathCalls.DAY, 0);
			check(helper, !SigilWreaths.available(server, SigilWreath.DEVOTION), "with the rule at 0 it never leaves");
			WreathCalls.away(server, id, holder, 14 * WreathCalls.DAY, 14);
			check(helper, SigilWreaths.available(server, SigilWreath.DEVOTION) && !server.overworld().getAttached(WreathCalls.HOLDERS).containsKey(id), "after fourteen days it's gone from them");
			WreathCalls.carried(player);
			check(helper, player.getInventory().getItem(5).isEmpty(), "and out of their pack once they're back");
			check(helper, SigilWreaths.available(server, SigilWreath.DEVOTION), "without being taken for the one again");
		} finally {
			leave(player);
			SigilWreaths.remember(server, SigilWreath.DEVOTION, null);
		}
		helper.succeed();
	}
}
