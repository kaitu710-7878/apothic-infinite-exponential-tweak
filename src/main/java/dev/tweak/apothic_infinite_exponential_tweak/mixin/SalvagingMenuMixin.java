package dev.tweak.apothic_infinite_exponential_tweak.mixin;

import dev.shadowsoffire.apotheosis.adventure.affix.AffixHelper;
import dev.shadowsoffire.apotheosis.adventure.affix.salvaging.SalvagingMenu;
import dev.shadowsoffire.apotheosis.adventure.loot.LootCategory;
import dev.shadowsoffire.apotheosis.adventure.loot.LootRarity;
import dev.shadowsoffire.apotheosis.adventure.socket.gem.GemItem;
import dev.tweak.apothic_infinite_exponential_tweak.util.ExponentialCostHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Mixin(value = SalvagingMenu.class, remap = false)
public abstract class SalvagingMenuMixin {

    @Unique
    private static final ThreadLocal<Boolean> apoExp$SALVAGING_GUARD = ThreadLocal.withInitial(() -> false);

    @Inject(method = "salvageItem", at = @At("HEAD"), cancellable = true, remap = false)
    private static void apoExp$salvageMultiReforgedItem(Level level, ItemStack stack, CallbackInfoReturnable<List<ItemStack>> cir) {
        if (apoExp$SALVAGING_GUARD.get() || level == null || stack == null || stack.isEmpty()) {
            return;
        }
        if (stack.getItem() instanceof GemItem || LootCategory.forItem(stack).isNone()) {
            return;
        }

        Map<LootRarity, Integer> counts = ExponentialCostHelper.getRecordedReforgeCountsByRarity(stack);
        if (!apoExp$shouldOverrideSalvage(stack, counts)) {
            return;
        }

        apoExp$SALVAGING_GUARD.set(true);
        try {
            List<ItemStack> combined = new ArrayList<>();
            for (Map.Entry<LootRarity, Integer> entry : counts.entrySet()) {
                LootRarity rarity = entry.getKey();
                int times = entry.getValue();
                if (rarity == null || times <= 0) continue;

                ItemStack tempStack = stack.copy();
                AffixHelper.setRarity(tempStack, rarity);

                for (int i = 0; i < times; i++) {
                    List<ItemStack> roll = SalvagingMenu.salvageItem(level, tempStack);
                    if (roll != null) {
                        for (ItemStack out : roll) {
                            apoExp$mergeIntoList(combined, out);
                        }
                    }
                }
            }
            cir.setReturnValue(combined);
        } finally {
            apoExp$SALVAGING_GUARD.set(false);
        }
    }

    @Inject(method = "getBestPossibleSalvageResults", at = @At("HEAD"), cancellable = true, remap = false)
    private static void apoExp$bestPossibleMultiReforgedItem(Level level, ItemStack stack, CallbackInfoReturnable<List<ItemStack>> cir) {
        if (apoExp$SALVAGING_GUARD.get() || level == null || stack == null || stack.isEmpty()) {
            return;
        }
        if (stack.getItem() instanceof GemItem || LootCategory.forItem(stack).isNone()) {
            return;
        }

        Map<LootRarity, Integer> counts = ExponentialCostHelper.getRecordedReforgeCountsByRarity(stack);
        if (!apoExp$shouldOverrideSalvage(stack, counts)) {
            return;
        }

        apoExp$SALVAGING_GUARD.set(true);
        try {
            List<ItemStack> combined = new ArrayList<>();
            for (Map.Entry<LootRarity, Integer> entry : counts.entrySet()) {
                LootRarity rarity = entry.getKey();
                int times = entry.getValue();
                if (rarity == null || times <= 0) continue;

                ItemStack tempStack = stack.copy();
                AffixHelper.setRarity(tempStack, rarity);

                for (int i = 0; i < times; i++) {
                    List<ItemStack> roll = SalvagingMenu.getBestPossibleSalvageResults(level, tempStack);
                    if (roll != null) {
                        for (ItemStack out : roll) {
                            apoExp$mergeIntoList(combined, out);
                        }
                    }
                }
            }
            cir.setReturnValue(combined);
        } finally {
            apoExp$SALVAGING_GUARD.set(false);
        }
    }

    @Unique
    private static boolean apoExp$shouldOverrideSalvage(ItemStack stack, Map<LootRarity, Integer> counts) {
        if (counts == null || counts.isEmpty()) {
            return false;
        }
        int total = 0;
        for (int c : counts.values()) {
            if (c > 0) total += c;
        }
        if (total <= 0) {
            return false;
        }
        if (total == 1 && counts.size() == 1) {
            LootRarity onlyRarity = counts.keySet().iterator().next();
            LootRarity currentRarity = AffixHelper.getRarity(stack).getOptional().orElse(null);
            if (currentRarity != null && currentRarity.equals(onlyRarity)) {
                return false;
            }
        }
        return true;
    }

    @Unique
    private static void apoExp$mergeIntoList(List<ItemStack> list, ItemStack toAdd) {
        if (toAdd == null || toAdd.isEmpty()) return;
        int remaining = toAdd.getCount();
        int maxStack = Math.max(1, toAdd.getMaxStackSize());

        for (ItemStack existing : list) {
            if (remaining <= 0) break;
            if (ItemStack.isSameItemSameTags(existing, toAdd) && existing.getCount() < maxStack) {
                int space = maxStack - existing.getCount();
                int transfer = Math.min(space, remaining);
                existing.grow(transfer);
                remaining -= transfer;
            }
        }

        while (remaining > 0) {
            int chunk = Math.min(maxStack, remaining);
            ItemStack copy = toAdd.copy();
            copy.setCount(chunk);
            list.add(copy);
            remaining -= chunk;
        }
    }
}
