package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.titans.Element;
import com.jaymoskingdoms.titans.Titans;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/**
 * A trade city's Titansmith and relic dealer ({@link TradeCities}), after Celestial Ascent's professions by lonitys (GNU
 * GPL v3; see {@code licenses/celestialascent/NOTICE}). The titans' leavings ({@link Titans}) are their trade:
 * <ul>
 * <li>At the <b>titan anvil</b> ({@link #atAnvil}) the Titansmith, in talk, <b>tempers</b> the weapon in your hand with a
 * titan's core you carry: the core is beaten into it for good, and it hits {@link #TEMPER_DAMAGE} harder and takes on the
 * titan's nature (storm: quicker; frost: it guards you; tide: you move freely in water; magma: fire burns you shorter).
 * Once to a weapon. And he <b>forges a sigil</b> of any element from {@link #SIGIL_SHARDS} Titan Shards, so a titan can
 * be woken again.</li>
 * <li>His trades buy titan shards, iron, diamonds and netherite scrap, and sell a netherite upgrade; the relic dealer's
 * sell the rare things of the world (echo shards, a heart of the sea, a nether star, elytra, a dragon's head) and buy
 * titan cores. Both are priced in emeralds as written and in the city's coin when the trades open
 * ({@link Currencies#localize}); they restock once a day.</li>
 * </ul>
 * Every fee is in the city's coin.
 */
public final class Titansmiths {
	/** The fees (emeralds' worth): tempering a weapon, forging a sigil. */
	static final long TEMPER_FEE = 40L, SIGIL_FEE = 15L;
	/** Shards a sigil takes. */
	static final int SIGIL_SHARDS = 6;
	/** How much harder a tempered weapon hits. */
	static final double TEMPER_DAMAGE = 3.0;
	/** How near the anvil (blocks) the Titansmith must be to work it. */
	static final double ANVIL = 8.0;
	/** Trades: their uses before the next day's restock, and the experience they give. */
	static final int USES = 8, XP = 10;

	/** The element of the titan core a weapon was tempered with. */
	public static DataComponentType<String> TEMPERED;
	/** The day a relic dealer or titansmith last restocked. */
	static final AttachmentType<Long> STOCKED = AttachmentRegistry.create(JaymosKingdoms.id("trade_city_stocked"), b -> b.persistent(Codec.LONG));

	private Titansmiths() {
	}

	static void register() {
		TEMPERED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("titan_tempered"),
			DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
		JaymosKingdoms.LOGGER.debug("titansmith stock: {}", STOCKED);
	}

	// ---- trades ------------------------------------------------------------------------------------------------------------

	/** {@code v}'s wares, made afresh once a day (a relic dealer's or a titansmith's; nothing for the rest). */
	static void restock(Villager v) {
		if (!(v.level() instanceof ServerLevel level)) {
			return;
		}
		boolean relics = TradeCities.is(v, TradeCities.Role.RELIC_DEALER), smith = TradeCities.is(v, TradeCities.Role.TITANSMITH);
		// the market steward sells the herald patterns
		boolean steward = TradeCities.is(v, TradeCities.Role.STEWARD);
		if (!relics && !smith && !steward) {
			return;
		}
		long day = Quests.day(level);
		if (v.getAttachedOrElse(STOCKED, -1L) == day && !v.getOffers().isEmpty()) {
			return;
		}
		v.setAttached(STOCKED, day);
		v.setOffers(steward ? HeraldPatterns.stewardWares() : relics ? relicWares() : smithWares());
	}

	private static MerchantOffer sells(int emeralds, ItemStack what) {
		return new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), what, USES, XP, 0.05F);
	}

	private static MerchantOffer buys(Item what, int count, int emeralds) {
		return new MerchantOffer(new ItemCost(what, count), new ItemStack(Items.EMERALD, emeralds), USES * 2, XP, 0.05F);
	}

	static MerchantOffers smithWares() {
		MerchantOffers o = new MerchantOffers();
		o.add(buys(Titans.TITAN_SHARD, 1, 5));
		o.add(buys(Items.IRON_INGOT, 8, 2));
		o.add(buys(Items.DIAMOND, 2, 6));
		o.add(buys(Items.NETHERITE_SCRAP, 1, 10));
		o.add(sells(6, new ItemStack(Items.IRON_BLOCK)));
		o.add(sells(24, new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE)));
		return o;
	}

	static MerchantOffers relicWares() {
		MerchantOffers o = new MerchantOffers();
		o.add(sells(8, new ItemStack(Items.ECHO_SHARD, 2)));
		o.add(sells(20, new ItemStack(Items.HEART_OF_THE_SEA)));
		o.add(sells(48, new ItemStack(Items.NETHER_STAR)));
		o.add(sells(64, new ItemStack(Items.ELYTRA)));
		o.add(sells(40, new ItemStack(Items.DRAGON_HEAD)));
		for (Element e : Element.values()) {
			o.add(buys(e.core(), 1, 30));
		}
		return o;
	}

	// ---- the forge ---------------------------------------------------------------------------------------------------------

	/** {@code player} used the titan anvil at {@code pos}: the Titansmith there works it for them. */
	static void atAnvil(ServerLevel level, ServerPlayer player, BlockPos pos) {
		Villager smith = TradeCities.nearest(level, pos, TradeCities.Role.TITANSMITH, ANVIL);
		if (smith == null) {
			player.sendOverlayMessage(Component.translatable("trade_city.jaymoskingdoms.forge.cold"));
			return;
		}
		talk(level, player, smith);
	}

	/** Whether {@code stack} is a weapon a core can be beaten into: one that strikes, not yet tempered. */
	static boolean temperable(ItemStack stack) {
		if (stack.isEmpty() || stack.has(TEMPERED)) {
			return false;
		}
		if (stack.has(DataComponents.WEAPON)) {
			return true;
		}
		boolean[] hits = {false};
		stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
			.forEach(EquipmentSlotGroup.MAINHAND, (a, m) -> hits[0] |= a.is(Attributes.ATTACK_DAMAGE));
		return hits[0];
	}

	private static int count(ServerPlayer player, Item item) {
		return player.getInventory().countItem(item);
	}

	private static boolean take(ServerPlayer player, Item item, int n) {
		if (count(player, item) < n) {
			return false;
		}
		int left = n;
		for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
			ItemStack s = player.getInventory().getItem(i);
			if (s.is(item)) {
				int t = Math.min(left, s.getCount());
				s.shrink(t);
				left -= t;
			}
		}
		player.getInventory().setChanged();
		return true;
	}

	private static void talk(ServerLevel level, ServerPlayer player, Villager smith) {
		BlockPos at = smith.blockPosition();
		ItemStack held = player.getMainHandItem();
		long temperFee = Money.worth(TEMPER_FEE), sigilFee = Money.worth(SIGIL_FEE);
		List<Component> options = new ArrayList<>();
		List<Boolean> enabled = new ArrayList<>();
		List<Runnable> picks = new ArrayList<>();
		boolean temperable = temperable(held);
		for (Element e : Element.values()) {
			if (count(player, e.core()) > 0) {
				options.add(Component.translatable("trade_city.jaymoskingdoms.forge.temper", held.getHoverName(), new ItemStack(e.core()).getHoverName(),
					Money.text(level, at, temperFee)));
				enabled.add(temperable && Money.canPay(player, temperFee));
				picks.add(() -> temper(level, player, smith, e, temperFee));
			}
		}
		for (Element e : Element.values()) {
			options.add(Component.translatable("trade_city.jaymoskingdoms.forge.sigil", new ItemStack(e.sigil()).getHoverName(), SIGIL_SHARDS, Money.text(level, at, sigilFee)));
			enabled.add(count(player, Titans.TITAN_SHARD) >= SIGIL_SHARDS && Money.canPay(player, sigilFee));
			picks.add(() -> sigil(level, player, smith, e, sigilFee));
		}
		options.add(Component.translatable("trade_city.jaymoskingdoms.card.leave"));
		enabled.add(true);
		Component words = Component.translatable(held.has(TEMPERED) ? "trade_city.jaymoskingdoms.forge.greet_tempered"
			: "trade_city.jaymoskingdoms.forge.greet", SIGIL_SHARDS);
		ZFighterFolk.ask(player, smith, words, options, enabled, pick -> {
			if (pick >= 0 && pick < picks.size() && smith.isAlive()) {
				picks.get(pick).run();
			}
		});
	}

	private static void temper(ServerLevel level, ServerPlayer player, Villager smith, Element e, long fee) {
		ItemStack held = player.getMainHandItem();
		if (!temperable(held) || count(player, e.core()) <= 0 || !Money.canPay(player, fee)) {
			return;
		}
		if (!Money.charge(player, fee) || !take(player, e.core(), 1)) {
			return;
		}
		ItemAttributeModifiers mods = held.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
			.withModifierAdded(Attributes.ATTACK_DAMAGE, new AttributeModifier(JaymosKingdoms.id("titan_tempered"), TEMPER_DAMAGE,
				AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND);
		Holder<Attribute> nature = switch (e) {
			case STORM -> Attributes.ATTACK_SPEED;
			case FROST -> Attributes.ARMOR;
			case TIDE -> Attributes.WATER_MOVEMENT_EFFICIENCY;
			case MAGMA -> Attributes.BURNING_TIME;
		};
		double amount = switch (e) {
			case STORM -> 0.25;
			case FROST -> 2.0;
			case TIDE -> 0.33;
			case MAGMA -> -0.3;
		};
		AttributeModifier.Operation op = e == Element.MAGMA ? AttributeModifier.Operation.ADD_MULTIPLIED_BASE : AttributeModifier.Operation.ADD_VALUE;
		mods = mods.withModifierAdded(nature, new AttributeModifier(JaymosKingdoms.id("titan_tempered_" + e.key), amount, op), EquipmentSlotGroup.MAINHAND);
		held.set(DataComponents.ATTRIBUTE_MODIFIERS, mods);
		held.set(TEMPERED, e.key);
		ItemLore lore = held.getOrDefault(DataComponents.LORE, ItemLore.EMPTY)
			.withLineAdded(Component.translatable("trade_city.jaymoskingdoms.forge.tempered_lore", e.type().getDescription())
				.withStyle(s -> s.withColor(e.color).withItalic(false)));
		held.set(DataComponents.LORE, lore);
		level.playSound(null, smith.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.0F, 0.8F);
		level.sendParticles(ParticleTypes.LAVA, smith.getX(), smith.getY() + 1.0, smith.getZ(), 8, 0.4, 0.3, 0.4, 0.0);
		player.sendSystemMessage(Component.translatable("trade_city.jaymoskingdoms.forge.tempered", new ItemStack(e.core()).getHoverName(), held.getHoverName())
			.withStyle(ChatFormatting.GOLD));
	}

	private static void sigil(ServerLevel level, ServerPlayer player, Villager smith, Element e, long fee) {
		if (count(player, Titans.TITAN_SHARD) < SIGIL_SHARDS || !Money.canPay(player, fee)) {
			return;
		}
		if (!Money.charge(player, fee) || !take(player, Titans.TITAN_SHARD, SIGIL_SHARDS)) {
			return;
		}
		player.getInventory().placeItemBackInInventory(new ItemStack(e.sigil()), Prediction.SERVER_ONLY);
		level.playSound(null, smith.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 1.0F, 1.1F);
		player.sendSystemMessage(Component.translatable("trade_city.jaymoskingdoms.forge.forged", new ItemStack(e.sigil()).getHoverName()).withStyle(ChatFormatting.GOLD));
	}
}
