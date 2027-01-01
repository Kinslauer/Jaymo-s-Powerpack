package com.jaymoskingdoms.player.gear;

import com.jaymoskingdoms.player.skills.Artificers;
import com.jaymoskingdoms.player.skills.ClassPerks;
import com.jaymoskingdoms.SmithTakesApart;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.world.hunters.HunterLink;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.component.DataComponents;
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
import net.minecraft.world.item.enchantment.Repairable;
import org.jspecify.annotations.Nullable;

/**
 * Breaking gear down at a smith (Apotheosis's salvaging, ARR: the idea only). Sneak and use an armourer, weaponsmith or toolsmith
 * with a worn-out piece of gear in the main hand (under {@link #BROKEN_BELOW} of its life left): the smith melts it down and hands
 * back {@link #RETURNED} of the metal it was made from ({@link #cost} ingots for the piece), as ingots, or for chain nuggets.
 * <p>
 * Anything Jaymo's Powers' Deconstruct takes apart, a smith takes apart for a few coppers ({@link SmithTakesApart}). Other
 * <b>unwanted</b> gear, in any state, of any material, they take for {@link #FEE} emerald a piece: {@link #UNWANTED_CHANCE} of the
 * time one of what repairs it comes back. Named, enchanted or found-quality pieces ask first (sneak-use again within
 * {@link #CONFIRM_TICKS} ticks); enchantments are lost. Found gear that is not worn out is reforged instead, unless an emerald is
 * held in the off hand.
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
	/** Emeralds a smith charges to break down a piece that is not worn-out metal. */
	static final int FEE = 1;
	/** The chance an unwanted piece gives one repair material back. */
	static final float UNWANTED_CHANCE = 0.5F;
	/** How long the smith waits for the second sneak-use on named, enchanted or found-quality gear (3 s). */
	static final long CONFIRM_TICKS = 60L;
	private static final java.util.Map<java.util.UUID, Pending> PENDING = new java.util.HashMap<>();

	private GearSalvage() {
	}

	public static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel) || !sp.isShiftKeyDown()
				|| !(target instanceof Villager smith) || !smithy(smith)) {
				return InteractionResult.PASS;
			}
			ItemStack gear = sp.getMainHandItem();
			boolean isGear = gear(gear);
			boolean worn = isGear && broken(gear) && !metal(gear).isEmpty();
			if (isGear && !worn && FoundQuality.gear(gear) && FoundQuality.has(gear) && !sp.getOffhandItem().is(Items.EMERALD)) {
				return reforge(sp, smith);
			}
			// anything Deconstruct knows, the smith takes apart, the whole stack, for a few coppers and a cut
			if (!worn && SmithTakesApart.can(gear)) {
				SmithTakesApart.serve(sp, smith);
				return InteractionResult.SUCCESS;
			}
			if (!isGear) {
				return InteractionResult.PASS;
			}
			if (!worn && !paid(sp, false)) {
				sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.salvage.fee", FEE));
				return InteractionResult.SUCCESS;
			}
			if (precious(gear) && !confirmed(sp, gear)) {
				sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.salvage.confirm", gear.getHoverName()));
				return InteractionResult.SUCCESS;
			}
			ItemStack back = worn ? metal(gear) : sp.getRandom().nextFloat() < UNWANTED_CHANCE ? repairMaterial(gear) : ItemStack.EMPTY;
			if (!worn) {
				paid(sp, true);
			}
			gear.shrink(1);
			if (!back.isEmpty() && !sp.getInventory().add(back)) {
				sp.drop(back, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			level.playSound(null, smith.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.6F, 1.2F);
			sp.sendOverlayMessage(back.isEmpty() ? Component.translatable("message.jaymoskingdoms.salvage.nothing")
				: Component.translatable(worn ? "message.jaymoskingdoms.salvage.done" : "message.jaymoskingdoms.salvage.unwanted", back.getCount(), back.getHoverName()));
			return InteractionResult.SUCCESS;
		});
	}

	/** Gear a smith will take: anything that wears out and is worn, wielded or used as a tool. */
	static boolean gear(ItemStack stack) {
		return !stack.isEmpty() && stack.isDamageableItem()
			&& (stack.has(DataComponents.TOOL) || stack.has(DataComponents.WEAPON) || stack.has(DataComponents.EQUIPPABLE) || stack.is(ClassPerks.TWO_HANDED));
	}

	/** Named, enchanted or found-quality gear: breaking it down asks first. */
	public static boolean precious(ItemStack stack) {
		return stack.has(DataComponents.CUSTOM_NAME) || stack.isEnchanted() || FoundQuality.gear(stack) && FoundQuality.has(stack);
	}

	/** Whether the player already sneak-used a smith with this piece in the last {@link #CONFIRM_TICKS}; if not, starts the wait. */
	public static boolean confirmed(ServerPlayer sp, ItemStack gear) {
		long now = sp.level().getGameTime();
		Pending last = PENDING.remove(sp.getUUID());
		if (last != null && last.item() == gear.getItem() && now - last.at() <= CONFIRM_TICKS) {
			return true;
		}
		PENDING.put(sp.getUUID(), new Pending(gear.getItem(), now));
		return false;
	}

	/** Whether the player can pay the smith's {@link #FEE} (an emerald held in the off hand goes first); {@code take} pays it. */
	private static boolean paid(ServerPlayer sp, boolean take) {
		if (sp.isCreative()) {
			return true;
		}
		ItemStack off = sp.getOffhandItem();
		int inHand = off.is(Items.EMERALD) ? Math.min(FEE, off.getCount()) : 0;
		if (!take) {
			return inHand >= FEE || Artificers.has(sp, Items.EMERALD, FEE - inHand);
		}
		if (inHand > 0) {
			off.shrink(inHand);
		}
		return inHand >= FEE || Artificers.take(sp, Items.EMERALD, FEE - inHand);
	}

	/** One of what repairs {@code stack} at an anvil (empty when nothing does). */
	static ItemStack repairMaterial(ItemStack stack) {
		Repairable repairable = stack.get(DataComponents.REPAIRABLE);
		if (repairable == null) {
			return ItemStack.EMPTY;
		}
		return repairable.items().stream().findFirst().map(h -> new ItemStack(h.value())).orElse(ItemStack.EMPTY);
	}

	private record Pending(Item item, long at) {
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
