package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.player.skills.Classes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Mage's fire and frost passives (Skill Tree's, our own data on the Mage's tree: {@link SpellUpgrades}) for a Sorcerer
 * too, on their own sorcery: a fire Sorcerer learns the fire ones and an ice Sorcerer the frost ones, on the Sorcerer's
 * tree after the Imbue, three either/or pairs each. They work off what the Sorcerer's own element does
 * ({@link Spellcraft#strike}: a sigil, a ward, a burst, an imbued blade's blow), off a dodge, and off being hurt. The
 * Sorcerer has no spell power, so where the Mage's passive hits for a share of it, the Sorcerer's strikes with the
 * element itself.
 * <ul>
 * <li>Fire: Scorching Flames (half the strikes scorch: each stack, up to five, makes the Sorcerer's fire bite 5% harder)
 * or Hot Impact (1 in 5 stuns for 2 s, once every 10 s); Flame Trap (a dodge leaves a patch of fire for 5 s; the first
 * foe across takes the element and is scorched; once every 4 s) or Blazing Speed (half the dodges, a burst of speed for
 * 2 s); Eruption (half the times you're hurt, fire bursts round you, throwing foes back; once every 5 s) or Flame Ward (1
 * in 4 strikes wraps you in a burning ward for 8 s that soaks blows and burns who strikes you; once every 16 s).</li>
 * <li>Ice: Winter's Chill (half the strikes chill: each stack makes the Sorcerer's ice bite 10% harder) or Frostbite (1
 * in 20 freezes the foe solid for 3 s, once every 10 s); Frost Trap (a dodge leaves a patch of rime; the first foe across
 * is frozen for 3 s; once every 4 s) or Arctic Reflex (1 in 4 dodges makes the next ice sigil within 5 s free, with no
 * wait; once every 10 s); Cold Snap (1 in 10 times you're hurt, the sigil's and the Imbue's waits end; once every 30 s)
 * or Frost Ward (1 in 4 strikes wraps you in ice for 8 s that soaks blows and slows who strikes you; once every 16 s).</li>
 * </ul>
 */
public final class SorcererElements {
	/** The Sorcerer's element passives: node key, with its element. */
	public static final String SCORCHING = "sor_scorching_flames", HOT_IMPACT = "sor_hot_impact", FLAME_TRAP = "sor_flame_trap",
		BLAZING = "sor_blazing_speed", ERUPTION = "sor_eruption", FLAME_WARD = "sor_flame_ward";
	public static final String CHILL = "sor_winters_chill", FROSTBITE = "sor_frostbite", FROST_TRAP = "sor_frost_trap",
		REFLEX = "sor_arctic_reflex", COLD_SNAP = "sor_cold_snap", FROST_WARD = "sor_frost_ward";
	static final Set<String> FIRE = Set.of(SCORCHING, HOT_IMPACT, FLAME_TRAP, BLAZING, ERUPTION, FLAME_WARD, FireVolleys.VOLLEY, FireVolleys.SHOT);
	static final Set<String> ICE = Set.of(CHILL, FROSTBITE, FROST_TRAP, REFLEX, COLD_SNAP, FROST_WARD);

	/** Scorched and chilled: the stack most, how long one lasts (ticks), and each stack's bite (fire, ice). */
	static final int STACK_MOST = 4, STACK_TICKS = 20 * 8;
	static final float SCORCH_EACH = 0.05F, CHILL_EACH = 0.10F;
	static final float SCORCH_CHANCE = 0.5F, CHILL_CHANCE = 0.5F;
	static final float STUN_CHANCE = 0.2F, FREEZE_CHANCE = 0.05F;
	static final int STUN_TICKS = 40, FREEZE_TICKS = 60, STUN_WAIT = 200, FREEZE_WAIT = 200;
	/** The traps: how long one lies, how near a foe sets it off, how wide it looks, the wait between two. */
	static final int TRAP_TICKS = 100, TRAP_WAIT = 80;
	static final double TRAP_TRIGGER = 1.5;
	static final float BLAZING_CHANCE = 0.5F, REFLEX_CHANCE = 0.25F;
	static final int BLAZING_TICKS = 40, REFLEX_TICKS = 100, REFLEX_WAIT = 200;
	static final float ERUPTION_CHANCE = 0.5F, SNAP_CHANCE = 0.1F, WARD_CHANCE = 0.25F;
	static final int ERUPTION_WAIT = 100, SNAP_WAIT = 600, WARD_WAIT = 320, WARD_TICKS = 160;
	static final double ERUPTION_RADIUS = 5.0, ERUPTION_PUSH = 1.0;
	/** Flame Ward burns a striker this long and this hard; Frost Ward slows one this long. */
	static final float WARD_BURN = 2.0F;
	static final int WARD_BURN_SECONDS = 3, WARD_SLOW_TICKS = 100;

	private record Trap(ServerLevel level, UUID owner, String element, Vec3 at, long until) {
	}

	private static final List<Trap> TRAPS = new ArrayList<>();
	/** When each of a player's waits ends (game time), by node key. */
	private static final Map<UUID, Map<String, Long>> WAITS = new HashMap<>();
	private static boolean erupting;

	private SorcererElements() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SorcererElements::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TRAPS.clear();
			WAITS.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (taken > 0.0F && !erupting && victim instanceof ServerPlayer player && victim.level() instanceof ServerLevel level) {
				hurt(player, level, source.getEntity() instanceof LivingEntity by && by != player ? by : null);
			}
		});
	}

	/** Whether {@code player} may learn tree perk {@code key}: the fire ones a fire Sorcerer's, the frost ones an ice one's. */
	public static boolean learnable(Player player, String key) {
		String element = Classes.optionOf(player, PlayerClass.SORCERER);
		return FIRE.contains(key) ? element.equals("fire") || player.isCreative() : !ICE.contains(key) || element.equals("ice") || player.isCreative();
	}

	private static boolean has(ServerPlayer player, String key) {
		return ClassTrees.has(player, key) > 0 && learnable(player, key);
	}

	/** Whether {@code key}'s wait is over for {@code player}; if so it starts again, {@code ticks} long. */
	private static boolean ready(ServerPlayer player, String key, int ticks) {
		long now = player.level().getGameTime();
		Map<String, Long> mine = WAITS.computeIfAbsent(player.getUUID(), u -> new HashMap<>());
		if (mine.getOrDefault(key, 0L) > now) {
			return false;
		}
		mine.put(key, now + ticks);
		return true;
	}

	private static boolean roll(ServerPlayer player, float chance) {
		return player.getRandom().nextFloat() < chance;
	}

	private static @Nullable Holder<MobEffect> effect(String id) {
		return BuiltInRegistries.MOB_EFFECT.get(Identifier.parse(id)).<Holder<MobEffect>>map(h -> h).orElse(null);
	}

	/** How much harder {@code element} bites {@code target} for its scorch or chill stacks (1 with none). */
	public static float taken(LivingEntity target, String element) {
		String name = element.equals("fire") ? "jaymoskingdoms:fire_vulnerability" : element.equals("ice") ? "jaymoskingdoms:winters_chill" : null;
		Holder<MobEffect> mark = name == null ? null : effect(name);
		MobEffectInstance held = mark == null ? null : target.getEffect(mark);
		if (held == null) {
			return 1.0F;
		}
		return 1.0F + (held.getAmplifier() + 1) * (element.equals("fire") ? SCORCH_EACH : CHILL_EACH);
	}

	/** One more stack of {@code id} on {@code target}, up to {@link #STACK_MOST}, for {@link #STACK_TICKS}. */
	private static void stack(LivingEntity target, ServerPlayer by, String id) {
		Holder<MobEffect> mark = effect(id);
		if (mark == null) {
			return;
		}
		MobEffectInstance held = target.getEffect(mark);
		int amp = held == null ? 0 : Math.min(STACK_MOST, held.getAmplifier() + 1);
		target.addEffect(new MobEffectInstance(mark, STACK_TICKS, amp), by);
	}

	/** Holds {@code target} still: Spell Engine's stun or the Wizards' freeze, else a heavy slow. */
	private static void hold(LivingEntity target, ServerPlayer by, String id, int ticks) {
		Holder<MobEffect> still = effect(id);
		target.addEffect(still != null ? new MobEffectInstance(still, ticks, 0) : new MobEffectInstance(MobEffects.SLOWNESS, ticks, 4), by);
	}

	/** {@code element} struck {@code target} for {@code player} ({@link Spellcraft#strike}): the strike passives. */
	static void struck(ServerPlayer player, LivingEntity target, String element) {
		if (element.equals("fire")) {
			if (has(player, SCORCHING) && roll(player, SCORCH_CHANCE)) {
				stack(target, player, "jaymoskingdoms:fire_vulnerability");
			}
			if (has(player, HOT_IMPACT) && roll(player, STUN_CHANCE) && ready(player, HOT_IMPACT, STUN_WAIT)) {
				hold(target, player, "spell_engine:stun", STUN_TICKS);
			}
			if (has(player, FLAME_WARD) && roll(player, WARD_CHANCE) && ready(player, FLAME_WARD, WARD_WAIT)) {
				ward(player, "jaymoskingdoms:flame_ward");
			}
		} else if (element.equals("ice")) {
			if (has(player, CHILL) && roll(player, CHILL_CHANCE)) {
				stack(target, player, "jaymoskingdoms:winters_chill");
			}
			if (has(player, FROSTBITE) && roll(player, FREEZE_CHANCE) && ready(player, FROSTBITE, FREEZE_WAIT)) {
				hold(target, player, "wizards:frozen", FREEZE_TICKS);
			}
			if (has(player, FROST_WARD) && roll(player, WARD_CHANCE) && ready(player, FROST_WARD, WARD_WAIT)) {
				ward(player, "jaymoskingdoms:frost_ward");
			}
		}
	}

	private static void ward(ServerPlayer player, String id) {
		Holder<MobEffect> ward = effect(id);
		if (ward != null) {
			player.addEffect(new MobEffectInstance(ward, WARD_TICKS, 1), player);
		}
	}

	/** {@code player} dodged (Jaymo's Powers tells us): the dodge passives. */
	public static void dodged(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		String element = Spellcraft.element(player);
		if (element.equals("fire")) {
			if (has(player, FLAME_TRAP) && ready(player, FLAME_TRAP, TRAP_WAIT)) {
				lay(player, level, "fire");
			}
			if (has(player, BLAZING) && roll(player, BLAZING_CHANCE)) {
				Holder<MobEffect> speed = effect("jaymoskingdoms:blazing_speed");
				player.addEffect(speed != null ? new MobEffectInstance(speed, BLAZING_TICKS, 0) : new MobEffectInstance(MobEffects.SPEED, BLAZING_TICKS, 2), player);
			}
		} else if (element.equals("ice")) {
			if (has(player, FROST_TRAP) && ready(player, FROST_TRAP, TRAP_WAIT)) {
				lay(player, level, "ice");
			}
			if (has(player, REFLEX) && roll(player, REFLEX_CHANCE) && ready(player, REFLEX, REFLEX_WAIT)) {
				Holder<MobEffect> reflex = effect("jaymoskingdoms:arctic_reflex");
				if (reflex != null) {
					player.addEffect(new MobEffectInstance(reflex, REFLEX_TICKS, 0), player);
					Fx.ring(level, player.position().add(0.0, 0.1, 0.0), 1.2F, Absorption.colour("ice"));
				}
			}
		}
	}

	/** Arctic Reflex: whether {@code player}'s next {@code element} sigil goes free (and spends the reflex). */
	public static boolean reflexFree(ServerPlayer player, String element) {
		if (!element.equals("ice") || !has(player, REFLEX)) {
			return false;
		}
		Holder<MobEffect> reflex = effect("jaymoskingdoms:arctic_reflex");
		if (reflex == null || !player.hasEffect(reflex)) {
			return false;
		}
		player.removeEffect(reflex);
		return true;
	}

	private static void lay(ServerPlayer player, ServerLevel level, String element) {
		Vec3 at = player.position();
		TRAPS.add(new Trap(level, player.getUUID(), element, at, level.getGameTime() + TRAP_TICKS));
		Fx.pool(level, at.add(0.0, 0.05, 0.0), (float) TRAP_TRIGGER, Absorption.colour(element), TRAP_TICKS);
		level.playSound(null, at.x, at.y, at.z, Spellcraft.sound(element), SoundSource.PLAYERS, 0.6F, 0.8F);
	}

	/** {@code player} was hurt (by {@code by}, if anyone): the hurt passives, and the wards answering the blow. */
	private static void hurt(ServerPlayer player, ServerLevel level, @Nullable LivingEntity by) {
		String element = Spellcraft.element(player);
		if (element.equals("fire")) {
			Holder<MobEffect> ward = effect("jaymoskingdoms:flame_ward");
			if (by != null && ward != null && player.hasEffect(ward) && has(player, FLAME_WARD)) {
				by.igniteForSeconds(WARD_BURN_SECONDS);
				erupting = true;
				try {
					by.hurtServer(level, level.damageSources().indirectMagic(player, player), WARD_BURN * taken(by, "fire"));
				} finally {
					erupting = false;
				}
			}
			if (has(player, ERUPTION) && roll(player, ERUPTION_CHANCE) && ready(player, ERUPTION, ERUPTION_WAIT)) {
				erupt(player, level);
			}
		} else if (element.equals("ice")) {
			Holder<MobEffect> ward = effect("jaymoskingdoms:frost_ward");
			if (by != null && ward != null && player.hasEffect(ward) && has(player, FROST_WARD)) {
				Holder<MobEffect> slow = effect("wizards:frost_slowness");
				by.addEffect(slow != null ? new MobEffectInstance(slow, WARD_SLOW_TICKS, 2) : new MobEffectInstance(MobEffects.SLOWNESS, WARD_SLOW_TICKS, 2), player);
			}
			if (has(player, COLD_SNAP) && roll(player, SNAP_CHANCE) && ready(player, COLD_SNAP, SNAP_WAIT)) {
				// the sigil's wait and the Imbue's, both over
				player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(Arcana.BONE_STAFF.getDefaultInstance()));
				player.getCooldowns().removeCooldown(player.getCooldowns().getCooldownGroup(Arcana.WIZARD_STAFF.getDefaultInstance()));
				Fx.ring(level, player.position().add(0.0, 0.1, 0.0), 2.0F, Absorption.colour("ice"));
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.8F, 1.4F);
			}
		}
	}

	/** Eruption: fire bursting out round {@code player}, throwing foes back. */
	private static void erupt(ServerPlayer player, ServerLevel level) {
		Vec3 at = player.position().add(0.0, 0.5, 0.0);
		Fx.blast(level, at, (float) ERUPTION_RADIUS, Absorption.colour("fire"));
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0F, 0.7F);
		erupting = true;
		try {
			for (LivingEntity foe : CombatArts.foes(level, player, new AABB(at, at).inflate(ERUPTION_RADIUS))) {
				Spellcraft.strike(level, player, foe, "fire", true);
				Vec3 away = foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0).normalize().scale(ERUPTION_PUSH);
				foe.setDeltaMovement(foe.getDeltaMovement().add(away.x, 0.35, away.z));
				foe.syncVelocity = true;
			}
		} finally {
			erupting = false;
		}
	}

	private static void tick(MinecraftServer server) {
		if (TRAPS.isEmpty()) {
			return;
		}
		for (Iterator<Trap> it = TRAPS.iterator(); it.hasNext(); ) {
			Trap t = it.next();
			ServerPlayer owner = server.getPlayerList().getPlayer(t.owner());
			long now = t.level().getGameTime();
			if (owner == null || owner.level() != t.level() || now >= t.until()) {
				it.remove();
				continue;
			}
			List<LivingEntity> near = CombatArts.foes(t.level(), owner, new AABB(t.at(), t.at()).inflate(TRAP_TRIGGER, 1.0, TRAP_TRIGGER).move(0.0, 0.5, 0.0));
			if (near.isEmpty()) {
				continue;
			}
			it.remove();
			LivingEntity foe = near.getFirst();
			if (t.element().equals("fire")) {
				Spellcraft.strike(t.level(), owner, foe, "fire", true);
				stack(foe, owner, "jaymoskingdoms:fire_vulnerability");
			} else {
				hold(foe, owner, "wizards:frozen", FREEZE_TICKS);
				foe.setTicksFrozen(Math.max(foe.getTicksFrozen(), FREEZE_TICKS * 2));
			}
			Fx.blast(t.level(), foe.position().add(0.0, 0.3, 0.0), (float) TRAP_TRIGGER, Absorption.colour(t.element()));
		}
	}
}
