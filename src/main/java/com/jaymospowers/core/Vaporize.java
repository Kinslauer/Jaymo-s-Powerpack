package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Gore task 6, vaporization (Andy, 2026-11-29: "that ash effect should be a vaporization ability, caused by all 4 of
 * those attacks and anytime an energy based attack would overkill an enemy"). A body killed this way is unmade into
 * ash where it stands: drawn crumbling over its death (the client's {@code Vaporized}: hands and feet first, then the
 * limbs, the trunk, the head last, each giving off grey ash that drifts and settles), and it leaves no corpse (its items
 * still drop). What vaporizes:
 * <ul>
 * <li>the four attacks, whatever the blow left over ({@link #strike} around their damage, and {@link #takes}): the Z Fighter
 * ki beams (the Ki Wave and the lineages' charged beams), the Void Arsenal's hits and the Sword of Damocles (a corrupted
 * Arsenal), Nadir's blows, and Smoke's Pyroclasm and Ash Storm lightning;</li>
 * <li>any energy attack ({@link #ENERGY}: ki, fire and sun magic, Darktide's Dawn, lightning) that overkills: its blow past
 * the health the body had left by {@link #OVERKILL_SHARE} of its whole health, at least {@link #OVERKILL_LEAST}.</li>
 * </ul>
 * It's a gib: the body is dead and never downed. Never Stoneborn; bosses only with {@code gore_bosses=true}
 * ({@link Dismember#gibsBoss}); people and things built like them only (their parts are what crumbles,
 * {@link Dismember#canLoseParts}). A realm's ruler leaves their ashes in an urn where they fell (Andy: "Ash in an urn"), which
 * their people fetch home and bury as they would the body (Jaymo's Kingdoms' {@code AshUrns}).
 */
public final class Vaporize {
	/** Attacks of energy: ki, fire and sun magic, Darktide's Dawn, lightning ({@code data/jaymospowers/tags/damage_type/energy.json}). */
	public static final TagKey<DamageType> ENERGY = TagKey.create(Registries.DAMAGE_TYPE, JaymosPowers.id("energy"));
	/** An energy blow vaporizes when it goes past the health left by this share of the body's whole health, and at least this much. */
	public static final float OVERKILL_SHARE = 0.5F, OVERKILL_LEAST = 4.0F;
	/** How long the unmaking takes on screen (ticks): the body's death, as the game draws it. */
	public static final int TICKS = 20;
	/** On a body being unmade: the game time it began (synced to everyone, for the crumbling). */
	public static final AttachmentType<Long> VAPOR = AttachmentRegistry.create(JaymosPowers.id("vaporized"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** On a body being unmade, for Jaymo's Kitchen: no corpse is left ({@code Corpses#addNoCorpseZone}). */
	public static final String TAG = "jaymospowers_vaporized";

	/** One of the four attacks is dealing its damage: who struck (nested strikes keep the outer one). */
	private static @Nullable LivingEntity striking;
	/** Each body's health as its latest blow began, and when (game time), for the overkill. */
	private static final Map<LivingEntity, float[]> HEALTH = new WeakHashMap<>();
	/** Bodies marked to be unmade, and when: one still alive a tick later (a totem saved it) is unmarked. */
	private static final Map<LivingEntity, Long> MARKED = new WeakHashMap<>();

	private Vaporize() {
	}

	public static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			HEALTH.put(entity, new float[] {entity.getHealth(), entity.level().getGameTime()});
			return true;
		});
		ServerTickEvents.END_SERVER_TICK.register(Vaporize::tick);
		// (a new life isn't being unmade, whatever the last one's tags said)
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			newPlayer.removeTag(TAG);
			newPlayer.removeAttached(VAPOR);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HEALTH.clear();
			MARKED.clear();
			striking = null;
		});
		com.jaymospowers.power.web.KitchenCompat.noCorpseWhere(entity -> entity.entityTags().contains(TAG));
	}

	/** Deals {@code blow}, one of the four attacks', by {@code by}: whatever it kills is vaporized ({@link #takes}). */
	public static void strike(@Nullable LivingEntity by, Runnable blow) {
		LivingEntity outer = striking;
		if (outer == null) {
			striking = by;
		}
		try {
			blow.run();
		} finally {
			striking = outer;
		}
	}

	/**
	 * Whether the blow killing {@code target} ({@code source}, {@code amount} taken) vaporizes it. Called as the death is
	 * about to go through ({@code Downed}); marks it if so ({@link #VAPOR}, {@link #TAG}) and gives the unmaking its sound.
	 */
	public static boolean takes(LivingEntity target, DamageSource source, float amount) {
		if (!(target.level() instanceof ServerLevel level) || !Dismember.canLoseParts(target) || BlastGore.stone(target)
			|| !Dismember.gibsBoss(target) || target instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return false;
		}
		if (!(striking != null || fourAttacks(source) || energyOverkill(target, source, amount))) {
			return false;
		}
		target.setAttached(VAPOR, level.getGameTime());
		target.addTag(TAG);
		// a realm's ruler leaves their ashes in an urn, for their people to bring home and bury (Jaymo's Kingdoms)
		rulerAshes(target);
		MARKED.put(target, level.getGameTime());
		level.playSound(null, target.getX(), target.getY(0.5), target.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.0F, 0.6F);
		level.playSound(null, target.getX(), target.getY(0.5), target.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 1.0F, 0.7F);
		return true;
	}

	/** Whether {@code entity} is being unmade (marked as it died). */
	public static boolean vaporizing(Entity entity) {
		return entity.hasAttached(VAPOR);
	}

	/**
	 * The four attacks known by their blow alone, without {@link #strike}: a Void Arsenal weapon in corrupted hands
	 * ({@code ArsenalVoid#voidWeaponHit}), and Nadir's own blows (struck by hand in Nadir's body).
	 */
	private static boolean fourAttacks(DamageSource source) {
		if (com.jaymospowers.power.arsenal.ArsenalVoid.voidWeaponHit(source)) {
			return true;
		}
		return source.getEntity() instanceof Player player && source.getDirectEntity() == player
			&& com.jaymospowers.power.xenoform.XenoformState.form(player) instanceof com.jaymospowers.power.xenoform.forms.Nadir;
	}

	/** An energy attack's killing blow, gone far past the health {@code target} had left as it began. */
	private static boolean energyOverkill(LivingEntity target, DamageSource source, float amount) {
		if (!source.is(ENERGY)) {
			return false;
		}
		float[] before = HEALTH.get(target);
		float left = before != null && (long) before[1] == target.level().getGameTime() ? before[0] : 0.0F;
		return amount - left >= Math.max(OVERKILL_LEAST, target.getMaxHealth() * OVERKILL_SHARE);
	}

	/** A realm's ruler (Jaymo's Kingdoms, by name): an urn of their ashes stands where they fell ({@code AshUrns#fell}). */
	private static void rulerAshes(LivingEntity target) {
		com.jaymospowers.compat.KingdomsCompat.call("AshUrns", "fell", new Class<?>[] {Entity.class}, Boolean.FALSE, target);
	}

	/** As {@link #strike}, for a blow whose answer (whether it landed) the caller needs. */
	public static boolean strikes(@Nullable LivingEntity by, java.util.function.BooleanSupplier blow) {
		boolean[] landed = new boolean[1];
		strike(by, () -> landed[0] = blow.getAsBoolean());
		return landed[0];
	}

	/** A body marked but still alive a tick on (a totem, or another mod's save) isn't being unmade after all. */
	private static void tick(MinecraftServer server) {
		if (MARKED.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<LivingEntity, Long>> it = MARKED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, Long> e = it.next();
			LivingEntity body = e.getKey();
			if (body.isRemoved() || body.level().getGameTime() - e.getValue() < 1) {
				if (body.isRemoved()) {
					it.remove();
				}
				continue;
			}
			if (body.isAlive()) {
				body.removeAttached(VAPOR);
				body.removeTag(TAG);
			}
			it.remove();
		}
	}
}
