package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.ArtKeys;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.mixin.LivingEntityLastHurtAccessor;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Way of Force (RPG classes patch 4, docs/RpgClasses-Plan.md "rpg-classes-4"; Andy, 2026-12-02: the Forcemaster "should extend
 * out of monk"): the third road at the Monk's level 10 crossroads, beside Open Hand and Iron Body ({@link KiArts}). The road's
 * bar skills are {@link ForceSkills}'; this keeps what runs under them:
 * <ul>
 * <li><b>Force</b> (F1): a gauge of its own, kept apart from ki and built in the fight. Each fist blow that lands gives
 * {@link #GAIN_BLOW}; each hit of a Force move gives {@link #GAIN_MOVE} (moves that spend force don't build it back). It is
 * counted after the blow, so a blow the foe's hurt time turns away gives nothing. With no blow given or taken for
 * {@link #EBB_AFTER} ticks it ebbs, {@link #EBB_PER_SECOND} a second. While it is full, a fist blow carries {@link #FULL_MAGIC}
 * of itself again as magic harm. Drawn as a thin bar by the hotbar ({@code WayOfForceClient}).</li>
 * <li><b>Stone Fists</b> (F2, its stance from the bar): for {@link #STONE_TICKS} ticks the fists land {@link #STONE_DAMAGE} times
 * as hard, and each blow has a {@link #STONE_STUN_CHANCE} chance to stun ({@link HeldFast#afflict}, so a Grit save may turn it
 * and the great foes shrug it off). It works beside the Stunning Blow and takes nothing from it.</li>
 * <li><b>Hundred Fists</b> (F6): the held finish to a Flurry. With the class key still held as the flurry's last blow lands,
 * quick punches pour onto the foe in front, one every {@link #HUNDRED_GAP} ticks, each draining {@link #HUNDRED_DRAIN} force,
 * until the force is gone or the key is let go. The key's hold comes from this player's client ({@link Hold}).</li>
 * <li><b>Binding Light</b> (F5's mark): a mote of light stuck on a foe. Up to {@link #BIND_MOST} stack; each burns
 * {@link #BIND_BURN} magic harm a second and takes {@link #BIND_WEAKEN} off the foe's blows, for {@link #BIND_TICKS} ticks
 * from the last one thrown.</li>
 * </ul>
 */
public final class WayOfForce {
	/** The road and its perks (class tree keys). */
	public static final String FORCE = "monk_force", STONE_FISTS = "monk_stone_fists", RUSHING_FISTS = "monk_rushing_fists",
		GREAT_PALM = "monk_great_palm", BINDING_LIGHT = "monk_binding_light", HUNDRED_FISTS = "monk_hundred_fists",
		FORCE_SPHERE = "monk_force_sphere";
	/** The gauge (0 to 1): what a landed fist blow gives, and what each hit of a Force move gives. */
	static final float GAIN_BLOW = 0.08F, GAIN_MOVE = 0.15F;
	/** With no blow given or taken for this long (ticks) the force ebbs, this share a second. */
	static final int EBB_AFTER = 20 * 8;
	static final float EBB_PER_SECOND = 0.1F;
	/** Full force: a fist blow carries this share of itself again as magic harm. */
	static final float FULL_MAGIC = 0.25F;
	/** Stone Fists: how long the stance holds (ticks), how much harder the fists land, the chance a blow stuns and for how long (ticks). */
	public static final int STONE_TICKS = 20 * 10;
	static final float STONE_DAMAGE = 1.2F, STONE_STUN_CHANCE = 0.2F;
	static final int STONE_STUN_TICKS = 30;
	/** Hundred Fists: the gap between punches (ticks), the force each drains, each punch's share of your attack, its reach (blocks). */
	static final int HUNDRED_GAP = 3;
	static final float HUNDRED_DRAIN = 0.04F, HUNDRED_SHARE = 0.4F;
	static final double HUNDRED_REACH = 3.5;
	/** Hundred Fists: with no foe in front for this long (ticks) it stops. */
	static final int HUNDRED_LOST = 10;
	/** Binding Light: the most stacks on one foe, how long they last from the last one (ticks), the burn a stack a second, the share a stack takes off the foe's blows. */
	static final int BIND_MOST = 3, BIND_TICKS = 20 * 10;
	static final float BIND_BURN = 0.5F, BIND_WEAKEN = 0.1F;
	/** The force's colours: the pale gold it builds in, the near-white of the light. */
	public static final int COLOUR = 0xE8D498, LIGHT = 0xFFF6D8;

	/** The force (0 to 1), synced to its own player for the bar. Not kept. */
	public static final AttachmentType<Float> GAUGE = AttachmentRegistry.create(JaymosKingdoms.id("monk_force"),
		builder -> builder.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));
	/** Until when (game time) Stone Fists holds, synced to its own player (the bar's grey rim). Not kept. */
	public static final AttachmentType<Long> STONE_UNTIL = AttachmentRegistry.create(JaymosKingdoms.id("monk_stone_fists"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));

	/** The class key (or the second class's, for a Monk taken second) held down, as this player's client says. */
	public record Hold(boolean down) implements CustomPacketPayload {
		public static final Type<Hold> TYPE = new Type<>(JaymosKingdoms.id("monk_force_hold"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Hold> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.down), buf -> new Hold(buf.readBoolean()));

		@Override
		public Type<Hold> type() {
			return TYPE;
		}
	}

	/** A Hundred Fists under way: on whom, the next punch (game time), and the last time a foe was in front. */
	private static final class Hundred {
		LivingEntity target;
		long next, seen;

		Hundred(LivingEntity target, long now) {
			this.target = target;
			this.next = now + HUNDRED_GAP;
			this.seen = now;
		}
	}

	/** Binding Light on a foe: whose, how many, until when, the next burn (game time). */
	private static final class Bound {
		UUID by;
		int stacks;
		long until, burn;

		Bound(UUID by, int stacks, long until, long burn) {
			this.by = by;
			this.stacks = stacks;
			this.until = until;
			this.burn = burn;
		}
	}

	/** When each Monk last fought (game time), for the ebb. */
	private static final Map<UUID, Long> FOUGHT = new HashMap<>();
	private static final Set<UUID> HELD = new HashSet<>();
	private static final Map<UUID, Hundred> HUNDREDS = new HashMap<>();
	private static final Map<LivingEntity, Bound> BOUND = new WeakHashMap<>();
	/** One of the road's own blows landing now (it builds force its own way and carries no full-force harm). */
	private static boolean moving;
	/** The road's magic landing now (full force's harm, a burn, the sphere's beam): not a fist blow at all. */
	private static boolean magic;

	private WayOfForce() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Hold.TYPE, Hold.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Hold.TYPE, (payload, context) -> held(context.player(), payload.down()));
		ServerLivingEntityEvents.AFTER_DAMAGE.register(WayOfForce::damaged);
		ServerTickEvents.END_SERVER_TICK.register(WayOfForce::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FOUGHT.clear();
			HELD.clear();
			HUNDREDS.clear();
			BOUND.clear();
		});
	}

	private static void forget(UUID id) {
		FOUGHT.remove(id);
		HELD.remove(id);
		HUNDREDS.remove(id);
	}

	/** Whether {@code player} is a Monk with the tree perk {@code key} (both sides). */
	public static boolean has(Player player, String key) {
		return KiArts.has(player, key);
	}

	// ---- the gauge -------------------------------------------------------------------------------------------------------

	/** {@code player}'s force, 0 to 1 (both sides). */
	public static float gauge(Player player) {
		Float f = player.getAttached(GAUGE);
		return f == null ? 0.0F : f;
	}

	/** Whether {@code player}'s force is full (both sides). */
	public static boolean full(Player player) {
		return gauge(player) >= 0.999F;
	}

	/** Whether {@code player} stands in Stone Fists now (both sides). */
	public static boolean stone(Player player) {
		Long until = player.getAttached(STONE_UNTIL);
		return until != null && until > player.level().getGameTime();
	}

	/** Sets {@code player}'s force: synced to them only when it changes (a full gauge struck again sends nothing). */
	private static void set(ServerPlayer player, float force) {
		force = Math.clamp(force, 0.0F, 1.0F);
		if (force == gauge(player)) {
			return;
		}
		if (force <= 0.0F) {
			player.removeAttached(GAUGE);
		} else {
			player.setAttached(GAUGE, force);
		}
	}

	/** {@code monk}'s force grows by {@code share} (nothing off the road); a chime as it fills. */
	static void gain(ServerPlayer monk, float share) {
		if (!has(monk, FORCE)) {
			return;
		}
		boolean was = full(monk);
		set(monk, gauge(monk) + share);
		FOUGHT.put(monk.getUUID(), monk.level().getGameTime());
		if (!was && full(monk)) {
			monk.level().playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.5F);
			monk.level().sendParticles(Fx.mote(LIGHT, 0.7F), monk.getX(), monk.getY(1.0), monk.getZ(), 8, 0.35, 0.4, 0.35, 0.02);
		}
	}

	/** Spends {@code share} of {@code monk}'s force: false, and nothing spent, if there isn't that much. */
	static boolean spend(ServerPlayer monk, float share) {
		float has = gauge(monk);
		if (has + 1.0E-4F < share) {
			return false;
		}
		set(monk, has - share);
		FOUGHT.put(monk.getUUID(), monk.level().getGameTime());
		return true;
	}

	/** Spends all of {@code monk}'s force: what there was. */
	static float spendAll(ServerPlayer monk) {
		float has = gauge(monk);
		set(monk, 0.0F);
		return has;
	}

	/** Stone Fists taken up for {@link #STONE_TICKS}. */
	static void stoneFists(ServerPlayer monk) {
		monk.setAttached(STONE_UNTIL, monk.level().getGameTime() + STONE_TICKS);
	}

	// ---- the blows -------------------------------------------------------------------------------------------------------

	/** Whether the road's own magic is landing now: not a fist blow ({@link Monks#struck} leaves it be). */
	static boolean magic() {
		return magic;
	}

	/** (From {@link Monks#struck}) a fist blow of {@code monk}'s on its way: Stone Fists lands it harder. */
	static float struck(ServerPlayer monk, float amount) {
		return stone(monk) && has(monk, STONE_FISTS) ? amount * STONE_DAMAGE : amount;
	}

	/** After a blow lands: force for a fist blow, Stone Fists' stun, full force's magic; any blow given or taken is fighting. */
	private static void damaged(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
		if (taken <= 0.0F || magic) {
			return;
		}
		if (victim instanceof ServerPlayer hurt && source.getEntity() instanceof LivingEntity && source.getEntity() != hurt && gauge(hurt) > 0.0F) {
			FOUGHT.put(hurt.getUUID(), hurt.level().getGameTime());
		}
		if (!(source.getEntity() instanceof ServerPlayer monk) || source.getDirectEntity() != monk || victim == monk || blocked
			|| !source.is(DamageTypes.PLAYER_ATTACK) || !has(monk, FORCE) || !Monks.fists(monk.getMainHandItem())) {
			return;
		}
		ServerLevel level = monk.level();
		FOUGHT.put(monk.getUUID(), level.getGameTime());
		if (victim.isAlive() && stone(monk) && has(monk, STONE_FISTS) && monk.getRandom().nextFloat() < STONE_STUN_CHANCE
			&& HeldFast.afflict(victim, STONE_STUN_TICKS)) {
			level.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY(0.6), victim.getZ(), 10, 0.3, 0.3, 0.3, 0.2);
			level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.STONE_HIT, SoundSource.PLAYERS, 0.9F, 0.7F);
		}
		if (moving) {
			return;
		}
		boolean wasFull = full(monk);
		gain(monk, GAIN_BLOW);
		if (wasFull && victim.isAlive()) {
			sideHarm(level, monk, victim, taken * FULL_MAGIC);
			level.sendParticles(Fx.mote(LIGHT, 0.6F), victim.getX(), victim.getY(0.6), victim.getZ(), 6, 0.25, 0.3, 0.25, 0.03);
		}
	}

	/**
	 * Magic harm from {@code monk} riding on a blow already landed (full force's share, a binding light's burn): it gets past the
	 * hurt time the blow left, and puts that hurt time back as it was after, so the next blow is turned away (or let through)
	 * just as it would have been.
	 */
	static void sideHarm(ServerLevel level, ServerPlayer monk, LivingEntity victim, float harm) {
		if (harm <= 0.0F || !victim.isAlive()) {
			return;
		}
		LivingEntityLastHurtAccessor last = (LivingEntityLastHurtAccessor) victim;
		float lastHurt = last.jaymoskingdoms$lastHurt();
		int cooldown = victim.damageCooldownTime;
		magic = true;
		try {
			victim.damageCooldownTime = 0;
			victim.hurtServer(level, monk.damageSources().indirectMagic(monk, monk), harm);
		} finally {
			magic = false;
			last.jaymoskingdoms$setLastHurt(Math.max(lastHurt, last.jaymoskingdoms$lastHurt()));
			victim.damageCooldownTime = Math.max(cooldown, 0);
		}
	}

	/** One of the road's own magic blows ({@link ForceSkills}' sphere): {@code harm} as magic from {@code monk}, through the hurt time. */
	static boolean magicBlow(ServerLevel level, ServerPlayer monk, LivingEntity victim, float harm) {
		magic = true;
		try {
			victim.damageCooldownTime = 0;
			victim.damageCooldownTime = 0;
			return victim.hurtServer(level, monk.damageSources().indirectMagic(monk, monk), harm);
		} finally {
			magic = false;
		}
	}

	/** One of the road's own fist blows ({@link ForceSkills}, Hundred Fists): {@code harm} from {@code monk}'s fist, through the hurt time. */
	static boolean fistBlow(ServerLevel level, ServerPlayer monk, LivingEntity victim, float harm) {
		if (harm <= 0.0F || !victim.isAlive() || !CombatArts.strikesOnly(monk, victim)) {
			return false;
		}
		moving = true;
		try {
			victim.damageCooldownTime = 0;
			victim.damageCooldownTime = 0;
			return victim.hurtServer(level, monk.damageSources().playerAttack(monk), harm);
		} finally {
			moving = false;
		}
	}

	/** {@code monk}'s attack as it stands (the fists' own, the Monk's and the knuckles'): what the road's blows are measured by. */
	static float attack(ServerPlayer monk) {
		return (float) monk.getAttributeValue(Attributes.ATTACK_DAMAGE);
	}

	// ---- Binding Light ---------------------------------------------------------------------------------------------------

	/** A binding light sticks to {@code foe}: one more stack (up to {@link #BIND_MOST}), and the time starts over. */
	static void bind(ServerLevel level, ServerPlayer monk, LivingEntity foe) {
		long now = level.getGameTime();
		Bound b = BOUND.get(foe);
		if (b == null || b.until <= now) {
			BOUND.put(foe, new Bound(monk.getUUID(), 1, now + BIND_TICKS, now + 20));
		} else {
			b.by = monk.getUUID();
			b.stacks = Math.min(BIND_MOST, b.stacks + 1);
			b.until = now + BIND_TICKS;
		}
		Fx.ring(level, foe.getBoundingBox().getCenter(), 0.5F + 0.2F * stacks(foe), LIGHT);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.AMETHYST_CLUSTER_HIT, SoundSource.PLAYERS, 0.9F, 1.6F);
	}

	/** The binding lights on {@code foe} now. */
	static int stacks(LivingEntity foe) {
		Bound b = BOUND.get(foe);
		return b == null || b.until <= foe.level().getGameTime() ? 0 : b.stacks;
	}

	/** (From {@link TreePerks#dealt}) a blow from a foe bound in light lands lighter. */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (!BOUND.isEmpty() && source.getEntity() instanceof LivingEntity attacker && attacker != target) {
			int stacks = stacks(attacker);
			if (stacks > 0) {
				amount *= 1.0F - BIND_WEAKEN * stacks;
			}
		}
		return amount;
	}

	// ---- Hundred Fists ---------------------------------------------------------------------------------------------------

	private static void held(ServerPlayer player, boolean down) {
		if (down) {
			HELD.add(player.getUUID());
		} else {
			HELD.remove(player.getUUID());
		}
	}

	/** (From {@link KiArts}) a flurry's last blow landed on {@code target}: with the key still held, the Hundred Fists begins. */
	static void flurryDone(ServerPlayer monk, LivingEntity target) {
		if (!HELD.contains(monk.getUUID()) || !has(monk, HUNDRED_FISTS) || gauge(monk) <= 0.0F || !target.isAlive()) {
			return;
		}
		HUNDREDS.put(monk.getUUID(), new Hundred(target, monk.level().getGameTime()));
		monk.level().playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.BREEZE_WHIRL, SoundSource.PLAYERS, 0.7F, 1.6F);
	}

	/** Whether {@code monk} is pouring out a Hundred Fists now. */
	static boolean pouring(ServerPlayer monk) {
		return HUNDREDS.containsKey(monk.getUUID());
	}

	/** One tick of a Hundred Fists: false when it's over. */
	private static boolean hundred(ServerPlayer monk, Hundred h, long now) {
		if (!monk.isAlive() || !HELD.contains(monk.getUUID()) || gauge(monk) <= 0.0F || !Monks.fists(monk.getMainHandItem())
			|| HeldFast.locked(monk) || !has(monk, HUNDRED_FISTS)) {
			return false;
		}
		if (now < h.next) {
			return true;
		}
		LivingEntity target = inFront(monk, h.target) ? h.target : ArtKeys.sight(monk, HUNDRED_REACH, e -> foe(monk, e));
		if (target == null) {
			return now - h.seen < HUNDRED_LOST;
		}
		h.target = target;
		h.seen = now;
		h.next = now + HUNDRED_GAP;
		ServerLevel level = monk.level();
		monk.swing((now / HUNDRED_GAP) % 2 == 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		fistBlow(level, monk, target, attack(monk) * HUNDRED_SHARE);
		set(monk, gauge(monk) - HUNDRED_DRAIN);
		FOUGHT.put(monk.getUUID(), now);
		Vec3 at = target.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 3, 0.25, 0.3, 0.25, 0.15);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.6F, 1.3F + monk.getRandom().nextFloat() * 0.4F);
		return true;
	}

	/**
	 * Whether {@code e} is a foe the punches may move on to once the first is gone: a monster, or a beast set on {@code monk} or
	 * that last struck them. Never a bystander (a villager, a horse, a friend) who steps in front.
	 */
	private static boolean foe(ServerPlayer monk, LivingEntity e) {
		return !ArtKeys.mine(monk, e) && !(e instanceof Player)
			&& (e instanceof Enemy || e instanceof Mob mob && mob.getTarget() == monk || e == monk.getLastHurtByMob());
	}

	/** Whether {@code target} is still before {@code monk}: alive, near, in front and in plain sight. */
	private static boolean inFront(ServerPlayer monk, @Nullable LivingEntity target) {
		if (target == null || !target.isAlive() || target.level() != monk.level() || monk.distanceTo(target) > HUNDRED_REACH) {
			return false;
		}
		Vec3 to = target.getBoundingBox().getCenter().subtract(monk.getEyePosition());
		return to.lengthSqr() < 1.0 || to.normalize().dot(monk.getLookAngle()) > 0.3 && monk.hasLineOfSight(target);
	}

	// ---- the tick --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!HUNDREDS.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Hundred>> it = HUNDREDS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Hundred> e = it.next();
				ServerPlayer monk = server.getPlayerList().getPlayer(e.getKey());
				if (monk == null || !hundred(monk, e.getValue(), monk.level().getGameTime())) {
					it.remove();
				}
			}
		}
		if (!BOUND.isEmpty()) {
			for (Iterator<Map.Entry<LivingEntity, Bound>> it = BOUND.entrySet().iterator(); it.hasNext();) {
				Map.Entry<LivingEntity, Bound> e = it.next();
				LivingEntity foe = e.getKey();
				Bound b = e.getValue();
				if (foe.isRemoved() || !foe.isAlive() || !(foe.level() instanceof ServerLevel level) || level.getGameTime() >= b.until) {
					it.remove();
					continue;
				}
				long now = level.getGameTime();
				if (now % 5 == 0) {
					Vec3 at = foe.getBoundingBox().getCenter();
					level.sendParticles(Fx.mote(LIGHT, 0.45F), at.x, at.y, at.z, b.stacks, foe.getBbWidth() * 0.4, foe.getBbHeight() * 0.3,
						foe.getBbWidth() * 0.4, 0.0);
				}
				if (now >= b.burn) {
					b.burn = now + 20;
					ServerPlayer by = server.getPlayerList().getPlayer(b.by);
					if (by != null && by.level() == level) {
						sideHarm(level, by, foe, BIND_BURN * b.stacks);
					}
				}
			}
		}
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Long stone = player.getAttached(STONE_UNTIL);
			if (stone != null && stone <= player.level().getGameTime()) {
				player.removeAttached(STONE_UNTIL);
			}
			if (gauge(player) <= 0.0F) {
				continue;
			}
			long now = player.level().getGameTime();
			if (!has(player, FORCE)) {
				player.removeAttached(GAUGE);
			} else if (now - FOUGHT.getOrDefault(player.getUUID(), now) >= EBB_AFTER && !pouring(player)) {
				set(player, gauge(player) - EBB_PER_SECOND);
			} else {
				FOUGHT.putIfAbsent(player.getUUID(), now);
			}
		}
	}

	/** Whether {@code player} is a Monk on the Way of Force (both sides). */
	public static boolean onRoad(Player player) {
		return Classes.is(player, PlayerClass.MONK) && has(player, FORCE);
	}
}
