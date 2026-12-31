package com.jaymospowers.power.web;

import com.jaymospowers.power.web.reef.ReefBlocks;
import com.mojang.authlib.GameProfile;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The Reef's spire ({@link ShellSpire}): what it's made of, that it goes and takes nothing with it, what's heard in it, and which night he comes. */
public final class ShellSpireTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void itIsAllOnePiece(final GameTestHelper helper) {
		for (int i = 0; i < 72; i++) {
			final Map<BlockPos, Boolean> shape = ShellSpire.shape(i * Math.PI / 36.0);
			final Set<BlockPos> reached = new HashSet<>(Set.of(BlockPos.ZERO));
			final ArrayDeque<BlockPos> next = new ArrayDeque<>(reached);
			while (!next.isEmpty()) {
				final BlockPos at = next.poll();
				for (final Direction way : Direction.values()) {
					final BlockPos beside = at.relative(way);
					if (shape.containsKey(beside) && reached.add(beside)) {
						next.add(beside);
					}
				}
			}
			check(helper, reached.size() == shape.size(), "nothing of it should hang in the air (turned %s: %s of %s)", i, reached.size(), shape.size());
			check(helper, shape.keySet().stream().anyMatch(pos -> pos.getY() == ShellSpire.HIGH - 1), "it should reach its full height");
			check(helper, shape.entrySet().stream().anyMatch(part -> part.getValue() && (part.getKey().getY() == 1 || part.getKey().getY() == 2)), "with a vein where a hand would go");
		}
		helper.succeed();
	}

	/** (All in one tick, and gone again.) */
	@GameTest
	public void itGoesAndTakesNothingWithIt(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos foot = helper.absolutePos(new BlockPos(3, 2, 3)), inTheWay = foot.above();
		helper.setBlock(new BlockPos(3, 3, 3), Blocks.GOLD_BLOCK);
		final ShellSpire.Spire spire = ShellSpire.raises(level, foot, 0.4);
		try {
			check(helper, spire.stones().size() > 150 && !spire.stones().contains(inTheWay), "it should come up round what's there (%s blocks)", spire.stones().size());
			check(helper, spire.equals(ShellSpire.standing(level)), "and be the one that stands");
			final BlockPos hand = spire.stones().stream().filter(pos -> pos.getY() == foot.getY() + 1).findFirst().orElseThrow();
			check(helper, ShellSpire.at(level, hand) && !ShellSpire.at(level, inTheWay), "a hand on it hears, and a hand on anything else doesn't");
			check(helper, spire.stones().stream().map(level::getBlockState).anyMatch(state -> state.is(ReefBlocks.VEIN) && state.getValue(ReefBlocks.Vein.LIT)), "its tip should be lit");
			level.setBlockAndUpdate(hand, Blocks.OAK_PLANKS.defaultBlockState());
			ShellSpire.sinks(level, spire);
			check(helper, ShellSpire.standing(level) == null, "then it shouldn't stand");
			for (final BlockPos pos : spire.stones()) {
				final BlockState left = level.getBlockState(pos);
				check(helper, pos.equals(hand) ? left.is(Blocks.OAK_PLANKS) : left.isAir(), "only what's its own should go (%s at %s)", left, pos);
			}
			check(helper, level.getBlockState(inTheWay).is(Blocks.GOLD_BLOCK), "and what was there before should be there still");
			level.setBlockAndUpdate(hand, Blocks.AIR.defaultBlockState());
		} finally {
			if (ShellSpire.standing(level) != null) {
				ShellSpire.sinks(level, spire);
			}
		}
		helper.succeed();
	}

	@GameTest
	public void everybodyTakenIsHeard(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
		final ServerLevel level = helper.getLevel();
		final Mob one = helper.spawn(EntityTypes.VILLAGER, new BlockPos(3, 2, 3));
		one.setNoAi(true);
		check(helper, heard(level, one).isEmpty(), "nobody hears somebody who isn't his");
		Taken.take(level, one, Taken.HOME);
		final List<ShellSpire.Mark> now = heard(level, one);
		check(helper, now.size() == 1 && Math.abs(now.getFirst().x() - one.getX()) < 0.1 && Math.abs(now.getFirst().z() - one.getZ()) < 0.1, "once they're taken they're heard, and where they are (%s)", now);
		Taken.free(level, one, null);
		check(helper, heard(level, one).isEmpty(), "and not once they're free");
		one.discard();
		helper.succeed();
	}

	private static List<ShellSpire.Mark> heard(final ServerLevel level, final Mob mob) {
		return ShellSpire.marks(level, mob.position()).stream().filter(mark -> mark.kind() == ShellSpire.TAKEN && mark.id() == mob.getId()).toList();
	}

	@GameTest
	public void onlyItsOwnKindComesWhenCalled(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(level, new GameProfile(id, "ear" + id.toString().substring(0, 8)));
		final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3)));
		player.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		WebSymbiote.set(player, new WebSymbioteState(true, 100, 0, 0, 0, 0, 50, WebSymbioteStrain.BLACK.id()));
		final WebSymbioteBlob black = WebSymbioteBlob.release(level, at.add(2.0, 0.0, 0.0)), red = WebSymbioteBlob.release(level, at.add(-2.0, 0.0, 0.0));
		WebSymbioteStrains.mark(red, WebSymbioteStrain.RED);
		check(helper, ShellSpire.answers(black, player), "a loose black one should come to a wearer of the black");
		check(helper, !ShellSpire.answers(red, player), "and the red, which hates it, shouldn't");
		black.discard();
		red.discard();
		helper.succeed();
	}

	@GameTest
	public void thatNightIsTheNextOneThereIs(final GameTestHelper helper) {
		check(helper, ShellSpire.night(48_000L + 6_000L) == 2L, "heard at noon, he comes that evening");
		check(helper, ShellSpire.night(48_000L + 15_000L) == 2L, "heard after dark, he comes the same night");
		check(helper, ShellSpire.night(48_000L + 23_500L) == 3L, "heard as it's getting light, he comes the next");
		helper.succeed();
	}
}
