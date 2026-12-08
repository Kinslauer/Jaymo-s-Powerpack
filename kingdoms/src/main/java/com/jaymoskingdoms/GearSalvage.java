package com.jaymoskingdoms;

import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Breaking gear down at a smith (Apotheosis's salvaging, ARR: the idea only). Sneak and use an armourer, weaponsmith or toolsmith
 * with a worn-out piece of gear in the main hand (under {@link #BROKEN_BELOW} of its life left): the smith melts it down and hands
 * back {@link #RETURNED} of the metal it was made from ({@link #cost} ingots for the piece), as ingots, or for chain nuggets.
 * Gear of wood, stone, leather or an unknown metal is not worth the fire.
 * <p>
 * The same smiths <b>reforge</b> found gear: sneak and use one with a piece that carries affixes ({@link FoundQuality}) and is not
 * yet worn out, and the smith takes an ingot of its metal and {@link #REFORGE_SILVER} silver and stirs its virtues into a new roll
 * (the world tier of the player sets the odds). With an amethyst shard in the off hand the piece's best affix is kept, for
 * {@link #LOCK_SILVER} more silver and the shard.
 */
public final class GearSalvage {
	/** Gear with less than this share of its durability left is broken enough. */
	static final float BROKEN_BELOW = 0.25F;
	/** The share of the metal that comes back. */
	static final float RETURNED = 0.5F;
	/** Silver a reforge costs, and the extra silver (and the shard) for keeping one affix. */
	static final int REFORGE_SILVER = 1, LOCK_SILVER = 2;

	private GearSalvage() {
	}

	static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel) || !sp.isShiftKeyDown()
				|| !(target instanceof Villager smith) || !smithy(smith)) {
				return InteractionResult.PASS;
			}
			if (!broken(sp.getMainHandItem())) {
				return FoundQuality.gear(sp.getMainHandItem()) && FoundQuality.has(sp.getMainHandItem()) ? reforge(sp, smith) : InteractionResult.PASS;
			}
			ItemStack back = metal(sp.getMainHandItem());
			if (back.isEmpty()) {
				sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.salvage.worthless"));
				return InteractionResult.SUCCESS;
			}
			sp.getMainHandItem().shrink(1);
			if (!sp.getInventory().add(back)) {
				sp.drop(back, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			level.playSound(null, smith.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.6F, 1.2F);
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.salvage.done", back.getCount(), back.getHoverName()));
			return InteractionResult.SUCCESS;
		});
	}

	/** The smith stirs the virtues of the gear in the main hand into a new roll, for an ingot of its metal and silver. */
	private static InteractionResult reforge(ServerPlayer sp, Villager smith) {
		ItemStack gear = sp.getMainHandItem();
		ItemStack metal = metal(gear);
		if (metal.isEmpty()) {
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.reforge.worthless"));
			return InteractionResult.SUCCESS;
		}
		Item ingot = metal.is(Items.IRON_NUGGET) ? Items.IRON_INGOT : metal.getItem();
		Item silver = HunterLink.silver("silver_ingot", 1).getItem();
		if (silver == Items.AIR) {
			silver = Items.GOLD_INGOT;
		}
		boolean lock = sp.getOffhandItem().is(Items.AMETHYST_SHARD);
		int silverCost = REFORGE_SILVER + (lock ? LOCK_SILVER : 0);
		if (!Artificers.has(sp, ingot, 1) || !Artificers.has(sp, silver, silverCost)) {
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.reforge.cost", new ItemStack(ingot).getHoverName(), silverCost, new ItemStack(silver).getHoverName()));
			return InteractionResult.SUCCESS;
		}
		FoundQuality.Roll old = FoundQuality.read(gear);
		Artificers.take(sp, ingot, 1);
		Artificers.take(sp, silver, silverCost);
		if (lock && !sp.isCreative()) {
			sp.getOffhandItem().shrink(1);
		}
		FoundQuality.Roll fresh = FoundQuality.roll(sp.getRandom(), gear, WorldTiers.of(sp).ordinal(), null, 0.0F);
		if (lock && old != null) {
			FoundQuality.Affix kept = old.affixes().get(0);
			for (FoundQuality.Affix a : old.affixes()) {
				if (a.level() > kept.level()) {
					kept = a;
				}
			}
			java.util.List<FoundQuality.Affix> list = new java.util.ArrayList<>();
			list.add(kept);
			for (FoundQuality.Affix a : fresh.affixes()) {
				if (a.kind() != kept.kind() && list.size() < fresh.affixes().size()) {
					list.add(a);
				}
			}
			fresh = new FoundQuality.Roll(fresh.rarity(), list);
		}
		FoundQuality.put(gear, fresh);
		sp.level().playSound(null, smith.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.6F, 1.0F);
		sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.reforge.done", gear.getHoverName()));
		return InteractionResult.SUCCESS;
	}

	static boolean smithy(Villager v) {
		var p = v.getVillagerData().profession();
		return p.is(VillagerProfession.ARMORER) || p.is(VillagerProfession.WEAPONSMITH) || p.is(VillagerProfession.TOOLSMITH);
	}

	static boolean broken(ItemStack stack) {
		return !stack.isEmpty() && stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() < stack.getMaxDamage() * BROKEN_BELOW;
	}

	/** Ingots in a piece of gear, by what it is. */
	static int cost(ItemStack stack) {
		if (stack.is(ItemTags.HEAD_ARMOR)) {
			return 5;
		}
		if (stack.is(ItemTags.CHEST_ARMOR)) {
			return 8;
		}
		if (stack.is(ItemTags.LEG_ARMOR)) {
			return 7;
		}
		if (stack.is(ItemTags.FOOT_ARMOR)) {
			return 4;
		}
		if (stack.is(ClassPerks.TWO_HANDED)) {
			return 6;
		}
		if (stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES)) {
			return 3;
		}
		return stack.is(ItemTags.SHOVELS) ? 1 : 2;
	}

	/** What melting {@code stack} gives back (empty: nothing). */
	static ItemStack metal(ItemStack stack) {
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		boolean chain = path.startsWith("chainmail_");
		@Nullable Item ingot = path.startsWith("iron_") ? Items.IRON_INGOT : path.startsWith("golden_") || path.startsWith("gold_") ? Items.GOLD_INGOT
			: path.startsWith("copper_") ? Items.COPPER_INGOT : path.startsWith("diamond_") ? Items.DIAMOND : path.startsWith("netherite_") ? Items.NETHERITE_SCRAP
			: chain ? Items.IRON_NUGGET : null;
		if (ingot == null) {
			return ItemStack.EMPTY;
		}
		int n = Math.max(1, Math.round(cost(stack) * RETURNED * (chain ? 3 : 1)));
		return new ItemStack(ingot, n);
	}
}
