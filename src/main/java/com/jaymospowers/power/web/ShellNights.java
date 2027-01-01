package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The nights under the {@link BlackShell} (Andy's picks, 2026-12-29). Every night his drakes come down on one place: the town nearest
 * somebody playing, or their own base if there's none near. Its bell rings and its guards turn out. Whoever a drake strikes may get up
 * wearing the black and fight for him ({@link Taken}), till they're beaten free. The first night he comes himself, and the strongest
 * fighter about ends up on his side ({@link #CHAMPION}), who comes back with the drakes every night. Any later night the drakes are all
 * brought down, he comes down after them to fight ({@link ReefKing}), and beating him breaks the shell.
 */
public final class ShellNights {
	// ---- tuning ----
	/** The drakes come at this time of day and are gone by this one. */
	static final int FALLS = 13_000, DAWN = 22_800;
	/** How many come, how many more later on, and how often (nights) one more does. */
	private static final int DRAKES = 4, MORE = 2, EVERY = 2;
	/** How far a town may be from a player for it to be the one (blocks), and how far their bed. */
	private static final int TOWN = 160, BED = 200;
	/** The bell rings this long, this often (ticks). */
	private static final int RINGS = 260, RING = 26;
	/** He's there this long after they come down on the first night, for this long (ticks), this high and this far off his pick. */
	private static final int COMES = 240, STAYS = 170;
	private static final double HIGH = 7.0, OFF = 7.0;
	/** The strongest is looked for within this of the place, and this much is made of them. */
	private static final double LOOKS = 110.0;
	private static final double CHAMPION_HEALTH = 60.0, CHAMPION_DAMAGE = 4.0, CHAMPION_SIZE = 0.18;
	/** With the drakes all down, he's down after them in this long (ticks), this far from whoever's nearest. */
	private static final int FOLLOWS = 100;
	private static final double DOWN_AT = 12.0;
	/** How likely somebody struck is to be taken, and how many near by there may be at once. */
	private static final float TAKES = 0.6F;
	private static final int MOST_TAKEN = 8;
	/** Nobody left near him for this long and he goes (ticks), and how near is near (blocks). */
	private static final int WAITS = 1200;
	private static final double NEAR = 96.0;
	private static final int BLACK = 0x16121C;
	/** How often they look for somewhere brighter (ticks), and how far off (blocks): {@link ShellLight}. */
	private static final int LIGHT = 100, LIGHT_FAR = 72;

	/** On the Overworld: how many nights it has been, the day of the last of them, and who his champion is. */
	private static final AttachmentType<Integer> NIGHTS = AttachmentRegistry.create(JaymosPowers.id("black_shell_nights"), b -> b.persistent(Codec.INT));
	private static final AttachmentType<Long> LAST = AttachmentRegistry.create(JaymosPowers.id("black_shell_last_night"), b -> b.persistent(Codec.LONG));
	static final AttachmentType<UUID> CHAMPION = AttachmentRegistry.create(JaymosPowers.id("black_shell_champion"), b -> b.persistent(UUIDUtil.CODEC));
	/** On a drake that came down in a raid: when it goes back up (the game's time). */
	public static final AttachmentType<Long> GOES = AttachmentRegistry.create(JaymosPowers.id("reef_drake_goes"), b -> b.persistent(Codec.LONG));
	/** On the King as he only shows himself: he's gone again in a moment, and never left behind. */
	private static final AttachmentType<Boolean> SHOWN = AttachmentRegistry.create(JaymosPowers.id("reef_king_shown"), b -> b.persistent(Codec.BOOL));

	/** Tonight's. */
	private static final class Raid {
		Vec3 at;
		final @Nullable BlockPos bell;
		final boolean first;
		final List<ReefDrake> drakes = new ArrayList<>();
		int ticks, down;
		boolean came;
		@Nullable Mob he;
		@Nullable Mob picked;

		Raid(Vec3 at, @Nullable BlockPos bell, boolean first) {
			this.at = at;
			this.bell = bell;
			this.first = first;
		}
	}

	private static @Nullable Raid raid;
	/** The town's bell is ringing by itself, for the raid. */
	static boolean tolling;
	/** How long nobody has been near the King out here (ticks). */
	private static int alone;

	private ShellNights() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.hasAttached(SHOWN) && (raid == null || raid.he != entity)) {
				// (the server stopped while he stood there)
				entity.discard();
			}
		});
		EntitySleepEvents.ALLOW_SLEEPING.register((player, pos) -> raid != null && player.level().dimension() == Level.OVERWORLD && !player.isCreative()
			? new Player.BedSleepingProblem(Component.translatable("message.jaymospowers.black_shell.no_sleep")) : null);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			raid = null;
			alone = 0;
		});
		ServerTickEvents.END_SERVER_TICK.register(ShellNights::tick);
		Taken.FREED.add((mob, by) -> {
			if (mob.level() instanceof ServerLevel level && mob.getUUID().equals(level.getServer().overworld().getAttached(CHAMPION))) {
				level.getServer().overworld().removeAttached(CHAMPION);
				unboost(mob, Attributes.MAX_HEALTH);
				unboost(mob, Attributes.ATTACK_DAMAGE);
				unboost(mob, Attributes.SCALE);
				mob.setHealth(Math.min(mob.getHealth(), mob.getMaxHealth()));
			}
		});
	}

	static void begins(MinecraftServer server) {
		ShellThings.begins(server);
		ShellSpire.none(server);
		server.overworld().removeAttached(NIGHTS);
		server.overworld().removeAttached(LAST);
	}

	/** The shell's gone: what came down goes back up. */
	static void ends(MinecraftServer server) {
		ServerLevel home = server.overworld();
		if (raid != null && raid.he != null) {
			raid.he.discard();
		}
		raid = null;
		Pallbearer.over(home);
		ShellThings.over(home);
		ShellHoles.none(server);
		ShellSpire.none(server);
		home.removeAttached(ShellShadow.LANDS);
		Taken.letGo(home);
		home.removeAttached(NIGHTS);
		home.removeAttached(LAST);
		for (ReefDrake drake : home.getEntities(ReefWorld.DRAKE, drake -> true)) {
			drake.setAttached(GOES, home.getGameTime());
		}
	}

	public static int nights(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(NIGHTS, 0);
	}

	/** Whether his drakes are down on somewhere now. */
	public static boolean raiding() {
		return raid != null;
	}

	private static long clock(ServerLevel home) {
		return home.getOverworldClockTime();
	}

	/** Whose hound has come tonight, by the day it came. */
	private static final java.util.Map<java.util.UUID, Long> HOUNDS = new java.util.HashMap<>();

	/** Whether it's his time of the night. */
	static boolean dark(ServerLevel home) {
		int hour = (int) Math.floorMod(clock(home), 24_000L);
		return raid != null || hour >= FALLS && hour < DAWN;
	}

	private static void tick(MinecraftServer server) {
		if (!BlackShell.here(server)) {
			return;
		}
		ServerLevel home = server.overworld();
		long day = Math.floorDiv(clock(home), 24_000L);
		int hour = (int) Math.floorMod(clock(home), 24_000L);
		ShellHoles.tick(home);
		ShellShadow.marks(home);
		ShellThings.tick(home, raid != null || hour >= FALLS && hour < DAWN);
		if (server.getTickCount() % 300 == 0 && dark(home)) {
			for (ServerPlayer player : home.players()) {
				if (HOUNDS.getOrDefault(player.getUUID(), -1L) != day && PaleHound.wanted(home, player)) {
					HOUNDS.put(player.getUUID(), day);
					PaleHound.comes(home, player);
				}
			}
		}
		if (server.getTickCount() % 20 == 0) {
			Pallbearer.look(home);
		}
		if (raid != null) {
			run(home, raid, hour);
			return;
		}
		if (server.getTickCount() % 40 == 0 && hour >= FALLS && hour < DAWN - 4000 && home.getAttachedOrElse(LAST, -1L) != day && !ReefKing.up(home)) {
			// (on whoever he heard with a hand on the spire, if anybody)
			falls(home, ShellSpire.awaited(home));
		}
	}

	/** Night: his drakes come down, on where {@code who} is or on somebody's. False if there's nobody out there to come for. */
	static boolean falls(ServerLevel home, @Nullable ServerPlayer who) {
		List<ServerPlayer> there = new ArrayList<>();
		for (ServerPlayer player : home.players()) {
			if (player.isAlive() && !player.isSpectator() && Stacked.in(player, Level.OVERWORLD)) {
				there.add(player);
			}
		}
		if (who == null && there.isEmpty()) {
			return false;
		}
		RandomSource random = home.getRandom();
		ServerPlayer player = who != null ? who : there.get(random.nextInt(there.size()));
		Optional<BlockPos> bell = home.getPoiManager().findClosest(type -> type.is(PoiTypes.MEETING), player.blockPosition(), TOWN, PoiManager.Occupancy.ANY)
			.filter(at -> home.isLoaded(at));
		BlockPos at = bell.orElseGet(() -> {
			// (no town about: the brightest place there is, or where they sleep)
			ShellLight.Bright bright = ShellLight.brightest(home, player.position(), LIGHT_FAR);
			return bright != null ? BlockPos.containing(bright.at()) : base(home, player);
		});
		int nights = nights(home.getServer());
		Raid begun = new Raid(Vec3.atCenterOf(at), bell.orElse(null), nights == 0);
		int many = DRAKES + Math.min(MORE, nights / EVERY);
		long goes = home.getGameTime() + Math.max(2400, DAWN - Math.floorMod(clock(home), 24_000L));
		for (int i = 0; i < many * 3 && begun.drakes.size() < many; i++) {
			ReefDrake drake = ReefWorld.drakeNear(home, begun.at, random);
			if (drake != null) {
				drake.setAttached(GOES, goes);
				drake.raid(begun.at);
				begun.drakes.add(drake);
			}
		}
		if (begun.drakes.isEmpty()) {
			return false;
		}
		raid = begun;
		home.setAttached(NIGHTS, nights + 1);
		home.setAttached(LAST, Math.floorDiv(clock(home), 24_000L));
		home.playSound(null, at.getX(), at.getY() + 20.0, at.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 5.0F, 0.6F);
		champion(home, begun);
		ShellThings.falls(home, begun.at, player, nights);
		return true;
	}

	/** Where they sleep, if that's near them, or where they are. */
	private static BlockPos base(ServerLevel home, ServerPlayer player) {
		ServerPlayer.RespawnConfig bed = player.getRespawnConfig();
		if (bed != null && bed.respawnData().dimension() == home.dimension()) {
			BlockPos at = bed.respawnData().pos();
			if (at.closerThan(player.blockPosition(), BED) && home.isLoaded(at)) {
				return at;
			}
		}
		return player.blockPosition();
	}

	private static void run(ServerLevel home, Raid raid, int hour) {
		raid.ticks++;
		if (raid.bell != null && raid.ticks < RINGS && raid.ticks % RING == 1 && home.isLoaded(raid.bell) && home.getBlockState(raid.bell).getBlock() instanceof BellBlock bell) {
			tolling = true;
			bell.attemptToRing(home, raid.bell, null);
			tolling = false;
		}
		if (raid.ticks % LIGHT == 0 && raid.he == null) {
			Vec3 brighter = ShellLight.draws(home, raid.at, LIGHT_FAR);
			if (brighter != null) {
				raid.at = brighter;
				for (ReefDrake drake : raid.drakes) {
					drake.drawn(brighter);
				}
			}
		}
		int up = 0;
		for (ReefDrake drake : raid.drakes) {
			if (drake.isAlive() && !drake.isRemoved()) {
				up++;
				if (raid.ticks % 100 == 40 && up == 1) {
					// (the town's guards turn out for it, where it's a town of Kingdoms')
					KingdomsCompat.call("AlarmBells", "toll", new Class<?>[] {ServerLevel.class, LivingEntity.class}, false, home, drake);
				}
			}
		}
		if (raid.first) {
			shows(home, raid);
		} else if (up == 0 && !raid.came && felled(raid)) {
			if (++raid.down >= FOLLOWS) {
				raid.came = true;
				descends(home, raid.at);
			}
			return;
		}
		if (raid.ticks > 200 && (up == 0 && raid.he == null || hour >= DAWN || hour < FALLS - 1000 && raid.ticks > 2400)) {
			for (ReefDrake drake : raid.drakes) {
				if (drake.isAlive()) {
					drake.setAttached(GOES, home.getGameTime());
				}
			}
			if (raid.he != null) {
				raid.he.discard();
			}
			ShellNights.raid = null;
		}
	}

	/** Whether they were brought down, and didn't only fly off out of the world. */
	private static boolean felled(Raid raid) {
		int killed = 0;
		for (ReefDrake drake : raid.drakes) {
			if (drake.isDeadOrDying()) {
				killed++;
			}
		}
		return killed * 2 > raid.drakes.size();
	}

	// ---- he comes ---------------------------------------------------------------------------------------------------

	/** He comes down after his drakes, to fight. False if there's nowhere. */
	static boolean descends(ServerLevel home, Vec3 at) {
		ServerPlayer near = null;
		double best = NEAR * NEAR * 2.0;
		for (ServerPlayer player : home.players()) {
			double d = player.position().distanceToSqr(at);
			if (player.isAlive() && !player.isSpectator() && d < best) {
				near = player;
				best = d;
			}
		}
		Vec3 to = near == null ? at : near.position();
		double turn = home.getRandom().nextDouble() * Math.PI * 2.0;
		BlockPos known = ShellShadow.lands(home, to), ground = known != null ? known : ground(home, to.add(Math.cos(turn) * DOWN_AT, 0.0, Math.sin(turn) * DOWN_AT));
		if (ground == null) {
			ground = BlockPos.containing(to);
		}
		Vec3 foot = Vec3.atBottomCenterOf(ground);
		alone = 0;
		if (!ReefKing.rise(home, ground)) {
			return false;
		}
		MagicFx.beam(home, foot.add(0.0, 70.0, 0.0), foot, 2.4F, BLACK, 26);
		MagicFx.blast(home, foot, 8.0F, BLACK);
		return true;
	}

	/**
	 * He comes for {@code player}, whom he heard ({@link ShellSpire}), whether or not his drakes are down. False if it can't be yet: his
	 * drakes get here before him, and on the first night he sees to his champion first.
	 */
	static boolean comesFor(ServerLevel home, ServerPlayer player) {
		if (raid != null && raid.ticks < (raid.first ? COMES + STAYS + FOLLOWS : COMES)) {
			return false;
		}
		if (ReefKing.up(home)) {
			return true;
		}
		if (!descends(home, player.position())) {
			return false;
		}
		if (raid != null) {
			// (and not a second time once they're beaten)
			raid.came = true;
		}
		return true;
	}

	/** The ground at {@code at}, or null if that land isn't there or it's far above or below. */
	static @Nullable BlockPos ground(ServerLevel home, Vec3 at) {
		BlockPos under = BlockPos.containing(at);
		if (home.getChunkSource().getChunkNow(under.getX() >> 4, under.getZ() >> 4) == null) {
			return null;
		}
		BlockPos ground = home.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, under);
		return Math.abs(ground.getY() - at.y) > 24.0 ? null : ground;
	}

	/** (Every tick he's up out here.) With nobody left near him he goes back up, and the next night may bring him again. */
	static void abide(ServerLevel level, Mob king) {
		if (king.tickCount % 20 != 0 || level != level.getServer().overworld() || !BlackShell.here(level.getServer())) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isSpectator() && player.distanceTo(king) < NEAR) {
				alone = 0;
				return;
			}
		}
		alone += 20;
		if (alone >= WAITS) {
			alone = 0;
			king.discard();
		}
	}

	// ---- his champion -------------------------------------------------------------------------------------------------

	/** The first night: he stands over the strongest there is about, and they get up his. */
	private static void shows(ServerLevel home, Raid raid) {
		if (raid.ticks == COMES) {
			raid.picked = strongest(home, raid.at);
			Vec3 by = raid.picked != null ? raid.picked.position() : raid.at;
			Vec3 stand = by.add(OFF, HIGH, 0.0);
			Mob he = ReefKing.body(home, stand, 90.0F);
			if (he == null) {
				return;
			}
			he.setAttached(SHOWN, true);
			he.setNoAi(true);
			he.setNoGravity(true);
			he.setPermanentlyInvulnerable(true);
			raid.he = he;
			if (!home.addFreshEntity(he)) {
				raid.he = null;
				return;
			}
			ReefKing.dress(home, he);
			MagicFx.beam(home, stand.add(0.0, 70.0, 0.0), stand, 3.0F, BLACK, 30);
			home.playSound(null, stand.x, stand.y, stand.z, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 4.0F, 0.5F);
			com.jaymospowers.core.Shakes.around(home, stand, 90.0, 1.2F);
			return;
		}
		Mob he = raid.he;
		if (he == null || raid.ticks < COMES) {
			return;
		}
		int into = raid.ticks - COMES;
		Mob picked = raid.picked != null && raid.picked.isAlive() ? raid.picked : null;
		Vec3 hand = he.position().add(0.0, he.getBbHeight() * 0.6, 0.0);
		if (into % 10 == 0) {
			home.sendParticles(MagicFx.wisp(BLACK, 1.8F), he.getX(), he.getY(), he.getZ(), 14, 0.7, 0.4, 0.7, 0.03);
		}
		if (picked != null && into > 30 && into < STAYS - 40) {
			picked.getNavigation().stop();
			picked.setDeltaMovement(0.0, picked.getDeltaMovement().y, 0.0);
			if (into % 6 == 0) {
				Vec3 to = picked.position().add(0.0, picked.getBbHeight() * 0.6, 0.0);
				for (int i = 0; i < 3; i++) {
					MagicFx.stroke(home, hand, to, new Vec3(home.getRandom().nextDouble() - 0.5, -0.6, home.getRandom().nextDouble() - 0.5).scale(3.0), 0.22F, BLACK, 8);
				}
				home.playSound(null, to.x, to.y, to.z, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.5F, 0.4F);
			}
		}
		if (picked != null && into == STAYS - 40) {
			crown(home, picked);
		}
		if (into >= STAYS) {
			Vec3 at = he.position();
			MagicFx.beam(home, at, at.add(0.0, 70.0, 0.0), 2.4F, BLACK, 24);
			MagicFx.blast(home, at, 5.0F, BLACK);
			he.discard();
			raid.he = null;
		}
	}

	/** Takes {@code mob} for his champion. */
	static void crown(ServerLevel home, Mob mob) {
		Taken.take(home, mob, Taken.HOME);
		boost(mob, Attributes.MAX_HEALTH, CHAMPION_HEALTH);
		boost(mob, Attributes.ATTACK_DAMAGE, CHAMPION_DAMAGE);
		boost(mob, Attributes.SCALE, CHAMPION_SIZE);
		mob.setHealth(mob.getMaxHealth());
		mob.setPersistenceRequired();
		home.setAttached(CHAMPION, mob.getUUID());
		Vec3 at = mob.position();
		MagicFx.blast(home, at.add(0.0, 1.0, 0.0), 4.0F, BLACK);
		MagicFx.ring(home, at.add(0.0, 0.2, 0.0), 6.0F, 0xD91622);
		home.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 2.0F, 0.9F);
	}

	private static void boost(Mob mob, Holder<Attribute> attribute, double by) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null && !instance.hasModifier(JaymosPowers.id("reef_champion"))) {
			instance.addPermanentModifier(new AttributeModifier(JaymosPowers.id("reef_champion"), by, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	private static void unboost(Mob mob, Holder<Attribute> attribute) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.removeModifier(JaymosPowers.id("reef_champion"));
		}
	}

	/** The strongest fighter living about there who isn't anybody's already, or null. */
	static @Nullable Mob strongest(ServerLevel home, Vec3 at) {
		Mob best = null;
		double most = 0.0;
		for (Mob mob : home.getEntitiesOfClass(Mob.class, AABB.ofSize(at, LOOKS * 2.0, 60.0, LOOKS * 2.0), ShellNights::takeable)) {
			double strong = mob.getMaxHealth() + mob.getArmorValue() * 2.0
				+ (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null ? mob.getAttributeValue(Attributes.ATTACK_DAMAGE) * 5.0 : 0.0);
			if (strong > most) {
				best = mob;
				most = strong;
			}
		}
		return best;
	}

	/** One of the townsfolk, guards or travellers, whom the black could take: nobody a symbiote is on already, but for a white one ({@link KingsWhite}). */
	static boolean takeable(Mob mob) {
		return mob.isAlive() && !mob.isBaby() && WebInhabit.humanoid(mob) && !(mob instanceof Enemy) && (!WebInhabit.isHost(mob) || Taken.whiteOn(mob)) && !Taken.is(mob) && !Downed.isDowned(mob)
			&& !KingdomsCompat.boss(mob) && !mob.isInvulnerable();
	}

	/** He comes with them every night: brought in at the edge of where they come down. */
	private static void champion(ServerLevel home, Raid begun) {
		UUID id = home.getAttached(CHAMPION);
		if (id == null || !(home.getEntity(id) instanceof Mob champion) || !champion.isAlive() || !Taken.is(champion)) {
			return;
		}
		BlockPos ground = ground(home, begun.at.add(22.0, 0.0, 10.0));
		if (ground != null && champion.position().distanceTo(begun.at) > 40.0) {
			champion.teleportTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
			MagicFx.pool(home, Vec3.atBottomCenterOf(ground), 3.0F, BLACK, 40);
		}
		champion.setHealth(champion.getMaxHealth());
	}

	// ---- whom his drakes strike ----------------------------------------------------------------------------------------

	/** A drake out here has struck {@code body}: somebody it can take may get up his. */
	static void struck(ServerLevel level, LivingEntity body) {
		if (!(body instanceof Mob mob) || !takeable(mob) && !ShellBeasts.takeable(mob) || !BlackShell.here(level.getServer()) && !com.jaymospowers.power.zfighter.dimmet.Dimmet.is(level) || level.getRandom().nextFloat() > TAKES) {
			return;
		}
		if (level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(64.0), Taken::is).size() < MOST_TAKEN) {
			Taken.take(level, mob, Taken.HOME);
		}
	}

	/** Whom a drake goes for out here when no player is nearer: anybody of ours in the open. */
	static @Nullable Mob prey(ServerLevel level, ReefDrake drake, double within) {
		Mob best = null;
		double near = within * within;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, drake.getBoundingBox().inflate(within), ShellNights::takeable)) {
			double d = mob.distanceToSqr(drake);
			if (d < near && level.canSeeSky(mob.blockPosition().above()) && drake.hasLineOfSight(mob)) {
				best = mob;
				near = d;
			}
		}
		return best;
	}

	/** The nearest of the townsfolk, guards or travellers {@code from} can see, or null. */
	static @Nullable Mob nearest(ServerLevel level, Mob from, double within) {
		Mob best = null;
		double near = within * within;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, from.getBoundingBox().inflate(within), ShellNights::takeable)) {
			double d = mob.distanceToSqr(from);
			if (d < near && from.hasLineOfSight(mob)) {
				best = mob;
				near = d;
			}
		}
		return best;
	}

	static @Nullable Entity championNow(MinecraftServer server) {
		UUID id = server.overworld().getAttached(CHAMPION);
		return id == null ? null : server.overworld().getEntity(id);
	}
}
