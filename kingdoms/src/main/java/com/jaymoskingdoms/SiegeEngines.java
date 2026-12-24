package com.jaymoskingdoms;

import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import org.jspecify.annotations.Nullable;

/**
 * The siege engines players build ({@link SiegeEngine}): their plans, what their parts take, the fire pot, and the
 * gunner's loose from the attack key ({@link Loose}).
 */
public final class SiegeEngines {
	/** Powers' forged parts: an engine's iron goes in as a forged iron plate. */
	private static final Identifier LARGE_PLATE = Identifier.fromNamespaceAndPath("jaymospowers", "large_plate");
	private static final Identifier PART_MATERIAL = Identifier.fromNamespaceAndPath("jaymospowers", "part_material");

	/** Vanilla's stones for stone tools and stone crafting (cobblestone, cobbled deepslate, blackstone). */
	private static final TagKey<Item> STONE_CRAFTING = TagKey.create(Registries.ITEM, Identifier.withDefaultNamespace("stone_crafting_materials"));
	private static final TagKey<Item> STONE_TOOL = TagKey.create(Registries.ITEM, Identifier.withDefaultNamespace("stone_tool_materials"));

	/** What engines' parts take. */
	public static final SiegeEngine.Need LOGS = new SiegeEngine.Need("logs", 8, s -> s.is(ItemTags.LOGS), Items.OAK_LOG);
	public static final SiegeEngine.Need PLANKS = new SiegeEngine.Need("planks", 12, s -> s.is(ItemTags.PLANKS), Items.OAK_PLANKS);
	public static final SiegeEngine.Need ROPE = new SiegeEngine.Need("rope", 6, s -> s.is(Items.STRING), Items.STRING);
	public static final SiegeEngine.Need STONES = new SiegeEngine.Need("stones", 16, SiegeEngines::stone, Items.COBBLESTONE);
	public static final SiegeEngine.Need IRON = new SiegeEngine.Need("iron", 2, SiegeEngines::ironFitting, Items.IRON_INGOT);

	public static Item TREBUCHET_PLANS, FIRE_POT, BOLT_THROWER_PLANS, BOLT, BOMBARD_PLANS, ARROW_CART_PLANS, COVERED_RAM_PLANS, MANTLET_PLANS, SIEGE_TOWER_PLANS, MANGONEL_PLANS;

	private SiegeEngines() {
	}

	static void register() {
		Trebuchet.register();
		TREBUCHET_PLANS = item("trebuchet_plans", p -> new Plans(p.stacksTo(1), () -> Trebuchet.TYPE, Trebuchet.PARTS, false));
		FIRE_POT = item("fire_pot", p -> new Tipped(p.stacksTo(16), "item.jaymoskingdoms.fire_pot.tip"));
		BoltThrower.register();
		SiegeBolt.register();
		BOLT_THROWER_PLANS = item("bolt_thrower_plans", p -> new Plans(p.stacksTo(1), () -> BoltThrower.TYPE, BoltThrower.PARTS, true));
		BOLT = item("siege_bolt", p -> new Tipped(p.stacksTo(16), "item.jaymoskingdoms.siege_bolt.tip"));
		Bombard.register();
		BOMBARD_PLANS = item("bombard_plans", p -> new Plans(p.stacksTo(1), () -> Bombard.TYPE, Bombard.PARTS, true));
		ArrowCart.register();
		ARROW_CART_PLANS = item("arrow_cart_plans", p -> new Plans(p.stacksTo(1), () -> ArrowCart.TYPE, ArrowCart.PARTS, true));
		CoveredRam.register();
		COVERED_RAM_PLANS = item("covered_ram_plans", p -> new Plans(p.stacksTo(1), () -> CoveredRam.TYPE, CoveredRam.PARTS, true));
		Mantlet.register();
		MANTLET_PLANS = item("mantlet_plans", p -> new Plans(p.stacksTo(1), () -> Mantlet.TYPE, Mantlet.PARTS, true));
		SiegeLadder.register();
		SiegeTower.register();
		SIEGE_TOWER_PLANS = item("siege_tower_plans", p -> new Plans(p.stacksTo(1), () -> SiegeTower.TYPE, SiegeTower.PARTS, false));
		FieldMangonel.register();
		MANGONEL_PLANS = item("mangonel_plans", p -> new Plans(p.stacksTo(1), () -> FieldMangonel.TYPE, FieldMangonel.PARTS, true));
		PayloadTypeRegistry.serverboundPlay().register(Loose.TYPE, Loose.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Loose.TYPE, (payload, context) -> {
			Player player = context.player();
			if (player.getVehicle() instanceof SiegeEngine engine && player.level() instanceof ServerLevel level) {
				engine.looseBy(level, player);
			}
		});
	}

	private static Item item(String id, Function<Item.Properties, Item> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key)));
	}

	/** A hammer of any kind: any item whose name ends in "hammer" (Powers' forge and smithing hammers, war hammers...). */
	public static boolean hammer(ItemStack stack) {
		return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().endsWith("hammer");
	}

	/** A stone for a counterweight or a sling: cobblestone, cobbled deepslate, blackstone and the like. */
	public static boolean stone(ItemStack stack) {
		return stack.is(STONE_CRAFTING) || stack.is(STONE_TOOL);
	}

	/**
	 * An engine's iron: a forged iron plate from Powers' Tinker Station (a Large Plate of iron, pig iron, steel...), as iron
	 * tools are forged and never crafted. Without Powers, an iron ingot.
	 */
	@SuppressWarnings("unchecked")
	public static boolean ironFitting(ItemStack stack) {
		Item plate = BuiltInRegistries.ITEM.getValue(LARGE_PLATE);
		if (plate == Items.AIR) {
			return stack.is(Items.IRON_INGOT);
		}
		if (!stack.is(plate)) {
			return false;
		}
		DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(PART_MATERIAL);
		Object material = type == null ? null : stack.get((DataComponentType<Object>) type);
		return material instanceof String id && (id.contains("iron") || id.contains("steel"));
	}

	/** What mends an engine: a plank, a log, or an iron plate. */
	public static boolean mends(ItemStack stack) {
		return stack.is(ItemTags.PLANKS) || stack.is(ItemTags.LOGS) || ironFitting(stack);
	}

	/** Gunner → server: loose the engine I sit at. */
	public record Loose() implements CustomPacketPayload {
		public static final Type<Loose> TYPE = new Type<>(JaymosKingdoms.id("siege_engine_loose"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Loose> CODEC = StreamCodec.unit(new Loose());

		@Override
		public Type<Loose> type() {
			return TYPE;
		}
	}

	/** An item with a line under its name. */
	static class Tipped extends Item {
		private final String tip;

		Tipped(Item.Properties properties, String tip) {
			super(properties);
			this.tip = tip;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable(this.tip).withStyle(ChatFormatting.GRAY));
		}
	}

	/**
	 * An engine's plans: used on the ground, its frame is set down there facing the way you face, to be built with a hammer.
	 * The tooltip lists what its parts take.
	 */
	public static final class Plans extends Item {
		private final java.util.function.Supplier<EntityType<? extends SiegeEngine>> type;
		private final java.util.List<SiegeEngine.Part> parts;
		/** Whether the engine rolls ({@link SiegeEngine#mobile}), for its tooltip. */
		private final boolean rolls;

		Plans(Item.Properties properties, java.util.function.Supplier<EntityType<? extends SiegeEngine>> type, java.util.List<SiegeEngine.Part> parts,
			boolean rolls) {
			super(properties);
			this.type = type;
			this.parts = parts;
			this.rolls = rolls;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymoskingdoms.siege_plans.tip").withStyle(ChatFormatting.GRAY));
			String id = BuiltInRegistries.ITEM.getKey(this).getPath();
			builder.accept(Component.translatable("item.jaymoskingdoms." + id + ".tip").withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("item.jaymoskingdoms.siege_plans.crew").withStyle(ChatFormatting.GRAY));
			if (this.rolls) {
				builder.accept(Component.translatable("item.jaymoskingdoms.siege_plans.rolls").withStyle(ChatFormatting.GRAY));
			}
			// what it takes in all, in the order it first goes up
			java.util.Map<String, Integer> takes = new java.util.LinkedHashMap<>();
			for (SiegeEngine.Part part : this.parts) {
				takes.merge(part.need().key(), part.need().count(), Integer::sum);
			}
			takes.forEach((key, count) -> builder.accept(Component.translatable("hud.jaymoskingdoms.engine.need", count,
				Component.translatable("hud.jaymoskingdoms.engine.need." + key)).withStyle(ChatFormatting.DARK_GRAY)));
		}

		@Override
		public InteractionResult useOn(UseOnContext context) {
			if (!(context.getLevel() instanceof ServerLevel level)) {
				return InteractionResult.SUCCESS;
			}
			BlockPos at = context.getClickedPos().relative(context.getClickedFace());
			if (context.getClickedFace() != Direction.UP || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)) {
				return InteractionResult.FAIL;
			}
			Player player = context.getPlayer();
			SiegeEngine engine = this.type.get().create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
			if (engine == null) {
				return InteractionResult.FAIL;
			}
			engine.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, player == null ? 0.0F : player.getYRot(), 0.0F);
			if (!level.noCollision(engine, engine.getBoundingBox().deflate(0.05))) {
				if (player != null) {
					player.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.no_room").withStyle(ChatFormatting.GRAY));
				}
				return InteractionResult.FAIL;
			}
			engine.setDown(player);
			level.addFreshEntity(engine);
			level.playSound(null, at, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
			context.getItemInHand().consume(1, player);
			return InteractionResult.SUCCESS;
		}
	}
}
