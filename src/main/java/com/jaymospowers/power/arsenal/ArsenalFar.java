package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Arsenal's Far stance (stylish combat; Andy, 2026-12-02: "Guns should unlock the void flintlock as your next pull,
 * and lets you channel ammunition into the weapon so you dont have to reload and you can now charge shots within that
 * stance. The max charge explodes like tnt. Takes 5s to max charge, and letting go before scales the damage", then
 * "Charged shots should work with every ranged weapon, collecting a purple ball near the muzzle or arrow or bolt. They
 * should also all get infinite portal energy ammo after the first shot"):
 * <ul>
 * <li>Every Reach brings the void flintlock pair, unless one is already in hand ({@link ArsenalFlintlock#pairFor}); a
 * flintlock fired in Far is never spent.</li>
 * <li>Every ranged weapon that is held to shoot (bows, crossbows as they load, tridents, the flintlocks, other mods' bows
 * and crossbows) charges while held: a purple ball gathers at the arrow's tip or the muzzle and a bar fills,
 * {@link #FULL_TICKS} to full. What it shoots hits up to {@link #MOST_DAMAGE} times harder by the hold; at full it goes
 * off where it lands like TNT ({@link #BLAST}).</li>
 * <li>Portal ammo: after the first real shot in Far ({@link #PRIMED}), bows and crossbows draw arrows of portal energy and
 * never use up yours ({@link #portalAmmo}). They can't be picked up, and trail violet.</li>
 * </ul>
 * The guard key (F, the one stance button, {@link ArsenalLeaning#ownsGuardKey}) draws and charges too: held, it uses the
 * weapon in hand as right click would, and let go, it looses ({@code ArsenalStanceKeys}).
 * Guns of other mods (TaCZ) fire their own way and aren't charged, but the void flintlock on TaCZ charges while it's held
 * up at the eye ({@link #aimedCharge}).
 */
public final class ArsenalFar {
	// ===== the knobs ================================================================================================
	/** A hold shorter than this is a plain shot; this long to full charge (ticks). */
	static final int MIN_TICKS = 8, FULL_TICKS = 100;
	/** A full charge's damage, as a share of the plain shot's. */
	static final float MOST_DAMAGE = 4.0F;
	/** A full charge's blast, TNT's own size. */
	static final float BLAST = 4.0F;
	/** The bar's length on the action bar. */
	private static final int BAR = 20;
	/** A projectile out this many ticks after a hold is let go is that hold's shot. */
	private static final int SHOT_SLACK = 2;
	// ================================================================================================================

	/** The Far stance has shot once: bows and crossbows draw portal ammo from now on. Saved, synced to its owner. */
	public static final AttachmentType<Boolean> PRIMED = AttachmentRegistry.create(JaymosPowers.id("arsenal_far_primed"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** One player's hold: how long, the last tick seen, and whether it was a crossbow loading. */
	private static final class Hold {
		int ticks;
		long seen;
		boolean crossbow;
	}

	/** (client) The guard key is drawing a ranged weapon in Far: vanilla mustn't let it down for right click being up. */
	public static volatile boolean localDraw;

	private static final Map<UUID, Hold> HOLDS = new HashMap<>();
	/** A crossbow's charge, kept from its loading till it fires. */
	private static final Map<UUID, Float> LOADED = new HashMap<>();
	/** Shots in flight with a charge, and the portal arrows. */
	private static final Map<Entity, Float> CHARGED = new WeakHashMap<>();
	private static final Map<Entity, Boolean> PORTAL = new WeakHashMap<>();

	private ArsenalFar() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ArsenalFar::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (the void flintlock's TaCZ round is only a puff, and its ball already carries what the aim gathered: ArsenalFlintlock)
			if (entity instanceof Projectile projectile && projectile.getOwner() instanceof ServerPlayer player && far(player)
				&& !ArsenalFlintlock.isTacz(player.getMainHandItem())
				&& !(projectile instanceof com.jaymospowers.armory.LeadShot ball && ball.tells())) {
				shot(level, player, projectile);
			}
		});
		// a charged shot that strikes someone (tridents never reach the arrow's own hit: ArsenalArrowMixin covers the rest)
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (source.getDirectEntity() instanceof Projectile projectile && CHARGED.containsKey(projectile)) {
				hit(projectile, entity.getBoundingBox().getCenter());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			HOLDS.remove(handler.player.getUUID());
			LOADED.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HOLDS.clear();
			LOADED.clear();
			CHARGED.clear();
			PORTAL.clear();
		});
	}

	/** Whether {@code player} is an Arsenal in the Far stance. */
	public static boolean far(Player player) {
		return ArsenalLeaning.in(player, ArsenalLeaning.FAR);
	}

	/** How charged a shot held {@code ticks} is: 0 (a plain shot) to 1 (full). */
	static float charge(int ticks) {
		return ticks < MIN_TICKS ? 0.0F : Math.min(1.0F, (float)ticks / FULL_TICKS);
	}

	/** The shot's damage, as a share of the plain one's. */
	static float damageFactor(float charge) {
		return 1.0F + (MOST_DAMAGE - 1.0F) * charge;
	}

	/** Whether {@code stack} is shot by holding it (a bow, a crossbow loading, a trident, the flintlock). */
	public static boolean heldShot(ItemStack stack) {
		return stack.getItem() instanceof ProjectileWeaponItem || stack.getItem() instanceof TridentItem || ArsenalFlintlock.isFlintlock(stack);
	}

	/**
	 * Portal ammo (both sides, {@code PlayerArrowPickMixin}): an arrow of portal energy for {@code weapon} (a bow or a
	 * crossbow) once {@code player} has shot in Far, else null (their own ammo).
	 */
	public static @Nullable ItemStack portalAmmo(Player player, ItemStack weapon) {
		if (!(weapon.getItem() instanceof ProjectileWeaponItem) || !Boolean.TRUE.equals(player.getAttached(PRIMED)) || !far(player)) {
			return null;
		}
		return new ItemStack(Items.ARROW);
	}

	/** (the damage hook, {@code ArsenalLivingEntityMixin}) A charged shot lands harder. */
	public static float modifyDamage(DamageSource source, float damage) {
		Entity direct = source.getDirectEntity();
		Float charge = direct == null ? null : CHARGED.get(direct);
		return charge == null ? damage : damage * damageFactor(charge);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			long now = player.level().getGameTime();
			if (far(player) && ArsenalFlintlock.isTacz(player.getMainHandItem()) && com.jaymospowers.armory.TaczGuns.aiming(player)) {
				// the TaCZ void flintlock is fired with TaCZ's trigger, so it charges while it's held up at the eye
				Hold hold = HOLDS.computeIfAbsent(player.getUUID(), id -> new Hold());
				hold.ticks = now - hold.seen > SHOT_SLACK ? 1 : hold.ticks + 1;
				hold.seen = now;
				hold.crossbow = false;
				charging(player, hold.ticks);
				continue;
			}
			if (player.isUsingItem() && heldShot(player.getUseItem()) && far(player)) {
				Hold hold = HOLDS.computeIfAbsent(player.getUUID(), id -> new Hold());
				hold.ticks = player.getTicksUsingItem();
				hold.seen = now;
				hold.crossbow = player.getUseItem().getItem() instanceof CrossbowItem;
				charging(player, hold.ticks);
				continue;
			}
			Hold hold = HOLDS.get(player.getUUID());
			if (hold != null && now - hold.seen > SHOT_SLACK) {
				HOLDS.remove(player.getUUID());
				if (hold.crossbow && charge(hold.ticks) > 0.0F && CrossbowItem.isCharged(player.getMainHandItem().getItem() instanceof CrossbowItem
					? player.getMainHandItem() : player.getOffhandItem())) {
					// the crossbow keeps what its loading gathered till it fires
					LOADED.put(player.getUUID(), charge(hold.ticks));
				}
			}
		}
		// the portal arrows trail violet
		for (Map.Entry<Entity, Boolean> entry : PORTAL.entrySet()) {
			Entity arrow = entry.getKey();
			if (arrow.isAlive() && arrow.level() instanceof ServerLevel level && arrow.tickCount % 2 == 0 && !(arrow instanceof AbstractArrow a && a.getDeltaMovement().lengthSqr() < 1.0E-3)) {
				level.sendParticles(MagicFx.VOID, arrow.getX(), arrow.getY(), arrow.getZ(), 1, 0.02, 0.02, 0.02, 0.0);
			}
		}
	}

	/** The charge {@code player}'s aim gathered for the TaCZ void flintlock's shot now (0: none), spent with the shot. */
	static float aimedCharge(ServerPlayer player) {
		Hold hold = HOLDS.get(player.getUUID());
		if (hold == null || hold.crossbow || player.level().getGameTime() - hold.seen > SHOT_SLACK) {
			return 0.0F;
		}
		HOLDS.remove(player.getUUID());
		return charge(hold.ticks);
	}

	/** While a shot charges: the bar, the purple ball at the tip, and a click as it comes full. */
	private static void charging(ServerPlayer player, int ticks) {
		float charge = charge(ticks);
		if (ticks < MIN_TICKS) {
			return;
		}
		int filled = Math.round(charge * BAR);
		player.sendOverlayMessage(Component.literal("|".repeat(filled)).withStyle(charge >= 1.0F ? ChatFormatting.RED : ChatFormatting.LIGHT_PURPLE)
			.append(Component.literal(".".repeat(BAR - filled)).withStyle(ChatFormatting.DARK_GRAY)));
		ServerLevel level = player.level();
		Vec3 tip = player.getEyePosition().add(player.getLookAngle().scale(0.95)).add(0.0, -0.15, 0.0);
		float size = 0.06F + charge * 0.22F;
		level.sendParticles(MagicFx.VOID, tip.x, tip.y, tip.z, 2 + (int)(charge * 5), size, size, size, 0.0);
		if (ticks % 4 == 0) {
			level.sendParticles(MagicFx.mote(MagicFx.VOID_COLOR, 0.6F + charge * 1.4F), tip.x, tip.y, tip.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		if (ticks == FULL_TICKS) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 1.0F, 0.6F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TNT_PRIMED, SoundSource.PLAYERS, 0.6F, 1.4F);
		}
	}

	/** {@code player} (in Far) shot {@code projectile}: it carries the hold's charge, and after the first real shot the ammo is portal energy. */
	private static void shot(ServerLevel level, ServerPlayer player, Projectile projectile) {
		long now = level.getGameTime();
		float charge = 0.0F;
		Hold hold = HOLDS.get(player.getUUID());
		if (hold != null && !hold.crossbow && now - hold.seen <= SHOT_SLACK) {
			charge = charge(hold.ticks);
			HOLDS.remove(player.getUUID());
		} else {
			Float loaded = LOADED.remove(player.getUUID());
			charge = loaded == null ? 0.0F : loaded;
		}
		if (charge > 0.0F) {
			CHARGED.put(projectile, charge);
		}
		ItemStack main = player.getMainHandItem();
		if (com.jaymospowers.armory.OldGuns.is(main) && !ArsenalFlintlock.isFlintlock(main)
			&& !projectile.entityTags().contains(com.jaymospowers.armory.LeadShot.THROUGH_TAG)) { // (a ball flying on out of a body is no new shot)
			ArsenalFarMoves.onShot(player, net.minecraft.world.InteractionHand.MAIN_HAND, main);
		}
		if (projectile instanceof AbstractArrow arrow && !(projectile instanceof net.minecraft.world.entity.projectile.arrow.ThrownTrident)) {
			if (Boolean.TRUE.equals(player.getAttached(PRIMED))) {
				// portal energy: it can't be picked up
				arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
				PORTAL.put(arrow, true);
			} else {
				player.setAttached(PRIMED, true);
			}
		}
	}

	/** (the arrow's hit, {@code ArsenalArrowMixin}) A fully charged shot goes off where it lands. */
	public static void hit(Projectile projectile, Vec3 at) {
		Float charge = CHARGED.remove(projectile);
		if (charge == null || !(projectile.level() instanceof ServerLevel level) || !(projectile.getOwner() instanceof Player player)) {
			return;
		}
		if (charge < 1.0F) {
			level.sendParticles(MagicFx.VOID, at.x, at.y, at.z, 6 + (int)(charge * 30), 0.2 + charge * 0.5, 0.2 + charge * 0.5, 0.2 + charge * 0.5, 0.05);
			return;
		}
		landed(level, player, null, at, 1.0F);
	}

	/** A charged ball (or shot) landed at {@code at}: a void burst as big as the charge; full, it goes off like TNT. */
	static void landed(ServerLevel level, Player player, @Nullable LivingEntity hit, Vec3 at, float charge) {
		if (charge >= 1.0F) {
			level.explode(player, at.x, at.y, at.z, BLAST, Level.ExplosionInteraction.TNT);
			MagicFx.blast(level, at, BLAST, 0x3A1255);
			return;
		}
		level.sendParticles(MagicFx.VOID, at.x, at.y, at.z, 6 + (int)(charge * 30), 0.2 + charge * 0.5, 0.2 + charge * 0.5, 0.2 + charge * 0.5, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.4F + charge * 0.6F, 1.6F - charge * 0.8F);
	}
}
