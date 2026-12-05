package dev.tweak.apothic_infinite_exponential_tweak.mixin;

import dev.tweak.apothic_infinite_exponential_tweak.util.EnchantmentCapHelper;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.maxwell.apothic_infinite.adventure.enchant.EnchantLimitHelper", remap = false)
public abstract class EnchantLimitHelperMixin {

    @Dynamic
    @Inject(method = "getEffectiveMaxLevel", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void apoExp$overrideEffectiveMaxLevel(Enchantment ench, CallbackInfoReturnable<Integer> cir) {
        if (EnchantmentCapHelper.isEnabled() && ench != null) {
            cir.setReturnValue(EnchantmentCapHelper.getApotheosisPlusTwoMaxLevel(ench));
        }
    }
}
