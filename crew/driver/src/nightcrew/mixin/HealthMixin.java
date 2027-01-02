package nightcrew.mixin;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
/** Health that is no number at all is always a fault, and nothing else says where it came from: the log names who set it, and where a blow on its way stopped being a number. */
@Mixin(value = LivingEntity.class, priority = 5000)
public class HealthMixin {
	@Inject(method = "setHealth", at = @At("HEAD"))
	private void nightcrew$number(float health, CallbackInfo ci) {
		if (Float.isNaN(health)) nightcrew$tell("is given health that is no number", Float.NaN);
	}
	@Inject(method = "setAbsorptionAmount", at = @At("HEAD"))
	private void nightcrew$hearts(float amount, CallbackInfo ci) {
		if (Float.isNaN(amount)) nightcrew$tell("is given golden hearts that are no number", ((LivingEntity) (Object) this).getAbsorptionAmount());
	}
	@Inject(method = "hurtServer", at = @At("HEAD"))
	private void nightcrew$blow(net.minecraft.server.level.ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		if (Float.isNaN(amount)) nightcrew$tell("is struck (" + source.getMsgId() + ") for no number", amount);
	}
	@Inject(method = "getDamageAfterArmorAbsorb", at = @At("RETURN"))
	private void nightcrew$armour(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
		if (Float.isNaN(cir.getReturnValue()) || Float.isInfinite(cir.getReturnValue())) nightcrew$tell("has armour " + ((LivingEntity) (Object) this).getArmorValue() + " make no number (" + cir.getReturnValue() + ")", amount);
	}
	@Inject(method = "getDamageAfterMagicAbsorb", at = @At("RETURN"))
	private void nightcrew$magic(DamageSource source, float amount, CallbackInfoReturnable<Float> cir) {
		if (Float.isNaN(cir.getReturnValue()) || Float.isInfinite(cir.getReturnValue())) nightcrew$tell("has enchantments and effects make no number (" + cir.getReturnValue() + ")", amount);
	}
	private void nightcrew$tell(String what, float of) {
		LivingEntity who = (LivingEntity) (Object) this;
		System.out.println("[nightcrew] " + who.getName().getString() + " " + what + ", of " + of + ", with " + who.getHealth() + " of " + who.getMaxHealth());
		new Throwable("no number").printStackTrace(System.out);
	}
}
