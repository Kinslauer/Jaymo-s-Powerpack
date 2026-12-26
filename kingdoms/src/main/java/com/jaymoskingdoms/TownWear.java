package com.jaymoskingdoms;

import com.jaymoskingdoms.seas.Mohknee;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * theblackchimera's clothes on the townsfolk (Andy's armour picks, 2026-12-26), over the everyday dress of the harness
 * ({@link Everyday}):
 * <ul>
 * <li><b>Everywhere:</b> a cloak in cold lands and in the rain, and a tunic or a hooded cowl any day on a few.</li>
 * <li><b>The Blossom lands:</b> a straw hat and a ronin's robe on wet days and in the fields, and the straw cape in the rain.</li>
 * <li><b>Those who went to Mohknee</b> and tell of it gladly ({@link MohkneeTravellers}) keep the traveller's robe and hat, as
 * do that land's own pedlars and caravan folk.</li>
 * <li><b>A Blossom court:</b> some of its courtiers stand behind a noh mask.</li>
 * </ul>
 * The same person always dresses the same for the same weather. Each piece is marked ({@link #MARK}): what was put on for the
 * rain comes off after it, only bare places are dressed, and a piece somebody took is not given again ({@link #TAG}).
 */
final class TownWear {
	/** How often (ticks) the villagers round each player are looked at, and how far. */
	static final int SWEEP = 100;
	static final double SWEEP_RANGE = 48.0;
	/** On a piece of ours, and on a villager for each place we have filled. */
	static final String MARK = "jaymoskingdoms_town_wear", TAG = "jaymoskingdoms.town_wear.";
	/** Shares of the townsfolk: a cloak in the cold or the rain, a tunic, a cowl; in the Blossom lands a straw hat, a robe, a straw cape. */
	static final float CLOAK_SHARE = 0.45F, TUNIC_SHARE = 0.2F, COWL_SHARE = 0.12F, HAT_SHARE = 0.75F, ROBE_SHARE = 0.4F, CAPE_SHARE = 0.55F;
	/** One courtier in this many of a Blossom court has a mask on. */
	static final int MASK_ONE_IN = 2;
	/** The end of the day's work in the fields (time of day). */
	private static final long FIELDS_TO = 12000L;
	private static final Set<Climate> COLD = EnumSet.of(Climate.TAIGA, Climate.SNOWY),
		HOT = EnumSet.of(Climate.SAVANNA, Climate.DESERT, Climate.BADLANDS, Climate.JUNGLE);
	static final List<String> HATS = List.of("roningasa", "toroigasa", "sandogasa"),
		ROBES = List.of("ronin_attire_blue", "ronin_attire_dark_gray", "ronin_attire_grey", "ronin_attire_green", "ronin_attire_pale", "ronin_attire_crimson"),
		CLOAKS = List.of("cloak_brown", "cloak_gray", "cloak_green", "cloak_blue", "cloak_red", "cloak_light_gray", "cloak_black");
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	/** The day a villager dresses for. */
	record Day(boolean blossom, boolean rain, boolean cold, boolean hot, boolean fields, boolean traveller) {
	}

	private TownWear() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % SWEEP == SWEEP / 2) {
				for (ServerLevel level : server.getAllLevels()) {
					sweep(level);
				}
			}
		});
	}

	private static void sweep(ServerLevel level) {
		List<Villager> seen = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(SWEEP_RANGE), TownWear::townsfolk)) {
				if (!seen.contains(v)) {
					seen.add(v);
				}
			}
		}
		for (Villager v : seen) {
			dress(v, day(level, v));
		}
	}

	/** A grown villager who dresses themselves: no guard, ruler, fighter or camp's, nobody downed or disguised, nor a trader dressed for the road. */
	private static boolean townsfolk(Villager v) {
		return v.isAlive() && !v.isBaby() && !Downed.isGuard(v) && !Downed.isDowned(v) && !Rulers.is(v) && !Everyday.fighterOrCamp(v) && !CourtLife.courtier(v)
			&& !v.entityTags().contains(RoadTraders.TAG) && v.getAttached(com.jaymoskingdoms.dragons.Disguises.DISGUISE) == null;
	}

	/** {@code who} is in the Blossom lands: among cherry trees, or anywhere on Mohknee. */
	static boolean blossom(ServerLevel level, LivingEntity who) {
		return Climate.at(level, who.blockPosition()) == Climate.CHERRY || Mohknee.on(level, who.blockPosition());
	}

	private static Day day(ServerLevel level, Villager v) {
		BlockPos at = v.blockPosition();
		Climate climate = Climate.at(level, at);
		// (under a roof it is still a wet day)
		boolean rain = level.isRaining() && level.isRainingAt(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at));
		boolean farmer = BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath().equals("farmer");
		return new Day(blossom(level, v), rain, COLD.contains(climate), HOT.contains(climate), farmer && Royals.timeOfDay(level) < FIELDS_TO,
			MohkneeTravellers.went(level, v) && !MohkneeTravellers.secretive(v));
	}

	/** What the person of {@code h} has on for {@code day} in {@code slot}, by name, or null for nothing of ours. */
	static @Nullable String wants(long h, Day day, EquipmentSlot slot) {
		if (day.traveller()) {
			return traveller(h, slot);
		}
		if (day.blossom()) {
			boolean out = day.rain() || day.fields();
			return switch (slot) {
				case HEAD -> out && unit(h, 0) < HAT_SHARE ? pick(HATS, h >>> 40) : null;
				case CHEST -> out && unit(h, 10) < ROBE_SHARE ? pick(ROBES, h >>> 44) : null;
				case FEET -> day.rain() && unit(h, 20) < CAPE_SHARE ? "ronin_mino" : null;
				default -> null;
			};
		}
		return switch (slot) {
			case HEAD -> !day.hot() && unit(h, 0) < COWL_SHARE ? "hooded_cowl" : null;
			case CHEST -> unit(h, 10) < TUNIC_SHARE ? "tunic" : null;
			case FEET -> (day.rain() || day.cold()) && unit(h, 20) < CLOAK_SHARE ? pick(CLOAKS, h >>> 40) : null;
			default -> null;
		};
	}

	private static @Nullable String traveller(long h, EquipmentSlot slot) {
		return switch (slot) {
			case HEAD -> pick(HATS, h >>> 40);
			case CHEST -> "travellers_robe";
			case LEGS -> "travellers_leggings";
			default -> null;
		};
	}

	/** Puts on {@code v} what {@code day} asks for, and takes off what it no longer does. */
	static void dress(Mob v, Day day) {
		long h = hash(v);
		for (EquipmentSlot slot : SLOTS) {
			ItemStack worn = v.getItemBySlot(slot);
			boolean ours = ours(worn);
			String tag = TAG + slot.getName(), want = wants(h, day, slot);
			if (!ours && (!worn.isEmpty() || want == null || v.entityTags().contains(tag))) {
				continue;
			}
			// (one cloak, one hood)
			if (slot == EquipmentSlot.FEET && want != null && !Harness.get(v, Harness.Slot.OVER).isEmpty()
				|| slot == EquipmentSlot.HEAD && want != null && !Harness.get(v, Harness.Slot.HOOD).isEmpty()) {
				want = null;
			}
			ItemStack next = want == null ? ItemStack.EMPTY : BlossomArmour.piece(want);
			if (next.isEmpty() ? !ours : worn.is(next.getItem())) {
				continue;
			}
			put(v, slot, next);
		}
	}

	private static void put(Mob v, EquipmentSlot slot, ItemStack stack) {
		String tag = TAG + slot.getName();
		if (stack.isEmpty()) {
			v.setItemSlot(slot, ItemStack.EMPTY);
			v.removeTag(tag);
		} else if (SeaBodies.fits(v, slot, stack)) {
			CompoundTag mark = new CompoundTag();
			mark.putBoolean(MARK, true);
			CustomData.set(DataComponents.CUSTOM_DATA, stack, mark);
			v.setItemSlot(slot, stack);
			v.setDropChance(slot, 0.0F);
			v.addTag(tag);
		}
	}

	/** {@code stack} is a piece put on a villager here. */
	static boolean ours(ItemStack stack) {
		return !stack.isEmpty() && stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getBooleanOr(MARK, false);
	}

	// ---- the road and the court ----------------------------------------------------------------------------------------

	/** {@code man}, a trader or a caravan's man of Mohknee, in the traveller's robe and a straw hat. */
	static void traveller(Mob man) {
		for (EquipmentSlot slot : SLOTS) {
			String name = traveller(hash(man), slot);
			if (name != null && man.getItemBySlot(slot).isEmpty()) {
				put(man, slot, BlossomArmour.piece(name));
			}
		}
	}

	/** {@code v} joins the court of {@code f}: in a Blossom realm's, one in {@link #MASK_ONE_IN} behind a noh mask. */
	static void court(ServerLevel level, Faction f, Villager v) {
		ItemStack feet = v.getItemBySlot(EquipmentSlot.FEET);
		if (BlossomVillages.blossom(level, f) && Math.floorMod(hash(v) >>> 50, MASK_ONE_IN) == 0
			&& (ours(feet) || feet.isEmpty() && !v.entityTags().contains(TAG + EquipmentSlot.FEET.getName()))) {
			put(v, EquipmentSlot.FEET, BlossomArmour.piece("noh_mask"));
		}
	}

	/** {@code v} leaves court, and takes the mask off. */
	static void unmask(Villager v) {
		ItemStack feet = v.getItemBySlot(EquipmentSlot.FEET);
		if (ours(feet) && feet.is(BlossomArmour.piece("noh_mask").getItem())) {
			put(v, EquipmentSlot.FEET, ItemStack.EMPTY);
		}
	}

	// ---- who wears what ------------------------------------------------------------------------------------------------

	private static long hash(LivingEntity v) {
		long z = v.getUUID().getLeastSignificantBits() ^ v.getUUID().getMostSignificantBits() ^ 0x5851F42D4C957F2DL;
		z = (z ^ z >>> 30) * 0xBF58476D1CE4E5B9L;
		z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
		return z ^ z >>> 31;
	}

	/** Ten bits of {@code h} from {@code shift}, as a number from 0 up to (not including) 1. */
	private static float unit(long h, int shift) {
		return (h >>> shift & 0x3FFL) / 1024.0F;
	}

	private static String pick(List<String> from, long h) {
		return from.get((int)Math.floorMod(h, (long)from.size()));
	}
}
