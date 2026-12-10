package com.jaymoskitchen.tanning;

import com.jaymoskitchen.JaymosKitchen;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.MapColor;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.27) Andy: "Leather needs tanning", after SevTech Ages' (our own code and art):
 * <ol>
 * <li>animals drop a hide, never leather (their loot tables, and butchering on a block);</li>
 * <li>a hide with a work blade ({@link #WORK_BLADES}: the primitive knife and other knives) cuts into raw hide; a
 * rabbit hide gives one;</li>
 * <li>two raw hides, salt and water (a waterskin with a sip in it, or a water bucket) make two salted hides (Andy's
 * leather picks: one salted hide to each raw hide, so a whole hide comes to four leather);</li>
 * <li>hung on a drying rack it dries into a dried hide;</li>
 * <li>two dried hides, resin and water make wet tanned hides;</li>
 * <li>hung on the rack again they dry into leather.</li>
 * </ol>
 * Resin is bark ground on the hand grindstone; a work blade on the side of a log peels its bark (an axe's stripping
 * still sometimes does too, {@link Tanning}). Salt: Powers' salt crystals, lying in the water where rocks lie on land.
 * Leather can still be soaked in a bark cauldron into tanned leather for straps ({@link Tanning}). Crafting recipes that
 * keep the blade and the waterskin are {@link BladeRecipe}s.
 *
 * <p>Andy's leather picks: a raw hide hung on the rack and left alone dries into {@link #RAWHIDE}, the quick poor
 * leather for straps, bindings, waterskins, quivers, saddles and books (never armour); soaked, it goes soft
 * ({@link #SOFT_RAWHIDE}) until it dries again. A {@link TanningVat} of bark water takes salted or dried hides straight
 * to leather in a day. More animals give hides ({@link #HIDE_ANIMALS}, {@link #SMALL_HIDE_ANIMALS}), the small ones a
 * {@link #SMALL_HIDE}; other mods' pelts ({@link #PELTS}) cut into raw hides too. Salt crusts lie on desert and
 * badlands sand and in dry caves ({@link SaltCrusts}).
 */
public final class Hides {
	/** How long a load takes to dry on a rack (4 minutes), while it isn't rained on. */
	public static final int DRY_TICKS = 4800;
	/** How many of one thing a rack holds. */
	public static final int RACK_HOLDS = 4;
	/** Bark a work blade peels off a log. */
	static final int BARK_PER_PEEL = 1;

	/** The chance an animal of {@link #HIDE_ANIMALS} or {@link #SMALL_HIDE_ANIMALS} leaves its hide where it dies. */
	static final float HIDE_CHANCE = 0.75F;
	/** Soft rawhide out of the water dries back to rawhide, one stack in this many, every {@link #SOFT_EVERY} ticks. */
	static final int SOFT_DRY_ONE_IN = 24, SOFT_EVERY = 100;

	/** Animals sheep-sized and bigger that leave a whole hide though their own loot has none. */
	public static final TagKey<net.minecraft.world.entity.EntityType<?>> HIDE_ANIMALS = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("hide_animals"));
	/** Smaller furred and skinned animals, which leave a small hide (one raw hide's worth). */
	public static final TagKey<net.minecraft.world.entity.EntityType<?>> SMALL_HIDE_ANIMALS = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("small_hide_animals"));

	/**
	 * Other mods' hides and pelts, and how many raw hides a work blade cuts each into. They keep their own uses, and
	 * remember their animal like ours ({@link HideOrigin}).
	 */
	public static final java.util.Map<Identifier, Integer> PELTS = java.util.Map.of(
		Identifier.fromNamespaceAndPath("naturalist", "hide"), 4,
		Identifier.fromNamespaceAndPath("naturalist", "fur"), 2,
		Identifier.fromNamespaceAndPath("alexsmobs", "bear_fur"), 2,
		Identifier.fromNamespaceAndPath("alexsmobs", "bison_fur"), 2,
		Identifier.fromNamespaceAndPath("alexsmobs", "kangaroo_hide"), 1,
		Identifier.fromNamespaceAndPath("jaymoskingdoms", "beaver_pelt"), 1);

	/** Knives that cut hides and peel bark ({@code jaymoskitchen:work_blades}). */
	public static final TagKey<Item> WORK_BLADES = TagKey.create(Registries.ITEM, JaymosKitchen.id("work_blades"));

	public static Item HIDE;
	public static Item RAW_HIDE;
	public static Item SALTED_HIDE;
	public static Item DRIED_HIDE;
	public static Item WET_TANNED_HIDE;
	public static Item SMALL_HIDE;
	public static Item RAWHIDE;
	public static Item SOFT_RAWHIDE;
	public static Item SALT;
	public static Block SALT_LICK;
	public static Item RESIN;
	public static DryingRackBlock DRYING_RACK;
	public static BlockEntityType<DryingRackEntity> DRYING_RACK_ENTITY;

	private Hides() {
	}

	public static void register() {
		HIDE = item("hide", new Item.Properties());
		RAW_HIDE = item("raw_hide", new Item.Properties());
		SALTED_HIDE = item("salted_hide", new Item.Properties());
		DRIED_HIDE = item("dried_hide", new Item.Properties());
		WET_TANNED_HIDE = item("wet_tanned_hide", new Item.Properties());
		SMALL_HIDE = item("small_hide", new Item.Properties());
		RAWHIDE = item("rawhide", new Item.Properties());
		SOFT_RAWHIDE = item("soft_rawhide", new Item.Properties());
		// salt is set down on the ground as a salt lick (SaltLickBlock), which draws game; it keeps its item name
		ResourceKey<Block> lickKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("salt_lick"));
		SALT_LICK = Registry.register(BuiltInRegistries.BLOCK, lickKey, new com.jaymoskitchen.butchery.SaltLickBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.QUARTZ).instabreak().sound(BlockSoundSets.SAND).noCollision().noOcclusion().randomTicks().setId(lickKey)));
		ResourceKey<Item> saltKey = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("salt"));
		SALT = Registry.register(BuiltInRegistries.ITEM, saltKey, new BlockItem(SALT_LICK, new Item.Properties().setId(saltKey)));
		RESIN = item("resin", new Item.Properties());

		ResourceKey<Block> rackKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("drying_rack"));
		DRYING_RACK = Registry.register(BuiltInRegistries.BLOCK, rackKey, new DryingRackBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.WOOD).strength(1.0F).sound(BlockSoundSets.WOOD).noOcclusion().ignitedByLava().setId(rackKey)));
		ResourceKey<Item> rackItem = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("drying_rack"));
		Registry.register(BuiltInRegistries.ITEM, rackItem, new BlockItem(DRYING_RACK, new Item.Properties().setId(rackItem).useBlockDescriptionPrefix()));
		DRYING_RACK_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, JaymosKitchen.id("drying_rack"),
			new BlockEntityType<>(DryingRackEntity::new, java.util.Set.of(DRYING_RACK)));

		Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, JaymosKitchen.id("blade_crafting"), BladeRecipe.SERIALIZER);
		// sent to players so JEI shows it on a server (JEI only asks for minecraft's own)
		net.fabricmc.fabric.api.recipe.v1.sync.RecipeSynchronization.synchronizeRecipeSerializer(BladeRecipe.SERIALIZER);

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			for (Item item : List.of(HIDE, SMALL_HIDE, RAW_HIDE, RAWHIDE, SOFT_RAWHIDE, SALTED_HIDE, DRIED_HIDE, WET_TANNED_HIDE, SALT, RESIN)) {
				output.accept(new ItemStack(item));
			}
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(new ItemStack(DRYING_RACK)));

		HideOrigin.register();
		HideTraits.register();
		TanningVat.register();
		SaltCrusts.register();
		LeatherSalvage.register();
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(Hides::softening);

		// animals give hides, not leather, stamped with the animal (HideOrigin)
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			boolean entity = table.unwrapKey().map(key -> key.identifier().getPath().startsWith("entities/")).orElse(false);
			if (entity) {
				net.minecraft.world.entity.Entity animal = context.getOptional(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY);
				drops.replaceAll(drop -> HideOrigin.stamp(hideFor(drop), animal == null ? null : animal.getType()));
				if (animal != null) {
					moreHides(animal, drops, context.getRandom());
				}
			}
		});

		// a work blade on the side of a log peels its bark
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			ItemStack held = player.getItemInHand(hand);
			if (player.isSpectator() || !held.is(WORK_BLADES) || hit.getDirection().getAxis().isVertical()) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			BlockState state = level.getBlockState(pos);
			Block stripped = state.is(BlockTags.LOGS) ? stripped(state) : null;
			if (stripped == null) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server) {
				server.setBlock(pos, stripped.withPropertiesOf(state), Block.UPDATE_ALL_IMMEDIATE);
				server.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
				Block.popResourceFromFace(server, pos, hit.getDirection(), new ItemStack(Tanning.BARK, BARK_PER_PEEL));
				server.playSound(null, pos, SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 0.8F, 1.3F);
				held.hurtAndBreak(1, player, hand);
			}
			return InteractionResult.SUCCESS;
		});
	}

	private static Item item(String id, Item.Properties properties) {
		return item(id, Item::new, properties);
	}

	private static Item item(String id, Function<Item.Properties, Item> factory, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
	}

	/**
	 * Andy's leather picks: an animal with fur or skin whose own loot leaves no hide leaves one now and then, sized to
	 * it ({@link #HIDE_ANIMALS}, {@link #SMALL_HIDE_ANIMALS}). Never a young one's, nor a second one.
	 */
	static void moreHides(net.minecraft.world.entity.Entity animal, List<ItemStack> drops, net.minecraft.util.RandomSource random) {
		boolean big = animal.getType().builtInRegistryHolder().is(HIDE_ANIMALS), small = !big && animal.getType().builtInRegistryHolder().is(SMALL_HIDE_ANIMALS);
		if (!big && !small || animal instanceof net.minecraft.world.entity.AgeableMob young && young.isBaby()) {
			return;
		}
		for (ItemStack drop : drops) {
			if (isSkin(drop)) {
				return;
			}
		}
		if (random.nextFloat() < HIDE_CHANCE) {
			drops.add(HideOrigin.stamp(new ItemStack(big ? HIDE : SMALL_HIDE), animal.getType()));
		}
	}

	/** {@code c:hides}: any hide or pelt, ours or another mod's. */
	static final TagKey<Item> C_HIDES = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "hides"));

	/** A hide, fur or pelt of any kind (it came off the animal already). */
	static boolean isSkin(ItemStack stack) {
		return HideOrigin.carries(stack) || stack.is(C_HIDES);
	}

	/** One of {@link #PELTS}. */
	static boolean isPelt(ItemStack stack) {
		return !stack.isEmpty() && PELTS.containsKey(BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}

	/**
	 * Rawhide soaked through goes soft: carried into water, a player's rawhide is soft rawhide, no use for straps until it
	 * dries again, which it does out of the water and the rain after a while (or at once on a rack).
	 */
	private static void softening(net.minecraft.server.MinecraftServer server) {
		if (server.getTickCount() % SOFT_EVERY != 0 || RAWHIDE == null) {
			return;
		}
		for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) {
				continue;
			}
			boolean wet = player.isInWater();
			boolean dry = !wet && !player.level().isRainingAt(player.blockPosition().above());
			net.minecraft.world.entity.player.Inventory pockets = player.getInventory();
			for (int i = 0; i < pockets.getContainerSize(); i++) {
				ItemStack stack = pockets.getItem(i);
				if (wet && stack.is(RAWHIDE)) {
					pockets.setItem(i, HideOrigin.carry(stack, new ItemStack(SOFT_RAWHIDE, stack.getCount())));
				} else if (dry && stack.is(SOFT_RAWHIDE) && player.getRandom().nextInt(SOFT_DRY_ONE_IN) == 0) {
					pockets.setItem(i, HideOrigin.carry(stack, new ItemStack(RAWHIDE, stack.getCount())));
				}
			}
		}
	}

	/** Leather from an animal becomes that many hides; anything else stays as it is. */
	public static ItemStack hideFor(ItemStack drop) {
		return drop.is(Items.LEATHER) ? new ItemStack(HIDE, drop.getCount()) : drop;
	}

	/** What a stack hung on a drying rack dries into, or null if it doesn't go on one. */
	public static @Nullable ItemStack dried(ItemStack stack) {
		if (stack.is(RAW_HIDE) || stack.is(SOFT_RAWHIDE)) {
			// (leather picks) left alone on the rack, unsalted, a raw hide dries hard into rawhide
			return HideOrigin.carry(stack, new ItemStack(RAWHIDE));
		}
		if (stack.is(SALTED_HIDE)) {
			return HideOrigin.carry(stack, new ItemStack(DRIED_HIDE));
		}
		if (stack.is(WET_TANNED_HIDE)) {
			return HideOrigin.carry(stack, new ItemStack(Items.LEATHER));
		}
		if (stack.is(com.jaymoskitchen.herb.PmehFarming.FRESH_PMEH)) {
			return com.jaymoskitchen.herb.PmehFarming.dried(stack);
		}
		if (stack.is(com.jaymoskitchen.climate.WaterCarriers.BLADDER)) {
			// (water picks) a bladder dries into a flask
			return new ItemStack(com.jaymoskitchen.climate.WaterCarriers.BLADDER_FLASK);
		}
		if (stack.is(com.jaymoskitchen.vintner.Vintner.TEA_LEAVES)) {
			return new ItemStack(com.jaymoskitchen.vintner.Vintner.DRIED_TEA_LEAVES);
		}
		// (Hardrock picks) raw meat, fish and fruit dry into jerky and dried fruit, which keep
		if (com.jaymoskitchen.fresh.Curing.takes("dried", stack)) {
			ItemStack food = stack.copy();
			com.jaymoskitchen.fresh.Curing.cure(food, "dried");
			return food;
		}
		return null;
	}

	/** The stripped block of a log by name ({@code oak_log} to {@code stripped_oak_log}), or null if it's stripped already. */
	private static @Nullable Block stripped(BlockState log) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(log.getBlock());
		if (id.getPath().startsWith("stripped_")) {
			return null;
		}
		return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath(id.getNamespace(), "stripped_" + id.getPath())).orElse(null);
	}
}
