package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;

/**
 * (Andy's field-battle pick a3, 2026-12-19) Knights and commanders held for ransom. The winners of a field battle take
 * the loser's commander, and some of its knights (its riders), who lie downed on the field: in chains there at first
 * ({@link Captives}: a player can break their chains and bring them home, as any captive), then, once nobody is looking,
 * taken on into the winning realm's cells ({@link Hearings#holdRansom}). There they wait on their ransom: anyone can pay
 * it to the jailer ({@link Breakouts}' pay-for, the ransom in the fine's place, and it goes to the captors' chest), beg
 * the ruler for them, or break them out as any prisoner. When it falls due their own realm pays it if its chest will
 * bear it; if not they're kept a while longer, and let go after {@link #WAITS} waits. Let out, a knight walks off home.
 */
final class FieldRansoms {
	/** Their charge in the cells ({@link Hearings.Crook#crime}). */
	static final String CRIME = "ransom";
	/** A knight's ransom and a commander's (in coins; doubled in a great war); at most this many taken from one field. */
	static final int KNIGHT = 15, COMMANDER = 40, MOST = 4;
	/** A downed rider is taken this often. */
	static final float RIDER_TAKEN = 0.5F;
	/** Taken on to the cells this long after the field at the soonest, when nobody can see them. */
	static final long TAKE_AFTER = 600L;
	/** The ransom falls due this long after they're shut in; unpaid, it's asked again after this; let go after this many. */
	static final long DUE = 5L * 24000L, AGAIN = 2L * 24000L;
	static final int WAITS = 3;
	/** A chained knight left unfound this long is forgotten. */
	static final long FORGET = 10L * 24000L;
	/** A knight walking home: gone once no player is this near, or after this long. */
	static final double GONE_RANGE = 48.0;
	static final long HOMEWARD_MOST = 2400L;

	/** One held for ransom: who holds them, whence they are, the ransom, when taken, whether in the cells yet, how many times it went unpaid. */
	record Ransom(int captor, int home, int price, long taken, boolean celled, int waits) {
		static final Codec<Ransom> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("captor").forGetter(Ransom::captor),
			Codec.INT.fieldOf("home").forGetter(Ransom::home),
			Codec.INT.fieldOf("price").forGetter(Ransom::price),
			Codec.LONG.fieldOf("taken").forGetter(Ransom::taken),
			Codec.BOOL.fieldOf("celled").forGetter(Ransom::celled),
			Codec.INT.optionalFieldOf("waits", 0).forGetter(Ransom::waits)
		).apply(i, Ransom::new));
	}

	/** On the Overworld: those held for ransom, by their id. Saved. */
	static final AttachmentType<Map<String, Ransom>> RANSOMS = AttachmentRegistry.create(JaymosKingdoms.id("field_ransoms"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Ransom.CODEC)));

	/** Knights let go, walking home: since when. */
	private static final Map<UUID, Long> HOMEWARD = new HashMap<>();
	/** Where each is walking to. */
	private static final Map<UUID, Integer> HOMES = new HashMap<>();

	private FieldRansoms() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FieldRansoms::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HOMEWARD.clear();
			HOMES.clear();
		});
	}

	/** Whether the winners of {@code b} hold to ransom: a realm beating a realm (not its own risers, nor the dead). */
	static boolean may(MinecraftServer server, FieldBattles.Battle b, int winner) {
		Faction won = Factions.get(server, b.host(winner).lead), lost = Factions.get(server, b.host(1 - winner).lead);
		return won != null && lost != null && won.type().isRealm() && lost.type().isRealm() && won.id() != lost.id()
			&& !b.host(1 - winner).has(FieldBattles.H_DEAD) && b.kind() != FieldBattles.K_REBELLION;
	}

	/** {@code v}, of {@code home}, downed in the field, is taken by {@code captor} for ransom: in chains where they lie for now. */
	static void take(ServerLevel level, Villager v, Faction captor, Faction home, boolean commander, boolean great) {
		Captives.hold(level, v, home);
		int price = (commander ? COMMANDER : KNIGHT) * (great ? 2 : 1);
		put(level.getServer(), v.getUUID(), new Ransom(captor.id(), home.id(), price, level.getGameTime(), false, 0));
	}

	static boolean heldForRansom(net.minecraft.world.entity.Entity body) {
		return body instanceof Villager && body.level() instanceof ServerLevel level
			&& all(level.getServer()).containsKey(body.getUUID().toString());
	}

	private static Map<String, Ransom> all(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(RANSOMS, Map.of());
	}

	private static void put(MinecraftServer server, UUID id, @org.jspecify.annotations.Nullable Ransom r) {
		ServerLevel overworld = Factions.level(server);
		Map<String, Ransom> map = new HashMap<>(overworld.getAttachedOrElse(RANSOMS, Map.of()));
		if (r == null) {
			map.remove(id.toString());
		} else {
			map.put(id.toString(), r);
		}
		overworld.setAttached(RANSOMS, map);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % 40 != 21) {
			return;
		}
		for (Map.Entry<String, Ransom> e : Map.copyOf(all(server)).entrySet()) {
			Ransom r = e.getValue();
			UUID id;
			try {
				id = UUID.fromString(e.getKey());
			} catch (IllegalArgumentException ex) {
				continue;
			}
			Entity found = level.getEntity(id);
			if (r.celled()) {
				if (Hearings.crook(server, id) == null) {
					// (out of the cells: paid for, begged free, broken out)
					put(server, id, null);
				}
				continue;
			}
			if (!(found instanceof Villager v)) {
				if (now - r.taken() > FORGET) {
					put(server, id, null);
				}
				continue;
			}
			if (!v.isAlive() || !Captives.bound(v)) {
				// (a player broke their chains: they're bringing them home)
				put(server, id, null);
				continue;
			}
			Faction captor = Factions.get(server, r.captor());
			if (captor == null || captor.fallen()) {
				continue;
			}
			if (now - r.taken() >= TAKE_AFTER && !Board.inPlainView(level, v.blockPosition())) {
				// taken on to the captors' cells, unseen
				Captives.unhold(v);
				Hearings.holdRansom(level, v, captor, r.price(), now + DUE);
				put(server, id, new Ransom(r.captor(), r.home(), r.price(), r.taken(), true, 0));
			}
		}
		for (Iterator<Map.Entry<UUID, Long>> it = HOMEWARD.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> e = it.next();
			Entity found = level.getEntity(e.getKey());
			if (!(found instanceof PathfinderMob m) || !m.isAlive()) {
				it.remove();
				HOMES.remove(e.getKey());
				continue;
			}
			Faction home = Factions.get(server, HOMES.getOrDefault(e.getKey(), -1));
			if (now - e.getValue() > HOMEWARD_MOST || !Raids.playerNear(level, m.blockPosition(), GONE_RANGE)) {
				// (out of sight on the road home)
				it.remove();
				HOMES.remove(e.getKey());
				McaCompat.vanish(m);
				continue;
			}
			if (home != null && (m.getNavigation().isDone() || now % 200 == 21)) {
				Vec3 to = Vec3.atBottomCenterOf(home.seat()).subtract(m.position());
				Vec3 step = m.position().add(new Vec3(to.x, 0.0, to.z).normalize().scale(24.0));
				m.getNavigation().moveTo(step.x, m.getY(), step.z, 0.6);
			}
		}
	}

	/** (Hearings, each pass over the held) {@code knight}, held in {@code f}'s cells: kept in, and their realm pays when it falls due. */
	static void held(ServerLevel level, PathfinderMob knight, Faction f, Hearings.Crook c, long now) {
		MinecraftServer server = level.getServer();
		if (now < c.until()) {
			if (knight.position().distanceTo(Vec3.atBottomCenterOf(c.cell())) > 4.0) {
				Vec3 at = Vec3.atBottomCenterOf(c.cell());
				knight.teleportTo(at.x, at.y, at.z);
			}
			return;
		}
		Ransom r = all(server).get(knight.getUUID().toString());
		Faction home = r == null ? null : Factions.get(server, r.home());
		int price = c.notoriety();
		if (home != null && !home.fallen() && home.treasury() >= price) {
			// their realm pays: the knight goes home
			Factions.update(server, home.id(), x -> x.withTreasury(Math.max(0L, x.treasury() - price)));
			Factions.update(server, f.id(), x -> x.withTreasury(x.treasury() + price));
			Speech.say(level, knight, Component.translatable("speech.jaymoskingdoms.field.ransom.paid." + level.getRandom().nextInt(3), home.name()),
				Speech.GOLD, 12.0);
			let(level, knight, f);
			return;
		}
		int waits = r == null ? WAITS : r.waits() + 1;
		if (waits >= WAITS) {
			// (no one will pay: let go for nothing)
			Speech.say(level, knight, Component.translatable("speech.jaymoskingdoms.field.ransom.unpaid." + level.getRandom().nextInt(3)), Speech.WHITE, 12.0);
			let(level, knight, f);
			return;
		}
		put(server, knight.getUUID(), new Ransom(r.captor(), r.home(), r.price(), r.taken(), true, waits));
		Hearings.ransomDue(server, knight.getUUID(), now + AGAIN);
	}

	private static void let(ServerLevel level, PathfinderMob knight, Faction f) {
		Hearings.upTheStair(level, knight, f);
		homeward(level, knight);
	}

	/** (Breakouts.paid) The ransom for {@code knight}, paid to the jailer by a player: it goes into {@code f}'s chest. */
	static void paid(ServerLevel level, PathfinderMob knight, Faction f) {
		Hearings.Crook c = Hearings.crook(level.getServer(), knight.getUUID());
		if (c == null || !CRIME.equals(c.crime())) {
			return;
		}
		int price = c.notoriety();
		Factions.update(level.getServer(), f.id(), x -> x.withTreasury(x.treasury() + price));
	}

	/** {@code knight}, let go: off home to their own realm. */
	static void homeward(ServerLevel level, PathfinderMob knight) {
		Ransom r = all(level.getServer()).get(knight.getUUID().toString());
		put(level.getServer(), knight.getUUID(), null);
		HOMEWARD.put(knight.getUUID(), level.getGameTime());
		if (r != null) {
			HOMES.put(knight.getUUID(), r.home());
		}
	}
}
