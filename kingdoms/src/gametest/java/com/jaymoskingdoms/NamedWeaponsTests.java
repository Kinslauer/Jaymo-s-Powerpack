package com.jaymoskingdoms;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The weapons with a name ({@link NamedWeapons}): who carries them, how they're taken, and that none is ever lost. */
public final class NamedWeaponsTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Zombie zombie(final GameTestHelper helper) {
		final Zombie z = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(1, 2, 1));
		z.setPersistenceRequired();
		return z;
	}

	@GameTest
	public void theOgreKingCarriesOtakemarusClubAndDropsItWhenHeDies(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final NamedWeapons.Weapon w = NamedWeapons.Weapon.KANABO;
		final Zombie plain = zombie(helper);
		final Zombie king = zombie(helper);
		king.addTag(OgreHolds.KING_TAG);
		for (final NamedWeapons.Weapon any : NamedWeapons.Weapon.values()) {
			check(helper, !any.fits(server, plain), "a zombie carries no %s", any);
			check(helper, any.fits(server, king) == (any == w), "the Ogre King fits %s: %s", any, any.fits(server, king));
		}
		NamedWeapons.put(server, w, NamedWeapons.of(w).again());
		NamedWeapons.carry(server, w, king);
		check(helper, NamedWeapons.of(w).state() == NamedWeapons.State.CARRIED && NamedWeapons.of(w).with(king.getUUID()), "he carries it");
		final Vec3 at = king.position();
		king.kill(level);
		helper.runAfterDelay(2, () -> {
			final List<ItemEntity> fell = level.getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(3.0), e -> NamedWeapons.weapon(e.getItem()) == w);
			check(helper, fell.size() == 1, "one club fell where he died, not %s", fell.size());
			final ItemStack club = fell.get(0).getItem();
			check(helper, NamedWeapons.real(club, w), "it's the real one");
			check(helper, club.is(StuddedClubs.club("diamond").getItem()), "it's made from a diamond club: %s", club);
			check(helper, JaymosKingdoms.id("legends/" + w.id).equals(club.get(DataComponents.ITEM_MODEL)), "in its own shape");
			check(helper, NamedWeapons.of(w).state() == NamedWeapons.State.LOOSE && NamedWeapons.of(w).from() == -1, "it lies loose, nobody's people after it");
			helper.succeed();
		});
	}

	@GameTest
	public void whoeverTakesOneIsHuntedAndWhenTheyDieItGoesToSomeoneNew(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final NamedWeapons.Weapon w = NamedWeapons.Weapon.NAGINATA;
		final Faction camp = Faction.create(962001, FactionType.KINGDOM, "Nobushi Hold", DyeColor.BLACK, helper.absolutePos(BlockPos.ZERO), List.of());
		Factions.put(server, camp);
		final Zombie chief = zombie(helper);
		NamedWeapons.put(server, w, NamedWeapons.of(w).again());
		NamedWeapons.carry(server, w, chief);
		// (the chief served the hold: his people are the ones who come for it)
		NamedWeapons.put(server, w, NamedWeapons.of(w).now(NamedWeapons.State.CARRIED, chief.getUUID(), camp.id(), 0L, "Chief Kagero"));
		final UUID id = UUID.randomUUID();
		final ServerPlayer p = FakePlayer.get(level, new GameProfile(id, "nobushi" + id.toString().substring(0, 6)));
		p.getInventory().add(NamedWeapons.make(level, w, NamedWeapons.of(w)));
		check(helper, NamedWeapons.wanted(server, p) == null, "nobody hunts one who hasn't taken it yet");
		NamedWeapons.look(server, p);
		check(helper, NamedWeapons.of(w).state() == NamedWeapons.State.TAKEN && NamedWeapons.of(w).with(id), "it's theirs now");
		final Faction after = NamedWeapons.wanted(server, p);
		check(helper, after != null && after.id() == camp.id(), "the chief's people hunt them: %s", after);
		final int made = NamedWeapons.of(w).made();
		NamedWeapons.died(level, p);
		check(helper, NamedWeapons.of(w).state() == NamedWeapons.State.WAITING && NamedWeapons.of(w).made() == made + 1, "it's made again for someone new");
		check(helper, NamedWeapons.wanted(server, p) == null, "and nobody hunts them any more");
		NamedWeapons.look(server, p);
		ItemStack old = ItemStack.EMPTY;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			if (!p.getInventory().getItem(i).isEmpty()) {
				old = p.getInventory().getItem(i);
			}
		}
		check(helper, old.get(DataComponents.CUSTOM_NAME) == null && old.get(DataComponents.ITEM_MODEL) == null && NamedWeapons.weapon(old) == null,
			"the copy they had is only a naginata now: %s", old);
		check(helper, old.is(EasternArms.item("diamond_naginata", old.getItem())), "a diamond one");
		Factions.update(server, camp.id(), x -> x.withFallen(true));
		helper.succeed();
	}
}
