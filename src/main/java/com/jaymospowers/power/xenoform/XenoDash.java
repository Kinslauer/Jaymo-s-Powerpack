package com.jaymospowers.power.xenoform;

import com.jaymospowers.core.wounds.Tripped;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Power parity 9 (Andy's picks, 2026-12-09, "Xenoform Dash Picks"): every alien has a dash attack of its own in place
 * of the shared one. It's asked as the fight core begins a stroke out of a dash ({@link com.jaymospowers.fight.DashBlow}). A blow out of a forward dash while in a form carries the alien its own way
 * ({@link #reach}, {@link #through}, {@link #ticks}) and does its own thing on the way ({@link #pass}) and where it
 * stops ({@link #land}). Its own hits are {@link #SHARE} of the alien's fists (the blow itself still lands as ever); the
 * big bodies ({@link #big}) hit {@link #BIG} harder. An alien whose dash isn't built yet keeps the shared one.
 */
public final class XenoDash {
	static final int TICKS = 5;
	/** The foe is looked for this far past the reach, within this cone (cosine), and the carry stops this short of it. */
	static final double SEEK_PAST = 2.5, CONE = 0.8, STOP_SHORT = 1.3;
	/** A through dash goes this far past the foe. */
	static final double PAST = 2.0;
	/** The dash's own hits: this share of the fists; the big bodies this many times more. */
	static final float SHARE = 0.6F, BIG = 1.5F;
	/** Pyre's line of fire: how long it burns (ticks), and how long it sets alight what crosses it. */
	static final int FIRE_LINE = 60, FIRE_CATCH = 40, PYRE_BURN = 80;
	/** Prism's shards reach this far from the foe. */
	static final double SHARD_REACH = 2.5;
	/** Knell's boom throws the foe this hard (about 6 blocks). */
	static final double BOOM_THROW = 1.6;
	/** Gorger's ram throws this hard. */
	static final double RAM_THROW = 2.0;
	/** Bulwark's held foe rides this far ahead; its slam knocks down this long. */
	static final double HOLD_AHEAD = 1.3;
	static final int SLAM_DOWN = 30;
	/** Lumen heals an ally it streaks past this much. Shade's and Mirage's strike out of a blink; the step with no foe; Mirage's decoy (ticks). */
	static final float LUMEN_HEAL = 2.0F, BLINK_SHARE = 0.6F;
	static final double BLINK_EMPTY = 4.0;
	static final int DECOY_TICKS = 60;
	/** Towerback's quake reaches this far; Asterion looks this far past the foe for a wall; Lurk's foe "wasn't looking" past this. */
	static final double QUAKE = 4.0, WALL_CHECK = 1.0, UNSEEN_COS = 0.5;
	/** Duplex's double must be this close to join in. */
	static final double DOUBLE_REACH = 16.0;

	private static final class Run {
		final String form;
		final Vec3 dir;
		final double speed;
		int left;
		final Set<UUID> struck = new HashSet<>();
		@Nullable LivingEntity foe;
		@Nullable LivingEntity held;

		Run(String form, Vec3 dir, double speed, int left, @Nullable LivingEntity foe) {
			this.form = form;
			this.dir = dir;
			this.speed = speed;
			this.left = left;
			this.foe = foe;
		}
	}

	private record Flame(ServerLevel level, Vec3 at, long until, UUID owner) {
	}

	private static final Map<UUID, Run> RUNS = new HashMap<>();
	private static final List<Flame> FLAMES = new ArrayList<>();

	private XenoDash() {
	}

	public static void init() {
		com.jaymospowers.fight.DashBlow.register((player, way, dashed) -> dashed && lunge(player, way));
		ServerTickEvents.END_SERVER_TICK.register(XenoDash::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> RUNS.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RUNS.clear();
			FLAMES.clear();
		});
	}

	/** The big bodies, whose dashes hit {@link #BIG} harder. */
	static boolean big(String form) {
		return switch (form) {
			case "bulwark", "knell", "towerback", "asterion", "blight" -> true;
			default -> false;
		};
	}

	/** How far the alien's dash carries it (blocks); 0 if its dash isn't built yet (the shared one goes). */
	static double reach(String form) {
		return switch (form) {
			case "blur" -> 8.0;
			case "bulwark", "wyrm", "rivet", "gorger", "wisp" -> 6.0;
			case "pyre", "prism", "gremlin", "duplex" -> 5.0;
			case "knell" -> 4.0;
			case "slipfin", "cortex", "marrow" -> 5.0;
			case "polestar", "gyre", "rime", "howl" -> 6.0;
			case "locust", "swathe" -> 7.0;
			case "croaker", "prowl" -> 8.0;
			case "tusk", "talon", "murk", "lumen", "hive" -> 6.0;
			case "gnasher", "ooze" -> 5.0;
			case "keen", "skitter" -> 7.0;
			case "shade", "mirage", "nadir" -> 8.0;
			case "magma_ooze", "billow", "dud" -> 5.0;
			case "fuse", "thornwild", "towerback", "lurk", "blight" -> 6.0;
			case "asterion" -> 7.0;
			default -> 0.0;
		};
	}

	/** Whether it goes through the foe (and on {@link #PAST}) rather than stopping short of it. */
	static boolean through(String form) {
		return switch (form) {
			case "blur", "wisp", "gremlin", "rivet", "slipfin", "gyre", "lumen", "keen", "hive", "dud" -> true;
			default -> false;
		};
	}

	/** Whether the dash is a leap (it leaves the ground and keeps its own rise and fall). */
	static boolean leaps(String form) {
		return switch (form) {
			case "locust", "howl", "prowl", "skitter", "ooze", "magma_ooze" -> true;
			default -> false;
		};
	}

	/** Ticks the carry takes (Knell is heavy). */
	static int ticks(String form) {
		return form.equals("knell") || form.equals("towerback") ? 7 : TICKS;
	}

	/** A blow has begun out of a forward dash: true if the alien's own dash went with it. */
	public static boolean lunge(ServerPlayer player, Vec3 look) {
		XenoForm form = XenoformPower.formOf(player);
		if (form == null || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		double reach = reach(form.id);
		if (reach <= 0.0) {
			return false;
		}
		if (form.id.equals("slipfin") && player.isInWaterOrRain() || form.id.equals("gnasher") && player.isInWater()) {
			// Slipfin's slide is twice as far when wet, Gnasher's bite reaches twice as far in water
			reach *= 2.0;
		}
		Vec3 dir = look;
		LivingEntity foe = seek(player, dir, reach);
		double go = reach;
		if (foe != null) {
			Vec3 to = foe.position().subtract(player.position());
			Vec3 flat = new Vec3(to.x, 0.0, to.z);
			if (flat.lengthSqr() > 1.0E-4) {
				dir = flat.normalize();
			}
			double dist = flat.length();
			go = through(form.id) ? Math.min(reach + PAST, dist + PAST) : Math.max(0.0, Math.min(reach, dist - STOP_SHORT - foe.getBbWidth() * 0.5));
		}
		if (form.id.equals("shade") || form.id.equals("mirage") || form.id.equals("nadir")) {
			// no carry: it's simply there
			return blink(level, player, form, foe, dir);
		}
		int ticks = ticks(form.id);
		Run run = new Run(form.id, dir, go / ticks, ticks, foe);
		RUNS.put(player.getUUID(), run);
		push(player, dir.scale(run.speed));
		start(level, player, run);
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (!FLAMES.isEmpty()) {
			flames();
		}
		for (Iterator<Map.Entry<UUID, Run>> it = RUNS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Run> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Run run = entry.getValue();
			if (player == null || !player.isAlive() || !(player.level() instanceof ServerLevel level) || XenoformPower.formOf(player) == null) {
				it.remove();
				continue;
			}
			AABB box = player.getBoundingBox().inflate(0.5, 0.2, 0.5).expandTowards(run.dir.scale(run.speed));
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> isFoe(player, e) && !run.struck.contains(e.getUUID()))) {
				run.struck.add(e.getUUID());
				pass(level, player, run, e);
			}
			during(level, player, run);
			if (--run.left > 0) {
				if (leaps(run.form)) {
					// a leap keeps its rise and fall
					Vec3 motion = new Vec3(run.dir.x * run.speed, player.getDeltaMovement().y, run.dir.z * run.speed);
					player.setDeltaMovement(motion);
					player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
				} else {
					push(player, run.dir.scale(run.speed));
				}
				continue;
			}
			it.remove();
			push(player, run.dir.scale(run.speed * 0.25));
			land(level, player, run);
		}
	}

	private static void push(ServerPlayer player, Vec3 along) {
		Vec3 motion = new Vec3(along.x, Math.min(0.0, player.getDeltaMovement().y), along.z);
		player.setDeltaMovement(motion);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
	}

	// ---- the aliens ---------------------------------------------------------------------------------------------

	/** As the dash sets off. */
	private static void start(ServerLevel level, ServerPlayer player, Run run) {
		switch (run.form) {
			case "bulwark", "gorger", "knell" -> sound(level, player, SoundEvents.RAVAGER_STEP, 1.0F, run.form.equals("knell") ? 0.6F : 0.9F);
			case "pyre" -> sound(level, player, SoundEvents.BLAZE_SHOOT, 0.7F, 1.2F);
			case "blur" -> sound(level, player, SoundEvents.BREEZE_JUMP, 0.8F, 1.6F);
			case "prism" -> sound(level, player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.0F);
			case "wisp" -> sound(level, player, SoundEvents.PHANTOM_SWOOP, 0.8F, 1.3F);
			case "gremlin" -> sound(level, player, SoundEvents.SILVERFISH_AMBIENT, 1.0F, 1.4F);
			case "wyrm" -> sound(level, player, SoundEvents.ENDER_DRAGON_FLAP, 0.8F, 1.2F);
			case "duplex" -> sound(level, player, SoundEvents.COPPER_BULB_TURN_ON, 1.0F, 1.0F);
			case "rivet" -> sound(level, player, SoundEvents.MINECART_RIDING, 0.7F, 1.4F);
			case "slipfin" -> sound(level, player, SoundEvents.AXOLOTL_SPLASH, 1.0F, 1.2F);
			case "polestar" -> sound(level, player, SoundEvents.LODESTONE_COMPASS_LOCK, 1.0F, 0.8F);
			case "gyre" -> sound(level, player, SoundEvents.BREEZE_WHIRL, 1.0F, 1.0F);
			case "cortex" -> sound(level, player, SoundEvents.GUARDIAN_ATTACK, 0.6F, 1.6F);
			case "locust", "howl", "prowl" -> {
				// a leap: low for the cat, higher for the hopper and the wolf
				hop(player, run, run.form.equals("prowl") ? 0.25 : 0.45);
				sound(level, player, run.form.equals("locust") ? SoundEvents.GOAT_LONG_JUMP : run.form.equals("howl") ? SoundEvents.RAVAGER_ROAR
					: SoundEvents.OCELOT_HURT, 0.9F, 1.0F);
			}
			case "croaker" -> {
				sound(level, player, SoundEvents.FROG_TONGUE, 1.0F, 1.0F);
				if (run.foe != null) {
					// the tongue lashes out to the foe first
					line(level, player.getEyePosition().add(0.0, -0.3, 0.0), run.foe.position().add(0.0, run.foe.getBbHeight() * 0.6, 0.0),
						ParticleTypes.DRIPPING_DRIPSTONE_LAVA);
				}
			}
			case "rime" -> sound(level, player, SoundEvents.POWDER_SNOW_STEP, 1.0F, 0.8F);
			case "tusk" -> sound(level, player, SoundEvents.HOGLIN_ANGRY, 1.0F, 1.0F);
			case "talon" -> sound(level, player, SoundEvents.PHANTOM_SWOOP, 0.8F, 1.6F);
			case "murk" -> {
				// it jets in behind a cloud of ink
				Vec3 c = player.position().add(0.0, 0.8, 0.0);
				level.sendParticles(ParticleTypes.SQUID_INK, c.x, c.y, c.z, 30, 0.6, 0.4, 0.6, 0.05);
				sound(level, player, SoundEvents.SQUID_SQUIRT, 1.0F, 1.0F);
			}
			case "gnasher" -> sound(level, player, SoundEvents.DOLPHIN_ATTACK, 1.0F, 0.6F);
			case "lumen" -> sound(level, player, SoundEvents.ALLAY_ITEM_TAKEN, 1.0F, 1.4F);
			case "keen" -> sound(level, player, SoundEvents.BAT_TAKEOFF, 1.0F, 1.2F);
			case "hive" -> sound(level, player, SoundEvents.BEE_LOOP_AGGRESSIVE, 1.0F, 1.2F);
			case "skitter" -> {
				hop(player, run, 0.4);
				sound(level, player, SoundEvents.SPIDER_AMBIENT, 1.0F, 1.2F);
			}
			case "ooze", "magma_ooze" -> {
				// boing
				hop(player, run, 0.55);
				sound(level, player, run.form.equals("ooze") ? SoundEvents.SLIME_JUMP : SoundEvents.MAGMA_CUBE_JUMP, 1.0F, 1.0F);
			}
			case "fuse" -> {
				// a small blast behind throws it forward (no block damage, no harm)
				Vec3 behind = player.position().subtract(run.dir.scale(0.6)).add(0.0, 0.5, 0.0);
				level.sendParticles(ParticleTypes.EXPLOSION, behind.x, behind.y, behind.z, 1, 0.0, 0.0, 0.0, 0.0);
				sound(level, player, SoundEvents.CREEPER_PRIMED, 0.8F, 1.6F);
			}
			case "thornwild" -> sound(level, player, SoundEvents.ROOTED_DIRT_BREAK, 1.0F, 0.8F);
			case "billow" -> sound(level, player, SoundEvents.BREEZE_IDLE_AIR, 1.0F, 0.6F);
			case "towerback" -> sound(level, player, SoundEvents.RAVAGER_STEP, 1.5F, 0.4F);
			case "asterion" -> sound(level, player, SoundEvents.RAVAGER_ROAR, 0.8F, 1.2F);
			case "lurk" -> sound(level, player, SoundEvents.SCULK_CLICKING, 0.6F, 0.8F);
			case "dud" -> sound(level, player, SoundEvents.ARMADILLO_ROLL, 0.8F, 1.4F);
			case "blight" -> {
				sound(level, player, SoundEvents.WITHER_SHOOT, 0.7F, 1.0F);
				if (run.foe != null) {
					// the three skulls fly ahead
					Vec3 eye = player.getEyePosition();
					Vec3 side = new Vec3(-run.dir.z, 0.0, run.dir.x).scale(0.6);
					Vec3 target = run.foe.position().add(0.0, run.foe.getBbHeight() * 0.7, 0.0);
					for (int i = -1; i <= 1; i++) {
						line(level, eye.add(side.scale(i)), target, ParticleTypes.SMOKE);
					}
				}
			}
			case "marrow" -> sound(level, player, SoundEvents.SKELETON_STEP, 1.0F, 1.4F);
			case "swathe" -> {
				sound(level, player, SoundEvents.WOOL_BREAK, 1.0F, 0.6F);
				if (run.foe != null) {
					// the wrappings shoot out and reel it in
					line(level, player.getEyePosition().add(0.0, -0.4, 0.0), run.foe.position().add(0.0, run.foe.getBbHeight() * 0.6, 0.0),
						ParticleTypes.WHITE_ASH);
				}
			}
			default -> {
			}
		}
	}

	/** Each tick of the carry: what it leaves behind, and anything it carries along. */
	private static void during(ServerLevel level, ServerPlayer player, Run run) {
		Vec3 at = player.position();
		switch (run.form) {
			case "bulwark" -> {
				if (run.held != null && run.held.isAlive()) {
					Vec3 front = at.add(run.dir.scale(HOLD_AHEAD + run.held.getBbWidth() * 0.5));
					run.held.teleportTo(level, front.x, at.y + 0.2, front.z, Set.of(), run.held.getYRot(), run.held.getXRot(), false);
					run.held.setDeltaMovement(Vec3.ZERO);
				}
				level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.1, at.z, 2, 0.3, 0.05, 0.3, 0.02);
			}
			case "pyre" -> {
				FLAMES.add(new Flame(level, at, level.getGameTime() + FIRE_LINE, player.getUUID()));
				level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.1, at.z, 6, 0.25, 0.05, 0.25, 0.01);
			}
			case "prism" -> level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 0.05, at.z, 3, 0.3, 0.02, 0.3, 0.0);
			case "blur" -> level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.6, at.z, 2, 0.2, 0.3, 0.2, 0.0);
			case "wisp" -> level.sendParticles(ParticleTypes.SOUL, at.x, at.y + 1.0, at.z, 2, 0.25, 0.4, 0.25, 0.01);
			case "gremlin", "rivet", "gorger" -> level.sendParticles(ParticleTypes.CRIT, at.x, at.y + 0.2, at.z, 2, 0.2, 0.05, 0.2, 0.05);
			case "wyrm" -> level.sendParticles(ParticleTypes.PORTAL, at.x, at.y + 0.8, at.z, 6, 0.4, 0.3, 0.4, 0.2);
			case "duplex" -> level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 1.0, at.z, 3, 0.3, 0.4, 0.3, 0.05);
			case "knell" -> level.sendParticles(ParticleTypes.SCULK_SOUL, at.x, at.y + 0.1, at.z, 2, 0.3, 0.05, 0.3, 0.01);
			case "slipfin" -> level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.1, at.z, 6, 0.3, 0.05, 0.3, 0.05);
			case "lumen" -> {
				level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 0.8, at.z, 3, 0.2, 0.3, 0.2, 0.01);
				// allies it streaks past are healed a little, once each
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(1.2),
					e -> e != player && e.isAlive() && !isFoe(player, e) && !run.struck.contains(e.getUUID()))) {
					run.struck.add(e.getUUID());
					e.heal(LUMEN_HEAL);
					level.sendParticles(ParticleTypes.HEART, e.getX(), e.getY() + e.getBbHeight() + 0.2, e.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
				}
			}
			case "keen" -> level.sendParticles(ParticleTypes.SMOKE, at.x, at.y + 0.8, at.z, 2, 0.2, 0.2, 0.2, 0.01);
			case "hive" -> level.sendParticles(ParticleTypes.WAX_ON, at.x, at.y + 0.8, at.z, 6, 0.4, 0.4, 0.4, 0.1);
			case "murk" -> level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 0.6, at.z, 3, 0.3, 0.3, 0.3, 0.01);
			case "tusk", "talon", "gnasher", "skitter", "ooze", "dud", "lurk", "asterion" ->
				level.sendParticles(ParticleTypes.POOF, at.x, at.y + 0.1, at.z, 1, 0.2, 0.05, 0.2, 0.01);
			case "magma_ooze", "fuse" -> level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.2, at.z, 3, 0.2, 0.1, 0.2, 0.01);
			case "thornwild" -> level.sendParticles(ParticleTypes.COMPOSTER, at.x, at.y + 0.1, at.z, 6, 0.4, 0.05, 0.4, 0.01);
			case "billow" -> level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 1.0, at.z, 8, 0.6, 0.5, 0.6, 0.02);
			case "towerback" -> level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 0.1, at.z, 2, 0.6, 0.05, 0.6, 0.01);
			case "blight" -> level.sendParticles(ParticleTypes.SMOKE, at.x, at.y + 1.2, at.z, 4, 0.4, 0.4, 0.4, 0.01);
			case "gyre" -> level.sendParticles(ParticleTypes.GUST, at.x, at.y + 0.6, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			case "rime" -> level.sendParticles(ParticleTypes.SNOWFLAKE, at.x, at.y + 0.05, at.z, 6, 0.3, 0.02, 0.3, 0.01);
			case "polestar" -> level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 1.0, at.z, 2, 0.3, 0.4, 0.3, 0.02);
			case "locust", "howl", "prowl", "croaker", "marrow", "swathe", "cortex" ->
				level.sendParticles(ParticleTypes.POOF, at.x, at.y + 0.1, at.z, 1, 0.2, 0.05, 0.2, 0.01);
			default -> {
			}
		}
	}

	/** Something the dash ran into on the way. */
	private static void pass(ServerLevel level, ServerPlayer player, Run run, LivingEntity e) {
		switch (run.form) {
			case "bulwark" -> {
				// (Andy's note) any foe it meets on the charge is grabbed and carried
				if (run.held == null) {
					run.held = e;
					sound(level, e, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.6F);
				}
			}
			case "blur" -> {
				// two slashes on the way past
				hit(level, player, run, e, 0.5F);
				e.damageCooldownTime = 0;
				hit(level, player, run, e, 0.5F);
				Vec3 c = e.position().add(0.0, e.getBbHeight() * 0.5, 0.0);
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 2, 0.3, 0.2, 0.3, 0.0);
				sound(level, e, SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F, 1.5F);
			}
			case "wisp" -> {
				hit(level, player, run, e, 0.4F);
				e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0), player);
				sound(level, e, SoundEvents.VEX_CHARGE, 0.8F, 0.8F);
			}
			case "gremlin" -> {
				hit(level, player, run, e, 0.3F);
				Tripped.knockDown(e, 20);
				sound(level, e, SoundEvents.SILVERFISH_HURT, 0.8F, 1.2F);
			}
			case "rivet" -> {
				hit(level, player, run, e, 0.5F);
				Tripped.knockDown(e, 20);
				sound(level, e, SoundEvents.ANVIL_LAND, 0.4F, 1.6F);
			}
			case "slipfin" -> {
				// legs swept
				hit(level, player, run, e, 0.4F);
				Tripped.knockDown(e, 20);
				sound(level, e, SoundEvents.AXOLOTL_ATTACK, 1.0F, 1.0F);
			}
			case "lumen" -> {
				hit(level, player, run, e, 0.3F);
				e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 20, 0), player);
			}
			case "dud" -> {
				// bowled over, unhurt
				Tripped.knockDown(e, 20);
				sound(level, e, SoundEvents.SLIME_SQUISH_SMALL, 1.0F, 1.0F);
			}
			case "keen" -> {
				hit(level, player, run, e, 0.4F);
				e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100, 0), player);
				sound(level, e, SoundEvents.BAT_HURT, 0.8F, 1.4F);
			}
			case "hive" -> {
				hit(level, player, run, e, 0.3F);
				e.addEffect(new MobEffectInstance(MobEffects.POISON, 60, 0), player);
				sound(level, e, SoundEvents.BEE_STING, 1.0F, 1.0F);
			}
			case "gyre" -> {
				hit(level, player, run, e, 0.5F);
				e.push(run.dir.x * 0.8, 0.3, run.dir.z * 0.8);
				e.needsSync = true;
				sound(level, e, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 0.7F, 1.2F);
			}
			default -> {
			}
		}
	}

	/** Where the dash stops. */
	private static void land(ServerLevel level, ServerPlayer player, Run run) {
		LivingEntity foe = run.held != null ? run.held : ahead(level, player, run);
		switch (run.form) {
			case "bulwark" -> {
				if (run.held != null && run.held.isAlive()) {
					// carried the length of the charge, then slammed down
					hit(level, player, run, run.held, 1.0F);
					Tripped.knockDown(run.held, SLAM_DOWN);
					run.held.setDeltaMovement(0.0, -0.6, 0.0);
					run.held.needsSync = true;
					level.sendParticles(ParticleTypes.EXPLOSION, run.held.getX(), run.held.getY(), run.held.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
					sound(level, run.held, SoundEvents.GENERIC_EXPLODE.value(), 0.5F, 1.4F);
				} else if (foe != null) {
					// nothing grabbed: all four fists at once, and the foe goes flying
					hit(level, player, run, foe, 0.8F);
					throwFoe(level, player, foe, run.dir, 1.4, 0.45);
					sound(level, foe, SoundEvents.IRON_GOLEM_ATTACK, 1.0F, 0.8F);
				}
			}
			case "pyre" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.6F);
					foe.setRemainingFireTicks(Math.max(foe.getRemainingFireTicks(), PYRE_BURN));
				}
			}
			case "prism" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.6F);
					Vec3 c = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0);
					level.sendParticles(ParticleTypes.END_ROD, c.x, c.y, c.z, 12, 0.3, 0.3, 0.3, 0.12);
					sound(level, foe, SoundEvents.AMETHYST_CLUSTER_BREAK, 1.0F, 1.2F);
					for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, foe.getBoundingBox().inflate(SHARD_REACH),
						e -> e != foe && isFoe(player, e) && e.distanceTo(foe) <= SHARD_REACH)) {
						hit(level, player, run, near, 0.4F);
					}
				}
			}
			case "knell" -> {
				if (foe != null) {
					float damage = (float)player.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.8F * BIG;
					foe.hurtServer(level, level.damageSources().sonicBoom(player), damage);
					throwFoe(level, player, foe, run.dir, BOOM_THROW, 0.3);
					Vec3 c = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0);
					level.sendParticles(ParticleTypes.SONIC_BOOM, c.x, c.y, c.z, 1, 0.0, 0.0, 0.0, 0.0);
					sound(level, foe, SoundEvents.WARDEN_SONIC_BOOM, 0.7F, 1.2F);
				}
			}
			case "wyrm" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.6F);
					if (null == null) {
						// the launcher is still resting: a smaller lift
						foe.push(0.0, 0.6, 0.0);
						foe.needsSync = true;
					}
					sound(level, foe, SoundEvents.ENDER_DRAGON_HURT, 0.5F, 1.4F);
				}
			}
			case "duplex" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.6F);
					pincer(level, player, run, foe);
				}
			}
			case "slipfin", "gyre", "lumen", "keen", "hive", "dud" -> {
			}
			case "magma_ooze" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.5F);
					throwFoe(level, player, foe, run.dir, 1.2, 0.3);
					foe.setRemainingFireTicks(Math.max(foe.getRemainingFireTicks(), PYRE_BURN));
					sound(level, foe, SoundEvents.MAGMA_CUBE_SQUISH, 1.0F, 0.8F);
				}
			}
			case "fuse" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.6F);
					// it pops the foe back (no block damage)
					throwFoe(level, player, foe, run.dir, 1.4, 0.4);
					Vec3 c = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0);
					level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 1, 0.0, 0.0, 0.0, 0.0);
					sound(level, foe, SoundEvents.GENERIC_EXPLODE.value(), 0.4F, 1.6F);
				}
			}
			case "thornwild" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.5F);
					// snared by the roots
					com.jaymospowers.power.darktide.DarktideStatus.stun(foe, 30);
					level.sendParticles(ParticleTypes.COMPOSTER, foe.getX(), foe.getY() + 0.3, foe.getZ(), 20, 0.4, 0.3, 0.4, 0.01);
					sound(level, foe, SoundEvents.ROOTS_PLACE, 1.0F, 0.8F);
				}
			}
			case "billow" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.3F);
					foe.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0), player);
					throwFoe(level, player, foe, run.dir, 1.0, 0.2);
					Vec3 c = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0);
					level.sendParticles(ParticleTypes.CLOUD, c.x, c.y, c.z, 30, 0.6, 0.6, 0.6, 0.02);
				}
			}
			case "towerback" -> {
				// the quake where the stride lands
				Vec3 c = player.position();
				level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y + 0.2, c.z, 3, 1.5, 0.1, 1.5, 0.0);
				sound(level, player, SoundEvents.GENERIC_EXPLODE.value(), 0.8F, 0.5F);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(QUAKE, 1.0, QUAKE),
					e -> isFoe(player, e) && e.distanceToSqr(player) <= QUAKE * QUAKE)) {
					hit(level, player, run, e, 0.6F);
					e.push(0.0, 0.35, 0.0);
					e.needsSync = true;
				}
			}
			case "asterion" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.8F);
					if (!level.noCollision(foe, foe.getBoundingBox().move(run.dir.scale(WALL_CHECK)))) {
						// pinned against the wall: it hits again
						foe.damageCooldownTime = 0;
						hit(level, player, run, foe, 0.5F);
						com.jaymospowers.power.darktide.DarktideStatus.stun(foe, 20);
						sound(level, foe, SoundEvents.ANVIL_LAND, 0.6F, 0.6F);
					} else {
						throwFoe(level, player, foe, run.dir, 1.2, 0.3);
					}
					sound(level, foe, SoundEvents.RAVAGER_ATTACK, 1.0F, 1.0F);
				}
			}
			case "lurk" -> {
				if (foe != null) {
					// harder from out of its sight
					hit(level, player, run, foe, unseen(player, foe) ? 0.9F : 0.6F);
					sound(level, foe, SoundEvents.PLAYER_ATTACK_CRIT, 1.0F, 0.7F);
				}
			}
			case "blight" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.7F);
					foe.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0), player);
					sound(level, foe, SoundEvents.WITHER_HURT, 0.6F, 1.2F);
				}
			}
			case "tusk" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.7F);
					// gored and tossed over its back
					foe.push(-run.dir.x * 0.6, 0.9, -run.dir.z * 0.6);
					foe.needsSync = true;
					sound(level, foe, SoundEvents.HOGLIN_ATTACK, 1.0F, 1.0F);
				}
			}
			case "talon" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.6F);
					foe.push(0.0, 0.7, 0.0);
					foe.needsSync = true;
					sound(level, foe, SoundEvents.PHANTOM_BITE, 1.0F, 1.2F);
				}
			}
			case "murk" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.5F);
					foe.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0), player);
					Vec3 c = foe.getEyePosition();
					level.sendParticles(ParticleTypes.SQUID_INK, c.x, c.y, c.z, 16, 0.3, 0.3, 0.3, 0.02);
				}
			}
			case "gnasher" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.7F);
					com.jaymospowers.core.wounds.Bleeding.openStruck(foe, com.jaymospowers.core.wounds.BodyPart.BODY, false);
					sound(level, foe, SoundEvents.EVOKER_FANGS_ATTACK, 1.0F, 0.8F);
				}
			}
			case "skitter" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.5F);
					// webbed
					foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 3), player);
					Vec3 c = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0);
					level.sendParticles(ParticleTypes.WHITE_ASH, c.x, c.y, c.z, 30, 0.4, 0.5, 0.4, 0.01);
					sound(level, foe, SoundEvents.SPIDER_STEP, 1.0F, 0.8F);
				}
			}
			case "ooze" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.5F);
					throwFoe(level, player, foe, run.dir, 1.2, 0.3);
					sound(level, foe, SoundEvents.SLIME_ATTACK, 1.0F, 0.8F);
				}
			}
			case "polestar" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.6F);
					boolean iron = ironClad(foe);
					// pulled together: an iron-clad foe is yanked hard and stunned
					Vec3 toward = run.dir.scale(iron ? -1.2 : -0.6);
					foe.push(toward.x, 0.1, toward.z);
					foe.needsSync = true;
					if (iron) {
						com.jaymospowers.power.darktide.DarktideStatus.stun(foe, 20);
					}
					sound(level, foe, SoundEvents.ANVIL_PLACE, 0.5F, iron ? 0.7F : 1.4F);
				}
			}
			case "cortex" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.5F);
					foe.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 60, 0), player);
					Vec3 c = foe.getEyePosition();
					level.sendParticles(ParticleTypes.ENCHANT, c.x, c.y, c.z, 20, 0.3, 0.3, 0.3, 0.6);
				}
			}
			case "locust" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.7F);
					throwFoe(level, player, foe, run.dir, 1.6, 0.4);
					sound(level, foe, SoundEvents.GOAT_RAM_IMPACT, 1.0F, 1.2F);
				}
			}
			case "croaker" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.8F);
					sound(level, foe, SoundEvents.SLIME_SQUISH, 1.0F, 0.6F);
				}
			}
			case "rime" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.5F);
					// frozen in place
					com.jaymospowers.power.darktide.DarktideStatus.stun(foe, 20);
					foe.setTicksFrozen(Math.max(foe.getTicksFrozen(), foe.getTicksRequiredToFreeze() + 20));
					Vec3 c = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0);
					level.sendParticles(ParticleTypes.SNOWFLAKE, c.x, c.y, c.z, 20, 0.3, 0.5, 0.3, 0.02);
					sound(level, foe, SoundEvents.GLASS_PLACE, 1.0F, 1.4F);
				}
			}
			case "marrow" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.6F);
					// the ribs clamp it
					com.jaymospowers.power.darktide.DarktideStatus.stun(foe, 20);
					sound(level, foe, SoundEvents.SKELETON_HURT, 1.0F, 0.7F);
				}
			}
			case "swathe" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.5F);
					foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 1), player);
					sound(level, foe, SoundEvents.WOOL_PLACE, 1.0F, 0.6F);
				}
			}
			case "howl" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.7F);
					// pinned
					Tripped.knockDown(foe, 20);
					sound(level, foe, SoundEvents.RAVAGER_ROAR, 1.0F, 0.8F);
				}
			}
			case "prowl" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.7F);
					com.jaymospowers.core.wounds.Bleeding.openStruck(foe, com.jaymospowers.core.wounds.BodyPart.BODY, false);
					sound(level, foe, SoundEvents.OCELOT_HURT, 0.8F, 0.7F);
				}
			}
			case "gorger" -> {
				if (foe != null) {
					hit(level, player, run, foe, 0.6F);
					throwFoe(level, player, foe, run.dir, RAM_THROW, 0.4);
					sound(level, foe, SoundEvents.ARMADILLO_ROLL, 1.0F, 0.8F);
				}
			}
			default -> {
			}
		}
	}

	/**
	 * Shade and Mirage: no carry, it is simply beside the foe (in its sight, within reach), and strikes. Mirage leaves a
	 * false copy of itself where it stood ({@link XenoDouble#makeFake}). No foe: a short step on, if there's room.
	 */
	private static boolean blink(ServerLevel level, ServerPlayer player, XenoForm form, @Nullable LivingEntity foe, Vec3 dir) {
		Vec3 from = player.position();
		Vec3 to = null;
		if (foe != null) {
			Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
			double off = foe.getBbWidth() * 0.5 + player.getBbWidth() * 0.5 + 0.4;
			boolean nadir = form.id.equals("nadir");
			for (int s : nadir ? new int[] {2, 1, -1} : new int[] {player.getRandom().nextBoolean() ? 1 : -1, 0}) {
				// Nadir comes back behind the foe; the others beside it (or in front)
				Vec3 spot = s == 2 ? foe.position().add(dir.scale(off)) : s == 0 ? foe.position().subtract(dir.scale(off)) : foe.position().add(side.scale(off * s));
				if (level.noCollision(player, player.getBoundingBox().move(spot.subtract(from)))) {
					to = spot;
					break;
				}
			}
		}
		if (to == null) {
			Vec3 spot = from.add(dir.scale(BLINK_EMPTY));
			if (foe != null || !level.noCollision(player, player.getBoundingBox().move(spot.subtract(from)))) {
				return true;
			}
			to = spot;
		}
		if (form.id.equals("mirage")) {
			XenoDouble copy = XenoDouble.TYPE.create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
			if (copy != null) {
				copy.snapTo(from.x, from.y, from.z, player.getYRot(), 0.0F);
				copy.makeFake(player, form.id, form.scale, DECOY_TICKS);
				if (level.addFreshEntity(copy)) {
					XenoformPower.live(player).doubles.add(copy.getId());
				}
			}
			sound(level, player, SoundEvents.ILLUSIONER_MIRROR_MOVE, 1.0F, 1.2F);
		} else {
			sound(level, player, SoundEvents.ENDERMAN_TELEPORT, 0.6F, form.id.equals("nadir") ? 0.6F : 1.3F);
		}
		level.sendParticles(ParticleTypes.PORTAL, from.x, from.y + 1.0, from.z, 20, 0.3, 0.6, 0.3, 0.2);
		float yaw = player.getYRot();
		if (foe != null) {
			Vec3 look = foe.position().subtract(to);
			yaw = (float)(net.minecraft.util.Mth.atan2(look.z, look.x) * net.minecraft.util.Mth.RAD_TO_DEG) - 90.0F;
		}
		player.teleportTo(level, to.x, to.y, to.z, Set.of(), yaw, player.getXRot(), false);
		player.resetFallDistance();
		level.sendParticles(ParticleTypes.PORTAL, to.x, to.y + 1.0, to.z, 20, 0.3, 0.6, 0.3, 0.2);
		if (foe != null) {
			float damage = (float)player.getAttributeValue(Attributes.ATTACK_DAMAGE) * BLINK_SHARE * (big(form.id) ? BIG : 1.0F);
			foe.hurtServer(level, player.damageSources().playerAttack(player), damage);
			if (form.id.equals("nadir")) {
				// dragged toward the void
				foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 1), player);
				Vec3 c = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0);
				level.sendParticles(ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 30, 0.3, 0.5, 0.3, 0.05);
			}
		}
		return true;
	}

	/** Duplex: the nearest double comes at the foe from its far side and strikes too. */
	private static void pincer(ServerLevel level, ServerPlayer player, Run run, LivingEntity foe) {
		XenoformPower.Live live = XenoformPower.live(player);
		XenoDouble best = null;
		double bestSq = DOUBLE_REACH * DOUBLE_REACH;
		for (int id : live.doubles) {
			if (level.getEntity(id) instanceof XenoDouble twin && twin.isAlive() && twin.distanceToSqr(player) <= bestSq) {
				best = twin;
				bestSq = twin.distanceToSqr(player);
			}
		}
		if (best == null) {
			return;
		}
		Vec3 far = foe.position().add(run.dir.scale(foe.getBbWidth() * 0.5 + 0.8));
		Vec3 from = best.position();
		best.teleportTo(level, far.x, foe.getY(), far.z, Set.of(), best.getYRot(), best.getXRot(), false);
		best.setTarget(foe);
		foe.damageCooldownTime = 0;
		hit(level, player, run, foe, 0.4F);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, from.x, from.y + 0.5, from.z, 8, 0.2, 0.3, 0.2, 0.1);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, far.x, foe.getY() + 0.5, far.z, 8, 0.2, 0.3, 0.2, 0.1);
		sound(level, foe, SoundEvents.COPPER_GOLEM_SPIN, 1.0F, 1.2F);
	}

	// ---- shared bits --------------------------------------------------------------------------------------------

	/** Pyre's line of fire: whoever crosses it, other than its maker, catches. */
	private static void flames() {
		for (Iterator<Flame> it = FLAMES.iterator(); it.hasNext();) {
			Flame f = it.next();
			long now = f.level.getGameTime();
			if (now > f.until) {
				it.remove();
				continue;
			}
			if (now % 4 == 0) {
				f.level.sendParticles(ParticleTypes.FLAME, f.at.x, f.at.y + 0.1, f.at.z, 2, 0.25, 0.05, 0.25, 0.01);
			}
			for (LivingEntity e : f.level.getEntitiesOfClass(LivingEntity.class, new AABB(f.at, f.at).inflate(0.6, 0.5, 0.6).move(0.0, 0.5, 0.0),
				e -> !e.getUUID().equals(f.owner) && !e.fireImmune() && e.getRemainingFireTicks() < FIRE_CATCH)) {
				if (f.level.getPlayerByUUID(f.owner) instanceof ServerPlayer owner && !isFoe(owner, e)) {
					continue;
				}
				e.setRemainingFireTicks(FIRE_CATCH);
			}
		}
	}

	/** A leap: the dash leaves the ground. */
	private static void hop(ServerPlayer player, Run run, double up) {
		Vec3 motion = new Vec3(run.dir.x * run.speed, up, run.dir.z * run.speed);
		player.setDeltaMovement(motion);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
	}

	/** A line of particles from {@code from} to {@code to} (a tongue, wrappings). */
	private static void line(ServerLevel level, Vec3 from, Vec3 to, net.minecraft.core.particles.ParticleOptions particle) {
		Vec3 d = to.subtract(from);
		int n = Math.max(4, (int)(d.length() * 3.0));
		for (int i = 0; i <= n; i++) {
			Vec3 at = from.add(d.scale(i / (double)n));
			level.sendParticles(particle, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	/** Lurk: whether {@code foe} wasn't looking at {@code player} (facing away, or after something else). */
	private static boolean unseen(ServerPlayer player, LivingEntity foe) {
		if (foe instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() != null && mob.getTarget() != player) {
			return true;
		}
		Vec3 toPlayer = player.getEyePosition().subtract(foe.getEyePosition()).normalize();
		return foe.getViewVector(1.0F).dot(toPlayer) < UNSEEN_COS;
	}

	/** Whether {@code e} wears iron or chainmail (Polestar's pull takes it harder). */
	private static boolean ironClad(LivingEntity e) {
		for (net.minecraft.world.entity.EquipmentSlot slot : new net.minecraft.world.entity.EquipmentSlot[] {net.minecraft.world.entity.EquipmentSlot.HEAD,
			net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET}) {
			String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(e.getItemBySlot(slot).getItem()).getPath();
			if (id.contains("iron") || id.contains("chainmail")) {
				return true;
			}
		}
		return false;
	}

	/** The foe right in front of where the dash stopped (the one it was after, if still there). */
	private static @Nullable LivingEntity ahead(ServerLevel level, ServerPlayer player, Run run) {
		AABB box = player.getBoundingBox().move(run.dir.scale(1.0)).inflate(0.8, 0.3, 0.8);
		if (run.foe != null && run.foe.isAlive() && run.foe.getBoundingBox().intersects(box)) {
			return run.foe;
		}
		LivingEntity best = null;
		double bestSq = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> isFoe(player, e))) {
			double d = e.distanceToSqr(player);
			if (d < bestSq) {
				best = e;
				bestSq = d;
			}
		}
		return best;
	}

	/** The nearest foe in front of {@code player} within {@code reach} + {@link #SEEK_PAST}, in sight. */
	private static @Nullable LivingEntity seek(ServerPlayer player, Vec3 dir, double reach) {
		double seek = reach + SEEK_PAST;
		LivingEntity best = null;
		double bestSq = Double.MAX_VALUE;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(seek, 2.0, seek),
			e -> isFoe(player, e))) {
			Vec3 to = e.position().subtract(player.position());
			double flatSq = to.x * to.x + to.z * to.z;
			if (flatSq > seek * seek || flatSq < 1.0E-4 || (to.x * dir.x + to.z * dir.z) / Math.sqrt(flatSq) < CONE) {
				continue;
			}
			if (flatSq < bestSq && player.hasLineOfSight(e)) {
				best = e;
				bestSq = flatSq;
			}
		}
		return best;
	}

	/** The dash's own hit: {@code share} of the alien's fists, {@link #BIG} more for a big body. */
	private static void hit(ServerLevel level, ServerPlayer player, Run run, LivingEntity e, float share) {
		float damage = (float)player.getAttributeValue(Attributes.ATTACK_DAMAGE) * share * (big(run.form) ? BIG : 1.0F);
		e.hurtServer(level, player.damageSources().playerAttack(player), damage);
	}

	private static void throwFoe(ServerLevel level, ServerPlayer player, LivingEntity foe, Vec3 dir, double out, double up) {
		foe.push(dir.x * out, up, dir.z * out);
		foe.needsSync = true;
	}

	private static void sound(ServerLevel level, net.minecraft.world.entity.Entity at, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}

	/** Whether {@code e} is someone {@code player}'s dash should strike. */
	private static boolean isFoe(ServerPlayer player, LivingEntity e) {
		return e != player && e.isAlive() && !(e instanceof net.minecraft.world.entity.decoration.ArmorStand) && !e.isSpectator() && !player.isAlliedTo(e)
			&& !(e instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwner() == player)
			&& !(e instanceof ServerPlayer other && !player.canHarmPlayer(other));
	}
}
