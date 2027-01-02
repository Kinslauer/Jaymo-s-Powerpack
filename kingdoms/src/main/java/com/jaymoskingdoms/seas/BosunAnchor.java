package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.component.CustomModelData;

/**
 * The bosun's anchor (Andy's pick a1, 2027-01-01, from the harpoon drowned of the film): a ship's anchor carried by the big
 * bosun of the {@link com.jaymoskingdoms.HindsMen Hind's men}, and by whoever he leaves it to. Slow, in both hands, and it
 * puts people on their backs. A blow held to the full (Powers' fight core), or use held and let go, throws it out on its
 * chain ({@link BosunAnchorThrown}); what it bites is dragged in. The anchor never leaves its stack: while it's out the hand
 * holds the chain's end, so none can be lost or doubled.
 */
public final class BosunAnchor {
	/** Over the plain hand (half hearts), and the speed it's swung at. */
	static final float DAMAGE = 9.0F, SPEED = -3.3F;
	/** How long it lays someone out (ticks), and how long before it can do that to the same one again. */
	static final int DOWN = 26, DOWN_REST = 70;
	/** Between throws (ticks). */
	static final int REST = 50;

	public static Item ITEM;
	public static EntityType<BosunAnchorThrown> THROWN;

	/** Who has theirs out, and when each one it felled may be felled again. */
	private static final Map<UUID, BosunAnchorThrown> OUT = new HashMap<>();
	private static final Map<UUID, Long> FELLED = new HashMap<>();

	private BosunAnchor() {
	}

	public static void register() {
		ResourceKey<EntityType<?>> thrown = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("bosun_anchor"));
		THROWN = Registry.register(BuiltInRegistries.ENTITY_TYPE, thrown, EntityType.Builder.<BosunAnchorThrown>of(BosunAnchorThrown::new, MobCategory.MISC)
			.noLootTable().noSave().sized(0.7F, 0.7F).clientTrackingRange(10).updateInterval(1).build(thrown));
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("bosun_anchor"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new BosunAnchorItem(new Item.Properties().setId(key)
			.sword(ToolMaterial.IRON, DAMAGE, SPEED).rarity(Rarity.RARE)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.insertAfter(Items.NETHERITE_SWORD, ITEM));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((target, source, base, taken, blocked) -> {
			if (!blocked && taken > 0.0F && source.getEntity() instanceof LivingEntity by && source.getDirectEntity() == by && carries(by) && !out(by.getMainHandItem())) {
				fell(target, by.level().getGameTime());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OUT.clear();
			FELLED.clear();
		});
		heldBlows(player -> {
			if (carries(player)) {
				cast(player, player.getXRot(), player.getYRot());
			}
		});
	}

	/** Tells {@code told} of every blow a player held to the full and let go (Powers' {@code fight.Hold.FULLY}); never, without Powers. */
	@SuppressWarnings("unchecked")
	private static void heldBlows(Consumer<ServerPlayer> told) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			((List<Consumer<ServerPlayer>>)Class.forName("com.jaymospowers.fight.Hold").getField("FULLY").get(null)).add(told);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers has no held blows to hear of (older Powers?)", e);
		}
	}

	public static boolean carries(LivingEntity who) {
		return who.getMainHandItem().is(ITEM);
	}

	/** Whether {@code stack}'s anchor is out on its chain just now. */
	static boolean out(ItemStack stack) {
		CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
		return data != null && Boolean.TRUE.equals(data.getBoolean(0));
	}

	/** Whether {@code who} has one out. */
	public static boolean hasOut(LivingEntity who) {
		BosunAnchorThrown thrown = OUT.get(who.getUUID());
		return thrown != null && !thrown.isRemoved();
	}

	/** {@code who} lets fly the anchor in their main hand that way; false if it's out already, still resting, or there's none. */
	public static boolean cast(LivingEntity who, float xRot, float yRot) {
		ItemStack stack = who.getMainHandItem();
		if (!(who.level() instanceof ServerLevel level) || !stack.is(ITEM) || hasOut(who)
			|| who instanceof ServerPlayer player && player.getCooldowns().isOnCooldown(stack)) {
			return false;
		}
		BosunAnchorThrown thrown = new BosunAnchorThrown(level, who);
		thrown.shootFromRotation(who, xRot, yRot, 0.0F, BosunAnchorThrown.CAST_SPEED, 0.5F);
		if (!level.addFreshEntity(thrown)) {
			return false;
		}
		OUT.put(who.getUUID(), thrown);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(true), List.of(), List.of()));
		level.playSound(null, who.blockPosition(), SoundEvents.CHAIN_FALL, who.getSoundSource(), 1.4F, 0.6F);
		level.playSound(null, who.blockPosition(), SoundEvents.TRIDENT_THROW.value(), who.getSoundSource(), 1.0F, 0.5F);
		return true;
	}

	/** {@code who}'s anchor is back in hand. */
	static void back(UUID who, LivingEntity holder) {
		OUT.remove(who);
		if (holder == null) {
			return;
		}
		for (ItemStack stack : List.of(holder.getMainHandItem(), holder.getOffhandItem())) {
			home(stack);
		}
		if (holder instanceof ServerPlayer player) {
			player.getCooldowns().addCooldown(new ItemStack(ITEM), REST);
		}
		holder.level().playSound(null, holder.blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	static void home(ItemStack stack) {
		if (stack.is(ITEM) && out(stack)) {
			stack.remove(DataComponents.CUSTOM_MODEL_DATA);
		}
	}

	/** Lays {@code target} on their back, if it hasn't only just done so. */
	static void fell(LivingEntity target, long now) {
		if (!target.isAlive() || FELLED.getOrDefault(target.getUUID(), 0L) > now) {
			return;
		}
		if (FELLED.size() > 64) {
			FELLED.values().removeIf(until -> until <= now);
		}
		if (PowersCompat.legSweep(target, DOWN, true)) {
			FELLED.put(target.getUUID(), now + DOWN_REST);
		}
	}
}
