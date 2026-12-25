/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * common/item/SoulspringLampItem.java, data/item_component/SoulspringLampData.java and
 * api/temperature/modifier/SoulLampTempModifier.java), GNU General Public License v3: see
 * kitchen/src/main/resources/LICENSE_cold_sweat. An unofficial Fabric port, with Mikul's blessing (2026-12-24).
 * Changed: it burns where Kitchen's body heat says the air is hotter than warm in the Nether (AirGauge, ColdSweatSoul)
 * instead of past Cold Sweat's burning point, and eases nearby players' air through ColdSweatSoul#lamp instead of a temp
 * modifier; its look follows its fuel through custom model data; fuel is soul sprouts only (Cold Sweat's default list),
 * with no Curios slot, advancement trigger or extra damage on a soul-drawing hit; the tooltip shows the fuel always.
 */
package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/** The soulspring lamp (see {@link ColdSweatSoul}): Cold Sweat's lamp of soul fire that keeps the Nether's heat off. */
public class SoulspringLamp extends Item {
	/** Its fuel and whether it's burning: Cold Sweat's lamp data. */
	public record Data(double fuel, boolean lit) {
		public static final Codec<Data> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.DOUBLE.optionalFieldOf("fuel", ColdSweatSoul.MAX_FUEL).forGetter(Data::fuel),
			Codec.BOOL.optionalFieldOf("lit", false).forGetter(Data::lit)).apply(instance, Data::new));
		public static final StreamCodec<RegistryFriendlyByteBuf, Data> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.DOUBLE, Data::fuel, ByteBufCodecs.BOOL, Data::lit, Data::new);
	}

	public static DataComponentType<Data> DATA;

	static void registerComponents() {
		DATA = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKitchen.id("soulspring_lamp"),
			DataComponentType.<Data>builder().persistent(Data.CODEC).networkSynchronized(Data.STREAM_CODEC).cacheEncoding().build());
	}

	static Item.Properties properties() {
		return new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.RARE).component(DATA, new Data(ColdSweatSoul.MAX_FUEL, false))
			.component(DataComponents.CUSTOM_MODEL_DATA, look(ColdSweatSoul.MAX_FUEL, false));
	}

	SoulspringLamp(Item.Properties properties) {
		super(properties);
	}

	/** A lamp full of fuel, as made or found in the creative tab. */
	static ItemStack full() {
		return new ItemStack(ColdSweatSoul.SOULSPRING_LAMP);
	}

	@Override
	public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, @Nullable EquipmentSlot slot) {
		if (!(entity instanceof LivingEntity living) || living.tickCount % 5 != 0) {
			return;
		}
		boolean shouldBeOn = false;
		try {
			if (!(slot == EquipmentSlot.MAINHAND || living.getOffhandItem() == stack)) {
				return;
			}
			if (fuel(stack) > 0 && ColdSweatSoul.lampBurns(level, living)) {
				shouldBeOn = true;
				// burns faster the hotter it is, up to three times
				float over = AirGauge.air(level, living.blockPosition()) - BodyHeat.WARM;
				if (!(living instanceof Player player && player.isCreative() || living.isSpectator())) {
					addFuel(stack, -0.005 * Math.clamp(over / 10.0, 1.0, 3.0));
				}
				double r = ColdSweatSoul.LAMP_REACH;
				AABB around = new AABB(living.getX() - r, living.getY() + living.getBbHeight() / 2 - r, living.getZ() - r,
					living.getX() + r, living.getY() + living.getBbHeight() / 2 + r, living.getZ() + r);
				if (level.getRandom().nextFloat() < 0.6F) {
					AABB inner = around.inflate(-3);
					level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, inner.minX + inner.getXsize() * level.getRandom().nextDouble(),
						inner.minY + inner.getYsize() * level.getRandom().nextDouble(), inner.minZ + inner.getZsize() * level.getRandom().nextDouble(),
						1, 0.0, 0.0, 0.0, 0.01);
				}
				for (ServerPlayer near : level.getEntitiesOfClass(ServerPlayer.class, around, p -> !p.isSpectator())) {
					ColdSweatSoul.ease(near);
				}
			}
		} finally {
			if (lit(stack) != shouldBeOn) {
				setLit(stack, shouldBeOn);
				if (fuel(stack) < 0.5) {
					setFuel(stack, 0);
				}
				level.playSound(null, living.getX(), living.getY(), living.getZ(), shouldBeOn ? ColdSweatSoul.LAMP_ON : ColdSweatSoul.LAMP_OFF,
					living.getSoundSource(), 1.5F, level.getRandom().nextFloat() / 5.0F + 0.9F);
			}
		}
	}

	@Override
	public boolean overrideOtherStackedOnMe(ItemStack self, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess carried) {
		if (!other.is(ColdSweatSoul.SOUL_SPROUT) || fuel(self) >= ColdSweatSoul.MAX_FUEL || !slot.allowModification(player)) {
			return false;
		}
		double room = ColdSweatSoul.MAX_FUEL - fuel(self);
		int take = action == ClickAction.SECONDARY ? 1
			: Math.min(other.getCount(), Math.max(1, (int) Math.ceil(room / ColdSweatSoul.SPROUT_FUEL)));
		addFuel(self, take * ColdSweatSoul.SPROUT_FUEL);
		other.shrink(take);
		return true;
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(Component.translatable("tooltip.jaymoskitchen.soulspring_lamp.fuel", (int) fuel(stack), (int) ColdSweatSoul.MAX_FUEL)
			.withStyle(ChatFormatting.DARK_AQUA));
		super.appendHoverText(stack, context, display, builder, flag);
	}

	public static double fuel(ItemStack stack) {
		Data data = stack.get(DATA);
		return data == null ? 0.0 : data.fuel();
	}

	static boolean lit(ItemStack stack) {
		Data data = stack.get(DATA);
		return data != null && data.lit();
	}

	static void setFuel(ItemStack stack, double fuel) {
		Data data = stack.get(DATA);
		Data now = new Data(Math.clamp(fuel, 0.0, ColdSweatSoul.MAX_FUEL), data != null && data.lit());
		stack.set(DATA, now);
		stack.set(DataComponents.CUSTOM_MODEL_DATA, look(now.fuel(), now.lit()));
	}

	public static void addFuel(ItemStack stack, double amount) {
		setFuel(stack, fuel(stack) + amount);
	}

	static void setLit(ItemStack stack, boolean lit) {
		stack.set(DATA, new Data(fuel(stack), lit));
		stack.set(DataComponents.CUSTOM_MODEL_DATA, look(fuel(stack), lit));
	}

	/** Its look (items/soulspring_lamp.json): 0 dark, then 1 to 3 as a lit lamp's fuel goes up, as Cold Sweat's lamp shows it. */
	private static CustomModelData look(double fuel, boolean lit) {
		float state = !lit ? 0.0F : fuel > 43 ? 3.0F : fuel > 22 ? 2.0F : 1.0F;
		return new CustomModelData(List.of(state), List.of(), List.of(), List.of());
	}
}
