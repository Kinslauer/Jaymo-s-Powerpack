package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Ambushes;
import com.jaymoskingdoms.fight.tactics.Callouts;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.seas.Mohknee;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Mohknee's road bandits (Andy's Chimera's Knights pick k4; theblackchimera's bandits and bandit archers in his own clothes).
 * They serve no camp and no clan: a few bands ({@link #BANDS}) of men with swords and bows go from one lonely spot on the
 * roads to the next, and wherever they stop they lie in wait ({@link LyingInWait}) for a traveller, a trader, a pilgrim, a
 * ronin or a patrol that comes too near. Met walking in the open they may stop a lone traveller for a toll first, as road
 * bandits do everywhere ({@link RoadParleys}). They're outlaws to every guard ({@link Outlaws}), and count as foes as the
 * camps' raiders do ({@link WorldTiers#hostile}). They fight as the pack's people fight ({@link FrontierCast}).
 */
final class Highwaymen {
	/** How many bands there are at most, how far apart their home spots are, and how far those are from any town (blocks). */
	static final int BANDS = 4;
	static final double APART = 450.0, FROM_TOWN = 120.0;
	/** How many to a band (at least, and up to this many more); one in this many has a bow. */
	static final int LEAST = 3, MORE = 2, ARCHER_ONE_IN = 3;
	/** One swordsman in this many carries a ninjato, the rest a katana; one in this many wears a headband, or a crooked menpo. */
	static final int NINJATO_ONE_IN = 3, HEADBAND_ONE_IN = 2, MENPO_ONE_IN = 2;
	static final String[] RAGS = {"road_rags_earth", "road_rags_indigo", "road_rags_indigo_scarf", "road_rags_moss", "road_rags_earth_scarf", "road_rags_ash"};
	static final String[] MENPO = {"crooked_menpo_red", "crooked_menpo_blue"};

	/** What they are among a band's people ({@link BandKits}). */
	static final String MAN = "road_bandit", ARCHER = "road_bandit_archer";
	/** Their side in any fight, and the entity tag on each of them (saved with them). */
	static final String SIDE = "highwaymen", TAG = "jaymoskingdoms_highwayman";

	/** Their ambush: for any player who isn't a fellow outlaw, and any other band's people but beasts. */
	static final LyingInWait.Ambush AMBUSH = new LyingInWait.Ambush() {
		@Override
		public boolean lies(MinecraftServer server, Bands.Band b) {
			return b.phase() == Bands.STAY;
		}

		@Override
		public boolean prey(ServerLevel level, Bands.Band b, LivingEntity e) {
			if (e instanceof ServerPlayer p) {
				return !p.isCreative() && !p.isSpectator() && !StoryHard.shackled(p) && !Bandits.wears(p);
			}
			if (e instanceof Worker w && w.role() == Caravans.CARTER) {
				return true;
			}
			Bands.Band o = e.hasAttached(Bands.BAND_OF) ? Bands.of(e) : null;
			return o != null && o.kindOf() != Bands.BandKind.HIGHWAYMEN && o.kindOf() != Bands.BandKind.MONSTERS;
		}

		@Override
		public void sprang(ServerLevel level, Bands.Band b, List<Mob> us, LivingEntity foe) {
			Bands.Band other = Bands.of(foe);
			List<LivingEntity> them = new ArrayList<>(List.of(foe));
			if (other != null) {
				them.addAll(LyingInWait.up(level, other));
			}
			for (Mob m : us) {
				// (each takes the nearest, so a whole band of travellers has its hands full)
				FrontierCast.engage(m, them.stream().min(Comparator.comparingDouble((LivingEntity e) -> m.distanceToSqr(e))).orElse(foe));
			}
			if (foe instanceof ServerPlayer p) {
				Callouts.say(us.getFirst(), "ambush", p, true, p.getDisplayName());
			} else {
				Speech.say(level, us.getFirst(), net.minecraft.network.chat.Component.translatable("speech.jaymoskingdoms.highwaymen.spring."
					+ level.getRandom().nextInt(LINES)), Speech.RED, 48.0);
			}
		}
	};
	static final int LINES = 3;

	private Highwaymen() {
	}

	/** {@code e} is one of the road bandits. */
	static boolean is(Entity e) {
		return e instanceof Villager && e.entityTags().contains(TAG);
	}

	/** (RoadParleys) One of them, walking in the open, who'd stop {@code player} for a toll: none lying in wait or in a fight does. */
	static boolean stops(Mob m, ServerPlayer player) {
		return is(m) && !Ambushes.hiding(m) && Comrades.target(m) == null && !Bandits.wears(player);
	}

	/** Where their bands belong: lonely spots on Mohknee's roads (or, short of those, its wilds), spread out and away from every town. */
	static List<BoardPlaces.Place> homes(MinecraftServer server) {
		List<BoardPlaces.Place> spots = new ArrayList<>();
		for (BoardPlaces.Place p : BoardPlaces.all(server)) {
			boolean fits = switch (p.kind()) {
				case CROSSROADS, LANDMARK, RUIN, WELL, HUNTING -> true;
				default -> false;
			};
			if (fits && Mohknee.on(p.pos().getX(), p.pos().getZ()) && lonely(server, p)) {
				spots.add(p);
			}
		}
		// (roads first, then the wilds; within each in a fixed order, so they are the same from one look to the next)
		spots.sort(Comparator.comparing((BoardPlaces.Place p) -> p.kind() == BoardPlaces.Kind.HUNTING).thenComparing(BoardPlaces.Place::key));
		List<BoardPlaces.Place> out = new ArrayList<>();
		for (BoardPlaces.Place p : spots) {
			if (out.size() < BANDS && out.stream().allMatch(o -> o.dist(p.pos()) >= APART)) {
				out.add(p);
			}
		}
		return out;
	}

	/** No town lies within {@link #FROM_TOWN} of {@code p}. */
	static boolean lonely(MinecraftServer server, BoardPlaces.Place p) {
		return BoardPlaces.nearest(server, p.pos(), FROM_TOWN, x -> x.kind().town()) == null;
	}

	/** A new band's people, on paper. */
	static List<String> roll(RandomSource random) {
		List<String> out = new ArrayList<>();
		int n = LEAST + random.nextInt(MORE + 1);
		for (int i = 0; i < n; i++) {
			out.add(i % ARCHER_ONE_IN == ARCHER_ONE_IN - 1 ? ARCHER : MAN);
		}
		return out;
	}

	/** One of them, new at {@code at}: an MCA villager in his rags with a blade or a yumi. Null without MCA. */
	static @Nullable Mob make(ServerLevel level, BlockPos at, boolean archer) {
		if (!McaCompat.LOADED) {
			return null;
		}
		Villager v = McaCompat.visitor(level, Vec3.atBottomCenterOf(at), null, false);
		if (v == null) {
			return null;
		}
		v.addTag(TAG);
		MohkneeGang.kosode(level, v);
		FrontierCast.ready(v, SIDE, FrontierCast.STAYS, true);
		FrontierCast.turnRaider(v);
		RandomSource random = level.getRandom();
		FrontierCast.arm(v, EquipmentSlot.MAINHAND, EasternArms.stack(archer ? "yumi" : random.nextInt(NINJATO_ONE_IN) == 0 ? "iron_ninjato" : "iron_katana"));
		wear(v, EquipmentSlot.CHEST, BlossomArmour.piece(RAGS[random.nextInt(RAGS.length)]));
		if (random.nextInt(HEADBAND_ONE_IN) == 0) {
			wear(v, EquipmentSlot.HEAD, BlossomArmour.piece("headband"));
		}
		if (random.nextInt(MENPO_ONE_IN) == 0) {
			wear(v, EquipmentSlot.FEET, BlossomArmour.piece(MENPO[random.nextInt(MENPO.length)]));
		}
		return v;
	}

	/** {@code v} wears {@code piece}, if there is one by that name. */
	static void wear(Villager v, EquipmentSlot slot, ItemStack piece) {
		if (!piece.isEmpty()) {
			FrontierCast.arm(v, slot, piece);
		}
	}
}
