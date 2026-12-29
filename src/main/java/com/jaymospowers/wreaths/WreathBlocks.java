package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.fx.MagicFx;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Step 8 of the Farwatch wreaths: the nine star-iron brazier beacons, the Star-Iron Citadel Core, Solmeri Gilding, and
 * the Wayfarer's Conduit Staff.
 */
public final class WreathBlocks {
	// ---- tuning ----
	/** How near a wreath beacon refills a wreath (blocks), and how near a Citadel Core reaches (blocks). */
	public static final double BEACON_REACH = 8.0, CORE_REACH = 16.0;
	/** Charge gained per second (20-tick beat): 1000 / 200 = 5 seconds from empty to full. */
	public static final int BEACON_GAIN = 200, STAFF_GAIN = 80;

	private static final Map<SigilWreath, WreathBeaconBlock> BEACONS = new EnumMap<>(SigilWreath.class);
	public static CitadelCoreBlock CITADEL_CORE;
	public static Block SOLMERI_GILDING;
	public static WayfarerStaffItem WAYFARER_STAFF;
	public static BlockEntityType<WreathBeaconEntity> BEACON_ENTITY;
	public static BlockEntityType<CitadelCoreEntity> CORE_ENTITY;

	private WreathBlocks() {
	}

	static void init() {
		Set<Block> beaconSet = new HashSet<>();
		for (SigilWreath wreath : SigilWreath.values()) {
			String id = wreath.id + "_beacon";
			ResourceKey<Block> bKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id(id));
			WreathBeaconBlock block = Registry.register(BuiltInRegistries.BLOCK, bKey, new WreathBeaconBlock(BlockBehaviour.Properties.of()
				.mapColor(MapColor.COLOR_BLACK)
				.strength(4.0F, 12.0F)
				.requiresCorrectToolForDrops()
				.lightLevel(s -> 12)
				.noOcclusion()
				.sound(SoundType.NETHERITE_BLOCK)
				.setId(bKey), wreath));
			BEACONS.put(wreath, block);
			beaconSet.add(block);
			ResourceKey<Item> iKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
			Registry.register(BuiltInRegistries.ITEM, iKey, new BlockItem(block, new Item.Properties().setId(iKey).useBlockDescriptionPrefix().rarity(Rarity.RARE).fireResistant()));
		}
		BEACON_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosPowers.id("wreath_beacon"),
			new BlockEntityType<>(WreathBeaconEntity::new, Set.copyOf(beaconSet)));

		ResourceKey<Block> coreKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("citadel_core"));
		CITADEL_CORE = Registry.register(BuiltInRegistries.BLOCK, coreKey, new CitadelCoreBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.GOLD)
			.strength(6.0F, 1200.0F)
			.requiresCorrectToolForDrops()
			.lightLevel(s -> 15)
			.noOcclusion()
			.sound(SoundType.AMETHYST)
			.setId(coreKey)));
		ResourceKey<Item> coreItem = ResourceKey.create(Registries.ITEM, JaymosPowers.id("citadel_core"));
		Registry.register(BuiltInRegistries.ITEM, coreItem, new BlockItem(CITADEL_CORE, new Item.Properties().setId(coreItem).useBlockDescriptionPrefix().rarity(Rarity.EPIC).fireResistant()));
		CORE_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosPowers.id("citadel_core"),
			new BlockEntityType<>(CitadelCoreEntity::new, Set.of(CITADEL_CORE)));

		ResourceKey<Block> gildKey = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("solmeri_gilding"));
		SOLMERI_GILDING = Registry.register(BuiltInRegistries.BLOCK, gildKey, new Block(BlockBehaviour.Properties.of()
			.mapColor(MapColor.GOLD)
			.strength(3.0F, 6.0F)
			.requiresCorrectToolForDrops()
			.sound(SoundType.METAL)
			.setId(gildKey)));
		ResourceKey<Item> gildItem = ResourceKey.create(Registries.ITEM, JaymosPowers.id("solmeri_gilding"));
		Registry.register(BuiltInRegistries.ITEM, gildItem, new BlockItem(SOLMERI_GILDING, new Item.Properties().setId(gildItem).useBlockDescriptionPrefix().rarity(Rarity.UNCOMMON)));

		ResourceKey<Item> staffKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id("wayfarer_staff"));
		WAYFARER_STAFF = Registry.register(BuiltInRegistries.ITEM, staffKey, new WayfarerStaffItem(new Item.Properties()
			.setId(staffKey).stacksTo(1).rarity(Rarity.EPIC).fireResistant()));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(CITADEL_CORE);
			for (SigilWreath wreath : SigilWreath.values()) {
				output.accept(BEACONS.get(wreath));
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> output.accept(SOLMERI_GILDING));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(WAYFARER_STAFF));
	}

	/** The beacon block for {@code wreath} (null before {@link #init}). */
	public static @Nullable WreathBeaconBlock beacon(SigilWreath wreath) {
		return BEACONS.get(wreath);
	}

	/** Whether a Star-Iron Citadel Core stands within {@link #CORE_REACH} of {@code pos}. */
	public static boolean coreNear(ServerLevel level, BlockPos pos) {
		Vec3 at = Vec3.atCenterOf(pos);
		int reach = (int) CORE_REACH, x = pos.getX(), z = pos.getZ();
		for (int cx = x - reach >> 4; cx <= x + reach >> 4; cx++) {
			for (int cz = z - reach >> 4; cz <= z + reach >> 4; cz++) {
				if (!Loaded.made(level, new BlockPos(cx << 4, 0, cz << 4))) {
					continue;
				}
				for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
					if (be instanceof CitadelCoreEntity && Vec3.atCenterOf(be.getBlockPos()).distanceTo(at) <= CORE_REACH) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/**
	 * Called once per second from {@link SigilWreaths#beat}: recharges {@code player}'s worn wreath and any carried
	 * {@link WayfarerStaffItem} from nearby Citadel Cores, wreath beacons, or (for the staff) lit vanilla beacons.
	 */
	static void recharge(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 at = player.position();
		SigilWreath worn = SigilWreaths.working(player);
		ItemStack wreathStack = worn == null ? ItemStack.EMPTY : SigilWreaths.worn(player, worn);
		boolean needsWreath = !wreathStack.isEmpty() && SigilWreaths.charge(wreathStack) < SigilWreaths.CAPACITY;
		ItemStack staff = carriedStaffNeedingCharge(player);
		if (!needsWreath && staff.isEmpty()) {
			return;
		}

		BlockPos corePos = null;
		WreathBeaconBlock matchingBeacon = null;
		BlockPos matchingPos = null;
		WreathBeaconBlock anyBeacon = null;
		BlockPos anyPos = null;
		boolean vanillaBeacon = false;

		int reach = (int) CORE_REACH, x = (int) Math.floor(at.x), z = (int) Math.floor(at.z);
		for (int cx = x - reach >> 4; cx <= x + reach >> 4; cx++) {
			for (int cz = z - reach >> 4; cz <= z + reach >> 4; cz++) {
				if (!Loaded.made(level, new BlockPos(cx << 4, 0, cz << 4))) {
					continue;
				}
				for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
					double d = Vec3.atCenterOf(be.getBlockPos()).distanceTo(at);
					if (be instanceof CitadelCoreEntity && d <= CORE_REACH) {
						corePos = be.getBlockPos();
					} else if (be instanceof WreathBeaconEntity && d <= BEACON_REACH && be.getBlockState().getBlock() instanceof WreathBeaconBlock wb) {
						if (wb.wreath == worn) {
							matchingBeacon = wb;
							matchingPos = be.getBlockPos();
						}
						if (anyBeacon == null) {
							anyBeacon = wb;
							anyPos = be.getBlockPos();
						}
					} else if (be instanceof BeaconBlockEntity vb && d <= BEACON_REACH && !vb.getBeamSections().isEmpty()) {
						vanillaBeacon = true;
					}
				}
			}
		}

		if (needsWreath) {
			if (corePos != null) {
				int gain = matchingBeacon != null ? BEACON_GAIN * 2 : BEACON_GAIN;
				SigilWreaths.addCharge(wreathStack, gain);
				MagicFx.stroke(level, Vec3.atCenterOf(corePos), WreathWork.chest(player), new Vec3(0.0, 0.5, 0.0), 0.12F, worn.color, 10);
			} else if (matchingPos != null && matchingBeacon != null) {
				boolean boosted = coreNear(level, matchingPos);
				SigilWreaths.addCharge(wreathStack, boosted ? BEACON_GAIN * 2 : BEACON_GAIN);
				MagicFx.stroke(level, Vec3.atCenterOf(matchingPos).add(0.0, 0.35, 0.0), WreathWork.chest(player), new Vec3(0.0, 0.4, 0.0), 0.12F, matchingBeacon.wreath.color, 10);
			} else if (anyPos != null && anyBeacon != null && (worn == SigilWreath.MERCY || coreNear(level, anyPos))) {
				SigilWreaths.addCharge(wreathStack, BEACON_GAIN);
				MagicFx.stroke(level, Vec3.atCenterOf(anyPos).add(0.0, 0.35, 0.0), WreathWork.chest(player), new Vec3(0.0, 0.4, 0.0), 0.12F, anyBeacon.wreath.color, 10);
			}
		}

		if (!staff.isEmpty() && (corePos != null || anyPos != null || vanillaBeacon)) {
			WayfarerStaffItem.addCharge(staff, STAFF_GAIN);
			WreathWork.motes(level, player, MercyWreath.PALE, 2);
		}
	}

	private static ItemStack carriedStaffNeedingCharge(ServerPlayer player) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (s.getItem() instanceof WayfarerStaffItem && WayfarerStaffItem.charge(s) < WayfarerStaffItem.CAPACITY) {
				return s;
			}
		}
		return ItemStack.EMPTY;
	}
}
