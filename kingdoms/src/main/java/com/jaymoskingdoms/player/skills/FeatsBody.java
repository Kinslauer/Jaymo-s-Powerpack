package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.SkyFolk;
import com.jaymoskingdoms.player.skills.Feats.Feat;
import com.jaymoskingdoms.fight.combat.Saves;
import com.jaymoskingdoms.fight.combat.Surprise;
import com.jaymoskingdoms.fight.stealth.Notice;
import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The feats that change how a body copes (see {@link Feats}):
 * <ul>
 * <li><b>Alert</b>: never surprised ({@link Surprise#addImmunity}: no frozen heartbeat from an ambush).</li>
 * <li><b>Lucky</b>: {@link #LUCKY_PER_DAY} sparks a day, spent like a held spark ({@link Sparks#rescue}: a failed lock pick or a lost nerve turns).</li>
 * <li><b>Mobile</b>: {@link #MOBILE_SPEED} faster afoot, and breaking off from a foe costs no free blow ({@link Opportunity}).</li>
 * <li><b>Tough</b>: {@link #TOUGH_BASE} more health and {@link #TOUGH_PER_LEVEL} more for each knowledge level ({@link Feats#attributes}).</li>
 * <li><b>Skulker</b>: mobs see you from {@link #SKULKER_DIM} of the distance in dim light and {@link #SKULKER_SNEAK} when you sneak ({@link Senses#factor}).</li>
 * <li><b>Observant</b>: {@link #OBSERVANT_NOTICE} more chance a second of noticing ({@link Notice}), and liars' tells seen sooner ({@link Liars#sharp}).</li>
 * <li><b>Dungeon Delver</b>: {@link #DELVER_NOTICE} more chance to notice, and traps (pressure plates, dispensers and droppers, trapped chests,
 * tripwire hooks) within {@link #DELVER_RANGE} blocks give themselves away; the blow of a trap (an arrow from a dispenser, a blast with
 * no hand behind it, a stalagmite, a falling block) lands at {@link #DELVER_TRAP_LEFT} of its strength.</li>
 * </ul>
 */
public final class FeatsBody {
	/** Tough: health points, and more per knowledge level. */
	static final double TOUGH_BASE = 4.0, TOUGH_PER_LEVEL = 1.0;
	/** Mobile: a share more speed. */
	static final double MOBILE_SPEED = 0.12;
	/** Lucky: sparks a day. */
	static final int LUCKY_PER_DAY = 3;
	/** Skulker: the share of a mob's range left in dim light (light under half), and when sneaking. */
	static final double SKULKER_DIM = 0.55, SKULKER_SNEAK = 0.8;
	/** Observant and Dungeon Delver: the extra chance a second of noticing; Observant's extra sight of a liar's tell. */
	static final float OBSERVANT_NOTICE = 0.25F, OBSERVANT_SHARP = 0.15F, DELVER_NOTICE = 0.3F;
	/** Dungeon Delver: how far (blocks) traps give themselves away, and the share of a trap's blow that lands. */
	static final int DELVER_RANGE = 8;
	static final float DELVER_TRAP_LEFT = 0.5F;

	/** Resilient: the share added to every save. Keen Mind: to charm and illusion saves. */
	static final float RESILIENT_SAVES = 0.12F, KEEN_SAVES = 0.25F;
	/** Grappler: the share added to saves against nets, grabs and holds. War Caster: to the save that keeps a held spell. */
	static final float GRAPPLER_SAVES = 0.2F, CASTER_SAVES = 0.2F;
	/** Durable: health points more in the Catch Breath reserve, and in what one minute heals. */
	public static final float DURABLE_RESERVE = 8.0F, DURABLE_DIE = 2.0F;
	/** Athlete: share more jump, blocks more safe fall, more water movement efficiency, more terrain movement efficiency. */
	static final double ATHLETE_JUMP = 0.2, ATHLETE_FALL = 2.0, ATHLETE_WATER = 0.3, ATHLETE_TERRAIN = 0.5;
	/** Heavy Armor Master: the share of heavy armour's weight that is left. */
	static final double HEAVY_WEIGHT_LEFT = 0.5;
	/** Keen Mind: how still (blocks a tick) a crouching body is to read its heading and the hour, and how often it is told (ticks). */
	static final double KEEN_STILL = 0.01;
	static final int KEEN_EVERY = 40;

	/** The day and the sparks used that day, as day * 10 + used. Saved. */
	private static final AttachmentType<Long> LUCK = AttachmentRegistry.create(JaymosKingdoms.id("feat_luck"), b -> b.persistent(Codec.LONG));

	private FeatsBody() {
	}

	/** Skybound: in the Aether a body has this much more room to fall and this share of a shove's push left off. */
	static final double SKYBOUND_FALL = 12.0, SKYBOUND_STEADY = 0.4;
	/** Lucky's second chance: the odds a killing blow leaves {@link #SECOND_CHANCE_HEALTH} health instead, and the ticks before it can again. */
	static final float SECOND_CHANCE_ODDS = 0.2F;
	static final float SECOND_CHANCE_HEALTH = 4.0F;
	static final long SECOND_CHANCE_GAP = 24000L * 3L;
	/** The game time of a Lucky player's last second chance. Saved. */
	private static final AttachmentType<Long> SECOND_CHANCE = AttachmentRegistry.create(JaymosKingdoms.id("feat_second_chance"), b -> b.persistent(Codec.LONG));

	public static void register() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				for (ServerPlayer p : server.getPlayerList().getPlayers()) {
					boolean sky = Feats.has(p, Feat.SKYBOUND) && SkyFolk.in(p);
					Skills.modifier(p, net.minecraft.world.entity.ai.attributes.Attributes.SAFE_FALL_DISTANCE, "feat_skybound", sky ? SKYBOUND_FALL : 0.0,
						net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE);
					Skills.modifier(p, net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE, "feat_skybound", sky ? SKYBOUND_STEADY : 0.0,
						net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE);
				}
			}
		});
		// Lucky: now and then a blow that would kill leaves a sliver of health instead
		net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (!(entity instanceof ServerPlayer p) || !Feats.has(p, Feat.LUCKY)) {
				return true;
			}
			long now = p.level().getGameTime();
			long last = p.getAttachedOrElse(SECOND_CHANCE, -SECOND_CHANCE_GAP);
			if (now - last < SECOND_CHANCE_GAP && now >= last || p.getRandom().nextFloat() >= SECOND_CHANCE_ODDS) {
				return true;
			}
			p.setAttached(SECOND_CHANCE, now);
			p.setHealth(SECOND_CHANCE_HEALTH);
			p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.6F, 1.4F);
			Fx.burst(p.level(), p.getX(), p.getY(1.2), p.getZ(), Sparks.COLOR, 0.8F, 20, 0.4, 0.5, 0.4);
			return false;
		});
		Surprise.addImmunity(who -> who instanceof ServerPlayer p && Feats.has(p, Feat.ALERT));
		Notice.add(FeatsBody::traps);
	}

	/** The feats that work through attributes, set (or taken off) as the body stands now: Athlete, Heavy Armor Master. */
	static void carry(ServerPlayer p) {
		boolean athlete = Feats.has(p, Feat.ATHLETE);
		Skills.modifier(p, Attributes.JUMP_STRENGTH, "feat_athlete", athlete ? ATHLETE_JUMP : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		Skills.modifier(p, Attributes.SAFE_FALL_DISTANCE, "feat_athlete", athlete ? ATHLETE_FALL : 0.0, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(p, Attributes.WATER_MOVEMENT_EFFICIENCY, "feat_athlete", athlete ? ATHLETE_WATER : 0.0, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(p, Attributes.MOVEMENT_EFFICIENCY, "feat_athlete", athlete ? ATHLETE_TERRAIN : 0.0, AttributeModifier.Operation.ADD_VALUE);
		double lighter = 0.0;
		if (Feats.has(p, Feat.HEAVY_ARMOR_MASTER)) {
			lighter = ClassPerks.HEAVY_ARMOR_SLOW * heavyPieces(p) * (1.0 - HEAVY_WEIGHT_LEFT);
		}
		Skills.modifier(p, Attributes.MOVEMENT_SPEED, "feat_heavy_armor", lighter, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		if (Feats.has(p, Feat.KEEN_MIND) && p.isCrouching() && p.tickCount % KEEN_EVERY < 20 && p.getDeltaMovement().horizontalDistanceSqr() < KEEN_STILL * KEEN_STILL) {
			long t = (p.level().getOverworldClockTime() + 6000L) % 24000L;
			String hour = String.format("%d:%02d", t / 1000L, t % 1000L * 60L / 1000L);
			p.sendOverlayMessage(Component.translatable(p.level().dimension() == net.minecraft.world.level.Level.OVERWORLD ? "message.jaymoskingdoms.feat.keen_mind"
				: "message.jaymoskingdoms.feat.keen_mind.heading", Component.translatable("direction.jaymoskingdoms." + p.getDirection().getName()), hour));
		}
	}

	/** How many pieces of heavy armour {@code p} wears. */
	static int heavyPieces(Player p) {
		int n = 0;
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			if (p.getItemBySlot(slot).is(ClassPerks.HEAVY_ARMOR)) {
				n++;
			}
		}
		return n;
	}

	/** What Resilient, Keen Mind, Grappler and War Caster add to {@code who}'s save of {@code kind}. */
	public static float saves(LivingEntity who, Saves.Kind kind) {
		if (!(who instanceof ServerPlayer p)) {
			return 0.0F;
		}
		return (Feats.has(p, Feat.RESILIENT) ? RESILIENT_SAVES : 0.0F)
			+ (Feats.has(p, Feat.KEEN_MIND) && (kind == Saves.Kind.CHARM || kind == Saves.Kind.ILLUSION) ? KEEN_SAVES : 0.0F)
			+ (Feats.has(p, Feat.GRAPPLER) && (kind == Saves.Kind.GRAB || kind == Saves.Kind.HOLD) ? GRAPPLER_SAVES : 0.0F)
			+ (Feats.has(p, Feat.WAR_CASTER) && kind == Saves.Kind.FOCUS ? CASTER_SAVES : 0.0F);
	}

	/** A Lucky player's spark for a failure just met: spent from today's three, with light and sound. */
	static boolean luck(ServerPlayer player) {
		if (!Feats.has(player, Feat.LUCKY)) {
			return false;
		}
		long day = player.level().getGameTime() / 24000L;
		long state = player.getAttachedOrElse(LUCK, -1L);
		long used = state / 10 == day ? state % 10 : 0;
		if (used >= LUCKY_PER_DAY) {
			return false;
		}
		player.setAttached(LUCK, day * 10 + used + 1);
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 0.9F);
		Fx.burst(level, player.getX(), player.getY(1.2), player.getZ(), Sparks.COLOR, 0.5F, 8, 0.3, 0.4, 0.3);
		return true;
	}

	/** What Observant and Dungeon Delver add to the chance a second of noticing. */
	public static float noticing(ServerPlayer player) {
		return (Feats.has(player, Feat.OBSERVANT) ? OBSERVANT_NOTICE : 0.0F) + (Feats.has(player, Feat.DUNGEON_DELVER) ? DELVER_NOTICE : 0.0F);
	}

	/** What Observant adds to the chance of seeing a liar's tell. */
	public static float sharper(ServerPlayer player) {
		return Feats.has(player, Feat.OBSERVANT) ? OBSERVANT_SHARP : 0.0F;
	}

	/** The factor Skulker puts on how far a mob sees {@code player}, given the light at their eyes (0 to 1). */
	public static double sight(ServerPlayer player, double light) {
		if (!Feats.has(player, Feat.SKULKER)) {
			return 1.0;
		}
		double f = light < 0.5 ? SKULKER_DIM : 1.0;
		return player.isCrouching() ? f * SKULKER_SNEAK : f;
	}

	/** Whether {@code mover} breaks off from a foe without a free blow (Mobile). */
	public static boolean slipsAway(LivingEntity mover) {
		return mover instanceof ServerPlayer p && Feats.has(p, Feat.MOBILE);
	}

	/** Dungeon Delver's eyes: the traps near. */
	private static void traps(ServerPlayer player, List<Notice.Spot> into) {
		if (!Feats.has(player, Feat.DUNGEON_DELVER)) {
			return;
		}
		ServerLevel level = player.level();
		BlockPos at = player.blockPosition();
		if (!Loaded.made(level, at.offset(-DELVER_RANGE, 0, -DELVER_RANGE), at.offset(DELVER_RANGE, 0, DELVER_RANGE))) {
			return;
		}
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-DELVER_RANGE, -2, -DELVER_RANGE), at.offset(DELVER_RANGE, 2, DELVER_RANGE))) {
			var state = level.getBlockState(p);
			if (state.is(BlockTags.PRESSURE_PLATES) || state.is(Blocks.DISPENSER) || state.is(Blocks.DROPPER) || state.is(Blocks.TRAPPED_CHEST)
				|| state.is(Blocks.TRIPWIRE_HOOK)) {
				into.add(new Notice.Spot(p.asLong() ^ 0xDE17L << 40, Vec3.atCenterOf(p), SoundEvents.TRIPWIRE_CLICK_ON));
			}
		}
	}

	/** A trap's blow on a Dungeon Delver lands softer. */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (!(target instanceof ServerPlayer p) || !Feats.has(p, Feat.DUNGEON_DELVER) || source.getEntity() != null) {
			return amount;
		}
		boolean trap = source.getDirectEntity() instanceof AbstractArrow || source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypes.STALAGMITE)
			|| source.is(DamageTypes.FALLING_BLOCK) || source.is(DamageTypes.FALLING_ANVIL) || source.is(DamageTypes.FALLING_STALACTITE);
		return trap ? amount * DELVER_TRAP_LEFT : amount;
	}
}
