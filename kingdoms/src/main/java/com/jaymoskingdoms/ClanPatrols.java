package com.jaymoskingdoms;

import com.jaymoskingdoms.equestrian.Breed;
import com.jaymoskingdoms.fight.tactics.Callouts;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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
import org.jspecify.annotations.Nullable;

/**
 * The Akane's and the Sumi's patrols on Mohknee's roads (Andy's Chimera's Knights pick k5: patrols on foot and mounted,
 * meetings that turn into fights, ambushes). They are board bands ({@link Bands.BandKind#PATROL}) like any realm's, so they
 * walk whether anyone sees them or not; what's here is what a clan's do besides:
 * <ul>
 * <li><b>Who</b>: a clan's realms field theirs, and up to {@link #VILLAGES} of its sworn villages one each
 * ({@link #villages}). One clan patrol in {@link #RIDE_ONE_IN} rides: samurai with spears on the clan's own chargers
 * ({@link Breed#CLAN_CHARGER}), lent for the ride. The rest walk, spears, bows and matchlocks. All in their clan's lacquer.</li>
 * <li><b>Where</b>: farther out than another realm's patrol ({@link #RANGE}), and rather toward the other clan's land than
 * away from it ({@link #pull}), but never into the other's towns.</li>
 * <li><b>Meeting</b>: two clans' patrols that come within {@link #MEET} blocks and see each other go for each other, war or
 * no war; out of sight they fight it out on paper ({@link Meetings#hostile}). How they fight is every guard's fighting.</li>
 * <li><b>Lying in wait</b>: some patrols on foot that stop at a lonely spot on the road ({@link #lies}) don't stand about: each
 * finds cover by it and keeps still till the other clan's men, or a player their clan counts a foe, come near
 * ({@link LyingInWait}).</li>
 * </ul>
 */
final class ClanPatrols {
	/** One clan patrol in this many rides, and how many ride together (at least, and up to this many more). */
	static final int RIDE_ONE_IN = 3, RIDERS = 2, MORE_RIDERS = 2;
	/** A clan's sworn villages that field a patrol of their own, at most. */
	static final int VILLAGES = 3;
	/** How far from home they go (blocks); what the way toward the other clan's seat is worth over the way back. */
	static final double RANGE = 1500.0, TOWARD = 1.75;
	/** Patrols of the two clans this near, in sight of each other, fight (blocks). */
	static final double MEET = 24.0;
	/** One stop in this many at a lonely spot is an ambush. */
	static final int LIE_ONE_IN = 2;
	/** How often meetings are looked for (ticks). */
	static final int LOOK_EVERY = 20;
	/** The same two patrols shout at each other no more often than this (ticks); lines of each kind. */
	static final long SHOUT_GAP = 2400L;
	static final int LINES = 3;
	/** A clash of theirs sours the two realms by this much ({@link GreatWars}): theirs always fight, so each counts for less. */
	static final float CLASH_TENSION = 1.25F;
	/** The goal key of a band told to lie in wait wherever it is (the test command's). */
	static final String LIE = "lie_in_wait";

	/** Pairs of bands and when they last shouted. */
	private static final Map<String, Long> SHOUTED = new HashMap<>();

	private ClanPatrols() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ClanPatrols::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SHOUTED.clear();
		});
		// (test hooks for gamemasters: a clan's riders, two clans' patrols meeting, or one lying in wait, by you now)
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("clanpatrol").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.argument("what", StringArgumentType.word())
					.suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(List.of("ride", "walk", "meet", "ambush"), b))
					.executes(c -> {
						int n = summon(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "what"));
						if (n == 0) {
							c.getSource().sendFailure(Component.literal("Needs both clans' realms to stand, you in the Overworld, and ride, walk, meet or ambush"));
						} else {
							c.getSource().sendSuccess(() -> Component.literal(n + " clan patrol(s) on the way to you"), false);
						}
						return n;
					})))));
	}

	// ---- whose they are ------------------------------------------------------------------------------------------------

	/** The clan faction {@code id} is of, or null. */
	static BlossomClans.@Nullable Clan clan(MinecraftServer server, int id) {
		return id < 0 ? null : BlossomClans.of(server, Factions.get(server, id));
	}

	/** Whether factions {@code a} and {@code b} are of the two different clans. */
	static boolean foes(MinecraftServer server, int a, int b) {
		if (a < 0 || b < 0 || a == b) {
			return false;
		}
		BlossomClans.Clan ca = clan(server, a);
		if (ca == null) {
			return false;
		}
		BlossomClans.Clan cb = clan(server, b);
		return cb != null && ca != cb;
	}

	/** Band {@code b}, if it's a clan's patrol, else null. */
	private static BlossomClans.@Nullable Clan of(MinecraftServer server, Bands.Band b) {
		return b.kindOf() == Bands.BandKind.PATROL ? clan(server, b.home()) : null;
	}

	/** (McaCompat.foe) Two clans' men on patrol: fair game to each other wherever they meet. */
	static boolean foe(LivingEntity guard, LivingEntity target) {
		if (!guard.hasAttached(Bands.BAND_OF) || !target.hasAttached(Bands.BAND_OF) || !(guard.level() instanceof ServerLevel level)
			|| LyingInWait.lying(target)) {
			return false;
		}
		Bands.Band a = Bands.of(guard), b = Bands.of(target);
		return a != null && b != null && a.kindOf() == Bands.BandKind.PATROL && b.kindOf() == Bands.BandKind.PATROL
			&& foes(level.getServer(), a.home(), b.home());
	}

	/** The sworn villages of each clan among {@code villages} that field a patrol: up to {@link #VILLAGES} of each. */
	static List<BoardPlaces.Place> villages(MinecraftServer server, List<BoardPlaces.Place> villages) {
		List<BoardPlaces.Place> out = new ArrayList<>();
		int[] of = new int[BlossomClans.Clan.values().length];
		// (in a fixed order, so the same villages field them from one look to the next)
		for (BoardPlaces.Place p : villages.stream().sorted(Comparator.comparing(BoardPlaces.Place::key)).toList()) {
			BlossomClans.Clan clan = clan(server, p.faction());
			if (clan != null && of[clan.ordinal()]++ < VILLAGES) {
				out.add(p);
			}
		}
		return out;
	}

	/** A new clan patrol's people, on paper: riders together, or men on foot, a bow to every two spears. */
	static List<String> roll(RandomSource random) {
		if (random.nextInt(RIDE_ONE_IN) != 0) {
			return BandKits.roll(Bands.BandKind.PATROL, random);
		}
		List<String> out = new ArrayList<>();
		int n = RIDERS + random.nextInt(MORE_RIDERS + 1);
		for (int i = 0; i < n; i++) {
			out.add(BandKits.RIDER);
		}
		return out;
	}

	/** What {@code p} is worth to clan patrol {@code b} beside what it's worth to any patrol: 0 for the other clan's own towns. */
	static double pull(MinecraftServer server, Bands.Band b, BoardPlaces.Place p) {
		BlossomClans.Clan clan = clan(server, b.home());
		if (clan == null) {
			return 1.0;
		}
		if (p.kind().town() && foes(server, b.home(), p.faction())) {
			return 0.0;
		}
		Faction rival = BlossomClans.head(server, clan == BlossomClans.Clan.AKANE ? BlossomClans.Clan.SUMI : BlossomClans.Clan.AKANE);
		return rival != null && p.dist(rival.seat()) < Board.flat(b.homePos(), rival.seat()) ? TOWARD : 1.0;
	}

	// ---- coming into the world -------------------------------------------------------------------------------------------

	/** One of band {@code b}'s, of {@code kind}, has come into the world as {@code e}: a clan's man dressed, a rider in the saddle. */
	static void appeared(ServerLevel level, Bands.Band b, String kind, Entity e) {
		BlossomClans.Clan clan = of(level.getServer(), b);
		if (clan == null || !(e instanceof Mob m)) {
			return;
		}
		boolean rider = kind.equals(BandKits.RIDER);
		if (m instanceof Villager v) {
			if (kind.equals("guard")) {
				// (one in three the matchlock: EarlyGuns)
				EarlyGuns.handOut(level, v, Factions.get(level.getServer(), b.home()));
			}
			dress(v, clan, rider);
			if (rider) {
				hold(v, EasternArms.stack("iron_yari"));
			} else if (GuardKit.archer(v)) {
				hold(v, EasternArms.stack("yumi"));
			}
		}
		Faction home = Factions.get(level.getServer(), b.home());
		if (rider && home != null && m instanceof Worker w && !Cavalry.mounted(m)) {
			Cavalry.mount(level, w, home, true, Breed.CLAN_CHARGER);
		}
	}

	/** A clan's man in its lacquer: a rider always in a samurai's armour, one on foot by his rank ({@link BlossomClans#dress}). */
	private static void dress(Villager v, BlossomClans.Clan clan, boolean rider) {
		if (!rider) {
			// (a matchlock man goes in the levy's straw hat)
			if (EarlyGuns.gunner(v)) {
				BlossomClans.levy(v, clan);
			} else {
				BlossomClans.dress(v, clan);
			}
		} else if (!EasternWear.wearsSamurai(v)) {
			EasternWear.dress(v, clan.color, BlossomClans.kensei(v));
		}
	}

	private static void hold(Villager v, ItemStack arm) {
		if (!arm.isEmpty() && !v.getMainHandItem().is(arm.getItem())) {
			v.setItemSlot(EquipmentSlot.MAINHAND, arm);
		}
	}

	// ---- every few ticks -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY == 11) {
			meetings(server);
		}
	}

	/** Two clans' patrols in the world and in sight of each other: they go for each other. */
	private static void meetings(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		SHOUTED.values().removeIf(at -> now - at > SHOUT_GAP);
		List<Bands.Band> out = new ArrayList<>();
		for (Bands.Band b : Bands.inWorld(server)) {
			BlossomClans.Clan clan = of(server, b);
			if (clan != null) {
				out.add(b);
				// (their kit put right, as it is for those at home: BlossomVillages)
				for (Mob m : Bands.here(level, b)) {
					if (m instanceof Villager v && !EasternWear.wearsSamurai(v)) {
						dress(v, clan, Cavalry.mounted(v));
					}
				}
			}
		}
		for (int i = 0; i < out.size(); i++) {
			for (int j = i + 1; j < out.size(); j++) {
				Bands.Band a = out.get(i), b = out.get(j);
				if (!foes(server, a.home(), b.home()) || Board.flat(a.at(), b.at()) > MEET * 4.0) {
					continue;
				}
				List<Mob> as = LyingInWait.up(level, a), bs = LyingInWait.up(level, b);
				if (as.isEmpty() || bs.isEmpty() || !sight(as, bs)) {
					continue;
				}
				LyingInWait.clash(as, bs);
				LyingInWait.clash(bs, as);
				shout(level, a, as, b, now, "meet");
			}
		}
	}

	private static boolean sight(List<Mob> as, List<Mob> bs) {
		for (Mob a : as) {
			for (Mob b : bs) {
				if (a.distanceToSqr(b) < MEET * MEET && a.hasLineOfSight(b)) {
					return true;
				}
			}
		}
		return false;
	}

	/** One of {@code us} shouts at band {@code them}, once a meeting. */
	private static void shout(ServerLevel level, Bands.Band band, List<Mob> us, Bands.Band them, long now, String what) {
		String pair = band.id().compareTo(them.id()) < 0 ? band.id() + "|" + them.id() : them.id() + "|" + band.id();
		BlossomClans.Clan clan = of(level.getServer(), band);
		if (clan == null || us.isEmpty() || SHOUTED.putIfAbsent(pair, now) != null) {
			return;
		}
		Speech.say(level, us.getFirst(), Component.translatable("speech.jaymoskingdoms.clan_patrol." + what + "." + clan.key + "."
			+ level.getRandom().nextInt(LINES)), Speech.RED, 48.0);
	}

	// ---- lying in wait ---------------------------------------------------------------------------------------------------

	/** Band {@code b}, a clan's on foot, has stopped somewhere lonely on the road to lie in wait there (decided once a stop, the same on paper and in the world). */
	static boolean lies(MinecraftServer server, Bands.Band b) {
		if (b.phase() != Bands.STAY || of(server, b) == null) {
			return false;
		}
		for (Bands.Member m : b.members()) {
			if (m.kind().equals(BandKits.RIDER)) {
				return false;
			}
		}
		if (b.goalKey().equals(LIE)) {
			return true;
		}
		BoardPlaces.Place p = b.goalKey().isEmpty() ? null : BoardPlaces.get(server, b.goalKey());
		if (p == null || p.dist(b.goal()) > LyingInWait.HIDE_FAR) {
			return false;
		}
		return switch (p.kind()) {
			case CROSSROADS, LANDMARK, RUIN, WELL -> Math.floorMod(Objects.hash(b.id(), b.until()), LIE_ONE_IN) == 0;
			default -> false;
		};
	}

	/** A clan patrol's ambush ({@link LyingInWait}): for the other clan's men on patrol, and a player its clan counts a foe. */
	static final LyingInWait.Ambush AMBUSH = new LyingInWait.Ambush() {
		@Override
		public boolean lies(MinecraftServer server, Bands.Band b) {
			return ClanPatrols.lies(server, b);
		}

		@Override
		public boolean prey(ServerLevel level, Bands.Band b, LivingEntity e) {
			if (e instanceof ServerPlayer p) {
				return !p.isCreative() && !p.isSpectator() && !StoryHard.shackled(p) && Reputation.get(p, b.home()) <= Reputation.HOSTILE
					&& !Careers.passes(p, b.home());
			}
			Bands.Band o = e.hasAttached(Bands.BAND_OF) ? Bands.of(e) : null;
			return o != null && o.kindOf() == Bands.BandKind.PATROL && foes(level.getServer(), b.home(), o.home());
		}

		@Override
		public void sprang(ServerLevel level, Bands.Band b, List<Mob> us, LivingEntity foe) {
			Bands.Band other = Bands.of(foe);
			List<LivingEntity> them = new ArrayList<>(List.of(foe));
			if (other != null) {
				them.addAll(LyingInWait.up(level, other));
			}
			LyingInWait.clash(us, them);
			if (other != null) {
				shout(level, b, us, other, level.getGameTime(), "ambush");
			} else if (foe instanceof ServerPlayer p) {
				Callouts.say(us.getFirst(), "ambush", p, true, p.getDisplayName());
			}
		}
	};

	// ---- the test command --------------------------------------------------------------------------------------------------

	/** Clan patrols sent to {@code player}: how many (0: they can't be). */
	private static int summon(ServerPlayer player, String what) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = Factions.level(server);
		Faction akane = BlossomClans.head(server, BlossomClans.Clan.AKANE), sumi = BlossomClans.head(server, BlossomClans.Clan.SUMI);
		if (player.level() != level || akane == null || sumi == null) {
			return 0;
		}
		BlockPos to = player.blockPosition();
		return switch (what) {
			case "ride" -> send(level, akane, to.offset(48, 0, 0), to, "", BandKits.RIDER, BandKits.RIDER, BandKits.RIDER);
			case "walk" -> send(level, sumi, to.offset(-48, 0, 0), to, "", "guard", "guard", "archer");
			case "meet" -> send(level, akane, to.offset(48, 0, 0), to, "", BandKits.RIDER, BandKits.RIDER, "guard", "guard")
				+ send(level, sumi, to.offset(-48, 0, 0), to, "", "guard", "guard", "guard", "archer");
			case "ambush" -> send(level, sumi, to.offset(0, 0, 40), to.offset(0, 0, 40), LIE, "guard", "guard", "guard", "archer")
				+ send(level, akane, to.offset(0, 0, -48), to.offset(0, 0, 40), "", "guard", "guard", "guard", "archer");
			default -> 0;
		};
	}

	private static int send(ServerLevel level, Faction home, BlockPos from, BlockPos to, String key, String... kinds) {
		List<Bands.Member> members = new ArrayList<>();
		for (String kind : kinds) {
			members.add(new Bands.Member(kind, "", new CompoundTag(), BandKits.power(kind)));
		}
		long now = level.getGameTime();
		String id = "patrol-" + home.id() + "-" + Long.toString(now, 36) + "-test";
		boolean lying = key.equals(LIE);
		Bands.put(level.getServer(), new Bands.Band(id, Bands.BandKind.PATROL.key(), home.id(), "", home.seat(), from, to, key,
			lying ? Bands.STAY : Bands.TRAVEL, lying ? now + Bands.STAY_LEAST : now, "", members, now, 0));
		return 1;
	}
}
