package com.jaymospowers.power.darktide;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A bucket with a Darktide user in it ({@link DarktideUnder#scoop}), named for them. Used on the ground it pours them out
 * there; used on nothing it throws them out ahead. Once they're out of it, however that came about, it's an empty bucket.
 */
public class PlayerBucketItem extends Item {
	/** Thrown out at nothing: how far ahead of the eyes they come out (blocks). */
	private static final double AHEAD = 1.6;

	public PlayerBucketItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (player instanceof ServerPlayer holder) {
			ItemStack stack = holder.getItemInHand(hand);
			UUID who = stack.get(DarktideUnder.WHO);
			BlockHitResult hit = getPlayerPOVHitResult(level, holder, ClipContext.Fluid.NONE);
			Vec3 at = hit.getType() == HitResult.Type.MISS ? holder.getEyePosition().add(holder.getLookAngle().scale(AHEAD))
				: hit.getLocation().add(hit.getDirection().getUnitVec3().scale(0.35));
			holder.setItemInHand(hand, new ItemStack(Items.BUCKET));
			if (who != null) {
				DarktideUnder.pour(holder, who, at);
			}
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, EquipmentSlot slot) {
		UUID who = stack.get(DarktideUnder.WHO);
		if (!(owner instanceof ServerPlayer holder) || who != null && DarktideUnder.holds(holder, who)) {
			return;
		}
		var inventory = holder.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (inventory.getItem(i) == stack) {
				inventory.setItem(i, new ItemStack(Items.BUCKET));
				return;
			}
		}
	}
}
