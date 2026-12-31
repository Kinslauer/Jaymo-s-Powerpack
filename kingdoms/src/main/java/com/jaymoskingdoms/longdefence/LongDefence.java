package com.jaymoskingdoms.longdefence;

import static com.jaymoskingdoms.films.LongDefenceGround.road;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.night.undead.RisenOrc;
import com.jaymoskingdoms.longdefence.LongDefenceFighter.Kind;
import com.jaymoskingdoms.nether.Imps;
import com.jaymoskingdoms.spirits.Grue;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The night of the long defence (Lore.md), for whoever goes back to it (Powers' {@code past.PastVisits}, which has it on the Waydial's ring of days: Andy's
 * pick, 2026-12-29, "The Keep above the ford, and the sorcerer's legion coming up through the trees. You stand with the defenders").
 * <p>
 * It begins again for every visit. The line holds the ford, two and two of the five with it, back to back, and the fifth off on his own; the living host
 * comes down through the wood at them in {@link #HOST}s. Then the one at the far end of the road calls up his second legion, under lightning, a few at a time,
 * here and there ({@link #DEAD}), and imps through a rift in the air. When the last of those are up, the fifth goes for him through the trees, and he fades.
 * What's left goes back into the ground, and the five walk home. Nobody says who anybody is.
 * <p>
 * The line would hold without you; you're there to stand in it. It can kill you, and then you wake at home as from any day gone by.
 */
public final class LongDefence {
	public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, JaymosKingdoms.id("long_defence"));
	/** On the dead and the imps that night. */
	static final String TAG = "jaymoskingdoms.long_defence";
	// ---- tuning ----
	/** How often it's thought through, how long before the first of them come, and between two groups of one wave (ticks). */
	static final int EVERY = 10, QUIET_BEFORE = 200, GROUP_EVERY = 70;
	/** How many come in each wave: of the living, then of the dead. */
	static final int[] HOST = {8, 10, 12}, DEAD = {10, 12, 14};
	/** Most of them standing at once, how few are left when the next wave comes, and the longest one waits for that (ticks). */
	static final int MOST = 18, FEW = 2, LONGEST = 1800;
	/** The line: how many hold it, how many come down from the Keep when it's thin, and how often. */
	static final int LINE = 12, THIN = 9, MORE = 3, MORE_EVERY = 240;
	/** How far anybody looks for somebody to fight (blocks), and how far from their post one of the line goes for it. */
	static final double LOOKS = 48.0, HOLDS = 15.0;
	/** Where he stands; where the others do, in turn: the pairs, and the fifth. */
	private static final double[] SORCERER = {87.5, 0.0};
	private static final Map<Kind, double[]> POSTS = new EnumMap<>(Map.of(Kind.VARRO, new double[] {17.5, 3.0}, Kind.GRIMSBY, new double[] {15.8, 4.6},
		Kind.THESSALY, new double[] {6.0, -14.0}, Kind.AMBROSE, new double[] {8.4, -11.6}, Kind.QUIET, new double[] {30.0, -17.0}));
	/** His bolts: how often, how far he sees, how fast they go (blocks a tick), how long they last, and what one does. */
	private static final int BOLT_EVERY = 45, BOLT_LASTS = 60;
	private static final double BOLT_SEES = 42.0, BOLT_SPEED = 0.85, BOLT_WIDE = 0.8;
	private static final float BOLT_HURTS = 5.0F;
	/** How long the fifth has to reach him before he's there all the same (ticks), and how near that is. */
	private static final int RUN = 500;
	private static final double REACHED = 3.4;
	private static final ParticleOptions RED = new DustParticleOptions(Grue.COLOR, 1.3F);
	private static final TicketType HELD = new TicketType(100L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);
	/** What land is kept awake: this many chunks round the middle of the wood. */
	private static final int WOOD = 5;

	private enum Phase {
		HOST, DEAD, RUN, OVER
	}

	private static final class Bolt {
		Vec3 at;
		final Vec3 by;
		int left = BOLT_LASTS;

		Bolt(Vec3 at, Vec3 by) {
			this.at = at;
			this.by = by;
		}
	}

	/** One visit's night. */
	private static final class Night {
		Phase phase = Phase.HOST;
		int time, wave, sent, began = QUIET_BEFORE, group = QUIET_BEFORE, more, ran;
		boolean mustered, turned;
		final Map<Kind, Integer> ready = new EnumMap<>(Kind.class);
		final List<Bolt> bolts = new ArrayList<>();

		/** Whether {@code kind}'s working is ready again, and if so it's {@code wait} ticks to the next. */
		boolean works(Kind kind, int wait) {
			if (this.time < this.ready.getOrDefault(kind, 0)) {
				return false;
			}
			this.ready.put(kind, this.time + wait);
			return true;
		}
	}

	private static @Nullable Night night;

	private LongDefence() {
	}

	public static void register() {
		LongDefenceFighter.register();
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosKingdoms.id("long_defence"), LongDefenceLand.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(LongDefence::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> night = null);
	}

	/** Called by Powers (by name) as the way there opens and its land is laid afresh. */
	public static void open(ServerLevel level) {
		night = new Night();
		hold(level);
	}

	private static void hold(ServerLevel level) {
		level.getChunkSource().addTicketWithRadius(HELD, new ChunkPos(0, 2), WOOD);
	}

	/** (Tests) which part of the night it is: 0 the host, 1 the dead, 2 the run, 3 over; -1 if nobody's been. */
	public static int part() {
		return night == null ? -1 : night.phase.ordinal();
	}

	/** (Ops and tests) goes on to the next part of the night. */
	public static void on() {
		if (night != null && night.phase != Phase.OVER) {
			night.wave = Integer.MAX_VALUE - 1;
			night.sent = Integer.MAX_VALUE;
			night.began = -LONGEST;
			if (night.phase == Phase.RUN) {
				night.ran = -RUN;
			}
		}
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.getLevel(LEVEL);
		if (level == null || level.players().isEmpty()) {
			return;
		}
		if (night == null) {
			night = new Night();
		}
		Night n = night;
		if (server.getTickCount() % 40 == 0) {
			hold(level);
		}
		boolean ford = level.isPositionEntityTicking(at(level, 14.0, 0.0)), wood = level.isPositionEntityTicking(at(level, SORCERER[0], SORCERER[1]));
		if (!ford) {
			return;
		}
		// (the line stands to as soon as there's ground for it; nobody comes before there's a wood to come from)
		if (!wood && n.phase == Phase.HOST && n.wave == 0 && n.sent == 0 && n.time >= QUIET_BEFORE - EVERY) {
			if (server.getTickCount() % EVERY == 0) {
				think(level, n);
			}
			return;
		}
		n.time++;
		bolts(level, n);
		if (n.time % EVERY == 0) {
			think(level, n);
		}
	}

	private static BlockPos at(ServerLevel level, double f, double s) {
		int x = Mth.floor(s), z = Mth.floor(f);
		return new BlockPos(x, LongDefenceLand.BASE + LongDefenceLand.up(x, z), z);
	}

	private static Vec3 stand(ServerLevel level, double f, double s) {
		return Vec3.atBottomCenterOf(at(level, f, s));
	}

	private static void think(ServerLevel level, Night n) {
		List<LongDefenceFighter> line = new ArrayList<>();
		List<Mob> foes = new ArrayList<>();
		LongDefenceFighter sorcerer = null;
		for (Entity e : level.getAllEntities()) {
			if (e instanceof LongDefenceFighter fighter && fighter.isAlive()) {
				if (fighter.kind() == Kind.SORCERER) {
					sorcerer = fighter;
				} else if (fighter.foe()) {
					foes.add(fighter);
				} else {
					line.add(fighter);
				}
			} else if (e instanceof Mob mob && mob.isAlive() && mob.entityTags().contains(TAG)) {
				foes.add(mob);
			}
		}
		muster(level, n, line, sorcerer);
		n.mustered = true;
		List<LivingEntity> prey = new ArrayList<>(line);
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !player.isCreative() && !player.isSpectator()) {
				prey.add(player);
			}
		}
		for (Mob foe : foes) {
			hunt(foe, prey);
		}
		for (LongDefenceFighter one : line) {
			hold(n, one, foes);
		}
		if (n.phase != Phase.OVER) {
			arts(level, n, line, foes);
		}
		switch (n.phase) {
			case HOST -> host(level, n, line, foes);
			case DEAD -> dead(level, n, foes);
			case RUN -> run(level, n, line, foes, sorcerer);
			case OVER -> {
			}
		}
		if (sorcerer != null && n.phase != Phase.OVER) {
			casts(level, n, sorcerer, prey);
		}
	}

	// ---------------------------------------------------------------- who's there

	private static @Nullable LongDefenceFighter up(ServerLevel level, Kind kind, Vec3 at, Vec3 post) {
		LongDefenceFighter one = LongDefenceFighter.TYPE.create(level, EntitySpawnReason.EVENT);
		if (one == null) {
			return null;
		}
		one.be(kind);
		one.post = post;
		one.snapTo(at.x, at.y, at.z, kind.foe ? 180.0F : 0.0F, 0.0F);
		one.setYHeadRot(one.getYRot());
		level.addFreshEntity(one);
		return one;
	}

	/** Whoever should be there and isn't: the five and the one they're against, the line at first, and more of it when it's thin. */
	private static void muster(ServerLevel level, Night n, List<LongDefenceFighter> line, @Nullable LongDefenceFighter sorcerer) {
		for (Map.Entry<Kind, double[]> post : POSTS.entrySet()) {
			if (n.phase != Phase.OVER && line.stream().noneMatch(one -> one.kind() == post.getKey())) {
				Vec3 at = stand(level, post.getValue()[0], post.getValue()[1]);
				LongDefenceFighter one = up(level, post.getKey(), at, at);
				if (one != null) {
					line.add(one);
				}
			}
		}
		if (sorcerer == null && n.phase != Phase.OVER && level.isPositionEntityTicking(at(level, SORCERER[0], SORCERER[1]))) {
			Vec3 at = stand(level, SORCERER[0], SORCERER[1]);
			up(level, Kind.SORCERER, at, at);
		}
		long soldiers = line.stream().filter(one -> one.kind() == Kind.SOLDIER).count();
		int come = !n.mustered ? LINE : soldiers < THIN && n.time >= n.more && n.phase != Phase.OVER ? MORE : 0;
		if (come > 0) {
			n.more = n.time + MORE_EVERY;
		}
		RandomSource random = level.getRandom();
		for (int i = 0; i < come; i++) {
			// (along the near bank and in the water, the thick of them by the road)
			double s = n.mustered ? random.nextGaussian() * 6.0 : (i - (LINE - 1) / 2.0) * 2.1, f = 8.0 + i % 3 * 2.4;
			Vec3 post = stand(level, f, s + road(f));
			LongDefenceFighter one = up(level, Kind.SOLDIER, n.mustered ? stand(level, -34.0 - i * 2, road(-34.0 - i * 2)) : post, post);
			if (one != null) {
				line.add(one);
			}
		}
	}

	private static boolean gone(@Nullable LivingEntity target, Mob from, double far) {
		return target == null || !target.isAlive() || target.level() != from.level() || target.distanceToSqr(from) > far * far;
	}

	private static @Nullable LivingEntity nearest(Entity from, List<? extends LivingEntity> of, double far) {
		LivingEntity found = null;
		double least = far * far;
		for (LivingEntity one : of) {
			double off = one.distanceToSqr(from);
			if (one.isAlive() && off < least) {
				least = off;
				found = one;
			}
		}
		return found;
	}

	/** One of the host after somebody, or on down to the ford. */
	private static void hunt(Mob foe, List<LivingEntity> prey) {
		LivingEntity target = foe.getTarget();
		if (gone(target, foe, LOOKS) || !prey.contains(target) || foe.getRandom().nextInt(6) == 0) {
			target = nearest(foe, prey, LOOKS);
			foe.setTarget(target);
			if (target != null && foe instanceof ZombifiedPiglin piglin) {
				piglin.setPersistentAngerTarget(EntityReference.of(target));
				piglin.startPersistentAngerTimer();
			}
		}
		if (target == null) {
			foe.getNavigation().moveTo(road(14.0), LongDefenceLand.BASE, 14.0, 1.0);
		}
	}

	/** One of the line at whoever's near their post, or back to it. */
	private static void hold(Night n, LongDefenceFighter one, List<Mob> foes) {
		if (n.phase == Phase.RUN && one.kind() == Kind.QUIET) {
			return;
		}
		// (Ambrose never strikes first: he only stands where it's worst)
		LivingEntity target = one.kind() == Kind.AMBROSE || one.kind() == Kind.THESSALY ? null : nearest(one, foes, one.turned ? LOOKS : HOLDS);
		if (target != null && !one.turned && target.position().distanceToSqr(one.post) > HOLDS * HOLDS * 1.6) {
			target = null;
		}
		one.setTarget(target);
		if (target == null && one.position().distanceToSqr(one.post) > 6.0) {
			one.getNavigation().moveTo(one.post.x, one.post.y, one.post.z, n.phase == Phase.OVER ? 0.8 : 1.0);
		}
	}

	// ---------------------------------------------------------------- what the five do

	private static void line(ServerLevel level, ParticleOptions what, Vec3 from, Vec3 to, double apart) {
		Vec3 along = to.subtract(from);
		int many = (int)(along.length() / apart);
		for (int i = 1; i <= many; i++) {
			Vec3 p = from.add(along.scale(i / (double)many));
			level.sendParticles(what, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.0);
		}
	}

	private static void ring(ServerLevel level, ParticleOptions what, Vec3 at, double round, int many) {
		for (int i = 0; i < many; i++) {
			double turn = i * Mth.TWO_PI / many;
			level.sendParticles(what, at.x + Math.cos(turn) * round, at.y + 0.2, at.z + Math.sin(turn) * round, 1, 0.0, 0.1, 0.0, 0.02);
		}
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent what, float loud, float pitch) {
		level.playSound(null, at.x, at.y, at.z, what, SoundSource.NEUTRAL, loud, pitch);
	}

	private static void arts(ServerLevel level, Night n, List<LongDefenceFighter> line, List<Mob> foes) {
		for (LongDefenceFighter one : line) {
			Vec3 at = one.position();
			switch (one.kind()) {
				// what reaches the line where he stands is turned back; and it's easier to keep standing near him
				case AMBROSE -> {
					List<Mob> near = foes.stream().filter(foe -> foe.distanceToSqr(at) < 25.0).toList();
					if (!near.isEmpty() && n.works(Kind.AMBROSE, 50)) {
						one.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						for (Mob foe : near) {
							Vec3 back = foe.position().subtract(at).multiply(1.0, 0.0, 1.0).normalize();
							foe.hurtServer(level, level.damageSources().indirectMagic(one, one), 3.0F);
							foe.push(back.x * 1.1, 0.35, back.z * 1.1);
						}
						ring(level, ParticleTypes.END_ROD, at, 3.0, 24);
						sound(level, at, SoundEvents.AMETHYST_BLOCK_CHIME, 1.4F, 0.7F);
					}
					if (n.time % 80 < EVERY) {
						for (LivingEntity friend : level.getEntitiesOfClass(LivingEntity.class, one.getBoundingBox().inflate(10.0),
							e -> e instanceof ServerPlayer || e instanceof LongDefenceFighter f && !f.foe())) {
							if (friend.getHealth() < friend.getMaxHealth()) {
								friend.heal(3.0F);
								level.sendParticles(ParticleTypes.END_ROD, friend.getX(), friend.getY(0.6), friend.getZ(), 3, 0.3, 0.5, 0.3, 0.01);
							}
						}
					}
				}
				// from off to one side: a line of script that holds the first thing through it, and now and then one over the whole field
				case THESSALY -> {
					LivingEntity foe = nearest(one, foes, 26.0);
					if (foe != null && n.works(Kind.THESSALY, 40)) {
						one.getLookControl().setLookAt(foe);
						one.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						line(level, ParticleTypes.ENCHANT, one.getEyePosition(), foe.getEyePosition(), 0.4);
						foe.hurtServer(level, level.damageSources().indirectMagic(one, one), 5.0F);
						foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 3));
						sound(level, at, SoundEvents.ENCHANTMENT_TABLE_USE, 0.9F, 1.3F);
					}
					if (foes.size() >= 8 && n.time % 400 < EVERY) {
						Vec3 ford = stand(level, 13.0, 0.0);
						ring(level, ParticleTypes.ENCHANTED_HIT, ford, 13.0, 90);
						ring(level, ParticleTypes.ENCHANTED_HIT, ford.add(0.0, 5.0, 0.0), 11.0, 70);
						for (Mob every : foes) {
							if (every.distanceToSqr(ford) < 169.0) {
								every.hurtServer(level, level.damageSources().indirectMagic(one, one), 5.0F);
							}
						}
						sound(level, ford, SoundEvents.ENCHANTMENT_TABLE_USE, 2.0F, 0.6F);
					}
				}
				// the wind on his blade
				case GRIMSBY -> {
					List<Mob> near = foes.stream().filter(foe -> foe.distanceToSqr(at) < 16.0).toList();
					if (!near.isEmpty() && n.works(Kind.GRIMSBY, 70)) {
						one.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						for (Mob foe : near) {
							Vec3 back = foe.position().subtract(at).multiply(1.0, 0.0, 1.0).normalize();
							foe.hurtServer(level, level.damageSources().mobAttack(one), 7.0F);
							foe.push(back.x * 0.7, 0.4, back.z * 0.7);
						}
						level.sendParticles(ParticleTypes.GUST, at.x, at.y + 1.0, at.z, 3, 1.2, 0.3, 1.2, 0.0);
						ring(level, ParticleTypes.SWEEP_ATTACK, at.add(0.0, 0.9, 0.0), 2.0, 8);
						sound(level, at, SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.8F);
					}
				}
				// his fire, straight out ahead of him
				case VARRO -> {
					LivingEntity foe = nearest(one, foes, 9.0);
					if (foe != null && n.works(Kind.VARRO, 110)) {
						one.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						Vec3 from = one.getEyePosition(), to = from.add(foe.getEyePosition().subtract(from).normalize().scale(10.0));
						for (int i = 0; i < 3; i++) {
							line(level, i == 0 ? ParticleTypes.LAVA : ParticleTypes.FLAME, from, to.add(0.0, i * 0.5 - 0.7, 0.0), 0.35);
						}
						for (Mob every : foes) {
							Vec3 off = every.getEyePosition().subtract(from), way = to.subtract(from).normalize();
							double along = off.dot(way);
							if (along > 0.0 && along < 10.0 && off.subtract(way.scale(along)).lengthSqr() < 3.2) {
								every.igniteForSeconds(4.0F);
								every.hurtServer(level, level.damageSources().indirectMagic(one, one), 7.0F);
							}
						}
						sound(level, at, SoundEvents.BLAZE_SHOOT, 1.4F, 0.6F);
					}
				}
				default -> {
				}
			}
		}
	}

	/** An orc that came at Varro is brought to its knees, and gets up his. */
	private static void turn(ServerLevel level, Night n, List<LongDefenceFighter> line, List<Mob> foes) {
		LongDefenceFighter varro = line.stream().filter(one -> one.kind() == Kind.VARRO).findFirst().orElse(null);
		if (n.turned || n.wave < 1 || varro == null) {
			return;
		}
		for (Mob foe : foes) {
			if (foe instanceof LongDefenceFighter orc && orc.kind() == Kind.ORC && orc.distanceToSqr(varro) < 12.0) {
				n.turned = true;
				orc.turned = true;
				orc.post = varro.post.add(2.0, 0.0, 1.5);
				orc.setTarget(null);
				orc.getNavigation().stop();
				orc.getAttribute(Attributes.MAX_HEALTH).setBaseValue(60.0);
				orc.setHealth(60.0F);
				ring(level, ParticleTypes.SOUL_FIRE_FLAME, orc.position(), 1.2, 20);
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, orc.getX(), orc.getY(0.8), orc.getZ(), 30, 0.3, 0.5, 0.3, 0.03);
				sound(level, orc.position(), SoundEvents.PIGLIN_BRUTE_ANGRY, 1.4F, 0.5F);
				return;
			}
		}
	}

	// ---------------------------------------------------------------- the host, and the dead

	/** Whether the next group of this wave of {@code many} is due; on the last one's fall, or when it has been long enough, the next wave is. */
	private static boolean due(Night n, int[] waves, int standing) {
		if (n.wave >= waves.length) {
			return false;
		}
		if (n.sent >= waves[n.wave]) {
			if (standing <= FEW || n.time - n.began > LONGEST) {
				n.wave++;
				n.sent = 0;
				n.began = n.time;
				n.group = n.time + GROUP_EVERY * 2;
			}
			return false;
		}
		if (n.time < n.group || standing >= MOST) {
			return false;
		}
		n.group = n.time + GROUP_EVERY;
		return true;
	}

	private static void host(ServerLevel level, Night n, List<LongDefenceFighter> line, List<Mob> foes) {
		turn(level, n, line, foes);
		if (due(n, HOST, foes.size())) {
			RandomSource random = level.getRandom();
			double f = 44.0 + random.nextInt(10), s = random.nextInt(37) - 20.0;
			for (int i = 0; i < 3 && n.sent < HOST[n.wave]; i++, n.sent++) {
				Vec3 at = stand(level, f + random.nextGaussian() * 1.5, s + random.nextGaussian() * 1.5);
				up(level, random.nextInt(3) == 0 ? Kind.WARRIOR : Kind.ORC, at, at);
			}
			sound(level, stand(level, 34.0, s), SoundEvents.PIGLIN_BRUTE_ANGRY, 3.0F, 0.5F);
		} else if (n.wave >= HOST.length) {
			// he puts his arms up
			n.phase = Phase.DEAD;
			n.wave = n.sent = 0;
			n.began = n.time;
			n.group = n.time + 80;
			for (int i = 0; i < 4; i++) {
				strike(level, stand(level, SORCERER[0] - 6.0 - i * 9.0, (i % 2 == 0 ? 1 : -1) * (4.0 + i * 2.0)));
			}
			sound(level, stand(level, SORCERER[0], SORCERER[1]), SoundEvents.WITHER_SPAWN, 5.0F, 0.5F);
		}
	}

	private static void dead(ServerLevel level, Night n, List<Mob> foes) {
		if (n.wave >= DEAD.length - 1 && n.sent >= DEAD[DEAD.length - 1] || n.wave >= DEAD.length) {
			// the last of them are up: the fifth goes
			n.phase = Phase.RUN;
			n.ran = n.time;
			return;
		}
		if (!due(n, DEAD, foes.size())) {
			return;
		}
		RandomSource random = level.getRandom();
		double f = 26.0 + random.nextInt(48), s = random.nextInt(37) - 20.0;
		Vec3 middle = stand(level, f, s);
		if (n.sent % 9 == 0) {
			strike(level, middle);
		}
		if (n.sent == 0) {
			rift(level, stand(level, 30.0, s > 0.0 ? -10.0 : 10.0).add(0.0, 5.0, 0.0));
		}
		for (int i = 0; i < 3 && n.sent < DEAD[n.wave]; i++, n.sent++) {
			Vec3 at = stand(level, f + random.nextGaussian() * 2.0, s + random.nextGaussian() * 2.0);
			boolean orc = random.nextInt(5) < 3;
			Zombie one = orc ? RisenOrc.TYPE.create(level, EntitySpawnReason.EVENT) : EntityTypes.ZOMBIFIED_PIGLIN.create(level, EntitySpawnReason.EVENT);
			if (one == null) {
				continue;
			}
			one.setBaby(false);
			one.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(orc ? random.nextBoolean() ? Items.IRON_AXE : Items.IRON_SWORD : Items.GOLDEN_SWORD));
			come(level, one, at);
			level.sendParticles(ParticleTypes.SOUL, at.x, at.y + 0.3, at.z, 14, 0.4, 0.2, 0.4, 0.02);
			level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 0.4, at.z, 16, 0.3, 0.5, 0.3, 0.03);
		}
		sound(level, middle, SoundEvents.SOUL_ESCAPE.value(), 2.0F, 0.6F);
	}

	/** A tear in the air, and two imps out of it. */
	private static void rift(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 120, 0.3, 1.2, 0.3, 0.12);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 30, 0.4, 1.0, 0.4, 0.02);
		sound(level, at, SoundEvents.PORTAL_TRIGGER, 1.0F, 1.6F);
		for (int i = 0; i < 2; i++) {
			Mob imp = Imps.IMP.create(level, EntitySpawnReason.EVENT);
			if (imp != null) {
				come(level, imp, at.add(i - 0.5, 0.0, 0.0));
			}
		}
	}

	private static void come(ServerLevel level, Mob one, Vec3 at) {
		one.snapTo(at.x, at.y, at.z, 180.0F, 0.0F);
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			one.setDropChance(slot, 0.0F);
		}
		one.setCanPickUpLoot(false);
		one.setPersistenceRequired();
		one.addTag(TAG);
		one.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(LOOKS);
		level.addFreshEntity(one);
	}

	private static void strike(ServerLevel level, Vec3 at) {
		LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
		if (bolt != null) {
			bolt.snapTo(at);
			bolt.setVisualOnly(true);
			level.addFreshEntity(bolt);
		}
	}

	// ---------------------------------------------------------------- the one at the back

	/** A bolt of his at whoever has come near enough. */
	private static void casts(ServerLevel level, Night n, LongDefenceFighter sorcerer, List<LivingEntity> prey) {
		sorcerer.getNavigation().stop();
		if (n.phase == Phase.DEAD) {
			level.sendParticles(RED, sorcerer.getX(), sorcerer.getY(0.6), sorcerer.getZ(), 10, 0.5, 0.8, 0.5, 0.0);
			level.sendParticles(ParticleTypes.SQUID_INK, sorcerer.getX(), sorcerer.getY() + 0.1, sorcerer.getZ(), 6, 0.8, 0.05, 0.8, 0.01);
		}
		LivingEntity target = nearest(sorcerer, prey, BOLT_SEES);
		if (target == null) {
			return;
		}
		sorcerer.getLookControl().setLookAt(target);
		if (sorcerer.hasLineOfSight(target) && n.works(Kind.SORCERER, BOLT_EVERY)) {
			sorcerer.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			Vec3 from = sorcerer.getEyePosition();
			n.bolts.add(new Bolt(from, target.getEyePosition().subtract(from).normalize().scale(BOLT_SPEED)));
			sound(level, from, SoundEvents.EVOKER_CAST_SPELL, 1.6F, 0.7F);
		}
	}

	private static void bolts(ServerLevel level, Night n) {
		n.bolts.removeIf(bolt -> {
			bolt.at = bolt.at.add(bolt.by);
			level.sendParticles(RED, bolt.at.x, bolt.at.y, bolt.at.z, 4, 0.08, 0.08, 0.08, 0.0);
			if (--bolt.left <= 0 || !level.getBlockState(BlockPos.containing(bolt.at)).getCollisionShape(level, BlockPos.containing(bolt.at)).isEmpty()) {
				level.sendParticles(ParticleTypes.SMOKE, bolt.at.x, bolt.at.y, bolt.at.z, 8, 0.1, 0.1, 0.1, 0.02);
				return true;
			}
			for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, net.minecraft.world.phys.AABB.ofSize(bolt.at, BOLT_WIDE, BOLT_WIDE, BOLT_WIDE),
				e -> e instanceof ServerPlayer p && !p.isSpectator() || e instanceof LongDefenceFighter f && !f.foe())) {
				hit.hurtServer(level, level.damageSources().magic(), BOLT_HURTS);
				level.sendParticles(RED, bolt.at.x, bolt.at.y, bolt.at.z, 20, 0.3, 0.3, 0.3, 0.0);
				return true;
			}
			return false;
		});
	}

	/** The fifth goes for him, through the trees. */
	private static void run(ServerLevel level, Night n, List<LongDefenceFighter> line, List<Mob> foes, @Nullable LongDefenceFighter sorcerer) {
		LongDefenceFighter fifth = line.stream().filter(one -> one.kind() == Kind.QUIET).findFirst().orElse(null);
		if (fifth == null || sorcerer == null) {
			// (one of them's being stood up again)
			return;
		}
		fifth.setTarget(null);
		boolean late = n.time - n.ran > RUN;
		if (late && fifth.distanceToSqr(sorcerer) > REACHED * REACHED) {
			fifth.snapTo(sorcerer.getX(), sorcerer.getY(), sorcerer.getZ() - 2.5, 0.0F, 0.0F);
		}
		if (fifth.distanceToSqr(sorcerer) > REACHED * REACHED) {
			fifth.getNavigation().moveTo(sorcerer, 1.5);
			level.sendParticles(ParticleTypes.WHITE_ASH, fifth.getX(), fifth.getY(0.6), fifth.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
			return;
		}
		fifth.getLookControl().setLookAt(sorcerer);
		fifth.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		// (and there's nobody there)
		level.sendParticles(RED, sorcerer.getX(), sorcerer.getY(0.5), sorcerer.getZ(), 120, 0.4, 0.8, 0.4, 0.0);
		level.sendParticles(ParticleTypes.SQUID_INK, sorcerer.getX(), sorcerer.getY(0.3), sorcerer.getZ(), 60, 0.4, 0.6, 0.4, 0.05);
		sound(level, sorcerer.position(), SoundEvents.SOUL_ESCAPE.value(), 4.0F, 0.4F);
		sorcerer.discard();
		n.phase = Phase.OVER;
		n.bolts.clear();
		for (Mob foe : foes) {
			level.sendParticles(ParticleTypes.SOUL, foe.getX(), foe.getY() + 0.5, foe.getZ(), 12, 0.3, 0.4, 0.3, 0.03);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, foe.getX(), foe.getY() + 0.5, foe.getZ(), 6, 0.3, 0.4, 0.3, 0.01);
			foe.discard();
		}
		sound(level, stand(level, 14.0, 0.0), SoundEvents.BELL_RESONATE, 4.0F, 0.6F);
		// the five start for home
		int i = 0;
		for (LongDefenceFighter one : line) {
			if (one.kind().great()) {
				double f = -44.0 - i * 2.5;
				one.post = stand(level, f, road(f) + (i % 2 == 0 ? 0.8 : -0.8));
				i++;
			}
		}
	}
}
