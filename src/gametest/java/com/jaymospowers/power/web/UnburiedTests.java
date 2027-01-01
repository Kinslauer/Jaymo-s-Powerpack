package com.jaymospowers.power.web;

import com.jaymospowers.power.web.reef.ReefLand;
import com.jaymospowers.power.web.reef.ReefShape;
import com.jaymospowers.power.web.reef.UnburiedShape;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The headless giant over the Reef: its body in the land, the dreams on it, its thread, and what cutting that does to the King. */
public final class UnburiedTests {
	private static final long[] SEEDS = {1L, 7919L, -40405L, 123456789L};

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer visitor(final ServerLevel level) {
		final CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "dreamvisitor"), false);
		final ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		final Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.SURVIVAL);
		player.getAbilities().invulnerable = true;
		return player;
	}

	/** Wherever the seed puts it, it's in the air clear of the ground, and each sleeper's place has a floor to stand on and room over it. */
	@GameTest
	public void itHangsOverTheReefWithRoomOnIt(final GameTestHelper helper) {
		for (final long seed : SEEDS) {
			final ReefShape shape = new ReefShape(seed);
			final int[] hips = shape.unburied();
			check(helper, Math.hypot(hips[0], hips[2]) > 700.0, "seed %s: it should be far out past the throne", seed);
			final List<BlockPos> seats = new ArrayList<>();
			for (int i = 0; i < UnburiedShape.SEATS; i++) {
				final int[] at = shape.sleeper(i);
				for (int dx = -2; dx <= 2; dx++) {
					for (int dz = -2; dz <= 2; dz++) {
						if (Math.abs(dx) + Math.abs(dz) == 4) {
							continue;
						}
						final byte[] column = column(shape, at[0] + dx, at[2] + dz);
						check(helper, column[at[1] - 1 - ReefShape.BOTTOM] != ReefShape.AIR, "seed %s: no floor at place %s, %s %s", seed, i, dx, dz);
						for (int up = 0; up < 4; up++) {
							check(helper, column[at[1] + up - ReefShape.BOTTOM] == ReefShape.AIR, "seed %s: no room at place %s, %s %s, %s up", seed, i, dx, dz, up);
						}
					}
				}
				final BlockPos here = new BlockPos(at[0], at[1], at[2]);
				check(helper, seats.stream().allMatch(other -> other.distSqr(here) > 49.0), "seed %s: place %s is on top of another", seed, i);
				seats.add(here);
			}
			final int[] neck = shape.neck();
			final byte[] column = column(shape, neck[0], neck[2]);
			int down = 0;
			while (column[neck[1] - down - ReefShape.BOTTOM] == ReefShape.AIR) {
				down++;
			}
			check(helper, down > 60 && down < 250, "seed %s: the thread should run down clear to the ground, not %s", seed, down);
		}
		helper.succeed();
	}

	private static byte[] column(final ReefShape shape, final int x, final int z) {
		return ReefLand.column(shape, x, z);
	}

	/** Each of the four days can be walked into, has people in it and one thing wrong, lets go of whoever finds that, and holds whoever doesn't. */
	@GameTest(maxTicks = 300)
	public void everyDayHasOneThingWrong(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		BestDay.where = Level.NETHER;
		final ServerLevel days = server.getLevel(Level.NETHER);
		check(helper, days != null, "there should be a world for them");
		final ServerPlayer player = visitor(helper.getLevel());
		final Vec3 from = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
		player.teleportTo(from.x, from.y, from.z);
		for (int i = 0; i < BestDay.Kind.values().length; i++) {
			final BestDay.Kind kind = BestDay.Kind.values()[i];
			final int place = 40 + i;
			for (int turn = 0; turn < 6; turn++) {
				check(helper, BestDay.enter(player, place, new Unburied.Sleeper(kind.name().toLowerCase(java.util.Locale.ROOT), Optional.empty(), "", new CompoundTag(), false)), "%s: you should get in", kind);
				check(helper, player.level() == days, "%s: and be there", kind);
				final BestDay.Room room = BestDay.room(player.position());
				check(helper, room != null && room.place == place && room.wrong != null, "%s: in a room with something wrong in it", kind);
				check(helper, room.people.size() >= 3, "%s: with people in it, not %s", kind, room.people.size());
				check(helper, !days.getBlockState(room.wrong).isAir(), "%s: something that's there", kind);
				check(helper, days.noCollision(player), "%s: and nothing where you stand", kind);
				check(helper, room.wrong.getY() <= room.middle.getY() + 3, "%s: in reach", kind);
				BestDay.out(player);
				check(helper, player.level() == helper.getLevel() && player.position().distanceTo(from) < 0.1, "%s: out again where you were", kind);
			}
		}
		check(helper, !player.hasEffect(MobEffects.SLOWNESS), "a short stay should leave you clear-headed");
		check(helper, BestDay.heavy(BestDay.DROWSY) == 0 && BestDay.heavy(BestDay.DROWSY + 600) > 200 && BestDay.heavy(BestDay.LONGEST) > BestDay.heavy(BestDay.DROWSY + 600), "a long one shouldn't");
		BestDay.enter(player, 40, new Unburied.Sleeper("feast", Optional.empty(), "", new CompoundTag(), false));
		final BestDay.Room room = BestDay.room(player.position());
		AttackBlockCallback.EVENT.invoker().interact(player, days, InteractionHand.MAIN_HAND, room.wrong, Direction.UP);
		check(helper, room.waking > 0, "striking what's wrong should end it");
		helper.runAfterDelay(80, () -> {
			check(helper, player.level() == helper.getLevel(), "and you wake, by yourself");
			server.getPlayerList().remove(player);
			helper.succeed();
		});
	}

	/** With everybody awake the thread hangs; only a Star Piece cuts it; and after that the King is dead where he falls and whoever beat him has his place. */
	@GameTest(maxTicks = 2400)
	public void itsThreadIsAllThatStandsHimUp(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		BestDay.where = Level.NETHER;
		ReefWorld.where = Level.END;
		final ServerLevel reef = ReefWorld.of(server);
		check(helper, reef != null, "there should be a Reef");
		Unburied.reset(server);
		server.overworld().setAttached(Unburied.SLEEPERS, Unburied.chosen(server, reef.getRandom()));
		final int many = Unburied.sleepers(server).size();
		check(helper, many >= Unburied.FEWEST && many <= Unburied.MOST, "six to ten of them, not %s", many);
		final BlockPos neck = ReefLand.neck(reef);
		reef.getChunk(neck.getX() >> 4, neck.getZ() >> 4);
		// (the End has no giant over it: a floor stands in for its back)
		final BlockPos under = ReefLand.sleeper(reef, 0).below();
		BlockPos.betweenClosed(under.offset(-3, 0, -3), under.offset(3, 0, 3)).forEach(pos -> reef.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
		final ServerPlayer player = visitor(helper.getLevel());
		final Vec3 beside = Unburied.beside(reef, 0);
		player.teleportTo(reef, beside.x, beside.y, beside.z, java.util.Set.of(), 0.0F, 0.0F, true);
		helper.startSequence().thenIdle(60).thenExecute(() -> {
			// (the Reef's own tick does this there)
			Unburied.tick(reef, 20);
			final BlockPos foot = ReefLand.sleeper(reef, 0);
			check(helper, reef.getBlockState(foot).is(Unburied.COCOON) && reef.getBlockState(foot.above()).is(Unburied.COCOON), "the first should be in a cocoon");
			check(helper, !reef.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(foot).inflate(0.5), one -> one.entityTags().contains(Unburied.TAG)).isEmpty(), "with somebody in it");
			check(helper, player.onGround() || !reef.noCollision(player.getBoundingBox().move(0.0, -0.2, 0.0)), "and a floor beside it");
			UseBlockCallback.EVENT.invoker().interact(player, reef, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(foot), Direction.UP, foot, false));
			check(helper, player.level() == reef || player.level().dimension() == BestDay.where, "a hand on it and you drift off beside them, or you're there");
			// (its land is made without the server waiting for it, and then you're in)
		}).thenWaitUntil(() -> check(helper, player.level().dimension() == BestDay.where, "a hand on it and you're in their dream")).thenExecute(() -> {
			BestDay.right(player.level(), BestDay.room(player.position()));
		}).thenIdle(70).thenExecute(() -> {
			check(helper, player.level() == reef && Unburied.asleep(server) == many - 1, "one of them is awake, and so are you");
			check(helper, !reef.getBlockState(ReefLand.sleeper(reef, 0)).is(Unburied.COCOON), "with no cocoon left");
			check(helper, !Unburied.cuts(reef, neck), "nothing to cut while the rest sleep");
			for (int i = 1; i < many; i++) {
				Unburied.wakes(server, i);
			}
			reef.getChunk(neck.getX() >> 4, neck.getZ() >> 4);
			Unburied.hang(reef);
			check(helper, reef.getBlockState(neck).is(Unburied.THREAD) && reef.getBlockState(neck.below(50)).is(Unburied.THREAD), "then the thread hangs from its neck");
			final BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(neck.below(20)), Direction.NORTH, neck.below(20), false);
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			UseBlockCallback.EVENT.invoker().interact(player, reef, InteractionHand.MAIN_HAND, hit);
			check(helper, !Unburied.cut(server), "a bare hand does nothing to it");
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PodFuel.STAR_PIECE, 2));
			UseBlockCallback.EVENT.invoker().interact(player, reef, InteractionHand.MAIN_HAND, hit);
			check(helper, Unburied.cut(server) && player.getMainHandItem().getCount() == 1, "a Star Piece cuts it, and is spent");
			for (int i = 0; i < 150; i++) {
				Unburied.tick(reef, 1);
			}
		}).thenIdle(70).thenExecute(() -> {
			check(helper, !reef.getBlockState(neck).is(Unburied.THREAD) && !reef.getBlockState(neck.below(50)).is(Unburied.THREAD), "and it's gone");
			final ServerLevel level = helper.getLevel();
			final Mob king = ReefKing.body(level, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3))), 0.0F);
			check(helper, king != null && level.addFreshEntity(king), "he should have a body");
			ReefKing.dress(level, king);
			king.setLastHurtByPlayer(player, 100);
			check(helper, Unburied.beater(level, king) == player, "whoever hurt him last beat him");
			Unburied.dies(level, king, player);
			check(helper, king.isRemoved() && BlackShell.finished(server) && ReefCrown.has(player), "he's dead where he fell, and they have his place");
			server.overworld().removeAttached(BlackShell.FINISHED);
			Unburied.reset(server);
			server.getPlayerList().remove(player);
		}).thenSucceed();
	}
}
