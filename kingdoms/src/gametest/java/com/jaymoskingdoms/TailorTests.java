package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;

/** Clothes burnt by speed (Powers' {@code Charred}, by reflection): a tailor mends them for silver, and new ones replace them. */
public final class TailorTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static void burn(final ServerPlayer player, final int much) throws ReflectiveOperationException {
		Class.forName("com.jaymospowers.core.wet.Charred").getMethod("singe", LivingEntity.class, int.class).invoke(null, player, much);
	}

	@GameTest
	public void burntClothesAreMendedOrReplaced(final GameTestHelper helper) throws ReflectiveOperationException {
		final Villager tailor = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, 1, 2, 1);
		tailor.setVillagerData(tailor.getVillagerData().withProfession(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.SHEPHERD)));
		check(helper, Tailors.is(tailor), "a shepherd should tailor");
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "burnt"));
		player.snapTo(tailor.position());

		burn(player, 50);
		check(helper, TailorCostumes.mending(player) == 2, "charred clothes should be two stages: " + TailorCostumes.mending(player));
		TailorCostumes.mend(player, tailor);
		check(helper, TailorCostumes.mending(player) == 2, "a tailor should mend nothing for nothing");
		Money.pay(player, Money.worth(40));
		final long had = Money.count(player), price = Money.worth(Tailors.price(tailor, player, TailorCostumes.MEND_BASE * 2));
		TailorCostumes.mend(player, tailor);
		check(helper, TailorCostumes.mending(player) == 0, "paid, they should be mended");
		check(helper, had - Money.count(player) == price, "for the tailor's price: " + (had - Money.count(player)) + ", not " + price);
		TailorCostumes.mend(player, tailor);
		check(helper, had - Money.count(player) == price, "and whole clothes should cost nothing");

		burn(player, 100);
		check(helper, TailorCostumes.mending(player) == 3, "burnt black should be three stages");
		TailorCostumes.renew(player);
		check(helper, TailorCostumes.mending(player) == 0, "a new outfit shouldn't be burnt");
		helper.succeed();
	}
}
