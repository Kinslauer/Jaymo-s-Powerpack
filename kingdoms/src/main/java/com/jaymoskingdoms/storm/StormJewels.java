package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.PowersCompat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.spell_engine.api.spell.SpellDataComponents;
import net.spell_engine.api.spell.container.SpellContainers;

/**
 * The storm's jewellery and relics, worn in Jaymo's Powers' bauble slots ({@code data/jaymospowers/tags/item/baubles}).
 * Ported from Stormcaller's StormcallerTrinkets (MIT, Drehverschluss), with its art and numbers; it wore them in Curios.
 * Only found, never made ({@link StormLoot}). Spell Engine only.
 * <ul>
 * <li><b>Rings and amulets</b>: the Stormheart Signet and Amulet (+8% lightning spell power, +3% shock chance, +3% spell
 * haste) and the Thunderstrike Band and Pendant (the same, with +10% spell critical damage for the haste). Powers gives
 * worn baubles no attributes of their own, so ours are added to the wearer while worn ({@link #refresh}, every second).</li>
 * <li><b>Relics</b> (the charm slot), each holding one spell that works while worn (Powers hands Spell Engine the worn
 * baubles): the Static Lodestone (a lightning hit may give Static Charge), the Storm Orb (cast for Storm Power) and the
 * Caged Ball Lightning (a lightning hit may let a ball lightning loose, {@link BallLightning}).</li>
 * </ul>
 */
public final class StormJewels {
	/** The jewels' bonuses, by attribute id: each a share added to the base. */
	private static final Map<String, Map<String, Double>> BONUSES = new LinkedHashMap<>();
	/** Relic name to its spell. */
	private static final Map<String, String> RELICS = new LinkedHashMap<>();
	static final String LIGHTNING = "spell_power:lightning", SHOCK = "jaymoskingdoms:shock_chance", HASTE = "spell_power:haste",
		CRIT_DAMAGE = "spell_power:critical_damage";
	/** How often a wearer's bonuses are set again (ticks). */
	static final int REFRESH_EVERY = 20;

	static {
		for (String name : List.of("stormheart_ring", "stormheart_necklace")) {
			BONUSES.put(name, Map.of(LIGHTNING, 0.08, SHOCK, 0.03, HASTE, 0.03));
		}
		for (String name : List.of("thunderstrike_ring", "thunderstrike_necklace")) {
			BONUSES.put(name, Map.of(LIGHTNING, 0.08, SHOCK, 0.03, CRIT_DAMAGE, 0.1));
		}
		RELICS.put("static_lodestone", "static_lodestone");
		RELICS.put("storm_orb", "storm_orb");
		RELICS.put("caged_ball_lightning", BallLightning.RELIC_SPELL);
	}

	private static final Map<Item, String> JEWELS = new HashMap<>();
	private static final List<Item> RINGS = new ArrayList<>(), AMULETS = new ArrayList<>(), CHARMS = new ArrayList<>();
	/** Relics by tier (1 to 3). */
	private static final Map<Item, Integer> TIER = new HashMap<>();

	private StormJewels() {
	}

	static void register() {
		for (String name : BONUSES.keySet()) {
			Item item = item(name, properties -> new Jewel(properties.stacksTo(1).rarity(Rarity.RARE).fireResistant(), name));
			JEWELS.put(item, name);
			(name.endsWith("_ring") ? RINGS : AMULETS).add(item);
		}
		int tier = 1;
		for (Map.Entry<String, String> relic : RELICS.entrySet()) {
			Identifier spell = StormSpells.id(relic.getValue());
			Rarity rarity = tier == 1 ? Rarity.COMMON : tier == 2 ? Rarity.UNCOMMON : Rarity.RARE;
			Item item = item(relic.getKey(), properties -> new Item(properties.stacksTo(1).rarity(rarity)
				.component(SpellDataComponents.SPELL_CONTAINER, SpellContainers.forRelic(spell))));
			CHARMS.add(item);
			TIER.put(item, tier++);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			for (Item item : all()) {
				output.accept(item);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(StormJewels::tick);
	}

	/** Every jewel and relic. */
	public static List<Item> all() {
		List<Item> out = new ArrayList<>(RINGS);
		out.addAll(AMULETS);
		out.addAll(CHARMS);
		return out;
	}

	/** The rings and amulets. */
	static List<Item> jewels() {
		List<Item> out = new ArrayList<>(RINGS);
		out.addAll(AMULETS);
		return out;
	}

	/** The relics of {@code tier} (1: the lodestone, 2: the orb, 3: the caged ball). */
	static List<Item> relics(int tier) {
		List<Item> out = new ArrayList<>();
		for (Map.Entry<Item, Integer> e : TIER.entrySet()) {
			if (e.getValue() == tier) {
				out.add(e.getKey());
			}
		}
		return out;
	}

	private static Item item(String name, java.util.function.Function<Item.Properties, Item> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, StormSpells.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key)));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % REFRESH_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			refresh(player);
		}
	}

	/** {@code player}'s worn storm jewels' bonuses, summed, put on as passing modifiers; what isn't worn comes off. */
	static void refresh(ServerPlayer player) {
		Map<String, Double> sum = new HashMap<>();
		for (ItemStack stack : PowersCompat.baubles(player)) {
			String name = stack.isEmpty() ? null : JEWELS.get(stack.getItem());
			if (name != null) {
				BONUSES.get(name).forEach((attribute, amount) -> sum.merge(attribute, amount, Double::sum));
			}
		}
		for (String attribute : List.of(LIGHTNING, SHOCK, HASTE, CRIT_DAMAGE)) {
			Holder<Attribute> holder = BuiltInRegistries.ATTRIBUTE.get(Identifier.parse(attribute)).map(h -> (Holder<Attribute>)h).orElse(null);
			AttributeInstance instance = holder == null ? null : player.getAttribute(holder);
			if (instance == null) {
				continue;
			}
			Identifier id = StormSpells.id("storm_jewels_" + Identifier.parse(attribute).getPath());
			double amount = sum.getOrDefault(attribute, 0.0);
			AttributeModifier current = instance.getModifier(id);
			if (amount <= 0.0) {
				if (current != null) {
					instance.removeModifier(id);
				}
			} else if (current == null || current.amount() != amount) {
				instance.removeModifier(id);
				instance.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
			}
		}
	}

	/** A ring or amulet: its bonuses in its tooltip, as the game can't show a bauble's own. */
	private static final class Jewel extends Item {
		private final String name;

		Jewel(Item.Properties properties, String name) {
			super(properties);
			this.name = name;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
			lines.accept(Component.translatable("item.jaymoskingdoms." + this.name + ".desc").withStyle(ChatFormatting.BLUE));
		}
	}
}
