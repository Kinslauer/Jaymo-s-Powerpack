package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Fanfare;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Mana;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.jspecify.annotations.Nullable;

/**
 * Attributes that grow with use. Each attribute has a practice bar filled by its own work: Might by blows landed, Agility
 * by sprinting and jumping, Finesse by clean hits and head shots, Endurance by distance travelled (twice over with a full
 * pack), Grit by blows taken, Wits by any pillar's experience, Presence by talk that works ({@link #talked}), Arcana (the
 * attuned only) by spending mana. Each full bar is one free point in that attribute, on top of the points from levels,
 * counted in {@link Stats#total} so the world tier's cap still holds. Every {@link #MILESTONE} points in an attribute
 * (25, 50, 75, 100) unlocks a small passive of that attribute ({@link #PASSIVES}).
 *
 * <p>Practice lives in its own attachment, not in the skill tree's ranks: a respec or Redistribute gives back only points
 * that were spent, so practiced points are neither refunded nor re-earned, and can't be farmed by respeccing (the same as
 * Might trained in the weights, {@link Stats#TRAINED_MIGHT}).
 */
public final class AttributePractice {
	/** Practice for the first free point; the next costs this much more each time (the nth costs {@code POINT_COST * n}). */
	static final int POINT_COST = 1200;
	/** Most free points practice gives in any one attribute. */
	public static final int MAX_POINTS = 10;
	/** Points in an attribute between passives. */
	public static final int MILESTONE = 25;
	/** Passives per attribute (25, 50, 75, 100). */
	public static final int UNLOCKS = Stats.MAX / MILESTONE;

	/** Might: practice per blow landed. */
	static final int MIGHT_BLOW = 3;
	/** Finesse: per blow that wasn't blocked, and per arrow in the head. */
	static final int FINESSE_CLEAN = 2, FINESSE_HEAD = 10;
	/** Grit: per blow taken, and per blow taken on a shield. */
	static final int GRIT_TAKEN = 3, GRIT_BLOCKED = 1;
	/** Agility: per jump, and per this many blocks sprinted. */
	static final int AGILITY_JUMP = 2, AGILITY_SPRINT_BLOCKS = 4;
	/** Endurance: per this many blocks travelled on foot or swimming, times {@link #PACK_FACTOR} with {@link #HEAVY_SLOTS} filled. */
	static final int ENDURANCE_BLOCKS = 5, PACK_FACTOR = 2, HEAVY_SLOTS = 27;
	/** Presence: per talk that worked. */
	static final int PRESENCE_TALK = 8;
	/** Wits: per skill experience gained, at most this per gain. */
	static final double WITS_PER_XP = 0.25;
	static final int WITS_MOST = 4;
	/** Arcana: per mana spent. */
	static final double ARCANA_PER_MANA = 0.5;
	/** An arrow this far below the eyes or higher is a head shot. */
	static final double HEAD_BELOW_EYES = 0.35;
	/** The colour of a point's fanfare. */
	static final int COLOR = 0x8FD694;

	/** Passives' sizes: Presence's talk chance (twice), orders' reach, warmth; Arcana's regen (twice) and mana (twice); Wits' experience (twice). */
	static final float PRESENCE_TALK_BONUS = 0.03F, PRESENCE_ORDERS = 0.1F, PRESENCE_WARM = 0.1F;
	static final float ARCANA_REGEN = 0.25F, ARCANA_MANA = 10.0F;
	static final float WITS_XP = 0.05F;

	/** A passive: a modifier on an attribute, or (attribute null) one a class of this mod reads from {@link #has}. */
	record Passive(@Nullable Holder<Attribute> attribute, double amount, AttributeModifier.Operation op) {
	}

	private static Passive on(Holder<Attribute> attribute, double amount, AttributeModifier.Operation op) {
		return new Passive(attribute, amount, op);
	}

	private static final Passive CODE = new Passive(null, 0.0, AttributeModifier.Operation.ADD_VALUE);
	private static final AttributeModifier.Operation ADD = AttributeModifier.Operation.ADD_VALUE;
	private static final AttributeModifier.Operation BASE = AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
	private static final AttributeModifier.Operation TOTAL = AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;

	/** Per attribute, its four passives (at 25, 50, 75, 100). Names and numbers are in the lang part. */
	static final Map<Stats.Stat, Passive[]> PASSIVES = Map.of(
		Stats.Stat.MIGHT, new Passive[] {on(Attributes.ATTACK_KNOCKBACK, 0.4, ADD), on(Attributes.SWEEPING_DAMAGE_RATIO, 0.25, ADD),
			on(Attributes.BLOCK_BREAK_SPEED, 0.15, TOTAL), on(Attributes.ATTACK_KNOCKBACK, 0.6, ADD)},
		Stats.Stat.AGILITY, new Passive[] {on(Attributes.JUMP_STRENGTH, 0.1, BASE), on(Attributes.SAFE_FALL_DISTANCE, 1.0, ADD),
			on(Attributes.STEP_HEIGHT, 0.4, ADD), on(Attributes.JUMP_STRENGTH, 0.1, BASE)},
		Stats.Stat.FINESSE, new Passive[] {on(Attributes.ENTITY_INTERACTION_RANGE, 0.25, ADD), on(Attributes.SNEAKING_SPEED, 0.2, ADD),
			on(Attributes.BLOCK_INTERACTION_RANGE, 0.5, ADD), on(Attributes.ENTITY_INTERACTION_RANGE, 0.25, ADD)},
		Stats.Stat.ENDURANCE, new Passive[] {on(Attributes.MOVEMENT_EFFICIENCY, 0.3, ADD), on(Attributes.OXYGEN_BONUS, 1.0, ADD),
			on(Attributes.WATER_MOVEMENT_EFFICIENCY, 0.3, ADD), on(Attributes.OXYGEN_BONUS, 1.0, ADD)},
		Stats.Stat.GRIT, new Passive[] {on(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 0.3, ADD), on(Attributes.ARMOR_TOUGHNESS, 1.0, ADD),
			on(Attributes.BURNING_TIME, -0.3, ADD), on(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 0.3, ADD)},
		Stats.Stat.WITS, new Passive[] {on(Attributes.LUCK, 0.5, ADD), CODE, on(Attributes.LUCK, 0.5, ADD), CODE},
		Stats.Stat.PRESENCE, new Passive[] {CODE, CODE, CODE, CODE},
		Stats.Stat.ARCANA, new Passive[] {CODE, CODE, CODE, CODE});

	/**
	 * Practice so far: the first {@code Stat.values().length} numbers are each attribute's practice (by ordinal), the next the
	 * milestones already announced; empty before the first sample. Saved, kept through death, synced to its player.
	 */
	public static final AttachmentType<List<Integer>> PRACTICE = AttachmentRegistry.create(JaymosKingdoms.id("attribute_practice"),
		builder -> builder.persistent(Codec.INT.listOf()).copyOnDeath()
			.syncWith(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.targetOnly()));

	/** What was last seen of a player's counters: jumps, cm walked, cm sprinted, cm swum, and the fractions of practice not yet whole. */
	private static final Map<UUID, double[]> SEEN = new HashMap<>();

	private AttributePractice() {
	}

	/** Practice waits for the night's sleep ({@link Slept}), about the first free point's worth of each attribute a day. */
	private static final String WAITS = "attribute";
	static final float A_DAY = 1200.0F;

	public static void register() {
		Slept.kind(WAITS, A_DAY, true, (player, due) -> {
			for (Stats.Stat stat : Stats.Stat.values()) {
				if (stat.key().equals(due.getKey())) {
					grow(player, stat, Math.round(due.getValue()));
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register(AttributePractice::damaged);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				for (ServerPlayer player : server.getPlayerList().getPlayers()) {
					if (player.isAlive() && !player.isSpectator()) {
						sample(player);
					}
				}
			}
		});
	}

	// ---- reading -----------------------------------------------------------------------------------------------

	/** {@code stat}'s practice so far. */
	public static int xp(Player player, Stats.Stat stat) {
		List<Integer> all = player.getAttachedOrElse(PRACTICE, List.of());
		return stat.ordinal() < all.size() ? all.get(stat.ordinal()) : 0;
	}

	/** Practice in {@code stat} waiting for {@code player}'s next night's sleep. */
	public static int waiting(Player player, Stats.Stat stat) {
		return (int)Slept.waiting(player, WAITS, stat.key());
	}

	/** Practice that makes {@code n} free points. */
	static int cumulative(int n) {
		return POINT_COST * n * (n + 1) / 2;
	}

	/** Free points {@code xp} of practice has made. */
	public static int pointsFor(int xp) {
		int n = 0;
		while (n < MAX_POINTS && xp >= cumulative(n + 1)) {
			n++;
		}
		return n;
	}

	/** Free points practice gives {@code player} in {@code stat} (before the tier's cap). */
	public static int points(Player player, Stats.Stat stat) {
		return pointsFor(xp(player, stat));
	}

	/** How far the next free point in {@code stat} has come, 0 to 1 (1 at the most practice gives). */
	public static float progress(Player player, Stats.Stat stat) {
		int xp = xp(player, stat), n = pointsFor(xp);
		return n >= MAX_POINTS ? 1.0F : (xp - cumulative(n)) / (float)(POINT_COST * (n + 1));
	}

	/** Whether {@code player} has {@code stat}'s {@code n}th passive (1 to {@link #UNLOCKS}). */
	public static boolean has(Player player, Stats.Stat stat, int n) {
		return Stats.value(player, stat) >= n * MILESTONE;
	}

	// ---- earning -----------------------------------------------------------------------------------------------

	/** Adds {@code amount} of practice to {@code stat}, for the night. */
	static void add(ServerPlayer player, Stats.Stat stat, double amount, double[] fraction, int slot) {
		if (amount <= 0.0 || player.isSpectator()) {
			return;
		}
		double whole = amount + (fraction == null ? 0.0 : fraction[slot]);
		int give = (int)whole;
		if (fraction != null) {
			fraction[slot] = whole - give;
		}
		if (give > 0) {
			add(player, stat, give);
		}
	}

	/** Adds {@code amount} whole practice to {@code stat}, with the next night's sleep. */
	static void add(ServerPlayer player, Stats.Stat stat, int amount) {
		if (amount <= 0 || (stat == Stats.Stat.ARCANA && !Mana.hasMana(player))) {
			return;
		}
		// nothing to gain once the attribute is at the tier's cap: the bar waits
		if (Stats.total(player, Skills.of(player), stat) >= Stats.cap(player) || xp(player, stat) >= cumulative(MAX_POINTS)) {
			return;
		}
		Slept.bank(player, WAITS, stat.key(), amount);
	}

	/** Slept on: {@code amount} into {@code stat}'s bar; a point made goes on at once, with the small fanfare. */
	private static void grow(ServerPlayer player, Stats.Stat stat, int amount) {
		List<Integer> all = lists(player);
		int before = all.get(stat.ordinal());
		int after = Math.min(cumulative(MAX_POINTS), before + amount);
		if (after == before) {
			return;
		}
		all.set(stat.ordinal(), after);
		player.setAttached(PRACTICE, List.copyOf(all));
		if (pointsFor(after) > pointsFor(before)) {
			Stats.attributes(player);
			Fanfare.fanfare(player, Component.translatable("message.jaymoskingdoms.practice.point", Component.translatable("stat.jaymoskingdoms." + stat.key())),
				Component.translatable("message.jaymoskingdoms.stats.trained_might.value", Stats.value(player, stat), Stats.MAX), null, COLOR, Fanfare.MINOR);
		}
	}

	/** A talk of {@code player}'s worked (persuading, lying, haggling): Presence. */
	public static void talked(ServerPlayer player) {
		add(player, Stats.Stat.PRESENCE, PRESENCE_TALK);
	}

	/** {@code amount} of pillar experience came to {@code player}: Wits. */
	static void learned(ServerPlayer player, int amount) {
		add(player, Stats.Stat.WITS, Math.min(WITS_MOST, Math.max(1, (int)Math.round(amount * WITS_PER_XP))));
	}

	/** {@code mana} was spent by {@code player}: Arcana. */
	public static void spentMana(ServerPlayer player, float mana) {
		add(player, Stats.Stat.ARCANA, mana * ARCANA_PER_MANA, null, 0);
	}

	private static void damaged(LivingEntity entity, net.minecraft.world.damagesource.DamageSource source, float base, float taken, boolean blocked) {
		if (entity instanceof ServerPlayer hurt && source.getEntity() != null && source.getEntity() != hurt) {
			if (taken > 0.0F) {
				add(hurt, Stats.Stat.GRIT, GRIT_TAKEN);
			} else if (blocked && base > 0.0F) {
				add(hurt, Stats.Stat.GRIT, GRIT_BLOCKED);
			}
		}
		if (source.getEntity() instanceof ServerPlayer hitter && entity != hitter && taken > 0.0F) {
			if (source.getDirectEntity() == hitter) {
				add(hitter, Stats.Stat.MIGHT, MIGHT_BLOW);
				if (!blocked) {
					add(hitter, Stats.Stat.FINESSE, FINESSE_CLEAN);
				}
			} else if (source.getDirectEntity() instanceof AbstractArrow arrow
				&& arrow.getY() + arrow.getBbHeight() * 0.5 >= entity.getEyeY() - HEAD_BELOW_EYES) {
				add(hitter, Stats.Stat.FINESSE, FINESSE_HEAD);
			}
		}
	}

	/** Once a second: Agility and Endurance from what {@code player} has done since, and any new passive announced. */
	private static void sample(ServerPlayer player) {
		var stats = player.getStats();
		double jump = stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.JUMP));
		double walk = stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.WALK_ONE_CM));
		double sprint = stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.SPRINT_ONE_CM));
		double swim = stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.SWIM_ONE_CM));
		double[] seen = SEEN.get(player.getUUID());
		if (seen == null) {
			SEEN.put(player.getUUID(), new double[] {jump, walk, sprint, swim, 0.0, 0.0});
		} else {
			// (a reset or a huge jump in the counters, such as a stats import, earns nothing)
			double jumps = Math.clamp(jump - seen[0], 0.0, 10.0);
			double onFoot = Math.clamp(walk - seen[1], 0.0, 5000.0) + Math.clamp(sprint - seen[2], 0.0, 5000.0) + Math.clamp(swim - seen[3], 0.0, 5000.0);
			double sprinted = Math.clamp(sprint - seen[2], 0.0, 5000.0);
			seen[0] = jump;
			seen[1] = walk;
			seen[2] = sprint;
			seen[3] = swim;
			add(player, Stats.Stat.AGILITY, jumps * AGILITY_JUMP + sprinted / 100.0 / AGILITY_SPRINT_BLOCKS, seen, 4);
			add(player, Stats.Stat.ENDURANCE, onFoot / 100.0 / ENDURANCE_BLOCKS * (packed(player) ? PACK_FACTOR : 1), seen, 5);
		}
		announce(player);
	}

	/** Whether {@code player}'s pack is full enough to be a load. */
	private static boolean packed(ServerPlayer player) {
		int full = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (!player.getInventory().getItem(i).isEmpty()) {
				full++;
			}
		}
		return full >= HEAVY_SLOTS;
	}

	/** This player's list, grown to hold a practice and a milestone seen per attribute. */
	private static List<Integer> lists(Player player) {
		List<Integer> all = new ArrayList<>(player.getAttachedOrElse(PRACTICE, List.of()));
		while (all.size() < Stats.Stat.values().length * 2) {
			all.add(0);
		}
		return all;
	}

	/** Announces a passive reached since the last look (the way a pillar's milestone is: title, line in chat, sparks). Silent the first time. */
	private static void announce(ServerPlayer player) {
		boolean first = player.getAttachedOrElse(PRACTICE, List.of()).isEmpty();
		List<Integer> all = lists(player);
		boolean changed = first;
		int n = Stats.Stat.values().length;
		for (Stats.Stat stat : Stats.Stat.values()) {
			if (!Stats.shown(player, stat) || PASSIVES.get(stat) == null) {
				continue;
			}
			int now = Math.min(UNLOCKS, Stats.value(player, stat) / MILESTONE), seen = all.get(n + stat.ordinal());
			if (now > seen) {
				all.set(n + stat.ordinal(), now);
				changed = true;
				if (!first) {
					Component name = Component.translatable("stat.jaymoskingdoms." + stat.key());
					Fanfare.fanfare(player, Component.translatable("message.jaymoskingdoms.practice.unlock", name),
						Component.translatable("message.jaymoskingdoms.stats.trained_might.value", now * MILESTONE, Stats.MAX),
						Component.translatable("message.jaymoskingdoms.practice.unlock.chat", name, now * MILESTONE,
							Component.translatable("stat.jaymoskingdoms." + stat.key() + ".unlock." + now)), COLOR, Fanfare.MAJOR);
				}
			}
		}
		if (changed) {
			player.setAttached(PRACTICE, List.copyOf(all));
		}
	}

	// ---- passives ----------------------------------------------------------------------------------------------

	/** Puts the attribute passives {@code player} has earned on them, and takes off those they haven't. Called from {@link Stats#attributes}. */
	static void passives(ServerPlayer player) {
		for (Map.Entry<Stats.Stat, Passive[]> e : PASSIVES.entrySet()) {
			int value = Stats.value(player, e.getKey());
			Passive[] list = e.getValue();
			for (int i = 0; i < list.length; i++) {
				if (list[i].attribute() != null) {
					Skills.modifier(player, list[i].attribute(), "milestone_" + e.getKey().key() + "_" + (i + 1), value >= (i + 1) * MILESTONE ? list[i].amount() : 0.0,
						list[i].op());
				}
			}
		}
	}

	/** Wits' passives: this much more skill experience (a share). */
	static float witsXp(Player player) {
		return (has(player, Stats.Stat.WITS, 2) ? WITS_XP : 0.0F) + (has(player, Stats.Stat.WITS, 4) ? WITS_XP : 0.0F);
	}

	/** Presence's passives: this much more chance in talk (a share of one). */
	static float presenceTalk(Player player) {
		return (has(player, Stats.Stat.PRESENCE, 1) ? PRESENCE_TALK_BONUS : 0.0F) + (has(player, Stats.Stat.PRESENCE, 4) ? PRESENCE_TALK_BONUS : 0.0F);
	}

	/** Presence's second passive: orders carry this much further (a share). */
	static float presenceOrders(Player player) {
		return has(player, Stats.Stat.PRESENCE, 2) ? PRESENCE_ORDERS : 0.0F;
	}

	/** Presence's third passive: strangers warm this much faster (a share). */
	static float presenceWarm(Player player) {
		return has(player, Stats.Stat.PRESENCE, 3) ? PRESENCE_WARM : 0.0F;
	}

	/** Arcana's first and third passives: this much mana back per second more. */
	public static float arcanaRegen(Player player) {
		return (has(player, Stats.Stat.ARCANA, 1) ? ARCANA_REGEN : 0.0F) + (has(player, Stats.Stat.ARCANA, 3) ? ARCANA_REGEN : 0.0F);
	}

	/** Arcana's second and fourth passives: this much more mana held. */
	public static float arcanaMana(Player player) {
		return (has(player, Stats.Stat.ARCANA, 2) ? ARCANA_MANA : 0.0F) + (has(player, Stats.Stat.ARCANA, 4) ? ARCANA_MANA : 0.0F);
	}
}
