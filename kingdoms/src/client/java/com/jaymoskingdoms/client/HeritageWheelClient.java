package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageKits;
import com.jaymoskingdoms.HeritageWheel;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * (Andy 2026-12-13) The heritage wheel's side here ({@link HeritageWheel}): the tiles the server last sent, and what Jaymo's
 * Powers' ] wheel needs to draw and use them, shared through the Fabric object share with plain Java types only (Powers'
 * {@code ActionWheelScreen} reads them; neither mod needs the other).
 */
final class HeritageWheelClient {
	/** Every tile there can be, in a fixed order: the ] wheel numbers its slots by place in this list. */
	static final List<String> ALL = List.of(HeritageWheel.KIT, HeritageWheel.SEARCH, HeritageWheel.VINES, HeritageWheel.GRAB,
		HeritageWheel.REGROW, HeritageWheel.CRASH, HeritageWheel.WARD, HeritageWheel.ALIGHT, HeritageWheel.TAIL, HeritageWheel.ABSORB,
		HeritageWheel.BUD, HeritageWheel.SWALLOW, HeritageWheel.GRAVITAS);

	/** A tile as last sent, and when it came (client game time), so its wait counts down between sends. */
	private record Shown(String id, int left, int total, long at) {
	}

	private static List<Shown> shown = List.of();
	/** The longest wait seen on each tile (ticks), for the sweep on the tiles whose wait isn't sent with its length. */
	private static final java.util.Map<String, Integer> LONGEST = new java.util.HashMap<>();

	private HeritageWheelClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(HeritageWheel.State.TYPE, (payload, context) -> {
			long now = now();
			List<Shown> list = new ArrayList<>();
			for (HeritageWheel.Tile tile : payload.tiles()) {
				if (tile.left() > 0) {
					LONGEST.merge(tile.id(), Math.max(tile.left(), tile.total()), Math::max);
				}
				list.add(new Shown(tile.id(), tile.left(), tile.total(), now));
			}
			shown = List.copyOf(list);
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> {
			shown = List.of();
			LONGEST.clear();
			minecraft.execute(HeritageWheelClient::ask);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> shown = List.of());
		var share = FabricLoader.getInstance().getObjectShare();
		share.put("jaymoskingdoms:heritage_wheel_ids", ALL);
		share.put("jaymoskingdoms:heritage_wheel_tiles", (Supplier<List<String>>)HeritageWheelClient::tiles);
		share.put("jaymoskingdoms:heritage_wheel_tile_name", (Function<String, Component>)HeritageWheelClient::name);
		share.put("jaymoskingdoms:heritage_wheel_tile_desc", (Function<String, Component>)HeritageWheelClient::desc);
		share.put("jaymoskingdoms:heritage_wheel_tile_icon", (Function<String, ItemStack>)HeritageWheelClient::icon);
		share.put("jaymoskingdoms:heritage_wheel_tile_use", (Consumer<String>)HeritageWheelClient::use);
		share.put("jaymoskingdoms:heritage_wheel_tile_wait", (Function<String, float[]>)HeritageWheelClient::wait);
		share.put("jaymoskingdoms:heritage_wheel_ask", (Runnable)HeritageWheelClient::ask);
	}

	private static long now() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level == null ? 0L : minecraft.level.getGameTime();
	}

	/** Ask the server for the tiles (the ] wheel opened, or we joined). */
	private static void ask() {
		if (Minecraft.getInstance().player != null && ClientPlayNetworking.canSend(HeritageWheel.Ask.TYPE)) {
			ClientPlayNetworking.send(new HeritageWheel.Ask());
		}
	}

	/** The tiles, in order: none without a heritage. */
	private static List<String> tiles() {
		var player = Minecraft.getInstance().player;
		if (player == null || Heritage.of(player) == null && com.jaymoskingdoms.Gravitas.of(player) == null) {
			return List.of();
		}
		List<String> out = new ArrayList<>(shown.size());
		for (Shown tile : shown) {
			out.add(tile.id);
		}
		return out;
	}

	private static Component name(String id) {
		if (HeritageWheel.KIT.equals(id)) {
			var player = Minecraft.getInstance().player;
			HeritageKits.Kit kit = player == null ? null : HeritageKits.kit(player);
			if (kit != null && kit.move() != HeritageKits.Move.NONE) {
				return Component.translatable("kit.jaymoskingdoms.move." + kit.move().key());
			}
		}
		return Component.translatable("screen.jaymoskingdoms.heritage_wheel." + id);
	}

	private static Component desc(String id) {
		if (HeritageWheel.KIT.equals(id)) {
			var player = Minecraft.getInstance().player;
			HeritageKits.Kit kit = player == null ? null : HeritageKits.kit(player);
			if (kit != null && kit.move() != HeritageKits.Move.NONE) {
				return Component.translatable("kit.jaymoskingdoms.move." + kit.move().key() + ".desc");
			}
		}
		return Component.translatable("screen.jaymoskingdoms.heritage_wheel." + id + ".desc");
	}

	private static ItemStack icon(String id) {
		return new ItemStack(switch (id) {
			case HeritageWheel.KIT -> Items.BLAZE_POWDER;
			case HeritageWheel.SEARCH -> Items.IRON_PICKAXE;
			case HeritageWheel.VINES -> Items.VINE;
			case HeritageWheel.GRAB -> Items.LEAD;
			case HeritageWheel.REGROW -> Items.BONE_MEAL;
			case HeritageWheel.CRASH -> Items.FIRE_CHARGE;
			case HeritageWheel.WARD -> Items.TOTEM_OF_UNDYING;
			case HeritageWheel.ALIGHT -> Items.FEATHER;
			case HeritageWheel.TAIL -> Items.STRING;
			case HeritageWheel.ABSORB -> Items.SLIME_BALL;
			case HeritageWheel.BUD -> Items.SLIME_BLOCK;
			case HeritageWheel.SWALLOW -> Items.HONEY_BOTTLE;
			case HeritageWheel.GRAVITAS -> Items.RAW_GOLD;
			default -> Items.BLAZE_POWDER;
		});
	}

	private static void use(String id) {
		if (Minecraft.getInstance().player != null && ClientPlayNetworking.canSend(HeritageWheel.Use.TYPE)) {
			ClientPlayNetworking.send(new HeritageWheel.Use(id));
		}
	}

	/** A tile's wait now: {@code {seconds left, share of the wait left (0-1)}}; {@code {0, 0}} when it's ready. */
	private static float[] wait(String id) {
		long now = now();
		for (Shown tile : shown) {
			if (tile.id.equals(id) && tile.left > 0) {
				long left = tile.left - Math.max(0L, now - tile.at);
				if (left <= 0L) {
					return new float[] {0.0F, 0.0F};
				}
				int total = Math.max(1, Math.max(tile.total, LONGEST.getOrDefault(id, tile.left)));
				return new float[] {(left + 19L) / 20L, Math.min(1.0F, left / (float)total)};
			}
		}
		return new float[] {0.0F, 0.0F};
	}
}
