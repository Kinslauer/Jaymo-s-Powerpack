package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.Stacked;
import com.jaymoskitchen.climate.coldsweat.SoulStalkBlock;
import com.jaymoskitchen.climate.coldsweat.SoulStalkFeature;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * Cold Sweat's Nether pair (Andy's Cold Sweat picks, 2026-12-24), on our body heat. The block, the lamp's ways and the art
 * come from Cold Sweat by Mikul (GPL-3.0, an unofficial port with his blessing; {@code LICENSE_cold_sweat}).
 * <ul>
 * <li><b>Soul stalk</b> ({@link SoulStalkBlock}): a tall, faint-glowing plant of soul sand and soul soil, wild in the
 * Nether ({@link SoulStalkFeature}: every Nether land now and then, soul sand valleys often). It grows faster the hotter
 * the air at its foot; glowstone dust grows it at once. Its <b>soul sprouts</b> are its seed, and eaten (always, full or
 * not) they put out a fire on you and cool you as a cool food ({@code jaymoskitchen:cool_foods}).</li>
 * <li><b>Soulspring lamp</b> ({@link SoulspringLamp}): held in a hand in the Nether where the air is hotter than warm, it
 * burns: you and everyone within {@link #LAMP_REACH} blocks have the land's heat pulled down toward just under warm
 * ({@link #lamp}). It burns soul sprouts (click them onto it in your inventory) and draws a soul from a living thing you
 * hit with it, once each.</li>
 * </ul>
 */
public final class ColdSweatSoul {
	/** Most fuel a lamp holds, and what one soul sprout gives. */
	public static final double MAX_FUEL = 64.0, SPROUT_FUEL = 4.0;
	/** How far a burning lamp reaches. */
	static final double LAMP_REACH = 5.0;
	/** Cold Sweat's lamp strength: it takes 60% off the land's heat, but not below just under warm. */
	static final float LAMP_STRENGTH = 0.6F, LAMP_FLOOR = BodyHeat.WARM * 0.99F;
	/** Ticks one burning lamp keeps a player's air eased after its last look (it looks every 5 ticks). */
	static final long LAMP_HOLDS = 30L;

	public static final TagKey<Item> GROWS_SOUL_STALK = TagKey.create(Registries.ITEM, JaymosKitchen.id("grows_soul_stalk"));
	public static final TagKey<Block> GROWS_ON = TagKey.create(Registries.BLOCK, JaymosKitchen.id("soul_stalk_grows_on"));
	public static final TagKey<Block> SOUL_SAND_REPLACEABLE = TagKey.create(Registries.BLOCK, JaymosKitchen.id("soul_sand_replaceable"));

	public static Block SOUL_STALK;
	public static Item SOUL_SPROUT, SOULSPRING_LAMP;
	public static SoundEvent LAMP_ON, LAMP_OFF;

	/** On a living thing: a lamp has drawn its soul (it gives fuel once). */
	public static final AttachmentType<Boolean> SOUL_DRAWN = AttachmentRegistry.create(JaymosKitchen.id("soul_drawn"),
		builder -> builder.persistent(Codec.BOOL));

	/** Players eased by a burning lamp, and the game time that ease lasts to. */
	private static final Map<UUID, Long> EASED = new HashMap<>();

	private ColdSweatSoul() {
	}

	static void register() {
		LAMP_ON = sound("soulspring_lamp.on");
		LAMP_OFF = sound("soulspring_lamp.off");
		SoulspringLamp.registerComponents();

		ResourceKey<Block> stalkKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("soul_stalk"));
		SOUL_STALK = Registry.register(BuiltInRegistries.BLOCK, stalkKey, new SoulStalkBlock(BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_LIGHT_BLUE).sound(SoundType.BIG_DRIPLEAF).strength(0.0F, 0.5F).randomTicks()
			.lightLevel(state -> state.getValue(SoulStalkBlock.SECTION).hasFruit() ? 4 : 0).noOcclusion().noCollision()
			.pushReaction(PushReaction.DESTROY).setId(stalkKey)));

		ResourceKey<Item> sproutKey = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("soul_sprout"));
		SOUL_SPROUT = Registry.register(BuiltInRegistries.ITEM, sproutKey, new SoulSproutItem(SOUL_STALK, new Item.Properties()
			.useItemDescriptionPrefix()
			.food(new FoodProperties.Builder().nutrition(3).saturationModifier(0.5F).alwaysEdible().build(),
				Consumables.defaultFood().consumeSeconds(0.8F).build())
			.setId(sproutKey)));

		ResourceKey<Item> lampKey = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("soulspring_lamp"));
		SOULSPRING_LAMP = Registry.register(BuiltInRegistries.ITEM, lampKey, new SoulspringLamp(SoulspringLamp.properties().setId(lampKey)));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(SoulspringLamp.full()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> output.insertAfter(Items.NETHER_WART, SOUL_SPROUT));

		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKitchen.id("soul_stalk"), SoulStalkFeature.CODEC);
		ResourceKey<PlacedFeature> rare = ResourceKey.create(Registries.PLACED_FEATURE, JaymosKitchen.id("soul_stalk"));
		ResourceKey<PlacedFeature> common = ResourceKey.create(Registries.PLACED_FEATURE, JaymosKitchen.id("soul_stalk_common"));
		BiomeModifications.addFeature(BiomeSelectors.tag(BiomeTags.IS_NETHER).and(BiomeSelectors.excludeByKey(Biomes.SOUL_SAND_VALLEY)),
			GenerationStep.Decoration.VEGETAL_DECORATION, rare);
		BiomeModifications.addFeature(BiomeSelectors.includeByKey(Biomes.SOUL_SAND_VALLEY), GenerationStep.Decoration.VEGETAL_DECORATION, common);

		// a lamp in your main hand draws the soul of a living thing you hit, once: Cold Sweat's min(8, half its most health)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> {
			if (source.getEntity() instanceof Player attacker && !(victim instanceof Player)
				&& attacker.getMainHandItem().getItem() instanceof SoulspringLamp && victim.level() instanceof ServerLevel level) {
				ItemStack lamp = attacker.getMainHandItem();
				if (SoulspringLamp.fuel(lamp) < MAX_FUEL && !victim.is(EntityTypeTags.UNDEAD) && !victim.getAttachedOrElse(SOUL_DRAWN, false)) {
					victim.setAttached(SOUL_DRAWN, true);
					SoulspringLamp.addFuel(lamp, (int) Math.min(8.0F, victim.getMaxHealth() / 2.0F));
					int count = (int) Mth.clamp(victim.getBbWidth() * victim.getBbWidth() * victim.getBbHeight() * 3.0F, 5.0F, 50.0F);
					level.sendParticles(ParticleTypes.SOUL, victim.getX(), victim.getY() + victim.getBbHeight() / 2.0F, victim.getZ(), count,
						victim.getBbWidth() / 2.0F, victim.getBbHeight() / 2.0F, victim.getBbWidth() / 2.0F, 0.05);
					level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(), LAMP_ON, attacker.getSoundSource(), 1.0F,
						1.3F + attacker.getRandom().nextFloat() / 5.0F);
				}
			}
			return true;
		});
	}

	private static SoundEvent sound(String path) {
		Identifier id = JaymosKitchen.id(path);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	/** The chance a soul stalk grows a step on a random tick: Cold Sweat's 5%, up to all of it as its foot's air goes from freezing to overheating. */
	public static double growChance(ServerLevel level, BlockPos base) {
		float air = AirGauge.air(level, base);
		return 0.05 + 0.95 * Mth.clamp((air - AirGauge.COLDEST) / (AirGauge.HOTTEST - AirGauge.COLDEST), 0.0F, 1.0F);
	}

	/** Whether a lamp held by {@code holder} should burn here: in the Nether, where the air is hotter than warm. */
	static boolean lampBurns(ServerLevel level, LivingEntity holder) {
		return Stacked.realm(level, holder.getY()) == Level.NETHER && AirGauge.air(level, holder.blockPosition()) > BodyHeat.WARM;
	}

	/** A burning lamp near {@code player}: keep their air eased for a moment. */
	static void ease(ServerPlayer player) {
		EASED.put(player.getUUID(), player.level().getGameTime() + LAMP_HOLDS);
	}

	/** The land's air for {@code player}, eased by a burning lamp near them (called from {@link BodyHeat#ambient}). */
	static float lamp(ServerPlayer player, float air) {
		Long until = EASED.get(player.getUUID());
		if (until == null) {
			return air;
		}
		if (until < player.level().getGameTime()) {
			EASED.remove(player.getUUID());
			return air;
		}
		if (air < LAMP_FLOOR) {
			return air;
		}
		return Math.max(air * (1.0F - LAMP_STRENGTH), LAMP_FLOOR);
	}

	/** Soul sprouts: plant a soul stalk's bud, or eat one to put out a fire on you. */
	static final class SoulSproutItem extends BlockItem {
		SoulSproutItem(Block block, Item.Properties properties) {
			super(block, properties);
		}

		@Override
		public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
			entity.clearFire();
			return super.finishUsingItem(stack, level, entity);
		}
	}
}
