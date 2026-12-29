package com.jaymospowers.power.zfighter.others;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import com.mojang.brigadier.CommandDispatcher;
import java.util.List;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The other Overworlds (Andy, 2026-12-29: "there should also be other alternate overworlds other than the wroth in here";
 * {@code docs/Other-Overworlds-Plan.md}): our own land, from the same seed, gone another way. The {@link Wroth} was the first. The
 * {@link #HUSH} is the next: nobody ever came there ({@link HushLand}). {@link WorldDoors} go between them.
 */
public final class Others {
	/** Where people never came: old woods, herds that don't run, and not one wall. */
	public static final ResourceKey<Level> HUSH = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("hush"));

	/** Every world whose hills and rivers are ours, so a spot in one is the same spot in another. */
	public static final List<ResourceKey<Level>> SAME_LAND = List.of(Level.OVERWORLD, HUSH, Wroth.LEVEL);

	private Others() {
	}

	public static void init() {
		DoorThings.init();
		WorldDoors.init();
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> register(dispatcher));
	}

	public static boolean sameLand(ResourceKey<Level> realm) {
		return SAME_LAND.contains(realm);
	}

	/** {@code /otherworld light}: both doors and what they're made with. {@code /otherworld hush}: a door to the Hush, with no wait. */
	private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("otherworld")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("light").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				DoorThings.give(player, new ItemStack(DoorThings.LATCHLIGHT));
				DoorThings.give(player, new ItemStack(DoorThings.WAYDIAL));
				DoorThings.give(player, new ItemStack(DoorThings.SPARED_LIGHT));
				WorldDoors.rested(player);
				return 1;
			}))
			.then(Commands.literal("hush").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				WorldDoors.rested(player);
				if (!WorldDoors.open(player, HUSH, WorldDoors.LATCH)) {
					c.getSource().sendFailure(Component.literal("No door opened: the Hush isn't in this world, or there's no room in front of you."));
					return 0;
				}
				return 1;
			})));
	}
}
