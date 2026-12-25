package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.Lodged;
import com.jaymospowers.core.Dismember;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Seen to by whoever has you. Andy (2026-12-08, after waking in a realm's cells still down on half a heart with arrows in
 * him): "any captured alive or brought in start should have you bandaged to whatever standard your captor or savior meets.
 * with all arrows removed and health restored or healing, or rarely festering if your pillager or barbarian captors use
 * rags. they will still keep you alive although barely." His picks (the bandaged wake-up questions page):
 * <ul>
 * <li>Every wake where someone carried you off alive is tended ({@link #tendTaken}): taken in by a village, a realm's
 * cells, a camp's chains; a spider's lair only has its silk stop the bleeding. Captives hauled up after a beating, runaways
 * the camp catches, and those its rescuers free are dressed too ({@link #dressBy}), as are new lives that start in chains or
 * cells ({@link #oldWounds}).</li>
 * <li>To the keeper's standard ({@link #dress}): a village's clean linen, splints, bound stumps and washed cuts; a wealthy
 * realm's linen, a poorer one's rags; a haven's grass bandages (Andy: "they can use grass bandages in havens"); barbarians', pillagers', outlaws', goblins' and pirates' rags with crude stick
 * splints, and one roll for a festering wound ({@link #festerOdds}: 1 in 8, goblins 1 in 4, pirates 1 in 16); orcs and ogres
 * sear every wound shut with hot iron instead (it never festers).</li>
 * <li>Everything stuck in you comes out first ({@link #pullAll}), each leaving a cut that's dressed with the rest: arrows
 * snapped and thrown away, stuck weapons left at your side (captors take theirs with the rest of your things).</li>
 * <li>You come round on your feet ({@link #standUp}) on at least {@link #VILLAGE_HEALTH} of your health in a village,
 * {@link #CELLS_HEALTH} in the cells, {@link #CAMP_HEALTH} points in a camp ({@link #mendTo}), and captors feed you
 * ({@link #feed}). Cut in two, the rule stands: the halving is the death that sends you there.</li>
 * </ul>
 * And your own hands ({@link #pullOwn}, the ] wheel's Pull out): hold use to draw what's stuck in you out (an arrow whole
 * {@link #WHOLE_CHANCE} of the time), tap it to snap an arrow off (a smaller wound, no arrow). A blade only comes out whole,
 * and bleeds more the bigger it is.
 */
public final class TakenCare {
	/** Who has them: what Jaymo's Kingdoms names in {@link #keptBy}. */
	public static final String VILLAGE = "village", REALM_RICH = "realm_rich", REALM_POOR = "realm_poor", TRAVELLER = "traveller",
		BARBARIAN = "barbarian", PILLAGER = "pillager", OUTLAW = "outlaw", GOBLIN = "goblin", PIRATE = "pirate", ORC = "orc", OGRE = "ogre",
		HAVEN = "haven";
	/** The least health they come round on: a share of their most in a village and in the cells, points in a camp ("barely"). */
	public static final float VILLAGE_HEALTH = 0.5F, CELLS_HEALTH = 0.25F, CAMP_HEALTH = 4.0F;
	/** A captive's one roll for a festering wound under the rags, by who tied them. */
	public static final float FESTER_ODDS = 1.0F / 8.0F, GOBLIN_FESTER_ODDS = 1.0F / 4.0F, PIRATE_FESTER_ODDS = 1.0F / 16.0F;
	/** Captors feed one at or under {@link #STARVING} up to {@link #FED_FOOD} (a bowl of scraps). */
	public static final int STARVING = 4, FED_FOOD = 6;
	public static final float FED_SATURATION = 1.0F;
	/** Pulling something out of yourself: an arrow comes out whole this often; what each hurts the part it was in. */
	public static final float WHOLE_CHANCE = 0.75F, PULL_HURT = 1.0F, SNAP_HURT = 1.0F, BLADE_HURT = 2.0F, HEAD_HURT = 1.0F;
	/** How heavily a blade worked out bleeds (layers): a small one, and an axe or a big blade. */
	public static final int SMALL_BLADE_LAYERS = 1, BIG_BLADE_LAYERS = 2;
	/** Blood a keeper who'd keep them alive leaves them with, at least (a share of a full store). */
	static final float KEPT_BLOOD = 0.5F;

	/** Who has each player, as Kingdoms told it, until their wake is tended. */
	private static final Map<UUID, String> KEPT = new HashMap<>();
	/** Tended players whose next knock-out ends on their feet, not still down. */
	private static final Set<UUID> STAND_UP = new HashSet<>();

	/** Client to server: the ] wheel's Pull out, a hold of use ({@code whole}) or a tap. */
	public record Pull(boolean whole) implements CustomPacketPayload {
		public static final Type<Pull> TYPE = new Type<>(JaymosPowers.id("pull_out"));
		public static final StreamCodec<ByteBuf, Pull> CODEC = ByteBufCodecs.BOOL.map(Pull::new, Pull::whole);

		@Override
		public Type<Pull> type() {
			return TYPE;
		}
	}

	private TakenCare() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Pull.TYPE, Pull.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Pull.TYPE, (payload, ctx) -> pullOwn(ctx.player(), payload.whole()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			KEPT.clear();
			STAND_UP.clear();
		});
	}

	// ---- who has them ------------------------------------------------------------------------------------------------

	/** Jaymo's Kingdoms: {@code player} is held by {@code keeper} (one of the names above), for their wake to be tended to its standard. */
	public static void keptBy(ServerPlayer player, String keeper) {
		KEPT.put(player.getUUID(), keeper);
	}

	/** Who has {@code player}, taken out of what Kingdoms said; without a word from it, by where they woke. */
	private static String keeper(ServerPlayer player, String line) {
		String kept = KEPT.remove(player.getUUID());
		if (kept != null) {
			return kept;
		}
		return switch (line) {
			case "sheltered" -> VILLAGE;
			case "jailed" -> REALM_POOR;
			default -> BARBARIAN;
		};
	}

	/** Whether {@code keeper} is a camp's people (they keep a captive barely alive). */
	public static boolean camp(String keeper) {
		return switch (keeper) {
			case BARBARIAN, PILLAGER, OUTLAW, GOBLIN, PIRATE, ORC, OGRE -> true;
			default -> false;
		};
	}

	// ---- the wake ----------------------------------------------------------------------------------------------------

	/**
	 * Before {@code player} wakes where they were taken ({@code line}, Mortality's wake line): everything stuck in them
	 * out, their wounds dressed by whoever has them, enough health to come round on their feet, and fed if captive. A
	 * spider's lair: the silk wrap stops the bleeding, nothing more. Nobody else tends anyone.
	 */
	public static void tendTaken(ServerPlayer player, String line) {
		switch (line) {
			case "lair" -> {
				// (Andy's pick: "the silk wrap stops your bleeding")
				Bleeding.stopAll(player, true);
				return;
			}
			case "sheltered", "jailed", "captured" -> {
			}
			default -> {
				// (Andy, 2026-12-18: "the kind ones dress it") another wakeup's kind folk, if Kingdoms named them
				if (!KEPT.containsKey(player.getUUID())) {
					return;
				}
			}
		}
		String keeper = keeper(player, line);
		// (captors took what was stuck in them with the rest of their things, Kingdoms' Captors; anyone else leaves it by them)
		pullAll(player, !"captured".equals(line));
		dress(player, keeper, true);
		if (Dismember.halved(player)) {
			// (cut in two: the bleed-out is the death that brings them back; nothing more to tend)
			return;
		}
		float most = player.getMaxHealth();
		mendTo(player, camp(keeper) ? Math.min(CAMP_HEALTH, most) : most * ("jailed".equals(line) || "captured".equals(line) ? CELLS_HEALTH : VILLAGE_HEALTH));
		com.jaymospowers.core.blood.BleedOut.atLeast(player, KEPT_BLOOD);
		if (camp(keeper)) {
			feed(player);
		}
		standUp(player);
	}

	/** {@code player}'s knock-out, under way or next, ends with them on their feet, not still down. */
	static void standUp(ServerPlayer player) {
		Long knocked = player.getAttached(Downed.KNOCKED);
		if (knocked != null) {
			player.setAttached(Downed.KNOCKED, knocked & ~1L);
		} else {
			STAND_UP.add(player.getUUID());
		}
	}

	/** Whether {@code entity}'s knock-out (beginning now) is to end with them on their feet; once. */
	static boolean takeStandUp(LivingEntity entity) {
		return entity instanceof ServerPlayer && STAND_UP.remove(entity.getUUID());
	}

	/** {@code player}'s health raised to at least {@code health} (never lowered), every part with it. */
	public static void mendTo(ServerPlayer player, float health) {
		float to = Math.min(player.getMaxHealth(), health);
		if (player.getHealth() >= to) {
			return;
		}
		player.setHealth(to);
		Wounds.reconcile(player);
		Wounds.settle(player);
	}

	/** Captors' bowl of scraps: food up to {@link #FED_FOOD} if it's lower. True if they ate. */
	public static boolean feed(ServerPlayer player) {
		FoodData food = player.getFoodData();
		if (food.getFoodLevel() >= FED_FOOD) {
			return false;
		}
		food.setFoodLevel(FED_FOOD);
		food.setSaturation(Math.max(food.getSaturationLevel(), FED_SATURATION));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.PLAYERS, 0.6F, 0.9F);
		return true;
	}

	// ---- dressing ----------------------------------------------------------------------------------------------------

	/**
	 * Kingdoms: {@code player}'s wounds dressed to {@code keeper}'s standard where they are (a captive hauled up, a runaway
	 * caught, one freed by rescuers), everything stuck in them pulled first (left at their side unless captors have them).
	 */
	public static void dressBy(ServerPlayer player, String keeper) {
		pullAll(player, !camp(keeper));
		dress(player, keeper, true);
	}

	/**
	 * Kingdoms, while a captive is held (Andy's pick: "captors step in if you'd bleed out or starve: retie the rags, a bowl of
	 * scraps, never past two hearts by their hand"): what {@code keeper}'s people did for {@code player} this time, as bits:
	 * 1 rags retied on a bleed, 2 fed, 4 brought up to {@link #CAMP_HEALTH}. 0: nothing needed.
	 */
	public static int keepAlive(ServerPlayer player, String keeper) {
		if (!player.isAlive() || player.isCreative() || player.isSpectator() || Dismember.halved(player)) {
			return 0;
		}
		int did = 0;
		if (Bleeding.bleeding(player) != 0) {
			dress(player, keeper, false);
			com.jaymospowers.core.blood.BleedOut.atLeast(player, KEPT_BLOOD);
			did |= 1;
		}
		if (player.getFoodData().getFoodLevel() <= STARVING && feed(player)) {
			did |= 2;
		}
		if (!Downed.isDowned(player) && player.getHealth() < Math.min(CAMP_HEALTH, player.getMaxHealth())) {
			mendTo(player, CAMP_HEALTH);
			did |= 4;
		}
		return did;
	}

	/**
	 * Kingdoms, for a new life that starts in chains or in the cells (Andy's pick: "they start with old wounds, already
	 * bandaged and healing, to fit the story"): two or three hurts on the trunk and limbs, dressed to {@code keeper}'s
	 * standard (no festering roll), and no lower than half their health.
	 */
	public static void oldWounds(ServerPlayer player, String keeper) {
		BodyPlan plan = BodyPlan.of(player);
		if (plan == null || player.isCreative() || player.isSpectator()) {
			return;
		}
		RandomSource random = player.getRandom();
		List<BodyPart> parts = new ArrayList<>();
		for (int i = 0; i < plan.size(); i++) {
			BodyPart part = plan.part(i);
			if (!part.vital() && !Breaks.missing(player, part)) {
				parts.add(part);
			}
		}
		parts.add(BodyPart.BODY);
		int n = 2 + random.nextInt(2);
		for (int i = 0; i < n && !parts.isEmpty(); i++) {
			BodyPart part = parts.remove(random.nextInt(parts.size()));
			Wounds.hurtPart(player, part, 3.0F, null);
			Bleeding.open(player, part, false);
		}
		dress(player, keeper, false);
		mendTo(player, player.getMaxHealth() * 0.5F);
	}

	/**
	 * {@code body}'s wounds dressed to {@code keeper}'s standard; {@code roll}: a captive's one roll for a festering wound
	 * under rags ({@link #festerOdds}).
	 */
	static void dress(LivingEntity body, String keeper, boolean roll) {
		switch (keeper) {
			case VILLAGE -> {
				Treatment.tendAll(body, false);
				Bleeding.bindStumps(body, false);
				int foul = Bleeding.festering(body) | Bleeding.dirty(body);
				for (BodyPart part : BodyPart.values()) {
					if ((foul & Breaks.bit(part)) != 0) {
						Bleeding.clean(body, part);
					}
				}
			}
			case REALM_RICH -> {
				Treatment.tendAll(body, false);
				Bleeding.bindStumps(body, false);
			}
			case REALM_POOR, TRAVELLER -> {
				rags(body);
				Bleeding.bindStumps(body, true);
			}
			case HAVEN -> {
				// (Andy, 2026-12-08: "they can use grass bandages in havens") clean grass wraps, stick splints, Regeneration I
				rags(body);
				Bleeding.bindStumps(body, true);
				body.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION,
					Treatment.DRESSING_REGEN_TICKS, 0));
			}
			case ORC, OGRE -> sear(body);
			default -> {
				if (rags(body) + Bleeding.bindStumps(body, true) > 0 && body instanceof ServerPlayer player) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.mortality.captive_rags").withStyle(ChatFormatting.GRAY));
				}
				if (roll) {
					fester(body, festerOdds(keeper));
				}
			}
		}
	}

	/** The chance a captive's rags leave one wound festering, by who tied them. */
	static float festerOdds(String keeper) {
		return switch (keeper) {
			case GOBLIN -> GOBLIN_FESTER_ODDS;
			case PIRATE -> PIRATE_FESTER_ODDS;
			case ORC, OGRE, VILLAGE, REALM_RICH, REALM_POOR, TRAVELLER, HAVEN -> 0.0F;
			default -> FESTER_ODDS;
		};
	}

	/**
	 * Rags round every cut and hurt part (clean enough: what festers is {@link #fester}'s one roll, not the rag's tick by
	 * tick), and a crude stick splint on every break. How many parts were seen to.
	 */
	private static int rags(LivingEntity body) {
		BodyPlan plan = BodyPlan.of(body);
		int seen = 0;
		for (int i = 0; plan != null && i < plan.size(); i++) {
			BodyPart part = plan.part(i);
			if (Treatment.helps(Treatment.Remedy.SPLINT, body, part) && Breaks.splint(body, part)) {
				seen++;
			}
			if (Treatment.helps(Treatment.Remedy.RAG, body, part)) {
				Bleeding.stop(body, part, false);
				Bleeding.dress(body, part, Treatment.RAG_HEAL, Treatment.RAG_TICKS, false, true);
				seen++;
			}
		}
		return seen;
	}

	/** With {@code odds}, one of {@code body}'s dressed parts festers. */
	private static void fester(LivingEntity body, float odds) {
		if (odds <= 0.0F || body.getRandom().nextFloat() >= odds) {
			return;
		}
		int dressed = Bleeding.wrapped(body);
		List<BodyPart> under = new ArrayList<>();
		for (BodyPart part : BodyPart.values()) {
			if ((dressed & Breaks.bit(part)) != 0 && !Breaks.missing(body, part)) {
				under.add(part);
			}
		}
		if (!under.isEmpty()) {
			Bleeding.festerNow(body, under.get(body.getRandom().nextInt(under.size())));
		}
	}

	/**
	 * Orcs and ogres (Andy's pick): every bleeding wound, stumps and all, seared shut with hot iron (a cautery's burn, and
	 * clean: it never festers), and stick splints on the breaks.
	 */
	private static void sear(LivingEntity body) {
		if (!(body.level() instanceof ServerLevel level)) {
			return;
		}
		boolean seared = false;
		int open = Bleeding.bleeding(body);
		for (BodyPart part : BodyPart.values()) {
			if ((open & Breaks.bit(part)) != 0 && Bleeding.stop(body, part, true)) {
				Wounds.hurtPart(body, part, Treatment.CAUTERY_BURN, null);
				Bleeding.clean(body, part);
				seared = true;
			}
		}
		BodyPlan plan = BodyPlan.of(body);
		for (int i = 0; plan != null && i < plan.size(); i++) {
			BodyPart part = plan.part(i);
			if (Treatment.helps(Treatment.Remedy.SPLINT, body, part)) {
				Breaks.splint(body, part);
			}
		}
		if (seared) {
			level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 0.8F);
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.SMOKE, body.getX(), body.getY() + 0.5, body.getZ(), 10, 0.2, 0.2, 0.2, 0.01);
			if (body instanceof ServerPlayer player) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.mortality.captive_seared").withStyle(ChatFormatting.RED));
			}
		}
	}

	// ---- what's stuck in them ----------------------------------------------------------------------------------------

	/**
	 * Everything stuck in {@code body} out (Andy: "with all arrows removed"): its arrows (and stingers) snapped and thrown
	 * away, its stuck weapons dropped at its side if {@code leave}. Each leaves a cut where it was, to be dressed. Returns
	 * the weapons (for captors to take, when not left).
	 */
	public static List<ItemStack> pullAll(LivingEntity body, boolean leave) {
		int arrows = body.getArrowCount();
		if (arrows > 0) {
			body.setArrowCount(0);
			for (int i = 0; i < arrows; i++) {
				Bleeding.open(body, arrowPart(body), false);
			}
		}
		if (body.getStingerCount() > 0) {
			body.setStingerCount(0);
		}
		List<ItemStack> out = new ArrayList<>();
		for (Lodged.Pulled pulled : Lodged.takeAll(body)) {
			Bleeding.open(body, pulled.part(), false);
			out.add(pulled.stack());
			if (leave && body.level() instanceof ServerLevel level) {
				ItemEntity item = new ItemEntity(level, body.getX(), body.getY() + 0.2, body.getZ(), pulled.stack());
				item.setDeltaMovement(0.0, 0.1, 0.0);
				item.setDefaultPickUpDelay();
				level.addFreshEntity(item);
			}
		}
		return out;
	}

	/** Where an arrow sat (the game doesn't say): mostly the trunk, else an arm or a leg still there. */
	private static BodyPart arrowPart(LivingEntity body) {
		RandomSource random = body.getRandom();
		if (random.nextFloat() < 0.5F) {
			return BodyPart.BODY;
		}
		BodyPart[] limbs = {BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG};
		BodyPart pick = limbs[random.nextInt(limbs.length)];
		BodyPlan plan = BodyPlan.of(body);
		return plan == null || plan.index(pick) < 0 || Breaks.missing(body, pick) ? BodyPart.BODY : pick;
	}

	/**
	 * The ] wheel's Pull out (Andy, 2026-12-08: "hold the gesture to pull it out, more often than not whole, or tap to break
	 * the arrow, less bleed, still injured, no arrow"): {@code whole} (use held) draws the last thing stuck in {@code player}
	 * out, an arrow ({@link #WHOLE_CHANCE} back in hand, else it snaps on the way; {@link BrittleArrows} always snap) leaving a plain cut, a blade (always back)
	 * a heavy bleed ({@link #SMALL_BLADE_LAYERS}, {@link #BIG_BLADE_LAYERS} for an axe or a big blade); a tap snaps an arrow
	 * off, a hurt but no bleed. Arrows come before blades.
	 */
	static void pullOwn(ServerPlayer player, boolean whole) {
		if (!player.isAlive() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (player.getArrowCount() > 0) {
			boolean brittle = BrittleArrows.takeOne(player);
			player.setArrowCount(player.getArrowCount() - 1);
			BodyPart part = arrowPart(player);
			player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			if (!whole) {
				Wounds.hurtPart(player, part, SNAP_HURT, null);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOD_BREAK, SoundSource.PLAYERS, 0.7F, 1.6F);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.pull.snapped").withStyle(ChatFormatting.GRAY));
				return;
			}
			Wounds.hurtPart(player, part, PULL_HURT, null);
			Bleeding.openPulled(player, part, 0);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARROW_HIT_PLAYER, SoundSource.PLAYERS, 0.6F, 0.6F);
			if (!brittle && player.getRandom().nextFloat() < WHOLE_CHANCE) {
				give(player, new ItemStack(Items.ARROW));
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.pull.arrow").withStyle(ChatFormatting.GRAY));
			} else {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WOOD_BREAK, SoundSource.PLAYERS, 0.7F, 1.6F);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.pull.broke").withStyle(ChatFormatting.GRAY));
			}
			return;
		}
		if (Lodged.stuck(player).isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.pull.nothing").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (!whole) {
			// (a blade won't snap: it has to be worked out)
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.pull.hold").withStyle(ChatFormatting.GRAY));
			return;
		}
		Lodged.Pulled pulled = Lodged.takeOne(player);
		if (pulled == null) {
			return;
		}
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		BodyPart part = pulled.part();
		Wounds.hurtPart(player, part, pulled.head() ? HEAD_HURT : BLADE_HURT, null);
		bleedPulled(player, pulled);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8F, 0.7F);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.DAMAGE_INDICATOR, player.getX(), player.getY(0.6), player.getZ(), 3, 0.2, 0.2, 0.2, 0.1);
		give(player, pulled.stack());
	}

	/** An axe, a sword or a great blade (Andy: "more bleed for axes or daggers/larger blades"); a knife or a dart is small. */
	/**
	 * A blade just pulled out of {@code body} (by them, by someone else, or wrenched out by an NPC itself): a bleeding cut
	 * where it was, deeper ({@link #BIG_BLADE_LAYERS}) for an axe, a big blade or the head (Andy's pick, 2026-12-18).
	 */
	public static void bleedPulled(LivingEntity body, Lodged.Pulled pulled) {
		Bleeding.openPulled(body, pulled.part(), big(pulled.stack()) || pulled.head() ? BIG_BLADE_LAYERS : SMALL_BLADE_LAYERS);
	}

	private static boolean big(ItemStack stack) {
		return stack.is(ItemTags.AXES) || stack.is(ItemTags.SWORDS) || Bleeding.rends(stack);
	}

	/** Into an empty hand, else the pack, else at their feet. */
	private static void give(ServerPlayer player, ItemStack stack) {
		if (player.getMainHandItem().isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		} else if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}
}
