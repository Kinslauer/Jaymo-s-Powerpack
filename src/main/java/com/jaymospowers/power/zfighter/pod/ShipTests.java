package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** An op's shortcuts to the ships of blocks, for trying them ({@code /powerdebug zfighter ship}). */
public final class ShipTests {
	private ShipTests() {
	}

	/** A star engine, the Wayfarer's plans, what she's built of, fuel for her and a lead. */
	public static void kit(ServerPlayer player) {
		for (String id : new String[] {"star_engine", "wayfarer_plans"}) {
			BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymoskingdoms", id)).ifPresent(item -> give(player, new ItemStack(item)));
		}
		for (int i = 0; i < 3; i++) {
			give(player, new ItemStack(Items.COPPER_INGOT, 64));
		}
		give(player, new ItemStack(Items.IRON_INGOT, 64));
		give(player, new ItemStack(Items.IRON_INGOT, 32));
		give(player, new ItemStack(Items.OAK_PLANKS, 64));
		give(player, new ItemStack(Items.OAK_PLANKS, 64));
		give(player, new ItemStack(Items.GLASS, 48));
		give(player, new ItemStack(PodFuel.FUEL_CAN, 8));
		give(player, new ItemStack(Items.LEAD));
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
	}

	/** Onto a pad by the lost Wayfarer. */
	public static void wreck(ServerPlayer player) {
		ServerLevel space = player.level().getServer().getLevel(SpaceFlight.DEEP_SPACE);
		for (SpacePlaces.Place place : SpacePlaces.ALL) {
			if (space != null && place.kind() == SpacePlaces.Kind.DERELICT) {
				SpaceStops.ensure(space, place);
				BlockPos pad = SpaceStops.pad(place, 0);
				player.teleportTo(space, pad.getX() + 0.5, pad.getY(), pad.getZ() + 0.5, Set.of(), 90.0F, 0.0F, true);
			}
		}
	}

	/** The raiders' big ship comes for whoever flies nearest {@code player}. False with nobody flying. */
	public static boolean raiders(ServerPlayer player) {
		return SpaceField.FIELD.raidShips.comeNow(player.position());
	}
}
