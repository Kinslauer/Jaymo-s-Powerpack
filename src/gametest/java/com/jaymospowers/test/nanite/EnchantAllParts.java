package com.jaymospowers.test.nanite;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Every suit enchantment at work (NANOTECH_ONLY=enchall): what the suit takes and what it turns away, clashing ones kept
 * and switched in the power wheel, and what each does on its part of you: the hands (digging speed, Fortune, Silk Touch,
 * the blade's damage, fire, knockback, sweep, Looting, a borrowed tool's wear and mending), the superhero landing
 * (Density, Breach, Wind Burst) and the kinetic blast (Power, Punch, Flame, Channeling, Quick Charge, Multishot,
 * Piercing); the armor still switching; the anvil, the enchanting table and the crafting table; out and back in.
 */
@SuppressWarnings("UnstableApiUsage")
final class EnchantAllParts {
	private EnchantAllParts() {
	}

	private static final int GROUND = ActionScreenshots.GROUND;
	private static final int X = HandParts.HAND_X - 100;

	private static ServerPlayer player(final MinecraftServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	private static Holder<Enchantment> holder(final MinecraftServer server, final ResourceKey<Enchantment> key) {
		return server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
	}

	private static ItemEnchantments enchantments(final MinecraftServer server, final Object... pairs) {
		final ItemEnchantments.Mutable all = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		for (int i = 0; i < pairs.length; i += 2) {
			@SuppressWarnings("unchecked")
			final ResourceKey<Enchantment> key = (ResourceKey<Enchantment>) pairs[i];
			all.set(holder(server, key), (Integer) pairs[i + 1]);
		}
		return all.toImmutable();
	}

	/** The suit has just these, all on. */
	private static void suit(final TestServerContext server, final Object... pairs) {
		server.runOnServer(s -> {
			SuitEnchants.setOff(player(s), List.of());
			SuitEnchants.set(player(s), enchantments(s, pairs));
		});
	}

	private static String names(final ItemEnchantments enchantments, final List<Holder<Enchantment>> off) {
		final StringBuilder text = new StringBuilder();
		for (var entry : enchantments.entrySet()) {
			text.append(text.isEmpty() ? "" : ", ").append(Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString());
			for (Holder<Enchantment> one : off) {
				if (SuitEnchants.same(one, entry.getKey())) {
					text.append(" (off)");
				}
			}
		}
		return text.isEmpty() ? "none" : text.toString();
	}

	private static void log(final String text, final Object... args) {
		System.out.printf(Locale.ROOT, "[nanotech-test] enchall: " + text + "%n", args);
	}

	private static void logSuit(final TestServerContext server, final String when) {
		server.runOnServer(s -> log("%s: the suit has [%s]", when, names(SuitEnchants.of(player(s)), SuitEnchants.off(player(s)))));
	}

	private static void clear(final TestServerContext server) {
		server.runCommand("kill @e[type=!player]");
		server.runCommand("fill " + (X - 14) + " " + (GROUND - 3) + " -14 " + (X + 14) + " " + (GROUND - 1) + " 22 minecraft:stone");
		server.runCommand("fill " + (X - 14) + " " + GROUND + " -14 " + (X + 14) + " " + (GROUND + 12) + " 22 minecraft:air");
	}

	private static void home(final TestServerContext server) {
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 0 0", X + 0.5, GROUND, 0.5));
	}

	/** A zombie that stands still and has plenty of health, so hits can be measured. */
	private static void zombie(final TestServerContext server, final double dx, final double dz, final String tag, final String extra) {
		server.runCommand(String.format(Locale.ROOT, "summon minecraft:zombie %.2f %d %.2f {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"%s\"],"
			+ "attributes:[{id:\"minecraft:max_health\",base:200}],Health:200f%s}", X + 0.5 + dx, GROUND, 0.5 + dz, tag, extra));
	}

	private static List<LivingEntity> tagged(final MinecraftServer server, final String tag) {
		final List<LivingEntity> found = new ArrayList<>(player(server).level().getEntitiesOfClass(LivingEntity.class,
			new net.minecraft.world.phys.AABB(X - 20, GROUND - 4, -20, X + 20, GROUND + 20, 30), e -> e.entityTags().contains(tag)));
		found.sort(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player(server))));
		return found;
	}

	private static String health(final MinecraftServer server, final String tag) {
		final StringBuilder text = new StringBuilder();
		for (LivingEntity one : tagged(server, tag)) {
			text.append(text.isEmpty() ? "" : ", ").append(String.format(Locale.ROOT, "%.1f lost%s", one.getMaxHealth() - one.getHealth(),
				one.getRemainingFireTicks() > 0 ? " (burning)" : ""));
		}
		return text.isEmpty() ? "none there" : text.toString();
	}

	// ------------------------------------------------------------------ the parts

	static void all(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("gamemode survival @a");
		server.runCommand("clear @a");
		server.runCommand("effect clear @a");
		server.runCommand("effect give @a minecraft:resistance 1000 4 true");
		server.runCommand("gamerule spawn_monsters false");
		server.runCommand("gamerule advance_time false");
		server.runCommand("gamerule advance_weather false");
		server.runCommand("time set 18000");
		server.runCommand("weather clear");
		server.runCommand("nanoworld costs on");
		clear(server);
		home(server);
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, true);
		});
		context.waitTicks(20);
		suit(server);

		soaking(context, server);
		wheel(context, server);
		armor(context, server);
		hands(context, server);
		landing(context, server);
		blast(context, server);
		items(context, server);

		suit(server);
		server.runCommand("clear @a");
		server.runCommand("nanoworld costs on");
		server.runCommand("weather clear");
		server.runCommand("gamerule spawn_monsters true");
		context.runOnClient(client -> ActionScreenshots.setHud(client, false));
		clear(server);
	}

	/** Pictures of the wheel's enchantment pages, for showing (NANOTECH_ONLY=enchwheel): a suit with plenty on it, chat cleared. */
	static void wheelPictures(final ClientGameTestContext context, final TestServerContext server) {
		ActionScreenshots.setFormEverywhere(server, NanoForm.HUMAN);
		server.runCommand("gamemode survival @a");
		server.runCommand("time set 6000");
		server.runCommand("weather clear");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("fill " + (X - 14) + " " + (GROUND - 3) + " -14 " + (X + 14) + " " + (GROUND - 1) + " 22 minecraft:grass_block");
		server.runCommand("fill " + (X - 14) + " " + GROUND + " -14 " + (X + 14) + " " + (GROUND + 12) + " 22 minecraft:air");
		server.runCommand("clear @a");
		server.runCommand(String.format(Locale.ROOT, "tp @a %.1f %d %.1f 150 10", X + 0.5, GROUND, 0.5));
		suit(server, Enchantments.PROTECTION, 4, Enchantments.FIRE_PROTECTION, 3, Enchantments.FEATHER_FALLING, 4, Enchantments.RESPIRATION, 3,
			Enchantments.DEPTH_STRIDER, 3, Enchantments.EFFICIENCY, 5, Enchantments.FORTUNE, 3, Enchantments.SILK_TOUCH, 1, Enchantments.SHARPNESS, 5,
			Enchantments.SMITE, 5, Enchantments.FIRE_ASPECT, 2, Enchantments.LOOTING, 3, Enchantments.SWEEPING_EDGE, 3, Enchantments.MENDING, 1,
			Enchantments.DENSITY, 4, Enchantments.BREACH, 3, Enchantments.WIND_BURST, 2, Enchantments.POWER, 5, Enchantments.PUNCH, 2,
			Enchantments.FLAME, 1, Enchantments.CHANNELING, 1, Enchantments.MULTISHOT, 1, Enchantments.PIERCING, 4);
		server.runOnServer(s -> SuitEnchants.setOff(player(s), List.of(holder(s, Enchantments.FIRE_PROTECTION), holder(s, Enchantments.SILK_TOUCH),
			holder(s, Enchantments.SMITE), holder(s, Enchantments.BREACH), holder(s, Enchantments.PIERCING))));
		context.runOnClient(client -> {
			client.player.getInventory().setSelectedSlot(0);
			client.options.setCameraType(CameraType.FIRST_PERSON);
			ActionScreenshots.setHud(client, true);
			client.gui.hud.getChat().clearMessages(false);
		});
		if (!context.computeOnClient(client -> NanoAttachments.get(client.player).suited())) {
			context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
			context.waitTicks(25);
		}
		context.runOnClient(client -> client.gui.hud.getChat().clearMessages(false));
		context.waitTicks(10);
		context.getInput().setCursorPos(640, 360);
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(4);
		ActionScreenshots.snap(context, "enchwheel-powers");
		context.runOnClient(client -> {
			if (client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel) {
				wheel.showTab("Hands");
			}
		});
		context.waitTicks(2);
		ActionScreenshots.snap(context, "enchwheel-hands-page");
		final String[][] shots = {{"Hands", "Fire Aspect II", "hands-fire"}, {"Hands", "Smite V", "hands-smite"}, {"Armor", "Fire Protection III", "armor"},
			{"Landing", "Density IV", "landing"}, {"Blast", "Flame", "blast"}};
		for (String[] shot : shots) {
			context.runOnClient(client -> {
				if (client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel) {
					wheel.showTab(shot[0]);
				}
			});
			context.waitTicks(2);
			pointAt(context, shot[1]);
			context.waitTicks(2);
			ActionScreenshots.snap(context, "enchwheel-" + shot[2]);
		}
		context.getInput().setCursorPos(640, 360);
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(3);
		if (context.computeOnClient(client -> client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel)) {
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
			context.waitTicks(2);
		}
		suit(server);
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			ActionScreenshots.setHud(client, false);
		});
	}

	/** Books soaked in with the suit key (the real way): clashing ones kept switched off, the rest turned away. */
	private static void soaking(final ClientGameTestContext context, final TestServerContext server) {
		final Object[][] books = {
			{"Sharpness V", Enchantments.SHARPNESS, 5},
			{"Smite V (clashes with Sharpness)", Enchantments.SMITE, 5},
			{"Fortune III and Efficiency V", Enchantments.FORTUNE, 3, Enchantments.EFFICIENCY, 5},
			{"Silk Touch (clashes with Fortune)", Enchantments.SILK_TOUCH, 1},
			{"Fire Aspect II, Knockback II, Looting III", Enchantments.FIRE_ASPECT, 2, Enchantments.KNOCKBACK, 2, Enchantments.LOOTING, 3},
			{"Protection IV", Enchantments.PROTECTION, 4},
			{"Fire Protection IV (clashes with Protection)", Enchantments.FIRE_PROTECTION, 4},
			{"Density V and Wind Burst III", Enchantments.DENSITY, 5, Enchantments.WIND_BURST, 3},
			{"Power V and Flame", Enchantments.POWER, 5, Enchantments.FLAME, 1},
			{"Multishot and Piercing IV (they clash with each other)", Enchantments.MULTISHOT, 1, Enchantments.PIERCING, 4},
			{"Unbreaking III and Mending", Enchantments.UNBREAKING, 3, Enchantments.MENDING, 1},
			{"Infinity (nothing uses arrows)", Enchantments.INFINITY, 1},
			{"Loyalty III", Enchantments.LOYALTY, 3},
			{"Riptide III", Enchantments.RIPTIDE, 3},
			{"Lure III and Luck of the Sea III", Enchantments.LURE, 3, Enchantments.LUCK_OF_THE_SEA, 3},
			{"Lunge III", Enchantments.LUNGE, 3},
			{"Curse of Binding", Enchantments.BINDING_CURSE, 1},
			{"Sharpness V again (goes up? no: V is the top)", Enchantments.SHARPNESS, 5},
		};
		for (Object[] book : books) {
			final Object[] pairs = java.util.Arrays.copyOfRange(book, 1, book.length);
			server.runOnServer(s -> player(s).setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, EnchantParts.book(s, pairs)));
			context.waitTicks(3);
			context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
			context.waitTicks(4);
			server.runOnServer(s -> {
				final ItemStack held = player(s).getMainHandItem();
				log("soaked %s: the book %s", book[0], held.isEmpty() ? "is used up" : "keeps " + names(
					held.getOrDefault(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY), List.of()));
			});
			context.runOnClient(client -> {
				final net.minecraft.network.chat.Component shown = ((com.jaymospowers.client.power.nanite.mixin.HudAccessor) client.gui.hud).nanotech$getOverlayMessage();
				log("  on screen: %s", shown == null ? "-" : shown.getString());
			});
		}
		server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
		logSuit(server, "after the books");
		server.runOnServer(s -> {
			for (net.minecraft.network.chat.Component line : SuitEnchants.describe(SuitEnchants.of(player(s)), SuitEnchants.off(player(s)))) {
				log("  listed: %s", line.getString());
			}
		});
	}

	/** The wheel's pages: switching Smite on turns Sharpness off; pictures of each page. */
	private static void wheel(final ClientGameTestContext context, final TestServerContext server) {
		FixedCamera.active = false;
		context.getInput().holdKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(4);
		final List<String> tabs = context.computeOnClient(client -> client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel
			? wheel.tabNames() : List.of());
		log("the wheel's pages: %s", tabs);
		ActionScreenshots.snap(context, "enchall-wheel-powers");
		for (String tab : tabs) {
			if (tab.equals("Powers")) {
				continue;
			}
			context.runOnClient(client -> {
				if (client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel) {
					wheel.showTab(tab);
					log("page %s: %s", tab, wheel.names());
				}
			});
			context.waitTicks(2);
			ActionScreenshots.snap(context, "enchall-wheel-" + tab.toLowerCase(Locale.ROOT));
		}
		// point at Smite on the hands page, and click it: Sharpness goes off
		context.runOnClient(client -> {
			if (client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel) {
				wheel.showTab("Hands");
				log("Smite says: %s", wheel.describe("Smite V"));
			}
		});
		context.waitTicks(2);
		pointAt(context, "Smite V");
		ActionScreenshots.snap(context, "enchall-wheel-pointing-smite");
		context.runOnClient(client -> {
			if (client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel) {
				log("clicked Smite V: %s", wheel.click("Smite V"));
			}
		});
		context.waitTicks(6);
		logSuit(server, "after clicking Smite V");
		ActionScreenshots.snap(context, "enchall-wheel-smite-on");
		context.runOnClient(client -> {
			if (client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel) {
				log("Sharpness now says: %s", wheel.describe("Sharpness V"));
				wheel.click("Sharpness V");
			}
		});
		context.waitTicks(6);
		logSuit(server, "after clicking Sharpness V again");
		// letting go on one switches it too (and closes the wheel): Silk Touch, on the hands page
		pointAt(context, "Silk Touch");
		context.getInput().releaseKey(com.jaymospowers.client.power.nanite.NanoInput.WHEEL_KEY);
		context.waitTicks(6);
		logSuit(server, "after letting go on Silk Touch");
		log("the wheel is %s", context.computeOnClient(client -> client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel) ? "open" : "closed");
		// and back
		context.runOnClient(client -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.jaymospowers.power.nanite.net.NanoPayloads.SuitEnchant(
			client.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE), true)));
		context.waitTicks(5);
		logSuit(server, "after switching Fortune back on by message");
		// a message about one the suit doesn't have does nothing
		context.runOnClient(client -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.jaymospowers.power.nanite.net.NanoPayloads.SuitEnchant(
			client.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LURE), true)));
		context.waitTicks(5);
		logSuit(server, "after a message switching on Lure (not in the suit)");
		if (context.computeOnClient(client -> client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel)) {
			context.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
			context.waitTicks(2);
		}
	}

	private static void pointAt(final ClientGameTestContext context, final String name) {
		final double[] at = context.computeOnClient(client -> {
			if (client.gui.screen() instanceof com.jaymospowers.client.power.nanite.PowerWheel wheel) {
				final int[] center = wheel.slotCenter(name);
				if (center != null) {
					final double scale = client.getWindow().getGuiScale();
					return new double[] {center[0] * scale, center[1] * scale};
				}
			}
			return null;
		});
		if (at != null) {
			context.getInput().setCursorPos(at[0], at[1]);
			context.waitTicks(2);
		} else {
			log("couldn't point at %s", name);
		}
	}

	/** The armor: Protection on, then Fire Protection switched on in its place. */
	private static void armor(final ClientGameTestContext context, final TestServerContext server) {
		if (!context.computeOnClient(client -> NanoAttachments.get(client.player).suited())) {
			context.getInput().pressKey(com.jaymospowers.client.power.nanite.NanoInput.SUIT_KEY);
			context.waitTicks(25);
		}
		suit(server, Enchantments.PROTECTION, 4, Enchantments.FIRE_PROTECTION, 4);
		server.runOnServer(s -> SuitEnchants.setOff(player(s), List.of(holder(s, Enchantments.FIRE_PROTECTION))));
		context.waitTicks(3);
		final Runnable protection = () -> server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			log("  protection: against a hit %.0f, against fire %.0f", EnchantmentHelper.getDamageProtection(p.level(), p, p.damageSources().generic()),
				EnchantmentHelper.getDamageProtection(p.level(), p, p.damageSources().inFire()));
		});
		log("armor, Protection IV on, Fire Protection IV off:");
		protection.run();
		server.runOnServer(s -> SuitEnchants.toggle(player(s), holder(s, Enchantments.FIRE_PROTECTION), true));
		context.waitTicks(3);
		logSuit(server, "Fire Protection switched on");
		protection.run();
	}

	/** The hands: digging, drops, the blade, a borrowed tool's wear and mending. */
	private static void hands(final ClientGameTestContext context, final TestServerContext server) {
		clear(server);
		home(server);
		server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
		context.waitTicks(5);
		// digging speed, where tools have to be earned (stone tools of its own) and where powers are free (diamond)
		for (String costs : new String[] {"on", "off"}) {
			server.runCommand("nanoworld costs " + costs);
			suit(server);
			context.waitTicks(2);
			server.runOnServer(s -> log("dig speed on stone, costs %s: %.1f with nothing on the hands", costs,
				player(s).getDestroySpeed(Blocks.STONE.defaultBlockState())));
			suit(server, Enchantments.EFFICIENCY, 5);
			context.waitTicks(2);
			server.runOnServer(s -> log("dig speed on stone, costs %s: %.1f with Efficiency V (dirt %.1f, glass %.1f)", costs,
				player(s).getDestroySpeed(Blocks.STONE.defaultBlockState()), player(s).getDestroySpeed(Blocks.DIRT.defaultBlockState()),
				player(s).getDestroySpeed(Blocks.GLASS.defaultBlockState())));
			context.runOnClient(client -> log("  the same on my side (predicting the dig): %.1f", client.player.getDestroySpeed(Blocks.STONE.defaultBlockState())));
		}
		server.runCommand("nanoworld costs on");

		// drops: twenty coal ore with nothing, with Fortune III, with Silk Touch; stone with Silk Touch
		final Object[][] runs = {{"nothing"}, {"Fortune III", Enchantments.FORTUNE, 3}, {"Silk Touch", Enchantments.SILK_TOUCH, 1}};
		for (Object[] run : runs) {
			suit(server, java.util.Arrays.copyOfRange(run, 1, run.length));
			server.runCommand("clear @a");
			for (int i = 0; i < 20; i++) {
				server.runCommand("setblock " + (X + 2) + " " + GROUND + " " + (2 + i % 10) + " minecraft:coal_ore");
			}
			context.waitTicks(2);
			server.runOnServer(s -> {
				for (int i = 0; i < 10; i++) {
					player(s).gameMode.destroyBlock(new BlockPos(X + 2, GROUND, 2 + i));
				}
			});
			for (int i = 0; i < 10; i++) {
				server.runCommand("setblock " + (X + 2) + " " + GROUND + " " + (2 + i) + " minecraft:coal_ore");
			}
			server.runCommand("setblock " + (X + 3) + " " + GROUND + " 2 minecraft:stone");
			server.runCommand("setblock " + (X + 3) + " " + GROUND + " 3 minecraft:glass");
			context.waitTicks(2);
			server.runOnServer(s -> {
				for (int i = 0; i < 10; i++) {
					player(s).gameMode.destroyBlock(new BlockPos(X + 2, GROUND, 2 + i));
				}
				player(s).gameMode.destroyBlock(new BlockPos(X + 3, GROUND, 2));
				player(s).gameMode.destroyBlock(new BlockPos(X + 3, GROUND, 3));
			});
			context.waitTicks(15);
			server.runOnServer(s -> {
				final StringBuilder have = new StringBuilder();
				final Inventory inventory = player(s).getInventory();
				for (int i = 0; i < inventory.getContainerSize(); i++) {
					final ItemStack stack = inventory.getItem(i);
					if (!stack.isEmpty()) {
						have.append(have.isEmpty() ? "" : ", ").append(stack.getCount()).append(' ').append(stack.getHoverName().getString());
					}
				}
				log("dug 20 coal ore, a stone and a glass with %s on the hands: got [%s]", run[0], have);
			});
		}
		server.runCommand("clear @a");
		server.runCommand("kill @e[type=item]");

		// the blade: a zombie and a turtle hit with nothing, Sharpness V, Smite V, Impaling V; Fire Aspect, Knockback
		server.runCommand("nanoworld costs off");
		final Object[][] blades = {{"nothing"}, {"Sharpness V", Enchantments.SHARPNESS, 5}, {"Smite V", Enchantments.SMITE, 5},
			{"Impaling V", Enchantments.IMPALING, 5}, {"Bane of Arthropods V", Enchantments.BANE_OF_ARTHROPODS, 5},
			{"Fire Aspect II and Knockback II", Enchantments.FIRE_ASPECT, 2, Enchantments.KNOCKBACK, 2}};
		for (Object[] blade : blades) {
			suit(server, java.util.Arrays.copyOfRange(blade, 1, blade.length));
			server.runCommand("kill @e[type=!player]");
			zombie(server, 0.0, 1.6, "target", "");
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:turtle %.2f %d %.2f {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"turtle\"],"
				+ "attributes:[{id:\"minecraft:max_health\",base:200}],Health:200f}", X + 0.5 - 1.2, GROUND, 0.5 + 1.0));
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:spider %.2f %d %.2f {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"spider\"],"
				+ "attributes:[{id:\"minecraft:max_health\",base:200}],Health:200f}", X + 0.5 + 1.6, GROUND, 0.5 + 0.6));
			context.waitTicks(20);
			final String[] what = {"target", "turtle", "spider"};
			for (String tag : what) {
				server.runOnServer(s -> {
					final List<LivingEntity> found = tagged(s, tag);
					if (!found.isEmpty()) {
						player(s).attack(found.get(0));
						final Vec3 push = found.get(0).getDeltaMovement();
						log("blade with %s, hitting the %s: %s; pushed %.2f", blade[0], tag.equals("target") ? "zombie" : tag, health(s, tag),
							Math.sqrt(push.x * push.x + push.z * push.z));
					} else {
						log("blade with %s: FAIL, no %s to hit (summoned at x=%d, player at %s)", blade[0], tag, X, player(s).blockPosition());
					}
				});
				context.waitTicks(25);
			}
		}

		// the sweep: three zombies side by side, hit the middle one: no sweep without Sweeping Edge, then with it
		for (Object[] sweep : new Object[][] {{"nothing"}, {"Sweeping Edge III", Enchantments.SWEEPING_EDGE, 3}}) {
			suit(server, java.util.Arrays.copyOfRange(sweep, 1, sweep.length));
			server.runCommand("kill @e[type=!player]");
			zombie(server, 0.0, 1.6, "middle", "");
			zombie(server, -1.0, 1.9, "side", "");
			zombie(server, 1.0, 1.9, "side", "");
			context.waitTicks(25);
			server.runOnServer(s -> {
				final List<LivingEntity> middle = tagged(s, "middle");
				if (middle.isEmpty()) {
					log("blade with %s: FAIL, the zombies to sweep weren't there (%d beside)", sweep[0], tagged(s, "side").size());
					return;
				}
				player(s).attack(middle.get(0));
				log("blade with %s: the one hit %s; the ones beside it %s", sweep[0], health(s, "middle"), health(s, "side"));
			});
			context.waitTicks(5);
		}

		// Looting: what the game asks for when a mob dies
		suit(server, Enchantments.LOOTING, 3);
		context.waitTicks(2);
		server.runOnServer(s -> log("Looting III on the hands: Looting level for a kill %d (holding a stick: %d)",
			EnchantmentHelper.getEnchantmentLevel(holder(s, Enchantments.LOOTING), player(s)), 0));
		server.runCommand("item replace entity @a weapon.mainhand with minecraft:stick");
		context.waitTicks(2);
		server.runOnServer(s -> log("  holding a stick: Looting level %d", EnchantmentHelper.getEnchantmentLevel(holder(s, Enchantments.LOOTING), player(s))));
		server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
		// twelve zombies killed with Looting III and without: rotten flesh
		for (Object[] loot : new Object[][] {{"nothing"}, {"Looting III", Enchantments.LOOTING, 3}}) {
			suit(server, java.util.Arrays.copyOfRange(loot, 1, loot.length));
			server.runCommand("kill @e[type=!player]");
			server.runCommand("clear @a");
			int flesh = 0;
			for (int i = 0; i < 12; i++) {
				server.runCommand(String.format(Locale.ROOT, "summon minecraft:zombie %.2f %d %.2f {NoAI:1b,PersistenceRequired:1b,Silent:1b,Tags:[\"loot\"],Health:1f}",
					X + 0.5, GROUND, 2.1));
				context.waitTicks(12);
				server.runOnServer(s -> {
					final List<LivingEntity> found = tagged(s, "loot");
					if (!found.isEmpty()) {
						player(s).attack(found.get(0));
					}
				});
				context.waitTicks(3);
			}
			context.waitTicks(10);
			server.runOnServer(s -> {
				int count = 0;
				for (net.minecraft.world.entity.item.ItemEntity drop : player(s).level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
					new net.minecraft.world.phys.AABB(X - 10, GROUND - 2, -10, X + 10, GROUND + 6, 12))) {
					if (drop.getItem().is(Items.ROTTEN_FLESH)) {
						count += drop.getItem().getCount();
					}
				}
				count += player(s).getInventory().countItem(Items.ROTTEN_FLESH);
				log("twelve zombies killed with %s on the hands: %d rotten flesh", loot[0], count);
			});
			server.runCommand("kill @e[type=item]");
		}

		// a borrowed tool's wear (where tools have to be earned): an iron pickaxe carried, forty stone dug, with and without Unbreaking III
		server.runCommand("nanoworld costs on");
		for (Object[] wear : new Object[][] {{"nothing"}, {"Unbreaking III", Enchantments.UNBREAKING, 3}}) {
			suit(server, java.util.Arrays.copyOfRange(wear, 1, wear.length));
			server.runCommand("clear @a");
			server.runCommand("item replace entity @a hotbar.4 with minecraft:iron_pickaxe");
			context.waitTicks(2);
			for (int round = 0; round < 4; round++) {
				server.runCommand("fill " + (X + 4) + " " + GROUND + " 2 " + (X + 4) + " " + GROUND + " 11 minecraft:stone");
				context.waitTicks(1);
				server.runOnServer(s -> {
					for (int i = 0; i < 10; i++) {
						player(s).gameMode.destroyBlock(new BlockPos(X + 4, GROUND, 2 + i));
					}
				});
			}
			context.waitTicks(3);
			server.runOnServer(s -> log("forty stone dug borrowing an iron pickaxe, with %s on the hands: the pickaxe took %d wear", wear[0],
				player(s).getInventory().getItem(4).getDamageValue()));
		}

		// Mending: the worn pickaxe, an experience orb worth 20: with Mending on the hands it's mended first
		for (Object[] mend : new Object[][] {{"nothing"}, {"Mending", Enchantments.MENDING, 1}}) {
			suit(server, java.util.Arrays.copyOfRange(mend, 1, mend.length));
			server.runOnServer(s -> {
				player(s).getInventory().getItem(4).setDamageValue(100);
				player(s).experienceLevel = 0;
				player(s).experienceProgress = 0.0F;
				player(s).totalExperience = 0;
			});
			server.runCommand(String.format(Locale.ROOT, "summon minecraft:experience_orb %.2f %.2f %.2f {Value:20s}", X + 0.5, GROUND + 0.2, 0.5));
			context.waitTicks(30);
			server.runOnServer(s -> log("an experience orb worth 20 picked up with %s on the hands: the pickaxe's wear 100 -> %d; experience gained %d",
				mend[0], player(s).getInventory().getItem(4).getDamageValue(), player(s).totalExperience));
		}
		server.runCommand("clear @a");
	}

	/** The superhero landing: zombies around you, a 20-block fall's slam, with nothing, Density V, Breach IV (armored), Wind Burst III. */
	private static void landing(final ClientGameTestContext context, final TestServerContext server) {
		clear(server);
		home(server);
		server.runCommand("nanoworld costs off");
		final Object[][] runs = {{"nothing"}, {"Density V", Enchantments.DENSITY, 5}, {"Breach IV", Enchantments.BREACH, 4},
			{"Wind Burst III", Enchantments.WIND_BURST, 3}};
		for (Object[] run : runs) {
			suit(server, java.util.Arrays.copyOfRange(run, 1, run.length));
			server.runCommand("kill @e[type=!player]");
			context.waitTicks(25);
			home(server);
			zombie(server, 0.0, 2.0, "plain", "");
			zombie(server, 0.0, -2.0, "armored", ",equipment:{chest:{id:\"minecraft:diamond_chestplate\",count:1},legs:{id:\"minecraft:diamond_leggings\",count:1}}");
			context.waitTicks(15);
			server.runOnServer(s -> {
				final ServerPlayer p = player(s);
				p.setShiftKeyDown(true);
				com.jaymospowers.power.nanite.server.NanoServer.onLanding(p, 20.0);
				p.setShiftKeyDown(false);
				log("landing from 20 blocks with %s: the plain zombie %s; the one in diamond armor %s", run[0], health(s, "plain"), health(s, "armored"));
			});
			final double before = context.computeOnClient(client -> client.player.getY());
			double highest = before;
			for (int t = 0; t < 20; t++) {
				context.waitTick();
				highest = Math.max(highest, context.computeOnClient(client -> client.player.getY()));
				if (t == 4 && run[0].equals("Wind Burst III")) {
					ActionScreenshots.snap(context, "enchall-windburst");
				}
			}
			log("  you went up %.1f blocks after it", highest - before);
			context.waitTicks(40);
		}
	}

	/** The kinetic blast: zombies in front (3 and 6 blocks), one far (10), one off to the side (60 degrees). */
	private static void blast(final ClientGameTestContext context, final TestServerContext server) {
		clear(server);
		server.runCommand("nanoworld costs off");
		final Object[][] runs = {{"nothing"}, {"Power V", Enchantments.POWER, 5}, {"Punch II", Enchantments.PUNCH, 2}, {"Flame", Enchantments.FLAME, 1},
			{"Multishot", Enchantments.MULTISHOT, 1}, {"Piercing IV", Enchantments.PIERCING, 4}, {"Channeling, in a thunderstorm", Enchantments.CHANNELING, 1}};
		for (Object[] run : runs) {
			suit(server, java.util.Arrays.copyOfRange(run, 1, run.length));
			server.runCommand("kill @e[type=!player]");
			context.waitTicks(25); // (till the last ones have fallen down and gone)
			final boolean storm = run[0].toString().startsWith("Channeling");
			server.runCommand(storm ? "weather thunder" : "weather clear");
			server.runOnServer(s -> {
				// (the storm all the way in at once: it would otherwise take a few seconds to build up)
				player(s).level().setRainLevel(storm ? 1.0F : 0.0F);
				player(s).level().setThunderLevel(storm ? 1.0F : 0.0F);
			});
			home(server);
			zombie(server, 0.0, 3.0, "near", "");
			zombie(server, 0.4, 6.0, "middle", "");
			zombie(server, -0.3, 10.0, "far", "");
			zombie(server, 4.0, 2.3, "side", "");
			context.waitTicks(15);
			server.runOnServer(s -> NanoAttachments.setCharge(player(s), com.jaymospowers.power.nanite.form.KineticRules.MAX));
			context.waitTicks(2);
			context.runOnClient(client -> net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
				new com.jaymospowers.power.nanite.net.NanoPayloads.Action(com.jaymospowers.power.nanite.net.NanoPayloads.Action.KINETIC_KEY)));
			context.waitTicks(3);
			if (run[0].equals("Flame") || run[0].toString().startsWith("Multishot") || storm) {
				ActionScreenshots.snap(context, "enchall-blast-" + run[0].toString().toLowerCase(Locale.ROOT).split("[ ,]")[0]);
			}
			server.runOnServer(s -> log("  lightning bolts around: %d (thundering %s)", player(s).level().getEntitiesOfClass(net.minecraft.world.entity.LightningBolt.class,
				new net.minecraft.world.phys.AABB(X - 20, GROUND - 4, -20, X + 20, GROUND + 20, 30)).size(), player(s).level().isThundering()));
			server.runOnServer(s -> {
				final StringBuilder pushed = new StringBuilder();
				for (LivingEntity one : tagged(s, "near")) {
					final Vec3 v = one.getDeltaMovement();
					pushed.append(String.format(Locale.ROOT, "%.2f", Math.sqrt(v.x * v.x + v.z * v.z)));
				}
				log("blast with %s: near %s (pushed %s); middle %s; far %s; to the side %s", run[0], health(s, "near"), pushed, health(s, "middle"),
					health(s, "far"), health(s, "side"));
			});
			context.waitTicks(30);
		}
		server.runCommand("weather clear");
		server.runOnServer(s -> {
			player(s).level().setRainLevel(0.0F);
			player(s).level().setThunderLevel(0.0F);
		});
		// Quick Charge: a 4-point fall taken charges 4 without, 10 with Quick Charge III
		for (Object[] run : new Object[][] {{"nothing"}, {"Quick Charge III", Enchantments.QUICK_CHARGE, 3}}) {
			suit(server, java.util.Arrays.copyOfRange(run, 1, run.length));
			server.runCommand("effect clear @a");
			context.waitTicks(2);
			server.runOnServer(s -> {
				final ServerPlayer p = player(s);
				NanoAttachments.setCharge(p, 0);
				p.hurtServer(p.level(), p.damageSources().fall(), 4.0F);
				log("a 4-point fall taken with %s on the blast: charge %d (took %.1f)", run[0], NanoAttachments.charge(p), 20.0F - p.getHealth());
				p.setHealth(20.0F);
				NanoAttachments.setCharge(p, 0);
			});
			context.waitTicks(15);
		}
		server.runCommand("effect give @a minecraft:resistance 1000 4 true");
		server.runCommand("kill @e[type=!player]");
		server.runCommand("nanoworld costs on");
	}

	/** The anvil, the enchanting table and the crafting table with Nanites; and taking the nanites out and back in. */
	private static void items(final ClientGameTestContext context, final TestServerContext server) {
		server.runOnServer(s -> {
			final ServerPlayer p = player(s);
			// anvil: Nanites + a Sharpness book, then that + a Smite book (clashing: it goes on, switched off), then a Loyalty book
			ItemStack nanites = new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.NANITES);
			for (Object[] book : new Object[][] {{Enchantments.SHARPNESS, 5}, {Enchantments.SMITE, 5}, {Enchantments.LOYALTY, 3},
				{Enchantments.FORTUNE, 3, Enchantments.SILK_TOUCH, 1}}) {
				final net.minecraft.world.inventory.AnvilMenu anvil = new net.minecraft.world.inventory.AnvilMenu(0, p.getInventory(),
					net.minecraft.world.inventory.ContainerLevelAccess.create(p.level(), p.blockPosition()));
				anvil.getSlot(0).set(nanites.copy());
				anvil.getSlot(1).set(EnchantParts.book(s, book));
				anvil.createResult();
				final ItemStack result = anvil.getSlot(2).getItem();
				log("anvil: nanites [%s] + a book of %s: %s (cost %d)", names(SuitEnchants.of(nanites), SuitEnchants.offOn(nanites)),
					names(enchantments(s, book), List.of()), result.isEmpty() ? "nothing" : "[" + names(SuitEnchants.of(result), SuitEnchants.offOn(result)) + "]",
					anvil.getCost());
				if (!result.isEmpty()) {
					nanites = result.copy();
				}
				anvil.getSlot(0).set(ItemStack.EMPTY);
				anvil.getSlot(1).set(ItemStack.EMPTY);
			}
			// absorbing those: the suit has them, the clashing ones off
			SuitEnchants.set(p, ItemEnchantments.EMPTY);
			com.jaymospowers.power.nanite.server.SuitEnchanting.absorbed(p, nanites);
			log("absorbed those nanites: the suit has [%s]", names(SuitEnchants.of(p), SuitEnchants.off(p)));
			// taking them out again: the item carries what's off
			final ItemStack out = com.jaymospowers.power.nanite.server.SuitEnchanting.expelled(p);
			log("taken out: the nanites carry [%s]; the suit has [%s]", names(SuitEnchants.of(out), SuitEnchants.offOn(out)),
				names(SuitEnchants.of(p), SuitEnchants.off(p)));
			com.jaymospowers.power.nanite.server.SuitEnchanting.absorbed(p, out);
			log("absorbed again: the suit has [%s]", names(SuitEnchants.of(p), SuitEnchants.off(p)));

			// the enchanting table: what it offers Nanites at level 30, over a few rolls
			final java.util.Map<String, Integer> offered = new java.util.TreeMap<>();
			final net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create(42L);
			final var table = s.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(net.minecraft.tags.EnchantmentTags.IN_ENCHANTING_TABLE);
			for (int roll = 0; roll < 60; roll++) {
				for (net.minecraft.world.item.enchantment.EnchantmentInstance one : EnchantmentHelper.selectEnchantment(random,
					new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.NANITES), 30, table.stream())) {
					offered.merge(one.enchantment().value().description().getString(), 1, Integer::sum);
				}
			}
			log("enchanting table, nanites at level 30, 60 rolls: %s", offered);

			// the crafting table: Nanites + Sharpness V + Smite V + Mending
			final java.util.List<ItemStack> grid = new java.util.ArrayList<>(java.util.Collections.nCopies(9, ItemStack.EMPTY));
			grid.set(4, new ItemStack(com.jaymospowers.power.nanite.item.NanoItems.NANITES, 1));
			grid.set(0, EnchantParts.book(s, Enchantments.SHARPNESS, 5));
			grid.set(1, EnchantParts.book(s, Enchantments.SMITE, 5, Enchantments.MENDING, 1));
			grid.set(2, EnchantParts.book(s, Enchantments.LURE, 3));
			final net.minecraft.world.item.crafting.CraftingInput input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, grid);
			final var recipe = s.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, s.overworld());
			if (recipe.isEmpty()) {
				log("crafting table: no recipe matched");
			} else {
				final ItemStack result = recipe.get().value().assemble(input);
				final StringBuilder left = new StringBuilder();
				for (ItemStack r : recipe.get().value().getRemainingItems(input)) {
					if (!r.isEmpty()) {
						left.append(left.isEmpty() ? "" : "; ").append(names(r.getOrDefault(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS,
							ItemEnchantments.EMPTY), List.of()));
					}
				}
				log("crafting table: nanites + Sharpness V + Smite V and Mending + Lure III: [%s]; books left with [%s]",
					names(SuitEnchants.of(result), SuitEnchants.offOn(result)), left);
			}
			SuitEnchants.set(p, ItemEnchantments.EMPTY);
		});
		context.waitTicks(3);
	}
}
