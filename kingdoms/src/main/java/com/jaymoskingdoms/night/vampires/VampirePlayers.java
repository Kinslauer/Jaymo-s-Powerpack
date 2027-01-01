package com.jaymoskingdoms.night.vampires;

import com.jaymoskingdoms.CastleCourts;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.player.faith.Commandments;
import com.jaymoskingdoms.Deeds;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Hemomancy;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Parasols;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.RoadLocks;
import com.jaymoskingdoms.fight.combat.Saves;
import com.jaymoskingdoms.Theft;
import com.jaymoskingdoms.night.werewolves.Lycans;
import com.jaymoskingdoms.world.hunters.HunterKit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;

/**
 * (0.7.0) Stage 3 of the 0.10.0 drop: a player as a vampire. Bitten by one (and living through it), they turn at the
 * third nightfall after it ({@link #BITTEN_NIGHTS}; dying first cures it). Then:
 *
 * <ul>
 * <li>At night: strong (Strength), quick (Speed), seeing in the dark (Night Vision).</li>
 * <li>By day under the open sky: weak; round midday ({@link #NOON_FROM}-{@link #NOON_TO}) with nothing on their head,
 * they burn.</li>
 * <li>Blood: sneak and right-click a grown villager or a realm's folk with an empty hand to drink (a bite every
 * second): it feeds them (their blood is kept in mB, {@link VampireBlood}), heals them, and the bitten turn too, if they live. Under
 * {@link VampireBlood#STARVE_BELOW} mB they're starving (Hunger, Weakness) until they drink. Anyone of that realm who sees it cries out (a heavy crime); at night
 * they show themselves too, and the guards hunt them till dawn.</li>
 * <li>The cure, for the bitten or the turned (or a werewolf, {@link WerewolfPlayers}): a rare quest from a priest
 * ({@link Cures}).</li>
 * <li>(0.7.66) A golden apple eaten between the bite and the nightfall only half saves them: they wake a
 * {@link Vampires.Kind#DHAMPIR dhampir}, with none of a vampire's weaknesses (no sun, no starving, fire burns them no
 * worse) and none of its night strength, but its gifts ({@link NightGifts}). Whoever turns wakes in a crypt dug beneath
 * where they stood ({@link Lairs#crypt}), their bed a coffin.</li>
 * <li>Andy: "it should be dug under a random area within 1000 blocks": the crypt they wake in is dug under a random spot
 * within 1000 blocks of where they turned ({@link Lairs#farCrypt}); they are carried there during the black of the
 * turning ({@link #CRYPT_AHEAD} before they wake), so nothing shows.</li>
 * </ul>
 */
public final class VampirePlayers {
	/** At night: Strength and Speed levels (amplifiers). */
	static final int NIGHT_STRENGTH = 0, NIGHT_SPEED = 0;
	/** Midday, when the sun burns a bare head (time of day); how long it burns (seconds). */
	static final long NOON_FROM = 3000L, NOON_TO = 9000L;
	static final float BURN_SECONDS = 3.0F;
	/** A bite: what it takes, what it gives (food, saturation, health), how often (ticks). */
	static final float DRINK_DAMAGE = 4.0F, DRINK_HEAL = 3.0F, DRINK_SATURATION = 1.5F;
	static final int DRINK_FOOD = 4, DRINK_EVERY = 20;
	/**
	 * (0.7.635) Andy: "the drain isnt restoring my thirst either". Blood quenches a vampire's thirst too (Kitchen's water,
	 * out of 20): this much a bite or grab gulp, this much a unit lapped from a pool, this much a bottle of blood.
	 */
	public static final int DRINK_WATER = 3, LAP_WATER = 4, BOTTLE_WATER = 4;
	/** (0.7.630) Lapping a pool on the ground: how near the spot, the most a gulp takes (stain size), what each unit gives. */
	static final double LAP_RANGE = 1.5;
	static final float LAP_MOST = 0.5F, LAP_HEAL = 3.0F, LAP_FOOD = 4.0F;
	/** Nights a full reserve lasts with no blood taken, before they starve ({@link VampireBlood}'s drain is set to it; a Nightborn's is longer). */
	static final int STARVE_NIGHTS = 2;

	private static final Map<UUID, Long> LAST_DRINK = new HashMap<>();

	/** (0.7.66) On the bitten who ate a golden apple before they turned: they'll wake a dhampir. */
	public static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<Boolean> HALF_TURN = net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(
		JaymosKingdoms.id("vampire_half_turn"), builder -> builder.persistent(com.mojang.serialization.Codec.BOOL));

	/** (0.7.625) Our use phase, and Powers' first one (its revive hold and downed handling), which ours runs ahead of. */
	private static final net.minecraft.resources.Identifier FIRST = JaymosKingdoms.id("vampire_first"),
		POWERS_DOWNED_FIRST = net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "downed_first");

	private VampirePlayers() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(VampirePlayers::tick);
		// (0.7.643) bitten and killed before nightfall: Powers' death by cause has them rise the rest of the way, a vampire
		// (a dhampir if they ate gold), after a long black with blood at its edges (Andy: "a wakeup as a full turned hollow")
		PowersCompat.tellMidTurns(VampirePlayers::midTurn);
		// (0.7.625) ahead of Powers' downed handling (its revive hold): holding someone by the throat, use on them does
		// nothing, never a revive filling up. (0.7.634) Feeding itself is the skill bar's Feed ({@link BloodGrab#feed}), no
		// longer sneak+use (Andy: "the current right click ability can move")
		UseEntityCallback.EVENT.addPhaseOrdering(FIRST, POWERS_DOWNED_FIRST);
		UseEntityCallback.EVENT.addPhaseOrdering(FIRST, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(FIRST, (player, level, hand, entity, hit) ->
			player instanceof ServerPlayer sp && BloodGrab.holding(sp) ? InteractionResult.SUCCESS : InteractionResult.PASS);
		// (0.7.630) sneak and right-click a pool of blood on the ground with an empty hand: lap it up
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp && hand == InteractionHand.MAIN_HAND && Vampires.isVampire(sp)
				&& sp.isShiftKeyDown() && sp.getMainHandItem().isEmpty() && lap(server, sp, hit.getLocation())) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST_DRINK.clear();
			LAPPED.clear();
			LAID.clear();
		});
	}

	/**
	 * (0.7.630) Andy: "blood should pool under the downed and corpses until they bleed out, that way blood sorcerers and
	 * vampires have finite resources". A vampire laps the spilt blood off the ground at {@code at} (Jaymo's Powers' stains,
	 * the pools the downed and the dead bleed out into): up to {@link #LAP_MOST} a gulp, once a second, a thin meal next to
	 * a bite ({@link #LAP_FOOD}, {@link #LAP_HEAL} for each unit of stain, a man's whole pool about three), but it counts as
	 * fed and eases the fever. What's lapped up is gone: a body's blood runs out. True if there was any to take.
	 */
	/** (0.7.630) When each vampire last lapped from the ground (game time), so the pose holds between gulps but not after a bite. */
	private static final Map<UUID, Long> LAPPED = new HashMap<>();

	private static boolean lapping(ServerPlayer player, long now) {
		Long at = LAPPED.get(player.getUUID());
		return at != null && now - at < DRINK_EVERY;
	}

	static boolean lap(ServerLevel level, ServerPlayer player, net.minecraft.world.phys.Vec3 at) {
		long now = level.getGameTime();
		Long last = LAST_DRINK.get(player.getUUID());
		if (last != null && now - last < DRINK_EVERY) {
			// (between gulps (or a bite): still drinking, so a held button opens nothing under them)
			if (lapping(player, now)) {
				PowersCompat.drinkAtGround(player);
			}
			return true;
		}
		float drawn = PowersCompat.drawStains(level, at, LAP_RANGE, LAP_MOST, LAP_MOST, from -> Hemomancy.rise(level, from, player.getEyePosition()));
		if (drawn <= 0.0F) {
			return false;
		}
		LAST_DRINK.put(player.getUUID(), now);
		LAPPED.put(player.getUUID(), now);
		// (0.7.630) Andy: "is this animated?": down on hands and knees, mouth to the ground, bobbing with each gulp
		PowersCompat.drinkAtGround(player);
		drank(player, drawn);
		level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.7F, 0.45F);
		return true;
	}

	/** {@code player}, a vampire, has had {@code drawn} (stain size) of blood off the ground, or off the dead ({@link DeadEaters}). */
	public static void drank(ServerPlayer player, float drawn) {
		player.heal(LAP_HEAL * drawn);
		VampireBlood.feed(player, Math.max(1, Math.round(LAP_FOOD * drawn)), 0.4F);
		KitchenCompat.drink(player, Math.max(1, Math.round(LAP_WATER * drawn)));
		fedFromBottle(player);
		BloodFever.bit(player);
	}

	public static boolean vampire(Player player) {
		return Vampires.isVampire(player);
	}

	/** A full vampire with under {@link VampireBlood#STARVE_BELOW} mB of blood (also read on the client, for blood vision); a dhampir never starves. */
	public static boolean starving(Player player) {
		return VampireBlood.starving(player);
	}

	/** A vampire's bite on {@code player}: they'll turn at the next nightfall (unless they die first, or carry the wolf's curse). */
	static void bitten(ServerPlayer player) {
		// (a strong enough Arcana throws the curse off: fifth edition's save)
		if (!Vampires.isVampire(player) && !Lycans.cursed(player) && !player.hasAttached(Vampires.BITTEN) && !Saves.resist(player, Saves.Kind.CURSE)) {
			player.setAttached(Vampires.BITTEN, player.level().getOverworldClockTime());
			Deeds.done(player, RoadLocks.BITTEN_DEED);
		}
	}

	/**
	 * The bitten start ({@link LifeStory.Start#BITTEN}): the bite is already on them when they wake, no saving throw, and they
	 * turn at the first nightfall. Not laid on a vampire, a cursed one, or one already bitten.
	 */
	public static void laidBite(ServerPlayer player) {
		if (!Vampires.isVampire(player) && !Lycans.cursed(player) && !player.hasAttached(Vampires.BITTEN)) {
			player.setAttached(Vampires.BITTEN, player.level().getOverworldClockTime());
		}
	}

	private static void tick(MinecraftServer server) {
		ServerLevel overworld = server.overworld();
		long clock = overworld.getOverworldClockTime();
		boolean night = Vampires.night(clock);
		long nightNo = Vampires.nightIndex(clock);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Loaded.under(player)) {
				continue;
			}
			if ((overworld.getGameTime() + player.getId()) % 20 != 0 || !player.isAlive() || player.isSpectator()) {
				continue;
			}
			Long bitten = player.getAttached(Vampires.BITTEN);
			Long willing = player.getAttached(OldBlood.WILLING);
			if (willing != null && bitten == null) {
				// (the bite was lifted some other way, a priest's rite or a rebirth: so is the Elder's blood)
				player.removeAttached(OldBlood.WILLING);
				willing = null;
			}
			// the Elder's blood waits for its new moon; any other bitten one turns at the third nightfall after the bite
			boolean due = willing != null ? OldBlood.due(overworld, willing, nightNo)
				: bitten != null && night && (nightNo - nightIndex(bitten) >= BITTEN_NIGHTS || NightbornBlood.oldBlood(player, bitten, clock));
			if (!due) {
				LAID.remove(player.getUUID());
			}
			if (due) {
				// (0.7.654) Andy: "you pass out and then turn as well": out cold first (the black edged in blood), then they
				// wake turned; without Powers (or no knock-out), at once as before
				Long out = TURNING_OUT.get(player.getUUID());
				if (out == null) {
					if (PowersCompat.turnOut(player, BITTEN_TINT, TURN_OUT_TICKS)) {
						TURNING_OUT.put(player.getUUID(), overworld.getGameTime() + TURN_OUT_TICKS);
					} else {
						turn(player, nightNo);
					}
				} else if (overworld.getGameTime() >= out || overworld.getGameTime() < out - TURN_OUT_TICKS) {
					TURNING_OUT.remove(player.getUUID());
					turn(player, nightNo);
				} else if (overworld.getGameTime() >= out - CRYPT_AHEAD && !LAID.containsKey(player.getUUID())) {
					// in the black, well before they wake: carried to the crypt that was dug for them (no visible teleport)
					LAID.put(player.getUUID(), !player.isPassenger() && Lairs.farCrypt(player.level(), player));
				}
			} else if (bitten != null && willing == null && night) {
				NightbornBlood.fever(player, bitten, clock);
			}
			Vampires.Vampire v = player.getAttached(Vampires.VAMPIRE);
			if (v == null || player.isCreative()) {
				continue;
			}
			if (v.fedAt() == 0L) {
				// (0.7.332) never fed yet: the pallor ({@link Vampires#pallor}) counts from now
				v = new Vampires.Vampire(v.kind(), v.fedNight(), overworld.getGameTime());
				player.setAttached(Vampires.VAMPIRE, v);
			}
			if (v.type() == Vampires.Kind.DHAMPIR) {
				if (night) {
					player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, true, false, true));
					if (NightbornBlood.nightborn(player)) {
						// (0.7.88) born dhampir: the night's strength too
						player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 40, NIGHT_STRENGTH, true, false, true));
					}
				}
				continue;
			}
			if (night) {
				player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, true, false, true));
				// the night's strength comes only once bloodbound ({@link BloodFever}); the speed is theirs from the first night
				if (BloodFever.bloodbound(player)) {
					player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, 40, NIGHT_STRENGTH + 1, true, false, true));
				}
				player.addEffect(new MobEffectInstance(MobEffects.SPEED, 40, NIGHT_SPEED, true, false, true));
			} else if (sunlit(player)) {
				player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0, true, false, true));
				long t = Math.floorMod(clock, 24000L);
				// kindling: the noon sun reaches further into the day and burns longer
				boolean kindling = BloodPage.has(player, BloodPage.Pact.KINDLING);
				long widen = kindling ? BloodPage.KINDLING_NOON_WIDEN : 0L;
				boolean noon = t >= NOON_FROM - widen && t < NOON_TO + widen;
				if (noon && NightCloaks.up(player)) {
					// a night-cloak's hood up: the sun stings instead of burning
					NightCloaks.sting(player);
				} else if (noon && (player.getItemBySlot(EquipmentSlot.HEAD).isEmpty() || NightCloaks.wears(player))) {
					player.igniteForSeconds(kindling ? BURN_SECONDS * BloodPage.KINDLING_BURN_TIMES : BURN_SECONDS);
				}
			}
			if (VampireBlood.starving(player)) {
				player.addEffect(new MobEffectInstance(MobEffects.HUNGER, 40, 0, true, false, true));
				player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0, true, false, true));
			}
		}
	}

	private static long nightIndex(long clock) {
		return Vampires.nightIndex(clock);
	}

	/** (0.7.332) A dhampir (half a vampire: none of the weaknesses, none of the tells); on either side. */
	public static boolean dhampir(net.minecraft.world.entity.Entity e) {
		Vampires.Vampire v = e.getAttached(Vampires.VAMPIRE);
		return v != null && v.type() == Vampires.Kind.DHAMPIR;
	}

	static boolean sunlit(ServerPlayer player) {
		ServerLevel level = player.level();
		if (ShutSky.sunless(level, player.position())) {
			return false;
		}
		// (an open umbrella in hand shades them, and wears)
		return !level.isRainingAt(player.blockPosition()) && level.canSeeSky(BlockPos.containing(player.getEyePosition())) && !Parasols.shade(player);
	}

	/** They wake changed (vaguely told: they find out the rest), in a crypt where there's room for one. */
	private static void turn(ServerPlayer player, long nightNo) {
		Commandments.act(player, "turned");
		Deeds.done(player, RoadLocks.BITTEN_DEED);
		player.removeAttached(Vampires.BITTEN);
		boolean half = Boolean.TRUE.equals(player.removeAttached(HALF_TURN));
		Vampires.Kind kind = half ? Vampires.Kind.DHAMPIR : Vampires.Kind.PLAYER;
		player.setAttached(Vampires.VAMPIRE, new Vampires.Vampire(kind.name().toLowerCase(java.util.Locale.ROOT), nightNo - 1, player.level().getGameTime()));
		VampireBlood.wake(player);
		BloodThralls.release(player); // (0.7.332) a thrall who turns is no one's thrall
		player.sendSystemMessage(Component.translatable(half ? "message.jaymoskingdoms.vampire.turned_half" : "message.jaymoskingdoms.vampire.turned")
			.withStyle(ChatFormatting.DARK_RED));
		player.level().playSound(null, player.blockPosition(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.PLAYERS, 0.6F, 0.5F);
		NightbornBlood.woke(player, half);
		// (Karma) a noble keeper's spirit stands with them against the blood; one who never met the spirits is answered by the Grue
		DhampirStruggle.turned(player, half);
		player.removeAttached(OldBlood.WILLING);
		// (laid in it already during the black, or dug now: a death's rise, or no Powers to knock them out)
		Boolean laid = LAID.remove(player.getUUID());
		if (laid == null) {
			laid = !player.isPassenger() && Lairs.farCrypt(player.level(), player);
		}
		if (laid) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.vampire.crypt").withStyle(ChatFormatting.DARK_RED));
		}
	}

	/**
	 * The nightfalls after the bite a bitten player turns at (Andy's survival picks, 2026-12-21: "it should take triple the
	 * amount of time to turn"): the third, where it was the next. Bitten at night, that night counts as none.
	 */
	static final int BITTEN_NIGHTS = 3;

	/** (0.7.654) How long the bitten lie out cold at nightfall before they wake turned (ticks), and who's out for it now. */
	static final int TURN_OUT_TICKS = 20 * 14;
	private static final java.util.Map<java.util.UUID, Long> TURNING_OUT = new java.util.HashMap<>();
	/** How long before they wake (ticks) the crypt is dug and they are carried to it, still in the black; and who has been (true: laid in one). */
	static final int CRYPT_AHEAD = 20 * 5;
	private static final java.util.Map<java.util.UUID, Boolean> LAID = new java.util.HashMap<>();

	/** (0.7.643) The colour at the edges of the black for one dying bitten (RGB). */
	static final int BITTEN_TINT = 0xA0101C;

	/** (0.7.643) For Powers' death by cause ({@code Mortality.MID_TURNS}): one bitten who dies rises turned. */
	static java.util.Map.@org.jspecify.annotations.Nullable Entry<Integer, Runnable> midTurn(ServerPlayer player) {
		if (!player.hasAttached(Vampires.BITTEN) || Vampires.isVampire(player) || Lycans.cursed(player)) {
			return null;
		}
		return java.util.Map.entry(BITTEN_TINT, () -> {
			if (player.hasAttached(Vampires.BITTEN) && !Vampires.isVampire(player)) {
				turn(player, nightIndex(player.level().getOverworldClockTime()));
			}
		});
	}

	/** (0.7.66) A golden apple, eaten by the bitten before they turn: they'll only half turn. */
	public static void ateGold(ServerPlayer player) {
		if (player.hasAttached(Vampires.BITTEN) && !player.hasAttached(HALF_TURN)) {
			player.setAttached(HALF_TURN, true);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.vampire.gold").withStyle(ChatFormatting.GOLD));
		}
	}

	/**
	 * (0.7.615) A bottle of Kitchen's blood ({@link Hemomancy#drankBottle}): a thin meal, but it counts as fed, so a vampire
	 * stranded where no one can be bitten (the Nether) doesn't starve on it. Blood requests and the like still want a bite.
	 */
	public static void fedFromBottle(ServerPlayer player) {
		Vampires.Vampire v = player.getAttached(Vampires.VAMPIRE);
		if (v != null) {
			long now = player.level().getGameTime();
			player.setAttached(Vampires.VAMPIRE, new Vampires.Vampire(v.kind(), Vampires.nightIndex(((ServerLevel) player.level()).getOverworldClockTime()), now));
		}
	}

	/** (0.7.615) A gulp in the grab-drink ({@link BloodGrab}): the bite, on the grab's own quicker pace instead of the bite's. */
	static void drinkNow(ServerLevel level, ServerPlayer player, LivingEntity target, boolean infect) {
		LAST_DRINK.remove(player.getUUID());
		drink(level, player, target, false, infect);
	}

	/** A bite from a player who's one of them. */
	static void drink(ServerLevel level, ServerPlayer player, LivingEntity target) {
		drink(level, player, target, false, true);
	}

	/**
	 * A bite. {@code quiet}: (0.7.332) on a sleeper, the first bite takes its blood without a blow and without waking them
	 * ({@link SleepingPrey}); {@code infect}: whether a survivor turns at the next nightfall.
	 */
	static void drink(ServerLevel level, ServerPlayer player, LivingEntity target, boolean quiet, boolean infect) {
		long now = level.getGameTime();
		Long last = LAST_DRINK.get(player.getUUID());
		if (last != null && now - last < DRINK_EVERY) {
			return;
		}
		LAST_DRINK.put(player.getUUID(), now);
		if (HunterKit.slips(level, player, target)) {
			// a garlic wreath or a hunter's coat: the bite slips off, and the grab can't hold
			BloodGrab.release(player, false);
			return;
		}
		long clock = level.getOverworldClockTime();
		long nightNo = Vampires.nightIndex(clock);
		if (quiet) {
			// (0.7.332) no blow, so no waking: the blood is taken, never to the last heart
			target.setHealth(Math.max(SleepingPrey.QUIET_FLOOR, target.getHealth() - DRINK_DAMAGE));
		} else {
			if (target.isSleeping()) {
				target.stopSleeping();
			}
			target.hurtServer(level, level.damageSources().playerAttack(player), DRINK_DAMAGE);
			target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 3, false, false, false));
		}
		if (HunterKit.sour(target)) {
			// sour blood (the garlic draught): they retch, let go, and the bite gives them nothing
			HunterKit.retch(level, player);
			return;
		}
		player.heal(DRINK_HEAL);
		// fine palate: only people's blood feeds them; a great one fed upon ages the blood
		if (!BloodPage.palateRefuses(player, target)) {
			BloodTaste.gulp(player, target, DRINK_FOOD, DRINK_SATURATION);
		}
		BloodPage.fedOn(player, target);
		KitchenCompat.drink(player, DRINK_WATER);
		Vampires.Vampire v = player.getAttached(Vampires.VAMPIRE);
		if (v != null) {
			player.setAttached(Vampires.VAMPIRE, new Vampires.Vampire(v.kind(), nightNo, now));
		}
		level.sendParticles(PowersCompat.blood(0x8A0303, 1.0F), target.getX(), target.getEyeY() - 0.25, target.getZ(), 8, 0.15, 0.15, 0.15, 0.0);
		level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.9F, 0.55F);
		// (0.7.615) a bite that doesn't infect (a sleeper, the Nether's piglins and Hornkin) never turns its prey
		if (infect && target.isAlive() && target instanceof PathfinderMob p && !Lycans.cursed(p) && !p.hasAttached(Vampires.BITTEN)) {
			Vampires.bite(p, clock);
			// the one who turns them is their sire (Night's Blood: your get)
			Fledglings.sired(p, player);
		} else if (infect && target.isAlive() && target instanceof ServerPlayer bitten) {
			// (0.7.185) a ravenous fever's player prey ({@link BloodFever})
			bitten(bitten);
		}
		// (0.7.332) a bite on their thrall heals twice over and eases the fever more; a mortal player bitten counts toward binding them
		boolean thrall = BloodThralls.isThrall(player, target);
		if (target instanceof ServerPlayer victim && target.isAlive()) {
			BloodThralls.drank(player, victim, nightNo);
		}
		// a calm drink from a person or beast held by the stare, on one more night, binds a servant (Night's Blood: servants)
		Servants.drank(level, player, target, nightNo);
		BloodRequests.fed(player, target);
		Commandments.act(player, "blood");
		VampireMask.fed(player);
		// (0.7.332) villagers who saw it suspect them by name ({@link Suspicion}); a player bitten remembers the biter ({@link VictimMemory})
		// (on a vampire court's land nobody minds it: CastleCourts)
		boolean refuge = CastleCourts.refuge(player);
		if (!refuge) {
			Suspicion.witnessed(level, player, Suspicion.VAMPIRE, Suspicion.ADD_FEEDING, player.isShiftKeyDown() ? Suspicion.FEED_RANGE * Suspicion.SNEAK_SHARE : Suspicion.FEED_RANGE, false);
		}
		if (target instanceof ServerPlayer victim && Vampires.isVampire(player)) {
			VictimMemory.bitten(victim, player);
		}
		// (0.7.185) every bite eases the blood fever
		BloodFever.bit(player, thrall);
		// (a master's Grue is fed by blood)
		com.jaymoskingdoms.spirits.Grue.drank(player);
		if (Vampires.night(clock) && !refuge) {
			Vampires.expose(player, nightNo);
		}
		Faction f = Theft.lawAt(level, target.blockPosition());
		if (f != null && !refuge) {
			Theft.commit(player, level, f, Theft.Crime.BLOODLETTING, target.blockPosition(), null, false);
		}
	}
}
