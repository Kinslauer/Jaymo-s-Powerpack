package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.ItemCurses;
import com.jaymoskingdoms.player.gear.RelicCurses;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Where Jaymo's Powers' sigil wreaths meet Kingdoms: Crimson Wrath's clinging curse, and blood magic used in a realm that sees it. */
public final class WreathTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static Method method(final String cls, final String name, final Class<?>... types) throws ReflectiveOperationException {
		final Method m = Class.forName("com.jaymospowers." + cls).getDeclaredMethod(name, types);
		m.setAccessible(true);
		return m;
	}

	@SuppressWarnings("unchecked")
	private static List<ItemStack> worn(final ServerPlayer player) throws ReflectiveOperationException {
		return (List<ItemStack>) method("baubles.Baubles", "worn", Player.class).invoke(null, player);
	}

	private static void beat(final ServerPlayer player) throws ReflectiveOperationException {
		method("wreaths.SigilWreaths", "beat", ServerPlayer.class, int.class).invoke(null, player, 1);
	}

	/** Somebody at {@code at} wearing {@code wreath}, bonded. */
	public static ServerPlayer wearer(final GameTestHelper helper, final Vec3 at, final String wreath) throws ReflectiveOperationException {
		final ServerPlayer player = SolmeriTests.visitor(helper, at);
		final List<ItemStack> on = new ArrayList<>(worn(player));
		on.set(0, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("jaymospowers", wreath))));
		method("baubles.Baubles", "setWorn", ServerPlayer.class, List.class).invoke(null, player, on);
		check(helper, (int) method("baubles.Bonds", "rest", ServerPlayer.class).invoke(null, player) == 1, "%s should bond", wreath);
		beat(player);
		return player;
	}

	/** What's in the wreath {@code player} wears (of 1000). */
	public static int charge(final ServerPlayer player) {
		try {
			return (int) method("wreaths.SigilWreaths", "charge", ItemStack.class).invoke(null, worn(player).get(0));
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Whether the world has {@code wreath} (its enum name) out; first, with {@code forget}, it's told it hasn't. */
	public static boolean out(final GameTestHelper helper, final String wreath, final boolean forget) {
		final var server = helper.getLevel().getServer();
		try {
			final Class<?> kind = Class.forName("com.jaymospowers.wreaths.SigilWreath");
			final Object which = kind.getField(wreath).get(null);
			if (forget) {
				method("wreaths.SigilWreaths", "remember", net.minecraft.server.MinecraftServer.class, kind, java.util.UUID.class).invoke(null, server, which, null);
			}
			return !(boolean) method("wreaths.SigilWreaths", "available", net.minecraft.server.MinecraftServer.class, kind).invoke(null, server, which);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Whether no star will hold Ashen Eclipse, as it's the Gatekeeper's. */
	public static boolean gatekeepers(final GameTestHelper helper) {
		try {
			return (boolean) method("wreaths.SigilWreaths", "gatekeepers", net.minecraft.server.MinecraftServer.class).invoke(null, helper.getLevel().getServer());
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void leave(final GameTestHelper helper, final ServerPlayer player) {
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	@GameTest(environment = "jaymoskingdoms-test:wreaths")
	public void wrathClingsTillHopeOrAPriest(final GameTestHelper helper) throws ReflectiveOperationException {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			helper.succeed();
			return;
		}
		floor(helper);
		final ServerPlayer player = wearer(helper, new Vec3(2.5, 1.0, 2.5), "crimson_wrath");
		check(helper, RelicCurses.clings(player, worn(player).get(0)), "bonded, Wrath should cling");
		final ServerPlayer hope = wearer(helper, new Vec3(5.5, 1.0, 2.5), "azure_hope");
		check(helper, !RelicCurses.clings(player, worn(player).get(0)), "with Hope near it should let go");
		leave(helper, hope);
		check(helper, RelicCurses.clings(player, worn(player).get(0)), "and hold again when Hope is gone");
		CustomData.update(DataComponents.CUSTOM_DATA, worn(player).get(0), tag -> tag.remove(ItemCurses.CURSE_KEY));
		beat(player);
		check(helper, !RelicCurses.clings(player, worn(player).get(0)), "a curse a priest lifted should stay lifted");
		leave(helper, player);
		helper.succeed();
	}

	@GameTest(environment = "jaymoskingdoms-test:wreaths")
	public void avariceIsACrimeWhereItsSeen(final GameTestHelper helper) throws ReflectiveOperationException {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			helper.succeed();
			return;
		}
		floor(helper);
		Leftovers.realmsAround(helper);
		final var server = helper.getLevel().getServer();
		final Faction realm = Faction.create(Factions.nextId(server), FactionType.KINGDOM, "Wreathmark", DyeColor.ORANGE, helper.absolutePos(new BlockPos(4, 1, 4)), List.of()).withTreasury(500L);
		Factions.put(server, realm);
		final ServerPlayer player = wearer(helper, new Vec3(4.5, 1.0, 1.5), "ochre_avarice");
		final Vec3 to = helper.absoluteVec(new Vec3(4.5, 1.0, 4.5));
		final var mark = net.conczin.mca.entity.VillagerFactory.newVillager(helper.getLevel()).withPosition(to).withAge(0).build(net.minecraft.world.entity.EntitySpawnReason.EVENT);
		helper.getLevel().addFreshEntity(mark);
		mark.snapTo(to.x, to.y, to.z, 180.0F, 0.0F);
		// (whoever is farther off than Theft.HEAR_RANGE sees only what they face, and a new villager's head is turned any way)
		mark.setYHeadRot(180.0F);
		// (villagers come in all sizes: a level look goes over a short one's head)
		player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, mark.getBoundingBox().getCenter());
		((Villager) mark).getInventory().addItem(new ItemStack(Items.EMERALD, 8));
		final int had = things(player);
		check(helper, (boolean) method("wreaths.SigilWreaths", "cast", ServerPlayer.class, String.class).invoke(null, player, "wreath_avarice_plunder"), "Plunder should go");
		check(helper, things(player) > had, "and take something out of their pockets");
		check(helper, Hearings.sheet(player, realm).stream().anyMatch(c -> c.cry().equals(Theft.Crime.BLOOD_MAGIC.cry)), "seen, it should be blood magic on the realm's sheet: %s (the law there %s, seen by %s, them alive %s, %s off, in sight %s)", Hearings.sheet(player, realm),
			Theft.lawAt(helper.getLevel(), player.blockPosition()), Theft.witnesses(helper.getLevel(), realm, player), mark.isAlive(), mark.distanceTo(player), mark.hasLineOfSight(player));
		mark.discard();
		leave(helper, player);
		Factions.update(server, realm.id(), f -> f.withFallen(true));
		helper.succeed();
	}

	private static int things(final ServerPlayer player) {
		int n = 0;
		for (final ItemStack stack : player.getInventory()) {
			n += stack.getCount();
		}
		return n;
	}
}
