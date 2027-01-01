package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.night.vampires.Vampires;
import com.jaymoskingdoms.player.skills.RpgKit;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import org.jspecify.annotations.Nullable;

/**
 * The water and medicine people carry, and their drinking it where you can see (Andy, 2026-12-27: "add water bottles and
 * leather waterskins and other water survival items and medicine to loot pools and MCA inventories. I still never see
 * them with water, or drinking").
 * <ul>
 * <li><b>Carried.</b> A grown villager (MCA's too) has a waterskin in their own pack, filled each morning, often a bottle of
 * clean water, and a dressing or two by their trade ({@link #stock}). One given away or stolen isn't made again for
 * {@link #SKIN_DAYS} days. Settlement folk and illagers, who have no pack, have theirs in their pockets
 * ({@link #pocketed}, from {@link NpcPockets#fill}).</li>
 * <li><b>Drunk.</b> Thirsty ({@link Needs}; anyone whose needs aren't kept, a traveller or a companion, every few minutes),
 * they lift it in the off hand and drink: a sip less in the skin, or an empty bottle. With the skin dry they walk to
 * water ({@link Routines}' drink), drink there and fill it again ({@link #atWater}).</li>
 * </ul>
 * Emberborn, to whom water is steam, and vampires neither carry nor drink it. The water is Jaymo's Kitchen's; without it
 * they carry a plain bottle.
 */
final class PackWater {
	/** How often people near a player are looked at (ticks), and how near (blocks). */
	static final int EVERY = 40;
	static final double NEAR = 32.0;
	/** This thirsty (of 100) they drink from what they carry; a sip takes this much off. */
	static final float SIP_AT = 45F, SIP_QUENCHES = 40F;
	/** Between drinks for one whose needs aren't kept (ticks, least and most). */
	static final int GAP_MIN = 2400, GAP_MAX = 6000;
	/** How long the drink is at their lips: short of an item's own use time, so the prop is never used up in their hand. */
	static final int DRINK_TICKS = 28;
	/** Days before a waterskin given away or stolen is replaced. */
	static final long SKIN_DAYS = 3L;
	/** The chance each morning of a bottle of clean water, when they've none, and of medicine: a townsman's, a guard's (a healer always). */
	static final float BOTTLE_CHANCE = 0.5F, MEDICINE_CHANCE = 0.4F, GUARD_MEDICINE_CHANCE = 0.9F;
	/** Pockets: the chance of a bottle, of a filled skin on one with no pack, and of medicine. */
	static final float POCKET_BOTTLE = 0.45F, POCKET_SKIN = 0.55F, POCKET_MEDICINE = 0.25F;

	static final String LEATHER = "waterskin_leather", JUG = "clay_jug", FLASK = "bladder_flask";

	private static final List<NpcPockets.Thing> TOWN_MEDICINE = List.of(new NpcPockets.Thing(StoryMeds.CLEAN_RAG, 1, 2),
		new NpcPockets.Thing(StoryMeds.GRASS, 1, 2), new NpcPockets.Thing(StoryMeds.BANDAGE, 1, 1), new NpcPockets.Thing(StoryMeds.YARROW, 1, 1),
		new NpcPockets.Thing(StoryMeds.WILLOW, 1, 1));
	private static final List<NpcPockets.Thing> GUARD_MEDICINE = List.of(new NpcPockets.Thing(StoryMeds.BANDAGE, 1, 2),
		new NpcPockets.Thing(StoryMeds.CLEAN_RAG, 1, 2), new NpcPockets.Thing(StoryMeds.SPLINT, 1, 1));
	private static final List<NpcPockets.Thing> HEALER_MEDICINE = List.of(new NpcPockets.Thing(StoryMeds.YARROW, 1, 2),
		new NpcPockets.Thing(StoryMeds.KNITBONE, 1, 1), new NpcPockets.Thing(StoryMeds.SALVE, 1, 1), new NpcPockets.Thing(StoryMeds.GARLIC, 1, 1),
		new NpcPockets.Thing(StoryMeds.WILLOW, 1, 1), new NpcPockets.Thing(StoryMeds.SPLINT, 1, 1), new NpcPockets.Thing(StoryMeds.POPPY, 1, 1));
	private static final List<NpcPockets.Thing> CAMP_MEDICINE = List.of(new NpcPockets.Thing(StoryMeds.RAG, 1, 2),
		new NpcPockets.Thing(StoryMeds.GRASS, 1, 2));

	/** The day a villager's pack was last seen to, and the day they were last given a waterskin. Saved. */
	static final AttachmentType<Long> STOCKED = AttachmentRegistry.create(JaymosKingdoms.id("pack_water_day"),
		builder -> builder.persistent(Codec.LONG));
	static final AttachmentType<Long> SKIN_GIVEN = AttachmentRegistry.create(JaymosKingdoms.id("pack_waterskin_day"),
		builder -> builder.persistent(Codec.LONG));

	/** One drinking just now; {@code own}: from what they carry, which goes down when they finish. */
	private record Sip(Mob who, long since, boolean own) {
	}

	/** Where something is on someone: a slot of a villager's pack, or of anyone's pockets. */
	private record Place(boolean pocket, int slot, ItemStack stack) {
	}

	private static final Map<UUID, Sip> SIPPING = new HashMap<>();
	/** One whose needs aren't kept → when they next drink (game time). */
	private static final Map<UUID, Long> NEXT = new HashMap<>();

	private PackWater() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(PackWater::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SIPPING.clear();
			NEXT.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (!SIPPING.isEmpty()) {
			for (Iterator<Sip> it = SIPPING.values().iterator(); it.hasNext();) {
				if (!goOn(it.next())) {
					it.remove();
				}
			}
		}
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) {
				continue;
			}
			ServerLevel level = player.level();
			for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(NEAR), PackWater::drinks)) {
				if (m instanceof Villager v) {
					stock(level, v);
				}
				if (thirsty(level, m) && free(m)) {
					drink(level, m);
				}
			}
		}
		long now = server.overworld().getGameTime();
		NEXT.values().removeIf(at -> now - at > GAP_MAX);
	}

	/** Whether {@code m} carries and drinks water at all. */
	static boolean drinks(Mob m) {
		return m.isAlive() && NpcPockets.has(m) && !Vampires.isVampire(m) && VillagerHeritage.of(m) != Heritage.Kind.EMBERBORN;
	}

	private static boolean thirsty(ServerLevel level, Mob m) {
		if (m instanceof Villager v && Needs.kept(v)) {
			return Needs.get(v, Needs.Need.THIRST) >= SIP_AT;
		}
		long now = level.getGameTime();
		Long at = NEXT.get(m.getUUID());
		if (at == null) {
			// (first seen: somewhere in their wait, so a crowd doesn't drink as one)
			NEXT.put(m.getUUID(), now + m.getRandom().nextInt(GAP_MAX));
			return false;
		}
		return now >= at;
	}

	/** Nothing keeps {@code m} from lifting a drink: up, unhurt, not fighting, tending or using something. */
	private static boolean free(Mob m) {
		return !SIPPING.containsKey(m.getUUID()) && !m.isSleeping() && !m.isNoAi() && !m.isUsingItem() && m.hurtTime == 0 && m.getTarget() == null
			&& Comrades.target(m) == null && !Downed.isDowned(m) && !Downed.helping(m) && !(m instanceof Villager v && McaCompat.panicking(v));
	}

	// ---- drinking ------------------------------------------------------------------------------------------------------

	/** {@code m} lifts what they carry and drinks. False if they've no water on them. */
	static boolean drink(ServerLevel level, Mob m) {
		Place water = water(level, m);
		if (water == null) {
			return false;
		}
		if (!lift(level, m, water.stack, true)) {
			// (a shield or a light in that hand: a quick pull at it, nothing shown)
			gulp(level, m);
			swallowed(level, m);
		}
		return true;
	}

	/**
	 * {@code v} drinks at a well, a barrel or the like ({@link Routines}): from their waterskin, filled there if the water is
	 * {@code clean}, else from their hands.
	 */
	static void atWater(ServerLevel level, Villager v, boolean clean) {
		Place skin = place(level, v, KitchenCompat::waterskin);
		if (skin != null && clean) {
			ItemStack full = KitchenCompat.filledWaterskin(BuiltInRegistries.ITEM.getKey(skin.stack.getItem()).getPath());
			if (!full.isEmpty()) {
				put(v, skin, full);
				level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 0.5F, 0.8F);
				if (free(v) && lift(level, v, full, false)) {
					return;
				}
			}
		}
		gulp(level, v);
	}

	private static void gulp(ServerLevel level, Mob m) {
		m.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.NEUTRAL, 0.5F, 1.0F);
	}

	/** Brings a likeness of {@code what} to {@code m}'s lips in a free off hand (the drinking sounds are the item's own). */
	private static boolean lift(ServerLevel level, Mob m, ItemStack what, boolean own) {
		if (!HandProps.hold(m, what.copyWithCount(1))) {
			return false;
		}
		m.startUsingItem(InteractionHand.OFF_HAND);
		SIPPING.put(m.getUUID(), new Sip(m, level.getGameTime(), own));
		return true;
	}

	/** One tick of a drink; false once it's over: drunk, or broken off by a blow or a fight with nothing drunk. */
	private static boolean goOn(Sip sip) {
		Mob m = sip.who;
		boolean held = m.isAlive() && !m.isRemoved() && HandProps.prop(m.getItemBySlot(EquipmentSlot.OFFHAND));
		boolean broken = !held || m.hurtTime > 0 || Downed.isDowned(m) || m.getTarget() != null;
		if (!broken && m.level().getGameTime() - sip.since < DRINK_TICKS) {
			return true;
		}
		if (held) {
			m.stopUsingItem();
			HandProps.drop(m);
		}
		if (!broken && sip.own && m.level() instanceof ServerLevel level) {
			swallowed(level, m);
		}
		return false;
	}

	/** The water is down: a sip less in their skin, or a bottle emptied, and their thirst with it. */
	private static void swallowed(ServerLevel level, Mob m) {
		NEXT.put(m.getUUID(), level.getGameTime() + GAP_MIN + m.getRandom().nextInt(GAP_MAX - GAP_MIN));
		Place water = water(level, m);
		if (water == null) {
			// (lifted from their pocket meanwhile)
			return;
		}
		ItemStack left = water.stack.copy();
		if (KitchenCompat.waterskinSips(left) > 0) {
			KitchenCompat.sipWaterskin(left);
			put(m, water, left);
		} else {
			left.shrink(1);
			put(m, water, left);
			ItemStack glass = new ItemStack(Items.GLASS_BOTTLE);
			if (m instanceof Villager v) {
				v.getInventory().addItem(glass);
			} else {
				NpcPockets.give(level, m, glass);
			}
		}
		if (m instanceof Villager v) {
			Needs.sipped(v, SIP_QUENCHES);
		}
	}

	// ---- what's on them ------------------------------------------------------------------------------------------------

	/** The water {@code m} would drink: their skin first, then a bottle; null if none. */
	private static @Nullable Place water(ServerLevel level, Mob m) {
		Place skin = place(level, m, s -> KitchenCompat.waterskinSips(s) > 0);
		return skin != null ? skin : place(level, m, PackWater::bottled);
	}

	/** A bottle of water: Kitchen's clean water, or a plain one. */
	static boolean bottled(ItemStack stack) {
		if (KitchenCompat.cleanWater(stack)) {
			return true;
		}
		PotionContents contents = stack.is(Items.POTION) ? stack.get(DataComponents.POTION_CONTENTS) : null;
		return contents != null && contents.is(Potions.WATER);
	}

	private static @Nullable Place place(ServerLevel level, Mob m, java.util.function.Predicate<ItemStack> wanted) {
		if (m instanceof Villager v) {
			SimpleContainer pack = v.getInventory();
			for (int i = 0; i < pack.getContainerSize(); i++) {
				if (!pack.getItem(i).isEmpty() && wanted.test(pack.getItem(i))) {
					return new Place(false, i, pack.getItem(i));
				}
			}
		}
		List<ItemStack> pockets = NpcPockets.pockets(level, m);
		for (int i = 0; i < pockets.size(); i++) {
			// (what a player slipped in their pocket is the player's business)
			if (!pockets.get(i).isEmpty() && !NpcPockets.slipped(m, i) && wanted.test(pockets.get(i))) {
				return new Place(true, i, pockets.get(i));
			}
		}
		return null;
	}

	private static void put(Mob m, Place at, ItemStack stack) {
		if (at.pocket) {
			NpcPockets.set(m, at.slot, stack);
		} else if (m instanceof Villager v) {
			v.getInventory().setItem(at.slot, stack);
		}
	}

	/** Once a day: {@code v}'s waterskin filled (or a first one, or one in place of a lost one), a bottle, and medicine. */
	static void stock(ServerLevel level, Villager v) {
		long day = level.getOverworldClockTime() / 24000L;
		Long last = v.getAttached(STOCKED);
		if (last != null && last == day || Downed.isDowned(v)) {
			return;
		}
		v.setAttached(STOCKED, day);
		RandomSource random = v.getRandom();
		SimpleContainer pack = v.getInventory();
		Place skin = place(level, v, KitchenCompat::waterskin);
		if (skin != null) {
			ItemStack full = KitchenCompat.filledWaterskin(BuiltInRegistries.ITEM.getKey(skin.stack.getItem()).getPath());
			if (!full.isEmpty()) {
				put(v, skin, full);
			}
		} else {
			Long given = v.getAttached(SKIN_GIVEN);
			if (given == null || day < given || day - given >= SKIN_DAYS) {
				ItemStack fresh = skin(v, random);
				if (!fresh.isEmpty() && pack.canAddItem(fresh)) {
					pack.addItem(fresh);
					v.setAttached(SKIN_GIVEN, day);
				}
			}
		}
		if (random.nextFloat() < BOTTLE_CHANCE && !pack.hasAnyMatching(PackWater::bottled)) {
			add(pack, bottle(1 + random.nextInt(2)));
		}
		boolean healer = healer(v);
		if (!pack.hasAnyMatching(PackWater::medicine)
			&& random.nextFloat() < (healer ? 1F : Downed.isGuard(v) ? GUARD_MEDICINE_CHANCE : MEDICINE_CHANCE)) {
			if (healer) {
				add(pack, roll(new NpcPockets.Thing(StoryMeds.BANDAGE, 1, 3), random));
				add(pack, medicine(v, random));
			}
			add(pack, medicine(v, random));
		}
	}

	/** What {@link NpcPockets#fill} puts in {@code m}'s pockets of water and medicine: a skin only for one with no pack of their own. */
	static List<ItemStack> pocketed(Mob m, RandomSource random) {
		List<ItemStack> out = new ArrayList<>();
		if (drinks(m)) {
			if (!(m instanceof Villager) && random.nextFloat() < POCKET_SKIN) {
				out.add(skin(m, random));
			} else if (random.nextFloat() < POCKET_BOTTLE) {
				out.add(bottle(1));
			}
		}
		if (random.nextFloat() < POCKET_MEDICINE) {
			out.add(medicine(m, random));
		}
		out.removeIf(ItemStack::isEmpty);
		return out;
	}

	private static void add(SimpleContainer pack, ItemStack stack) {
		if (!stack.isEmpty() && pack.canAddItem(stack)) {
			pack.addItem(stack);
		}
	}

	/** A filled waterskin: leather for most, a jug now and then in a town, often a bladder in a camp. */
	private static ItemStack skin(Mob m, RandomSource random) {
		String kind = camp(m) ? random.nextInt(5) < 2 ? FLASK : LEATHER : random.nextInt(8) == 0 && !Downed.isGuard(m) ? JUG : LEATHER;
		return KitchenCompat.filledWaterskin(kind);
	}

	/** Clean water, bottled (a plain water bottle, one only, without Kitchen). */
	static ItemStack bottle(int count) {
		return RpgKit.item(KitchenCompat.MOD + ":clean_water").map(item -> new ItemStack(item, count))
			.orElseGet(() -> PotionContents.createItemStack(Items.POTION, Potions.WATER));
	}

	private static ItemStack medicine(Mob m, RandomSource random) {
		List<NpcPockets.Thing> from = camp(m) ? CAMP_MEDICINE : healer(m) ? HEALER_MEDICINE : Downed.isGuard(m) ? GUARD_MEDICINE : TOWN_MEDICINE;
		return roll(from.get(random.nextInt(from.size())), random);
	}

	static ItemStack roll(NpcPockets.Thing thing, RandomSource random) {
		return RpgKit.item(thing.id()).map(item -> new ItemStack(item, thing.least() + random.nextInt(thing.most() - thing.least() + 1)))
			.orElse(ItemStack.EMPTY);
	}

	/** Whether {@code stack} is any of the medicines people carry. */
	static boolean medicine(ItemStack stack) {
		String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
		for (List<NpcPockets.Thing> list : List.of(TOWN_MEDICINE, GUARD_MEDICINE, HEALER_MEDICINE, CAMP_MEDICINE)) {
			for (NpcPockets.Thing thing : list) {
				if (thing.id().equals(id)) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean camp(Mob m) {
		return m instanceof AbstractIllager || Barbarians.isCampVillager(m)
			|| m instanceof Folk f && f.combatant() && f.role() != Folk.GUARD && f.role() != Folk.ARCHER;
	}

	private static boolean healer(Mob m) {
		if (!(m instanceof Villager v)) {
			return false;
		}
		String job = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		return job.equals("cleric") || job.equals("herbalist");
	}
}
