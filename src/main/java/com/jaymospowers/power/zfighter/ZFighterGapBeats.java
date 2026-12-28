package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Karma;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The side raids as scenes (Andy's Z Fighter beat sheet, row R; wave 5 answers q25 to q27), on {@link ZFighterGapRaids}.
 * <ul>
 * <li><b>R5, the crashed pod:</b> it comes down as a streak and a boom, and its pilot crawls out and asks the first fighter
 * near for help, in a hail. A while later the hunters come down after the pilot. One pod in {@link #LIAR_ONE_IN} has a
 * liar for a pilot: the raider the others are hunting, and they are Patrol-marked. Help the pilot (say so, or strike a
 * hunter) and you fight the hunters with him; once they're down an honest pilot thanks and pays you and flies off, and a
 * liar turns on you. Side with the hunters (say so, or strike the pilot) and they take the pilot and go: a liar's hunters
 * thank you and pay; an honest one's take him all the same, and that weighs on you a little.</li>
 * <li><b>R6, the razed Verdant village:</b> the tyrant's soldiers sit round the fire in the square eating, and don't look
 * round: crouch and you can creep up on them (an unaware one takes a blow twice as hard), but one who sees you rouses
 * them all. A child hiding by the rubble leads you to the root cellar where the survivors and their elder hide. Once the
 * soldiers are beaten the folk come out; over the next days they clear the rubble and build again, and their elder is a
 * master for you: one lesson a day, as the camps' masters give, and the waking rite here for a Verdant fighter.</li>
 * <li><b>R7, the demon camp:</b> its soldiers sit round the fire, its watchers walk between the tents, and chained in the
 * tents are two to four captives. A watcher who sees you (standing, near, facing you; crouched, only close) raises the
 * alarm, as does a blow or the camp's bell: they all rise, the bell rings and more of the army comes. Hold use on a
 * captive to work the chain loose; freed, they walk to the nearest portal and go through to settle in a town.</li>
 * <li><b>R7, the machine base:</b> its middle block is a terminal: use it to read what the machines think they are doing.</li>
 * </ul>
 */
public final class ZFighterGapBeats {
	/** One pod in so many has a liar for its pilot. */
	static final int LIAR_ONE_IN = 3;
	/** The pilot crawls this long; asks a fighter this near; the hunters come this long after the crash, or after his ask. */
	static final int CRAWL_TICKS = 80, HUNTERS_AFTER = 600, HUNTERS_AFTER_ASK = 200, TAKEN_AFTER = 60;
	static final double ASK_NEAR = 10.0, HUNTER_ASK_NEAR = 18.0;
	static final int PILOT_PAY = 30, PATROL_PAY = 25;
	static final float LET_TAKEN_KARMA = -1.0F;
	/** An unaware soldier sees you this far standing (in sight), this far crouched; one sitting only this near. */
	static final double SEES = 16.0, SEES_CROUCHED = 5.0, SITTER_SEES = 4.0;
	static final float FACING = 0.2F, UNAWARE_BLOW = 2.0F;
	/** Around the fire: how far the soldiers sit; how often they eat. */
	static final double FIRE_RING = 3.0;
	static final int EAT_EVERY = 40;
	/** The cellar: how far from the square its steps start, how deep it goes, how big the room is. */
	static final int CELLAR_OFF = 5, CELLAR_DEEP = 5, ROOM = 2;
	static final double CHILD_SEES = 6.0;
	/** The hamlet's elder, and the days it takes to build again. */
	static final int REBUILD_STAGES = 3;
	static final long DAY = 24000L;
	/** The camp: how many captives, how many more of the army come on the alarm, how long the chain takes to work loose. */
	static final int CAPTIVES_MIN = 2, CAPTIVES_MAX = 4, ARMY_COMES = 4, FREE_TICKS = 40, USE_GAP = 10;
	/** Freed captives look this far for a portal, walk at most this long, and the hold breaks after this gap in uses. */
	static final int PORTAL_LOOK = 128, FREED_WALK = 2400;
	static final double PORTAL_REACH = 2.5;
	/** The terminal's lines: how many it shows, how far apart. */
	static final int LOG_LINES = 4, LOG_GAP = 50, LOG_POOL = 12;
	static final int WORD_COLOR = 0xE8D9B0;

	static final String UNAWARE_TAG = "jaymospowers_gap_unaware", WATCHER_TAG = "jaymospowers_gap_watcher", PILOT_TAG = "jaymospowers_gap_pilot",
		HUNTER_TAG = "jaymospowers_gap_hunter", FOLK_TAG = "jaymospowers_gap_folk", CAPTIVE_TAG = "jaymospowers_gap_captive",
		ELDER_TAG = "jaymospowers_verdant_elder";

	/** The rebuilt hamlets (overworld): centre, elder, stage, day. */
	public static final AttachmentType<CompoundTag> HAMLETS = AttachmentRegistry.create(JaymosPowers.id("zfighter_gap_hamlets"),
		builder -> builder.persistent(CompoundTag.CODEC));
	/** The machine bases' terminals (on their world). */
	public static final AttachmentType<CompoundTag> TERMINALS = AttachmentRegistry.create(JaymosPowers.id("zfighter_gap_terminals"),
		builder -> builder.persistent(CompoundTag.CODEC));

	private static final class Crash {
		final ServerLevel level;
		final BlockPos ground;
		final UUID pilot;
		final UUID pod;
		final boolean liar;
		final long at;
		final int chiefName;
		final List<UUID> hunters = new ArrayList<>();
		final List<PodEntity> hunterPods = new ArrayList<>();
		final Set<UUID> struck = new HashSet<>();
		boolean asked, called, hunterAsked, aside, revealed;
		int coming;
		long huntersAt, asideAt;
		@Nullable UUID helper;

		Crash(ServerLevel level, BlockPos ground, UUID pilot, UUID pod, boolean liar, long at, int chiefName) {
			this.level = level;
			this.ground = ground;
			this.pilot = pilot;
			this.pod = pod;
			this.liar = liar;
			this.at = at;
			this.chiefName = chiefName;
		}
	}

	private static final class Razed {
		final ServerLevel level;
		final BlockPos centre;
		final BlockPos cellarTop;
		final BlockPos room;
		final List<UUID> soldiers = new ArrayList<>();
		final List<UUID> folk = new ArrayList<>();
		@Nullable UUID elder, child;
		boolean alarmed, leading, led, found, out;

		Razed(ServerLevel level, BlockPos centre, BlockPos cellarTop, BlockPos room) {
			this.level = level;
			this.centre = centre;
			this.cellarTop = cellarTop;
			this.room = room;
		}
	}

	private static final class Camp {
		final ServerLevel level;
		final BlockPos centre;
		final BlockPos bell;
		final List<UUID> soldiers = new ArrayList<>();
		final List<UUID> watchers = new ArrayList<>();
		final Map<UUID, BlockPos[]> chains = new HashMap<>();
		final List<BlockPos> round = new ArrayList<>();
		final Map<UUID, Integer> step = new HashMap<>();
		boolean alarmed;

		Camp(ServerLevel level, BlockPos centre, BlockPos bell) {
			this.level = level;
			this.centre = centre;
			this.bell = bell;
		}
	}

	private static final class Freed {
		final ServerLevel level;
		final UUID who;
		final long at;
		@Nullable BlockPos portal;

		Freed(ServerLevel level, UUID who, long at, @Nullable BlockPos portal) {
			this.level = level;
			this.who = who;
			this.at = at;
			this.portal = portal;
		}
	}

	/** A hold on a captive's chain: who, how long so far, and the last use. */
	private record Working(UUID captive, int ticks, long last) {
	}

	private static final List<Crash> CRASHES = new ArrayList<>();
	private static final List<Razed> RAZED = new ArrayList<>();
	private static final List<Camp> CAMPS = new ArrayList<>();
	private static final List<Freed> FREED = new ArrayList<>();
	private static final Map<UUID, Working> WORKING = new HashMap<>();
	private static final Set<UUID> FOLK = new HashSet<>();
	private static boolean spawning;

	private ZFighterGapBeats() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterGapBeats::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CRASHES.clear();
			RAZED.clear();
			CAMPS.clear();
			FREED.clear();
			WORKING.clear();
			FOLK.clear();
		});
		// the folk of a raid that's over (a restart) go with it
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!spawning && entity.entityTags().contains(FOLK_TAG) && !FOLK.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken > 0.0F && entity.level() instanceof ServerLevel level) {
				struck(level, entity, source);
			}
		});
		// hold use on a captive: the chain is worked loose
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !entity.entityTags().contains(CAPTIVE_TAG)
				|| !(player instanceof ServerPlayer server)) {
				return InteractionResult.PASS;
			}
			work(server, entity);
			return InteractionResult.SUCCESS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer server)
				|| !(level instanceof ServerLevel sl)) {
				return InteractionResult.PASS;
			}
			BlockPos pos = hit.getBlockPos();
			ListTag terminals = list(sl, TERMINALS);
			if (terminals != null && terminals.contains(LongTag.valueOf(pos.asLong()))) {
				read(server, pos);
				return InteractionResult.SUCCESS;
			}
			for (Camp c : CAMPS) {
				if (c.level == sl && c.bell.equals(pos) && !c.alarmed) {
					// (you rang their bell: the camp rises; the bell rings as it would)
					alarm(c, server);
				}
			}
			return InteractionResult.PASS;
		});
	}

	// ---------------------------------------------------------------- shared

	private static ListTag list(ServerLevel level, AttachmentType<CompoundTag> type) {
		CompoundTag tag = level.getAttached(type);
		return tag == null ? new ListTag() : tag.getListOrEmpty("all");
	}

	private static void keep(ServerLevel level, AttachmentType<CompoundTag> type, ListTag list) {
		CompoundTag tag = new CompoundTag();
		tag.put("all", list);
		level.setAttached(type, tag);
	}

	/** Whether {@code rogue} holds off {@code target}: an unaware soldier everyone, a pilot all but his hunters, a hunter all but his quarry and who struck him. */
	static boolean holds(ZFighterRogue rogue, LivingEntity target) {
		if (rogue.entityTags().contains(UNAWARE_TAG)) {
			return true;
		}
		if (rogue.entityTags().contains(PILOT_TAG)) {
			return !target.entityTags().contains(HUNTER_TAG);
		}
		if (rogue.entityTags().contains(HUNTER_TAG)) {
			Crash c = crashOf(rogue.getUUID());
			return c != null && !target.getUUID().equals(c.pilot) && !c.struck.contains(target.getUUID());
		}
		return false;
	}

	/** Whether {@code e} is one of a gap raid's own the raid's hunting leaves alone (an unaware soldier, a pilot, a hunter). */
	static boolean ownTargeting(Entity e) {
		return e.entityTags().contains(UNAWARE_TAG) || e.entityTags().contains(PILOT_TAG) || e.entityTags().contains(HUNTER_TAG);
	}

	/** An unaware soldier takes a crept-up blow twice as hard. */
	static float unaware(LivingEntity victim, DamageSource source, float damage) {
		return victim.entityTags().contains(UNAWARE_TAG) && source.getEntity() instanceof Player ? damage * UNAWARE_BLOW : damage;
	}

	private static @Nullable Crash crashOf(UUID hunter) {
		for (Crash c : CRASHES) {
			if (c.hunters.contains(hunter)) {
				return c;
			}
		}
		return null;
	}

	/** One of MCA's own folk (Kingdoms' shrine-keeper maker), tagged {@link #FOLK_TAG}; null without them. */
	private static @Nullable LivingEntity folk(ServerLevel level, Vec3 at, float yaw, boolean female, boolean child, boolean old, BlockPos home) {
		spawning = true;
		try {
			LivingEntity made = KingdomsCompat.call("OrbHunt", "keeper", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class,
				boolean.class, boolean.class, BlockPos.class, String.class}, null, level, at, yaw, female, child, old, home, FOLK_TAG) instanceof LivingEntity e ? e : null;
			if (made != null) {
				FOLK.add(made.getUUID());
				if (made instanceof Mob mob) {
					mob.setPersistenceRequired();
				}
			}
			return made;
		} finally {
			spawning = false;
		}
	}

	private static boolean gone(ServerLevel level, UUID id, BlockPos near) {
		Entity e = level.getEntity(id);
		if (e != null) {
			return !e.isAlive() || Downed.isDowned(e);
		}
		// (out of sight in an unloaded chunk isn't beaten)
		return level.isPositionEntityTicking(near);
	}

	private static Vec3 surface(ServerLevel level, double x, double z) {
		int bx = Mth.floor(x), bz = Mth.floor(z);
		return new Vec3(bx + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz), bz + 0.5);
	}

	/** Whether {@code watcher} sees {@code player}: in sight and facing them, near enough for how they stand. */
	private static boolean sees(LivingEntity watcher, ServerPlayer player, double standing, double crouched, boolean facing) {
		if (player.isSpectator() || player.isCreative()) {
			return false;
		}
		double d = watcher.distanceTo(player);
		if (d > (player.isCrouching() ? crouched : standing) || !watcher.hasLineOfSight(player)) {
			return false;
		}
		if (!facing || d < 2.0) {
			return true;
		}
		Vec3 to = player.position().subtract(watcher.position()).normalize();
		return watcher.getLookAngle().dot(to) > FACING;
	}

	private static void eat(ServerLevel level, LivingEntity who) {
		level.playSound(null, who.getX(), who.getEyeY(), who.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.HOSTILE, 0.5F, 0.9F);
		Vec3 mouth = who.getEyePosition().add(who.getLookAngle().scale(0.3));
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.COOKED_MUTTON), mouth.x, mouth.y - 0.1, mouth.z, 4, 0.05, 0.05, 0.05, 0.05);
	}

	private static void sit(Mob mob, Vec3 face) {
		if (!mob.isPassenger()) {
			KingdomsCompat.call("GroundSeats", "sitDown", new Class<?>[] {Mob.class, Vec3.class}, false, mob, face);
		}
	}

	private static void rise(Mob mob) {
		mob.removeTag(UNAWARE_TAG);
		if (mob.isPassenger()) {
			KingdomsCompat.call("GroundSeats", "standUp", new Class<?>[] {Mob.class}, null, mob);
		}
	}

	private static void struck(ServerLevel level, LivingEntity victim, DamageSource source) {
		Entity by = source.getEntity();
		for (Razed r : RAZED) {
			if (!r.alarmed && r.soldiers.contains(victim.getUUID())) {
				rouse(r, by instanceof ServerPlayer p ? p : null, victim);
			}
		}
		for (Camp c : CAMPS) {
			if (!c.alarmed && (c.soldiers.contains(victim.getUUID()) || c.watchers.contains(victim.getUUID()))) {
				alarm(c, by instanceof ServerPlayer p ? p : null);
			}
		}
		if (!(by instanceof ServerPlayer player)) {
			return;
		}
		for (Crash c : CRASHES) {
			if (c.hunters.contains(victim.getUUID())) {
				// (strike a hunter: you're with the pilot)
				c.struck.add(player.getUUID());
				if (c.helper == null && !c.aside) {
					c.helper = player.getUUID();
				}
			} else if (victim.getUUID().equals(c.pilot) && !c.revealed && c.helper == null && !c.aside) {
				// (strike the pilot: you're with the hunters)
				c.aside = true;
				c.asideAt = level.getGameTime();
				c.helper = player.getUUID();
			}
		}
	}

	// ---------------------------------------------------------------- R5: the crashed pod

	/** The crashed pod hit the ground: a boom, smoke and fire, no harm. */
	static void boom(ServerLevel level, BlockPos at) {
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, true, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, true, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 12, 1.0, 0.5, 1.0, 0.02);
		level.playSound(null, at, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 4.0F, 0.7F);
		com.jaymospowers.core.Shakes.around(level, Vec3.atCenterOf(at), 48.0, 1.2F);
	}

	/** The pilot is out of the wreck: he crawls, then asks for help when a fighter comes near; the hunters come later. */
	static void crashed(ServerLevel level, ZFighterRogue pilot, PodEntity pod, BlockPos ground, boolean liar) {
		int name = level.getRandom().nextInt(8);
		pilot.setCustomName(Component.translatable("entity.jaymospowers.gap_raid.pilot." + level.getRandom().nextInt(6)));
		pilot.getAttribute(Attributes.MAX_HEALTH).setBaseValue(ZFighterRogue.TYRANT_HEALTH * 0.6);
		pilot.setHealth(pilot.getMaxHealth() * 0.5F);
		pilot.addTag(PILOT_TAG);
		pilot.setPose(Pose.SWIMMING);
		pilot.getNavigation().stop();
		CRASHES.add(new Crash(level, ground, pilot.getUUID(), pod.getUUID(), liar, level.getGameTime(), name));
	}

	/** Whether the pilot who crashed at {@code ground} is a liar: then it's the Patrol who hunt them. */
	static boolean liar(BlockPos ground) {
		return CRASHES.stream().anyMatch(c -> c.ground.equals(ground) && c.liar);
	}

	/** One of the hunters came down ({@link ZFighterGapRaids#hunters}): Patrol-marked after a liar, raiders after an honest pilot. */
	static void hunterLanded(ServerLevel level, BlockPos crash, ZFighterRogue hunter, PodEntity pod) {
		for (Crash c : CRASHES) {
			if (c.ground.equals(crash)) {
				hunter.addTag(HUNTER_TAG);
				if (c.liar) {
					hunter.setCustomName(Component.translatable("entity.jaymospowers.gap_raid.patrol_hunter"));
				}
				c.hunters.add(hunter.getUUID());
				c.hunterPods.add(pod);
				c.coming = Math.max(0, c.coming - 1);
				if (level.getEntity(c.pilot) instanceof LivingEntity pilot && !c.aside) {
					hunter.setTarget(pilot);
				}
			}
		}
	}

	private static void crashes(long now) {
		for (Iterator<Crash> it = CRASHES.iterator(); it.hasNext();) {
			Crash c = it.next();
			ServerLevel level = c.level;
			if (!level.isPositionEntityTicking(c.ground)) {
				continue;
			}
			Entity pe = level.getEntity(c.pilot);
			ZFighterRogue pilot = pe instanceof ZFighterRogue r && r.isAlive() ? r : null;
			if (pilot == null) {
				// (the pilot is dead or gone: the hunters go home)
				for (UUID h : c.hunters) {
					leaveWith(level, h);
				}
				liftOff(c);
				ZFighterGapRaids.settle(level, c.ground);
				it.remove();
				continue;
			}
			long since = now - c.at;
			if (since < CRAWL_TICKS) {
				pilot.setPose(Pose.SWIMMING);
				pilot.getNavigation().stop();
				continue;
			}
			if (pilot.getPose() == Pose.SWIMMING) {
				pilot.setPose(Pose.STANDING);
			}
			// his ask, of the first fighter near
			if (!c.asked) {
				ServerPlayer near = nearest(level, pilot, ASK_NEAR);
				if (near != null) {
					c.asked = true;
					c.huntersAt = now + HUNTERS_AFTER_ASK;
					ZFighterNpcs.ask(near, pilot, Component.translatable(c.liar ? "gap.jaymospowers.pod.ask.liar" : "gap.jaymospowers.pod.ask"), List.of(
						ZFighterNpcs.Option.of("gap.jaymospowers.pod.opt.help", true, () -> {
							if (!c.aside) {
								c.helper = near.getUUID();
								ZFighterTales.tell(near, pilot, Component.translatable("gap.jaymospowers.pod.helped"));
							}
						}),
						ZFighterNpcs.Option.of("gap.jaymospowers.pod.opt.no", true,
							() -> ZFighterTales.tell(near, pilot, Component.translatable("gap.jaymospowers.pod.refused")))));
				}
			}
			if (!c.called && now >= (c.asked ? c.huntersAt : c.at + HUNTERS_AFTER)) {
				c.called = true;
				c.coming = ZFighterGapRaids.hunters(level, c.ground);
			}
			// the hunters' word, to a fighter near who hasn't picked a side
			if (!c.hunterAsked && c.helper == null && !c.aside && !c.hunters.isEmpty() && level.getEntity(c.hunters.get(0)) instanceof ZFighterRogue lead && lead.isAlive()
				&& !VillagerApe.raging(lead)) {
				ServerPlayer near = nearest(level, lead, HUNTER_ASK_NEAR);
				if (near != null) {
					c.hunterAsked = true;
					ZFighterNpcs.ask(near, lead, Component.translatable(c.liar ? "gap.jaymospowers.pod.hunters.ask.patrol" : "gap.jaymospowers.pod.hunters.ask"), List.of(
						ZFighterNpcs.Option.of("gap.jaymospowers.pod.opt.aside", true, () -> {
							if (c.helper == null) {
								c.aside = true;
								c.asideAt = level.getGameTime();
								c.helper = near.getUUID();
							}
						}),
						ZFighterNpcs.Option.of("gap.jaymospowers.pod.opt.stand", true, () -> {
							if (!c.aside) {
								c.helper = near.getUUID();
								c.struck.add(near.getUUID());
								ZFighterTales.tell(near, lead, Component.translatable("gap.jaymospowers.pod.hunters.so_be_it"));
							}
						})));
				}
			}
			ServerPlayer helper = c.helper == null ? null : level.getServer().getPlayerList().getPlayer(c.helper);
			if (c.aside && !c.called) {
				// (you struck him before they came: they come now)
				c.called = true;
				c.coming = ZFighterGapRaids.hunters(level, c.ground);
				c.asideAt = now;
			}
			if (c.aside) {
				// (they close on him; he gives up; they take him and go)
				pilot.setTarget(null);
				for (UUID h : c.hunters) {
					if (level.getEntity(h) instanceof Mob m && m.isAlive()) {
						m.setTarget(null);
						m.getNavigation().moveTo(pilot, 1.0);
					}
				}
				if (now - c.asideAt >= TAKEN_AFTER && (c.coming == 0 && !c.hunters.isEmpty() || now - c.asideAt >= TAKEN_AFTER * 8)) {
					LivingEntity speaker = c.hunters.isEmpty() || !(level.getEntity(c.hunters.get(0)) instanceof LivingEntity l) || VillagerApe.raging(l) ? null : l;
					if (helper != null && speaker != null) {
						ZFighterTales.tell(helper, speaker, Component.translatable(c.liar ? "gap.jaymospowers.pod.aside.patrol" : "gap.jaymospowers.pod.aside.taken"));
					}
					if (helper != null) {
						if (c.liar) {
							ZFighterSagas.paySilver(helper, PATROL_PAY);
						} else {
							Karma.add(helper, LET_TAKEN_KARMA);
						}
					}
					leaveWith(level, c.pilot);
					for (UUID h : c.hunters) {
						leaveWith(level, h);
					}
					liftOff(c);
					ZFighterGapRaids.settle(level, c.ground);
					it.remove();
				}
				continue;
			}
			if (!c.called || c.coming > 0 || c.hunters.isEmpty()) {
				continue;
			}
			boolean huntersDown = true;
			for (UUID h : c.hunters) {
				if (!gone(level, h, c.ground)) {
					huntersDown = false;
				}
			}
			if (!huntersDown) {
				continue;
			}
			if (c.liar) {
				if (!c.revealed) {
					// (the hunters are down: the liar shows what he is)
					c.revealed = true;
					pilot.removeTag(PILOT_TAG);
					pilot.setCustomName(Component.translatable("entity.jaymospowers.raider.chief." + c.chiefName));
					ServerPlayer mark = helper != null ? helper : nearest(level, pilot, 32.0);
					if (mark != null) {
						ZFighterTales.tell(mark, pilot, Component.translatable("gap.jaymospowers.pod.liar.turns"));
						pilot.setTarget(mark);
					}
					level.playSound(null, pilot.getX(), pilot.getY(), pilot.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 1.5F, 1.3F);
				}
				// (he's fought out as any raider: once he's gone the pod above settles the raid)
				continue;
			}
			// (an honest pilot: thanks, pay, and off in his pod)
			if (helper != null) {
				ZFighterTales.tell(helper, pilot, Component.translatable("gap.jaymospowers.pod.thanks"));
				ZFighterSagas.paySilver(helper, PILOT_PAY);
			}
			liftOff(c);
			it.remove();
			// (a moment for his word, then he's aboard and away: the raid's parked pods lift off)
			ZFighterSagaBeats.later(60, () -> {
				leaveWith(level, c.pilot);
				ZFighterGapRaids.settle(level, c.ground);
			});
		}
	}

	private static @Nullable ServerPlayer nearest(ServerLevel level, Entity from, double range) {
		ServerPlayer best = null;
		double bd = range * range;
		for (ServerPlayer p : level.players()) {
			double d = p.distanceToSqr(from);
			if (!p.isSpectator() && d <= bd) {
				bd = d;
				best = p;
			}
		}
		return best;
	}

	/** {@code id} goes aboard (out of sight, in smoke). */
	private static void leaveWith(ServerLevel level, UUID id) {
		Entity e = level.getEntity(id);
		if (e != null && e.isAlive()) {
			level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY() + 1.0, e.getZ(), 8, 0.3, 0.5, 0.3, 0.05);
			e.discard();
		}
	}

	private static void liftOff(Crash c) {
		for (PodEntity p : c.hunterPods) {
			if (p.isAlive()) {
				ZFighterPatrol.takeOff(c.level, p);
			}
		}
		c.hunterPods.clear();
	}

	// ---------------------------------------------------------------- R6: the razed Verdant village

	/** The razed village is built and its soldiers are round the fire: dig the root cellar, hide its folk, and the child by the rubble. */
	static void razed(ServerLevel level, BlockPos centre, List<ZFighterRogue> soldiers) {
		RandomSource random = level.getRandom();
		Direction dir = Direction.Plane.HORIZONTAL.getRandomDirection(random);
		BlockPos top = BlockPos.containing(surface(level, centre.getX() + dir.getStepX() * CELLAR_OFF, centre.getZ() + dir.getStepZ() * CELLAR_OFF));
		BlockPos room = cellar(level, top, dir);
		Razed r = new Razed(level, centre, top, room);
		for (ZFighterRogue s : soldiers) {
			r.soldiers.add(s.getUUID());
			s.addTag(UNAWARE_TAG);
		}
		RAZED.add(r);
		// (three of the village and their elder, below)
		for (int i = 0; i < 3; i++) {
			LivingEntity f = folk(level, Vec3.atBottomCenterOf(room).add(i - 1.0, 0.0, 0.5), random.nextFloat() * 360.0F, random.nextBoolean(), false, false, room);
			if (f != null) {
				hide(f);
				r.folk.add(f.getUUID());
			}
		}
		LivingEntity elder = folk(level, Vec3.atBottomCenterOf(room).add(0.0, 0.0, -1.0), 0.0F, random.nextBoolean(), false, true, room);
		if (elder != null) {
			hide(elder);
			r.elder = elder.getUUID();
			r.folk.add(elder.getUUID());
		}
		// (a child hiding by the rubble, to the side of the way down)
		Direction side = dir.getClockWise();
		Vec3 by = surface(level, top.getX() + side.getStepX() * 3, top.getZ() + side.getStepZ() * 3);
		LivingEntity child = folk(level, by, random.nextFloat() * 360.0F, random.nextBoolean(), true, false, room);
		if (child != null) {
			hide(child);
			r.child = child.getUUID();
			r.folk.add(child.getUUID());
			BlockPos at = BlockPos.containing(by);
			for (Direction d : new Direction[] {dir, dir.getOpposite()}) {
				BlockPos rubble = at.relative(d);
				if (level.getBlockState(rubble).isAir()) {
					level.setBlock(rubble, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
	}

	private static void hide(LivingEntity e) {
		if (e instanceof Mob mob) {
			mob.setNoAi(true);
		}
		e.setPose(Pose.CROUCHING);
	}

	private static void free(LivingEntity e) {
		if (e instanceof Mob mob) {
			mob.setNoAi(false);
		}
		e.setPose(Pose.STANDING);
	}

	/** A root cellar: steps down from {@code top} along {@code dir}, and a room at the bottom with a lamp. Its room's floor middle. */
	private static BlockPos cellar(ServerLevel level, BlockPos top, Direction dir) {
		BlockState air = Blocks.AIR.defaultBlockState(), floor = Blocks.PACKED_MUD.defaultBlockState();
		for (int i = 0; i < CELLAR_DEEP; i++) {
			BlockPos step = top.relative(dir, i).below(i);
			for (int h = 0; h < 3; h++) {
				level.setBlock(step.above(h), air, Block.UPDATE_ALL);
			}
			if (!level.getBlockState(step.below()).isSolid()) {
				level.setBlock(step.below(), floor, Block.UPDATE_ALL);
			}
		}
		BlockPos room = top.relative(dir, CELLAR_DEEP + ROOM).below(CELLAR_DEEP);
		for (int a = -ROOM; a <= ROOM; a++) {
			for (int b = -ROOM; b <= ROOM; b++) {
				BlockPos p = room.relative(dir, a).relative(dir.getClockWise(), b);
				for (int h = 0; h < 3; h++) {
					level.setBlock(p.above(h), air, Block.UPDATE_ALL);
				}
				level.setBlock(p.below(), floor, Block.UPDATE_ALL);
				level.setBlock(p.above(3), Blocks.SPRUCE_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		// (the way in from the last step to the room)
		for (int i = CELLAR_DEEP; i < CELLAR_DEEP + ROOM; i++) {
			BlockPos p = top.relative(dir, i).below(CELLAR_DEEP - 1);
			for (int h = 0; h < 2; h++) {
				level.setBlock(p.above(h), air, Block.UPDATE_ALL);
			}
		}
		level.setBlock(room.relative(dir, ROOM).relative(dir.getClockWise(), ROOM), Blocks.LANTERN.defaultBlockState(), Block.UPDATE_ALL);
		level.setBlock(room.relative(dir, ROOM).relative(dir.getCounterClockWise(), ROOM), Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
		return room;
	}

	private static void rouse(Razed r, @Nullable ServerPlayer by, @Nullable LivingEntity seer) {
		r.alarmed = true;
		for (UUID id : r.soldiers) {
			if (r.level.getEntity(id) instanceof Mob mob && mob.isAlive()) {
				rise(mob);
				if (by != null) {
					mob.setTarget(by);
				}
			}
		}
		if (seer != null) {
			ZFighterKingdoms.say(seer, Component.translatable("gap.jaymospowers.razed.roused"), 0xD04040, 24.0);
			r.level.playSound(null, seer.getX(), seer.getY(), seer.getZ(), SoundEvents.PILLAGER_CELEBRATE, SoundSource.HOSTILE, 1.5F, 0.8F);
		}
		// (the child ducks down again)
		if (!r.led && r.child != null && r.level.getEntity(r.child) instanceof LivingEntity child) {
			hide(child);
			r.leading = false;
		}
	}

	private static void razedTick(long now) {
		for (Iterator<Razed> it = RAZED.iterator(); it.hasNext();) {
			Razed r = it.next();
			ServerLevel level = r.level;
			if (!level.isPositionEntityTicking(r.centre)) {
				continue;
			}
			Vec3 fire = Vec3.atBottomCenterOf(r.centre);
			boolean beaten = true;
			for (UUID id : r.soldiers) {
				if (!gone(level, id, r.centre)) {
					beaten = false;
				}
				if (!r.alarmed && level.getEntity(id) instanceof Mob mob && mob.isAlive()) {
					if (mob.distanceToSqr(fire) <= (FIRE_RING + 2.0) * (FIRE_RING + 2.0)) {
						sit(mob, fire);
					}
					if (now % EAT_EVERY == Math.floorMod(id.hashCode(), EAT_EVERY) / 10 * 10) {
						eat(level, mob);
					}
					for (ServerPlayer p : level.players()) {
						if (sees(mob, p, mob.isPassenger() ? SITTER_SEES : SEES, mob.isPassenger() ? SITTER_SEES * 0.5 : SEES_CROUCHED, !mob.isPassenger())) {
							rouse(r, p, mob);
							break;
						}
					}
				}
			}
			// the child, by the rubble: leads you down
			LivingEntity child = r.child != null && level.getEntity(r.child) instanceof LivingEntity c && c.isAlive() ? c : null;
			if (child != null && !r.led && (!r.alarmed || beaten)) {
				ServerPlayer near = nearest(level, child, CHILD_SEES);
				if (!r.leading && near != null) {
					r.leading = true;
					free(child);
					ZFighterTales.tell(near, child, Component.translatable("gap.jaymospowers.razed.child.follow"));
				}
				if (r.leading && child instanceof Mob mob) {
					Vec3 to = Vec3.atBottomCenterOf(r.cellarTop);
					if (mob.position().distanceToSqr(to) > 4.0) {
						mob.getNavigation().moveTo(to.x, to.y, to.z, 0.7);
					} else {
						mob.getNavigation().stop();
						r.led = true;
						ServerPlayer p = nearest(level, child, 12.0);
						if (p != null) {
							mob.getLookControl().setLookAt(p);
							ZFighterTales.tell(p, child, Component.translatable("gap.jaymospowers.razed.child.here"));
						}
					}
				}
			}
			// (one who finds them down there hears from their elder)
			if (!r.found && r.elder != null && level.getEntity(r.elder) instanceof LivingEntity elder) {
				ServerPlayer near = nearest(level, elder, 4.0);
				if (near != null) {
					r.found = true;
					ZFighterTales.tell(near, elder, Component.translatable(beaten ? "gap.jaymospowers.razed.elder.after" : "gap.jaymospowers.razed.elder.hidden"));
				}
			}
			if (!beaten || r.out) {
				continue;
			}
			// the soldiers are beaten (or gone): the folk come out
			r.out = true;
			for (UUID id : r.folk) {
				FOLK.remove(id);
				if (level.getEntity(id) instanceof LivingEntity f && f.isAlive()) {
					f.removeTag(FOLK_TAG);
					free(f);
					if (f instanceof Mob mob) {
						mob.getNavigation().moveTo(fire.x, fire.y, fire.z, 0.6);
					}
				}
			}
			if (r.elder != null && level.getEntity(r.elder) instanceof LivingEntity elder) {
				elder.addTag(ZFighterMasters.TAG);
				elder.addTag(ELDER_TAG);
				for (ServerPlayer p : level.players()) {
					if (p.distanceToSqr(elder) <= 48.0 * 48.0) {
						// (they know who saved them)
						ZFighterMasterWays.know(p, elder);
						ZFighterSagaBeats.later(80, () -> ZFighterTales.tell(p, elder, Component.translatable("gap.jaymospowers.razed.elder.out")));
					}
				}
				ListTag next = list(level, HAMLETS).copy();
				CompoundTag h = new CompoundTag();
				h.putLong("centre", r.centre.asLong());
				h.putString("elder", elder.getStringUUID());
				h.putInt("stage", 0);
				h.putLong("day", level.getGameTime() / DAY);
				next.add(h);
				keep(level, HAMLETS, next);
			}
			ZFighterGapRaids.settle(level, r.centre);
			it.remove();
		}
	}

	/** Each new day a hamlet builds again a step: the rubble cleared and the fire lit, then a house, then another and green round them. */
	private static void hamlets(ServerLevel level) {
		ListTag hamlets = list(level, HAMLETS);
		if (hamlets.isEmpty()) {
			return;
		}
		long day = level.getGameTime() / DAY;
		ListTag next = new ListTag();
		boolean changed = false;
		for (net.minecraft.nbt.Tag t : hamlets) {
			if (!(t instanceof CompoundTag h)) {
				continue;
			}
			int stage = h.getIntOr("stage", 0);
			BlockPos c = BlockPos.of(h.getLongOr("centre", 0L));
			if (stage < REBUILD_STAGES && day > h.getLongOr("day", day) && Loaded.made(level, c.getX() - 12, c.getZ() - 12, c.getX() + 12, c.getZ() + 12)
				&& level.isPositionEntityTicking(c)) {
				h = h.copy();
				stage++;
				build(level, c, stage);
				h.putInt("stage", stage);
				h.putLong("day", day);
				changed = true;
			}
			next.add(h);
		}
		if (changed) {
			keep(level, HAMLETS, next);
		}
	}

	private static void build(ServerLevel level, BlockPos c, int stage) {
		if (stage == 1) {
			for (int dx = -8; dx <= 8; dx++) {
				for (int dz = -8; dz <= 8; dz++) {
					int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX() + dx, c.getZ() + dz);
					BlockPos p = new BlockPos(c.getX() + dx, y - 1, c.getZ() + dz);
					BlockState s = level.getBlockState(p);
					if (s.is(Blocks.SOUL_FIRE) || s.is(Blocks.NETHER_BRICKS) || s.is(Blocks.POLISHED_BLACKSTONE_BRICKS)) {
						level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					}
				}
			}
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ());
			for (int down = 0; down < 3; down++) {
				BlockPos p = new BlockPos(c.getX(), y - down, c.getZ());
				if (level.getBlockState(p).is(Blocks.SOUL_CAMPFIRE)) {
					level.setBlock(p, Blocks.CAMPFIRE.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
			return;
		}
		hut(level, c.offset(stage == 2 ? -9 : 5, 0, stage == 2 ? -9 : 5));
		if (stage == 3) {
			RandomSource random = level.getRandom();
			for (int i = 0; i < 10; i++) {
				int x = c.getX() + random.nextInt(17) - 8, z = c.getZ() + random.nextInt(17) - 8;
				BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
				BlockState below = level.getBlockState(top.below());
				if (level.getBlockState(top).isAir() && (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.DIRT))) {
					level.setBlock(top, (random.nextBoolean() ? Blocks.OAK_SAPLING : Blocks.DANDELION).defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
	}

	/** A five by five house of oak, its door to the square's side. */
	private static void hut(ServerLevel level, BlockPos corner) {
		BlockPos base = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, corner);
		for (int x = 0; x < 5; x++) {
			for (int z = 0; z < 5; z++) {
				boolean edge = x == 0 || x == 4 || z == 0 || z == 4;
				boolean post = (x == 0 || x == 4) && (z == 0 || z == 4);
				level.setBlock(base.offset(x, -1, z), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
				for (int y = 0; y < 3; y++) {
					boolean door = z == 4 && x == 2 && y < 2;
					BlockState s = !edge || door ? Blocks.AIR.defaultBlockState() : post ? Blocks.OAK_LOG.defaultBlockState()
						: y == 1 && (x == 2 || z == 2) ? Blocks.GLASS_PANE.defaultBlockState() : Blocks.OAK_PLANKS.defaultBlockState();
					level.setBlock(base.offset(x, y, z), s, Block.UPDATE_ALL);
				}
				level.setBlock(base.offset(x, 3, z), Blocks.OAK_SLAB.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
		level.setBlock(base.offset(1, 0, 1), Blocks.LANTERN.defaultBlockState(), Block.UPDATE_ALL);
	}

	// ---------------------------------------------------------------- R7: the demon camp

	/** The camp is up: its soldiers sit round the fire, two of them watch, and its captives are chained in the tents. */
	static void camp(ServerLevel level, BlockPos centre, BlockPos bell, List<ZFighterRogue> soldiers, @Nullable ZFighterRogue captain, List<BlockPos> tents) {
		Camp c = new Camp(level, centre, bell);
		RandomSource random = level.getRandom();
		int watchers = 0;
		for (ZFighterRogue s : soldiers) {
			s.addTag(UNAWARE_TAG);
			if (watchers < 2) {
				s.addTag(WATCHER_TAG);
				c.watchers.add(s.getUUID());
				watchers++;
			} else {
				c.soldiers.add(s.getUUID());
			}
		}
		if (captain != null) {
			captain.addTag(UNAWARE_TAG);
			c.soldiers.add(captain.getUUID());
		}
		for (BlockPos t : tents) {
			c.round.add(t.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random), 3));
		}
		int captives = CAPTIVES_MIN + random.nextInt(CAPTIVES_MAX - CAPTIVES_MIN + 1);
		for (int i = 0; i < captives && i < tents.size(); i++) {
			BlockPos t = tents.get(i).east();
			LivingEntity captive = folk(level, Vec3.atBottomCenterOf(t), random.nextFloat() * 360.0F, random.nextBoolean(), false, false, t);
			if (captive == null) {
				continue;
			}
			captive.addTag(CAPTIVE_TAG);
			hide(captive);
			BlockPos[] chain = {t.above(2), t.above(3)};
			for (BlockPos p : chain) {
				if (level.getBlockState(p).isAir()) {
					level.setBlock(p, Blocks.IRON_CHAIN.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
			c.chains.put(captive.getUUID(), chain);
		}
		CAMPS.add(c);
	}

	/** The camp rises: the bell rings, every soldier stands and comes, and more of the army marches in. */
	private static void alarm(Camp c, @Nullable ServerPlayer by) {
		if (c.alarmed) {
			return;
		}
		c.alarmed = true;
		ServerLevel level = c.level;
		if (level.getBlockState(c.bell).getBlock() instanceof BellBlock bell) {
			bell.attemptToRing(level, c.bell, null);
		}
		level.playSound(null, c.centre, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 8.0F, 0.8F);
		List<UUID> all = new ArrayList<>(c.soldiers);
		all.addAll(c.watchers);
		for (UUID id : all) {
			if (level.getEntity(id) instanceof Mob mob && mob.isAlive()) {
				rise(mob);
				if (by != null) {
					mob.setTarget(by);
				}
			}
		}
		for (ZFighterRogue more : ZFighterGapRaids.armyComes(level, c.centre, ARMY_COMES)) {
			if (by != null) {
				more.setTarget(by);
			}
		}
	}

	private static void camps(long now) {
		for (Iterator<Camp> it = CAMPS.iterator(); it.hasNext();) {
			Camp c = it.next();
			ServerLevel level = c.level;
			if (!level.isPositionEntityTicking(c.centre)) {
				continue;
			}
			boolean anyone = false;
			Vec3 fire = Vec3.atBottomCenterOf(c.centre);
			for (UUID id : c.soldiers) {
				if (level.getEntity(id) instanceof Mob mob && mob.isAlive()) {
					anyone = true;
					if (!c.alarmed) {
						if (!mob.entityTags().contains(WATCHER_TAG) && mob.distanceToSqr(fire) <= 36.0) {
							sit(mob, fire);
						}
						for (ServerPlayer p : level.players()) {
							if (sees(mob, p, SITTER_SEES, SITTER_SEES * 0.5, false)) {
								alarm(c, p);
								break;
							}
						}
					}
				}
			}
			// the watchers walk their round between the tents, and look about
			for (UUID id : c.watchers) {
				if (!(level.getEntity(id) instanceof Mob mob) || !mob.isAlive()) {
					continue;
				}
				anyone = true;
				if (c.alarmed || c.round.isEmpty()) {
					continue;
				}
				int at = c.step.getOrDefault(id, c.watchers.indexOf(id) * 2 % c.round.size());
				BlockPos to = c.round.get(at % c.round.size());
				if (mob.blockPosition().distSqr(to) <= 4.0) {
					c.step.put(id, (at + 1) % c.round.size());
				} else if (mob.getNavigation().isDone()) {
					mob.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.5);
				}
				for (ServerPlayer p : level.players()) {
					if (sees(mob, p, SEES, SEES_CROUCHED, true)) {
						ZFighterKingdoms.say(mob, Component.translatable("gap.jaymospowers.camp.spotted"), 0xD04040, 24.0);
						alarm(c, p);
						break;
					}
				}
			}
			// (the captives' chains: one dead or gone is off the list)
			c.chains.keySet().removeIf(id -> !(level.getEntity(id) instanceof LivingEntity l) || !l.isAlive());
			if (!anyone && c.chains.isEmpty()) {
				it.remove();
			}
		}
	}

	/** {@code player} holds use on a captive: the chain comes loose after {@link #FREE_TICKS} of it. */
	private static void work(ServerPlayer player, Entity captive) {
		long now = player.level().getGameTime();
		Working w = WORKING.get(player.getUUID());
		int ticks = w != null && w.captive().equals(captive.getUUID()) && now - w.last() <= USE_GAP ? w.ticks() + (int)(now - w.last()) : 1;
		WORKING.put(player.getUUID(), new Working(captive.getUUID(), ticks, now));
		ServerLevel level = player.level();
		if (now - (w == null ? 0L : w.last()) >= 8) {
			level.playSound(null, captive.getX(), captive.getY() + 1.5, captive.getZ(), SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, 0.6F, 0.9F + level.getRandom().nextFloat() * 0.2F);
		}
		int filled = Math.min(5, ticks * 5 / FREE_TICKS);
		player.sendOverlayMessage(Component.translatable("gap.jaymospowers.camp.working", "▮".repeat(filled) + "▯".repeat(5 - filled)).withStyle(ChatFormatting.GRAY));
		if (ticks < FREE_TICKS) {
			return;
		}
		WORKING.remove(player.getUUID());
		for (Camp c : CAMPS) {
			BlockPos[] chain = c.chains.remove(captive.getUUID());
			if (chain != null) {
				for (BlockPos p : chain) {
					if (level.getBlockState(p).is(Blocks.IRON_CHAIN)) {
						level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					}
				}
			}
		}
		level.playSound(null, captive.getX(), captive.getY() + 1.0, captive.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.NEUTRAL, 1.0F, 1.0F);
		captive.removeTag(CAPTIVE_TAG);
		if (captive instanceof LivingEntity l) {
			free(l);
			ZFighterTales.tell(player, l, Component.translatable("gap.jaymospowers.camp.freed." + level.getRandom().nextInt(3)));
		}
		Karma.add(player, 1.0F);
		Optional<BlockPos> portal = level.getPoiManager().findClosest(h -> h.is(PoiTypes.NETHER_PORTAL), captive.blockPosition(), PORTAL_LOOK, PoiManager.Occupancy.ANY);
		FREED.add(new Freed(level, captive.getUUID(), now, portal.orElse(null)));
	}

	/** The freed walk to the portal (or away from the camp, with none near) and go through, to settle in the nearest town. */
	private static void freed(long now) {
		for (Iterator<Freed> it = FREED.iterator(); it.hasNext();) {
			Freed f = it.next();
			Entity e = f.level.getEntity(f.who);
			if (e == null) {
				if (f.level.getServer().overworld().getEntity(f.who) == null && now - f.at > FREED_WALK * 2L) {
					it.remove();
				}
				continue;
			}
			if (!e.isAlive() || !(e instanceof Mob mob)) {
				it.remove();
				continue;
			}
			boolean there = f.portal != null && e.position().distanceToSqr(Vec3.atBottomCenterOf(f.portal)) <= PORTAL_REACH * PORTAL_REACH;
			if (!there && now - f.at < (f.portal != null ? FREED_WALK : 600)) {
				if (mob.getNavigation().isDone() || now % 100 == 0) {
					if (f.portal != null) {
						mob.getNavigation().moveTo(f.portal.getX() + 0.5, f.portal.getY(), f.portal.getZ() + 0.5, 0.7);
					} else {
						Vec3 away = e.position().add(e.getLookAngle().multiply(1.0, 0.0, 1.0).scale(12.0));
						mob.getNavigation().moveTo(away.x, away.y, away.z, 0.7);
					}
				}
				continue;
			}
			// (through, and on to the nearest town)
			ServerLevel home = f.level.getServer().overworld();
			BlockPos seat = null;
			double best = Double.MAX_VALUE;
			for (ZFighterKingdoms.Settlement s : ZFighterKingdoms.settlements(f.level.getServer())) {
				double d = s.seat().distSqr(e.blockPosition());
				if (!"BARBARIAN".equals(s.type()) && d < best) {
					best = d;
					seat = s.seat();
				}
			}
			f.level.sendParticles(ParticleTypes.PORTAL, e.getX(), e.getY() + 1.0, e.getZ(), 20, 0.3, 0.8, 0.3, 0.2);
			FOLK.remove(f.who);
			e.removeTag(FOLK_TAG);
			if (seat == null) {
				e.discard();
			} else {
				RandomSource random = home.getRandom();
				Vec3 to = surface(home, seat.getX() + random.nextInt(17) - 8, seat.getZ() + random.nextInt(17) - 8);
				home.getChunk(Mth.floor(to.x) >> 4, Mth.floor(to.z) >> 4);
				e.teleport(new TeleportTransition(home, to, Vec3.ZERO, e.getYRot(), 0.0F, TeleportTransition.DO_NOTHING));
			}
			it.remove();
		}
		WORKING.values().removeIf(w -> now - w.last() > USE_GAP * 4L);
	}

	// ---------------------------------------------------------------- R7: the machine base's terminal

	/** The machine base's middle block is a terminal you can read. */
	static void terminal(ServerLevel level, BlockPos pos) {
		ListTag next = list(level, TERMINALS).copy();
		next.add(LongTag.valueOf(pos.asLong()));
		keep(level, TERMINALS, next);
	}

	/** A few lines of its log, one after another: what the machines think they are doing. */
	private static void read(ServerPlayer player, BlockPos pos) {
		RandomSource random = player.getRandom();
		List<Integer> pool = new ArrayList<>();
		for (int i = 0; i < LOG_POOL; i++) {
			pool.add(i);
		}
		java.util.Collections.shuffle(pool, new java.util.Random(random.nextLong()));
		ServerLevel level = player.level();
		for (int i = 0; i < LOG_LINES; i++) {
			int line = pool.get(i);
			ZFighterSagaBeats.later(1 + i * LOG_GAP, () -> {
				if (player.isAlive() && player.level() == level && player.distanceToSqr(Vec3.atCenterOf(pos)) <= 64.0) {
					player.sendOverlayMessage(Component.translatable("gap.jaymospowers.terminal." + line).withStyle(ChatFormatting.GREEN));
					level.playSound(null, pos, SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.BLOCKS, 0.4F, 1.6F);
				}
			});
		}
	}

	// ---------------------------------------------------------------- the tick

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 10 != 0) {
			return;
		}
		if (!CRASHES.isEmpty()) {
			crashes(now);
		}
		if (!RAZED.isEmpty()) {
			razedTick(now);
		}
		if (!CAMPS.isEmpty()) {
			camps(now);
		}
		if (!FREED.isEmpty() || !WORKING.isEmpty()) {
			freed(now);
		}
		if (now % 200 == 0) {
			hamlets(server.overworld());
		}
	}

	/** Whether {@code e} is a rebuilt hamlet's elder (a Verdant elder: lessons, and the waking rite). */
	static boolean elder(LivingEntity e) {
		return e.entityTags().contains(ELDER_TAG);
	}
}
