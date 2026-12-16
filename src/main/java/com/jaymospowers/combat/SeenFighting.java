package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * <b>The fighters you've seen fight</b> (the Within, step 6): which kinds of enemy {@code player} has watched throw a blow
 * that landed, was blocked, parried, dodged or met by a stance ability (on them, or near them and in sight, as
 * {@link Learning#sees} judges it). A Within training dummy can fight like any kind on this list and no other; with none
 * picked it stands still.
 * <p>
 * A kind is a Kingdoms fighter's calling where it has one ({@code TrainingPartners.fighterKind}: a guard, a monk, a
 * barbarian, an orc...), else the creature's own kind (a zombie, a pillager). Each keeps how it fought at its best:
 * its fighting step, whether its blows come heavy (red), whether it feints, how hard it hit and how quick it was.
 */
public final class SeenFighting {
	/** A blow counts this hard at most (a dummy's blows are floored anyway). */
	static final float MOST_DAMAGE = 20.0F;
	/** Kingdoms fighter kinds are keyed with this before their calling. */
	public static final String KINGDOMS = "kingdoms:";

	/**
	 * How a kind fought, at its best seen: its fighting {@code skill} (0 green to 3 master), {@code heavy} blows that may come
	 * red, a {@code veteran} who feints, its {@code damage} a blow and its {@code speed}.
	 */
	public record Fighter(int skill, boolean heavy, boolean veteran, float damage, float speed) {
		public static final Codec<Fighter> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("skill").forGetter(Fighter::skill),
			Codec.BOOL.fieldOf("heavy").forGetter(Fighter::heavy),
			Codec.BOOL.fieldOf("veteran").forGetter(Fighter::veteran),
			Codec.FLOAT.fieldOf("damage").forGetter(Fighter::damage),
			Codec.FLOAT.fieldOf("speed").forGetter(Fighter::speed)
		).apply(i, Fighter::new));

		/** The better of this and {@code other}, field by field. */
		Fighter best(Fighter other) {
			return new Fighter(Math.max(skill, other.skill), heavy || other.heavy, veteran || other.veteran, Math.max(damage, other.damage),
				Math.max(speed, other.speed));
		}
	}

	/** The kinds {@code player} has seen fight, by key. Saved, kept through death (reincarnation clears it). */
	public static final AttachmentType<Map<String, Fighter>> SEEN = AttachmentRegistry.create(JaymosPowers.id("fighters_seen"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Fighter.CODEC)).copyOnDeath());

	private SeenFighting() {
	}

	public static void init() {
		// a blow that lands, from anything that isn't a player
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (source.getEntity() instanceof Mob doer && source.getDirectEntity() == doer) {
				watched(doer, entity);
			}
		});
		// a blow met by a stance ability (parries and dodges come through Learning#stopped)
		StanceAbility.MET.register((player, attacker, ability) -> stopped(player, attacker));
	}

	/** (Learning) {@code attacker}'s blow at {@code defender} was blocked, parried, dodged or met: it was seen fighting. */
	static void stopped(LivingEntity defender, @Nullable Entity attacker) {
		if (attacker instanceof Mob doer) {
			watched(doer, defender);
		}
	}

	/** {@code doer} threw a blow at {@code on}: everyone who saw it has seen its kind fight. */
	static void watched(Mob doer, @Nullable LivingEntity on) {
		// (the Within's opponents are drawn out of you: nobody learns a kind from them)
		if (!(doer.level() instanceof ServerLevel level) || level.players().isEmpty() || com.jaymospowers.core.within.WithinFoes.isFoe(doer)) {
			return;
		}
		String kind = null;
		Fighter how = null;
		for (ServerPlayer player : level.players()) {
			if (!Learning.sees(player, doer, on)) {
				continue;
			}
			if (kind == null) {
				kind = kind(doer);
				if (!fighter(doer, kind)) {
					// (a bee, a goat: not an enemy kind, nobody's calling, and not after a player)
					return;
				}
				how = profile(doer);
			}
			Map<String, Fighter> seen = player.getAttached(SEEN);
			Fighter had = seen == null ? null : seen.get(kind);
			Fighter now = had == null ? how : had.best(how);
			if (!now.equals(had)) {
				Map<String, Fighter> next = seen == null ? new HashMap<>() : new HashMap<>(seen);
				next.put(kind, now);
				player.setAttached(SEEN, next);
			}
		}
	}

	/** Whether {@code doer}, of {@code kind}, fights as an enemy might: a monster, a Kingdoms calling, or one set on a player. */
	private static boolean fighter(Mob doer, String kind) {
		return doer instanceof Enemy || kind.startsWith(KINGDOMS) || doer.getTarget() instanceof Player;
	}

	/** {@code doer}'s kind: its Kingdoms calling, or its creature kind. */
	public static String kind(Mob doer) {
		Object calling = KingdomsCompat.call("TrainingPartners", "fighterKind", new Class<?>[] {Entity.class}, null, doer);
		if (calling instanceof String s && !s.isEmpty()) {
			return KINGDOMS + s;
		}
		return BuiltInRegistries.ENTITY_TYPE.getKey(doer.getType()).toString();
	}

	/** How {@code doer} fights. */
	static Fighter profile(Mob doer) {
		Object step = KingdomsCompat.call("FightSkill", "step", new Class<?>[] {Entity.class}, -1, doer);
		boolean veteran = GuardStances.veteran(doer);
		int skill = step instanceof Integer i && i >= 0 ? i : veteran ? 1 : 0;
		float damage = doer.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? (float)doer.getAttributeValue(Attributes.ATTACK_DAMAGE) : 2.0F;
		float speed = doer.getAttributes().hasAttribute(Attributes.MOVEMENT_SPEED) ? (float)doer.getAttributeValue(Attributes.MOVEMENT_SPEED) : 0.25F;
		return new Fighter(Mth.clamp(skill, 0, 3), AttackTells.heavy(doer), veteran, Mth.clamp(damage, 0.5F, MOST_DAMAGE), speed);
	}

	/** The kinds {@code player} has seen fight (none: empty). */
	public static Map<String, Fighter> seen(ServerPlayer player) {
		Map<String, Fighter> seen = player.getAttached(SEEN);
		return seen == null ? Map.of() : seen;
	}

	/** A kind's name, to show: its Kingdoms calling's, or its creature kind's. */
	public static Component name(String kind) {
		if (kind.startsWith(KINGDOMS)) {
			String calling = kind.substring(KINGDOMS.length());
			return Component.translatableWithFallback("within.jaymospowers.fighter." + calling, calling);
		}
		Identifier key = Identifier.tryParse(kind);
		EntityType<?> type = key == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(key).orElse(null);
		return type == null ? Component.literal(kind) : type.getDescription();
	}
}
