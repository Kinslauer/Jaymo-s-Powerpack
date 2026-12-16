package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-15): why she fell "could give you access to a quest to help her finish her job, or to do other actions revolving
 * around the city". His picks r7 and r10: what someone tells you got them down is something you can do something about.
 * <ul>
 * <li>Worked themselves off their feet: finish today's work for them, the goods of their own trade brought to them (r10).</li>
 * <li>Hungry: bread. Thirsty or felled by the heat: clean water. Sick: what the cleric sells for it.</li>
 * <li>Jumped on the road: the robbers are still near, with the purse. Down them and they drop it; come back and the traveller
 * has been waiting.</li>
 * </ul>
 * In a town these are real quests ({@link Quests}, kind GATHER, template {@code cause.<what>}): in your log, handed in to
 * them, paid. Brought what they needed, they eat or drink it ({@link #handedIn}).
 */
public final class CauseErrands {
	/** What can be done: their work, food, water, a remedy; the robbers. */
	public static final String WORK = "work", FOOD = "food", WATER = "water", REMEDY = "remedy", ROBBERS = "robbers";
	static final String TEMPLATE = "cause.";
	/** Where robbers are from the traveller (blocks), and how many. */
	static final int ROBBERS_MIN = 22, ROBBERS_MAX = 40, ROBBER_COUNT = 2;
	/** A robber's tag (with the traveller's UUID after it). */
	static final String ROBBER_TAG = "jk_robber";
	/** What an errand pays: copper bits, hearts, the town's good name. */
	static final int PAY_BITS = 6, HEARTS = 2, REPUTATION = 2;
	/** A trade's work, brought (item id, how many), by the profession's path; anything else fetches firewood. */
	static final Map<String, String> TRADE = Map.ofEntries(
		Map.entry("farmer", "minecraft:wheat*12"), Map.entry("fisherman", "minecraft:cod*6"), Map.entry("shepherd", "minecraft:white_wool*6"),
		Map.entry("fletcher", "minecraft:stick*16"), Map.entry("librarian", "minecraft:paper*8"), Map.entry("cartographer", "minecraft:paper*8"),
		Map.entry("cleric", "minecraft:glass_bottle*4"), Map.entry("armorer", "minecraft:coal*8"), Map.entry("weaponsmith", "minecraft:coal*8"),
		Map.entry("toolsmith", "minecraft:coal*8"), Map.entry("butcher", "minecraft:porkchop*4"), Map.entry("leatherworker", "minecraft:leather*4"),
		Map.entry("mason", "minecraft:cobblestone*24"), Map.entry("guard", "minecraft:arrow*12"), Map.entry("archer", "minecraft:arrow*12"));
	static final String FIREWOOD = "minecraft:oak_log*8";
	/** What the thirsty and the overheated are brought, and what if the Kitchen isn't here. */
	static final String CLEAN_WATER = "jaymoskitchen:clean_water*2", MELON = "minecraft:melon_slice*6";
	/** What the sick are brought, and what if Powers isn't here. */
	static final String LEECHES = "jaymospowers:leeches*1", HONEY = "minecraft:honey_bottle*2";
	static final String FOOD_ITEM = "minecraft:bread*3";

	/** What the robbers took off the traveller: four copper bits' worth (thousandths of a coin), on the first of them. */
	static final long TAKEN = com.jaymoskingdoms.money.Money.worth(1);
	/** Robbers killed (their UUIDs); downed ones are seen as they lie. */
	private static final Set<UUID> FELLED = new HashSet<>();
	/** What each robber carries of the traveller's, dropped where they go down or die. */
	private static final Map<UUID, List<ItemStack>> LOOT = new java.util.HashMap<>();

	private CauseErrands() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (robber(entity)) {
				FELLED.add(entity.getUUID());
				if (entity.level() instanceof ServerLevel level) {
					drop(level, entity);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
			FELLED.clear();
			LOOT.clear();
		});
	}

	private static boolean robber(Entity e) {
		for (String tag : e.entityTags()) {
			if (tag.startsWith(ROBBER_TAG)) {
				return true;
			}
		}
		return false;
	}

	/** What {@code who}, down from {@code cause}, could have you do about it, or null. */
	static @Nullable String of(LivingEntity who, DownCauses.Cause cause, boolean traveller) {
		if (!(who.level() instanceof ServerLevel level)) {
			return null;
		}
		if (cause == DownCauses.Cause.JUMPED) {
			return DownCauses.inTown(who) ? null : ROBBERS;
		}
		if (traveller || Quests.settlement(level, who) == null) {
			// (a quest is the town's: one passing through has nobody to bring it to)
			return null;
		}
		return switch (cause) {
			case OVERWORK -> who instanceof Villager v && !v.getVillagerData().profession().is(VillagerProfession.NONE)
				&& !v.getVillagerData().profession().is(VillagerProfession.NITWIT) ? WORK : null;
			case HUNGER -> FOOD;
			case THIRST, HEAT -> WATER;
			case SICK -> REMEDY;
			default -> null;
		};
	}

	/** {@code player} said they'd help {@code t}'s speaker with {@code what}: the quest is theirs, or the robbers are out. Whether it could be. */
	static boolean take(ServerPlayer player, TalkThreads.Thread t, String what) {
		if (!(t.who.level() instanceof ServerLevel level)) {
			return false;
		}
		if (what.equals(ROBBERS)) {
			return robbers(level, player, t);
		}
		Faction f = Quests.settlement(level, t.who);
		if (f == null) {
			return false;
		}
		String job = job(t.who);
		String spec = spec(t.who, what);
		if (spec == null) {
			return false;
		}
		String item = spec.substring(0, spec.indexOf('*'));
		int count = Integer.parseInt(spec.substring(spec.indexOf('*') + 1));
		String template = TEMPLATE + what;
		Quest.Giver giver = new Quest.Giver(t.who.getUUID(), t.who.getName().getString(), f.id(), false, job);
		Quest.Objective o = new Quest.Objective(item, count, 0, Optional.empty(), Optional.empty(), "", f.name(), false);
		Quest.Reward r = new Quest.Reward(0, List.of(), Optional.empty(), Optional.empty(), HEARTS, REPUTATION, 0, PAY_BITS);
		Quest q = new Quest(UUID.randomUUID().toString(), Quest.GATHER, template, giver, o, r, 0L);
		Quests.offerNow(level, t.who, q);
		Quests.acceptQuietly(level, player, t.who, q.id());
		return Quests.quest(player, q.id()) != null;
	}

	private static String job(LivingEntity who) {
		return who instanceof Villager v ? BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath() : "";
	}

	/** What {@code who} would have brought for {@code what}, as {@code item id*count}; null for the robbers. */
	static @Nullable String spec(LivingEntity who, String what) {
		return switch (what) {
			case WORK -> TRADE.getOrDefault(job(who), FIREWOOD);
			case FOOD -> FOOD_ITEM;
			case WATER -> known(CLEAN_WATER) ? CLEAN_WATER : MELON;
			case REMEDY -> known(LEECHES) ? LEECHES : HONEY;
			default -> null;
		};
	}

	/** {@code spec} in words: "12 Wheat". */
	static Component named(@Nullable String spec) {
		if (spec == null) {
			return Component.empty();
		}
		Identifier id = Identifier.tryParse(spec.substring(0, spec.indexOf('*')));
		Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
		return Component.translatable("talk_thread.jaymoskingdoms.rescue.count", spec.substring(spec.indexOf('*') + 1), new ItemStack(item).getHoverName());
	}

	private static boolean known(String spec) {
		Identifier id = Identifier.tryParse(spec.substring(0, spec.indexOf('*')));
		Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
		return item != null && item != Items.AIR;
	}

	/** (From {@code Quests}, on a quest handed in) What was brought for a cause: the hungry eat, the thirsty drink. */
	static void handedIn(@Nullable LivingEntity giver, Quest q) {
		if (!(giver instanceof Villager v) || !q.template().startsWith(TEMPLATE)) {
			return;
		}
		String what = q.template().substring(TEMPLATE.length());
		if (what.equals(FOOD)) {
			Needs.fed(v);
		} else if (what.equals(WATER)) {
			Needs.drank(v);
		}
	}

	// ---- robbers ------------------------------------------------------------------------------------------------------

	/**
	 * (Pick r8, Andy: "jumped" only away from towns) The ones who jumped {@code t}'s traveller, close by still, the purse on the
	 * first of them. The traveller waits for you; down them and the purse drops where they lie.
	 */
	private static boolean robbers(ServerLevel level, ServerPlayer player, TalkThreads.Thread t) {
		List<ItemStack> purse = com.jaymoskingdoms.money.Money.stacks(level, t.who.blockPosition(), TAKEN);
		List<UUID> band = new ArrayList<>();
		BlockPos spot = Moments.open(level, t.who.blockPosition(), ROBBERS_MIN, ROBBERS_MAX, 1);
		if (spot == null) {
			return false;
		}
		for (int i = 0; i < ROBBER_COUNT; i++) {
			BlockPos at = i == 0 ? spot : Construction.standable(level, spot.offset(level.getRandom().nextInt(5) - 2, 0, level.getRandom().nextInt(5) - 2), 3);
			Pillager robber = EntityTypes.PILLAGER.create(level, EntitySpawnReason.EVENT);
			if (robber == null) {
				continue;
			}
			robber.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
			robber.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
			robber.setPersistenceRequired();
			robber.addTag(ROBBER_TAG + ":" + t.who.getUUID());
			// (no banner: robbers, not a raid; a blade for close work)
			robber.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			robber.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(i == 0 ? Items.IRON_SWORD : Items.CROSSBOW));
			if (i == 0 && !purse.isEmpty()) {
				robber.setItemSlot(EquipmentSlot.OFFHAND, purse.getFirst().copyWithCount(1));
				robber.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
				LOOT.put(robber.getUUID(), purse);
			}
			robber.setTarget(player);
			level.addFreshEntity(robber);
			band.add(robber.getUUID());
		}
		if (band.isEmpty()) {
			return false;
		}
		t.data.put("robbers", band);
		// (they go when it's over, however it ends)
		t.after(() -> {
			for (UUID id : band) {
				if (level.getEntity(id) instanceof LivingEntity r && r.isAlive() && !Downed.isDowned(r)) {
					r.discard();
				}
			}
		});
		return true;
	}

	/** Whether {@code t}'s robbers are all down or dead; what they took drops from the one who had it as they go down. */
	static boolean robbersDealt(TalkThreads.Thread t) {
		List<UUID> band = t.get("robbers");
		if (band == null || !(t.who.level() instanceof ServerLevel level)) {
			return true;
		}
		boolean all = true;
		for (UUID id : band) {
			Entity e = level.getEntity(id);
			boolean down = FELLED.contains(id) || e instanceof LivingEntity r && (!r.isAlive() || Downed.isDowned(r));
			if (down && e != null) {
				drop(level, e);
			}
			all &= down;
		}
		return all;
	}

	/** What {@code robber} took, on the ground where they lie (once). */
	private static void drop(ServerLevel level, Entity robber) {
		List<ItemStack> loot = LOOT.remove(robber.getUUID());
		if (loot == null) {
			return;
		}
		if (robber instanceof LivingEntity r) {
			r.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
		for (ItemStack s : loot) {
			ItemEntity item = new ItemEntity(level, robber.getX(), robber.getY() + 0.5, robber.getZ(), s.copy());
			item.setDefaultPickUpDelay();
			level.addFreshEntity(item);
		}
	}
}
