package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodLook;
import com.jaymospowers.power.zfighter.pod.PodPart;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.18.6) Andy (2026-10-29): pods are the Tinkerer's lost technology, "hard to find outside the raider warrior born
 * parties". A Warrior-born raider band: every {@link #BAND_DAYS} days or so, as night falls, {@link #BAND_MIN} to
 * {@link #BAND_MAX} pods come down out of the sky a little way off a town a player is near, and out of each steps a raider
 * (a rogue fighter, {@link ZFighterRogue}), one of them their chief (a tyrant), and they go for the town's people, its golems
 * and anyone who stands with them. They come down together in a lander, and now and then the chief beside it in a hunter of his own.
 * Beat the whole band and a space pod they had carried off is left where the lander stood, a pod of your own with a little fuel in
 * it ({@link #PRIZE_FUEL}); a hunter burns out. If the band isn't beaten by
 * {@link #BAND_TICKS}, whoever is left climbs back in and they fly off.
 */
public final class ZFighterRaiders {
	// ---- tuning ----
	/** How often a band comes (days, and a spread on top) and how long it stays before giving up. */
	static final long BAND_DAYS = 5L, BAND_SPREAD = 24000L;
	static final int BAND_TICKS = 12000;
	/** A band of this many or more may have its chief come down in a hunter of his own beside the lander, and how likely that is. */
	static final int CHIEF_FROM = 4;
	static final float CHIEF_FLIES = 0.5F;
	/** How many raiders (all in one lander, but for a chief who flies himself), how far from the town's seat they land, and how far apart. */
	static final int BAND_MIN = 3, BAND_MAX = 5, LAND_MIN = 30, LAND_MAX = 45, SPREAD = 11;
	/** How far from the lander a chief's hunter comes down at least (blocks). */
	static final double APART = 7.0;
	/** A town is raided only with a player this near its seat (and in this world tier or higher). */
	static final double NEAR = 160.0;
	static final int MIN_TIER = 1;
	/** A raider's health and blows (times a champion's), the chief's (times a tyrant's), and how far they look for prey. */
	static final double RAIDER_HEALTH = 2.5, RAIDER_DAMAGE = 1.6, CHIEF_HEALTH = 0.6, CHIEF_DAMAGE = 0.9, HUNT = 32.0;
	/** The fuel the pod left behind holds. */
	static final int PRIZE_FUEL = 3;
	/** (0.18.50) What a burnt-out pod leaves: its keel and this many sound parts at random. */
	static final int SCRAP_MIN = 1, SCRAP_MAX = 3;
	/** (0.18.51) How many of a raider pod's hull plates, canopy and mast are gone when it comes down (it flies stripped, and the one left keeps the gaps). */
	static final int STRIP_MIN = 1, STRIP_MAX = 3;
	static final int NAMES = 8;
	static final String TAG = "jaymospowers.raider";
	static final long DAY = 24000L;

	/** When the next band may come (overworld game time). */
	public static final AttachmentType<Long> NEXT = AttachmentRegistry.create(JaymosPowers.id("raider_next"),
		builder -> builder.persistent(Codec.LONG));

	/** A band on the ground: its pods, its raiders, and when it gives up. */
	private static final class Band {
		final ServerLevel level;
		/** (0.19.1) Who the Patrol is chasing, when it follows the band down. */
		final UUID id = UUID.randomUUID();
		final List<PodEntity> pods = new ArrayList<>();
		final List<UUID> raiders = new ArrayList<>();
		final long until;
		int coming;

		Band(ServerLevel level, long until, int coming) {
			this.level = level;
			this.until = until;
			this.coming = coming;
		}
	}

	private static final List<Band> BANDS = new ArrayList<>();

	private ZFighterRaiders() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterRaiders::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> BANDS.clear());
		// raiders and their pods left from before the server stopped go
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !tracked(entity)) {
				entity.discard();
			}
		});
	}

	/** (Patch 9) The odds a pod crossing between worlds is caught by a raider band, and how many pods a band is out there. */
	static final float SPACE_CHANCE = 0.45F;
	static final int SPACE_MIN = 2, SPACE_MAX = 3;

	/**
	 * (Patch 9, tr_raiders) How many raider pods catch {@code player}'s pod in the dark between worlds, 0 for none: the same
	 * warrior-born that land by towns, only for a pilot in the world tier they raid, and by chance.
	 */
	public static int spaceBand(ServerPlayer player, RandomSource random) {
		if (ZFighterKingdoms.present() && ZFighterKingdoms.worldTier(player) < MIN_TIER) {
			return 0;
		}
		return random.nextFloat() < SPACE_CHANCE ? SPACE_MIN + random.nextInt(SPACE_MAX - SPACE_MIN + 1) : 0;
	}

	/** (0.19.1) The living raiders of band {@code id} (none once it is beaten or gone); a band still coming down counts as its pods. */
	static List<LivingEntity> raiders(UUID id) {
		List<LivingEntity> alive = new ArrayList<>();
		for (Band band : BANDS) {
			if (!band.id.equals(id)) {
				continue;
			}
			for (UUID raider : band.raiders) {
				if (band.level.getEntity(raider) instanceof ZFighterRogue r && r.isAlive()) {
					alive.add(r);
				}
			}
		}
		return alive;
	}

	/** (GP1) The band raider {@code raider} is one of, or null. */
	static @Nullable UUID bandOf(UUID raider) {
		for (Band band : BANDS) {
			if (band.raiders.contains(raider)) {
				return band.id;
			}
		}
		return null;
	}

	private static boolean tracked(Entity e) {
		for (Band band : BANDS) {
			if (band.pods.contains(e) || band.raiders.contains(e.getUUID())) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		long ticks = server.getTickCount();
		if (ticks % 20 == 0 && !BANDS.isEmpty()) {
			bands();
		}
		if (ticks % 600 == 0) {
			come(server);
		}
	}

	/** Now and then, as night falls, a band comes down by a town someone is near. */
	private static void come(MinecraftServer server) {
		ServerLevel level = server.overworld();
		if (!ZFighterKingdoms.present() || !BANDS.isEmpty()) {
			return;
		}
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		Long next = level.getAttached(NEXT);
		if (next == null) {
			level.setAttached(NEXT, now + 2 * DAY + random.nextInt((int)BAND_SPREAD));
			return;
		}
		long time = level.getDefaultClockTime() % DAY;
		if (now < next || time < 12000 || time > 14000) {
			return;
		}
		List<ZFighterKingdoms.Settlement> near = new ArrayList<>();
		for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(server)) {
			BlockPos seat = s.seat();
			if (!"CAMP".equals(s.type()) && level.getNearestPlayer(seat.getX(), seat.getY(), seat.getZ(), NEAR,
				p -> !p.isSpectator() && ZFighterKingdoms.worldTier((Player)p) >= MIN_TIER) != null) {
				near.add(s);
			}
		}
		if (near.isEmpty()) {
			return;
		}
		if (land(level, near.get(random.nextInt(near.size())).seat())) {
			level.setAttached(NEXT, now + BAND_DAYS * DAY + random.nextInt((int)BAND_SPREAD));
		}
	}

	/** A band's pods start down a little way off {@code seat}. True if they found ground. */
	static boolean land(ServerLevel level, BlockPos seat) {
		RandomSource random = level.getRandom();
		// (0.18.54) a landing yard within reach: they come down just outside it, never on its pads
		BlockPos middle = ZFighterYard.outside(level, seat, random);
		for (int tries = 0; tries < 12 && middle == null; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double distance = LAND_MIN + random.nextDouble() * (LAND_MAX - LAND_MIN);
			int x = seat.getX() + (int)Math.round(Math.cos(angle) * distance), z = seat.getZ() + (int)Math.round(Math.sin(angle) * distance);
			middle = ZFighterSpace.surface(level, x, z);
		}
		if (middle == null) {
			return false;
		}
		int count = BAND_MIN + random.nextInt(BAND_MAX - BAND_MIN + 1);
		Band band = new Band(level, level.getGameTime() + BAND_TICKS, count);
		BANDS.add(band);
		BlockPos own = null;
		if (count >= CHIEF_FROM && random.nextFloat() < CHIEF_FLIES) {
			for (int tries = 0; tries < 10 && own == null; tries++) {
				int x = middle.getX() + random.nextInt(SPREAD * 2 + 1) - SPREAD, z = middle.getZ() + random.nextInt(SPREAD * 2 + 1) - SPREAD;
				BlockPos ground = ZFighterSpace.surface(level, x, z);
				own = ground != null && ground.distSqr(middle) >= APART * APART ? ground : null;
			}
		}
		boolean flies = own != null;
		int landing = flies ? count - 1 : count;
		band.pods.add(craft(level, middle, PodLook.LANDER, f -> {
			for (int i = 0; i < landing; i++) {
				stepOut(band, f, !flies && i == 0, i, landing);
			}
		}));
		if (flies) {
			band.pods.add(craft(level, own, PodLook.CHIEF, f -> stepOut(band, f, true, 0, 1)));
		}
		level.playSound(null, middle.getX(), middle.getY() + 30, middle.getZ(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 3.0F, 1.5F);
		// (0.19.1) the Patrol may be on their tail
		ZFighterPatrol.pursue(level, band.id, middle);
		// (and from a late world tier, an officer may come for their chief)
		ZFighterPatrol.showdown(level, middle, null, band.id);
		return true;
	}

	private static PodEntity craft(ServerLevel level, BlockPos ground, PodLook look, java.util.function.Consumer<ZFighterPatrol.Flier> landed) {
		PodEntity pod = ZFighterPatrol.land(level, ground, level.getRandom().nextInt(NAMES), look, landed).pod;
		pod.addTag(TAG);
		return pod;
	}

	/** Down: the {@code i}th of {@code of} raiders steps out and goes for the town. */
	private static void stepOut(Band band, ZFighterPatrol.Flier f, boolean chief, int i, int of) {
		band.coming--;
		ServerLevel level = band.level;
		BlockPos at = f.ground;
		// (0.20.36) counted as the band's before it is in the world, so the load check never takes it for a leftover
		Vec3 feet = ZFighterPatrol.beside(level, f.pod, i, of);
		ZFighterRogue raider = raider(level, feet.x, feet.y, feet.z, chief, f.name, TAG, r -> band.raiders.add(r.getUUID()));
		if (raider != null) {
			level.playSound(null, at, SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.0F, 1.4F);
		}
	}

	/**
	 * (0.20.36) A Warrior-born raider at (x, y, z): the band's chief (a tyrant, named {@code name}) or one of his men, at a raider's
	 * health and blows, tagged {@code tag}. {@code before} sees him just before he is added to the world. Null if none could be made.
	 */
	static @Nullable ZFighterRogue raider(ServerLevel level, double x, double y, double z, boolean chief, int name, String tag,
		java.util.function.Consumer<ZFighterRogue> before) {
		ZFighterRogue raider = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
		if (raider == null) {
			return null;
		}
		raider.snapTo(x, y, z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		Component shown = chief ? Component.translatable("entity.jaymospowers.raider.chief." + Math.floorMod(name, NAMES))
			: Component.translatable("entity.jaymospowers.raider");
		raider.become(chief ? ZFighterRogue.TYRANT : ZFighterRogue.CHAMPION, shown);
		double health = chief ? ZFighterRogue.TYRANT_HEALTH * CHIEF_HEALTH : ZFighterRogue.CHAMPION_HEALTH * RAIDER_HEALTH;
		raider.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(health);
		raider.setHealth((float)health);
		raider.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(chief ? ZFighterRogue.TYRANT_DAMAGE * CHIEF_DAMAGE
			: ZFighterRogue.CHAMPION_DAMAGE * RAIDER_DAMAGE);
		raider.addTag(tag);
		raider.setPersistenceRequired();
		before.accept(raider);
		level.addFreshEntity(raider);
		return raider;
	}

	/** Whether raiders come for {@code player}, out here: from the world tier they raid at. */
	public static boolean raids(ServerPlayer player) {
		return !ZFighterKingdoms.present() || ZFighterKingdoms.worldTier(player) >= MIN_TIER;
	}

	/** One of the crew of the raiders' big ship (or her captain), with {@code health}, at (x, y, z). */
	public static void aboard(ServerLevel level, double x, double y, double z, boolean captain, int name, double health, String tag, java.util.function.Consumer<net.minecraft.world.entity.Entity> made) {
		ZFighterRogue raider = raider(level, x, y, z, captain, name, tag, r -> {
			r.setNoAi(true);
			r.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(health);
			r.setHealth((float)health);
			r.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(captain ? 11.0 : 7.0);
		});
		if (raider != null) {
			made.accept(raider);
		}
	}

	/** An outlaw out in deep space, after {@code target} ({@code outer.OuterTroubles}): a chief or one of his men, called {@code name}. */
	public static void outlaw(ServerLevel level, Vec3 at, boolean chief, Component name, String tag, ServerPlayer target, java.util.function.Consumer<ZFighterRogue> before) {
		ZFighterRogue raider = raider(level, at.x, at.y, at.z, chief, 0, tag, before);
		if (raider != null) {
			raider.setCustomName(name);
			raider.setNoGravity(true);
			raider.setTarget(target);
		}
	}

	/** {@code player} has brought in somebody the Patrol wanted: one more to their name, if they're of the Patrol. */
	public static void broughtIn(ServerPlayer player, Component name) {
		if (ZFighterPatrol.member(player)) {
			ZFighterPatrol.countArrest(player, name, false);
		}
	}

	/** Every second: raiders go for the town; a beaten band leaves one pod; a band out of time flies off. */
	private static void bands() {
		for (Iterator<Band> it = BANDS.iterator(); it.hasNext();) {
			Band band = it.next();
			ServerLevel level = band.level;
			List<ZFighterRogue> alive = new ArrayList<>();
			for (UUID id : band.raiders) {
				if (level.getEntity(id) instanceof ZFighterRogue raider && raider.isAlive()) {
					alive.add(raider);
				}
			}
			for (ZFighterRogue raider : alive) {
				hunt(level, raider);
			}
			if (band.coming > 0) {
				continue;
			}
			if (alive.isEmpty()) {
				beaten(level, band);
				it.remove();
			} else if (level.getGameTime() >= band.until) {
				for (ZFighterRogue raider : alive) {
					level.sendParticles(ParticleTypes.CLOUD, raider.getX(), raider.getY() + 1.0, raider.getZ(), 12, 0.3, 0.6, 0.3, 0.05);
					raider.discard();
				}
				for (PodEntity pod : band.pods) {
					if (!pod.isRemoved()) {
						ZFighterPatrol.takeOff(level, pod);
					}
				}
				it.remove();
			}
		}
	}

	/** A raider with nobody to fight picks the nearest of the town's people, its golems or a player. */
	private static void hunt(ServerLevel level, ZFighterRogue raider) {
		LivingEntity target = raider.getTarget();
		if (target != null && target.isAlive()) {
			return;
		}
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		AABB box = raider.getBoundingBox().inflate(HUNT);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && (e instanceof AbstractVillager || e instanceof IronGolem
			|| e instanceof Player p && !p.isCreative() && !p.isSpectator()))) {
			double d = raider.distanceToSqr(e);
			if (d < bestD) {
				bestD = d;
				best = e;
			}
		}
		if (best != null) {
			raider.setTarget(best);
		}
	}

	/** The band is beaten: one pod is still sound and stays, a pod of whoever finds it; the others burn out, leaving what is sound of them. */
	private static void beaten(ServerLevel level, Band band) {
		@Nullable PodEntity kept = null;
		for (PodEntity craft : band.pods) {
			if (craft.isRemoved()) {
				continue;
			}
			// their own craft goes up, and what it carried off some other world is left standing where it was: a space pod, or what's left of one
			Vec3 at = craft.position();
			float yaw = craft.getYRot();
			craft.discard();
			PodEntity pod = ZFighterPatrol.pod(level, at);
			pod.setYRot(yaw);
			if (kept == null) {
				kept = pod;
				// (a raider's keel has the fewest sockets)
				pod.setSockets(com.jaymospowers.power.zfighter.pod.PodModules.FEWEST_SOCKETS);
				strip(pod, level.getRandom());
				level.sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 2.0, at.z, 6, 1.2, 1.4, 1.2, 0.0);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 2.0, at.z, 40, 1.2, 1.4, 1.2, 0.04);
				level.playSound(null, craft.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 1.0F, 0.9F);
				continue;
			}
			level.sendParticles(ParticleTypes.LARGE_SMOKE, pod.getX(), pod.getY() + 1.0, pod.getZ(), 30, 0.6, 0.8, 0.6, 0.04);
			level.sendParticles(ParticleTypes.FLAME, pod.getX(), pod.getY() + 0.5, pod.getZ(), 20, 0.5, 0.5, 0.5, 0.03);
			level.playSound(null, pod.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 1.0F, 1.2F);
			burnt(level, pod);
		}
		if (kept == null) {
			return;
		}
		// (0.18.47) the kept pod is a pod of your own, no longer locked to the band; (0.18.51) it keeps the gaps it came down with
		// (no hull door, no glass) and, never having been hammered to a finish, is not flight-ready: mend it, or strip it with a hammer
		kept.removeTag(ZFighterPatrol.POD_TAG);
		kept.setFuel(PRIZE_FUEL);
		BlockPos prize = kept.blockPosition();
		for (ServerPlayer player : level.getPlayers(p -> p.blockPosition().distSqr(prize) < 96 * 96)) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.raiders.beaten").withStyle(ChatFormatting.GOLD));
			com.jaymospowers.core.PackAdvancements.deed(player, "raiders");
		}
		// the band's tally, left in the pod they came down in
		net.minecraft.world.entity.item.ItemEntity tally = new net.minecraft.world.entity.item.ItemEntity(level, kept.getX(), kept.getY() + 1.0, kept.getZ(),
			tally());
		level.addFreshEntity(tally);
	}

	/**
	 * A raider band's tally: the worlds it has taken, in the raiders' own few words, and the one they no longer write down
	 * (written in the lang file). Filed in Kingdoms' lore codex like any lore book.
	 */
	static net.minecraft.world.item.ItemStack tally() {
		return com.jaymospowers.core.LoreBook.written("raiders_tally", "Raider's Tally", TALLY_PAGES);
	}

	/** The tally's pages. */
	static final int TALLY_PAGES = 3;

	/**
	 * (0.18.51) Raiders fly stripped pods: {@link #STRIP_MIN} to {@link #STRIP_MAX} of the hull plates, the canopy and the mast
	 * are not there, so the pod comes down (and is drawn) without a door or glass, and it is not finished.
	 */
	private static void strip(PodEntity pod, RandomSource random) {
		List<Integer> slots = new ArrayList<>();
		for (int i = 0; i < PodPart.PLATE.count; i++) {
			slots.add(PodPart.PLATE.bit(i));
		}
		slots.add(PodPart.CANOPY.bit(0));
		slots.add(PodPart.MAST.bit(0));
		int filled = pod.filled();
		int count = STRIP_MIN + random.nextInt(STRIP_MAX - STRIP_MIN + 1);
		for (int i = 0; i < count && !slots.isEmpty(); i++) {
			filled &= ~slots.remove(random.nextInt(slots.size()));
		}
		pod.setParts(filled, 0);
		pod.setFinished(false);
	}

	/** (0.18.47) A burnt-out pod is a bare pod: its keel and {@link #SCRAP_MIN} to {@link #SCRAP_MAX} sound parts, left lying. */
	private static void burnt(ServerLevel level, PodEntity pod) {
		RandomSource random = level.getRandom();
		List<PodPart> pool = new ArrayList<>(List.of(PodPart.FIN, PodPart.FIN, PodPart.FIN, PodPart.BELL, PodPart.TANK, PodPart.PLATE, PodPart.PLATE,
			PodPart.PLATE, PodPart.PLATE, PodPart.CANOPY, PodPart.MAST));
		int[] used = new int[PodPart.values().length];
		int filled = PodPart.KEEL.bits();
		int count = SCRAP_MIN + random.nextInt(SCRAP_MAX - SCRAP_MIN + 1);
		for (int i = 0; i < count && !pool.isEmpty(); i++) {
			PodPart part = pool.remove(random.nextInt(pool.size()));
			filled |= part.bit(used[part.ordinal()]++);
		}
		pod.setParts(filled, 0);
		pod.setFuel(0);
		pod.removeTag(ZFighterPatrol.POD_TAG);
	}
}
