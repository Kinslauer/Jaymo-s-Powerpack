package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.wreaths.SigilWreath;
import com.jaymospowers.wreaths.SigilWreaths;
import com.jaymospowers.wreaths.WreathFlight;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** A fight out in deep space on a wreath ({@link SpaceSolo}): a raider's lock and the shot it looses shaken off, and the raider locked on to and shot down. */
public final class SpaceSoloTests {
	private static final Vec3 OUT = new Vec3(3600.0, 700.0, 3600.0);

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest(maxTicks = 3000)
	public void aRaiderIsDodgedAndShotDown(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		check(helper, space != null, "deep space should be there");
		final CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "out_alone"), false);
		final ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
		final Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, cookie);
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		player.setGameMode(GameType.SURVIVAL);
		final List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		worn.set(0, new ItemStack(SigilWreaths.item(SigilWreath.RESOLVE)));
		Baubles.setWorn(player, worn);
		check(helper, Bonds.rest(player) == 1, "a rest should bond the worn wreath");
		player.teleportTo(space, OUT.x, OUT.y, OUT.z, Set.of(), 0.0F, 0.0F, true);
		final int[] step = {0};
		helper.succeedWhen(() -> {
			player.setHealth(player.getMaxHealth());
			player.setPos(OUT);
			player.setAttached(WreathFlight.STATE, new WreathFlight.State(0, false));
			check(helper, SpaceSolo.fights(player), "somebody on a wreath out there should be where the ships fight");
			final SpaceField field = SpaceField.FIELD;
			if (step[0] == 0) {
				check(helper, SpaceSolo.raidersNow(player, 1) && field.raidersBy(OUT, 700.0), "a raider should come");
				step[0] = 1;
			}
			final SpaceSolo solo = SpaceSolo.of(player);
			if (step[0] == 1) {
				for (final SpaceBody b : field.bodies) {
					if (b.seeks == solo && b.pos().distanceTo(solo.shipPos()) < SpaceSolo.SLIPS) {
						check(helper, SpaceSolo.slip(player) >= 1 && b.seeks == null, "a slip should shake it off");
						step[0] = 2;
						break;
					}
				}
				check(helper, step[0] == 2, "it should lock on and loose one that follows");
			}
			SpaceBody raider = null;
			for (final SpaceBody b : field.bodies) {
				if (b.kind == PodFlight.RAIDER && !b.done && b.pos().distanceTo(OUT) < 900.0) {
					raider = b;
				}
			}
			if (raider != null) {
				player.lookAt(EntityAnchorArgument.Anchor.EYES, raider.pos());
				if (server.getTickCount() % 8 == 0) {
					SpaceSolo.bolts(player, SigilWreath.RESOLVE.ordinal(), 1.0F);
				}
			}
			check(helper, raider == null, "the bolts should find it in the end, it has %s left", raider == null ? 0.0 : raider.hp);
			server.getPlayerList().remove(player);
		});
	}
}
