package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.ArtKeys;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.bosses.BossPosture;
import com.jaymoskingdoms.bosses.Legendary;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.night.vampires.NightGifts;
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
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Way of Force's skills on the RPG Series' skill bar (RPG classes patch 4; Andy, 2026-12-02: the Forcemaster "should extend
 * out of monk"). Like the Brute's ({@link BruteSkills}), each is a perk of the Monk's tree on the Force road ({@link WayOfForce}) that,
 * once learned, puts its skill on the bar: one more spell source ({@code jaymoskingdoms:force_<skill>}, delivered here). They are
 * the fists' arts, so they show and go only with the fists free or in knuckles or boxer's gear ({@link Monks#fists}); they need no
 * words and no free hand ({@link SpellParts#engineBlocked}), and with nothing in hand the bar is given to them as it is to the fist
 * forms ({@code SpellContainerSourceMixin}). The bar, not the class key: J already catches, leaps, ends a palm and readies the stun,
 * and sneak and J throws back, goes Empty Body and readies a Flurry; the bar shows each skill's wait on its slot.
 * <ul>
 * <li><b>Stone Fists</b> (F2): the stance, {@link WayOfForce#STONE_TICKS} ticks.</li>
 * <li><b>Rushing Fists</b> (F3): a dash of {@link #RUSH_LENGTH} blocks along your look, stopping at a wall, and every foe in the
 * path is punched once with your fist's harm.</li>
 * <li><b>Great Palm</b> (F4): pressed once, the palm gathers (up to {@link #PALM_CHARGE} ticks; it waits at full for
 * {@link #PALM_HOLD} before it fades); pressed again, it strikes the foe in front for your fist's harm, from
 * {@link #PALM_LEAST} of it ungathered to all of it gathered, times (1 + {@link #PALM_FORCE} x force), and spends all the force.
 * It winds you (Jaymo's Powers' stamina, {@link PowersCompat#wind}, as Exertion wears it). At full force it breaks a great foe's
 * posture outright ({@link BossPosture}, as a Warlord's Perfect Form does).</li>
 * <li><b>Binding Light</b> (F5): for {@link #BIND_COST} of the force, a mote of light (a magic mote, {@link Fx#mote}: nothing
 * thrown, so it spends no item) flies at the foe you look at and sticks ({@link WayOfForce#bind}).</li>
 * <li><b>Force Sphere</b> (F7): pressed once, it gathers (up to {@link #SPHERE_CHARGE} ticks); pressed again, a beam goes out
 * along your look, through every foe on it to {@link #SPHERE_RANGE} blocks, its harm growing with the gathering. Held past
 * full for {@link #SPHERE_GRACE} ticks it overloads: the beam goes anyway, at full, and {@link #SPHERE_BACKLASH} of its harm
 * comes back on you (and the bar's wait starts as if released). Kingdoms' own beam ({@link Fx#beam}): Powers' beam code is a
 * held stream's (the clash), not a gathered shot's.</li>
 * </ul>
 * A gathering is pressed twice on the bar rather than held, since Spell Engine tells the server nothing of a key held: the first
 * press starts it and delivers nothing (so the wait doesn't start), the second lets it go.
 */
public final class ForceSkills {
	/**
	 * Rushing Fists: the dash's length (blocks), its speed (blocks a tick), how near a foe it punches (blocks), and the longest it
	 * may take (ticks): the pushes take {@code RUSH_LENGTH / RUSH_SPEED} of them, and the rest wait for the body, which reaches the
	 * server a player's ping behind, so the foes at the far end are punched too.
	 */
	static final double RUSH_LENGTH = 6.0, RUSH_SPEED = 1.0, RUSH_REACH = 1.0;
	static final int RUSH_TICKS = 16;
	/** Great Palm: the gathering (ticks), how long it waits gathered before it fades (ticks), its reach (blocks). */
	static final int PALM_CHARGE = 40, PALM_HOLD = 100;
	static final double PALM_REACH = 4.0;
	/** Great Palm: the share of the fist's harm ungathered, what each whole of force multiplies (x(1 + this x force)), the stamina it winds (half-feathers), its shove. */
	static final float PALM_LEAST = 0.5F, PALM_FORCE = 2.0F, PALM_WIND = 6.0F, PALM_SHOVE = 1.2F;
	/** Binding Light: the force it costs, how far it finds a foe (blocks), the mote's speed (blocks a tick) and the longest flight (ticks). */
	static final float BIND_COST = 0.2F;
	static final double BIND_REACH = 16.0, BIND_SPEED = 1.1;
	static final int BIND_FLIGHT = 40;
	/** Force Sphere: the gathering (ticks), how long it may be held full before it overloads (ticks), its range (blocks). */
	static final int SPHERE_CHARGE = 60, SPHERE_GRACE = 10;
	static final double SPHERE_RANGE = 24.0;
	/** Force Sphere: its harm at full (times your attack), the share it keeps ungathered, the beam's reach round its line, the share an overload turns on you. */
	static final float SPHERE_MOST = 3.0F, SPHERE_LEAST = 0.2F, SPHERE_WIDTH = 0.6F, SPHERE_BACKLASH = 0.25F;
	/** Force Sphere: the bar's wait an overload starts (ticks; the spell's own). */
	static final int SPHERE_COOLDOWN = 20 * 20;
	/** The bar's spells: {@code jaymoskingdoms:force_<skill>}. */
	static final String PREFIX = "force_";
	static final String STONE_SKILL = "stone_fists", RUSH_SKILL = "rushing_fists", PALM_SKILL = "great_palm", BIND_SKILL = "binding_light",
		SPHERE_SKILL = "sphere";
	static final List<String> SKILLS = List.of(STONE_SKILL, RUSH_SKILL, PALM_SKILL, BIND_SKILL, SPHERE_SKILL);
	/** The source's name in Spell Engine's list, and the custom delivery every skill names. */
	static final String SOURCE = "jaymoskingdoms_force";
	static final Identifier HANDLER = JaymosKingdoms.id("force_skill");
	/** Stone Fists' grey. */
	static final int STONE = 0x9A9A92;

	/**
	 * A dash under way: in which world, along what, from where, the foes punched, when it gives up (game time), and how far it has
	 * been pushed (the pushes are counted, not the body's place, which the server learns a ping late).
	 */
	private static final class Rush {
		final ServerLevel level;
		final Vec3 dir, from;
		final Set<LivingEntity> hit = new HashSet<>();
		final long until;
		double pushed;
		boolean stopped;

		Rush(ServerLevel level, Vec3 dir, Vec3 from, long until) {
			this.level = level;
			this.dir = dir;
			this.from = from;
			this.until = until;
		}
	}

	/** A gathering: which skill, since when (game time). */
	private record Charge(String skill, long since) {
	}

	/** A binding light in flight: whose, at whom, where it is, when it gives up (game time). */
	private static final class Mote {
		final UUID by;
		final LivingEntity foe;
		Vec3 at;
		final long until;

		Mote(UUID by, LivingEntity foe, Vec3 at, long until) {
			this.by = by;
			this.foe = foe;
			this.at = at;
			this.until = until;
		}
	}

	private static final Map<UUID, Rush> RUSHES = new HashMap<>();
	private static final Map<UUID, Charge> CHARGES = new HashMap<>();
	private static final List<Mote> MOTES = new ArrayList<>();
	/** Whether Spell Engine is here (its classes are only touched then). */
	private static boolean engine;

	private ForceSkills() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ForceSkills::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			RUSHES.remove(handler.player.getUUID());
			CHARGES.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RUSHES.clear();
			CHARGES.clear();
			MOTES.clear();
		});
		if (FabricLoader.getInstance().isModLoaded("spell_engine")) {
			engine = true;
			Hooks.init();
		}
	}

	// ---- the bar ----------------------------------------------------------------------------------------------------------

	/** The skill a spell id stands for ({@code jaymoskingdoms:force_<skill>}), or null. */
	static @Nullable String skillOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(PREFIX)) {
			return null;
		}
		String name = spell.getPath().substring(PREFIX.length());
		return SKILLS.contains(name) ? name : null;
	}

	/** Whether {@code spell} is one of the Way of Force's skills (martial: no words or free hand asked, {@link SpellParts#engineBlocked}). */
	public static boolean ours(@Nullable Identifier spell) {
		return skillOf(spell) != null;
	}

	/** The tree perk that teaches {@code skill}. */
	private static String nodeOf(String skill) {
		return switch (skill) {
			case STONE_SKILL -> WayOfForce.STONE_FISTS;
			case RUSH_SKILL -> WayOfForce.RUSHING_FISTS;
			case PALM_SKILL -> WayOfForce.GREAT_PALM;
			case BIND_SKILL -> WayOfForce.BINDING_LIGHT;
			default -> WayOfForce.FORCE_SPHERE;
		};
	}

	/** The skills on {@code player}'s bar (both sides): each one learned, while the fists are free (or in knuckles or boxer's gear). */
	public static List<String> spells(Player player) {
		List<String> out = new ArrayList<>();
		if (!WayOfForce.onRoad(player) || !Monks.fists(player.getMainHandItem())) {
			return out;
		}
		for (String skill : SKILLS) {
			if (WayOfForce.has(player, nodeOf(skill))) {
				out.add(JaymosKingdoms.MOD_ID + ":" + PREFIX + skill);
			}
		}
		return out;
	}

	/** Casts {@code skill}: false when it can't go, or only begins to gather (the bar's wait doesn't start). */
	static boolean cast(ServerPlayer monk, String skill) {
		if (!WayOfForce.has(monk, nodeOf(skill)) || !monk.isAlive() || !(monk.level() instanceof ServerLevel level)) {
			return false;
		}
		if (!Monks.fists(monk.getMainHandItem())) {
			monk.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.force.fists"));
			return false;
		}
		return switch (skill) {
			case STONE_SKILL -> stoneFists(level, monk);
			case RUSH_SKILL -> rush(level, monk);
			case PALM_SKILL -> gather(level, monk, PALM_SKILL);
			case BIND_SKILL -> bindingLight(level, monk);
			default -> gather(level, monk, SPHERE_SKILL);
		};
	}

	// ---- Stone Fists -------------------------------------------------------------------------------------------------------

	private static boolean stoneFists(ServerLevel level, ServerPlayer monk) {
		WayOfForce.stoneFists(monk);
		Fx.ring(level, monk.position().add(0.0, 0.1, 0.0), 1.3F, STONE);
		level.sendParticles(ParticleTypes.CRIT, monk.getX(), monk.getY(1.0), monk.getZ(), 10, 0.35, 0.3, 0.35, 0.05);
		level.playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.STONE_PLACE, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.4F, 1.4F);
		return true;
	}

	// ---- Rushing Fists -----------------------------------------------------------------------------------------------------

	private static boolean rush(ServerLevel level, ServerPlayer monk) {
		if (RUSHES.containsKey(monk.getUUID()) || monk.isPassenger()) {
			return false;
		}
		Vec3 look = monk.getLookAngle();
		if (monk.onGround() && look.y < 0.0) {
			// on the ground, a look down runs along it rather than into it
			look = new Vec3(look.x, 0.0, look.z);
		}
		if (look.lengthSqr() < 1.0E-4) {
			ArtKeys.refuse(monk, "no_room");
			return false;
		}
		look = look.normalize();
		if (!level.noCollision(monk, monk.getBoundingBox().move(look.scale(RUSH_SPEED)))) {
			ArtKeys.refuse(monk, "no_room");
			return false;
		}
		RUSHES.put(monk.getUUID(), new Rush(level, look, monk.position(), level.getGameTime() + RUSH_TICKS));
		Fx.wave(level, monk.position().add(0.0, 0.9, 0.0), look, 2.0, 1.2F, WayOfForce.COLOUR, 8);
		level.playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.8F, 1.1F);
		return true;
	}

	/**
	 * One tick of a dash: false when it's over. The body is moved by its own client (pushes, as every dash and leap here is), so it
	 * never passes a wall and the server sees nothing out of the way; each tick's push is counted, and when they come to the length
	 * the body is stopped at once, whatever the ping. The dash then waits, punching, until the server sees the body arrive.
	 */
	private static boolean rushing(ServerPlayer monk, Rush rush) {
		if (monk.level() != rush.level) {
			// gone through a portal mid-dash: it ends there
			return false;
		}
		ServerLevel level = rush.level;
		double came = monk.position().subtract(rush.from).dot(rush.dir);
		// the punches first: every foe near the body now, once each
		for (LivingEntity foe : CombatArts.foes(level, monk, monk.getBoundingBox().inflate(RUSH_REACH))) {
			if (rush.hit.add(foe) && WayOfForce.fistBlow(level, monk, foe, WayOfForce.attack(monk))) {
				monk.swing(rush.hit.size() % 2 == 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				WayOfForce.gain(monk, WayOfForce.GAIN_MOVE);
				Vec3 at = foe.getBoundingBox().getCenter();
				level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.25, 0.3, 0.25, 0.2);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.9F, 1.1F);
			}
		}
		double left = RUSH_LENGTH - rush.pushed;
		monk.fallDistance = 0.0F;
		boolean over = !monk.isAlive() || level.getGameTime() >= rush.until || HeldFast.locked(monk);
		if ((over || left <= 0.05) && !rush.stopped) {
			// the stop, a tick after the last push, so the body doesn't slide (or fly) on past the length
			rush.stopped = true;
			NightGifts.push(monk, new Vec3(0.0, Math.min(0.0, monk.getDeltaMovement().y), 0.0));
		}
		if (over) {
			return false;
		}
		if (left <= 0.05) {
			// pushed the whole way: on until the body is seen to arrive, punching what it passes
			return came < rush.pushed - RUSH_REACH;
		}
		double step = Math.min(RUSH_SPEED, left);
		// where the pushes have put the body by now (the server's own place for it is a ping behind)
		Vec3 ahead = rush.from.add(rush.dir.scale(rush.pushed));
		if (!level.noCollision(monk, monk.getBoundingBox().move(ahead.subtract(monk.position())).move(rush.dir.scale(step)))) {
			// a wall: the dash stops short of it
			NightGifts.push(monk, Vec3.ZERO);
			return false;
		}
		rush.pushed += step;
		NightGifts.push(monk, rush.dir.scale(step));
		if (level.getGameTime() % 2 == 0) {
			level.sendParticles(Fx.mote(WayOfForce.COLOUR, 0.5F), monk.getX(), monk.getY(0.6), monk.getZ(), 3, 0.2, 0.3, 0.2, 0.0);
		}
		return true;
	}

	// ---- the gatherings: Great Palm, Force Sphere -------------------------------------------------------------------------

	/** The first press begins {@code skill}'s gathering (false: no wait yet); the second lets it go. */
	private static boolean gather(ServerLevel level, ServerPlayer monk, String skill) {
		Charge charge = CHARGES.get(monk.getUUID());
		long now = level.getGameTime();
		if (charge != null && charge.skill.equals(skill)) {
			CHARGES.remove(monk.getUUID());
			float share = Math.min(1.0F, (now - charge.since) / (float) (skill.equals(PALM_SKILL) ? PALM_CHARGE : SPHERE_CHARGE));
			return skill.equals(PALM_SKILL) ? palm(level, monk, share) : sphere(level, monk, share, false);
		}
		// a press of the other one while gathering lets the first go to nothing
		CHARGES.put(monk.getUUID(), new Charge(skill, now));
		monk.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.force.gather." + skill));
		level.playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.5F, 1.6F);
		return false;
	}

	/** One tick of a gathering: false when it's over (faded, or overloaded and gone off). */
	private static boolean gathering(ServerPlayer monk, Charge charge) {
		ServerLevel level = monk.level();
		long held = level.getGameTime() - charge.since;
		boolean palm = charge.skill.equals(PALM_SKILL);
		if (!monk.isAlive() || !Monks.fists(monk.getMainHandItem()) || HeldFast.locked(monk)) {
			return false;
		}
		if (palm && held > PALM_CHARGE + PALM_HOLD) {
			monk.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.force.faded"));
			return false;
		}
		if (!palm && held > SPHERE_CHARGE + SPHERE_GRACE) {
			sphere(level, monk, 1.0F, true);
			if (engine) {
				Hooks.cooldown(monk, JaymosKingdoms.MOD_ID + ":" + PREFIX + SPHERE_SKILL, SPHERE_COOLDOWN);
			}
			return false;
		}
		float share = Math.min(1.0F, held / (float) (palm ? PALM_CHARGE : SPHERE_CHARGE));
		if (held % 4 == 0) {
			Vec3 hands = monk.getEyePosition().add(monk.getLookAngle().scale(0.6)).add(0.0, -0.4, 0.0);
			Fx.orb(level, hands, 0.15F + 0.35F * share, palm ? WayOfForce.COLOUR : WayOfForce.LIGHT, 6);
		}
		if (!palm && held >= SPHERE_CHARGE && held % 3 == 0) {
			// full: it strains to go
			level.playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.8F, 1.8F);
		} else if (held == (palm ? PALM_CHARGE : SPHERE_CHARGE)) {
			level.playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.2F);
		}
		return true;
	}

	/** The Great Palm let go, {@code share} gathered: false (no wait) with no foe before you. */
	private static boolean palm(ServerLevel level, ServerPlayer monk, float share) {
		LivingEntity foe = ArtKeys.sight(monk, PALM_REACH, e -> !ArtKeys.mine(monk, e));
		if (foe == null) {
			ArtKeys.refuse(monk, "no_foe_near");
			return false;
		}
		float force = WayOfForce.spendAll(monk);
		float harm = WayOfForce.attack(monk) * (PALM_LEAST + (1.0F - PALM_LEAST) * share) * (1.0F + PALM_FORCE * force);
		monk.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		boolean landed = WayOfForce.fistBlow(level, monk, foe, harm);
		if (landed && foe.isAlive() && !Legendary.boss(foe)) {
			foe.knockback(PALM_SHOVE * (0.5F + share), monk.getX() - foe.getX(), monk.getZ() - foe.getZ(), monk.damageSources().playerAttack(monk), harm);
			foe.needsSync = true;
		}
		if (landed && force >= 0.999F && BossPosture.applies(foe)) {
			// full force: the great foe's posture breaks at once
			BossPosture.wear(level, foe, BossPosture.max(foe));
		}
		PowersCompat.wind(monk, PALM_WIND);
		Vec3 at = foe.getBoundingBox().getCenter();
		Fx.blast(level, at, 0.8F + 0.8F * force, force >= 0.999F ? WayOfForce.LIGHT : WayOfForce.COLOUR);
		PowersCompat.shake(monk, 0.3F + 0.4F * force);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.3F + 0.3F * force, 1.5F);
		return true;
	}

	/** The Force Sphere let go ({@code share} gathered), or gone off by itself ({@code overload}): a beam along the look. */
	private static boolean sphere(ServerLevel level, ServerPlayer monk, float share, boolean overload) {
		Vec3 from = monk.getEyePosition().add(monk.getLookAngle().scale(0.6)).add(0.0, -0.3, 0.0);
		Vec3 far = from.add(monk.getLookAngle().scale(SPHERE_RANGE));
		HitResult wall = level.clip(new ClipContext(from, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, monk));
		Vec3 to = wall.getType() == HitResult.Type.MISS ? far : wall.getLocation();
		float harm = WayOfForce.attack(monk) * SPHERE_MOST * Math.max(SPHERE_LEAST, share);
		AABB span = new AABB(from, to).inflate(SPHERE_WIDTH + 1.0);
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, span, e -> e != monk && e.isAlive() && !e.isSpectator()
			&& !ArtKeys.mine(monk, e))) {
			if (foe.getBoundingBox().inflate(SPHERE_WIDTH).clip(from, to).isEmpty() && !foe.getBoundingBox().inflate(SPHERE_WIDTH).contains(from)) {
				continue;
			}
			if (WayOfForce.magicBlow(level, monk, foe, harm)) {
				WayOfForce.gain(monk, WayOfForce.GAIN_MOVE);
			}
		}
		Fx.beam(level, from, to, 0.2F + 0.4F * Math.max(SPHERE_LEAST, share), WayOfForce.LIGHT, 10);
		Fx.blast(level, to, 0.5F + 0.6F * share, WayOfForce.LIGHT);
		monk.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.0F, 1.8F);
		level.playSound(null, to.x, to.y, to.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.3F + 0.3F * share, 1.6F);
		if (overload) {
			// too long held: it tears out of the hands
			monk.hurtServer(level, monk.damageSources().magic(), harm * SPHERE_BACKLASH);
			Fx.blast(level, from, 0.9F, WayOfForce.LIGHT);
			monk.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.force.overload"));
		}
		return true;
	}

	// ---- Binding Light -----------------------------------------------------------------------------------------------------

	private static boolean bindingLight(ServerLevel level, ServerPlayer monk) {
		LivingEntity foe = ArtKeys.sight(monk, BIND_REACH, e -> !ArtKeys.mine(monk, e));
		if (foe == null) {
			ArtKeys.refuse(monk, "no_foe");
			return false;
		}
		if (!WayOfForce.spend(monk, BIND_COST)) {
			monk.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.force.low"));
			return false;
		}
		Vec3 hands = monk.getEyePosition().add(monk.getLookAngle().scale(0.6)).add(0.0, -0.3, 0.0);
		MOTES.add(new Mote(monk.getUUID(), foe, hands, level.getGameTime() + BIND_FLIGHT));
		monk.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.8F);
		return true;
	}

	/** One tick of a mote's flight: false when it has stuck or gone out. */
	private static boolean flying(MinecraftServer server, Mote mote) {
		LivingEntity foe = mote.foe;
		if (!foe.isAlive() || foe.isRemoved() || !(foe.level() instanceof ServerLevel level) || level.getGameTime() > mote.until) {
			return false;
		}
		Vec3 aim = foe.getBoundingBox().getCenter().subtract(mote.at);
		double d = aim.length();
		ServerPlayer by = server.getPlayerList().getPlayer(mote.by);
		if (d <= BIND_SPEED) {
			if (by != null && by.level() == level) {
				WayOfForce.bind(level, by, foe);
			}
			return false;
		}
		Vec3 next = mote.at.add(aim.scale(BIND_SPEED / d));
		if (level.clip(new ClipContext(mote.at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, foe)).getType() != HitResult.Type.MISS) {
			// it went out against a wall
			level.sendParticles(Fx.mote(WayOfForce.LIGHT, 0.6F), mote.at.x, mote.at.y, mote.at.z, 4, 0.1, 0.1, 0.1, 0.02);
			return false;
		}
		for (int i = 0; i < 3; i++) {
			Vec3 p = mote.at.add(next.subtract(mote.at).scale(i / 3.0));
			level.sendParticles(Fx.mote(WayOfForce.LIGHT, 0.7F), p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		mote.at = next;
		return true;
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!RUSHES.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Rush>> it = RUSHES.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Rush> e = it.next();
				ServerPlayer monk = server.getPlayerList().getPlayer(e.getKey());
				if (monk == null || !rushing(monk, e.getValue())) {
					it.remove();
				}
			}
		}
		if (!CHARGES.isEmpty()) {
			for (Map.Entry<UUID, Charge> e : List.copyOf(CHARGES.entrySet())) {
				ServerPlayer monk = server.getPlayerList().getPlayer(e.getKey());
				if (monk == null || !gathering(monk, e.getValue())) {
					CHARGES.remove(e.getKey(), e.getValue());
				}
			}
		}
		if (!MOTES.isEmpty()) {
			MOTES.removeIf(mote -> !flying(server, mote));
		}
	}

	/** Kept apart so Spell Engine's classes load only when it's there. */
	private static final class Hooks {
		static void init() {
			net.spell_engine.internals.container.SpellContainerSource.addSource(new net.spell_engine.internals.container.SpellContainerSource.Entry(SOURCE,
				(player, name) -> {
					List<String> spells = spells(player);
					return spells.isEmpty() ? List.of() : List.of(new net.spell_engine.internals.container.SpellContainerSource.SourcedContainer(name, null,
						new net.spell_engine.api.spell.container.SpellContainer(net.spell_engine.api.spell.container.SpellContainer.ContentType.NONE, "", "", "", 0,
							spells, 0)));
				}, ForceSkills::spells), net.spell_engine.internals.container.SpellContainerSource.MAIN_HAND.name());
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(HANDLER, (level, spell, caster, targets, context, position) -> {
				String skill = skillOf(spell.unwrapKey().map(key -> key.identifier()).orElse(null));
				return skill != null && caster instanceof ServerPlayer player && cast(player, skill);
			});
		}

		/** Starts {@code spell}'s wait on {@code player}'s bar for {@code ticks}, as a cast would (an overload goes off with no cast). */
		static void cooldown(ServerPlayer player, String spell, int ticks) {
			try {
				net.spell_engine.api.spell.registry.SpellRegistry.from(player.level()).get(Identifier.parse(spell)).ifPresent(holder ->
					((net.spell_engine.internals.casting.SpellCaster.Player) player).getCooldownManager().set(holder, ticks));
			} catch (RuntimeException | LinkageError e) {
				JaymosKingdoms.LOGGER.debug("Couldn't start the Force Sphere's wait on the bar", e);
			}
		}
	}
}
