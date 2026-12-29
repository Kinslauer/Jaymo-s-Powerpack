package com.jaymoskingdoms;

import com.jaymoskingdoms.WarData.Side;
import com.jaymoskingdoms.WarData.War;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The scout drones of a realm at war: whose border counts, what brings one down whole, and its core thrown back. */
public final class ScoutDroneTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer someone(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "scout" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(new Vec3(4.5, 1.0, 4.5)));
		helper.getLevel().addNewPlayer(player);
		return player;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static Faction realm(final MinecraftServer server, final String name, final BlockPos seat, final List<Long> claims) {
		final Faction f = Faction.create(Factions.nextId(server), FactionType.KINGDOM, name, DyeColor.RED, seat, claims);
		Factions.put(server, f);
		return f;
	}

	private static List<ItemStack> lying(final GameTestHelper helper) {
		final List<ItemStack> found = new ArrayList<>();
		for (final ItemEntity item : helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds())) {
			found.add(item.getItem());
		}
		return found;
	}

	/** (all in one tick, and put back as it was, so no other test sees the war) */
	@GameTest
	public void onlyAStrangerInALandAtWarIsFollowed(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final ServerPlayer player = someone(helper);
		final List<Faction> were = Factions.all(server);
		final WarData.Book book = WarData.book(server);
		try {
			final Faction ours = realm(server, "Scouting East", player.blockPosition(), List.of(ChunkPos.containing(player.blockPosition()).pack()));
			final Faction theirs = realm(server, "Scouting West", player.blockPosition().offset(4000, 0, 0), List.of());
			check(helper, ScoutDrones.strange(level, player) == null, "a land at peace sends nobody");
			final War war = new War(book.nextId(), Side.of(ours.id()), Side.of(theirs.id()), 0L, 0L, true, -1, 0L);
			WarData.update(server, b -> {
				final List<War> wars = new ArrayList<>(b.wars());
				wars.add(war);
				return b.withWars(wars).withNextId(b.nextId() + 1);
			});
			final Faction land = ScoutDrones.strange(level, player);
			check(helper, land != null && land.id() == ours.id(), "a stranger in a land at war should be followed");
			final ScoutDrone drone = ScoutDrones.loose(level, helper.absoluteVec(new Vec3(4.5, 5.0, 4.5)), ours, player.getUUID());
			check(helper, drone != null && ScoutDrones.over(level, drone.realm, player), "it should know they're still over the border");
			final ItemStack core = ScoutDrones.core(ours.id(), ours.name());
			check(helper, !ScoutDrones.warned(player, ours.id()), "nobody has been warned yet");
			final ScoutDrone back = ScoutDrones.throwBack(level, player, core);
			check(helper, back != null && back.leaving(), "thrown, it should fly home");
			check(helper, ScoutDrones.warned(player, ours.id()), "thrown back, its realm should let them be");
			check(helper, !ScoutDrones.warned(player, theirs.id()), "only the realm it came from");
			drone.discard();
			back.discard();
		} finally {
			Factions.level(server).setAttached(Factions.ALL, were);
			WarData.put(server, book);
			player.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void frostBringsItDownWhole(final GameTestHelper helper) {
		floor(helper);
		final Faction from = Faction.create(987654, FactionType.KINGDOM, "Frosted Realm", DyeColor.RED, BlockPos.ZERO, List.of());
		final ScoutDrone drone = ScoutDrones.loose(helper.getLevel(), helper.absoluteVec(new Vec3(4.5, 5.0, 4.5)), from, null);
		check(helper, drone != null, "no drone");
		drone.hurtServer(helper.getLevel(), helper.getLevel().damageSources().freeze(), 1.0F);
		check(helper, drone.down(), "frost should bring it down");
		helper.succeedWhen(() -> {
			check(helper, drone.isRemoved(), "it's still falling");
			final ItemStack core = lying(helper).stream().filter(s -> s.is(ScoutDrones.CORE)).findFirst().orElse(ItemStack.EMPTY);
			check(helper, !core.isEmpty(), "it should leave its core");
			check(helper, ScoutDrones.realm(core) == 987654, "the core should say who sent it, not %s", ScoutDrones.realm(core));
		});
	}

	@GameTest
	public void aBlowLeavesOnlyScrap(final GameTestHelper helper) {
		floor(helper);
		final Faction from = Faction.create(987655, FactionType.KINGDOM, "Broken Realm", DyeColor.RED, BlockPos.ZERO, List.of());
		final ScoutDrone drone = ScoutDrones.loose(helper.getLevel(), helper.absoluteVec(new Vec3(4.5, 3.0, 4.5)), from, null);
		check(helper, drone != null, "no drone");
		drone.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1000.0F);
		check(helper, drone.isDeadOrDying(), "a hard blow should break it");
		helper.succeedWhen(() -> {
			final List<ItemStack> left = lying(helper);
			check(helper, left.stream().anyMatch(s -> s.is(Items.COPPER_INGOT)), "it should leave copper: %s", left);
			check(helper, left.stream().noneMatch(s -> s.is(ScoutDrones.CORE)), "its core should be broken with it");
		});
	}
}
