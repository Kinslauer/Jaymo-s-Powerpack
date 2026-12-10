package com.jaymospowers.test.nanite;

import java.util.Locale;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/**
 * Suit enchantments (NANOTECH_ONLY=enchants): soaking books in with the suit key (and what it refuses), what each
 * enchantment does on which piece, real armor taking a piece's place, the suit off and on, taking the nanites out and
 * absorbing them again, and the anvil, the enchanting table and the crafting table.
 */
@SuppressWarnings("UnstableApiUsage")
final class EnchantParts {
	private EnchantParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	private static final int X = HandParts.HAND_X - 30;

	private static Holder<Enchantment> holder(final MinecraftServer server, final ResourceKey<Enchantment> key) {
		return server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
	}

	/** An enchanted book with these enchantments (pairs: key, level). */
	static ItemStack book(final MinecraftServer server, final Object... pairs) {
		final ItemEnchantments.Mutable stored = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		for (int i = 0; i < pairs.length; i += 2) {
			@SuppressWarnings("unchecked")
			final ResourceKey<Enchantment> key = (ResourceKey<Enchantment>) pairs[i];
			stored.set(holder(server, key), (Integer) pairs[i + 1]);
		}
		final ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
		book.set(DataComponents.STORED_ENCHANTMENTS, stored.toImmutable());
		return book;
	}

	private static ServerPlayer player(final MinecraftServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	private static String names(final ItemEnchantments enchantments) {
		final StringBuilder text = new StringBuilder();
		for (var entry : enchantments.entrySet()) {
			text.append(text.isEmpty() ? "" : ", ").append(Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString());
		}
		return text.isEmpty() ? "none" : text.toString();
	}

	/** The suit's enchantments, what's on each piece, the body numbers they change, and protection against a few kinds of harm. */
	private static void log(final TestServerContext server, final String when) {
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			final StringBuilder pieces = new StringBuilder();
			for (EquipmentSlot slot : SuitEnchants.PIECES) {
				final ItemStack piece = SuitEnchants.piece(p, slot);
				pieces.append(' ').append(slot.getName()).append('=').append(piece == null ? "-" : names(SuitEnchants.of(piece)));
			}
			final var sources = p.damageSources();
			System.out.printf(Locale.ROOT, "[nanotech-test] enchants: %s: suit %s; suit has [%s]; pieces:%s%n", when,
				NanoAttachments.get(p).suited() ? "on" : "off", names(SuitEnchants.of(p)), pieces);
			System.out.printf(Locale.ROOT,
				"[nanotech-test] enchants: %s: protection against a hit %.0f, a fall %.0f, fire %.0f, an explosion %.0f, an arrow %.0f; "
					+ "oxygen bonus %.1f, sneaking speed %.2f, water movement %.2f, underwater digging %.2f, burning time %.2f, "
					+ "explosion knockback resistance %.2f, armor %.1f%n", when,
				EnchantmentHelper.getDamageProtection(p.level(), p, sources.generic()),
				EnchantmentHelper.getDamageProtection(p.level(), p, sources.fall()),
				EnchantmentHelper.getDamageProtection(p.level(), p, sources.inFire()),
				EnchantmentHelper.getDamageProtection(p.level(), p, sources.explosion(null, null)),
				EnchantmentHelper.getDamageProtection(p.level(), p, sources.arrow(null, null)),
				p.getAttributeValue(Attributes.OXYGEN_BONUS), p.getAttributeValue(Attributes.SNEAKING_SPEED),
				p.getAttributeValue(Attributes.WATER_MOVEMENT_EFFICIENCY), p.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED),
				p.getAttributeValue(Attributes.BURNING_TIME), p.getAttributeValue(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE),
				p.getAttributeValue(Attributes.ARMOR));
		});
	}

	/** Puts the book in the main hand, presses the suit key, and logs what happened (what the book has left, if anything). */
	private static void soak(final ClientGameTestContext context, final TestServerContext server, final String what, final Object... pairs) {
		server.runOnServer(s -> player(s).setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, book(s, pairs)));
		context.waitTicks(3);
		context.runOnClient(client -> System.out.printf("[nanotech-test] enchants: holding %s: the hint says %s%n", what,
			com.jaymospowers.client.power.nanite.look.ControlHints.describe(client.player)));
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		context.waitTicks(4);
		server.runOnServer(s -> {
			final ItemStack held = player(s).getMainHandItem();
			System.out.printf("[nanotech-test] enchants: soaked %s: the book %s%n", what,
				held.isEmpty() ? "is used up" : "keeps " + names(held.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY)));
		});
		context.runOnClient(client -> {
			final net.minecraft.network.chat.Component shown = ((com.jaymospowers.client.power.nanite.mixin.HudAccessor) client.gui.hud).nanotech$getOverlayMessage();
			System.out.printf("[nanotech-test] enchants: on screen: %s%n", shown == null ? "-" : shown.getString());
		});
	}

	/** Opens the inventory with the mouse over the first stack of this item, and takes a picture (its tooltip showing). */
	private static void tooltipShot(final ClientGameTestContext context, final net.minecraft.world.item.Item item, final String name) {
		context.runOnClient(client -> client.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(client.player)));
		context.waitTicks(5);
		final double[] at = context.computeOnClient(client -> {
			if (!(client.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen)) {
				return null;
			}
			try {
				final java.lang.reflect.Field leftField = net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class.getDeclaredField("leftPos");
				final java.lang.reflect.Field topField = net.minecraft.client.gui.screens.inventory.AbstractContainerScreen.class.getDeclaredField("topPos");
				leftField.setAccessible(true);
				topField.setAccessible(true);
				final int left = leftField.getInt(screen);
				final int top = topField.getInt(screen);
				for (net.minecraft.world.inventory.Slot slot : screen.getMenu().slots) {
					if (slot.getItem().is(item)) {
						final double scale = client.getWindow().getGuiScale();
						return new double[] {(left + slot.x + 8) * scale, (top + slot.y + 8) * scale};
					}
				}
			} catch (ReflectiveOperationException e) {
				System.out.println("[nanotech-test] enchants: couldn't find the slot: " + e);
			}
			return null;
		});
		if (at != null) {
			context.getInput().setCursorPos(at[0], at[1]);
			context.waitTicks(5);
		}
		ActionScreenshots.snap(context, name);
		context.runOnClient(client -> client.gui.setScreen(null));
		context.waitTicks(3);
	}

	static void enchants(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("fill " + (X - 6) + " " + (GROUND - 3) + " -6 " + (X + 6) + " " + (GROUND - 1) + " 8 minecraft:grass_block");
		server.runCommand("fill " + (X - 6) + " " + GROUND + " -6 " + (X + 6) + " " + (GROUND + 6) + " 8 minecraft:air");
		server.runCommand("clear @a");
		server.runCommand("effect clear @a");
		server.runCommand("gamemode survival @a");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X + 0.5, GROUND, 0.5));
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, true);
		});
		context.waitTicks(10);
		server.runOnServer(s -> SuitEnchants.set(player(s), ItemEnchantments.EMPTY));
		// suit on, nothing on it yet
		if (!context.computeOnClient(client -> NanoAttachments.get(client.player).suited())) {
			context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
			context.waitTicks(25);
		}
		log(server, "suited, no enchantments");

		// 1. Protection IV, soaked in with the suit key: filmed from the front
		FixedCamera.set(X + 0.5 + 0.9, GROUND + 1.3, 0.5 + 2.7, 162.0F, 6.0F);
		server.runOnServer(s -> player(s).setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, book(s, Enchantments.PROTECTION, 4)));
		context.waitTicks(5);
		ActionScreenshots.snap(context, "enchants-holding-book");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		for (int frame = 0; frame < 14; frame++) {
			ActionScreenshots.snap(context, String.format("clip-enchants-soak-%02d", frame));
		}
		log(server, "after Protection IV");
		// the hits it takes: a 10-point hit, before and after
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			p.setHealth(20.0F);
			p.hurtServer(p.level(), p.damageSources().generic(), 10.0F);
			System.out.printf(Locale.ROOT, "[nanotech-test] enchants: a 10-point hit with Protection IV on the suit left %.2f health (lost %.2f)%n",
				p.getHealth(), 20.0F - p.getHealth());
			p.setHealth(20.0F);
		});

		// 2. what it won't take: Fire Protection (clashes with Protection), Protection IV again (no better), Sharpness, Mending
		soak(context, server, "Fire Protection III", Enchantments.FIRE_PROTECTION, 3);
		soak(context, server, "Protection IV again", Enchantments.PROTECTION, 4);
		soak(context, server, "Sharpness V", Enchantments.SHARPNESS, 5);
		soak(context, server, "Mending", Enchantments.MENDING, 1);
		// 3. a book with two: Respiration III goes in, Unbreaking III stays on the book
		soak(context, server, "Respiration III and Unbreaking III", Enchantments.RESPIRATION, 3, Enchantments.UNBREAKING, 3);
		soak(context, server, "Swift Sneak III", Enchantments.SWIFT_SNEAK, 3);
		soak(context, server, "Feather Falling IV", Enchantments.FEATHER_FALLING, 4);
		soak(context, server, "Depth Strider II", Enchantments.DEPTH_STRIDER, 2);
		soak(context, server, "Depth Strider II again (goes up to III)", Enchantments.DEPTH_STRIDER, 2);
		soak(context, server, "Frost Walker II (clashes with Depth Strider)", Enchantments.FROST_WALKER, 2);
		soak(context, server, "Thorns III and Aqua Affinity", Enchantments.THORNS, 3, Enchantments.AQUA_AFFINITY, 1);
		log(server, "everything soaked in");
		server.runOnServer(s -> {
			System.out.println("[nanotech-test] enchants: listed by piece:");
			for (net.minecraft.network.chat.Component line : SuitEnchants.describe(SuitEnchants.of(player(s)))) {
				System.out.println("[nanotech-test] enchants:   " + line.getString());
			}
		});

		// 4. real armor takes a piece's place: diamond boots (the nanite boots' Feather Falling and Depth Strider go)
		server.runCommand("item replace entity @a armor.feet with minecraft:diamond_boots");
		context.waitTicks(4);
		log(server, "wearing real diamond boots");
		server.runCommand("item replace entity @a armor.feet with minecraft:air");
		context.waitTicks(4);
		log(server, "boots off again");

		// 4b. an elytra isn't armor: the nanite chestplate is built under it, and its enchantments still count (with the elytra's own)
		server.runOnServer(s -> {
			final ItemStack elytra = new ItemStack(Items.ELYTRA);
			elytra.enchant(holder(s, Enchantments.UNBREAKING), 3);
			player(s).setItemSlot(EquipmentSlot.CHEST, elytra);
		});
		context.waitTicks(4);
		log(server, "wearing an elytra (Unbreaking III)");
		server.runOnServer(s -> player(s).setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY));
		context.waitTicks(4);

		// 5. the suit off and on again
		server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		context.waitTicks(25);
		log(server, "suit off");
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		context.waitTicks(25);
		log(server, "suit on again");
		FixedCamera.set(X + 0.5 + 0.9, GROUND + 1.3, 0.5 + 2.7, 162.0F, 6.0F);
		context.waitTicks(3);
		ActionScreenshots.snap(context, "enchants-suit-front");
		// the enchanted pieces' shimmer: a band of violet light passing over them every few seconds
		for (int frame = 0; frame < 30; frame++) {
			context.waitTicks(1);
			ActionScreenshots.snap(context, String.format("clip-enchants-glint-%02d", frame));
		}

		// the cube look switched off: the nanite pieces drawn plain, glinting the game's own way
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.enabled = false);
		context.waitTicks(3);
		ActionScreenshots.snap(context, "enchants-plain-look");
		context.runOnClient(client -> com.jaymospowers.client.power.nanite.NanoSettings.enabled = true);
		context.waitTicks(3);

		// 6. taking the nanites out: the Nanites item carries it all; its tooltip lists it by piece
		context.runOnClient(client -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
			new com.jaymospowers.power.nanite.net.NanoPayloads.Action(com.jaymospowers.power.nanite.net.NanoPayloads.Action.EXPEL)));
		context.waitTicks(10);
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
				final ItemStack stack = p.getInventory().getItem(i);
				if (stack.is(com.jaymospowers.power.nanite.item.NanoItems.NANITES)) {
					System.out.printf("[nanotech-test] enchants: nanites taken out (slot %d): carries %s; the suit has %s; absorbed %s%n", i,
						names(SuitEnchants.of(stack)), names(SuitEnchants.of(p)), NanoAttachments.get(p).absorbed());
				}
			}
		});
		context.runOnClient(client -> {
			for (int i = 0; i < client.player.getInventory().getContainerSize(); i++) {
				final ItemStack stack = client.player.getInventory().getItem(i);
				if (stack.is(com.jaymospowers.power.nanite.item.NanoItems.NANITES)) {
					for (net.minecraft.network.chat.Component line : stack.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(client.level),
						client.player, net.minecraft.world.item.TooltipFlag.NORMAL)) {
						System.out.println("[nanotech-test] enchants: tooltip: " + line.getString());
					}
					// show it: the inventory open, the mouse over the nanites
					client.player.getInventory().setSelectedSlot(i < 9 ? i : 0);
				}
			}
		});
		tooltipShot(context, com.jaymospowers.power.nanite.item.NanoItems.NANITES, "enchants-tooltip");

		// 7. absorbing them again: it's all back in the suit
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
				final ItemStack stack = p.getInventory().getItem(i);
				if (stack.is(com.jaymospowers.power.nanite.item.NanoItems.NANITES)) {
					p.getInventory().setItem(i, ItemStack.EMPTY);
					p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
					stack.getItem().use(p.level(), p, net.minecraft.world.InteractionHand.MAIN_HAND);
					break;
				}
			}
		});
		context.waitTicks(5);
		log(server, "absorbed again (suit off after taking them out)");

		// 8. the anvil: Nanites and a Thorns book; a stack of two gets nothing
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			for (int count : new int[] {1, 2}) {
				final net.minecraft.world.inventory.AnvilMenu anvil = new net.minecraft.world.inventory.AnvilMenu(0, p.getInventory(),
					net.minecraft.world.inventory.ContainerLevelAccess.create(p.level(), p.blockPosition()));
				anvil.getSlot(0).set(new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.NANITES, count));
				anvil.getSlot(1).set(book(s, Enchantments.THORNS, 3, Enchantments.SHARPNESS, 2));
				anvil.createResult();
				final ItemStack result = anvil.getSlot(2).getItem();
				System.out.printf("[nanotech-test] enchants: anvil, %d nanites + Thorns III and Sharpness II: %s (cost %d)%n", count,
					result.isEmpty() ? "nothing" : result.getCount() + " nanites with " + names(SuitEnchants.of(result)), anvil.getCost());
				anvil.getSlot(0).set(ItemStack.EMPTY);
				anvil.getSlot(1).set(ItemStack.EMPTY);
			}
		});

		// 9. the enchanting table: one Nanites gets offers, a stack of two doesn't
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			for (int count : new int[] {1, 2}) {
				final net.minecraft.world.inventory.EnchantmentMenu table = new net.minecraft.world.inventory.EnchantmentMenu(0, p.getInventory(),
					net.minecraft.world.inventory.ContainerLevelAccess.create(p.level(), p.blockPosition()));
				table.getSlot(0).set(new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.NANITES, count));
				table.slotsChanged(table.getSlot(0).container);
				System.out.printf("[nanotech-test] enchants: enchanting table with %d nanites: level costs %d %d %d, first offer %s%n", count,
					table.costs[0], table.costs[1], table.costs[2], table.enchantClue[0] < 0 ? "none"
						: Enchantment.getFullname(s.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).asHolderIdMap().byId(table.enchantClue[0]),
							table.levelClue[0]).getString());
				table.getSlot(0).set(ItemStack.EMPTY);
			}
		});

		// 10. the crafting table: Nanites and two books (Protection III and Respiration II + Mending); Mending stays on its book
		server.runOnServer(s -> {
			final java.util.List<ItemStack> grid = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
			grid.set(4, new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.NANITES, 3));
			grid.set(0, book(s, Enchantments.PROTECTION, 3));
			grid.set(8, book(s, Enchantments.RESPIRATION, 2, Enchantments.MENDING, 1));
			final net.minecraft.world.item.crafting.CraftingInput input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid);
			final var recipe = s.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, s.overworld());
			if (recipe.isEmpty()) {
				System.out.println("[nanotech-test] enchants: crafting table: no recipe matched");
			} else {
				final ItemStack result = recipe.get().value().assemble(input);
				final var remaining = recipe.get().value().getRemainingItems(input);
				final StringBuilder left = new StringBuilder();
				for (ItemStack r : remaining) {
					if (!r.isEmpty()) {
						left.append(left.isEmpty() ? "" : "; ").append(r.getHoverName().getString()).append(" with ")
							.append(names(r.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY)));
					}
				}
				System.out.printf("[nanotech-test] enchants: crafting table (%s): %d nanites with %s; left in the grid: %s%n", recipe.get().id(),
					result.getCount(), names(SuitEnchants.of(result)), left.isEmpty() ? "nothing" : left);
			}
			// Nanites with something else: no recipe
			grid.set(2, new ItemStack(Items.STICK));
			System.out.println("[nanotech-test] enchants: crafting table with a stick in too: "
				+ (s.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,
					net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid), s.overworld()).isPresent() ? "matched (wrong)" : "no recipe (right)"));
		});

		// 11. first person: soaking a book in
		FixedCamera.active = false;
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		context.waitTicks(25);
		server.runOnServer(s -> player(s).setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, book(s, Enchantments.SOUL_SPEED, 3)));
		context.waitTicks(5);
		context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
		for (int frame = 0; frame < 10; frame++) {
			ActionScreenshots.snap(context, String.format("clip-enchants-first-%02d", frame));
		}
		log(server, "end");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
		server.runCommand("clear @a");
		server.runOnServer(s -> SuitEnchants.set(player(s), ItemEnchantments.EMPTY));
		FixedCamera.active = false;
	}
}
