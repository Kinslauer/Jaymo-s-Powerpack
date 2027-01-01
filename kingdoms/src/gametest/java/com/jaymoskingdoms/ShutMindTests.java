package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Saves;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Jaymo's Powers' shut eye against Kingdoms' own ways into a head: charms, illusions and what would take a body over. */
public final class ShutMindTests {
	@GameTest
	public void noCharmTakesHoldOfAShutMind(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "shut" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.CREATIVE);
		player.setPos(helper.absoluteVec(new Vec3(4.5, 2.0, 4.5)));
		helper.getLevel().addNewPlayer(player);
		if (PowersCompat.mindClosed(player) || Saves.chance(player, Saves.Kind.CHARM) >= 1.0F) {
			throw helper.assertionException("nobody's mind is shut without the charm");
		}
		final ItemStack charm = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("jaymospowers", "shut_eye")));
		if (charm.isEmpty() || !PowersCompat.wearCharm(player, charm)) {
			throw helper.assertionException("the shut eye should go in the charm slot");
		}
		// (in creative a charm needs no rest spent with it)
		for (final Saves.Kind kind : new Saves.Kind[] {Saves.Kind.CHARM, Saves.Kind.ILLUSION, Saves.Kind.POSSESSION}) {
			if (Saves.chance(player, kind) < 1.0F) {
				throw helper.assertionException("a shut mind should turn away " + kind);
			}
		}
		if (Saves.chance(player, Saves.Kind.FEAR) >= 1.0F) {
			throw helper.assertionException("it shuts the mind and nothing else");
		}
		player.discard();
		helper.succeed();
	}
}
