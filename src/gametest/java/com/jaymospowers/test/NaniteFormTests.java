package com.jaymospowers.test;

import com.jaymospowers.power.nanite.block.NanoBlocks;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.FormSwitch;
import com.jaymospowers.power.nanite.form.LatticeRideRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SlipRules;
import com.jaymospowers.power.nanite.nest.NestBlocks;
import com.jaymospowers.power.nanite.net.NanoPayloads.Action;
import com.jaymospowers.power.nanite.server.NanoServer;
import com.jaymospowers.power.nanite.unbound.Unbound;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Game tests for getting about as nanites: form straight to form, the building platform, riding Lattice, and slipping through any gap. */
public final class NaniteFormTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A player in survival with every nanite power, standing here (they don't tick by themselves). */
	private static ServerPlayer host(final GameTestHelper helper, final BlockPos at) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "form" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
		return player;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static NanoForm form(final ServerPlayer player) {
		return NanoAttachments.get(player).form();
	}

	private static int pad(final GameTestHelper helper, final BlockPos middle) {
		int blocks = 0;
		for (BlockPos p : BlockPos.betweenClosed(middle.offset(-2, 0, -2), middle.offset(2, 0, 2))) {
			blocks += helper.getBlockState(p).is(NanoBlocks.NANITE) ? 1 : 0;
		}
		return blocks;
	}

	@GameTest
	public void youGoStraightFromFormToForm(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		player.setOnGround(true);
		final Mob cow = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(3, 1, 6));
		NanoServer.act(player, Action.LEGS);
		check(helper, form(player) == NanoForm.LEGS, "the legs form first: %s", form(player));
		NanoServer.act(player, Action.SWARM);
		check(helper, form(player) == NanoForm.SWARM, "straight from the legs into the swarm: %s", form(player));
		NanoServer.copyMob(player, cow.getId());
		check(helper, form(player) == NanoForm.MOB, "straight from the swarm into a cow: %s", form(player));
		NanoServer.act(player, Action.THRUST);
		check(helper, form(player) == NanoForm.THRUST, "straight from the cow onto thrusters: %s", form(player));
		check(helper, player.getDeltaMovement().y > 0.3, "and off the ground");
		player.setOnGround(false);
		NanoServer.copyMob(player, cow.getId());
		check(helper, form(player) == NanoForm.THRUST, "but not from the air into something that would fall");
		NanoServer.act(player, Action.GLIDE);
		check(helper, form(player) == NanoForm.GLIDER && player.isFallFlying(), "thrusters to the glider: %s", form(player));
		NanoServer.act(player, Action.SWARM);
		check(helper, form(player) == NanoForm.SWARM && !player.isFallFlying(), "the glider to the swarm, the glide over");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void noRoomMeansNoChange(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		player.setOnGround(true);
		NanoServer.act(player, Action.SWARM);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			helper.setBlock(new BlockPos(3, 1, 3).relative(side), Blocks.STONE);
		}
		helper.setBlock(new BlockPos(3, 2, 3), Blocks.STONE);
		NanoServer.act(player, Action.LEGS);
		check(helper, form(player) == NanoForm.SWARM, "in a one-block hole a swarm can't pour out onto legs: %s", form(player));
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void theUnboundStaysItsOwnThing(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		player.setAttached(com.jaymospowers.power.nanite.form.NanoOpening.OPENED, NanoFeatures.ALL);
		check(helper, Unbound.begin(player), "it starts");
		NanoServer.act(player, Action.THRUST);
		NanoServer.act(player, Action.LEGS);
		NanoServer.act(player, Action.PLATFORM);
		check(helper, Unbound.on(player) && form(player) == NanoForm.SWARM, "nothing switches you out of it");
		Unbound.end(player);
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void whatGoesWhere(final GameTestHelper helper) {
		check(helper, FormSwitch.byKey(NanoForm.MOB, NanoForm.THRUST), "a disguise to thrusters");
		check(helper, !FormSwitch.byKey(NanoForm.BOAT, NanoForm.SWARM), "not out of a boat");
		check(helper, !FormSwitch.byKey(NanoForm.THRUST, NanoForm.BLOCK), "not from the air into a block");
		check(helper, FormSwitch.byKey(NanoForm.GLIDER, NanoForm.LEGS), "the legs take any fall, so into them from the air");
		check(helper, !FormSwitch.byKey(NanoForm.BRIDGE, NanoForm.PLATFORM), "one thing made of your blocks at a time");
		check(helper, !FormSwitch.swarmGesture(NanoForm.LEGS), "crouch and jump in the legs form still raises the six legs");
		check(helper, !FormSwitch.thrustGesture(NanoForm.SWARM), "jump still flies the swarm up");
		helper.succeed();
	}

	@GameTest
	public void thePlatformHoldsYouUpAndMoves(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, new BlockPos(3, 3, 3));
		player.setOnGround(false);
		NanoServer.act(player, Action.PLATFORM);
		check(helper, form(player) == NanoForm.PLATFORM, "up in the air your legs spread into a platform: %s", form(player));
		check(helper, pad(helper, new BlockPos(3, 2, 3)) == 9, "3 by 3 just under your feet: %s blocks", pad(helper, new BlockPos(3, 2, 3)));
		check(helper, NanoAttachments.energy(player) == EnergyRules.MAX - EnergyRules.PLATFORM_START, "for a little energy");
		final Mob friend = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(4, 3, 4));
		friend.setOnGround(true);
		final double feet = player.getY(), theirs = friend.getY();
		final double x = player.getX(), theirX = friend.getX();
		NanoServer.act(player, Action.PLATFORM_SLIDE + Direction.EAST.get2DDataValue());
		check(helper, pad(helper, new BlockPos(4, 2, 3)) == 9 && helper.getBlockState(new BlockPos(2, 2, 3)).isAir(), "it slides a block east, nothing left behind");
		check(helper, Math.abs(player.getX() - x - 1.0) < 0.01 && Math.abs(friend.getX() - theirX - 1.0) < 0.01, "you and a friend on it with it: %s, %s",
			player.getX() - x, friend.getX() - theirX);
		check(helper, Math.abs(player.getY() - feet) < 0.01 && Math.abs(friend.getY() - theirs) < 0.01, "at the same height");
		helper.setBlock(new BlockPos(6, 2, 3), Blocks.STONE);
		NanoServer.act(player, Action.PLATFORM_SLIDE + Direction.EAST.get2DDataValue());
		check(helper, pad(helper, new BlockPos(4, 2, 3)) == 9 && helper.getBlockState(new BlockPos(6, 2, 3)).is(Blocks.STONE), "it stops at a wall");
		NanoServer.act(player, Action.UNPLATFORM);
		check(helper, form(player) == NanoForm.HUMAN && pad(helper, new BlockPos(4, 2, 3)) == 0, "taken in, nothing of it is left");
		check(helper, NanoServer.onLanding(player, 30.0), "and the fall after it lands soft");
		check(helper, !NanoServer.onLanding(player, 30.0), "just the one");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void thePlatformGivesBackWhatItCovered(final GameTestHelper helper) {
		floor(helper);
		helper.setBlock(new BlockPos(3, 0, 3), Blocks.GRASS_BLOCK);
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.SHORT_GRASS);
		helper.setBlock(new BlockPos(4, 1, 3), Blocks.OAK_LOG);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 3));
		player.setOnGround(true);
		final double feet = player.getY();
		NanoServer.act(player, Action.PLATFORM);
		check(helper, pad(helper, new BlockPos(3, 1, 3)) == 8, "on the ground it goes round what's in the way: %s", pad(helper, new BlockPos(3, 1, 3)));
		check(helper, Math.abs(player.getY() - feet - 1.0) < 0.01, "and lifts you a block");
		NanoServer.act(player, Action.PLATFORM);
		check(helper, helper.getBlockState(new BlockPos(3, 1, 3)).is(Blocks.SHORT_GRASS) && helper.getBlockState(new BlockPos(4, 1, 3)).is(Blocks.OAK_LOG),
			"picked again it comes in, the grass back as it was");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void runningDryBringsThePlatformIn(final GameTestHelper helper) {
		final ServerPlayer player = host(helper, new BlockPos(3, 3, 3));
		player.setOnGround(false);
		NanoServer.act(player, Action.PLATFORM);
		NanoAttachments.setEnergy(player, EnergyRules.PLATFORM * 3.0F);
		NanoServer.tickPlayer(player);
		check(helper, form(player) == NanoForm.PLATFORM, "it stays while there's energy: %s", form(player));
		for (int k = 0; k < 5; k++) {
			NanoServer.tickPlayer(player);
		}
		check(helper, form(player) != NanoForm.PLATFORM && pad(helper, new BlockPos(3, 2, 3)) == 0, "out of energy, it comes in: %s", form(player));
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void theScoutSwarmRidesLattice(final GameTestHelper helper) {
		floor(helper);
		final BlockPos at = new BlockPos(3, 1, 3);
		helper.setBlock(at, NestBlocks.LATTICE);
		final BlockPos pos = helper.absolutePos(at);
		final BlockState lattice = helper.getLevel().getBlockState(pos);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 2));
		NanoServer.act(player, Action.LATTICE_RIDE);
		check(helper, !NanoAttachments.latticeRiding(player), "as yourself you can't get on");
		check(helper, !lattice.getCollisionShape(helper.getLevel(), pos, CollisionContext.of(player)).isEmpty(), "and you bump into it");
		NanoServer.act(player, Action.SWARM);
		NanoServer.act(player, Action.LATTICE_RIDE);
		check(helper, NanoAttachments.latticeRiding(player), "as the scout swarm, touching it, you do");
		check(helper, lattice.getCollisionShape(helper.getLevel(), pos, CollisionContext.of(player)).isEmpty(), "and stream into it");
		player.snapTo(player.getX() + 4.0, player.getY() + 3.0, player.getZ());
		for (int k = 0; k < 12; k++) {
			LatticeRideRules.tick(player);
		}
		check(helper, !NanoAttachments.latticeRiding(player), "away from any Lattice you're off it");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void anyGapLetsANaniteBodyThrough(final GameTestHelper helper) {
		check(helper, SlipRules.gaps(Blocks.STONE.defaultBlockState()) == 0, "a full block has none");
		check(helper, SlipRules.gaps(Blocks.IRON_BARS.defaultBlockState()) == SlipRules.ANY, "bars are open every way");
		final BlockState slab = Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
		check(helper, SlipRules.gaps(slab) == (SlipRules.GAP_X | SlipRules.GAP_Z), "past a slab from any side, not down through it: %s", SlipRules.gaps(slab));
		final BlockState stair = Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
		check(helper, SlipRules.gaps(stair) == SlipRules.GAP_X, "a stair from its open side only: %s", SlipRules.gaps(stair));
		check(helper, SlipRules.gaps(Blocks.CHEST.defaultBlockState()) == (SlipRules.GAP_X | SlipRules.GAP_Z), "the sliver round a chest: %s",
			SlipRules.gaps(Blocks.CHEST.defaultBlockState()));
		check(helper, SlipRules.gaps(Blocks.WATER.defaultBlockState()) == 0 && SlipRules.gaps(Blocks.AIR.defaultBlockState()) == 0, "water and air have nothing to slip through");
		// a shut solid door has no gap from the front
		final BlockState door = Blocks.IRON_DOOR.defaultBlockState();
		final int front = door.getValue(net.minecraft.world.level.block.DoorBlock.FACING).getAxis() == Direction.Axis.Z ? SlipRules.GAP_Z : SlipRules.GAP_X;
		check(helper, door.is(SlipRules.THROUGH) || (SlipRules.gaps(door) & front) == 0, "a solid door is solid from the front");

		helper.setBlock(new BlockPos(3, 1, 3), Blocks.CHEST);
		final ServerPlayer player = host(helper, new BlockPos(3, 1, 2));
		final BlockPos pos = helper.absolutePos(new BlockPos(3, 1, 3));
		final BlockState chest = helper.getLevel().getBlockState(pos);
		check(helper, chest.getCollisionShape(helper.getLevel(), pos, CollisionContext.of(player)).isEmpty(), "the world lets a nanite body past the chest");
		NanoAttachments.set(player, NanoAttachments.get(player).withAbsorbed(false));
		check(helper, !chest.getCollisionShape(helper.getLevel(), pos, CollisionContext.of(player)).isEmpty(), "and not anyone else");
		player.discard();
		helper.succeed();
	}
}
