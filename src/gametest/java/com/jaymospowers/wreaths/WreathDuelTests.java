package com.jaymospowers.wreaths;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.fight.MonsterBlowTests;
import com.jaymospowers.power.zfighter.pod.SpaceSolo;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** What any wreath fights with ({@link WreathDuel}): its bolts, its shield and a slip aside. Among the ships it needs deep space, which these tests have none of. */
public final class WreathDuelTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ServerPlayer wearer(final GameTestHelper helper) {
		final ServerPlayer player = MonsterBlowTests.real(helper);
		player.setPos(helper.absoluteVec(new Vec3(4.0, 1.0, 4.0)));
		final List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		worn.set(0, new ItemStack(SigilWreaths.item(SigilWreath.HOPE)));
		Baubles.setWorn(player, worn);
		check(helper, Bonds.rest(player) == 1, "a rest should bond the worn wreath");
		return player;
	}

	private static ItemStack wreath(final ServerPlayer player) {
		return Baubles.worn(player).get(0);
	}

	private static void done(final GameTestHelper helper, final ServerPlayer player) {
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	@GameTest
	public void theShieldTakesTheBlowAndTheWreathPays(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		final Mob zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(2, 1, 2));
		check(helper, SigilWreaths.cast(player, WreathDuel.SHIELD) && WreathDuel.shielded(player), "the shield should come up");
		final int before = SigilWreaths.charge(wreath(player));
		final float health = player.getHealth();
		player.hurtServer(helper.getLevel(), player.damageSources().mobAttack(zombie), 6.0F);
		check(helper, player.getHealth() == health, "it should take the blow");
		check(helper, SigilWreaths.charge(wreath(player)) < before, "and the wreath should pay for it");
		check(helper, SigilWreaths.cast(player, WreathDuel.SHIELD) && !WreathDuel.shielded(player), "used again it should go down");
		done(helper, player);
	}

	@GameTest
	public void aSpentWreathsShieldBreaks(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		final Mob zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(2, 1, 2));
		check(helper, SigilWreaths.cast(player, WreathDuel.SHIELD), "the shield should come up");
		SigilWreaths.addCharge(wreath(player), 5 - SigilWreaths.charge(wreath(player)));
		final float health = player.getHealth();
		player.hurtServer(helper.getLevel(), player.damageSources().mobAttack(zombie), 6.0F);
		check(helper, player.getHealth() < health && !WreathDuel.shielded(player), "with nothing left the blow should come through and the shield go");
		done(helper, player);
	}

	@GameTest
	public void theBoltsGoWhereYouAimAndNotAtNothing(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		final Mob zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(4, 1, 6));
		player.setPos(helper.absoluteVec(new Vec3(4.0, 1.0, 2.0)));
		player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, zombie.getEyePosition());
		check(helper, SigilWreaths.cast(player, WreathDuel.BOLT) && zombie.getHealth() < zombie.getMaxHealth(), "the bolts should hit");
		check(helper, !SpaceSolo.fights(player) && SpaceSolo.slip(player) == 0, "nobody fights ships down here");
		player.setXRot(-89.0F);
		final int before = SigilWreaths.charge(wreath(player));
		check(helper, !SigilWreaths.cast(player, WreathDuel.BOLT) && SigilWreaths.charge(wreath(player)) == before, "at nothing they don't go, and cost nothing");
		done(helper, player);
	}

	@GameTest
	public void aSlipThrowsYouAside(final GameTestHelper helper) {
		final ServerPlayer player = wearer(helper);
		player.setDeltaMovement(Vec3.ZERO);
		check(helper, SigilWreaths.cast(player, WreathDuel.SLIP), "it should go");
		check(helper, player.getDeltaMovement().horizontalDistance() > 0.5, "and throw them, not %s", player.getDeltaMovement());
		done(helper, player);
	}
}
