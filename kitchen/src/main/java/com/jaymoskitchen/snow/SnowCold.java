package com.jaymoskitchen.snow;

import com.jaymoskitchen.Stacked;
import com.jaymoskitchen.climate.BodyHeat;
import com.jaymoskitchen.snow.item.SnowballChunkItem;
import com.jaymoskitchen.snow.registry.ModItems;
import com.jaymoskitchen.snow.util.SnowFrost;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * Where snow play meets the body's own heat ({@link BodyHeat}). Snow stuck to you chills you and wets your clothes, scooping
 * it up with bare hands chills you for a little while, and snowballs melt in the pack of anyone too warm for them.
 */
public final class SnowCold {
	/** Body heat each point of snow on you takes away (a full coat is a little under 6 points). */
	static final double CHILL_PER_POINT = 5.0;
	/** How wet each point of snow keeps your clothes, on the 0 to 100 meter. */
	static final int WET_PER_POINT = 8;
	/** Bare hands in the snow: this much body heat, for this long after the last layer scooped. */
	static final double HANDS_CHILL = 10.0;
	static final long HANDS_TICKS = 20 * 15;
	/** A ball in a pack that's too warm melts this often. */
	static final int MELT_EVERY = 20 * 10;
	/** A big ball in the hands loses this much each time, and is gone once it's smaller than a hand-sized one. */
	static final float MELT_SIZE = 0.25F;

	private static final Map<UUID, Long> COLD_HANDS_UNTIL = new HashMap<>();

	private SnowCold() {
	}

	static void register() {
		BodyHeat.addWeather(SnowCold::push);
		Platform.onServerTick(SnowCold::melt);
		Platform.onDisconnect(player -> COLD_HANDS_UNTIL.remove(player.getUUID()));
		SnowHooks.addCoveredHands(com.jaymoskitchen.pw.freerun.gear.TraceurGloves::wears);
		powersHands();
	}

	/** Jaymo's Powers' Hands place (gauntlets, gloves and knuckles; Kingdoms' harness gauntlets show there too), by reflection. */
	private static void powersHands() {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Method get = Class.forName("com.jaymospowers.baubles.HandPlace").getMethod("get", Player.class);
			SnowHooks.addCoveredHands(player -> {
				try {
					return !((ItemStack) get.invoke(null, player)).isEmpty();
				} catch (ReflectiveOperationException e) {
					return false;
				}
			});
		} catch (ReflectiveOperationException | LinkageError e) {
			Snow.LOGGER.warn("Jaymo's Powers' Hands place not found: only traceur gloves keep hands warm in the snow", e);
		}
	}

	/** What the snow on {@code player} and in their bare hands does to their body heat. */
	private static double push(ServerPlayer player) {
		double cold = SnowFrost.points(player) * CHILL_PER_POINT;
		Long hands = COLD_HANDS_UNTIL.get(player.getUUID());
		if (hands != null && player.level().getGameTime() < hands) {
			cold += HANDS_CHILL;
		}
		return -cold;
	}

	/** {@code player} scraped up a layer of snow: with nothing on their hands, it chills them. */
	public static void scooped(ServerPlayer player) {
		if (!SnowHooks.handsCovered(player)) {
			COLD_HANDS_UNTIL.put(player.getUUID(), player.level().getGameTime() + HANDS_TICKS);
		}
	}

	/** The least wet the snow on {@code player} leaves their clothes, 0 to 100. */
	public static int wet(Player player) {
		return Math.round(SnowFrost.points(player) * WET_PER_POINT);
	}

	private static void melt(MinecraftServer server) {
		if (server.getTickCount() % MELT_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isAlive() && !player.isSpectator() && !player.hasInfiniteMaterials()
				&& (BodyHeat.body(player) >= BodyHeat.WARM || Stacked.realm(player.level(), player.getY()) == Level.NETHER)) {
				meltPack(player);
			}
		}
	}

	private static void meltPack(ServerPlayer player) {
		Inventory pack = player.getInventory();
		boolean melted = false;
		for (int i = 0; i < pack.getContainerSize(); i++) {
			ItemStack stack = pack.getItem(i);
			if (stack.is(ModItems.SNOWBALL_CHUNK) && SnowballChunkItem.isTwoHanded(stack) && SnowballChunkItem.getSize(stack) - MELT_SIZE >= 1.0F) {
				SnowballChunkItem.setSize(stack, SnowballChunkItem.getSize(stack) - MELT_SIZE);
				melted = true;
			} else if (stack.is(ModItems.SNOWBALL_CHUNK) || stack.is(Items.SNOWBALL)) {
				stack.shrink(1);
				melted = true;
			}
		}
		if (melted) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.PLAYERS, 0.6F, 1.2F);
			player.level().sendParticles(ParticleTypes.FALLING_WATER, player.getX(), player.getY(0.4), player.getZ(), 6, 0.2, 0.1, 0.2, 0.0);
		}
	}
}
