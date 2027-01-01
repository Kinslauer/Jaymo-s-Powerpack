package com.jaymospowers.power.darktide;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The shade: a Darktide user who dies at night comes back as their own shadow instead (once a night). The shade can't
 * stand the sun: in sunlight (a world with a sun, bright out, eyes under open sky, not under water) it smoulders for
 * {@link #SUN_GRACE_TICKS} and burns away. The user dies for real, every item they carry turns to nothing and a little
 * {@link #ASH shadow ash} is all that drops. Hidden through the day (a roof, a cave, deep water, the rain, the Nether
 * or the End) it lasts until the next nightfall, when the user is flesh again. A shade that dies again just dies. Saved
 * in {@link DarktideState.Save#shadeUntil()}, so logging out doesn't dodge the sun.
 */
public final class DarktideShade {
	/** Health the shade comes back with. */
	static final float REBIRTH_HEALTH = 10.0F;
	/** The screen goes dark this long as the shadow takes over (ticks). */
	static final int REBIRTH_DARKNESS_TICKS = 60;
	/** A shade is warned this long before dawn (ticks, 30 s). */
	static final long DAWN_WARNING_TICKS = 600L;
	/** How long a shade can stand in sunlight before it burns away (10 seconds = 200 ticks). */
	public static final int SUN_GRACE_TICKS = 200;
	/** Minimum stored shadows required to absorb and revive to flesh (all held shadows are consumed). */
	static final int REVIVE_SHADOWS = 3;
	/** A shade's shadows are drawn from bodies lying this near, and where there are too few, from the dark this far round it (blocks). */
	static final double BODIES_NEAR = 16.0, DARK_NEAR = 6.0;
	/** The most places the strands come from at once, and how often each sends more (ticks). */
	static final int MOST_STRANDS = 9, STRANDS_EVERY = 5;
	/** How wide the pool a shade rises from lies (blocks). */
	static final float RISE_POOL = 1.8F;
	/** Shadow ash left where a shade burned away. */
	static final int ASH_DROPPED = 3;
	/** The black dust a shade sheds as it moves: colour and size, and how many specks every {@link #DUST_EVERY} ticks. */
	static final ParticleOptions DUST = MagicFx.wisp(0x0B0B0F, 1.3F);
	static final int DUST_EVERY = 2, DUST_COUNT = 3;
	/** The sun burning a shade away: {@code jaymospowers:darktide_dawn}, through everything. */
	static final ResourceKey<DamageType> DAWN = ResourceKey.create(Registries.DAMAGE_TYPE, JaymosPowers.id("darktide_dawn"));

	/** {@code jaymospowers:shadow_ash}: what's left of a shade the sun caught. */
	static Item ASH;

	private DarktideShade() {
	}

	static void registerItems() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("shadow_ash"));
		ASH = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)));
	}

	/** Whether {@code entity} is walking as their shadow. Both sides (synced). */
	public static boolean shade(LivingEntity entity) {
		return entity.getAttached(DarktideState.SHADE) != null;
	}

	/** A Darktide user's death at night becomes the shade's rising (the shade's own death is final). */
	static boolean allowDeath(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof ServerPlayer player) || !DarktidePower.has(player) || player.isSpectator()) {
			return true;
		}
		// already a shade, day, a dimension without night, /kill or the void: dies for real; a held totem goes first
		if (DarktideState.save(player).shadeUntil() > 0L) {
			// a shadow leaves no body behind (Jaymo's Kitchen would lay one down)
			player.addTag(DarktideTide.NO_CORPSE_TAG);
			return true;
		}
		if (!DarktideFlow.night(player.level()) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				|| com.jaymospowers.baubles.WornTotems.ready(player)) {
			return true;
		}
		rise(player);
		return false;
	}

	/** A real death ends the shade, so the respawned player (the save is copied on death) starts whole. */
	static void afterDeath(LivingEntity entity, DamageSource source) {
		if (entity instanceof ServerPlayer player && DarktideState.save(player).shadeUntil() > 0L) {
			setShade(player, 0L);
		}
	}

	/** Nothing reaches a shade while it's still coming up out of its pool. */
	static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof ServerPlayer) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return true;
		}
		DarktideState.Move move = DarktideMove.current(entity);
		return move == null || move.kind() != DarktideMove.RISE;
	}

	static void rise(ServerPlayer player) {
		player.setHealth(REBIRTH_HEALTH);
		player.removeAllEffects();
		player.clearFire();
		player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, REBIRTH_DARKNESS_TICKS, 0, false, false, true));
		setShade(player, DarktidePower.nextNightfall(player.level().getOverworldClockTime()));
		DarktideLive live = DarktidePower.live(player);
		live.flow = DarktideFlow.MAX;
		live.dawnWarned = false;
		live.sunTicks = 0;
		ServerLevel level = player.level();
		// the body goes into the ink it fell in, and the shadow comes up out of it (drawn by DarktidePose)
		DarktideGuard.drop(player);
		player.setDeltaMovement(0.0, Math.min(0.0, player.getDeltaMovement().y), 0.0);
		player.syncVelocity = true;
		DarktideMove.play(player, DarktideMove.RISE, DarktideMove.RISE_TICKS, 0);
		com.jaymospowers.combat.MoveView.show(player, DarktideMove.RISE_TICKS);
		MagicFx.pool(level, ground(player), RISE_POOL, DarktideLooks.INK, DarktideMove.RISE_TICKS + 24, 8);
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), player.getX(), player.getY() + 0.3, player.getZ(), 30, 0.5, 0.25, 0.5, 0.03);
		level.sendParticles(DUST, player.getX(), player.getY() + 0.3, player.getZ(), 60, 0.6, 0.3, 0.6, 0.0);
		level.sendParticles(ParticleTypes.SCULK_SOUL, player.getX(), player.getY() + 1.0, player.getZ(), 12, 0.3, 0.6, 0.3, 0.02);
		whisper(player, "shade_rises", SoundEvents.WARDEN_EMERGE, ChatFormatting.DARK_AQUA);
		com.jaymospowers.core.Shakes.send(player, 1.5F);
	}

	/** Makes {@code player} a shade until the overworld clock reaches {@code until}, or ends it ({@code 0}). */
	static void setShade(ServerPlayer player, long until) {
		player.setAttached(DarktideState.SAVE, DarktideState.save(player).withShadeUntil(until));
		setDrawnDark(player, until > 0L);
	}

	private static void setDrawnDark(ServerPlayer player, boolean on) {
		if (on) {
			player.setAttached(DarktideState.SHADE, true);
		} else {
			player.removeAttached(DarktideState.SHADE);
		}
	}

	/** In sunlight: a world with a sun, bright out (not night, not rain), eyes under open sky and not under water. Both sides. */
	public static boolean sunlit(LivingEntity entity) {
		net.minecraft.world.level.Level level = entity.level();
		return !level.dimensionType().hasFixedTime() && level.isBrightOutside() && level.canSeeSky(BlockPos.containing(entity.getEyePosition()))
			&& !entity.isUnderWater();
	}

	/**
	 * Takes in all held shadows (minimum {@link #REVIVE_SHADOWS}; consumes every stored shadow even if more than 3): they come in strands
	 * of ink, from the bodies lying near first ({@link #tickAbsorb}), and with the last of them the Shade is flesh again.
	 */
	static boolean absorbToRevive(ServerPlayer player) {
		if (!shade(player)) {
			return false;
		}
		if (DarktideMove.held(player)) {
			return true;
		}
		DarktideState.Save save = DarktideState.save(player);
		int count = save.shadows().size();
		if (count < REVIVE_SHADOWS) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shade_need_souls", REVIVE_SHADOWS)
				.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
			return true;
		}
		DarktideLive live = DarktidePower.live(player);
		DarktideGuard.drop(player);
		live.absorbFrom = sources(player, Math.min(count, MOST_STRANDS));
		live.absorbAt = player.level().getGameTime() + DarktideMove.ABSORB_TICKS;
		DarktideMove.play(player, DarktideMove.ABSORB, DarktideMove.ABSORB_TICKS, 0);
		com.jaymospowers.combat.MoveView.show(player, DarktideMove.ABSORB_TICKS);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0F, 0.5F);
		return true;
	}

	/** Where {@code count} shadows come from: bodies lying near, then the dark on the ground all round. */
	private static java.util.List<Vec3> sources(ServerPlayer player, int count) {
		ServerLevel level = player.level();
		java.util.List<Vec3> from = new java.util.ArrayList<>();
		for (net.minecraft.world.entity.Entity body : level.getEntities(player, player.getBoundingBox().inflate(BODIES_NEAR))) {
			if (from.size() < count && com.jaymospowers.power.web.KitchenCompat.freeCorpseOf(body) != null) {
				from.add(body.getBoundingBox().getCenter());
			}
		}
		double turn = level.getRandom().nextDouble() * Math.PI * 2.0;
		for (int i = 0; from.size() < count; i++) {
			double a = turn + Math.PI * 2.0 * i / count;
			double far = DARK_NEAR * (0.75 + 0.5 * level.getRandom().nextDouble());
			Vec3 at = player.position().add(Math.cos(a) * far, 1.0, Math.sin(a) * far);
			BlockHitResult hit = level.clip(new ClipContext(at, at.add(0.0, -4.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
			from.add(hit.getLocation().add(0.0, 0.1, 0.0));
		}
		return from;
	}

	/** The ground under {@code player}'s feet (a little way down at most), for what lies on it. */
	private static Vec3 ground(ServerPlayer player) {
		Vec3 feet = player.position().add(0.0, 0.2, 0.0);
		BlockHitResult hit = player.level().clip(new ClipContext(feet, feet.add(0.0, -3.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.MISS ? player.position() : hit.getLocation();
	}

	/** The shadows coming in: strands from each of them into the chest, until the last is in and the shade is flesh. */
	private static void tickAbsorb(ServerPlayer player, DarktideLive live) {
		long left = live.absorbAt - player.level().getGameTime();
		if (left <= 0L) {
			live.absorbAt = -1L;
			live.absorbFrom = java.util.List.of();
			revive(player);
			return;
		}
		if (left > 8L && left % STRANDS_EVERY == 0L) {
			Vec3 chest = player.position().add(0.0, player.getBbHeight() * 0.68, 0.0);
			for (Vec3 from : live.absorbFrom) {
				DarktideLooks.strands(player.level(), from, chest, 2);
			}
		}
	}

	/** Every held shadow taken in: flesh again. */
	private static void revive(ServerPlayer player) {
		DarktideState.Save save = DarktideState.save(player);
		int count = save.shadows().size();
		player.setAttached(DarktideState.SAVE, save.withShadows(java.util.List.of()).withShadeUntil(0L));
		setDrawnDark(player, false);
		DarktideLive live = DarktidePower.live(player);
		live.sunTicks = 0;
		live.dawnWarned = false;
		player.removeEffect(MobEffects.DARKNESS);
		player.setHealth(player.getMaxHealth());
		ServerLevel level = player.level();
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), 2.2F, DarktideLooks.PALE);
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.8F), player.getX(), player.getY() + 1.0, player.getZ(), 32, 0.5, 0.8, 0.5, 0.04);
		level.sendParticles(MagicFx.mote(DarktideLooks.PALE, 0.9F), player.getX(), player.getY() + 1.0, player.getZ(), 28, 0.4, 0.7, 0.4, 0.06);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.85F, 0.85F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.shade_revived", count)
			.withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC));
	}

	static void tick(ServerPlayer player, DarktideLive live) {
		if (player.isAlive()) {
			// (only a dead shade's body needs it)
			player.removeTag(DarktideTide.NO_CORPSE_TAG);
		}
		long until = DarktideState.save(player).shadeUntil();
		if (until > 0L != shade(player)) {
			// joining as a shade: the drawn-dark flag isn't saved, only the save is
			setDrawnDark(player, until > 0L);
		}
		if (until <= 0L) {
			live.absorbAt = -1L;
			return;
		}
		if (live.absorbAt >= 0L && player.isAlive()) {
			// (neither the sun nor nightfall comes between: it's a couple of seconds)
			tickAbsorb(player, live);
			return;
		}
		long clock = player.level().getOverworldClockTime();
		if (until - clock > DarktidePower.DAY_TICKS) {
			// the clock was turned back: the shade still lasts only until the coming nightfall
			until = DarktidePower.nextNightfall(clock);
			setShade(player, until);
		}
		if (clock >= until) {
			setShade(player, 0L);
			live.sunTicks = 0;
			whisper(player, "shade_survives", SoundEvents.CONDUIT_ACTIVATE, ChatFormatting.AQUA);
			return;
		}
		long time = Math.floorMod(clock, DarktidePower.DAY_TICKS);
		boolean night = time >= DarktideFlow.NIGHT_START && time < DarktideFlow.NIGHT_END;
		if (night && !live.dawnWarned && time >= DarktideFlow.NIGHT_END - DAWN_WARNING_TICKS) {
			live.dawnWarned = true;
			whisper(player, "shade_dawn_near", SoundEvents.CONDUIT_AMBIENT_SHORT, ChatFormatting.DARK_AQUA);
		} else if (!night) {
			live.dawnWarned = false;
		}
		ServerLevel level = player.level();
		if (player.tickCount % DUST_EVERY == 0) {
			// black dust off the whole body, drifting down; now and then a wisp of ash
			level.sendParticles(DUST, player.getX(), player.getY() + 0.9, player.getZ(), DUST_COUNT, 0.3, 0.55, 0.3, 0.0);
			if (player.tickCount % 10 == 0) {
				level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 0.8F), player.getX(), player.getY() + 1.0, player.getZ(), 4, 0.35, 0.6, 0.35, 0.0);
			}
		}
		if (!sunlit(player) || player.isCreative()) {
			live.sunTicks = 0;
			return;
		}
		if (live.sunTicks++ == 0) {
			whisper(player, "shade_sunlit", SoundEvents.FIRE_AMBIENT, ChatFormatting.GOLD);
		}
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.4F), player.getX(), player.getY() + 1.0, player.getZ(), 6, 0.3, 0.6, 0.3, 0.02);
		if (live.sunTicks >= SUN_GRACE_TICKS) {
			live.sunTicks = 0;
			burn(player);
		}
	}

	/** The sun caught the shade: everything it carries goes with it, a little ash is left, and the user dies for real. */
	static void burn(ServerPlayer player) {
		ServerLevel level = player.level();
		setShade(player, 0L);
		// Tide Arms hands the real items back first, so they go too
		DarktideTide.revertArms(player, false);
		player.getInventory().clearContent();
		player.inventoryMenu.getCraftSlots().clearContent();
		player.containerMenu.setCarried(ItemStack.EMPTY);
		player.containerMenu.broadcastChanges();
		ItemEntity ash = new ItemEntity(level, player.getX(), player.getY() + 0.2, player.getZ(), new ItemStack(ASH, ASH_DROPPED));
		ash.setDefaultPickUpDelay();
		level.addFreshEntity(ash);
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 2.4F), player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.4, 0.8, 0.4, 0.03);
		level.sendParticles(MagicFx.miasma(DarktideLooks.INK, 0.8F), player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.5, 1.0, 0.5, 0.0);
		level.sendParticles(MagicFx.miasma(DarktideLooks.ASH, 0.8F), player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.5, 1.0, 0.5, 0.0);
		level.sendParticles(DUST, player.getX(), player.getY() + 1.0, player.getZ(), 120, 0.6, 1.0, 0.6, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 0.6F);
		// nothing but ash: no body for Jaymo's Kitchen to lay down
		player.addTag(DarktideTide.NO_CORPSE_TAG);
		player.hurtServer(level, new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAWN)), Float.MAX_VALUE);
	}

	private static void whisper(ServerPlayer player, String key, SoundEvent sound, ChatFormatting colour) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide." + key).withStyle(colour, ChatFormatting.ITALIC));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 0.8F, 0.6F);
	}
}
