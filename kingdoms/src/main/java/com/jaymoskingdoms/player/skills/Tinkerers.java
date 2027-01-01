package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Cantrips;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Tinkered;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The Tinkerer. At a tinkering station of Jaymo's Powers (the tinker station, tinkers' anvil, part builder, crafting station, rig forge, star
 * forge) a Tinkerer sneaks and uses a piece of gear to put a small enchantment on it, for some materials from the pack:
 *
 * <ul>
 * <li><b>Returning</b> (a trident, a sword or a throwing weapon): it comes back to the hand when thrown. A trident takes Loyalty;
 * a thrown blade flies home by Jaymo's Powers' own thrown weapon. It is always the real item that flies.</li>
 * <li><b>Springing</b> (boots): the wearer leaps higher and lands softly.</li>
 * <li><b>Glowing</b> (a shield): a real light moves with the holder ({@link Cantrips#carried}), and they see by it in the dark.</li>
 * </ul>
 *
 * A Tinkerer keeps up to {@link #MOST} infusions at once on the gear they carry; sneak and the class key tells how many. The class key
 * opens their notebook: the abilities they have seen and studied, and the gadgets that copy them ({@code tinker/}). The Tinkerer also
 * learns, from the village smiths ({@link ClassTeachers}), to make some of the gadgets that are otherwise found in old chests
 * ({@link #GADGETS}).
 */
public final class Tinkerers {
	/** Infusions at once. */
	static final int MOST = 3;

	/** The infusions at once {@code player} may keep (the second class has a share; a Battle Smith one more). */
	static int most(net.minecraft.world.entity.player.Player player) {
		return Classes.scaled(player, PlayerClass.TINKERER, MOST) + Paths.extraInfusions(player) + ClassTrees.has(player, TinkerPerks.HANDS);
	}
	/** The gadgets a Tinkerer can learn to make (their recipes are taught by a smith). */
	public static final List<String> GADGETS = List.of("immovable_rod", "climbing_rope", "endless_jug", "floating_light", "smoke_bottle");
	/** The stations. */
	private static final java.util.Set<String> STATIONS = java.util.Set.of("tinker_station", "tinkers_anvil", "scorched_anvil", "part_builder", "crafting_station", "rig_forge", "star_forge");
	static final String TAG = "jaymoskingdoms_infusion";
	static final int LOYALTY = 3;
	static final int SPRING_TICKS = 30, GLOW_TICKS = 260;

	private Tinkerers() {
	}

	static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || !(player instanceof ServerPlayer sp) || !sp.isShiftKeyDown() || !Classes.is(sp, PlayerClass.TINKERER)
				|| hand != net.minecraft.world.InteractionHand.MAIN_HAND || !station(level.getBlockState(hit.getBlockPos()))) {
				return InteractionResult.PASS;
			}
			ItemStack held = sp.getMainHandItem();
			// (class trees) Spare Hands' kinds, picked by the material in the off hand, before the ones the thing takes by itself
			String kind = TinkerPerks.spareKind(sp, held);
			if (kind.isEmpty()) {
				kind = kindFor(held);
			}
			if (kind.isEmpty()) {
				return InteractionResult.PASS;
			}
			infuse(sp, held, kind);
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(Tinkerers::tick);
		// the gadgets copied from what a Tinkerer has seen: their study, the gadgets, the notebook and the Mad Tinkerer's trade
		com.jaymoskingdoms.tinker.MimicStudy.register();
		com.jaymoskingdoms.tinker.MimicGadgets.register();
		com.jaymoskingdoms.tinker.MimicBench.register();
	}

	static void clear() {
	}

	static void begin(ServerPlayer player) {
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.tinkerer.begin").withStyle(net.minecraft.ChatFormatting.GRAY));
	}

	static boolean station(BlockState state) {
		net.minecraft.resources.Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		return (id.getNamespace().equals("jaymospowers") || id.getNamespace().equals(Tinkered.NAMESPACE)) && STATIONS.contains(id.getPath());
	}

	/** Which infusion {@code stack} takes ("" for none). */
	static String kindFor(ItemStack stack) {
		// anything thrown from the hand: a trident, a sword (the hurled blade), Powers' daggers, hatchets and spears
		if (stack.is(Items.TRIDENT) || stack.getMaxStackSize() == 1 && (stack.is(ItemTags.SWORDS) || PowersCompat.throwingWeapon(stack))) {
			return "returning";
		}
		if (stack.is(ItemTags.FOOT_ARMOR)) {
			return "springing";
		}
		return stack.is(Items.SHIELD) ? "glowing" : "";
	}

	/** The infusion on {@code stack} ("" for none). */
	static String infusion(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? "" : data.copyTag().getStringOr(TAG, "");
	}

	private static Item material(String kind) {
		return switch (kind) {
			case "returning" -> Items.ENDER_PEARL;
			case "springing" -> Items.SLIME_BALL;
			default -> Items.GLOWSTONE_DUST;
		};
	}

	private static int cost(String kind) {
		return switch (kind) {
			case "returning" -> 1;
			case "springing" -> 2;
			default -> 4;
		};
	}

	/** How many infusions {@code player} carries. */
	static int carried(Player player) {
		int n = 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (!infusion(stack).isEmpty()) {
				n++;
			}
		}
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			if (slot.getType() != EquipmentSlot.Type.HAND && !infusion(player.getItemBySlot(slot)).isEmpty()) {
				n++;
			}
		}
		return n + (infusion(player.getOffhandItem()).isEmpty() ? 0 : 1);
	}

	private static void infuse(ServerPlayer player, ItemStack stack, String kind) {
		if (!infusion(stack).isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.tinkerer.already"));
			return;
		}
		if (carried(player) >= most(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.tinkerer.most", most(player)));
			return;
		}
		if (TinkerPerks.spare(kind)) {
			// Spare Hands' kinds take their material from the off hand
			ItemStack off = player.getOffhandItem();
			if (!player.isCreative() && off.getCount() < TinkerPerks.NEW_INFUSION_COST) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.tinkerer.materials", TinkerPerks.NEW_INFUSION_COST, off.getHoverName()));
				return;
			}
			if (!player.isCreative()) {
				off.shrink(TinkerPerks.NEW_INFUSION_COST);
			}
		} else if (!player.isCreative() && !take(player, material(kind), cost(kind))) {
			Item mat = material(kind);
			int need = cost(kind);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.tinkerer.materials", need, new net.minecraft.world.item.ItemStack(mat).getHoverName()));
			return;
		}
		// (added to whatever the thing already carries: an imbue's charge, another mod's marks)
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(TAG, kind));
		stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymoskingdoms.infusion." + kind).withStyle(net.minecraft.ChatFormatting.AQUA))));
		if (kind.equals("returning") && stack.is(Items.TRIDENT)) {
			stack.enchant(player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOYALTY), LOYALTY);
		}
		if (player.level() instanceof ServerLevel level) {
			Fx.burst(level, player.getX(), player.getY() + 1.2, player.getZ(), 0x7FD6FF, 1.0F, 20, 0.4, 0.5, 0.4);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.6F, 1.6F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.2F);
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.tinkerer.done", Component.translatable("item.jaymoskingdoms.infusion." + kind)));
		ClassTrees.give(player, PlayerClass.TINKERER, ClassTrees.XP_INFUSE);
	}

	private static boolean take(ServerPlayer player, Item item, int n) {
		int have = 0;
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (s.is(item)) {
				have += s.getCount();
			}
		}
		if (have < n) {
			return false;
		}
		for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
			if (n > 0 && s.is(item)) {
				int d = Math.min(n, s.getCount());
				s.shrink(d);
				n -= d;
			}
		}
		return true;
	}

	/** The class key: the notebook of abilities studied and gadgets to build ({@link com.jaymoskingdoms.tinker.MimicBench}); with sneak, what is infused. */
	static void key(ServerPlayer player, boolean sneak) {
		Component infusions = Component.translatable("message.jaymoskingdoms.tinkerer.infusions", carried(player), most(player));
		if (sneak) {
			// (Mythos c2) a mortar shell in hand and Siege Mark: the foes before you marked for your mortars
			if (SiegeMark.key(player)) {
				return;
			}
			// (class trees) a damaged thing in hand and the Field Kit: mended a little
			if (ClassTrees.has(player, Workshop.KIT) > 0 && Workshop.fieldKit(player)) {
				return;
			}
			player.sendOverlayMessage(infusions);
			return;
		}
		com.jaymoskingdoms.tinker.MimicBench.open(player, infusions);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator()) {
				continue;
			}
			if (infusion(player.getItemBySlot(EquipmentSlot.FEET)).equals("springing")) {
				player.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, SPRING_TICKS, 1, true, false, false));
			}
			if (infusion(player.getMainHandItem()).equals("glowing") || infusion(player.getOffhandItem()).equals("glowing")) {
				player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, GLOW_TICKS, 0, true, false, false));
				Cantrips.carried(player, true);
				if (player.level() instanceof ServerLevel level && server.getTickCount() % 40 == 0) {
					level.sendParticles(Fx.GLOW, player.getX(), player.getY(1.0), player.getZ(), 2, 0.4, 0.5, 0.4, 0.0);
				}
			}
		}
	}
}
