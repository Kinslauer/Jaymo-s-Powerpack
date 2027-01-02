package com.jaymospowers.core.hats;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.TradeHats;
import com.jaymospowers.core.wounds.BodyPart;
import java.util.List;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Hats that come off ({@link Hats}), lie about ({@link LooseHat}) and go back on ({@link HatPickup}). */
public final class HatsTests {
	private static void check(GameTestHelper helper, boolean ok, String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static void floor(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
			}
		}
	}

	private static Zombie man(GameTestHelper helper, Item head) {
		Zombie man = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(3, 2, 3));
		man.setBaby(false);
		man.setItemSlot(EquipmentSlot.HEAD, new ItemStack(head));
		return man;
	}

	private static List<LooseHat> loose(GameTestHelper helper, LivingEntity near) {
		return helper.getLevel().getEntitiesOfClass(LooseHat.class, near.getBoundingBox().inflate(4.0));
	}

	/** Heavy takes either; a light blow never a helmet; a blow elsewhere neither. */
	@GameTest
	public void aBlowToTheHeadTakesAHatAndOnlyAHeavyOneAHelmet(GameTestHelper helper) {
		floor(helper);
		Zombie man = man(helper, Items.IRON_HELMET);
		man.setNoAi(true);
		DamageSource blow = helper.getLevel().damageSources().mobAttack(man(helper, Items.AIR));
		for (int i = 0; i < 20; i++) {
			Hats.onHit(man, blow, BodyPart.HEAD, 1.0F, 20.0F);
		}
		Hats.onHit(man, blow, BodyPart.BODY, 15.0F, 20.0F);
		check(helper, man.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET), "a light blow leaves the helmet on");
		Hats.onHit(man, blow, BodyPart.HEAD, 8.0F, 20.0F);
		check(helper, man.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && loose(helper, man).size() == 1
			&& loose(helper, man).getFirst().stack().is(Items.IRON_HELMET), "a heavy one knocks it off");
		man.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
		Hats.thrown(man);
		check(helper, man.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && loose(helper, man).size() == 2, "a fall takes a hat");
		helper.succeed();
	}

	/** A shot just over the crown takes it, one a block over doesn't. */
	@GameTest
	public void aNearMissTakesAHat(GameTestHelper helper) {
		floor(helper);
		Zombie man = man(helper, Items.LEATHER_HELMET);
		man.setNoAi(true);
		Vec3 top = new Vec3(man.getX(), man.getBoundingBox().maxY, man.getZ());
		Hats.passed(helper.getLevel(), null, top.add(-5.0, 1.0, 0.0), top.add(5.0, 1.0, 0.0));
		check(helper, loose(helper, man).isEmpty(), "a block over it goes by");
		Hats.passed(helper.getLevel(), null, top.add(-5.0, 0.2, 0.0), top.add(5.0, 0.2, 0.0));
		check(helper, man.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && loose(helper, man).size() == 1, "just over the crown it takes the hat");
		helper.succeed();
	}

	/** A player's trade hat comes off the bauble slot, and a click puts it back there; sneaking puts it in the bag. */
	@GameTest(maxTicks = 100)
	public void aPlayerPutsTheirHatBackOn(GameTestHelper helper) {
		floor(helper);
		ServerPlayer player = FakePlayer.get(helper.getLevel(), new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "hats"));
		Vec3 at = helper.absoluteVec(new Vec3(3.5, 2.0, 3.5));
		player.setPos(at);
		player.setOnGround(true);
		Item hat = TradeHats.Hat.FARMER.item;
		List<ItemStack> worn = Baubles.worn(player);
		worn.set(Hats.HEAD_BAUBLE, new ItemStack(hat));
		Baubles.setWorn(player, worn);
		LooseHat loose = Hats.knock(player, null, 0.0, false);
		check(helper, loose != null && Hats.worn(player).isEmpty(), "off it comes");
		loose.setPos(at.add(0.6, 0.0, 0.0));
		loose.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
		check(helper, HatPickup.at(player) != null && loose.taker() == player.getId(), "bending for it");
		helper.runAfterDelay(HatPickup.ON + 2, () -> {
			check(helper, Baubles.at(player, Hats.HEAD_BAUBLE).is(hat) && loose.isRemoved(), "and it's on");
			LooseHat again = Hats.knock(player, null, 0.0, false);
			check(helper, again == null, "not while the hand's still on the brim");
			helper.runAfterDelay(HatPickup.OVER - HatPickup.ON + 2, () -> {
				LooseHat third = Hats.knock(player, null, 0.0, false);
				check(helper, third != null, "off again");
				player.setShiftKeyDown(true);
				third.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO);
				check(helper, third.isRemoved() && Hats.worn(player).isEmpty() && player.getInventory().contains(new ItemStack(hat)), "into the bag");
				helper.succeed();
			});
		});
	}

	/** Whoever lost it walks back for it. */
	@GameTest(maxTicks = 400)
	public void itsOwnerComesBackForIt(GameTestHelper helper) {
		floor(helper);
		Mob man = helper.spawn(EntityTypes.VILLAGER, new BlockPos(2, 2, 2));
		man.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
		LooseHat loose = Hats.knock(man, null, 0.0, false);
		check(helper, loose != null, "off it comes");
		loose.setPos(helper.absoluteVec(new Vec3(5.5, 2.0, 5.5)));
		loose.setDeltaMovement(Vec3.ZERO);
		helper.succeedWhen(() -> check(helper, man.getItemBySlot(EquipmentSlot.HEAD).is(Items.LEATHER_HELMET) && loose.isRemoved(), "its owner has it on again"));
	}
}
