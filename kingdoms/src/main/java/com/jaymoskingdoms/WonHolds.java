package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.Crew;
import com.jaymoskingdoms.sailing.Fleet;
import com.jaymoskingdoms.sailing.Ship;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Two of Silveran666's builds that somebody has to be driven out of, by Andy's picks of 2026-12-24.
 * <ul>
 * <li><b>The grey town</b> is bandits' ({@link GrimSites#foundCamp}) "until cleared": then settlers move in over about
 * {@value #DAYS} days ({@value #SETTLERS} of them, a village of its own), and think well of whoever was there when the bandits'
 * chief fell, from the first word.</li>
 * <li><b>The star island</b>, rare and out at sea: a pirate haven ({@link PirateCoves#foundHaven}) whose crews go in stolen Mohknee
 * armour with Mohknee blades, two ships built the Mohknee way, and one hard captain ({@link #CAPTAIN_HEALTH} more health than any
 * other). Beat the captain and it falls as any haven does: its land and stores go to the realm of whoever did it.</li>
 * </ul>
 */
final class WonHolds {
	static final String GREY = "grey_town", STAR = "star_isle";
	static final int DAYS = 10, SETTLERS = 12;
	/** What the settlers think of whoever cleared their town: hearts, and its name for them. */
	private static final int HEARTS = 50, NAME = 300;
	static final double CAPTAIN_HEALTH = 160.0, CAPTAIN_DAMAGE = 5.0;
	private static final String CLEARED = "cleared", CAME = "came", VILLAGE = "village", HERO = "hero:", LIKES = "jaymoskingdoms.likes.";
	private static final int TRIES = 30, HANDS = 6;
	private static final List<ResourceKey<VillagerProfession>> TRADES = List.of(VillagerProfession.FARMER, VillagerProfession.MASON, VillagerProfession.FARMER, VillagerProfession.BUTCHER,
		VillagerProfession.TOOLSMITH, VillagerProfession.SHEPHERD, VillagerProfession.FARMER, VillagerProfession.FLETCHER, VillagerProfession.CLERIC, VillagerProfession.LIBRARIAN,
		VillagerProfession.WEAPONSMITH, VillagerProfession.CARTOGRAPHER);
	private static final Map<String, Integer> MISSES = new HashMap<>();

	/** The star island's pirates are moving in just now: the ship being put out is theirs. */
	private static boolean founding;

	private WonHolds() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> MISSES.clear());
		FarSites.keep(GREY, new FarSites.Keeper() {
			@Override
			public FarSites.Site settle(ServerLevel level, StructureStart start, String key, FarSites.Site site) {
				Faction camp = GrimSites.foundCamp(level, start, GREY, null);
				guard(level, start, camp);
				return camp == null ? site.noted(CLEARED, site.day()) : site.held(camp.id());
			}

			@Override
			public void live(ServerLevel level, String key, FarSites.Site site, List<ServerPlayer> here, long now) {
				grey(level, key, site, here);
			}
		});
		FarSites.keep(STAR, new FarSites.Keeper() {
			@Override
			public FarSites.@Nullable Site settle(ServerLevel level, StructureStart start, String key, FarSites.Site site) {
				founding = true;
				Faction camp;
				try {
					camp = PirateCoves.foundHaven(level, start);
				} finally {
					founding = false;
				}
				if (camp == null) {
					// (its water may not be loaded yet)
					return MISSES.merge(key, 1, Integer::sum) >= TRIES ? site : null;
				}
				guard(level, start, camp);
				second(level, camp);
				return site.held(camp.id());
			}

			@Override
			public void live(ServerLevel level, String key, FarSites.Site site, List<ServerPlayer> here, long now) {
				star(level, site);
			}
		});
	}

	private static void guard(ServerLevel level, StructureStart start, @Nullable Faction camp) {
		if (camp != null) {
			for (StructurePiece piece : start.getPieces()) {
				Holds.guard(level.getServer(), camp.id(), piece.getBoundingBox());
			}
		}
	}

	// ---- the grey town -------------------------------------------------------------------------------------------------

	static void grey(ServerLevel level, String key, FarSites.Site site, List<ServerPlayer> here) {
		MinecraftServer server = level.getServer();
		long today = Production.day(server), cleared = site.note(CLEARED, -1L);
		if (cleared < 0L) {
			Faction camp = Factions.get(server, site.faction());
			if (camp == null || camp.fallen()) {
				FarSites.Site next = site.noted(CLEARED, today);
				for (ServerPlayer p : here) {
					next = next.noted(HERO + p.getStringUUID(), 1L);
				}
				FarSites.put(server, key, next);
			}
			return;
		}
		int came = (int)site.note(CAME, 0L), due = due(today - cleared);
		if (came < due) {
			List<BlockPos> beds = FarSites.beds(level, site, site.middle());
			FarSites.Site next = site;
			for (; came < due; came++) {
				FarSites.lodge(level, beds, came, site.middle(), "", TRADES.get(came % TRADES.size()), came % 2 == 1);
			}
			next = next.noted(CAME, came);
			if (next.note(VILLAGE, -1L) < 0L) {
				Vec3 seat = FarFolk.stand(level, site.middle(), 16);
				Faction village = Villages.found(level, seat == null ? site.middle() : BlockPos.containing(seat));
				next = next.noted(VILLAGE, village.id());
				for (ServerPlayer p : server.getPlayerList().getPlayers()) {
					if (next.notes().containsKey(HERO + p.getStringUUID())) {
						Reputation.change(p, village, NAME);
					}
				}
			}
			FarSites.put(server, key, next);
		}
		for (ServerPlayer p : here) {
			if (site.notes().containsKey(HERO + p.getStringUUID())) {
				String likes = LIKES + p.getStringUUID();
				for (Villager v : level.getEntitiesOfClass(Villager.class, site.around(), v -> v.isAlive() && !v.entityTags().contains(likes))) {
					v.addTag(likes);
					McaCompat.hearts(v, p, HEARTS);
				}
			}
		}
	}

	/** How many settlers have come {@code days} after the bandits went: the first the day after, the last on the tenth. */
	static int due(long days) {
		return days <= 0L ? 0 : (int)Math.min(SETTLERS, (days * SETTLERS + DAYS - 1) / DAYS);
	}

	// ---- the star island -----------------------------------------------------------------------------------------------

	/** (from {@link PirateCoves#launch}) What {@code camp}'s ships are built of, or null for any other pirates' way. */
	static Fleet.@Nullable Look look(MinecraftServer server, Faction camp) {
		if (founding) {
			return look();
		}
		for (FarSites.Site s : FarSites.all(server).values()) {
			if (s.name().equals(STAR) && s.faction() == camp.id()) {
				return look();
			}
		}
		return null;
	}

	/** The Mohknee traders' build, under a black sail. */
	private static Fleet.Look look() {
		return new Fleet.Look(Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_LOG, Fleet.block("black_wool"), null);
	}

	/** The second of its ships: the first is any haven's ({@link PirateCoves#launch}), and its captain is the haven's. */
	private static void second(ServerLevel level, Faction camp) {
		PirateCoves.Cove cove = PirateCoves.cove(level.getServer(), camp.id());
		BlockPos water = cove == null ? null : Fleet.openSea(level, cove.mooring(), 40, 8, level.getRandom());
		if (water != null) {
			Crew crew = new Crew(Crew.Side.PIRATE, camp.id(), Pirates.pirateShip(level.getRandom()), water);
			Ship ship = Corsairs.launch(level, Fleet.Rig.TRADER, look(), water, cove.seaward().getClockWise(), crew, camp,
				new Corsairs.Complement(Pirates.CAPTAIN, Pirates.GUNNER, Pirates.DECKHAND, HANDS, 0));
			JaymosKingdoms.LOGGER.info("The star island's second ship: {}", ship == null ? "no room for her" : crew.name);
		}
	}

	/** Its pirates in the harness and with the blades they stole, and their captain harder than any other. */
	private static void star(ServerLevel level, FarSites.Site site) {
		Faction camp = Factions.get(level.getServer(), site.faction());
		if (camp == null || camp.fallen()) {
			return;
		}
		UUID captain = camp.leader().orElse(null);
		for (Worker w : Workers.near(level, site.around().inflate(FarSites.WAKE), w -> w.factionId() == camp.id() && w.mob().isAlive())) {
			arm(w.mob(), w.mob().getUUID().equals(captain));
		}
	}

	static void arm(LivingEntity mob, boolean captain) {
		String tag = "jaymoskingdoms.star_isle";
		if (mob.addTag(tag)) {
			Outfits.ronin(mob, captain ? DyeColor.RED : DyeColor.BLACK);
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(SwordSchool.katana(captain ? "diamond" : "iron")));
		}
		AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH), damage = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		if (captain && health != null && !health.hasModifier(JaymosKingdoms.id("star_captain"))) {
			health.addPermanentModifier(new AttributeModifier(JaymosKingdoms.id("star_captain"), CAPTAIN_HEALTH, AttributeModifier.Operation.ADD_VALUE));
			mob.setHealth(mob.getMaxHealth());
			if (damage != null) {
				damage.addOrReplacePermanentModifier(new AttributeModifier(JaymosKingdoms.id("star_captain"), CAPTAIN_DAMAGE, AttributeModifier.Operation.ADD_VALUE));
			}
		}
	}
}
