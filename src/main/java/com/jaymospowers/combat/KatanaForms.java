package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.BetterCombatWeapons;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.LockOn;
import com.jaymospowers.core.LockOnRegions;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.wounds.Disarms;
import com.jaymospowers.freerun.CoreMotion;
import com.jaymospowers.freerun.Freerun;
import com.jaymospowers.power.chrono.ChronoPower;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.darktide.DarktideWeapons;
import com.jaymospowers.power.gravity.GravityPower;
import com.jaymospowers.stamina.Feathers;
import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The katana's two stances (Kinslauer's picks, 2026-12-12). The grip picks the stance (the ] wheel's Grip slot), and it is
 * on whenever a katana is in hand and the Weapon Forms are known ({@link #armed}).
 * <ul>
 * <li><b>Iai</b>, one hand: the blade lives in its scabbard at the left hip ({@link #SHEATHED}; the client draws it) and
 * every blow is drawn from it. The string: 1 a draw cut across, 2 a rising draw, 3 straight up and down (the launcher), 4
 * both hands for the finishing cut. The blade then stays drawn (Andy, 2026-12-17: "the katana stays drawn", "switching grips
 * resheathes the katana") until the grip switch (Y, or the ] wheel's Grip slot: {@link #sheathe}) or a tap of the kata key
 * sends it home: the flick, the slide, the click ({@link #NOTO_TICKS}). The first blow out
 * of the scabbard comes quicker ({@link #SHEATH_SPEED}) and lands {@link #SHEATH_DAMAGE} harder, but for
 * {@link #NO_BLOCK_TICKS} after the click the guard can't go up. The guard is the half-drawn blade, and a perfect parry
 * answers at once with a draw cut ({@link #COUNTER_SHARE}). The old draw stance's air cuts, dash cut and held draw stay. The
 * fourth blow and the held draw leave a late cut ahead, for a Darktide, Gravity or Chrono user only (Kinslauer's note): it
 * lands at the click, on every foe up to {@link #LATE_REACH} blocks in front.</li>
 * <li><b>Kendo</b>, two hands: chudan, jodan, gedan, hasso or waki, stepped through with the kata key ({@link #GUARD}).
 * Locked on, the blow goes where you aim: men at the head, kote at the arms, do at the body; unaimed, the string runs kote,
 * men, do, and the fourth is tsuki. Kote is a blow to the hand and can knock the weapon loose ({@link Disarms#handBlow}).
 * Every blow slides you in with a stamp ({@link #STAMP}); tsuki carries you on past the foe ({@link #PASS}). After a perfect
 * parry the next blow is kaeshi-do when moving sideways, suriage-men otherwise.</li>
 * </ul>
 * Each swing (a miss too) starts its clip, so the clip leads the hit; the hit then adds that cut's launch, spike, push or
 * extra damage. Targeting and item wear stay with combat. In the string ({@link #CLASH_SET}) the same cuts are its
 * blows. A charged draw (held, then let go, for {@link #DRAW_COST} Feathers) makes the next Iai swing a draw slash:
 * {@link #DRAW_REACH} more reach and {@link #DRAW_DAMAGE} times the hit again on top.
 */
public final class KatanaForms {
	// ===== the knobs ================================================================================================
	private static final int CHARGE_TICKS = 12, MAX_HOLD = 60, DRAW_WINDOW = 35, COMBO_WINDOW = 40;
	private static final int DRAW_COST = 4;
	/** The next swing after a charged draw reaches this far further (blocks) and hits for this share of the damage again. */
	private static final double DRAW_REACH = 1.5;
	private static final float DRAW_DAMAGE = 0.75F;
	/** Iai: how long the flick and the slide home take (ticks). */
	static final int NOTO_TICKS = 14;
	/** Iai: after the click, the guard can't go up for this long (ticks; about a third of a second). */
	public static final int NO_BLOCK_TICKS = 7;
	/** Iai: the first blow out of the scabbard swings this much faster (attack speed, times) and lands this share harder. */
	static final double SHEATH_SPEED = 0.25;
	static final float SHEATH_DAMAGE = 0.2F;
	/** Iai: a perfect parry's draw cut, as a share of the attack damage. */
	static final float COUNTER_SHARE = 1.0F;
	/** Iai, a power user's late cut: how far ahead, how wide either side (blocks), and its share of the attack damage. */
	static final double LATE_REACH = 5.0, LATE_WIDTH = 1.5;
	static final float LATE_SHARE = 1.0F;
	/** Kendo: each blow's slide in (blocks a tick), and tsuki's carry on past the foe. */
	static final double STAMP = 0.32, PASS = 0.85;
	/** Kendo's five guards, in the kata key's order; chudan first. */
	public static final String[] KAMAE = {"chudan", "jodan", "gedan", "hasso", "waki"};
	// ================================================================================================================

	private static final net.minecraft.resources.Identifier DRAW_REACH_ID = JaymosPowers.id("katana_draw_reach");
	private static final net.minecraft.resources.Identifier QUICK_ID = JaymosPowers.id("katana_from_sheath");
	private static final int KIND_GROUND = 0, KIND_AIR = 1, KIND_DASH = 2, KIND_DRAW = 3, KIND_KENDO = 4, KIND_KNEEL = 5;
	/**
	 * Kinslauer (2026-12-12, second katana page): three kneeling forms, picked by where the foe is. In front, the draw across
	 * and a rise to cut down ({@link #RISE_AFTER} ticks later, {@link #RISE_REACH} blocks ahead); a foe behind within
	 * {@link #BEHIND_REACH}, the turn on the knee and the cut behind; a blow blocked from the knee slides off and is cut back.
	 * A foe not fighting you yet takes the first cut as a hidden draw ({@link #UNSEEN_SHARE} more); one that is, a draw from
	 * the scabbard. Seiza (meditating with a katana) swings into the front form, in either stance.
	 */
	static final int RISE_AFTER = 9, BEHIND_AFTER = 5;
	static final double RISE_REACH = 3.0, BEHIND_REACH = 4.0, BEHIND_COS = -0.34;
	static final float RISE_SHARE = 0.8F, BEHIND_SHARE = 1.0F, UNSEEN_SHARE = 1.0F;
	/** Set while extra damage is dealt, so it doesn't count as another hit. */
	private static boolean bonusing;
	private static final double LAUNCH = 0.6, DASH = 0.56, SPIKE = -0.8;
	private static final String[] GROUND = {"slash_1", "slash_2", "slash_3_launcher", "slash_4_finisher"};
	private static final int[] GROUND_TICKS = {7, 8, 9, 10};
	private static final String[] AIR = {"air_slash_1", "air_slash_2", "air_spike"};
	private static final int[] AIR_TICKS = {8, 8, 10};
	/** Kendo's unaimed string, before the fourth blow's tsuki. */
	private static final String[] UNAIMED = {"kendo_kote", "kendo_men", "kendo_do"};
	private static final String KOTE = "kendo_kote", TSUKI = "kendo_tsuki";

	private static final AttachmentType<Stance> STANCE = AttachmentRegistry.create(JaymosPowers.id("katana_stance"));
	/** Kendo's guard (an index into {@link #KAMAE}; none is chudan). Saved, and told to everyone (the stance clips read it). */
	public static final AttachmentType<Integer> GUARD = AttachmentRegistry.create(JaymosPowers.id("katana_kamae"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** Iai: the game time the blade last went home, while it is in its scabbard. Told to everyone (the scabbard is drawn from it). */
	public static final AttachmentType<Long> SHEATHED = AttachmentRegistry.create(JaymosPowers.id("katana_sheathed"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	private static final class Stance {
		final ItemStack blade;
		final boolean kendo;
		long pressed = -1, drawUntil, nextCut, lastCut, cutAt = -1;
		int ground, air, kstep;
		/** The cut the last swing started (a kind and its step), and whether a hit has used it yet. */
		int kind, step;
		boolean spent = true;
		/** Iai: when the cut's clip ends, and when the slide home clicks (-1 when not under way). */
		long cutEnd, notoAt = -1;
		/** Iai: this cut goes home at once (the fourth, the held draw), with a late cut at the click; it came out of the scabbard. */
		boolean homeNow, late, fromSheath;
		/** Iai: the grip switch or a tap of the kata key has sent the blade home: it goes once the cut under way is done. */
		boolean asked;
		/** Kendo: the strike under way, whether its kote has been felt, and until when a perfect parry's counter is ready. */
		String strike = "";
		boolean koteSpent = true;
		long counterUntil;
		/** Kneeling: when the front form's rise cut and the turn's cut behind land (-1: none), and at whom the turn cuts. */
		long riseAt = -1, behindAt = -1;
		@Nullable LivingEntity behind;
		/** Kneeling: whom the cut under way caught unaware (read before the blow lands, since the blow itself makes them aware). */
		@Nullable LivingEntity unseen;

		Stance(ItemStack blade, boolean kendo) {
			this.blade = blade;
			this.kendo = kendo;
		}
	}

	public record Key(boolean down) implements CustomPacketPayload {
		public static final Type<Key> TYPE = new Type<>(JaymosPowers.id("katana_form"));
		private static final StreamCodec<ByteBuf, Key> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Key::down, Key::new);

		@Override
		public Type<Key> type() {
			return TYPE;
		}
	}

	private KatanaForms() {
	}

	public static void init() {
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			CLASH_STEP.remove(handler.player.getUUID());
			CLASH_DRAW.remove(handler.player.getUUID());
			CLASH_SHEATH.remove(handler.player.getUUID());
		});
		PayloadTypeRegistry.serverboundPlay().register(Key.TYPE, Key.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Key.TYPE, (payload, ctx) -> key(ctx.player(), payload.down()));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> {
			if (!bonusing && source.is(DamageTypes.PLAYER_ATTACK) && source.getEntity() instanceof ServerPlayer player
				&& source.getDirectEntity() == player && player.getAttached(STANCE) instanceof Stance stance && stance.kind == KIND_KNEEL) {
				stance.unseen = unaware(player, victim) ? victim : null;
			}
			return true;
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (!bonusing && !blocked && taken > 0 && source.is(DamageTypes.PLAYER_ATTACK)
				&& source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player) {
				hit(player, victim, source, taken);
			}
		});
		net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, level, hand) -> {
			used(player);
			// (Iai) just after the click the guard can't go up
			return hand == net.minecraft.world.InteractionHand.MAIN_HAND && blockShut(player)
				? net.minecraft.world.InteractionResult.FAIL : net.minecraft.world.InteractionResult.PASS;
		});
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			used(player);
			return net.minecraft.world.InteractionResult.PASS;
		});
		net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			used(player);
			return net.minecraft.world.InteractionResult.PASS;
		});
		Guard.PARRIED.register(KatanaForms::onParry);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!USED.isEmpty()) {
				long time = server.overworld().getGameTime();
				USED.values().removeIf(at -> time - at > 5);
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
		});
	}

	public static boolean isKatana(ItemStack stack) {
		return DarktideWeapons.isKatana(stack) || "katana".equals(BetterCombatWeapons.category(stack));
	}

	/** Whether {@code player} holds a katana with the Weapon Forms known: the stance is on. */
	public static boolean armed(Player player) {
		return player.isAlive() && !player.isSpectator() && isKatana(player.getMainHandItem()) && KingdomsCompat.knowsForms(player);
	}

	public static boolean ready(Player player) {
		return armed(player) && !player.isUsingItem() && Freerun.canMove(player);
	}

	/** Whether {@code entity}'s katana is in both hands (Kendo) rather than one (Iai): the grip decides. */
	public static boolean kendo(LivingEntity entity) {
		return Grip.twoHanded(entity);
	}

	/** Kendo's guard {@code entity} holds: chudan unless it picked another (NPCs keep chudan). */
	public static String kamae(LivingEntity entity) {
		Integer at = entity.getAttached(GUARD);
		return KAMAE[at == null ? 0 : Math.floorMod(at, KAMAE.length)];
	}

	/** Iai: whether {@code player}'s blade is in its scabbard just now (both sides). */
	public static boolean sheathed(Player player) {
		return player.getAttached(SHEATHED) != null;
	}

	/** Iai: just after the click, when the guard can't go up (both sides alike, from {@link #SHEATHED}). */
	public static boolean blockShut(Player player) {
		Long home = player.getAttached(SHEATHED);
		if (home == null || !isKatana(player.getMainHandItem()) || kendo(player)) {
			return false;
		}
		long since = player.level().getGameTime() - home;
		return since >= 0 && since < NO_BLOCK_TICKS;
	}

	private static void tick(ServerPlayer player) {
		Stance stance = player.getAttached(STANCE);
		long now = player.level().getGameTime();
		if (!armed(player)) {
			if (stance != null) {
				player.removeAttached(STANCE);
				CoreMotion.Clip clip = player.getAttached(CoreMotion.CLIP);
				if (clip != null && clip.animation().getPath().startsWith("katana_form.")) {
					player.removeAttached(CoreMotion.CLIP);
				}
			}
			if (player.getAttached(SHEATHED) != null) {
				player.removeAttached(SHEATHED);
			}
			reach(player, false);
			quick(player, false);
			return;
		}
		boolean kendo = kendo(player);
		if (stance == null || stance.blade != player.getMainHandItem() || stance.kendo != kendo) {
			boolean regrip = stance != null && stance.blade == player.getMainHandItem();
			stance = new Stance(player.getMainHandItem(), kendo);
			player.setAttached(STANCE, stance);
			if (kendo) {
				player.removeAttached(SHEATHED);
			} else {
				// (a katana taken up, or held in one hand now: the blade starts in its scabbard)
				player.setAttached(SHEATHED, now - NO_BLOCK_TICKS);
			}
			if (regrip) {
				play(player, "stance_swap", 7);
				if (kendo) {
					Kiai.cry(player, Kiai.YAAAH);
				}
				player.sendOverlayMessage(kendo ? Component.translatable("message.jaymospowers.katana_kendo",
					Component.translatable("message.jaymospowers.kamae." + kamae(player)))
					: Component.translatable("message.jaymospowers.katana_iai"));
			}
		}
		reach(player, now < stance.drawUntil);
		quick(player, !kendo && sheathed(player));
		if (stance.pressed >= 0 && now - stance.pressed >= MAX_HOLD) {
			key(player, false);
		}
		kneelCuts(player, stance, now);
		if (!kendo) {
			home(player, stance, now);
		}
	}

	/** Iai: the blade comes half out to block, and goes home after the last cut: the flick, the slide, the click. */
	private static void home(ServerPlayer player, Stance stance, long now) {
		if (Guard.raised(player)) {
			if (sheathed(player)) {
				player.removeAttached(SHEATHED);
			}
			stance.cutEnd = now;
			stance.notoAt = -1;
			return;
		}
		if (sheathed(player) || stance.pressed >= 0) {
			return;
		}
		if (stance.notoAt < 0) {
			if (stance.asked && now >= stance.cutEnd) {
				stance.notoAt = now + NOTO_TICKS;
				play(player, "noto", NOTO_TICKS);
			}
		} else if (now >= stance.notoAt) {
			stance.notoAt = -1;
			stance.homeNow = false;
			stance.asked = false;
			player.setAttached(SHEATHED, now);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(),
				SoundSource.PLAYERS, 0.7F, 1.9F);
			Kiai.cry(player, Kiai.BREATH);
			if (stance.late) {
				stance.late = false;
				lateCut(player);
			}
		}
	}

	/**
	 * Iai: the grip switch with the blade out sends it home instead of changing the grip (Andy's pick, 2026-12-17: "Iai stays
	 * drawn until you press Y"); with it home (or in Kendo) the grip changes as ever. Whether it took the press.
	 */
	public static boolean sheathe(ServerPlayer player) {
		Stance stance = player.getAttached(STANCE);
		if (!armed(player) || stance == null || stance.kendo || stance.blade != player.getMainHandItem() || sheathed(player)) {
			return false;
		}
		if (!stance.asked && stance.notoAt < 0) {
			stance.asked = true;
		}
		return true;
	}

	/** Iai: the blade drawn for a cut (or a counter); a slide home under way stops. Whether it came out of the scabbard. */
	private static boolean draw(ServerPlayer player, Stance stance) {
		boolean was = sheathed(player);
		if (was) {
			player.removeAttached(SHEATHED);
		}
		stance.notoAt = -1;
		stance.asked = false;
		return was;
	}

	private static void key(ServerPlayer player, boolean down) {
		long now = player.level().getGameTime();
		Stance stance = player.getAttached(STANCE);
		if (!down && stance != null && stance.pressed >= 0 && !ready(player)) {
			// Let go while blocking, eating or stunned: drop the charge quietly, no draw armed.
			stance.pressed = -1;
			player.removeAttached(CoreMotion.CLIP);
			return;
		}
		if (!ready(player) || stance == null || stance.blade != player.getMainHandItem()) {
			return;
		}
		if (stance.kendo) {
			// Kendo: the key steps through the five guards
			if (down) {
				Integer at = player.getAttached(GUARD);
				int next = ((at == null ? 0 : at) + 1) % KAMAE.length;
				if (next == 0) {
					player.removeAttached(GUARD);
				} else {
					player.setAttached(GUARD, next);
				}
				play(player, "kamae_swap", 6);
				Kiai.cry(player, Kiai.YAAAH);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.kamae." + KAMAE[next]));
			}
			return;
		}
		if (down) {
			if (stance.pressed < 0 && now >= stance.nextCut) {
				stance.pressed = now;
				stance.drawUntil = 0;
				play(player, "draw_charge", MAX_HOLD);
			}
		} else if (stance.pressed >= 0) {
			long held = now - stance.pressed;
			stance.pressed = -1;
			player.removeAttached(CoreMotion.CLIP);
			if (held < CHARGE_TICKS) {
				// a tap: the blade goes home now
				if (!sheathed(player) && stance.notoAt < 0) {
					stance.homeNow = true;
					stance.asked = true;
					stance.cutEnd = now;
				}
			} else if (Feathers.spend(player, DRAW_COST)) {
				stance.drawUntil = now + DRAW_WINDOW;
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.katana_draw"));
			}
		}
	}

	private static void used(Player player) {
		if (player instanceof ServerPlayer server) {
			USED.put(server.getUUID(), server.level().getGameTime());
		}
	}

	/** The reach a charged draw lends the next swing. */
	private static void reach(ServerPlayer player, boolean on) {
		modifier(player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE), DRAW_REACH_ID, on, DRAW_REACH,
			AttributeModifier.Operation.ADD_VALUE);
	}

	/** Iai: the first blow out of the scabbard comes quicker. */
	private static void quick(ServerPlayer player, boolean on) {
		modifier(player.getAttribute(Attributes.ATTACK_SPEED), QUICK_ID, on, SHEATH_SPEED,
			AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	private static void modifier(@Nullable AttributeInstance attribute, net.minecraft.resources.Identifier id, boolean on,
		double amount, AttributeModifier.Operation operation) {
		if (attribute == null || attribute.hasModifier(id) == on) {
			return;
		}
		if (on) {
			attribute.addTransientModifier(new AttributeModifier(id, amount, operation));
		} else {
			attribute.removeModifier(id);
		}
	}

	/** Game time of each player's last use of an item, block or creature (right click): its swing is not an attack. */
	private static final java.util.Map<java.util.UUID, Long> USED = new java.util.HashMap<>();

	/**
	 * A main-hand swing (from {@code SwingNoteMixin}): an attack in the air or at a creature steps the combo, hit or miss.
	 * A swing at a block (mining, or a click on one) or right after a use is not an attack, so a charged draw is never
	 * spent on one.
	 */
	public static void swung(ServerPlayer player) {
		if (player.getAttached(STANCE) == null || com.jaymospowers.combat.Fighting.ownedBy(player, CLASH_SET)) {
			return;
		}
		Long used = USED.get(player.getUUID());
		if (used != null && player.level().getGameTime() - used <= 1) {
			return;
		}
		if (player.pick(player.blockInteractionRange(), 1.0F, false).getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
			return;
		}
		begin(player);
	}

	/** Steps the combo and starts its clip. */
	private static void begin(ServerPlayer player) {
		Stance stance = player.getAttached(STANCE);
		long now = player.level().getGameTime();
		if (stance == null || stance.blade != player.getMainHandItem() || stance.pressed >= 0
			|| now < stance.nextCut || !ready(player)) {
			return;
		}
		if (now - stance.lastCut > COMBO_WINDOW) {
			stance.ground = 0;
			stance.air = 0;
			stance.kstep = 0;
		}
		stance.lastCut = now;
		stance.cutAt = now;
		stance.spent = false;
		boolean seiza = com.jaymospowers.core.Meditate.seiza(player);
		if (seiza || !stance.kendo && com.jaymospowers.core.Kneel.kneeling(player)) {
			kneel(player, stance, now, seiza);
			return;
		}
		if (stance.kendo) {
			String name = strike(player, stance, now, stance.kstep == 3);
			stance.kstep = (stance.kstep + 1) % 4;
			stance.kind = KIND_KENDO;
			cut(player, stance, now, name, ticks(name));
			Kiai.cry(player, call(name));
			stride(player, name.equals(TSUKI) ? PASS : STAMP);
			return;
		}
		stance.fromSheath = draw(player, stance);
		int quicker = stance.fromSheath ? 2 : 0;
		stance.homeNow = false;
		if (now < stance.drawUntil) {
			stance.drawUntil = 0;
			stance.kind = KIND_DRAW;
			stance.homeNow = true;
			cut(player, stance, now, "draw_slash", 9 - quicker);
			Kiai.cry(player, Kiai.EI);
		} else if (!player.onGround() && !player.isInWater() && !player.isFallFlying() && !player.getAbilities().flying) {
			int step = player.isShiftKeyDown() ? 2 : stance.air;
			stance.air = (step + 1) % AIR.length;
			stance.kind = KIND_AIR;
			stance.step = step;
			cut(player, stance, now, AIR[step], AIR_TICKS[step] - quicker);
		} else if (player.isSprinting()) {
			stance.kind = KIND_DASH;
			cut(player, stance, now, "dash_slash", 8 - quicker);
			push(player, DASH);
		} else {
			int step = stance.ground;
			stance.ground = (step + 1) % GROUND.length;
			stance.kind = KIND_GROUND;
			stance.step = step;
			stance.homeNow = step == 3;
			cut(player, stance, now, GROUND[step], GROUND_TICKS[step] - quicker);
			if (step == 0 && stance.fromSheath || step == 3) {
				Kiai.cry(player, step == 3 ? Kiai.YATO : Kiai.EI);
			}
		}
		stance.late = stance.homeNow && lateCutter(player);
		stance.cutEnd = stance.nextCut;
	}

	/** A swing from the knee (or seiza): the turn and cut behind if a foe is there, else the draw across and the rise. */
	private static void kneel(ServerPlayer player, Stance stance, long now, boolean seiza) {
		if (seiza) {
			com.jaymospowers.core.Meditate.breakOff(player);
		}
		stance.fromSheath = draw(player, stance);
		stance.homeNow = true;
		stance.kind = KIND_KNEEL;
		LivingEntity back = behind(player);
		if (back != null) {
			stance.step = 1;
			stance.behind = back;
			stance.behindAt = now + BEHIND_AFTER;
			cut(player, stance, now, "kneel_ushiro", 10);
		} else {
			stance.step = 0;
			stance.riseAt = now + RISE_AFTER;
			cut(player, stance, now, "kneel_mae", 14);
		}
		stance.late = !stance.kendo && lateCutter(player);
		stance.cutEnd = stance.nextCut;
		Kiai.cry(player, back != null ? Kiai.TO : Kiai.EI);
	}

	/** The nearest foe within {@link #BEHIND_REACH} blocks behind you (past {@link #BEHIND_COS} from where you face). */
	private static @Nullable LivingEntity behind(ServerPlayer player) {
		Vec3 facing = Vec3.directionFromRotation(0, player.getYRot());
		LivingEntity best = null;
		double bestSq = BEHIND_REACH * BEHIND_REACH;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(BEHIND_REACH),
			e -> foe(player, e))) {
			Vec3 to = e.position().subtract(player.position());
			double flat = Math.sqrt(to.x * to.x + to.z * to.z);
			double sq = to.x * to.x + to.z * to.z;
			if (flat < 1.0E-3 || sq > bestSq || (to.x * facing.x + to.z * facing.z) / flat > BEHIND_COS) {
				continue;
			}
			best = e;
			bestSq = sq;
		}
		return best;
	}

	/** Whether {@code e} isn't fighting {@code player} yet: not after them and not hurt by them. */
	static boolean unaware(ServerPlayer player, LivingEntity e) {
		return !(e instanceof Mob mob && mob.getTarget() == player) && e.getLastHurtByMob() != player;
	}

	/** The rise cut and the turn's cut (from {@link #tick}), each a hidden draw on a foe that isn't fighting you yet. */
	private static void kneelCuts(ServerPlayer player, Stance stance, long now) {
		if (stance.riseAt >= 0 && now >= stance.riseAt) {
			stance.riseAt = -1;
			Vec3 from = player.getEyePosition();
			Vec3 ahead = Vec3.directionFromRotation(0, player.getYRot());
			AABB box = new AABB(from, from.add(ahead.scale(RISE_REACH))).inflate(1.0);
			for (LivingEntity foe : player.level().getEntitiesOfClass(LivingEntity.class, box, e -> foe(player, e))) {
				Vec3 to = foe.getBoundingBox().getCenter().subtract(from);
				double along = to.x * ahead.x + to.z * ahead.z;
				if (along >= 0.0 && along <= RISE_REACH + 0.5) {
					kneelHit(player, foe, RISE_SHARE);
				}
			}
			Kiai.cry(player, Kiai.SEI);
		}
		if (stance.behindAt >= 0 && now >= stance.behindAt) {
			stance.behindAt = -1;
			LivingEntity back = stance.behind;
			stance.behind = null;
			if (back != null && back.isAlive() && player.distanceToSqr(back) <= (BEHIND_REACH + 1) * (BEHIND_REACH + 1)) {
				kneelHit(player, back, BEHIND_SHARE);
				player.level().sendParticles(ParticleTypes.SWEEP_ATTACK, back.getX(), back.getY(0.5), back.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
					SoundSource.PLAYERS, 1.0F, 1.1F);
			}
		}
	}

	private static void kneelHit(ServerPlayer player, LivingEntity foe, float share) {
		float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * share;
		if (unaware(player, foe)) {
			damage *= 1.0F + UNSEEN_SHARE;
		}
		bonus(player, foe, player.damageSources().playerAttack(player), damage);
	}

	/**
	 * Kendo's next strike: a perfect parry's counter if one is ready (kaeshi-do moving sideways, suriage-men otherwise);
	 * tsuki for the fourth; locked on, where you aim (men the head, kote the arms, do the body); else the string's own.
	 */
	private static String strike(ServerPlayer player, Stance stance, long now, boolean fourth) {
		String name;
		if (now < stance.counterUntil) {
			stance.counterUntil = 0;
			Input input = player.getLastClientInput();
			name = input.left() || input.right() ? "kendo_kaeshi_do" : "kendo_suriage_men";
		} else if (fourth) {
			name = TSUKI;
		} else {
			name = aimed(player, stance.kstep);
		}
		stance.strike = name;
		stance.koteSpent = false;
		return name;
	}

	/** The kiai a Kendo strike calls: its target, or hah for a counter. */
	private static String call(String strike) {
		return switch (strike) {
			case "kendo_men" -> Kiai.MEN;
			case KOTE -> Kiai.KOTE;
			case "kendo_do" -> Kiai.DO;
			case TSUKI -> Kiai.TSUKI;
			default -> Kiai.HAH;
		};
	}

	private static String aimed(ServerPlayer player, int step) {
		LivingEntity target = LockOn.target(player);
		if (target == null) {
			return UNAIMED[Math.floorMod(step, UNAIMED.length)];
		}
		return switch (LockOnRegions.fit(target, LockOn.region(player))) {
			case HEAD -> "kendo_men";
			case ARMS -> KOTE;
			default -> "kendo_do";
		};
	}

	private static int ticks(String strike) {
		return switch (strike) {
			case KOTE -> 6;
			case "kendo_men", "kendo_do" -> 8;
			default -> 9;
		};
	}

	/** Kendo: the slide in on a blow, with the front foot's stamp (tsuki's carries on past). */
	private static void stride(ServerPlayer player, double speed) {
		if (!player.onGround()) {
			return;
		}
		push(player, speed);
		net.minecraft.world.level.block.state.BlockState under = player.level().getBlockState(player.getOnPos());
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), under.getSoundType().getStepSound(),
			SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	private static void push(ServerPlayer player, double speed) {
		Vec3 push = Vec3.directionFromRotation(0, player.getYRot()).scale(speed);
		Vec3 motion = new Vec3(push.x, player.getKnownMovement().y, push.z);
		player.setDeltaMovement(motion);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
	}

	/** A hit lands: the cut the swing started adds its launch, spike, push or extra damage. */
	private static void hit(ServerPlayer player, LivingEntity victim, DamageSource source, float taken) {
		Stance stance = player.getAttached(STANCE);
		if (stance == null) {
			return;
		}
		long now = player.level().getGameTime();
		if (stance.kendo && KOTE.equals(stance.strike) && !stance.koteSpent && now - stance.cutAt <= 12) {
			// kote: a blow to the hand, in the string too
			stance.koteSpent = true;
			Disarms.handBlow(victim, source, taken);
		}
		if (com.jaymospowers.combat.Fighting.ownedBy(player, CLASH_SET)) {
			// (a cut of the string does the rest its own way: CLASH_SET)
			return;
		}
		if (stance.cutAt < now - 2 || stance.spent) {
			// the hit came ahead of its swing packet (or no cut is running): the swing starts here
			begin(player);
		}
		if (stance.cutAt < now - 2 || stance.spent) {
			return;
		}
		stance.spent = true;
		float more = stance.fromSheath && !stance.kendo ? SHEATH_DAMAGE : 0.0F;
		stance.fromSheath = false;
		switch (stance.kind) {
			case KIND_DRAW -> more += DRAW_DAMAGE;
			case KIND_KNEEL -> {
				if (stance.unseen == victim) {
					more += UNSEEN_SHARE;
				}
				stance.unseen = null;
			}
			case KIND_AIR -> {
				if (stance.step == 2) {
					vertical(victim, SPIKE);
				}
			}
			case KIND_GROUND -> {
				if (stance.step == 2) {
					vertical(victim, LAUNCH);
				} else if (stance.step == 3) {
					victim.knockback(0.55, player.getX() - victim.getX(), player.getZ() - victim.getZ(), source, 1.0F);
				}
			}
			default -> {
			}
		}
		if (more > 0.0F) {
			bonus(player, victim, source, taken * more);
		}
	}

	/** Extra damage on top of a hit (not counted as a hit of its own). */
	private static void bonus(ServerPlayer player, LivingEntity victim, DamageSource source, float amount) {
		bonusing = true;
		try {
			victim.setInvulnerableTime(0);
			victim.hurtServer(player.level(), source, amount);
		} finally {
			bonusing = false;
		}
	}

	private static void vertical(LivingEntity victim, double speed) {
		Vec3 motion = victim.getDeltaMovement();
		double push = speed * (1 - victim.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
		victim.setDeltaMovement(motion.x, motion.y + push, motion.z);
		victim.needsSync = true;
		victim.syncVelocity = true;
	}

	/** A parry: in Iai a perfect one answers at once with a draw cut; in Kendo it readies the counter for the next blow. */
	private static void onParry(ServerPlayer player, @Nullable LivingEntity attacker, boolean perfect) {
		Stance stance = player.getAttached(STANCE);
		if (attacker == null || !attacker.isAlive() || stance == null || !armed(player)) {
			return;
		}
		long now = player.level().getGameTime();
		if (!stance.kendo && com.jaymospowers.core.Kneel.kneeling(player)) {
			// a blow blocked from the knee slides off the blade and is cut back (any block, not only a perfect one)
			double reach = player.entityInteractionRange() + 1.0;
			if (player.distanceToSqr(attacker) <= reach * reach) {
				draw(player, stance);
				stance.cutEnd = now + 8;
				play(player, "kneel_uke", 8);
				bonus(player, attacker, player.damageSources().playerAttack(player),
					(float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * COUNTER_SHARE);
				Kiai.cry(player, Kiai.HAH);
			}
			return;
		}
		if (!perfect) {
			return;
		}
		if (stance.kendo) {
			stance.counterUntil = now + Guard.PERFECT_RIPOSTE_TICKS;
			return;
		}
		double reach = player.entityInteractionRange() + 1.0;
		if (player.distanceToSqr(attacker) > reach * reach) {
			return;
		}
		draw(player, stance);
		stance.cutEnd = now + 6;
		play(player, "iai_counter", 6);
		Kiai.cry(player, Kiai.HAH);
		bonus(player, attacker, player.damageSources().playerAttack(player),
			(float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * COUNTER_SHARE);
	}

	/** Whose Iai leaves a late cut ahead (Kinslauer: "only for a darktide or gravity or chrono user"). */
	private static boolean lateCutter(ServerPlayer player) {
		Object power = Powers.of(player);
		return power == DarktidePower.INSTANCE || power == GravityPower.INSTANCE || power == ChronoPower.INSTANCE;
	}

	/** The late cut, at the click: every foe up to {@link #LATE_REACH} blocks ahead is cut. */
	private static void lateCut(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 from = player.getEyePosition();
		Vec3 ahead = Vec3.directionFromRotation(0, player.getYRot());
		AABB box = new AABB(from, from.add(ahead.scale(LATE_REACH))).inflate(LATE_WIDTH);
		DamageSource source = player.damageSources().playerAttack(player);
		float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * LATE_SHARE;
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, box, e -> foe(player, e))) {
			Vec3 to = foe.getBoundingBox().getCenter().subtract(from);
			double along = to.x * ahead.x + to.z * ahead.z;
			if (along < 0.0 || along > LATE_REACH + 0.5) {
				continue;
			}
			bonus(player, foe, source, damage);
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, foe.getX(), foe.getY(0.5), foe.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		}
		for (int i = 1; i <= (int) LATE_REACH; i++) {
			Vec3 at = from.add(ahead.scale(i)).add(0.0, -0.4, 0.0);
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	/** Someone the late cut is for: a monster, whatever is after you, your locked foe or the last you hit. */
	private static boolean foe(ServerPlayer player, LivingEntity e) {
		if (e == player || !e.isAlive() || !e.isAttackable() || player.isAlliedTo(e)) {
			return false;
		}
		if (e instanceof Player other && !player.canHarmPlayer(other)) {
			return false;
		}
		return e instanceof Enemy || e instanceof Mob mob && mob.getTarget() == player || LockOn.target(player) == e
			|| player.getLastHurtMob() == e;
	}

	// ---- in the string ----

	/**
	 * Andy (2026-11-29): the katana forms go into the 4-hit string. With a katana in hand and the forms known
	 * ({@link #ready}), each blow of the string is one of the stance's cuts, its clip leading the hit as ever. Iai: the
	 * first three step through the first two draws, the fourth is the finishing cut, or the launcher with jump held (Combo
	 * Clash's uppercut, our launcher, lifts the foe), and a blow out of a forward dash is the dash slash (a lunge). A charged
	 * draw still makes the next blow the draw slash ({@link #DRAW_DAMAGE} again on top), a held blow (red) is drawn as one
	 * too, and a blow out of the scabbard lands {@link #SHEATH_DAMAGE} harder. Kendo: aimed or unaimed strikes, tsuki the
	 * fourth, a perfect parry's counter, each with its stride. the string keeps the timing, reach and damage, and its soft
	 * finisher throw.
	 */
	public static final com.jaymospowers.compat.ClashMoveSet CLASH_SET = new com.jaymospowers.compat.ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			if (!ready(player)) {
				return com.jaymospowers.combat.Fighting.NOT_OURS;
			}
			long now = player.level().getGameTime();
			Stance stance = player.getAttached(STANCE);
			java.util.UUID id = player.getUUID();
			CLASH_DRAW.remove(id);
			CLASH_SHEATH.remove(id);
			if (kendo(player)) {
				int step = blow.fourth() ? 3 : CLASH_STEP.merge(id, 1, Integer::sum) - 1;
				String name;
				if (stance != null) {
					stance.kstep = Math.floorMod(step, UNAIMED.length);
					name = strike(player, stance, now, blow.fourth());
					stance.cutAt = now;
					stance.lastCut = now;
				} else {
					name = blow.fourth() ? TSUKI : aimed(player, step);
				}
				play(player, name, blow.drawTicks());
				shown(player, name, blow);
				com.jaymospowers.combat.moves.MoveData.thrownId(player, "katana_kendo", "katana_form." + name);
				stride(player, name.equals(TSUKI) ? PASS : STAMP);
				return com.jaymospowers.combat.Fighting.THROWN;
			}
			boolean draw = stance != null && now < stance.drawUntil;
			if (draw) {
				stance.drawUntil = 0;
			}
			if (stance != null && draw(player, stance)) {
				CLASH_SHEATH.add(id);
			}
			boolean lunge = blow.outOfDash() && player.onGround();
			String name;
			if (draw) {
				CLASH_DRAW.add(id);
				name = "draw_slash";
			} else if (lunge) {
				name = "dash_slash";
			} else if (blow.fourth()) {
				name = blow.jump() ? GROUND[2] : GROUND[3];
			} else {
				int step = CLASH_STEP.merge(id, 1, Integer::sum) - 1;
				name = GROUND[Math.floorMod(step, CLASH_LIGHT_CUTS)];
			}
			if (stance != null) {
				stance.cutEnd = now + blow.drawTicks();
				stance.homeNow = draw || blow.fourth();
				stance.late = stance.homeNow && lateCutter(player);
			}
			play(player, name, blow.drawTicks());
			shown(player, name, blow);
			// (the Within: the cut by its form, combat.moves.MoveData)
			com.jaymospowers.combat.moves.MoveData.thrownId(player, "katana_iai", "katana_form." + name);
			return lunge ? com.jaymospowers.combat.Fighting.LUNGE : com.jaymospowers.combat.Fighting.THROWN;
		}

		@Override
		public void held(ServerPlayer player, int left) {
			// (Iai: the same cut, with the draw slash's weight behind it; in Kendo a held blow is its own)
			if (!kendo(player)) {
				CLASH_DRAW.add(player.getUUID());
			}
		}

		@Override
		public float damage(ServerPlayer player, LivingEntity target, int variant, float damage, boolean held) {
			java.util.UUID id = player.getUUID();
			if (CLASH_ROLL.remove(id)) {
				com.jaymospowers.compat.BetterCombatClash.roll(player, 0.0F);
			}
			float times = 1.0F + (CLASH_DRAW.contains(id) ? DRAW_DAMAGE : 0.0F) + (CLASH_SHEATH.contains(id) ? SHEATH_DAMAGE : 0.0F);
			return damage * times;
		}
	};
	/** The string's light blows cycle the first this many ground cuts (the third is the launcher, the fourth the finisher). */
	private static final int CLASH_LIGHT_CUTS = 2;
	private static final java.util.Map<java.util.UUID, Integer> CLASH_STEP = new java.util.HashMap<>();
	/** Players whose blow of the string under way is a draw slash. */
	private static final java.util.Set<java.util.UUID> CLASH_DRAW = new java.util.HashSet<>();
	/** Players whose finisher under way rolls the view as it lands (Andy's pick: heavy and finishing blows only). */
	private static final java.util.Set<java.util.UUID> CLASH_ROLL = new java.util.HashSet<>();

	/**
	 * (2026-12-17, Andy's weapon animation picks) A thin steel smear along the fast cuts (none on the launcher, kote or the
	 * thrust), and the finisher's roll of the view as it lands.
	 */
	private static void shown(ServerPlayer player, String name, com.jaymospowers.compat.ClashMoveSet.Blow blow) {
		String shape = switch (name) {
			case "slash_1", "draw_slash", "dash_slash", "kendo_do", "kendo_kaeshi_do" -> "level";
			case "slash_2" -> "rising";
			case "slash_4_finisher", "kendo_men", "kendo_suriage_men" -> "cut";
			default -> null;
		};
		if (shape != null) {
			com.jaymospowers.compat.BetterCombatClash.smear(player, shape, Math.max(1, blow.impact()), player.entityInteractionRange());
		}
		if (blow.fourth()) {
			CLASH_ROLL.add(player.getUUID());
		} else {
			CLASH_ROLL.remove(player.getUUID());
		}
	}

	/** Players whose blow of the string under way came out of the scabbard. */
	private static final java.util.Set<java.util.UUID> CLASH_SHEATH = new java.util.HashSet<>();

	private static void cut(ServerPlayer player, Stance stance, long now, String name, int ticks) {
		stance.nextCut = now + ticks;
		play(player, name, ticks);
	}

	private static void play(ServerPlayer player, String name, int ticks) {
		CoreMotion.play(player, "katana_form." + name, ticks);
	}
}
