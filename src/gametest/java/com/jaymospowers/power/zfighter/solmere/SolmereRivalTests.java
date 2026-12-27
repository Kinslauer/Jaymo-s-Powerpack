package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.power.zfighter.solmere.SolmereTesters.Rival;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** The warrior who comes to test a player is the same one each time, harder for every fight ({@link SolmereTesters}). */
public final class SolmereRivalTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	@GameTest
	public void theyComeBackHarder(final GameTestHelper helper) {
		Rival rival = new Rival("Ansa", new CompoundTag(), 0, 0.0F, "");
		rival = rival.after(SolmereTesters.NO);
		check(helper, rival.bouts() == 0 && rival.harder() == 0.0F && rival.last().equals(SolmereTesters.NO), "a no is remembered, and is no fight");
		rival = rival.after(SolmereTesters.WON);
		check(helper, rival.bouts() == 1 && rival.harder() == SolmereTesters.BEATEN, "beaten, they train for it: %s", rival);
		rival = rival.after(SolmereTesters.LOST);
		check(helper, rival.bouts() == 2 && rival.harder() == SolmereTesters.BEATEN + SolmereTesters.BEAT_YOU, "less so when they won: %s", rival);
		for (int i = 0; i < 30; i++) {
			rival = rival.after(SolmereTesters.WON);
		}
		check(helper, rival.harder() == SolmereTesters.HARDEST && rival.name().equals("Ansa"), "and there's an end to it: %s", rival);
		final Mob body = helper.spawn(EntityTypes.HUSK, new Vec3(1.5, 1.0, 1.5), EntitySpawnReason.MOB_SUMMONED);
		final float before = body.getMaxHealth();
		check(helper, Solmeri.harder(body) == 1.0F, "nobody is harder for nothing");
		Solmeri.harden(body, 5.0F);
		check(helper, Math.abs(body.getMaxHealth() - before * 1.4F) < 0.1F && body.getHealth() == body.getMaxHealth(), "hardier: %s of %s", body.getMaxHealth(), before);
		check(helper, Math.abs(Solmeri.harder(body) - 1.3F) < 0.01F, "and harder-hitting: %s", Solmeri.harder(body));
		body.discard();
		helper.succeed();
	}
}
