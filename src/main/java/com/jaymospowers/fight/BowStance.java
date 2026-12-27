package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The bow's aimed stance (Andy's bow set, s1), on the grip switch: taken up with a hop, a puff of smoke and a shot, left with a
 * backflip and a shot. In it, in combat mode, the attack button looses arrows, a string of four with its own body to
 * each: the aimed shot, the cartwheel, the aimed shot again and the turning shot. Each is the bow's own full draw, an arrow
 * spent with it, and holds as any blow does ({@link Hold}): the arrow then flies up to {@link #HELD} times as fast, and hits
 * that much harder. Drawing the bow by hand works as ever. Its poses are Kingdoms', so it needs that mod; off with
 * {@code bow_stance} in {@code fight.properties}.
 *
 * <p>Costs nothing but for a player mid-shot: a few comparisons a tick, and two or three small packets a shot.
 */
public final class BowStance {
	/** A shot: its clip, the tick of it the arrow leaves at, its length, and the ticks after the arrow till the next. */
	private record Shot(String clip, float hit, float length, float recover) {
	}

	private static final Shot AIMED_SHOT = new Shot("aimed_shot", 15.83F, 28.33F, 5.0F), CARTWHEEL = new Shot("cartwheel_shot", 21.67F, 40.0F, 5.0F),
		TURN = new Shot("turn_shot", 34.17F, 52.5F, 5.0F), TAKE_AIM = new Shot("take_aim", 27.5F, 47.5F, 13.33F), FLIP_OUT = new Shot("flip_out", 25.0F, 35.0F, 6.67F);
	/** By place: ahead, to the left, to the right, back, and the last. */
	private static final Shot[] STRING = {AIMED_SHOT, CARTWHEEL, AIMED_SHOT, AIMED_SHOT, TURN};
	/** When the smoke puffs as the stance is taken up and left (ticks of the clip), and the hop up of each (blocks a tick). */
	private static final float AIM_SMOKE = 5.0F, FLIP_SMOKE = 4.17F;
	private static final double HOP = 0.25, FLIP = 0.3;
	/** The share of its clip's time a shot takes at Finesse 100 (all of it at none). */
	private static final float QUICKEST = 0.65F;
	/** A held shot waits, full drawn, this many ticks of its clip before the arrow goes; how much faster that flies at most. */
	private static final float WAITS = 3.0F;
	static final float HELD = 1.5F;

	/** On a player in the stance. Saved, and told to everyone who draws them. */
	public static final AttachmentType<Boolean> AIMED = AttachmentRegistry.create(JaymosPowers.id("bow_aimed"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** The shot a player is in, for whoever draws it: its clip, when it began (game time), its pace (clip ticks a tick), and whether it waits. */
	public record Playing(String clip, long start, float pace, boolean held) {
		static final StreamCodec<ByteBuf, Playing> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Playing::clip, ByteBufCodecs.VAR_LONG, Playing::start,
			ByteBufCodecs.FLOAT, Playing::pace, ByteBufCodecs.BOOL, Playing::held, Playing::new);
	}

	public static final AttachmentType<Playing> PLAYING = AttachmentRegistry.create(JaymosPowers.id("bow_shot"),
		builder -> builder.syncWith(Playing.CODEC, AttachmentSyncPredicate.all()));

	private static final class Run {
		final ItemStack bow;
		Shot shot;
		/** The shot's place in the string (0: the stance's own), the click kept for the next (its direction), and its pace. */
		int beat, queued = Integer.MIN_VALUE;
		float pace;
		int start, heldFrom;
		long began;
		boolean smoked, loosed, down, waited, held;
		float charge;

		Run(ItemStack bow) {
			this.bow = bow;
		}
	}

	private static final Map<ServerPlayer, Run> RUNS = new IdentityHashMap<>();
	private static final boolean KINGDOMS = FabricLoader.getInstance().isModLoaded("jaymoskingdoms");
	/** (Tests) whether Kingdoms counts as there. */
	static @Nullable Boolean test;

	private BowStance() {
	}

	/** (Its attachments are known from the start, whoever joins first.) */
	static void init() {
	}

	/** Whether {@code stack} is a bow with the stance to it (not a crossbow). Both sides. */
	public static boolean bow(ItemStack stack) {
		return FightModules.BOW_STANCE && (test != null ? test : KINGDOMS) && stack.getItem() instanceof BowItem;
	}

	/** Whether {@code body} is in the stance, its bow in hand. Both sides. */
	public static boolean aimed(LivingEntity body) {
		return Boolean.TRUE.equals(body.getAttached(AIMED)) && bow(body.getMainHandItem());
	}

	/** Whether {@code player}'s attack button looses arrows now. Both sides. */
	public static boolean shoots(Player player) {
		return aimed(player) && FightModules.SWINGS && FightMode.on(player) && player.isAlive() && !player.isSpectator() && !player.isUsingItem()
			&& !player.isSleeping() && !Stagger.reeling(player);
	}

	private static boolean armed(Player player) {
		return player.getAbilities().instabuild || !player.getProjectile(player.getMainHandItem()).isEmpty();
	}

	/** The grip switch: true if a bow is in hand, and so the stance was changed (or is changing). */
	static boolean toggle(ServerPlayer player) {
		if (!bow(player.getMainHandItem())) {
			return false;
		}
		if (RUNS.containsKey(player)) {
			return true;
		}
		boolean now = !aimed(player);
		if (now) {
			player.setAttached(AIMED, true);
		} else {
			player.removeAttached(AIMED);
		}
		player.sendOverlayMessage(Component.translatable(now ? "message.jaymospowers.bow.aimed" : "message.jaymospowers.bow.loose"));
		if (FightMode.on(player) && !player.isUsingItem() && !Stagger.reeling(player) && !Guard.guards(player)) {
			Run run = new Run(player.getMainHandItem());
			RUNS.put(player, run);
			begin(player, run, now ? TAKE_AIM : FLIP_OUT, 0);
			player.push(0.0, now ? HOP : FLIP, 0.0);
			player.needsSync = true;
			player.syncVelocity = true;
		}
		return true;
	}

	/** A click in combat mode: true if it was the stance's. */
	static boolean press(ServerPlayer player, int direction) {
		if (!shoots(player)) {
			return false;
		}
		if (!armed(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.bow.empty"));
			return true;
		}
		Run run = RUNS.get(player);
		if (run == null) {
			run = new Run(player.getMainHandItem());
			RUNS.put(player, run);
			begin(player, run, STRING[Strings.place(1, direction)], 1);
		} else if (time(player, run) >= run.shot.hit + run.shot.recover) {
			next(player, run, direction);
		} else {
			run.queued = direction;
		}
		run.down = true;
		return true;
	}

	static void release(ServerPlayer player) {
		Run run = RUNS.isEmpty() ? null : RUNS.get(player);
		if (run != null) {
			run.down = false;
			run.waited = true;
		}
	}

	private static void next(ServerPlayer player, Run run, int direction) {
		int beat = run.beat % Strings.FINISH + 1;
		begin(player, run, STRING[Strings.place(beat, direction)], beat);
	}

	private static void begin(ServerPlayer player, Run run, Shot shot, int beat) {
		run.shot = shot;
		run.beat = beat;
		run.queued = Integer.MIN_VALUE;
		run.start = player.tickCount;
		run.began = player.level().getGameTime();
		run.pace = 1.0F / Mth.lerp(Mth.clamp(KingdomsCompat.finesse(player) / 100.0F, 0.0F, 1.0F), 1.0F, QUICKEST);
		run.smoked = beat > 0;
		run.loosed = run.waited = run.held = false;
		run.charge = 0.0F;
		show(player, run);
	}

	private static void show(ServerPlayer player, Run run) {
		player.setAttached(PLAYING, new Playing(run.shot.clip, run.began, run.pace, run.held));
	}

	private static float time(ServerPlayer player, Run run) {
		return ((run.held ? run.heldFrom : player.tickCount) - run.start) * run.pace;
	}

	/** Whether {@code body} is in the middle of a shot. */
	static boolean shooting(LivingEntity body) {
		return RUNS.containsKey(body);
	}

	static void tickAll() {
		if (RUNS.isEmpty()) {
			return;
		}
		for (Map.Entry<ServerPlayer, Run> entry : new java.util.ArrayList<>(RUNS.entrySet())) {
			if (!tick(entry.getKey(), entry.getValue())) {
				RUNS.remove(entry.getKey());
				entry.getKey().removeAttached(PLAYING);
			}
		}
	}

	private static boolean tick(ServerPlayer player, Run run) {
		if (player.isRemoved() || !player.isAlive() || player.getMainHandItem() != run.bow || !FightMode.on(player) || player.isUsingItem()
			|| Stagger.reeling(player) || Dodge.moving(player)) {
			return false;
		}
		if (run.held) {
			int held = player.tickCount - run.heldFrom;
			if (!run.waited) {
				if (held == Hold.FULL) {
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 0.6F, 0.8F);
				}
				return true;
			}
			run.held = false;
			run.charge = Hold.share(held);
			run.start += held;
			show(player, run);
		}
		float time = time(player, run);
		if (!run.smoked && time >= (run.shot == TAKE_AIM ? AIM_SMOKE : FLIP_SMOKE)) {
			run.smoked = true;
			smoke(player);
		}
		if (!run.loosed && run.down && !run.waited && run.beat > 0 && FightModules.CHARGE && time >= run.shot.hit - WAITS) {
			run.held = true;
			run.heldFrom = player.tickCount;
			show(player, run);
			return true;
		}
		if (!run.loosed && time >= run.shot.hit) {
			run.loosed = true;
			loose(player, 1.0F + run.charge * (HELD - 1.0F));
		}
		if (run.queued != Integer.MIN_VALUE && time >= run.shot.hit + run.shot.recover) {
			if (!armed(player) || !aimed(player)) {
				return false;
			}
			next(player, run, run.queued);
		}
		return time < run.shot.length;
	}

	/** The bow's own shot at full draw, its arrow spent as any shot's, flying {@code speed} times as fast. Nothing without one. */
	private static void loose(ServerPlayer player, float speed) {
		ItemStack bow = player.getMainHandItem();
		ServerLevel level = player.level();
		if (!(bow.getItem() instanceof BowItem item)) {
			return;
		}
		item.releaseUsing(bow, level, player, 0);
		if (speed > 1.0F) {
			for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, player.getBoundingBox().inflate(3.0), a -> a.tickCount == 0 && a.getOwner() == player)) {
				arrow.setDeltaMovement(arrow.getDeltaMovement().scale(speed));
				arrow.needsSync = true;
			}
		}
	}

	/** The puff as the stance changes: a ring of smoke along the ground. */
	private static void smoke(ServerPlayer player) {
		ServerLevel level = player.level();
		for (int i = 0; i < 24; i++) {
			double a = i * Math.PI * 2.0 / 24.0;
			level.sendParticles(ParticleTypes.SMOKE, player.getX() + Math.cos(a) * 0.6, player.getY() + 0.1, player.getZ() + Math.sin(a) * 0.6, 0,
				Math.cos(a), 0.02, Math.sin(a), 0.12);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.5F, 1.6F);
	}

	static void clear() {
		RUNS.clear();
	}
}
