package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Castles seized and taken back (Andy's castle pick c5, 2026-12-19: "any of our castles can be seized by a usurper or
 * bandits and must be taken back"). Now and then ({@link #CHANCE} a day for each realm, at most one castle held at a
 * time, none oftener than {@link #GAP_DAYS} days a realm) a realm's seat, a kingdom's or a fiefdom's, is seized: by a
 * band of masked bandits, or by a pretender and the sellswords they have hired. It happens out of every player's sight, once
 * the castle is loaded ({@link #HIDE}): the band comes in as a camp of its own ({@link FactionType#BARBARIAN}, at war
 * with the realm), its chief on the throne and its {@link #BAND} hands through the hall, and the realm's ruler is driven
 * down into the panic room under the throne, where they hold out ({@link Castle.Keep#cellar}). Word goes round.
 * <p>
 * It must be taken back: bring the chief down (the camp falls as any camp does, {@link Camps}; whoever helped is thanked
 * by every realm), or let the realm's own guards do it, and the ruler comes up to the throne again and the realm is told
 * its castle is its own. Left in their hands for {@link #HOLD_DAYS} days, the realm buys them off: they leave with
 * {@link #RANSOM} of its treasury. The castle itself is never harmed (no camp rot: {@link Holds}).
 */
final class CastleSeizures {
	/** Each day, the chance a realm's castle is seized; never twice in this many days for one realm; how long they hold it before they're bought off. */
	static final float CHANCE = 0.02F;
	static final long GAP_DAYS = 20L, HOLD_DAYS = 7L;
	/** What the realm pays to be rid of them (its treasury's share). */
	static final double RANSOM = 0.4;
	/** The band's hands (besides its chief), and how far each keeps from the spot it is given. */
	static final int BAND = 8, ROAM = 10;
	/** Nobody this near the throne when they come in; the castle must be loaded (a player within this) for them to. */
	static final double HIDE = 64.0, LOADED = 192.0;
	/** How often (ticks) seizures are looked at. */
	static final int CHECK_TICKS = 100;
	/** What holds it. */
	static final String BANDITS = "bandits", PRETENDER = "pretender";

	/** A seized (or about to be seized) castle: by whom, the camp that holds it (-1: not in yet), since what day. */
	record Seizure(String by, int camp, long day) {
		static final Codec<Seizure> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("by").forGetter(Seizure::by),
			Codec.INT.fieldOf("camp").forGetter(Seizure::camp),
			Codec.LONG.fieldOf("day").forGetter(Seizure::day)
		).apply(i, Seizure::new));
	}

	/** By realm id (as text): its seizure under way. */
	static final AttachmentType<Map<String, Seizure>> SEIZED = AttachmentRegistry.create(JaymosKingdoms.id("castle_seizures"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Seizure.CODEC)));
	/** By realm id (as text): the day its castle was last seized. */
	static final AttachmentType<Map<String, Long>> LAST = AttachmentRegistry.create(JaymosKingdoms.id("castle_seizures_last"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private static long lastDay = -1L;

	private CastleSeizures() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CastleSeizures::tick);
	}

	/** Whether {@code realm}'s castle is held against it now. */
	static boolean seized(MinecraftServer server, int realm) {
		Seizure s = Factions.level(server).getAttachedOrElse(SEIZED, Map.of()).get(Integer.toString(realm));
		return s != null && s.camp() >= 0;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % CHECK_TICKS != 0) {
			return;
		}
		long day = Production.day(server);
		Map<String, Seizure> seized = level.getAttachedOrElse(SEIZED, Map.of());
		if (day != lastDay) {
			lastDay = day;
			if (seized.isEmpty()) {
				choose(level, day);
				seized = level.getAttachedOrElse(SEIZED, Map.of());
			}
		}
		for (Map.Entry<String, Seizure> e : Map.copyOf(seized).entrySet()) {
			Faction realm = Factions.get(server, Integer.parseInt(e.getKey()));
			if (realm == null || realm.fallen()) {
				drop(level, e.getKey());
				continue;
			}
			Seizure s = e.getValue();
			if (s.camp() < 0) {
				takeIn(level, realm, s, day);
			} else {
				hold(level, realm, s, day);
			}
		}
	}

	/** Maybe a realm's castle is marked to be seized (it happens when it's next loaded and nobody's watching). */
	private static void choose(ServerLevel level, long day) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		Map<String, Long> last = level.getAttachedOrElse(LAST, Map.of());
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || (f.type() != FactionType.KINGDOM && f.type() != FactionType.FIEFDOM) || Factions.keep(server, f.id()) == null
				|| FarRealms.sacred(server, f) || HonorCity.is(server, f)) {
				continue;
			}
			Long was = last.get(Integer.toString(f.id()));
			if (was != null && day - was < GAP_DAYS || random.nextFloat() >= CHANCE) {
				continue;
			}
			Map<String, Seizure> seized = new HashMap<>(level.getAttachedOrElse(SEIZED, Map.of()));
			seized.put(Integer.toString(f.id()), new Seizure(random.nextBoolean() ? BANDITS : PRETENDER, -1, day));
			level.setAttached(SEIZED, Map.copyOf(seized));
			JaymosKingdoms.LOGGER.info("The castle of {} is marked to be seized", f.name());
			// (one at a time)
			return;
		}
	}

	/** The band comes in, if the castle is loaded and nobody is watching its hall. */
	private static void takeIn(ServerLevel level, Faction realm, Seizure s, long day) {
		MinecraftServer server = level.getServer();
		Castle.Keep keep = Factions.keep(server, realm.id());
		if (keep == null) {
			drop(level, Integer.toString(realm.id()));
			return;
		}
		double near = nearest(level, keep.hall());
		if (near < HIDE || near > LOADED || !level.isPositionEntityTicking(keep.throne()) || !level.isPositionEntityTicking(keep.hall())) {
			return;
		}
		RandomSource random = level.getRandom();
		boolean bandits = s.by().equals(BANDITS);
		String kind = bandits ? IllagerSites.BANDIT : Camps.BARBARIAN;
		long now = level.getGameTime();
		Faction camp = Faction.create(Factions.nextId(server), FactionType.BARBARIAN, Camps.name(server, random),
			DyeColor.values()[random.nextInt(DyeColor.values().length)], keep.throne(), List.of());
		Factions.put(server, camp);
		int id = camp.id();
		Camps.putData(server, id, new Camps.CampData(keep.throne(), Direction.NORTH, now, now, day, -1L, List.of(), 0L, Map.of(), kind, 0, 0));
		// (the castle is the realm's: nothing of it rots when they're gone, and the builders leave it be)
		BoundingBox hall = BoundingBox.fromCorners(keep.hall().offset(-ROAM, -4, -ROAM), keep.hall().offset(ROAM, 8, ROAM));
		Holds.update(server, id, h -> h.withGrim(JaymosKingdoms.MOD_ID + ":seized_castle", List.of()).withErected(true).withGuarded(hall));
		Factions.putKeep(server, id, keep);
		Camps.takeSides(server, id, kind);
		Relations.set(server, id, realm.id(), Relation.WAR);
		// the ruler down into the panic room
		if (realm.leader().isPresent() && level.getEntity(realm.leader().get()) instanceof Mob ruler && ruler.isAlive()) {
			ruler.snapTo(keep.cellar().getX() + 0.5, keep.cellar().getY(), keep.cellar().getZ() + 0.5, ruler.getYRot(), 0.0F);
			ruler.setHomeTo(keep.cellar(), 2);
			ruler.getNavigation().stop();
		}
		// the chief on the throne, the hands through the hall
		Faction crowned = KingdomEvents.crown(level, Factions.get(server, id));
		if (crowned.leader().isPresent() && level.getEntity(crowned.leader().get()) instanceof Folk chief) {
			chief.snapTo(keep.throne().getX() + 0.5, keep.throne().getY(), keep.throne().getZ() + 0.5, chief.getYRot(), 0.0F);
			chief.setHomeTo(keep.throne(), 3);
			IllagerSites.dress(chief, id, bandits);
		}
		for (int i = 0; i < BAND; i++) {
			BlockPos at = Construction.standable(level, keep.hall().offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4), 4);
			hand(level, id, i % 3 == 0 ? keep.gate() : at == null ? keep.hall() : at, bandits);
		}
		put(level, Integer.toString(realm.id()), new Seizure(s.by(), id, day));
		Map<String, Long> last = new HashMap<>(level.getAttachedOrElse(LAST, Map.of()));
		last.put(Integer.toString(realm.id()), day);
		level.setAttached(LAST, Map.copyOf(last));
		KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.seized." + s.by(), realm.name(), camp.name())
			.withStyle(ChatFormatting.RED));
		JaymosKingdoms.LOGGER.info("The castle of {} is seized by the {} of {}", realm.name(), s.by(), camp.name());
	}

	/** One of the band, at {@code at}. */
	private static void hand(ServerLevel level, int campId, BlockPos at, boolean bandit) {
		MinecraftServer server = level.getServer();
		Faction camp = Factions.get(server, campId);
		Folk folk = camp == null ? null : JaymosKingdoms.FOLK.create(level, EntitySpawnReason.EVENT);
		if (folk == null) {
			return;
		}
		folk.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
		folk.setup(Folk.BARBARIAN, camp, at, ROAM);
		IllagerSites.dress(folk, campId, bandit);
		level.addFreshEntity(folk);
		Factions.update(server, campId, f -> f.withHoldings(f.holdings().adjust(Folk.BARBARIAN, 1)));
		McaCompat.handOver(level, folk);
	}

	/** A castle held: taken back once its camp has fallen; bought back after {@link #HOLD_DAYS}. */
	private static void hold(ServerLevel level, Faction realm, Seizure s, long day) {
		MinecraftServer server = level.getServer();
		Faction camp = Factions.get(server, s.camp());
		Castle.Keep keep = Factions.keep(server, realm.id());
		if (camp == null || camp.fallen()) {
			restore(level, realm, keep);
			drop(level, Integer.toString(realm.id()));
			KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.seized.retaken", realm.name()).withStyle(ChatFormatting.GOLD));
			JaymosKingdoms.LOGGER.info("The castle of {} is taken back", realm.name());
			return;
		}
		if (day - s.day() < HOLD_DAYS) {
			return;
		}
		// bought off: they take their price and go
		long price = (long)(realm.treasury() * RANSOM);
		Factions.update(server, realm.id(), f -> f.withTreasury(Math.max(0L, f.treasury() - price)));
		Factions.update(server, camp.id(), f -> f.withFallen(true).withLeader(Optional.empty())
			.withHoldings(f.holdings().withRoster(Map.of()).withVacancies(Map.of())));
		Relations.set(server, camp.id(), realm.id(), Relation.NEUTRAL);
		if (keep != null) {
			AABB around = new AABB(keep.hall()).inflate(LOADED / 2);
			for (Folk f : level.getEntitiesOfClass(Folk.class, around, f -> f.factionId() == camp.id())) {
				f.discard();
			}
			McaCompat.scatterRaiders(level, camp.id(), around);
		}
		restore(level, realm, keep);
		drop(level, Integer.toString(realm.id()));
		KingdomEvents.announce(server, Component.translatable("message.jaymoskingdoms.seized.bought_off", realm.name(), camp.name())
			.withStyle(ChatFormatting.YELLOW));
		JaymosKingdoms.LOGGER.info("{} buys its castle back from {} for {}", realm.name(), camp.name(), price);
	}

	/** The realm's ruler up from the panic room to the throne again (if about). */
	private static void restore(ServerLevel level, Faction realm, Castle.@Nullable Keep keep) {
		if (keep != null && realm.leader().isPresent() && level.getEntity(realm.leader().get()) instanceof Mob ruler && ruler.isAlive()) {
			ruler.setHomeTo(keep.throne(), 3);
		}
	}

	private static void put(ServerLevel level, String key, Seizure s) {
		Map<String, Seizure> seized = new HashMap<>(level.getAttachedOrElse(SEIZED, Map.of()));
		seized.put(key, s);
		level.setAttached(SEIZED, Map.copyOf(seized));
	}

	private static void drop(ServerLevel level, String key) {
		Map<String, Seizure> seized = new HashMap<>(level.getAttachedOrElse(SEIZED, Map.of()));
		seized.remove(key);
		level.setAttached(SEIZED, Map.copyOf(seized));
	}

	private static double nearest(ServerLevel level, BlockPos at) {
		double best = Double.MAX_VALUE;
		for (ServerPlayer p : level.players()) {
			best = Math.min(best, Math.sqrt(p.distanceToSqr(at.getX() + 0.5, at.getY(), at.getZ() + 0.5)));
		}
		return best;
	}
}
