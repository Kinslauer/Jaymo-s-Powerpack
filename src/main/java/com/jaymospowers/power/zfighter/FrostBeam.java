package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.Breaks;
import com.jaymospowers.core.wounds.Wounds;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * (0.15.70) A Frost-born's beam: a hair-thin white beam, drawn like a ki
 * wave's Frost Needle ({@code ZFighterBeams}, style {@link ZFighterKi#NEEDLE}). It hits for only {@link #DAMAGE}, but it
 * goes exactly where the crosshair is (a Z Fighter's starts weaker and grows with mastery, but fires faster), and a hit breaks the limb it lands on {@link #WOUND_CHANCE}
 * times {@link #CRIPPLE_SHARE} of the time.
 * Andy (2026-12-01): held on one limb for a second the beam takes it off, frosted shut ({@link Dismember#laserFocus}; a
 * vampire's laser sears it), the head only when downed; a hit by itself only hurts, chills and may break a limb.
 * <p>
 * (0.16.12) Andy: "https://modrinth.com/mod/laser-eyes this has a good idea of what i want from the beam". Still one
 * hair-thin white beam from the right hand (style 3 in {@code ZFighterBeams}), but now it stays out a while, sweeping where the crosshair goes. While
 * it touches something it hurts it once per {@link #COOLDOWN} ({@link #Z_COOLDOWN}), each with the wound roll. Water it
 * crosses freezes to frosted ice for a moment (it melts away by itself), and fire it touches goes out. No blocks broken.
 * <p>
 * Andy (2026-11-29): "frostborn's starter beam should instead be the heritage unlock, and even when unlocked it should work
 * into combos, not it's own left click ability anymore". So Blood Awakening unlocks it ({@code TreeLocks#bloodMove}) and it
 * only goes off as a blow of Combo Clash's string ({@code compat.BloodClash}): a short burst as the blow lands, a longer one
 * for a held blow. The left hold is the ice prison alone.
 * <p>
 * (0.21.30) Andy: vampires "should also get an eye laser that blasts for a second but otherwise functions exactly like
 * frostborn". Kingdoms' skill bar puts {@link #GAZE_TAG} on a vampire; the same beam then comes out of both eyes, blood red,
 * for {@link #GAZE_TICKS}: the same reach, damage, pace of hits and wound roll. Being no frost, it freezes no water.
 * <p>
 * Andy (2026-11-25), on the heat vision of the Hand of God mod (ideas only; it is All Rights Reserved): "the heat vision
 * beam works for frostborn's beams intended effect". So it is drawn the way that beam is: a white-hot core in a glow and
 * a haze ({@code ZFighterBeams}), and where it rests on a block it leaves a frost burn ({@link MagicFx#scorch}, white
 * cooling to rime, {@link #MARK_TICKS}) with ice thrown off the surface; a vampire's leaves a burn that cools to char,
 * with embers. Still no blocks broken.
 */
public final class FrostBeam {
	/** Damage (1.5 hearts), reach (blocks), the wait between beams (ticks), and the beam's width and life on screen. */
	public static final float DAMAGE = 3.0F;
	public static final double RANGE = 48.0;
	public static final int COOLDOWN = 60;
	/**
	 * (Andy) A Z Fighter's beam: half a heart, plus {@code Z_PER_MASTERY} for each ability his mastery has unlocked
	 * ({@link com.jaymospowers.core.Mastery#unlocked}, 0-4: 1.5 hearts at full), and every {@code Z_COOLDOWN} ticks (1.5 s).
	 */
	public static final float Z_DAMAGE = 1.0F, Z_PER_MASTERY = 0.5F;
	public static final int Z_COOLDOWN = 30;
	public static final float RADIUS = 0.02F;
	public static final int SHOWN_TICKS = 2;
	public static final int COLOR = 0xFFFFFF;
	/** How the beam is drawn (ZFighterBeams: hair-thin, full width at once, a small glint at each end). */
	public static final int HELD_STYLE = 3;
	/** (Andy: "keep it as one beam from the hand") Where it leaves the right hand: out along the look, to the right, and below the eyes (blocks). */
	public static final double HAND_OUT = 0.55, HAND_SIDE = 0.32, HAND_DOWN = 0.38;
	/** The hum while it's held (every this many ticks), and how long water it crosses stays frozen (ticks, then it melts). */
	public static final int HUM_EVERY = 12, FROST_TICKS = 60;
	/** The Magic screen's gift: how far round where they look it reaches (blocks). */
	static final int TOUCH_RADIUS = 2;
	/** A hit's chance to take or cripple the part it lands on, and a limb's share of those that cripple (not sever). */
	public static final float WOUND_CHANCE = 0.4F, CRIPPLE_SHARE = 0.5F;
	/** Held on a Frost-born while their frost beam runs, so Kingdoms knows Frostbind is active (e.g. eased Fire Frail). */
	public static final String BEAMING_TAG = "jaymospowers_frost_beaming";
	/** Blood Awakening (Frostborn): held frost grows outward from the beam tip up to this radius as the hold continues. */
	static final double AWAKENED_RADIUS_MIN = 1.0, AWAKENED_RADIUS_MAX = 4.0;
	static final int AWAKENED_RADIUS_GROW_TICKS = 60, AWAKENED_CHILL_EVERY = 10, AWAKENED_SLOW_TICKS = 40;
	static final float AWAKENED_AURA_DAMAGE = 1.0F;
	/** (0.21.30) Kingdoms puts this on a vampire who casts the eye laser from the skill bar; taken off here. */
	public static final String GAZE_TAG = "jaymospowers_blood_gaze";
	/** (0.21.30) How long the eye laser blasts (ticks), its colour, and where the eyes are (out along the look, to each side, blocks). */
	public static final int GAZE_TICKS = 20, GAZE_COLOR = 0xD0101C;
	public static final double EYE_OUT = 0.3, EYE_SIDE = 0.11;
	/**
	 * The mark it leaves where it rests on a block: one every {@code MARK_EVERY} ticks (sooner if it has moved
	 * {@code MARK_MOVE} blocks), {@code MARK_RADIUS} across, lying there {@code MARK_TICKS}; the frost's colours (white
	 * cooling to rime) and the vampire's (glow cooling to char); the ice or embers thrown off the surface each tick.
	 */
	static final int MARK_EVERY = 4, MARK_TICKS = 120;
	static final double MARK_MOVE = 0.35;
	static final float MARK_RADIUS = 0.3F;
	static final int FROST_GLOW = 0xE8FBFF, FROST_RIME = 0xB8DCF0, BURN_GLOW = 0xFF7A2A, BURN_CHAR = 0x1C1412;
	static final int SPRAY = 2;

	/**
	 * On a Frost-born while their beam is out, for every client: the arm the beam leaves points along it (Andy,
	 * 2026-11-12: "use the proper modeling to get that done"; {@code RaceHoldClient}, {@code FirstPersonArms}).
	 */
	public static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<Boolean> BEAMING = net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(
		com.jaymospowers.JaymosPowers.id("frost_beaming"), builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL,
			net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));

	private static final boolean KINGDOMS = FabricLoader.getInstance().isModLoaded("jaymoskingdoms");
	/** When each player last hurt something with it (game time). Not saved: a restart only clears a few seconds. */
	private static final Map<UUID, Long> LAST = new HashMap<>();
	/** Who has the beam out, and until when (game time). */
	private static final Map<UUID, Long> ON = new HashMap<>();
	/** Whose beam out now is a held blow's. */
	private static final java.util.Set<UUID> HELD = new java.util.HashSet<>();
	/** When each Frost-born started their current held beam (game time), for awakened growing frost radius. */
	private static final Map<UUID, Long> HELD_SINCE = new HashMap<>();
	/** (0.21.30) Whose eye laser is out, and until when (game time). */
	private static final Map<UUID, Long> GAZING = new HashMap<>();
	/** Where and when each beam last left its mark. */
	private static final Map<UUID, Vec3> MARKED_AT = new HashMap<>();
	private static final Map<UUID, Long> MARKED_WHEN = new HashMap<>();

	private static final net.minecraft.core.particles.ParticleOptions GAZE_DUST = MagicFx.wisp(GAZE_COLOR, 1.0F);

	private FrostBeam() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(FrostBeam::tick);
	}

	/** A Frost-born's hold: Kingdoms' ice prison, once a day (without Kingdoms there is none). */
	static void hold(ServerPlayer player) {
		if (KINGDOMS) {
			player.addTag(RaceMoves.FROST_TAG);
		}
	}

	/** Whether {@code player}'s blow can be the beam: a Frost-born who has unlocked it, with a bare, working main hand. */
	public static boolean ready(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && ZFighterLineage.of(player) == ZFighterLineage.FROST
			&& player.getMainHandItem().isEmpty() && com.jaymospowers.core.TreeLocks.bloodMove(player)
			&& com.jaymospowers.core.wounds.LimbUse.usable(player, com.jaymospowers.core.wounds.LimbUse.MAIN_ARM);
	}

	/** Whether the beam can bite again: its wait since the last bite is over. */
	public static boolean canBite(ServerPlayer player) {
		boolean fighter = com.jaymospowers.core.Powers.has(player, ZFighterPower.INSTANCE);
		Long last = LAST.get(player.getUUID());
		long now = player.level().getGameTime();
		// (Blood Awakening) awakened, a Frost-born's beam bites in half the time (a Z Fighter's has its own pace)
		return last == null || now < last || now - last >= (fighter ? Z_COOLDOWN : com.jaymospowers.core.TreeLocks.wait(player, COOLDOWN));
	}

	/**
	 * The beam goes out as one blow of {@code player}'s string ({@code BloodClash}), for {@code ticks}; {@code held}, a held
	 * blow's. Andy (2026-11-30): "only show the beam when it is real": never while it can't bite.
	 */
	public static void blow(ServerPlayer player, int ticks, boolean held) {
		if (ready(player) && canBite(player)) {
			if (held) {
				HELD.add(player.getUUID());
			} else {
				HELD.remove(player.getUUID());
			}
			fire(player, ticks);
		}
	}

	/**
	 * The Frost-born's gift on Kingdoms' Magic screen (Andy, 2026-11-30: "their utilities should be added to the magic
	 * screen. they get the utility before unlocking the awakening"), by reflection: still water where they look freezes for
	 * a moment, {@link #TOUCH_RADIUS} blocks round, and fires there go out. No beam, no harm. True if it did anything.
	 */
	public static boolean touch(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || !player.mayBuild()
			|| !com.jaymospowers.core.wounds.LimbUse.usable(player, com.jaymospowers.core.wounds.LimbUse.MAIN_ARM)) {
			return false;
		}
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getViewVector(1.0F).scale(RANGE));
		BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, player));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		boolean done = false;
		BlockPos middle = hit.getBlockPos();
		for (BlockPos at : BlockPos.betweenClosed(middle.offset(-TOUCH_RADIUS, -1, -TOUCH_RADIUS), middle.offset(TOUCH_RADIUS, 1, TOUCH_RADIUS))) {
			if (!com.jaymospowers.core.Loaded.made(level, at) || !level.mayInteract(player, at)) {
				continue;
			}
			if (level.getBlockState(at).is(net.minecraft.tags.BlockTags.FIRE)) {
				level.removeBlock(at, false);
				level.playSound(null, at, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6F, 1.6F);
				done = true;
			} else if (level.getBlockState(at).is(Blocks.WATER) && level.getFluidState(at).isSource() && level.getBlockState(at.above()).isAir()) {
				level.setBlockAndUpdate(at, Blocks.FROSTED_ICE.defaultBlockState());
				level.scheduleTick(at.immutable(), Blocks.FROSTED_ICE, FROST_TICKS);
				done = true;
			}
		}
		if (done) {
			Vec3 at = hit.getLocation();
			level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y + 0.2, at.z, 16, 0.8, 0.2, 0.8, 0.02);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 0.5F, 1.5F);
		}
		return done;
	}

	/** A villager's or folk's beam under way ({@link #npcBeam}): at whom, a vampire's gaze or not, until when, and its last bite. */
	private static final class NpcBeam {
		final LivingEntity caster, foe;
		final boolean gaze;
		final long until, since;
		long bit = Long.MIN_VALUE;

		NpcBeam(LivingEntity caster, LivingEntity foe, boolean gaze, long since, long until) {
			this.caster = caster;
			this.foe = foe;
			this.gaze = gaze;
			this.since = since;
			this.until = until;
		}
	}

	private static final Map<UUID, NpcBeam> NPC_BEAMS = new HashMap<>();

	/**
	 * A villager or folk's beam at {@code foe} (Jaymo's Kingdoms asks): a Frostborn's from the right hand, awakened by long
	 * life (Andy, 2026-12-01: "sufficiently advanced npcs ... should gain awakening unlocks"), or a vampire's red {@code gaze}
	 * from both eyes ("well they should"). The player's beam, its look, reach, harm, pace and wound roll, held on the foe
	 * for {@code ticks}; an awakened Frostborn's frost spreads round its tip as a player's held one's does. False for a
	 * player, or while one is out.
	 */
	public static boolean npcBeam(LivingEntity caster, LivingEntity foe, boolean gaze, int ticks, boolean awakened) {
		if (caster instanceof Player || !(caster.level() instanceof ServerLevel level) || !caster.isAlive() || NPC_BEAMS.containsKey(caster.getUUID())) {
			return false;
		}
		long now = level.getGameTime();
		NpcBeam b = new NpcBeam(caster, foe, gaze, now, now + ticks);
		NPC_BEAMS.put(caster.getUUID(), b);
		HELD_SINCE.put(caster.getUUID(), now);
		if (awakened && !gaze) {
			HELD.add(caster.getUUID());
		}
		level.playSound(null, caster.getX(), caster.getEyeY(), caster.getZ(), gaze ? SoundEvents.FIRECHARGE_USE : SoundEvents.AMETHYST_BLOCK_CHIME,
			SoundSource.HOSTILE, 1.0F, gaze ? 1.6F : 1.8F);
		return true;
	}

	/** Whether {@code caster}'s beam is out now. */
	public static boolean npcBeaming(LivingEntity caster) {
		return NPC_BEAMS.containsKey(caster.getUUID());
	}

	/** One tick of each villager's beam: turned on its foe, drawn to it or to what stands between, a bite each {@link #COOLDOWN}. */
	private static void npcTick() {
		for (Iterator<NpcBeam> it = NPC_BEAMS.values().iterator(); it.hasNext(); ) {
			NpcBeam b = it.next();
			LivingEntity caster = b.caster;
			if (caster.isRemoved() || !caster.isAlive() || !(caster.level() instanceof ServerLevel level) || level.getGameTime() > b.until
				|| !b.foe.isAlive() || b.foe.level() != level || caster.distanceToSqr(b.foe) > RANGE * RANGE) {
				it.remove();
				HELD_SINCE.remove(caster.getUUID());
				HELD.remove(caster.getUUID());
				continue;
			}
			long now = level.getGameTime();
			Vec3 eye = caster.getEyePosition();
			Vec3 aim = b.foe.getBoundingBox().getCenter();
			Vec3 look = aim.subtract(eye).normalize();
			if (caster instanceof net.minecraft.world.entity.Mob mob) {
				mob.getLookControl().setLookAt(b.foe, 360.0F, 360.0F);
			}
			HitResult wall = level.clip(new ClipContext(eye, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
			boolean blocked = wall.getType() != HitResult.Type.MISS;
			Vec3 end = blocked ? wall.getLocation() : aim;
			Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
			right = right.lengthSqr() < 1.0E-6 ? Vec3.directionFromRotation(0.0F, caster.getYRot() + 90.0F) : right.normalize();
			if (b.gaze) {
				Vec3 eyes = eye.add(look.scale(EYE_OUT));
				show(level, eyes.add(right.scale(EYE_SIDE)), end, GAZE_COLOR);
				show(level, eyes.add(right.scale(-EYE_SIDE)), end, GAZE_COLOR);
			} else {
				show(level, eye.add(look.scale(HAND_OUT)).add(right.scale(HAND_SIDE)).add(0.0, -HAND_DOWN, 0.0), end, COLOR);
			}
			if (now % 2L == 0L) {
				level.sendParticles(b.gaze ? GAZE_DUST : ParticleTypes.SNOWFLAKE, end.x, end.y, end.z, 3, 0.08, 0.08, 0.08, 0.02);
			}
			if (now % HUM_EVERY == 0L) {
				level.playSound(null, caster.getX(), caster.getEyeY(), caster.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 0.5F, b.gaze ? 0.9F : 1.9F);
			}
			if (!b.gaze && HELD.contains(caster.getUUID()) && now % AWAKENED_CHILL_EVERY == 0L) {
				spread(caster, level, end, now);
			}
			if (blocked) {
				if (wall instanceof BlockHitResult block) {
					mark(caster, level, end, block, b.gaze, now);
				}
				continue;
			}
			if (now - b.bit < COOLDOWN) {
				continue;
			}
			b.bit = now;
			level.playSound(null, end.x, end.y, end.z, b.gaze ? SoundEvents.PLAYER_HURT_ON_FIRE : SoundEvents.PLAYER_HURT_FREEZE, SoundSource.HOSTILE, 0.8F, 1.4F);
			level.sendParticles(b.gaze ? GAZE_DUST : ParticleTypes.SNOWFLAKE, end.x, end.y, end.z, 12, 0.15, 0.15, 0.15, 0.05);
			strike(caster, b.foe, DAMAGE);
		}
	}

	/** The beam's blow was cut short (a dash): it goes out. */
	public static void end(ServerPlayer player) {
		if (ON.containsKey(player.getUUID())) {
			ON.put(player.getUUID(), Long.MIN_VALUE);
		}
	}

	private static void tick(MinecraftServer server) {
		npcTick();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!ON.containsKey(player.getUUID()) && player.entityTags().contains(BEAMING_TAG)) {
				player.removeTag(BEAMING_TAG);
			}
			if (player.entityTags().contains(GAZE_TAG)) {
				player.removeTag(GAZE_TAG);
				if (player.isAlive() && !player.isSpectator()) {
					GAZING.put(player.getUUID(), player.level().getGameTime() + GAZE_TICKS);
					player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.9F, 1.6F);
				}
			}
		}
		for (Iterator<Map.Entry<UUID, Long>> it = GAZING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> on = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(on.getKey());
			if (player == null || !player.isAlive() || player.isSpectator() || player.level().getGameTime() > on.getValue()) {
				it.remove();
				continue;
			}
			beam(player, true);
		}
		for (Iterator<Map.Entry<UUID, Long>> it = ON.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> on = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(on.getKey());
			if (player == null || !player.isAlive() || player.isSpectator() || !ready(player)
				|| player.level().getGameTime() > on.getValue()) {
				it.remove();
				HELD_SINCE.remove(on.getKey());
				HELD.remove(on.getKey());
				if (player != null) {
					if (player.hasAttached(BEAMING)) {
						player.removeAttached(BEAMING);
					}
					player.removeTag(BEAMING_TAG);
				}
				continue;
			}
			if (!player.hasAttached(BEAMING)) {
				player.setAttached(BEAMING, Boolean.TRUE);
			}
			if (!player.entityTags().contains(BEAMING_TAG)) {
				player.addTag(BEAMING_TAG);
			}
			beam(player, false);
		}
	}

	/** The beam comes out, for {@code ticks}. */
	private static void fire(ServerPlayer player, int ticks) {
		ServerLevel level = player.level();
		boolean fresh = ON.put(player.getUUID(), level.getGameTime() + ticks) == null;
		if (fresh) {
			HELD_SINCE.put(player.getUUID(), level.getGameTime());
			player.addTag(BEAMING_TAG);
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 1.8F);
			beam(player, false);
		}
	}

	/** One tick of the beam: drawn from the hand to where the look meets something; a hit when the last one's long enough ago. */
	private static void beam(ServerPlayer player, boolean gaze) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		HitResult wall = level.clip(new ClipContext(eye, eye.add(look.scale(RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double reach = wall.getType() == HitResult.Type.MISS ? RANGE : wall.getLocation().distanceTo(eye);
		Vec3 end = eye.add(look.scale(reach));
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0),
			e -> e != player && !e.isSpectator() && e instanceof LivingEntity living && living.isAlive() && e.isPickable(), reach * reach);
		LivingEntity target = hit == null ? null : (LivingEntity)hit.getEntity();
		if (hit != null) {
			end = hit.getLocation();
		}
		// from the right hand, held out toward where it's aimed
		Vec3 right = look.cross(new Vec3(0.0, 1.0, 0.0));
		right = right.lengthSqr() < 1.0E-6 ? Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F) : right.normalize();
		if (gaze) {
			// (0.21.30) a vampire's: out of both eyes
			Vec3 eyes = eye.add(look.scale(EYE_OUT));
			show(level, eyes.add(right.scale(EYE_SIDE)), end, GAZE_COLOR);
			show(level, eyes.add(right.scale(-EYE_SIDE)), end, GAZE_COLOR);
		} else {
			show(level, eye.add(look.scale(HAND_OUT)).add(right.scale(HAND_SIDE)).add(0.0, -HAND_DOWN, 0.0), end, COLOR);
		}
		if (now % 2L == 0L) {
			level.sendParticles(gaze ? GAZE_DUST : ParticleTypes.SNOWFLAKE, end.x, end.y, end.z, 3, 0.08, 0.08, 0.08, 0.02);
		}
		if (now % HUM_EVERY == 0L) {
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.5F, gaze ? 0.9F : 1.9F);
		}
		if (!gaze && now % AWAKENED_CHILL_EVERY == 0L && com.jaymospowers.core.TreeLocks.awakened(player)) {
			spread(player, level, end, now);
		}
		if (target == null) {
			if (wall instanceof BlockHitResult block && wall.getType() == HitResult.Type.BLOCK) {
				mark(player, level, end, block, gaze, now);
			}
			if (!gaze) {
				frost(player, level, eye, end, wall);
			}
			return;
		}
		// held on one limb for a second, it comes off, frosted shut (a vampire's laser sears it)
		Dismember.laserFocus(player, target, eye, end, RADIUS, !gaze);
		boolean fighter = com.jaymospowers.core.Powers.has(player, ZFighterPower.INSTANCE);
		if (!canBite(player)) {
			return;
		}
		LAST.put(player.getUUID(), now);
		level.playSound(null, end.x, end.y, end.z, gaze ? SoundEvents.PLAYER_HURT_ON_FIRE : SoundEvents.PLAYER_HURT_FREEZE, SoundSource.PLAYERS, 0.8F, 1.4F);
		level.sendParticles(gaze ? GAZE_DUST : ParticleTypes.SNOWFLAKE, end.x, end.y, end.z, 12, 0.15, 0.15, 0.15, 0.05);
		if (!gaze) {
			// it's a blow of a string: the blow before it doesn't shield them from it (as Combo Clash's own blows do)
			target.setInvulnerableTime(0);
			target.damageCooldownTime = 0;
		}
		strike(player, target, fighter ? Z_DAMAGE + Z_PER_MASTERY * com.jaymospowers.core.Mastery.unlocked(player) : DAMAGE);
		if (!gaze && !(HELD.contains(player.getUUID()) && com.jaymospowers.core.TreeLocks.awakened(player))) {
			// spent: it can't bite again in time, so only this shot's flash is left (an awakened held one's frost still spreads and hurts)
			ON.computeIfPresent(player.getUUID(), (id, until) -> Math.min(until, now + SHOWN_TICKS));
		}
	}

	/** Where it rests on a block: ice (or embers) thrown off the face, and now and then a mark left on it. */
	private static void mark(LivingEntity player, ServerLevel level, Vec3 end, BlockHitResult block, boolean gaze, long now) {
		Vec3 n = Vec3.atLowerCornerOf(block.getDirection().getUnitVec3i());
		level.sendParticles(gaze ? MagicFx.EMBER : MagicFx.mote(FROST_GLOW, 0.8F), end.x + n.x * 0.05, end.y + n.y * 0.05, end.z + n.z * 0.05, SPRAY,
			0.05 + n.x * 0.1, 0.05 + n.y * 0.1, 0.05 + n.z * 0.1, 0.04);
		UUID id = player.getUUID();
		Vec3 last = MARKED_AT.get(id);
		Long when = MARKED_WHEN.get(id);
		if (last != null && when != null && now - when < MARK_EVERY && now >= when && last.distanceToSqr(end) < MARK_MOVE * MARK_MOVE) {
			return;
		}
		MARKED_AT.put(id, end);
		MARKED_WHEN.put(id, now);
		MagicFx.scorch(level, end, n, MARK_RADIUS, gaze ? BURN_GLOW : FROST_GLOW, gaze ? BURN_CHAR : FROST_RIME, MARK_TICKS);
	}

	/** Blood Awakening (Frostborn): while the beam is held, frost spreads outward in a growing radius round its tip. */
	private static void spread(LivingEntity player, ServerLevel level, Vec3 end, long now) {
		long held = Math.max(0L, now - HELD_SINCE.getOrDefault(player.getUUID(), now));
		double frac = Math.min(1.0, held / (double) AWAKENED_RADIUS_GROW_TICKS);
		double radius = AWAKENED_RADIUS_MIN + (AWAKENED_RADIUS_MAX - AWAKENED_RADIUS_MIN) * frac;
		MagicFx.ring(level, end, (float) radius, FROST_GLOW);
		level.sendParticles(ParticleTypes.SNOWFLAKE, end.x, end.y + 0.2, end.z, 8 + (int) (radius * 4.0), radius * 0.5, 0.35, radius * 0.5, 0.02);
		net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(end, end).inflate(radius);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
			e -> e != player && e.isAlive() && !e.isSpectator() && e instanceof net.minecraft.world.entity.monster.Enemy
				&& e.distanceToSqr(end) <= radius * radius)) {
			e.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOWNESS, AWAKENED_SLOW_TICKS, 1), player);
			e.setTicksFrozen(Math.max(e.getTicksFrozen(), e.getTicksRequiredToFreeze()));
			e.hurtServer(level, player instanceof ServerPlayer sp ? ZFighterKi.source(sp) : level.damageSources().indirectMagic(player, player), AWAKENED_AURA_DAMAGE);
		}
		int r = (int) Math.floor(radius);
		BlockPos origin = BlockPos.containing(end);
		for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -1, -r), origin.offset(r, 1, r))) {
			if (pos.distToCenterSqr(end) <= radius * radius && com.jaymospowers.core.Loaded.made(level, pos)
				&& level.getFluidState(pos).is(Fluids.WATER)
				&& level.getFluidState(pos).isSource() && level.getBlockState(pos).is(Blocks.WATER)) {
				level.setBlockAndUpdate(pos, Blocks.FROSTED_ICE.defaultBlockState());
				level.scheduleTick(pos, Blocks.FROSTED_ICE, FROST_TICKS);
			}
		}
	}

	/** Still water the beam crosses freezes for a moment (frosted ice, which melts away), and fire where it lands goes out. */
	private static void frost(ServerPlayer player, ServerLevel level, Vec3 eye, Vec3 end, HitResult wall) {
		BlockHitResult water = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.SOURCE_ONLY, player));
		if (water.getType() == HitResult.Type.BLOCK) {
			BlockPos pos = water.getBlockPos();
			if (level.getFluidState(pos).is(Fluids.WATER) && level.getFluidState(pos).isSource() && level.getBlockState(pos).is(Blocks.WATER)) {
				level.setBlockAndUpdate(pos, Blocks.FROSTED_ICE.defaultBlockState());
				level.scheduleTick(pos, Blocks.FROSTED_ICE, FROST_TICKS);
			}
		}
		if (wall instanceof BlockHitResult block && wall.getType() == HitResult.Type.BLOCK) {
			BlockPos fire = block.getBlockPos().relative(block.getDirection());
			if (level.getBlockState(fire).is(net.minecraft.tags.BlockTags.FIRE)) {
				level.removeBlock(fire, false);
				level.playSound(null, fire, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6F, 1.6F);
			}
		}
	}

	/**
	 * The beam lands on the part the crosshair crosses: {@code damage} there, then the roll to cripple it. Andy (2026-12-01):
	 * "they have to focus on the limb for a second to get the dismember, otherwise it deals damage and chills like before". It
	 * takes a part off only by being held on it ({@link Dismember#laserFocus}, in {@link #beam}), never by this roll: a hit only
	 * breaks a limb ({@link #WOUND_CHANCE} times {@link #CRIPPLE_SHARE}, the share that always crippled), and a head not at all.
	 */
	private static void strike(LivingEntity player, LivingEntity target, float damage) {
		ServerLevel level = (ServerLevel) player.level();
		int part = Dismember.aimedPart(player, target);
		net.minecraft.world.damagesource.DamageSource source = player instanceof ServerPlayer sp ? ZFighterKi.source(sp)
			: level.damageSources().indirectMagic(player, player);
		// (Wounds lands a power's cut on its part; this one never severs on overkill by itself)
		Dismember.cut(player, target, part, 0.0F, () -> target.hurtServer(level, source, damage));
		if (!target.isAlive() || target instanceof Player p && (p.isCreative() || p.isSpectator()) || part == Dismember.HEAD
			|| target.getRandom().nextFloat() >= WOUND_CHANCE * CRIPPLE_SHARE) {
			return;
		}
		cripple(target, part, player);
	}

	/** Breaks the limb it hit, or for a head (or a body without that limb) a leg, whichever the body has. */
	private static void cripple(LivingEntity target, int part, LivingEntity by) {
		BodyPart aimed = part == Dismember.HEAD ? null : Breaks.part(part);
		BodyPart[] tries = {aimed, target.getRandom().nextBoolean() ? BodyPart.LEFT_LEG : BodyPart.RIGHT_LEG, BodyPart.LEGS, BodyPart.HIND_LEGS};
		for (BodyPart limb : tries) {
			if (limb != null && Wounds.breakPart(target, limb, by)) {
				return;
			}
		}
	}

	/** The beam, drawn for everyone near for a couple of ticks (it's sent again each tick while held): hair-thin, all white. */
	private static void show(ServerLevel level, Vec3 from, Vec3 to, int color) {
		ZFighterNet.BeamFx fx = new ZFighterNet.BeamFx(from.x, from.y, from.z, to.x, to.y, to.z, RADIUS, color, HELD_STYLE, SHOWN_TICKS);
		Vec3 middle = from.lerp(to, 0.5);
		for (ServerPlayer viewer : level.players()) {
			if (viewer.position().distanceToSqr(middle) <= ZFighterKi.BEAM_SEEN * ZFighterKi.BEAM_SEEN) {
				ServerPlayNetworking.send(viewer, fx);
			}
		}
	}
}
