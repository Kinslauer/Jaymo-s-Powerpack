package com.jaymoskitchen.ragdoll;

import com.jaymoskitchen.JaymosKitchen;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.1) Living players knocked limp: a crash, a blast, a cart running them over, a hard landing. Their own client
 * simulates the ragdoll; the server relays it and keeps the last one (a limp player who dies leaves that body).
 * (0.5.3) Hits and landings are judged here by the damage they really did, so a dash, zip or launch never knocks
 * anyone down, and a landing whose fall damage was negated (Smoke, slow falling, a power's cushion) doesn't either.
 * (0.5.13) Another mod can also hold a player limp ({@link #addHold}): while a hold says so (Jaymo's Powers: downed in
 * water) they go limp at once and stay so, whatever the time or the water, and the body floats.
 */
public final class LivingRagdolls {
	/** A limp player whose client sends no pose for this long (ticks) is let up. */
	private static final int STALE_TICKS = 60;
	/** A dead player's last body is kept this long (ticks) for the corpse, then forgotten. */
	private static final int DEATH_KEEP_TICKS = 20;
	/** A relayed body must be about player-sized and this near the player (blocks), or it's thrown away. */
	private static final float MIN_SIZE = 0.1F, MAX_SIZE = 8.0F;
	private static final double MAX_OFFSET = 32.0;
	/** A landing that really hurt this much (damage taken, half-hearts) may knock them limp. */
	private static final float HARD_LANDING = 6.0F;
	/**
	 * (0.5.74) A hit's own push away from where it came from (blocks a tick), and its lift: only a topple, so they fall
	 * where they stand. Andy: "you should just fall where you stand or a bit further if knocked back". Any real knockback
	 * (the blow's, a blast's, a power's) is already in their speed on their client, which adds it (LimpController).
	 */
	private static final double HIT_FLING = 0.1, HIT_LIFT = 0.04;
	/**
	 * A heavy blow floors a player only this often, and only a blast or one that knocks them back
	 * ({@link #knocksBack}). Andy (2026-11-28): "Players are knocked on the ground far too easily. lower that chance by 80%
	 * and require targeted hits to the legs, knockback or explosions" (blows to the legs are Powers' LegFell).
	 * Then (same day): "players 1 in 5, npcs 1 in 2" (NPCs: MobRagdolls). Then (2026-12-27): "i'd also like player knockdowns
	 * to happen 80% less", so 1 in 25; and what always floored them (a hard landing, a big snowball, an elytra crash) does
	 * 1 time in 5 ({@link #SURE_FLOOR_CHANCE}). Each also asks how well they keep their feet ({@link #addFooting}).
	 */
	public static final float PLAYER_FLOOR_CHANCE = 0.04F, SURE_FLOOR_CHANCE = 0.2F;
	/** A hard landing tips them forward this fast (their own speed is added on their client). */
	private static final double LANDING_TIP = 0.2;

	/** On a player lying limp (synced to everyone, not saved): everyone draws them as the relayed ragdoll. */
	public static final AttachmentType<Boolean> LIMP = AttachmentRegistry.create(JaymosKitchen.id("limp"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL.cast(), AttachmentSyncPredicate.all()));

	/** Server: what we know of each limp player. */
	private static final class Entry {
		RagdollSnapshot snapshot;
		long lastPose;
		/** The game tick of the last relayed pose (one a tick at most). */
		long lastRelay = -1;
		int deadFor;
	}

	private static final Map<UUID, Entry> ENTRIES = new ConcurrentHashMap<>();
	/** Anything that says no (a power that has hold of the player). */
	private static final List<Predicate<Player>> VETOES = new CopyOnWriteArrayList<>();
	/** (0.5.13) Anything that keeps a player limp for as long as it says so. */
	private static final List<Predicate<Player>> HOLDS = new CopyOnWriteArrayList<>();
	private static final List<java.util.function.ToDoubleFunction<Player>> FOOTING = new CopyOnWriteArrayList<>();
	private static final List<java.util.function.Function<Player, double @Nullable []>> GRIPS = new CopyOnWriteArrayList<>();
	/** How hard the local limp player last heaved against a grip (0 to 1), for their client's thrash; and when. */
	private static volatile float flail;
	/** Client only: whether the local player is limp right now, set by the client (so common code needn't touch client classes). */
	private static volatile @Nullable Predicate<Player> local;

	private LivingRagdolls() {
	}

	public static void register() {
		if (com.jaymoskitchen.compat.RagdollifiedCompat.reactionsLoaded()) {
			// Ragdollified Reactions does the crashes, blasts and hard landings
			return;
		}
		ServerPlayNetworking.registerGlobalReceiver(RagdollNet.Limp.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (payload.on()) {
				if (player.isAlive() && !player.isSpectator() && !vetoed(player)) {
					player.setAttached(LIMP, true);
					Entry entry = ENTRIES.computeIfAbsent(player.getUUID(), id -> new Entry());
					entry.lastPose = player.level().getGameTime();
				}
			} else {
				boolean was = isLimp(player);
				RagdollBody lying = was && player.isAlive() ? lastBody(player) : null;
				player.removeAttached(LIMP);
				// a player who died limp keeps their body for the corpse
				if (player.isAlive()) {
					ENTRIES.remove(player.getUUID());
				}
				if (lying != null && !vetoed(player)) {
					// up off the ground with weight, as a mob does (GetUp), from how the body lay
					GetUp.start(player, MobRagdolls.faceUp(lying), lying.yaw());
				}
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(RagdollNet.Hurry.TYPE, (payload, ctx) -> GetUp.hurry(ctx.player()));
		ServerPlayNetworking.registerGlobalReceiver(RagdollNet.LimpPose.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (!isLimp(player)) {
				return;
			}
			RagdollSnapshot snapshot = payload.snapshot();
			if (!believable(player, snapshot)) {
				return;
			}
			Entry entry = ENTRIES.computeIfAbsent(player.getUUID(), id -> new Entry());
			long now = player.level().getGameTime();
			entry.snapshot = snapshot;
			entry.lastPose = now;
			if (entry.lastRelay != now) {
				entry.lastRelay = now;
				RagdollNet.sendAround(player, snapshot, player);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			Iterator<Map.Entry<UUID, Entry>> it = ENTRIES.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<UUID, Entry> e = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (player == null) {
					it.remove();
				} else if (!player.isAlive()) {
					player.removeAttached(LIMP);
					if (++e.getValue().deadFor > DEATH_KEEP_TICKS) {
						it.remove();
					}
				} else if (player.level().getGameTime() - e.getValue().lastPose > STALE_TICKS) {
					player.removeAttached(LIMP);
					it.remove();
				} else if (vetoed(player)) {
					// a power took hold of them: they're let up (their client sees the attachment go)
					player.removeAttached(LIMP);
					it.remove();
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity instanceof ServerPlayer player && !blocked && damageTaken > 0.0F && player.isAlive() && !isLimp(player)) {
				knockFrom(player, source, baseDamage, damageTaken);
			}
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			newPlayer.removeAttached(LIMP);
			ENTRIES.remove(oldPlayer.getUUID());
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			handler.player.removeAttached(LIMP);
			ENTRIES.remove(handler.player.getUUID());
		});
	}

	/** A client's body for itself: a real shape, a sane size, all its points, and lying where the player is. */
	private static boolean believable(ServerPlayer player, RagdollSnapshot s) {
		if (s.shape() < 0 || s.shape() >= RagdollRig.Shape.values().length) {
			return false;
		}
		// written so NaN fails every test
		if (!(s.width() >= MIN_SIZE && s.width() <= MAX_SIZE && s.height() >= MIN_SIZE && s.height() <= MAX_SIZE)) {
			return false;
		}
		if (!(Math.abs(s.x() - player.getX()) <= MAX_OFFSET && Math.abs(s.y() - player.getY()) <= MAX_OFFSET
			&& Math.abs(s.z() - player.getZ()) <= MAX_OFFSET)) {
			return false;
		}
		return s.count() == s.rig().count && s.points().length == s.count() * 3;
	}

	/** True while {@code entity} is a player lying limp. */
	public static boolean isLimp(Entity entity) {
		if (!(entity instanceof Player player)) {
			return false;
		}
		if (entity.getAttached(LIMP) != null) {
			return true;
		}
		Predicate<Player> hook = local;
		return hook != null && hook.test(player);
	}

	/** The body {@code player} lies in now if they're limp (a copy, at rest), else null. */
	public static RagdollBody lastBody(ServerPlayer player) {
		Entry entry = ENTRIES.get(player.getUUID());
		return entry == null || entry.snapshot == null ? null : entry.snapshot.body();
	}

	/** Knocks {@code player} limp, flinging them this fast (blocks a tick): their client takes it from here. */
	public static void knock(ServerPlayer player, double vx, double vy, double vz) {
		if (player.isAlive() && !player.isSpectator() && !vetoed(player)) {
			ServerPlayNetworking.send(player, new RagdollNet.Knock((float) vx, (float) vy, (float) vz));
		}
	}

	/**
	 * Only damage that really landed counts: a big blow or blast, one that takes a big share of their health, a solid
	 * swing of a big blade (see {@link HeavyHits}), or a fall that hurt. Negated falls (Smoke, a power's cushion) never
	 * get here, and slow falling never counts.
	 */
	private static void knockFrom(ServerPlayer player, DamageSource source, float baseDamage, float damageTaken) {
		if (source.is(DamageTypeTags.IS_FALL)) {
			if (damageTaken >= HARD_LANDING && floors(player, SURE_FLOOR_CHANCE) && !player.hasEffect(MobEffects.SLOW_FALLING)) {
				Vec3 look = player.getLookAngle();
				double flat = Math.hypot(look.x, look.z);
				if (flat < 1.0E-4) {
					knock(player, 0.0, 0.0, 0.0);
				} else {
					knock(player, look.x / flat * LANDING_TIP, 0.0, look.z / flat * LANDING_TIP);
				}
			}
			return;
		}
		Vec3 from = source.getSourcePosition();
		if (!HeavyHits.heavy(player, source, baseDamage, damageTaken)) {
			// small hits, and anything that comes from nowhere (fire, drowning, starving, magic)
			return;
		}
		if (!source.is(DamageTypeTags.IS_EXPLOSION) && !knocksBack(player, source) || !floors(player, PLAYER_FLOOR_CHANCE)) {
			// a heavy blow that doesn't throw them back only staggers them; and even a throwing one floors them seldom
			return;
		}
		double dx = from == null ? 0.0 : player.getX() - from.x, dz = from == null ? 0.0 : player.getZ() - from.z;
		double flat = Math.hypot(dx, dz);
		if (flat < 1.0E-4) {
			knock(player, 0.0, HIT_LIFT, 0.0);
		} else {
			knock(player, dx / flat * HIT_FLING, HIT_LIFT, dz / flat * HIT_FLING);
		}
	}

	/**
	 * Whether a blow throws {@code player} back past a plain hit's push: from a body that hits for knockback (a ravager,
	 * a hoglin), a weapon or shot that adds it (Knockback, Punch), or a player's sprinting swing.
	 */
	static boolean knocksBack(LivingEntity player, DamageSource source) {
		float knock = 0.0F;
		Entity by = source.getEntity();
		if (by instanceof LivingEntity attacker && source.getDirectEntity() == attacker) {
			AttributeInstance attribute = attacker.getAttribute(Attributes.ATTACK_KNOCKBACK);
			if (attribute != null) {
				knock += (float) attribute.getValue();
			}
			if (attacker instanceof Player hitter && hitter.isSprinting()) {
				knock += 1.0F;
			}
		}
		ItemStack weapon = source.getWeaponItem();
		if (weapon != null && !weapon.isEmpty() && player.level() instanceof net.minecraft.server.level.ServerLevel level) {
			knock = EnchantmentHelper.modifyKnockback(level, weapon, player, source, knock);
		}
		return knock > 0.0F;
	}

	/** Another mod's say: any veto that returns true keeps that player from going limp (and lets them up if they are). */
	public static void addVeto(Predicate<Player> veto) {
		VETOES.add(veto);
	}

	/** Another mod's say: the share of falls left to a player who keeps their feet well (0 never, 1 as anyone). Asked on both sides. */
	public static void addFooting(java.util.function.ToDoubleFunction<Player> share) {
		FOOTING.add(share);
	}

	/** Whether a knock that floors players {@code chance} of the time floors {@code player} now. */
	public static boolean floors(Player player, float chance) {
		double c = chance;
		for (java.util.function.ToDoubleFunction<Player> share : FOOTING) {
			try {
				c *= Math.clamp(share.applyAsDouble(player), 0.0, 1.0);
			} catch (RuntimeException e) {
				// a broken say changes nothing
			}
		}
		return player.getRandom().nextFloat() < c;
	}

	public static boolean vetoed(Player player) {
		for (Predicate<Player> veto : VETOES) {
			try {
				if (veto.test(player)) {
					return true;
				}
			} catch (RuntimeException e) {
				// a broken veto doesn't hold anyone up
			}
		}
		return false;
	}

	/**
	 * (0.5.13) Another mod's say: while any hold returns true for a player they lie limp (going limp at once if they
	 * weren't, and not getting up, in water or out, until it lets go). A veto still wins. Asked on the player's client.
	 */
	public static void addHold(Predicate<Player> hold) {
		HOLDS.add(hold);
	}

	public static boolean held(Player player) {
		for (Predicate<Player> hold : HOLDS) {
			try {
				if (hold.test(player)) {
					return true;
				}
			} catch (RuntimeException e) {
				// a broken hold holds no one
			}
		}
		return false;
	}

	/**
	 * Another mod's hands on a limp player (Jaymo's Powers' grapple): asked on the player's client every tick they're limp,
	 * it gives where the hands are, {@code {rightX, rightY, rightZ, leftX, leftY, leftZ, both}} ({@code both} 1 for two
	 * hands on the shoulders, 0 for one by the scruff), or null for no hands on them. Held so, they hang from the hands
	 * (give a {@link #addHold hold} too, so they stay limp), and once let go they fall as they were flung
	 * ({@link #knock} just then flings them) or, left alone, get up at once.
	 */
	public static void addGrip(java.util.function.Function<Player, double @Nullable []> grip) {
		GRIPS.add(grip);
	}

	public static double @Nullable [] grip(Player player) {
		for (java.util.function.Function<Player, double @Nullable []> grip : GRIPS) {
			try {
				double[] at = grip.apply(player);
				if (at != null && at.length >= 7) {
					return at;
				}
			} catch (RuntimeException e) {
				// a broken grip holds no one
			}
		}
		return null;
	}

	/** On the limp player's own client: they heave against what holds them ({@code strength} 0 to 1): arms and legs thrash. */
	public static void flail(float strength) {
		flail = Math.max(flail, strength);
	}

	/** The heave waiting to be thrashed out (and none after). */
	public static float takeFlail() {
		float f = flail;
		flail = 0.0F;
		return f;
	}

	/** Client: how the local player's own limp state reaches common code (see {@link #isLimp}). */
	public static void setLocal(@Nullable Predicate<Player> hook) {
		local = hook;
	}
}
