package com.jaymospowers.gear;

import com.jaymospowers.JaymosPowers;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The greatsword (Andy's pick c4, 2026-12-25), from DH1120's Cleave (MIT; ports/cleave/PORT.md): a two-handed blade
 * near as long as a man, the first weapon to fight on the new core ({@code fight/Swing}). Heavy in the hand and on the
 * ground too: thrown, it flies short and lands hard where it falls, stays there however long it's left, and isn't
 * swept up by walking over it: you pick it up on purpose, looking at it with the use key, into the hand if it's free.
 */
public final class Greatsword {
	/** Its blow (on top of the hand's 1) and its pace (on top of 4 a second): slow and heavy. */
	static final float DAMAGE = 6.0F, SPEED = -3.0F;
	static final int DURABILITY = 1200;
	/** How far you reach to pick it up (blocks), and how it leaves a throwing hand: forward, and up. */
	public static final double PICK_REACH = 3.0, THROW_FORWARD = 0.7, THROW_UP = 0.5;

	public static @Nullable Item ITEM;
	private static final Set<ItemEntity> DROPPED = Collections.newSetFromMap(new WeakHashMap<>());
	/** While someone picks one up on purpose: who, and which. */
	private static @Nullable ServerPlayer picker;
	private static @Nullable ItemEntity picked;

	private Greatsword() {
	}

	public static void init() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("greatsword"));
		ITEM = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)
			.sword(ToolMaterial.IRON, DAMAGE, SPEED)
			.durability(DURABILITY)
			.repairable(Items.BREEZE_ROD)
			.rarity(Rarity.UNCOMMON)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.insertAfter(Items.MACE, ITEM));
		PayloadTypeRegistry.serverboundPlay().register(Pick.TYPE, Pick.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pick.TYPE, (payload, context) -> pick(context.player(), payload.id()));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item && is(item.getItem())) {
				item.setUnlimitedLifetime();
				DROPPED.add(item);
				thrown(item);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> DROPPED.remove(entity));
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (!DROPPED.isEmpty()) {
				for (ItemEntity item : DROPPED.toArray(ItemEntity[]::new)) {
					if (item.level() == level) {
						settle(level, item);
					}
				}
			}
		});
	}

	public static boolean is(ItemStack stack) {
		return ITEM != null && stack.is(ITEM);
	}

	/** Just out of a player's hand: it leaves heavily, forward and up. */
	private static void thrown(ItemEntity item) {
		if (item.tickCount > 1 || !(item.getOwner() instanceof ServerPlayer thrower)) {
			return;
		}
		Vec3 forward = thrower.getLookAngle();
		item.setDeltaMovement(forward.scale(THROW_FORWARD).add(0.0, THROW_UP, 0.0));
		item.needsSync = true;
	}

	/** On the ground it stops dead, with a thud and a spray of whatever it landed on. */
	private static void settle(ServerLevel level, ItemEntity item) {
		if (!item.isAlive() || !item.onGround() || item.isInLava() || item.getDeltaMovement().lengthSqr() < 1.0E-5) {
			return;
		}
		if (item.getDeltaMovement().y < -0.12 || item.getDeltaMovement().horizontalDistanceSqr() > 0.01) {
			var below = level.getBlockState(item.blockPosition().below());
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, below), item.getX(), item.getY(), item.getZ(), 12, 0.3, 0.05, 0.3, 0.1);
			level.playSound(null, item.getX(), item.getY(), item.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.2F, 0.85F);
		}
		item.setDeltaMovement(Vec3.ZERO);
		item.needsSync = true;
	}

	/** Whether walking over {@code item} may pick it up: never for a greatsword, unless it's being picked up on purpose. */
	public static boolean pickable(ItemEntity item, Entity by) {
		return !is(item.getItem()) || picked == item && picker == by;
	}

	/** {@code player} reaches for the dropped greatsword {@code id}. */
	static void pick(ServerPlayer player, int id) {
		if (!(player.level().getEntity(id) instanceof ItemEntity item) || !item.isAlive() || !is(item.getItem()) || player.isSpectator()
			|| !reaches(player, item)) {
			return;
		}
		picker = player;
		picked = item;
		try {
			Inventory inventory = player.getInventory();
			int selected = inventory.getSelectedSlot();
			if (inventory.getItem(selected).isEmpty()) {
				// into the free hand
				ItemStack stack = item.getItem().copy();
				inventory.setItem(selected, stack);
				player.take(item, stack.getCount());
				item.discard();
			} else {
				item.playerTouch(player);
			}
		} finally {
			picker = null;
			picked = null;
		}
	}

	/** Whether {@code player} is looking at {@code item} within reach. */
	public static boolean reaches(net.minecraft.world.entity.player.Player player, ItemEntity item) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(PICK_REACH + 0.5));
		AABB box = item.getBoundingBox().inflate(0.45, 0.6, 0.45);
		return box.contains(eye) || box.clip(eye, end).isPresent();
	}

	/** A reach for a dropped greatsword (client to server). */
	public record Pick(int id) implements CustomPacketPayload {
		public static final Type<Pick> TYPE = new Type<>(JaymosPowers.id("greatsword_pick"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Pick> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeVarInt(p.id),
			buf -> new Pick(buf.readVarInt()));

		@Override
		public Type<Pick> type() {
			return TYPE;
		}
	}
}
