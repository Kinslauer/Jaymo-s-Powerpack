package com.jaymospowers.core.blood;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.21.28) Andy: "blood should pool under the downed and corpses until they bleed out, that way blood sorcerers and
 * vampires have finite resources". Every body holds so much blood ({@link #full}: a man's {@link #MAN}, more for the
 * bigger, less for the small), in stain size, the same measure blood magic draws in ({@link BloodTrail#draw}).
 * <ul>
 * <li>The <b>downed</b> bleed it into a pool under them ({@link BloodTrail#pour}), a little every second, so that by the
 * time they bleed out ({@link Downed#BLEED_OUT_TICKS}) {@link #DRAIN_SHARE} of it is on the ground. It's their own blood,
 * so hunters can track it to them. Back on their feet, they make it back over {@link #REFILL_TICKS}.</li>
 * <li>A <b>corpse</b> (Jaymo's Kitchen's) of anything that died bleeding (downed, cut, or bloodied) takes over whatever
 * blood the body still had and pours it out over {@link #CORPSE_TICKS}, the pool spreading wider as it goes, until it's
 * empty. A body that's carried, dragged (that leaves its smear) or hung on a hook (its own drip) holds it for later.</li>
 * </ul>
 * A pool full to {@link BloodTrail#MAX_SCALE} spills over beside it, so the whole of the blood lies there to be drawn up:
 * no more and no less. Once it's drawn up (or rained away), that body has none left to give.
 */
public final class BleedOut {
	/** The blood a man holds (stain size: a full pool is {@link BloodTrail#MAX_SCALE}); and the least and most any body holds. */
	static final float MAN = 3.0F, LEAST = 0.3F, MOST = 12.0F;
	/** A man's body (width times height), the measure for the rest. */
	static final float MAN_BULK = 0.6F * 1.8F;
	/** How often bodies bleed (ticks), and how near a player they must be (blocks: the stains go no further). */
	static final int EVERY = 20;
	static final double RANGE = 64.0;
	/**
	 * How much of their whole blood the downed bleed over {@link Downed#BLEED_OUT_TICKS}. Dege (2026-12-12): "When players
	 * are downed a meter should start draining titled bleeding out if they are bleeding, that way the bled dry tag comes at
	 * the end of their meter, and they should pass out and not be able to crawl at 30%": from a full body, 2 minutes to
	 * {@link #OUT_SHARE}, then on down to Bled dry.
	 */
	static final float DRAIN_SHARE = 0.7F;
	/** The share of their blood at which the downed pass out and crawl no more ({@link Downed#drained}). */
	public static final float OUT_SHARE = 0.3F;
	/**
	 * Dege (2026-12-12): "by not moving you can slow the bleeding". A downed player who hasn't moved since the last second
	 * bleeds this share of what they would (and pools that much less).
	 */
	static final float STILL_SHARE = 0.5F;
	/** How far a body may shift in a second and still be lying still (squared, blocks). */
	static final double STILL_DISTANCE_SQR = 0.01;
	/** How long a corpse takes to pour out all a man's blood (ticks); and someone back up takes to make it all back. */
	static final int CORPSE_TICKS = 1800, REFILL_TICKS = 20 * 60 * 10;
	/** How far from the body's middle a pool can spread, at most (blocks, plus half its width). */
	static final double SPREAD = 0.9;
	/** Spots tried each time when the pool under it is full. */
	static final int TRIES = 4;
	/**
	 * Andy (2026-12-04): "few hits shouldn't drain you instantly". The share of a stain's size a player's blood pays for it
	 * ({@link #spill}, {@link #seep}): a blow's spray on one still on their feet, and what seeps from them on their feet (a
	 * cut's drip), is mostly splash, not their store; what seeps from them downed (a crawl's smear, the drops let fall while
	 * carried) costs none of it, the pour counting for it. Only blows
	 * on a downed player pay in full (Andy, of a body hacked on the ground: no more blood than fits in one body), and the
	 * downed pour ({@link #DRAIN_SHARE}) is the real bleeding out. Mobs pay in full, so a corpse holds what it always did.
	 */
	static final float SPLASH_SHARE = 0.25F;
	/**
	 * Andy (2026-12-07): "whenever i went down after this i instantly bled dry, this doesnt make sense". The share of their
	 * blood a player keeps however much they spill and seep on their feet: only bleeding out downed takes the rest.
	 */
	static final float FEET_KEEP = 0.5F;

	/**
	 * The blood a living body has left (stain size), once it's begun to lose it; gone when it's whole again. Saved, so a
	 * downed body doesn't refill by a restart.
	 */
	public static final AttachmentType<Float> LEFT = AttachmentRegistry.create(JaymosPowers.id("blood_left"),
		builder -> builder.persistent(Codec.FLOAT));
	/** On a corpse: the blood it has still to pour out. Saved with the body. Gone once it's empty. */
	public static final AttachmentType<Float> CORPSE_LEFT = AttachmentRegistry.create(JaymosPowers.id("corpse_blood_left"),
		builder -> builder.persistent(Codec.FLOAT));
	/**
	 * (0.21.50) Andy: a corpse bleeds the body's own blood (an Emberborn's magma, a zombie's rotten blood), not its kind's:
	 * on a corpse, the colour of the blood it died with, or {@code BladeBlood.NO_BLOOD}. Saved with the body.
	 */
	public static final AttachmentType<Integer> CORPSE_OWN = AttachmentRegistry.create(JaymosPowers.id("corpse_own_blood"),
		builder -> builder.persistent(Codec.INT));
	/**
	 * While a body with blood is downed: the share of its whole blood it has left (1 down to 0), synced to all, so the crawl
	 * and the red edge of the screen fade by it ({@link Downed#strength}). Not saved: it's set again within a second.
	 */
	public static final AttachmentType<Float> DOWN_SHARE = AttachmentRegistry.create(JaymosPowers.id("blood_down_share"),
		builder -> builder.syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.all()));

	/** Where each downed body lay a second ago (lying still bleeds slower, {@link #STILL_SHARE}). */
	private static final Map<UUID, Vec3> LAY = new HashMap<>();
	/** Downed players who've bled since going down: their Bleeding out meter stays up until they're up or Bled dry. */
	private static final Set<UUID> METERED = new HashSet<>();

	private BleedOut() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(BleedOut::tick);
		hookCorpses();
	}

	/** Kitchen tells us of each new body; an older Kitchen (no hook) leaves bodies dry. */
	@SuppressWarnings("unchecked")
	private static void hookCorpses() {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
			return;
		}
		try {
			((java.util.List<java.util.function.BiConsumer<LivingEntity, Entity>>) Class.forName("com.jaymoskitchen.corpse.Corpses")
				.getField("ON_BODY").get(null)).add(BleedOut::toCorpse);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosPowers.LOGGER.warn("Jaymo's Kitchen has no body hook (older Kitchen?): corpses won't bleed out", e);
		}
	}

	/** All the blood a body of this size holds. */
	public static float full(float width, float height) {
		return Mth.clamp(MAN * width * height / MAN_BULK, LEAST, MOST);
	}

	/**
	 * All the blood {@code body} holds, by its size standing: lying downed, crawling, swimming or asleep, its box is smaller,
	 * but the blood in it is the same (a downed player once counted as holding a third of theirs).
	 */
	public static float full(Entity body) {
		EntityDimensions standing = body.getDimensions(Pose.STANDING);
		return full(standing.width(), standing.height());
	}

	/** {@code body}'s blood all made back: a full heal ({@code Wounds.healAll}: creative, a Hermit Bean, a new life...). */
	public static void refill(LivingEntity body) {
		if (body.hasAttached(LEFT)) {
			body.removeAttached(LEFT);
		}
	}

	/** {@code body} has at least {@code share} of its blood: one left for dead comes round weak, but not bled dry. */
	public static void atLeast(LivingEntity body, float share) {
		Float living = body.getAttached(LEFT);
		if (living != null && living < full(body) * share) {
			body.setAttached(LEFT, full(body) * share);
		}
	}

	/** The blood {@code body} has left (a living body's, or a corpse's still to pour). */
	public static float left(Entity body) {
		Float corpse = body.getAttached(CORPSE_LEFT);
		if (corpse != null) {
			return corpse;
		}
		Float living = body.getAttached(LEFT);
		return living != null ? living : body instanceof LivingEntity ? full(body) : 0.0F;
	}

	/**
	 * Takes the blood for {@code amount} (stain size) of living {@code body}'s stains from a blow: its spray, its pools.
	 * Returns how big a stain it can lay (less once it runs low, none once it's dry). Andy, of a downed body hacked at on the
	 * ground: "if there is still finite blood, that seemed to be way more than could fit in one body": a downed body pays
	 * in full; a player on their feet pays {@link #SPLASH_SHARE} of it. On its feet it makes it back as any loss
	 * ({@link #REFILL_TICKS}).
	 */
	public static float spill(LivingEntity body, float amount) {
		return pay(body, amount, body instanceof Player && !Downed.isDowned(body) ? SPLASH_SHARE : 1.0F);
	}

	/**
	 * As {@link #spill}, for what seeps from {@code body} rather than a blow's spray: a cut's drip, a crawl's smear, a drop let
	 * fall while carried. A player on their feet pays {@link #SPLASH_SHARE} of it. A downed player pays nothing for it: what
	 * seeps from them is the pour the Bleeding out meter already counts ({@link #DRAIN_SHARE}), so it shows while they have
	 * blood left and costs them none of it.
	 * <p>
	 * Andy (2026-12-17): "why did i instant bleed out when i went down?". Each block crawled once cost a downed player about
	 * 7% of their blood in smears, on top of the meter's pour, with or without an open cut: going down already low
	 * from the fight ({@link #FEET_KEEP}), three or four blocks of crawl took them to {@link #OUT_SHARE} and they passed out
	 * within seconds, with no Bleeding out meter shown.
	 */
	public static float seep(LivingEntity body, float amount) {
		if (body instanceof Player && Downed.isDowned(body)) {
			return amount <= 0.0F || dry(body) ? 0.0F : amount;
		}
		return pay(body, amount, body instanceof Player ? SPLASH_SHARE : 1.0F);
	}

	private static float pay(LivingEntity body, float amount, float share) {
		if (amount <= 0.0F || body instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return Math.max(amount, 0.0F);
		}
		float left = left(body);
		if (body instanceof Player && !Downed.isDowned(body)) {
			// a player on their feet still shows every drop, but keeps FEET_KEEP of theirs: it's going down that bleeds them out
			float took = Math.min(amount * share, Math.max(0.0F, left - full(body) * FEET_KEEP));
			if (took > 0.0F) {
				body.setAttached(LEFT, left - took);
			}
			return amount;
		}
		float took = Math.min(amount * share, left);
		if (took > 0.0F) {
			body.setAttached(LEFT, left - took);
		}
		return took / share;
	}

	/** The share of its whole blood a downed body has left (1 when it has no blood to lose, or isn't down). */
	public static float downShare(Entity body) {
		Float share = body.getAttached(DOWN_SHARE);
		return share != null ? share : 1.0F;
	}

	/** Not downed any more (up, dead, respawned): its meter and where it lay forgotten. */
	public static void upAgain(LivingEntity body) {
		if (body.hasAttached(DOWN_SHARE)) {
			body.removeAttached(DOWN_SHARE);
		}
		LAY.remove(body.getUUID());
		METERED.remove(body.getUUID());
	}

	/** Whether living {@code body} has bled itself dry: no more blood to spray or drip. */
	public static boolean dry(LivingEntity body) {
		return left(body) <= 0.01F;
	}

	/**
	 * {@code dead} has a body now, {@code corpse}: if it died bleeding (downed, with open cuts, or bloodied by its last
	 * blows) the blood it still had pours out of the corpse.
	 */
	private static void toCorpse(LivingEntity dead, Entity corpse) {
		// (0.21.50) the corpse keeps the body's own blood, whatever its kind's
		if (!BladeBlood.bleeds(dead)) {
			corpse.setAttached(CORPSE_OWN, BladeBlood.NO_BLOOD);
			return;
		}
		corpse.setAttached(CORPSE_OWN, BladeBlood.color(dead));
		// Dege (2026-12-21): "There is also still bleeding from deaths that dont open any cuts, like an illager that burned
		// to death hit the ground and started gushing". A body pours only from what is open on it as it dies (a cut, a
		// stump, a gouge); one that burned has its blood boiled away (BloodBurn#burning)
		if (!open(dead) || BloodBurn.burning(dead)) {
			return;
		}
		float left = left(dead);
		if (left > 0.0F) {
			corpse.setAttached(CORPSE_LEFT, left);
			// (Andy, 2026-12-27: "drink from corpses, as their wounds will bleed") the prompt knows it by this
			corpse.setAttached(com.jaymospowers.core.FeedOnDead.WOUND, true);
		}
	}

	/** Whether {@code body} has a wound open to bleed from: a cut or open stump, a hemomancer's cut, a gouge. */
	public static boolean open(LivingEntity body) {
		return com.jaymospowers.core.wounds.Bleeding.bleeding(body) != 0 || com.jaymospowers.core.wounds.Hemomancy.cuts(body) > 0
			|| !com.jaymospowers.core.wounds.WoundMarks.gouges(body).isEmpty();
	}

	/**
	 * Whether {@code corpse} has a wound open to bleed from: it died with one (and has blood still to pour), or a part was
	 * cut off it since ({@link CorpseArteries#cutOpen}), or it was gouged. A whole body leaves no blood where it lands.
	 */
	public static boolean corpseOpen(Entity corpse) {
		return corpse.hasAttached(CORPSE_LEFT) || CorpseArteries.cutOpen(corpse)
			|| !com.jaymospowers.core.wounds.WoundMarks.corpseGouges(corpse).isEmpty();
	}

	// ---- every second ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			Set<Entity> seen = new HashSet<>();
			for (ServerPlayer player : level.players()) {
				for (Entity body : level.getEntities((Entity) null, player.getBoundingBox().inflate(RANGE), BleedOut::concerned)) {
					if (seen.add(body)) {
						step(level, body);
					}
				}
			}
		}
	}

	/** A body bleeding out (downed, or a corpse with blood still in it), or one making its blood back. */
	private static boolean concerned(Entity e) {
		if (e.hasAttached(CORPSE_LEFT)) {
			return !e.isRemoved();
		}
		return e instanceof LivingEntity living && living.isAlive() && (Downed.isDowned(living) || living.hasAttached(LEFT));
	}

	private static void step(ServerLevel level, Entity body) {
		Float corpseLeft = body.getAttached(CORPSE_LEFT);
		if (corpseLeft != null) {
			if (!com.jaymospowers.power.web.KitchenCompat.liesStill(body)) {
				return;
			}
			EntityType<?> type = com.jaymospowers.power.web.KitchenCompat.bodyType(body);
			if (type == null || !BladeBlood.bleeds(body, type) || BloodBurn.burning(body)) {
				// a body that catches fire has what blood it had left boiled away
				body.removeAttached(CORPSE_LEFT);
				return;
			}
			// a corpse's box is the body lying down: its blood is what it was standing
			float full = full(type.getWidth(), type.getHeight());
			float each = Math.max(0.02F, full * EVERY / CORPSE_TICKS);
			float left = corpseLeft - bleed(level, body, null, BladeBlood.color(body, type), Math.min(each, corpseLeft), full - corpseLeft, full);
			if (left <= 0.01F) {
				body.removeAttached(CORPSE_LEFT);
			} else {
				body.setAttached(CORPSE_LEFT, left);
			}
			return;
		}
		LivingEntity living = (LivingEntity) body;
		float full = full(living);
		float left = left(living);
		if (!Downed.isDowned(living)) {
			upAgain(living);
			// back up: the blood comes back
			left += full * EVERY / REFILL_TICKS;
			if (left >= full) {
				living.removeAttached(LEFT);
			} else {
				living.setAttached(LEFT, left);
			}
			return;
		}
		if (!BladeBlood.bleeds(living) || living instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return;
		}
		Vec3 was = LAY.put(living.getUUID(), living.position());
		boolean still = living instanceof Player && was != null && was.distanceToSqr(living.position()) < STILL_DISTANCE_SQR
			&& !com.jaymospowers.core.Carry.isCarried(living);
		share(living, left, full);
		// (Dege's pick: a player only bleeds out with an open cut or a stump; bind them all and the meter stops where it is.
		// Andy, 2026-12-18, "there should be no bleeding without a cut": a downed mob the same.)
		boolean bleeding = com.jaymospowers.core.wounds.Bleeding.bleeding(living) != 0;
		if (living instanceof ServerPlayer player) {
			meter(player, bleeding);
		}
		if (!bleeding) {
			return;
		}
		float each = full * DRAIN_SHARE * EVERY / Downed.BLEED_OUT_TICKS;
		if (still) {
			each *= STILL_SHARE;
		}
		// (Dege: "you can also hold the wound at anytime with ] so you lose less blood while moving")
		each *= com.jaymospowers.core.wounds.WoundHold.share(living);
		// (0.21.49) resting in a bed only the cuts they aren't holding shut bleed, each at the downed rate of their own blood
		int cuts = living instanceof ServerPlayer resting ? com.jaymospowers.core.wounds.DownedStruggle.bleedingCuts(resting) : -1;
		if (cuts >= 0) {
			each *= cuts;
			if (each <= 0.0F) {
				return;
			}
		}
		if (left <= 0.0F) {
			return;
		}
		left -= bleed(level, living, living.getUUID(), BladeBlood.color(living), Math.min(each, left), full - left, full);
		living.setAttached(LEFT, Math.max(0.0F, left));
		share(living, left, full);
	}

	/** Keeps the synced share of {@code body}'s blood left (resent only when it moves on). */
	private static void share(LivingEntity body, float left, float full) {
		float share = Mth.clamp(left / Math.max(full, 0.01F), 0.0F, 1.0F);
		Float was = body.getAttached(DOWN_SHARE);
		if (was == null || Math.abs(was - share) >= 0.002F) {
			body.setAttached(DOWN_SHARE, share);
		}
	}

	/**
	 * The Bleeding out meter over the hotbar (Dege's pick: a dark red gauge, no number): up from the first second they bleed
	 * downed until they're up again or Bled dry takes over ({@code BleedComa}'s own bar). It stays, stopped, once every cut
	 * is bound.
	 */
	private static void meter(ServerPlayer player, boolean bleeding) {
		if (bleeding) {
			METERED.add(player.getUUID());
		}
		if (!METERED.contains(player.getUUID()) || com.jaymospowers.core.wounds.BleedComa.holds(player) || dry(player)) {
			return;
		}
		com.jaymospowers.core.HudBar.gauge(player, "bleeding_out", downShare(player), com.jaymospowers.core.HudBar.DARK_RED,
			Component.translatable("bar.jaymospowers.bleeding_out"), null);
	}

	/**
	 * Pours {@code amount} of {@code body}'s blood into the pool under it, spreading wider the more of its {@code full}
	 * it has {@code lost}. Returns how much went in (none if there's no dry ground under it: it keeps it).
	 */
	private static float bleed(ServerLevel level, Entity body, @Nullable UUID by, int color, float amount, float lost, float full) {
		if (BloodBurn.burning(body)) {
			// it boils away in the flames as it leaves the body: none reaches the ground
			return amount;
		}
		double reach = (body.getBbWidth() * 0.25 + SPREAD) * Mth.clamp(lost / Math.max(full, 0.01F), 0.0F, 1.0F);
		double y = body.getY() + 0.5;
		float in = 0.0F;
		for (int i = 0; i < TRIES && in < amount; i++) {
			double x = body.getX(), z = body.getZ();
			if (i > 0 || reach > 0.05) {
				double turn = level.getRandom().nextDouble() * Math.PI * 2.0;
				double r = (i == 0 ? level.getRandom().nextDouble() * 0.5 : 0.5 + level.getRandom().nextDouble() * 0.5) * Math.max(reach, 0.45);
				x += Math.cos(turn) * r;
				z += Math.sin(turn) * r;
			}
			in += BloodTrail.pour(level, by, color, x, y, z, amount - in);
		}
		return in;
	}
}
