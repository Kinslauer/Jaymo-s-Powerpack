package com.jaymoskingdoms;

import com.jaymoskingdoms.blossomland.BlossomDress;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.seas.Mohknee;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.conczin.mca.entity.VillagerEntityMCA;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Ronin on Mohknee's roads (Andy's Chimera's Knights pick k4; theblackchimera's ronin and ronin archer): swords and bows
 * without a lord, one or two together ({@link #roll}), who go from crossroads to inn to shrine as a board band
 * ({@link Bands.BandKind#RONIN}). Each is an old hand for hire ({@link Drifters}, {@link Veterans}): coin in hand takes one
 * on, as it does any drifter, and they leave the road for you.
 * <p>
 * Come within {@link #TALK} blocks and one stops you, once a day each. Half of those with a sword ({@link #duelist}) want to
 * try you: a fair bout ({@link Duels#bout}), nobody killed, nothing staked. The rest, and every one after a bout you've won,
 * will hear about work. The band waits while one of them talks or fights ({@link #holds}).
 */
final class RoadRonin {
	/** How many bands there are at most (one for every two of Mohknee's villages, inns and taverns). */
	static final int BANDS = 4, PLACES_EACH = 2;
	/** One band in this many is two together; one ronin in this many has a bow; one in this many was once a lord's champion ({@link Veterans#KNIGHT}). */
	static final int PAIR_ONE_IN = 3, ARCHER_ONE_IN = 4, CHAMPION_ONE_IN = 4;
	/** One in this many wears the straw mino over the shoulders. */
	static final int MINO_ONE_IN = 4;
	/** They stop a player this near (blocks); the same one no more often than this (ticks); looked for this often (ticks). */
	static final double TALK = 6.0;
	static final long AGAIN = 24000L;
	static final int LOOK_EVERY = 20;
	/** The band waits this long at most for an answer (ticks). */
	static final long WAIT = 400L;
	/** A bout's blows: how hard and how often, for an old hand and a champion. */
	static final float[] HARM = {3.0F, 4.0F};
	static final int[] PACE = {26, 22};
	static final int LINES = 3;
	static final String[] ATTIRE = {"black", "blue", "branch", "crimson", "cyan", "dark_gray", "gold", "green", "grey", "pale", "purple", "red", "white", "yellow"};
	static final String[] HATS = {"toroigasa", "sandogasa", "roningasa", ""};

	/** What they are among a band's people ({@link BandKits}); their side; the entity tag on each (saved). */
	static final String MAN = "ronin", ARCHER = "ronin_archer", SIDE = "ronin", TAG = "jaymoskingdoms_road_ronin";

	/** One who has stopped a player, and till when his band waits for it (game time). */
	private record Talk(UUID ronin, UUID player, long until) {
	}

	/** Band → its talk now. */
	private static final Map<String, Talk> TALKS = new HashMap<>();
	/** ronin|player → when they may speak to them again (game time). */
	private static final Map<String, Long> SPOKE = new HashMap<>();

	private RoadRonin() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % LOOK_EVERY == 13) {
				look(Factions.level(server));
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TALKS.clear();
			SPOKE.clear();
		});
		// (test hooks for gamemasters: a ronin, or a band of road bandits lying in wait, on the road by you)
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("roadfolk").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("ronin").executes(c -> send(c.getSource().getPlayerOrException(), Bands.BandKind.RONIN, List.of(MAN, ARCHER))))
				.then(Commands.literal("bandits").executes(c -> send(c.getSource().getPlayerOrException(), Bands.BandKind.HIGHWAYMEN,
					List.of(Highwaymen.MAN, Highwaymen.MAN, Highwaymen.ARCHER, Highwaymen.MAN)))))));
	}

	// ---- who they are ----------------------------------------------------------------------------------------------------

	/** {@code e} is a ronin of the roads nobody has taken on yet. */
	static boolean is(@Nullable Entity e) {
		return e instanceof Villager && e.entityTags().contains(TAG) && Drifters.unhired(e);
	}

	/** This one would rather cross blades than talk of work (the same one always would, or never). */
	static boolean duelist(Entity e) {
		return Math.floorMod(e.getUUID().hashCode() >>> 5, 2) == 0 && !(e instanceof Mob m && Comrades.ranged(m));
	}

	/** Where their bands belong: Mohknee's villages, inns and taverns, one in {@link #PLACES_EACH}, up to {@link #BANDS}. */
	static List<BoardPlaces.Place> homes(MinecraftServer server) {
		List<BoardPlaces.Place> all = new ArrayList<>();
		for (BoardPlaces.Place p : BoardPlaces.all(server)) {
			if ((p.kind() == BoardPlaces.Kind.VILLAGE || p.kind() == BoardPlaces.Kind.INN || p.kind() == BoardPlaces.Kind.TAVERN)
				&& Mohknee.on(p.pos().getX(), p.pos().getZ())) {
				all.add(p);
			}
		}
		all.sort(Comparator.comparing(BoardPlaces.Place::key));
		List<BoardPlaces.Place> out = new ArrayList<>();
		for (int i = 0; i < all.size() && out.size() < BANDS; i += PLACES_EACH) {
			out.add(all.get(i));
		}
		return out;
	}

	/** A new band, on paper: mostly one alone, now and then two. */
	static List<String> roll(RandomSource random) {
		List<String> out = new ArrayList<>();
		int n = random.nextInt(PAIR_ONE_IN) == 0 ? 2 : 1;
		for (int i = 0; i < n; i++) {
			out.add(random.nextInt(ARCHER_ONE_IN) == 0 ? ARCHER : MAN);
		}
		return out;
	}

	/** A ronin, new at {@code at}: an old hand for hire in the attire, with a blade or a yumi. Null if one couldn't be made. */
	static @Nullable Mob make(ServerLevel level, BlockPos at, boolean archer) {
		RandomSource random = level.getRandom();
		VillagerEntityMCA v = Drifters.make(level, Vec3.atBottomCenterOf(at), null, random.nextInt(CHAMPION_ONE_IN) == 0 ? Veterans.KNIGHT : Veterans.VETERAN,
			level.getGameTime());
		if (v == null) {
			return null;
		}
		// (they keep to their road, not moving along as a drifter by a town does)
		v.setAttached(Drifters.DRIFTER, Long.MAX_VALUE / 2);
		v.addTag(TAG);
		MohkneeGang.kosode(level, v);
		// (a guard's trade, so they stand and fight when struck: FrontierCast)
		FrontierCast.ready(v, SIDE, FrontierCast.STAYS, true);
		FrontierCast.arm(v, EquipmentSlot.MAINHAND, EasternArms.stack(archer ? "yumi" : Veterans.grade(v) == Veterans.KNIGHT ? "steel_katana" : "iron_katana"));
		String hat = archer ? HATS[0] : HATS[random.nextInt(HATS.length)];
		Highwaymen.wear(v, EquipmentSlot.HEAD, hat.isEmpty() ? new ItemStack(BlossomDress.STRAW_HAT) : BlossomArmour.piece(hat));
		Highwaymen.wear(v, EquipmentSlot.CHEST, BlossomArmour.piece("ronin_attire_" + ATTIRE[random.nextInt(ATTIRE.length)]));
		Highwaymen.wear(v, EquipmentSlot.LEGS, BlossomArmour.piece("travellers_leggings"));
		Highwaymen.wear(v, EquipmentSlot.FEET, random.nextInt(MINO_ONE_IN) == 0 ? BlossomArmour.piece("ronin_mino") : new ItemStack(Items.LEATHER_BOOTS));
		return v;
	}

	/** (Drifters.takeOn) {@code v} is somebody's hired hand now: on their side, not the road's. */
	static void hired(Villager v) {
		if (v.entityTags().contains(TAG)) {
			FrontierCast.release(v);
		}
	}

	// ---- meeting one -------------------------------------------------------------------------------------------------------

	/** Any ronin near a player, on nobody's heels, has a word. */
	private static void look(ServerLevel level) {
		long now = level.getGameTime();
		SPOKE.values().removeIf(at -> now >= at);
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || p.isCreative() || !p.isAlive() || Downed.isDowned(p) || Menus.asking(p) || Approaches.engaged(p.getUUID())
				|| Duels.busy(p.getUUID()) || p.tickCount - p.getLastHurtByMobTimestamp() < 120) {
				continue;
			}
			for (Villager v : level.getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(TALK), RoadRonin::is)) {
				String key = v.getUUID() + "|" + p.getUUID();
				String band = v.getAttached(Bands.BAND_OF);
				if (SPOKE.containsKey(key) || band == null || TALKS.containsKey(band) || Downed.isDowned(v) || Captives.bound(v) || Comrades.target(v) != null
					|| Duels.busy(v.getUUID()) || !v.hasLineOfSight(p) || Introductions.wary(p, v)) {
					continue;
				}
				SPOKE.put(key, now + AGAIN);
				TALKS.put(band, new Talk(v.getUUID(), p.getUUID(), now + WAIT));
				offer(level, p, (VillagerEntityMCA)v, duelist(v) ? "duel" : "work", duelist(v));
				break;
			}
		}
	}

	/** {@code v} has something to say to {@code p}: {@code line}, with a bout on offer or only work. */
	private static void offer(ServerLevel level, ServerPlayer p, VillagerEntityMCA v, String line, boolean bout) {
		v.getNavigation().stop();
		v.getLookControl().setLookAt(p, 30.0F, 30.0F);
		int cost = Veterans.price(v);
		long price = Money.worth(cost);
		List<Menus.Choice> choices = new ArrayList<>();
		if (bout) {
			choices.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.ronin.duel"), q -> duel(level, q, v)));
		}
		choices.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.ronin.hire", Money.text(p, price)), Money.canPay(p, price), q -> hire(level, q, v, cost)));
		choices.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.ronin.leave"), q -> say(level, v, q, "leave")));
		Menus.ask(p, v, Component.translatable("speech.jaymoskingdoms.ronin." + line + "." + level.getRandom().nextInt(LINES)), choices);
	}

	private static void hire(ServerLevel level, ServerPlayer p, VillagerEntityMCA v, int cost) {
		if (!is(v) || !v.isAlive() || Downed.isDowned(v) || !Money.canPay(p, Money.worth(cost))) {
			return;
		}
		Money.charge(p, Money.worth(cost));
		Drifters.takeOn(level, p, v, cost);
	}

	private static void duel(ServerLevel level, ServerPlayer p, VillagerEntityMCA v) {
		int rank = Veterans.grade(v) == Veterans.KNIGHT ? 1 : 0;
		if (!is(v) || !Duels.bout(level, p, v, HARM[rank], PACE[rank], outcome -> ended(level, p, v, outcome))) {
			say(level, v, p, "not_now");
		}
	}

	private static void ended(ServerLevel level, ServerPlayer p, VillagerEntityMCA v, Duels.Outcome outcome) {
		if (!v.isAlive() || outcome == Duels.Outcome.OFF) {
			return;
		}
		// (nothing is owed from one bout to the next, and the last blow of it is no quarrel)
		v.setLastHurtByMob(null);
		v.setHealth(v.getMaxHealth());
		if (outcome == Duels.Outcome.WON && is(v) && p.isAlive() && !Menus.asking(p)) {
			String band = v.getAttached(Bands.BAND_OF);
			if (band != null) {
				TALKS.put(band, new Talk(v.getUUID(), p.getUUID(), level.getGameTime() + WAIT));
			}
			offer(level, p, v, "won", false);
		} else {
			say(level, v, p, outcome == Duels.Outcome.LOST ? "lost" : outcome == Duels.Outcome.WON ? "won" : "draw");
		}
	}

	private static void say(ServerLevel level, Villager v, ServerPlayer p, String line) {
		Speech.sayTo(level, v, p, Component.translatable("speech.jaymoskingdoms.ronin." + line + "." + level.getRandom().nextInt(LINES)), Speech.WHITE);
	}

	/** (Bands.live) Band {@code b} waits where it is: one of {@code here} is talking to someone, or in a bout. */
	static boolean holds(ServerLevel level, Bands.Band b, List<Mob> here) {
		for (Mob m : here) {
			if (Duels.busy(m.getUUID())) {
				return true;
			}
		}
		Talk t = TALKS.get(b.id());
		if (t == null) {
			return false;
		}
		Entity ronin = level.getEntity(t.ronin());
		ServerPlayer p = level.getServer().getPlayerList().getPlayer(t.player());
		if (level.getGameTime() >= t.until() || p == null || ronin == null || p.level() != level || p.distanceTo(ronin) > Menus.REACH * 2.0 || !Menus.askedBy(p, ronin)) {
			TALKS.remove(b.id());
			return false;
		}
		for (Mob m : here) {
			m.getNavigation().stop();
		}
		return true;
	}

	// ---- the test command --------------------------------------------------------------------------------------------------

	private static int send(ServerPlayer player, Bands.BandKind kind, List<String> kinds) {
		ServerLevel level = Factions.level(player.level().getServer());
		if (player.level() != level) {
			return 0;
		}
		List<Bands.Member> members = new ArrayList<>();
		for (String k : kinds) {
			members.add(new Bands.Member(k, "", new CompoundTag(), BandKits.power(k)));
		}
		long now = level.getGameTime();
		boolean lying = kind == Bands.BandKind.HIGHWAYMEN;
		BlockPos to = player.blockPosition(), from = lying ? to.offset(0, 0, 40) : to.offset(48, 0, 0);
		Bands.put(level.getServer(), new Bands.Band(kind.key() + "-" + Long.toString(now, 36) + "-test", kind.key(), -1, "", from, from, lying ? from : to, "",
			lying ? Bands.STAY : Bands.TRAVEL, lying ? now + Bands.STAY_LEAST : now, "", members, now, 0));
		return 1;
	}
}
