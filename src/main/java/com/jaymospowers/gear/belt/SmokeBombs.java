package com.jaymospowers.gear.belt;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.smoke.SmokeField;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The smoke bomb (Black Panther track k6, after the Black Panther Mod's ninja smoke bomb, its texture ported): a ball of
 * powder and pitch that anyone can throw from the hand, no Thrower needed (a Thrower can carry it on the belt too). Where it lands it bursts into a
 * cloud of the Smoke power's own smoke ({@link SmokeField#puff}), so it looks, drifts and hides as that does: thick smoke
 * stops a mob taking or keeping a target through it. Whoever is right by the burst is blinded for a moment, and anyone
 * standing in a bomb's thick smoke ({@link SmokeField#THICK} at the eyes) vanishes while they stay in it. The Mad Tinkerer
 * sells them (Jaymo's Kingdoms' MimicBench), and the crimson gang carry them (Kingdoms' MohkneeGang).
 * <p>
 * A Thief with Kingdoms' Smoke Screen node ({@code SmokeScreen}, Mythos track c2) throws a bomb that hides only their own
 * side; the foes in its smoke stay seen and glow for the Thief's party (Kingdoms decides who is which, and keeps the
 * guards from glimpsing the hidden).
 */
public final class SmokeBombs {
	/** How much smoke a bomb makes (the Smoke power's own bomb makes 130). */
	public static final float AMOUNT = 110.0F;
	/** Blinded within this many blocks of the burst, for this many ticks. */
	public static final double BLIND_RADIUS = 2.5;
	public static final int BLIND_TICKS = 60;
	/** A bomb's smoke hides whoever stands in it this far from the burst, for this long after (ticks). */
	public static final double HIDE_RADIUS = 5.0;
	public static final int HIDE_TICKS = 20 * 25;
	/** How often the hidden are looked over (ticks), and how long each look's vanishing lasts (ticks). */
	static final int HIDE_EVERY = 5, VANISH_TICKS = 12;
	/** The burst's colour (a sooty grey). */
	static final int GREY = 0x6E6A66;

	public static Item BOMB;

	/** A bomb's cloud: where, in which level, until when, and who threw it (a player, or null). */
	private record Cloud(ServerLevel level, Vec3 at, long until, java.util.@Nullable UUID thrower) {
	}

	private static final List<Cloud> CLOUDS = new ArrayList<>();

	private SmokeBombs() {
	}

	/** The item that throws from the hand, for anyone. */
	public static final class BombItem extends Item {
		BombItem(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			if (level instanceof ServerLevel server && player instanceof ServerPlayer thrower) {
				Throwables.lob(server, thrower, stack.consumeAndReturn(1, player));
			}
			player.getCooldowns().addCooldown(stack, Throwables.THROW_COOLDOWN);
			return InteractionResult.SUCCESS;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder,
			TooltipFlag flag) {
			builder.accept(Component.translatable("tooltip.jaymospowers.smoke_bomb").withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("tooltip.jaymospowers.throwable.belt").withStyle(ChatFormatting.DARK_GRAY));
		}
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("smoke_bomb"));
		BOMB = Registry.register(BuiltInRegistries.ITEM, key, new BombItem(new Item.Properties().setId(key).stacksTo(16)));
		ServerTickEvents.END_SERVER_TICK.register(SmokeBombs::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CLOUDS.clear());
	}

	/** A bomb landed at {@code at}: the cloud, the blinding, and its smoke hides whoever stands in it a while. */
	static void burst(ServerLevel level, Vec3 at, @Nullable Entity owner) {
		SmokeField.puff(level, at, AMOUNT, owner);
		MagicFx.blast(level, at, 1.4F, GREY);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.9F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 0.7F);
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(BLIND_RADIUS),
			e -> e.isAlive() && !e.isSpectator() && e != owner && e.position().distanceTo(at) <= BLIND_RADIUS + 0.5)) {
			living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLIND_TICKS, 0), owner);
			if (living instanceof Mob mob && mob.getTarget() == owner) {
				mob.setTarget(null);
			}
		}
		CLOUDS.add(new Cloud(level, at, level.getGameTime() + HIDE_TICKS, owner instanceof ServerPlayer player ? player.getUUID() : null));
	}

	/** Whoever stands in a bomb's thick smoke vanishes, a look at a time; mobs hunting them lose them. */
	private static void tick(MinecraftServer server) {
		if (CLOUDS.isEmpty() || server.getTickCount() % HIDE_EVERY != 0) {
			return;
		}
		CLOUDS.removeIf(cloud -> cloud.level.getGameTime() >= cloud.until);
		for (Cloud cloud : CLOUDS) {
			// a Thief's Smoke Screen (Kingdoms): only their side is hidden
			ServerPlayer thief = cloud.thrower == null ? null : server.getPlayerList().getPlayer(cloud.thrower);
			boolean screen = thief != null && Boolean.TRUE.equals(KingdomsCompat.call("player.skills.SmokeScreen", "screens", new Class<?>[] {ServerPlayer.class},
				false, thief));
			for (LivingEntity living : cloud.level.getEntitiesOfClass(LivingEntity.class, new AABB(cloud.at, cloud.at).inflate(HIDE_RADIUS),
				e -> e.isAlive() && !e.isSpectator())) {
				if (SmokeField.density(cloud.level, BlockPos.containing(living.getEyePosition())) < SmokeField.THICK) {
					continue;
				}
				if (screen) {
					if (Boolean.TRUE.equals(KingdomsCompat.call("player.skills.SmokeScreen", "foe", new Class<?>[] {ServerPlayer.class, LivingEntity.class}, false,
						thief, living))) {
						continue;
					}
					KingdomsCompat.call("player.skills.SmokeScreen", "hid", new Class<?>[] {ServerPlayer.class, LivingEntity.class}, null, thief, living);
				}
				living.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, VANISH_TICKS, 0, false, false, true));
				for (Mob hunter : cloud.level.getEntitiesOfClass(Mob.class, living.getBoundingBox().inflate(24.0), m -> m.getTarget() == living)) {
					hunter.setTarget(null);
				}
			}
		}
	}
}
