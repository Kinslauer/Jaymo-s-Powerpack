package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Pilgrims;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.wild.Wild;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who a {@link Bands board band} is made of, the first time anyone sees them (until then they're names on paper): each
 * member's kind made the way the pack already makes that sort of person or beast.
 * <ul>
 * <li>{@code guard}, {@code archer}: the home realm's, as its own are made ({@link Folk}, an MCA guard in his place where
 * MCA is in);</li>
 * <li>{@code ronin}, {@code ronin_archer}: a masterless sword or bow for hire ({@link RoadRonin#make});</li>
 * <li>{@code road_bandit}, {@code road_bandit_archer}: an outlaw of no camp ({@link Highwaymen#make});</li>
 * <li>{@code rider}: a guard who comes into the world in the saddle ({@link ClanPatrols#appeared});</li>
 * <li>{@code bandit}: one of the home camp's, masked ({@link IllagerSites#dress}), not counted in its roll;</li>
 * <li>{@code adventurer}: a drifter of a class and level ({@link Drifters}, {@link AdventurerClasses}), as the taverns'
 * are;</li>
 * <li>{@code hunter}, {@code pilgrim}, {@code hand}: travellers (MCA visitors) with a bow, a staff's look, a sword;
 * a pilgrim is one of the old temples' ({@link Pilgrims#TAG}), with their tale to tell;</li>
 * <li>{@code trader}: a road trader with his mule and llamas ({@link RoadTraders}, managed: the band takes him on);</li>
 * <li>{@code named:<party>:<n>}: one of a {@link NamedParties named party}, by their own name;</li>
 * <li>{@code cat}: a lion or a tiger where the pack has them ({@link BoardLairs#cat});</li>
 * <li>{@code wolf}: a feral wolf ({@link Wild#FERAL_WOLF}); {@code zombie}, {@code skeleton}: the night's own.</li>
 * </ul>
 */
final class BandKits {
	/** Pilgrims' and hunters' given names. */
	static final String[] NAMES = {"Aldo", "Berte", "Cuthred", "Dagny", "Eadric", "Frida", "Gunnar", "Hela", "Ivo", "Jorun", "Kettil", "Liv"};

	/** A clan patrol's horseman. */
	static final String RIDER = "rider";

	private BandKits() {
	}

	/** How strong a member of {@code kind} is reckoned on paper (for fights nobody sees). */
	static int power(String kind) {
		if (kind.startsWith("named:")) {
			return NamedParties.power(kind);
		}
		// (on the same reckoning as Meetings.power gives one who's been made: 2, two for each step of fight skill, gear)
		return switch (kind) {
			case RoadRonin.MAN -> 9;
			case RIDER, RoadRonin.ARCHER -> 8;
			case "guard", "archer", "adventurer" -> 6;
			case "bandit", "hunter", "wolf", Highwaymen.MAN, Highwaymen.ARCHER -> 4;
			case "cat" -> 5;
			case "zombie", "skeleton", "hand" -> 3;
			case "pilgrim", "trader", "carter", "envoy", "courier", "emigrant" -> 2;
			default -> 1;
		};
	}

	/** A member of {@code kind} for band {@code b}, new at {@code at}; null if one can't be made here. */
	static @Nullable Mob make(ServerLevel level, Bands.Band b, String kind, BlockPos at) {
		return make(level, b.home(), b.goal(), kind, at);
	}

	/**
	 * One of {@code kind}, of home faction {@code homeId} (-1: none) and going to {@code goal}, new at {@code at}; null if
	 * one can't be made here. Also for those who fell on paper and are found ({@link Aftermaths}): a caravan's
	 * {@code carter}, an {@code envoy} never seen.
	 */
	static @Nullable Mob make(ServerLevel level, int homeId, BlockPos goal, String kind, BlockPos at) {
		RandomSource random = level.getRandom();
		float yaw = random.nextFloat() * 360.0F;
		Vec3 spot = Vec3.atBottomCenterOf(at);
		Faction home = homeId >= 0 ? Factions.get(level.getServer(), homeId) : null;
		return switch (kind) {
			case "guard", "archer", RIDER -> home == null || home.fallen() ? null : folk(level, home, kind.equals("archer") ? Folk.ARCHER : Folk.GUARD, at, yaw);
			case RoadRonin.MAN, RoadRonin.ARCHER -> McaCompat.LOADED ? RoadRonin.make(level, at, kind.equals(RoadRonin.ARCHER)) : null;
			case Highwaymen.MAN, Highwaymen.ARCHER -> Highwaymen.make(level, at, kind.equals(Highwaymen.ARCHER));
			case "carter" -> home == null || home.fallen() ? McaCompat.visitor(level, spot, null, false) : folk(level, home, Caravans.CARTER, at, yaw);
			case "envoy", "courier", "emigrant", "elder" -> McaCompat.visitor(level, spot, null, false);
			case "bandit" -> {
				if (home == null || home.fallen()) {
					yield null;
				}
				PathfinderMob man = folk(level, home, Folk.BARBARIAN, at, yaw);
				if (man != null) {
					IllagerSites.dress(man, home.id(), true);
				}
				yield man;
			}
			case "adventurer" -> {
				if (!McaCompat.LOADED) {
					yield null;
				}
				var v = Drifters.make(level, spot, null, Veterans.GREEN, level.getGameTime());
				if (v == null) {
					yield null;
				}
				Classes.PlayerClass[] all = Classes.PlayerClass.values();
				AdventurerClasses.make(v, all[random.nextInt(all.length)],
					AdventurerClasses.roll(level.getNearestPlayer(at.getX(), at.getY(), at.getZ(), 128.0, false) instanceof net.minecraft.server.level.ServerPlayer p ? p : null, random));
				// (they keep with their band, not moving along as a drifter on the road does)
				v.setAttached(Drifters.DRIFTER, Long.MAX_VALUE / 2);
				yield v;
			}
			case "hunter", "pilgrim", "hand" -> {
				Villager v = McaCompat.visitor(level, spot, null, false);
				if (v == null) {
					yield null;
				}
				String name = NAMES[random.nextInt(NAMES.length)];
				switch (kind) {
					case "hunter" -> {
						v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
						McaCompat.rename(v, name + " the Hunter");
					}
					case "pilgrim" -> {
						v.addTag(Pilgrims.TAG);
						McaCompat.rename(v, Pilgrims.NAMES[random.nextInt(Pilgrims.NAMES.length)] + " the Pilgrim");
					}
					default -> v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
				}
				yield v;
			}
			case "trader" -> {
				PathfinderMob man = RoadTraders.arrive(level, spot, yaw, null, goal, RoadTraders.NEVER, true);
				if (man == null) {
					yield McaCompat.visitor(level, spot, null, false);
				}
				yield man;
			}
			case "wolf" -> beast(level, Wild.FERAL_WOLF != null ? Wild.FERAL_WOLF : net.minecraft.world.entity.EntityTypes.WOLF, at);
			case "cat" -> {
				// (a lion or a tiger, where the pack has them: BoardLairs; else a wolf)
				EntityType<?> cat = BoardLairs.cat(random);
				yield cat == null ? beast(level, Wild.FERAL_WOLF != null ? Wild.FERAL_WOLF : net.minecraft.world.entity.EntityTypes.WOLF, at)
					: cat.spawn(level, at, EntitySpawnReason.EVENT) instanceof Mob m ? persistent(m) : null;
			}
			case "zombie" -> beast(level, net.minecraft.world.entity.EntityTypes.ZOMBIE, at);
			case "skeleton" -> beast(level, net.minecraft.world.entity.EntityTypes.SKELETON, at);
			// (one of a named party, as they are: NamedParties)
			default -> kind.startsWith("named:") ? NamedParties.make(level, kind, at) : null;
		};
	}

	/** One of {@code f}'s {@code role}, new and not on its roll: an MCA villager in its place where MCA is in. */
	private static @Nullable PathfinderMob folk(ServerLevel level, Faction f, int role, BlockPos at, float yaw) {
		Folk folk = JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (folk == null) {
			return null;
		}
		folk.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0.0F);
		folk.setup(role, f, at, 24);
		if (!level.addFreshEntity(folk)) {
			return null;
		}
		return McaCompat.handOver(level, folk);
	}

	private static Mob persistent(Mob m) {
		m.setPersistenceRequired();
		return m;
	}

	private static @Nullable Mob beast(ServerLevel level, @Nullable EntityType<? extends Mob> type, BlockPos at) {
		if (type == null) {
			return null;
		}
		Mob m = type.spawn(level, at, EntitySpawnReason.EVENT);
		if (m != null) {
			m.setPersistenceRequired();
		}
		return m;
	}

	/** Paper members for a new band of {@code kind}: what they are, and how many. */
	static List<String> roll(Bands.BandKind kind, RandomSource random) {
		java.util.ArrayList<String> out = new java.util.ArrayList<>();
		switch (kind) {
			case PATROL -> {
				int n = 3 + random.nextInt(3);
				for (int i = 0; i < n; i++) {
					out.add(i % 3 == 2 ? "archer" : "guard");
				}
			}
			case BANDITS -> {
				int n = 3 + random.nextInt(3);
				for (int i = 0; i < n; i++) {
					out.add("bandit");
				}
			}
			case HUNTERS -> {
				int n = 2 + random.nextInt(2);
				for (int i = 0; i < n; i++) {
					out.add("hunter");
				}
			}
			case PILGRIMS -> {
				int n = 2 + random.nextInt(3);
				for (int i = 0; i < n; i++) {
					out.add("pilgrim");
				}
			}
			case MERCHANTS -> {
				out.add("trader");
				int n = 1 + random.nextInt(2);
				for (int i = 0; i < n; i++) {
					out.add("hand");
				}
			}
			case ADVENTURERS -> {
				int n = 2 + random.nextInt(3);
				for (int i = 0; i < n; i++) {
					out.add("adventurer");
				}
			}
			case RONIN -> out.addAll(RoadRonin.roll(random));
			case HIGHWAYMEN -> out.addAll(Highwaymen.roll(random));
			case NAMED -> {
				// (founded with their own hands by NamedParties)
			}
			case MONSTERS -> {
				boolean beasts = random.nextBoolean();
				// (l1) a beast pack is wolves, or big cats now and then (a pride of two or three)
				String beast = beasts ? BoardLairs.beast(random) : "";
				int n = beast.equals("cat") ? 2 + random.nextInt(2) : 3 + random.nextInt(3);
				for (int i = 0; i < n; i++) {
					out.add(beasts ? beast : random.nextInt(3) == 0 ? "skeleton" : "zombie");
				}
			}
		}
		return out;
	}
}
