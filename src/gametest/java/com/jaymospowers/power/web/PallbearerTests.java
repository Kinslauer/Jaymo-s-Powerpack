package com.jaymospowers.power.web;

import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.web.pall.PallBody;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** The giant that walks with the Reef King, on a floor of its own out in the End's empty dark, where no other test stands under its feet. */
public final class PallbearerTests {
	private static final int X = 600, Z = 600, Y = 64, FLOOR = 56;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Somebody in survival (the helper's own are always creative, whom it leaves alone), whom nothing hurts. */
	private static ServerPlayer visitor(final ServerLevel level) {
		final CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "pallvisitor"), false);
		final ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		final Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.SURVIVAL);
		player.getAbilities().invulnerable = true;
		return player;
	}

	/** Its feet reach the ground they're put on, its knees bend forward, and bowed over its chest is low enough to lay a hand on. */
	@GameTest
	public void itStandsOnItsFeet(final GameTestHelper helper) {
		final PallBody body = new PallBody();
		final PallBody.Stance stance = new PallBody.Stance();
		for (int i = 0; i <= 8; i++) {
			stance.feet[0].set(PallBody.HIPS, 0.0F, -16.0F + i * 4.0F);
			stance.feet[1].set(-PallBody.HIPS, 0.0F, 16.0F - i * 4.0F);
			body.pose(stance);
			for (int side = 0; side < 2; side++) {
				final Vector3f ankle = body.from(PallBody.SHIN + side, 0.0F, -PallBody.SHIN_LONG, 0.0F);
				check(helper, ankle.distance(body.at[PallBody.FOOT + side]) < 0.6F, "its shin should reach its foot: %s short", ankle.distance(body.at[PallBody.FOOT + side]));
				final float between = (body.at[PallBody.THIGH + side].z + body.at[PallBody.FOOT + side].z) * 0.5F;
				check(helper, body.at[PallBody.SHIN + side].z > between, "its knee should bend forward");
			}
			check(helper, body.from(PallBody.HEAD, 0.0F, 18.0F, 0.0F).y * PallBody.UNIT > 90.0F, "it should stand about a hundred blocks tall");
		}
		stance.kneel = 1.0F;
		body.pose(stance);
		final float low = body.from(PallBody.CHEST, 0.0F, 26.0F, 14.0F).y * PallBody.UNIT;
		check(helper, low > -1.0F && low < 8.0F, "down, its chest should be within reach: %s blocks up", low);
		helper.succeed();
	}

	@GameTest(maxTicks = 700)
	public void itIsBroughtDownAndWalked(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel().getServer().getLevel(Level.END);
		final int chunk = X >> 4, reach = (FLOOR >> 4) + 1;
		for (int cx = -reach; cx <= reach; cx++) {
			for (int cz = -reach; cz <= reach; cz++) {
				level.setChunkForced(chunk + cx, chunk + cz, true);
				level.getChunk(chunk + cx, chunk + cz);
			}
		}
		for (int x = -FLOOR; x <= FLOOR; x++) {
			for (int z = -FLOOR; z <= FLOOR; z++) {
				level.setBlock(new BlockPos(X + x, Y, Z + z), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		final ServerPlayer player = visitor(level);
		final Pallbearer[] up = new Pallbearer[1];
		final Mob[] foe = new Mob[1];
		final Vec3 began = new Vec3(X, Y + 1.0, Z - 40.0);
		final BlockPos chest = new BlockPos(X + 30, Y + 1, Z + 30);
		helper.runAfterDelay(30, () -> {
			player.teleportTo(level, X + 0.5, Y + 1.0, Z + 24.5, java.util.Set.of(), 180.0F, 0.0F, true);
			up[0] = Pallbearer.raise(level, began, player.position());
			check(helper, up[0] != null && up[0].state() == Pallbearer.RISE, "it should get up");
			// a house with a chest in it, under a foot
			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) {
					for (int y = 1; y <= 5; y++) {
						if (Math.abs(x) == 4 || Math.abs(z) == 4 || y == 5) {
							level.setBlock(new BlockPos(X + 30 + x, Y + y, Z + 30 + z), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
						}
					}
				}
			}
			level.setBlock(chest, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
			check(helper, Pallbearer.earth(level, X + 30.5, Z + 30.5, Y) == Y + 1.0, "the land is under the house, not its roof: %s", Pallbearer.earth(level, X + 30.5, Z + 30.5, Y));
			final int broken = up[0].tramples(level, new Vec3(X + 30.5, Y + 1.0, Z + 30.5));
			check(helper, broken > 120, "a house under its foot should go: %s blocks", broken);
			check(helper, level.getBlockState(chest).is(Blocks.CHEST) && level.getBlockState(chest.below()).is(Blocks.DIRT), "but not the chest in it, nor the land");
		});
		helper.runAfterDelay(200, () -> {
			final Pallbearer giant = up[0];
			check(helper, !giant.isRemoved() && giant.position().distanceTo(began) > 4.0, "it should be walking: %s from where it began, state %s", giant.position().distanceTo(began), giant.state());
			int knees = 0, ankles = 0;
			for (final PallJoint joint : level.getEntitiesOfClass(PallJoint.class, new AABB(giant.position(), giant.position()).inflate(70.0))) {
				final double high = joint.getBoundingBox().getCenter().y - Y;
				if (joint.which >= PallJoint.KNEES) {
					knees++;
					check(helper, high > 18.0 && high < 60.0, "a knee should be well up its leg: %s", high);
				} else {
					ankles++;
					check(helper, high < 32.0, "an ankle should be by the ground: %s", high);
				}
			}
			check(helper, knees == 2 && ankles == 2, "two knees and two ankles: %s, %s", knees, ankles);
			check(helper, !giant.hurtServer(level, level.damageSources().generic(), 50.0F), "nothing else on it can be hurt");
			final Vec3 knee = giant.position().add(0.0, 30.0, 0.0);
			final float whole = level.getEntitiesOfClass(PallJoint.class, new AABB(knee, knee).inflate(60.0), j -> j.which == PallJoint.KNEES).getFirst().getHealth();
			check(helper, giant.struck(level, PallJoint.KNEES, level.damageSources().generic(), 20.0F) && giant.struck(level, 0, level.damageSources().generic(), 20.0F), "its knee and its ankle can");
			check(helper, giant.struck(level, PallJoint.KNEES, level.damageSources().lightningBolt(), 20.0F), "and lightning goes through it");
			helper.runAfterDelay(2, () -> {
				final float now = level.getEntitiesOfClass(PallJoint.class, new AABB(knee, knee).inflate(90.0), j -> j.which == PallJoint.KNEES).getFirst().getHealth();
				check(helper, Math.abs(whole - now - (20.0F + 12.0F + 40.0F)) < 0.5F, "a knee takes all of it, an ankle less, lightning twice: %s gone", whole - now);
				check(helper, giant.brought() && giant.state() == Pallbearer.KNEEL, "with both knees broken it goes down");
			});
		});
		helper.runAfterDelay(270, () -> {
			final Pallbearer giant = up[0];
			check(helper, giant.state() == Pallbearer.KNEEL, "it stays down");
			final Vec3 open = giant.chest();
			check(helper, level.getEntitiesOfClass(PallJoint.class, new AABB(open, open).inflate(8.0), j -> j.which == PallJoint.CHEST).size() == 1, "with its chest in reach");
			player.teleportTo(level, open.x, open.y, open.z, java.util.Set.of(), 0.0F, 0.0F, true);
			giant.climbs(player);
			check(helper, player.getVehicle() == null, "not everybody can work it");
			NanoAttachments.set(player, NanoAttachments.get(player).withAbsorbed(true));
			check(helper, Pallbearer.works(player), "but somebody with nanites in them can");
			check(helper, giant.climbs(player) && player.getVehicle() == giant, "and is in it, not in %s (state %s, down %s, riders %s)", player.getVehicle(), giant.state(), com.jaymospowers.core.wounds.Downed.isDowned(player), giant.getPassengers());
			final Vec3 ahead = Vec3.directionFromRotation(0.0F, giant.getYRot()).scale(18.0).add(giant.position());
			foe[0] = EntityTypes.HUSK.create(level, EntitySpawnReason.EVENT);
			foe[0].setNoAi(true);
			foe[0].setPersistenceRequired();
			foe[0].snapTo(ahead.x, Y + 1.0, ahead.z, 0.0F, 0.0F);
			level.addFreshEntity(foe[0]);
		});
		helper.runAfterDelay(345, () -> {
			check(helper, up[0].state() == Pallbearer.WALK && player.getVehicle() == up[0], "it gets up with them in it: state %s", up[0].state());
			check(helper, player.getY() > Y + 70.0, "and they look out from its brow: %s up", player.getY() - Y);
			player.setYRot(up[0].getYRot());
			player.setXRot(70.0F);
			up[0].bid(player, 0);
			check(helper, up[0].state() == Pallbearer.STAMP, "it stamps when they say");
		});
		helper.runAfterDelay(400, () -> {
			check(helper, foe[0].getHealth() < foe[0].getMaxHealth() * 0.5F, "on what they're fighting: %s left", foe[0].getHealth());
			Pallbearer.over(level);
			check(helper, up[0].state() == Pallbearer.COMES_APART && player.getVehicle() == null && player.hasEffect(MobEffects.SLOW_FALLING), "when it's over it comes apart, and lets them down softly");
		});
		helper.runAfterDelay(400 + Pallbearer.APART + 10, () -> {
			check(helper, up[0].isRemoved() && level.getEntitiesOfClass(PallJoint.class, new AABB(X - 90, 0, Z - 90, X + 90, 200, Z + 90)).isEmpty(), "and there's nothing left of it");
			level.getServer().getPlayerList().remove(player);
			for (int cx = -reach; cx <= reach; cx++) {
				for (int cz = -reach; cz <= reach; cz++) {
					level.setChunkForced(chunk + cx, chunk + cz, false);
				}
			}
			helper.succeed();
		});
	}
}
