package dev.tweak.apothic_infinite_exponential_tweak.mixin;

import com.maxwell.apothic_infinite.adventure.util.NameBuilder;
import dev.tweak.apothic_infinite_exponential_tweak.util.ExponentialCostHelper;
import dev.shadowsoffire.apotheosis.adventure.affix.Affix;
import dev.shadowsoffire.apotheosis.adventure.affix.AffixHelper;
import dev.shadowsoffire.apotheosis.adventure.affix.AffixInstance;
import dev.shadowsoffire.apotheosis.adventure.affix.AttributeAffix;
import dev.shadowsoffire.apotheosis.adventure.affix.effect.DamageReductionAffix;
import dev.shadowsoffire.apotheosis.adventure.affix.effect.DurableAffix;
import dev.shadowsoffire.apotheosis.adventure.loot.LootRarity;
import dev.shadowsoffire.apotheosis.adventure.loot.RarityRegistry;
import dev.shadowsoffire.placebo.reload.DynamicHolder;
import dev.shadowsoffire.placebo.util.StepFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

@Pseudo
@Mixin(targets = "com.maxwell.apothic_infinite.adventure.util.AffixMerger", remap = false)
public abstract class AffixMergerMixin {

    @Dynamic
    @Inject(method = "mergeAffixes", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void apoExp$mergeAffixes(ItemStack input, ItemStack output, long rand, CallbackInfo ci) {
        if (input == null || output == null || input.isEmpty() || output.isEmpty()) {
            return;
        }

        try {
            // エンチャント本の BlockEntityTag 引継ぎ
            if (input.is(Items.ENCHANTED_BOOK) && input.hasTag() && input.getTag().contains("BlockEntityTag")) {
                output.getOrCreateTag().put("BlockEntityTag", input.getTag().getCompound("BlockEntityTag").copy());
            }

            Map<DynamicHolder<? extends Affix>, AffixInstance> oldMap = AffixHelper.getAffixes(input);
            Map<DynamicHolder<? extends Affix>, AffixInstance> newMap = AffixHelper.getAffixes(output);
            HashMap<DynamicHolder<? extends Affix>, AffixInstance> merged = new HashMap<>(oldMap);

            newMap.forEach((holder, newInst) -> {
                if (holder != null && holder.isBound()) {
                    merged.compute((DynamicHolder<? extends Affix>) holder, (h, oldInst) -> {
                        if (oldInst == null) {
                            // 新規強化枠: アイテムに無かった新しいアフィックスを追加
                            return newInst;
                        }

                        Affix affix = h.get();
                        // 耐久力免除および特定属性ダメージ軽減は上位レアリティで統合（合算）
                        if (affix instanceof DurableAffix || affix instanceof DamageReductionAffix) {
                            DynamicHolder<LootRarity> targetRarity = apoExp$selectHigherRarity(oldInst.rarity(), newInst.rarity());
                            return new AffixInstance(h, output, targetRarity, oldInst.level() + newInst.level());
                        }

                        // レアリティが同一かどうかの判定
                        boolean sameTier = oldInst.rarity() != null && newInst.rarity() != null
                                && Objects.equals(oldInst.rarity().getId(), newInst.rarity().getId());

                        if (sameTier) {
                            // 同じ tier の場合は重複強化（合算）を適用
                            return new AffixInstance(h, output, newInst.rarity(), oldInst.level() + newInst.level());
                        } else {
                            // 異なる tier の場合は上位レアリティへ昇格し、実効値ベースで等価レベルへ統合
                            return apoExp$mergeCrossTierAffix(affix, h, output, oldInst, newInst);
                        }
                    });
                }
            });

            // レアリティの決定（output または input）
            LootRarity rarity = AffixHelper.getRarity(output).getOptional()
                    .orElse(AffixHelper.getRarity(input).getOptional().orElse(null));
            if (rarity != null) {
                AffixHelper.setRarity(output, rarity);
            }

            // アフィックスごとのレアリティ保持 (affix_rarities)
            CompoundTag afxData = output.getOrCreateTagElement("affix_data");
            CompoundTag raritiesTag = afxData.contains("affix_rarities") ? afxData.getCompound("affix_rarities") : new CompoundTag();

            if (input.hasTag() && input.getTag().contains("affix_data")) {
                CompoundTag oldAfxData = input.getTag().getCompound("affix_data");
                if (oldAfxData.contains("affix_rarities")) {
                    raritiesTag.merge(oldAfxData.getCompound("affix_rarities"));
                }
            }

            for (AffixInstance inst : merged.values()) {
                if (inst != null && inst.affix() != null && inst.affix().isBound() && inst.rarity() != null && inst.rarity().isBound()) {
                    ResourceLocation rKey = RarityRegistry.INSTANCE.getKey(inst.rarity().get());
                    if (rKey != null) {
                        raritiesTag.putString(inst.affix().getId().toString(), rKey.toString());
                    }
                }
            }
            afxData.put("affix_rarities", raritiesTag);

            // アフィックス適用
            AffixHelper.setAffixes(output, merged);

            // Infinite 名前の生成・適用
            NameBuilder.buildAndApplyInfiniteName(output, rarity, rand);

            // 指数コスト計算用の再鍛造成功記録
            if (rarity == null) {
                String rId = ExponentialCostHelper.getItemRarityId(output);
                if (!rId.isEmpty()) {
                    try {
                        rarity = RarityRegistry.byLegacyId(rId).getOptional().orElse(null);
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (rarity != null) {
                ExponentialCostHelper.recordReforgeSuccess(output, input, rarity);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        ci.cancel();
    }

    private static DynamicHolder<LootRarity> apoExp$selectHigherRarity(
            DynamicHolder<LootRarity> oldRarity,
            DynamicHolder<LootRarity> newRarity) {
        boolean oldBound = oldRarity != null && oldRarity.isBound();
        boolean newBound = newRarity != null && newRarity.isBound();
        if (oldBound && newBound) {
            return oldRarity.get().compareTo(newRarity.get()) >= 0 ? oldRarity : newRarity;
        }
        return newBound ? newRarity : oldRarity;
    }

    private static AffixInstance apoExp$mergeCrossTierAffix(
            Affix affix,
            DynamicHolder<? extends Affix> holder,
            ItemStack output,
            AffixInstance oldInst,
            AffixInstance newInst) {
        DynamicHolder<LootRarity> targetRarityHolder = apoExp$selectHigherRarity(oldInst.rarity(), newInst.rarity());

        if (affix instanceof AttributeAffix attrAffix) {
            Map<LootRarity, StepFunction> values = ((AttributeAffixAccessor) attrAffix).apoExp$getValues();
            LootRarity oldR = (oldInst.rarity() != null && oldInst.rarity().isBound()) ? oldInst.rarity().get() : null;
            LootRarity newR = (newInst.rarity() != null && newInst.rarity().isBound()) ? newInst.rarity().get() : null;
            LootRarity targetR = (targetRarityHolder != null && targetRarityHolder.isBound()) ? targetRarityHolder.get() : null;

            if (values != null && oldR != null && newR != null && targetR != null) {
                StepFunction oldFn = values.get(oldR);
                StepFunction newFn = values.get(newR);
                StepFunction targetFn = values.get(targetR);

                if (oldFn != null && newFn != null && targetFn != null) {
                    float oldVal = oldFn.get(oldInst.level());
                    float newVal = newFn.get(newInst.level());
                    float combinedVal = oldVal + newVal;

                    if (targetFn.steps() > 0 && targetFn.step() != 0.0F) {
                        int targetStep = Math.round((combinedVal - targetFn.min()) / targetFn.step());
                        float mergedLevel = Math.max(0.0F, (float) targetStep / (float) targetFn.steps());
                        return new AffixInstance(holder, output, targetRarityHolder, mergedLevel);
                    }
                }
            }
        }

        return new AffixInstance(holder, output, targetRarityHolder, oldInst.level() + newInst.level());
    }
}

