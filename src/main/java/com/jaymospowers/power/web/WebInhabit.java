package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Soundscape;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

/**
 * A roaming symbiote (see {@link WebSymbioteBlob}) with no web slinger or risen body about makes do with a mob near
 * (only some will do: see {@link #takeable}): a cow, a sheep, a zombie, a skeleton. It pours over it, and the mob wears the black suit over its own body for a while.
 * Nothing living can keep it: a peaceful host is spat out as inadequate after {@code CALM_MIN}-{@code CALM_MAX} ticks
 * (the mob reels, but lives), and the symbiote drops off to look again. A hostile mob keeps it longer
 * ({@code HOSTILE_MIN}-{@code HOSTILE_MAX}): stronger, faster, lashing with tendrils at everything near (as a behemoth
 * does), but unfit for it, so it wastes away ({@code DECAY} × {@code FOREIGN_HOST_DPS_MULT} of its health a second) and
 * dies long before the end; a peaceful host wastes too, at half that, and is spat out alive. Whenever a
 * host dies, the symbiote drops out where it fell.
 * <p>
 * The red strain ({@link WebSymbioteStrains#KIND}) treats every host as a hostile one: a cow or a villager it takes
 * lashes at everything near, wastes away and dies in it; it is never spat out early. The strain goes back out with it.
 */
public final class WebInhabit {
	/** An inhabited host's heartbeat: steady, but never quite the same beat twice. */
	static final Soundscape.Layer HEARTBEAT = Soundscape.Layer.of(0.5F, 0.7F, 0.75F, 0.85F, SoundEvents.WARDEN_HEARTBEAT);

	// ---- tuning ----
	/** How long a peaceful mob holds it before it's rejected, and a hostile one before it dies (ticks). */
	static final int CALM_MIN = 400, CALM_MAX = 800, HOSTILE_MIN = 1200, HOSTILE_MAX = 1800;
	/** The black and the white look for a web slinger to go to every {@code SEEK_EVERY} ticks, this far (blocks). */
	static final int SEEK_EVERY = 40;
	static final double SEEK_RANGE = 16.0;
	/** A hostile host: extra health, melee damage, speed (share), knockback resistance. */
	static final double HEALTH_BONUS = 20.0, DAMAGE_BONUS = 4.0, SPEED_BONUS = 0.25, KNOCKBACK_RESIST = 0.4;
	/** A hostile host wastes away: this share of its max health every second, more as it nears its end (up to x3). */
	static final float DECAY = 0.012F;
	/**
	 * A host that isn't a web slinger (every mob it takes) suffers it far worse: its wasting is this many times
	 * {@code DECAY} (a hostile host now burns out in about 20 s, not 60-90). A peaceful one wastes too, at
	 * {@code CALM_DECAY_SHARE} of that, without the speed-up at the end: it's spat out badly hurt, but alive. A web
	 * slinger bonded to it is never hurt by this (their numbers are their own, in {@link WebSymbiote}).
	 */
	static final float FOREIGN_HOST_DPS_MULT = 3.5F, CALM_DECAY_SHARE = 0.5F;
	/** A rejected host reels this long (ticks). */
	static final int REJECT_REEL = 100;

	/** When the symbiote leaves (game time): rejected or dead by then. Saved, synced (clients draw the suit over it). */
	public static final AttachmentType<Long> HOST = AttachmentRegistry.create(JaymosPowers.id("web_inhabited"),
		builder -> builder.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));

	private static final Set<Mob> HOSTS = Collections.newSetFromMap(new WeakHashMap<>());

	/**
	 * Andy (2026-12-11, a villager and a pillager the symbiote had taken, each standing in one spot until he left): "when
	 * the symbiotes infest something they seem to get stuck". It's the symbiote driving the body now, so a host never stands
	 * idle: checked every {@code STILL_CHECK} ticks, a host that has gone less than {@code STILL_MOVE} blocks in
	 * {@code STILL_CHECKS} checks in a row with nothing to fight is walked off somewhere new ({@code ROAM_REACH} blocks out,
	 * looking), and one wedged with a path it can't follow (or a goal it can't finish, like a crossbow drawn at no one) has
	 * its path dropped and is shoved loose with a hop.
	 */
	static final int STILL_CHECK = 20, STILL_CHECKS = 4, ROAM_REACH = 14, ROAM_RISE = 5;
	static final double STILL_MOVE = 0.6, ROAM_SPEED = 1.0, HOP_PUSH = 0.25, HOP_UP = 0.42;
	/** Per host: where it was at the last check, and how many checks in a row it has barely moved. */
	private static final java.util.Map<Mob, double[]> STILL = new WeakHashMap<>();

	private WebInhabit() {
	}

	public static boolean isHost(Entity entity) {
		return entity.hasAttached(HOST);
	}

	/** Inhabited by a hostile mob (or any mob, by the red one): it lashes with tendrils (clients draw them). */
	public static boolean lashing(Entity entity) {
		return isHost(entity) && fierce(entity);
	}

	/** A host that fights in it: a hostile mob, anything the red one has taken, or anybody the Reef King's black has. */
	static boolean fierce(Entity host) {
		return host instanceof Enemy || WebSymbioteStrains.of(host) == WebSymbioteStrain.RED || Taken.is(host);
	}

	/**
	 * A mob it could take: villagers, farm & companion animals (cow, chicken, sheep, pig, wolf, cat, parrot) or a
	 * humanoid hostile (zombies of every kind, skeletons, illagers, witches, piglins). Villagers and animals are always
	 * rejected in the end (unless taken by the red strain). Not one taken already, and not a risen player (behemoth).
	 */
	static boolean takeable(Entity entity) {
		if (!(entity instanceof Mob mob) || !mob.isAlive() || isHost(mob) || WebBehemoth.isHost(mob) || KitchenCompat.isZombiePlayer(mob)) {
			return false;
		}
		return mob instanceof net.minecraft.world.entity.npc.villager.AbstractVillager || mob instanceof net.minecraft.world.entity.animal.cow.Cow || mob instanceof net.minecraft.world.entity.animal.chicken.Chicken
			|| mob instanceof net.minecraft.world.entity.animal.sheep.Sheep || mob instanceof net.minecraft.world.entity.animal.pig.Pig
			|| mob instanceof net.minecraft.world.entity.animal.wolf.Wolf || mob instanceof net.minecraft.world.entity.animal.feline.Cat
			|| mob instanceof net.minecraft.world.entity.animal.parrot.Parrot
			|| mob instanceof net.minecraft.world.entity.monster.zombie.Zombie || mob instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton
			|| mob instanceof net.minecraft.world.entity.monster.illager.AbstractIllager || mob instanceof net.minecraft.world.entity.monster.Witch
			|| mob instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin;
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && isHost(mob)) {
				HOSTS.add(mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				HOSTS.remove(mob);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (Mob host : new ArrayList<>(HOSTS)) {
				if (host.isRemoved() || !host.isAlive() || !(host.level() instanceof ServerLevel)) {
					HOSTS.remove(host);
				} else {
					tick(host);
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (isHost(entity) && entity.level() instanceof ServerLevel level && (WebHive.spawned(entity) || entity.hasAttached(ShellNether.JARRED))) {
				// a hive's own sinks back into its stone, and what came out of the Master of the Abyss's jar burns up: no loose symbiote
				entity.removeAttached(HOST);
				WebSymbioteStrains.oddUnmark(entity);
				level.sendParticles(ParticleTypes.SQUID_INK, entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(), 30, 0.4, 0.4, 0.4, 0.06);
				return;
			}
			if (isHost(entity) && entity.level() instanceof ServerLevel level) {
				if (entity instanceof Mob mob) {
					WebRedHunt.end(level, mob);
				}
				// (killed by a rival symbiote: the winner absorbs it, nothing crawls out: WebAbsorb)
				LivingEntity winner = WebAbsorb.winner(entity, source);
				WebSymbioteStrain strain = WebSymbioteStrains.of(entity);
				entity.removeAttached(HOST);
				WebSymbioteStrains.oddUnmark(entity);
				if (winner != null) {
					WebAbsorb.stream(level, entity.getBoundingBox().getCenter(), winner, strain, (float)WebSymbioteBlob.MAX_HEALTH);
					return;
				}
				// (out comes the same strain it went in as)
				WebSymbioteStrains.mark(WebSymbioteBlob.release(level, entity.position()), strain).spurn(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HOSTS.clear());
	}

	/** It pours itself over {@code mob}. */
	static void inhabit(ServerLevel level, Mob mob) {
		inhabit(level, mob, WebSymbioteStrain.BLACK);
	}

	/** A symbiote of {@code strain} pours itself over {@code mob} (the red one makes a fighter of anything). */
	static void inhabit(ServerLevel level, Mob mob, WebSymbioteStrain strain) {
		WebSymbioteStrains.mark(mob, strain);
		boolean hostile = fierce(mob);
		long now = level.getGameTime();
		int stay = hostile ? HOSTILE_MIN + mob.getRandom().nextInt(HOSTILE_MAX - HOSTILE_MIN + 1)
			: CALM_MIN + mob.getRandom().nextInt(CALM_MAX - CALM_MIN + 1);
		mob.setAttached(HOST, now + stay);
		WebSymbioteStrains.oddMark(mob, strain);
		if (hostile) {
			boost(mob, Attributes.MAX_HEALTH, "inhabit_health", HEALTH_BONUS, AttributeModifier.Operation.ADD_VALUE);
			boost(mob, Attributes.ATTACK_DAMAGE, "inhabit_damage", DAMAGE_BONUS, AttributeModifier.Operation.ADD_VALUE);
			boost(mob, Attributes.MOVEMENT_SPEED, "inhabit_speed", SPEED_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
			boost(mob, Attributes.KNOCKBACK_RESISTANCE, "inhabit_knockback", KNOCKBACK_RESIST, AttributeModifier.Operation.ADD_VALUE);
			mob.setHealth(mob.getMaxHealth());
		}
		mob.setPersistenceRequired();
		HOSTS.add(mob);
		Vec3 at = mob.position();
		double h = mob.getBbHeight();
		level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + h * 0.5, at.z, 40, mob.getBbWidth() * 0.5, h * 0.4, mob.getBbWidth() * 0.5, 0.08);
		level.sendParticles(WebSymbioteStrains.dust(mob, 1.6F), at.x, at.y + h * 0.5, at.z, 30, mob.getBbWidth() * 0.5, h * 0.4, mob.getBbWidth() * 0.5, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.HOSTILE, 1.3F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.2F, 0.4F);
		if (hostile) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_ROAR, SoundSource.HOSTILE, 1.0F, 1.3F);
		}
	}

	private static void boost(Mob mob, Holder<Attribute> attribute, String id, double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.addOrReplacePermanentModifier(new AttributeModifier(JaymosPowers.id(id), amount, operation));
		}
	}

	private static void unboost(Mob mob, Holder<Attribute> attribute, String id) {
		AttributeInstance instance = mob.getAttribute(attribute);
		if (instance != null) {
			instance.removeModifier(JaymosPowers.id(id));
		}
	}

	private static void tick(Mob host) {
		if (com.jaymospowers.core.finisher.Finishers.targeted(host) || com.jaymospowers.core.wounds.MobExecutions.busy(host)) {
			// (somebody has hold of them, to tear it off or to end them: neither wasting nor fighting till that's over)
			return;
		}
		ServerLevel level = (ServerLevel)host.level();
		long now = level.getGameTime();
		long until = host.getAttachedOrElse(HOST, now);
		// (a hive's own, near it: kept whole, never wasting: WebHive)
		// (nor one the Reef King's black has taken: it keeps them for him, Taken; nor the killer out of the crypt, ShellTomb)
		boolean hive = WebHive.kept(level, host) || WebHiveBoss.is(host) || Taken.is(host) || host.hasAttached(ShellTomb.KILLER) || host.hasAttached(ShellNether.JARRED);
		// (inhabited, its off hand is the symbiote's: a shield or whatever else it held there falls, WebSymbiote#freeOffHand)
		if (!host.getOffhandItem().isEmpty()) {
			net.minecraft.world.item.ItemStack held = host.getOffhandItem();
			host.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, net.minecraft.world.item.ItemStack.EMPTY);
			host.spawnAtLocation(level, held);
		}
		if (hive && host.tickCount % 20 == 0) {
			until = now + HOSTILE_MIN;
			host.setAttached(HOST, until);
		}
		if (fierce(host)) {
			// lashing at everything near (the black only for its needs, WebBehemoth#needs), and wasting away, faster toward the end
			// (and, as it weakens, the frenzy, the roar and the Shroud: WebBehemoth#HURT_HASTE)
			if (host.tickCount % 20 == 0 && (host.getTarget() == null || !host.getTarget().isAlive())) {
				// a rival symbiote near: it goes for it when it has nothing else to fight (WebSymbioteVault#rivalNear)
				LivingEntity rival = WebSymbioteVault.rivalNear(level, host);
				if (rival != null) {
					host.setTarget(rival);
				}
			}
			WebBehemoth.lash(level, host, now);
			WebBehemoth.fury(level, host, host.getTarget(), now);
			// (stuck short of what it's after, up a ledge or over a wall: it hauls itself over, WebSymbioteVault)
			WebSymbioteVault.chase(level, host, host.getTarget());
			boolean hunting = false;
			if (WebSymbioteStrains.of(host) == WebSymbioteStrain.RED && humanoid(host) && !WebHiveBoss.is(host)) {
				// the red one in a humanoid hunts all it can find (WebRedHunt), and wastes slower while it does
				WebRedHunt.tick(level, host);
				hunting = WebRedHunt.hunting(host);
				if (hunting && host.tickCount % 20 == 0) {
					// its time runs at the same slower pace while it hunts (once a second: the end time is synced)
					host.setAttached(HOST, host.getAttachedOrElse(HOST, until) + Math.round(20 * (1.0F - WebRedHunt.HUNT_DECAY_SHARE)));
				}
				until = host.getAttachedOrElse(HOST, until);
			}
			if (now >= until) {
				if (webUser(host)) {
					// a host made for it lives through it: it's let go, not killed
					reject(level, host);
				} else {
					host.kill(level);
				}
				return;
			}
			if (host.tickCount % 20 == 0 && !webUser(host) && !hive) {
				long left = until - now;
				float urgency = 1.0F + 2.0F * (1.0F - Math.min(1.0F, left / (float)HOSTILE_MIN));
				waste(level, host, host.getMaxHealth() * DECAY * FOREIGN_HOST_DPS_MULT * urgency
					* (hunting ? WebRedHunt.HUNT_DECAY_SHARE : 1.0F));
			}
		} else if (now >= until) {
			reject(level, host);
			return;
		} else if (host.tickCount % 20 == 0 && !webUser(host)) {
			// it isn't made for this either: it wastes as it waits to be spat out
			waste(level, host, host.getMaxHealth() * DECAY * FOREIGN_HOST_DPS_MULT * CALM_DECAY_SHARE);
		}
		if (WebSymbioteStrains.of(host) != WebSymbioteStrain.RED && !webUser(host) && !hive && host.tickCount % SEEK_EVERY == 0 && webHostNear(level, host)) {
			// the black (and the white) only make do with a mob: a web slinger near with no symbiote of their own is the host
			// it wants, and it drops off to go to them (WebSymbioteBlob goes for a web slinger first)
			reject(level, host);
			return;
		}
		unstick(level, host);
		if (host.getRandom().nextInt(5) == 0) {
			level.sendParticles(WebSymbioteStrains.dust(host, 0.9F), host.getX(), host.getY() + host.getBbHeight() * 0.5, host.getZ(), 1,
				host.getBbWidth() * 0.4, host.getBbHeight() * 0.3, host.getBbWidth() * 0.4, 0.0);
		}
		if (Soundscape.due(host, "symbiote.inhabit", 85, 115)) {
			Soundscape.play(level, host.position(), SoundSource.HOSTILE, HEARTBEAT);
		}
	}

	/** Keeps a host from standing stuck in one spot (see {@link #STILL_CHECK}). */
	private static void unstick(ServerLevel level, Mob host) {
		if (host.tickCount % STILL_CHECK != 0 || WebSymbioteVault.flying(host)) {
			// (mid-haul to what it's after: WebSymbioteVault has it; if no haul can get it there, this still walks it off)
			return;
		}
		double[] was = STILL.computeIfAbsent(host, h -> new double[] {h.getX(), h.getY(), h.getZ(), 0.0});
		double moved = host.position().distanceTo(new Vec3(was[0], was[1], was[2]));
		was[0] = host.getX();
		was[1] = host.getY();
		was[2] = host.getZ();
		LivingEntity target = host.getTarget();
		boolean fighting = target != null && target.isAlive() && target.distanceTo(host) < 3.0;
		if (moved >= STILL_MOVE || fighting || WebRedHunt.hunting(host) || host.isPassenger() || host.isLeashed() || host.isSleeping()) {
			was[3] = 0.0;
			return;
		}
		if (++was[3] < STILL_CHECKS) {
			return;
		}
		was[3] = 0.0;
		if (host.onGround() && !host.getNavigation().isDone()) {
			// wedged: a path it isn't getting anywhere on (or a goal holding it, waiting on that path): let go and shake loose
			host.getNavigation().stop();
			float angle = host.getRandom().nextFloat() * net.minecraft.util.Mth.TWO_PI;
			host.setDeltaMovement(host.getDeltaMovement().add(net.minecraft.util.Mth.cos(angle) * HOP_PUSH, HOP_UP, net.minecraft.util.Mth.sin(angle) * HOP_PUSH));
			host.needsSync = true;
		}
		if (!(host instanceof net.minecraft.world.entity.PathfinderMob walker)) {
			return;
		}
		Vec3 to = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPos(walker, ROAM_REACH, ROAM_RISE);
		if (to == null) {
			return;
		}
		// (a villager walks where its brain says: tell its brain too)
		if (host.getBrain().checkMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
			net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED)) {
			host.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET,
				new net.minecraft.world.entity.ai.memory.WalkTarget(to, (float)ROAM_SPEED * 0.6F, 1));
		}
		host.getNavigation().moveTo(to.x, to.y, to.z, ROAM_SPEED);
	}

	/**
	 * The host wasting away by {@code amount} health. Andy (2026-12-07): "when it inhabits an npc it should still take
	 * passive damage, but it shouldnt be reacting to it every tick, and instead continue its hunt." So it isn't a hit: no
	 * flinch, no hurt sound, no one to blame (a villager's brain panics at being hurt and runs, MCA's for as long as the
	 * one who hurt it is near). Only the wasting that ends it is dealt as damage, so it dies as it always has (and the
	 * symbiote drops out where it fell).
	 */
	private static void waste(ServerLevel level, Mob host, float amount) {
		if (host.getHealth() - amount > 0.5F) {
			host.setHealth(host.getHealth() - amount);
		} else {
			host.hurtServer(level, level.damageSources().magic(), amount);
		}
	}

	/**
	 * (Andy, 2026-11-25: "the symbiote should sap health from its host unless it is a player or web using npc".) Gifted
	 * folk with the Web (com.jaymospowers.core.gifted.Gifted) are made for it: it never wastes them, and at the end it
	 * lets them go alive.
	 */
	public static boolean webUser(Mob host) {
		return "web".equals(com.jaymospowers.core.gifted.Gifted.power(host));
	}

	/** A web slinger within {@code SEEK_RANGE} without a symbiote of their own. */
	private static boolean webHostNear(ServerLevel level, Mob host) {
		return !level.getEntitiesOfClass(net.minecraft.world.entity.player.Player.class, host.getBoundingBox().inflate(SEEK_RANGE),
			p -> p.isAlive() && !p.isSpectator() && com.jaymospowers.core.Powers.has(p, WebPower.INSTANCE) && !WebSymbiote.state(p).bonded()).isEmpty();
	}

	/** A two-legged one (a villager, a zombie, a skeleton, an illager, a witch, a piglin): it fights in the strain's own body. */
	public static boolean humanoid(Entity entity) {
		return entity instanceof net.minecraft.world.entity.npc.villager.AbstractVillager || entity instanceof net.minecraft.world.entity.monster.zombie.Zombie
			|| entity instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton || entity instanceof net.minecraft.world.entity.monster.illager.AbstractIllager
			|| entity instanceof net.minecraft.world.entity.monster.Witch || entity instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin;
	}

	/** A cleansed hive's crawler or brute: the symbiote goes out of it and into nothing, and it's a plain beast again. */
	static void loosen(ServerLevel level, Mob host) {
		host.removeAttached(HOST);
		host.removeAttached(WebSymbioteStrains.KIND);
		WebSymbioteStrains.oddUnmark(host);
		HOSTS.remove(host);
		// (and the strength it lent goes with it)
		unboost(host, Attributes.MAX_HEALTH, "inhabit_health");
		unboost(host, Attributes.ATTACK_DAMAGE, "inhabit_damage");
		unboost(host, Attributes.MOVEMENT_SPEED, "inhabit_speed");
		unboost(host, Attributes.KNOCKBACK_RESISTANCE, "inhabit_knockback");
		host.setHealth(Math.min(host.getHealth(), host.getMaxHealth()));
		host.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, REJECT_REEL, 1));
		level.sendParticles(MagicFx.LIGHT, host.getX(), host.getY() + host.getBbHeight() * 0.5, host.getZ(), 12, 0.4, 0.4, 0.4, 0.02);
	}

	/** Not good enough: it spits the mob out (reeling, but alive) and drops off to look again. */
	static void reject(ServerLevel level, Mob host) {
		WebSymbioteStrain strain = WebSymbioteStrains.of(host);
		host.removeAttached(HOST);
		host.removeAttached(WebSymbioteStrains.KIND);
		WebRedHunt.end(level, host);
		WebSymbioteStrains.oddUnmark(host);
		host.removeAttached(WebBehemoth.STRIKE);
		host.removeAttached(WebBehemoth.SLAM);
		HOSTS.remove(host);
		host.addEffect(new MobEffectInstance(MobEffects.NAUSEA, REJECT_REEL, 0));
		host.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, REJECT_REEL, 1));
		host.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, REJECT_REEL, 0));
		WebSymbioteStrains.mark(WebSymbioteBlob.release(level, host.position()), strain).spurn(host);
	}

	/** Pulled off {@code host} whole, by somebody: the host is as they were before it, and it lies there by them, and never wants them again. */
	static WebSymbioteBlob tornOff(ServerLevel level, Mob host, net.minecraft.world.phys.Vec3 at) {
		WebSymbioteStrain strain = WebSymbioteStrains.of(host);
		WebRedHunt.end(level, host);
		host.removeAttached(WebBehemoth.STRIKE);
		host.removeAttached(WebBehemoth.SLAM);
		loosen(level, host);
		return WebSymbioteStrains.mark(WebSymbioteBlob.release(level, at), strain).spurn(host);
	}
}
