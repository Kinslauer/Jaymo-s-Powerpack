package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Repairable;
import net.minecraft.world.item.equipment.Equippable;
import org.jspecify.annotations.Nullable;

/**
 * What each worn piece is made of, for body heat (Andy, 2026-12-16: "the more layers i wear should keep me warm, but plate
 * and mail will sap your warmth, so wearing iron armor in the cold will make you colder and trap heat, but breathable mail
 * or leather have their own benefits").
 * <p>
 * Every worn piece, in the four armour slots and in whatever other mods dress a body in ({@link #addLayers}: Kingdoms'
 * harness), has a {@link Kind}: by another mod's say ({@link #addKindOf}), by its tag ({@code armour_kind/<kind>}), or,
 * for armour nobody sorted, by a guess from the sound it makes going on and what mends it. From the pieces worn
 * {@link #dress} works out:
 * <ul>
 * <li>the bite: plate and mail drink warmth in the cold, by their armour points, unless padding, a wool or fur lining or
 * wool clothes are worn under them on the same part of the body ({@link #STOPS_BITE});</li>
 * <li>the heat plate holds in, in any warm air, and how much of it bakes in the sun (mail half; a surcoat or cloak over
 * the armour keeps half of that off, {@link #SHADES_ARMOUR});</li>
 * <li>how much of the warm clothes worn breathe (leather and plain cloth aren't stuffy in the heat);</li>
 * <li>three layers on the body (an under-layer, a mail shirt or chest piece, and an over-garment) trapping air between them;</li>
 * <li>mail breathing (more mail than plate worn: the body cools back quicker and sweats less), and leather shedding rain
 * (a leather chest piece or jack on top).</li>
 * </ul>
 */
public final class ArmourKinds {
	/** What a piece is made of: how much its armour points bite in the cold, hold heat in, and bake in the sun. */
	public enum Kind {
		PLATE("plate", 1.0F, 1.0F, 1.0F),
		/** Plates riveted inside cloth or leather (coats of plates, brigandines, splints): half of everything. */
		PLATES_IN_CLOTH("plates_in_cloth", 0.5F, 0.5F, 0.5F),
		/** Plate lined with fur or quilting: the lining keeps the metal off you, but it holds heat as plate does. */
		LINED_PLATE("lined_plate", 0.0F, 1.0F, 1.0F),
		/** Mail breathes: half plate's bite, nothing held in the shade, half the sun's bake. */
		MAIL("mail", 0.5F, 0.0F, 0.5F),
		LEATHER("leather", 0.0F, 0.0F, 0.0F),
		PADDING("padding", 0.0F, 0.0F, 0.0F),
		/** Fur and wool. */
		FUR("fur", 0.0F, 0.0F, 0.0F),
		CLOTH("cloth", 0.0F, 0.0F, 0.0F);

		public final String id;
		public final float bite, trap, bake;
		public final TagKey<Item> tag;

		Kind(String id, float bite, float trap, float bake) {
			this.id = id;
			this.bite = bite;
			this.trap = trap;
			this.bake = bake;
			this.tag = TagKey.create(Registries.ITEM, JaymosKitchen.id("armour_kind/" + id));
		}

		/** Worn under steel, it stops the bite on that part of the body. */
		public boolean insulates() {
			return this == PADDING || this == FUR;
		}

		/** Not stuffy in the heat, however warm in the cold. */
		public boolean breathes() {
			return this == LEATHER || this == CLOTH;
		}

		boolean plated() {
			return this == PLATE || this == PLATES_IN_CLOTH || this == LINED_PLATE;
		}

		public static @Nullable Kind byId(String id) {
			for (Kind kind : values()) {
				if (kind.id.equals(id)) {
					return kind;
				}
			}
			return null;
		}
	}

	/** The parts of the body a piece covers; padding on one part stops the bite of steel on that part only. */
	public enum Region {
		HEAD, BODY, LEGS, FEET
	}

	/** Where on the body a piece sits: under the rest, the mail or chest piece, over it all, or anywhere else. */
	public enum Layer {
		UNDER, MID, OVER, OUTER
	}

	/** Worn under steel, it stops the bite on that part (padding, hoods, hose); padding, fur and wool do so by their kind. */
	public static final TagKey<Item> STOPS_BITE = TagKey.create(Registries.ITEM, JaymosKitchen.id("stops_bite"));
	/** Sorted by hand as none of the kinds (bone, dragon scales): never guessed at. */
	public static final TagKey<Item> NO_KIND = TagKey.create(Registries.ITEM, JaymosKitchen.id("armour_kind/none"));
	/** Cloth worn over the armour (surcoats, tabards, cloaks): the sun bakes the metal under it half as much. */
	public static final TagKey<Item> SHADES_ARMOUR = TagKey.create(Registries.ITEM, JaymosKitchen.id("shades_armour"));

	/** Armour points of plate bite this much body heat each at full cold, and hold in {@link #TRAP_PER_POINT} in warm air. */
	static final float BITE_PER_POINT = 0.6F, TRAP_PER_POINT = 0.3F;
	/** The cold (air and weather, in body heat) at which the bite is full (snowy plains), and the most it grows to past that. */
	static final float FULL_BITE_AT = -40.0F, MOST_BITE = 1.5F;
	/** Soaked steel bites this many times as hard. */
	static final float WET_BITE = 1.5F;
	/** A cloth over-garment keeps this share of the sun's bake off the armour under it. */
	static final float SHADED_BAKE = 0.5F;
	/** Three layers on the body: this much of a warm piece more. */
	static final float LAYERED = 0.5F;
	/** Mail breathing: a body cooling from warm comes back this many times as fast, and sweats this share of the water. */
	static final float MAIL_COOLS = 1.25F, MAIL_SWEAT = 0.85F;

	/** What a body wears, worked out from its pieces ({@link #dress}). */
	public record Dress(float bite, float trap, float bake, boolean shaded, boolean mailBreathes, float breathable, boolean layered,
		boolean leatherTop) {
		public static final Dress NONE = new Dress(0.0F, 0.0F, 0.0F, false, false, 0.0F, false, false);
	}

	/** One piece worn, where, and its armour points; {@code warmth} is what other mods count it as in warm pieces (0 for the armour slots). */
	record Worn(ItemStack stack, @Nullable Kind kind, Region region, Layer layer, float armour, float warmth) {
	}

	private static final List<Function<ItemStack, @Nullable String>> KIND_OF = new CopyOnWriteArrayList<>();
	private static final List<Function<Player, List<Object[]>>> LAYERS = new CopyOnWriteArrayList<>();
	/** Each player's dress as last worked out by {@link BodyHeat#ambient} (for wetness, sweat and cooling). */
	private static final Map<UUID, Dress> LAST = new HashMap<>();
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private ArmourKinds() {
	}

	/**
	 * For other mods (by reflection): the kind of a piece by that mod's own say (a {@link Kind#id}, or null to leave it to
	 * the tags): Kingdoms' plate with a fur-lined or quilted finish.
	 */
	public static void addKindOf(Function<ItemStack, @Nullable String> kindOf) {
		KIND_OF.add(kindOf);
	}

	/**
	 * For other mods (by reflection): the pieces a player wears outside the armour slots, each as
	 * {@code {ItemStack piece, String region, String layer, Number armour, Number warmth}}: region one of head, body, legs or
	 * feet; layer one of under, mid, over or outer; armour its armour points; warmth how many warm pieces that mod counts it
	 * as through {@link BodyHeat#addWorn} (so the breathing share can be taken off the stuffiness).
	 */
	public static void addLayers(Function<Player, List<Object[]>> layers) {
		LAYERS.add(layers);
	}

	/** What {@code stack} is made of, or null for nothing that counts (a turtle shell, a crest, not armour at all). */
	public static @Nullable Kind kind(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		for (Function<ItemStack, @Nullable String> kindOf : KIND_OF) {
			String id = kindOf.apply(stack);
			Kind kind = id == null ? null : Kind.byId(id);
			if (kind != null) {
				return kind;
			}
		}
		if (stack.is(NO_KIND)) {
			return null;
		}
		for (Kind kind : Kind.values()) {
			if (stack.is(kind.tag)) {
				return kind;
			}
		}
		return guess(stack);
	}

	/**
	 * A guess for armour nobody sorted: by the sound it makes going on (iron, gold, copper, diamond, netherite are plate;
	 * chain is mail; leather is leather, fur or cloth by its name), then by what mends it.
	 */
	static @Nullable Kind guess(ItemStack stack) {
		Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
		if (equippable == null || equippable.slot().getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		SoundEvent sound = equippable.equipSound().value();
		if (sound == SoundEvents.ARMOR_EQUIP_CHAIN.value() || words(path, "chain", "mail", "scale", "lamellar", "hauberk")) {
			return metal(sound) || sound == SoundEvents.ARMOR_EQUIP_CHAIN.value() || mendedBy(stack, Items.IRON_INGOT) ? Kind.MAIL : null;
		}
		if (metal(sound)) {
			return words(path, "brigandine", "coat_of_plates", "splint") ? Kind.PLATES_IN_CLOTH : Kind.PLATE;
		}
		if (sound == SoundEvents.ARMOR_EQUIP_LEATHER.value() || mendedBy(stack, Items.LEATHER, Items.RABBIT_HIDE)) {
			if (words(path, "fur", "wool", "pelt", "parka")) {
				return Kind.FUR;
			}
			if (words(path, "robe", "cloth", "linen", "silk", "cowl", "tunic", "gambeson", "padded", "quilted")) {
				return words(path, "gambeson", "padded", "quilted") ? Kind.PADDING : Kind.CLOTH;
			}
			return Kind.LEATHER;
		}
		if (mendedBy(stack, Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.NETHERITE_INGOT, Items.DIAMOND)) {
			return Kind.PLATE;
		}
		return null;
	}

	private static boolean metal(SoundEvent sound) {
		return sound == SoundEvents.ARMOR_EQUIP_IRON.value() || sound == SoundEvents.ARMOR_EQUIP_GOLD.value()
			|| sound == SoundEvents.ARMOR_EQUIP_COPPER.value() || sound == SoundEvents.ARMOR_EQUIP_DIAMOND.value()
			|| sound == SoundEvents.ARMOR_EQUIP_NETHERITE.value();
	}

	private static boolean words(String path, String... words) {
		for (String word : words) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}

	private static boolean mendedBy(ItemStack stack, Item... items) {
		Repairable repairable = stack.get(DataComponents.REPAIRABLE);
		if (repairable == null) {
			return false;
		}
		for (Item item : items) {
			if (repairable.items().contains(item.builtInRegistryHolder())) {
				return true;
			}
		}
		return false;
	}

	/** Everything {@code player} wears: the armour slots, then what other mods add. */
	static List<Worn> worn(Player player) {
		List<Worn> out = new ArrayList<>();
		for (EquipmentSlot slot : SLOTS) {
			ItemStack piece = player.getItemBySlot(slot);
			if (piece.isEmpty()) {
				continue;
			}
			Region region = switch (slot) {
				case HEAD -> Region.HEAD;
				case CHEST -> Region.BODY;
				case LEGS -> Region.LEGS;
				default -> Region.FEET;
			};
			out.add(new Worn(piece, kind(piece), region, slot == EquipmentSlot.CHEST ? Layer.MID : Layer.OUTER, armour(piece, slot), 0.0F));
		}
		for (Function<Player, List<Object[]>> layers : LAYERS) {
			for (Object[] entry : layers.apply(player)) {
				if (entry.length < 5 || !(entry[0] instanceof ItemStack piece) || piece.isEmpty()) {
					continue;
				}
				Region region = Region.valueOf(String.valueOf(entry[1]).toUpperCase(java.util.Locale.ROOT));
				Layer layer = Layer.valueOf(String.valueOf(entry[2]).toUpperCase(java.util.Locale.ROOT));
				out.add(new Worn(piece, kind(piece), region, layer, ((Number) entry[3]).floatValue(), ((Number) entry[4]).floatValue()));
			}
		}
		return out;
	}

	/** The armour points a piece gives in {@code slot} (added outright; what a broken piece still weighs counts as well). */
	static float armour(ItemStack piece, EquipmentSlot slot) {
		float[] armour = {0.0F};
		piece.forEachModifier(slot, (attribute, modifier) -> {
			if (attribute.value() == Attributes.ARMOR.value() && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
				armour[0] += (float) modifier.amount();
			}
		});
		return armour[0];
	}

	/** A wool or fur lining sewn into the piece ({@link Lining}): it keeps the metal off the skin. */
	static boolean lined(ItemStack piece) {
		Lining lining = piece.get(Warmth.LINING);
		return lining != null && lining.warm > 0.0F;
	}

	/** Works out what {@code player}'s dress does (see the class notes). */
	public static Dress dress(Player player) {
		List<Worn> worn = worn(player);
		if (worn.isEmpty()) {
			return Dress.NONE;
		}
		boolean[] insulated = new boolean[Region.values().length];
		float[] bite = new float[Region.values().length];
		float trap = 0.0F, bake = 0.0F, mail = 0.0F, plate = 0.0F, breathable = 0.0F;
		boolean shaded = false, under = false, mid = false, over = false;
		Worn top = null;
		for (Worn piece : worn) {
			Kind kind = piece.kind();
			boolean lined = lined(piece.stack());
			if (lined || piece.stack().is(STOPS_BITE) || kind != null && kind.insulates()) {
				insulated[piece.region().ordinal()] = true;
				if (piece.region() == Region.LEGS && piece.layer() == Layer.UNDER) {
					// hose run down over the feet
					insulated[Region.FEET.ordinal()] = true;
				}
			}
			if (piece.stack().is(SHADES_ARMOUR)) {
				shaded = true;
			}
			if (piece.region() == Region.BODY) {
				under |= piece.layer() == Layer.UNDER;
				mid |= piece.layer() == Layer.MID;
				over |= piece.layer() == Layer.OVER;
				if (piece.layer() != Layer.OUTER && (top == null || piece.layer().ordinal() > top.layer().ordinal())) {
					// the outermost of the body's layers (the chest piece comes first, so it stays over a mail shirt)
					top = piece;
				}
			}
			if (kind == null) {
				continue;
			}
			if (!lined) {
				bite[piece.region().ordinal()] += piece.armour() * kind.bite;
			}
			trap += piece.armour() * kind.trap;
			bake += piece.armour() * kind.bake;
			if (kind == Kind.MAIL) {
				mail += piece.armour();
			} else if (kind.plated()) {
				plate += piece.armour();
			}
			if (kind.breathes()) {
				// an armour slot's warm piece counts as one (WinterCold's tag); other mods' pieces as they say
				breathable += piece.warmth() > 0.0F ? piece.warmth() : piece.stack().is(com.jaymoskitchen.season.WinterCold.WARM_CLOTHING) ? 1.0F : 0.0F;
			}
		}
		float biting = 0.0F;
		for (Region region : Region.values()) {
			if (!insulated[region.ordinal()]) {
				biting += bite[region.ordinal()];
			}
		}
		boolean leatherTop = top != null && top.kind() == Kind.LEATHER;
		return new Dress(biting, trap, bake, shaded, mail > 0.0F && mail >= plate, breathable, under && mid && over, leatherTop);
	}

	/** How hard the bite is at {@code cold} (air and weather, in body heat): nothing above freezing-free air, full at snowy plains. */
	static float biteScale(float cold) {
		return Math.max(0.0F, Math.min(MOST_BITE, cold / FULL_BITE_AT));
	}

	static void remember(Player player, Dress dress) {
		LAST.put(player.getUUID(), dress);
	}

	/** {@code player}'s dress as last worked out (a second ago at most). */
	public static Dress last(Player player) {
		return LAST.getOrDefault(player.getUUID(), Dress.NONE);
	}

	static void forget(UUID id) {
		LAST.remove(id);
	}
}
