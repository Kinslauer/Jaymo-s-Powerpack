package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The armour and arms of a town's iron golems, over the painted dress of {@link GolemLivery} (Andy's picks of 2026-12-23,
 * after Late Game Golems: its idea only). Each kind of town has its own set ({@link Kind}); every golem of a town wears
 * that set, with its own weapon and crest out of those the set has.
 * <ul>
 * <li><b>Earned in steps:</b> a golem in a poor town is bare. The richer its realm, or the higher its own walls stand,
 * the more pieces it may wear ({@link #allowance}); the town's smiths fit them one at a time, with iron out of the
 * storehouse ({@link SmithMending}). A town whose temper changes has the suit worked over the same way.</li>
 * <li><b>Plate</b> takes up to a third off a blow ({@link #taken}), and each {@link Weapon} fights its own way, a quarter
 * harder in all.</li>
 * <li><b>A shield</b> is raised against arrows and heavy blows from the front, then lowered for a while ({@link #block}).</li>
 * <li><b>Pieces fall away</b> as the golem is hurt ({@link #hurt}), and the smiths fit new ones once it is patched up.</li>
 * <li><b>A shoulder gun</b>, on some golems of a rich warlord's or tyrant's town ({@link #shoot}).</li>
 * </ul>
 * Golems a player built wear none of it, and take orders instead ({@link GolemOrders}). Drawn by the client's
 * {@code GolemGearLayer}; the models are put together by {@code kingdoms/tools/gen_golem_gear.py}.
 */
public final class GolemGear {
	/** The pieces, as bits. */
	public static final int HELM = 1, CHEST = 2, SHOULDERS = 4, LEGS = 8, WEAPON = 16, EXTRA = 32, CANNON = 64;
	/** All a set has (the gun is over and above), and the order the smiths fit them in. */
	public static final int FULL = HELM | CHEST | SHOULDERS | LEGS | WEAPON | EXTRA;
	private static final int[] ORDER = {CHEST, WEAPON, HELM, SHOULDERS, LEGS, EXTRA};
	/** The order pieces fall away in as a golem is hurt. */
	private static final int[] FALL = {SHOULDERS, HELM, LEGS, EXTRA, CHEST};
	/** The shares of its health at which a piece goes. */
	private static final float[] BREAKS = {0.75F, 0.5F, 0.25F};
	/** How many pieces a prosperous and a wealthy realm's golems may wear, and for each tier of the town's walls (1 to 4). */
	static final int PROSPEROUS_PIECES = 3, WEALTHY_PIECES = 6;
	static final int[] WALL_PIECES = {0, 2, 4, 6};
	/** Iron ingots the smiths work into one piece. */
	static final int IRON = 3;
	/** What each piece of plate takes off a blow; together a third. */
	static final float HELM_TAKES = 0.07F, CHEST_TAKES = 0.13F, SHOULDERS_TAKE = 0.0667F, LEGS_TAKE = 0.0667F;

	/** A shield stays up this long, and rests this long after (two of them take turns: half that). */
	static final int UP_TICKS = 30, REST_TICKS = 80;
	/** A blow this hard from the front is worth raising it for, and this much of one still comes through. */
	static final float HEAVY = 6.0F, THROUGH = 0.5F;
	/** How far off straight ahead a shield covers (the cosine). */
	static final double FRONT = 0.2;

	/** The shoulder gun: one golem in this many, its reach (blocks), its reload (ticks), its ball's blow and speed. */
	static final int CANNON_ONE_IN = 3, CANNON_EVERY = 100;
	static final double CANNON_NEAR = 5.0, CANNON_FAR = 22.0, CANNON_SPEED = 2.2;
	static final float CANNON_DAMAGE = 9.0F;

	/** The sweep of a great blade: its reach round the one struck, and the share of the blow the others take. */
	static final double SWEEP = 2.5;
	static final float SWEEP_SHARE = 0.5F;
	/** The second of a pair of axes follows the first by this long (ticks); a glaive reaches this much further (blocks). */
	static final int SECOND_AXE = 11, GLAIVE_EVERY = 20;
	static final double GLAIVE_REACH = 1.6;

	/** How a weapon fights: what its blow is multiplied by (all of them come to about a quarter more, all told). */
	public enum Weapon {
		/** A plain hard cut. */
		LONGSWORD(1.25F),
		/** A wide sweep: the others about the one struck take half of it. */
		GREATSWORD(1.15F),
		/** Hardest on a foe already badly hurt. */
		HEADSMAN(1.15F),
		/** Two quicker, lighter cuts, one after the other. */
		TWIN_AXES(0.7F),
		/** Strikes from further off. */
		GLAIVE(1.2F),
		/** Sends them flying. */
		MALLET(1.15F),
		/** Leaves them reeling. */
		HAMMER(1.2F),
		/** No weapon: shoved back with the shield. */
		SHIELDS(1.0F),
		/** A lantern on a branch: whoever it strikes is lit up for all to see. */
		BRANCH(1.1F);

		final float power;

		Weapon(float power) {
			this.power = power;
		}
	}

	/** A kind of town's set: its key (as {@link GolemLivery}'s), the weapons it is given, which pieces are shields, and which holds a lantern. */
	public enum Kind {
		NOBLE("noble", EXTRA, 0, false, Weapon.LONGSWORD, Weapon.GLAIVE),
		TYRANT("tyrant", 0, 0, true, Weapon.HEADSMAN, Weapon.GREATSWORD),
		WARLORD("warlord", 0, 0, true, Weapon.TWIN_AXES, Weapon.TWIN_AXES),
		PARANOID("paranoid", WEAPON | EXTRA, SHOULDERS, false, Weapon.SHIELDS),
		REVELER("reveler", 0, 0, false, Weapon.MALLET),
		PURIST("purist", EXTRA, 0, false, Weapon.GLAIVE, Weapon.LONGSWORD),
		NOBLE_TYRANT("noble_tyrant", 0, 0, false, Weapon.GREATSWORD, Weapon.GREATSWORD),
		FAITH("faith", 0, EXTRA, false, Weapon.HAMMER),
		HAVEN("haven", EXTRA, WEAPON, false, Weapon.BRANCH);

		public final String key;
		public final int shields, lamp;
		final boolean gun;
		private final Weapon[] weapons;

		Kind(String key, int shields, int lamp, boolean gun, Weapon... weapons) {
			this.key = key;
			this.shields = shields;
			this.lamp = lamp;
			this.gun = gun;
			this.weapons = weapons;
		}

		public static @Nullable Kind of(@Nullable String key) {
			for (Kind kind : values()) {
				if (kind.key.equals(key)) {
					return kind;
				}
			}
			return null;
		}

		/** Which of the set's weapons {@code golem} was given. */
		public int weapon(Entity golem) {
			return roll(golem, 3, this.weapons.length);
		}

		/** Which of the set's crests it has. */
		public int crest(Entity golem) {
			return roll(golem, 11, 2);
		}
	}

	/** What a golem has on: the set, its pieces (bits), and the colour of its realm. */
	public record Worn(String set, int pieces, int color) {
		static final Codec<Worn> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("set").forGetter(Worn::set),
			Codec.INT.fieldOf("pieces").forGetter(Worn::pieces),
			Codec.INT.fieldOf("color").forGetter(Worn::color)).apply(i, Worn::new));

		public boolean has(int piece) {
			return (this.pieces & piece) != 0;
		}

		public @Nullable Kind kind() {
			return Kind.of(this.set);
		}
	}

	/** On a town's golem: what it wears. Saved, and sent to all who see it. */
	public static final AttachmentType<Worn> WORN = AttachmentRegistry.create(JaymosKingdoms.id("golem_gear"),
		b -> b.persistent(Worn.CODEC).syncWith(ByteBufCodecs.fromCodec(Worn.CODEC), AttachmentSyncPredicate.all()));
	/** On a golem with its shield up just now. */
	public static final AttachmentType<Boolean> RAISED = AttachmentRegistry.create(JaymosKingdoms.id("golem_shield_up"),
		b -> b.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** A geared golem's fight so far (server memory). */
	private static final class Fight {
		long shieldDown, shieldReady, nextShot, lastStrike, secondAt;
		int secondOn = -1;
		boolean second;
	}

	private static final Map<IronGolem, Fight> FIGHTS = new WeakHashMap<>();

	private GolemGear() {
	}

	static void register() {
		// Load the synced attachments on both sides at startup.
	}

	/** {@code golem}'s own number below {@code of}, always the same. */
	private static int roll(Entity golem, int shift, int of) {
		return Math.floorMod(golem.getUUID().getLeastSignificantBits() >>> shift, of);
	}

	/** A town's own iron golem: the village kind, not one a player built nor any of the golems made on it. */
	static boolean townsOwn(Entity e) {
		return e.getClass() == IronGolem.class && !((IronGolem)e).isPlayerCreated();
	}

	// ---- earning it -----------------------------------------------------------------------------------------------------

	/** How many pieces a golem of {@code f} may wear: by its realm's riches or by its own walls, whichever gives more; a haven's by the works it has raised. */
	static int allowance(MinecraftServer server, Faction f) {
		if (Havens.is(server, f)) {
			return Math.min(HavenGrowth.works(server, f), WEALTHY_PIECES);
		}
		int rich = switch (WalledTowns.wealth(server, f)) {
			case WEALTHY -> WEALTHY_PIECES;
			case PROSPEROUS -> PROSPEROUS_PIECES;
			case POOR -> 0;
		};
		return Math.max(rich, WALL_PIECES[Mth.clamp(WalledTowns.tier(server, f), 1, WALL_PIECES.length) - 1]);
	}

	/** Whether the smiths of {@code f} have a piece to fit on {@code golem} (or its suit to work over for a new lord). */
	static boolean wants(ServerLevel level, Faction f, Entity golem) {
		return townsOwn(golem) && next(level, f, (IronGolem)golem) != 0;
	}

	/** The piece the smiths of {@code f} fit next on {@code golem}; its pieces as they are when only the set is to change, 0 for nothing. */
	private static int next(ServerLevel level, Faction f, IronGolem golem) {
		Kind kind = Kind.of(GolemLivery.key(level, golem));
		if (kind == null) {
			return 0;
		}
		return next(kind, golem.getAttached(WORN), allowance(level.getServer(), f), roll(golem, 19, CANNON_ONE_IN) == 0);
	}

	/** The same, from what it wears now and how many it may ({@code gun}: this golem is one that gets the shoulder gun). */
	static int next(Kind kind, @Nullable Worn worn, int allowed, boolean gun) {
		int pieces = worn == null ? 0 : worn.pieces();
		if (pieces != 0 && !worn.set().equals(kind.key)) {
			return pieces;
		}
		for (int i = 0; i < Math.min(allowed, ORDER.length); i++) {
			if ((pieces & ORDER[i]) == 0) {
				return ORDER[i];
			}
		}
		return allowed >= ORDER.length && kind.gun && gun && (pieces & CANNON) == 0 ? CANNON : 0;
	}

	/** The smiths of {@code f} are done: the next piece is on. */
	static void fit(ServerLevel level, Faction f, IronGolem golem) {
		int piece = next(level, f, golem);
		Kind kind = Kind.of(GolemLivery.key(level, golem));
		if (piece == 0 || kind == null) {
			return;
		}
		Worn worn = golem.getAttached(WORN);
		int pieces = (worn == null ? 0 : worn.pieces()) | piece;
		golem.setAttached(WORN, new Worn(kind.key, kind.gun ? pieces : pieces & ~CANNON, f.styleColor(level.getServer()).getTextureDiffuseColor() & 0xFFFFFF));
		level.playSound(null, golem.getX(), golem.getY(), golem.getZ(), SoundEvents.ARMOR_EQUIP_IRON, SoundSource.NEUTRAL, 1.0F, 0.7F);
	}

	// ---- plate, shields and what falls away ---------------------------------------------------------------------------------

	/** The share of a blow {@code worn}'s plate takes. */
	static float plate(Worn worn) {
		return (worn.has(HELM) ? HELM_TAKES : 0.0F) + (worn.has(CHEST) ? CHEST_TAKES : 0.0F) + (worn.has(SHOULDERS) ? SHOULDERS_TAKE : 0.0F)
			+ (worn.has(LEGS) ? LEGS_TAKE : 0.0F);
	}

	/** What is left of a blow on {@code golem} after its plate, and after a raised shield if it came from the front. */
	public static float taken(IronGolem golem, DamageSource source, float amount) {
		Worn worn = golem.getAttached(WORN);
		if (worn == null || amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.BYPASSES_ARMOR)) {
			return amount;
		}
		float left = amount * (1.0F - plate(worn));
		return !ranged(source) && amount >= HEAVY && raise(golem, worn, source) ? left * THROUGH : left;
	}

	/** Whether a shot at {@code golem} is stopped whole by its shield (a heavy blow only loses half its force: {@link #taken}). */
	public static boolean block(IronGolem golem, DamageSource source, float amount) {
		Worn worn = golem.getAttached(WORN);
		return worn != null && amount > 0.0F && ranged(source) && raise(golem, worn, source);
	}

	/** {@code golem}'s shield is up against {@code source}: up already, or brought up now if it is rested; false if it can't be. */
	private static boolean raise(IronGolem golem, Worn worn, DamageSource source) {
		Kind kind = worn.kind();
		if (kind == null || !worn.has(kind.shields) || source.is(DamageTypeTags.BYPASSES_SHIELD) || !golem.isAlive() || !fromFront(golem, source)) {
			return false;
		}
		Fight fight = fight(golem);
		long now = golem.level().getGameTime();
		if (now >= fight.shieldDown) {
			if (now < fight.shieldReady) {
				return false;
			}
			boolean two = (worn.pieces() & kind.shields) == (WEAPON | EXTRA);
			fight.shieldDown = now + UP_TICKS;
			fight.shieldReady = fight.shieldDown + (two ? REST_TICKS / 2 : REST_TICKS);
			golem.setAttached(RAISED, true);
		}
		golem.level().playSound(null, golem.getX(), golem.getY(), golem.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.NEUTRAL, 1.0F,
			0.7F + golem.getRandom().nextFloat() * 0.2F);
		return true;
	}

	private static boolean ranged(DamageSource source) {
		return source.is(DamageTypeTags.IS_PROJECTILE);
	}

	private static boolean fromFront(IronGolem golem, DamageSource source) {
		Vec3 from = source.getSourcePosition();
		if (from == null) {
			return false;
		}
		Vec3 to = from.subtract(golem.position()).multiply(1.0, 0.0, 1.0);
		return to.lengthSqr() < 1.0E-4 || to.normalize().dot(ahead(golem)) > FRONT;
	}

	/** The way {@code golem}'s body faces, level. */
	private static Vec3 ahead(IronGolem golem) {
		float yaw = golem.yBodyRot * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
	}

	/** {@code golem} has taken a blow that brought it down from {@code before} health: a piece falls away for each {@link #BREAKS} passed. */
	public static void hurt(IronGolem golem, ServerLevel level, float before) {
		Worn worn = golem.getAttached(WORN);
		if (worn == null) {
			return;
		}
		int pieces = fallen(worn.pieces(), before / golem.getMaxHealth(), golem.getHealth() / golem.getMaxHealth());
		if (pieces == worn.pieces()) {
			return;
		}
		if (pieces == 0) {
			golem.removeAttached(WORN);
		} else {
			golem.setAttached(WORN, new Worn(worn.set(), pieces, worn.color()));
		}
		Vec3 at = golem.position().add(0.0, golem.getBbHeight() * 0.65, 0.0);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState()), at.x, at.y, at.z, 24, 0.5, 0.4, 0.5, 0.1);
		Fx.shardBurst(level, at, 5, 1.4F, 0.6F, 0xFFB8BCC4, 16);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_BREAK.value(), SoundSource.NEUTRAL, 1.0F, 0.6F);
	}

	/** What is still on after health fell from one share to another. */
	static int fallen(int pieces, float before, float after) {
		for (float mark : BREAKS) {
			if (before > mark && after <= mark) {
				for (int piece : FALL) {
					if ((pieces & piece) != 0) {
						pieces &= ~piece;
						break;
					}
				}
			}
		}
		return pieces;
	}

	// ---- arms -----------------------------------------------------------------------------------------------------------------

	private static Fight fight(IronGolem golem) {
		return FIGHTS.computeIfAbsent(golem, g -> new Fight());
	}

	/** The weapon in {@code golem}'s hands, or null. */
	static @Nullable Weapon weapon(IronGolem golem) {
		Worn worn = golem.getAttached(WORN);
		Kind kind = worn == null || !worn.has(WEAPON) ? null : worn.kind();
		return kind == null ? null : kind.weapons[kind.weapon(golem)];
	}

	/** {@code golem}'s own blow with what it holds. */
	public static float strength(IronGolem golem, float damage) {
		Weapon weapon = weapon(golem);
		if (weapon == null) {
			return damage;
		}
		if (weapon == Weapon.HEADSMAN) {
			LivingEntity foe = golem.getTarget();
			return damage * (foe != null && foe.getHealth() < foe.getMaxHealth() / 3.0F ? weapon.power * 1.3F : weapon.power);
		}
		// (the second axe is a little lighter than the first)
		return damage * (weapon == Weapon.TWIN_AXES && fight(golem).second ? 0.55F : weapon.power);
	}

	/** {@code golem} has struck at {@code target} ({@code hit}: it landed): what its weapon does besides. */
	public static void struck(IronGolem golem, ServerLevel level, Entity target, boolean hit) {
		Weapon weapon = weapon(golem);
		if (weapon == null || !(target instanceof LivingEntity foe)) {
			return;
		}
		Fight fight = fight(golem);
		fight.lastStrike = level.getGameTime();
		Vec3 away = foe.position().subtract(golem.position()).multiply(1.0, 0.0, 1.0).normalize();
		if (weapon == Weapon.TWIN_AXES && !fight.second) {
			fight.secondOn = foe.getId();
			fight.secondAt = level.getGameTime() + SECOND_AXE;
		}
		if (!hit) {
			return;
		}
		switch (weapon) {
			case GREATSWORD -> {
				float share = strength(golem, (float)golem.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)) * SWEEP_SHARE;
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, foe.getBoundingBox().inflate(SWEEP, 0.5, SWEEP),
					e -> e != foe && e instanceof Enemy && e.isAlive() && golem.canAttack(e))) {
					e.hurtServer(level, golem.damageSources().mobAttack(golem), share);
				}
				Vec3 at = golem.position().add(away.scale(1.8)).add(0.0, 1.3, 0.0);
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 3, 0.6, 0.1, 0.6, 0.0);
				level.playSound(null, golem.getX(), golem.getY(), golem.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 1.0F, 0.6F);
			}
			case MALLET -> {
				foe.push(away.x * 0.7, 0.15, away.z * 0.7);
				level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.MACE_SMASH_GROUND, SoundSource.NEUTRAL, 0.7F, 1.1F);
			}
			case HAMMER -> {
				foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 2), golem);
				level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.MACE_SMASH_GROUND, SoundSource.NEUTRAL, 0.6F, 0.8F);
			}
			case SHIELDS -> foe.push(away.x * 0.9, 0.05, away.z * 0.9);
			case BRANCH -> foe.addEffect(new MobEffectInstance(MobEffects.GLOWING, 100), golem);
			default -> {
			}
		}
	}

	/** Each tick of a golem's life: the shield comes down, the second axe falls, the glaive reaches, the gun fires. */
	public static void tick(IronGolem golem) {
		Worn worn = golem.getAttached(WORN);
		if (worn == null || !(golem.level() instanceof ServerLevel level) || !golem.isAlive()) {
			return;
		}
		long now = level.getGameTime();
		Fight fight = FIGHTS.get(golem);
		if (golem.hasAttached(RAISED) && (fight == null || now >= fight.shieldDown)) {
			golem.removeAttached(RAISED);
		}
		if (fight != null && fight.secondOn >= 0 && now >= fight.secondAt) {
			Entity foe = level.getEntity(fight.secondOn);
			fight.secondOn = -1;
			if (foe instanceof LivingEntity living && living.isAlive() && golem.canAttack(living) && golem.isWithinMeleeAttackRange(living)) {
				fight.second = true;
				golem.doHurtTarget(level, living);
				fight.second = false;
			}
		}
		LivingEntity target = golem.getTarget();
		if (target == null || !target.isAlive() || Boolean.TRUE.equals(golem.getAttached(RAISED))) {
			return;
		}
		if (weapon(golem) == Weapon.GLAIVE && now - fight(golem).lastStrike >= GLAIVE_EVERY && !golem.isWithinMeleeAttackRange(target)
			&& golem.getBoundingBox().inflate(GLAIVE_REACH, 0.0, GLAIVE_REACH).intersects(target.getBoundingBox()) && golem.hasLineOfSight(target)) {
			golem.doHurtTarget(level, target);
		}
		if (worn.has(CANNON)) {
			shoot(golem, level, target, now);
		}
	}

	/** The gun on its left shoulder, at a foe not yet in reach of its arms. The ball spares the town ({@link GunBall}), and breaks nothing. */
	private static void shoot(IronGolem golem, ServerLevel level, LivingEntity target, long now) {
		Fight fight = fight(golem);
		double far = golem.distanceToSqr(target);
		if (now < fight.nextShot || far < CANNON_NEAR * CANNON_NEAR || far > CANNON_FAR * CANNON_FAR || !golem.hasLineOfSight(target)) {
			return;
		}
		Vec3 ahead = ahead(golem);
		Vec3 muzzle = golem.position().add(ahead.z * 0.53 + ahead.x * 1.0, 2.6, -ahead.x * 0.53 + ahead.z * 1.0);
		Vec3 to = target.getBoundingBox().getCenter().subtract(muzzle);
		if (to.multiply(1.0, 0.0, 1.0).normalize().dot(ahead) < 0.7) {
			return;
		}
		fight.nextShot = now + CANNON_EVERY;
		// (aimed a little high, for the ball's fall on the way)
		double flight = to.length() / CANNON_SPEED;
		Vec3 aim = to.add(0.0, 0.5 * GunBall.GRAVITY * flight * flight, 0.0).normalize();
		GunBall.shot(level, golem, muzzle, aim, CANNON_SPEED, CANNON_DAMAGE);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 10, 0.12, 0.12, 0.12, 0.03);
		level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 5, 0.06, 0.06, 0.06, 0.02);
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.NEUTRAL, 2.0F, 0.6F);
	}

	/** Whether {@code golem} carries a lit lantern (the client lights the way about it). */
	public static boolean lantern(Entity golem) {
		if (!(golem instanceof IronGolem)) {
			return false;
		}
		Worn worn = golem.getAttached(WORN);
		Kind kind = worn == null ? null : worn.kind();
		return kind != null && worn.has(kind.lamp);
	}

}
