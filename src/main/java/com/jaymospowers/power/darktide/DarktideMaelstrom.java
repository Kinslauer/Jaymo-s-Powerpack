package com.jaymospowers.power.darktide;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.ZFighterKi;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * C held (ascended): the Maelstrom, Darktide's ultimate. A dome of dark water {@link #RADIUS} blocks across stands where
 * it was called for {@link #TICKS}, and it is water ({@link DarktideWater}): its caster swims through it as fast as through
 * the sea with Flow held full; everyone else swims at a crawl ({@link #DRAG}), runs out of breath {@link #GASP} times as fast
 * and then drowns as anyone does, and can't get out (the skin pulls them back). The drowned and the sea's own creatures are
 * at home in it: they breathe, and swim at whoever they're after. A bell rung in it is for the drowned ({@link DarktideBells}).
 * When it ends, or its caster lets it go by holding C again, the water comes down: {@link #CRASH_DAMAGE} to everyone in it.
 * <p>
 * <b>Maelstrom mode</b> (stylish combat patch 5; Andy: "an ascended mode for an extendable time after using the C
 * ultimate, where it summons a trident with all enchants and applies ink marks on hit"): as the dome ends, its caster
 * keeps the sea's trident in hand for {@link #MODE_TICKS}, {@link #MODE_PER_HIT} more for every hit it lands (melee or
 * thrown), never more than {@link #MODE_MOST} ahead. Every hit leaves an ink mark ({@link DarktideMarks}). It carries
 * every trident enchantment that can sit together: Impaling V, Unbreaking III and Mending always; in water or rain
 * Riptide III, out of it Loyalty III and Channeling ({@link #trident}). When the mode ends it dissolves, wherever it is,
 * and the hands hold what they held before.
 */
public final class DarktideMaelstrom {
	/** C held this long is the Maelstrom; let go sooner, it's the tap (raising a shadow). */
	static final int HOLD_TICKS = 12;
	static final double RADIUS = 12.0;
	static final int TICKS = 200, COOLDOWN = 2400, SWELL_TICKS = 16, FILM_TICKS = 40;
	static final float CRASH_DAMAGE = 16.0F;
	/** What's left each tick of the way on someone it was called on (they swim at about half a swimmer's pace). */
	public static final double DRAG = 0.82;
	/** How many breaths go for each one, and how often its caster is reminded of who's in it (ticks). */
	static final int GASP = 7, TOLD_EVERY = 20;
	/** How fast the sea's own swim at whoever they're after in it (blocks a tick, added each tick), and how near they stop. */
	static final double HOMING = 0.035, NEAR = 1.4;
	static final int COLOR = 0x12356E, FOAM = 0xCFE8FF;
	/** Maelstrom mode: how long it lasts, how much each hit adds, and how far ahead it can run at most (ticks). */
	static final int MODE_TICKS = 400, MODE_PER_HIT = 60, MODE_MOST = 1200;
	/** The most waves that roll in as it's called, and how near the water they come off must be: past the skin, above and below its foot (blocks). */
	static final int WAVES = 6, WATER_UP = 2, WATER_DOWN = 6;
	static final double WATER_NEAR = 10.0;
	/** The dome coming down: how long it's drawn, when it lands (ticks), how much of its radius the puddle covers, and how far up or down the puddle's ground may step. */
	static final int FALL_TICKS = 14, FALL_LANDS = 9, PUDDLE_STEP = 3;
	static final double PUDDLE_SHARE = 0.6;

	static final class Dome {
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 center;
		final long start;
		final long until;
		boolean swimming;
		/** When a bell was last answered in it, and the drowned cured in it, asleep till it falls. */
		long rung = Long.MIN_VALUE / 2;
		final List<net.minecraft.world.entity.Mob> asleep = new ArrayList<>();

		Dome(ServerPlayer owner, Vec3 center, long start) {
			this.owner = owner;
			this.level = owner.level();
			this.center = center;
			this.start = start;
			this.until = start + TICKS;
		}
	}

	private static final List<Dome> DOMES = new ArrayList<>();

	/** A dome on its way down, and when its water lands. */
	private record Fallen(ServerLevel level, Vec3 center, double radius, ServerPlayer owner, long at) {
	}

	private static final List<Fallen> FALLEN = new ArrayList<>();

	private DarktideMaelstrom() {
	}

	/** C held long enough: calls the Maelstrom, or brings a standing one down early. */
	static void key(ServerPlayer player) {
		DarktideLive live = DarktidePower.live(player);
		if (live.maelstrom != null) {
			end(player, true);
			return;
		}
		if (!DarktidePower.mastered(player) || !DarktidePower.ready(player, DarktideState.MAELSTROM)) {
			return;
		}
		ServerLevel level = player.level();
		Vec3 center = player.position();
		Dome dome = new Dome(player, center, level.getGameTime());
		live.maelstrom = dome;
		DOMES.add(dome);
		player.setAttached(DarktideWater.BALL, new DarktideWater.Ball(center, (float) AbilityPower.size(player, RADIUS), dome.start));
		DarktideGuard.drop(player);
		com.jaymospowers.core.UltimateFilm.play(player, com.jaymospowers.core.UltimateFilm.CRANE, FILM_TICKS, center, null, AbilityPower.size(player, RADIUS) * 2.0);
		DarktideMove.play(player, DarktideMove.CAST, DarktideMove.CAST_TICKS, 2);
		MagicFx.spectacle(level, center.add(0.0, 0.1, 0.0), "andrewfm01/actionlines_shockwave", 2.5F, FOAM, FILM_TICKS,
			MagicFx.RING, Vec3.ZERO, (float) AbilityPower.size(player, RADIUS));
		// whatever water is near comes in and closes over you, and the ground under the dome is water while it stands
		MagicFx.pool(level, center, (float) AbilityPower.size(player, RADIUS), DarktideLooks.WATER, TICKS, SWELL_TICKS);
		MagicFx.tornado(level, center, (float) AbilityPower.size(player, RADIUS) * 0.45F, (float) AbilityPower.size(player, RADIUS) * 0.85F, DarktideLooks.DEEP, TICKS);
		waves(level, center, player);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.PLAYERS, 1.0F, 0.5F);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 2.0F, 0.4F);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.CONDUIT_ACTIVATE, SoundSource.PLAYERS, 1.2F, 0.6F);
		com.jaymospowers.core.Shakes.heavy(player, center, AbilityPower.size(player, RADIUS) * 2.0, 1.0F);
		player.sendOverlayMessage(Component.translatable(DarktideBells.drowned(dome).isEmpty() ? "message.jaymospowers.darktide.maelstrom"
			: "message.jaymospowers.darktide.bell_hint").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
		DarktidePower.cooldown(player, DarktideState.MAELSTROM, COOLDOWN);
	}

	/**
	 * Waves roll in to {@code center} off whatever water lies near, a river, a lake or the sea, each from the side it is on; on dry land none
	 * come (Andy, 2027-01-01: "it should happen in game but ONLY near water").
	 */
	private static void waves(ServerLevel level, Vec3 center, ServerPlayer player) {
		double radius = AbilityPower.size(player, RADIUS);
		for (int i = 0; i < WAVES; i++) {
			double a = Math.PI * 2.0 * i / WAVES;
			Vec3 out = new Vec3(Math.cos(a), 0.0, Math.sin(a));
			double from = water(level, center, out, radius);
			if (from > 0.0) {
				MagicFx.wave(level, center.add(out.scale(from)), out.scale(-1.0), from - radius * 0.2, (float) radius * 0.9F, DarktideLooks.WATER, SWELL_TICKS);
			}
		}
	}

	/** How far off {@code out} of {@code center} water lies, from half the dome's radius to {@link #WATER_NEAR} past its skin; -1 if there's none. */
	private static double water(ServerLevel level, Vec3 center, Vec3 out, double radius) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (double d = radius * 0.5; d <= radius + WATER_NEAR; d += 2.0) {
			at.set(center.x + out.x * d, center.y, center.z + out.z * d);
			if (!com.jaymospowers.core.Loaded.made(level, at)) {
				return -1.0;
			}
			for (int y = WATER_UP; y >= -WATER_DOWN; y--) {
				at.setY(BlockPos.containing(center).getY() + y);
				if (level.getFluidState(at).is(net.minecraft.tags.FluidTags.WATER)) {
					return d;
				}
			}
		}
		return -1.0;
	}

	/**
	 * What the fallen dome leaves: real water, an eighth of a block deep, on the flat ground under it, thinning out to the edge. Only into air
	 * over a whole block, and only where the world may be changed; it runs, soaks and dries as any water so thin does.
	 */
	private static void puddle(ServerLevel level, Vec3 center, double radius, ServerPlayer owner) {
		if (!owner.mayBuild() || !level.getGameRules().get(GameRules.MOB_GRIEFING)) {
			return;
		}
		int r = (int) Math.ceil(radius);
		BlockPos middle = BlockPos.containing(center);
		BlockState thin = Fluids.WATER.getFlowing(1, false).createLegacyBlock();
		for (int dx = -r; dx <= r; dx++) {
			for (int dz = -r; dz <= r; dz++) {
				double far = Math.sqrt(dx * dx + dz * dz) / radius;
				if (far > 1.0 || level.getRandom().nextDouble() < far * far * 0.8) {
					continue;
				}
				BlockPos column = middle.offset(dx, 0, dz);
				if (!com.jaymospowers.core.Loaded.made(level, column)) {
					continue;
				}
				for (int y = PUDDLE_STEP; y >= -PUDDLE_STEP; y--) {
					BlockPos at = column.above(y), under = at.below();
					BlockState ground = level.getBlockState(under);
					if (!level.getBlockState(at).isAir() || ground.isAir()) {
						continue;
					}
					if (ground.isFaceSturdy(level, under, net.minecraft.core.Direction.UP) && ground.getFluidState().isEmpty()
						&& !level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, at)) {
						level.setBlock(at, thin, Block.UPDATE_ALL);
					}
					break;
				}
			}
		}
	}

	static List<Dome> domes() {
		return List.copyOf(DOMES);
	}

	static boolean inside(Dome dome, Vec3 at) {
		return at.distanceToSqr(dome.center) <= AbilityPower.size(dome.owner, RADIUS) * AbilityPower.size(dome.owner, RADIUS) && at.y >= dome.center.y - 1.5;
	}

	// ---- Maelstrom mode ------------------------------------------------------------------------------------------------

	private static void startMode(ServerPlayer player, DarktideLive live) {
		ServerLevel level = player.level();
		live.tideMode = level.getGameTime() + MODE_TICKS;
		DarktideTide.tridentOn(player, trident(level, player.isInWaterOrRain()));
		Vec3 hand = player.position().add(0.0, 1.0, 0.0);
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), 1.6F, DarktideLooks.PALE);
		level.sendParticles(MagicFx.mote(DarktideLooks.DROP, 0.9F), hand.x, hand.y, hand.z, 20, 0.4, 0.5, 0.4, 0.2);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 1.0F, 0.7F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.tide_mode").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
	}

	/** Whether {@code player} is in Maelstrom mode. */
	static boolean inMode(ServerPlayer player) {
		DarktideLive live = DarktidePower.liveIfAny(player);
		return live != null && live.tideMode >= 0L;
	}

	/** A hit in Maelstrom mode: it runs on {@link #MODE_PER_HIT} longer (no more than {@link #MODE_MOST} ahead). */
	static void extend(ServerPlayer player) {
		DarktideLive live = DarktidePower.liveIfAny(player);
		if (live != null && live.tideMode >= 0L) {
			live.tideMode = Math.min(live.tideMode + MODE_PER_HIT, player.level().getGameTime() + MODE_MOST);
		}
	}

	/** Maelstrom mode ends: the trident dissolves, wherever it is, and the hands get back what they held. */
	static void endMode(ServerPlayer player, DarktideLive live) {
		live.tideMode = -1L;
		for (net.minecraft.world.entity.projectile.arrow.ThrownTrident thrown : player.level().getEntitiesOfClass(
			net.minecraft.world.entity.projectile.arrow.ThrownTrident.class, player.getBoundingBox().inflate(96.0),
			t -> t.getOwner() == player && DarktideTide.conjuredBy(t.getWeaponItem(), player))) {
			DarktideLooks.ink(player.level(), thrown.position(), 8, 0.2);
			thrown.discard();
		}
		if (live.arms == DarktideState.ARMS_TRIDENT) {
			DarktideTide.revertArms(player, true);
		}
	}

	/** The sea's trident: every enchantment a trident can carry together, Riptide's set ({@code wet}) or Loyalty's. */
	static net.minecraft.world.item.ItemStack trident(ServerLevel level, boolean wet) {
		net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TRIDENT);
		enchant(level, stack, wet);
		return stack;
	}

	private static void enchant(ServerLevel level, net.minecraft.world.item.ItemStack stack, boolean wet) {
		stack.set(net.minecraft.core.component.DataComponents.ENCHANTMENTS, net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
		var lookup = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
		java.util.function.BiConsumer<net.minecraft.resources.ResourceKey<net.minecraft.world.item.enchantment.Enchantment>, Integer> add =
			(key, lvl) -> lookup.get(key).ifPresent(holder -> stack.enchant(holder, lvl));
		add.accept(net.minecraft.world.item.enchantment.Enchantments.IMPALING, 5);
		add.accept(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING, 3);
		add.accept(net.minecraft.world.item.enchantment.Enchantments.MENDING, 1);
		if (wet) {
			add.accept(net.minecraft.world.item.enchantment.Enchantments.RIPTIDE, 3);
		} else {
			add.accept(net.minecraft.world.item.enchantment.Enchantments.LOYALTY, 3);
			add.accept(net.minecraft.world.item.enchantment.Enchantments.CHANNELING, 1);
		}
	}

	private static void tickMode(ServerPlayer player, DarktideLive live) {
		if (live.tideMode < 0L) {
			return;
		}
		ServerLevel level = player.level();
		if (level.getGameTime() >= live.tideMode || !DarktidePower.mastered(player) || !player.isAlive()) {
			endMode(player, live);
			return;
		}
		// Dissolve the conjured trident if the player scrolls off it (unless it's currently thrown in flight)
		if (live.arms == DarktideState.ARMS_TRIDENT && !DarktideTide.conjuredBy(player.getMainHandItem(), player)) {
			boolean inFlight = !level.getEntitiesOfClass(net.minecraft.world.entity.projectile.arrow.ThrownTrident.class,
				player.getBoundingBox().inflate(96.0),
				t -> t.getOwner() == player && DarktideTide.conjuredBy(t.getWeaponItem(), player)).isEmpty();
			if (!inFlight) {
				endMode(player, live);
				return;
			}
		}
		if (player.tickCount % 10 == 0) {
			// Riptide in water or rain, Loyalty out of it
			net.minecraft.world.item.ItemStack held = player.getMainHandItem();
			boolean wet = player.isInWaterOrRain();
			var riptide = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
				.get(net.minecraft.world.item.enchantment.Enchantments.RIPTIDE);
			if (DarktideTide.conjuredBy(held, player) && riptide.isPresent()
				&& (net.minecraft.world.item.enchantment.EnchantmentHelper.getItemEnchantmentLevel(riptide.get(), held) > 0) != wet && !player.isUsingItem()) {
				enchant(level, held, wet);
			}
		}
	}

	/** The caster's own tick: Flow held full for as long as the dome stands. */
	static void tick(ServerPlayer player, DarktideLive live) {
		tickMode(player, live);
		Dome dome = live.maelstrom;
		if (dome == null) {
			return;
		}
		if (player.level() != dome.level || !DarktidePower.mastered(player)) {
			end(player, false);
			return;
		}
		live.flow = DarktideFlow.MAX;
		boolean in = inside(dome, player.position().add(0.0, player.getBbHeight() / 2.0, 0.0));
		dome.swimming = in;
	}

	/** Ends {@code player}'s Maelstrom, if one stands: with {@code crash}, the water comes down on everyone in it. */
	static void end(ServerPlayer player, boolean crash) {
		DarktideLive live = DarktidePower.liveIfAny(player);
		Dome dome = live == null ? null : live.maelstrom;
		if (dome == null) {
			return;
		}
		live.maelstrom = null;
		DOMES.remove(dome);
		player.removeAttached(DarktideWater.BALL);
		DarktideBells.wake(dome);
		if (crash && player.isAlive() && DarktidePower.mastered(player)) {
			// (it came down, let go or run out: not a power lost or a world left)
			startMode(player, live);
		}
		if (dome.swimming) {
			// set down gently: the water's own fall is not the caster's
			player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, true, false, false));
		}
		for (LivingEntity friend : dome.level.getEntitiesOfClass(LivingEntity.class, new AABB(dome.center, dome.center).inflate(AbilityPower.size(player, RADIUS)),
			e -> e != player && e.isAlive() && DarktideMoves.friendly(player, e) && inside(dome, e.position().add(0.0, e.getBbHeight() / 2.0, 0.0)))) {
			friend.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, true, false, false));
		}
		if (crash) {
			crash(dome);
		}
	}

	private static void crash(Dome dome) {
		ServerLevel level = dome.level;
		Vec3 c = dome.center;
		for (LivingEntity victim : victims(dome)) {
			if (DarktideMoves.hit(dome.owner, victim, CRASH_DAMAGE)) {
				victim.setDeltaMovement(victim.getDeltaMovement().multiply(0.2, 0.0, 0.2).add(0.0, -0.9, 0.0));
				victim.syncVelocity = true;
				if (DarktideStatus.humanoid(victim)) {
					DarktideStatus.cripple(victim, dome.owner);
				}
			}
		}
		// it comes down as one sheet, spray thrown up where it lands, and real water is left lying there
		float radius = (float) AbilityPower.size(dome.owner, RADIUS);
		MagicFx.collapse(level, c, radius, COLOR, FALL_TICKS);
		level.sendParticles(new MagicFx.Wisp(DarktideLooks.DROP, 1.0F, MagicFx.KIND_DROP), c.x, c.y + 1.2, c.z, 160, radius * 0.45, 0.8, radius * 0.45, 0.16);
		level.sendParticles(MagicFx.mote(DarktideLooks.PALE, 0.8F), c.x, c.y + 0.8, c.z, 50, radius * 0.45, 0.5, radius * 0.45, 0.08);
		FALLEN.add(new Fallen(level, c, radius * PUDDLE_SHARE, dome.owner, level.getGameTime() + FALL_LANDS));
		level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 2.5F, 0.35F);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.PLAYERS, 2.0F, 0.5F);
		com.jaymospowers.core.Shakes.heavy(dome.owner, c, AbilityPower.size(dome.owner, RADIUS) * 2.5, 1.4F);
	}

	private static List<LivingEntity> victims(Dome dome) {
		return dome.level.getEntitiesOfClass(LivingEntity.class, new AABB(dome.center, dome.center).inflate(AbilityPower.size(dome.owner, RADIUS) + 1.0),
			e -> e.isAlive() && !e.isSpectator() && !DarktideMoves.friendly(dome.owner, e) && !dome.asleep.contains(e)
				&& inside(dome, e.position().add(0.0, e.getBbHeight() / 2.0, 0.0)));
	}

	/** Whether the water's where {@code body} lives: the drowned, the sea's own creatures, and another master of the tide. */
	private static boolean home(LivingEntity body) {
		return body instanceof net.minecraft.world.entity.monster.zombie.Drowned || body.is(net.minecraft.tags.EntityTypeTags.AQUATIC)
			|| body instanceof Player player && DarktidePower.has(player);
	}

	/** One of the sea's own swims at whoever it's after: there's no block of water here for it to find a way through. */
	private static void hunt(LivingEntity body) {
		LivingEntity prey = body instanceof net.minecraft.world.entity.Mob mob && !mob.isNoAi() ? mob.getTarget() : null;
		if (prey == null || !prey.isAlive()) {
			return;
		}
		Vec3 to = prey.getBoundingBox().getCenter().subtract(body.getBoundingBox().getCenter());
		((net.minecraft.world.entity.Mob) body).getLookControl().setLookAt(prey);
		if (to.length() > NEAR) {
			body.setDeltaMovement(body.getDeltaMovement().add(to.normalize().scale(HOMING)));
		}
	}

	static void tickWorld(MinecraftServer server) {
		DarktideWater.gather(server.getAllLevels(), false);
		FALLEN.removeIf(fallen -> {
			if (fallen.level.getGameTime() < fallen.at) {
				return false;
			}
			puddle(fallen.level, fallen.center, fallen.radius, fallen.owner);
			return true;
		});
		if (DOMES.isEmpty()) {
			return;
		}
		for (Iterator<Dome> it = new ArrayList<>(DOMES).iterator(); it.hasNext(); ) {
			Dome dome = it.next();
			ServerLevel level = dome.level;
			long now = level.getGameTime();
			if (dome.owner.isRemoved() || !dome.owner.isAlive()) {
				end(dome.owner, false);
				DOMES.remove(dome);
				continue;
			}
			if (now >= dome.until) {
				end(dome.owner, true);
				continue;
			}
			// the dome: a great ball of dark water sunk to its middle in the ground, swelling up as it's called
			float swell = Math.min(1.0F, (now - dome.start + 1) / (float) SWELL_TICKS);
			ZFighterKi.waterOrb(level, -(dome.owner.getId() * 4 + 2), dome.center, AbilityPower.size(dome.owner, RADIUS) * 2.0 * (1.0 - (1.0 - swell) * (1.0 - swell)), COLOR);
			var random = level.getRandom();
			for (int i = 0; i < 10; i++) {
				// ink turning slowly through it
				double a = random.nextDouble() * Math.PI * 2.0;
				double r = Math.sqrt(random.nextDouble()) * AbilityPower.size(dome.owner, RADIUS) * 0.9;
				double y = random.nextDouble() * Math.sqrt(Math.max(0.0, AbilityPower.size(dome.owner, RADIUS) * AbilityPower.size(dome.owner, RADIUS) - r * r));
				level.sendParticles(MagicFx.miasma(0x0C2450, 1.8F), dome.center.x + Math.cos(a) * r, dome.center.y + y, dome.center.z + Math.sin(a) * r,
					1, 0.2, 0.2, 0.2, 0.0);
			}
			DarktideBells.drift(dome, now);
			for (LivingEntity victim : victims(dome)) {
				Vec3 off = victim.position().add(0.0, victim.getBbHeight() / 2.0, 0.0).subtract(dome.center);
				double d = off.length();
				if (d > AbilityPower.size(dome.owner, RADIUS) - 1.5) {
					// can't swim out: pulled back from the skin
					Vec3 back = off.normalize().scale(-0.3);
					victim.setDeltaMovement(back.x, Math.min(back.y, 0.05), back.z);
					victim.syncVelocity = true;
				}
				if (now % TOLD_EVERY == 0) {
					DarktideTide.enemy(dome.owner, victim);
				}
				if (home(victim)) {
					hunt(victim);
					continue;
				}
				// (the game itself takes one breath a tick, and drowns whoever has none left)
				if (victim.getAirSupply() > 0 && DarktideWater.under(victim)) {
					victim.setAirSupply(Math.max(0, victim.getAirSupply() - (GASP - 1)));
				}
				victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 20, 2), dome.owner);
			}
		}
	}

	static void clear() {
		DarktideWater.clear();
		DOMES.clear();
		FALLEN.clear();
	}
}
