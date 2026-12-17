package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.BackLegs;
import com.jaymospowers.power.nanite.form.ClimbRules;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoArms;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The world's side of the four back legs ({@link BackLegs}, Andy's nanite suit picks x1 to x9, r2, r3, c1, c2, f1, f3): putting
 * them out and in, the hold against pushes and pulls, the blows beside yours and the all-out, the tug, bursting apart and
 * crawling back, the quicker get-up, and the two crises that open the four and then the six.
 */
public final class BackLegsServer {
	/** Resisting a blast's shove while the legs brace you (the game's own knockback goes through {@link #holds}). */
	private static final Identifier BRACE_ID = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "back_legs_brace");
	/** A crisis that drags you off an edge: a push this strong toward a drop at least {@link #EDGE_DROP} deep within {@link #EDGE_LOOK}. */
	static final double EDGE_PUSH = 0.35, EDGE_LOOK = 2.5;
	static final int EDGE_DROP = 4;
	/** A crisis fall: falling this fast, how far down to look for lava or the void. */
	static final double CRISIS_FALL_SPEED = -0.45;
	static final int CRISIS_LOOK_DOWN = 48;
	/** In a fight: hurt by a creature this recently (ticks). */
	static final int FIGHT_TICKS = 100;
	/** The second, bigger crisis only comes at least a day after the first (ticks). */
	static final long SECOND_AFTER = 24000L;
	/** Under this share of your health in a fight with the four out: the second crisis. */
	static final float LOW_HEALTH = 0.25F;
	/** How far round the legs look for a ledge to pull you onto from a deadly fall (blocks, out and down/up). */
	static final int LEDGE_OUT = 8, LEDGE_DOWN = 8, LEDGE_UP = 3;

	/** When the first crisis opened the four (game time, kept with the player, through death). */
	public static final AttachmentType<Long> FIRST_CRISIS = AttachmentRegistry.create(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "back_legs_first_crisis"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/** Per player, what the legs are up to this session (none of it outlasts a log-off). */
	private static final class Legs {
		float hurt;
		long lastHit = -1000L;
		long lastBrace = -1000L;
		long nextAllOut;
		int nextLeg;
		boolean hurried;
		int tugTarget = -1;
		long tugNext;
		int tugPulls;
		final List<long[]> strikes = new ArrayList<>(); // {at, target id, leg}
	}

	private static final Map<UUID, Legs> LEGS = new HashMap<>();

	private BackLegsServer() {
	}

	public static void init() {
		BackLegs.init();
		ServerTickEvents.END_SERVER_TICK.register(BackLegsServer::tick);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (player instanceof ServerPlayer server && entity instanceof LivingEntity target && hand == InteractionHand.MAIN_HAND) {
				struck(server, target);
			}
			return InteractionResult.PASS;
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(BackLegsServer::allowDamage);
	}

	private static Legs legs(final ServerPlayer player) {
		return LEGS.computeIfAbsent(player.getUUID(), id -> new Legs());
	}

	// ---------------------------------------------------------------- asked for (NanoServer.act)

	/**
	 * The legs' key (c1): in the legs form the four come out of your back or go in; from your own body, the legs form and
	 * the four out together. Risen, the six are already out.
	 */
	public static void toggle(final ServerPlayer player) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed() || player.isSpectator() || !state.feature(NanoFeatures.FOUR_LEGS) || !NanoOpening.open(player, NanoFeatures.FOUR_LEGS)) {
			return;
		}
		if (BackLegs.scattered(player)) {
			player.sendOverlayMessage(Txt.t("back_legs.coming_back", "Your legs are still crawling back to you"));
			return;
		}
		if (state.form() == NanoForm.LEGS) {
			final boolean out = !Boolean.TRUE.equals(player.getAttached(BackLegs.OUT));
			setOut(player, out);
		} else if (state.form() == NanoForm.HUMAN && state.feature(NanoFeatures.LEGS) && !player.isPassenger()) {
			NanoServer.setForm(player, state.withForm(NanoForm.LEGS));
			if (NanoAttachments.get(player).form() == NanoForm.LEGS) {
				setOut(player, true);
			}
		}
	}

	/** The all-out switch (x5): on the wheel, or when you tell Tock. Only with the legs out. */
	public static void toggleAllOut(final ServerPlayer player) {
		if (!BackLegs.out(player)) {
			player.sendOverlayMessage(Txt.t("back_legs.all_out_needs_legs", "Put your legs out first"));
			return;
		}
		final boolean on = !Boolean.TRUE.equals(player.getAttached(BackLegs.ALL_OUT));
		setAllOut(player, on);
	}

	/** Turns the all-out on or off (Tock's order uses this too). */
	public static void setAllOut(final ServerPlayer player, final boolean on) {
		if (on && !BackLegs.out(player)) {
			return;
		}
		if (on) {
			player.setAttached(BackLegs.ALL_OUT, true);
			legs(player).nextAllOut = player.level().getGameTime();
			play(player, NanoSounds.GRAB, 0.7F, 0.7F);
		} else if (player.getAttached(BackLegs.ALL_OUT) != null) {
			player.removeAttached(BackLegs.ALL_OUT);
			play(player, NanoSounds.STRAND, 0.5F, 1.1F);
		}
	}

	/** Your game says you hang on the legs on a wall or under a ceiling (r2), or not any more. */
	public static void hang(final ServerPlayer player, final boolean on) {
		if (on && BackLegs.out(player)) {
			if (player.getAttached(BackLegs.HANGING) == null) {
				player.setAttached(BackLegs.HANGING, true);
				play(player, SoundEvents.AMETHYST_BLOCK_HIT, 0.5F, 1.4F);
			}
			player.resetFallDistance();
		} else {
			player.removeAttached(BackLegs.HANGING);
		}
	}

	/** Holding attack on a foe in the legs' reach under your crosshair (x7): the legs take hold and pull. */
	public static void tug(final ServerPlayer player) {
		if (!BackLegs.out(player)) {
			return;
		}
		final LivingEntity target = aimed(player);
		final Legs legs = legs(player);
		if (target == null || !mayStrike(player, target)) {
			legs.tugTarget = -1;
			return;
		}
		if (legs.tugTarget != target.getId()) {
			legs.tugTarget = target.getId();
			legs.tugPulls = 0;
			legs.tugNext = player.level().getGameTime();
		}
	}

	public static void untug(final ServerPlayer player) {
		legs(player).tugTarget = -1;
	}

	private static void setOut(final ServerPlayer player, final boolean out) {
		if (out) {
			player.setAttached(BackLegs.OUT, true);
			play(player, NanoSounds.GRAB, 0.6F, 1.15F);
		} else {
			player.removeAttached(BackLegs.OUT);
			player.removeAttached(BackLegs.ALL_OUT);
			player.removeAttached(BackLegs.HANGING);
			play(player, NanoSounds.STRAND, 0.45F, 0.95F);
		}
	}

	/** The form changed ({@code NanoServer.setForm}): out of the legs form the four go in (risen they wait to come back). */
	static void formChanged(final ServerPlayer player, final NanoForm form) {
		if (!NanoArms.legsForm(form) && player.getAttached(BackLegs.OUT) != null) {
			player.removeAttached(BackLegs.OUT);
		}
		if (!NanoArms.legsForm(form)) {
			player.removeAttached(BackLegs.ALL_OUT);
			player.removeAttached(BackLegs.HANGING);
		}
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(final MinecraftServer server) {
		final Set<UUID> online = new HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			online.add(player.getUUID());
			tickPlayer(player);
		}
		LEGS.keySet().retainAll(online);
	}

	/** One tick of {@code player}'s legs (the server runs it for everyone online; the game tests call it directly). */
	public static void tickPlayer(final ServerPlayer player) {
		final NanoState state = NanoAttachments.get(player);
		final long now = player.level().getGameTime();
		final Legs legs = legs(player);
		if (!state.absorbed()) {
			if (player.getAttached(BackLegs.OUT) != null) {
				player.removeAttached(BackLegs.OUT);
			}
			brace(player, false);
			return;
		}
		scatteredTick(player, now);
		final boolean out = BackLegs.out(player);
		brace(player, out);
		if (!out) {
			if (player.getAttached(BackLegs.ALL_OUT) != null) {
				player.removeAttached(BackLegs.ALL_OUT);
			}
			if (player.getAttached(BackLegs.HANGING) != null && !player.isShiftKeyDown()) {
				player.removeAttached(BackLegs.HANGING);
			}
			legs.strikes.clear();
			legs.tugTarget = -1;
		}
		// mending between fights
		if (legs.hurt > 0.0F && now - legs.lastHit > BackLegs.MEND_AFTER) {
			legs.hurt = Math.max(0.0F, legs.hurt - BackLegs.MEND_PER_TICK);
		}
		if (out) {
			player.resetFallDistance(); // (x6) they reach the ground first and set you down
			for (Entity carried : player.getPassengers()) {
				carried.resetFallDistance(); // (x6) anyone you carry lands safe too
			}
			strikes(player, legs, now);
			if (BackLegs.allOut(player)) {
				allOut(player, legs, now);
			}
			tugTick(player, legs, now);
			// (r3) up off the ground after a knock-down in half the time: a quick push-up on the legs
			if (com.jaymospowers.power.web.KitchenCompat.isRising(player)) {
				if (!legs.hurried) {
					legs.hurried = true;
					com.jaymospowers.power.web.KitchenCompat.hurryRise(player);
				}
			} else {
				legs.hurried = false;
			}
		}
		crisisWatch(player, state, now);
	}

	/** The hold against a blast's shove (x3), on while the legs are out. */
	private static void brace(final ServerPlayer player, final boolean on) {
		final AttributeInstance blast = player.getAttribute(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE);
		if (blast == null) {
			return;
		}
		if (on) {
			if (!blast.hasModifier(BRACE_ID)) {
				blast.addTransientModifier(new AttributeModifier(BRACE_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
			}
		} else if (blast.hasModifier(BRACE_ID)) {
			blast.removeModifier(BRACE_ID);
		}
	}

	/**
	 * (x3) Something tried to push or pull {@code entity} ({@code strength} as the game's knockback has it): with the legs
	 * out it's held, the points stab into the ground (and the hold costs {@link BackLegs#BRACE_COST}); true when held, so
	 * the push doesn't happen. A first crisis (x9) can burst the legs out right here, when the push would take a host off
	 * an edge.
	 */
	public static boolean holds(final LivingEntity entity, final double strength, final double x, final double z) {
		if (!(entity instanceof ServerPlayer player) || strength <= 0.0) {
			return false;
		}
		if (!BackLegs.out(player)) {
			// (x9) about to be dragged off something, before the legs are yours: they burst out and hold you
			if (strength >= EDGE_PUSH && offEdge(player, -x, -z) && crisis(player, NanoFeatures.FOUR_LEGS, Rescue.HOLD)) {
				return true;
			}
			return false;
		}
		final Legs legs = legs(player);
		final long now = player.level().getGameTime();
		if (now - legs.lastBrace >= BackLegs.BRACE_EVERY) {
			legs.lastBrace = now;
			if (EnergyRules.fair(player)) {
				if (!EnergyRules.affords(player, BackLegs.BRACE_COST)) {
					return false; // no energy to hold with: the push takes you
				}
				NanoServer.spend(player, BackLegs.BRACE_COST);
			}
			fx(player, NanoPayloads.LegFx.BRACE, legs.nextLeg++ % BackLegs.count(player), -1);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 0.6F, 0.6F);
			hurtLegs(player, (float)Math.min(4.0, strength * 4.0));
		}
		return true;
	}

	/** Whether a push along ({@code dx}, {@code dz}) would carry {@code player} off an edge with a drop of {@link #EDGE_DROP} or more. */
	private static boolean offEdge(final ServerPlayer player, final double dx, final double dz) {
		if (!player.onGround()) {
			return false;
		}
		final double len = Math.sqrt(dx * dx + dz * dz);
		if (len < 1.0E-4) {
			return false;
		}
		final ServerLevel level = player.level();
		for (double d = 1.0; d <= EDGE_LOOK; d += 0.75) {
			final BlockPos at = BlockPos.containing(player.getX() + dx / len * d, player.getY() - 0.5, player.getZ() + dz / len * d);
			boolean floor = false;
			for (int down = 0; down < EDGE_DROP; down++) {
				if (!level.getBlockState(at.below(down)).getCollisionShape(level, at.below(down)).isEmpty()) {
					floor = true;
					break;
				}
			}
			if (!floor) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- fighting beside you (x4, x5)

	/** You hit {@code target}: with the legs out, two of them strike it a beat later. */
	private static void struck(final ServerPlayer player, final LivingEntity target) {
		if (!BackLegs.out(player) || !mayStrike(player, target)) {
			return;
		}
		final Legs legs = legs(player);
		final long now = player.level().getGameTime();
		// (c2) with Tock awake in you they act a beat sooner
		final int sooner = com.jaymospowers.power.nanite.tock.TockMind.in(player) ? 2 : 0;
		final int count = BackLegs.count(player);
		legs.strikes.add(new long[] {now + BackLegs.STRIKE_AFTER - sooner, target.getId(), legs.nextLeg++ % count});
		legs.strikes.add(new long[] {now + BackLegs.SECOND_AFTER - sooner, target.getId(), legs.nextLeg++ % count});
		com.jaymospowers.power.nanite.tock.TockMind.guidingLegs(player);
	}

	private static void strikes(final ServerPlayer player, final Legs legs, final long now) {
		for (Iterator<long[]> it = legs.strikes.iterator(); it.hasNext();) {
			final long[] s = it.next();
			if (now < s[0]) {
				continue;
			}
			it.remove();
			if (player.level().getEntity((int)s[1]) instanceof LivingEntity target && target.isAlive() && near(player, target) && mayStrike(player, target)) {
				strike(player, target, (int)s[2]);
			}
		}
	}

	/** (x5) Each leg picks its own hostile in reach and strikes it, every {@link BackLegs#ALL_OUT_EVERY} ticks, for a fast drain. */
	private static void allOut(final ServerPlayer player, final Legs legs, final long now) {
		if (EnergyRules.fair(player)) {
			if (!EnergyRules.affords(player, BackLegs.ALL_OUT_DRAIN)) {
				setAllOut(player, false);
				player.sendOverlayMessage(Txt.t("energy.out", "Out of energy"));
				return;
			}
			NanoServer.spend(player, BackLegs.ALL_OUT_DRAIN);
		}
		if (now < legs.nextAllOut) {
			return;
		}
		legs.nextAllOut = now + BackLegs.ALL_OUT_EVERY;
		final List<LivingEntity> foes = player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(BackLegs.REACH),
			e -> e != player && e.isAlive() && hostile(player, e) && near(player, e));
		// (c2) with Tock awake they pick better: the nearest first
		if (com.jaymospowers.power.nanite.tock.TockMind.in(player)) {
			foes.sort((a, b) -> Double.compare(a.distanceToSqr(player), b.distanceToSqr(player)));
		}
		final int count = BackLegs.count(player);
		for (int leg = 0; leg < count && !foes.isEmpty(); leg++) {
			// each its own: the next foe, round again when there are fewer foes than legs
			strike(player, foes.get(leg % foes.size()), leg);
		}
	}

	private static void strike(final ServerPlayer player, final LivingEntity target, final int leg) {
		target.setInvulnerableTime(0);
		target.hurtServer(player.level(), player.damageSources().playerAttack(player), BackLegs.STRIKE_DAMAGE);
		NanitePairing.golem(target); // (pick c3) a golem the legs touch shuts down
		fx(player, NanoPayloads.LegFx.STRIKE, leg, target.getId());
		player.level().playSound(null, target.getX(), target.getY(0.6), target.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.8F,
			0.7F + player.getRandom().nextFloat() * 0.2F);
	}

	/** Whether the legs may strike {@code target} beside you (x4): never a friend, a villager or someone downed. */
	public static boolean mayStrike(final ServerPlayer player, final LivingEntity target) {
		if (target == player || !target.isAlive() || target instanceof AbstractVillager || com.jaymospowers.core.wounds.Downed.isDowned(target)) {
			return false;
		}
		if (target instanceof OwnableEntity pet && pet.getOwner() == player) {
			return false;
		}
		if (target instanceof ServerPlayer other && com.jaymospowers.core.TeamTime.allied(player, other)) {
			return false;
		}
		if (player.isAlliedTo(target)) {
			return false;
		}
		return com.jaymospowers.combat.StrayBlows.fighting(player, target) || target instanceof Enemy;
	}

	/** Whether the all-out goes for {@code e} (x5: "only ever goes for hostiles"): a monster, or something after you. */
	private static boolean hostile(final ServerPlayer player, final LivingEntity e) {
		if (!mayStrike(player, e)) {
			return false;
		}
		return e instanceof Enemy || e instanceof Mob mob && mob.getTarget() == player;
	}

	private static boolean near(final ServerPlayer player, final LivingEntity target) {
		return target.distanceToSqr(player.getX(), player.getY(0.5), player.getZ()) <= (BackLegs.REACH + target.getBbWidth()) * (BackLegs.REACH + target.getBbWidth());
	}

	// ---------------------------------------------------------------- the tug (x7)

	private static void tugTick(final ServerPlayer player, final Legs legs, final long now) {
		if (legs.tugTarget < 0 || now < legs.tugNext) {
			return;
		}
		if (!(player.level().getEntity(legs.tugTarget) instanceof LivingEntity target) || !target.isAlive() || !near(player, target)
			|| !mayStrike(player, target)) {
			legs.tugTarget = -1;
			return;
		}
		legs.tugNext = now + BackLegs.TUG_EVERY;
		fx(player, NanoPayloads.LegFx.TUG, 0, target.getId());
		fx(player, NanoPayloads.LegFx.TUG, 1, target.getId());
		final ItemStack held = target.getMainHandItem();
		if (!held.isEmpty()) {
			// a tug the stronger side wins: your legs against its grip (a bigger, tougher body holds on longer)
			legs.tugPulls++;
			final float grip = target.getMaxHealth() / Math.max(1.0F, player.getMaxHealth());
			final int needs = Math.max(1, Mth.ceil(BackLegs.TUG_PULLS * grip));
			player.level().playSound(null, target.getX(), target.getY(0.6), target.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.6F, 1.2F);
			if (legs.tugPulls >= needs && !(target instanceof Player victim && victim.isCreative())) {
				final ItemStack taken = held.copy();
				target.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				final Vec3 from = target.position().add(0.0, target.getBbHeight() * 0.6, 0.0);
				final ItemEntity drop = new ItemEntity(player.level(), from.x, from.y, from.z, taken);
				final Vec3 toward = player.position().add(0.0, 1.0, 0.0).subtract(from).normalize().scale(0.35);
				drop.setDeltaMovement(toward.x, 0.25, toward.z);
				drop.setPickUpDelay(10);
				player.level().addFreshEntity(drop);
				player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8F, 0.6F);
				legs.tugPulls = 0;
				legs.tugTarget = -1;
			}
		} else if (!(target instanceof Player) || com.jaymospowers.combat.StrayBlows.fighting(player, target)) {
			// nothing in its hands: they drag it closer (a big beast barely moves)
			final Vec3 toward = player.position().subtract(target.position());
			final double dist = toward.length();
			if (dist > 1.6) {
				final double pull = 0.45 / Math.max(1.0, target.getBbWidth() * target.getBbHeight());
				final Vec3 v = toward.scale(pull / dist);
				target.push(v.x, 0.08, v.z);
				target.syncVelocity = true;
			}
		}
	}

	/** The creature under {@code player}'s crosshair within the legs' reach, or null. */
	private static @Nullable LivingEntity aimed(final ServerPlayer player) {
		final Vec3 eye = player.getEyePosition();
		final Vec3 look = player.getViewVector(1.0F);
		final Vec3 end = eye.add(look.scale(BackLegs.REACH));
		final AABB box = player.getBoundingBox().expandTowards(look.scale(BackLegs.REACH)).inflate(1.0);
		final net.minecraft.world.phys.EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end, box,
			e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator(), BackLegs.REACH * BackLegs.REACH);
		return hit != null && hit.getEntity() instanceof LivingEntity living ? living : null;
	}

	// ---------------------------------------------------------------- bursting apart (x8, f3)

	/** Damage on you while the legs are out wears them too (and a hold takes the push's share). */
	private static boolean allowDamage(final LivingEntity entity, final DamageSource source, final float amount) {
		if (!(entity instanceof ServerPlayer player)) {
			return true;
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed()) {
			return true;
		}
		if (BackLegs.out(player)) {
			if (source.is(DamageTypeTags.IS_EXPLOSION)) {
				holds(player, 1.0, 0.0, 0.0); // a blast's shove held (its knockback is resisted by the attribute)
			}
			if (!source.is(DamageTypeTags.IS_FALL)) {
				hurtLegs(player, amount);
			}
			// (f1) a bigger crisis: low in a fight with the four out
			if (player.getHealth() - amount < player.getMaxHealth() * LOW_HEALTH && inFight(player, source)) {
				crisis(player, NanoFeatures.SIX_LEGS, Rescue.RISE);
			}
		}
		return true;
	}

	private static void hurtLegs(final ServerPlayer player, final float amount) {
		final Legs legs = legs(player);
		legs.hurt += amount;
		legs.lastHit = player.level().getGameTime();
		if (legs.hurt >= BackLegs.TOUGHNESS) {
			scatter(player);
		}
	}

	/** Past their toughness (x8 note, f3): they don't break, they burst into loose cubes that crawl back to you. */
	public static void scatter(final ServerPlayer player) {
		final Legs legs = legs(player);
		legs.hurt = 0.0F;
		final long now = player.level().getGameTime();
		player.setAttached(BackLegs.SCATTERED, now + BackLegs.SCATTER_TICKS);
		player.removeAttached(BackLegs.ALL_OUT);
		player.removeAttached(BackLegs.HANGING);
		fx(player, NanoPayloads.LegFx.BURST, 0, -1);
		play(player, NanoSounds.SCATTER, 0.9F, 0.8F);
		NaniteBody.event("[nanotech] {}'s back legs burst apart", player.getName().getString());
		// (f1) the four knocked apart in a fight is a bigger crisis: the six come instead
		if (inFight(player, null)) {
			crisis(player, NanoFeatures.SIX_LEGS, Rescue.RISE);
		}
		if (NanoAttachments.get(player).form() == NanoForm.RISEN && BackLegs.scattered(player)) {
			// the six burst too: you come down onto your nanite legs
			NanoServer.setForm(player, NanoAttachments.get(player).withForm(NanoForm.LEGS));
		}
	}

	/** Crawling back: once the time is up, the swarm pays to pour them back in, waiting while the pool is short. */
	private static void scatteredTick(final ServerPlayer player, final long now) {
		final Long back = player.getAttached(BackLegs.SCATTERED);
		if (back == null || now < back || now % 20 != 0) {
			return;
		}
		if (EnergyRules.fair(player)) {
			if (!EnergyRules.affords(player, BackLegs.RETURN_COST)) {
				return; // (f3) with an empty pool they wait until you've eaten minerals
			}
			NanoServer.spend(player, BackLegs.RETURN_COST);
		}
		player.removeAttached(BackLegs.SCATTERED);
		play(player, NanoSounds.GATHER, 0.7F, 1.0F);
	}

	// ---------------------------------------------------------------- the crises (x9, f1)

	/** How a crisis saves you: holding you where you stand, pulling you onto a ledge out of a deadly fall, or rising on the six. */
	public enum Rescue {
		HOLD, LEDGE, RISE
	}

	/** Watches for a deadly fall (lava or the void below): the first opens the four, one with the four out opens the six. */
	private static void crisisWatch(final ServerPlayer player, final NanoState state, final long now) {
		if (player.isCreative() || player.isSpectator() || player.onGround() || player.isPassenger() || player.getAbilities().flying
			|| player.getDeltaMovement().y > CRISIS_FALL_SPEED || player.fallDistance < 2.0 || state.form() == NanoForm.SWARM
			|| state.form() == NanoForm.GLIDER || state.form() == NanoForm.THRUST || player.isFallFlying()) {
			return;
		}
		if (!deadlyBelow(player)) {
			return;
		}
		if (!NanoOpening.open(player, NanoFeatures.FOUR_LEGS)) {
			crisis(player, NanoFeatures.FOUR_LEGS, Rescue.LEDGE);
		} else if (BackLegs.four(player)) {
			crisis(player, NanoFeatures.SIX_LEGS, Rescue.LEDGE);
		}
	}

	/** Lava under you before anything solid, or nothing at all down to the bottom of the world. */
	private static boolean deadlyBelow(final ServerPlayer player) {
		final ServerLevel level = player.level();
		final BlockPos.MutableBlockPos at = BlockPos.containing(player.getX(), player.getY(), player.getZ()).mutable();
		for (int i = 0; i < CRISIS_LOOK_DOWN; i++) {
			if (at.getY() < level.getMinY()) {
				return true; // the void
			}
			final BlockState block = level.getBlockState(at);
			if (block.getFluidState().is(FluidTags.LAVA)) {
				return true;
			}
			if (!block.getCollisionShape(level, at).isEmpty() || block.getFluidState().is(FluidTags.WATER)) {
				return false;
			}
			at.move(0, -1, 0);
		}
		return at.getY() < level.getMinY();
	}

	/** In a fight: hurt by a creature lately (or by this blow's). */
	private static boolean inFight(final ServerPlayer player, final @Nullable DamageSource source) {
		if (source != null && source.getEntity() instanceof LivingEntity) {
			return true;
		}
		return player.getLastHurtByMob() != null && player.tickCount - player.getLastHurtByMobTimestamp() < FIGHT_TICKS;
	}

	/**
	 * (Kitchen asks before it knocks a player down.) A nanite host knocked down in a fight before the legs are theirs: they
	 * burst out and hold them up (x9), and the knock-down doesn't happen.
	 */
	public static boolean catchKnockDown(final Player player) {
		if (!(player instanceof ServerPlayer server) || NanoOpening.open(server, NanoFeatures.FOUR_LEGS) || !NanoAttachments.get(server).absorbed()
			|| !inFight(server, null)) {
			return false;
		}
		return crisis(server, NanoFeatures.FOUR_LEGS, Rescue.HOLD);
	}

	/**
	 * A crisis: {@code bit} ({@link NanoFeatures#FOUR_LEGS} first, {@link NanoFeatures#SIX_LEGS} the second, bigger time)
	 * opens, and the legs burst out by themselves to save you. True when it happened (it only happens once each, the six
	 * at least a day after the four, and only to a nanite host).
	 */
	public static boolean crisis(final ServerPlayer player, final int bit, final Rescue rescue) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed() || player.isCreative() || player.isSpectator() || NanoOpening.open(player, bit)) {
			return false;
		}
		final long now = player.level().getGameTime();
		if (bit == NanoFeatures.SIX_LEGS) {
			final Long first = player.getAttached(FIRST_CRISIS);
			if (!NanoOpening.open(player, NanoFeatures.FOUR_LEGS) || first != null && now - first < SECOND_AFTER) {
				return false;
			}
		}
		if (!NanoOpening.openByCrisis(player, bit)) {
			return false;
		}
		if (bit == NanoFeatures.FOUR_LEGS) {
			player.setAttached(FIRST_CRISIS, now);
		}
		NaniteBody.event("[nanotech] {}'s {} burst out in a crisis ({})", player.getName().getString(), bit == NanoFeatures.SIX_LEGS ? "six legs" : "four back legs",
			rescue);
		// the swarm rallies: whatever was scattered is back at once
		player.removeAttached(BackLegs.SCATTERED);
		legs(player).hurt = 0.0F;
		NanoState now2 = NanoAttachments.get(player);
		if (now2.form().bodyShaped() && now2.form() != NanoForm.LEGS && now2.form() != NanoForm.RISEN && !player.isPassenger()) {
			NanoServer.setForm(player, now2.withForm(NanoForm.LEGS));
			now2 = NanoAttachments.get(player);
		}
		if (now2.form() == NanoForm.LEGS) {
			player.setAttached(BackLegs.OUT, true);
		}
		if (rescue == Rescue.LEDGE) {
			pullToLedge(player);
		}
		if (bit == NanoFeatures.SIX_LEGS && NanoAttachments.get(player).form() == NanoForm.LEGS && ClimbRules.canHold(player)) {
			NanoServer.setForm(player, NanoAttachments.get(player).withForm(NanoForm.RISEN));
		}
		player.resetFallDistance();
		fx(player, NanoPayloads.LegFx.CRISIS, 0, -1);
		play(player, NanoSounds.GRAB, 1.0F, 0.75F);
		play(player, NanoSounds.SCATTER, 0.7F, 1.3F);
		return true;
	}

	/** Out of a deadly fall: the legs reach for the nearest ledge round you and pull you onto it (none in reach: they slow you). */
	private static void pullToLedge(final ServerPlayer player) {
		final ServerLevel level = player.level();
		final BlockPos centre = player.blockPosition();
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dy = LEDGE_UP; dy >= -LEDGE_DOWN; dy--) {
			for (int dx = -LEDGE_OUT; dx <= LEDGE_OUT; dx++) {
				for (int dz = -LEDGE_OUT; dz <= LEDGE_OUT; dz++) {
					final double d = dx * dx + dz * dz + dy * dy * 0.5;
					if (d >= bestDist || dx * dx + dz * dz > LEDGE_OUT * LEDGE_OUT) {
						continue;
					}
					at.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
					if (standable(level, at)) {
						best = at.immutable();
						bestDist = d;
					}
				}
			}
		}
		if (best != null) {
			player.connection.teleport(new net.minecraft.world.entity.PositionMoveRotation(Vec3.atBottomCenterOf(best), Vec3.ZERO, 0.0F, 0.0F),
				net.minecraft.world.entity.Relative.union(net.minecraft.world.entity.Relative.ROTATION));
		} else {
			player.setDeltaMovement(player.getDeltaMovement().multiply(0.2, 0.0, 0.2));
			player.syncVelocity = true;
			player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 200, 0, false, false));
		}
	}

	/** Somewhere to stand: solid footing (not lava or fire), and room for a body above it. */
	private static boolean standable(final ServerLevel level, final BlockPos feet) {
		final BlockPos floor = feet.below();
		final BlockState under = level.getBlockState(floor);
		if (under.getCollisionShape(level, floor).isEmpty() || !under.getFluidState().isEmpty() || under.is(net.minecraft.tags.BlockTags.FIRE)
			|| under.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) {
			return false;
		}
		for (int up = 0; up < 2; up++) {
			final BlockState room = level.getBlockState(feet.above(up));
			if (!room.getCollisionShape(level, feet.above(up)).isEmpty() || !room.getFluidState().isEmpty()) {
				return false;
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- shown and heard

	private static void fx(final ServerPlayer player, final int kind, final int leg, final int target) {
		if (player.connection == null) {
			return; // (not joined yet: nobody to show)
		}
		final NanoPayloads.LegFx fx = new NanoPayloads.LegFx(player.getId(), kind, leg, target);
		for (ServerPlayer watcher : PlayerLookup.tracking(player)) {
			if (ServerPlayNetworking.canSend(watcher, NanoPayloads.LegFx.TYPE)) {
				ServerPlayNetworking.send(watcher, fx);
			}
		}
		if (ServerPlayNetworking.canSend(player, NanoPayloads.LegFx.TYPE)) {
			ServerPlayNetworking.send(player, fx);
		}
	}

	private static void play(final ServerPlayer player, final net.minecraft.sounds.SoundEvent sound, final float volume, final float pitch) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
	}
}
