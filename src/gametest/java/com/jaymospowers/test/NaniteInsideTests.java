package com.jaymospowers.test;

import com.jaymoskitchen.corpse.PlayerCorpses;
import com.jaymospowers.power.arsenal.Summoned;
import com.jaymospowers.power.nanite.block.NaniteCocoonBlockEntity;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.Inside;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.InsideLook;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.NanoTools;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import com.jaymospowers.power.nanite.server.CocoonServer;
import com.jaymospowers.power.nanite.server.InsideHand;
import com.jaymospowers.power.nanite.server.InsideServer;
import com.jaymospowers.power.nanite.server.PocketServer;
import com.jaymospowers.power.nanite.server.SuitEnchanting;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;

/** Game tests for taking things into your nanites: in, out, formed in a hand, used by the bare hand, the pocket, and dying with it all. */
public final class NaniteInsideTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void absorb(final ServerPlayer player) {
		NanoAttachments.set(player, NanoState.DEFAULT.withAbsorbed(true).withFeatures(NanoFeatures.ALL).withForm(NanoForm.HUMAN));
		NanoAttachments.setEnergy(player, EnergyRules.MAX);
	}

	/** A player in survival with every nanite power, standing here (they don't tick by themselves). */
	private static ServerPlayer host(final GameTestHelper helper, final BlockPos at) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "inside" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 spot = Vec3.atBottomCenterOf(helper.absolutePos(at));
		player.snapTo(spot.x, spot.y, spot.z, 0.0F, 0.0F);
		absorb(player);
		return player;
	}

	private static ServerPlayer host(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		return host(helper, new BlockPos(3, 1, 3));
	}

	private static ItemStack enchanted(final ServerPlayer player, final Item item, final ResourceKey<Enchantment> key, final int level) {
		final ItemStack stack = new ItemStack(item);
		final Holder<Enchantment> enchantment = player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
		stack.enchant(enchantment, level);
		return stack;
	}

	/** Holds this and has the nanites take it in. */
	private static void takeIn(final ServerPlayer player, final ItemStack stack) {
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		InsideServer.takeIn(player);
	}

	private static ItemStack inside(final ServerPlayer player, final InsideKind kind) {
		return Inside.of(player).get(kind);
	}

	private static int formed(final ServerPlayer player) {
		int count = 0;
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			count += InsideHand.is(player.getInventory().getItem(slot)) ? 1 : 0;
		}
		return count;
	}

	@GameTest
	public void takesInSwapsAndTakesOut(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		takeIn(player, new ItemStack(Items.IRON_SWORD));
		check(helper, inside(player, InsideKind.SWORD).is(Items.IRON_SWORD) && player.getMainHandItem().isEmpty(), "the sword went in");
		takeIn(player, new ItemStack(Items.NETHERITE_SWORD));
		check(helper, inside(player, InsideKind.SWORD).is(Items.NETHERITE_SWORD) && player.getMainHandItem().is(Items.IRON_SWORD), "swapped for the better one");
		InsideServer.takeOut(player, InsideKind.SWORD);
		check(helper, Inside.of(player).isEmpty() && player.getInventory().countItem(Items.NETHERITE_SWORD) == 1, "and out for real");
		takeIn(player, new ItemStack(Items.BREAD));
		check(helper, Inside.of(player).isEmpty() && player.getMainHandItem().is(Items.BREAD), "bread stays in the hand");
		// a full inventory: it stays in rather than dropping
		takeIn(player, new ItemStack(Items.IRON_PICKAXE));
		for (int slot = 0; slot < 36; slot++) {
			player.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
		}
		InsideServer.takeOut(player, InsideKind.PICKAXE);
		check(helper, inside(player, InsideKind.PICKAXE).is(Items.IRON_PICKAXE), "no room: it stays inside");
		helper.succeed();
	}

	@GameTest
	public void theKeyDoesWhatFits(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		InsideServer.key(player);
		check(helper, inside(player, InsideKind.SWORD).is(Items.IRON_SWORD) && player.getMainHandItem().isEmpty(), "holding a sword: in");
		InsideServer.key(player);
		check(helper, InsideHand.is(player.getMainHandItem()) && player.getMainHandItem().is(Items.IRON_SWORD), "empty handed: it forms");
		InsideServer.key(player);
		check(helper, player.getMainHandItem().isEmpty() && inside(player, InsideKind.SWORD).is(Items.IRON_SWORD) && InsideHand.out(player) == 0, "again: away");
		check(helper, !NanoAttachments.get(player).suited(), "never the suit meanwhile");
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD));
		InsideServer.key(player);
		check(helper, NanoAttachments.get(player).suited(), "holding bread: the suit, as ever");
		helper.succeed();
	}

	@GameTest
	public void aFormedSwordIsTheRealOne(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		takeIn(player, new ItemStack(Items.IRON_SWORD));
		InsideHand.form(player, InsideKind.SWORD);
		final ItemStack copy = player.getMainHandItem();
		check(helper, InsideHand.is(copy) && Summoned.is(copy) && InsideLook.of(player).out(InsideKind.SWORD), "formed, and shown as out");
		check(helper, InsideKind.of(copy) == null && inside(player, InsideKind.SWORD).is(Items.IRON_SWORD), "a copy can't be taken in as another");
		copy.hurtAndBreak(5, player, InteractionHand.MAIN_HAND);
		InsideHand.tick(player);
		check(helper, inside(player, InsideKind.SWORD).getDamageValue() == 5 && !InsideHand.is(inside(player, InsideKind.SWORD)), "the real one wears with it: %s",
			inside(player, InsideKind.SWORD).getDamageValue());
		// another slot in hand: it goes back in
		player.getInventory().setSelectedSlot(4);
		InsideHand.tick(player);
		check(helper, formed(player) == 0 && !InsideLook.of(player).out(InsideKind.SWORD) && inside(player, InsideKind.SWORD).getDamageValue() == 5, "scrolled off: away");
		// one for the other
		takeIn(player, new ItemStack(Items.IRON_AXE));
		InsideHand.form(player, InsideKind.SWORD);
		InsideHand.form(player, InsideKind.AXE);
		check(helper, formed(player) == 1 && player.getMainHandItem().is(Items.IRON_AXE), "one in the hand at a time: %s", formed(player));
		// a shield goes on the free arm beside it
		player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
		InsideHand.recallAll(player);
		InsideServer.takeIn(player);
		check(helper, inside(player, InsideKind.SHIELD).is(Items.SHIELD), "taken from the other hand, the main one empty");
		InsideHand.form(player, InsideKind.SWORD);
		InsideHand.form(player, InsideKind.SHIELD);
		check(helper, player.getMainHandItem().is(Items.IRON_SWORD) && player.getOffhandItem().is(Items.SHIELD) && formed(player) == 2, "sword and shield");
		helper.succeed();
	}

	@GameTest
	public void theLastUseIsNeverSpent(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		final ItemStack sword = new ItemStack(Items.IRON_SWORD);
		final int swordMax = sword.getMaxDamage();
		sword.setDamageValue(swordMax - 3);
		takeIn(player, sword);
		InsideHand.form(player, InsideKind.SWORD);
		player.getMainHandItem().hurtAndBreak(2, player, InteractionHand.MAIN_HAND);
		InsideHand.tick(player);
		check(helper, formed(player) == 0 && inside(player, InsideKind.SWORD).getDamageValue() == swordMax - 1, "worn out, it goes back in whole");
		InsideHand.form(player, InsideKind.SWORD);
		check(helper, player.getMainHandItem().isEmpty(), "and doesn't form until it's mended");
		check(helper, NanoTools.carriedSword(player).isEmpty(), "nor does the bare hand use it");
		// broken in one blow
		final ItemStack axe = new ItemStack(Items.IRON_AXE);
		final int axeMax = axe.getMaxDamage();
		axe.setDamageValue(axeMax - 2);
		takeIn(player, axe);
		InsideHand.form(player, InsideKind.AXE);
		player.getMainHandItem().hurtAndBreak(4, player, InteractionHand.MAIN_HAND);
		InsideHand.tick(player);
		check(helper, formed(player) == 0 && inside(player, InsideKind.AXE).getDamageValue() == axeMax - 1, "a blow that breaks the copy leaves the real one its last use");
		helper.succeed();
	}

	@GameTest
	public void droppedItComesHome(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		takeIn(player, new ItemStack(Items.IRON_SWORD));
		InsideHand.form(player, InsideKind.SWORD);
		final ItemStack copy = player.getMainHandItem().copy();
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		final Vec3 at = player.position().add(1.0, 0.5, 0.0);
		final ItemEntity item = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, copy);
		helper.getLevel().addFreshEntity(item);
		InsideHand.tick(player);
		check(helper, InsideHand.out(player) == 0 && inside(player, InsideKind.SWORD).is(Items.IRON_SWORD), "it's inside again");
		helper.succeedWhen(() -> check(helper, item.isRemoved(), "and nothing lies on the ground"));
	}

	@GameTest
	public void aThrownTridentComesHome(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		takeIn(player, new ItemStack(Items.TRIDENT));
		InsideHand.form(player, InsideKind.TRIDENT);
		player.setXRot(60.0F);
		final ItemStack copy = player.getMainHandItem();
		copy.getItem().releaseUsing(copy, helper.getLevel(), player, copy.getUseDuration(player) - 20);
		check(helper, player.getMainHandItem().isEmpty(), "thrown");
		final List<ThrownTrident> flying = helper.getLevel().getEntitiesOfClass(ThrownTrident.class, player.getBoundingBox().inflate(6.0), t -> t.getOwner() == player);
		check(helper, flying.size() == 1 && InsideLook.of(player).out(InsideKind.TRIDENT), "one in the air, and shown as out: %s", flying.size());
		InsideHand.form(player, InsideKind.TRIDENT);
		check(helper, player.getMainHandItem().isEmpty(), "no second one while it's out");
		// (all in one go: a player who isn't really in the game would be tidied away between ticks)
		int ticks = 0;
		while (!flying.getFirst().isRemoved() && ticks++ < 250) {
			flying.getFirst().tick();
			InsideHand.tick(player);
		}
		check(helper, flying.getFirst().isRemoved() && InsideHand.out(player) == 0 && ticks < 100, "it streams home soon after landing: %s", ticks);
		check(helper, inside(player, InsideKind.TRIDENT).is(Items.TRIDENT) && !Summoned.is(inside(player, InsideKind.TRIDENT)), "and is the real one inside");
		helper.succeed();
	}

	@GameTest
	public void enchantmentsAreLent(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		final Holder<Enchantment> looting = player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING);
		final ItemStack sword = enchanted(player, Items.IRON_SWORD, Enchantments.LOOTING, 3);
		takeIn(player, sword);
		check(helper, SuitEnchants.active(player, SuitEnchants.Part.HANDS).getLevel(looting) == 3, "Looting III on the hand while it's inside");
		check(helper, SuitEnchants.of(player).getLevel(looting) == 0, "lent, not soaked up");
		check(helper, SuitEnchants.lender(player, looting).is(Items.IRON_SWORD), "and by the sword");
		InsideServer.takeOut(player, InsideKind.SWORD);
		check(helper, SuitEnchants.active(player, SuitEnchants.Part.HANDS).getLevel(looting) == 0, "gone with the sword");
		helper.succeed();
	}

	@GameTest
	public void thePocketIsTheBox(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel();
		absorb(player);
		final ItemStack box = new ItemStack(Items.SHULKER_BOX);
		box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.EMERALD, 7))));
		takeIn(player, box);
		check(helper, inside(player, InsideKind.SHULKER_BOX).is(Items.SHULKER_BOX), "the box went in");
		check(helper, InsideLook.of(player).get(InsideKind.SHULKER_BOX).get(DataComponents.CONTAINER) == null
			|| InsideLook.of(player).get(InsideKind.SHULKER_BOX).get(DataComponents.CONTAINER).nonEmptyItemCopyStream().findAny().isEmpty(), "nobody else sees what's in it");
		PocketServer.open(player);
		check(helper, PocketServer.isOpen(player) && player.containerMenu.getSlot(0).getItem().getCount() == 7, "open, with the emeralds in it");
		player.containerMenu.getSlot(1).set(new ItemStack(Items.DIAMOND, 3));
		check(helper, inside(player, InsideKind.SHULKER_BOX).get(DataComponents.CONTAINER).nonEmptyItemCopyStream().anyMatch(s -> s.is(Items.DIAMOND) && s.getCount() == 3),
			"what's put in goes into the box inside");
		check(helper, !player.containerMenu.getSlot(2).mayPlace(new ItemStack(Items.SHULKER_BOX)), "no boxes in boxes");
		InsideServer.takeOut(player, InsideKind.SHULKER_BOX);
		check(helper, !PocketServer.isOpen(player), "the box taken out: the pocket shuts");
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void theNanitesCarryItOut(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		takeIn(player, new ItemStack(Items.IRON_SWORD));
		ItemStack nanites = SuitEnchanting.expelled(player);
		check(helper, Inside.of(player).isEmpty() && player.getInventory().countItem(Items.IRON_SWORD) == 1 && !InsideServer.carries(nanites), "out they come: the sword too");
		player.getInventory().clearContent();
		takeIn(player, new ItemStack(Items.IRON_SWORD));
		InsideServer.keep(player, true);
		nanites = SuitEnchanting.expelled(player);
		check(helper, InsideServer.carried(nanites).size() == 1 && player.getInventory().countItem(Items.IRON_SWORD) == 0, "kept with them on the item");
		check(helper, !PocketServer.fits(nanites) && nanites.getMaxStackSize() == 1, "which goes in no box and doesn't stack");
		SuitEnchanting.absorbed(player, nanites);
		check(helper, inside(player, InsideKind.SWORD).is(Items.IRON_SWORD) && !InsideServer.carries(nanites), "and back in with them");
		helper.succeed();
	}

	@GameTest
	public void dyingWearsThemATenth(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		takeIn(player, new ItemStack(Items.DIAMOND_PICKAXE));
		takeIn(player, enchanted(player, Items.IRON_SWORD, Enchantments.VANISHING_CURSE, 1));
		final ItemStack box = new ItemStack(Items.SHULKER_BOX);
		box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.EMERALD, 7))));
		takeIn(player, box);
		InsideHand.form(player, InsideKind.PICKAXE);
		player.setHealth(0.0F);
		player.die(player.damageSources().generic());
		PlayerCorpses.spawn(player);
		final int max = new ItemStack(Items.DIAMOND_PICKAXE).getMaxDamage();
		check(helper, inside(player, InsideKind.PICKAXE).getDamageValue() == max / 10, "the pickaxe stays in, a tenth worn: %s", inside(player, InsideKind.PICKAXE).getDamageValue());
		check(helper, !Inside.of(player).has(InsideKind.SWORD) && !Inside.of(player).has(InsideKind.SHULKER_BOX), "the cursed sword's gone, and the box is out");
		check(helper, CocoonServer.of(player.level().getServer(), player.getUUID()).size() == 1, "a cocoon");
		final BlockPos pos = CocoonServer.of(player.level().getServer(), player.getUUID()).getFirst().pos();
		check(helper, helper.getLevel().getBlockEntity(pos) instanceof NaniteCocoonBlockEntity cocoon && cocoon.stacks() == 1, "with the box in it, and no copies");
		player.setHealth(20.0F);
		CocoonServer.use(helper.getLevel(), pos, player);
		check(helper, player.getInventory().countItem(Items.SHULKER_BOX) == 1 && formed(player) == 0, "and it comes back");
		helper.succeed();
	}

	@GameTest
	public void withoutACocoonTheBoxIsOnTheBody(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		NanoAttachments.set(player, NanoAttachments.get(player).withFeatures(NanoFeatures.ALL & ~NanoFeatures.COCOON));
		takeIn(player, new ItemStack(Items.SHULKER_BOX));
		player.setHealth(0.0F);
		player.die(player.damageSources().generic());
		final PlayerCorpses.Holder holder = (PlayerCorpses.Holder) player;
		check(helper, holder.jaymoskitchen$hotbar().stream().anyMatch(s -> s.is(Items.SHULKER_BOX))
			|| !helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3.0), i -> i.getItem().is(Items.SHULKER_BOX)).isEmpty(),
			"the box is on the body, or beside it");
		helper.succeed();
	}

	@GameTest
	public void keptInventoriesKeepItAll(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		takeIn(player, new ItemStack(Items.IRON_SWORD));
		takeIn(player, new ItemStack(Items.SHULKER_BOX));
		final var server = helper.getLevel().getServer();
		helper.getLevel().getGameRules().set(GameRules.KEEP_INVENTORY, true, server);
		try {
			InsideServer.dying(player);
		} finally {
			helper.getLevel().getGameRules().set(GameRules.KEEP_INVENTORY, false, server);
		}
		check(helper, inside(player, InsideKind.SWORD).getDamageValue() == 0 && Inside.of(player).has(InsideKind.SHULKER_BOX), "nothing worn, nothing out");
		helper.succeed();
	}

	@GameTest
	public void mendingReachesInside(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		final ItemStack sword = enchanted(player, Items.IRON_SWORD, Enchantments.MENDING, 1);
		sword.setDamageValue(50);
		takeIn(player, sword);
		final int left = InsideServer.mendWithExperience(player, 10);
		check(helper, inside(player, InsideKind.SWORD).getDamageValue() == 30 && left == 0, "ten points mend twenty: %s worn, %s left",
			inside(player, InsideKind.SWORD).getDamageValue(), left);
		helper.succeed();
	}

	@GameTest
	public void noHandsNoTools(final GameTestHelper helper) {
		final ServerPlayer player = host(helper);
		takeIn(player, new ItemStack(Items.IRON_SWORD));
		InsideHand.form(player, InsideKind.SWORD);
		NanoAttachments.set(player, NanoAttachments.get(player).withForm(NanoForm.SWARM));
		InsideHand.tick(player);
		check(helper, formed(player) == 0 && inside(player, InsideKind.SWORD).is(Items.IRON_SWORD), "a swarm holds nothing: back in it goes");
		NanoAttachments.set(player, NanoAttachments.get(player).withAbsorbed(false).withForm(NanoForm.HUMAN));
		takeIn(player, new ItemStack(Items.IRON_AXE));
		check(helper, player.getMainHandItem().is(Items.IRON_AXE), "and without nanites nothing goes in");
		helper.succeed();
	}
}
