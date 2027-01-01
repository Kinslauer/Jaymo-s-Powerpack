package com.jaymospowers.power.web;

import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.web.reef.PaleLand;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.InputStreamReader;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.phys.Vec3;

/** Waking inside the black: who does, the pale land, the chains and the ride back to your body with all that was on it, and dying in there. */
public final class InsideBlackTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer visitor(final GameTestHelper helper, final String name) {
		final ServerLevel level = helper.getLevel();
		final CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
		final ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		final Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		player.teleportTo(at.x, at.y, at.z);
		loaded(player);
		return player;
	}

	/** What a real player's own game says once it has caught up with the world they're in: nothing can hurt them before that. */
	private static void loaded(final ServerPlayer player) {
		try {
			final var mark = net.minecraft.server.network.ServerGamePacketListenerImpl.class.getDeclaredMethod("markClientLoaded");
			mark.setAccessible(true);
			mark.invoke(player.connection);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		player.hasChangedDimension();
	}

	/** Our own Overworld's land, with everything in it pale: made with the real generator, out of the dimension's own file. */
	@GameTest(maxTicks = 200)
	public void theLandIsOursAndPale(final GameTestHelper helper) throws Exception {
		final ServerLevel level = helper.getLevel().getServer().overworld();
		final PaleLand land;
		try (InputStreamReader in = new InputStreamReader(InsideBlack.class.getResourceAsStream("/data/jaymospowers/dimension/inside_black.json"))) {
			land = (PaleLand) net.minecraft.world.level.chunk.ChunkGenerator.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, level.registryAccess()), GsonHelper.parse(in).get("generator")).getOrThrow();
		}
		final var field = ChunkMap.class.getDeclaredField("worldGenContext");
		field.setAccessible(true);
		final ChunkMap map = level.getChunkSource().chunkMap;
		final WorldGenContext was = (WorldGenContext) field.get(map);
		final int cx = 3000, cz = -2000;
		final LevelChunk chunk;
		field.set(map, new WorldGenContext(level, land, was.structureManager(), was.lightEngine(), was.mainThreadExecutor(), was.unsavedListener()));
		try {
			chunk = level.getChunk(cx, cz);
		} finally {
			field.set(map, was);
		}
		final Set<Block> found = new HashSet<>();
		for (final LevelChunkSection section : chunk.getSections()) {
			for (int i = 0; i < 4096; i++) {
				found.add(section.getBlockState(i & 15, i >> 8, i >> 4 & 15).getBlock());
			}
		}
		final Set<Block> pale = Set.of(Blocks.AIR, Blocks.CAVE_AIR, Blocks.BEDROCK, Blocks.CALCITE, Blocks.DIORITE, Blocks.PALE_MOSS_BLOCK, Blocks.SNOW_BLOCK, Blocks.PALE_OAK_LOG, Blocks.PALE_OAK_LEAVES,
			Blocks.PALE_MOSS_CARPET, Blocks.PALE_HANGING_MOSS);
		check(helper, pale.containsAll(found), "nothing in there should have a colour: %s", found);
		check(helper, found.contains(Blocks.CALCITE), "and there should be land: %s", found);
		// (the same hills as the Overworld's own generator has from that seed)
		final var settings = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.NOISE_SETTINGS).getOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
		final var ours = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(land.getBiomeSource(), settings);
		final RandomState noises = RandomState.create(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), level.getSeed(), settings.value());
		for (int i = 0; i < 16; i += 5) {
			final int want = ours.getBaseHeight(cx * 16 + i, cz * 16 + i, Heightmap.Types.WORLD_SURFACE_WG, level, noises);
			final int got = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, i, i) + 1;
			check(helper, Math.abs(want - got) <= 1, "the hills should be our own: %s there, %s here", got, want);
		}
		helper.succeed();
	}

	/** Only under his sky, only with a deep bond, only once a night; then your body lies there, and in there you break the chains and fly home to it. */
	@GameTest(maxTicks = 1200)
	public void breakTheChainsAndFlyHome(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		InsideBlack.where = Level.END;
		final ServerLevel in = server.getLevel(Level.END), home = helper.getLevel();
		final ServerPlayer player = visitor(helper, "insider");
		player.getInventory().setItem(3, new ItemStack(Items.DIAMOND_SWORD));
		player.getInventory().setItem(20, new ItemStack(Items.BREAD, 12));
		player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
		final Vec3 fell = player.position();
		final DamageSource blow = home.damageSources().generic();
		final Long sky = server.overworld().getAttached(BlackShell.SINCE);
		WebSymbiote.set(player, new WebSymbioteState(true, 80, 0, 0, 0, 0, 70, 0));
		player.removeAttached(WebSymbioteBond.DORMANT);
		server.overworld().removeAttached(BlackShell.SINCE);
		check(helper, !InsideBlack.wakes(player, blow, 1.0F), "not with the sky open");
		server.overworld().setAttached(BlackShell.SINCE, server.overworld().getGameTime());
		WebSymbiote.set(player, WebSymbiote.state(player).withBond(InsideBlack.BOND - 1));
		check(helper, !InsideBlack.wakes(player, blow, 1.0F), "not with so loose a bond");
		WebSymbiote.set(player, WebSymbiote.state(player).withBond(InsideBlack.BOND));
		check(helper, InsideBlack.wakes(player, blow, 1.0F), "but with a deep one");
		final long night = InsideBlack.night(server);
		Downed.letDie(home, player, blow);
		final InsideBlack.Trip trip = InsideBlack.TRIPS.get(player.getUUID());
		check(helper, player.isAlive() && trip != null && player.hasAttached(InsideBlack.AWAY), "their wounds finishing them should send them in");
		check(helper, player.getInventory().isEmpty(), "with nothing on them");
		check(helper, WebSymbiote.isBonded(player), "but what they wear of the black");
		trip.sent = true;
		if (sky == null) {
			server.overworld().removeAttached(BlackShell.SINCE);
		} else {
			server.overworld().setAttached(BlackShell.SINCE, sky);
		}
		helper.startSequence().thenWaitUntil(() -> {
			check(helper, trip.body != null && !trip.body.isRemoved(), "their body should lie where it fell");
			check(helper, player.level() == in && trip.woke != null, "and they should wake in there");
		}).thenExecute(() -> {
			check(helper, trip.hosts.size() >= InsideBlack.FEWEST && trip.hosts.size() <= InsideBlack.MOST, "with two to four others, not %s", trip.hosts.size());
			check(helper, player.getHealth() == player.getMaxHealth(), "whole");
			final LivingEntity body = trip.body;
			check(helper, body.position().distanceTo(fell) < 0.1 && !body.hurtServer(home, home.damageSources().generic(), 50.0F), "and nobody can hurt their body");
		}).thenWaitUntil(() -> check(helper, trip.drake != null, "a drake should be chained down somewhere")).thenExecute(() -> {
			final double far = Math.hypot(trip.drake.getX() - trip.woke.x, trip.drake.getZ() - trip.woke.z);
			check(helper, far > 60.0 && far < 120.0, "sixty to a hundred and twenty blocks off, not %s", far);
			check(helper, trip.guards.size() == InsideBlack.GUARDS, "with its guards");
			trip.guards.forEach(guard -> guard.hurtServer(in, in.damageSources().genericKill(), 1000.0F));
			player.teleportTo(trip.spot.getX() + 0.5, trip.spot.getY(), trip.spot.getZ() - 3.5);
			UseEntityCallback.EVENT.invoker().interact(player, in, InteractionHand.MAIN_HAND, trip.drake, null);
			check(helper, !player.isPassenger(), "chained, it can't take anybody");
			final BlockPos link = trip.spot.relative(InsideBlack.way(0), 3).above();
			check(helper, in.getBlockState(link).is(Blocks.IRON_CHAIN), "there should be a chain there");
			final int before = trip.struck[0];
			trip.blow = 0;
			AttackBlockCallback.EVENT.invoker().interact(player, in, InteractionHand.MAIN_HAND, link, Direction.UP);
			check(helper, trip.struck[0] == before + 1, "a blow should tell on it");
		}).thenWaitUntil(() -> check(helper, trip.left() < InsideBlack.CHAINS, "those who woke with them should be at the chains too")).thenExecute(() -> {
			check(helper, InsideBlack.frees(player) && trip.left() == 0 && trip.drake.state() == PaleDrake.WAITS, "with the last of them gone it's loose");
			UseEntityCallback.EVENT.invoker().interact(player, in, InteractionHand.MAIN_HAND, trip.drake, null);
			check(helper, player.getVehicle() == trip.drake, "and they can climb on");
		}).thenWaitUntil(() -> check(helper, player.level() == home && !player.hasAttached(InsideBlack.AWAY), "it should bring them home, not leave them at %s (%s), bound for %s", player.position(), trip.drake.state(), trip.woke)).thenExecute(() -> {
			check(helper, player.isAlive() && player.position().distanceTo(fell) < 1.0 && player.getHealth() <= 8.0F, "alive in their own body, just, not %s at %s", player.getHealth(), player.position());
			check(helper, player.getInventory().getItem(3).is(Items.DIAMOND_SWORD) && player.getInventory().getItem(20).getCount() == 12
				&& player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE), "with everything where it was");
			check(helper, trip.body.isRemoved() && trip.drake.isRemoved() && trip.hosts.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved), "and nothing left behind");
			server.overworld().setAttached(BlackShell.SINCE, server.overworld().getGameTime());
			final boolean again = InsideBlack.wakes(player, blow, 1.0F);
			// (the sky put back before anything can fail: every test after this one has it overhead)
			if (sky == null) {
				server.overworld().removeAttached(BlackShell.SINCE);
			} else {
				server.overworld().setAttached(BlackShell.SINCE, sky);
			}
			// (noon may have come while they were in there, and with it another night's turn)
			check(helper, again == (InsideBlack.night(server) != night), "once in a night, and again the next: %s", again);
			server.getPlayerList().remove(player);
		}).thenSucceed();
	}

	/** Dying in there, they die where their body lies, with all their things; and a player who left the game in there is back in it alive. */
	@GameTest(maxTicks = 900)
	public void dyingInThereIsDying(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		InsideBlack.where = Level.END;
		final ServerLevel in = server.getLevel(Level.END), home = helper.getLevel();
		final ServerPlayer player = visitor(helper, "insidetoo");
		player.getInventory().setItem(5, new ItemStack(Items.EMERALD, 9));
		InsideBlack.falls(player, true);
		helper.startSequence().thenWaitUntil(() -> check(helper, player.level() == in, "they should be in there")).thenExecute(() -> {
			// (as it is when they've left the game and come back)
			InsideBlack.TRIPS.remove(player.getUUID());
		}).thenWaitUntil(() -> check(helper, player.level() == home && player.isAlive() && player.getInventory().getItem(5).getCount() == 9, "back in the game, back in their body with their things")).thenExecute(() -> {
			InsideBlack.falls(player, true);
		}).thenWaitUntil(() -> check(helper, player.level() == in, "in there again")).thenIdle(70).thenExecute(() -> {
			loaded(player);
			player.hurtServer(in, in.damageSources().generic(), 10_000.0F);
			check(helper, player.isAlive(), "not there");
		}).thenWaitUntil(() -> check(helper, player.level() == home, "but back in their body")).thenExecute(() -> {
			check(helper, player.isAlive() && InsideBlack.DYING.containsKey(player.getUUID()), "on the brink, till their own game has caught up");
			check(helper, player.getInventory().getItem(5).getCount() == 9, "with their things on them");
			loaded(player);
		}).thenIdle(5).thenExecute(() -> {
			check(helper, !player.hasAttached(InsideBlack.AWAY) && InsideBlack.TRIPS.get(player.getUUID()) == null, "for good");
			check(helper, player.isDeadOrDying() || com.jaymospowers.core.wounds.Mortality.waking(player), "dead, or left for dead as anybody is, with %s health", player.getHealth());
			server.getPlayerList().remove(player);
		}).thenSucceed();
	}
}
