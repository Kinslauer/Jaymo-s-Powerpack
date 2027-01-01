package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Saves;
import com.jaymoskingdoms.fight.combat.Surprise;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Fifth-edition race traits on our own bloods (Andy's pick oo-races: "put their applicable bonuses on ours, so our system
 * fleshes out, no new heritages"; Otherworld Origins gave the idea only, the names, code and wording are ours). Each blood
 * gets only what it lacked; {@link #TRAITS} is the table, and the heritage card lists them ({@link #card}).
 * <ul>
 * <li><b>Stoneborn</b> (the dwarf): {@link Trait#HARDY} poison harms half as much; {@link Trait#BEARER} heavy armour never
 * slows them ({@code ClassPerks}).</li>
 * <li><b>Sylvan and Elven</b>: {@link Trait#FEY_WARD} a charm is saved against twice; {@link Trait#TRANCE} the need for
 * sleep builds at half the pace; {@link Trait#KEEN} an ambush never catches them off guard ({@link Surprise}).</li>
 * <li><b>Heartlander</b> (the halfling): {@link Trait#LUCKY_ESCAPE} a failed save is sometimes rolled again;
 * {@link Trait#BRAVE} fear is saved against twice. (The human's "a little of everything" is the Heartlander's free
 * points; the Emberborn's fire never hurts and the Dragonblood's breath and resistance exist, so those got nothing.)</li>
 * <li><b>Earthling</b> (the gnome): {@link Trait#MIND_WARD} charms, illusions and possession are saved against twice.</li>
 * <li><b>Orc</b> (the half-orc; a brood, so war-camp folk): {@link Trait#UNDYING} once a day they stand again at one
 * heart instead of dying; {@link Trait#SAVAGE} a critical blow lands half again as hard.</li>
 * </ul>
 * Works for players and for villagers of a blood alike ({@link VillagerHeritage#of}).
 */
public final class BloodTraits {
	/** Hardy: the share of poison's harm they take. */
	static final float HARDY_TAKEN = 0.5F;
	/** Trance: every this many ticks, this many ticks of the need for sleep are taken back (half the pace). */
	static final int TRANCE_EVERY = 40, TRANCE_BACK = 20;
	/** Lucky escape: the chance a failed save is rolled once again. */
	static final float LUCKY_ESCAPE = 0.25F;
	/** Undying: the wait before it comes again (a day, ticks) and the health they stand at (one heart). */
	static final long UNDYING_WAIT = 24000L;
	static final float UNDYING_HEALTH = 2.0F;
	/** Savage: how much harder a critical blow lands (a factor); one with no fall to make it critical is this likely to be one. */
	static final float SAVAGE_BLOW = 1.5F, SAVAGE_CHANCE = 0.1F;

	/** The traits; the lang key is {@code heritage.jaymoskingdoms.trait.<key>}. */
	public enum Trait {
		HARDY, BEARER, FEY_WARD, TRANCE, KEEN, LUCKY_ESCAPE, BRAVE, MIND_WARD, UNDYING, SAVAGE;

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	private static final Map<Heritage.Kind, Set<Trait>> TRAITS = new EnumMap<>(Heritage.Kind.class);

	static {
		TRAITS.put(Heritage.Kind.STONEBORN, EnumSet.of(Trait.HARDY, Trait.BEARER));
		TRAITS.put(Heritage.Kind.ELVEN, EnumSet.of(Trait.TRANCE, Trait.KEEN));
		TRAITS.put(Heritage.Kind.SYLVAN, EnumSet.of(Trait.FEY_WARD, Trait.TRANCE, Trait.KEEN));
		TRAITS.put(Heritage.Kind.HEARTLANDER, EnumSet.of(Trait.LUCKY_ESCAPE, Trait.BRAVE));
		TRAITS.put(Heritage.Kind.EARTHLING, EnumSet.of(Trait.MIND_WARD));
		TRAITS.put(Heritage.Kind.ORC, EnumSet.of(Trait.UNDYING, Trait.SAVAGE));
	}

	/** When each orc last stood up from death (game time). */
	private static final Map<UUID, Long> STOOD = new HashMap<>();

	private BloodTraits() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STOOD.clear());
		ServerTickEvents.END_SERVER_TICK.register(BloodTraits::tick);
		Surprise.addImmunity(who -> has(who, Trait.KEEN));
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !undying(entity, source));
	}

	/** Whether {@code who} (a player or a villager) is of a blood that has {@code trait}. */
	public static boolean has(Entity who, Trait trait) {
		Heritage.Kind kind = VillagerHeritage.of(who);
		Set<Trait> set = kind == null ? null : TRAITS.get(kind);
		return set != null && set.contains(trait);
	}

	/** The card lines for {@code kind}: one per trait. */
	public static List<Component> card(Heritage.Kind kind) {
		Set<Trait> set = TRAITS.get(kind);
		return set == null ? List.of() : set.stream().map(t -> (Component) Component.translatable("heritage.jaymoskingdoms.trait." + t.key())).toList();
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % TRANCE_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isAlive() && has(player, Trait.TRANCE)) {
				var stat = Stats.CUSTOM.get(Stats.TIME_SINCE_REST);
				int since = player.getStats().getValue(stat);
				if (since > 0) {
					player.getStats().setValue(player, stat, Math.max(0, since - TRANCE_BACK));
				}
			}
		}
	}

	/** {@code target} taking {@code amount} from {@code source}: poison harms the hardy less. */
	static float taken(LivingEntity target, DamageSource source, float amount) {
		if (source.is(DamageTypes.MAGIC) && source.getEntity() == null && target.hasEffect(MobEffects.POISON) && has(target, Trait.HARDY)) {
			return amount * HARDY_TAKEN;
		}
		return amount;
	}

	/** {@code attacker}'s melee blow of {@code amount}: a critical one lands harder for the savage. */
	static float savage(LivingEntity attacker, float amount) {
		if (!has(attacker, Trait.SAVAGE)) {
			return amount;
		}
		boolean falling = attacker.fallDistance > 0.0 && !attacker.onGround() && !attacker.onClimbable() && !attacker.isInWater()
			&& !attacker.hasEffect(MobEffects.BLINDNESS) && !attacker.isPassenger();
		boolean crit = attacker instanceof Player ? falling : falling || attacker.getRandom().nextFloat() < SAVAGE_CHANCE;
		return crit ? amount * SAVAGE_BLOW : amount;
	}

	/** Whether {@code entity} stands up again at one heart instead of dying (once a day). */
	private static boolean undying(LivingEntity entity, DamageSource source) {
		if (!has(entity, Trait.UNDYING) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		long now = level.getGameTime();
		Long last = STOOD.get(entity.getUUID());
		if (last != null && now - last < UNDYING_WAIT && now >= last) {
			return false;
		}
		STOOD.put(entity.getUUID(), now);
		entity.setHealth(UNDYING_HEALTH);
		Fx.ring(level, new net.minecraft.world.phys.Vec3(entity.getX(), entity.getY(0.5), entity.getZ()), 1.0F, 0x8C2A1E);
		level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.HOSTILE, 0.8F, 1.2F);
		return true;
	}

	/**
	 * {@code who}'s save of {@code kind}, with what their blood adds: a charm (the Sylvan), a charm, illusion or possession
	 * (the Earthling) or fear (the Heartlander) is rolled twice and either holding is a save; a Heartlander's failed save is
	 * rolled again now and then.
	 */
	public static boolean resist(LivingEntity who, Saves.Kind kind) {
		if (Saves.resist(who, kind)) {
			return true;
		}
		boolean twice = kind == Saves.Kind.CHARM && has(who, Trait.FEY_WARD)
			|| (kind == Saves.Kind.CHARM || kind == Saves.Kind.ILLUSION || kind == Saves.Kind.POSSESSION) && has(who, Trait.MIND_WARD)
			|| kind == Saves.Kind.FEAR && has(who, Trait.BRAVE);
		if (twice || has(who, Trait.LUCKY_ESCAPE) && who.getRandom().nextFloat() < LUCKY_ESCAPE) {
			return Saves.resist(who, kind);
		}
		return false;
	}
}
