package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Poisons;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;

/** A poison vial coats a stack of kunai, and each one thrown carries a blow of it into what it strikes ({@link Poisons#thrown}). */
public final class CoatedKunaiTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Item item(final GameTestHelper helper, final String id) {
		final Item i = BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElse(null);
		check(helper, i != null, "%s is an item", id);
		return i;
	}

	@GameTest(maxTicks = 80)
	public void aCoatedKunaiPoisonsWhatItStrikesAndTheStackKeepsTheRest(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final FakePlayer thrower = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "kunai_thrower"));
		// (creative: the skill tree's Thrower lock passes, and the stack isn't spent, so what flies is a copy of it)
		thrower.setGameMode(GameType.CREATIVE);
		final BlockPos from = helper.absolutePos(new BlockPos(1, 2, 1));
		thrower.snapTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, 0.0F, 15.0F);
		thrower.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item(helper, "jaymospowers:kunai"), 16));
		thrower.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item(helper, "jaymoskingdoms:poison_vial")));
		thrower.getItemInHand(InteractionHand.OFF_HAND).use(level, thrower, InteractionHand.OFF_HAND);
		final ItemStack stack = thrower.getItemInHand(InteractionHand.MAIN_HAND);
		check(helper, Integer.valueOf(3).equals(stack.get(Poisons.COAT)) && "plain".equals(stack.get(Poisons.KIND)), "the vial coats the kunai: %s", stack.getComponents());

		final Cow cow = helper.spawnWithNoFreeWill(EntityTypes.COW, new BlockPos(1, 2, 5));
		thrower.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		stack.use(level, thrower, InteractionHand.MAIN_HAND);
		check(helper, Integer.valueOf(2).equals(stack.get(Poisons.COAT)), "the stack keeps two blows, not %s", stack.get(Poisons.COAT));
		helper.succeedWhen(() -> {
			if (!cow.hasEffect(MobEffects.POISON)) {
				throw helper.assertionException("the cow not poisoned yet (health %s of %s)", cow.getHealth(), cow.getMaxHealth());
			}
			final List<AbstractArrow> lying = level.getEntitiesOfClass(AbstractArrow.class, new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(8));
			for (final AbstractArrow k : lying) {
				if (k.getPickupItemStackOrigin().get(Poisons.COAT) != null) {
					throw helper.assertionException("the kunai that struck still coated");
				}
			}
		});
	}
}
