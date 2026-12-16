package com.jaymospowers.tinkering;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Stone and wooden tools are always Tinkers tools (Andy, 2026-12-16: "any stone tools carried by mobs or anything else
 * should be the tinkers tools with the visible binding. the vanilla recipe and item should be off"). The game's stone
 * and wooden pickaxe, axe, shovel, hoe, sword and spear are never handed out any more: each one becomes the Tinkers tool
 * of its kind, with a stone (or, for a wooden one, a wooden) head, a wooden handle and a string binding.
 * <ul>
 * <li>pickaxe: the pickaxe; axe: the hand axe; shovel and hoe: the mattock (it digs, chops and tills); sword: the sword;
 * spear: the javelin (the knapped spear tip goes together into it, {@code WeaponPartItem#weapon}).</li>
 * <li>The head is granite or diorite where the ground under whoever carries it is granite or diorite, blackstone where it's
 * blackstone or basalt. Whoever carries it may bind it with something else ({@link #BINDERS}: Jaymo's Kingdoms' goblins
 * bind theirs with vine, its barbarians with leather), and so may the loot table it comes from ({@link #tableBinding}).</li>
 * <li>Where one turns up: anything put in a living thing's hands or armour slots ({@code CrudeToolSlotMixin}), loot
 * tables (chests, drops, the bonus chest, fishing), villagers' and traders' offers, items lying on the ground, and a
 * player's inventory, the stack on their cursor and any container they have open (every {@link #SCAN_EVERY} ticks;
 * creative players are left alone, so the game's items can still be taken from the creative tab for testing). A Tinkers
 * tool stack made without its materials (a mod making {@code new ItemStack(tinker_pickaxe)}) gets them the same way.</li>
 * </ul>
 * Enchantments, a name, marks other mods put on it and how worn it is come along. JEI doesn't list the game's ones ({@code CrudeToolsJei}); their
 * recipes were already off.
 */
public final class CrudeTools {
	/** How often (ticks) players' inventories and open containers are looked over. */
	static final int SCAN_EVERY = 20;
	/** How far down (blocks) the ground under a carrier is looked at for granite, diorite or blackstone. */
	static final int GROUND_LOOK = 10;

	/**
	 * What a carrier binds its tools with (a material id: {@code "vine"}, {@code "leather"}, {@code "string"}), or null to
	 * leave it to the next one (string when none says). Jaymo's Kingdoms adds one (by reflection) for its camps.
	 */
	public static final List<Function<Entity, @Nullable String>> BINDERS = new ArrayList<>();

	private static final Map<Item, ToolType> STONE = Map.of(Items.STONE_PICKAXE, ToolType.PICKAXE, Items.STONE_AXE, ToolType.HAND_AXE,
		Items.STONE_SHOVEL, ToolType.MATTOCK, Items.STONE_HOE, ToolType.MATTOCK, Items.STONE_SWORD, ToolType.SWORD, Items.STONE_SPEAR,
		ToolType.JAVELIN);
	private static final Map<Item, ToolType> WOODEN = Map.of(Items.WOODEN_PICKAXE, ToolType.PICKAXE, Items.WOODEN_AXE, ToolType.HAND_AXE,
		Items.WOODEN_SHOVEL, ToolType.MATTOCK, Items.WOODEN_HOE, ToolType.MATTOCK, Items.WOODEN_SWORD, ToolType.SWORD, Items.WOODEN_SPEAR,
		ToolType.JAVELIN);

	private CrudeTools() {
	}

	static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			String binding = tableBinding(table.unwrapKey().map(key -> key.identifier().getPath()).orElse(""));
			Entity holder = context.getOptional(LootContextParams.THIS_ENTITY);
			Vec3 at = context.getOptional(LootContextParams.ORIGIN);
			drops.replaceAll(stack -> swap(stack, holder, context.getLevel(), at != null ? BlockPos.containing(at) : null, binding));
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!level.isClientSide() && entity instanceof AbstractVillager villager && villager.getTradingPlayer() == null) {
				swap(villager.getOffers(), villager);
			}
			return InteractionResult.PASS;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item && wants(item.getItem())) {
				item.setItem(swap(item.getItem(), null, level, item.blockPosition(), null));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(CrudeTools::scan);
	}

	/** The game's stone or wooden tool of any kind. */
	public static boolean vanilla(ItemStack stack) {
		return !stack.isEmpty() && (STONE.containsKey(stack.getItem()) || WOODEN.containsKey(stack.getItem()));
	}

	public static boolean vanilla(Item item) {
		return STONE.containsKey(item) || WOODEN.containsKey(item);
	}

	/** Whether {@code stack} needs swapping or finishing: the game's stone or wooden tool, or a Tinkers tool with no materials. */
	public static boolean wants(ItemStack stack) {
		return vanilla(stack) || raw(stack);
	}

	/** A Tinkers tool stack made without its materials. */
	private static boolean raw(ItemStack stack) {
		return !stack.isEmpty() && stack.getItem() instanceof TinkerTool && Tinkering.TOOL_MATERIALS != null && !stack.has(Tinkering.TOOL_MATERIALS)
			&& STONE.containsValue(((TinkerTool) stack.getItem()).type());
	}

	/** The Tinkers tool item the game's stone or wooden tool {@code item} becomes, or null if it isn't one. */
	public static @Nullable Item tinker(Item item) {
		ToolType type = STONE.getOrDefault(item, WOODEN.get(item));
		return type == null ? null : Tinkering.TOOLS.get(type);
	}

	/**
	 * The Tinkers tool the game's stone or wooden {@code item} becomes, made for {@code holder} (null: anyone): its head
	 * from the ground under them, its binding theirs. Anything else as a plain stack of it.
	 */
	public static ItemStack make(Item item, @Nullable Entity holder) {
		ItemStack stack = new ItemStack(item);
		return holder != null ? swap(stack, holder) : swap(stack, null, null, null, null);
	}

	/** {@code stack} as its Tinkers tool if it wants one, for {@code holder} (see {@link #make}); otherwise the same stack. */
	public static ItemStack swap(ItemStack stack, Entity holder) {
		return swap(stack, holder, holder.level(), holder.blockPosition(), null);
	}

	/**
	 * {@code stack} as its Tinkers tool if it wants one ({@link #wants}), otherwise the same stack. Its head is read from
	 * the ground at {@code at} in {@code level} (stone when either is null), its binding from {@code holder} and then
	 * {@code binding} (string when neither says).
	 */
	public static ItemStack swap(ItemStack stack, @Nullable Entity holder, @Nullable Level level, @Nullable BlockPos at, @Nullable String binding) {
		if (!wants(stack)) {
			return stack;
		}
		boolean wooden = WOODEN.containsKey(stack.getItem());
		ToolType type = stack.getItem() instanceof TinkerTool tool ? tool.type() : STONE.getOrDefault(stack.getItem(), WOODEN.get(stack.getItem()));
		if (type == null || Tinkering.TOOLS.get(type) == null) {
			return stack;
		}
		TinkerMaterial head = wooden ? TinkerMaterial.WOOD : rock(level, at);
		TinkerMaterial bind = binding(holder, binding);
		List<TinkerMaterial> materials = new ArrayList<>();
		for (ToolType.Slot part : type.parts) {
			materials.add(switch (part.part().kind) {
				case HEAD -> head;
				case BINDING -> bind;
				default -> TinkerMaterial.WOOD;
			});
		}
		ItemStack made = ToolStats.build(type, materials);
		// a mattock, sword or javelin has no binding part: its lashing is drawn in the binder's own
		ToolStats.lash(made, bind.id);
		// how worn it was, its enchantments and its name come along
		if (stack.isDamageableItem() && stack.getMaxDamage() > 0 && made.isDamageableItem()) {
			float worn = stack.getDamageValue() / (float) stack.getMaxDamage();
			made.setDamageValue(Math.min(made.getMaxDamage() - 1, Math.round(worn * made.getMaxDamage())));
		}
		// (and anything else put on it: its name, enchantments, lore, a mod's marks in its custom data; never what the
		// Tinkers tool sets for itself, nor its wear, done above)
		Set<DataComponentType<?>> own = made.getComponentsPatch().split().added().keySet();
		DataComponentPatch put = stack.getComponentsPatch()
			.forget(kind -> own.contains(kind) || kind == DataComponents.DAMAGE || kind == DataComponents.MAX_DAMAGE);
		if (!put.isEmpty()) {
			made.applyComponents(put);
		}
		made.setCount(Math.min(stack.getCount(), made.getMaxStackSize()));
		return made;
	}

	/**
	 * Whether {@code stack} is {@code item} itself or, for the game's stone or wooden tool, the Tinkers tool it becomes: a
	 * wooden one's has a wooden head, a stone one's a stone or flint head (or none yet). A mattock is both a shovel and a hoe.
	 */
	public static boolean is(ItemStack stack, Item item) {
		if (stack.is(item)) {
			return true;
		}
		Item tinker = tinker(item);
		if (tinker == null || !stack.is(tinker)) {
			return false;
		}
		String head = head(stack);
		if (WOODEN.containsKey(item)) {
			return head != null && head.startsWith("wood");
		}
		return head == null || head.startsWith("rock_") || head.equals(TinkerMaterial.FLINT.id);
	}

	/** The id of the material a Tinkers tool's head is made of (its first part), or null if it has none yet. */
	static @Nullable String head(ItemStack stack) {
		List<String> made = Tinkering.TOOL_MATERIALS == null ? null : stack.get(Tinkering.TOOL_MATERIALS);
		return made == null || made.isEmpty() ? null : made.get(0);
	}

	/**
	 * The head the ground at {@code at} gives: granite, diorite or blackstone where it's that, else plain stone. Reads
	 * only a chunk that is already whole ({@code getChunkNow}, which never waits, and on a server gives nothing off its
	 * own thread): a mob armed while its chunk is still generating (a wither skeleton placed with a fortress piece, on a
	 * world-gen worker) asked the level for that same chunk, and the worker and the server thread waited on each other
	 * for good (the Deck froze 90 s after starting, 2026-12-16). Such a mob gets plain stone.
	 */
	static TinkerMaterial rock(@Nullable Level level, @Nullable BlockPos at) {
		LevelChunk chunk = level == null || at == null ? null
			: level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(at.getX()), SectionPos.blockToSectionCoord(at.getZ()));
		if (chunk == null) {
			return TinkerMaterial.ROCK_STONE;
		}
		for (int down = 0; down <= GROUND_LOOK; down++) {
			BlockPos p = at.below(down);
			if (p.getY() < level.getMinY()) {
				break;
			}
			BlockState state = chunk.getBlockState(p);
			if (state.is(Blocks.GRANITE) || state.is(Blocks.POLISHED_GRANITE)) {
				return TinkerMaterial.ROCK_GRANITE;
			}
			if (state.is(Blocks.DIORITE) || state.is(Blocks.POLISHED_DIORITE)) {
				return TinkerMaterial.ROCK_DIORITE;
			}
			if (state.is(Blocks.BLACKSTONE) || state.is(Blocks.BASALT) || state.is(Blocks.POLISHED_BASALT)) {
				return TinkerMaterial.ROCK_BLACKSTONE;
			}
		}
		return TinkerMaterial.ROCK_STONE;
	}

	/** The binding {@code holder} gives its tools ({@link #BINDERS}), else {@code fallback}, else string. */
	static TinkerMaterial binding(@Nullable Entity holder, @Nullable String fallback) {
		if (holder != null) {
			for (Function<Entity, @Nullable String> binder : BINDERS) {
				String id = binder.apply(holder);
				TinkerMaterial m = id == null ? null : TinkerMaterial.byId(id);
				if (m != null) {
					return m;
				}
			}
		}
		TinkerMaterial m = fallback == null ? null : TinkerMaterial.byId(fallback);
		return m != null ? m : TinkerMaterial.STRING;
	}

	/** A loot table's own binding, by its path: goblins' vine, barbarians' and orcs' leather, or null (string). */
	static @Nullable String tableBinding(String path) {
		if (path.contains("goblin")) {
			return "vine";
		}
		return path.contains("barbarian") || path.contains("orc") ? "leather" : null;
	}

	/** Every offer that sells the game's stone or wooden tool sells its Tinkers one instead (same price, uses and the rest). */
	private static void swap(MerchantOffers offers, Entity seller) {
		for (int i = 0; i < offers.size(); i++) {
			MerchantOffer o = offers.get(i);
			ItemStack kin = swap(o.getResult(), seller);
			if (kin != o.getResult()) {
				offers.set(i, new MerchantOffer(o.getItemCostA(), o.getItemCostB(), kin, o.getUses(), o.getMaxUses(), o.getXp(),
					o.getPriceMultiplier(), o.getDemand()));
			}
		}
	}

	/** Each player's inventory, cursor and open container, every {@link #SCAN_EVERY} ticks (creative players left alone). */
	private static void scan(MinecraftServer server) {
		if (server.getTickCount() % SCAN_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isCreative() || player.isSpectator()) {
				continue;
			}
			Inventory inventory = player.getInventory();
			for (int i = 0; i < inventory.getContainerSize(); i++) {
				ItemStack stack = inventory.getItem(i);
				if (wants(stack)) {
					inventory.setItem(i, swap(stack, player));
				}
			}
			ItemStack carried = player.containerMenu.getCarried();
			if (wants(carried)) {
				player.containerMenu.setCarried(swap(carried, player));
			}
			if (player.containerMenu != player.inventoryMenu) {
				for (Slot slot : player.containerMenu.slots) {
					Container container = slot.container;
					if (container instanceof Inventory || !wants(slot.getItem())) {
						continue;
					}
					slot.set(swap(slot.getItem(), null, player.level(), player.blockPosition(), null));
				}
			}
		}
	}

	/** Whether a player is one whose things are left alone (creative, for testing). */
	public static boolean leftAlone(@Nullable Entity entity) {
		return entity instanceof Player player && (player.isCreative() || player.isSpectator());
	}
}
