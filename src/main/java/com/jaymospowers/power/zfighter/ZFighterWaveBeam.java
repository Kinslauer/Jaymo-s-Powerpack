package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BeamClash;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Soundscape;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.incursion.Blows;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A fired Ki Wave (every lineage's signature, and the Great Ape's mouth beam) as a travelling beam: let go, its head
 * shoots out from the hands at the signature's speed, drawn from the hands to the head all the way. What the head
 * reaches is hurt, pushed and chilled once; where it stops (its reach, a block unless it pierces, or a clash) it bursts.
 * The fighter holds the firing pose, slowed, while it's out. On its way it's a {@link BeamClash} beam: it locks with
 * Wind's and Smoke's streams and any other fighter's beam, V pushes it, and its charge and the ki behind it are its
 * strength (ki drains while it clashes).
 */
public final class ZFighterWaveBeam {
	/**
	 * Strength in a clash, times the steady push: by charge (none to full), and this share of the fighter's ki power on
	 * top. (0.17.1) Andy: "factor the player's power levels in ... allow transformations mid battle to count": the ki
	 * power is read live, every tick of the clash, so going Super while it grinds pushes harder at once, and all of it
	 * counts now (was 0.3, fixed when the wave left his hands).
	 */
	static final float CLASH_CHARGE_EMPTY = 0.6F, CLASH_CHARGE_FULL = 1.2F, CLASH_KI_POWER = 1.0F;
	/** And by the ki left behind it (empty to full); narrower than before (0.7-1.2) so a form's ki cost doesn't undo its power. */
	static final float CLASH_KI_EMPTY = 0.85F, CLASH_KI_FULL = 1.1F;
	/** Ki a tick while the beam clashes (not in creative or Rage). */
	static final float CLASH_KI_DRAIN = 0.3F;
	/** The Great Ape's beam has no ki behind it: the moon's strength. */
	static final float APE_CLASH_STRENGTH = 1.3F;
	/** How far apart two clashing beams may be pulled before they part (blocks; BeamClash adds its slack). */
	static final double CLASH_RANGE = 56.0;
	/** A beam stuck this long past its flight (and a full clash) ends anyway. */
	static final int LIFE_SLACK = 40;
	/** The head hums every this many ticks. */
	static final int HUM_EVERY = 6;
	/** The Spiral Lance's coil and the wave's crackle are drawn every this many ticks, this finely (blocks). */
	static final int SPARK_EVERY = 2;
	static final double COIL_STEP = 0.45, CRACKLE_STEP = 0.6;
	/** A beam stopped by a clash bursts with this share of its blast (the clash itself does the hurting). */
	static final float CLASH_BURST = 0.6F;

	// ---- staged beam firing (gather -> hold -> fire -> sustain -> end) ----
	public static final int STAGE_NONE = 0;
	public static final int STAGE_GATHER = 1;
	public static final int STAGE_HOLD = 2;
	public static final int STAGE_FIRE = 3;
	public static final int STAGE_SUSTAIN = 4;
	public static final int STAGE_END = 5;
	/** Sustain: base hold ticks once the beam reaches its tip, max ticks while V is held, damage tick interval, extra ki per tick. */
	static final int SUSTAIN_BASE_TICKS = 16;
	static final int SUSTAIN_MAX_TICKS = 48;
	static final int SUSTAIN_HIT_EVERY = 5;
	static final float SUSTAIN_KI_PER_TICK = 0.35F;
	static final float SUSTAIN_DAMAGE_FACTOR = 0.28F;
	/** How smoothly a sustained beam tracks the player's look while held. */
	static final double SUSTAIN_AIM_TURN = 0.14;
	/** Cool-off stage after the beam finishes firing. */
	static final int END_TICKS = 10;
	/** Extra tolerance around the beam cylinder when highlighting targets in red. */
	static final double TARGET_HIGHLIGHT_PAD = 0.35;

	/** He's holding the firing pose, for everyone's client. Not saved. */
	public static final AttachmentType<Boolean> FIRING = AttachmentRegistry.create(JaymosPowers.id("zfighter_wave_firing"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Current beam stage ({@link #STAGE_NONE}..{@link #STAGE_END}), for everyone's client. Not saved. */
	public static final AttachmentType<Integer> STAGE = AttachmentRegistry.create(JaymosPowers.id("zfighter_beam_stage"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/**
	 * What a fired beam is: its reach and speed (blocks, blocks a tick), how thick, the hurt and push of what it reaches,
	 * how long it chills (ticks), whether it bores through blocks, its burst (power, how it treats the ground, whether
	 * the burst only shakes the ground), its colour and style, its strength in a clash (by charge; his ki power and
	 * the ki left are added live), whether it's the Great Ape's, its hum's pitch, and the share of its thickness it's drawn at
	 * (what it hits goes by the whole thickness).
	 */
	record Spec(double range, double speed, double radius, float damage, double push, int chill, boolean pierces, float blast,
		Level.ExplosionInteraction interaction, boolean groundOnly, int color, int style, float strength, boolean ape, float pitch, float drawn) {
		/** A beam drawn (and scarring the ground) as thick as it reaches. */
		Spec(double range, double speed, double radius, float damage, double push, int chill, boolean pierces, float blast,
			Level.ExplosionInteraction interaction, boolean groundOnly, int color, int style, float strength, boolean ape, float pitch) {
			this(range, speed, radius, damage, push, chill, pierces, blast, interaction, groundOnly, color, style, strength, ape, pitch, 1.0F);
		}

		/** How thick it looks: {@code drawn} of what it reaches. */
		double looks() {
			return this.radius * this.drawn;
		}
	}

	private static final class Wave {
		final ServerLevel level;
		final UUID owner;
		final int id;
		Vec3 start;
		Vec3 dir;
		final Spec spec;
		final int maxAge;
		final Set<Integer> struck = new HashSet<>();
		double length;
		int age;
		int stage = STAGE_FIRE;
		int sustainTicks;
		int endTicks;
		boolean holding;
		boolean burstDone;
		/** On another world's face in deep space ({@link Blows}). */
		boolean onWorld;

		Wave(ServerLevel level, UUID owner, int id, Vec3 start, Vec3 dir, Spec spec) {
			this.level = level;
			this.owner = owner;
			this.id = id;
			this.start = start;
			this.dir = dir;
			this.spec = spec;
			this.maxAge = (int)Math.ceil(spec.range() / spec.speed()) + SUSTAIN_MAX_TICKS + END_TICKS + BeamClash.MAX_TICKS + LIFE_SLACK;
		}

		Vec3 head() {
			return this.start.add(this.dir.scale(this.length));
		}
	}

	private static final Map<UUID, Wave> WAVES = new HashMap<>();
	/** Last known V (ABILITY_3) held state per player, so beams fired on key-down seed sustain holding immediately. */
	private static final Set<UUID> V_HELD = new HashSet<>();

	private ZFighterWaveBeam() {
	}

	private static boolean liveForClash(@Nullable Wave wave) {
		return wave != null && wave.stage != STAGE_END && !wave.burstDone;
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterWaveBeam::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> V_HELD.remove(handler.player.getUUID()));
		BeamClash.register(new BeamClash.Beam(p -> BeamClash.KIND_KI, p -> liveForClash(WAVES.get(p.getUUID())), CLASH_RANGE, ZFighterWaveBeam::stop,
			new BeamClash.Shape() {
				@Override
				public Vec3 from(ServerPlayer player) {
					Wave wave = WAVES.get(player.getUUID());
					return wave == null ? player.getEyePosition() : wave.start;
				}

				@Override
				public Vec3 dir(ServerPlayer player) {
					Wave wave = WAVES.get(player.getUUID());
					return wave == null ? player.getLookAngle() : wave.dir;
				}

				@Override
				public double reach(ServerPlayer player) {
					Wave wave = WAVES.get(player.getUUID());
					return liveForClash(wave) ? wave.length : 0.0;
				}

				@Override
				public float strength(ServerPlayer player) {
					return ZFighterWaveBeam.strength(player);
				}

				@Override
				public String pushKey() {
					return "key.jaymospowers.ability_3";
				}
			}));
	}

	static void clear() {
		WAVES.clear();
		V_HELD.clear();
	}

	static void forget(ServerPlayer player) {
		V_HELD.remove(player.getUUID());
	}

	/** Whether his beam is out (both sides: the pose, the slow, V held back). */
	public static boolean out(Player player) {
		return Boolean.TRUE.equals(player.getAttached(FIRING));
	}

	/** Current beam stage ({@link #STAGE_NONE}..{@link #STAGE_END}) on both sides. */
	public static int stage(Player player) {
		Integer s = player.getAttached(STAGE);
		return s == null ? STAGE_NONE : s;
	}

	/** Sets the synced beam stage (only sends when it changes). */
	static void setStage(ServerPlayer player, int stage) {
		Integer now = player.getAttached(STAGE);
		if (stage == STAGE_NONE) {
			if (now != null) {
				player.removeAttached(STAGE);
			}
		} else if (now == null || now != stage) {
			player.setAttached(STAGE, stage);
		}
	}

	/** Tracks V's held state per player and extends sustain while a beam is active. */
	static void holdInput(ServerPlayer player, boolean down) {
		if (down) {
			V_HELD.add(player.getUUID());
		} else {
			V_HELD.remove(player.getUUID());
		}
		Wave wave = WAVES.get(player.getUUID());
		if (wave != null) {
			wave.holding = down;
		}
	}

	/** A wave's strength in a clash from how full it was (his ki power is added live, {@link #strength(ServerPlayer)}). */
	static float strength(float charge) {
		return Mth.lerp(charge, CLASH_CHARGE_EMPTY, CLASH_CHARGE_FULL);
	}

	/** Lets the beam go from {@code start} along {@code dir}. */
	static void fire(ServerPlayer player, Vec3 start, Vec3 dir, Spec spec) {
		Wave old = WAVES.remove(player.getUUID());
		if (old != null) {
			if (!old.burstDone) {
				detonate(player, old, old.head(), false);
			}
			send(old, old.head(), true);
			sendTargets(player, new int[0]);
		}
		String launchFx = switch (spec.style()) {
			case ZFighterKi.NEEDLE -> "effekseer01/laser01";
			case ZFighterKi.SPIRAL -> "effekseer01/laser03";
			default -> spec.ape() ? "effekseer01/laser02" : "andrewfm01/blue_laser";
		};
		float launchScale = switch (launchFx) {
			case "effekseer01/laser01" -> 0.025F;
			case "effekseer01/laser02" -> 0.016F;
			default -> 0.07F;
		};
		MagicFx.spectacle("B1", player.level(), start, launchFx, launchScale, 12, dir.normalize().scale(2.0)); // B1
		Wave wave = new Wave(player.level(), player.getUUID(), player.getId(), start, dir.normalize(), spec);
		wave.holding = V_HELD.contains(player.getUUID());
		WAVES.put(player.getUUID(), wave);
		player.setAttached(FIRING, true);
		setStage(player, STAGE_FIRE);
		ZFighterPower.refresh(player, ZFighterPower.live(player));
	}

	private static float strength(ServerPlayer player) {
		Wave wave = WAVES.get(player.getUUID());
		if (wave == null) {
			return 1.0F;
		}
		if (wave.spec.ape()) {
			return APE_CLASH_STRENGTH;
		}
		ZFighterPower.Live live = ZFighterPower.live(player);
		float share = player.isCreative() || live.raging() ? 1.0F : Mth.clamp(live.ki / Math.max(1, ZFighterPower.maxKi(player)), 0.0F, 1.0F);
		float power = 1.0F + CLASH_KI_POWER * (ZFighterPower.kiPower(player, live) - 1.0F);
		return wave.spec.strength() * Math.max(0.1F, power) * Mth.lerp(share, CLASH_KI_EMPTY, CLASH_KI_FULL);
	}

	/** From BeamClash: overwhelmed, let go or detonated, the beam ends at the knot. */
	private static void stop(ServerPlayer player) {
		Wave wave = WAVES.remove(player.getUUID());
		if (wave != null) {
			sendTargets(player, new int[0]);
			burst(player, wave, wave.head(), true);
		}
	}

	private static void tick(MinecraftServer server) {
		if (WAVES.isEmpty()) {
			return;
		}
		List<Wave> waves = new ArrayList<>(WAVES.values());
		for (Wave wave : waves) {
			if (WAVES.get(wave.owner) != wave) {
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(wave.owner);
			if (player == null || !player.isAlive() || player.isSpectator() || player.level() != wave.level || !Powers.has(player, ZFighterPower.INSTANCE)) {
				// he's gone: it fizzles
				WAVES.remove(wave.owner);
				send(wave, wave.head(), true);
				if (player != null) {
					sendTargets(player, new int[0]);
					end(player);
				}
				continue;
			}
			if (!advance(player, wave)) {
				WAVES.remove(wave.owner);
				if (!wave.burstDone) {
					detonate(player, wave, wave.head(), false);
				}
				send(wave, wave.head(), true);
				sendTargets(player, new int[0]);
				end(player);
			}
		}
	}

	/** One tick of the beam's stages (FIRE -> SUSTAIN -> END); false once END finishes. */
	private static boolean advance(ServerPlayer player, Wave wave) {
		ServerLevel level = wave.level;
		Spec spec = wave.spec;
		wave.age++;
		if (wave.stage == STAGE_END) {
			wave.endTicks++;
			return wave.endTicks < END_TICKS;
		}
		if (BeamClash.isClashing(player)) {
			// held at the knot, following it either way; the ki behind it burns
			wave.length = Math.max(0.0, BeamClash.clamp(player, wave.start, wave.length + spec.speed()));
			ZFighterPower.Live live = ZFighterPower.live(player);
			if (!spec.ape() && !player.isCreative() && !live.raging()) {
				live.ki = Math.max(0.0F, live.ki - CLASH_KI_DRAIN);
			}
			Vec3 head = wave.head();
			strike(player, wave, head);
			sparks(wave, head);
			sendTargets(player, collectTargets(player, wave, head));
			if (wave.age % HUM_EVERY == 0) {
				Soundscape.play(level, head, SoundSource.PLAYERS, ZFighterKi.KI_HUM.louder(1.4F).pitched(spec.pitch()), ZFighterKi.KI_SURGE);
			}
			send(wave, head, false);
			return true;
		}
		if (wave.stage == STAGE_FIRE) {
			boolean reached = false;
			double next = Math.min(spec.range(), wave.length + spec.speed());
			if (!spec.pierces()) {
				Vec3 a = wave.head();
				Vec3 b = wave.start.add(wave.dir.scale(next));
				BlockHitResult hit = level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
				if (hit.getType() != HitResult.Type.MISS) {
					next = wave.start.distanceTo(hit.getLocation());
					reached = true;
					com.jaymospowers.core.BeamScars.touch(player, hit, spec.looks());
				}
			}
			Vec3 skin = Blows.meets(level, wave.head(), wave.start.add(wave.dir.scale(next)), 0.0);
			if (skin != null) {
				next = wave.start.distanceTo(skin);
				reached = true;
				wave.onWorld = true;
			}
			wave.length = next;
			// a wave skimming soft ground leaves a groove along its path
			com.jaymospowers.core.BeamScars.under(player, wave.start.add(wave.dir.scale(next)), spec.looks());
			reached |= wave.length >= spec.range() - 1.0E-3 || wave.age >= wave.maxAge;
			Vec3 head = wave.head();
			strike(player, wave, head);
			sparks(wave, head);
			sendTargets(player, collectTargets(player, wave, head));
			if (wave.age % HUM_EVERY == 0) {
				Soundscape.play(level, head, SoundSource.PLAYERS, ZFighterKi.KI_HUM.louder(1.4F).pitched(spec.pitch()), ZFighterKi.KI_SURGE);
			}
			send(wave, head, false);
			if (reached) {
				wave.stage = STAGE_SUSTAIN;
				setStage(player, STAGE_SUSTAIN);
				// the tip bursts the moment it arrives, as ever; the sustain after it is the beam lingering
				detonate(player, wave, head, false);
				MagicFx.ring(level, head, (float)Math.max(1.5 * spec.drawn(), spec.looks() * 1.8), spec.color());
			}
			return true;
		}
		// STAGE_SUSTAIN: hold the beam on target, gently following aim, burning foes inside and outlining them red
		wave.sustainTicks++;
		wave.start = hands(player, wave);
		Vec3 aim = player.getViewVector(1.0F);
		wave.dir = wave.dir.lerp(aim, SUSTAIN_AIM_TURN).normalize();
		double reach = spec.range();
		if (!spec.pierces()) {
			Vec3 endPos = wave.start.add(wave.dir.scale(reach));
			BlockHitResult hit = level.clip(new ClipContext(wave.start, endPos, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
			if (hit.getType() != HitResult.Type.MISS) {
				reach = wave.start.distanceTo(hit.getLocation());
				if (wave.sustainTicks % 4 == 0) {
					com.jaymospowers.core.BeamScars.touch(player, hit, spec.looks());
				}
			}
		}
		Vec3 skin = Blows.meets(level, wave.start, wave.start.add(wave.dir.scale(reach)), 0.0);
		wave.onWorld = skin != null;
		if (skin != null) {
			reach = wave.start.distanceTo(skin);
			Blows.push(level, skin, player, power(player));
		} else if (reach >= spec.range() - 1.0E-3 && Blows.aimedAt(level, wave.start, wave.dir)) {
			Blows.pushFromGround(level, player, power(player));
		}
		wave.length = reach;
		Vec3 head = wave.head();
		// the base hold is only the beam lingering (the tip burst already landed); damage comes only from ki-paid hold past it
		boolean keep = wave.sustainTicks < SUSTAIN_BASE_TICKS;
		boolean paid = false;
		if (!keep && wave.holding && wave.sustainTicks < SUSTAIN_MAX_TICKS) {
			ZFighterPower.Live live = ZFighterPower.live(player);
			if (spec.ape() || player.isCreative() || live.raging() || live.ki >= SUSTAIN_KI_PER_TICK) {
				if (!spec.ape() && !player.isCreative() && !live.raging()) {
					live.ki = Math.max(0.0F, live.ki - SUSTAIN_KI_PER_TICK);
				}
				keep = true;
				paid = true;
			}
		}
		if (paid) {
			strike(player, wave, head);
			if (wave.sustainTicks % SUSTAIN_HIT_EVERY == 0) {
				sustainStrike(player, wave, head);
			}
		}
		sparks(wave, head);
		sendTargets(player, collectTargets(player, wave, head));
		if (wave.age % HUM_EVERY == 0) {
			Soundscape.play(level, head, SoundSource.PLAYERS, ZFighterKi.KI_HUM.louder(1.5F).pitched(spec.pitch() * 1.05F), ZFighterKi.KI_SURGE);
		}
		if (keep && wave.age < wave.maxAge) {
			send(wave, head, false);
			return true;
		}
		// transition into STAGE_END: start client fade, clear red outlines, hold cool-off pose briefly
		detonate(player, wave, head, false);
		send(wave, head, true);
		sendTargets(player, new int[0]);
		wave.stage = STAGE_END;
		wave.endTicks = 0;
		setStage(player, STAGE_END);
		return true;
	}

	/** Repeated damage pulses on foes caught inside a sustained beam. */
	private static void sustainStrike(ServerPlayer player, Wave wave, Vec3 head) {
		Spec spec = wave.spec;
		ServerLevel level = wave.level;
		DamageSource source = ZFighterKi.source(player);
		float tickDamage = Math.max(1.0F, spec.damage() * SUSTAIN_DAMAGE_FACTOR);
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(wave.start, head).inflate(spec.radius() + 1.0),
			e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand))) {
			if (ZFighterKi.distanceToSegment(target.getBoundingBox().getCenter(), wave.start, head) > spec.radius() + target.getBbWidth() * 0.5) {
				continue;
			}
			target.damageCooldownTime = 0;
			// (gore 6) a ki beam unmakes what it kills
			com.jaymospowers.core.Vaporize.strike(player, burns(wave, head, target), () -> target.hurtServer(level, source, tickDamage));
			ZFighterKi.push(target, wave.dir, spec.push() * 0.3, 0.08);
		}
	}

	/**
	 * Where the beam burns {@code target}: as thick as it hits (Andy: "Burn the full width"; a Ki Wave drawn thinner than
	 * it hits otherwise killed nearly everything without burning any of it), and on through the body its head has just reached.
	 */
	private static com.jaymospowers.core.Vaporize.Zone burns(Wave wave, Vec3 head, LivingEntity target) {
		return new com.jaymospowers.core.Vaporize.Zone(wave.start, head.add(wave.dir.scale(target.getBbWidth() * 1.5)), wave.spec.radius());
	}

	/** Entity ids of living targets currently inside the beam cylinder (sent to the firer to outline red). */
	private static int[] collectTargets(ServerPlayer player, Wave wave, Vec3 head) {
		Spec spec = wave.spec;
		List<LivingEntity> inside = wave.level.getEntitiesOfClass(LivingEntity.class, new AABB(wave.start, head).inflate(spec.radius() + 1.5),
			e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand)
				&& ZFighterKi.distanceToSegment(e.getBoundingBox().getCenter(), wave.start, head)
					<= spec.radius() + e.getBbWidth() * 0.5 + TARGET_HIGHLIGHT_PAD);
		if (inside.isEmpty()) {
			return new int[0];
		}
		int[] ids = new int[Math.min(inside.size(), 64)];
		for (int i = 0; i < ids.length; i++) {
			ids[i] = inside.get(i).getId();
		}
		return ids;
	}

	private static void sendTargets(ServerPlayer player, int[] ids) {
		ServerPlayNetworking.send(player, new ZFighterNet.BeamTargets(ids));
	}

	/** Whatever the beam's body now reaches is hurt, pushed and chilled, once. */
	private static void strike(ServerPlayer player, Wave wave, Vec3 head) {
		Spec spec = wave.spec;
		ServerLevel level = wave.level;
		DamageSource source = ZFighterKi.source(player);
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(wave.start, head).inflate(spec.radius() + 1.0),
			e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand) && !wave.struck.contains(e.getId()))) {
			if (ZFighterKi.distanceToSegment(target.getBoundingBox().getCenter(), wave.start, head) > spec.radius() + target.getBbWidth() * 0.5) {
				continue;
			}
			wave.struck.add(target.getId());
			com.jaymospowers.core.trials.PowerTrials.count(player, "zfighter.wave_hit", 1);
			com.jaymospowers.core.trials.PowerTrials.reach(player, "zfighter.wave_many", wave.struck.size());
			target.damageCooldownTime = 0;
			com.jaymospowers.core.Vaporize.strike(player, burns(wave, head, target), () -> target.hurtServer(level, source, spec.damage()));
			ZFighterKi.push(target, wave.dir, spec.push(), 0.3);
			if (spec.chill() > 0) {
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, spec.chill(), 2), player);
				target.setTicksFrozen(Math.max(target.getTicksFrozen(), target.getTicksRequiredToFreeze() + spec.chill()));
			}
		}
	}

	/** The server's particles round the beam: the Spiral Lance's coil, a crackle round a wave, motes off the head. */
	private static void sparks(Wave wave, Vec3 head) {
		ServerLevel level = wave.level;
		Spec spec = wave.spec;
		if (wave.age % SPARK_EVERY != 0 || wave.length < 0.5) {
			return;
		}
		ParticleOptions glow = MagicFx.wisp(spec.color(), (spec.style() == ZFighterKi.WAVE ? 3.0F : 1.2F) * Math.max(0.4F, spec.drawn()));
		Vec3 side = wave.dir.cross(Math.abs(wave.dir.y) < 0.95 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0)).normalize();
		Vec3 up = side.cross(wave.dir).normalize();
		if (spec.style() == ZFighterKi.SPIRAL) {
			for (double d = 0.0; d <= wave.length; d += COIL_STEP) {
				double t = d * 1.6 - wave.age * 0.8;
				Vec3 coil = wave.start.add(wave.dir.scale(d)).add(side.scale(Math.cos(t) * 0.5 * spec.drawn())).add(up.scale(Math.sin(t) * 0.5 * spec.drawn()));
				level.sendParticles(glow, true, false, coil.x, coil.y, coil.z, 1, 0.0, 0.0, 0.0, 0.0);
			}
		} else if (spec.style() == ZFighterKi.WAVE) {
			double r = spec.looks() * 0.6;
			for (double d = 0.0; d <= wave.length; d += CRACKLE_STEP) {
				if (level.getRandom().nextInt(6) == 0) {
					Vec3 at = wave.start.add(wave.dir.scale(d));
					level.sendParticles(glow, true, false, at.x, at.y, at.z, 1, r, r, r, 0.0);
				}
			}
		}
		level.sendParticles(MagicFx.CRACKLE, true, false, head.x, head.y, head.z, 2, spec.looks() * 0.4, spec.looks() * 0.4,
			spec.looks() * 0.4, 0.15);
	}

	/** Where the head stops, it bursts (the beam's own blast); a clash's end only shakes the ground with it. */
	private static void burst(ServerPlayer player, Wave wave, Vec3 at, boolean byClash) {
		detonate(player, wave, at, byClash);
		send(wave, at, true);
		end(player);
	}

	/** Fires the beam's tip blast/shatter (once per wave); the client fade is {@link #send} with done. */
	private static void detonate(ServerPlayer player, Wave wave, Vec3 at, boolean byClash) {
		if (wave.burstDone) {
			return;
		}
		wave.burstDone = true;
		if (wave.onWorld) {
			// a wave pushes a world, it doesn't break it
			Blows.gently(() -> goOff(player, wave, at, byClash));
		} else {
			goOff(player, wave, at, byClash);
		}
	}

	/** The ki behind a wave that pushes a world. */
	private static float power(ServerPlayer player) {
		return ZFighterPower.kiPower(player, ZFighterPower.live(player));
	}

	/** The beam's own blast, or its shattering. */
	private static void goOff(ServerPlayer player, Wave wave, Vec3 at, boolean byClash) {
		ServerLevel level = wave.level;
		Spec spec = wave.spec;
		if (spec.blast() > 0.0F) {
			com.jaymospowers.core.Vaporize.strike(player, new com.jaymospowers.core.Vaporize.Zone(at, at, spec.blast() * (byClash ? CLASH_BURST : 1.0F)), () -> level.explode(player, ZFighterKi.source(player), byClash || spec.groundOnly() ? ZFighterKi.GROUND_ONLY : null,
				at.x, at.y, at.z, spec.blast() * (byClash ? CLASH_BURST : 1.0F), false, spec.interaction()));
		} else {
			// the lance and the needle don't burst: they shatter into motes
			MagicFx.burst(level, at.x, at.y, at.z, spec.color(), 1.5F, 24, 0.4, 0.4, 0.4);
			level.sendParticles(MagicFx.LIGHT, true, false, at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.15);
			level.playSound(null, at.x, at.y, at.z, spec.style() == ZFighterKi.NEEDLE ? SoundEvents.AMETHYST_BLOCK_BREAK : SoundEvents.BEACON_DEACTIVATE,
				SoundSource.PLAYERS, 1.2F, spec.style() == ZFighterKi.NEEDLE ? 1.6F : 1.2F);
		}
	}

	/** Out of the pose, no longer slowed. */
	private static void end(ServerPlayer player) {
		if (WAVES.containsKey(player.getUUID())) {
			return;
		}
		player.removeAttached(FIRING);
		setStage(player, STAGE_NONE);
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			ZFighterPower.refresh(player, ZFighterPower.live(player));
		}
	}

	/** Everyone near sees the beam from his hands to its head (or, {@code done}, fading where it stopped). */
	private static void send(Wave wave, Vec3 head, boolean done) {
		ServerLevel level = wave.level;
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(wave.owner);
		Vec3 from = owner != null && owner.level() == level ? hands(owner, wave) : wave.start;
		ZFighterNet.BeamHead fx = new ZFighterNet.BeamHead(wave.id, from.x, from.y, from.z, head.x, head.y, head.z, (float)wave.spec.looks(),
			wave.spec.color(), wave.spec.style(), done ? ZFighterKi.BEAM_TICKS : 0);
		Vec3 middle = from.lerp(head, 0.5);
		double seen = ZFighterKi.BEAM_SEEN + wave.length * 0.5;
		for (ServerPlayer viewer : level.players()) {
			if (viewer == owner || viewer.position().distanceToSqr(middle) <= seen * seen) {
				ServerPlayNetworking.send(viewer, fx);
			}
		}
	}

	/** Where the beam leaves him now: the cupped hands (the Great Ape's mouth), never ahead of where it started. */
	private static Vec3 hands(ServerPlayer player, Wave wave) {
		Vec3 look = player.getViewVector(1.0F);
		return wave.spec.ape() ? ZFighterKi.apeMouth(player, look) : ZFighterKi.waveHands(player, look);
	}

	/** For debug and other powers: where this player's beam's head is, or null. */
	public static @Nullable Vec3 head(Player player) {
		Wave wave = WAVES.get(player.getUUID());
		return wave == null ? null : wave.head();
	}
}
