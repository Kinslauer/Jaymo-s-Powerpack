package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.Txt;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.jaymospowers.power.nanite.item.NanoItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import org.jspecify.annotations.Nullable;

/**
 * Suit enchantments: enchantments soaked into your nanites, from an enchanted book (the suit key with the book in hand),
 * or carried in on enchanted Nanites (enchanted at an anvil, an enchanting table, or with books on a crafting table).
 * They stay with your nanites (through death too), go back onto the Nanites item if you take your nanites out, and come
 * back with them when you absorb it again.
 *
 * Every enchantment works on the part of you that does the job of the thing it's made for (see Part): armor
 * enchantments on the suit's armor pieces, tool and sword enchantments on your empty hand (its tools and its blade),
 * mace enchantments on the superhero landing, and bow and crossbow enchantments on the kinetic blast. The suit keeps
 * every one it's given, even ones the game won't put on the same item (Sharpness and Smite, Fortune and Silk Touch);
 * those can't both be on in the same part at once, and the power wheel switches which one is (nanites can change what
 * they do). Anything that has nothing to work on (the fishing rod's, a trident that comes back, the curses) isn't taken.
 */
public final class SuitEnchants {
	private SuitEnchants() {
	}

	/** The parts of you suit enchantments work on (each has its own page on the power wheel). */
	public enum Part {
		ARMOR("Armor"),
		HANDS("Hands"),
		LANDING("Landing"),
		BLAST("Blast");

		private final String title;

		Part(final String title) {
			this.title = title;
		}

		public String title() {
			return Txt.s("suit.part." + this.name().toLowerCase(java.util.Locale.ROOT), this.title);
		}

		/** The part's name, as text to send. */
		public Component label() {
			return Txt.t("suit.part." + this.name().toLowerCase(java.util.Locale.ROOT), this.title);
		}
	}

	/** Tool and sword enchantments: your empty hand's tools and its blade. */
	private static final Set<ResourceKey<Enchantment>> HAND = Set.of(Enchantments.EFFICIENCY, Enchantments.FORTUNE, Enchantments.SILK_TOUCH,
		Enchantments.SHARPNESS, Enchantments.SMITE, Enchantments.BANE_OF_ARTHROPODS, Enchantments.IMPALING, Enchantments.FIRE_ASPECT,
		Enchantments.KNOCKBACK, Enchantments.LOOTING, Enchantments.SWEEPING_EDGE, Enchantments.UNBREAKING, Enchantments.MENDING);
	/** The mace's: the superhero landing is a smash from a height. */
	private static final Set<ResourceKey<Enchantment>> LAND = Set.of(Enchantments.DENSITY, Enchantments.BREACH, Enchantments.WIND_BURST);
	/** The bow's and the crossbow's (and the trident's lightning): the kinetic blast, thrown blocks and the long punch are what the nanites shoot. */
	private static final Set<ResourceKey<Enchantment>> SHOT = Set.of(Enchantments.POWER, Enchantments.PUNCH, Enchantments.FLAME,
		Enchantments.CHANNELING, Enchantments.QUICK_CHARGE, Enchantments.MULTISHOT, Enchantments.PIERCING, Enchantments.INFINITY);

	/** The suit's pieces, head to feet. */
	public static final EquipmentSlot[] PIECES = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	/** For each piece, a piece of real armor of that kind, to ask the game whether an enchantment goes on it (made on first use). */
	private static ItemStack[] kinds;
	/** A sword and tools, to ask the game whether another mod's enchantment is for them. */
	private static ItemStack[] handKinds;

	private static ItemStack kind(final EquipmentSlot slot) {
		if (kinds == null) {
			kinds = new ItemStack[] {
				new ItemStack(Items.LEATHER_HELMET), new ItemStack(Items.LEATHER_CHESTPLATE), new ItemStack(Items.LEATHER_LEGGINGS),
				new ItemStack(Items.LEATHER_BOOTS)
			};
		}
		return switch (slot) {
			case HEAD -> kinds[0];
			case CHEST -> kinds[1];
			case LEGS -> kinds[2];
			default -> kinds[3];
		};
	}

	private static ItemStack[] handKinds() {
		if (handKinds == null) {
			handKinds = new ItemStack[] {
				new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.IRON_AXE), new ItemStack(Items.IRON_SHOVEL),
				new ItemStack(Items.IRON_HOE)
			};
		}
		return handKinds;
	}

	/** Which part of you this enchantment works on, or null if nothing in the suit could use it. */
	public static @Nullable Part part(final Holder<Enchantment> enchantment) {
		if (enchantment.is(EnchantmentTags.CURSE)) {
			return null;
		}
		final ResourceKey<Enchantment> key = enchantment.unwrapKey().orElse(null);
		if (key != null) {
			if (HAND.contains(key)) {
				return Part.HANDS;
			}
			if (LAND.contains(key)) {
				return Part.LANDING;
			}
			if (SHOT.contains(key)) {
				return Part.BLAST;
			}
			if (key.identifier().getNamespace().equals("minecraft") && !armorOne(enchantment)) {
				return null; // the fishing rod's, Loyalty, Riptide, Lunge
			}
		}
		// armor enchantments (and another mod's that go on armor), then another mod's for swords or tools
		if (armorOne(enchantment)) {
			return Part.ARMOR;
		}
		for (ItemStack tool : handKinds()) {
			if (enchantment.value().canEnchant(tool)) {
				return Part.HANDS;
			}
		}
		return null;
	}

	private static boolean armorOne(final Holder<Enchantment> enchantment) {
		for (EquipmentSlot slot : PIECES) {
			if (enchantment.value().canEnchant(kind(slot))) {
				return true;
			}
		}
		return false;
	}

	/** Why the suit won't take one it has no part for (for the message). */
	private static Component whyNot(final Holder<Enchantment> enchantment) {
		if (enchantment.is(EnchantmentTags.CURSE)) {
			return Txt.t("suit.why_not.curse", "curses don't stick to nanites");
		}
		if (enchantment.is(Enchantments.LOYALTY)) {
			return Txt.t("suit.why_not.loyalty", "your nanites always come back to you anyway");
		}
		if (enchantment.is(Enchantments.RIPTIDE)) {
			return Txt.t("suit.why_not.riptide", "the thrusters already launch you, in water or out");
		}
		if (enchantment.is(Enchantments.LURE) || enchantment.is(Enchantments.LUCK_OF_THE_SEA)) {
			return Txt.t("suit.why_not.fishing", "the suit doesn't fish");
		}
		if (enchantment.is(Enchantments.LUNGE)) {
			return Txt.t("suit.why_not.lunge", "the blade swings like a sword, and Lunge is for a spear's jab");
		}
		return Txt.t("suit.why_not.other", "nothing in the suit works like what it's made for");
	}

	/** Two of the same enchantment (by holder, or by name). */
	public static boolean same(final Holder<Enchantment> a, final Holder<Enchantment> b) {
		return a == b || a.equals(b) || a.unwrapKey().isPresent() && a.unwrapKey().equals(b.unwrapKey());
	}

	private static boolean contains(final List<Holder<Enchantment>> list, final Holder<Enchantment> enchantment) {
		for (Holder<Enchantment> one : list) {
			if (same(one, enchantment)) {
				return true;
			}
		}
		return false;
	}

	/** Can't both be on: they work on the same part of you, and the game won't put them on the same item. */
	public static boolean clash(final Holder<Enchantment> a, final Holder<Enchantment> b) {
		if (same(a, b)) {
			return false;
		}
		final Part part = part(a);
		return part != null && part == part(b) && !Enchantment.areCompatible(a, b);
	}

	// ------------------------------------------------------------------ what the suit has, and what's on

	/** Everything soaked into the suit (on or off; empty if none). */
	public static ItemEnchantments of(final Player player) {
		final ItemEnchantments enchantments = player.getAttached(NanoAttachments.SUIT_ENCHANTS);
		return enchantments != null ? enchantments : ItemEnchantments.EMPTY;
	}

	/** Sets everything the suit has (the ones switched off that it no longer has are forgotten). */
	public static void set(final Player player, final ItemEnchantments enchantments) {
		if (enchantments.isEmpty()) {
			if (player.getAttached(NanoAttachments.SUIT_ENCHANTS) != null) {
				player.removeAttached(NanoAttachments.SUIT_ENCHANTS);
			}
		} else {
			player.setAttached(NanoAttachments.SUIT_ENCHANTS, enchantments);
		}
		final List<Holder<Enchantment>> off = off(player);
		if (!off.isEmpty()) {
			final List<Holder<Enchantment>> kept = new ArrayList<>();
			for (Holder<Enchantment> one : off) {
				if (enchantments.getLevel(one) > 0) {
					kept.add(one);
				}
			}
			if (kept.size() != off.size()) {
				setOff(player, kept);
			}
		}
	}

	/** The ones switched off. */
	public static List<Holder<Enchantment>> off(final Player player) {
		final List<Holder<Enchantment>> off = player.getAttached(NanoAttachments.SUIT_OFF);
		return off != null ? off : List.of();
	}

	public static void setOff(final Player player, final List<Holder<Enchantment>> off) {
		if (off.isEmpty()) {
			if (player.getAttached(NanoAttachments.SUIT_OFF) != null) {
				player.removeAttached(NanoAttachments.SUIT_OFF);
			}
		} else {
			player.setAttached(NanoAttachments.SUIT_OFF, List.copyOf(off));
		}
	}

	/** Is this one in the suit and switched on? */
	public static boolean isOn(final Player player, final Holder<Enchantment> enchantment) {
		return of(player).getLevel(enchantment) > 0 && !contains(off(player), enchantment);
	}

	/** The ones at work on this part of you: the suit's own switched on, and what the things inside your nanites lend (see lent). */
	public static ItemEnchantments active(final Player player, final Part part) {
		final ItemEnchantments own = ownActive(player, part);
		final ItemEnchantments lent = lent(player, part);
		return lent.isEmpty() ? own : under(own, lent);
	}

	/**
	 * What the things inside your nanites (see Inside; not what you wear: that works on its own) lend them for this part
	 * of you, while they're inside: a mace's Density for the landing, a bow's Power for the blast, a pickaxe's Efficiency
	 * for every tool the hand makes. The highest of each; one the suit has switched off stays off, one that clashes with
	 * one the suit has switched on is left out (the one you switched on wins), and of two that clash with each other, the
	 * first (in the order the kinds go) is lent.
	 */
	public static ItemEnchantments lent(final Player player, final Part part) {
		return lent(player, part, null);
	}

	/** The same, leaving out what one of them (the one being used right now) lends: its own count already. */
	public static ItemEnchantments lent(final Player player, final Part part, final @Nullable ItemStack except) {
		final Inside inside = Inside.of(player);
		if (inside.isEmpty() || !NanoAttachments.get(player).absorbed()) {
			return ItemEnchantments.EMPTY;
		}
		final ItemEnchantments suit = of(player);
		final List<Holder<Enchantment>> off = off(player);
		final ItemEnchantments.Mutable lent = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		for (ItemStack stack : inside.nonEmpty()) {
			if (stack == except) {
				continue;
			}
			for (Object2IntMap.Entry<Holder<Enchantment>> entry : of(stack).entrySet()) {
				final Holder<Enchantment> enchantment = entry.getKey();
				if (part(enchantment) != part || contains(off, enchantment)) {
					continue;
				}
				boolean clashes = false;
				for (Holder<Enchantment> mine : suit.keySet()) {
					clashes |= !contains(off, mine) && clash(mine, enchantment);
				}
				for (Holder<Enchantment> already : lent.keySet()) {
					clashes |= clash(already, enchantment);
				}
				if (!clashes) {
					lent.set(enchantment, Math.max(lent.getLevel(enchantment), entry.getIntValue()));
				}
			}
		}
		return lent.toImmutable();
	}

	/** Which thing inside lends this one (the one lending the highest level), or EMPTY. */
	public static ItemStack lender(final Player player, final Holder<Enchantment> enchantment) {
		ItemStack best = ItemStack.EMPTY;
		int level = 0;
		for (ItemStack stack : Inside.of(player).nonEmpty()) {
			final int has = of(stack).getLevel(enchantment);
			if (has > level) {
				best = stack;
				level = has;
			}
		}
		return best;
	}

	/**
	 * Lent enchantments under an item's own: a higher level of the same one wins; one that clashes with one of the
	 * item's own is left out (the item's own win over what other things lend).
	 */
	public static ItemEnchantments under(final ItemEnchantments base, final ItemEnchantments lent) {
		if (lent.isEmpty()) {
			return base;
		}
		final ItemEnchantments.Mutable both = new ItemEnchantments.Mutable(base);
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : lent.entrySet()) {
			final Holder<Enchantment> enchantment = entry.getKey();
			boolean clashes = false;
			for (Holder<Enchantment> own : base.keySet()) {
				clashes |= !same(own, enchantment) && !Enchantment.areCompatible(own, enchantment);
			}
			if (!clashes) {
				both.set(enchantment, Math.max(both.getLevel(enchantment), entry.getIntValue()));
			}
		}
		return both.toImmutable();
	}

	/** The suit's own switched on that work on this part of you (from books and Nanites items: nothing lent). */
	public static ItemEnchantments ownActive(final Player player, final Part part) {
		final ItemEnchantments all = of(player);
		return all.isEmpty() ? ItemEnchantments.EMPTY : active(all, off(player), part);
	}

	public static ItemEnchantments active(final ItemEnchantments all, final List<Holder<Enchantment>> off, final Part part) {
		final ItemEnchantments.Mutable on = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : all.entrySet()) {
			if (part(entry.getKey()) == part && !contains(off, entry.getKey())) {
				on.set(entry.getKey(), entry.getIntValue());
			}
		}
		return on.toImmutable();
	}

	/** The level of this one if it's switched on (or lent by something inside) and works on this part (0 if not). */
	public static int level(final Player player, final Part part, final ResourceKey<Enchantment> key) {
		int own = 0;
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : of(player).entrySet()) {
			if (entry.getKey().is(key)) {
				own = part(entry.getKey()) == part && !contains(off(player), entry.getKey()) ? entry.getIntValue() : 0;
				break;
			}
		}
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : lent(player, part).entrySet()) {
			if (entry.getKey().is(key)) {
				return Math.max(own, entry.getIntValue());
			}
		}
		return own;
	}

	/** What a Nanites item carries (empty if none). */
	public static ItemEnchantments of(final ItemStack stack) {
		return stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
	}

	/** Which of a Nanites item's enchantments were switched off in the suit it came out of. */
	public static List<Holder<Enchantment>> offOn(final ItemStack stack) {
		return stack.getOrDefault(NanoItems.SUIT_OFF, List.of());
	}

	/**
	 * Switches one on (anything on the same part it clashes with goes off) or off. Returns the ones switched off to make
	 * room for it, or null if the suit doesn't have it.
	 */
	public static @Nullable List<Holder<Enchantment>> toggle(final Player player, final Holder<Enchantment> enchantment, final boolean on) {
		final ItemEnchantments all = of(player);
		if (all.getLevel(enchantment) <= 0) {
			return null;
		}
		final List<Holder<Enchantment>> off = new ArrayList<>(off(player));
		final List<Holder<Enchantment>> made = new ArrayList<>();
		if (on) {
			off.removeIf(one -> same(one, enchantment));
			for (Holder<Enchantment> other : all.keySet()) {
				if (clash(other, enchantment) && !contains(off, other)) {
					off.add(other);
					made.add(other);
				}
			}
		} else if (!contains(off, enchantment)) {
			off.add(enchantment);
		}
		setOff(player, off);
		return made;
	}

	// ------------------------------------------------------------------ the suit's armor pieces

	/** Does this enchantment work on the suit's piece in this slot? */
	public static boolean worksOn(final Holder<Enchantment> enchantment, final EquipmentSlot slot) {
		return part(enchantment) == Part.ARMOR && enchantment.value().matchingSlot(slot) && enchantment.value().canEnchant(kind(slot));
	}

	/** Which pieces it works on (bits from SuitRules.bit). */
	public static int pieces(final Holder<Enchantment> enchantment) {
		int bits = 0;
		for (EquipmentSlot slot : PIECES) {
			if (worksOn(enchantment, slot)) {
				bits |= SuitRules.bit(slot);
			}
		}
		return bits;
	}

	/** The ones that work on the piece in this slot. */
	public static ItemEnchantments forPiece(final ItemEnchantments all, final EquipmentSlot slot) {
		final ItemEnchantments.Mutable piece = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : all.entrySet()) {
			if (worksOn(entry.getKey(), slot)) {
				piece.set(entry.getKey(), entry.getIntValue());
			}
		}
		return piece.toImmutable();
	}

	/**
	 * Where the game looks for a player's equipment (see SuitEnchantMixin): the suit's piece in an armor slot, as an
	 * enchanted item with the enchantments switched on that work there (only while suited up, with a nanite piece built in
	 * that slot: no real armor there; an elytra or a carved pumpkin isn't armor, so the piece is under it); and in the
	 * main hand, the nano hand (see hand).
	 */
	public static @Nullable ItemStack piece(final LivingEntity entity, final EquipmentSlot slot) {
		if (!(entity instanceof Player player)) {
			return null;
		}
		if (slot == EquipmentSlot.MAINHAND) {
			return hand(player);
		}
		if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
			return null;
		}
		final ItemEnchantments all = player.getAttached(NanoAttachments.SUIT_ENCHANTS);
		if (all == null || all.isEmpty() || !on(player) || (SuitRules.built(player) & SuitRules.bit(slot)) == 0) {
			return null;
		}
		final ItemEnchantments enchantments = forPiece(active(all, off(player), Part.ARMOR), slot);
		if (enchantments.isEmpty()) {
			return null;
		}
		final ItemStack piece = new ItemStack(NanoItems.NANITES);
		piece.set(DataComponents.ENCHANTMENTS, enchantments);
		return piece;
	}

	/** Is the suit on right now (so its pieces, and their enchantments, are there)? */
	public static boolean on(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.absorbed() && state.suited() && state.feature(NanoFeatures.SUIT) && !player.isSpectator();
	}

	// ------------------------------------------------------------------ the hands

	/**
	 * Your empty hand as the game's enchantments see it (see NanoTools): the sword the blade copies (where tools have to be
	 * earned) or a handful of nanites, with the hand enchantments switched on, on top. Null when your hand isn't the nano
	 * hand right now, or there's nothing for it to carry (no sword copied, no hand enchantments on).
	 */
	public static @Nullable ItemStack hand(final Player player) {
		if (!player.getMainHandItem().isEmpty() || !NanoTools.active(player)) {
			return null;
		}
		return hand(player, EnergyRules.fair(player) ? NanoTools.carriedSword(player) : ItemStack.EMPTY);
	}

	/** The same, copying this sword (EMPTY: none). */
	public static @Nullable ItemStack hand(final Player player, final ItemStack sword) {
		final ItemEnchantments suit = ownActive(player, Part.HANDS);
		final ItemEnchantments lent = lent(player, Part.HANDS);
		if (sword.isEmpty() && suit.isEmpty() && lent.isEmpty()) {
			return null;
		}
		final ItemStack hand = sword.isEmpty() ? new ItemStack(NanoItems.NANITES) : sword.copyWithCount(1);
		if (!sword.isEmpty()) {
			hand.setDamageValue(0); // a copy: it never breaks mid-hit
		}
		if (!suit.isEmpty() || !lent.isEmpty()) {
			hand.set(DataComponents.ENCHANTMENTS, onTop(under(of(hand), lent), suit));
		}
		return hand;
	}

	/** A tool the hand copies, with the hand enchantments switched on, on top (or a handful of nanites if it copies none). */
	public static ItemStack onHand(final Player player, final @Nullable ItemStack tool) {
		final ItemEnchantments suit = ownActive(player, Part.HANDS);
		final ItemEnchantments lent = lent(player, Part.HANDS);
		final ItemStack hand = tool != null ? tool.copy() : new ItemStack(NanoItems.NANITES);
		if (!suit.isEmpty() || !lent.isEmpty()) {
			hand.set(DataComponents.ENCHANTMENTS, onTop(under(of(hand), lent), suit));
		}
		return hand;
	}

	/**
	 * The suit's enchantments on top of an item's own: a higher level wins, and where the two clash (a sword's Smite and
	 * the suit's Sharpness), the suit's wins, since that's the one you switched on.
	 */
	public static ItemEnchantments onTop(final ItemEnchantments base, final ItemEnchantments suit) {
		if (suit.isEmpty()) {
			return base;
		}
		final ItemEnchantments.Mutable both = new ItemEnchantments.Mutable(base);
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : suit.entrySet()) {
			final Holder<Enchantment> enchantment = entry.getKey();
			both.removeIf(other -> !same(other, enchantment) && !Enchantment.areCompatible(other, enchantment));
			both.set(enchantment, Math.max(both.getLevel(enchantment), entry.getIntValue()));
		}
		return both.toImmutable();
	}

	/** What an item's enchantments add to one of the body's numbers in the main hand (Efficiency's digging, say). */
	public static double bonus(final ItemStack stack, final Holder<Attribute> attribute) {
		final double[] sum = {0.0};
		EnchantmentHelper.forEachModifier(stack, EquipmentSlot.MAINHAND, (what, modifier) -> {
			if (what.is(attribute) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
				sum[0] += modifier.amount();
			}
		});
		return sum[0];
	}

	/** What the suit's Efficiency adds to the hand's digging (0 without it). */
	public static float handEfficiency(final Player player) {
		final ItemEnchantments suit = active(player, Part.HANDS);
		if (suit.isEmpty()) {
			return 0.0F;
		}
		final ItemStack hand = new ItemStack(NanoItems.NANITES);
		hand.set(DataComponents.ENCHANTMENTS, suit);
		return (float) bonus(hand, Attributes.MINING_EFFICIENCY);
	}

	/** How much of a blade hit its sweep does to the mobs next to it (Sweeping Edge; 0: the blade doesn't sweep). */
	public static double handSweep(final Player player) {
		final ItemStack hand = hand(player);
		return hand == null ? 0.0 : bonus(hand, Attributes.SWEEPING_DAMAGE_RATIO);
	}

	/**
	 * Unbreaking on the hands: does it save the tool or sword being used this time? (the game's own odds for tools, on top of
	 * the tool's own Unbreaking) The suit's own, or lent by another thing inside: not by the one being used, whose own the
	 * game already counts.
	 */
	public static boolean spares(final Player player, final RandomSource random, final @Nullable ItemStack using) {
		int level = 0;
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : ownActive(player, Part.HANDS).entrySet()) {
			if (entry.getKey().is(Enchantments.UNBREAKING)) {
				level = entry.getIntValue();
			}
		}
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : lent(player, Part.HANDS, using).entrySet()) {
			if (entry.getKey().is(Enchantments.UNBREAKING)) {
				level = Math.max(level, entry.getIntValue());
			}
		}
		return level > 0 && random.nextInt(level + 1) > 0;
	}

	// ------------------------------------------------------------------ the superhero landing's weapon

	private record Strike(Player player, ItemStack weapon) {
	}

	private static final ThreadLocal<Strike> STRIKE = new ThreadLocal<>();

	/**
	 * While a superhero landing hurts what's around you, the "weapon" the hits count as made with (the landing's
	 * enchantments, so Breach gets through armor the game's own way); null otherwise.
	 */
	public static @Nullable ItemStack strike(final Player player) {
		final Strike strike = STRIKE.get();
		return strike != null && strike.player() == player ? strike.weapon() : null;
	}

	public static void strike(final Player player, final @Nullable ItemStack weapon) {
		if (weapon == null) {
			STRIKE.remove();
		} else {
			STRIKE.set(new Strike(player, weapon));
		}
	}

	/** The landing's enchantments switched on, as an item (null if none). */
	public static @Nullable ItemStack landing(final Player player) {
		final ItemEnchantments on = active(player, Part.LANDING);
		if (on.isEmpty()) {
			return null;
		}
		final ItemStack weapon = new ItemStack(NanoItems.NANITES);
		weapon.set(DataComponents.ENCHANTMENTS, on);
		return weapon;
	}

	// ------------------------------------------------------------------ soaking enchantments in

	/**
	 * Merging enchantments into the suit's (or a Nanites item's), the anvil's way: one already there at the same level
	 * goes up a level (up to its highest), a higher level replaces a lower. One that clashes with something already there
	 * goes in too (which one is on is switched in the power wheel). One the suit has nothing to work on, or that wouldn't
	 * make it any better, is left where it was.
	 *
	 * @param result the enchantments with what was taken
	 * @param left what wasn't taken
	 * @param taken what was taken, at the level it's at now
	 * @param why why the first enchantment that wasn't taken wasn't (null if all were)
	 * @param took the ones taken
	 */
	public record Merge(ItemEnchantments result, ItemEnchantments left, List<Component> taken, @Nullable Component why, List<Holder<Enchantment>> took) {
		public boolean any() {
			return !this.taken.isEmpty();
		}
	}

	public static Merge merge(final ItemEnchantments into, final ItemEnchantments from) {
		final ItemEnchantments.Mutable result = new ItemEnchantments.Mutable(into);
		final ItemEnchantments.Mutable left = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		final List<Component> taken = new ArrayList<>();
		final List<Holder<Enchantment>> took = new ArrayList<>();
		Component why = null;
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : from.entrySet()) {
			final Holder<Enchantment> enchantment = entry.getKey();
			final int level = entry.getIntValue();
			final Component no;
			if (part(enchantment) == null) {
				no = Txt.t("suit.cant_take", "Your suit can't take %s (%s)", Enchantment.getFullname(enchantment, level).copy().withStyle(ChatFormatting.RESET),
					whyNot(enchantment));
			} else {
				final int had = result.getLevel(enchantment);
				final int max = enchantment.value().getMaxLevel();
				final int now = Math.min(max, had == level ? level + 1 : Math.max(had, level));
				if (now > had) {
					result.set(enchantment, now);
					taken.add(Enchantment.getFullname(enchantment, now));
					took.add(enchantment);
					continue;
				}
				no = Txt.t("suit.already_has", "Your suit already has %s", Enchantment.getFullname(enchantment, had).copy().withStyle(ChatFormatting.RESET));
			}
			left.set(enchantment, level);
			if (why == null) {
				why = no;
			}
		}
		return new Merge(result.toImmutable(), left.toImmutable(), taken, why, took);
	}

	/**
	 * Which are off after new ones came in ({@code before} was there, {@code after} is everything now, {@code incoming}
	 * what came, {@code incomingOff} the ones it carried switched off): what was off stays off; a new one is off if it came
	 * off, or if it clashes with one that's on (the one already there stays on).
	 */
	public static List<Holder<Enchantment>> offAfter(final ItemEnchantments before, final List<Holder<Enchantment>> off, final ItemEnchantments after,
		final ItemEnchantments incoming, final List<Holder<Enchantment>> incomingOff) {
		final List<Holder<Enchantment>> result = new ArrayList<>();
		for (Holder<Enchantment> one : off) {
			if (after.getLevel(one) > 0 && !contains(result, one)) {
				result.add(one);
			}
		}
		final List<Holder<Enchantment>> on = new ArrayList<>();
		for (Holder<Enchantment> one : before.keySet()) {
			if (!contains(result, one)) {
				on.add(one);
			}
		}
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : incoming.entrySet()) {
			final Holder<Enchantment> one = entry.getKey();
			if (before.getLevel(one) > 0 || after.getLevel(one) <= 0 || contains(result, one) || contains(on, one)) {
				continue;
			}
			boolean offNow = contains(incomingOff, one);
			for (int i = 0; i < on.size() && !offNow; i++) {
				offNow = clash(on.get(i), one);
			}
			if (offNow) {
				result.add(one);
			} else {
				on.add(one);
			}
		}
		return result;
	}

	/** What soaking some enchantments in did: the merge, and the new ones left off (each with the one it clashes with, if any). */
	public record Soaked(Merge merge, List<Holder<Enchantment>> leftOff) {
	}

	/** Soaks these into the player's suit (the ones it carried switched off stay off; a new one that clashes goes in off). */
	public static Soaked soak(final Player player, final ItemEnchantments from, final List<Holder<Enchantment>> fromOff) {
		final ItemEnchantments before = of(player);
		final List<Holder<Enchantment>> offBefore = off(player);
		final Merge merge = merge(before, from);
		if (!merge.any()) {
			return new Soaked(merge, List.of());
		}
		final List<Holder<Enchantment>> offNow = offAfter(before, offBefore, merge.result(), from, fromOff);
		set(player, merge.result());
		setOff(player, offNow);
		final List<Holder<Enchantment>> leftOff = new ArrayList<>();
		for (Holder<Enchantment> one : offNow) {
			if (!contains(offBefore, one) && before.getLevel(one) <= 0) {
				leftOff.add(one);
			}
		}
		return new Soaked(merge, leftOff);
	}

	/** "Smite V is off (Sharpness V is on; switch them in the power wheel)", for the new ones left off. */
	public static @Nullable Component leftOffNote(final Player player, final List<Holder<Enchantment>> leftOff) {
		if (leftOff.isEmpty()) {
			return null;
		}
		final ItemEnchantments all = of(player);
		final MutableComponent note = Component.empty();
		for (int i = 0; i < leftOff.size(); i++) {
			final Holder<Enchantment> one = leftOff.get(i);
			if (i > 0) {
				note.append("; ");
			}
			final Component name = Enchantment.getFullname(one, all.getLevel(one)).copy().withStyle(ChatFormatting.GRAY);
			Component other = null;
			for (Holder<Enchantment> on : all.keySet()) {
				if (clash(on, one) && isOn(player, on)) {
					other = Enchantment.getFullname(on, all.getLevel(on)).copy().withStyle(ChatFormatting.LIGHT_PURPLE);
					break;
				}
			}
			note.append(other != null ? Txt.t("suit.left_off_because", "%s is off (%s is on)", name, other) : Txt.t("suit.left_off", "%s is off", name));
		}
		return Txt.t("suit.left_off_note", "%s: switch them in the power wheel", note);
	}

	// ------------------------------------------------------------------ what each does, in plain words

	/** What each enchantment does on the suit, in a sentence. */
	private static final Map<ResourceKey<Enchantment>, String> DOES = Map.ofEntries(
		Map.entry(Enchantments.PROTECTION, "Every kind of hurt hurts less."),
		Map.entry(Enchantments.FIRE_PROTECTION, "Fire and lava hurt less, and you stop burning sooner."),
		Map.entry(Enchantments.BLAST_PROTECTION, "Explosions hurt less and throw you less far."),
		Map.entry(Enchantments.PROJECTILE_PROTECTION, "Arrows and other shots hurt less."),
		Map.entry(Enchantments.THORNS, "Things that hit you sometimes get hurt back."),
		Map.entry(Enchantments.RESPIRATION, "You can stay under water longer before you run out of air."),
		Map.entry(Enchantments.AQUA_AFFINITY, "You dig as fast under water as on land."),
		Map.entry(Enchantments.SWIFT_SNEAK, "You move faster while crouching."),
		Map.entry(Enchantments.FEATHER_FALLING, "Falls hurt less."),
		Map.entry(Enchantments.DEPTH_STRIDER, "You move faster in water."),
		Map.entry(Enchantments.FROST_WALKER, "Water freezes into ice under your feet as you walk."),
		Map.entry(Enchantments.SOUL_SPEED, "You run faster on soul sand and soul soil."),
		Map.entry(Enchantments.EFFICIENCY, "Your empty hand digs faster."),
		Map.entry(Enchantments.FORTUNE, "Ores and crops you dig with your hand drop more."),
		Map.entry(Enchantments.SILK_TOUCH, "Blocks you dig with your hand drop themselves: stone stays stone, glass comes out whole."),
		Map.entry(Enchantments.SHARPNESS, "Blade hits do more damage to everything."),
		Map.entry(Enchantments.SMITE, "Blade hits do much more damage to the undead (zombies, skeletons and the like)."),
		Map.entry(Enchantments.BANE_OF_ARTHROPODS, "Blade hits do much more damage to spiders and other bugs, and slow them down."),
		Map.entry(Enchantments.IMPALING, "Blade hits do much more damage to sea creatures (guardians, squid, fish), and so do the swarm shot's stings."),
		Map.entry(Enchantments.FIRE_ASPECT, "Blade hits set things on fire."),
		Map.entry(Enchantments.KNOCKBACK, "Blade hits throw things farther back."),
		Map.entry(Enchantments.LOOTING, "Mobs you kill with the blade drop more."),
		Map.entry(Enchantments.SWEEPING_EDGE, "Blade hits sweep: the mobs next to the one you hit get hurt too (more with each level)."),
		Map.entry(Enchantments.UNBREAKING, "The tools and swords your hand copies wear out slower (where tools have to be earned)."),
		Map.entry(Enchantments.MENDING, "Experience you pick up mends the tools and swords your hand copies (where tools have to be earned), and up to half of what's left tops up your energy."),
		Map.entry(Enchantments.DENSITY, "Superhero landings hit harder the farther you fell."),
		Map.entry(Enchantments.BREACH, "Superhero landings go through armor."),
		Map.entry(Enchantments.WIND_BURST, "A superhero landing that hits something bounces you back up into the air, like a mace."),
		Map.entry(Enchantments.POWER, "The kinetic blast hits harder, and so do blocks you throw (a quarter a level), the long punch (a tenth a level) and the swarm shot's stings (half again a level)."),
		Map.entry(Enchantments.PUNCH, "The kinetic blast throws things farther, and so do blocks you throw and the long punch. The swarm shot's last sting knocks its mob back."),
		Map.entry(Enchantments.FLAME, "The kinetic blast, the swarm shot, blocks you throw and the long punch set what they hit on fire."),
		Map.entry(Enchantments.CHANNELING, "In a thunderstorm, the kinetic blast and the swarm shot call lightning down on what they hit (out under the sky)."),
		Map.entry(Enchantments.QUICK_CHARGE, "Hits you take charge up the kinetic blast faster, and the swarm shot flies and stings faster."),
		Map.entry(Enchantments.MULTISHOT, "The kinetic blast spreads out wider, and the swarm shot sends two more swarms at two more monsters near your aim."),
		Map.entry(Enchantments.PIERCING, "The kinetic blast reaches farther, the long punch goes on through to one more behind (a level), the swarm shot goes on to one more monster near the last (a level), and the long punch and blocks you throw knock a raised shield aside."),
		Map.entry(Enchantments.INFINITY, "The swarm shot and throwing blocks you've lifted cost no energy (you still need some).")
	);

	/** The order they're shown in (the game's own, more or less; ones that clash next to each other). */
	private static final List<ResourceKey<Enchantment>> ORDER = List.of(Enchantments.PROTECTION, Enchantments.FIRE_PROTECTION,
		Enchantments.BLAST_PROTECTION, Enchantments.PROJECTILE_PROTECTION, Enchantments.THORNS, Enchantments.RESPIRATION, Enchantments.AQUA_AFFINITY,
		Enchantments.SWIFT_SNEAK, Enchantments.FEATHER_FALLING, Enchantments.DEPTH_STRIDER, Enchantments.FROST_WALKER, Enchantments.SOUL_SPEED,
		Enchantments.EFFICIENCY, Enchantments.FORTUNE, Enchantments.SILK_TOUCH, Enchantments.SHARPNESS, Enchantments.SMITE,
		Enchantments.BANE_OF_ARTHROPODS, Enchantments.IMPALING, Enchantments.FIRE_ASPECT, Enchantments.KNOCKBACK, Enchantments.LOOTING,
		Enchantments.SWEEPING_EDGE, Enchantments.UNBREAKING, Enchantments.MENDING, Enchantments.DENSITY, Enchantments.BREACH, Enchantments.WIND_BURST,
		Enchantments.POWER, Enchantments.PUNCH, Enchantments.FLAME, Enchantments.CHANNELING, Enchantments.QUICK_CHARGE, Enchantments.MULTISHOT,
		Enchantments.PIERCING, Enchantments.INFINITY);

	/** Where this one comes in the order (another mod's come last). */
	public static int order(final Holder<Enchantment> enchantment) {
		final int at = enchantment.unwrapKey().map(ORDER::indexOf).orElse(-1);
		return at < 0 ? ORDER.size() : at;
	}

	/** What this enchantment does on the suit, in a sentence. */
	public static String does(final Holder<Enchantment> enchantment) {
		final String does = enchantment.unwrapKey().map(DOES::get).orElse(null);
		if (does != null) {
			return Txt.s("suit.does." + enchantment.unwrapKey().get().identifier().getPath(), does);
		}
		final Part part = part(enchantment);
		return part == Part.ARMOR ? Txt.s("suit.does.other_armor", "Works on the suit's armor the way it does on armor.")
			: part == Part.HANDS ? Txt.s("suit.does.other_hands", "Works on your empty hand the way it does on a sword or a tool.") : "";
	}

	// ------------------------------------------------------------------ listing them

	/**
	 * The enchantments by where they work, each listed once: "Whole suit: Protection IV, Thorns III", then "Helmet:
	 * Respiration III", "Boots: Feather Falling IV" and so on, then "Hands: Sharpness V, Fortune III", "Landing: ...",
	 * "Blast: ...". Ones switched off are greyed, with "(off)".
	 */
	public static List<Component> describe(final ItemEnchantments all) {
		return describe(all, List.of());
	}

	public static List<Component> describe(final ItemEnchantments all, final List<Holder<Enchantment>> off) {
		final Map<Object, List<Component>> groups = new LinkedHashMap<>();
		// the order the groups are listed in: the whole suit, then head to feet, then anything spread over a few pieces,
		// then the hands, the landing and the blast
		for (int bits : new int[] {15, 1, 2, 4, 8}) {
			groups.put(bits, new ArrayList<>());
		}
		final Map<Object, List<Component>> others = new LinkedHashMap<>();
		for (Part part : new Part[] {Part.HANDS, Part.LANDING, Part.BLAST}) {
			others.put(part, new ArrayList<>());
		}
		for (Object2IntMap.Entry<Holder<Enchantment>> entry : all.entrySet()) {
			final Part part = part(entry.getKey());
			if (part == null) {
				continue;
			}
			final boolean isOff = contains(off, entry.getKey());
			final MutableComponent name = Enchantment.getFullname(entry.getKey(), entry.getIntValue()).copy()
				.withStyle(isOff ? ChatFormatting.DARK_GRAY : ChatFormatting.LIGHT_PURPLE);
			if (isOff) {
				name.append(Txt.t("suit.listed_off", " (off)").withStyle(ChatFormatting.DARK_GRAY));
			}
			if (part == Part.ARMOR) {
				groups.computeIfAbsent(pieces(entry.getKey()), bits -> new ArrayList<>()).add(name);
			} else {
				others.get(part).add(name);
			}
		}
		groups.putAll(others);
		final List<Component> lines = new ArrayList<>();
		for (Map.Entry<Object, List<Component>> group : groups.entrySet()) {
			if (group.getValue().isEmpty()) {
				continue;
			}
			final Component title = group.getKey() instanceof Part part ? part.label() : groupName((Integer) group.getKey());
			final MutableComponent line = Txt.t("suit.group", " %s: ", title).withStyle(ChatFormatting.GRAY);
			for (int i = 0; i < group.getValue().size(); i++) {
				if (i > 0) {
					line.append(Txt.t("list.comma", ", ").withStyle(ChatFormatting.GRAY));
				}
				line.append(group.getValue().get(i));
			}
			lines.add(line);
		}
		return lines;
	}

	/** "Whole suit", "Helmet", "Helmet and boots"... */
	public static Component groupName(final int bits) {
		if (bits == 15) {
			return Txt.t("suit.piece.whole", "Whole suit");
		}
		if (bits == 0) {
			return Txt.t("suit.piece.none", "No piece");
		}
		// one piece, or a few (always with a capital first)
		final List<Component> names = new ArrayList<>();
		if ((bits & 1) != 0) {
			names.add(names.isEmpty() ? Txt.t("suit.piece.helmet", "Helmet") : Txt.t("suit.piece.helmet_later", "helmet"));
		}
		if ((bits & 2) != 0) {
			names.add(names.isEmpty() ? Txt.t("suit.piece.chestplate", "Chestplate") : Txt.t("suit.piece.chestplate_later", "chestplate"));
		}
		if ((bits & 4) != 0) {
			names.add(names.isEmpty() ? Txt.t("suit.piece.leggings", "Leggings") : Txt.t("suit.piece.leggings_later", "leggings"));
		}
		if ((bits & 8) != 0) {
			names.add(names.isEmpty() ? Txt.t("suit.piece.boots", "Boots") : Txt.t("suit.piece.boots_later", "boots"));
		}
		return join(names);
	}

	/** "A, B and C" in the player's language. */
	private static Component join(final List<Component> names) {
		final MutableComponent text = Component.empty();
		for (int i = 0; i < names.size(); i++) {
			if (i > 0) {
				text.append(i == names.size() - 1 ? Txt.t("list.and", " and ") : Txt.t("list.comma", ", "));
			}
			text.append(names.get(i));
		}
		return text;
	}

	/** "Protection IV, Respiration III and Swift Sneak II", for messages. */
	public static Component list(final List<Component> names) {
		final List<Component> styled = new ArrayList<>();
		for (Component name : names) {
			styled.add(name.copy().withStyle(ChatFormatting.LIGHT_PURPLE));
		}
		return join(styled);
	}
}
