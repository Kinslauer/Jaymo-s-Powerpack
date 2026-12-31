package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.HudBar;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.gravity.GravityMeteorCrater;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A splinter of raw magic (Andy's pick, 2026-12-30). From the third night on one may fall out of the black where his drakes come down
 * ({@link #THING}), burning green where it stands. Squeeze it ({@code use}) and as long as it stays in that hand nothing can stand up to
 * you: every {@link #STEP} ticks it offers more, and gives it. Let go (another slot, the other hand, drop it, or squeeze again) and it
 * crumbles, leaving you the weaker for however long you held on. Hold it past {@link #TEARS} and it tears up the land you stand on, and you
 * with it. Each is good for one holding.
 */
public final class WildSplinter {
	// ---- tuning ----
	/** Each step is this long; the ground begins to go at this one; and past this many ticks it all does. */
	static final int STEP = 200, GROUND = 3;
	static final int TEARS = STEP * 5;
	/** What it tears: a hole this wide (half, blocks), and this much of its holder's health. */
	private static final double HOLE = 11.0, THROWN = 14.0;
	private static final float COSTS = 0.6F, HARMS = 40.0F;
	/** A blow with it in hand goes on into whoever's round the one struck, from the second step (half hearts for each step, blocks). */
	private static final float SPILLS = 3.0F;
	private static final double SPILL = 4.5;
	/** Weak for this long after for each step held (ticks). */
	private static final int AFTER = 200;
	private static final int GREEN = 0x6CFFB0, DEEP = 0x1E8C6A;

	private record Held(long since, InteractionHand hand) {
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();
	private static boolean spilling;

	public static Item SPLINTER;

	private WildSplinter() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("wild_splinter"));
		SPLINTER = Registry.register(BuiltInRegistries.ITEM, key, new SplinterItem(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.EPIC).fireResistant()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(new ItemStack(SPLINTER)));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!HELD.isEmpty()) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					Held held = HELD.get(player.getUUID());
					if (held != null) {
						holds(player, held);
					}
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> HELD.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HELD.clear());
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (!spilling && taken > 0.0F && source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player && HELD.get(player.getUUID()) instanceof Held held
				&& entity.level() instanceof ServerLevel level) {
				spills(level, player, entity, step(level.getGameTime() - held.since));
			}
		});
	}

	/** How far it has got after {@code ticks}: 0 at first, one more every {@link #STEP}. */
	static int step(long ticks) {
		return (int) Math.max(0L, Math.min(4L, ticks / STEP));
	}

	/** Whether {@code player} has one going. */
	static boolean holding(ServerPlayer player) {
		return HELD.containsKey(player.getUUID());
	}

	static void squeeze(ServerPlayer player, InteractionHand hand) {
		ServerLevel level = player.level();
		if (holding(player)) {
			letGo(player);
			return;
		}
		HELD.put(player.getUUID(), new Held(level.getGameTime(), hand));
		MagicFx.blast(level, player.position().add(0.0, 1.0, 0.0), 3.0F, GREEN);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 1.5F, 0.7F);
	}

	private static void holds(ServerPlayer player, Held held) {
		ServerLevel level = player.level();
		long t = level.getGameTime() - held.since;
		if (t < 0 || !player.isAlive() || Downed.isDowned(player) || !player.getItemInHand(held.hand).is(SPLINTER)) {
			letGo(player);
			return;
		}
		if (t >= TEARS) {
			tears(level, player);
			return;
		}
		int step = step(t);
		Vec3 at = player.position();
		if (t % STEP == 0) {
			// it gives, and offers more
			for (var effect : java.util.List.of(MobEffects.STRENGTH, MobEffects.RESISTANCE, MobEffects.SPEED, MobEffects.REGENERATION)) {
				int most = effect == MobEffects.RESISTANCE ? 2 : effect == MobEffects.STRENGTH ? 4 : 2;
				player.addEffect(new MobEffectInstance(effect, STEP + 10, Math.min(most, step), false, false));
			}
			MagicFx.ring(level, at.add(0.0, 0.2, 0.0), 3.0F + step * 2.0F, GREEN);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 1.5F, 0.7F + 0.15F * step);
		}
		if (t % Math.max(8, 40 - step * 8) == 0) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.2F + 0.3F * step, 0.8F + 0.12F * step);
		}
		if (t % 4 == 0) {
			level.sendParticles(MagicFx.wisp(GREEN, 1.0F), at.x, at.y + 1.0, at.z, 2 + step * 2, 0.4, 0.7, 0.4, 0.04);
			HudBar.hold(player, "wild_splinter", t / (float) TEARS, step >= GROUND ? 0xFF5A5A : GREEN, Component.translatable(step >= GROUND ? "hud.jaymospowers.wild_splinter.go"
				: "hud.jaymospowers.wild_splinter.more"), false);
		}
		if (step >= GROUND && t % 6 == 0) {
			// the ground comes up round them
			double turn = level.getRandom().nextDouble() * Math.PI * 2.0, out = 2.0 + level.getRandom().nextDouble() * 6.0;
			Vec3 from = at.add(Math.cos(turn) * out, -0.3, Math.sin(turn) * out);
			MagicFx.boulder(level, from, from.add(0.0, 2.5 + level.getRandom().nextDouble() * 3.0, 0.0), 0.5F + level.getRandom().nextFloat() * 0.6F, DEEP, 40);
			Shakes.around(level, at, 20.0, 0.3F + 0.25F * (step - GROUND));
		}
	}

	private static void spills(ServerLevel level, ServerPlayer player, LivingEntity struck, int step) {
		if (step < 1) {
			return;
		}
		Vec3 at = struck.position().add(0.0, struck.getBbHeight() * 0.5, 0.0);
		MagicFx.ring(level, at, (float) SPILL, GREEN);
		spilling = true;
		try {
			for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, struck.getBoundingBox().inflate(SPILL), e -> e != struck && !com.jaymospowers.core.GodTier.spared(player, e))) {
				other.hurtServer(level, level.damageSources().playerAttack(player), SPILLS * step);
				Vec3 way = other.position().subtract(struck.position()).multiply(1.0, 0.0, 1.0);
				way = way.lengthSqr() < 1.0E-4 ? player.getViewVector(1.0F) : way.normalize();
				other.push(way.x * 0.5 * step, 0.3, way.z * 0.5 * step);
				other.syncVelocity = true;
			}
		} finally {
			spilling = false;
		}
	}

	/** Let go in time: it crumbles, and what it gave goes with it. */
	static void letGo(ServerPlayer player) {
		Held held = HELD.remove(player.getUUID());
		if (held == null) {
			return;
		}
		ServerLevel level = player.level();
		int step = step(level.getGameTime() - held.since);
		crumbles(player);
		for (var effect : java.util.List.of(MobEffects.STRENGTH, MobEffects.RESISTANCE, MobEffects.SPEED, MobEffects.REGENERATION)) {
			player.removeEffect(effect);
		}
		if (player.isAlive()) {
			player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, AFTER * (step + 1), 0, false, true));
			player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, AFTER * (step + 1) / 2, 0, false, true));
		}
		level.sendParticles(MagicFx.wisp(GREEN, 0.8F), player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.3, 0.5, 0.3, 0.05);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 1.0F, 1.3F);
	}

	/** The one of it that was used goes: out of whatever hand, slot or place on the ground it was let go into. */
	private static void crumbles(ServerPlayer player) {
		HudBar.hold(player, "wild_splinter", 0.0F, GREEN, null, false);
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (player.getInventory().getItem(i).is(SPLINTER)) {
				player.getInventory().getItem(i).shrink(1);
				return;
			}
		}
		if (player.containerMenu.getCarried().is(SPLINTER)) {
			player.containerMenu.getCarried().shrink(1);
			return;
		}
		for (ItemEntity item : player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(6.0), item -> item.getItem().is(SPLINTER))) {
			item.discard();
			return;
		}
	}

	/** Held too long. */
	private static void tears(ServerLevel level, ServerPlayer player) {
		HELD.remove(player.getUUID());
		crumbles(player);
		Vec3 at = player.position();
		for (var effect : java.util.List.of(MobEffects.STRENGTH, MobEffects.RESISTANCE, MobEffects.SPEED, MobEffects.REGENERATION)) {
			player.removeEffect(effect);
		}
		for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(THROWN), e -> e == player || !com.jaymospowers.core.GodTier.spared(player, e))) {
			double near = 1.0 - Math.min(1.0, body.position().distanceTo(at) / THROWN);
			if (body == player) {
				// (it doesn't kill whoever held it)
				player.setHealth(Math.max(1.0F, player.getHealth() - player.getMaxHealth() * COSTS));
			} else {
				body.hurtServer(level, level.damageSources().playerAttack(player), (float) (HARMS * near));
			}
			Vec3 way = body == player ? Vec3.ZERO : body.position().subtract(at).multiply(1.0, 0.0, 1.0).normalize();
			body.push(way.x * 1.6 * near, 1.4, way.z * 1.6 * near);
			body.syncVelocity = true;
		}
		player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100, 0, false, false));
		player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, AFTER * 6, 1, false, true));
		GravityMeteorCrater.dig(level, player, at, HOLE, 0, true);
		for (int i = 0; i < 14; i++) {
			double turn = Math.PI * 2.0 * i / 14.0;
			Vec3 to = at.add(Math.cos(turn) * 16.0, 6.0 + level.getRandom().nextDouble() * 9.0, Math.sin(turn) * 16.0);
			MagicFx.boulder(level, at, to, 0.8F + level.getRandom().nextFloat(), DEEP, 50);
		}
		MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 10.0F, GREEN);
		MagicFx.ring(level, at.add(0.0, 0.3, 0.0), (float) THROWN, GREEN);
		Shakes.around(level, at, 80.0, 3.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 5.0F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 3.0F, 0.6F);
	}

	/** One falls out of the black, not far from where his drakes came down, and lies there burning till somebody takes it or it's day. */
	static final ShellThings.Thing THING = new ShellThings.Thing() {
		private @Nullable ItemEntity fallen;

		@Override
		public boolean begins(ServerLevel home, ShellThings.Night night) {
			for (int i = 0; i < 12; i++) {
				double turn = home.getRandom().nextDouble() * Math.PI * 2.0, away = 18.0 + home.getRandom().nextDouble() * 20.0;
				BlockPos ground = ShellNights.ground(home, night.at.add(Math.cos(turn) * away, 0.0, Math.sin(turn) * away));
				if (ground == null || !home.getFluidState(ground).isEmpty() || !home.canSeeSky(ground)) {
					continue;
				}
				Vec3 at = Vec3.atBottomCenterOf(ground);
				this.fallen = new ItemEntity(home, at.x, at.y + 0.3, at.z, new ItemStack(SPLINTER));
				this.fallen.setDeltaMovement(Vec3.ZERO);
				this.fallen.setUnlimitedLifetime();
				this.fallen.setGlowingTag(true);
				home.addFreshEntity(this.fallen);
				MagicFx.beam(home, at.add(0.0, 90.0, 0.0), at, 1.6F, GREEN, 40);
				MagicFx.blast(home, at.add(0.0, 0.5, 0.0), 5.0F, GREEN);
				MagicFx.scorch(home, at.add(0.0, 0.05, 0.0), null, 3.0F, GREEN, DEEP, 600);
				Shakes.around(home, at, 48.0, 1.0F);
				home.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.AMBIENT, 4.0F, 0.6F);
				return true;
			}
			return false;
		}

		@Override
		public boolean tick(ServerLevel home, ShellThings.Night night) {
			ItemEntity item = this.fallen;
			if (item == null || item.isRemoved()) {
				return false;
			}
			if (night.ticks % 20 == 0) {
				home.sendParticles(MagicFx.wisp(GREEN, 1.2F), item.getX(), item.getY() + 0.5, item.getZ(), 8, 0.2, 0.8, 0.2, 0.03);
			}
			if (night.ticks % 100 == 0) {
				MagicFx.beam(home, item.position().add(0.0, 40.0, 0.0), item.position(), 0.4F, GREEN, 30);
				home.playSound(null, item.getX(), item.getY(), item.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 2.5F, 0.5F);
			}
			return true;
		}

		@Override
		public void ends(ServerLevel home, ShellThings.Night night) {
			if (this.fallen != null && !this.fallen.isRemoved()) {
				MagicFx.ring(home, this.fallen.position(), 2.0F, DEEP);
				this.fallen.discard();
			}
			this.fallen = null;
		}
	};

	static final class SplinterItem extends Item {
		SplinterItem(Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (player instanceof ServerPlayer server) {
				squeeze(server, hand);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public boolean isFoil(ItemStack stack) {
			return true;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.wild_splinter.hint").withStyle(ChatFormatting.GRAY));
		}
	}
}
