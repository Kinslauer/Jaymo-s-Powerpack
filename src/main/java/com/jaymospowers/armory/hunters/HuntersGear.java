package com.jaymospowers.armory.hunters;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.alchemy.toxic.Toxicity;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.tinkering.smeltery.Molten;
import com.jaymospowers.tinkering.smithing.ArmourForging;
import com.jaymospowers.tinkering.smithing.Forging;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ItemLore;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The hunter's armour (Hunter's Road, patch 8, "E4"): what each of the three {@link HunterSet}s gives, by how many of its
 * four pieces are worn (each piece counts, a whole set counts four times):
 * <ul>
 * <li><b>Hunter's leathers</b> (light): quick and quiet. Each piece quickens the step ({@link #LEATHER_SPEED}) and cuts how far
 * mobs notice the wearer ({@link #LEATHER_QUIET}, read by {@code ArmourEase#noticed}). Dodging was the third choice offered; quick
 * and quiet suit a hunter who stalks.</li>
 * <li><b>The alchemist's coat</b>: toxicity room (the harm line of {@link Toxicity} sits {@link #COAT_ROOM} higher a piece),
 * faster drinking of the hunter's brews and flask ({@link #COAT_DRINK} off the drinking time a piece), extra refills (one more
 * slot a bottle of spirit refills for every {@link #COAT_REFILL_PIECES} pieces) and longer brews ({@link #COAT_BREW} longer a
 * piece, monster brews' ten minutes too).</li>
 * <li><b>Hunter's mail</b> (heavy): faster than other heavy armour ({@link #MAIL_SPEED} a piece), harder on monsters (a blow
 * on a monster of Kingdoms' {@code MonsterKinds}, but not people, lands {@link #MAIL_HARM} harder a piece) and it marks monsters
 * under half health, outlined for the wearer alone, from {@link #MAIL_MARK_RANGE} blocks a piece (the client's
 * {@code MailMarkClient}).</li>
 * </ul>
 * The mail is forged at the Smithing Anvil from iron ingots (never a grid recipe); the leathers and the coat are sewn by a tailor
 * (Kingdoms' {@code TailorWear}). Attributes are transient and refreshed every {@link #CHECK_TICKS}.
 */
public final class HuntersGear {
	// ---- tuning (per piece worn) ----
	public static final int CHECK_TICKS = 5;
	/** Iron ingots Kingdoms' knight's barding takes at the Smithing Anvil. */
	public static final int KNIGHT_BARDING_INGOTS = 9;
	/** Leathers: the share of walking speed added, and the share cut off how far mobs notice. */
	public static final double LEATHER_SPEED = 0.025;
	public static final double LEATHER_QUIET = 0.05;
	/** The coat: harm-line room (load units), the share off the time to drink, the share longer a brew works, pieces per extra refill. */
	public static final int COAT_ROOM = 30;
	public static final double COAT_DRINK = 0.10, COAT_BREW = 0.10;
	public static final int COAT_REFILL_PIECES = 2;
	/** Mail: the share of walking speed added, the share more a blow on a monster does, blocks of marking reach, and the health share under which a monster is marked. */
	public static final double MAIL_SPEED = 0.03, MAIL_HARM = 0.04;
	public static final double MAIL_MARK_RANGE = 5.0;
	public static final float MAIL_MARK_HEALTH = 0.5F;
	/** The kinds of monster (Kingdoms' {@code MonsterKinds}) the mail is harder on and marks: everything but people. */
	public static final String[] MONSTER_KINDS = {"dead", "corpse_eaters", "brutes", "beasts", "spirits", "cursed"};

	private static final Identifier LEATHER_SPEED_ID = JaymosPowers.id("hunters_leathers_speed");
	private static final Identifier MAIL_SPEED_ID = JaymosPowers.id("hunters_mail_speed");
	private static final List<Item> ALL = new ArrayList<>();

	private HuntersGear() {
	}

	public static void init() {
		for (HunterSet set : HunterSet.values()) {
			for (int i = 0; i < 4; i++) {
				int slot = i;
				set.pieces[i] = item(set.id + "_" + HunterSet.NAMES[i], p -> p.humanoidArmor(set.material, HunterSet.TYPES[slot]).component(DataComponents.LORE,
					new ItemLore(List.of(Component.translatable("tooltip.jaymospowers.hunters_gear." + set.id).withStyle(ChatFormatting.GRAY)))));
			}
		}
		ResourceKey<CreativeModeTab> tab = ResourceKey.create(Registries.CREATIVE_MODE_TAB, JaymosPowers.id("armory"));
		CreativeModeTabEvents.modifyOutputEvent(tab).register(output -> ALL.forEach(output::accept));
		// the room the coat gives, read by Toxicity's harm line
		Toxicity.ROOM.add(player -> HunterSet.COAT.worn(player) * COAT_ROOM);
		// the mail is hammered out at the Smithing Anvil, for the ingots iron armour takes
		Forging.PROVIDERS.add(HuntersGear::mailForgings);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_TICKS != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				int leathers = player.isSpectator() ? 0 : HunterSet.LEATHERS.worn(player);
				int mail = player.isSpectator() ? 0 : HunterSet.MAIL.worn(player);
				apply(player, Attributes.MOVEMENT_SPEED, LEATHER_SPEED_ID, leathers * LEATHER_SPEED);
				apply(player, Attributes.MOVEMENT_SPEED, MAIL_SPEED_ID, mail * MAIL_SPEED);
			}
		});
	}

	private static Item item(String id, java.util.function.UnaryOperator<Item.Properties> customize) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		Item item = Registry.register(BuiltInRegistries.ITEM, key, new Item(customize.apply(new Item.Properties().setId(key))));
		ALL.add(item);
		return item;
	}

	/** Puts {@code amount} on as a transient modifier (multiplied total), or takes it off when 0; replaced when it changed. */
	private static void apply(Player player, Holder<Attribute> attribute, Identifier id, double amount) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		AttributeModifier have = instance.getModifier(id);
		if (have != null && have.amount() == amount) {
			return;
		}
		if (have != null) {
			instance.removeModifier(id);
		}
		if (amount != 0.0) {
			instance.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	private static List<Forging.Option> mailForgings() {
		List<Forging.Option> out = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			// (armour/<metal>/<piece>: the piece is the blueprint's shape, as for iron armour)
			out.add(new Forging.Option("armour/hunters_mail/" + HunterSet.NAMES[i], new ItemStack(HunterSet.MAIL.pieces[i]),
				Molten.IRON, ArmourForging.INGOTS[i], Forging.hitsFor(ArmourForging.INGOTS[i])));
		}
		// Kingdoms' knight's barding (found by id; nothing to forge without Kingdoms): the most one anvil holds
		Item knight = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymoskingdoms", "knight_barding")).orElse(null);
		if (knight != null) {
			out.add(new Forging.Option("barding/knight_barding/iron", new ItemStack(knight), Molten.IRON, KNIGHT_BARDING_INGOTS,
				Forging.hitsFor(KNIGHT_BARDING_INGOTS)));
		}
		return out;
	}

	// ---- what the sets do ---------------------------------------------------------------------------------------------

	/** What mobs' notice of {@code body} is multiplied by for its leathers (1 with none). */
	public static double noticed(LivingEntity body) {
		return 1.0 - LEATHER_QUIET * HunterSet.LEATHERS.worn(body);
	}

	/** What the time {@code body} takes to drink a brew is multiplied by, for its coat (1 with none). */
	public static float drinkTime(LivingEntity body) {
		return (float) (1.0 - COAT_DRINK * HunterSet.COAT.worn(body));
	}

	/** What the time a brew works is multiplied by, for the drinker's coat (1 with none). */
	public static double brewLonger(LivingEntity body) {
		return 1.0 + COAT_BREW * HunterSet.COAT.worn(body);
	}

	/** The slots one bottle of spirit refills over the usual, for {@code player}'s coat. */
	public static int extraRefills(Player player) {
		return HunterSet.COAT.worn(player) / COAT_REFILL_PIECES;
	}

	/** Whether {@code victim} is a monster (a kind of Kingdoms' {@code MonsterKinds} other than people; false without Kingdoms). */
	public static boolean monster(Entity victim) {
		for (String kind : MONSTER_KINDS) {
			if (Boolean.TRUE.equals(KingdomsCompat.call("MonsterKinds", "is", new Class<?>[] {Entity.class, String.class}, Boolean.FALSE, victim, kind))) {
				return true;
			}
		}
		return false;
	}

	/** What a blow of {@code amount} on {@code victim} becomes: harder, struck by hand by someone in the mail, on a monster. */
	public static float incoming(LivingEntity victim, DamageSource source, float amount) {
		if (amount <= 0.0F || !(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker || attacker == victim) {
			return amount;
		}
		int pieces = HunterSet.MAIL.worn(attacker);
		if (pieces == 0 || !monster(victim)) {
			return amount;
		}
		return amount * (1.0F + (float) (MAIL_HARM * pieces));
	}
}
