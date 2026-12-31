package com.jaymoskingdoms.titans;

import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.bosses.StagedBoss;
import com.mojang.serialization.Codec;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Titan armour (rows A1 and A2), ported from Celestial Ascent by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}): its {@code TitanArmorItem}, {@code TitanAbilities} and {@code ArmorStages}, the
 * Titan set only. Its model and skins are the source's ({@code kingdoms/tools/titan_armour_port.py}), drawn by Armor Model
 * API ({@code client.bosses.TitanArmourClient}).
 * <ul>
 * <li><b>Forged at our forge</b>, never at a crafting grid: sneak and use one of Jaymo's Tinkering's smithing anvils (iron
 * or stone) with a netherite piece in hand, a titan's core in the other hand and {@link #FORGE_SHARDS} Titan Shards in
 * your pack, and the piece becomes the Titan piece of the core's element. It keeps what it had: its enchantments, its
 * name, its wear, its grade and gems. A Titan piece of another element is forged over to the core's with
 * {@link #REFORGE_SHARDS} shards, keeping its stage.</li>
 * <li><b>Each piece carries one element</b>. One piece of an element worn is its level I, two or more its level II:
 * <ul>
 * <li>Frost: no freezing (powder snow, a frost titan's cold), then frost walking over water.</li>
 * <li>Tide: water breathing, then fast swimming.</li>
 * <li>Storm: speed, then lightning strikes whoever hits you (once every {@link #STRIKE_WAIT} ticks at most).</li>
 * <li>Magma: no fire, then walking on lava (a crust that melts back behind you).</li>
 * </ul></li>
 * <li><b>It wears out like other armour</b>: it's armour with durability as any is, so Jaymo's Powers' armour wear rules
 * take it (less durability, broken not gone, no mending in a fight). A broken piece gives nothing.</li>
 * <li><b>It grows as you fight in it</b> (A2): every foe you kill gives each Titan piece you wear a third of its health as
 * resonance, and a boss gives half its health to everyone at the fight (within {@link StagedBoss#PLAYER_RANGE}). At
 * {@link #STAGE_TWO} a piece opens its second stage, at {@link #STAGE_THREE} its third: each more armour and toughness
 * ({@link #STAGE_ARMOUR}, {@link #STAGE_TOUGHNESS}; the third a little knockback resistance too) and new parts on the
 * model (its horns, pauldrons, knee plates and spurs, then the crown, the core, gauntlets and crystals).</li>
 * </ul>
 */
public final class TitanArmour {
	public static final String[] PIECES = {"helmet", "chestplate", "leggings", "boots"};
	static final ArmorType[] TYPES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	static final Item[] NETHERITE = {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS};
	/** The source's Titan numbers: durability, defence (boots, leggings, chestplate, helmet), enchantability, toughness, knockback. */
	static final int DURABILITY = 45, ENCHANTABILITY = 18;
	static final int[] DEFENCE = {4, 7, 9, 4};
	static final float TOUGHNESS = 4.0F, KNOCKBACK = 0.15F;
	/** Titan Shards it takes to forge a netherite piece, and to forge a Titan piece over to another element. */
	static final int FORGE_SHARDS = 4, REFORGE_SHARDS = 2;
	/** The resonance that opens a piece's second and third stages. */
	public static final int STAGE_TWO = 600, STAGE_THREE = 1800;
	/** What the second and third stages add to a piece: armour, toughness; the third knockback resistance too. */
	static final double[] STAGE_ARMOUR = {0.0, 0.0, 1.0, 2.0}, STAGE_TOUGHNESS = {0.0, 0.0, 0.5, 1.0};
	static final double STAGE_KNOCKBACK = 0.05;
	/** Storm: the speed it gives, and how often its lightning strikes back. Tide: water movement at level II. */
	static final double STORM_SPEED = 0.10, TIDE_SWIM = 0.5;
	static final int STRIKE_WAIT = 20;
	static final float STRIKE_DAMAGE = 6.0F;
	/** How long a kept effect lasts, and below what it's topped up (ticks). */
	static final int EFFECT_TICKS = 100, EFFECT_TOP_UP = 60;
	/** Frost walking's and lava walking's reach (blocks), and how long the ice and the crust last (ticks). */
	static final int WALK_RADIUS = 2, ICE_MIN = 60, ICE_MAX = 120, CRUST_MIN = 80, CRUST_MAX = 140;
	/** The Armor Model API's key in a piece's custom data, where its stage's model is named. */
	static final String MODEL_KEY = "armor_model_api";

	public static final TagKey<Item> REPAIRS = TagKey.create(Registries.ITEM, JaymosKingdoms.id("repairs_titan_armour"));
	public static DataComponentType<Integer> STAGE, RESONANCE;
	/** Each element's four pieces, helmet to boots. */
	public static final Map<Element, Item[]> ITEMS = new EnumMap<>(Element.class);
	/** Lava walked over by Magma II: it melts back to lava. */
	public static Block CRUST;

	private static final Identifier SPEED_ID = JaymosKingdoms.id("titan_storm_speed"), SWIM_ID = JaymosKingdoms.id("titan_tide_swim");
	private static final Map<UUID, Long> STRUCK = new HashMap<>();
	private static @Nullable MethodHandle bake;
	private static boolean lookedForBake;

	private TitanArmour() {
	}

	static void register() {
		STAGE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("titan_stage"),
			DataComponentType.<Integer>builder().persistent(Codec.intRange(1, 3)).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		RESONANCE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("titan_resonance"),
			DataComponentType.<Integer>builder().persistent(Codec.intRange(0, Integer.MAX_VALUE)).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		for (Element element : Element.values()) {
			ArmorMaterial material = new ArmorMaterial(DURABILITY, ArmorMaterials.makeDefense(DEFENCE[0], DEFENCE[1], DEFENCE[2], DEFENCE[3], DEFENCE[2]),
				ENCHANTABILITY, SoundEvents.ARMOR_EQUIP_NETHERITE, TOUGHNESS, KNOCKBACK, REPAIRS,
				ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id("titan_" + element.key)));
			Item[] items = new Item[PIECES.length];
			for (int i = 0; i < PIECES.length; i++) {
				int piece = i;
				ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(element.key + "_titan_" + PIECES[i]));
				items[i] = Registry.register(BuiltInRegistries.ITEM, key, new TitanArmourItem(new Item.Properties().setId(key)
					.humanoidArmor(material, TYPES[i]).rarity(Rarity.RARE).fireResistant(), element, piece));
			}
			ITEMS.put(element, items);
		}
		ResourceKey<Block> crust = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("titan_crust"));
		CRUST = Registry.register(BuiltInRegistries.BLOCK, crust, new Crust(BlockBehaviour.Properties.of().mapColor(MapColor.NETHER)
			.strength(0.5F).lightLevel(s -> 3).sound(SoundType.STONE).noLootTable().setId(crust)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			for (Item[] items : ITEMS.values()) {
				for (Item item : items) {
					output.accept(item);
				}
			}
		});
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isSecondaryUseActive() || player.isSpectator()
				|| !anvil(world.getBlockState(hit.getBlockPos()).getBlock()) || !(player.getOffhandItem().getItem() instanceof TitanCoreItem core)) {
				return InteractionResult.PASS;
			}
			int piece = netherite(player.getMainHandItem());
			boolean reforge = piece < 0 && player.getMainHandItem().getItem() instanceof TitanArmourItem titan && titan.element != core.element;
			if (piece < 0 && !reforge) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp && world instanceof ServerLevel level) {
				forge(sp, level, hit.getBlockPos(), core.element, reforge);
			}
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(TitanArmour::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(source.is(DamageTypeTags.IS_FREEZING) && entity instanceof Player p && level(p, Element.FROST) >= 1));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> struck(entity, source));
		ServerLivingEntityEvents.AFTER_DEATH.register(TitanArmour::died);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STRUCK.clear());
	}

	// ---- a piece's numbers ------------------------------------------------------------------------------------------

	public static int stage(ItemStack stack) {
		return stack.getOrDefault(STAGE, 1);
	}

	public static int resonance(ItemStack stack) {
		return stack.getOrDefault(RESONANCE, 0);
	}

	/** Whether {@code stack} is worn out (vanilla's or Jaymo's Tinkering's "Broken"): then it gives nothing. */
	static boolean broken(ItemStack stack) {
		if (stack.isBroken()) {
			return true;
		}
		DataComponentType<?> powers = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.fromNamespaceAndPath("jaymospowers", "broken"));
		return powers != null && Boolean.TRUE.equals(stack.get(powers));
	}

	/** Names the model of {@code stack}'s stage for Armor Model API (the first stage's is the renderer's own). */
	static void dress(ItemStack stack) {
		int stage = stage(stack);
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			if (stage <= 1) {
				tag.remove(MODEL_KEY);
			} else {
				CompoundTag model = tag.getCompoundOrEmpty(MODEL_KEY);
				model.putString("model", JaymosKingdoms.id("geo/titan_armour_stage" + stage + ".geo.json").toString());
				tag.put(MODEL_KEY, model);
			}
		});
	}

	// ---- the forge --------------------------------------------------------------------------------------------------

	/** Which netherite piece {@code stack} is (0 helmet to 3 boots), or -1. */
	private static int netherite(ItemStack stack) {
		for (int i = 0; i < NETHERITE.length; i++) {
			if (stack.is(NETHERITE[i])) {
				return i;
			}
		}
		return -1;
	}

	/** One of Jaymo's Tinkering's smithing anvils (iron or stone). */
	private static boolean anvil(Block block) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(block);
		return id.getNamespace().equals("jaymospowers") && (id.getPath().equals("smithing_anvil") || id.getPath().equals("stone_anvil"));
	}

	/** The piece in hand forged into {@code element}'s, with the core in the other hand and shards from the pack. */
	private static void forge(ServerPlayer player, ServerLevel level, BlockPos pos, Element element, boolean reforge) {
		ItemStack held = player.getMainHandItem();
		if (player.getCooldowns().isOnCooldown(held)) {
			return;
		}
		int need = reforge ? REFORGE_SHARDS : FORGE_SHARDS;
		Inventory inventory = player.getInventory();
		if (!player.isCreative() && inventory.countItem(Titans.TITAN_SHARD) < need) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.titan_armour.shards", need));
			level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.4F, 1.6F);
			return;
		}
		int piece = reforge ? ((TitanArmourItem)held.getItem()).piece : netherite(held);
		if (!player.isCreative()) {
			player.getOffhandItem().shrink(1);
			int left = need;
			for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
				ItemStack s = inventory.getItem(i);
				if (s.is(Titans.TITAN_SHARD)) {
					int take = Math.min(left, s.getCount());
					s.shrink(take);
					left -= take;
				}
			}
		}
		ItemStack made = held.transmuteCopy(ITEMS.get(element)[piece], 1);
		rebake(made);
		dress(made);
		player.setItemInHand(InteractionHand.MAIN_HAND, made);
		player.getCooldowns().addCooldown(made, 10);
		level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.8F, 0.9F);
		level.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.8F, 1.3F);
		com.jaymoskingdoms.Fx.burst(level, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, element.color, 1.0F, 20, 0.3, 0.2, 0.3);
		level.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 4, 0.2, 0.05, 0.2, 0.0);
	}

	/** Jaymo's Tinkering's {@code Grades.bake} on {@code stack} (its grade's numbers on the new item), when Powers is here. */
	private static void rebake(ItemStack stack) {
		if (!lookedForBake) {
			lookedForBake = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					bake = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.tinkering.smithing.Grades"), "bake",
						MethodType.methodType(void.class, ItemStack.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("TitanArmour: couldn't reach Jaymo's Tinkering's grades; a forged piece keeps its old numbers", e);
				}
			}
		}
		if (bake != null) {
			try {
				bake.invoke(stack);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("TitanArmour: couldn't bake a forged piece", e);
			}
		}
	}

	// ---- the elements -----------------------------------------------------------------------------------------------

	/** The level of {@code element} {@code player} wears: 0, 1 for one whole piece, 2 for two or more. */
	static int level(Player player, Element element) {
		int n = 0;
		for (EquipmentSlot slot : SLOTS) {
			ItemStack s = player.getItemBySlot(slot);
			if (s.getItem() instanceof TitanArmourItem titan && titan.element == element && !broken(s)) {
				n++;
			}
		}
		return Math.min(2, n);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) {
				continue;
			}
			int frost = level(player, Element.FROST), tide = level(player, Element.TIDE), storm = level(player, Element.STORM),
				magma = level(player, Element.MAGMA);
			ServerLevel level = player.level();
			if (frost >= 1) {
				player.setTicksFrozen(0);
				if (frost >= 2 && player.onGround()) {
					walk(level, player, Blocks.WATER.defaultBlockState(), Blocks.FROSTED_ICE.defaultBlockState(), ICE_MIN, ICE_MAX);
				}
			}
			if (magma >= 1) {
				player.clearFire();
				if (magma >= 2 && (player.onGround() || player.isInLava())) {
					walk(level, player, Blocks.LAVA.defaultBlockState(), CRUST.defaultBlockState(), CRUST_MIN, CRUST_MAX);
				}
			}
			if (player.tickCount % 10 != 0) {
				continue;
			}
			if (tide >= 1) {
				keep(player, MobEffects.WATER_BREATHING);
				if (tide >= 2 && player.isInWater()) {
					keep(player, MobEffects.DOLPHINS_GRACE);
				}
			}
			if (magma >= 1) {
				keep(player, MobEffects.FIRE_RESISTANCE);
			}
			modifier(player, Attributes.MOVEMENT_SPEED, SPEED_ID, storm >= 1 ? STORM_SPEED : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
			modifier(player, Attributes.WATER_MOVEMENT_EFFICIENCY, SWIM_ID, tide >= 2 ? TIDE_SWIM : 0.0, AttributeModifier.Operation.ADD_VALUE);
			for (int i = 0; i < SLOTS.length; i++) {
				ItemStack s = player.getItemBySlot(SLOTS[i]);
				int stage = s.getItem() instanceof TitanArmourItem && !broken(s) ? stage(s) : 0;
				String n = PIECES[i];
				modifier(player, Attributes.ARMOR, JaymosKingdoms.id("titan_stage_armour_" + n), STAGE_ARMOUR[stage], AttributeModifier.Operation.ADD_VALUE);
				modifier(player, Attributes.ARMOR_TOUGHNESS, JaymosKingdoms.id("titan_stage_toughness_" + n), STAGE_TOUGHNESS[stage],
					AttributeModifier.Operation.ADD_VALUE);
				modifier(player, Attributes.KNOCKBACK_RESISTANCE, JaymosKingdoms.id("titan_stage_knockback_" + n), stage == 3 ? STAGE_KNOCKBACK : 0.0,
					AttributeModifier.Operation.ADD_VALUE);
			}
		}
	}

	private static void keep(ServerPlayer player, Holder<MobEffect> effect) {
		MobEffectInstance now = player.getEffect(effect);
		if (now == null || !now.isInfiniteDuration() && now.getDuration() < EFFECT_TOP_UP) {
			player.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, 0, true, false, true));
		}
	}

	private static void modifier(ServerPlayer player, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation op) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (amount == 0.0) {
			if (instance.getModifier(id) != null) {
				instance.removeModifier(id);
			}
		} else {
			AttributeModifier had = instance.getModifier(id);
			if (had == null || had.amount() != amount) {
				instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
			}
		}
	}

	/** Frost or lava walking: the {@code from} source blocks round under the feet become {@code to}, which melts back. */
	private static void walk(ServerLevel level, ServerPlayer player, BlockState from, BlockState to, int min, int max) {
		BlockPos feet = player.blockPosition();
		RandomSource random = player.getRandom();
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-WALK_RADIUS, -1, -WALK_RADIUS), feet.offset(WALK_RADIUS, -1, WALK_RADIUS))) {
			if (pos.distToCenterSqr(player.getX(), pos.getY() + 0.5, player.getZ()) > WALK_RADIUS * WALK_RADIUS) {
				continue;
			}
			if (level.getBlockState(pos) == from && level.getBlockState(pos.above()).isAir()) {
				BlockPos at = pos.immutable();
				level.setBlockAndUpdate(at, to);
				level.scheduleTick(at, to.getBlock(), Mth.nextInt(random, min, max));
			}
		}
	}

	/** Storm II: whoever hits a wearer is struck by lightning (a bolt for show, and lightning's harm). */
	private static void struck(LivingEntity entity, DamageSource source) {
		if (!(entity instanceof ServerPlayer player) || !(source.getEntity() instanceof LivingEntity attacker) || attacker == player
			|| !attacker.isAlive() || level(player, Element.STORM) < 2) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = STRUCK.get(player.getUUID());
		if (last != null && now - last < STRIKE_WAIT && now >= last) {
			return;
		}
		STRUCK.put(player.getUUID(), now);
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.EVENT);
		if (bolt != null) {
			bolt.snapTo(attacker.position());
			bolt.setVisualOnly(true);
			level.addFreshEntity(bolt);
		}
		attacker.hurtServer(level, level.damageSources().lightningBolt(), STRIKE_DAMAGE);
	}

	// ---- resonance --------------------------------------------------------------------------------------------------

	/** Whether {@code e} is a boss: a staged boss, the dragon, the wither, or any of ours with a boss bar. */
	static boolean boss(LivingEntity e) {
		return e instanceof StagedBoss || e instanceof EnderDragon || e instanceof WitherBoss || BossBars.boss(e);
	}

	/** A kill: its resonance to the Titan pieces worn by its killer, or (a boss) by everyone at the fight. */
	private static void died(LivingEntity victim, DamageSource source) {
		if (!(victim.level() instanceof ServerLevel level) || victim instanceof Player) {
			return;
		}
		List<ServerPlayer> earners = new ArrayList<>();
		int worth;
		if (boss(victim)) {
			worth = (int)(victim.getMaxHealth() / 2.0F);
			earners.addAll(level.getEntitiesOfClass(ServerPlayer.class, victim.getBoundingBox().inflate(StagedBoss.PLAYER_RANGE),
				p -> p.isAlive() && !p.isSpectator()));
			if (source.getEntity() instanceof ServerPlayer killer && !earners.contains(killer)) {
				earners.add(killer);
			}
		} else if (source.getEntity() instanceof ServerPlayer killer
			&& (victim instanceof Enemy || victim instanceof Mob mob && mob.getTarget() == killer)) {
			worth = Mth.ceil(victim.getMaxHealth() / 3.0F);
			earners.add(killer);
		} else {
			return;
		}
		if (worth <= 0) {
			return;
		}
		for (ServerPlayer player : earners) {
			resonate(player, worth);
		}
	}

	/** {@code amount} resonance to each Titan piece {@code player} wears; a piece that opens a stage shows it. */
	static void resonate(ServerPlayer player, int amount) {
		for (EquipmentSlot slot : SLOTS) {
			ItemStack s = player.getItemBySlot(slot);
			if (!(s.getItem() instanceof TitanArmourItem titan) || stage(s) >= 3) {
				continue;
			}
			int was = stage(s);
			int now = Math.min(STAGE_THREE, resonance(s) + amount);
			s.set(RESONANCE, now);
			int stage = now >= STAGE_THREE ? 3 : now >= STAGE_TWO ? 2 : 1;
			if (stage > was) {
				s.set(STAGE, stage);
				dress(s);
				ServerLevel level = player.level();
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 1.2F);
				Vec3 at = player.position().add(0.0, 1.0, 0.0);
				com.jaymoskingdoms.Fx.burst(level, at.x, at.y, at.z, titan.element.color, 1.2F, 24, 0.4, 0.6, 0.4);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.titan_armour.stage", s.getHoverName(),
					Component.translatable("tooltip.jaymoskingdoms.titan_armour.stage_" + stage)).withColor(titan.element.color));
			}
		}
	}

	/** Magma II's crust over lava: it melts back to lava when its time is up. Ported from Celestial Ascent's CooledMagmaBlock. */
	static final class Crust extends Block {
		Crust(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
			level.setBlockAndUpdate(pos, Blocks.LAVA.defaultBlockState());
		}
	}
}
