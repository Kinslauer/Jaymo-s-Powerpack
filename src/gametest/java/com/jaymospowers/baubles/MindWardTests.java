package com.jaymospowers.baubles;

import com.jaymospowers.power.xenoform.minds.CortexMind;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** The shut eye: worn and bonded it keeps Cortex's visions out, and off (or not bonded) it does nothing. */
public final class MindWardTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static ServerPlayer someone(final GameTestHelper helper, final Vec3 at) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "mind" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		player.setPos(helper.absoluteVec(at));
		helper.getLevel().addNewPlayer(player);
		return player;
	}

	private static void wear(final ServerPlayer player, final ItemStack stack) {
		final List<ItemStack> worn = Baubles.worn(player);
		for (int i = 0; i < Baubles.SIZE; i++) {
			if (Baubles.SLOTS[i] == Baubles.Kind.CHARM) {
				worn.set(i, stack);
			}
		}
		Baubles.setWorn(player, worn);
	}

	/** One of them, as Cortex would, fills the other's head with visions. */
	private static void haunt(final GameTestHelper helper, final ServerPlayer victim) {
		final ServerPlayer caster = someone(helper, new Vec3(1.5, 2.0, 4.5));
		caster.lookAt(EntityAnchorArgument.Anchor.EYES, victim.getEyePosition());
		CortexMind.visions(caster);
		CortexMind.forget(caster);
		caster.discard();
	}

	@GameTest
	public void aShutMindSeesNoVisions(final GameTestHelper helper) {
		final ServerPlayer victim = someone(helper, new Vec3(5.5, 2.0, 4.5));
		final ItemStack charm = new ItemStack(MindWard.CHARM);
		wear(victim, charm);
		check(helper, !MindWard.closed(victim), "a charm nobody has rested with should do nothing yet");
		check(helper, Bonds.bond(victim, Baubles.worn(victim).stream().filter(s -> s.is(MindWard.CHARM)).findFirst().orElse(charm)), "it should bond");
		check(helper, MindWard.closed(victim), "worn and bonded, their mind should be shut");
		haunt(helper, victim);
		check(helper, !victim.hasEffect(MobEffects.NAUSEA), "the visions got into a shut mind");
		wear(victim, ItemStack.EMPTY);
		check(helper, !MindWard.closed(victim), "taken off, their mind should be open again");
		haunt(helper, victim);
		check(helper, victim.hasEffect(MobEffects.NAUSEA), "the visions should get into an open mind");
		victim.discard();
		helper.succeed();
	}
}
