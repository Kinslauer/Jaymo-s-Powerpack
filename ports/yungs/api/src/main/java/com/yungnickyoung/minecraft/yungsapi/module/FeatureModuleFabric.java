package com.yungnickyoung.minecraft.yungsapi.module;

import com.yungnickyoung.minecraft.yungsapi.autoregister.AutoRegistrationManager;
import com.yungnickyoung.minecraft.yungsapi.autoregister.AutoRegisterField;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import com.yungnickyoung.minecraft.yungsapi.api.autoregister.AutoRegisterFeatureType;

/**
 * Registration of features.
 */
public class FeatureModuleFabric {
    public static void processEntries() {
        AutoRegistrationManager.FEATURES.stream()
                .filter(data -> !data.processed())
                .forEach(FeatureModuleFabric::register);
    }

    private static void register(AutoRegisterField data) {
        Registry.register(BuiltInRegistries.FEATURE_TYPE, data.name(), ((AutoRegisterFeatureType<?>) data.object()).codec());
        data.markProcessed();
    }
}