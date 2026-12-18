package com.jaymospowers.power.chrono.future;

import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Andy (2026-11-15): "This flashlight should only be found and available in the Future like all the guns." Illuminated's
 * flashlight (Lambda License, by LambdAurora and Akarys; shipped unchanged, read by id, never linked) is future tech, the
 * way TaCZ's modern guns are ({@code armory/TaczGuns}): its recipe is gone ({@code tinkering/Uncraftable}), it's in no
 * creative tab (so not in JEI either), and the only ones in the game are found in the future: in its chests (Lost
 * Cities' and every other chest loot rolled there, {@link #CHEST_CHANCE}) and in the off hands of the corpse zombies,
 * the dead who were people once ({@link #carry}), lit, so a beam swings through the dark ruins as they come. One brought
 * back from the future is yours to keep. Nothing here without Illuminated.
 * <p>
 * <b>Batteries</b> (Andy, 2026-12-18: "batteries are found items you swap in"): a flashlight's charge is its bar
 * ({@link #CHARGE} steps, one every {@link #DRAIN_EVERY} ticks it is lit in a player's hand: ten minutes of light). Spent,
 * it goes dark and won't switch on. The battery is Butterfingers' jacket cell ({@link #BATTERY}), found in the future's
 * camps and stashes and traded by the survivors: sneak and use the flashlight with one about you and it goes in, full
 * ({@link #swap}). Without Butterfingers a flashlight never runs down.
 * <p>
 * <b>Who carries one</b> (his picks): the survivors and the troopers switch theirs on at night and in dark rooms, and off
 * in the light ({@link #npc}); a gunner's is in the off hand under the gun's line, so it shines where the gun points (drawn
 * from the muzzle, {@code client.power.chrono.FlashlightBeams}). The dead keep theirs lit.
 */
public final class FutureFlashlights {
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded("illuminated");
	public static final Identifier ID = Identifier.fromNamespaceAndPath("illuminated", "flashlight");
	/** Illuminated's on/off switch on the flashlight (a boolean component). */
	static final Identifier ON = Identifier.fromNamespaceAndPath("illuminated", "on");

	/** The chance a chest's loot rolled in the future holds a flashlight. */
	static final float CHEST_CHANCE = 0.15F;
	/** The chance a corpse zombie carries one, and the chance it drops when it's put down. */
	static final float CARRY_CHANCE = 0.3F, DROP_CHANCE = 0.5F;
	/** The battery: Butterfingers' jacket cell. */
	static final Identifier BATTERY = Identifier.fromNamespaceAndPath("vectorbots", "jacket_cell");
	/** A full charge (steps), how often a lit one in a player's hand uses one (ticks), and how full a found one is at most. */
	static final int CHARGE = 120, DRAIN_EVERY = 100;
	static final float FOUND_FULL = 0.8F;
	/** An NPC's light is looked to this often (ticks), and is on below this much light where they stand (by day; always at night). */
	static final int NPC_EVERY = 40, NPC_DARK = 3;
	/** The chance a survivor's or trooper's light drops when they fall. */
	static final float NPC_DROP = 0.25F;

	private FutureFlashlights() {
	}

	static void init() {
		if (!LOADED) {
			return;
		}
		CreativeModeTabEvents.MODIFY_OUTPUT_ALL.register((tab, output) -> {
			output.getDisplayStacks().removeIf(FutureFlashlights::is);
			output.getSearchTabStacks().removeIf(FutureFlashlights::is);
		});
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			var key = table.unwrapKey();
			if (key.isEmpty() || !key.get().identifier().getPath().startsWith("chests/")
				|| context.getLevel().dimension() != Future.FUTURE || context.getRandom().nextFloat() >= CHEST_CHANCE) {
				return;
			}
			ItemStack light = flashlight(false);
			if (!light.isEmpty()) {
				charge(light, context.getRandom().nextFloat() * FOUND_FULL);
				drops.add(light);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(FutureFlashlights::drain);
		UseItemCallback.EVENT.register((player, world, hand) -> {
			ItemStack held = player.getItemInHand(hand);
			if (world.isClientSide() || !is(held) || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.PASS;
			}
			if (player.isShiftKeyDown() && swap(sp, held)) {
				return InteractionResult.SUCCESS;
			}
			if (!on(held) && spent(held)) {
				// dead: the switch clicks and nothing comes
				world.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.5F, 1.6F);
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});
	}

	// ---------------------------------------------------------------- the battery

	/** {@code count} batteries (Butterfingers' jacket cells); empty without Butterfingers. */
	static ItemStack battery(int count) {
		Item item = BuiltInRegistries.ITEM.getOptional(BATTERY).orElse(Items.AIR);
		return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item, count);
	}

	/** Batteries are in the game (so flashlights run down). */
	static boolean batteries() {
		return BuiltInRegistries.ITEM.containsKey(BATTERY);
	}

	/** Gives {@code stack} its charge bar, {@code full} (0-1) charged, if it has none yet. */
	static void charge(ItemStack stack, float full) {
		if (!batteries() || stack.has(DataComponents.MAX_DAMAGE)) {
			return;
		}
		stack.set(DataComponents.MAX_DAMAGE, CHARGE);
		stack.set(DataComponents.MAX_STACK_SIZE, 1);
		stack.setDamageValue(Math.round(CHARGE * (1.0F - full)));
	}

	/** Out of charge. */
	static boolean spent(ItemStack stack) {
		return batteries() && stack.has(DataComponents.MAX_DAMAGE) && stack.getDamageValue() >= stack.getMaxDamage();
	}

	/** Sneak + use: a battery about {@code player} goes into {@code light}, full. True if one did. */
	static boolean swap(ServerPlayer player, ItemStack light) {
		if (!batteries()) {
			return false;
		}
		charge(light, 1.0F);
		if (light.getDamageValue() == 0) {
			return false;
		}
		Item cell = BuiltInRegistries.ITEM.getValue(BATTERY);
		for (ItemStack s : player.getInventory()) {
			if (s.is(cell)) {
				if (!player.isCreative()) {
					s.shrink(1);
				}
				light.setDamageValue(0);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.COPPER_BULB_TURN_ON, SoundSource.PLAYERS, 0.7F, 1.4F);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.4F, 1.8F);
				return true;
			}
		}
		return false;
	}

	/** Every {@link #DRAIN_EVERY} ticks a lit flashlight in a player's hand uses a step; spent, it goes dark. */
	private static void drain(MinecraftServer server) {
		if (server.getTickCount() % DRAIN_EVERY != 0 || !batteries()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isCreative() || player.isSpectator()) {
				continue;
			}
			for (ItemStack held : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
				if (!is(held) || !on(held)) {
					continue;
				}
				// one from before batteries counts as full
				charge(held, 1.0F);
				held.setDamageValue(Math.min(held.getMaxDamage(), held.getDamageValue() + 1));
				if (spent(held)) {
					lit(held, false);
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.COPPER_BULB_TURN_OFF, SoundSource.PLAYERS, 0.6F, 0.7F);
				}
			}
		}
	}

	// ---------------------------------------------------------------- on and off

	/** Whether {@code stack} (a flashlight) is switched on. */
	@SuppressWarnings("unchecked")
	static boolean on(ItemStack stack) {
		DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(ON);
		return type != null && Boolean.TRUE.equals(stack.get((DataComponentType<Boolean>) type));
	}

	/** Switches {@code stack} (a flashlight) on or off. */
	@SuppressWarnings("unchecked")
	static void lit(ItemStack stack, boolean on) {
		DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(ON);
		if (type == null) {
			return;
		}
		if (on) {
			stack.set((DataComponentType<Boolean>) type, true);
		} else {
			stack.remove(type);
		}
	}

	/**
	 * From a survivor's or trooper's step: their light in the off hand, on at night or in a dark room, off in the light.
	 * Nothing if that hand holds something else.
	 */
	static void npc(ServerLevel level, Mob man) {
		if (!LOADED || (level.getGameTime() + man.getId()) % NPC_EVERY >= FutureSurvivors.STEP_EVERY) {
			return;
		}
		ItemStack off = man.getOffhandItem();
		if (!off.isEmpty() && !is(off)) {
			// a torch or lantern handed them before they had flashlights makes way for one; anything else stays
			net.minecraft.world.level.block.Block block = net.minecraft.world.level.block.Block.byItem(off.getItem());
			if (!(block instanceof net.minecraft.world.level.block.TorchBlock) && !(block instanceof net.minecraft.world.level.block.LanternBlock)) {
				return;
			}
			off = ItemStack.EMPTY;
		}
		boolean dark = (level.dimension() == Future.FUTURE && FutureStreets.night(level))
			|| level.getMaxLocalRawBrightness(BlockPos.containing(man.getEyePosition())) < NPC_DARK;
		if (off.isEmpty()) {
			ItemStack light = flashlight(dark);
			if (!light.isEmpty()) {
				man.setItemSlot(EquipmentSlot.OFFHAND, light);
				man.setDropChance(EquipmentSlot.OFFHAND, NPC_DROP);
			}
			return;
		}
		if (on(off) != dark) {
			ItemStack light = off.copy();
			lit(light, dark);
			man.setItemSlot(EquipmentSlot.OFFHAND, light);
		}
	}

	/** Whether {@code stack} is Illuminated's flashlight. */
	public static boolean is(ItemStack stack) {
		return LOADED && !stack.isEmpty() && ID.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}

	/** A flashlight, switched on or off; empty without Illuminated. */
	@SuppressWarnings("unchecked")
	static ItemStack flashlight(boolean on) {
		Item item = LOADED ? BuiltInRegistries.ITEM.getValue(ID) : Items.AIR;
		if (item == Items.AIR) {
			return ItemStack.EMPTY;
		}
		ItemStack stack = new ItemStack(item);
		DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(ON);
		if (on && type != null) {
			stack.set((DataComponentType<Boolean>) type, true);
		}
		return stack;
	}

	/** Now and then a corpse zombie (one of the dead who were people) comes with a lit flashlight in its off hand. */
	static void carry(Mob corpse, RandomSource random) {
		if (!LOADED || random.nextFloat() >= CARRY_CHANCE || !corpse.getOffhandItem().isEmpty()) {
			return;
		}
		ItemStack light = flashlight(true);
		if (!light.isEmpty()) {
			corpse.setItemSlot(EquipmentSlot.OFFHAND, light);
			corpse.setDropChance(EquipmentSlot.OFFHAND, DROP_CHANCE);
		}
	}
}
