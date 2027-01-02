package com.jaymospowers.power.darktide;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Darktide: water and darkness. A guard-and-parry fighter that runs on {@link DarktideFlow Flow}, built around a katana
 * (Balkon's WeaponMod) but usable unarmed or with knives. Everything is decided here, on the server.
 * <ul>
 * <li>Starter: the guard (right click held, {@link DarktideGuard}) with its parry and reflect.</li>
 * <li>R Dark Strike (held to charge) / Pounce (knives, ascended), V Undertow, G Crescent (katana) / Ink Cross (knife) /
 * Fang Barrage (knives, ascended), B Black Tide / Riptide Dash (knives, ascended): {@link DarktideMoves}.</li>
 * <li>Z shadow harvest (corrupted) / Veil (ascended, cured), X Gedan: Stillwater ({@link DarktideGedan}), C Tide Arms (sneaking) / Necromancy / Drown
 * ({@link DarktideTide}).</li>
 * </ul>
 * Ascends after {@link #ASCEND_PARRIES} parries with every ability unlocked. Darktide starts corrupted (the
 * Drowned Dark, {@link #corrupted}): {@link #CURE_TICKS} of Conduit Power in a row cure it until the next nightfall, when
 * it comes back. That's Darktide's own state, never written into Fate. Darktide users never drown, and dying at night
 * brings them back as their shadow until the next nightfall ({@link DarktideShade}).
 */
public final class DarktidePower implements Power {
	public static final DarktidePower INSTANCE = new DarktidePower();
	public static final Identifier ID = JaymosPowers.id("darktide");

	/** Parries (with all four abilities unlocked) to ascend, and the whispers on the way. */
	public static final int ASCEND_PARRIES = 40;
	static final int[] WHISPER_AT = {15, 30};
	/** Veil: Flow drained a second. */
	static final float VEIL_DRAIN_PER_SECOND = 2.0F;
	/** Veil: mobs past this many blocks lose you, in the dark / in light. */
	public static final double VEIL_DARK_RANGE = 6.0, VEIL_LIGHT_RANGE = 12.0;
	/** Flow goes into the save this often (ticks), and when its holder leaves. */
	static final int FLOW_SAVE_EVERY = 100;
	/** The cure: this many ticks of Conduit Power in a row (60 s). */
	static final int CURE_TICKS = 1200;
	/** The overworld's clock: a day's length and when night falls (ticks into the day). */
	static final long DAY_TICKS = 24000L;

	private static final Map<UUID, DarktideLive> LIVE = new HashMap<>();

	private DarktidePower() {
	}

	public static void init() {
		Powers.register(INSTANCE);
		// (0.17.3) what a gifted villager does with Darktide
		DarktideGift.init();
		DarktideShade.registerItems();
		DarktideBlade.registerItems();
		DarktideNet.register();
		ServerPlayNetworking.registerGlobalReceiver(DarktideNet.Guard.TYPE, (payload, ctx) -> DarktideGuard.setGuard(ctx.player(), payload.up()));
		ServerPlayNetworking.registerGlobalReceiver(DarktideNet.Skill.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (has(player) && player.isAlive() && !player.isSpectator()) {
				// X: Water Needles with a katana; tap with empty hands draws/dismisses the blade of dark water
				if (!DarktideNeedles.key(player, payload.down()) && payload.down() && !DarktideStatus.stunned(player)) {
					DarktideLive live = live(player);
					if (DarktideBlade.is(player.getMainHandItem())) {
						DarktideBlade.dismiss(player, true);
					} else if (DarktideWeapons.kit(player) == DarktideWeapons.Kit.UNARMED) {
						DarktideBlade.draw(player, live);
					}
				}
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(DarktideNet.NightKey.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			// only when the core doesn't forward C itself (so it never arrives twice)
			if (has(player) && player.isAlive() && (!payload.down() || !DarktideUnder.away(player)) && !player.isSpectator() && !coreRoutesUltimate(player) && (corrupted(player) || !payload.down())) {
				DarktideTide.ultimateKey(player, payload.down());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(DarktideNet.Form.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (has(player) && player.isAlive() && !DarktideUnder.away(player) && !player.isSpectator()) {
				DarktideTide.selectForm(player, payload.form());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(DarktideNet.Strong.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (has(player) && player.isAlive() && (!payload.down() || !DarktideUnder.away(player)) && !player.isSpectator()) {
				onStrong(player, payload.down());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(DarktideNet.Detonate.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (has(player) && player.isAlive() && !DarktideUnder.away(player) && !player.isSpectator() && DarktideGuard.guarding(player)) {
				DarktideMarks.sheathe(player);
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(DarktideNet.OpenSouls.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (has(player) && player.isAlive() && !player.isSpectator() && !DarktideSouls.openMenu(player)) {
				// (no shadows held yet, or a corpse in the sights)
				player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymospowers.darktide.no_soul_menu")
					.withStyle(net.minecraft.ChatFormatting.GRAY));
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(DarktideNet.Surf.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			if (has(player) && player.isAlive() && (!payload.on() || !DarktideUnder.away(player)) && !player.isSpectator() && Mastery.isUnlocked(player, PowerKey.ABILITY_2)) {
				DarktideSurf.set(player, payload.on());
			}
		});
		DarktidePicks.init();
		// never drowns (the air never runs out either: DarktideAirMixin)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof Player player && source.is(DamageTypes.DROWN) && has(player)));
		DarktideUnder.init();
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(DarktideShade::allowDamage);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(DarktideGuard::allowDamage);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(DarktideGuard::afterDamage);
		DarktideMarks.init();
		DarktideEdge.init();
		DarktideNeedles.init();
		DarktideMirror.init();
		DarktideStillness.init();
		DarktideFistMoves.init();
		ServerLivingEntityEvents.ALLOW_DEATH.register(DarktideTide::allowDeath);
		ServerLivingEntityEvents.ALLOW_DEATH.register(DarktideShade::allowDeath);
		ServerLivingEntityEvents.AFTER_DEATH.register(DarktideShade::afterDeath);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			DarktideStatus.tick(server);
			DarktideGuard.tickReflections();
			DarktideMoves.tickWorld(server);
			DarktideTide.tickWorld(server);
			DarktideMaelstrom.tickWorld(server);
			DarktidePit.tickWorld(server);
		});
		// Balkon's knives throw on right click: for a Darktide user plain right click is the guard; sneak + right click throws
		UseItemCallback.EVENT.register((player, level, hand) -> {
			// WeaponMod knives throw and katanas raise their own block on right click: for Darktide the plain
			// right click is the guard instead, sneaking gives WeaponMod's use back.
			if (has(player) && !player.isShiftKeyDown()
					&& (DarktideWeapons.isKnife(player.getItemInHand(hand)) || DarktideWeapons.isKatana(player.getItemInHand(hand)))) {
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});
		DarktideDodges.init();
		DarktideEbb.init();
		com.jaymospowers.fight.GuardArt.register(new DarktideGuard.Art());
		// (Awakening picks) the pit and the lift (a choked player can't use powers)
		DarktidePit.init();
		// (Awakening pick, folded in) kills give shadows, the soul menu and its wave, the stamina they cost
		DarktideSouls.init();
		DarktideArmy.init();
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer player = handler.player;
			if (has(player)) {
				cleanUp(player, false);
			}
			LIVE.remove(player.getUUID());
			DarktideNeedles.forget(player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (has(player)) {
					cleanUp(player, false);
				}
			}
			LIVE.clear();
			DarktideStatus.clear();
			DarktideMoves.clear();
			DarktideTide.clear();
			DarktideMaelstrom.clear();
			DarktidePit.clear();
			DarktideUnseen.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> DarktideDebugCommand.register(dispatcher));
	}

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int color() {
		return 0x2F6FB5;
	}

	@Override
	public ItemStack icon() {
		return new ItemStack(Items.INK_SAC);
	}

	/** Dark Strike, Undertow, Crescent, Black Tide. */
	@Override
	public PowerKey[] unlockOrder() {
		return new PowerKey[] {PowerKey.ABILITY_1, PowerKey.ABILITY_3, PowerKey.ABILITY_2, PowerKey.ABILITY_4};
	}

	/** The guard is the starter, and it's passive (right click), so no key. */
	@Override
	public @Nullable PowerKey starterKey() {
		return null;
	}

	@Override
	public @Nullable String statusSuffix(Player player) {
		return ".night";
	}

	@Override
	public boolean slotUnlocked(Player player, String slot) {
		if ("special".equals(slot) || "mode".equals(slot)) {
			return true;
		}
		return mastered(player);
	}

	/** Whether {@code player} has unlocked all Darktide abilities (replaces legacy ascension gates). Both sides. */
	public static boolean mastered(Player player) {
		return Mastery.unlocked(player) >= Mastery.ALL;
	}

	/** C answers through the core when Fate-corrupted, or through {@link DarktideNet.NightKey} otherwise. */
	@Override
	public boolean ultimateWhenCorrupted() {
		return true;
	}

	/** Whether the core forwards C itself ({@link #onUltimate}); otherwise the client sends {@link DarktideNet.NightKey}. Both sides. */
	public static boolean coreRoutesUltimate(Player player) {
		return Fate.isCorrupted(player);
	}

	/** Whether {@code entity} is one of {@code player}'s own risen shadows. Server side. */
	public static boolean risen(ServerPlayer player, net.minecraft.world.entity.Entity entity) {
		return DarktideTide.risenOf(entity, player);
	}

	public static boolean has(Player player) {
		return Powers.has(player, INSTANCE);
	}

	/** Darktide is permanently the Drowned Dark (Conduit cure and ascension removed). Both sides. */
	public static boolean corrupted(Player player) {
		return true;
	}

	/** Conduit cure is removed: Darktide is never cured. Both sides. */
	public static boolean cured(Player player) {
		return false;
	}

	/**
	 * Whether something keeps the corruption from coming back at night (and the cure from ending at nightfall). Nothing
	 * does yet: this is the one place to add it. Both sides, so keep anything it reads synced.
	 */
	public static boolean nightReturnPrevented(Player player) {
		return false;
	}

	static DarktideLive live(ServerPlayer player) {
		return LIVE.computeIfAbsent(player.getUUID(), uuid -> {
			// Flow is kept through a relog
			DarktideLive live = new DarktideLive();
			live.flow = Math.min(DarktideFlow.MAX, DarktideState.save(player).flow());
			return live;
		});
	}

	static @Nullable DarktideLive liveIfAny(Player player) {
		return LIVE.get(player.getUUID());
	}

	// ---- Flow ---------------------------------------------------------------------------------------------------------

	/** Flow gained each second per Flourish tier. */
	static final float FLOURISH_FLOW = 0.6F;

	/** Flow from outside Darktide's own moves (the Flourish meter, {@code combat.Flourish}). */
	public static void addFlowFrom(ServerPlayer player, float amount) {
		addFlow(player, amount);
	}

	@Override
	public void flourish(ServerPlayer player, int tier) {
		addFlowFrom(player, FLOURISH_FLOW * tier);
	}

	/**
	 * A Darktide user started a move or threw a blow: the tide's pool lies at their feet (at high tide) until
	 * {@link DarktideState#POOL_FADE} ticks after the last (Andy: "the pool should only form now during ability startups,
	 * and dissipate soon after no attacks are fired").
	 */
	public static void stir(ServerPlayer player) {
		if (has(player)) {
			if (DarktideMove.current(player) == null) {
				// a blow of the string (not a move of ours): the needle ring sends one
				DarktideNeedles.blow(player);
			}
			player.setAttached(DarktideState.POOLED, player.level().getGameTime() + DarktideState.POOL_FADE);
		}
	}

	/** Spends {@code amount} Flow if there's that much (true), without a word if not: a move that falls back on a plainer one. */
	public static boolean spendFlowQuietly(ServerPlayer player, float amount) {
		DarktideLive live = live(player);
		if (live.flow + 1.0E-3F < amount) {
			return false;
		}
		live.flow -= amount;
		return true;
	}

	static void addFlow(ServerPlayer player, float amount) {
		DarktideLive live = live(player);
		live.flow = Math.max(0.0F, Math.min(DarktideFlow.MAX, live.flow + amount));
	}

	/** Spends {@code amount} Flow if there's that much; otherwise says so and spends nothing. */
	static boolean spend(ServerPlayer player, float amount) {
		amount = amount; // a linked ability costs less
		DarktideLive live = live(player);
		if (live.flow + 1.0E-3F < amount) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.no_flow").withStyle(ChatFormatting.DARK_AQUA));
			return false;
		}
		live.flow -= amount;
		return true;
	}

	/** The tide follows the sea (high near a good high water): synced for the look, announced as it turns, and Flow written to the save. */
	private static void tickTide(ServerPlayer player, DarktideLive live) {
		int tide = DarktideFlow.tide(player.level());
		if (!live.cureSeen || tide != live.tide) {
			if (tide == DarktideFlow.LOW) {
				player.removeAttached(DarktideState.TIDE);
			} else {
				player.setAttached(DarktideState.TIDE, tide);
			}
			if (live.cureSeen && tide != live.tide) {
				boolean high = tide == DarktideFlow.HIGH;
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide." + (high ? "high_tide" : "low_tide"))
					.withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
					high ? SoundEvents.CONDUIT_ACTIVATE : SoundEvents.CONDUIT_AMBIENT_SHORT, SoundSource.PLAYERS, 0.5F, high ? 0.9F : 1.1F);
			}
			live.tide = tide;
			live.cureSeen = true;
		}
		if (player.tickCount % FLOW_SAVE_EVERY == 0) {
			DarktideState.Save save = DarktideState.save(player);
			if (save.flow() != Math.round(live.flow)) {
				player.setAttached(DarktideState.SAVE, save.withFlow(Math.round(live.flow)));
			}
		}
	}

	/**
	 * Whether this move gets the empowered high-tide surge (high tide, near a good high water, with a full Flow bar). Read before
	 * {@link #spend}.
	 */
	static boolean springTide(ServerPlayer player) {
		return DarktideFlow.tide(player.level()) == DarktideFlow.HIGH && live(player).flow >= DarktideFlow.MAX - 0.5F;
	}

	// ---- cooldowns ----------------------------------------------------------------------------------------------------

	/** Whether {@code mob} is a risen shadow that must never target {@code target} (its master or a fellow shadow). */
	/** Whether {@code mob} is a risen shadow or a hollow, which keep the shape they rose in ({@code DarktideKeepShapeMixin}). */
	public static boolean keepsShape(Mob mob) {
		return DarktideTide.hollow(mob) || mob.getAttached(DarktideState.RISEN) != null;
	}

	/**
	 * What its master handed the risen shadow {@code mob} for {@code slot} is being taken off it: its record lets go of it, so it
	 * can't come back a second time. False for anyone else, and for what it only rose with.
	 */
	public static boolean letsGo(Mob mob, net.minecraft.world.entity.EquipmentSlot slot) {
		DarktideShadow shadow = DarktideTide.shadowOf(mob);
		return shadow != null && shadow.gear.remove(slot) != null;
	}

	public static boolean risenSpares(Mob mob, @Nullable LivingEntity target) {
		return DarktideTide.spares(mob, target);
	}

	/** How often the eyes are told to stay lit while an ability that isn't a move runs on (ticks). */
	static final int EYES_EVERY = 5;

	static boolean ready(ServerPlayer player, int slot) {
		return !DarktideMove.held(player) && player.level().getGameTime() >= live(player).until[slot];
	}

	static void cooldown(ServerPlayer player, int slot, int ticks) {
		DarktideLive live = live(player);
		live.until[slot] = player.level().getGameTime() + ticks;
		live.length[slot] = Math.max(1, ticks);
	}

	static void clearCooldowns(ServerPlayer player) {
		DarktideLive live = live(player);
		java.util.Arrays.fill(live.until, 0L);
	}

	// ---- keys ---------------------------------------------------------------------------------------------------------

	/** Darktide strong attack (hold LMB): Dark Strike (katana/unarmed), Pounce (knives), or Water Beam (tide fists). */
	private static void onStrong(ServerPlayer player, boolean down) {
		DarktideLive live = live(player);
		live.strongDown = down;
		if (!down) {
			if (live.strikeStart >= 0L) {
				DarktideMoves.releaseStrike(player);
			}
			DarktidePicks.beam(player, false);
			if (DarktideWeapons.kit(player) == DarktideWeapons.Kit.KNIFE) {
				DarktideMoves.pounce(player, false);
			}
			return;
		}
		if (live.arms == DarktideState.ARMS_FISTS) {
			DarktidePicks.beam(player, true);
		} else if (DarktideWeapons.kit(player) == DarktideWeapons.Kit.KNIFE) {
			DarktideMoves.pounce(player, true);
		} else {
			DarktideMoves.chargeStrike(player);
		}
	}

	@Override
	public void onKey(ServerPlayer player, PowerKey key, boolean down) {
		if (DarktideUnder.away(player)) {
			// under the water or in a bucket: only V answers, to come out again
			if (key == PowerKey.ABILITY_1) {
				DarktideUnder.key(player, down);
			}
			return;
		}
		// Shift + R Geyser, Shift + V Strangling Lift, Shift + B Devouring Pit (off Sprint so sprinting never misfires)
		if (down && player.isShiftKeyDown() && Mastery.isUnlocked(player, key)) {
			switch (key) {
				case ABILITY_1 -> {
					DarktideSurf.geyser(player);
					return;
				}
				case ABILITY_3 -> {
					DarktidePit.lift(player);
					return;
				}
				case ABILITY_4 -> {
					DarktidePit.pit(player);
					return;
				}
				default -> {
				}
			}
		}
		if (down && key == PowerKey.ABILITY_2 && DarktideWeapons.kit(player) == DarktideWeapons.Kit.UNARMED) {
			// empty hands: the cut draws the blade of dark water for itself
			DarktideBlade.draw(player, live(player));
		}
		DarktideWeapons.Kit kit = DarktideWeapons.kit(player);
		boolean knives = kit == DarktideWeapons.Kit.KNIFE;
		switch (key) {
			case ABILITY_1 -> DarktideUnder.key(player, down);
			case ABILITY_2 -> {
				if (knives && mastered(player)) {
					DarktideMoves.barrage(player, down);
				} else if (kit == DarktideWeapons.Kit.KATANA || !down) {
					DarktideCrescent.key(player, down);
				} else {
					switch (kit) {
						case KNIFE -> DarktideMoves.inkCross(player);
						default -> player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide.blade_only").withStyle(ChatFormatting.GRAY));
					}
				}
			}
			case ABILITY_3 -> {
				if (down) {
					DarktideMoves.blackTide(player);
				}
			}
			case ABILITY_4 -> {
				if (knives) {
					if (down) {
						DarktideMoves.dash(player);
					}
				} else {
					DarktideGedan.key(player, down);
				}
			}
		}
	}

	/**
	 * Z: Sneak + Z opens the Soul Menu; aimed at a corpse, hold Z to harvest its shadow; otherwise tap Z for Shadow
	 * Orders and Guard Bond. Veil is removed (Darktide nameplate is hidden passively).
	 */
	@Override
	public void onMode(ServerPlayer player, boolean down) {
		if (!down) {
			DarktideTide.modeKey(player, false);
			return;
		}
		if (DarktideUnder.away(player)) {
			return;
		}
		// Sneak + Z: the soul menu; Sprint + Z while Mirror Shade is up: cycle the shade's beat
		if (player.isSprinting() && DarktideMirror.up(player)) {
			DarktideMirror.cyclePace(player);
			return;
		}
		if (player.isShiftKeyDown()) {
			DarktideSouls.openMenu(player);
			return;
		}
		// Aimed at a corpse: shadow harvest; otherwise tap Z for shadow orders / guard bond
		if (DarktideTide.aimedCorpse(player) != null) {
			DarktideTide.modeKey(player, true);
		} else if (!DarktideTide.order(player)) {
			DarktideTide.modeKey(player, true);
		}
	}

	static void setVeil(ServerPlayer player, boolean on) {
		DarktideLive live = live(player);
		if (live.veil == on) {
			return;
		}
		live.veil = on;
		if (on) {
			player.setAttached(DarktideState.VEIL, true);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 0.6F, 0.6F);
			player.level().sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.4, 0.6, 0.4, 0.02);
		} else {
			player.removeAttached(DarktideState.VEIL);
		}
	}

	@Override
	public void onUltimate(ServerPlayer player, boolean down) {
		if (down && DarktideUnder.away(player)) {
			return;
		}
		DarktideTide.ultimateKey(player, down);
	}

	// ---- fate ---------------------------------------------------------------------------------------------------------

	/** Parries feed Stillness and Flourish, and are tracked for stats. */
	static void countParry(ServerPlayer player) {
		DarktideStillness.onParry(player);
		com.jaymospowers.combat.Flourish.note(player, "darktide:parry", 12);
		if (Mastery.unlocked(player) < Mastery.ALL) {
			return;
		}
		DarktideState.Save save = DarktideState.save(player);
		player.setAttached(DarktideState.SAVE, save.withParries(save.parries() + 1));
	}

	// ---- lifecycle ----------------------------------------------------------------------------------------------------

	@Override
	public void onGained(ServerPlayer player) {
		LIVE.put(player.getUUID(), new DarktideLive());
	}

	/** (0.15.31) Downed: what was running ends. */
	@Override
	public void onDowned(ServerPlayer player) {
		// the guard, the veil, the moves, the tide's arms: all of it ends, and the real items come back
		cleanUp(player, false);
	}

	@Override
	public void onLost(ServerPlayer player) {
		cleanUp(player, true);
		LIVE.remove(player.getUUID());
		player.removeAttached(DarktideState.HUD);
		player.removeAttached(DarktideState.SAVE);
		player.removeAttached(DarktideState.CURED);
		player.removeAttached(DarktideState.SHADE);
		player.removeAttached(DarktideState.TIDE);
	}

	/** Ends everything running and hands the real items back (logging out, losing the power, the server stopping). */
	private static void cleanUp(ServerPlayer player, boolean lost) {
		DarktideLive running = LIVE.get(player.getUUID());
		if (running != null && !lost) {
			player.setAttached(DarktideState.SAVE, DarktideState.save(player).withFlow(Math.round(running.flow)));
		}
		DarktideFlow.dry(player);
		DarktidePicks.forget(player);
		DarktideSurf.forget(player);
		DarktideVessels.forget(player);
		DarktideBlade.dismiss(player, false);
		DarktideMaelstrom.end(player, false);
		com.jaymospowers.core.CutStorm.lost(player);
		if (running != null && running.tideMode >= 0L) {
			DarktideMaelstrom.endMode(player, running);
		}
		DarktideGuard.drop(player);
		DarktideMirror.forget(player);
		setVeil(player, false);
		DarktideGedan.cancel(player);
		DarktideMoves.cancel(player);
		DarktideTide.revertArms(player, false);
		DarktideTide.meltAll(player);
		DarktideMove.clear(player);
	}

	/** Called by {@code DarktideDropMixin} before a dying player's inventory drops. */
	public static void beforeDrops(ServerPlayer player) {
		if (has(player)) {
			DarktideTide.revertArms(player, false);
			DarktideGedan.cancel(player);
		}
	}

	/** Dashes, pounces, Undertow and Gedan's slashes move you faster than walking. */
	@Override
	public boolean skipsMovementCheck(ServerPlayer player) {
		DarktideLive live = LIVE.get(player.getUUID());
		return live != null && (DarktideMoves.moving(live) || live.gedan != null || live.maelstrom != null) || DarktideSurf.surfing(player);
	}

	/** (Surf) riding the crest a little over the ground. */
	@Override
	public boolean allowsFloating(ServerPlayer player) {
		return DarktideSurf.surfing(player);
	}

	@Override
	public void tick(ServerPlayer player) {
		DarktideLive live = live(player);
		if (DarktideShade.shade(player) && player.isAlive()) {
			com.jaymospowers.core.Oddities.hold(player, com.jaymospowers.core.Oddities.SHADE);
		}
		if (!player.isAlive()) {
			if (live.guarding) {
				DarktideGuard.drop(player);
			}
			return;
		}
		live.flow = Math.max(0.0F, Math.min(DarktideFlow.MAX, live.flow + DarktideFlow.tickGain(player, live.flow)));
		DarktideFlow.tickWet(player);
		DarktideEdge.tick(player);
		tickTide(player, live);
		if (player.getAirSupply() < player.getMaxAirSupply()) {
			player.setAirSupply(player.getMaxAirSupply());
		}
		if (player.getAttached(DarktideState.CURED) != null) {
			player.removeAttached(DarktideState.CURED);
		}
		if (player.tickCount % EYES_EVERY == 0 && (live.maelstrom != null || live.tideMode >= 0L || DarktideSurf.surfing(player))) {
			player.setAttached(DarktideState.EYES, player.level().getGameTime() + EYES_EVERY * 3L);
		}
		DarktideShade.tick(player, live);
		DarktideUnseen.tick(player);
		if (!player.isAlive()) {
			// the sun burned the shade away
			return;
		}
		if (live.veil) {
			setVeil(player, false);
		}
		DarktideGuard.tick(player, live);
		DarktidePicks.tick(player, live);
		DarktideSurf.tick(player, live);
		DarktideMoves.tick(player, live);
		DarktideGedan.tick(player, live);
		DarktideTide.tick(player, live);
		DarktideTide.tickHold(player, live);
		DarktideSouls.upkeep(player, live);
		DarktideBlade.tick(player, live);
		DarktideMaelstrom.tick(player, live);
		com.jaymospowers.core.CutStorm.tick(player, DarktideDeadwater.MOVE);
		DarktideDodges.tickEvasion(player, live);
		sync(player, live);
	}

	// ---- the corruption and its cure ----------------------------------------------------------------------------------

	/** The overworld clock time of the first nightfall after {@code clock}. */
	static long nextNightfall(long clock) {
		long nightfall = Math.floorDiv(clock, DAY_TICKS) * DAY_TICKS + DarktideFlow.NIGHT_START;
		return clock >= nightfall ? nightfall + DAY_TICKS : nightfall;
	}

	/** Conduit Power held long enough cures the corruption; nightfall ends the cure (unless something prevents it). */
	private static void tickCure(ServerPlayer player, DarktideLive live) {
		DarktideState.Save save = DarktideState.save(player);
		long clock = player.level().getOverworldClockTime();
		long until = save.curedUntil();
		if (until > 0L) {
			if (clock >= until && nightReturnPrevented(player)) {
				until = nextNightfall(clock);
			} else if (clock >= until) {
				until = 0L;
			} else {
				// the clock was turned back: the cure still ends at the coming nightfall
				until = Math.min(until, nextNightfall(clock));
			}
			if (until != save.curedUntil()) {
				player.setAttached(DarktideState.SAVE, save.withCuredUntil(until));
			}
		}
		boolean cured = until > 0L;
		if (!cured && player.hasEffect(MobEffects.CONDUIT_POWER)) {
			if (++live.conduitTicks >= CURE_TICKS) {
				live.conduitTicks = 0;
				cured = true;
				player.setAttached(DarktideState.SAVE, DarktideState.save(player).withCuredUntil(nextNightfall(clock)));
			}
		} else {
			live.conduitTicks = 0;
		}
		if (cured != (player.getAttached(DarktideState.CURED) != null)) {
			if (cured) {
				player.setAttached(DarktideState.CURED, true);
			} else {
				player.removeAttached(DarktideState.CURED);
			}
		}
		if (cured != live.wasCured) {
			// whispers only for a change seen while playing (not on the first tick after joining)
			if (live.cureSeen) {
				whisper(player, cured ? "cured" : "corruption_returns", cured ? SoundEvents.CONDUIT_ACTIVATE : SoundEvents.CONDUIT_DEACTIVATE);
			}
			live.wasCured = cured;
		}
		live.cureSeen = true;
	}

	private static void whisper(ServerPlayer player, String key, net.minecraft.sounds.SoundEvent sound) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.darktide." + key).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 0.8F, 0.6F);
	}

	/** Mobs that can't see through the veil lose you. */
	private static void veilTick(ServerPlayer player) {
		double range = DarktideFlow.dark(player.level(), player.blockPosition().above()) ? VEIL_DARK_RANGE : VEIL_LIGHT_RANGE;
		for (net.minecraft.world.entity.Mob mob : player.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
				player.getBoundingBox().inflate(48.0), mob -> mob.getTarget() == player)) {
			if (mob.distanceTo(player) > range) {
				mob.setTarget(null);
			}
		}
	}

	/** How far a veiled player, or a shade, can be seen from by somebody who sees {@code follow} blocks (for the targeting mixin): the range, or -1 when they're neither. */
	public static double veilRange(Player player, double follow) {
		double under = DarktideUnder.noticed(player);
		if (under >= 0.0) {
			return under;
		}
		if (player.getAttached(DarktideState.VEIL) == null) {
			return DarktideUnseen.noticed(player, follow);
		}
		return DarktideFlow.dark(player.level(), player.blockPosition().above()) ? VEIL_DARK_RANGE : VEIL_LIGHT_RANGE;
	}

	/** A Darktide user's name tag is hidden passively. */
	public static boolean veilHidesName(Player player) {
		return has(player);
	}

	static void sync(ServerPlayer player, DarktideLive live) {
		DarktideState.Save save = DarktideState.save(player);
		DarktideState.Hud hud = new DarktideState.Hud(Math.round(live.flow), live.until.clone(), live.length.clone(), live.empoweredUntil,
			live.veil, live.arms, save.shadows().size(), save.parries(), live.guardLockedUntil, live.risen.size());
		if (live.sent == null || !live.sent.same(hud)) {
			live.sent = hud;
			player.setAttached(DarktideState.HUD, hud);
		}
	}

	/** (Andy's pick D4, draining) every cooldown it has running ends now. */
	@Override
	public void refresh(ServerPlayer player) {
		clearCooldowns(player);
	}
}
