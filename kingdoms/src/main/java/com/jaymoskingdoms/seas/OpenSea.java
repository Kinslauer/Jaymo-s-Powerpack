package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Stacked;
import com.jaymoskingdoms.whaling.WhaleFall;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.List;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The big sights of the open sea (Andy's ocean picks, 2026-12-26: "Big scenes at sea", all of them): what they share. They
 * are looked for only round players who are out there to see them, and come in out of sight.
 */
public final class OpenSea {
	/** How far out (see {@link Offshore#far}) a player must be, and how far over or under the sea's surface (blocks). */
	static final float FAR = 0.4F;
	static final double OVER = 24.0, UNDER = 48.0;

	private OpenSea() {
	}

	public static void register() {
		WhalePods.register();
		WhaleFall.register();
		BaitBalls.register();
		Nursery.register();
		// (test hooks for gamemasters: one of the sea's sights by you, now)
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("sea").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.argument("what", StringArgumentType.word())
					.suggests((c, b) -> SharedSuggestionProvider.suggest(SIGHTS, b))
					.executes(c -> {
						ServerPlayer player = c.getSource().getPlayerOrException();
						String what = StringArgumentType.getString(c, "what");
						if (!SIGHTS.contains(what) || !call(player, what)) {
							c.getSource().sendFailure(Component.literal("Needs one of " + SIGHTS + ", and you out on deep water"));
							return 0;
						}
						c.getSource().sendSuccess(() -> Component.literal("On its way: " + what), false);
						return 1;
					})))));
	}

	/** What the gamemasters' command can call up. */
	private static final List<String> SIGHTS = List.of("whales", "fall", "bones", "baitball", "fry");

	private static boolean call(ServerPlayer player, String what) {
		ServerLevel level = player.level();
		return switch (what) {
			case "whales" -> WhalePods.come(level, player, true);
			case "fall" -> WhaleFall.lay(level, player, false);
			case "bones" -> WhaleFall.lay(level, player, true);
			case "baitball" -> BaitBalls.come(level, player);
			case "fry" -> Nursery.hatch(level, player);
			default -> false;
		};
	}

	/** Whether {@code player} is out on the open sea (on it, over it or down in it). */
	public static boolean out(ServerLevel level, ServerPlayer player) {
		if (player.isSpectator() || level.dimension() != Level.OVERWORLD) {
			return false;
		}
		double over = player.getY() - Stacked.seaLevel(level);
		return over < OVER && over > -UNDER && Offshore.far(level, player.getBlockX(), player.getBlockZ()) >= FAR;
	}

	public static boolean water(ServerLevel level, BlockPos pos) {
		return level.getFluidState(pos).is(FluidTags.WATER);
	}

	/** Whether the column at (x, z) is in play (loaded, its creatures moving) and water from the surface at least {@code deep} down. */
	static boolean deep(ServerLevel level, int x, int z, int deep) {
		int sea = Stacked.seaLevel(level);
		BlockPos top = new BlockPos(x, sea - 1, z);
		if (!level.isPositionEntityTicking(top)) {
			return false;
		}
		for (int down = 0; down <= deep; down += 3) {
			if (!water(level, top.below(down))) {
				return false;
			}
		}
		return water(level, top.below(deep));
	}

	/** The top of the sea's floor under (x, z), its first water block over it, or null where it isn't within {@code most} of the surface. */
	public static @Nullable BlockPos floor(ServerLevel level, int x, int z, int most) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, Stacked.seaLevel(level) - 1, z);
		if (!level.isPositionEntityTicking(at) || !water(level, at)) {
			return null;
		}
		for (int down = 0; down < most; down++) {
			at.move(0, -1, 0);
			if (!water(level, at) || !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
				return at.above().immutable();
			}
		}
		return null;
	}

	/** The mob kind {@code id} ("mod:name"), or null when its mod isn't here. */
	public static @Nullable EntityType<?> kind(String id) {
		return BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(id)).orElse(null);
	}

	/** One of {@code id}'s kind made at a spot (not yet in the world), or null. */
	public static @Nullable Mob make(ServerLevel level, String id, double x, double y, double z) {
		EntityType<?> type = kind(id);
		if (type == null) {
			return null;
		}
		try {
			Entity made = type.create(level, EntitySpawnReason.EVENT);
			if (made instanceof Mob mob) {
				mob.snapTo(x, y, z, level.getRandom().nextFloat() * 360.0F, 0.0F);
				mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(x, y, z)), EntitySpawnReason.EVENT, null);
				return mob;
			}
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't make a {} for a sight at sea", id, e);
		}
		return null;
	}
}
