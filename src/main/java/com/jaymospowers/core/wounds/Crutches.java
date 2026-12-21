package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Prosthetics;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.phys.AABB;

/**
 * Andy (2026-11-12): "you shouldnt be able to walk upright with no leg, unless you make a cane or crutch". A player with
 * both legs gone and nothing fitted in their place ({@link Prosthetics}) can't stand: they are held to a crawl
 * ({@link Breaks#crawlOnly}) like one with two broken legs, and crawl on their arms: slower on one, not at all on none
 * ({@link com.jaymospowers.core.handicap.Handicaps}). Only a fitted leg helps then, or, for a body that reforms itself, its
 * next ability ({@link com.jaymospowers.core.handicap.Regenerators}).
 * <p>Andy's Limb by Limb pick (2026-12-21), "One leg: you hop": with one leg left a player hops on it at half pace
 * ({@code client.handicap.HandicapMovement}; no slowness here), and a Walking Cane or a Crutch held in either hand lets them
 * walk on it instead, at the pace a missing leg used to cost ({@link Dismember#LEG_SPEED}); the crutch takes more of the
 * weight and walks a little faster. One this class put down for want of a leg (before the hop) rises by itself.
 *
 * <p>The arms do the crawling, so a legless crawl loses far less pace than the missing legs cost a walk
 * ({@link #CRAWL_ONE}, {@link #CRAWL_NONE}). A transformed Xenoform's body is its own and isn't held down.
 */
public final class Crutches {
	/** How often (ticks) each player's legs and hands are checked. */
	public static final int CHECK_EVERY = 4;
	/** Walking pace on one leg with a crutch, against a sound walk (a cane leaves {@link Dismember#LEG_SPEED}'s 0.55). */
	public static final double CRUTCH_PACE = 0.7;
	/** A crawl's pace with one leg gone and with both gone, against a sound body's crawl. */
	public static final double CRAWL_ONE = 0.85, CRAWL_NONE = 0.65;

	private static final int LEGS = Dismember.RIGHT_LEG | Dismember.LEFT_LEG;
	private static final Identifier GAIT_ID = JaymosPowers.id("legless_gait");
	/** Players this class put on the ground (they rise by themselves once something holds them up again). */
	private static final Set<UUID> FELLED = new HashSet<>();

	public static Item WALKING_CANE, CRUTCH;

	private Crutches() {
	}

	public static void register() {
		WALKING_CANE = item("walking_cane");
		CRUTCH = item("crutch");
		CreativeModeTabEvents.modifyOutputEvent(com.jaymospowers.tinkering.kiln.Kiln.tab()).register(output -> {
			output.accept(WALKING_CANE);
			output.accept(CRUTCH);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % CHECK_EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
			FELLED.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
		});
	}

	private static Item item(String id) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new SupportItem(new Item.Properties().setId(key).stacksTo(1), id));
	}

	// ---- queries -------------------------------------------------------------------------------------------------------

	/** How many of {@code entity}'s legs are gone with nothing fitted in their place (0 to 2). */
	public static int bareLegs(Entity entity) {
		if (entity instanceof Player player) {
			// (nanite legs stand in for them too)
			return Integer.bitCount(com.jaymospowers.core.handicap.PlayerHandicaps.bare(player) & LEGS);
		}
		int bare = Dismember.missing(entity) & ~Prosthetics.fitted(entity) & LEGS;
		return Integer.bitCount(bare);
	}

	/** Whether {@code entity} holds a cane or a crutch in either hand. */
	public static boolean supported(LivingEntity entity) {
		return support(entity.getMainHandItem()) || support(entity.getOffhandItem());
	}

	private static boolean support(ItemStack stack) {
		return stack.getItem() instanceof SupportItem;
	}

	private static boolean crutch(Player player) {
		return CRUTCH != null && (player.getMainHandItem().is(CRUTCH) || player.getOffhandItem().is(CRUTCH));
	}

	/**
	 * A player (or a humanoid mob) who can't stand for want of legs: both gone and bare (one leg hops, or walks with a cane
	 * or a crutch). Read the same on both sides (the missing parts, the fitted limbs and the hands are all synced).
	 */
	public static boolean legless(Entity entity) {
		if (!(entity instanceof LivingEntity living)) {
			return false;
		}
		if (living instanceof Player player) {
			if (player.isCreative() || player.isSpectator()) {
				return false;
			}
		} else if (BodyPlan.of(living) != BodyPlan.HUMANOID) {
			// (Andy, 2026-11-22: "NPCs should have all the same capabilities as the player") a humanoid mob too is held to a crawl
			return false;
		}
		if (bareLegs(living) < 2) {
			return false;
		}
		return !(living instanceof Player p && com.jaymospowers.power.xenoform.XenoformState.transformed(p));
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------

	private static void tick(ServerPlayer player) {
		int bare = bareLegs(player);
		UUID id = player.getUUID();
		if (bare == 0 && !FELLED.contains(id)) {
			gait(player, 0.0);
			return;
		}
		boolean downed = Downed.isDowned(player);
		boolean crawling = player.hasAttached(Crawl.CRAWLING);
		if (legless(player)) {
			if (!crawling && !downed && player.isAlive() && player.onGround() && Crawl.canCrawl(player)
				&& !com.jaymospowers.core.Carry.isCarried(player)) {
				// nothing to stand on: down on the ground
				player.setAttached(Crawl.CRAWLING, true);
				crawling = true;
				if (FELLED.add(id)) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.legless.both").withStyle(ChatFormatting.RED));
				}
			}
		} else if (FELLED.remove(id) && crawling && !downed && !Breaks.crawlOnly(player) && roomToStand(player)) {
			// the cane in hand, a leg fitted or grown back: up again
			player.removeAttached(Crawl.CRAWLING);
			player.removeAttached(Crawl.SUPINE);
			crawling = false;
		}
		// the pace, against a sound body's (the missing legs carry no slowness of their own on a player): arms haul a crawl,
		// a crutch or a cane carries a walk, and a hop is the client's (HandicapMovement)
		double pace;
		if (bare == 0) {
			pace = 1.0;
		} else if (downed) {
			// (Andy, 2026-11-14: "I should be able to drag myself along without legs") downed, the arms drag them as before,
			// and the downed pace is taken on top as for anyone down
			pace = bare == 2 ? CRAWL_NONE : CRAWL_ONE;
		} else if (!com.jaymospowers.core.handicap.PlayerHandicaps.of(player).changesMovement()) {
			// creative, or in an alien body: no handicap
			pace = 1.0;
		} else if (bare == 2) {
			// (Limb by Limb pick) on both arms, slower on one, and with none there is nothing to pull with
			pace = CRAWL_NONE * com.jaymospowers.core.handicap.PlayerHandicaps.of(player).crawlShare();
		} else if (crawling) {
			pace = CRAWL_ONE;
		} else if (crutch(player)) {
			pace = CRUTCH_PACE;
		} else if (supported(player)) {
			pace = 1.0 + Dismember.LEG_SPEED;
		} else {
			pace = 1.0;
		}
		gait(player, pace - 1.0);
	}

	private static boolean roomToStand(ServerPlayer player) {
		AABB box = EntityDimensions.scalable(0.6F, 1.8F).scale(player.getScale()).makeBoundingBox(player.position()).deflate(1.0E-3);
		return player.level().noCollision(player, box);
	}

	private static void gait(ServerPlayer player, double amount) {
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		AttributeModifier now = speed.getModifier(GAIT_ID);
		if (amount == 0.0) {
			if (now != null) {
				speed.removeModifier(GAIT_ID);
			}
		} else if (now == null || now.amount() != amount) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(GAIT_ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	// ---- the items -----------------------------------------------------------------------------------------------------

	/** A walking cane or a crutch: held in either hand, it stands a one-legged player up. */
	public static final class SupportItem extends Item {
		private final String id;

		SupportItem(Item.Properties properties, String id) {
			super(properties);
			this.id = id;
		}

		@Override
		@SuppressWarnings("deprecation")
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder,
			TooltipFlag flag) {
			builder.accept(Component.translatable("tooltip.jaymospowers." + this.id).withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("tooltip.jaymospowers.support.hold").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
