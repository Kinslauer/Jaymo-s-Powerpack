package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.VillagerPricesInvoker;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The people of the far places with a part of their own to play (a sword master, a hermit, a bath keeper, a teacher of magic,
 * a visiting ruler): who they are ({@link #ROLE}, kept on them), and what a right click on them opens ({@link #role}). A sneaking
 * click is an ordinary word with them, as with anyone.
 */
final class FarFolk {
	/** What someone is here, and anything kept with it after a bar ({@code council|12}). */
	static final AttachmentType<String> ROLE = AttachmentRegistry.create(JaymosKingdoms.id("far_role"), builder -> builder.persistent(Codec.STRING));

	/** The day their counter was last filled. */
	static final AttachmentType<Long> STOCKED = AttachmentRegistry.create(JaymosKingdoms.id("far_stocked"), builder -> builder.persistent(Codec.LONG));

	/** What a click on one of a role does. */
	interface Talk {
		void open(ServerLevel level, ServerPlayer player, Villager who, String role);
	}

	private static final Map<String, Talk> TALKS = new HashMap<>();
	private static final int USES = 8, XP = 2;
	private static final float PRICE_MULT = 0.05F;

	private FarFolk() {
	}

	static void register() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel here) || hand != InteractionHand.MAIN_HAND || p.isSpectator() || p.isSecondaryUseActive()
				|| !(entity instanceof Villager v) || !v.isAlive() || v.isSleeping() || Downed.isDowned(v) || Downed.isDowned(p) || com.jaymoskingdoms.forms.Duels.dueling(p, v)) {
				return InteractionResult.PASS;
			}
			String role = v.getAttached(ROLE);
			if (role == null) {
				role = Council.asks(here, v);
			}
			Talk talk = role == null ? null : TALKS.get(name(role));
			if (talk == null) {
				return InteractionResult.PASS;
			}
			talk.open(here, p, v, role);
			return InteractionResult.SUCCESS;
		});
	}

	static void role(String role, Talk talk) {
		TALKS.put(role, talk);
	}

	private static String name(String role) {
		int bar = role.indexOf('|');
		return bar < 0 ? role : role.substring(0, bar);
	}

	/** What {@code e} is here, or null. */
	static @Nullable String roleOf(Entity e) {
		String role = e.getAttached(ROLE);
		return role == null ? null : name(role);
	}

	/** What is kept with a role (after its bar), or 0. */
	static int part(String role) {
		int bar = role.indexOf('|');
		return bar < 0 ? 0 : Integer.parseInt(role.substring(bar + 1));
	}

	/** Someone new, to play {@code role} ("" for nobody in particular), on their feet within {@code reach} of {@code about}; null if there is no room. */
	static @Nullable Villager person(ServerLevel level, BlockPos about, int reach, String role, @Nullable ResourceKey<VillagerProfession> job, @Nullable Boolean female) {
		Vec3 at = stand(level, about, reach);
		if (at == null) {
			return null;
		}
		Villager v = McaCompat.talePerson(level, at, job == null ? null : BuiltInRegistries.VILLAGER_PROFESSION.getValueOrThrow(job), female, "", false);
		if (v != null) {
			if (!role.isEmpty()) {
				v.setAttached(ROLE, role);
			}
			v.setPersistenceRequired();
		}
		return v;
	}

	/** The nearest spot to stand within {@code reach} of {@code about} (four up or down), or null. */
	static @Nullable Vec3 stand(ServerLevel level, BlockPos about, int reach) {
		BlockPos best = null;
		int high = Math.min(reach, 4);
		for (BlockPos p : BlockPos.betweenClosed(about.offset(-reach, -high, -reach), about.offset(reach, high, reach))) {
			if ((best == null || p.distSqr(about) < best.distSqr(about)) && Loaded.made(level, p) && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
				&& level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty()
				&& level.getFluidState(p).isEmpty()) {
				best = p.immutable();
			}
		}
		return best == null ? null : Vec3.atBottomCenterOf(best);
	}

	/** Those of {@code role} within {@code range} of {@code by}. */
	static List<Villager> near(ServerLevel level, Entity by, String role, double range) {
		return level.getEntitiesOfClass(Villager.class, by.getBoundingBox().inflate(range), v -> v.isAlive() && role.equals(roleOf(v))).stream()
			.sorted(Comparator.comparingDouble(v -> v.distanceToSqr(by))).toList();
	}

	/** {@code who} says one of {@code lines} lines of {@code key} to {@code p}. */
	static void say(ServerLevel level, LivingEntity who, ServerPlayer p, String key, int lines) {
		Speech.sayTo(level, who, p, Component.translatable("talk.jaymoskingdoms." + key + "." + level.getRandom().nextInt(lines)), Speech.WHITE);
	}

	/** {@code who} says {@code words}, and {@code p} may pick from {@code choices} or go. */
	static void ask(ServerPlayer p, LivingEntity who, Component words, List<Menus.Choice> choices) {
		List<Menus.Choice> all = new ArrayList<>(choices);
		all.add(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.far.leave"), q -> {
		}));
		Menus.askNow(p, who, words, List.of(), all);
	}

	/** {@code p} is shown what {@code v} has to sell: their counter is full again each day, with no bench to work at. */
	static void trade(ServerPlayer p, Villager v) {
		if (v.getTradingPlayer() == null && !v.getOffers().isEmpty()) {
			long day = Production.day(p.level().getServer());
			if (v.getAttachedOrElse(STOCKED, -1L) != day) {
				v.setAttached(STOCKED, day);
				v.getOffers().forEach(MerchantOffer::resetUses);
			}
			((VillagerPricesInvoker)v).jaymoskingdoms$prices(p);
			v.setTradingPlayer(p);
			v.openTradingScreen(p, v.getDisplayName(), 1);
		}
	}

	/** Each of {@code wares} is on {@code v}'s counter, once. */
	static void stock(Villager v, List<MerchantOffer> wares) {
		for (MerchantOffer ware : wares) {
			if (v.getOffers().stream().noneMatch(o -> ItemStack.isSameItemSameComponents(o.getResult(), ware.getResult()))) {
				v.getOffers().add(ware);
			}
		}
	}

	static MerchantOffer sale(int emeralds, ItemStack ware) {
		return emeralds <= 64 ? new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), ware, USES, XP, PRICE_MULT)
			: new MerchantOffer(new ItemCost(Items.EMERALD_BLOCK, (emeralds + 8) / 9), ware, USES, XP, PRICE_MULT);
	}
}
