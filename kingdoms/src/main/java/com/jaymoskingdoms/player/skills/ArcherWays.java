package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.ArtKeys;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Spellcraft;
import com.jaymoskingdoms.bosses.Legendary;
import com.jaymoskingdoms.mixin.jobs.HunterDrawAccessor;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.polarbear.PolarBear;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Ranger's archer crossroads (RPG classes patch 5, docs/RpgClasses-Plan.md "rpg-classes-5"; the ideas after the Archers
 * Expansion add-on, which is All Rights Reserved: no name, number or line of it is used). At Ranger level 15, whichever road
 * they took at 10 (Hunter or Beast Master, {@link ClassForks}), a Ranger takes one of three ways with the bow
 * ({@link ClassForks#BOUNTY}, {@link ClassForks#FROST}, {@link ClassForks#WAR}); taking one shuts the other two. Andy's rule
 * holds all through it: every shot spends real arrows or real items, and nothing conjures an arrow.
 * <p>
 * What a way does on its own, with nothing pressed, is a tree perk here; what is pressed is a skill on the skill bar, shown
 * with a bow or crossbow in hand ({@link ArcherSkills}); what is made is an item ({@link ArcherKit}, {@link ArcherGarb}).
 * <ul>
 * <li><b>Bounty hunter</b>: <b>Quick Draw</b> (A1, a perk): the first {@link #QUICK_SHOTS} shots after a rest draw twice as
 * fast, readied again {@link #QUICK_REARM} ticks after the last. Ricochet, the crippling shot and the vanish with its decoys are
 * skills; the gas arrow and the venom flask are made.</li>
 * <li><b>Frost tracker</b>: <b>Chilling Shots</b> (A6, a perk): each arrow that lands lays a chill on the foe, and
 * {@link #CHILL_FREEZE_AT} chills freeze it through, as the ice arts do ({@link Spellcraft#ICE_FREEZE}, scaled by
 * {@link #CHILL_FREEZE_SCALE}). <b>Shatter</b> (A7, a perk): the frost tracker's blows on a chilled foe hit
 * {@link #SHATTER_PER_STACK} harder a chill, and a foe they have chilled strikes {@link #SHATTER_WEAKEN} lighter.
 * <b>Polar Bond</b> (A9, a perk, with the Beast Master's road): the bond takes a polar bear ({@link #befriend}). The volley,
 * the crystal arrow's frost and the ice burst are skills and items.</li>
 * <li><b>War bowman</b>: <b>Point Blank</b> (A13, a perk): an arrow from within {@link #POINT_BLANK_RANGE} blocks hits up to
 * {@link #POINT_BLANK_MOST} harder, the nearer the harder, and knocks the foe back. Double nock, the bursting fire arrow, the
 * pinning shot, the line of fire and the powder keg are skills.</li>
 * </ul>
 * The passives are perks because they ask for nothing to be pressed: a chill is laid by any shot, Point Blank by any close one,
 * and Quick Draw readies itself.
 */
public final class ArcherWays {
	/** Quick Draw: how many shots after a rest draw twice as fast, and how long after the last one it is readied again (ticks). */
	static final int QUICK_SHOTS = 3, QUICK_REARM = 20 * 15;
	/** Chilling Shots: chills that freeze a foe through, and how long a chill lasts with no new one laid (ticks). */
	static final int CHILL_FREEZE_AT = 4, CHILL_TICKS = 20 * 8;
	/** Chilling Shots: the share of the ice arts' freeze a foe chilled through takes (of {@link Spellcraft#ICE_FREEZE}, past frozen). */
	static final float CHILL_FREEZE_SCALE = 0.5F;
	/** Chilling Shots: the slow a frozen foe takes (ticks, level). */
	static final int CHILL_SLOW_TICKS = 20 * 4, CHILL_SLOW_LEVEL = 1;
	/** Shatter: the extra harm a chill on the foe gives the frost tracker's blows, and how much lighter a chilled foe strikes. */
	static final float SHATTER_PER_STACK = 0.10F, SHATTER_WEAKEN = 0.15F;
	/** Point Blank: the range it works within (blocks), the most it adds (at the bow's end), and its shove at the closest. */
	static final double POINT_BLANK_RANGE = 4.0;
	static final float POINT_BLANK_MOST = 0.5F, POINT_BLANK_SHOVE = 0.9F;
	/** Polar Bond: how far the bear strays before it walks back (blocks), and past how far it comes to you at once. */
	static final double BEAR_LEASH = 10.0, BEAR_FAR = 32.0;
	/** Polar Bond: how far the bear looks for its keeper's foe (blocks), and how often it thinks (ticks). */
	static final double BEAR_SIGHT = 16.0;
	static final int BEAR_THINK = 10;
	/** Polar Bond: how lately (ticks) a foe must have hurt the keeper, or been struck by them, for the bear to go for it. */
	static final int BEAR_RECENT = 20 * 5;
	/** The frost's own blue. */
	static final int FROST = 0x9AD8F0;

	/** The tree perks (the skills' are {@link ArcherSkills}'). */
	public static final String QUICK_DRAW = "ranger_quick_draw", CHILL = "ranger_chilling_shots", SHATTER = "ranger_shatter",
		POLAR = "ranger_polar_bond", POINT_BLANK = "ranger_point_blank";

	/** On a befriended polar bear: who keeps it. Saved. */
	static final AttachmentType<UUID> KEEPER = AttachmentRegistry.create(JaymosKingdoms.id("polar_keeper"), b -> b.persistent(UUIDUtil.CODEC));

	/** Quick Draw: shots left at the quick draw, and when the last was spent (game time). */
	private static final class Quick {
		int left = QUICK_SHOTS;
		long spent;
	}

	/** Chills on a foe: how many, until when (game time), and whether their layer shatters them. */
	private static final class Chill {
		int stacks;
		long until;
		boolean shatter;
	}

	private static final Map<UUID, Quick> QUICK = new HashMap<>();
	private static final Map<LivingEntity, Chill> CHILLS = new WeakHashMap<>();
	private static final Set<PolarBear> BEARS = new HashSet<>();

	private ArcherWays() {
	}

	/** From {@link TreePerks#register}. */
	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof AbstractArrow arrow && arrow.tickCount == 0 && !arrow.entityTags().contains(ArcherSkills.SEEN_TAG)
				&& arrow.getOwner() instanceof ServerPlayer archer && ArcherSkills.bowShot(arrow)) {
				// (the tag is saved: an arrow coming back with its chunk isn't a fresh shot)
				arrow.addTag(ArcherSkills.SEEN_TAG);
				loosed(archer);
				ArcherSkills.loosed(level, archer, arrow);
			}
			if (entity instanceof PolarBear bear && bear.hasAttached(KEEPER)) {
				BEARS.add(bear);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!blocked && taken > 0.0F && source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof ServerPlayer archer
				&& entity != archer && entity.level() instanceof ServerLevel level) {
				struck(level, archer, entity, arrow);
				ArcherSkills.struck(level, archer, entity, arrow, base);
			}
		});
		// a killing arrow (the game's after-harm hook skips the dead): a ricochet still flies on, a fire arrow still bursts
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getOwner() instanceof ServerPlayer archer && entity != archer
				&& entity.level() instanceof ServerLevel level) {
				ArcherSkills.struck(level, archer, entity, arrow, 0.0F);
			}
		});
		// a kept bear never mauls its keeper, a player, the townsfolk or its keeper's own, whatever its temper
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (source.getEntity() instanceof PolarBear bear && entity.level() instanceof ServerLevel level && spares(level.getServer(), bear, entity)) {
				bear.stopBeingAngry();
				bear.setTarget(null);
				return false;
			}
			return true;
		});
		ServerTickEvents.END_SERVER_TICK.register(ArcherWays::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> QUICK.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			QUICK.clear();
			CHILLS.clear();
			BEARS.clear();
		});
		ArcherSkills.register();
	}

	/** Whether {@code player} has learned {@code key} on the Ranger's tree (both sides). */
	static boolean has(Player player, String key) {
		return ClassTrees.has(player, key) > 0;
	}

	/** Which way {@code player} took at the second crossroads, or null (both sides). */
	public static @Nullable String way(Player player) {
		for (String way : new String[] {ClassForks.BOUNTY, ClassForks.FROST, ClassForks.WAR}) {
			if (has(player, way)) {
				return way;
			}
		}
		return null;
	}

	// ---- Quick Draw --------------------------------------------------------------------------------------------------------

	/** A bow or crossbow shot of {@code archer}'s left the string: a quick draw spent (one a shot, however many arrows it loosed). */
	private static void loosed(ServerPlayer archer) {
		Quick q = QUICK.get(archer.getUUID());
		long now = archer.level().getGameTime();
		if (q != null && q.left > 0 && q.spent != now && has(archer, QUICK_DRAW)) {
			q.left--;
			q.spent = now;
		}
	}

	/** One tick of every bounty hunter's draw: with a quick draw left, the string comes back twice as fast. */
	private static void quickDraw(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!has(player, QUICK_DRAW)) {
				continue;
			}
			Quick q = QUICK.computeIfAbsent(player.getUUID(), id -> new Quick());
			long now = player.level().getGameTime();
			if (q.left < QUICK_SHOTS && now - q.spent >= QUICK_REARM) {
				q.left = QUICK_SHOTS;
			}
			ItemStack held = player.getUseItem();
			if (q.left > 0 && player.isUsingItem() && held.getItem() instanceof ProjectileWeaponItem) {
				HunterDrawAccessor draw = (HunterDrawAccessor) player;
				if (draw.jaymoskingdoms$left() > 1) {
					draw.jaymoskingdoms$left(draw.jaymoskingdoms$left() - 1);
				}
			}
		}
	}

	// ---- chills, Shatter and Point Blank -----------------------------------------------------------------------------------

	/** An arrow of {@code archer}'s struck {@code foe} (only blows that landed): a chill laid, a close shot's shove. */
	private static void struck(ServerLevel level, ServerPlayer archer, LivingEntity foe, AbstractArrow arrow) {
		if (has(archer, CHILL)) {
			chill(level, archer, foe, 1);
		}
		if (has(archer, POINT_BLANK) && !Legendary.boss(foe)) {
			double d = archer.distanceTo(foe);
			if (d <= POINT_BLANK_RANGE) {
				Vec3 away = foe.position().subtract(archer.position());
				foe.knockback(POINT_BLANK_SHOVE * (1.0 - d / POINT_BLANK_RANGE) + 0.2, -away.x, -away.z, archer.damageSources().arrow(arrow, archer), 1.0F);
				foe.needsSync = true;
			}
		}
	}

	/** {@code by} lays {@code stacks} chills on {@code foe}: at {@link #CHILL_FREEZE_AT}, it freezes through. */
	static void chill(ServerLevel level, ServerPlayer by, LivingEntity foe, int stacks) {
		if (!foe.isAlive() || !foe.canFreeze()) {
			return;
		}
		Chill c = CHILLS.computeIfAbsent(foe, f -> new Chill());
		long now = level.getGameTime();
		if (c.until <= now) {
			c.stacks = 0;
		}
		int before = c.stacks;
		c.stacks = Math.min(CHILL_FREEZE_AT, c.stacks + stacks);
		c.until = now + CHILL_TICKS;
		c.shatter |= has(by, SHATTER);
		int need = foe.getTicksRequiredToFreeze();
		if (c.stacks >= CHILL_FREEZE_AT && (before < CHILL_FREEZE_AT || !foe.isFullyFrozen())) {
			// frozen through, as the ice arts freeze: the cold's own bite and slow, scaled down for a shot
			foe.setTicksFrozen(Math.max(foe.getTicksFrozen(), need + (int) (Spellcraft.ICE_FREEZE * CHILL_FREEZE_SCALE)));
			foe.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CHILL_SLOW_TICKS, CHILL_SLOW_LEVEL), by);
			level.sendParticles(ParticleTypes.SNOWFLAKE, foe.getX(), foe.getY(0.6), foe.getZ(), 24, 0.35, 0.5, 0.35, 0.05);
			Fx.ring(level, foe.position().add(0.0, 0.1, 0.0), foe.getBbWidth() + 0.6F, FROST);
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.6F, 1.6F);
		} else if (c.stacks < CHILL_FREEZE_AT) {
			// the frost creeps in a quarter at a time
			foe.setTicksFrozen(Math.max(foe.getTicksFrozen(), Math.min(need - 1, need * c.stacks / CHILL_FREEZE_AT)));
			level.sendParticles(ParticleTypes.SNOWFLAKE, foe.getX(), foe.getY(0.6), foe.getZ(), 4 + 3 * c.stacks, 0.25, 0.4, 0.25, 0.02);
		}
	}

	/** The chills on {@code foe} now. */
	static int chills(LivingEntity foe) {
		Chill c = CHILLS.get(foe);
		return c == null || c.until <= foe.level().getGameTime() ? 0 : c.stacks;
	}

	/**
	 * What the archer's ways do to a blow (from {@link TreePerks#dealt}): Shatter on a chilled foe and from one; Point Blank on an
	 * arrow loosed close. Nothing here is spent on the blow, so a blow the hurt time turns away costs nothing.
	 */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (!CHILLS.isEmpty() && source.getEntity() instanceof LivingEntity attacker && attacker != target) {
			Chill c = CHILLS.get(attacker);
			if (c != null && c.shatter && c.until > attacker.level().getGameTime()) {
				// a chilled foe's blows land lighter
				amount *= 1.0F - SHATTER_WEAKEN;
			}
		}
		if (!(source.getEntity() instanceof ServerPlayer archer) || target == archer) {
			return amount;
		}
		if (has(archer, SHATTER)) {
			int stacks = chills(target);
			if (stacks > 0) {
				amount *= 1.0F + SHATTER_PER_STACK * stacks;
			}
		}
		if (source.getDirectEntity() instanceof AbstractArrow && has(archer, POINT_BLANK)) {
			double d = archer.distanceTo(target);
			if (d <= POINT_BLANK_RANGE) {
				amount *= 1.0F + POINT_BLANK_MOST * (float) (1.0 - d / POINT_BLANK_RANGE);
			}
		}
		return amount;
	}

	// ---- Polar Bond ------------------------------------------------------------------------------------------------------

	/**
	 * A frost tracker Beast Master's sneak and class key on a polar bear ({@link ClassForks#bond}): one already theirs answers
	 * at once; a wild one is befriended with a raw cod or salmon in hand, which it eats. False when it wasn't that.
	 */
	static boolean befriend(ServerPlayer player, PolarBear bear) {
		if (!has(player, POLAR) || !bear.isAlive() || bear.isBaby()) {
			return false;
		}
		UUID keeper = bear.getAttached(KEEPER);
		if (keeper != null && !keeper.equals(player.getUUID())) {
			return false;
		}
		if (keeper == null) {
			ItemStack fish = player.getMainHandItem();
			if (!fish.is(Items.COD) && !fish.is(Items.SALMON)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.archer.polar_fish"));
				return false;
			}
			fish.consume(1, player);
			bear.setAttached(KEEPER, player.getUUID());
			bear.setPersistenceRequired();
			bear.stopBeingAngry();
			bear.setTarget(null);
			bear.heal(bear.getMaxHealth());
			player.level().playSound(null, bear.getX(), bear.getY(), bear.getZ(), SoundEvents.POLAR_BEAR_AMBIENT, SoundSource.NEUTRAL, 1.0F, 1.0F);
		}
		BEARS.add(bear);
		return true;
	}

	/**
	 * Whether a kept {@code bear} leaves {@code e} be: its keeper, any player, the townsfolk and the realm's golems (unless they
	 * are after the keeper), and the keeper's own pets and followers. False for a wild bear.
	 */
	static boolean spares(MinecraftServer server, PolarBear bear, LivingEntity e) {
		UUID id = bear.getAttached(KEEPER);
		if (id == null) {
			return false;
		}
		if (e instanceof Player || e instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getOwnerReference() != null
			&& id.equals(pet.getOwnerReference().getUUID())) {
			return true;
		}
		ServerPlayer keeper = server.getPlayerList().getPlayer(id);
		return keeper == null ? e instanceof net.minecraft.world.entity.npc.villager.AbstractVillager || e instanceof Folk
			: ClassForks.friend(keeper, e) || ArtKeys.mine(keeper, e);
	}

	/** One thought of a kept bear: its keeper's foe, never its keeper, a villager or the keeper's own; with none, it keeps near. */
	private static boolean keep(MinecraftServer server, PolarBear bear) {
		UUID id = bear.getAttached(KEEPER);
		if (id == null || !bear.isAlive() || bear.isRemoved()) {
			return false;
		}
		LivingEntity target = bear.getTarget();
		if (target != null && spares(server, bear, target)) {
			bear.stopBeingAngry();
			bear.setTarget(null);
		}
		ServerPlayer keeper = server.getPlayerList().getPlayer(id);
		if (keeper == null) {
			// they will be back: it waits where it is
			return true;
		}
		if (!bear.getUUID().equals(keeper.getAttached(ClassForks.BEAST)) || !has(keeper, POLAR)) {
			// bonded with another beast since, or the road is gone: it goes back to the wild
			bear.removeAttached(KEEPER);
			return false;
		}
		if (keeper.level() != bear.level()) {
			return true;
		}
		target = bear.getTarget();
		if (target == null || !target.isAlive()) {
			// what hurt the keeper lately, else what the keeper struck lately (as a tamed wolf goes for them)
			int now = keeper.tickCount;
			LivingEntity wanted = keeper.getLastHurtByMob() != null && now - keeper.getLastHurtByMobTimestamp() <= BEAR_RECENT
				? keeper.getLastHurtByMob()
				: keeper.getLastHurtMob() != null && now - keeper.getLastHurtMobTimestamp() <= BEAR_RECENT ? keeper.getLastHurtMob() : null;
			if (wanted != null && wanted.isAlive() && wanted != bear && !spares(server, bear, wanted) && wanted.level() == bear.level()
				&& wanted.distanceTo(bear) < BEAR_SIGHT * 2) {
				bear.setTarget(wanted);
				return true;
			}
			double d = bear.distanceTo(keeper);
			if (d > BEAR_FAR) {
				bear.teleportTo(keeper.getX(), keeper.getY(), keeper.getZ());
				bear.getNavigation().stop();
			} else if (d > BEAR_LEASH) {
				bear.getNavigation().moveTo(keeper, 1.2);
			}
		}
		return true;
	}

	private static void tick(MinecraftServer server) {
		quickDraw(server);
		if (server.getTickCount() % BEAR_THINK == 0 && !BEARS.isEmpty()) {
			for (Iterator<PolarBear> it = BEARS.iterator(); it.hasNext();) {
				if (!keep(server, it.next())) {
					it.remove();
				}
			}
		}
		if (server.getTickCount() % 40 == 0 && !CHILLS.isEmpty()) {
			CHILLS.entrySet().removeIf(e -> !e.getKey().isAlive() || e.getValue().until <= e.getKey().level().getGameTime());
		}
	}
}
