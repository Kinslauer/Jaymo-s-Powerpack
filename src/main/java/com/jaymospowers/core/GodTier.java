package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Karma;
import com.jaymospowers.power.arsenal.ArsenalDamocles;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.power.zfighter.ZFighterKi;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the god-tier ultimates share (Andy's picks, 2026-12-27, after God Wand's abilities): the key, the wait, the aim, who is hurt
 * and who is spared. Each is the right blood's with the right power, ascended and at the last rank, comes to them once first
 * ({@link LastAnswer}), is brought out by Sneak + C held and let go, and is ready again after a Minecraft day. What each does is its
 * own class's.
 */
public final class GodTier {
	/** Once a Minecraft day; C held this long first, a press shorter than {@link #TAP} being whatever Sneak + C was before. */
	public static final int COOLDOWN = 24_000;
	public static final int CHARGE = 40, TAP = 6;
	/** Held this much longer than a full charge, it fades. */
	private static final int WAIT = 20 * 20;
	/** How far below the point aimed at it looks for ground. */
	private static final int GROUND_SEARCH = 64;
	/** As hard as this (obsidian), and none of them digs it. */
	private static final float HARDEST = 50.0F;
	/** The most health one of them may take from another player. */
	public static final float PLAYER_MOST = 14.0F;

	/** One goes off, over {@code at}; {@code first}: the first time they ever have, when it has its film. */
	@FunctionalInterface
	public interface Cast {
		void go(ServerPlayer player, Vec3 at, boolean first);
	}

	/**
	 * One of them: its id, its name's key, who has earned it (both sides), whether it is running for them, its colour, how far off it is
	 * aimed (0: it is brought out where they stand), the ring that marks it (blocks out), and what it does.
	 */
	public record Move(String id, String name, Predicate<Player> earned, Predicate<Player> running, int color, double range, double ring, Cast cast) {
	}

	/** When each is ready again (game time), by id. Kept through death. */
	public static final AttachmentType<Map<String, Long>> READY = AttachmentRegistry.create(JaymosPowers.id("god_tier_ready"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	private record Charge(Move move, long since) {
	}

	private static final Map<UUID, Charge> CHARGING = new HashMap<>();
	private static final List<Move> MOVES = new ArrayList<>();

	private GodTier() {
	}

	public static void init() {
		LastAnswer.init();
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof ServerPlayer player && untouched(player)) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> CHARGING.clear());
	}

	/** Makes {@code move} known, so nothing hurts its caster while it runs. Once, as the game starts. */
	public static Move register(Move move) {
		MOVES.add(move);
		return move;
	}

	/** Nothing hurts them while one of theirs runs, nor while they answer one for the first time, nearly dead. */
	private static boolean untouched(ServerPlayer player) {
		Charge charge = CHARGING.get(player.getUUID());
		if (charge != null && player.level().getGameTime() - charge.since() < CHARGE + 20 && !LastAnswer.answered(player, charge.move().id())) {
			return true;
		}
		for (Move move : MOVES) {
			if (move.running().test(player)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code player} has what {@code move} asks: earned, or in creative. */
	public static boolean earned(Player player, Move move) {
		return player.isCreative() || move.earned().test(player);
	}

	// ---------------------------------------------------------------- the key

	/**
	 * C pressed or let go. True when it was {@code move}'s. {@code tap}: what Sneak + C did before for this power, still done by a short
	 * press (or null: a short press just slips away).
	 */
	public static boolean key(ServerPlayer player, boolean down, Move move, @Nullable Runnable tap) {
		long now = player.level().getGameTime();
		if (down) {
			if (!player.isShiftKeyDown() || !player.isAlive() || !earned(player, move) || !LastAnswer.open(player, move.id())) {
				return false;
			}
			long left = player.getAttachedOrElse(READY, Map.of()).getOrDefault(move.id(), 0L) - now;
			if (left > 0 && !player.isCreative()) {
				if (tap != null) {
					tapped(player, tap);
					return true;
				}
				waits(player, move, left);
				return true;
			}
			CHARGING.put(player.getUUID(), new Charge(move, now));
			return true;
		}
		Charge charge = CHARGING.get(player.getUUID());
		if (charge == null || charge.move() != move) {
			return false;
		}
		CHARGING.remove(player.getUUID());
		bar(player, 0.0F, null);
		long held = now - charge.since();
		if (held >= CHARGE) {
			loose(player, move);
		} else if (held < TAP && tap != null) {
			tapped(player, tap);
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.ultimate_hold.slipped").withStyle(ChatFormatting.GRAY));
		}
		return true;
	}

	/** Whether {@code player} is charging {@code move} just now. */
	public static boolean charging(ServerPlayer player, Move move) {
		Charge charge = CHARGING.get(player.getUUID());
		return charge != null && charge.move() == move;
	}

	/** Whether the next press or letting go of C is {@code move}'s: for a power whose plain C is held another way ({@code UltimateHold}). */
	public static boolean takes(ServerPlayer player, Move move) {
		Charge charge = CHARGING.get(player.getUUID());
		return charge != null && charge.move() == move || move.running().test(player)
			|| player.isShiftKeyDown() && !UltimateHold.charging(player) && earned(player, move) && LastAnswer.open(player, move.id());
	}

	/** What a tap was before, done as the sneaking it was pressed with, even if they stood up a moment before letting go. */
	private static void tapped(ServerPlayer player, Runnable tap) {
		boolean sneaking = player.isShiftKeyDown();
		player.setShiftKeyDown(true);
		try {
			tap.run();
		} finally {
			player.setShiftKeyDown(sneaking);
		}
	}

	// ---------------------------------------------------------------- as a spell

	private static @Nullable Move byId(String id) {
		for (Move move : MOVES) {
			if (move.id().equals(id)) {
				return move;
			}
		}
		return null;
	}

	/**
	 * One of them held as a spell of Kingdoms' (which calls these by name, {@code PowersCompat}): whether {@code player} may cast {@code id}
	 * now, telling them if not. Whose spell it is, and its mana, are Kingdoms' to say; the first offer and the wait of a day are the same.
	 */
	public static boolean spellReady(ServerPlayer player, String id) {
		Move move = byId(id);
		if (move == null || !player.isAlive() || move.running().test(player)) {
			return false;
		}
		if (!LastAnswer.open(player, id)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.god_tier.unanswered", Component.translatable(move.name())).withStyle(ChatFormatting.GRAY));
			return false;
		}
		long left = player.getAttachedOrElse(READY, Map.of()).getOrDefault(id, 0L) - player.level().getGameTime();
		if (left > 0 && !player.isCreative()) {
			waits(player, move, left);
			return false;
		}
		return true;
	}

	/** Casts it where they look. False with no ground there, or not {@link #spellReady}. */
	public static boolean spell(ServerPlayer player, String id) {
		Move move = byId(id);
		return move != null && spellReady(player, id) && loose(player, move);
	}

	/** Every tick for one who knows it as a spell: the offer, before it has ever answered them. */
	public static void spellTick(ServerPlayer player, String id) {
		Move move = byId(id);
		if (move != null && !move.running().test(player)) {
			LastAnswer.watch(player, id, Component.translatable(move.name()), true);
		}
	}

	private static void waits(ServerPlayer player, Move move, long left) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.god_tier.wait", Component.translatable(move.name()),
			String.format("%d:%02d", left / 1200, left / 20 % 60)).withStyle(ChatFormatting.GRAY));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.3F, 1.6F);
	}

	private static boolean loose(ServerPlayer player, Move move) {
		Vec3 at = aim(player, move);
		if (at == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.ultimate_nowhere").withStyle(ChatFormatting.GRAY));
			return false;
		}
		Map<String, Long> ready = new HashMap<>(player.getAttachedOrElse(READY, Map.of()));
		ready.put(move.id(), player.level().getGameTime() + COOLDOWN);
		player.setAttached(READY, Map.copyOf(ready));
		move.cast().go(player, at, LastAnswer.first(player, move.id()));
		return true;
	}

	/** Every tick for a holder of its power: the charge while C is held, and the offer before it has ever answered them. */
	public static void tick(ServerPlayer player, Move move) {
		Charge charge = CHARGING.get(player.getUUID());
		if (charge != null) {
			if (charge.move() == move) {
				charging(player, move, player.level().getGameTime() - charge.since());
			}
		} else if (!move.running().test(player) && earned(player, move)) {
			LastAnswer.watch(player, move.id(), Component.translatable(move.name()));
		}
	}

	/** Downed, dead, or the power went away: what was being charged is dropped. */
	public static void forget(ServerPlayer player) {
		if (CHARGING.remove(player.getUUID()) != null) {
			bar(player, 0.0F, null);
		}
	}

	private static void bar(ServerPlayer player, float fill, @Nullable Component caption) {
		HudBar.hold(player, "god_tier", fill, HudBar.GOLD, caption, false);
	}

	/** C held: the bar fills, a ball of light swells at the chest, and a ring only they see shows where it will come. */
	private static void charging(ServerPlayer player, Move move, long held) {
		ServerLevel level = player.level();
		if (!player.isAlive() || player.isSpectator() || held >= CHARGE + WAIT) {
			forget(player);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.ultimate_hold.faded").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (held == CHARGE) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.0F, 1.4F);
		}
		if (held < TAP || held % 4 != 0) {
			return;
		}
		float charge = Math.min(1.0F, held / (float)CHARGE);
		bar(player, charge, Component.translatable(charge >= 1.0F ? "hud.jaymospowers.ultimate_hold.full" : "hud.jaymospowers.ultimate_hold"));
		MagicFx.orb(level, player.position().add(0.0, player.getBbHeight() * 0.65, 0.0), 0.3F + 0.7F * charge, move.color(), 6);
		Vec3 at = aim(player, move);
		if (at == null) {
			return;
		}
		int points = 36;
		var marker = MagicFx.wisp(move.color(), 1.6F);
		for (int i = 0; i < points; i++) {
			double a = i * Math.PI * 2.0 / points + held * 0.01;
			level.sendParticles(player, marker, true, false, at.x + Math.cos(a) * move.ring(), at.y + 0.3, at.z + Math.sin(a) * move.ring(), 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	/** Where it is aimed: on the first solid ground at or under the point they look at, or null with none there. Their own feet for a range of 0. */
	private static @Nullable Vec3 aim(ServerPlayer player, Move move) {
		if (move.range() <= 0.0) {
			return player.position();
		}
		return ground(player, move.range());
	}

	/** The first solid ground at or under the point {@code player} looks at, up to {@code range} blocks off, or null with none there. */
	public static @Nullable Vec3 ground(ServerPlayer player, double range) {
		ServerLevel level = player.level();
		// a hair back towards them, so a wall's face counts as the ground in front of it
		Vec3 to = GravityPower.aimPoint(player, range).subtract(player.getViewVector(1.0F).scale(0.05));
		BlockPos from = BlockPos.containing(to);
		for (int dy = 0; dy <= GROUND_SEARCH && from.getY() - dy > level.getMinY(); dy++) {
			BlockPos pos = from.below(dy);
			if (level.getBlockState(pos).isSolid()) {
				return new Vec3(to.x, pos.getY() + 1.0, to.z);
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- who is hurt

	/** Friends and the harmless: none of them touches these. */
	public static boolean spared(ServerPlayer player, LivingEntity e) {
		if (e == player || !e.isAlive() || e.isSpectator() || e.isInvulnerable() || e instanceof ArmorStand || player.isAlliedTo(e)
			|| player.getRootVehicle() == e.getRootVehicle() || com.jaymospowers.power.darktide.DarktidePower.risen(player, e)) {
			return true;
		}
		if (e instanceof Player other) {
			return other.isCreative() || !player.canHarmPlayer(other) || Downed.isDowned(other);
		}
		if (e instanceof OwnableEntity pet && pet.getOwner() instanceof LivingEntity owner) {
			return owner == player || owner instanceof Player other && !player.canHarmPlayer(other) || player.isAlliedTo(owner);
		}
		// villagers and Kingdoms' folk, unless they are outlaws or have turned on a player
		return (e instanceof AbstractVillager || e.entityTags().contains(Downed.DOWNABLE_TAG)) && Karma.guilt(e) <= 0.0F
			&& !(e instanceof Mob mob && mob.getTarget() instanceof Player);
	}

	/**
	 * One blow on {@code foe}. Another player never loses more than {@code playerMost} in all to one of these: {@code taken} counts the
	 * health that really went, by who lost it. Anything else, a boss too, takes it all.
	 */
	public static void harm(ServerPlayer player, ServerLevel level, LivingEntity foe, float damage, float playerMost, Map<UUID, Float> taken,
		Vaporize.@Nullable Zone zone) {
		float already = taken.getOrDefault(foe.getUUID(), 0.0F);
		float amount = foe instanceof Player ? Math.min(damage, playerMost - already) : damage;
		if (amount <= 0.0F) {
			return;
		}
		float was = foe.getHealth() + foe.getAbsorptionAmount();
		foe.damageCooldownTime = 0;
		// (a fighter's as ki: his bare blows are held to a punch's strength, and this is no punch)
		DamageSource source = Powers.has(player, ZFighterPower.INSTANCE) ? ZFighterKi.source(player) : level.damageSources().playerAttack(player);
		if (zone == null) {
			foe.hurtServer(level, source, amount);
		} else {
			Vaporize.strike(player, zone, () -> foe.hurtServer(level, source, amount));
		}
		taken.put(foe.getUUID(), already + Math.max(0.0F, was - foe.getHealth() - foe.getAbsorptionAmount()));
	}

	/**
	 * Whether one of them may take this block, for good: not an ore, nothing that holds something, no liquid, nothing as hard as obsidian,
	 * never by a settlement. {@code settled}: the caller's own memory of which chunks are. Mob griefing is the caller's to ask.
	 */
	public static boolean mayTear(ServerPlayer player, ServerLevel level, Map<Long, Boolean> settled, BlockPos pos) {
		if (!Loaded.made(level, pos)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		float hardness = state.isAir() ? -1.0F : state.getDestroySpeed(level, pos);
		if (hardness < 0.0F || hardness >= HARDEST || !state.getFluidState().isEmpty() || state.hasBlockEntity() || state.is(BlockTags.ORES)) {
			return false;
		}
		long area = BlockPos.asLong(pos.getX() >> 4, 0, pos.getZ() >> 4);
		return !settled.computeIfAbsent(area, a -> ZFighterKingdoms.protectedLand(level, new BlockPos(pos.getX() & ~15 | 8, pos.getY(), pos.getZ() & ~15 | 8), 16.0))
			&& ArsenalDamocles.mayBreak(player, level, pos, state);
	}
}
