package com.jaymospowers.foundrelics;

import static net.minecraft.world.level.storage.loot.BuiltInLootTables.*;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Wondrous;
import com.jaymospowers.compat.EnderscapeLoot;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.compat.StellarityLoot;
import com.jaymospowers.core.Roads;
import com.jaymospowers.core.TeamTime;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Four relics to find, for anybody, gifted or not: the storm compass ({@link StormCompass}), the guardian's gaze lens
 * ({@link GazeLens}), the void-rift shard ({@link RiftShard}) and the tide-caller's diadem ({@link TideDiadem}). They
 * are trinkets, not weapons, and never made: each lies in the one kind of place that suits it. (The belt relics bosses leave,
 * {@code relics.Relics}, are another thing.) This class registers them
 * and holds what they share: where they lie, the long wait after each use, whose side a body is on and what is in sight.
 */
public final class FoundRelics {
	/** How likely one chest (or brushed block, or slain elder) of each of a relic's homes holds it. */
	private static final Map<ResourceKey<LootTable>, Float> COMPASS_HOMES = Map.of(SHIPWRECK_MAP, 0.10F, SHIPWRECK_TREASURE, 0.08F, BURIED_TREASURE, 0.08F);
	private static final Map<ResourceKey<LootTable>, Float> SHARD_HOMES = Map.of(END_CITY_TREASURE, 0.10F, EnderscapeLoot.END_CITY_CHEST, 0.10F,
		StellarityLoot.END_SHIP_TREASURE, 0.35F);
	private static final Map<ResourceKey<LootTable>, Float> DIADEM_HOMES = Map.of(UNDERWATER_RUIN_BIG, 0.10F, UNDERWATER_RUIN_SMALL, 0.04F,
		OCEAN_RUIN_COLD_ARCHAEOLOGY, 0.03F, OCEAN_RUIN_WARM_ARCHAEOLOGY, 0.03F);
	/** A monument has three elder guardians (and no chest of its own in the plain game): the lens is one of their eyes. */
	private static final Map<ResourceKey<LootTable>, Float> LENS_HOMES = Map.of(entity("elder_guardian"), 0.25F);

	/**
	 * On a player: the game time each relic is ready for them again, by the relic's name (saved, kept through death). The
	 * hotbar's own cooldowns are forgotten when a player leaves, which would make a long wait a short one.
	 */
	public static final AttachmentType<Map<String, Long>> READY = AttachmentRegistry.create(JaymosPowers.id("relics_ready"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	public static Item STORM_COMPASS, GAZE_LENS, RIFT_SHARD, TIDE_DIADEM;

	private FoundRelics() {
	}

	public static void init() {
		STORM_COMPASS = item("storm_compass", properties -> new StormCompass(properties.stacksTo(1).rarity(Rarity.RARE)));
		GAZE_LENS = item("guardians_gaze_lens", properties -> new GazeLens(properties.stacksTo(1).rarity(Rarity.RARE)));
		RIFT_SHARD = item("void_rift_shard", properties -> new RiftShard(properties.durability(RiftShard.STEPS).rarity(Rarity.RARE)));
		TIDE_DIADEM = Baubles.add(item("tide_callers_diadem", properties -> new TideDiadem(properties.stacksTo(1).rarity(Rarity.RARE))));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			output.accept(STORM_COMPASS);
			output.accept(GAZE_LENS);
			output.accept(RIFT_SHARD);
		});
		StormCompass.init();
		GazeLens.init();
		TideDiadem.init();
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			ResourceKey<LootTable> key = table.unwrapKey().orElse(null);
			if (key == null) {
				return;
			}
			if (lies(COMPASS_HOMES, key, context.getRandom().nextFloat())) {
				drops.add(new ItemStack(STORM_COMPASS));
			}
			if (lies(LENS_HOMES, key, context.getRandom().nextFloat())) {
				drops.add(new ItemStack(GAZE_LENS));
			}
			if (lies(SHARD_HOMES, key, context.getRandom().nextFloat())) {
				drops.add(new ItemStack(RIFT_SHARD));
			}
			if (lies(DIADEM_HOMES, key, context.getRandom().nextFloat())) {
				if (key.equals(OCEAN_RUIN_COLD_ARCHAEOLOGY) || key.equals(OCEAN_RUIN_WARM_ARCHAEOLOGY)) {
					// a brush turns up one thing, the first: this in place of what lay there
					drops.clear();
				}
				// (a bauble, so it may carry a curse as any found one may)
				drops.add(Wondrous.dress(new ItemStack(TIDE_DIADEM), context.getRandom()));
			}
		});
		// whoever comes back, to the game or to life, sees on the hotbar what is still left of each wait
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> show(handler.player));
		ServerPlayerEvents.AFTER_RESPAWN.register((old, player, alive) -> show(player));
	}

	private static void show(ServerPlayer player) {
		for (Item relic : new Item[] {STORM_COMPASS, GAZE_LENS, RIFT_SHARD}) {
			int left = left(player, relic);
			if (left > 0) {
				player.getCooldowns().addCooldown(new ItemStack(relic), left);
			}
		}
	}

	private static <T extends Item> T item(String id, Function<Item.Properties, T> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key)));
	}

	private static ResourceKey<LootTable> entity(String name) {
		return ResourceKey.create(Registries.LOOT_TABLE, Identifier.withDefaultNamespace("entities/" + name));
	}

	/** Whether a roll of {@code roll} finds something with these {@code homes} in the table {@code key}. */
	private static boolean lies(Map<ResourceKey<LootTable>, Float> homes, ResourceKey<LootTable> key, float roll) {
		return roll < homes.getOrDefault(key, 0.0F);
	}

	// ---- the wait ----------------------------------------------------------------------------------------------------

	/** Ticks until {@code relic} is ready for {@code player} again (0: ready, as it always is in creative). */
	static int left(ServerPlayer player, Item relic) {
		Map<String, Long> ready = player.getAttached(READY);
		if (ready == null || player.hasInfiniteMaterials()) {
			return 0;
		}
		return (int)Math.max(0L, ready.getOrDefault(name(relic), 0L) - player.level().getGameTime());
	}

	/** {@code relic} was used: it, and any other like it, does nothing more for {@code player} for {@code ticks}. */
	static void spend(ServerPlayer player, Item relic, int ticks) {
		if (player.hasInfiniteMaterials()) {
			return;
		}
		Map<String, Long> old = player.getAttached(READY);
		Map<String, Long> ready = old == null ? new HashMap<>() : new HashMap<>(old);
		ready.put(name(relic), player.level().getGameTime() + ticks);
		player.setAttached(READY, Map.copyOf(ready));
		player.getCooldowns().addCooldown(new ItemStack(relic), ticks);
	}

	private static String name(Item relic) {
		return BuiltInRegistries.ITEM.getKey(relic).getPath();
	}

	/** Nothing comes of it: a dull click and one line over the hotbar saying why. */
	static void nothing(ServerPlayer player, String why) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.found_relic." + why).withStyle(ChatFormatting.GRAY));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.5F, 1.5F);
	}

	// ---- whose side, and what is in sight --------------------------------------------------------------------------------

	/** Whether {@code body} is on {@code player}'s side: a teammate or party member, a pet or mount, or a follower who takes their orders. */
	static boolean friend(ServerPlayer player, LivingEntity body) {
		if (body instanceof ServerPlayer other) {
			return TeamTime.allied(player, other);
		}
		return Roads.friend(player, body)
			|| Boolean.TRUE.equals(KingdomsCompat.call("Followers", "takesOrders", new Class<?>[] {Entity.class, ServerPlayer.class}, false, body, player));
	}

	/** Whether {@code player} may set a relic on {@code body}: living, in play, not on their side, and not a player they can't fight. */
	static boolean fair(ServerPlayer player, LivingEntity body) {
		return body != player && body.isAlive() && !body.isSpectator() && !(body instanceof ArmorStand) && !friend(player, body)
			&& !(body instanceof Player other && (other.isCreative() || !player.canHarmPlayer(other)));
	}

	/** Where {@code player}'s look first meets a block within {@code reach}, or the end of that reach (a miss). */
	static HitResult wall(ServerPlayer player, double reach) {
		Vec3 eye = player.getEyePosition();
		return player.level().clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
	}

	/** The nearest body {@code wanted} that {@code player}'s crosshair is on within {@code reach}, with no block before it; or null. Their own mount is passed over. */
	static @Nullable LivingEntity sighted(ServerPlayer player, double reach, Predicate<LivingEntity> wanted) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = wall(player, reach).getLocation();
		LivingEntity best = null;
		double nearest = Double.MAX_VALUE;
		for (LivingEntity body : player.level().getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1.0), e -> e.getRootVehicle() != player.getRootVehicle() && e.isPickable() && wanted.test(e))) {
			Vec3 at = body.getBoundingBox().inflate(0.3).clip(eye, end).orElse(null);
			if (at != null && at.distanceToSqr(eye) < nearest) {
				nearest = at.distanceToSqr(eye);
				best = body;
			}
		}
		return best;
	}

	/** Just in front of {@code player}'s eyes and a little down: where what they hold up is. */
	static Vec3 held(ServerPlayer player) {
		return player.getEyePosition().add(player.getLookAngle().scale(0.6)).subtract(0.0, 0.2, 0.0);
	}
}
