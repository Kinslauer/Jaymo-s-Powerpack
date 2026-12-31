package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.Txt;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import com.jaymospowers.power.nanite.form.SuitRules;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jspecify.annotations.Nullable;

/**
 * The world's side of suit enchantments (see SuitEnchants): soaking an enchanted book into the suit, carrying the
 * enchantments in and out with the Nanites item, and the enchantments that work through the body's own numbers
 * (Respiration's air, Swift Sneak's speed, Depth Strider in water, Aqua Affinity's digging, Fire and Blast Protection's
 * extras), which the game only gives worn items, so the suit's pieces get them here.
 *
 * Everything else (the protections, Feather Falling, Thorns, Frost Walker, Soul Speed) the game works out itself: it
 * finds the suit's pieces where it looks for armor (see SuitEnchantMixin).
 */
public final class SuitEnchanting {
	private SuitEnchanting() {
	}

	/** What's been given to a player for their suit's pieces: so it's only worked out again when something changes. */
	private static final class Given {
		@Nullable ItemEnchantments enchantments;
		int pieces;
		/** The body-number changes given (each id with what it changes). */
		final Map<Identifier, Holder<Attribute>> modifiers = new HashMap<>();
		/** The pieces as they were, to take back anything that started where they walked (Soul Speed's speed, say). */
		final ItemStack[] worn = new ItemStack[4];
	}

	private static final Map<UUID, Given> GIVEN = new HashMap<>();

	/** Every tick: keeps what the suit's pieces give in step with the suit (on or off, which pieces, what's on them). */
	public static void tick(final ServerPlayer player) {
		final ItemEnchantments enchantments = SuitEnchants.active(player, SuitEnchants.Part.ARMOR);
		final int pieces = !enchantments.isEmpty() && SuitEnchants.on(player) ? SuitRules.built(player) : 0;
		Given given = GIVEN.get(player.getUUID());
		if (given == null) {
			if (pieces == 0) {
				return;
			}
			given = new Given();
			GIVEN.put(player.getUUID(), given);
		}
		if (given.pieces == pieces && Objects.equals(given.enchantments, enchantments)) {
			return;
		}
		given.enchantments = enchantments;
		given.pieces = pieces;
		// what each piece does for the body's own numbers (under our own names, so a real piece put on later never clashes)
		final Map<Identifier, AttributeModifier> wanted = new HashMap<>();
		final Map<Identifier, Holder<Attribute>> wantedOn = new HashMap<>();
		for (int i = 0; i < SuitEnchants.PIECES.length; i++) {
			final EquipmentSlot slot = SuitEnchants.PIECES[i];
			final ItemStack piece = (pieces & SuitRules.bit(slot)) != 0 ? SuitEnchants.piece(player, slot) : null;
			final ItemStack was = given.worn[i];
			if (was != null && (piece == null || !ItemStack.isSameItemSameComponents(was, piece))) {
				EnchantmentHelper.stopLocationBasedEffects(was, player, slot);
			}
			if (piece != null && (was == null || !ItemStack.isSameItemSameComponents(was, piece))) {
				EnchantmentHelper.runLocationChangedEffects(player.level(), piece, player, slot);
			}
			given.worn[i] = piece;
			if (piece != null) {
				EnchantmentHelper.forEachModifier(piece, slot, (attribute, modifier) -> {
					final Identifier id = Identifier.fromNamespaceAndPath(com.jaymospowers.power.nanite.NaniteBody.MOD_ID,
						"suit/" + modifier.id().getNamespace() + "/" + modifier.id().getPath());
					final AttributeModifier mine = new AttributeModifier(id, modifier.amount(), modifier.operation());
					final AttributeModifier already = wanted.get(id);
					wanted.put(id, already == null ? mine : new AttributeModifier(id, already.amount() + modifier.amount(), modifier.operation()));
					wantedOn.put(id, attribute);
				});
			}
		}
		for (Map.Entry<Identifier, Holder<Attribute>> old : given.modifiers.entrySet()) {
			if (!wanted.containsKey(old.getKey()) || !wantedOn.get(old.getKey()).equals(old.getValue())) {
				final AttributeInstance instance = player.getAttribute(old.getValue());
				if (instance != null) {
					instance.removeModifier(old.getKey());
				}
			}
		}
		given.modifiers.clear();
		for (Map.Entry<Identifier, AttributeModifier> want : wanted.entrySet()) {
			final Holder<Attribute> attribute = wantedOn.get(want.getKey());
			final AttributeInstance instance = player.getAttribute(attribute);
			if (instance != null) {
				instance.addOrUpdateTransientModifier(want.getValue());
				given.modifiers.put(want.getKey(), attribute);
			}
		}
		if (pieces == 0 && given.modifiers.isEmpty()) {
			GIVEN.remove(player.getUUID());
		}
	}

	/** A new body (respawned) or gone: start over. */
	public static void forget(final ServerPlayer player) {
		GIVEN.remove(player.getUUID());
	}

	// ------------------------------------------------------------------ soaking in a book

	/** Is this an enchanted book with something on it? */
	public static boolean isBook(final ItemStack stack) {
		return stack.is(Items.ENCHANTED_BOOK) && !stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty();
	}

	/** Kingdoms' Knowledge level for enchanting. */
	static final int ENCHANTING = 3;

	/** The player's Knowledge level (Kingdoms'; without it, every door open). */
	private static int knowledge(final ServerPlayer player) {
		final Object level = com.jaymospowers.compat.KingdomsCompat.call("bosses.Knowledge", "level",
			new Class<?>[] {net.minecraft.world.entity.player.Player.class}, ENCHANTING, player);
		return level instanceof Integer n ? n : ENCHANTING;
	}

	/**
	 * The suit key with an enchanted book in hand: the suit soaks up what it can of the book's enchantments (the anvil's
	 * way, see SuitEnchants.merge). The book is used up, or keeps whatever the suit couldn't take.
	 */
	public static void soak(final ServerPlayer player) {
		final NanoState state = NanoAttachments.get(player);
		final InteractionHand hand = isBook(player.getMainHandItem()) ? InteractionHand.MAIN_HAND
			: isBook(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
		if (hand == null || player.isSpectator()) {
			return;
		}
		if (!state.absorbed()) {
			player.sendOverlayMessage(Txt.t("suit.absorb_first", "Absorb nanites first: the suit is made of them"));
			return;
		}
		if (!player.isCreative() && knowledge(player) < ENCHANTING) {
			// (Andy's nanite pick F6) only once enchanting's been learned: Knowledge level 3, as for the table
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.25F, 0.5F);
			return;
		}
		final ItemStack book = player.getItemInHand(hand);
		final SuitEnchants.Soaked soaked = SuitEnchants.soak(player, book.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY),
			java.util.List.of());
		final SuitEnchants.Merge merge = soaked.merge();
		if (!merge.any()) {
			player.sendOverlayMessage(merge.why() != null ? merge.why() : Txt.t("suit.nothing_from_book", "Your suit can't take anything from this book"));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.25F, 0.5F);
			return;
		}
		if (merge.left().isEmpty()) {
			book.shrink(1);
		} else {
			book.set(DataComponents.STORED_ENCHANTMENTS, merge.left());
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.9F, 1.15F);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.ABSORB, SoundSource.PLAYERS, 0.45F, 1.4F);
		// (each message is made fresh: one already sent mustn't change while it's on its way)
		final net.minecraft.network.chat.MutableComponent took = Txt.t("suit.soaked_up", "Your suit soaked up %s", SuitEnchants.list(merge.taken()));
		final Component off = SuitEnchants.leftOffNote(player, soaked.leftOff());
		if (off != null) {
			// the one it clashes with stays on: say so in chat too (the line over the hotbar is gone in a few seconds)
			player.sendSystemMessage(Txt.t("suit.soaked_up_off", "Your suit soaked up %s. %s", SuitEnchants.list(merge.taken()), off)
				.withStyle(ChatFormatting.GRAY));
			took.append(Txt.t("suit.left_off_see_chat", " (left off: see chat)").withStyle(ChatFormatting.GRAY));
		} else if (!state.suited() && armorOnly(soaked)) {
			took.append(Txt.t("suit.works_while_on", " (it works while the suit is on)").withStyle(ChatFormatting.GRAY));
		}
		player.sendOverlayMessage(took);
		// everyone nearby sees the book's light pour into you
		final NanoPayloads.Soak soak = new NanoPayloads.Soak(player.getId(), hand == InteractionHand.MAIN_HAND);
		final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		for (ServerPlayer watcher : watchers) {
			if (ServerPlayNetworking.canSend(watcher, NanoPayloads.Soak.TYPE)) {
				ServerPlayNetworking.send(watcher, soak);
			}
		}
		com.jaymospowers.power.nanite.NaniteBody.event("[nanotech] {} soaked {} into their suit: it has {}{}", player.getName().getString(), merge.taken().stream()
			.map(Component::getString).toList(), merge.result().keySet().size(), off != null ? " (" + off.getString() + ")" : "");
	}

	/** Was everything just soaked in armor (so it only works with the suit on)? */
	private static boolean armorOnly(final SuitEnchants.Soaked soaked) {
		for (Holder<net.minecraft.world.item.enchantment.Enchantment> one : soaked.merge().took()) {
			if (SuitEnchants.part(one) != SuitEnchants.Part.ARMOR) {
				return false;
			}
		}
		return true;
	}

	// ------------------------------------------------------------------ switching them on and off (the power wheel)

	/** "Switch this one on (or off)", from the power wheel. */
	public static void toggle(final ServerPlayer player, final Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment, final boolean on) {
		if (!NanoAttachments.get(player).absorbed() || player.isSpectator()) {
			return;
		}
		final java.util.List<Holder<net.minecraft.world.item.enchantment.Enchantment>> made = SuitEnchants.toggle(player, enchantment, on);
		if (made == null) {
			return; // (not in the suit: an old wheel, or someone else's message)
		}
		final ItemEnchantments all = SuitEnchants.of(player);
		final net.minecraft.network.chat.MutableComponent text = net.minecraft.world.item.enchantment.Enchantment.getFullname(enchantment,
			all.getLevel(enchantment)).copy().withStyle(on ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY).append((on ? Txt.t("suit.switched_on", " on") : Txt.t("suit.switched_off", " off"))
			.withStyle(ChatFormatting.WHITE));
		for (int i = 0; i < made.size(); i++) {
			text.append(Component.literal(i == 0 ? " (" : ", ").withStyle(ChatFormatting.GRAY))
				.append(net.minecraft.world.item.enchantment.Enchantment.getFullname(made.get(i), all.getLevel(made.get(i))).copy().withStyle(ChatFormatting.GRAY));
		}
		if (!made.isEmpty()) {
			text.append(Txt.t("suit.others_off_end", " off)").withStyle(ChatFormatting.GRAY));
		}
		player.sendOverlayMessage(text);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.ABSORB, SoundSource.PLAYERS, 0.3F, on ? 1.7F : 1.3F);
		com.jaymospowers.power.nanite.NaniteBody.event("[nanotech] {} switched {} {}{}", player.getName().getString(),
			net.minecraft.world.item.enchantment.Enchantment.getFullname(enchantment, all.getLevel(enchantment)).getString(), on ? "on" : "off",
			made.isEmpty() ? "" : " (" + made.stream().map(one -> one.value().description().getString()).toList() + " off)");
	}

	// ------------------------------------------------------------------ Mending on the hands

	/**
	 * Experience picked up, with Mending switched on on the suit's hands (where tools have to be earned, so the hand copies
	 * the tools and swords you carry, or have inside your nanites): it mends one of those that's worn, two points of wear for each point of experience,
	 * the way Mending does. Returns the experience left over.
	 */
	public static int mend(final ServerPlayer player, final int amount) {
		if (amount <= 0 || !com.jaymospowers.power.nanite.form.EnergyRules.fair(player) || !NanoAttachments.get(player).absorbed()
			|| !NanoAttachments.get(player).feature(NanoFeatures.TOOLS)
			|| SuitEnchants.level(player, SuitEnchants.Part.HANDS, net.minecraft.world.item.enchantment.Enchantments.MENDING) <= 0
			// no mending in a fight, as with armour (Andy's nanite pick F6)
			|| com.jaymospowers.core.ArmourWear.inCombat(player)) {
			return amount;
		}
		final java.util.List<ItemStack> worn = new java.util.ArrayList<>();
		for (int slot = 0; slot < net.minecraft.world.entity.player.Inventory.INVENTORY_SIZE; slot++) {
			final ItemStack stack = player.getInventory().getItem(slot);
			if (stack.isDamaged() && !InsideHand.is(stack) && (stack.is(net.minecraft.tags.ItemTags.PICKAXES) || stack.is(net.minecraft.tags.ItemTags.AXES)
				|| stack.is(net.minecraft.tags.ItemTags.SHOVELS) || stack.is(net.minecraft.tags.ItemTags.HOES) || stack.is(net.minecraft.tags.ItemTags.SWORDS)
				|| stack.is(Items.SHEARS))) {
				worn.add(stack);
			}
		}
		final com.jaymospowers.power.nanite.form.Inside inside = com.jaymospowers.power.nanite.form.Inside.of(player);
		final int out = InsideHand.out(player);
		for (com.jaymospowers.power.nanite.form.InsideKind kind : com.jaymospowers.power.nanite.form.InsideKind.values()) {
			// (one formed in a hand is mended there, by its own Mending)
			if (inside.get(kind).isDamaged() && (out & 1 << kind.ordinal()) == 0) {
				worn.add(inside.get(kind));
			}
		}
		if (worn.isEmpty()) {
			return amount;
		}
		final ItemStack tool = worn.get(player.getRandom().nextInt(worn.size()));
		final int repair = amount * 2;
		final int mended = Math.min(repair, tool.getDamageValue());
		tool.setDamageValue(tool.getDamageValue() - mended);
		if (inside.holds(tool)) {
			InsideServer.touched(player);
		}
		return amount - mended * amount / repair;
	}

	/** Energy for each point of experience Mending turns into energy. */
	public static final float ENERGY_PER_POINT = 2.0F;

	/**
	 * Experience picked up with Mending on the suit's hands, after it has mended what it can: while your energy isn't full,
	 * half of what's left tops it up, {@link #ENERGY_PER_POINT} for each point (Nanotech Body's; Andy's pick u4). In a fight
	 * too: that's where it's spent. Returns the experience left over.
	 */
	public static int mendEnergy(final ServerPlayer player, final int amount) {
		if (amount <= 0 || !EnergyRules.fair(player) || !NanoAttachments.get(player).absorbed()
			|| SuitEnchants.level(player, SuitEnchants.Part.HANDS, net.minecraft.world.item.enchantment.Enchantments.MENDING) <= 0
			|| com.jaymospowers.power.nanite.unbound.Unbound.on(player)) {
			return amount;
		}
		final float energy = NanoAttachments.energy(player);
		final float most = EnergyRules.max(player);
		if (energy >= most) {
			return amount;
		}
		// (an odd point goes one way or the other, so small orbs don't all go to energy)
		final int half = amount / 2 + (amount % 2 == 1 && player.getRandom().nextBoolean() ? 1 : 0);
		final int used = Math.min(half, (int) Math.ceil((most - energy) / ENERGY_PER_POINT));
		NanoAttachments.setEnergy(player, Math.min(most, energy + used * ENERGY_PER_POINT));
		return amount - used;
	}

	// ------------------------------------------------------------------ in and out with the Nanites item

	/** Absorbing Nanites: what they've grown comes with them, and what they carry, and what's on them goes into the suit (what was switched off when they came out stays off). */
	public static void absorbed(final ServerPlayer player, final ItemStack nanites) {
		final Integer grown = nanites.get(NanoItems.UPGRADES);
		if (grown != null) {
			player.setAttached(NanoAttachments.UPGRADES, grown);
		}
		InsideServer.absorbed(player, nanites);
		final ItemEnchantments on = SuitEnchants.of(nanites);
		if (!on.isEmpty()) {
			final SuitEnchants.Soaked soaked = SuitEnchants.soak(player, on, SuitEnchants.offOn(nanites));
			final net.minecraft.network.chat.MutableComponent text = Txt.t("suit.has", "Your suit has %s", SuitEnchants.list(soaked.merge().taken()));
			final Component off = SuitEnchants.leftOffNote(player, soaked.leftOff());
			if (off != null) {
				text.append(Component.literal(". ").withStyle(ChatFormatting.GRAY)).append(off.copy().withStyle(ChatFormatting.GRAY));
			}
			player.sendSystemMessage(text.append(Txt.t("suit.key_puts_it_on", " (%s puts the suit on)", Component.keybind("key.jaymosnanites.suit"))
				.withStyle(ChatFormatting.GRAY)));
		}
	}

	/** Taking your nanites out: the Nanites item, carrying what they've grown, the suit's enchantments, which ones are off too (the suit has none left), and whatever inside them stays with them. */
	public static ItemStack expelled(final ServerPlayer player) {
		final ItemStack nanites = new ItemStack(NanoItems.NANITES);
		final Integer grown = player.removeAttached(NanoAttachments.UPGRADES);
		if (grown != null && grown != 0) {
			nanites.set(NanoItems.UPGRADES, grown);
		}
		final ItemEnchantments enchantments = SuitEnchants.of(player);
		if (!enchantments.isEmpty()) {
			nanites.set(DataComponents.ENCHANTMENTS, enchantments);
			final java.util.List<Holder<net.minecraft.world.item.enchantment.Enchantment>> off = SuitEnchants.off(player);
			if (!off.isEmpty()) {
				nanites.set(NanoItems.SUIT_OFF, java.util.List.copyOf(off));
			}
			SuitEnchants.set(player, ItemEnchantments.EMPTY);
			SuitEnchants.setOff(player, java.util.List.of());
		}
		InsideServer.out(player, nanites);
		return nanites;
	}
}
