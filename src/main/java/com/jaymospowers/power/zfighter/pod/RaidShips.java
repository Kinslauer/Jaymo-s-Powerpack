package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterRaiders;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The raiders' big ship (Andy's pick: "Batter a big ship, climb in a pod and punch through its side… beat the captain, take the key,
 * ship is yours"). One of the Tinkerer's designs, of real blocks with rooms and a crew ({@code sailing.StarDesigns}, {@code
 * sailing.StarCrews} in Jaymo's Kingdoms). She comes for whoever is out here now and then, slower and far tougher than a hunter, and
 * keeps off to shoot. Batter her till her engine dies and she hangs there: come in slow in a pod, or leave a Wayfarer by an escape
 * hatch, and you break in through her side. Her captain carries the key to her wheel. Left alone she's gone after a while.
 * <p>
 * Far off she is only a {@link SpaceBody}; with a ship near she is there in blocks too, moved with it.
 */
final class RaidShips {
	// ---- tuning ----
	/** How long somebody is out here before she comes (ticks, a base and a spread), and from how far (blocks). */
	static final int EVERY = 9000, SPREAD = 9000;
	static final double FROM = 760.0;
	/** How big and how tough she is, how fast, how far off she keeps, how near she shoots and how often (ticks). */
	static final double R = 15.0, HP = 70.0, SPEED = 1.45, KEEPS_OFF = 150.0, SHOOTS = 270.0;
	static final int WAIT = 30;
	/** Nobody within this for this long and she's gone: under way, and hanging dead (blocks, ticks). */
	static final double LOSES = 1000.0;
	static final int LOSES_AFTER = 900, WAITS_FOR = 20 * 600;
	/** She is there in blocks with a ship this near, and not any more past this (blocks). */
	static final double BUILT = 230.0, UNBUILT = 300.0;
	/** Her crew besides the captain, and what each has (health). */
	static final int CREW = 5;
	static final double CREW_HP = 60.0, CAPTAIN_HP = 160.0;
	/** What is left of her hull once she's yours (share). */
	static final double LEFT = 0.4;
	/** Against a ship you walk about in: how often she sends a breaching pod (ticks), how near she must be and how many at once. */
	static final int SENDS_EVERY = 20 * 28, PODS = 2, BOARDERS = 3;
	static final double SENDS_AT = 420.0;
	/** A breaching pod: how tough, how fast, how sharply it can turn (share of the way toward its mark a tick) and how long it flies (ticks). */
	static final double POD_HP = 3.0, POD_SPEED = 2.3, POD_TURN = 0.045, POD_R = 4.0, BOARDER_HP = 45.0;
	static final int POD_FLIES = 20 * 22;
	/** She comes this much sooner for a ship you walk about in. */
	static final double SOONER = 0.5;
	/** What a breaching pod does to a hull (share). */
	static final double HOLES = 0.06;
	/** {@code SpaceBody.look}: under way, hanging dead, taken from somebody and held. */
	static final int FLYING = 0, DEAD = 1, TAKEN = 2;
	private static final Class<?>[] SHIP = {Entity.class};

	private final SpaceField field;
	private int next = -1;
	/** How long nobody has been near each that hangs here (ticks). */
	private final Map<UUID, Integer> alone = new HashMap<>();

	RaidShips(SpaceField field) {
		this.field = field;
	}

	void clear() {
		this.next = -1;
		for (SpaceBody b : this.field.bodies) {
			if (b.kind == PodFlight.RAID_SHIP && b.look == FLYING) {
				unbuild(b);
			}
		}
	}

	private static @Nullable Object ask(String cls, String method, Class<?>[] types, @Nullable Object otherwise, Object... args) {
		return KingdomsCompat.call("sailing." + cls, method, types, otherwise, args);
	}

	/** Whose {@code ship} is that isn't a player's (0: theirs). */
	static int locked(Entity ship) {
		return ask("StarCrews", "locked", SHIP, 0, ship) instanceof Integer n ? n : 0;
	}

	void tick(ServerLevel space) {
		if (!KingdomsCompat.loaded()) {
			return;
		}
		boolean about = false;
		for (int i = 0; i < this.field.bodies.size(); i++) {
			SpaceBody b = this.field.bodies.get(i);
			if (b.kind != PodFlight.RAID_SHIP || b.done) {
				continue;
			}
			about |= b.look != TAKEN;
			if (b.look == FLYING) {
				flying(space, b);
			} else {
				dead(space, b);
			}
		}
		if (about || this.field.ships.isEmpty()) {
			return;
		}
		if (this.next < 0) {
			this.next = (int) ((EVERY + this.field.random.nextInt(SPREAD)) * (this.field.ships.stream().anyMatch(ship -> ship.built() != null) ? SOONER : 1.0));
		} else if (--this.next == 0) {
			this.next = -1;
			PodSpace ship = this.field.ships.get(this.field.random.nextInt(this.field.ships.size()));
			Vec3 at = ship.shipPos();
			if (space.getNearestPlayer(at.x, at.y, at.z, 200.0, false) instanceof ServerPlayer player && ZFighterRaiders.raids(player) && !byWorld(at)) {
				come(ship);
			}
		}
	}

	/** She comes now for whoever flies nearest {@code at} (an op's test). False with nobody flying. */
	boolean comeNow(Vec3 at) {
		PodSpace ship = this.field.nearest(at, 2000.0);
		if (ship == null) {
			return false;
		}
		come(ship);
		return true;
	}

	/** Whether {@code at} is close by a world (she keeps out in the dark). */
	static boolean byWorld(Vec3 at) {
		for (int index : PodSpace.WORLDS) {
			Vec3 centre = SpaceFlight.centre(index);
			if (centre != null && centre.distanceTo(at) - SpaceFlight.size(index) < FROM * 0.4) {
				return true;
			}
		}
		return false;
	}

	/** She comes for {@code ship}. */
	void come(PodSpace ship) {
		double a = this.field.random.nextDouble() * Math.PI * 2.0;
		Vec3 at = ship.shipPos().add(Math.cos(a) * FROM, (this.field.random.nextDouble() - 0.5) * 160.0, Math.sin(a) * FROM);
		SpaceBody b = this.field.add(PodFlight.RAID_SHIP, at.x, at.y, at.z, R);
		b.maxHp = b.hp = HP;
		b.wait = 60;
		ship.notice(PodSpace.N_RAID_SHIP, 0);
	}

	// ---------------------------------------------------------------- under way

	private void flying(ServerLevel space, SpaceBody b) {
		Afloat ship = this.field.foe(b.pos(), LOSES);
		if (ship == null) {
			SpaceFlyer.go(b, SpaceFlyer.nose(b), SPEED * 0.6);
			if (++b.lost > LOSES_AFTER) {
				b.done = true;
				unbuild(b);
			}
			return;
		}
		b.lost = 0;
		Vec3 to = ship.shipPos().subtract(b.pos());
		double d = Math.max(1.0, to.length());
		Vec3 side = new Vec3(-to.z / d, 0.0, to.x / d);
		// in to her distance, then round and round it
		Vec3 want = d > KEEPS_OFF * 1.3 ? to.scale(1.0 / d) : d < KEEPS_OFF * 0.7 ? to.scale(-0.6 / d).add(side) : side.add(to.scale(0.25 / d));
		SpaceFlyer.go(b, want, d > KEEPS_OFF * 3.0 ? SPEED * 1.6 : SPEED);
		if (d < SHOOTS && --b.wait <= 0) {
			this.field.shoot(space, b, ship.shipPos(), ship.velocity(), d, false);
			b.wait = WAIT;
		}
		if (ship instanceof PodSpace pilot && pilot.built() != null && d < SENDS_AT && ++b.progress >= SENDS_EVERY) {
			b.progress = 0;
			send(space, b, pilot);
		}
		if (b.built == null && d < BUILT) {
			build(space, b);
		} else if (b.built != null && d > UNBUILT) {
			unbuild(b);
		}
		if (b.built != null) {
			Vec3 nose = SpaceFlyer.nose(b), size = size(b.built);
			ask("StarShips", "put", new Class<?>[] {Entity.class, Vec3.class, float.class, int.class}, null, b.built, b.pos().subtract(0.0, size.y * 0.5, 0.0),
				(float) Math.toDegrees(Math.atan2(-nose.x, nose.z)), 2);
		}
	}

	private static Vec3 size(Entity ship) {
		return ask("StarShips", "size", SHIP, null, ship) instanceof Vec3 size ? size : new Vec3(11.0, 10.0, 34.0);
	}

	private void build(ServerLevel space, SpaceBody b) {
		Vec3 nose = SpaceFlyer.nose(b);
		keep(space, b.pos());
		if (ask("StarDesigns", "launch", new Class<?>[] {ServerLevel.class, String.class, Vec3.class, float.class}, null, space, "raid_ship", b.pos().subtract(0.0, 5.0, 0.0),
			(float) Math.toDegrees(Math.atan2(-nose.x, nose.z))) instanceof Entity built) {
			ask("StarCrews", "lock", new Class<?>[] {Entity.class, int.class}, null, built, DEAD);
			b.built = built;
		}
	}

	private static void unbuild(SpaceBody b) {
		if (b.built != null) {
			for (Entity one : List.copyOf(b.built.getPassengers())) {
				one.discard();
			}
			b.built.discard();
			b.built = null;
		}
	}

	private static void keep(ServerLevel space, Vec3 at) {
		space.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(at)), 3);
	}

	// ---------------------------------------------------------------- her breaching pods

	/** A pod of hers for {@code ship}'s side: its lamp gives it away, it can't turn sharply, and a shot or two breaks it. */
	private void send(ServerLevel space, SpaceBody b, PodSpace ship) {
		int out = 0;
		for (SpaceBody other : this.field.bodies) {
			out += other.kind == PodFlight.BREACHER && !other.done ? 1 : 0;
		}
		if (out >= PODS || crew(ship.built()).size() >= BOARDERS * 2) {
			return;
		}
		SpaceBody pod = this.field.add(PodFlight.BREACHER, b.x, b.y - 6.0, b.z, POD_R);
		pod.maxHp = pod.hp = POD_HP;
		pod.life = POD_FLIES;
		pod.after = ship;
		pod.drift(ship.shipPos().subtract(pod.pos()).normalize().scale(POD_SPEED));
		ship.notice(PodSpace.N_POD_COMING, 0);
		space.playSound(null, b.x, b.y, b.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 4.0F, 0.5F);
	}

	/** One tick of a breaching pod. */
	void breacher(ServerLevel space, SpaceBody b) {
		PodSpace ship = b.after instanceof PodSpace pilot ? pilot : null;
		b.x += b.vx;
		b.y += b.vy;
		b.z += b.vz;
		if (ship == null || !this.field.ships.contains(ship) || --b.life <= 0) {
			// (missed, and out of fuel)
			b.done = b.life <= 0 || ship == null;
			return;
		}
		Vec3 way = new Vec3(b.vx, b.vy, b.vz).normalize(), to = ship.shipPos().subtract(b.pos());
		double d = to.length();
		if (d < ship.size() + POD_R && ship.built() != null) {
			b.done = true;
			boarded(space, b, ship);
			return;
		}
		b.drift(way.add(to.scale(POD_TURN / Math.max(1.0, d))).normalize().scale(POD_SPEED));
		if (b.life % 3 == 0) {
			space.sendParticles(ParticleTypes.FLAME, b.x, b.y, b.z, 3, 0.4, 0.4, 0.4, 0.02);
		}
	}

	/** It has gone through {@code ship}'s side, and the raiders in it are aboard. */
	private void boarded(ServerLevel space, SpaceBody b, PodSpace ship) {
		Entity built = ship.built();
		List<Entity> boarders = new ArrayList<>();
		for (int i = 0; i < BOARDERS; i++) {
			ZFighterRaiders.aboard(space, b.x, b.y, b.z, false, this.field.random.nextInt(64), BOARDER_HP, "jaymoskingdoms.star_crew", boarders::add);
		}
		Class<?>[] types = {Entity.class, Vec3.class, List.class};
		if (ask("StarCrews", "breach", types, null, built, b.pos(), boarders) == null && !Boolean.TRUE.equals(ask("StarCrews", "board", types, false, built, b.pos(), boarders))) {
			boarders.forEach(Entity::discard);
			return;
		}
		ship.hullShare(Math.max(0.05, ship.hullShare() - HOLES));
		MagicFx.blast(space, b.pos(), 4.0F, MagicFx.EMBER_COLOR);
		space.playSound(null, b.x, b.y, b.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 3.0F, 0.7F);
		for (ServerPlayer player : space.players()) {
			if (player.position().distanceTo(b.pos()) < 80.0) {
				com.jaymospowers.core.Shakes.send(player, 1.0F, b.pos());
			}
		}
		ship.notice(PodSpace.N_BOARDED, boarders.size());
	}

	private static List<?> crew(@Nullable Entity ship) {
		return ship != null && ask("StarCrews", "crew", SHIP, List.of(), ship) instanceof List<?> crew ? crew : List.of();
	}

	/** Whether there are raiders aboard {@code ship}. */
	static boolean crewed(Entity ship) {
		return !crew(ship).isEmpty();
	}

	/** The raiders have {@code ship}: they fly her off to lie by their rock, one of them her captain now, with the key. */
	static void take(ServerLevel space, Entity ship) {
		Vec3 lies = ship.position();
		for (SpacePlaces.Place place : SpacePlaces.ALL) {
			if (place.kind() == SpacePlaces.Kind.HIDEOUT) {
				lies = place.centre().add(0.0, 0.0, place.r() + 55.0);
			}
		}
		keep(space, ship.position());
		keep(space, lies);
		List<?> crew = crew(ship);
		if (!crew.isEmpty() && crew.get(0) instanceof net.minecraft.world.entity.LivingEntity first) {
			first.addTag("jaymoskingdoms.star_captain");
			first.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(CAPTAIN_HP);
			first.setHealth((float) CAPTAIN_HP);
		}
		List<Entity> more = new ArrayList<>();
		for (int i = crew.size(); i < CREW; i++) {
			ZFighterRaiders.aboard(space, ship.getX(), ship.getY(), ship.getZ(), false, i, CREW_HP, "jaymoskingdoms.star_crew", more::add);
		}
		ask("StarCrews", "man", new Class<?>[] {Entity.class, List.class}, null, ship, more);
		ask("StarCrews", "lock", new Class<?>[] {Entity.class, int.class}, null, ship, TAKEN);
		ask("StarShips", "put", new Class<?>[] {Entity.class, Vec3.class, float.class, int.class}, null, ship, lies, 0.0F, 0);
	}

	// ---------------------------------------------------------------- battered

	/** Her engine is dead: she hangs there, her crew at their stations. */
	void battered(ServerLevel space, SpaceBody b, ServerPlayer by) {
		b.hp = 0.0;
		b.look = DEAD;
		b.drift(Vec3.ZERO);
		if (b.built == null) {
			build(space, b);
		}
		for (int i = 0; i < 5; i++) {
			MagicFx.blast(space, b.pos().add((this.field.random.nextDouble() - 0.5) * 16.0, (this.field.random.nextDouble() - 0.5) * 6.0, (this.field.random.nextDouble() - 0.5) * 16.0), 5.0F, MagicFx.EMBER_COLOR);
		}
		space.playSound(null, b.x, b.y, b.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 4.0F, 0.5F);
		if (b.built == null) {
			b.done = b.beaten = true;
			return;
		}
		ask("StarShips", "put", new Class<?>[] {Entity.class, Vec3.class, float.class, int.class}, null, b.built, b.built.position(), b.built.getYRot(), 0);
		Wayfarers.hull(b.built, LEFT);
		List<Entity> crew = new ArrayList<>();
		for (int i = 0; i <= CREW; i++) {
			raider(space, b, i == CREW, crew);
		}
		ask("StarCrews", "man", new Class<?>[] {Entity.class, List.class}, null, b.built, crew);
		ask("StarCrews", "stock", new Class<?>[] {Entity.class, List.class}, null, b.built, loot());
		for (PodSpace ship : this.field.ships) {
			if (ship.shipPos().distanceTo(b.pos()) < LOSES) {
				ship.notice(PodSpace.N_BATTERED, 0);
			}
		}
	}

	private void raider(ServerLevel space, SpaceBody b, boolean captain, List<Entity> into) {
		ZFighterRaiders.aboard(space, b.x, b.y, b.z, captain, this.field.random.nextInt(64), captain ? CAPTAIN_HP : CREW_HP, captain ? "jaymoskingdoms.star_captain" : "jaymoskingdoms.star_crew", into::add);
	}

	private List<ItemStack> loot() {
		List<ItemStack> loot = new ArrayList<>();
		loot.add(new ItemStack(Items.EMERALD, 8 + this.field.random.nextInt(9)));
		loot.add(new ItemStack(Items.GOLD_INGOT, 6 + this.field.random.nextInt(7)));
		loot.add(new ItemStack(Items.IRON_INGOT, 12 + this.field.random.nextInt(13)));
		loot.add(new ItemStack(Items.DIAMOND, 1 + this.field.random.nextInt(3)));
		loot.add(new ItemStack(Items.COOKED_BEEF, 6 + this.field.random.nextInt(8)));
		loot.add(new ItemStack(Items.BLAZE_POWDER, 4 + this.field.random.nextInt(5)));
		loot.add(new ItemStack(Items.IRON_BLOCK, 1 + this.field.random.nextInt(2)));
		loot.add(PodParts.itemOf(PodPart.PLATE, false));
		return loot;
	}

	/** Hanging there with raiders in her: smoking, till somebody has her wheel or nobody has come for a good while. */
	private void dead(ServerLevel space, SpaceBody b) {
		Entity built = b.built;
		if (built == null || built.isRemoved()) {
			b.done = true;
			return;
		}
		if (locked(built) == 0) {
			// somebody has turned the key: she's a ship of theirs now
			b.done = true;
			b.built = null;
			return;
		}
		if (this.field.random.nextInt(6) == 0) {
			space.sendParticles(ParticleTypes.LARGE_SMOKE, b.x, b.y + 2.0, b.z, 3, 4.0, 1.5, 8.0, 0.01);
		}
	}

	/**
	 * {@code ship} hangs out here with raiders' lock on her, whether or not anybody is flying: there while somebody is near, gone once
	 * nobody has been for a good while (one they took from a player stays), and put back in the field when it has forgotten her.
	 */
	void hulk(ServerLevel space, Entity ship, int now) {
		for (SpaceBody b : this.field.bodies) {
			if (b.built == ship && b.look == FLYING) {
				return;
			}
		}
		boolean near = space.getNearestPlayer(ship.getX(), ship.getY(), ship.getZ(), 500.0, false) != null;
		if (near && now % 20 == 0) {
			keep(space, ship.position());
		}
		int alone = near ? 0 : this.alone.getOrDefault(ship.getUUID(), 0) + 1;
		if (alone > WAITS_FOR && locked(ship) != TAKEN) {
			this.alone.remove(ship.getUUID());
			for (Entity one : List.copyOf(ship.getPassengers())) {
				one.discard();
			}
			ship.discard();
			return;
		}
		this.alone.put(ship.getUUID(), alone);
		if (!this.field.ships.isEmpty()) {
			adopt(ship);
		}
	}

	private void adopt(Entity ship) {
		for (SpaceBody b : this.field.bodies) {
			if (b.built == ship) {
				return;
			}
		}
		Vec3 size = size(ship), at = ship.position().add(0.0, size.y * 0.5, 0.0);
		SpaceBody b = this.field.add(PodFlight.RAID_SHIP, at.x, at.y, at.z, Math.max(8.0, size.z * 0.45));
		b.maxHp = HP;
		b.hp = 0.0;
		b.look = locked(ship) == TAKEN ? TAKEN : DEAD;
		b.built = ship;
	}

	// ---------------------------------------------------------------- breaking in

	/** The one hanging dead nearest {@code at} within {@code range} of her side, or null. */
	@Nullable SpaceBody hanging(Vec3 at, double range) {
		SpaceBody found = null;
		double best = range;
		for (SpaceBody b : this.field.bodies) {
			if (b.kind == PodFlight.RAID_SHIP && !b.done && b.look != FLYING && b.built != null) {
				double d = b.pos().distanceTo(at) - b.r;
				if (d < best) {
					best = d;
					found = b;
				}
			}
		}
		return found;
	}

	/** Those in {@code who} go in through {@code ship}'s side from a pod at {@code from}; where the pod is left, or null when there's no way in. */
	static @Nullable Vec3 breach(ServerLevel space, Entity ship, Vec3 from, List<ServerPlayer> who) {
		if (!(ask("StarCrews", "breach", new Class<?>[] {Entity.class, Vec3.class, List.class}, null, ship, from, new ArrayList<Entity>(who)) instanceof Vec3 left)) {
			return null;
		}
		MagicFx.blast(space, left, 3.0F, MagicFx.EMBER_COLOR);
		space.playSound(null, left.x, left.y, left.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 2.0F, 0.8F);
		for (ServerPlayer player : who) {
			com.jaymospowers.core.Shakes.send(player, 1.0F, left);
		}
		return left;
	}
}
