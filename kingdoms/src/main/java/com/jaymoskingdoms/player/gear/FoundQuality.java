package com.jaymoskingdoms.player.gear;

import com.jaymoskingdoms.player.skills.ClassPerks;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.SkyFolk;
import com.jaymoskingdoms.WorldTiers;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Found gear carries virtues the smiths cannot make (Apotheosis's affixes, ARR: the idea only, our own code). A weapon or a piece of
 * armour that turns up in loot (a chest, a mob's drop) is sometimes found with a {@link Rarity} (common to legendary) and, by it,
 * one to four <b>affixes</b> from {@link Kind}: harder blows, a quicker swing, reach, mining speed, lifesteal (weapons); armour,
 * knockback resistance, a softer fall (armour); frost, fire and the old airy (either). A rarer roll has more affixes and a bigger
 * level on each ({@link #LEVEL_OF}). The world tier of the nearest player and the region set the odds: the Aether leans airy, the
 * Nether fiery.
 * <p>
 * Kept on the item under {@link #AFFIXES} ({@code "2|fire:3,hard:2"}: rarity index, then kind and level). Items made before affixes
 * carry {@link #KEY} ({@code "fire:2"}, kind and grade); they are read as one affix of that level and are not rewritten until
 * reforged, so they keep their old lore. Attribute affixes also live on the item as attribute modifiers; the rest are applied in
 * {@link #dealt}. The Artificer's reforge ({@link Artificers}) rolls the whole pool.
 */
public final class FoundQuality {
	/** The chance a piece of gear found in a region with a quality of its own has it, and the chance elsewhere. */
	static final float CHANCE = 0.3F;
	static final float CHANCE_ELSEWHERE = 0.12F;
	/** How near a player must be for the drop to read their world tier. */
	static final double TIER_REACH = 48.0;
	/** The chance the region's own affix is the first one rolled, in its region. */
	static final float REGION_LEAN = 0.6F;
	/** Weights of the five rarities, for each world tier (hearth to legend). */
	static final int[][] RARITY_WEIGHTS = {
		{70, 25, 5, 0, 0},
		{50, 35, 13, 2, 0},
		{30, 35, 25, 9, 1},
		{15, 30, 32, 19, 4},
		{5, 20, 35, 30, 10}};
	/** How many affixes each rarity has, and the base level of each. */
	static final int[] COUNT_OF = {1, 2, 2, 3, 4};
	static final int[] LEVEL_OF = {1, 2, 3, 4, 5};
	/** The chance an affix is a level above its rarity's, at most {@link #MAX_LEVEL}. */
	static final float EXTRA_LEVEL = 0.25F;
	static final int MAX_LEVEL = 5;
	/** A blow from airy gear lifts its foe this much a level; a blow from fiery gear sets it alight this many seconds a level, and two over. */
	static final double LIFT = 0.18;
	static final int BURN = 2;
	/** A frosty blow chills its foe this many ticks of freezing a level. */
	static final int CHILL = 40;
	/** Each worn piece takes this share of fire's, a fall's or the cold's harm off per level. */
	static final float EASE = 0.08F, EASE_FALL = 0.12F, EASE_FROST = 0.1F;
	/** The most the worn pieces together take off one of those. */
	static final float EASE_MOST = 0.75F;
	/** Lifesteal heals this share of the blow's harm per level. */
	static final float LEECH_PER = 0.04F;
	/** Attribute affixes, per level: harder blows (share of base damage), swing speed, reach (blocks), mining speed (share), armour points, knockback resistance. */
	static final double HARD_PER = 0.06, QUICK_PER = 0.1, REACH_PER = 0.25, MINING_PER = 0.1, ARMOUR_PER = 0.5, KNOCK_PER = 0.05;
	/** The old key: kind and grade after a colon, {@code "fire:2"}. */
	static final String KEY = "jaymoskingdoms_quality";
	static final String AFFIXES = "jaymoskingdoms_affixes";
	static final String LORE_PREFIX = "quality.jaymoskingdoms.";
	public static final String AIR = "air", FIRE = "fire";

	public enum Rarity {
		COMMON(ChatFormatting.WHITE), UNCOMMON(ChatFormatting.GREEN), RARE(ChatFormatting.AQUA), EPIC(ChatFormatting.LIGHT_PURPLE),
		LEGENDARY(ChatFormatting.GOLD);

		final ChatFormatting colour;

		Rarity(ChatFormatting colour) {
			this.colour = colour;
		}

		String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** An affix: where it works (weapon, armour or both) and how one level reads in the lore. */
	public enum Kind {
		HARD("hard", true, false, HARD_PER * 100),
		QUICK("quick", true, false, QUICK_PER * 10),
		REACH("reach", true, false, REACH_PER * 100),
		MINING("mining", true, false, MINING_PER * 100),
		LEECH("leech", true, false, LEECH_PER * 100),
		ARMOUR("armour", false, true, ARMOUR_PER * 10),
		KNOCK("knock", false, true, KNOCK_PER * 100),
		FROST("frost", true, true, EASE_FROST * 100),
		FALL("fall", false, true, EASE_FALL * 100),
		FIRE(FoundQuality.FIRE, true, true, EASE * 100),
		AIR(FoundQuality.AIR, true, true, EASE * 100);

		final String key;
		final boolean weapon, armour;
		final double shown;

		Kind(String key, boolean weapon, boolean armour, double shown) {
			this.key = key;
			this.weapon = weapon;
			this.armour = armour;
			this.shown = shown;
		}

		static @Nullable Kind of(String key) {
			for (Kind k : values()) {
				if (k.key.equals(key)) {
					return k;
				}
			}
			return null;
		}
	}

	/** One affix and its level. */
	public record Affix(Kind kind, int level) {
	}

	/** What a piece of gear carries: its rarity and affixes. */
	public record Roll(Rarity rarity, List<Affix> affixes) {
	}

	private FoundQuality() {
	}

	public static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			ServerLevel level = context.getLevel();
			Vec3 at = context.getOptional(LootContextParams.ORIGIN);
			if (at == null) {
				return;
			}
			String kind = region(level, BlockPos.containing(at));
			RandomSource random = context.getRandom();
			for (ItemStack drop : drops) {
				if (gear(drop) && !has(drop) && random.nextFloat() < (kind == null ? CHANCE_ELSEWHERE : CHANCE)) {
					var near = level.getNearestPlayer(at.x, at.y, at.z, TIER_REACH, false);
					put(drop, roll(random, drop, near == null ? 0 : WorldTiers.of(near).ordinal(), kind, 0.0F));
				}
			}
		});
	}

	/** The quality gear found at {@code pos} leans toward, or null. */
	static @Nullable String region(ServerLevel level, BlockPos pos) {
		if (SkyFolk.at(level, pos)) {
			return AIR;
		}
		return level.dimension() == Level.NETHER ? FIRE : null;
	}

	/** Weapons and armour. */
	public static boolean gear(ItemStack stack) {
		if (stack.isEmpty() || !stack.isDamageableItem()) {
			return false;
		}
		var equippable = stack.get(DataComponents.EQUIPPABLE);
		if (equippable != null) {
			return equippable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
		}
		return stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES) || stack.is(ClassPerks.TWO_HANDED) || stack.is(ClassPerks.LIGHT_BLADES) || stack.is(ClassPerks.BLUDGEONS);
	}

	private static boolean isArmour(ItemStack stack) {
		return stack.get(DataComponents.EQUIPPABLE) != null;
	}

	/** A rarity for world tier {@code tier}; {@code bump} is the chance to go one step rarer (a Keen Eye). */
	static Rarity rarity(RandomSource random, int tier, float bump) {
		int[] w = RARITY_WEIGHTS[Math.clamp(tier, 0, RARITY_WEIGHTS.length - 1)];
		int total = 0;
		for (int x : w) {
			total += x;
		}
		int roll = random.nextInt(total), i = 0;
		while (roll >= w[i]) {
			roll -= w[i++];
		}
		if (i < Rarity.values().length - 1 && random.nextFloat() < bump) {
			i++;
		}
		return Rarity.values()[i];
	}

	/** A fresh roll for {@code stack}: its rarity from the tier, then that many affixes that fit it, the region's own first, often. */
	public static Roll roll(RandomSource random, ItemStack stack, int tier, @Nullable String region, float bump) {
		Rarity rarity = rarity(random, tier, bump);
		boolean armour = isArmour(stack);
		List<Kind> pool = new ArrayList<>();
		for (Kind k : Kind.values()) {
			if (armour ? k.armour : k.weapon) {
				pool.add(k);
			}
		}
		List<Affix> out = new ArrayList<>();
		Kind lean = region == null ? null : Kind.of(region);
		for (int n = COUNT_OF[rarity.ordinal()]; n > 0 && !pool.isEmpty(); n--) {
			Kind k = out.isEmpty() && lean != null && pool.contains(lean) && random.nextFloat() < REGION_LEAN ? lean : pool.get(random.nextInt(pool.size()));
			pool.remove(k);
			out.add(new Affix(k, Math.min(MAX_LEVEL, LEVEL_OF[rarity.ordinal()] + (random.nextFloat() < EXTRA_LEVEL ? 1 : 0))));
		}
		return new Roll(rarity, out);
	}

	/** Whether {@code stack} carries any affix, old or new. */
	public static boolean has(ItemStack stack) {
		return read(stack) != null;
	}

	/** The level of {@code kind} on {@code stack} (0: none). */
	public static int levelOf(ItemStack stack, Kind kind) {
		Roll r = read(stack);
		if (r != null) {
			for (Affix a : r.affixes()) {
				if (a.kind() == kind) {
					return a.level();
				}
			}
		}
		return 0;
	}

	/** What {@code stack} carries: the affixes, or the old quality read as one affix, or null. */
	public static @Nullable Roll read(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return null;
		}
		var tag = data.copyTag();
		String v = tag.getStringOr(AFFIXES, "");
		int bar = v.indexOf('|');
		try {
			if (bar > 0) {
				Rarity rarity = Rarity.values()[Math.clamp(Integer.parseInt(v.substring(0, bar)), 0, Rarity.values().length - 1)];
				List<Affix> out = new ArrayList<>();
				for (String part : v.substring(bar + 1).split(",")) {
					int colon = part.indexOf(':');
					Kind k = colon < 0 ? null : Kind.of(part.substring(0, colon));
					if (k != null) {
						out.add(new Affix(k, Integer.parseInt(part.substring(colon + 1))));
					}
				}
				return out.isEmpty() ? null : new Roll(rarity, out);
			}
			String old = tag.getStringOr(KEY, "");
			int colon = old.indexOf(':');
			Kind k = colon < 0 ? null : Kind.of(old.substring(0, colon));
			if (k == null) {
				return null;
			}
			int grade = Integer.parseInt(old.substring(colon + 1));
			return new Roll(Rarity.values()[Math.clamp(grade - 1, 0, 2)], List.of(new Affix(k, grade)));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** Gives {@code stack} one affix {@code kind} at {@code level} (replacing any): the Artificer's infusion. */
	public static void put(ItemStack stack, String kind, int level) {
		Kind k = Kind.of(kind);
		put(stack, new Roll(Rarity.values()[Math.clamp(level - 1, 0, 2)], List.of(new Affix(k == null ? Kind.AIR : k, level))));
	}

	/** Gives {@code stack} {@code roll} (replacing any quality, old or new), and names it in its lore, its name and its attributes. */
	public static void put(ItemStack stack, Roll roll) {
		StringBuilder sb = new StringBuilder().append(roll.rarity().ordinal()).append('|');
		for (int i = 0; i < roll.affixes().size(); i++) {
			Affix a = roll.affixes().get(i);
			sb.append(i == 0 ? "" : ",").append(a.kind().key).append(':').append(a.level());
		}
		String stored = sb.toString();
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.remove(KEY);
			tag.putString(AFFIXES, stored);
		});
		ItemLore old = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
		List<Component> lines = new ArrayList<>();
		for (Component line : old.lines()) {
			if (!(line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t) || !t.getKey().startsWith(LORE_PREFIX)) {
				lines.add(line);
			}
		}
		lines.add(Component.translatable(LORE_PREFIX + "rarity." + roll.rarity().key()).withStyle(roll.rarity().colour));
		for (Affix a : roll.affixes()) {
			String shown = String.valueOf(Math.round(a.kind().shown * a.level() * 10.0) / 10.0).replace(".0", "");
			lines.add(Component.translatable(LORE_PREFIX + "affix." + a.kind().key, shown).withStyle(ChatFormatting.GRAY));
		}
		stack.set(DataComponents.LORE, new ItemLore(lines));
		Component base = stack.has(DataComponents.CUSTOM_NAME) ? stack.get(DataComponents.CUSTOM_NAME) : stack.getItemName();
		ChatFormatting colour = roll.rarity().colour;
		stack.set(DataComponents.CUSTOM_NAME, base.copy().withStyle(s -> s.withColor(colour).withItalic(false)));
		applyAttributes(stack, roll);
	}

	/** Puts the roll's attribute affixes on the stack, first taking off those a former roll left. */
	private static void applyAttributes(ItemStack stack, Roll roll) {
		ItemAttributeModifiers.Builder b = ItemAttributeModifiers.builder();
		for (var e : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
			if (!e.modifier().id().getPath().startsWith("affix_") || !e.modifier().id().getNamespace().equals(JaymosKingdoms.MOD_ID)) {
				b.add(e.attribute(), e.modifier(), e.slot(), e.display());
			}
		}
		var equippable = stack.get(DataComponents.EQUIPPABLE);
		EquipmentSlotGroup slot = equippable == null ? EquipmentSlotGroup.MAINHAND : EquipmentSlotGroup.bySlot(equippable.slot());
		for (Affix a : roll.affixes()) {
			Holder<Attribute> attribute = null;
			double per = 0.0;
			AttributeModifier.Operation op = AttributeModifier.Operation.ADD_VALUE;
			switch (a.kind()) {
				case HARD -> {
					attribute = Attributes.ATTACK_DAMAGE;
					per = HARD_PER;
					op = AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
				}
				case QUICK -> {
					attribute = Attributes.ATTACK_SPEED;
					per = QUICK_PER;
				}
				case REACH -> {
					attribute = Attributes.ENTITY_INTERACTION_RANGE;
					per = REACH_PER;
				}
				case MINING -> {
					attribute = Attributes.BLOCK_BREAK_SPEED;
					per = MINING_PER;
					op = AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
				}
				case ARMOUR -> {
					attribute = Attributes.ARMOR;
					per = ARMOUR_PER;
				}
				case KNOCK -> {
					attribute = Attributes.KNOCKBACK_RESISTANCE;
					per = KNOCK_PER;
				}
				default -> {
				}
			}
			if (attribute != null) {
				b.add(attribute, new AttributeModifier(JaymosKingdoms.id("affix_" + a.kind().key + "_" + slot.getSerializedName()), per * a.level(), op), slot);
			}
		}
		stack.set(DataComponents.ATTRIBUTE_MODIFIERS, b.build());
	}

	/** A blow's say: what the attacker's weapon does to the target, and what the target's worn pieces take off fire, falls and cold. */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (source.getEntity() instanceof LivingEntity attacker && attacker != target) {
			ItemStack weapon = source.getDirectEntity() instanceof AbstractArrow arrow ? arrow.getWeaponItem() : source.getDirectEntity() == attacker ? attacker.getMainHandItem() : null;
			Roll roll = weapon == null ? null : read(weapon);
			if (roll != null) {
				for (Affix a : roll.affixes()) {
					int level = a.level();
					switch (a.kind()) {
						case FIRE -> target.igniteForSeconds(BURN * level + 2);
						case AIR -> {
							target.setDeltaMovement(target.getDeltaMovement().add(0.0, LIFT * level, 0.0));
							target.syncVelocity = true;
						}
						case FROST -> target.setTicksFrozen(Math.min(target.getTicksRequiredToFreeze() + CHILL * 2, target.getTicksFrozen() + CHILL * level));
						case LEECH -> attacker.heal(amount * LEECH_PER * level);
						default -> {
						}
					}
				}
			}
		}
		boolean fire = source.is(DamageTypeTags.IS_FIRE), fall = source.is(DamageTypeTags.IS_FALL), cold = source.is(DamageTypeTags.IS_FREEZING);
		if (fire || fall || cold) {
			float eased = 0.0F;
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack worn = target.getItemBySlot(slot);
				if (fire) {
					eased += EASE * levelOf(worn, Kind.FIRE);
				}
				if (fall) {
					eased += EASE * levelOf(worn, Kind.AIR) + EASE_FALL * levelOf(worn, Kind.FALL);
				}
				if (cold) {
					eased += EASE_FROST * levelOf(worn, Kind.FROST);
				}
			}
			amount *= Math.max(1.0F - EASE_MOST, 1.0F - eased);
		}
		return amount;
	}
}
